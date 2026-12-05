import com.infobus.live.logic.CrashFormat;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CrashFormatTest {
    public static void main(String[] a) {
        Throwable t = new IllegalStateException("BusView test crash");
        T.eq(CrashFormat.summary(t), "IllegalStateException: BusView test crash", "summary is class: message");
        String longS = CrashFormat.summary(new RuntimeException(longMsg(300)));
        T.eq(longS.length(), 80, "summary is cut at 80 characters");
        T.check(longS.endsWith("…"), "a truncated summary ends with an ellipsis");
        T.check(longS.startsWith("RuntimeException: m"), "a truncated summary keeps its head");
        T.eq(CrashFormat.summary(new NullPointerException()), "NullPointerException", "no-message throwable yields the class name");
        Throwable nested = new RuntimeException("wrap", new IllegalArgumentException("inner reason"));
        T.eq(CrashFormat.summary(nested), "RuntimeException: wrap ← IllegalArgumentException: inner reason", "summary includes the cause");
        Map<String, String> info = new LinkedHashMap<String, String>();
        info.put("App", "0.10.3 (18)");
        info.put("Device", "Oplus PJS110");
        Throwable deep = new IllegalStateException("x");
        StackTraceElement[] st = { new StackTraceElement("com.infobus.live.MainActivity", "onCreate", "MainActivity.java", 42) };
        deep.setStackTrace(st);
        String d = CrashFormat.describe(deep, info);
        T.check(d.contains("App: 0.10.3 (18)"), "describe lists the app version");
        T.check(d.contains("Device: Oplus PJS110"), "describe lists the device");
        T.check(d.contains("at com.infobus.live.MainActivity.onCreate(MainActivity.java:42)"), "describe contains the top frame");
        T.check(d.indexOf("App: 0.10.3") < d.indexOf("IllegalStateException: x"), "info lines come before the stack");
        T.done("CrashFormatTest");
    }
    private static String longMsg(int n) { StringBuilder b = new StringBuilder(); while (b.length() < n) b.append('m'); return b.toString(); }
}
