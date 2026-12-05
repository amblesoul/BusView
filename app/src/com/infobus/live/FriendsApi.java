package com.infobus.live;

import com.infobus.live.logic.Config;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.URL;
import java.util.List;

/** Client for the Friends relay (/f/* on the Worker). Every call carries the phone's bearer token; callbacks on the main thread. */
public final class FriendsApi {
    public interface Cb { void done(Object res, Exception err); }

    private final String token;
    public FriendsApi(String token) { this.token = token; }

    public static String base() { return Config.apiUrl(); }

    public void register(String userId, String name, Cb cb) { post("/f/register", json("userId", userId, "name", name), cb); }
    public void requestCode(Cb cb) { post("/f/code", null, cb); }
    public void sendRequest(String code, String name, String ephPub, Cb cb) { post("/f/request", json("code", code, "name", name, "ephPub", ephPub), cb); }
    public void pending(Cb cb) { get("/f/pending", cb); }
    public void accept(long id, String ephPub, Cb cb) { post("/f/accept", json("id", id, "ephPub", ephPub), cb); }
    public void decline(long id, Cb cb) { post("/f/decline", json("id", id), cb); }
    public void outcomes(Cb cb) { get("/f/requests", cb); }
    public void friends(Cb cb) { get("/f/friends", cb); }
    public void remove(String userId, Cb cb) { post("/f/remove", json("userId", userId), cb); }
    public void whoami(Cb cb) { get("/f/whoami", cb); }
    public void fetchLocations(Cb cb) { get("/f/loc", cb); }

    /** One batched upload: [{friendId, iv, ct, t}] — a single request per ping for all friends. */
    public void upload(List<JSONObject> items, Cb cb) {
        try { post("/f/loc", new JSONObject().put("items", new JSONArray(items)).toString(), cb); }
        catch (Exception e) { cb.done(null, e); }
    }

    private static String json(Object... kv) {
        try {
            JSONObject o = new JSONObject();
            for (int i = 0; i < kv.length; i += 2) o.put(String.valueOf(kv[i]), kv[i + 1]);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    private void get(final String path, final Cb cb) { run("GET", path, null, cb); }
    private void post(final String path, final String body, final Cb cb) { run("POST", path, body, cb); }

    private void run(final String method, final String path, final String body, final Cb cb) {
        App.io.execute(new Runnable() {
            @Override public void run() {
                Object res = null;
                Exception err = null;
                try {
                    URL u = new URL(base() + path);
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection) u.openConnection();   // https in production; http only for the on-device relay test
                    conn.setRequestMethod(method);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    conn.setRequestProperty("User-Agent", Api.UA);
                    conn.setRequestProperty("Accept", "application/json");
                    conn.setRequestProperty("Authorization", "Bearer " + token);
                    if (body != null) {
                        conn.setDoOutput(true);
                        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                        conn.getOutputStream().write(body.getBytes("UTF-8"));
                    }
                    int code = conn.getResponseCode();
                    InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    String text = in != null ? Api.read(in) : "";
                    conn.disconnect();
                    if (code == 401) err = new SecurityException("Unauthorized");
                    else if (code == 429) err = new QuotaException(text);
                    else if (code >= 400) err = new Exception("HTTP " + code + " " + text);
                    else {
                        text = text.trim();
                        res = text.startsWith("[") ? new JSONArray(text) : text.isEmpty() ? new JSONObject() : new JSONObject(text);
                    }
                } catch (Exception e) { err = e; }
                final Object r = res; final Exception x = err;
                App.main.post(new Runnable() { @Override public void run() { cb.done(r, x); } });
            }
        });
    }

    /** Daily quota reached: back off for Retry-After seconds (default an hour). */
    static final class QuotaException extends Exception {
        final long retryAfterSec;
        QuotaException(String body) {
            super("quota");
            long s = 3600;
            try { s = new JSONObject(body).optLong("retryAfter", 3600); } catch (Exception ignore) {}
            retryAfterSec = s;
        }
    }
}
