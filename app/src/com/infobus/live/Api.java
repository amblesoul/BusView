package com.infobus.live;

import org.json.JSONArray;
import org.json.JSONObject;

import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Locale;

/** Thin client for the public infobus.kz JSON API. Callbacks run on the main thread. */
public final class Api {
    public static final String BASE = "https://infobus.kz";
    static final String UA = "InfobusLive/1.0 (Android; live bus client for infobus.kz)";

    public interface Cb { void done(Object res, Exception err); }

    private Api() {}

    public static void countries(Cb cb) { get(BASE + "/api/countries", cb); }
    public static void cities(int countryId, Cb cb) { get(BASE + "/api/countries/" + countryId + "/cities", cb); }
    public static void city(int cityId, Cb cb) { get(BASE + "/cities/" + cityId + "?lang=ru", cb); }
    public static void routes(int cityId, Cb cb) { get(BASE + "/cities/" + cityId + "/routes?lang=ru", cb); }
    public static void buses(int cityId, int routeId, Cb cb) { get(BASE + "/cities/" + cityId + "/routes/" + routeId + "/busses", cb); }
    public static void stations(int cityId, int routeId, Cb cb) { get(BASE + "/cities/" + cityId + "/routes/" + routeId + "/stations?lang=ru", cb); }
    public static void allStations(int cityId, Cb cb) { get(BASE + "/api/cities/" + cityId + "/stations?lang=ru", cb); }
    /** Whole-city route↔stop map (the endpoint the official app syncs). */
    public static void routeStations(int cityId, Cb cb) { get(BASE + "/api/cities/" + cityId + "/routestations", cb); }
    public static void prediction(int cityId, int stationId, Cb cb) { get(BASE + "/cities/" + cityId + "/stations/" + stationId + "/prediction", cb); }
    public static void paths(int cityId, double lat1, double lon1, double lat2, double lon2, Cb cb) {
        get(BASE + "/cities/" + cityId + "/pathsbwpoints?sourceLat=" + fmt(lat1) + "&sourceLng=" + fmt(lon1)
                + "&targetLat=" + fmt(lat2) + "&targetLng=" + fmt(lon2), cb);
    }

    private static String fmt(double d) { return String.format(Locale.US, "%.6f", d); }

    public static void get(final String url, final Cb cb) {
        App.io.execute(new Runnable() {
            @Override public void run() {
                Object res = null;
                Exception err = null;
                try { res = fetch(url); } catch (Exception e) { err = e; }
                final Object out = res; final Exception failure = err;
                App.main.post(new Runnable() {
                    @Override public void run() { cb.done(out, failure); }
                });
            }
        });
    }

    static Object fetch(String url) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code + " for " + url);
            String s = read(c.getInputStream()).trim();
            if (s.isEmpty()) return new JSONArray();
            try {
                return s.charAt(0) == '[' ? new JSONArray(s) : new JSONObject(s);
            } catch (org.json.JSONException e) {
                throw new IOException("Invalid JSON from " + url, e);
            }
        } finally {
            c.disconnect();
        }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), "UTF-8");
    }

    /** JSON POST; returns the response body. Callback on the main thread. */
    public static void postJson(final String url, final String json, final Cb cb) {
        App.io.execute(new Runnable() {
            @Override public void run() {
                String out = null;
                Exception err = null;
                try {
                    HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    c.setRequestMethod("POST");
                    c.setRequestProperty("User-Agent", UA);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    c.setDoOutput(true);
                    c.getOutputStream().write(json.getBytes("UTF-8"));
                    int code = c.getResponseCode();
                    InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    out = in != null ? read(in) : ("HTTP " + code);
                    if (code >= 400) err = new IOException("HTTP " + code + " " + out);
                    c.disconnect();
                } catch (Exception e) { err = e; }
                final String res = out;
                final Exception failure = err;
                App.main.post(new Runnable() {
                    @Override public void run() { cb.done(res, failure); }
                });
            }
        });
    }
}
