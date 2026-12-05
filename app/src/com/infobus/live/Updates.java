package com.infobus.live;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import com.infobus.live.logic.Config;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.io.InputStream;
import java.net.URL;

/** "Check for updates": reads latest.json from the project site; a background job notifies about new releases. */
public final class Updates {
    /** Static site (Cloudflare Pages): latest.json + download page. */
    public static final String LATEST_URL = "https://amblesoul.github.io/BusView/latest.json";
    public static final String PAGE_URL = "https://amblesoul.github.io/BusView/";
    public static final String ISSUES_URL = "https://github.com/amblesoul/BusView/issues";
    /** Fallback report endpoint; latest.json may override it with "reportUrl". */
    public static final String REPORT_URL = Config.DEFAULT_API + "/report";

    public static final class Release {
        public int versionCode;
        public String versionName = "", notes = "", apkUrl = "", reportUrl = "";
    }

    public interface Cb { void done(Release r, Exception err); }

    private Updates() {}

    public static int currentCode(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return 1; }
    }

    public static String currentName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    public static boolean isNewer(Context c, Release r) { return r != null && r.versionCode > currentCode(c); }

    public static void check(final Context c, final Cb cb) {
        App.io.execute(new Runnable() {
            @Override public void run() {
                final Release r = new Release();
                Exception err = null;
                try {
                    HttpsURLConnection con = (HttpsURLConnection) new URL(LATEST_URL).openConnection();
                    con.setConnectTimeout(15000);
                    con.setReadTimeout(15000);
                    con.setRequestProperty("User-Agent", Api.UA);
                    InputStream in = con.getInputStream();
                    JSONObject o = new JSONObject(Api.read(in));
                    in.close();
                    con.disconnect();
                    r.versionCode = o.optInt("versionCode");
                    r.versionName = o.optString("versionName");
                    r.notes = o.optString("notes");
                    r.apkUrl = o.optString("apkUrl");
                    r.reportUrl = o.optString("reportUrl");
                    Config.apply(o.toString());                       // remote config: numbers, URLs and flags we can change without an update
                    r.reportUrl = Config.reportUrl();
                    App.store.setReportUrl(r.reportUrl);
                    android.util.Log.i("BusViewConfig", "Config applied: liveRefreshMs=" + Config.liveRefreshMs() + " staleMin=" + Config.staleMin() + " offRouteMin=" + Config.offRouteMin() + " friends=" + Config.friends() + " api=" + Config.apiUrl());
                } catch (Exception e) { err = e; }
                final Exception failure = err;
                App.main.post(new Runnable() {
                    @Override public void run() { cb.done(failure == null ? r : null, failure); }
                });
            }
        });
    }

    /** Every ~6 hours while the device is idle; survives reboots. */
    public static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            JobInfo info = new JobInfo.Builder(7, new ComponentName(c, UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(6 * 60 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(info);
        } catch (Exception ignore) {}
    }

    static void notifyIfNewer(final Context c) {
        check(c, new Cb() {
            @Override public void done(Release r, Exception err) {
                if (err == null && isNewer(c, r)) show(c, r);
            }
        });
    }

    private static void show(Context c, Release r) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        String channel = "updates";
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(channel, "BusView updates", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(c, MainActivity.class).putExtra("updates", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, channel) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_bus)
                .setContentTitle("BusView " + r.versionName + " is available")
                .setContentText(r.notes.isEmpty() ? "Download the update for a better experience." : r.notes)
                .setStyle(new Notification.BigTextStyle().bigText(r.notes))
                .setContentIntent(pi)
                .setAutoCancel(true);
        try { nm.notify(1, b.build()); } catch (Exception ignore) {}
    }

    /** Background job: check, then notify. */
    public static final class UpdateJob extends JobService {
        @Override public boolean onStartJob(JobParameters params) {
            Updates.notifyIfNewer(this);
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { jobFinished(params, false); }
            }, 20000);
            return true;
        }
        @Override public boolean onStopJob(JobParameters params) { return false; }
    }
}
