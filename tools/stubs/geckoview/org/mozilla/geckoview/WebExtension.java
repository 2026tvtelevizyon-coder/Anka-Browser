package org.mozilla.geckoview;
import java.util.List;
public class WebExtension {
    public static class MetaData {
        public String id = "";
        public String name = "";
        public String version = "";
        public String description = "";
        public String creatorName = "";
        public boolean enabled = true;
        public String baseUrl = "";
        public String optionsPageUrl = "";
        public List<String> permissions;
    }
    public MetaData metaData = new MetaData();
    public GeckoResult<Void> setEnabled(boolean enabled) { return new GeckoResult<Void>(); }
}
