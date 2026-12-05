import java.util.ArrayList;
import java.util.List;

/** Minimal assertion helper for JVM logic tests (no JUnit on this device). */
public final class T {
    private static int n = 0;
    private static final List<String> fails = new ArrayList<>();

    public static void check(boolean c, String msg) {
        if (c) n++; else { fails.add(msg); System.out.println("  FAIL: " + msg); }
    }

    public static void eq(Object a, Object b, String msg) {
        check(a == null ? b == null : a.equals(b), msg + " (expected " + b + ", got " + a + ")");
    }

    public static void done(String name) {
        if (!fails.isEmpty()) { System.out.println(name + ": " + fails.size() + " FAILED of " + (n + fails.size())); System.exit(1); }
        System.out.println(name + ": " + n + " checks passed");
    }
}
