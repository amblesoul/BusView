package com.infobus.live;

import com.infobus.live.logic.Arrivals;
import java.util.ArrayList;
import java.util.List;

/* Bridges the API models to the pure-geometry Arrivals logic. */
final class Geo {
    private Geo() {}

    static List<Arrivals.Stop> stops(List<Model.Station> in) {
        List<Arrivals.Stop> out = new ArrayList<Arrivals.Stop>();
        if (in != null) for (Model.Station s : in) out.add(new Arrivals.Stop(String.valueOf(s.id), s.displayName(), s.lat, s.lon, s.forward));
        return out;
    }

    static Arrivals.Bus bus(Model.Bus b) { return new Arrivals.Bus(b.lat, b.lon, b.direction, b.speed); }
}
