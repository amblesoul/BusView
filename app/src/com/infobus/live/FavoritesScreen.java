package com.infobus.live;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Favorites tab = the routes currently selected on the map (highlighted). Tap a row to deselect, › for details. */
public final class FavoritesScreen extends Screen {
    private final LinearLayout cards;
    private final TextView title;
    private final Map<Integer, Widgets.Card> cardMap = new HashMap<>();
    private final Map<Integer, Integer> loadToken = new HashMap<>();
    private final Map<Integer, List<Model.Bus>> lastBuses = new HashMap<>();
    private final Map<Integer, Integer> fails = new HashMap<>();
    private View empty;
    private TextView clearAll;

    public FavoritesScreen(Context c) {
        super(c);
        content.setPadding(dp(12), dp(2), dp(12), dp(12));
        TextView[] t = new TextView[1];
        LinearLayout head = Widgets.sectionHeader(c, t, "Favorites", "All buses", new View.OnClickListener() {
            @Override public void onClick(View v) { if (host != null) host.showPage(2); }
        });
        clearAll = Ui.chip(c, "Clear", R.drawable.ic_close);
        clearAll.setTextColor(Theme.get().orange);
        clearAll.setBackground(Ui.rippleOver(Ui.outlined(Theme.get().surface, 15, Theme.get().orange, 1f), 15));
        clearAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (Integer id : App.store.selected()) App.store.setSelected(id, false);
                refresh();
                if (host != null) host.selectionChanged();
                if (host != null) host.toast("Map cleared — tap routes to show them again");
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.rightMargin = dp(6);
        head.addView(clearAll, head.getChildCount() - 1, clp);
        content.addView(head);
        title = t[0];
        cards = Ui.col(c);
        content.addView(cards);
    }

    @Override public void onShow() { refresh(); }

    @Override public void refresh() {
        List<Integer> favs = App.store.favorites();
        title.setText(favs.isEmpty() ? "Favorites" : "Favorites · " + favs.size());
        int sel = App.store.selected().size();
        clearAll.setVisibility(sel >= 2 ? View.VISIBLE : View.GONE);
        clearAll.setText("Clear (" + sel + ")");
        if (App.state.city == null) {
            showEmpty(R.drawable.ic_pin, "Choose a city", "Tap the city name at the top to start tracking buses.");
            return;
        }
        if (App.state.routes.isEmpty()) {
            showEmpty(R.drawable.ic_bus, "Loading routes…", "Live information will appear in a moment.");
            return;
        }
        clearEmpty();
        for (Integer id : new ArrayList<>(cardMap.keySet())) {
            if (!favs.contains(id)) { cards.removeView(cardMap.get(id).view); cardMap.remove(id); }
        }
        for (int i = 0; i < favs.size(); i++) {
            final int id = favs.get(i);
            final Model.Route r = App.state.routeById.get(id);
            if (r == null) continue;
            Widgets.Card k = cardMap.get(id);
            if (k == null) {
                k = Widgets.card(getContext());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(6);
                cards.addView(k.view, lp);
                cardMap.put(id, k);
                k.view.setClickable(true);
                k.view.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { if (host != null) host.openRoute(id, -1); }   // quick access
                });
                k.star.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleFavorite(id); refresh(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast("Removed from favorites");
                    }
                });
                k.eye.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleSelected(id); refresh(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isSelected(id) ? "Route " + r.number + " shown on the map" : "Route " + r.number + " hidden from the map");
                    }
                });
            }
            if (!lastBuses.containsKey(id)) Widgets.bind(k, r, "Updating…", "", 0, true, App.store.isSelected(id));
            load(cardMap.get(id), r);
        }
        if (cardMap.isEmpty()) {
            empty = Widgets.emptyState(getContext(), R.drawable.ic_star_off, "No favorites yet",
                    "Tap the star on any route in All Buses. Favorites live here for one-tap access; the eye icon decides which ones appear on the map.");
            cards.addView(empty);
        }
        if (host != null) host.selectionChanged();
    }

    private void showEmpty(int icon, String t, String x) {
        clearEmpty();
        for (Integer id : new ArrayList<>(cardMap.keySet())) cards.removeView(cardMap.get(id).view);
        cardMap.clear();
        empty = Widgets.emptyState(getContext(), icon, t, x);
        cards.addView(empty);
    }

    private void clearEmpty() {
        if (empty != null) { cards.removeView(empty); empty = null; }
    }

    /** Buses every 5 s; geometry vs your location decides arriving/passed. Keeps the last good data through hiccups. */
    private void load(final Widgets.Card card, final Model.Route r) {
        if (App.state.city == null) return;
        final int cid = App.state.city.id;
        final int token = (loadToken.containsKey(r.id) ? loadToken.get(r.id) : 0) + 1;
        loadToken.put(r.id, token);
        if (App.state.stationsByRoute.get(r.id) == null) {
            Api.stations(cid, r.id, new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (res != null) App.state.stationsByRoute.put(r.id, Model.stations(res));
                }
            });
        }
        Api.buses(cid, r.id, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (loadToken.get(r.id) != token || card.view.getParent() == null) return;
                if (res == null) {
                    int f = (fails.containsKey(r.id) ? fails.get(r.id) : 0) + 1;
                    fails.put(r.id, f);
                    List<Model.Bus> last = lastBuses.get(r.id);
                    if (last != null) render(card, r, last);
                    else if (f >= 3) Widgets.bind(card, r, "Live data unavailable", "Offline", Theme.get().gray, true, App.store.isSelected(r.id));
                    return;
                }
                fails.put(r.id, 0);
                List<Model.Bus> buses = Widgets.live(Model.buses(res));
                lastBuses.put(r.id, buses);
                render(card, r, buses);
            }
        });
    }

    private void render(Widgets.Card card, Model.Route r, List<Model.Bus> buses) {
        List<Model.Station> st = App.state.stationsByRoute.get(r.id);
        boolean shown = App.store.isSelected(r.id);
        if (st == null || st.isEmpty()) { Widgets.bind(card, r, buses.size() + " live", buses.isEmpty() ? "No buses" : buses.size() + " live", buses.isEmpty() ? Theme.get().gray : Theme.get().blue, true, shown); return; }
        android.location.Location l = Loc.last(getContext());
        double ulat, ulon;
        if (l != null) { ulat = l.getLatitude(); ulon = l.getLongitude(); }
        else { Model.Station ref = st.get(0); ulat = ref.lat; ulon = ref.lon; }
        Widgets.Status s = Widgets.status(r, buses, null, st, -1, ulat, ulon);
        String sub = s.sub + (l != null && !s.stopName.isEmpty() ? " · " + s.stopName : "");
        Widgets.bind(card, r, sub, s.label, s.color, true, shown);
    }
}
