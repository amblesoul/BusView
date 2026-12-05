package com.infobus.live.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Minimal JSON reader (objects, arrays, strings, numbers, booleans, null) — pure Java, testable on the JVM. */
public final class MiniJson {
    private MiniJson() {}

    public static Object parse(String s) {
        Parser p = new Parser(s);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i != p.s.length()) throw new IllegalArgumentException("trailing characters at " + p.i);
        return v;
    }

    /** Dotted lookup: get(map, "a.b.0") for nested maps/lists; returns null when missing. */
    @SuppressWarnings("unchecked")
    public static Object get(Map<?, ?> m, String path) {
        Object cur = m;
        for (String part : path.split("\\.")) {
            if (cur instanceof Map) cur = ((Map<String, Object>) cur).get(part);
            else if (cur instanceof List) { try { cur = ((List<Object>) cur).get(Integer.parseInt(part)); } catch (Exception e) { return null; } }
            else return null;
            if (cur == null) return null;
        }
        return cur;
    }

    public static double num(Object o, double def) { return o instanceof Double ? (Double) o : def; }
    public static boolean bool(Object o, boolean def) { return o instanceof Boolean ? (Boolean) o : def; }
    public static String str(Object o, String def) { return o instanceof String ? (String) o : def; }

    private static final class Parser {
        final String s;
        int i;
        Parser(String s) { this.s = s; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        char peek() { if (i >= s.length()) throw new IllegalArgumentException("unexpected end"); return s.charAt(i); }
        Object value() {
            char c = peek();
            if (c == '{') return obj();
            if (c == '[') return arr();
            if (c == '"') return str();
            if (c == 't') { lit("true"); return Boolean.TRUE; }
            if (c == 'f') { lit("false"); return Boolean.FALSE; }
            if (c == 'n') { lit("null"); return null; }
            return num();
        }
        void lit(String w) { if (!s.startsWith(w, i)) throw new IllegalArgumentException("bad literal at " + i); i += w.length(); }
        Map<String, Object> obj() {
            i++; ws();
            Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            if (peek() == '}') { i++; return m; }
            while (true) {
                ws();
                String k = str();
                ws(); if (peek() != ':') throw new IllegalArgumentException("expected : at " + i); i++;
                ws(); m.put(k, value()); ws();
                char c = peek();
                if (c == ',') { i++; continue; }
                if (c == '}') { i++; return m; }
                throw new IllegalArgumentException("bad object at " + i);
            }
        }
        List<Object> arr() {
            i++; ws();
            List<Object> l = new ArrayList<Object>();
            if (peek() == ']') { i++; return l; }
            while (true) {
                ws(); l.add(value()); ws();
                char c = peek();
                if (c == ',') { i++; continue; }
                if (c == ']') { i++; return l; }
                throw new IllegalArgumentException("bad array at " + i);
            }
        }
        String str() {
            if (peek() != '"') throw new IllegalArgumentException("expected string at " + i);
            i++;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    if (e == 'n') b.append('\n'); else if (e == 't') b.append('\t'); else if (e == 'r') b.append('\r');
                    else if (e == 'b') b.append('\b'); else if (e == 'f') b.append('\f');
                    else if (e == 'u') { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    else b.append(e);
                } else b.append(c);
            }
        }
        Double num() {
            int st = i;
            if (peek() == '-') i++;
            while (i < s.length() && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) i++;
            return Double.parseDouble(s.substring(st, i));
        }
    }
}
