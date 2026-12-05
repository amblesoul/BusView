package com.infobus.live.logic;

import java.util.Map;

/** Formats a crash for the report pipeline: a short exception summary (issue title) and a full description (issue body). */
public final class CrashFormat {
    private CrashFormat() {}

    /** "Class: message" (plus the cause), whitespace-collapsed, at most 80 characters. */
    public static String summary(Throwable t) {
        StringBuilder b = new StringBuilder();
        for (Throwable c = t; c != null && b.length() < 80; c = c.getCause()) {
            if (b.length() > 0) b.append(" ← ");
            b.append(c.getClass().getSimpleName());
            if (c.getMessage() != null && c.getMessage().trim().length() > 0) b.append(": ").append(c.getMessage().trim());
        }
        return cut(b.toString().replaceAll("\\s+", " "), 80);
    }

    /** Info lines (key: value) followed by the stack trace with causes. */
    public static String describe(Throwable t, Map<String, String> info) {
        StringBuilder b = new StringBuilder();
        if (info != null) for (Map.Entry<String, String> e : info.entrySet()) b.append(e.getKey()).append(": ").append(String.valueOf(e.getValue()).replace('\n', ' ')).append('\n');
        b.append('\n');
        appendStack(b, t, 0);
        return b.toString();
    }

    private static void appendStack(StringBuilder b, Throwable t, int depth) {
        if (depth > 0) b.append("Caused by: ");
        b.append(t.getClass().getName()).append(": ").append(String.valueOf(t.getMessage())).append('\n');
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < st.length && i < 60; i++) b.append("  at ").append(st[i]).append('\n');
        if (t.getCause() != null && depth < 5) appendStack(b, t.getCause(), depth + 1);
    }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
