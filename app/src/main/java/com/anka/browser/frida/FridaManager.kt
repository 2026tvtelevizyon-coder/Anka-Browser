package com.anka.browser.frida

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL

data class FridaUiState(
    val version: String = "16.5.7",
    val serverInstalled: Boolean = false,
    val gadgetInstalled: Boolean = false,
    val serverRunning: Boolean = false,
    val gadgetLoaded: Boolean = false,
    val rooted: Boolean = false,
    val busy: Boolean = false,
    val statusText: String = "Frida Lab hazır.",
    val logLines: List<String> = emptyList(),
    val downloadProgress: Int = -1
)

data class ProcInfo(val pid: Int, val name: String, val uid: Int, val isApp: Boolean)

/**
 * Frida Laboratuvarı yöneticisi.
 *
 * APK, derleme aşamasında (GitHub Actions) resmi Frida release'inden
 * `frida-server` (arm64) ve `frida-gadget` (arm64) dosyalarını
 * `assets/frida/` altına gömer. Uygulama ilk açılışta bunları
 * `files/frida/` dizinine çıkarır. Ardından:
 *
 *  - Root'lu cihazlarda sunucu `/data/local/tmp` altına kopyalanıp başlatılır;
 *    masaüstü `frida` / `frida-tools` ile `frida -U` üzerinden bağlanılabilir.
 *  - Root gerektirmeden, kendi sürecine `libfrida-gadget.so` (listen modu,
 *    127.0.0.1:27042) yüklenerek gömülü Frida aktif edilir.
 *  - Asetler eksikse, resmi GitHub release'inden indirilebilir.
 *
 * Script'ler Frida JS (QuickJS) ile yazılır; sunucu çalışırken harici
 * `frida` istemcisiyle `frida -U -p <pid> -l script.js` komutuyla çalıştırılır.
 * Bu yalnızca kullanıcının kendi cihazı ve izni olan uygulamalar için tasarlanmıştır.
 */
object FridaManager {
    const val VERSION = "16.5.7"
    const val SERVER_URL =
        "https://github.com/frida/frida/releases/download/$VERSION/frida-server-$VERSION-android-arm64.xz"
    const val GADGET_URL =
        "https://github.com/frida/frida/releases/download/$VERSION/frida-gadget-$VERSION-android-arm64.so.xz"
    private const val PORT = 27042

    @Volatile private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    private val _state = MutableStateFlow(FridaUiState())
    val state: StateFlow<FridaUiState> get() = _state

    private var gadgetLoadedOnce = false
    private var lastRootCheck: Boolean? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        scope.launch {
            refresh()
        }
    }

    private fun dir(): File = File(appContext!!.filesDir, "frida").apply { mkdirs() }
    private fun serverFile() = File(dir(), "frida-server")
    private fun gadgetFile() = File(dir(), "libfrida-gadget.so")

    private fun log(line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        _state.value = _state.value.copy(logLines = (_state.value.logLines + "[$stamp] $line").takeLast(300))
    }

    private fun update(block: (FridaUiState) -> FridaUiState) {
        _state.value = block(_state.value)
    }

    fun refresh() {
        scope.launch {
            val server = serverFile().exists() && serverFile().length() > 1_000_000
            val gadget = gadgetFile().exists() && gadgetFile().length() > 1_000_000
            val rooted = detectRoot()
            val running = probePort()
            update {
                it.copy(
                    serverInstalled = server,
                    gadgetInstalled = gadget,
                    rooted = rooted,
                    serverRunning = running,
                    gadgetLoaded = gadgetLoadedOnce
                )
            }
            if (!server && !gadget) extractBundled()
        }
    }

    /** APK asetlerindeki gömülü Frida dosyalarını çıkarır. */
    private fun extractBundled() {
        val ctx = appContext ?: return
        val mapping = mapOf("frida/frida-server" to serverFile(), "frida/libfrida-gadget.so" to gadgetFile())
        var any = false
        mapping.forEach { (asset, target) ->
            try {
                if (!target.exists() || target.length() < 1_000_000) {
                    ctx.assets.open(asset).use { input ->
                        FileOutputStream(target).use { out -> input.copyTo(out) }
                    }
                    target.setExecutable(true)
                    any = true
                    log("Gömülü Frida dosyası çıkarıldı: ${target.name} (${target.length() / 1024 / 1024} MB)")
                }
            } catch (e: Exception) {
                Log.d("Frida", "asset yok: $asset", e)
            }
        }
        if (any) {
            // Gadget konfigürasyonu: listen modu, kendi sürecine gömülü kullanım
            try {
                File(dir(), "libfrida-gadget.config.so").writeText(
                    """{"interaction":{"type":"listen","address":"127.0.0.1","port":$PORT,"on_port_conflict":"fail","on_load":"resume"}}"""
                )
            } catch (e: Exception) { /* yoksay */ }
        }
        refresh()
    }

    fun downloadOfficial() {
        scope.launch {
            update { it.copy(busy = true, downloadProgress = 0, statusText = "Frida indiriliyor...") }
            runCatching {
                downloadXz(SERVER_URL, serverFile()) { p -> update { it.copy(downloadProgress = p) } }
                serverFile().setExecutable(true)
                log("frida-server indirildi (${serverFile().length() / 1024 / 1024} MB)")
                downloadXz(GADGET_URL, gadgetFile()) { p -> update { it.copy(downloadProgress = p) } }
                gadgetFile().setExecutable(true)
                log("frida-gadget indirildi (${gadgetFile().length() / 1024 / 1024} MB)")
                File(dir(), "libfrida-gadget.config.so").writeText(
                    """{"interaction":{"type":"listen","address":"127.0.0.1","port":$PORT,"on_port_conflict":"fail","on_load":"resume"}}"""
                )
                update { it.copy(statusText = "Frida kuruldu. Sunucuyu başlatabilir veya gadget yükleyebilirsiniz.") }
            }.onFailure { e ->
                log("İndirme hatası: ${e.message}")
                update { it.copy(statusText = "İndirme başarısız: ${e.message}. İnternet bağlantısını kontrol edin.") }
            }
            update { it.copy(busy = false, downloadProgress = -1) }
            refresh()
        }
    }

    /**
     * Resmi Frida release'inden `.xz` dosyası indirir ve çözümler.
     * Çözme, yerleşik `org.tukaani.xz` (XZ4J) ile yapılır — sistem `xz`
     * komutuna bağımlı değildir.
     */
    private suspend fun downloadXz(urlStr: String, target: File, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val tmp = File(target.parentFile, "${target.name}.xz.tmp")
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Anka-Browser/1.0")
            }
            try {
                conn.connect()
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var readTotal = 0L
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            out.write(buf, 0, n)
                            readTotal += n
                            if (total > 0) onProgress(((readTotal * 100) / total).toInt())
                        }
                    }
                }
                // XZ çöz
                tmp.inputStream().use { raw ->
                    org.tukaani.xz.XZInputStream(raw).use { xz ->
                        FileOutputStream(target).use { out -> xz.copyTo(out) }
                    }
                }
                tmp.delete()
            } finally {
                conn.disconnect()
            }
        }

    private fun detectRoot(): Boolean {
        lastRootCheck?.let { return it }
        val result = try {
            val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            code == 0 && out.contains("uid=0")
        } catch (e: Exception) { false }
        lastRootCheck = result
        return result
    }

    fun probePort(): Boolean = try {
        Socket().use { s ->
            s.connect(java.net.InetSocketAddress("127.0.0.1", PORT), 800)
            true
        }
    } catch (e: Exception) { false }

    fun startServer() {
        scope.launch {
            update { it.copy(busy = true, statusText = "Sunucu başlatılıyor...") }
            if (!serverFile().exists()) {
                log("frida-server bulunamadı. Önce Frida'yı indirin / APK asetlerini kontrol edin.")
                update { it.copy(busy = false, statusText = "frida-server eksik.") }
                return@launch
            }
            if (!detectRoot()) {
                log("Root izni yok. Sunucu /data/local/tmp altına yazılamıyor.")
                log("Alternatif: 'Gadget'ı kendi sürece yükle' ile root'suz gömülü Frida kullanın.")
                update { it.copy(busy = false, statusText = "Root gerekli. Gadget modu root gerektirmez." ) }
                return@launch
            }
            runCatching {
                runSu("cp ${serverFile().absolutePath} /data/local/tmp/frida-server && chmod 755 /data/local/tmp/frida-server")
                runSu("pkill -f frida-server || true")
                runSu("nohup /data/local/tmp/frida-server >/dev/null 2>&1 &")
                log("frida-server başlatıldı (root, :$PORT)")
                Thread.sleep(1500)
                val running = probePort()
                update { it.copy(serverRunning = running, statusText = if (running) "Frida sunucusu çalışıyor (127.0.0.1:$PORT)" else "Sunucu başlatıldı ancak port yanıt vermiyor.") }
                if (running) log("Masaüstünden bağlanmak için:  frida -U")
            }.onFailure { e -> log("Sunucu başlatma hatası: ${e.message}") }
            update { it.copy(busy = false) }
            refresh()
        }
    }

    fun stopServer() {
        scope.launch {
            runCatching {
                if (detectRoot()) {
                    runSu("pkill -f frida-server || true")
                    log("frida-server durduruldu.")
                } else {
                    log("Root yok: sunucu bu cihazdan durdurulamıyor. Gadget modu otomatik durur.")
                }
            }
            update { it.copy(serverRunning = false) }
            refresh()
        }
    }

    /** Kendi sürecine frida-gadget yükler (root gerektirmez, yalnızca kendi sürecine etki eder). */
    fun loadGadgetIntoSelf() {
        if (gadgetLoadedOnce) { log("Gadget zaten yüklü."); return }
        if (!gadgetFile().exists()) {
            log("libfrida-gadget.so bulunamadı. Önce Frida'yı indirin.")
            return
        }
        scope.launch {
            update { it.copy(busy = true, statusText = "Gadget yükleniyor (kendi süreç)...") }
            try {
                System.load(gadgetFile().absolutePath)
                gadgetLoadedOnce = true
                log("libfrida-gadget.so yüklendi (listen 127.0.0.1:$PORT)")
                Thread.sleep(600)
                val up = probePort()
                log(if (up) "Gadget dinliyor: 127.0.0.1:$PORT" else "Gadget yüklendi ancak port henüz yanıt vermiyor.")
                update { it.copy(gadgetLoaded = true, serverRunning = up, statusText = "Gömülü Frida (gadget) aktif — kendi sürecine.") }
            } catch (e: Throwable) {
                log("Gadget yükleme hatası: ${e.message}")
                update { it.copy(statusText = "Gadget yüklenemedi: ${e.message}") }
            }
            update { it.copy(busy = false) }
        }
    }

    private fun runSu(command: String) {
        val p = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText()
        p.waitFor()
    }

    /** /proc üzerinden çalışan süreçleri listeler (izin gerektirmez). */
    fun listProcesses(): List<ProcInfo> {
        val out = mutableListOf<ProcInfo>()
        val procDir = File("/proc")
        procDir.listFiles()?.filter { it.name.all { c -> c.isDigit() } }?.forEach { d ->
            val pid = d.name.toIntOrNull() ?: return@forEach
            val cmdFile = File(d, "cmdline")
            val statusFile = File(d, "status")
            val cmd = runCatching { cmdFile.readBytes().toString(Charsets.UTF_8).split('\u0000').firstOrNull().orEmpty() }.getOrDefault("")
            val name = runCatching {
                statusFile.readLines().firstOrNull { it.startsWith("Name:") }?.substringAfter("Name:")?.trim().orEmpty()
            }.getOrDefault("")
            val uid = runCatching {
                statusFile.readLines().firstOrNull { it.startsWith("Uid:") }?.substringAfter(':')?.trim()?.substringBefore('\t')?.toIntOrNull() ?: -1
            }.getOrDefault(-1)
            val display = cmd.ifBlank { name }.ifBlank { "pid:$pid" }
            val isApp = uid >= 10000 && uid < 20000
            out.add(ProcInfo(pid, display, uid, isApp))
        }
        return out.sortedWith(compareByDescending<ProcInfo> { it.isApp }.thenBy { it.name.lowercase() })
    }

    fun deviceInfo(): String {
        return listOf(
            "Cihaz   : ${Build.MANUFACTURER} ${Build.MODEL}",
            "Android : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Mimari  : ${Build.SUPPORTED_ABIS.joinToString()}",
            "Frida   : v$VERSION (gömülü asetler)",
            "Root    : ${if (detectRoot()) "Evet" else "Hayır"}"
        ).joinToString("\n")
    }

    fun clearLog() = update { it.copy(logLines = emptyList()) }

    /** İndirilen script'leri dosyaya yazar (harici frida CLI ile kullanmak için). */
    fun saveScriptToFile(name: String, code: String): File? = runCatching {
        val f = File(dir(), "scripts/${name}.js").apply { parentFile?.mkdirs() }
        f.writeText(code)
        log("Script kaydedildi: ${f.absolutePath}")
        f
    }.getOrNull()
}
