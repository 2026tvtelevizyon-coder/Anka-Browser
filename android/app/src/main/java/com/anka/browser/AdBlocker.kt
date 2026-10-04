/*
 * ANKA Browser — ANKA Shield reklam/izleyici engelleme motoru (Kotlin)
 *
 * Çalışma biçimi:
 *   • Derleme sırasında filtre listeleri C++ aracıyla ikili biçime çevrilir
 *     (assets/adblock/bin/<liste>.bin) ve burada hızlıca yüklenir.
 *   • Kullanıcı listeleri ve özel kurallar çalışma zamanında EasyList söz
 *     dizimiyle ayrıştırılır.
 *   • Eşleştirme Aho-Corasick otomatı + alan adı indeksi ile yapılır; her
 *     istek için tüm kural listesi taranmaz.
 *   • WebView tarafında shouldInterceptRequest içinden çağrılır.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Tek bir ağ kuralı. */
class NetRule(
    val kind: Int,              // 0 = engelle, 1 = istisna
    val typeMask: Int,
    val partyMask: Int,
    val flags: Int,
    val pattern: String,
    val domains: List<String>
) {
    companion object {
        const val FLAG_HOST_ANCHOR = 1
        const val FLAG_ANCHOR_START = 2
        const val FLAG_ANCHOR_END = 4
        const val FLAG_REGEX = 8
        const val FLAG_WILDCARD = 16
        const val FLAG_SEPARATOR = 32

        const val PARTY_BOTH = 3
        const val PARTY_FIRST = 1
        const val PARTY_THIRD = 2

        /** Kaynak türü bitleri — C++ tarafıyla aynı sıra. */
        const val T_DOCUMENT = 1 shl 0
        const val T_SUBDOCUMENT = 1 shl 1
        const val T_SCRIPT = 1 shl 2
        const val T_IMAGE = 1 shl 3
        const val T_STYLESHEET = 1 shl 4
        const val T_OBJECT = 1 shl 5
        const val T_XHR = 1 shl 6
        const val T_WEBSOCKET = 1 shl 7
        const val T_FONT = 1 shl 8
        const val T_MEDIA = 1 shl 9
        const val T_OTHER = 1 shl 10
        const val T_ALL = 0xFFFF
    }
}

/** Kozmetik (öğe gizleme) kuralı. */
class CosmeticRule(val domains: List<String>, val selector: String)

/** Aho-Corasick düğümü (desen belirteçleri için). */
private class AcNode {
    val next = HashMap<Char, Int>(4)
    var fail = 0
    val outputs = ArrayList<Int>(2)
}

class AdBlocker(private val context: Context, private val prefs: Prefs) {

    companion object {
        private const val TAG = "AnkaShield"
        private const val MAGIC = "ANKAFLT1"
        const val BIN_DIR = "adblock/bin"
        const val LIST_DIR = "adblock/lists"

        @Volatile
        private var instance: AdBlocker? = null

        fun get(context: Context, prefs: Prefs): AdBlocker =
            instance ?: synchronized(this) {
                instance ?: AdBlocker(context.applicationContext, prefs).also { instance = it }
            }
    }

    private val lock = ReentrantReadWriteLock()

    /** Liste kaynaklı kurallar. */
    private var listRules = ArrayList<NetRule>(131072)
    /** Uzantıların declarativeNetRequest (MV3) kuralları — Shield ile birlikte uygulanır. */
    private var extensionRules = ArrayList<NetRule>(256)
    /** Etkin tüm kurallar (önce uzantı kuralları, sonra liste kuralları). */
    private var rules = ArrayList<NetRule>(131072)
    private var cosmetic = HashMap<String, MutableList<String>>(8192)
    private var genericCosmetic: MutableList<String> = ArrayList(4096)
    private var cosmeticExceptions = HashSet<String>(512)

    // Aho-Corasick
    private var acNodes = ArrayList<AcNode>(1 shl 16)
    private var acRuleIdx = ArrayList<Int>(131072)          // belirteç sahibi kural indeksleri
    private var hostIndex = HashMap<String, MutableList<Int>>(1 shl 15)
    private var alwaysCheck = ArrayList<Int>(512)            // belirteci olmayan kurallar

    private val blockedCount = AtomicLong(0)
    private val allowedCount = AtomicLong(0)

    var loaded = false
        private set
    var loadError: String? = null
        private set
    var listStats = LinkedHashMap<String, Int>()
        private set
    var backend: String = "Kotlin"
        private set

    private val allowlistCache = HashSet<String>()

    // ------------------------------------------------------------------ yükleme

    /** Tüm açık listeleri ve kullanıcı kurallarını yükler (arka planda çağrılır). */
    fun loadAll() {
        val startTime = System.currentTimeMillis()
        val enabled = prefs.enabledLists
        val newRules = ArrayList<NetRule>(131072)
        val newCosmetic = HashMap<String, MutableList<String>>(8192)
        val newGeneric = ArrayList<String>(4096)
        val stats = LinkedHashMap<String, Int>()

        var nativeData: ByteArray? = null
        for (list in FilterLists.ALL) {
            if (!enabled.contains(list.id)) continue
            val path = "$BIN_DIR/${list.id}.bin"
            try {
                val data = context.assets.open(path).use { it.readBytes() }
                val count = mergeBinary(data, newRules, newCosmetic, newGeneric)
                stats[list.id] = count
                if (list.id == "easylist") nativeData = data
            } catch (e: Exception) {
                Log.w(TAG, "liste yüklenemedi: $path (${e.message})")
            }
        }

        // Kullanıcı eklediği listeleri / özel kuralları metinden ayrıştır
        parseText(prefs.userFilters, newRules, newCosmetic, newGeneric)

        lock.write {
            listRules = newRules
            cosmetic = newCosmetic
            genericCosmetic = newGeneric.take(8000).toMutableList()
            listStats = stats
            allowlistCache.clear()
            prefs.adblockAllowlist.split(',', '\n').map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }.forEach { allowlistCache.add(it) }
            buildIndexes()
        }

        // Yerel (C++) motor da varsa aynı veriyi ona ver — çift kontrol katmanı
        if (nativeData != null && NativeBridge.loadFilterData(nativeData)) {
            backend = "C++ (libgen) + Kotlin"
        } else {
            backend = "Kotlin"
        }

        loaded = true
        val ms = System.currentTimeMillis() - startTime
        Log.i(TAG, "ANKA Shield hazır: ${rules.size} ağ kuralı, " +
            "${cosmetic.size} alan kozmetik kuralı, ${ms} ms, motor=$backend")
    }

    /**
     * C++ (filtergen) ikili biçimini okur.
     *
     * Biçim: 8 baytlık sihirli sayı ("ANKAFLT1") + 32 bit alanlar + dize havuzu +
     * ağ kuralları (u16 x4 + u32 x2) + kozmetik kurallar (u16 x2 + u32 x2).
     *
     * Alanlar **küçük sonlu** (little-endian) yazılır — C++ `put_u32` böyle
     * üretir; bu yüzden `DataInputStream` (büyük sonlu) yerine `ByteBuffer`
     * kullanılır.
     */
    private fun mergeBinary(
        data: ByteArray,
        outRules: MutableList<NetRule>,
        outCosmetic: MutableMap<String, MutableList<String>>,
        outGeneric: MutableList<String>
    ): Int {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(8)
        buf.get(magic)
        if (String(magic, Charsets.US_ASCII) != MAGIC) {
            throw IllegalStateException("geçersiz filtre dosyası (sihirli sayı uyuşmuyor)")
        }
        buf.int  // sürüm
        val netCount = buf.int
        val cosmeticCount = buf.int
        buf.int  // toplam satır
        buf.int  // atlanan satır
        val poolCount = buf.int
        if (poolCount < 0 || poolCount > 8_000_000) {
            throw IllegalStateException("bozuk dize havuzu (poolCount=$poolCount)")
        }
        val pool = arrayOfNulls<String>(poolCount)
        for (i in 0 until poolCount) {
            val len = buf.int
            if (len < 0 || len > buf.remaining()) {
                throw IllegalStateException("bozuk dize uzunluğu ($len)")
            }
            val bytes = ByteArray(len)
            buf.get(bytes)
            pool[i] = String(bytes, Charsets.UTF_8)
        }
        for (i in 0 until netCount) {
            val kind = buf.short.toInt() and 0xFFFF
            val typeMask = buf.short.toInt() and 0xFFFF
            val partyMask = buf.short.toInt() and 0xFFFF
            val flags = buf.short.toInt() and 0xFFFF
            val pattern = poolRef(pool, buf.int)
            val domains = poolRef(pool, buf.int)
            if (pattern.isEmpty()) continue
            outRules.add(NetRule(kind, typeMask, partyMask, flags, pattern,
                if (domains.isEmpty()) emptyList() else domains.split('|')))
        }
        for (i in 0 until cosmeticCount) {
            buf.short  // kural türü (gizle)
            buf.short  // kaynak türü
            val domains = poolRef(pool, buf.int)
            val selector = poolRef(pool, buf.int)
            if (selector.isEmpty()) continue
            if (domains.isEmpty()) {
                if (outGeneric.size < 12000) outGeneric.add(selector)
            } else {
                for (d in domains.split('|')) {
                    if (d.isEmpty()) continue
                    outCosmetic.getOrPut(d) { ArrayList(4) }.add(selector)
                }
            }
        }
        return netCount
    }

    private fun poolRef(pool: Array<String?>, idx: Int): String =
        if (idx < 0 || idx >= pool.size) "" else (pool[idx] ?: "")

    /** EasyList söz dizimini ayrıştırır (kullanıcı kuralları ve dinamik listeler). */
    fun parseText(
        text: String,
        outRules: MutableList<NetRule>,
        outCosmetic: MutableMap<String, MutableList<String>>,
        outGeneric: MutableList<String>
    ) {
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") ||
                line.startsWith("# ")) continue

            // --- kozmetik ---
            val exceptionPos = line.indexOf("#@#")
            val cosmeticPos = line.indexOf("##")
            if (exceptionPos >= 0 && (cosmeticPos < 0 || exceptionPos < cosmeticPos)) continue
            if (cosmeticPos >= 0) {
                val domains = line.substring(0, cosmeticPos)
                val selector = line.substring(cosmeticPos + 2)
                if (selector.isEmpty() || selector.startsWith("+js(")) continue
                if (domains.isEmpty()) {
                    if (outGeneric.size < 12000) outGeneric.add(selector)
                } else {
                    for (d in domains.split(',')) {
                        val dom = d.trim().removePrefix("~").lowercase(Locale.ROOT)
                        if (dom.isEmpty()) continue
                        outCosmetic.getOrPut(dom) { ArrayList(4) }.add(selector)
                    }
                }
                continue
            }
            if (line.contains("#?#") || line.contains("$$")) continue

            // --- ağ kuralı ---
            var kind = 0
            var body = line
            if (body.startsWith("@@")) { kind = 1; body = body.substring(2) }
            var typeMask = NetRule.T_ALL
            var partyMask = NetRule.PARTY_BOTH
            var domains: List<String> = emptyList()
            val dollar = body.indexOf('$')
            if (dollar >= 0) {
                val options = body.substring(dollar + 1)
                body = body.substring(0, dollar)
                var skip = false
                for (optRaw in options.split(',')) {
                    val opt = optRaw.trim()
                    if (opt.isEmpty()) continue
                    val negated = opt.startsWith("~")
                    val name = if (negated) opt.substring(1) else opt
                    when {
                        name == "third-party" -> partyMask = NetRule.PARTY_THIRD
                        name == "first-party" -> partyMask = NetRule.PARTY_FIRST
                        name == "important" -> { /* destekleniyor: kuralı güçlendirir */ }
                        name.startsWith("domain=") -> {
                            domains = name.substring(7).split('|')
                                .filter { it.isNotEmpty() && !it.startsWith("~") }
                                .map { it.lowercase(Locale.ROOT) }
                        }
                        name.startsWith("removeparam") || name.startsWith("csp") ||
                            name.startsWith("replace") || name.startsWith("permissions") -> skip = true
                        else -> {
                            val bit = typeBit(name)
                            if (bit != 0) {
                                typeMask = if (negated) typeMask and bit.inv() else {
                                    if (typeMask == NetRule.T_ALL) bit else typeMask or bit
                                }
                            }
                        }
                    }
                }
                if (skip) continue
            }

            var flags = 0
            var pattern = body.lowercase(Locale.ROOT)
            if (pattern.length > 2 && pattern.startsWith("/") && pattern.endsWith("/")) {
                flags = flags or NetRule.FLAG_REGEX
                pattern = pattern.substring(1, pattern.length - 1)
            } else {
                if (pattern.startsWith("||")) {
                    flags = flags or NetRule.FLAG_HOST_ANCHOR
                    pattern = pattern.substring(2)
                } else if (pattern.startsWith("|")) {
                    flags = flags or NetRule.FLAG_ANCHOR_START
                    pattern = pattern.substring(1)
                }
                if (pattern.endsWith("|")) {
                    flags = flags or NetRule.FLAG_ANCHOR_END
                    pattern = pattern.dropLast(1)
                }
                if (pattern.contains('*')) flags = flags or NetRule.FLAG_WILDCARD
                if (pattern.contains('^')) flags = flags or NetRule.FLAG_SEPARATOR
            }
            if (pattern.isEmpty()) continue
            outRules.add(NetRule(kind, typeMask, partyMask, flags, pattern, domains))
        }
    }

    private fun typeBit(name: String): Int = when (name) {
        "document" -> NetRule.T_DOCUMENT
        "subdocument" -> NetRule.T_SUBDOCUMENT
        "script" -> NetRule.T_SCRIPT
        "image" -> NetRule.T_IMAGE
        "stylesheet" -> NetRule.T_STYLESHEET
        "object" -> NetRule.T_OBJECT
        "xmlhttprequest" -> NetRule.T_XHR
        "websocket" -> NetRule.T_WEBSOCKET
        "font" -> NetRule.T_FONT
        "media" -> NetRule.T_MEDIA
        "other" -> NetRule.T_OTHER
        else -> 0
    }

    // ------------------------------------------------------------------ indeks

    private fun buildIndexes() {
        // Uzantı kuralları liste kurallarından önce değerlendirilir.
        val combined = ArrayList<NetRule>(extensionRules.size + listRules.size)
        combined.addAll(extensionRules)
        combined.addAll(listRules)
        rules = combined

        hostIndex = HashMap(1 shl 15)
        alwaysCheck = ArrayList(1024)
        val nodes = ArrayList<AcNode>(1 shl 16).apply { add(AcNode()) }
        val ruleIdx = ArrayList<Int>(rules.size)

        for ((i, rule) in rules.withIndex()) {
            if (rule.flags and NetRule.FLAG_REGEX != 0) {
                // Regex kuralları hızlı indekslenemez; sınırlı sayıda tutulur.
                if (alwaysCheck.size < 4000) alwaysCheck.add(i)
                continue
            }
            val token = bestToken(rule.pattern)
            if (rule.flags and NetRule.FLAG_HOST_ANCHOR != 0 && token != null &&
                !rule.pattern.contains('*') && !rule.pattern.contains('^')) {
                hostIndex.getOrPut(rule.pattern) { ArrayList(4) }.add(i)
                continue
            }
            if (token == null) {
                if (alwaysCheck.size < 4000) alwaysCheck.add(i)
                continue
            }
            var node = 0
            for (ch in token) {
                node = nodes[node].next.getOrPut(ch) {
                    nodes.add(AcNode())
                    nodes.size - 1
                }
            }
            nodes[node].outputs.add(ruleIdx.size)
            ruleIdx.add(i)
        }

        // Aho-Corasick failure bağlantıları
        val queue = ArrayDeque<Int>()
        for ((ch, child) in nodes[0].next) {
            nodes[child].fail = 0
            queue.addLast(child)
        }
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val node = nodes[current]
            node.outputs.addAll(nodes[node.fail].outputs)
            for ((ch, child) in node.next) {
                var f = node.fail
                while (f != 0 && !nodes[f].next.containsKey(ch)) f = nodes[f].fail
                val target = nodes[f].next[ch] ?: 0
                nodes[child].fail = if (target == child) 0 else target
                queue.addLast(child)
            }
        }
        acNodes = nodes
        acRuleIdx = ruleIdx
    }

    /** Kuralın en ayırt edici alfanümerik parçası (en az 4 karakter). */
    private fun bestToken(pattern: String): String? {
        var best = ""
        var current = StringBuilder()
        for (ch in pattern) {
            if (ch.isLetterOrDigit() || ch == '.' || ch == '-') {
                current.append(ch)
            } else {
                if (current.length > best.length) best = current.toString()
                current = StringBuilder()
            }
        }
        if (current.length > best.length) best = current.toString()
        return if (best.length >= 4) best else null
    }

    // ------------------------------------------------------------- eşleştirme

    /**
     * İstek engellenmeli mi?
     * @param resourceType NetRule.T_* bitlerinden biri (0 → bilinmiyor)
     */
    fun shouldBlock(url: String, pageUrl: String, resourceType: Int): Boolean {
        if (!prefs.adblockEnabled) return false
        if (!loaded) return false
        if (Urls.isInternal(url)) return false
        if (Urls.isInternal(pageUrl)) return false

        val lowerUrl = url.lowercase(Locale.ROOT)
        val host = Urls.host(lowerUrl).ifEmpty { return false }
        val pageHost = Urls.host(pageUrl.lowercase(Locale.ROOT))

        lock.read {
            if (isAllowlisted(host, pageHost)) return false

            var matched = false
            var exception = false
            val thirdParty = Urls.isThirdParty(lowerUrl, pageUrl)
            val trackerOnly = prefs.blockTrackersOnly

            // 1) alan adı indeksi (||host^ kuralları)
            for (candidate in hostIndex[host].orEmpty()) {
                val rule = rules[candidate]
                if (ruleApplies(rule, lowerUrl, host, pageHost, resourceType, thirdParty)) {
                    if (rule.kind == 1) exception = true else if (!trackerOnly) matched = true
                }
            }

            // 2) Aho-Corasick ile belirteç üzerinden adaylar
            var node = 0
            for (ch in lowerUrl) {
                while (node != 0 && !acNodes[node].next.containsKey(ch)) node = acNodes[node].fail
                node = acNodes[node].next[ch] ?: 0
                for (outIdx in acNodes[node].outputs) {
                    val rule = rules[acRuleIdx[outIdx]]
                    if (ruleApplies(rule, lowerUrl, host, pageHost, resourceType, thirdParty)) {
                        if (rule.kind == 1) exception = true else if (!trackerOnly) matched = true
                    }
                }
            }

            // 3) regex / belirteçsiz kurallar
            for (candidate in alwaysCheck) {
                val rule = rules[candidate]
                if (ruleApplies(rule, lowerUrl, host, pageHost, resourceType, thirdParty)) {
                    if (rule.kind == 1) exception = true else if (!trackerOnly) matched = true
                }
            }

            val block = matched && !exception
            if (block) blockedCount.incrementAndGet() else allowedCount.incrementAndGet()
            return block
        }
    }

    private fun isAllowlisted(host: String, pageHost: String): Boolean {
        if (allowlistCache.isEmpty()) return false
        if (allowlistCache.contains(host) || allowlistCache.contains(pageHost)) return true
        for (entry in allowlistCache) {
            if (host.endsWith(".$entry") || pageHost.endsWith(".$entry")) return true
        }
        return false
    }

    private fun ruleApplies(
        rule: NetRule, url: String, host: String, pageHost: String,
        resourceType: Int, thirdParty: Boolean
    ): Boolean {
        if (resourceType != 0 && (rule.typeMask and resourceType) == 0) return false
        if (rule.partyMask != NetRule.PARTY_BOTH) {
            if (thirdParty && rule.partyMask != NetRule.PARTY_THIRD) return false
            if (!thirdParty && rule.partyMask != NetRule.PARTY_FIRST) return false
        }
        if (rule.domains.isNotEmpty()) {
            var ok = false
            for (d in rule.domains) {
                if (pageHost == d || pageHost.endsWith(".$d")) { ok = true; break }
            }
            if (!ok) return false
        }
        return patternMatches(rule, url, host)
    }

    private fun patternMatches(rule: NetRule, url: String, host: String): Boolean {
        val p = rule.pattern
        if (rule.flags and NetRule.FLAG_REGEX != 0) {
            return try {
                Regex(p).containsMatchIn(url)
            } catch (e: Exception) {
                false
            }
        }
        if (rule.flags and NetRule.FLAG_HOST_ANCHOR != 0) {
            val pos = url.indexOf(host)
            if (pos < 0) return false
            val tail = url.substring(pos)
            if (!wildcardMatch(p, tail)) return false
            return if (rule.flags and NetRule.FLAG_ANCHOR_END != 0) {
                tail.endsWith(p.trimEnd('^'))
            } else true
        }
        if (rule.flags and NetRule.FLAG_ANCHOR_START != 0) {
            if (!wildcardMatch(p, url)) return false
        } else if (!wildcardMatch("*$p*", url)) {
            return false
        }
        return if (rule.flags and NetRule.FLAG_ANCHOR_END != 0) {
            url.endsWith(p.trimEnd('^'))
        } else true
    }

    /** EasyList '^' ayırıcısını ve '*' jokerini destekleyen yinelemesiz eşleştirici. */
    fun wildcardMatch(pattern: String, text: String): Boolean {
        var p = 0
        var t = 0
        var starP = -1
        var starT = 0
        while (t < text.length) {
            if (p < pattern.length) {
                val pc = pattern[p]
                if (pc == '*') { starP = p++; starT = t; continue }
                if (pc == '^') {
                    if (isSeparator(text[t])) { p++; t++; continue }
                } else if (pc == text[t]) { p++; t++; continue }
            }
            if (starP >= 0) { p = starP + 1; t = ++starT; continue }
            return false
        }
        while (p < pattern.length && pattern[p] == '*') p++
        if (p < pattern.length && pattern[p] == '^') p++
        return p == pattern.length
    }

    private fun isSeparator(c: Char): Boolean {
        if (c.isLetterOrDigit()) return false
        return when (c) {
            '_', '-', '.', '%' -> false
            else -> true
        }
    }

    // --------------------------------------------------------------- kozmetik

    /** Alan adı için öğe gizleme CSS'i. */
    fun cosmeticCss(host: String): String {
        if (!prefs.adblockEnabled || !prefs.cosmeticFiltering) return ""
        if (!loaded) return ""
        val selectors = StringBuilder()
        lock.read {
            var h = host.lowercase(Locale.ROOT)
            while (h.isNotEmpty()) {
                cosmetic[h]?.let { list ->
                    for (s in list) {
                        if (cosmeticExceptions.contains(s)) continue
                        selectors.append(s).append(',')
                    }
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
            for (s in genericCosmetic) {
                if (cosmeticExceptions.contains(s)) continue
                selectors.append(s).append(',')
            }
        }
        if (selectors.isEmpty()) return ""
        return selectors.dropLast(1).toString()
    }

    /** Engellenen istek CSS'i (gizlenen reklam alanları boş kalmasın). */
    fun injectionScript(host: String): String {
        val css = cosmeticCss(host)
        if (css.isEmpty()) return ""
        val escaped = css.replace("\\", "\\\\").replace("'", "\\'")
        return """
            (function(){
              try {
                var id='anka-shield-style';
                var s=document.getElementById(id);
                if(!s){ s=document.createElement('style'); s.id=id;
                        (document.head||document.documentElement).appendChild(s); }
                s.textContent='$escaped{display:none !important;}';
              } catch(e) {}
            })();
        """.trimIndent()
    }

    // ---------------------------------------------------------------- istatistik

    fun statsJson(): JSONObject = JSONObject().apply {
        put("enabled", prefs.adblockEnabled)
        put("loaded", loaded)
        put("backend", backend)
        put("networkRules", rules.size)
        put("cosmeticDomains", cosmetic.size)
        put("genericCosmetic", genericCosmetic.size)
        put("blocked", blockedCount.get() + prefs.blockedCounter)
        put("allowed", allowedCount.get())
        put("lists", JSONObject().apply {
            for ((k, v) in listStats) put(k, v)
        })
        put("nativeAvailable", NativeBridge.isNativeAvailable)
        put("nativeBackend", NativeBridge.backendName)
        put("error", loadError ?: JSONObject.NULL)
    }

    /** Oturum sayaçlarını kalıcı hale getirir. */
    fun persistCounters() {
        prefs.blockedCounter = prefs.blockedCounter + blockedCount.getAndSet(0)
    }

    fun resetCounters() {
        blockedCount.set(0)
        allowedCount.set(0)
        prefs.blockedCounter = 0
    }

    fun clearAllowlist() {
        lock.write { allowlistCache.clear() }
        prefs.adblockAllowlist = ""
    }

    fun addAllowlistEntry(host: String) {
        val clean = host.lowercase(Locale.ROOT).trim()
        if (clean.isEmpty()) return
        val current = prefs.adblockAllowlist.split(',', '\n').map { it.trim() }
            .filter { it.isNotEmpty() }.toMutableList()
        if (!current.contains(clean)) current.add(clean)
        prefs.adblockAllowlist = current.joinToString(",")
        lock.write { allowlistCache.add(clean) }
    }

    fun removeAllowlistEntry(host: String) {
        val clean = host.lowercase(Locale.ROOT).trim()
        val current = prefs.adblockAllowlist.split(',', '\n').map { it.trim() }
            .filter { it.isNotEmpty() && it != clean }
        prefs.adblockAllowlist = current.joinToString(",")
        lock.write { allowlistCache.remove(clean) }
    }

    /** Uzantı DNR kurallarını uygular (uzantı kurulunca/kaldırılınca çağrılır). */
    fun setExtensionRules(extensionRules: List<NetRule>) = lock.write {
        this.extensionRules = ArrayList(extensionRules)
        buildIndexes()
    }

    fun allowlist(): List<String> =
        prefs.adblockAllowlist.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
}
