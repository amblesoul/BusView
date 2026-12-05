package com.infobus.live.logic;

import java.security.SecureRandom;
import java.util.Map;

/** Who this phone is on the relay: a random id, a bearer token, and a display name the user chooses. */
public final class Identity {
    public final String id, token;
    private String name;

    public Identity(String id, String token, String name) { this.id = id; this.token = token; this.name = name; }
    public String name() { return name; }
    public void setName(String n) { name = n == null || n.trim().isEmpty() ? name : n.trim(); }

    public static Identity generate(SecureRandom r) {
        byte[] a = new byte[16], b = new byte[32];
        r.nextBytes(a);
        r.nextBytes(b);
        return new Identity(hex(a), B64.urlEnc(b), "BusView rider");
    }

    public static Identity load(Map<String, String> prefs) {
        String id = prefs.get("id"), token = prefs.get("token"), name = prefs.get("name");
        if (id == null || token == null) return generate(new SecureRandom());
        return new Identity(id, token, name == null ? "BusView rider" : name);
    }

    public void save(Map<String, String> prefs) { prefs.put("id", id); prefs.put("token", token); prefs.put("name", name); }

    private static String hex(byte[] in) {
        StringBuilder b = new StringBuilder();
        for (byte x : in) b.append(String.format("%02x", x & 255));
        return b.toString();
    }
}
