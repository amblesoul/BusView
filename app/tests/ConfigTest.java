import com.infobus.live.logic.Config;
import com.infobus.live.logic.MiniJson;

public final class ConfigTest {
    public static void main(String[] a) {
        Config.reset();
        Config.apply("{\"config\":{\"liveRefreshMs\":9000,\"friends\":false,\"sharing\":{\"pingStillMs\":60000},\"apiUrl\":\"https://x.workers.dev/\",\"reportUrl\":\"https://x.workers.dev/report\"}}");
        T.eq(Config.liveRefreshMs(), 9000, "liveRefreshMs from config");
        T.check(!Config.friends(), "friends flag from config");
        T.eq(Config.pingStillMs(), 60000, "nested sharing.pingStillMs");
        T.eq(Config.pingMovingMs(), 30000, "unset nested key keeps the default");
        T.eq(Config.apiUrl(), "https://x.workers.dev", "apiUrl trailing slash stripped");
        T.eq(Config.reportUrl(), "https://x.workers.dev/report", "reportUrl from config");

        Config.reset();
        Config.apply("{\"versionName\":\"1.0\"}");
        T.eq(Config.liveRefreshMs(), 5000, "missing config → defaults");
        T.check(!Config.friends(), "friends default off while parked");
        Config.apply("{\"config\":{\"friends\":true}}");
        T.check(Config.friends(), "friends can be re-enabled from the manifest config");
        Config.apply("{\"config\":{\"liveRefreshMs\":\"x\",\"staleMin\":-3,\"offRouteMin\":9}}");
        T.eq(Config.liveRefreshMs(), 5000, "bad type keeps default");
        T.eq(Config.staleMin(), 5, "negative value keeps default");
        T.eq(Config.offRouteMin(), 9, "valid value applied");
        Config.apply("{\"config\":{\"reportUrl\":\"https://busview-report.amble-soul-1.workers.dev/report\"}}");
        T.eq(Config.apiUrl(), "https://busview-report.amble-soul-1.workers.dev", "apiUrl derived from reportUrl when absent");
        Config.apply("not json");
        T.eq(Config.offRouteMin(), 9, "invalid json leaves the last good values");
        Config.reset();
        T.eq(Config.apiUrl(), "https://busview-report.amble-soul-1.workers.dev", "default api host");
        Config.setOverrideApi("http://127.0.0.1:8787");
        Config.apply("{\"config\":{\"reportUrl\":\"https://busview-report.amble-soul-1.workers.dev/report\"}}");
        T.eq(Config.apiUrl(), "http://127.0.0.1:8787", "a test override survives a manifest re-apply");
        Config.reset();
        T.eq(Config.apiUrl(), "https://busview-report.amble-soul-1.workers.dev", "reset clears the override");

        Object o = MiniJson.parse("{\"a\":[1,2.5,\"x\",true,null,{\"b\":\"c\"}],\"n\":{\"m\":{\"k\":7}}}");
        T.check(o instanceof java.util.Map, "parse returns a map");
        java.util.Map<?, ?> m = (java.util.Map<?, ?>) o;
        java.util.List<?> arr = (java.util.List<?>) m.get("a");
        T.eq(arr.size(), 6, "array length");
        T.eq(arr.get(1), 2.5, "double in array");
        T.check(arr.get(4) == null, "null in array");
        T.eq(MiniJson.get(m, "n.m.k"), 7.0, "dotted path lookup");
        T.check(MiniJson.get(m, "n.zz.k") == null, "missing path → null");
        T.done("ConfigTest");
    }
}
