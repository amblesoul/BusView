package com.infobus.live.logic;

import java.util.Map;

/**
 * Remote configuration (the "config" block of the update manifest): numbers, strings, URLs and flags that
 * can change without an app update. Unknown keys are ignored; bad values keep the built-in defaults.
 */
public final class Config {
    public static final String DEFAULT_API = "https://busview-report.amble-soul-1.workers.dev";
    private static int liveRefreshMs = 5000, staleMin = 5, offRouteMin = 5, stopDotsZoom = 15, pingMovingMs = 30000, pingStillMs = 120000, expireH = 24;
    private static boolean friends = false;   // parked: enable from the manifest config once Friends is cleared for distribution
    private static String apiUrl = DEFAULT_API, reportUrl = DEFAULT_API + "/report", reportType = null;

    private Config() {}

    public static void reset() {
        overrideApi = null;
        liveRefreshMs = 5000; staleMin = 5; offRouteMin = 5; stopDotsZoom = 15; pingMovingMs = 30000; pingStillMs = 120000; expireH = 24;
        friends = false; apiUrl = DEFAULT_API; reportUrl = DEFAULT_API + "/report";
    }

    /** Applies a JSON document (the whole manifest or just its "config" object). Invalid input changes nothing. */
    @SuppressWarnings("unchecked")
    public static void apply(String json) {
        if (json == null) return;
        Object o;
        try { o = MiniJson.parse(json); } catch (RuntimeException e) { return; }
        if (!(o instanceof Map)) return;
        Map<String, Object> root = (Map<String, Object>) o;
        Object cfg = root.containsKey("config") ? root.get("config") : root;
        if (!(cfg instanceof Map)) return;
        Map<String, Object> c = (Map<String, Object>) cfg;
        liveRefreshMs = intOr(c.get("liveRefreshMs"), liveRefreshMs, 2000, 120000);
        staleMin = intOr(c.get("staleMin"), staleMin, 1, 60);
        offRouteMin = intOr(c.get("offRouteMin"), offRouteMin, 1, 60);
        stopDotsZoom = intOr(c.get("stopDotsZoom"), stopDotsZoom, 10, 19);
        expireH = intOr(c.get("expireH"), expireH, 1, 72);
        Boolean f = bool(c.get("friends"));
        if (f != null) friends = f;
        Object sh = c.get("sharing");
        if (sh instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) sh;
            pingMovingMs = intOr(m.get("pingMovingMs"), pingMovingMs, 10000, 600000);
            pingStillMs = intOr(m.get("pingStillMs"), pingStillMs, 30000, 1800000);
        }
        String r = str(c.get("reportUrl"));
        if (r != null && r.startsWith("https://")) reportUrl = r;
        String a = str(c.get("apiUrl"));
        if (a != null && a.startsWith("https://")) apiUrl = stripSlash(a);
        else apiUrl = stripSlash(reportUrl.endsWith("/report") ? reportUrl.substring(0, reportUrl.length() - "/report".length()) : reportUrl);
    }

    private static int intOr(Object o, int def, int lo, int hi) {
        if (!(o instanceof Double)) return def;
        double d = (Double) o;
        if (d != Math.floor(d) || d < lo || d > hi) return def;
        return (int) d;
    }
    private static Boolean bool(Object o) { return o instanceof Boolean ? (Boolean) o : null; }
    private static String str(Object o) { return o instanceof String ? (String) o : null; }
    private static String stripSlash(String u) { while (u.endsWith("/")) u = u.substring(0, u.length() - 1); return u; }

    public static int liveRefreshMs() { return liveRefreshMs; }
    public static int staleMin() { return staleMin; }
    public static int offRouteMin() { return offRouteMin; }
    public static int stopDotsZoom() { return stopDotsZoom; }
    public static int pingMovingMs() { return pingMovingMs; }
    public static int pingStillMs() { return pingStillMs; }
    public static int expireH() { return expireH; }
    public static boolean friends() { return friends; }
    /** Test-only launch hooks (relay override, sharing on/off) are honoured only when this is true. Always false in releases. */
    public static final boolean TEST_HOOKS = false;
    private static String overrideApi = null;
    /** Test hook (on-device relay): when set, apiUrl() returns it regardless of what the manifest says. */
    public static void setOverrideApi(String u) { overrideApi = u; }
    public static String apiUrl() { return overrideApi != null ? overrideApi : apiUrl; }
    public static String reportUrl() { return reportUrl; }
}
