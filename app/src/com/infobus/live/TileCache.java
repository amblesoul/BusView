package com.infobus.live;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Map tiles: CARTO light/dark (minimal look) with OpenStreetMap as fallback. Memory LRU + disk cache,
 * RGB_565 decoding (half the memory), 6 loader threads.
 */
public final class TileCache {
    private static TileCache inst;
    private static final String ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_%s/MapServer/tile/%d/%d/%d"; // z/y/x
    private static final String OSM = "https://tile.openstreetmap.org/%d/%d/%d.png";
    private static final String UA = "BusView/1.0 (Android; live bus client; contact: infobus.kz)";

    public static synchronized TileCache get() {
        if (inst == null) inst = new TileCache();
        return inst;
    }

    private final LruCache<String, Bitmap> mem;
    private final File dir;
    private final Set<String> loading = new HashSet<>();
    private final Map<String, Long> failed = Collections.synchronizedMap(new HashMap<String, Long>());
    private final ExecutorService ex = Executors.newFixedThreadPool(6);

    private TileCache() {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 6);
        mem = new LruCache<String, Bitmap>(maxKb) {
            @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount() / 1024; }
        };
        dir = new File(App.ctx.getCacheDir(), "tiles");
        dir.mkdirs();
    }

    /** "Light_Gray_Base" or "Dark_Gray_Base" (Esri canvas). */
    public void setVariant(String v) { if (v != null && !v.equals(variant)) { variant = v; mem.evictAll(); } }

    private volatile String variant = "Light_Gray_Base";

    static String key(String variant, int z, int x, int y) { return variant + "/" + z + "/" + x + "/" + y; }

    public Bitmap get(int z, int x, int y) { return mem.get(key(variant, z, x, y)); }

    /** Schedules a load for a missing tile and invalidates the view once it arrives. */
    public void request(final int z, final int x, final int y, final MapView view) {
        final String v = variant;
        final String k = key(v, z, x, y);
        synchronized (loading) {
            if (loading.contains(k)) return;
            loading.add(k);
        }
        Long f = failed.get(k);
        if (f != null && System.currentTimeMillis() - f < 30000) {
            synchronized (loading) { loading.remove(k); }
            return;
        }
        ex.execute(new Runnable() {
            @Override public void run() {
                Bitmap b = null;
                try {
                    File file = new File(dir, k + ".png");
                    if (file.exists()) b = decode(file.getPath());
                    if (b == null) {
                        b = download(String.format(Locale.US, ESRI, v, z, y, x));
                        if (b != null && b.getByteCount() > 0 && isPlaceholder(b)) b = null;   // "Map data not yet available"
                        if (b == null) {   // Esri canvas lacks detail here beyond z16 → OpenStreetMap
                            Bitmap osm = download(String.format(Locale.US, OSM, z, x, y));
                            if (osm != null) b = osm;
                        }
                        if (b != null) {
                            file.getParentFile().mkdirs();
                            FileOutputStream out = new FileOutputStream(file);
                            b.compress(Bitmap.CompressFormat.PNG, 100, out);
                            out.close();
                        }
                    }
                    if (b != null) { mem.put(k, b); failed.remove(k); }
                } catch (Exception e) {
                    b = null;
                    android.util.Log.w("BusViewTiles", "tile " + k + " failed: " + e);
                }
                if (b == null) failed.put(k, System.currentTimeMillis());
                synchronized (loading) { loading.remove(k); }
                if (b != null && view != null) view.postInvalidate();
            }
        });
    }

    /** The Esri "Map data not yet available" tile is a flat placeholder: a handful of distinct colours, almost uniform. */
    private static boolean isPlaceholder(Bitmap b) {
        int[] px = new int[256];
        int step = Math.max(1, b.getWidth() / 16);
        java.util.HashSet<Integer> colors = new java.util.HashSet<>();
        for (int y = 0; y < b.getHeight(); y += step) for (int x = 0; x < b.getWidth(); x += step) colors.add(b.getPixel(x, y));
        return colors.size() <= 6 && b.getWidth() > 0 && uniformEdge(b);
    }

    private static boolean uniformEdge(Bitmap b) {
        int c = b.getPixel(2, 2);
        for (int x = 0; x < b.getWidth(); x += 8) if (b.getPixel(x, 2) != c || b.getPixel(x, b.getHeight() - 3) != c) return false;
        return true;
    }

    private static Bitmap decode(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(path, o);
    }

    private static Bitmap download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "image/png,*/*");
        try {
            int code = c.getResponseCode();
            if (code != 200) { android.util.Log.w("BusViewTiles", "HTTP " + code + " " + url); return null; }
            InputStream in = c.getInputStream();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } finally {
            c.disconnect();
        }
    }
}
