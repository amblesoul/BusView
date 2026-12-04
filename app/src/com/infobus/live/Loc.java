package com.infobus.live;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import java.util.List;

/** Device location + "which stop is nearest" helpers. */
public final class Loc {
    private Loc() {}

    public static boolean granted(Context c) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static void request(Activity a) {
        if (Build.VERSION.SDK_INT >= 23) a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 10);
    }

    /** Best last known location, or null. */
    public static Location last(Context c) {
        if (!granted(c)) return null;
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String p : lm.getProviders(true)) {
            Location l = null;
            try { l = lm.getLastKnownLocation(p); } catch (Exception ignore) {}
            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
        }
        return best;
    }

    public static Model.Station nearest(List<Model.Station> stops, double lat, double lon) {
        Model.Station best = null;
        double bd = Double.MAX_VALUE;
        if (stops == null) return null;
        for (int i = 0; i < stops.size(); i++) {
            Model.Station s = stops.get(i);
            if (s.lat == 0 && s.lon == 0) continue;
            double d = Model.dist(lat, lon, s.lat, s.lon);
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** The stop where the user can catch the bus: nearest to them, or the first stop without location. */
    public static Model.Station pickStop(Context c, List<Model.Station> stops) {
        if (stops == null || stops.isEmpty()) return null;
        Location l = last(c);
        Model.Station n = l != null ? nearest(stops, l.getLatitude(), l.getLongitude()) : null;
        if (n != null) return n;
        for (int i = 0; i < stops.size(); i++) if (stops.get(i).forward) return stops.get(i);
        return stops.get(0);
    }

    /** Name of the stop a bus is currently at (nearest stop on the route). */
    public static String busAt(List<Model.Station> stops, Model.Bus b) {
        Model.Station s = nearest(stops, b.lat, b.lon);
        return s == null ? "" : s.displayName();
    }

    public interface Update { void onLocation(double lat, double lon); }

    private static LocationListener listener;
    private static Update callback;
    private static Object activityRef;

    /** Starts continuous updates (GPS + network) while the activity is in the foreground. */
    public static void start(final Activity a, final Update cb) {
        activityRef = a; callback = cb;
        if (!granted(a)) { request(a); return; }
        LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        stop();
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location l) { if (callback != null) callback.onLocation(l.getLatitude(), l.getLongitude()); }
            @Override public void onStatusChanged(String p, int s, Bundle e) {}
            @Override public void onProviderEnabled(String p) {}
            @Override public void onProviderDisabled(String p) {}
        };
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 10f, listener);
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 15f, listener);
        } catch (Exception ignore) {}
        Location l = last(a);
        if (l != null && callback != null) callback.onLocation(l.getLatitude(), l.getLongitude());
    }

    public static void stop() {
        if (listener != null && activityRef instanceof Activity) {
            LocationManager lm = (LocationManager) ((Activity) activityRef).getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) try { lm.removeUpdates(listener); } catch (Exception ignore) {}
        }
        listener = null;
    }

    /** Call after the permission result; starts updates if granted. */
    public static void onPermissionResult(Activity a, boolean grantedNow) {
        if (grantedNow && callback != null) start(a, callback);
    }

    public static String meters(double m) {
        if (m < 1000) return Math.round(m / 10.0) * 10 + " m";
        return String.format(java.util.Locale.getDefault(), "%.1f km", m / 1000.0);
    }
}
