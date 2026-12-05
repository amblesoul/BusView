package com.infobus.live;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import com.infobus.live.logic.Config;
import com.infobus.live.logic.Crypto;
import com.infobus.live.logic.FriendList;
import com.infobus.live.logic.Pairing;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKey;

/**
 * Broadcasts this phone's location to paired friends while the app is in the foreground or background.
 * Visible at all times through an ongoing notification with a Stop action; stopping never touches the
 * phone's location permission and never hides the user's own location on their own map.
 */
public final class ShareService extends Service implements LocationListener {
    private static final String CHANNEL = "sharing";
    private static final int ID = 10;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private Location last;
    private long lastUploadAt, lastWhoamiAt, movedAt;
    private long viewerSeen;
    private static boolean running;
    private long backoffUntil;

    public static boolean running() { return running; }

    /** Starts sharing when enabled, there is someone to share with, and location is allowed in the background. */
    public static void sync(Context c) {
        FriendsStore st = FriendsStore.get();
        boolean should = Config.friends() && st.sharingEnabled() && !FriendsStore.pausedThisLaunch() && !st.friends().isEmpty() && hasPermission(c);
        Intent i = new Intent(c, ShareService.class);
        if (should && !running) {
            try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); } catch (Exception ignore) {}
        } else if (!should && running) c.stopService(i);
    }

    /** Fine location plus (Android 10+) background location, so sharing continues with the screen off. */
    public static boolean hasPermission(Context c) {
        if (c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return false;
        if (Build.VERSION.SDK_INT >= 29) return c.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        return true;
    }

    /** "Stop sharing" from the notification or banner: sharing is switched off (one tap on the switch turns it back on). */
    public static void stopSharing(Context c, boolean unused) {
        FriendsStore.get().setSharingEnabled(false);
        uploadPaused();
        c.stopService(new Intent(c, ShareService.class));
        if (MainActivity.instance != null) MainActivity.instance.refreshSharingBanner();
    }

    /** Tells friends "sharing paused" so nobody sees a stale place as if it were live. Best effort. */
    static void uploadPaused() {
        FriendsStore st = FriendsStore.get();
        final List<JSONObject> items = new ArrayList<>();
        String payload = "{\"lat\":0,\"lon\":0,\"paused\":true,\"t\":" + System.currentTimeMillis() + "}";
        for (final FriendList.Friend f : st.friends().all()) {
            try {
                SecretKey key = Crypto.aesKey(com.infobus.live.logic.B64.urlDec(f.key));
                String ct = Crypto.gcmEncrypt(key, payload.getBytes("UTF-8"));
                int colon = ct.indexOf(':');
                items.add(new JSONObject().put("friendId", f.id).put("iv", ct.substring(0, colon)).put("ct", ct.substring(colon + 1)).put("t", System.currentTimeMillis()));
            } catch (Exception ignore) {}
        }
        if (!items.isEmpty()) st.api().upload(items, new FriendsApi.Cb() { @Override public void done(Object res, Exception err) {} });
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        if (i != null && i.getBooleanExtra("stop", false)) { stopSharing(this, true); return START_NOT_STICKY; }
        running = true;
        startForeground(ID, notification("Starting…"));
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        last = Loc.last(this);
        if (lm != null) {
            try {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 25f, this, Looper.getMainLooper());
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 25f, this, Looper.getMainLooper());
            } catch (Exception ignore) {}
        }
        handler.postDelayed(tick, 1500);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (lm != null) try { lm.removeUpdates(this); } catch (Exception ignore) {}
        if (MainActivity.instance != null) MainActivity.instance.runOnUiThread(new Runnable() { @Override public void run() { MainActivity.instance.refreshSharingBanner(); } });
        super.onDestroy();
    }

    @Override public void onLocationChanged(Location l) {
        if (last == null || l.getTime() >= last.getTime()) {
            if (last == null || l.distanceTo(last) > 20) movedAt = System.currentTimeMillis();
            last = l;
        }
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            if (backoffUntil == 0) backoffUntil = FriendsStore.backoffUntil;
            long since = now - lastUploadAt;
            boolean moving = now - movedAt < 3 * 60000;
            long interval = moving ? Config.pingMovingMs() : Config.pingStillMs();
            if (now >= backoffUntil && since >= interval && last != null) upload();
            if (now - lastWhoamiAt > 3 * 60000) { lastWhoamiAt = now; whoami(); }
            updateNotification();
            handler.postDelayed(this, 3000);
        }
    };

    /** Encrypts the position once per friendship and uploads all ciphertexts in one request. */
    private void upload() {
        lastUploadAt = System.currentTimeMillis();
        final FriendList friends = FriendsStore.get().friends();
        final List<JSONObject> items = new ArrayList<>();
        final String payload = last != null ? Pairing.payloadJson(last.getLatitude(), last.getLongitude(), last.getAccuracy(), last.getTime()) : null;
        if (payload == null) return;
        for (final FriendList.Friend f : friends.all()) {
            try {
                SecretKey key = Crypto.aesKey(com.infobus.live.logic.B64.urlDec(f.key));
                String ct = Crypto.gcmEncrypt(key, payload.getBytes("UTF-8"));
                int colon = ct.indexOf(':');
                items.add(new JSONObject().put("friendId", f.id).put("iv", ct.substring(0, colon)).put("ct", ct.substring(colon + 1)).put("t", last.getTime()));
            } catch (Exception ignore) {}
        }
        if (items.isEmpty()) return;
        FriendsStore.get().api().upload(items, new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (err instanceof FriendsApi.QuotaException) {
                    backoffUntil = System.currentTimeMillis() + ((FriendsApi.QuotaException) err).retryAfterSec * 1000L;
                    FriendsStore.backoffUntil = backoffUntil;
                }
            }
        });
    }

    private void whoami() {
        FriendsStore.get().api().whoami(new FriendsApi.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res instanceof JSONObject) viewerSeen = ((JSONObject) res).optLong("viewerSeen", 0);
            }
        });
    }

    private String text() {
        int n = FriendsStore.get().friends().size();
        String s = "Sharing your location with " + n + (n == 1 ? " friend" : " friends");
        if (backoffUntil > System.currentTimeMillis()) s += " · paused briefly (daily limit)";
        else if (viewerSeen > 0) {
            long m = (System.currentTimeMillis() - viewerSeen) / 60000;
            s += m < 1 ? " · viewed just now" : m < 60 ? " · viewed " + m + " min ago" : "";
        }
        return s;
    }

    private Notification notification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Location sharing", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class).putExtra("friends", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 4, new Intent(this, ShareService.class).putExtra("stop", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_people).setContentTitle("BusView").setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
         .addAction(new Notification.Action.Builder(null, "Stop sharing", stop).build());
        return b.build();
    }

    private void updateNotification() {
        try { ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(ID, notification(text())); } catch (Exception ignore) {}
    }
}
