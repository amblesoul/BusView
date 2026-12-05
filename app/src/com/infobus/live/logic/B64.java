package com.infobus.live.logic;

/** URL-safe base64 without padding (pure Java; java.util.Base64 needs API 26 on Android). */
public final class B64 {
    private static final String AL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    private B64() {}

    public static String urlEnc(byte[] in) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < in.length; i += 3) {
            int n = ((in[i] & 255) << 16) | ((i + 1 < in.length ? in[i + 1] & 255 : 0) << 8) | (i + 2 < in.length ? in[i + 2] & 255 : 0);
            b.append(AL.charAt((n >> 18) & 63)).append(AL.charAt((n >> 12) & 63));
            if (i + 1 < in.length) b.append(AL.charAt((n >> 6) & 63));
            if (i + 2 < in.length) b.append(AL.charAt(n & 63));
        }
        return b.toString();
    }

    public static byte[] urlDec(String s) {
        int len = s.length();
        byte[] out = new byte[len * 3 / 4];
        int o = 0;
        for (int i = 0; i < len; i += 4) {
            int n = val(s.charAt(i)) << 18;
            if (i + 1 < len) n |= val(s.charAt(i + 1)) << 12;
            if (i + 2 < len) n |= val(s.charAt(i + 2)) << 6;
            if (i + 3 < len) n |= val(s.charAt(i + 3));
            out[o++] = (byte) (n >> 16);
            if (i + 2 < len) out[o++] = (byte) (n >> 8);
            if (i + 3 < len) out[o++] = (byte) n;
        }
        return java.util.Arrays.copyOf(out, o);
    }

    private static int val(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '-') return 62;
        if (c == '_') return 63;
        throw new IllegalArgumentException("bad base64url character");
    }
}
