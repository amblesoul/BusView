package com.infobus.live.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The friend list as persisted on the phone: id, display name, the shared key (never uploaded), and the last
 * location we decrypted for them. Pure Java so it is testable on the JVM.
 */
public final class FriendList {
    public static final class Friend {
        public final String id;
        public String name, key;
        public double lat, lon;
        public float acc;
        public long t;
        public boolean paused;      // they stopped sharing (we received a "paused" marker)
        public boolean showOnMap = true;
        public Friend(String id, String name, String key) { this.id = id; this.name = name; this.key = key; }
    }

    private final List<Friend> list = new ArrayList<Friend>();

    public boolean isEmpty() { return list.isEmpty(); }
    public int size() { return list.size(); }
    public List<Friend> all() { return new ArrayList<Friend>(list); }

    public Friend get(String id) {
        for (Friend f : list) if (f.id.equals(id)) return f;
        return null;
    }

    public void put(Friend f) {
        Friend old = get(f.id);
        if (old != null) list.remove(old);
        list.add(f);
    }

    public void remove(String id) {
        Friend f = get(id);
        if (f != null) list.remove(f);
    }

    public String toJson() {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            Friend f = list.get(i);
            if (i > 0) b.append(',');
            b.append("{\"id\":").append(q(f.id)).append(",\"name\":").append(q(f.name)).append(",\"key\":").append(q(f.key))
             .append(",\"lat\":").append(f.lat).append(",\"lon\":").append(f.lon).append(",\"acc\":").append(f.acc)
             .append(",\"t\":").append(f.t).append(",\"paused\":").append(f.paused).append(",\"show\":").append(f.showOnMap).append('}');
        }
        return b.append(']').toString();
    }

    @SuppressWarnings("unchecked")
    public static FriendList parse(String json) {
        FriendList l = new FriendList();
        if (json == null) return l;
        try {
            Object o = MiniJson.parse(json);
            if (!(o instanceof List)) return l;
            for (Object e : (List<Object>) o) {
                if (!(e instanceof Map)) continue;
                Map<String, Object> m = (Map<String, Object>) e;
                String id = MiniJson.str(m.get("id"), null);
                if (id == null) continue;
                Friend f = new Friend(id, MiniJson.str(m.get("name"), ""), MiniJson.str(m.get("key"), ""));
                f.lat = MiniJson.num(m.get("lat"), 0); f.lon = MiniJson.num(m.get("lon"), 0);
                f.acc = (float) MiniJson.num(m.get("acc"), 0); f.t = (long) MiniJson.num(m.get("t"), 0);
                f.paused = MiniJson.bool(m.get("paused"), false); f.showOnMap = MiniJson.bool(m.get("show"), true);
                l.list.add(f);
            }
        } catch (RuntimeException ignore) { /* corrupt: keep what parsed */ }
        return l;
    }

    private static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        String v = s == null ? "" : s;
        for (char c : v.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) { b.append((char) 92).append('u'); String h = Integer.toHexString(c); for (int k = h.length(); k < 4; k++) b.append('0'); b.append(h); }
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
