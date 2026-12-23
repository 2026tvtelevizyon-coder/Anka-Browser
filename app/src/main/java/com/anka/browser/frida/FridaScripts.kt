package com.anka.browser.frida

import com.anka.browser.data.FridaScript

/**
 * Frida Laboratuvarı için yerleşik örnek script'ler.
 * Hepsi zararsız, tanılama amaçlıdır: kendi cihazınızda / kendi uygulamalarınızda
 * hata ayıklamak ve Frida API'sini öğrenmek için tasarlanmıştır.
 * DRM, oyun hilesi, güvenlik duvarı aşımı gibi kötüye kullanım script'leri içermez.
 */
object FridaScripts {
    val builtIn: List<FridaScript> = listOf(
        FridaScript(
            "fs-device", "Cihaz Bilgisi",
            "Platform, mimari ve Frida sürüm bilgilerini yazdırır.",
            """console.log('[Anka] Platform : ' + Process.platform);
console.log('[Anka] Mimari   : ' + Process.arch);
console.log('[Anka] PID      : ' + Process.id);
console.log('[Anka] Frida    : ' + Frida.version);
console.log('[Anka] İşlem adı: ' + Process.enumerateModules()[0].name);
""", builtIn = true
        ),
        FridaScript(
            "fs-modules", "Yüklenen Modüller",
            "İşlemdeki tüm paylaşılan kütüphaneleri (modülleri) listeler.",
            """var mods = Process.enumerateModules();
console.log('[Anka] ' + mods.length + ' modül bulundu:');
mods.forEach(function (m) {
  console.log('  ' + m.name + '  @ ' + m.base + '  (' + m.size + ' bayt)  ' + m.path);
});
""", builtIn = true
        ),
        FridaScript(
            "fs-log", "Logcat Köprüsü (__android_log_print)",
            "libc üzerinden log yazan çağrıları dinleyerek logcat akışını görür.",
            """var libc = Module.findBaseAddress('libc.so');
var fn = Module.findExportByName('libc.so', '__android_log_print');
if (!fn) { console.log('[Anka] __android_log_print bulunamadı.'); }
else {
  Interceptor.attach(fn, {
    onEnter: function (args) {
      try {
        var fmt = Memory.readUtf8String(args[2]);
        var msg = Memory.readUtf8String(args[3]);
        console.log('[logcat ' + args[0].toInt32() + '] ' + fmt + ' => ' + msg);
      } catch (e) { /* bazı çağrılarda varyadik argümanlar okunamaz */ }
    }
  });
  console.log('[Anka] __android_log_print izleniyor...');
}
""", builtIn = true
        ),
        FridaScript(
            "fs-threads", "Açık İş Parçacıkları",
            "İşlemdeki tüm thread'leri (id + durum) listeler.",
            """Process.enumerateThreads().forEach(function (t) {
  console.log('[Anka] thread id=' + t.id + '  state=' + t.state + '  start=' + t.start);
});
""", builtIn = true
        ),
        FridaScript(
            "fs-java-classes", "Yüklü Java Sınıfları (filtreli)",
            "Kendi uygulamanızın paketindeki yüklü Java sınıflarını sayar. Paketi değiştirin.",
            """if (typeof Java === 'undefined') { console.log('[Anka] Java köprüsü yok (Frida 16 kullanılmalıdır).'); }
else {
  Java.perform(function () {
    var target = 'com.anka.browser';
    var count = 0;
    Java.enumerateLoadedClasses({
      onMatch: function (cls) { if (cls.indexOf(target) === 0) count++; },
      onComplete: function () { console.log('[Anka] ' + target + ' altında ' + count + ' yüklü sınıf.'); }
    });
  });
}
""", builtIn = true
        ),
        FridaScript(
            "fs-own-hello", "Kendi Süreci: Merhaba",
            "Çalıştırıldığı sürece zararsız bir selamlama yazar.",
            """console.log('');
console.log('  █████╗ ███╗   ██╗██╗  ██╗ █████╗');
console.log('  ██╔══██╗████╗  ██║██║ ██╔╝██╔══██╗');
console.log('  ███████║██╔██╗ ██║█████╔╝ ███████║');
console.log('  ██╔══██║██║╚██╗██║██╔═██╗ ██╔══██║');
console.log('  ██║  ██║██║ ╚████║██║  ██╗██║  ██║');
console.log('  ╚═╝  ╚═╝╚═╝  ╚═══╝╚═╝  ╚═╝╚═╝  ╚═╝');
console.log('');
console.log('[Anka] Frida Lab hazır. Sadece kendi cihazınızda / izniniz olan');
console.log('[Anka] uygulamalar üzerinde test yapın.');
""", builtIn = true
        )
    )
}
