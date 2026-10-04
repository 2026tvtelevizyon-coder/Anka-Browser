package org.mozilla.geckoview;
public class GeckoResult<T> {
    public interface Consumer<T> { void accept(T value); }
    public interface OnException<E extends Throwable> { void accept(E error); }
    public static <T> GeckoResult<T> fromValue(T value) { return new GeckoResult<T>(); }
    public void complete(T value) { }
    public void accept(Consumer<T> consumer) { }
    public void accept(Consumer<T> consumer, OnException<Throwable> exceptionConsumer) { }
}
