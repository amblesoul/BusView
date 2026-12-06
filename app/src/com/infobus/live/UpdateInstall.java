package com.infobus.live;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.util.Log;
import com.infobus.live.logic.UpdateNames;
import java.io.File;
import java.security.MessageDigest;

/** One-tap updates: download the release APK with DownloadManager, verify its signature, hand over to Android's installer. */
public final class UpdateInstall {
    private static final String TAG = "BusViewUpdate";
    private static final String AUTHORITY = "com.infobus.live.apk";

    private UpdateInstall() {}

    public static String fileName(String version) { return "BusView-" + version + ".apk"; }

    /** Starts the download; Android's "allow from this source" permission is requested once. */
    public static void start(final Activity a, final String url, final String version) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                    .setTitle("Allow installs from BusView")
                    .setMessage("Android asks once before an app may install its own updates. Turn on \"Allow from this source\", then tap Update again.")
                    .setPositiveButton("Open setting", new AlertDialog.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); } catch (Exception ignore) {}
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        // Already downloaded (e.g. the user tapped Update again after "Later")? Go straight to the installer.
        File have = new File(a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName(version));
        if (have.isFile() && signatureMatches(a, have)) { ready(a, have, "BusView " + version); return; }
        android.app.DownloadManager dm = (android.app.DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return;
        android.app.DownloadManager.Request req = new android.app.DownloadManager.Request(Uri.parse(url))
                .setTitle("BusView " + version)
                .setDescription("Downloading the update")
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, fileName(version))
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        dm.enqueue(req);
        Ui.toast(a, "Downloading BusView " + version + " — you'll be prompted to install");
    }

    /** Registered from App.onCreate; shows "Tap to install" when the download finished in the background. */
    public static void register(final Context c) {
        BroadcastReceiver br = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                long id = intent.getLongExtra(android.app.DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id < 0) return;
                android.app.DownloadManager dm = (android.app.DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
                Cursor cur = dm.query(new android.app.DownloadManager.Query().setFilterById(id));
                try {
                    if (cur != null && cur.moveToFirst()) {
                        int status = cur.getInt(cur.getColumnIndex(android.app.DownloadManager.COLUMN_STATUS));
                        String local = cur.getString(cur.getColumnIndex(android.app.DownloadManager.COLUMN_LOCAL_URI));
                        String title = cur.getString(cur.getColumnIndex(android.app.DownloadManager.COLUMN_TITLE));
                        if (status != android.app.DownloadManager.STATUS_SUCCESSFUL || local == null) { Log.w(TAG, "download failed: status " + status); return; }
                        File f = new File(Uri.parse(local).getPath());
                        if (f.isFile()) ready(ctx, f, title);
                    }
                } finally { if (cur != null) cur.close(); }
            }
        };
        IntentFilter f = new IntentFilter(android.app.DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(br, f, Context.RECEIVER_EXPORTED); else c.registerReceiver(br, f);
    }

    /** The downloaded APK must carry the same signing certificate as the running app, or Android would refuse it. */
    public static boolean signatureMatches(Context c, File apk) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo dl = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
            PackageInfo me = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
            if (dl == null || me == null || dl.signatures == null || me.signatures == null || dl.signatures.length == 0) return false;
            return MessageDigest.isEqual(hash(dl.signatures[0].toByteArray()), hash(me.signatures[0].toByteArray()));
        } catch (Exception e) { return false; }
    }

    private static byte[] hash(byte[] in) throws Exception { return MessageDigest.getInstance("SHA-256").digest(in); }

    public static Uri uriFor(String name) { return Uri.parse("content://" + AUTHORITY + "/" + name); }

    static void ready(Context c, File apk, String title) {
        if (!signatureMatches(c, apk)) {
            notify(c, "Update not installed", "The downloaded file is signed with a different key — please install from the website.", null);
            return;
        }
        pendingInstall = apk.getName();
        showInstaller(c);
    }

    /** True while MainActivity is started; MainActivity.onStart/onStop keep it current. */
    private static volatile boolean foreground;
    /** Update whose installer could not be shown yet (app in background without notification permission). */
    private static String pendingInstall;

    /** MainActivity is visible again: if an update is waiting, show its installer now. */
    static void visible(boolean on) {
        foreground = on;
        if (on && pendingInstall != null && App.ctx != null) showInstaller(App.ctx);
    }

    /** Opens the installer right away while the app is visible (the usual case right after "Update now"); otherwise
     *  asks via notification. If neither is possible (background, no POST_NOTIFICATIONS), the update stays pending and
     *  MainActivity.onStart retries. Previously this only posted a notification, so on a fresh Android 13+ install the
     *  APK downloaded and nothing ever happened. */
    static void showInstaller(Context c) {
        final String name = pendingInstall;
        if (name == null) return;
        if (foreground) {
            Intent open = new Intent(c, InstallActivity.class).putExtra("name", name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(open); consumed(c); return; } catch (Exception ignore) {}
        }
        if (!canNotify(c)) return;
        PendingIntent pi = PendingIntent.getActivity(c, 2,
                new Intent(c, InstallActivity.class).putExtra("name", name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        notify(c, "BusView update ready", "Tap to install", pi);
    }

    /** The installer is being shown (or its notification was tapped): forget the pending update and drop its notification. */
    static void consumed(Context c) {
        pendingInstall = null;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(2);
    }

    static boolean canNotify(Context c) {
        return Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static void notify(Context c, String title, String text, PendingIntent pi) {
        if (!canNotify(c)) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("updates", "BusView updates", NotificationManager.IMPORTANCE_DEFAULT));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "updates") : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_bus).setContentTitle(title).setContentText(text).setAutoCancel(true);
        if (pi != null) b.setContentIntent(pi);
        try { nm.notify(2, b.build()); } catch (Exception ignore) {}
    }

    /** Content provider that exposes only BusView-*.apk from our private downloads dir to the system installer. */
    public static final class ApkProvider extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return "application/vnd.android.package-archive"; }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
            String name = uri.getLastPathSegment();
            if (!UpdateNames.isValid(name)) throw new java.io.FileNotFoundException("not an update package");   // tested in UpdateNamesTest
            File f = new File(getContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), name);
            if (!f.isFile()) throw new java.io.FileNotFoundException("missing");
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }
}
