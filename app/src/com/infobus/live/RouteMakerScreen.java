package com.infobus.live;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Route Maker tab: pick two stops and get the buses that connect them. */
public final class RouteMakerScreen extends Screen {
    private final TextView fromBtn, toBtn, resultTitle;
    private final LinearLayout results;
    private final TextView findBtn;
    private final ProgressBar progress;
    private Model.Station from, to;
    private boolean stationsLoading;

    public RouteMakerScreen(Context c) {
        super(c);
        content.setPadding(dp(12), dp(2), dp(12), dp(12));
        TextView[] t = new TextView[1];
        content.addView(Widgets.sectionHeader(c, t, "Trip", null, null));

        Theme th = Theme.get();
        LinearLayout card = Ui.col(c);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        Ui.card(card, th.surface, 16, 1);
        card.addView(label("From"));
        fromBtn = stopButton("Choose a stop");
        fromBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pick(true); }
        });
        card.addView(fromBtn);
        View divider = new View(c);
        divider.setBackgroundColor(th.outlineVariant);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        dp2.topMargin = dp(10); dp2.bottomMargin = dp(10);
        card.addView(divider, dp2);
        card.addView(label("To"));
        toBtn = stopButton("Choose a stop");
        toBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pick(false); }
        });
        card.addView(toBtn);
        content.addView(card);

        LinearLayout actions = Ui.row(c);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(12);
        View swap = Ui.iconButton(c, R.drawable.ic_swap, th.onSurfaceVariant, th.surface, 20);
        swap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Model.Station tmp = from; from = to; to = tmp;
                updateStops();
            }
        });
        actions.addView(swap, new LinearLayout.LayoutParams(dp(40), dp(40)));
        findBtn = Ui.text(c, "Find routes", 14, Ui.MEDIUM, th.onPrimary);
        findBtn.setGravity(Gravity.CENTER);
        findBtn.setBackground(Ui.ripple(th.primary, 20));
        findBtn.setClickable(true);
        findBtn.setElevation(dp(1));
        findBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { find(); }
        });
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        fp.leftMargin = dp(8);
        actions.addView(findBtn, fp);
        content.addView(actions, ap);

        progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        pp.topMargin = dp(12);
        content.addView(progress, pp);

        resultTitle = Ui.text(c, "", 15, Ui.MEDIUM, th.onSurface);
        resultTitle.setVisibility(View.GONE);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(12); rp.bottomMargin = dp(2);
        content.addView(resultTitle, rp);
        results = Ui.col(c);
        content.addView(results);
    }

    private TextView label(String s) {
        TextView l = Ui.text(getContext(), s, 11, Ui.MEDIUM, Theme.get().onSurfaceVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        l.setLayoutParams(lp);
        return l;
    }

    private TextView stopButton(String text) {
        TextView b = Ui.text(getContext(), text, 14, Ui.REGULAR, Theme.get().onSurfaceVariant);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.setCompoundDrawablePadding(dp(8));
        b.setCompoundDrawablesRelative(Ui.scaledIcon(R.drawable.ic_pin, Theme.get().primary, 16), null, Ui.scaledIcon(R.drawable.ic_chevron, Theme.get().onSurfaceVariant, 16), null);
        b.setBackground(Ui.ripple(Theme.get().surfaceVariant, 12));
        b.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        b.setLayoutParams(lp);
        return b;
    }

    @Override public void onShow() { loadStations(); }

    private void loadStations() {
        if (App.state.allStations != null || App.state.city == null || stationsLoading) return;
        stationsLoading = true;
        final int cid = App.state.city.id;
        Api.allStations(cid, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                stationsLoading = false;
                if (err != null || res == null) return;
                List<Model.Station> all = Model.stations(res), located = new ArrayList<>();
                for (int i = 0; i < all.size(); i++) if (all.get(i).lat != 0 || all.get(i).lon != 0) located.add(all.get(i));
                App.state.allStations = located;
            }
        });
    }

    private void pick(final boolean isFrom) {
        if (App.state.allStations == null) {
            loadStations();
            if (host != null) host.toast("Stops are still loading…");
            return;
        }
        if (!(getContext() instanceof Activity)) return;
        Dialogs.pickStop((Activity) getContext(), new Dialogs.StopCb() {
            @Override public void onPick(Model.Station s) {
                if (s == null) return;
                if (isFrom) from = s; else to = s;
                updateStops();
            }
        });
    }

    private void updateStops() {
        Theme t = Theme.get();
        fromBtn.setText(from == null ? "Choose a stop" : from.displayName());
        fromBtn.setTextColor(from == null ? t.onSurfaceVariant : t.onSurface);
        toBtn.setText(to == null ? "Choose a stop" : to.displayName());
        toBtn.setTextColor(to == null ? t.onSurfaceVariant : t.onSurface);
    }

    private void find() {
        if (from == null || to == null) { if (host != null) host.toast("Choose where you are and where you go"); return; }
        final int cid = App.state.city.id;
        progress.setVisibility(View.VISIBLE);
        findBtn.setAlpha(0.6f);
        resultTitle.setVisibility(View.GONE);
        results.removeAllViews();
        Api.paths(cid, from.lat, from.lon, to.lat, to.lon, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                progress.setVisibility(View.GONE);
                findBtn.setAlpha(1f);
                if (err != null || res == null) { if (host != null) host.toast("Couldn't plan the trip: " + err); return; }
                render(Model.paths(res));
            }
        });
    }

    private void render(List<List<Model.Leg>> options) {
        Theme t = Theme.get();
        results.removeAllViews();
        if (options.isEmpty()) {
            resultTitle.setVisibility(View.GONE);
            results.addView(Widgets.emptyState(getContext(), R.drawable.ic_route, "No direct bus found", "Try stops that are a bit further apart or closer together."));
            return;
        }
        resultTitle.setText(options.size() + (options.size() == 1 ? " option" : " options") + " · tap to open the route");
        resultTitle.setVisibility(View.VISIBLE);
        for (int i = 0; i < options.size(); i++) {
            final List<Model.Leg> legs = options.get(i);
            LinearLayout card = Ui.col(getContext());
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(6);
            Ui.card(card, t.surface, 16, 1);
            if (options.size() > 1) {
                TextView opt = Ui.text(getContext(), "Option " + (i + 1), 11, Ui.MEDIUM, t.onSurfaceVariant);
                card.addView(opt);
            }
            for (int j = 0; j < legs.size(); j++) {
                final Model.Leg leg = legs.get(j);
                if (leg == null || leg.routeId == 0) continue;
                LinearLayout row = Ui.row(getContext());
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView badge = Ui.text(getContext(), leg.routeNumber, 13, Ui.MEDIUM, t.onPrimary);
                badge.setGravity(Gravity.CENTER);
                badge.setBackground(Ui.rounded(t.primary, 10));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(36), dp(36));
                row.addView(badge, bp);
                LinearLayout col = Ui.col(getContext());
                LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                colp.leftMargin = dp(12);
                TextView title = Ui.text(getContext(), "Bus " + leg.routeNumber + " · " + Translit.t(leg.routeName), 14, Ui.MEDIUM, t.onSurface);
                title.setMaxLines(2);
                TextView sub = Ui.text(getContext(), Translit.t(leg.depName) + " → " + Translit.t(leg.arrName) + " · " + leg.numStops + " stops", 12, Ui.REGULAR, t.onSurfaceVariant);
                sub.setMaxLines(2);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                sp.topMargin = dp(2);
                col.addView(title); col.addView(sub, sp);
                row.addView(col, colp);
                if (j > 0) {
                    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rp.topMargin = dp(10);
                    card.addView(row, rp);
                } else card.addView(row);
                row.setBackground(Ui.ripple(t.surface, 14));
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { if (host != null) host.openRoute(leg.routeId, -1); }
                });
            }
            results.addView(card, cp);
        }
    }
}
