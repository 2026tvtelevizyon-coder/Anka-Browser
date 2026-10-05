/*
 * ANKA Browser (GeckoView) — sürüm uyumluluk yardımcıları
 *
 * GeckoView API'si sürümden sürüme değişebildiği için, sürümler arasında
 * adı/yeri değişen çağrılar burada yansıma (reflection) ile yapılır. Böylece
 * uygulama farklı GeckoView sürümleriyle de derlenip çalışabilir; çağrı
 * desteklenmiyorsa sessizce yok sayılır ve uygulama çalışmaya devam eder.
 */
package com.anka.gecko;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class GeckoCompat {

    private static final String TAG = "AnkaGeckoCompat";

    private GeckoCompat() { }

    /** Alıcı üzerinde verilen adlı metodu çağırır (varsa). */
    public static Object call(Object target, String name, Object... args) {
        if (target == null) return null;
        Class<?> cls = target.getClass();
        while (cls != null) {
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
                try {
                    m.setAccessible(true);
                    return m.invoke(target, args);
                } catch (Throwable ignored) { }
            }
            cls = cls.getSuperclass();
        }
        return null;
    }

    /** Statik metot çağrısı. */
    public static Object callStatic(Class<?> cls, String name, Object... args) {
        for (Method m : cls.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            try {
                m.setAccessible(true);
                return m.invoke(null, args);
            } catch (Throwable ignored) { }
        }
        return null;
    }

    /** Nesne alanını okur (yoksa null). */
    public static Object field(Object target, String name) {
        if (target == null) return null;
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (Throwable ignored) { }
            cls = cls.getSuperclass();
        }
        return null;
    }

    public static String string(Object target, String name) {
        Object value = field(target, name);
        return value == null ? "" : String.valueOf(value);
    }

    public static boolean bool(Object target, String name, boolean def) {
        Object value = field(target, name);
        return value instanceof Boolean ? (Boolean) value : def;
    }

    public static int integer(Object target, String name, int def) {
        Object value = field(target, name);
        return value instanceof Integer ? (Integer) value : def;
    }

    /** Sınıf yolundan sabit alan değeri okur (ör. AUTOPLAY_DEFAULT_ALLOWED). */
    public static Object constant(String className, String fieldName) {
        try {
            Class<?> cls = Class.forName(className);
            Field f = cls.getField(fieldName);
            return f.get(null);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Yansıma ile sınıf yükler (yoksa null). */
    public static Class<?> type(String className) {
        try {
            return Class.forName(className);
        } catch (Throwable e) {
            Log.d(TAG, "sınıf yok: " + className);
            return null;
        }
    }

    /**
     * GeckoResult sonucunu dinler. GeckoResult tipi derleme zamanında bilinir ama
     * yansımayla üretilen sonuçlarda jenerik tür kaybolduğu için geri çağrılar
     * dinamik vekil (proxy) ile bağlanır.
     *
     * @param callback (değer, hata) — hata yoksa ikinci parametre null olur
     */
    public static void accept(Object geckoResult, java.util.function.BiConsumer<Object, Throwable> callback) {
        Class<?> consumerType = type("org.mozilla.geckoview.GeckoResult$Consumer");
        if (geckoResult == null || consumerType == null) {
            callback.accept(null, new IllegalStateException("GeckoResult yok"));
            return;
        }
        Object consumer = Proxy.newProxyInstance(GeckoCompat.class.getClassLoader(),
                new Class<?>[]{consumerType}, (proxy, method, args) -> {
                    if ("accept".equals(method.getName()) && args != null && args.length == 1) {
                        callback.accept(args[0], null);
                    }
                    return null;
                });
        Object accepted = call(geckoResult, "accept", consumer);
        if (accepted == null) {
            Class<?> exceptionType = type("org.mozilla.geckoview.GeckoResult$OnException");
            Object onException = exceptionType == null ? null
                    : Proxy.newProxyInstance(GeckoCompat.class.getClassLoader(),
                    new Class<?>[]{exceptionType}, (proxy, method, args) -> {
                        if (args != null && args.length == 1 && args[0] instanceof Throwable) {
                            callback.accept(null, (Throwable) args[0]);
                        }
                        return null;
                    });
            call(geckoResult, "accept", consumer, onException);
        }
    }

    /** Arayüz için dinamik vekil üretir (GeckoView arayüzlerini uygulamak için). */
    public static Object proxy(String interfaceName, java.lang.reflect.InvocationHandler handler) {
        Class<?> type = type(interfaceName);
        if (type == null) return null;
        return Proxy.newProxyInstance(GeckoCompat.class.getClassLoader(),
                new Class<?>[]{type}, handler);
    }

    /** Nesnenin bir sınıfın örneği olup olmadığı. */
    public static boolean isType(Object o, String className) {
        Class<?> cls = type(className);
        return cls != null && o != null && cls.isInstance(o);
    }
}
