package org.mozilla.geckoview;
public class GeckoRuntimeSettings {
    public static final int AUTOPLAY_DEFAULT_ALLOWED = 1;
    public static final int AUTOPLAY_DEFAULT_BLOCKED_ALL = 0;
    public static class Builder {
        public Builder consoleOutput(boolean enabled) { return this; }
        public Builder remoteDebuggingEnabled(boolean enabled) { return this; }
        public Builder aboutConfigEnabled(boolean enabled) { return this; }
        public Builder javaScriptEnabled(boolean enabled) { return this; }
        public Builder autoplayDefault(int mode) { return this; }
        public GeckoRuntimeSettings build() { return new GeckoRuntimeSettings(); }
    }
    public void setJavaScriptEnabled(boolean enabled) { }
    public void setAutoplayDefault(int mode) { }
    public void setAboutConfigEnabled(boolean enabled) { }
}
