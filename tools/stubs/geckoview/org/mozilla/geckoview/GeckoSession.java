package org.mozilla.geckoview;
import android.content.Context;
import android.net.Uri;
public class GeckoSession {
    public static class SessionState { }

    public GeckoSession() { }
    public GeckoSession(GeckoSessionSettings settings) { }
    public void open(GeckoRuntime runtime) { }
    public void close() { }
    public void loadUri(String uri) { }
    public void reload() { }
    public void goBack() { }
    public void goForward() { }
    public void stop() { }
    public GeckoSessionSettings getSettings() { return new GeckoSessionSettings(); }

    public interface ProgressDelegate {
        void onPageStart(GeckoSession session);
        void onPageStop(GeckoSession session, boolean success);
        void onProgressChange(GeckoSession session, int progress);
    }

    public interface ContentDelegate {
        void onTitleChange(GeckoSession session, String title);
        void onExternalResponse(GeckoSession session, WebResponse response);
        void onCrash(GeckoSession session);
        void onLongPress(GeckoSession session, int screenX, int screenY);
    }

    public interface NavigationDelegate {
        class LoadRequest { public final String uri = ""; }
        void onLocationChange(GeckoSession session, String url);
        void onCanGoBack(GeckoSession session, boolean canGoBack);
        void onCanGoForward(GeckoSession session, boolean canGoForward);
        GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri);
        GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession session, LoadRequest request);
    }

    public interface PromptDelegate {
        class PromptResponse { }
        class BasePrompt {
            public PromptResponse dismiss() { return new PromptResponse(); }
        }
        class AlertPrompt extends BasePrompt {
            public String title = "";
            public String message = "";
        }
        class ButtonPrompt extends BasePrompt {
            public String title = "";
            public String message = "";
        }
        class TextPrompt extends BasePrompt {
            public String title = "";
            public String message = "";
            public String defaultValue = "";
            public PromptResponse confirm(String text) { return new PromptResponse(); }
        }
        class FilePrompt extends BasePrompt {
            public PromptResponse confirm(GeckoSession session, Context context, Uri uri) {
                return new PromptResponse();
            }
        }
        GeckoResult<PromptResponse> onAlertPrompt(GeckoSession session, AlertPrompt prompt);
        GeckoResult<PromptResponse> onButtonPrompt(GeckoSession session, ButtonPrompt prompt);
        GeckoResult<PromptResponse> onTextPrompt(GeckoSession session, TextPrompt prompt);
        GeckoResult<PromptResponse> onFilePrompt(GeckoSession session, FilePrompt prompt);
    }

    public interface PermissionDelegate {
        class ContentPermission {
            public final String uri = "";
            public final String permission = "";
        }
        class Permission {
            public static final int ALLOW = 1;
            public static final int DENY = 0;
        }
        GeckoResult<Permission> onContentPermissionRequest(GeckoSession session,
                ContentPermission permission);
    }

    public void setProgressDelegate(ProgressDelegate delegate) { }
    public void setContentDelegate(ContentDelegate delegate) { }
    public void setNavigationDelegate(NavigationDelegate delegate) { }
    public void setPromptDelegate(PromptDelegate delegate) { }
    public void setPermissionDelegate(PermissionDelegate delegate) { }
}
