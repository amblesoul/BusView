package com.infobus.live;

import android.content.Context;
import android.content.SharedPreferences;
import com.infobus.live.logic.Config;
import java.util.ArrayList;
import java.util.List;

/** Small preference store: favorites (route + chosen stop), recents, city, map layers. */
public final class Store {
    private final SharedPreferences p;

    public Store(Context c) { p = c.getSharedPreferences("infobus_live", Context.MODE_PRIVATE); }

    private List<Integer> ints(String key) {
        List<Integer> l = new ArrayList<>();
        String s = p.getString(key, "");
        if (s == null || s.isEmpty()) return l;
        for (String part : s.split(",")) {
            try { l.add(Integer.parseInt(part.trim())); } catch (NumberFormatException ignore) {}
        }
        return l;
    }

    private void putInts(String key, List<Integer> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(','); sb.append(l.get(i)); }
        p.edit().putString(key, sb.toString()).apply();
    }

    public List<Integer> favorites() { return ints("fav"); }
    public boolean isFavorite(int id) { return ints("fav").contains(Integer.valueOf(id)); }
    public void toggleFavorite(int id) {
        List<Integer> l = ints("fav");
        if (l.contains(Integer.valueOf(id))) { l.remove(Integer.valueOf(id)); setHidden(id, false); setSelected(id, false); }
        else { l.add(id); setSelected(id, true); }
        putInts("fav", l);
    }

    /** Routes currently shown on the map (independent of favorites). */
    public List<Integer> selected() { return ints("sel"); }
    public boolean isSelected(int id) { return ints("sel").contains(Integer.valueOf(id)); }
    public void setSelected(int id, boolean v) {
        List<Integer> l = ints("sel");
        if (v) { if (!l.contains(Integer.valueOf(id))) l.add(id); } else l.remove(Integer.valueOf(id));
        putInts("sel", l);
    }
    public void toggleSelected(int id) { setSelected(id, !isSelected(id)); }

    /** One-time: existing users keep the routes they had on the map. */
    void migrate() {
        if (!p.contains("sel")) {
            List<Integer> l = ints("fav");
            for (Integer id : ints("hidden")) l.remove(Integer.valueOf(id));
            putInts("sel", l);
        }
    }

    /** Favorites hidden from the map (kept in the list for quick access). */
    public List<Integer> hiddenRoutes() { return ints("hidden"); }
    public boolean isHidden(int id) { return ints("hidden").contains(Integer.valueOf(id)); }
    public void setHidden(int id, boolean hidden) {
        List<Integer> l = ints("hidden");
        if (hidden) { if (!l.contains(Integer.valueOf(id))) l.add(id); } else l.remove(Integer.valueOf(id));
        putInts("hidden", l);
    }
    public void toggleHidden(int id) { setHidden(id, !isHidden(id)); }

    public int stationFor(int routeId) { return p.getInt("station:" + routeId, -1); }
    public void setStationFor(int routeId, int stationId) { p.edit().putInt("station:" + routeId, stationId).apply(); }

    public List<Integer> recents() { return ints("recent"); }
    public void addRecent(int id) {
        List<Integer> l = ints("recent");
        l.remove(Integer.valueOf(id));
        l.add(0, id);
        while (l.size() > 12) l.remove(l.size() - 1);
        putInts("recent", l);
    }
    public void removeRecent(int id) { List<Integer> l = ints("recent"); l.remove(Integer.valueOf(id)); putInts("recent", l); }

    /** Report endpoint (Cloudflare Worker → GitHub issues); latest.json may update it. */
    public String reportUrl() { return Config.reportUrl(); }
    public void setReportUrl(String v) { if (v != null && !v.isEmpty()) p.edit().putString("reportUrl", v).apply(); }   // cache only; Config.reportUrl() is authoritative

    /** Arcade difficulty: 0 easy, 1 medium, 2 hard. */
    public int arcadeDifficulty() { return p.getInt("arcadeDiff", 0); }
    public void setArcadeDifficulty(int v) { p.edit().putInt("arcadeDiff", v).apply(); }

    public int countryId() { return p.getInt("country", 1); }
    public void setCountryId(int id) { p.edit().putInt("country", id).apply(); }
    public int cityId() { return p.getInt("city", 13); }
    public void setCityId(int id) { p.edit().putInt("city", id).apply(); }

    /** Language mode for names: "en" (transliterated), "ru", "kk" (original). */
    public String lang() { return p.getString("lang", "en"); }
    public void setLang(String v) { p.edit().putString("lang", v).apply(); }

    /** Appearance: 0 = system, 1 = light, 2 = dark. */
    public int themeMode() { return p.getInt("theme", 0); }
    public void setThemeMode(int v) { p.edit().putInt("theme", v).apply(); }

    public List<Integer> mapRoutes() { return ints("mapRoutes"); }
    /** true = map shows favorites + recent automatically; false = only the explicitly chosen routes. */
    public boolean mapAuto() { return p.getBoolean("mapAuto", true); }
    public void setMapAuto(boolean v) { p.edit().putBoolean("mapAuto", v).apply(); }
    public void toggleMapRoute(int id) {
        List<Integer> l = ints("mapRoutes");
        if (l.contains(Integer.valueOf(id))) l.remove(Integer.valueOf(id)); else l.add(id);
        putInts("mapRoutes", l);
    }
    public void setMapRoutes(List<Integer> ids) { putInts("mapRoutes", ids); }
}
