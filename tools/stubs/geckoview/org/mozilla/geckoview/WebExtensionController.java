package org.mozilla.geckoview;
import java.util.List;
public class WebExtensionController {
    public interface PromptDelegate {
        GeckoResult<AllowOrDeny> onInstallPrompt(WebExtension extension);
    }
    public GeckoResult<List<WebExtension>> list() { return new GeckoResult<List<WebExtension>>(); }
    public GeckoResult<WebExtension> install(String uri) { return new GeckoResult<WebExtension>(); }
    public GeckoResult<Void> uninstall(WebExtension extension) { return new GeckoResult<Void>(); }
    public void setPromptDelegate(PromptDelegate delegate) { }
}
