package com.infobus.live;

import java.util.List;

/**
 * Geometry-based "is this bus coming to me?" — independent of the prediction API.
 * For each bus: which direction (forward/backward stop list) it travels along, inferred from its
 * heading; the stop nearest to the user in that direction; and how many stops lie between them.
 */
final class Arrivals {
    private Arrivals() {}

    static final class Info {
        List<Model.Station> dir;
        Model.Station yourStop;
        int busIdx = -1, stopsAway;
        int etaSec;          // seconds until the bus reaches your stop (0 if it already passed)
        boolean passed;
    }

    static int nearestIndex(List<Model.Station> dir, double lat, double lon) {
        int best = -1; double bd = Double.MAX_VALUE;
        if (dir == null) return -1;
        for (int i = 0; i < dir.size(); i++) {
            Model.Station s = dir.get(i);
            if (s.lat == 0 && s.lon == 0) continue;
            double d = Model.dist(lat, lon, s.lat, s.lon);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2), x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return Math.toDegrees(Math.atan2(y, x));
    }

    /** cos(angle) between the bus heading and the route direction at its nearest stop; higher = better fit. */
    private static double alignment(List<Model.Station> dir, Model.Bus bus) {
        int i = nearestIndex(dir, bus.lat, bus.lon);
        if (i < 0 || dir.size() < 2) return -2;
        int j = i + 1 < dir.size() ? i + 1 : i - 1;
        double b = bearing(dir.get(i).lat, dir.get(i).lon, dir.get(j).lat, dir.get(j).lon);
        return Math.cos(Math.toRadians(bus.direction - b));
    }

    private static double nearestDist(List<Model.Station> dir, Model.Bus bus) {
        int i = nearestIndex(dir, bus.lat, bus.lon);
        return i < 0 ? Double.MAX_VALUE : Model.dist(bus.lat, bus.lon, dir.get(i).lat, dir.get(i).lon);
    }

    /** Forward or backward stop list — whichever the bus is travelling along. */
    static List<Model.Station> directionOf(List<Model.Station> fwd, List<Model.Station> bwd, Model.Bus bus) {
        if (fwd.isEmpty()) return bwd;
        if (bwd.isEmpty()) return fwd;
        if (bus.speed < 2) return nearestDist(fwd, bus) <= nearestDist(bwd, bus) ? fwd : bwd;
        return alignment(fwd, bus) >= alignment(bwd, bus) ? fwd : bwd;
    }

    static Info evaluate(List<Model.Station> fwd, List<Model.Station> bwd, Model.Bus bus, double userLat, double userLon) {
        Info f = new Info();
        f.dir = directionOf(fwd, bwd, bus);
        f.busIdx = nearestIndex(f.dir, bus.lat, bus.lon);
        int ui = nearestIndex(f.dir, userLat, userLon);
        if (f.busIdx < 0 || ui < 0) { f.passed = true; return f; }
        f.yourStop = f.dir.get(ui);
        f.stopsAway = ui - f.busIdx;
        f.passed = f.stopsAway <= 0;
        f.etaSec = f.passed ? 0 : eta(f.dir, f.busIdx, ui, bus.speed);
        return f;
    }

    /** Seconds to cover the stop chain from→to: chain distance at the bus speed (min 12 km/h) + 20 s per stop. */
    static int eta(List<Model.Station> dir, int from, int to, double speedKmh) {
        if (to <= from) return 0;
        double m = 0;
        for (int i = from; i < to; i++) m += Model.dist(dir.get(i).lat, dir.get(i).lon, dir.get(i + 1).lat, dir.get(i + 1).lon);
        double v = Math.max(12, speedKmh) / 3.6;
        return (int) (m / v + Math.max(0, to - from - 1) * 20);
    }
}
