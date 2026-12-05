package com.infobus.live.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Is this bus coming to me? Pure geometry, testable on the JVM.
 * Direction of travel is taken from the server's "reverse" flag when a prediction exists; otherwise from the
 * bus heading compared with the direction of travel through its nearest stop on each platform list. When neither is
 * reliable (stationary at a terminus, heading across the line) the result is marked uncertain instead of guessing.
 * "Your stop" is always a stop on the bus's own path — never the opposite platform — and stops are counted
 * along that path only.
 */
public final class Arrivals {
    private Arrivals() {}

    public static final class Stop {
        public String id = "", name = "";
        public double lat, lon;
        public boolean forward = true;
        public Stop() {}
        public Stop(String id, String name, double lat, double lon, boolean forward) { this.id = id; this.name = name; this.lat = lat; this.lon = lon; this.forward = forward; }
    }

    public static final class Bus {
        public String imei = "";
        public double lat, lon, speedKmh;
        public float heading;
        public Bus() {}
        public Bus(double lat, double lon, float heading, double speedKmh) { this.lat = lat; this.lon = lon; this.heading = heading; this.speedKmh = speedKmh; }
    }

    public static final class Info {
        public List<Stop> dir;
        public Stop yourStop;
        public int busIdx = -1, stopsAway;
        public int etaSec;
        public boolean passed, uncertain;
    }

    public static int nearestIndex(List<Stop> dir, double lat, double lon) {
        int best = -1; double bd = Double.MAX_VALUE;
        if (dir == null) return -1;
        for (int i = 0; i < dir.size(); i++) {
            double d = dist(lat, lon, dir.get(i).lat, dir.get(i).lon);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    public static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2), x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return Math.toDegrees(Math.atan2(y, x));
    }

    /** cos of the angle between the bus heading and the direction of travel through its nearest stop; 2 = no data. */
    private static double alignment(List<Stop> dir, Bus bus) {
        int i = nearestIndex(dir, bus.lat, bus.lon);
        if (i < 0 || dir.size() < 2) return 2;
        int from = i > 0 ? i - 1 : i, to = i + 1 < dir.size() ? i + 1 : i;
        if (from == to) return 2;
        double b = bearing(dir.get(from).lat, dir.get(from).lon, dir.get(to).lat, dir.get(to).lon);
        return Math.cos(Math.toRadians(bus.heading - b));
    }

    private static double nearestDist(List<Stop> dir, Bus bus) {
        int i = nearestIndex(dir, bus.lat, bus.lon);
        return i < 0 ? Double.MAX_VALUE : dist(bus.lat, bus.lon, dir.get(i).lat, dir.get(i).lon);
    }

    /** Forward or backward list — whichever the bus travels along — or null when it cannot be told. */
    public static List<Stop> directionOf(List<Stop> fwd, List<Stop> bwd, Bus bus, Boolean reverseHint) {
        if (reverseHint != null) return reverseHint ? bwd : fwd;
        if (fwd.isEmpty()) return bwd;
        if (bwd.isEmpty()) return fwd;
        if (bus.speedKmh < 2) return null;   // a stationary bus has no heading to read
        double af = alignment(fwd, bus), ab = alignment(bwd, bus);
        if (af == 2 || ab == 2) return af == 2 ? bwd : fwd;
        if (Math.abs(af - ab) < 0.35 || Math.max(af, ab) < 0.3) return null;   // ambiguous or heading across the line
        return af >= ab ? fwd : bwd;
    }

    public static Info evaluate(List<Stop> fwd, List<Stop> bwd, Bus bus, double userLat, double userLon, Boolean reverseHint) {
        Info f = new Info();
        f.dir = directionOf(fwd, bwd, bus, reverseHint);
        if (f.dir == null) {
            f.uncertain = true;
            // best effort: the list whose stops are closest, so the UI can still show something, flagged as uncertain
            f.dir = nearestDist(fwd, bus) <= nearestDist(bwd, bus) ? fwd : bwd;
            f.busIdx = nearestIndex(f.dir, bus.lat, bus.lon);
            int ui = nearestIndex(f.dir, userLat, userLon);
            if (ui >= 0) f.yourStop = f.dir.get(ui);
            f.stopsAway = (f.busIdx >= 0 && ui >= 0) ? ui - f.busIdx : 0;
            f.passed = f.stopsAway <= 0;
            return f;
        }
        f.busIdx = nearestIndex(f.dir, bus.lat, bus.lon);
        int ui = nearestIndex(f.dir, userLat, userLon);
        if (f.busIdx < 0 || ui < 0) { f.passed = true; return f; }
        f.yourStop = f.dir.get(ui);
        f.stopsAway = ui - f.busIdx;
        f.passed = f.stopsAway <= 0;
        f.etaSec = f.passed ? 0 : eta(f.dir, f.busIdx, ui, bus.speedKmh);
        return f;
    }

    /** Seconds to cover the stop chain from→to: chain distance at the bus speed (min 12 km/h) + 20 s per stop. */
    public static int eta(List<Stop> dir, int from, int to, double speedKmh) {
        if (to <= from) return 0;
        double m = 0;
        for (int i = from; i < to; i++) m += dist(dir.get(i).lat, dir.get(i).lon, dir.get(i + 1).lat, dir.get(i + 1).lon);
        double v = Math.max(12, speedKmh) / 3.6;
        return (int) (m / v + Math.max(0, to - from - 1) * 20);
    }

    public static double dist(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371000, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
