package com.infobus.live;

import android.content.Context;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Base for the pages inside the swipe pager: a scrolling column of content. */
public abstract class Screen extends FrameLayout {
    public interface Host {
        void showPage(int index);
        void openRoute(int routeId, int stationId);
        void toast(String text);
        void lockPager(boolean locked);
        /** Selection changed (routes added/removed from the map): refresh the live feed immediately. */
        void selectionChanged();
    }

    protected Host host;
    protected final LinearLayout content;
    protected final ScrollView scroll;

    public Screen(Context c) {
        super(c);
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        content = Ui.col(c);
        content.setLayoutParams(new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroll.addView(content);
        addView(scroll);
    }

    public void setHost(Host h) { host = h; }

    /** Called when the page becomes the visible tab. */
    public abstract void onShow();

    /** Called when the page is swiped away. */
    public void onHide() {}

    /** Called by the periodic timer while this page is visible. */
    public void refresh() {}

    protected int dp(float v) { return Ui.dp(v); }
}
