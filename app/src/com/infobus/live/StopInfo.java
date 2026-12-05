package com.infobus.live;

import android.content.Context;
import com.infobus.live.logic.Arrivals;
import java.util.ArrayList;
import java.util.List;

/** Everything about one stop: which routes serve it, what arrives next, and which live buses are near it now. */
final class StopInfo {
    interface Cb { void done(List<Model.Route> routes, List<Model.Pred> preds); }

    private StopInfo() {}

    /** Routes serving the stop (routesatstation) + live arrivals (prediction), then callback on the main thread. */
    static void load(Context c, final Model.Station st, final Cb cb) {
        if (App.state.city == null) { cb.done(new ArrayList<Model.Route>(), new ArrayList<Model.Pred>()); return; }
        final int cid = App.state.city.id;
        final List<Model.Route>[] routes = new List[1];
        final List<Model.Pred>[] preds = new List[1];
        final int[] pending = {2};
        final Runnable done = new Runnable() {
            @Override public void run() {
                if (--pending[0] > 0) return;
                cb.done(routes[0] == null ? new ArrayList<Model.Route>() : routes[0], preds[0] == null ? new ArrayList<Model.Pred>() : preds[0]);
            }
        };
        Api.get(Api.BASE + "/cities/" + cid + "/stations/" + st.id + "/routesatstation", new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                routes[0] = new ArrayList<>();
                org.json.JSONArray a = Model.arr(res);
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    Model.Route r = App.state.routeById.get(a.optInt(i));
                    if (r != null) routes[0].add(r);
                }
                done.run();
            }
        });
        Api.prediction(cid, st.id, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                preds[0] = Model.preds(res);
                java.util.Collections.sort(preds[0], new java.util.Comparator<Model.Pred>() {
                    @Override public int compare(Model.Pred a, Model.Pred b) { return a.sec - b.sec; }
                });
                done.run();
            }
        });
    }

    /** Live buses of these routes within `radiusM` of the stop, with approaching/passed relative to the stop. */
    static String nearNow(List<Model.Route> routes, Model.Station st, double radiusM) {
        List<Model.Station> fwd = new ArrayList<>(), bwd = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (Model.Route r : routes) {
            List<Model.Station> all = App.state.stationsByRoute.get(r.id);
            if (all == null) continue;
            fwd.clear(); bwd.clear();
            for (Model.Station x : all) (x.forward ? fwd : bwd).add(x);
            for (Model.Bus b : Live.busesFor(r.id)) {
                double d = Model.dist(b.lat, b.lon, st.lat, st.lon);
                if (d > radiusM) continue;
                Arrivals.Info info = Arrivals.evaluate(Geo.stops(fwd), Geo.stops(bwd), Geo.bus(b), st.lat, st.lon, null);
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append("bus ").append(r.number);
                if (Health.isStale(b)) sb.append(" (looks offline)");
                else sb.append(" (").append(d < 1000 ? Math.round(d / 10.0) * 10 + " m" : String.format(java.util.Locale.getDefault(), "%.1f km", d / 1000.0))
                        .append(info.passed ? ", passed" : ", approaching").append(")");
            }
        }
        return sb.toString();
    }
}
