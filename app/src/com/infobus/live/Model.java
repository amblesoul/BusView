package com.infobus.live;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Data models parsed straight from the infobus.kz JSON. */
public final class Model {
    private Model() {}

    public static final class Country {
        public int id; public String code = "", name = "";
        public static Country parse(JSONObject o) {
            Country c = new Country();
            c.id = o.optInt("id"); c.code = o.optString("code"); c.name = o.optString("name");
            return c;
        }
    }

    public static final class City {
        public int id; public String name = "", serviceURL = Api.BASE;
        public String displayName() { return Translit.t(name); }
        public double lat, lon; public int zoom = 13; public String message = "";
        public boolean located;

        public static City parse(JSONObject o) {
            City c = new City();
            c.id = o.optInt("id");
            c.name = o.optString("name");
            c.serviceURL = o.optString("serviceURL", Api.BASE);
            if (c.serviceURL.isEmpty()) c.serviceURL = Api.BASE;
            if (o.has("lat") && o.has("lon")) {
                c.lat = o.optDouble("lat"); c.lon = o.optDouble("lon");
                c.located = c.lat != 0 || c.lon != 0;
            }
            c.zoom = o.optInt("mapZoom", 13);
            c.message = o.optString("message");
            return c;
        }
    }

    public static final class Route {
        public int id; public String number = "", name = "", location = "";
        public int busesOnRoute, interval, busCount;
        public String startFirst = "", startLast = "", endFirst = "", endLast = "", startStation = "", endStation = "";
        private List<double[]> pts;

        public String title() { return number + " · " + displayName(); }
        public String displayName() { return Translit.t(name); }
        public String hours() { return startFirst + " – " + endLast; }

        /** Polyline points as {lat, lon}; the API stores "lon lat, lon lat, ...". */
        public List<double[]> points() {
            if (pts != null) return pts;
            pts = new ArrayList<>();
            for (String part : location.split(",")) {
                String[] xy = part.trim().split("\\s+");
                if (xy.length >= 2) {
                    try { pts.add(new double[]{Double.parseDouble(xy[1]), Double.parseDouble(xy[0])}); }
                    catch (NumberFormatException ignore) {}
                }
            }
            return pts;
        }

        public static Route parse(JSONObject o) {
            Route r = new Route();
            r.id = o.optInt("busreportRouteId", o.optInt("id"));
            r.number = o.optString("routeNumber");
            r.name = o.optString("routeName");
            r.location = o.optString("location");
            r.busesOnRoute = o.optInt("bussesOnRoute");
            JSONObject s = o.optJSONObject("schedule");
            if (s != null) {
                r.interval = s.optInt("interval");
                r.busCount = s.optInt("busCount");
                JSONObject st = s.optJSONObject("startStation"), en = s.optJSONObject("endStation");
                if (st != null) { r.startFirst = st.optString("firstTime"); r.startLast = st.optString("lastTime"); r.startStation = st.optString("stationName"); }
                if (en != null) { r.endFirst = en.optString("firstTime"); r.endLast = en.optString("lastTime"); r.endStation = en.optString("stationName"); }
            }
            return r;
        }
    }

    public static final class Bus {
        public long id; public int routeId; public String imei = "", name = "";
        public float direction; public double speed, lat, lon;
        public boolean offline, lowFloorMissing;
        public int fillPct, capacity, filling;
        public long updatedAtMs;   // last GPS message from the server (0 when unknown)

        private static long parseTime(String iso) {
            if (iso == null || iso.length() < 19) return 0;
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                return f.parse(iso.substring(0, 19)).getTime();
            } catch (Exception e) { return 0; }
        }

        public static Bus parse(JSONObject o) {
            Bus b = new Bus();
            b.id = o.optLong("id");
            b.routeId = o.optInt("busreportRouteId");
            b.imei = o.optString("imei");
            b.name = o.optString("name");
            b.direction = (float) o.optDouble("direction");
            b.speed = o.optDouble("speed");
            b.lat = o.optDouble("lat");
            b.lon = o.optDouble("lon");
            b.offline = o.optBoolean("offline");
            b.lowFloorMissing = o.optBoolean("invalidAdapted");
            JSONObject f = o.optJSONObject("filling");
            if (f != null) { b.fillPct = f.optInt("percentage"); b.capacity = f.optInt("capacity"); b.filling = f.optInt("filling"); }
            b.updatedAtMs = parseTime(o.optString("updated_at"));
            if (b.updatedAtMs == 0 && f != null) b.updatedAtMs = parseTime(f.optString("updated_at"));
            return b;
        }
    }

    public static final class Station {
        public int id, routeId, seq; public double lat, lon; public String name = ""; public boolean forward = true;
        /** Stop name in the current language mode (transliterated in English mode). */
        public String displayName() { return Translit.t(name); }
        public static Station parse(JSONObject o) {
            Station s = new Station();
            s.id = o.optInt("id");
            s.routeId = o.optInt("routeId");
            s.lat = o.optDouble("lat");
            s.lon = o.optDouble("lon");
            s.name = o.optString("name").trim();
            s.seq = o.optInt("sequenceNumber");
            s.forward = o.optBoolean("directionForward", true);
            return s;
        }
    }

    public static final class Pred {
        public int routeId, stationId, sec; public double distance, speed, avgSpeed;
        public boolean reverse, main; public String imei = "";
        public static Pred parse(JSONObject o) {
            Pred p = new Pred();
            p.routeId = o.optInt("routeId");
            p.stationId = o.optInt("stationId");
            p.sec = o.optInt("prediction");
            p.distance = o.optDouble("distance");
            p.speed = o.optDouble("speed");
            p.avgSpeed = o.optDouble("avgSpeed");
            p.reverse = o.optBoolean("reverse");
            p.main = o.optBoolean("mainPrediction", true);
            p.imei = o.optString("busIMEI");
            return p;
        }
    }

    /** One leg of a route-maker answer: ride route X from A to B. */
    public static final class Leg {
        public int routeId, numStops, depId, arrId; public double depLat, depLon, arrLat, arrLon;
        public String depName = "", arrName = "", routeNumber = "", routeName = "";
        public static Leg parse(JSONObject o) {
            Leg l = new Leg();
            JSONObject d = o.optJSONObject("departure_stop"), a = o.optJSONObject("arrival_stop"), r = o.optJSONObject("route");
            if (d != null) { l.depId = d.optInt("id"); l.depName = d.optString("name"); JSONObject loc = d.optJSONObject("location"); if (loc != null) { l.depLat = loc.optDouble("lat"); l.depLon = loc.optDouble("lng"); } }
            if (a != null) { l.arrId = a.optInt("id"); l.arrName = a.optString("name"); JSONObject loc = a.optJSONObject("location"); if (loc != null) { l.arrLat = loc.optDouble("lat"); l.arrLon = loc.optDouble("lng"); } }
            if (r != null) { l.routeId = r.optInt("id"); l.routeNumber = r.optString("number"); l.routeName = r.optString("name"); }
            l.numStops = o.optInt("num_stops");
            return l;
        }
    }

    // ---- list helpers (tolerate null / wrong types) ----
    public static List<Country> countries(Object o) { List<Country> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(Country.parse(a.optJSONObject(i))); return l; }
    public static List<City> cities(Object o) { List<City> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(City.parse(a.optJSONObject(i))); return l; }
    public static List<Route> routes(Object o) { List<Route> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(Route.parse(a.optJSONObject(i))); return l; }
    public static List<Bus> buses(Object o) { List<Bus> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(Bus.parse(a.optJSONObject(i))); return l; }
    public static List<Station> stations(Object o) { List<Station> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(Station.parse(a.optJSONObject(i))); return l; }
    public static List<Pred> preds(Object o) { List<Pred> l = new ArrayList<>(); JSONArray a = arr(o); if (a != null) for (int i = 0; i < a.length(); i++) l.add(Pred.parse(a.optJSONObject(i))); return l; }

    /** Route-maker answer: a list of options, each option a list of legs. */
    public static List<List<Leg>> paths(Object o) {
        List<List<Leg>> out = new ArrayList<>();
        JSONArray a = arr(o);
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONArray option = arr(a.opt(i));
            if (option == null) continue;
            List<Leg> legs = new ArrayList<>();
            for (int j = 0; j < option.length(); j++) legs.add(Leg.parse(option.optJSONObject(j)));
            out.add(legs);
        }
        return out;
    }

    public static JSONArray arr(Object o) { return o instanceof JSONArray ? (JSONArray) o : null; }
    public static JSONObject obj(Object o) { return o instanceof JSONObject ? (JSONObject) o : null; }

    /** Distance in meters between two coordinates. */
    public static double dist(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371000, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** Shortest distance in meters from a point to the route polyline (0 when the route has no geometry). */
    public static double distToRoute(Route r, double lat, double lon) {
        List<double[]> pts = r.points();
        if (pts.isEmpty()) return 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < pts.size(); i++) best = Math.min(best, dist(lat, lon, pts.get(i)[0], pts.get(i)[1]));
        return best;
    }

    /** Joins the whole-city route↔stop rows with station details: routeId → stops sorted by sequence. */
    public static java.util.Map<Integer, java.util.List<Station>> joinStations(Object rs, Object allStations) {
        java.util.Map<Integer, Station> byId = new java.util.HashMap<>();
        JSONArray all = arr(allStations);
        if (all != null) for (int i = 0; i < all.length(); i++) { Station s = Station.parse(all.optJSONObject(i)); byId.put(s.id, s); }
        java.util.Map<Integer, java.util.List<Station>> out = new java.util.HashMap<>();
        JSONArray rows = arr(rs);
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.optJSONObject(i);
                if (o == null) continue;
                int routeId = o.optInt("routeId"), sid = o.optInt("stationId");
                Station base = byId.get(sid);
                Station s = new Station();
                s.id = sid; s.routeId = routeId; s.seq = o.optInt("sequenceNumber"); s.forward = o.optBoolean("directionForward", true);
                if (base != null) { s.name = base.name; s.lat = base.lat; s.lon = base.lon; }
                java.util.List<Station> l = out.get(routeId);
                if (l == null) { l = new java.util.ArrayList<>(); out.put(routeId, l); }
                l.add(s);
            }
        }
        for (java.util.List<Station> l : out.values()) {
            java.util.Collections.sort(l, new java.util.Comparator<Station>() {
                @Override public int compare(Station a, Station b) { return a.seq - b.seq; }
            });
        }
        return out;
    }
}
