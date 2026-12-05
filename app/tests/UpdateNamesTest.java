import com.infobus.live.logic.UpdateNames;

public final class UpdateNamesTest {
    public static void main(String[] a) {
        T.check(UpdateNames.isValid("BusView-0.10.3.apk"), "a real release file name is accepted");
        T.check(UpdateNames.isValid("BusView-1.0.apk"), "a short version is accepted");
        T.check(UpdateNames.isValid("BusView-0.11.0-rc1.apk"), "a pre-release suffix is accepted");
        T.check(!UpdateNames.isValid("BusView-0.10.3.apk/../x"), "a path is rejected");
        T.check(!UpdateNames.isValid("evil.apk"), "a foreign name is rejected");
        T.check(!UpdateNames.isValid("../BusView-1.apk"), "a parent directory is rejected");
        T.check(!UpdateNames.isValid("BusView-1.apk\\x"), "a trailing backslash is rejected");
        T.check(!UpdateNames.isValid(""), "empty is rejected");
        T.done("UpdateNamesTest");
    }
}
