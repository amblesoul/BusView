package com.infobus.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import com.infobus.live.logic.Config;
import java.util.Set;

/** Shared live bus feed for the maps: favorites + recent (+ pinned) routes, refreshed periodically. Offline buses are dropped. */
public final class Live {
    public interface Listener { void onUpdate(); }

    private static final Map<Integer, List<Model.Bus>> buses = new HashMap<>();
    private static final Map<Integer, Long> stamps = new HashMap<>();
    private static final List<Integer> watching = new ArrayList<>();
    private static final List<Listener> listeners = new ArrayList<>();
    private static long staleMs() { return Math.max(2500L, Config.liveRefreshMs() - 500L); }

    private Live() {}

    public static List<Integer> watching() { return watching; }

    public static void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public static void removeListener(Listener l) { listeners.remove(l); }

    /** The map shows exactly the selected routes (tapped in All Buses / Recent, or eye-on in Favorites). */
    public static void recompute() {
        watching.clear();
        for (Integer id : App.store.selected()) if (App.state.routeById.containsKey(id) && watching.size() < 20) watching.add(id);
    }

    public static List<Model.Route> watchedRoutes() {
        List<Model.Route> out = new ArrayList<>();
        for (int i = 0; i < watching.size(); i++) { Model.Route r = App.state.routeById.get(watching.get(i)); if (r != null) out.add(r); }
        return out;
    }

    public static List<Model.Bus> busesFor(int routeId) {
        List<Model.Bus> l = buses.get(routeId);
        return l != null ? l : Collections.<Model.Bus>emptyList();
    }

    public static void forget(int routeId) { buses.remove(routeId); stamps.remove(routeId); }

    /** Fetches buses for every watched route that is stale; listeners are notified after each route. */
    public static void refresh(boolean force) {
        if (App.state.city == null) return;
        final int cid = App.state.city.id;
        long now = System.currentTimeMillis();
        for (int i = 0; i < watching.size(); i++) {
            final int rid = watching.get(i);
            Long st = stamps.get(rid);
            if (!force && st != null && now - st < staleMs()) continue;
            stamps.put(rid, now);
            Api.buses(cid, rid, new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (err != null || res == null) return;
                    List<Model.Bus> list = Widgets.live(Model.buses(res));
                    Health.observe(list);
                    buses.put(rid, list);
                    for (int j = 0; j < listeners.size(); j++) listeners.get(j).onUpdate();
                }
            });
        }
    }
}
