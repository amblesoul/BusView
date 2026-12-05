package com.infobus.live;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import com.infobus.live.logic.Config;
import java.util.List;

/**
 * The small translucent live map shown in every game (top-right): the routes on your map, their live buses,
 * refreshed every 5 s. Self-contained — it starts and stops with its window attachment.
 */
public final class LiveMap extends FrameLayout implements Live.Listener {
    private final MapView map;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { Live.refresh(false); onUpdate(); handler.postDelayed(this, Config.liveRefreshMs()); }
    };

    public LiveMap(Context c) {
        super(c);
        map = new MapView(c);
        map.interactive = false;
        map.attributionText = "© Esri · OSM";
        addView(map, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // see-through frame: the game stays visible underneath, the tiles read as a soft overlay
        setBackground(Ui.rounded(Ui.withAlpha(Theme.get().surface, 0.22f), 16));
        setElevation(Ui.dp(2));
        setClipToOutline(true);
        setAlpha(0.72f);
    }

    public static FrameLayout.LayoutParams params(int topPx) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(124), Ui.dp(124), Gravity.TOP | Gravity.END);
        lp.topMargin = topPx;
        lp.rightMargin = Ui.dp(14);
        return lp;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Live.addListener(this);
        Live.refresh(true);
        onUpdate();
        handler.postDelayed(tick, Config.liveRefreshMs());
    }

    @Override protected void onDetachedFromWindow() {
        Live.removeListener(this);
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override public void onUpdate() {
        List<Model.Route> routes = Live.watchedRoutes();
        map.setRoutes(routes);
        Model.Bus focus = null;
        for (Model.Route r : routes) { List<Model.Bus> l = Live.busesFor(r.id); if (!l.isEmpty()) { focus = l.get(0); break; } }
        Location me = Loc.last(getContext());
        if (focus != null) map.setCenter(focus.lat, focus.lon, 1L << Config.stopDotsZoom());
        else if (me != null) map.setCenter(me.getLatitude(), me.getLongitude(), 1L << 14);
        else if (App.state.city != null && App.state.city.located) map.setCenter(App.state.city.lat, App.state.city.lon, 1L << App.state.city.zoom);
        if (me != null) map.setUserLocation(me.getLatitude(), me.getLongitude());
        for (Model.Route r : routes) map.updateRoute(r.id, Live.busesFor(r.id));
    }
}
