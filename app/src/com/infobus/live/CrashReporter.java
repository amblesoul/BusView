package com.infobus.live;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import com.infobus.live.logic.CrashFormat;
import com.infobus.live.logic.Config;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/**
 * Catches every uncaught exception, writes it to files/crashes/*.txt (max 3), and on a later launch files it as a
 * GitHub issue through the report Worker (type "crash", de-duplicated by summary there).
 */
public final class CrashReporter {
    private static final String DIR = "crashes";

    private CrashReporter() {}

    public static void install(final Context c) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try { write(c, e); } catch (Throwable ignore) {}
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    static File dir(Context c) { return new File(c.getFilesDir(), DIR); }

    static void write(Context c, Throwable e) throws IOException {
        File d = dir(c);
        d.mkdirs();
        trim(d);
        File f = new File(d, System.currentTimeMillis() + ".txt");
        FileOutputStream out = new FileOutputStream(f);
        out.write(("summary\t" + CrashFormat.summary(e) + "\n" + CrashFormat.describe(e, info(c))).getBytes("UTF-8"));
        out.close();
    }

    private static void trim(File d) {
        File[] files = d.listFiles();
        if (files == null || files.length < 3) return;
        Arrays.sort(files, new Comparator<File>() { @Override public int compare(File a, File b) { return a.getName().compareTo(b.getName()); } });
        for (int i = 0; i < files.length - 2; i++) files[i].delete();
    }

    /** Device/app facts attached to a crash; nobody would type these. */
    static Map<String, String> info(Context c) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("App", version(c));
        m.put("Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        m.put("Device", Build.MANUFACTURER + " " + Build.MODEL);
        m.put("City", App.state.city == null ? "" : App.state.city.name);
        StringBuilder routes = new StringBuilder();
        for (Integer id : App.store.selected()) { Model.Route r = App.state.routeById.get(id); if (r != null) routes.append(r.number).append(' '); }
        m.put("Routes on map", routes.toString().trim());
        m.put("Language", App.store.lang());
        m.put("Theme", new String[]{"system", "light", "dark"}[App.store.themeMode()]);
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            m.put("Memory", "avail " + (mi.availMem / 1048576) + " MB / low " + mi.lowMemory);
        } catch (Exception ignore) {}
        m.put("Uptime", (SystemClock.elapsedRealtime() / 60000) + " min");
        return m;
    }

    public static String version(Context c) {
        try { PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0); return p.versionName + " (" + p.versionCode + ")"; }
        catch (Exception e) { return "?"; }
    }

    /** Uploads at most one saved crash per launch; keeps the file when the server asks to retry. */
    public static void flush(final Context c) {
        File d = dir(c);
        File[] files = d.listFiles();
        if (files == null || files.length == 0) return;
        Arrays.sort(files, new Comparator<File>() { @Override public int compare(File a, File b) { return a.getName().compareTo(b.getName()); } });
        final File f = files[0];
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int n = 0;
            while (n < buf.length) { int k = in.read(buf, n, buf.length - n); if (k < 0) break; n += k; }
            in.close();
            String all = new String(buf, 0, n, "UTF-8");
            int nl = all.indexOf('\n');
            String summary = nl > 0 ? all.substring("summary\t".length(), nl) : "Crash";
            String text = nl > 0 ? all.substring(nl + 1) : all;
            Map<String, String> info = info(c);
            JSONObject o = new JSONObject();
            o.put("type", "crash");
            o.put("summary", summary);
            o.put("text", text);
            for (Map.Entry<String, String> e : info.entrySet()) o.put(e.getKey().equals("Routes on map") ? "routes" : lower(e.getKey()), e.getValue());
            App.io.execute(new Runnable() {
                @Override public void run() {
                    final boolean ok;
                    try {
                        HttpsPost r = HttpsPost.post(Config.reportUrl(), o.toString());
                        ok = r.status >= 200 && r.status < 300;
                    } catch (Exception e) { return; }   // no network: keep the file for the next launch
                    if (ok) f.delete();
                }
            });
        } catch (Exception ignore) {}
    }

    private static String lower(String s) { return s.substring(0, 1).toLowerCase() + s.substring(1); }

    /** Minimal HTTPS POST that reports the status code (Api.postJson reports only failures). */
    static final class HttpsPost {
        final int status;
        HttpsPost(int s) { status = s; }
        static HttpsPost post(String url, String json) throws IOException {
            javax.net.ssl.HttpsURLConnection c = (javax.net.ssl.HttpsURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestMethod("POST");
            c.setRequestProperty("User-Agent", Api.UA);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setDoOutput(true);
            c.getOutputStream().write(json.getBytes("UTF-8"));
            try { return new HttpsPost(c.getResponseCode()); } finally { c.disconnect(); }
        }
    }
}
