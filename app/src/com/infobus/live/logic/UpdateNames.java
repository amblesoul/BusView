package com.infobus.live.logic;

import java.util.regex.Pattern;

/** Which downloaded files the update provider may hand to the installer: only our own release names. */
public final class UpdateNames {
    private static final Pattern OK = Pattern.compile("BusView-[0-9A-Za-z.\\-]+\\.apk");
    private UpdateNames() {}

    public static boolean isValid(String name) {
        return name != null && name.length() <= 64 && OK.matcher(name).matches();
    }
}
