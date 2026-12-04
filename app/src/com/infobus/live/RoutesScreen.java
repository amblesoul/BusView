package com.infobus.live;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** All Buses tab: searchable list of every route in the city with a favorite toggle. */
public final class RoutesScreen extends Screen {
    private final EditText search;
    private final LinearLayout list;
    private final Map<Integer, Widgets.Card> cardMap = new HashMap<>();
    private final Map<Integer, Boolean> shown = new HashMap<>();
    private String query = "";
    private boolean emptyShown;

    public RoutesScreen(Context c) {
        super(c);
        content.setPadding(dp(12), dp(10), dp(12), dp(12));
        Theme t = Theme.get();
        FrameLayout box = new FrameLayout(c);
        box.setBackground(Ui.rounded(t.surface, 12));
        ImageView magnifier = Ui.icon(c, R.drawable.ic_search, t.onSurfaceVariant, 18);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER_VERTICAL);
        mp.leftMargin = Ui.dp(12);
        box.addView(magnifier, mp);
        search = new EditText(c);
        search.setHint("Search route or street");
        search.setHintTextColor(t.onSurfaceVariant);
        search.setTextSize(14);
        search.setTypeface(Ui.REGULAR);
        search.setTextColor(t.onSurface);
        search.setBackgroundColor(0);
        search.setPadding(Ui.dp(38), 0, Ui.dp(12), 0);
        search.setIncludeFontPadding(false);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(search);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(42));
        bp.bottomMargin = dp(6);
        box.setLayoutParams(bp);
        content.addView(box);
        list = Ui.col(c);
        content.addView(list);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim().toLowerCase(Locale.getDefault());
                rebuild();
            }
        });
    }

    public void focusSearch() {
        search.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
    }

    @Override public void onShow() { rebuild(); }

    @Override public void refresh() { if (host != null) rebuild(); }

    private boolean matches(Model.Route r) {
        if (query.isEmpty()) return true;
        boolean digits = true;
        for (int i = 0; i < query.length(); i++) if (!Character.isDigit(query.charAt(i))) { digits = false; break; }
        if (digits) return r.number.trim().startsWith(query);   // "21" means route 21, never "…SSh#21"
        return r.number.toLowerCase(Locale.getDefault()).startsWith(query)
                || r.name.toLowerCase(Locale.getDefault()).contains(query)
                || r.startStation.toLowerCase(Locale.getDefault()).contains(query)
                || r.endStation.toLowerCase(Locale.getDefault()).contains(query);
    }

    private void rebuild() {
        Theme t = Theme.get();
        if (App.state.city == null) { showEmpty(R.drawable.ic_pin, "Choose a city", "Tap the city name at the top to pick your city."); return; }
        if (App.state.routes.isEmpty()) { showEmpty(R.drawable.ic_bus, "Loading routes…", "Live information will appear in a moment."); return; }
        hideEmpty();
        java.util.ArrayList<Model.Route> rs = new ArrayList<>();
        for (int i = 0; i < App.state.routes.size(); i++) if (matches(App.state.routes.get(i))) rs.add(App.state.routes.get(i));
        if (rs.isEmpty()) { showEmpty(R.drawable.ic_search, "No matching routes", "Try another route number or street name."); return; }
        // make sure every matching route has a card, then attach them in order
        for (int i = 0; i < rs.size(); i++) {
            final Model.Route r = rs.get(i);
            Widgets.Card k = cardMap.get(r.id);
            if (k == null) {
                k = Widgets.card(getContext());
                cardMap.put(r.id, k);
                k.view.setClickable(true);
                k.view.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {   // toggle on the map, keep browsing
                        App.store.toggleSelected(r.id); rebuild(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isSelected(r.id) ? "Route " + r.number + " on the map" : "Route " + r.number + " off the map");
                    }
                });
                k.view.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { if (host != null) host.openRoute(r.id, -1); return true; }
                });
                k.star.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleFavorite(r.id); rebuild(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isFavorite(r.id) ? "Route " + r.number + " added to favorites and shown on the map" : "Removed from favorites");
                    }
                });
                k.eye.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        App.store.toggleSelected(r.id); rebuild(); if (host != null) host.selectionChanged();
                        if (host != null) host.toast(App.store.isSelected(r.id) ? "Route " + r.number + " shown on the map" : "Route " + r.number + " hidden from the map");
                    }
                });
            }
            bind(k, r);
            if (shown.get(r.id) != Boolean.TRUE) { list.addView(k.view, i); shown.put(r.id, true); }
            else if (list.indexOfChild(k.view) != i) { list.removeView(k.view); list.addView(k.view, i); }
        }
        for (Integer id : new ArrayList<>(cardMap.keySet())) {
            if (shown.get(id) == Boolean.TRUE) {
                boolean still = false;
                for (int i = 0; i < rs.size(); i++) if (rs.get(i).id == id) { still = true; break; }
                if (!still) { list.removeView(cardMap.get(id).view); shown.put(id, false); }
            }
        }
    }

    private void bind(Widgets.Card k, Model.Route r) {
        Theme t = Theme.get();
        StringBuilder sub = new StringBuilder();
        if (r.interval > 0) sub.append("every ").append(r.interval).append(" min");
        if (!TextUtils.isEmpty(r.startFirst)) sub.append(sub.length() > 0 ? " · " : "").append(r.hours());
        if (sub.length() == 0) sub.append(r.busesOnRoute).append(" live");
        boolean fav = App.store.isFavorite(r.id), sel = App.store.isSelected(r.id);
        Widgets.bind(k, r, sub.toString(), r.busesOnRoute > 0 ? r.busesOnRoute + " live" : "No buses", r.busesOnRoute > 0 ? t.blue : t.gray, fav, sel);
    }

    private void showEmpty(int icon, String title, String text) {
        hideEmpty();
        for (Integer id : shown.keySet()) if (shown.get(id) == Boolean.TRUE) list.removeView(cardMap.get(id).view);
        for (Integer id : new ArrayList<>(shown.keySet())) shown.put(id, false);
        list.addView(Widgets.emptyState(getContext(), icon, title, text));
        emptyShown = true;
    }

    private void hideEmpty() {
        if (emptyShown && list.getChildCount() > 0) { list.removeView(list.getChildAt(list.getChildCount() - 1)); }
        emptyShown = false;
    }
}
