package java.lang.invoke;

/** ANKA derleme yardımcısı: android.jar'da bulunmayan Java 8 lambda metasını üretir. */
public final class LambdaMetafactory {
    public static CallSite metafactory(MethodHandles.Lookup caller, String invokedName,
            MethodType invokedType, MethodType samMethodType, MethodHandle implMethod,
            MethodType instantiatedMethodType) throws LambdaConversionException {
        throw new LambdaConversionException("ANKA derleme yığını sahte sınıfı");
    }

    public static CallSite altMetafactory(MethodHandles.Lookup caller, String invokedName,
            MethodType invokedType, Object... args) throws LambdaConversionException {
        throw new LambdaConversionException("ANKA derleme yığını sahte sınıfı");
    }

    public static CallSite metafactory(MethodHandles.Lookup caller, String invokedName,
            MethodType invokedType, MethodType samMethodType, MethodHandle implMethod,
            MethodType instantiatedMethodType, Object[] markers) throws LambdaConversionException {
        throw new LambdaConversionException("ANKA derleme yığını sahte sınıfı");
    }
}
