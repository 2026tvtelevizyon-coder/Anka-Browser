package org.mozilla.geckoview;
import android.content.Context;
import android.widget.FrameLayout;
public class GeckoView extends FrameLayout {
    public GeckoView(Context context) { super(context); }
    public void setSession(GeckoSession session) { }
    public GeckoSession getSession() { return null; }
    public void releaseSession() { }
}
