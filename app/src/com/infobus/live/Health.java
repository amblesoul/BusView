package com.infobus.live;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.infobus.live.logic.Config;

/**
 * Tracks how long each bus has been off its route line or silent. A bus that is off-route for OFF_ROUTE_MIN
 * minutes, whose server timestamp hasn't changed for OFF_ROUTE_MIN minutes (no GPS update), or that hasn't
 * moved for NO_MOVE_MIN minutes is treated as "might be offline": drawn grey on the map and explained in the
 * bus card. All durations are measured on the device clock — server timestamps are only compared with themselves.
 */
public final class Health {
    public static final int NO_MOVE_MIN = 10;
    private static int offRouteMin() { return Config.offRouteMin(); }
    private static final double OFF_ROUTE_M = 80, MOVED_M = 15;

    private static final class State {
        long offRouteSince, lastMovedAt, serverChangedAt, lastServerTs;
        double lat, lon;
        boolean hasPos;
    }

    private static final Map<Long, State> states = new HashMap<>();

    private Health() {}

    /** Feed every live update here (main thread). */
    public static void observe(List<Model.Bus> buses) {
        long now = System.currentTimeMillis();
        for (Model.Bus b : buses) {
            State s = states.get(b.id);
            if (s == null) { s = new State(); states.put(b.id, s); }
            Model.Route r = App.state.routeById.get(b.routeId);
            double off = r == null ? 0 : Model.distToRoute(r, b.lat, b.lon);
            if (off > OFF_ROUTE_M) { if (s.offRouteSince == 0) s.offRouteSince = now; }
            else s.offRouteSince = 0;
            if (!s.hasPos) { s.hasPos = true; s.lastMovedAt = now; }
            else if (Model.dist(s.lat, s.lon, b.lat, b.lon) > MOVED_M) s.lastMovedAt = now;
            s.lat = b.lat; s.lon = b.lon;
            if (b.updatedAtMs != 0 && b.updatedAtMs != s.lastServerTs) { s.lastServerTs = b.updatedAtMs; s.serverChangedAt = now; }
            else if (s.serverChangedAt == 0) s.serverChangedAt = now;
        }
    }

    /** Why this bus looks offline, or null when it looks healthy. */
    public static String staleReason(Model.Bus b) {
        long now = System.currentTimeMillis();
        State s = states.get(b.id);
        if (s == null) return null;
        if (s.offRouteSince > 0 && now - s.offRouteSince >= offRouteMin() * 60000L) {
            return "off its route for " + Math.round((now - s.offRouteSince) / 60000.0) + " min";
        }
        if (now - s.serverChangedAt >= offRouteMin() * 60000L) {
            return "no GPS update for " + Math.round((now - s.serverChangedAt) / 60000.0) + " min";
        }
        if (now - s.lastMovedAt >= NO_MOVE_MIN * 60000L) {
            return "no movement for " + Math.round((now - s.lastMovedAt) / 60000.0) + " min";
        }
        return null;
    }

    public static boolean isStale(Model.Bus b) { return staleReason(b) != null; }

    public static void clear() { states.clear(); }
}
