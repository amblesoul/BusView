package com.infobus.live;

import android.Manifest;
import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import com.infobus.live.logic.Arrivals;
import com.infobus.live.logic.Config;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Route page: full-screen map with every live bus, arrivals at *your* nearest stop, and one stop list. */
public final class RouteDetailActivity extends Activity {
    private int cid, rid;
    private Model.Route route;
    private final List<Model.Station> fwd = new ArrayList<>(), bwd = new ArrayList<>(), dirStops = new ArrayList<>();
    private boolean forward = true;
    private int nearestId = -1;
    private List<Model.Bus> buses = new ArrayList<>();
    private List<Model.Pred> preds = new ArrayList<>();      // merged: nearest stop of each direction (bus arriving/passed)
    private List<Model.Pred> predsHere = new ArrayList<>(); // arrivals at "you are here" only
    private Model.Station watchStop;
    private MapView map;
    private SheetLayout root;
    private FrameLayout pinned;
    private TextView title, sub, stopTitle, stopArrivals, busesTitle, dirToggle, useLocationBtn;
    private ImageView star;
    private LinearLayout busList, stopsList, stopCard;
    private TextView stopRoutes, stopNear;
    private int tickCount;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refreshLive();
            if (++tickCount % 2 == 0) loadPreds();
            timer.postDelayed(this, Config.liveRefreshMs());
        }
    };

    @Override protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(newBase);
        Ui.applyThemeOverride(this, newBase);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        cid = getIntent().getIntExtra("cid", -1);
        rid = getIntent().getIntExtra("rid", -1);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Theme.get().background);
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= 23 && !Theme.get().dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26 && !Theme.get().dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(flags);
        buildUi();
        load();
        timer.postDelayed(tick, Config.liveRefreshMs());
    }

    @Override protected void onResume() {
        super.onResume();
        Loc.start(this, new Loc.Update() { @Override public void onLocation(double lat, double lon) { onUserLocation(lat, lon); } });
    }

    @Override protected void onPause() { Loc.stop(); super.onPause(); }

    @Override protected void onDestroy() { timer.removeCallbacks(tick); super.onDestroy(); }

    private void onUserLocation(double lat, double lon) {
        map.setUserLocation(lat, lon);
        if (watchStop != null) map.setWalkTo(watchStop.lat, watchStop.lon);
        nearestId = nearestIdIn(dirStops);
        renderStops();
        renderStopCard();
        renderBuses();
    }

    /** id of the stop in `dir` nearest to the user (-1 when location is unknown). */
    private int nearestIdIn(List<Model.Station> dir) {
        android.location.Location l = Loc.last(this);
        if (l == null || dir.isEmpty()) return -1;
        if (dir.isEmpty()) return -1;
        int best = 0; double bd = Double.MAX_VALUE;
        for (int k = 0; k < dir.size(); k++) { double d = Model.dist(l.getLatitude(), l.getLongitude(), dir.get(k).lat, dir.get(k).lon); if (d < bd) { bd = d; best = k; } }
        return dir.get(best).id;
    }

    private void buildUi() {
        final Theme t = Theme.get();
        root = new SheetLayout(this);
        root.setBackgroundColor(t.background);
        map = new MapView(this);
        map.minScale = 1 << 10;
        map.listener = new MapView.Listener() {
            @Override public void onTap(double lat, double lon) { map.selectedBusId = -1; map.invalidate(); }
            @Override public void onBusTap(Model.Bus bus) { selectBus(bus); }
            @Override public void onMapTapForTrip(double lat, double lon) {}
            @Override public void onStopTap(Model.Station stop) { selectStop(stop, false); }
        };

        pinned = new FrameLayout(this);
        LinearLayout bar = Ui.row(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.rounded(Ui.withAlpha(t.surface, 0.94f), 0));
        bar.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        View back = Ui.iconButton(this, R.drawable.ic_back, t.onSurface, t.surface, 12);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(36)));
        LinearLayout titles = Ui.col(this);
        title = Ui.text(this, "", 16, Ui.MEDIUM, t.onSurface);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        titles.addView(title);
        titles.addView(sub);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(titles, tp);
        star = Ui.icon(this, R.drawable.ic_star_off, t.onSurfaceVariant, 20);
        star.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        star.setBackground(Ui.ripple(t.surface, 12));
        star.setClickable(true);
        star.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                App.store.toggleFavorite(rid);
                renderStar();
                Live.recompute();
                Ui.toast(RouteDetailActivity.this, App.store.isFavorite(rid) ? "Route on the map" : "Route removed from the map");
            }
        });
        bar.addView(star, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(36)));
        pinned.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout sheet = Ui.col(this);
        sheet.setBackground(Ui.rounded(t.surfaceContainer, 22));
        sheet.setElevation(Ui.dp(6));
        sheet.setClipToOutline(true);
        LinearLayout handle = SheetLayout.handleZone(this);
        sheet.addView(handle);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = Ui.col(this);
        content.setPadding(Ui.dp(14), Ui.dp(2), Ui.dp(14), Ui.dp(16));
        scroll.addView(content);
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        stopCard = Ui.col(this);
        stopCard.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        stopCard.setBackground(Ui.rounded(t.surface, 14));
        TextView lbl = Ui.text(this, "YOUR STOP", 10, Ui.MEDIUM, t.onSurfaceVariant);
        lbl.setTag(Boolean.TRUE);
        stopCard.addView(lbl);
        stopCard.setTag(lbl);
        stopTitle = Ui.text(this, "Locating…", 15, Ui.MEDIUM, t.onSurface);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(-2, -2); p1.topMargin = Ui.dp(3);
        stopCard.addView(stopTitle, p1);
        stopArrivals = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        stopCard.addView(stopArrivals, p1);
        useLocationBtn = Ui.text(this, "Use my location", 13, Ui.MEDIUM, t.primary);
        useLocationBtn.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(4));
        useLocationBtn.setBackground(Ui.ripple(t.surface, 8));
        useLocationBtn.setClickable(true);
        useLocationBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Loc.request(RouteDetailActivity.this); }
        });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-2, -2); up.topMargin = Ui.dp(4);
        stopCard.addView(useLocationBtn, up);
        stopRoutes = Ui.text(this, "", 12, Ui.MEDIUM, t.primary);
        stopNear = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams rp2 = new LinearLayout.LayoutParams(-2, -2); rp2.topMargin = Ui.dp(3);
        stopCard.addView(stopRoutes, rp2);
        stopCard.addView(stopNear, rp2);
        content.addView(stopCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView[] bt = new TextView[1];
        content.addView(Widgets.sectionHeader(this, bt, "Live buses", null, null));
        busesTitle = bt[0];
        busList = Ui.col(this);
        content.addView(busList);

        LinearLayout stopsRow = Ui.row(this);
        stopsRow.setGravity(Gravity.CENTER_VERTICAL);
        stopsRow.setPadding(Ui.dp(18), Ui.dp(6), Ui.dp(12), Ui.dp(2));
        TextView st = Ui.text(this, "Stops", 18, Ui.SERIF, t.onSurface);
        stopsRow.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
        dirToggle = Ui.text(this, "⇄ Other direction", 12, Ui.MEDIUM, t.primary);
        dirToggle.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        dirToggle.setBackground(Ui.ripple(t.surface, 8));
        dirToggle.setClickable(true);
        dirToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleDir(); }
        });
        stopsRow.addView(dirToggle);
        content.addView(stopsRow);
        stopsList = Ui.col(this);
        content.addView(stopsList);

        root.setParts(map, pinned, sheet, handle);
        root.setSheetListener(new SheetLayout.SheetListener() {
            @Override public void onSheet(int topPx, int heightPx) { map.setViewportInsets(pinned.getHeight(), heightPx); }
        });
        setContentView(root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                root.setPadding(0, insets.getSystemWindowInsetTop(), 0, MainActivity.bottomInset(insets));
                return insets;
            }
        });
        root.post(new Runnable() {
            @Override public void run() { map.setViewportInsets(pinned.getHeight(), root.getSheetHeight()); }
        });
    }

    private void renderStar() {
        Theme t = Theme.get();
        boolean fav = App.store.isFavorite(rid);
        star.setImageResource(fav ? R.drawable.ic_star : R.drawable.ic_star_off);
        star.setImageTintList(ColorStateList.valueOf(fav ? t.primary : t.onSurfaceVariant));
    }

    private void load() {
        route = App.state.routeById.get(rid);
        if (route == null) {
            Api.routes(cid, new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    for (Model.Route r : Model.routes(res)) if (r.id == rid) route = r;
                    if (route != null) load(); else finish();
                }
            });
            return;
        }
        title.setText(route.title());
        renderStar();
        map.setRoutes(Collections.singletonList(route));
        useLocationBtn.setVisibility(Loc.granted(this) ? View.GONE : View.VISIBLE);
        List<Model.Station> cached = App.state.stationsByRoute.get(rid);
        if (cached != null) onStations(cached);
        else Api.stations(cid, rid, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res != null) onStations(Model.stations(res));
            }
        });
        refreshLive();
    }

    private void onStations(List<Model.Station> list) {
                fwd.clear(); bwd.clear();
                for (Model.Station s : list) (s.forward ? fwd : bwd).add(s);
                Comparator<Model.Station> bySeq = new Comparator<Model.Station>() {
                    @Override public int compare(Model.Station a, Model.Station b) { return a.seq - b.seq; }
                };
                Collections.sort(fwd, bySeq);
                Collections.sort(bwd, bySeq);
                App.state.stationsByRoute.put(rid, allStops());
                forward = !fwd.isEmpty();
                applyDir();
                map.post(new Runnable() {
                    @Override public void run() { map.fitToRoutes(28); }
                });
                int forced = getIntent().getIntExtra("sid", -1);
                if (forced < 0) forced = App.store.stationFor(rid);
                Model.Station pick = null;
                for (Model.Station s : allStops()) if (s.id == forced) pick = s;
                if (pick == null) pick = Loc.pickStop(RouteDetailActivity.this, allStops());
                if (pick != null) selectStop(pick, false);
                loadPreds();
    }

    private List<Model.Station> allStops() {
        List<Model.Station> all = new ArrayList<>(fwd);
        all.addAll(bwd);
        return all;
    }

    private void applyDir() {
        dirStops.clear();
        dirStops.addAll(forward ? fwd : bwd);
        if (dirStops.isEmpty()) { dirStops.addAll(forward ? bwd : fwd); }
        map.setStops(allStops(), dirStops);   // every stop on the map; the shown direction in primary
        dirToggle.setVisibility(fwd.isEmpty() || bwd.isEmpty() ? View.GONE : View.VISIBLE);
        nearestId = nearestIdIn(dirStops);
        renderStops();
    }

    /** Switch direction: "you are here" follows the nearest stop of that direction. */
    private void toggleDir() {
        forward = !forward;
        applyDir();
        Model.Station n = null;
        for (Model.Station st : dirStops) if (st.id == nearestId) n = st;
        if (n != null) selectStop(n, false);
    }

    private void selectStop(Model.Station s, boolean moveMap) {
        watchStop = s;
        map.selectedStopId = s.id;
        map.setWalkTo(s.lat, s.lon);
        renderStops();
        loadPreds();
        loadStopInfo(s);
        if (moveMap) map.animateTo(s.lat, s.lon, Math.max(map.getScale(), 1L << 16), 500);
    }

    private void loadPreds() {
        if (watchStop == null) return;
        final List<Model.Station> probe = new ArrayList<>();
        probe.add(watchStop);
        android.location.Location l = Loc.last(this);
        if (l != null) {
            Model.Station sf = Loc.nearest(fwd, l.getLatitude(), l.getLongitude()), sb = Loc.nearest(bwd, l.getLatitude(), l.getLongitude());
            if (sf != null && sf.id != watchStop.id) probe.add(sf);
            if (sb != null && sb.id != watchStop.id && (sf == null || sb.id != sf.id)) probe.add(sb);
        }
        final List<Model.Pred> merged = new ArrayList<>(), here = new ArrayList<>();
        final int[] pending = {probe.size()};
        for (final Model.Station ps : probe) {
            Api.prediction(cid, ps.id, new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (res != null) for (Model.Pred p : Model.preds(res)) {
                        if (p.routeId != rid) continue;
                        merged.add(p);
                        if (ps.id == watchStop.id) here.add(p);
                    }
                    if (--pending[0] > 0) return;
                    Comparator<Model.Pred> bySec = new Comparator<Model.Pred>() {
                        @Override public int compare(Model.Pred a, Model.Pred b) { return a.sec - b.sec; }
                    };
                    Collections.sort(merged, bySec);
                    Collections.sort(here, bySec);
                    preds = merged;
                    predsHere = here;
                    renderStopCard();
                    renderBuses();
                }
            });
        }
    }

    private int stopInfoToken;

    /** Routes serving this stop + live buses near it right now. */
    private void loadStopInfo(final Model.Station s) {
        final int token = ++stopInfoToken;
        stopRoutes.setText("Routes here: …");
        stopNear.setText("");
        StopInfo.load(this, s, new StopInfo.Cb() {
            @Override public void done(List<Model.Route> routes, List<Model.Pred> preds) {
                if (token != stopInfoToken || watchStop == null || watchStop.id != s.id) return;
                StringBuilder r = new StringBuilder();
                for (Model.Route route : routes) { if (r.length() > 0) r.append(" · "); r.append(route.number); }
                stopRoutes.setText(routes.isEmpty() ? "No routes listed for this stop" : "Routes here: " + r);
                String near = StopInfo.nearNow(routes, s, 700);
                stopNear.setText(near.isEmpty() ? "No live bus within 700 m right now" : "Near now: " + near);
            }
        });
    }

    private void refreshLive() {
        Api.buses(cid, rid, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res == null || route == null) return;
                buses = Widgets.live(Model.buses(res));
                Health.observe(buses);
                map.updateRoute(rid, buses);
                String stats = buses.size() + (buses.size() == 1 ? " live bus" : " live buses");
                if (route.interval > 0) stats += " · every " + route.interval + " min";
                if (!route.startFirst.isEmpty()) stats += " · " + route.startFirst + "–" + route.endLast;
                sub.setText(stats);
                busesTitle.setText("Live buses · " + buses.size());
                renderBuses();
            }
        });
    }

    private String busName(String imei) {
        for (Model.Bus b : buses) if (b.imei.equals(imei)) return b.name;
        return "";
    }

    private void renderStopCard() {
        if (watchStop == null) return;
        String name = watchStop.displayName();
        Location l = Loc.last(this);
        TextView lbl = (TextView) stopCard.getTag();
        if (l != null) {
            double d = Model.dist(l.getLatitude(), l.getLongitude(), watchStop.lat, watchStop.lon);
            name += " · " + Loc.meters(d) + (d < 1500 ? " from you" : " from you (nearest)");
            lbl.setText(watchStop.id == nearestId ? (d < 1500 ? "YOU ARE HERE" : "NEAREST STOP TO YOU") : "VIEWING");
        } else lbl.setText("YOUR STOP");
        stopTitle.setText(name);
        if (predsHere.isEmpty()) {
            // no prediction for this stop: fall back to geometry so the card never contradicts the list
            Arrivals.Info best = null;
            List<Arrivals.Stop> fwdG = Geo.stops(fwd), bwdG = Geo.stops(bwd);   // fwd/bwd (fields) are the two Model.Station lists
            for (Model.Bus b : buses) {
                if (Health.isStale(b)) continue;
                Arrivals.Info i = Arrivals.evaluate(fwdG, bwdG, Geo.bus(b), watchStop.lat, watchStop.lon, null);
                if (!i.passed && !i.uncertain && (best == null || i.etaSec < best.etaSec)) best = i;
            }
            if (best != null) { stopArrivals.setText("Nearest live bus: " + best.stopsAway + (best.stopsAway == 1 ? " stop" : " stops") + " away · ~" + Widgets.mins(best.etaSec) + " (estimate)"); return; }
            Model.Bus stale = null;
            for (Model.Bus b : buses) if (Health.isStale(b)) { stale = b; break; }
            if (stale != null) { stopArrivals.setText("The only live bus looks offline (" + Health.staleReason(stale) + ")"); return; }
            stopArrivals.setText(buses.isEmpty() ? "No live buses on this route right now" : "All live buses have passed this stop");
            return;
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(3, predsHere.size());
        for (int i = 0; i < n; i++) {
            Model.Pred p = predsHere.get(i);
            if (i > 0) sb.append("  ·  ");
            String bn = busName(p.imei);
            sb.append(bn.isEmpty() ? "Bus" : bn).append(" in ").append(Widgets.mins(p.sec));
        }
        stopArrivals.setText(sb.toString());
    }

    /** Signed stops between the bus and your stop along its direction: >0 coming, <0 already passed. */
    private int rawStopsAway(Model.Bus bus) {
        if (watchStop == null) return 0;
        List<Model.Station> dir = watchStop.forward ? fwd : bwd;
        int target = -1;
        for (int i = 0; i < dir.size(); i++) if (dir.get(i).id == watchStop.id) target = i;
        if (target < 0 || dir.isEmpty()) return 0;
        int near = 0; double bd = Double.MAX_VALUE;
        for (int i = 0; i < dir.size(); i++) {
            double d = Model.dist(bus.lat, bus.lon, dir.get(i).lat, dir.get(i).lon);
            if (d < bd) { bd = d; near = i; }
        }
        return target - near;
    }

    private int stopsAway(Model.Bus bus) { return Math.max(0, rawStopsAway(bus)); }

    private void renderBuses() {
        Theme t = Theme.get();
        busList.removeAllViews();
        if (buses.isEmpty()) {
            TextView none = Ui.text(this, "No live buses on this route right now", 13, Ui.REGULAR, t.onSurfaceVariant);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(Ui.dp(18), Ui.dp(4), 0, 0);
            busList.addView(none, lp);
            return;
        }
        for (final Model.Bus b : buses) {
            LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(12), Ui.dp(9));
            row.setBackground(Ui.ripple(t.surface, 14));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectBus(b); }
            });
            LinearLayout col = Ui.col(this);
            col.addView(Ui.text(this, b.name, 14, Ui.MEDIUM, t.onSurface));
            android.location.Location loc = Loc.last(this);
            double ulat = loc != null ? loc.getLatitude() : (watchStop != null ? watchStop.lat : 0), ulon = loc != null ? loc.getLongitude() : (watchStop != null ? watchStop.lon : 0);
            Boolean hint = null;
            for (Model.Pred x : preds) if (x.imei.equals(b.imei)) { hint = x.reverse; break; }   // the server knows this bus's direction
            Arrivals.Info geo = watchStop != null ? Arrivals.evaluate(Geo.stops(fwd), Geo.stops(bwd), Geo.bus(b), ulat, ulon, hint) : null;
            String line = "At " + Loc.busAt(allStops(), b) + " · " + Math.round(b.speed) + " km/h";
            if (b.capacity > 0) line += " · fill " + b.fillPct + "% " + Widgets.fillEmoji(b.fillPct);
            double off = route != null ? Model.distToRoute(route, b.lat, b.lon) : 0;
            String stale = Health.staleReason(b);
            if (stale != null) line += " · ⚠ might be offline (" + stale + ")";
            else if (off > 80) line += " · ⚠ off its route";
            String label = null; int color = t.blue;
            Model.Pred p = null;
            for (Model.Pred x : preds) if (x.imei.equals(b.imei)) { p = x; break; }
            if (stale != null) { label = "Offline?"; color = t.gray; }
            else if (p != null) { label = p.sec <= 60 ? "Arriving" : "In " + Widgets.mins(p.sec); color = t.green; }
            else if (geo != null && !geo.passed) { label = geo.stopsAway == 0 ? "At your stop" : geo.stopsAway + (geo.stopsAway == 1 ? " stop" : " stops"); color = t.blue; }
            else { label = "Passed"; color = t.orange; }
            if (p == null && geo != null) {
                if (geo.passed && geo.stopsAway < 0) line += " · " + (-geo.stopsAway) + (-geo.stopsAway == 1 ? " stop past yours" : " stops past yours");
                else if (!geo.passed && geo.stopsAway > 0) line += " · ~" + Widgets.mins(geo.etaSec) + " to yours";
            }
            String info = line;
            if (label != null) {
                TextView pill = Ui.pill(this, label, color);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(74), -2);
                row.addView(pill, plp);
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = Ui.dp(4);
            busList.addView(row, rp);
        }
    }

    private void selectBus(Model.Bus bus) {
        map.selectedBusId = bus.id;
        map.animateTo(bus.lat, bus.lon, Math.max(map.getScale(), 1L << 16), 500);
    }

    private void renderStops() {
        Theme t = Theme.get();
        stopsList.removeAllViews();
        for (int idx = 0; idx < dirStops.size(); idx++) {
            final Model.Station s = dirStops.get(idx);
            LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(12), Ui.dp(7), Ui.dp(10), Ui.dp(7));
            boolean sel = watchStop != null && s.id == watchStop.id;
            row.setBackground(Ui.ripple(sel ? t.primaryContainer : t.surface, 12));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectStop(s, true); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) { cm.setPrimaryClip(android.content.ClipData.newPlainText("stop", s.displayName())); android.widget.Toast.makeText(RouteDetailActivity.this, "Copied: " + s.displayName(), android.widget.Toast.LENGTH_SHORT).show(); }
                    return true;
                }
            });
            TextView seq = Ui.text(this, String.valueOf(idx + 1), 11, Ui.MEDIUM, sel ? t.onPrimaryContainer : t.onSurfaceVariant);
            seq.setGravity(Gravity.CENTER);
            seq.setBackground(Ui.rounded(sel ? Ui.withAlpha(t.primary, 0.15f) : t.surfaceVariant, 6));
            row.addView(seq, new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24)));
            TextView name = Ui.text(this, s.displayName(), 13, sel ? Ui.MEDIUM : Ui.REGULAR, sel ? t.onPrimaryContainer : t.onSurface);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
            np.leftMargin = Ui.dp(10);
            row.addView(name, np);
            if (sel) row.addView(Ui.text(this, s.id == nearestId ? "you are here" : "viewing", 11, Ui.MEDIUM, t.primary));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = Ui.dp(2);
            stopsList.addView(row, rp);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            useLocationBtn.setVisibility(View.GONE);
            Loc.onPermissionResult(this, true);
            Model.Station s = Loc.pickStop(this, allStops());
            if (s != null) selectStop(s, false);
        }
    }
}
