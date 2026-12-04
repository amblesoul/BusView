package com.infobus.live;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Recent tab: routes opened lately. Tap to select/deselect (shown on the map), › for details. */
public final class RecentScreen extends Screen {
    private final LinearLayout cards;
    private final TextView title;
    private final Map<Integer, Widgets.Card> cardMap = new HashMap<>();
    private View empty;

    public RecentScreen(Context c) {
        super(c);
        content.setPadding(dp(12), dp(2), dp(12), dp(12));
        TextView[] t = new TextView[1];
        content.addView(Widgets.sectionHeader(c, t, "Recent", "Clear", new View.OnClickListener() {
            @Override public void onClick(View v) {
                List<Integer> rec = App.store.recents();
                for (int i = 0; i < rec.size(); i++) App.store.removeRecent(rec.get(i));
                refresh();
            }
        }));
        title = t[0];
        cards = Ui.col(c);
        content.addView(cards);
    }

    @Override public void onShow() { refresh(); }

    @Override public void refresh() {
        List<Integer> rec = App.store.recents();
        title.setText(rec.isEmpty() ? "Recent" : "Recent · " + rec.size());
        if (App.state.city == null || App.state.routes.isEmpty()) {
            showEmpty();
            return;
        }
        clearEmpty();
        for (Integer id : new ArrayList<>(cardMap.keySet())) {
            if (!rec.contains(id)) { cards.removeView(cardMap.get(id).view); cardMap.remove(id); }
        }
        Theme t = Theme.get();
        for (int i = 0; i < rec.size(); i++) {
            final int id = rec.get(i);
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
                    @Override public void onClick(View v) {   // toggle on the map, keep browsing
                        App.store.toggleSelected(id); refresh(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isSelected(id) ? "Route " + r.number + " on the map" : "Route " + r.number + " off the map");
                    }
                });
                k.view.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { if (host != null) host.openRoute(id, -1); return true; }
                });
                k.star.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleFavorite(id); refresh(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isFavorite(id) ? "Route " + r.number + " added to favorites" : "Removed from favorites");
                    }
                });
                k.eye.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleSelected(id); refresh(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isSelected(id) ? "Route " + r.number + " shown on the map" : "Route " + r.number + " hidden from the map");
                    }
                });
            }
            StringBuilder sub = new StringBuilder();
            if (r.interval > 0) sub.append("every ").append(r.interval).append(" min");
            if (!r.hours().equals(" – ")) sub.append(sub.length() > 0 ? " · " : "").append(r.hours());
            boolean fav = App.store.isFavorite(id);
            boolean sel = App.store.isSelected(id);
            Widgets.bind(k, r, sub.toString(), sel ? "On map" : (fav ? "Favorite" : (r.busesOnRoute > 0 ? r.busesOnRoute + " live" : "No buses")),
                    sel ? t.green : (r.busesOnRoute > 0 ? t.blue : t.gray), fav, sel);
        }
        if (cardMap.isEmpty()) {
            empty = Widgets.emptyState(getContext(), R.drawable.ic_clock, "No recent routes", "Routes you open will show up here.");
            cards.addView(empty);
        }
    }

    private void showEmpty() {
        clearEmpty();
        for (Integer id : new ArrayList<>(cardMap.keySet())) cards.removeView(cardMap.get(id).view);
        cardMap.clear();
        empty = Widgets.emptyState(getContext(), R.drawable.ic_clock, "No recent routes", "Routes you open will show up here.");
        cards.addView(empty);
    }

    private void clearEmpty() {
        if (empty != null) { cards.removeView(empty); empty = null; }
    }
}
