package com.infobus.live;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import com.infobus.live.logic.Arrivals;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Reusable pieces: route rows with selection state + live status, section headers, empty states. */
public final class Widgets {
    private Widgets() {}

    public static String time(long ms) { return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ms)); }

    /** "4 min" style short duration. */
    public static String mins(int sec) {
        if (sec <= 60) return "1 min";
        return (int) Math.ceil(sec / 60.0) + " min";
    }

    public static final class Status {
        public String label = "", sub = "", stopName = "";
        public int color;
        public int arriving = 0, passed = 0, offline = 0;
    }

    /** Live buses only (offline ones are hidden everywhere in the app). */
    public static List<Model.Bus> live(List<Model.Bus> in) {
        List<Model.Bus> out = new ArrayList<>();
        if (in != null) for (int i = 0; i < in.size(); i++) if (!in.get(i).offline) out.add(in.get(i));
        return out;
    }

    /**
     * Live state of a route relative to *you*: geometry decides arriving vs passed (bus heading → travel direction →
     * stops between the bus and the stop nearest to you); predictions, when present, sharpen the ETA.
     */
    public static Status status(Model.Route r, List<Model.Bus> buses, List<Model.Pred> preds, List<Model.Station> stations, int stationId, double userLat, double userLon) {
        Status s = new Status();
        Theme t = Theme.get();
        if (buses == null) buses = new ArrayList<>();
        if (stations == null) stations = new ArrayList<>();
        List<Model.Station> fwdM = new ArrayList<Model.Station>(), bwdM = new ArrayList<Model.Station>();
        for (int i = 0; i < stations.size(); i++) (stations.get(i).forward ? fwdM : bwdM).add(stations.get(i));
        List<Arrivals.Stop> fwd = Geo.stops(fwdM), bwd = Geo.stops(bwdM);
        int bestEta = Integer.MAX_VALUE;
        Arrivals.Stop yourStop = null;
        for (int i = 0; i < buses.size(); i++) {
            Model.Bus b = buses.get(i);
            if (Health.isStale(b)) { s.offline++; continue; }   // off-route / silent for minutes = not arriving
            // the server's "reverse" flag, when this bus has a prediction, says which way it travels — use it
            Model.Pred p = null;
            if (preds != null) for (int j = 0; j < preds.size(); j++) {
                Model.Pred q = preds.get(j);
                if (q.imei.equals(b.imei) && q.routeId == r.id && q.main) { p = q; break; }
            }
            Arrivals.Info info = Arrivals.evaluate(fwd, bwd, Geo.bus(b), userLat, userLon, p == null ? null : Boolean.valueOf(p.reverse));
            if (info.passed) { s.passed++; continue; }
            s.arriving++;
            int eta = p != null ? Math.min(info.etaSec, p.sec) : info.etaSec;
            if (eta < bestEta) { bestEta = eta; yourStop = info.yourStop; }
        }
        s.stopName = yourStop == null ? "" : yourStop.name;
        String counts = s.arriving + " arriving" + (s.passed > 0 ? " · " + s.passed + " passed" : "") + (s.offline > 0 ? " · " + s.offline + (s.offline == 1 ? " bus looks offline" : " buses look offline") : "");
        if (buses.isEmpty()) { s.label = "No buses"; s.color = t.gray; s.sub = counts; }
        else if (s.arriving > 0) { s.label = "In ~" + mins(bestEta); s.color = t.green; s.sub = counts; }
        else if (s.offline > 0 && s.passed == 0) { s.label = "Offline?"; s.color = t.gray; s.sub = counts; }
        else { s.label = "Passed"; s.color = t.orange; s.sub = counts; }
        return s;
    }

    public static String stationName(List<Model.Station> stations, int id) {
        if (stations == null) return "";
        for (int i = 0; i < stations.size(); i++) if (stations.get(i).id == id) return stations.get(i).displayName();
        return "";
    }

    private static int indexOf(List<Model.Station> l, int id) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == id) return i;
        return -1;
    }

    private static String join(String a, String b) {
        if (a == null || a.isEmpty()) return b == null ? "" : b;
        if (b == null || b.isEmpty()) return a;
        return a + " · " + b;
    }

    /** Route row: badge + title/subtitle + status pill, and two labelled buttons: "View on map" and "Add to favorites". */
    public static final class Card {
        public LinearLayout view;
        public FrameLayout badge;
        public ImageView busIcon;
        public TextView number, title, sub, pill, star, eye;
    }

    public static Card card(Context c) {
        Theme t = Theme.get();
        Card k = new Card();
        LinearLayout card = Ui.col(c);
        int p = Ui.dp(12);
        card.setPadding(p, p, p, p);
        card.setBackground(Ui.ripple(t.surface, 16, t.outline, 1f));
        card.setClipToOutline(true);
        k.view = card;

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout badge = new FrameLayout(c);
        badge.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(42), Ui.dp(42)));
        k.badge = badge;
        LinearLayout brow = Ui.row(c);
        brow.setGravity(Gravity.CENTER);
        k.busIcon = Ui.icon(c, R.drawable.ic_bus, t.onPrimary, 16);
        k.busIcon.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(16), Ui.dp(16)));
        brow.addView(k.busIcon);
        k.number = Ui.text(c, "", 15, Ui.MEDIUM, t.onPrimary);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.leftMargin = Ui.dp(2);
        brow.addView(k.number, np);
        badge.addView(brow, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout col = Ui.col(c);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = Ui.dp(12); cp.rightMargin = Ui.dp(6);
        k.title = Ui.text(c, "", 14, Ui.MEDIUM, t.onSurface);
        k.title.setMaxLines(1);
        k.title.setEllipsize(TextUtils.TruncateAt.END);
        k.sub = Ui.text(c, "", 11.5f, Ui.REGULAR, t.onSurfaceVariant);
        k.sub.setMaxLines(1);
        k.sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.topMargin = Ui.dp(2);
        col.addView(k.title);
        col.addView(k.sub, sp);
        k.pill = Ui.pill(c, "", t.blue);
        top.addView(badge);
        top.addView(col, cp);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
        plp.rightMargin = Ui.dp(2);
        top.addView(k.pill, plp);
        card.addView(top);

        // one unambiguous row: two equal buttons spanning the card's content width
        LinearLayout actions = Ui.row(c);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setBaselineAligned(false);
        k.eye = Ui.chip(c, "View on map", R.drawable.ic_eye_off);
        k.star = Ui.chip(c, "Add to favorites", R.drawable.ic_star_off);
        for (TextView chip : new TextView[]{k.eye, k.star}) {
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            chip.setGravity(Gravity.CENTER);
            chip.setIncludeFontPadding(false);
            chip.setMinHeight(Ui.dp(36));
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
        }
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, Ui.dp(36), 1f);
        actions.addView(k.eye, ap);
        LinearLayout.LayoutParams ap2 = new LinearLayout.LayoutParams(0, Ui.dp(36), 1f);
        ap2.leftMargin = Ui.dp(8);
        actions.addView(k.star, ap2);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2);
        arp.topMargin = Ui.dp(10);
        card.addView(actions, arp);
        return k;
    }

    private static void styleChip(TextView chip, boolean on, boolean onCard, String[] text, int icon, int iconAlt) {
        Theme t = Theme.get();
        chip.setText(on ? text[0] : text[1]);
        chip.setMinHeight(Ui.dp(36));
        chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
        chip.setIncludeFontPadding(false);
        chip.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(8), Ui.dp(6));
        chip.setCompoundDrawablePadding(Ui.dp(5));
        int fg, bg, stroke = 0;
        float strokeW = 0;
        if (onCard) { bg = on ? t.onPrimary : android.graphics.Color.TRANSPARENT; fg = on ? t.primary : t.onPrimary; stroke = Ui.withAlpha(t.onPrimary, 0.45f); strokeW = on ? 0 : 1f; }
        else { bg = on ? t.primary : t.surface; fg = on ? t.onPrimary : t.onSurface; stroke = t.outline; strokeW = on ? 0 : 1f; }
        chip.setTextColor(fg);
        chip.setBackground(Ui.rippleOver(strokeW > 0 ? Ui.outlined(bg, 15, stroke, strokeW) : Ui.rounded(bg, 15), 15));
        chip.setCompoundDrawablesRelative(Ui.scaledIcon(on ? icon : iconAlt, fg, 14), null, null, null);
    }

    /** Crowd level emoji by fill percentage. */
    public static String fillEmoji(int pct) {
        if (pct < 26) return "\uD83D\uDE01";          // 😁
        if (pct < 50) return "\uD83D\uDE05";          // 😅
        if (pct < 76) return "\uD83D\uDE10";          // 😐
        if (pct < 95) return "\uD83D\uDE16";          // 😖
        if (pct < 100) return "\uD83D\uDE2D";         // 😭
        return "\uD83D\uDEA9\uD83E\uDEE8";           // 😩🫨
    }

    /** favorite → star filled; shown (selected) → highlighted row, eye open. */
    public static void bind(Card k, Model.Route r, String sub, String label, int color, boolean favorite, boolean shown) {
        Theme t = Theme.get();
        boolean selected = favorite && shown;
        k.view.setBackground(selected ? Ui.ripple(t.primary, 16) : Ui.ripple(t.surface, 16, t.outline, 1f));
        k.badge.setBackground(Ui.rounded(selected ? t.onPrimary : t.primary, 12));
        k.number.setTextColor(selected ? t.primary : t.onPrimary);
        k.busIcon.setImageTintList(android.content.res.ColorStateList.valueOf(selected ? t.primary : t.onPrimary));
        k.number.setText(r.number);
        k.number.setTextSize(r.number.length() > 2 ? 12 : 15);
        k.busIcon.setVisibility(r.number.length() > 2 ? View.GONE : View.VISIBLE);
        k.title.setText(r.title());
        k.title.setTextColor(selected ? t.onPrimary : t.onSurface);
        k.sub.setText(sub == null ? "" : sub);
        k.sub.setTextColor(selected ? Ui.blend(t.onPrimary, t.primary, 0.22f) : t.onSurfaceVariant);
        if (label != null && !label.isEmpty()) {
            k.pill.setVisibility(View.VISIBLE);
            k.pill.setText(label);
            if (selected) { k.pill.setTextColor(t.onPrimary); k.pill.setBackground(Ui.rounded(Ui.withAlpha(t.onPrimary, 0.18f), 8)); }
            else Ui.setPill(k.pill, label, color);
        } else k.pill.setVisibility(View.GONE);
        boolean onCard = selected;
        styleChip(k.eye, shown, onCard, new String[]{"On map", "Hidden"}, R.drawable.ic_eye, R.drawable.ic_eye_off);
        styleChip(k.star, favorite, onCard, new String[]{"Favorite", "Add favorite"}, R.drawable.ic_star, R.drawable.ic_star_off);
        k.view.setContentDescription(r.title() + (favorite ? ", favorite" : "") + (shown ? ", on map" : ""));
    }

    /** Serif section title with an optional action on the right. */
    public static LinearLayout sectionHeader(Context c, TextView[] titleOut, String initialTitle, String action, View.OnClickListener l) {
        Theme t = Theme.get();
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(12), Ui.dp(2));
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(c, initialTitle == null ? "" : initialTitle, 18, Ui.SERIF, t.onSurface);
        title.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (titleOut != null && titleOut.length > 0) titleOut[0] = title;
        if (action != null) {
            TextView a = Ui.chip(c, action, 0);
            a.setTextColor(t.primary);
            a.setBackground(Ui.rippleOver(Ui.outlined(t.surface, 15, t.outline, 1f), 15));
            a.setClickable(true);
            a.setOnClickListener(l);
            row.addView(a);
        }
        return row;
    }

    public static LinearLayout emptyState(Context c, int icon, String title, String text) {
        Theme t = Theme.get();
        LinearLayout col = Ui.col(c);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(24), Ui.dp(22), Ui.dp(24), Ui.dp(22));
        FrameLayout circle = new FrameLayout(c);
        circle.setBackground(Ui.rounded(t.primaryContainer, 28));
        ImageView iv = Ui.icon(c, icon, t.onPrimaryContainer, 22);
        circle.addView(iv, new FrameLayout.LayoutParams(Ui.dp(48), Ui.dp(48), Gravity.CENTER));
        col.addView(circle, new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
        TextView tt = Ui.text(c, title, 17, Ui.SERIF, t.onSurface);
        tt.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2); tp.topMargin = Ui.dp(10);
        col.addView(tt, tp);
        TextView tx = Ui.text(c, text, 12.5f, Ui.REGULAR, t.onSurfaceVariant);
        tx.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2); xp.topMargin = Ui.dp(4);
        col.addView(tx, xp);
        return col;
    }

    /** Compact stat tiles in a row. */
    public static LinearLayout statRow(Context c, String[] values, String[] labels) {
        LinearLayout row = Ui.row(c);
        Theme t = Theme.get();
        for (int i = 0; i < values.length; i++) {
            LinearLayout col = Ui.col(c);
            col.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
            col.setBackground(Ui.rounded(t.surface, 12));
            TextView v = Ui.text(c, values[i], 15, Ui.MEDIUM, t.onSurface);
            TextView l = Ui.text(c, labels[i], 11, Ui.REGULAR, t.onSurfaceVariant);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = Ui.dp(1);
            col.addView(v); col.addView(l, lp);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) cp.leftMargin = Ui.dp(6);
            row.addView(col, cp);
        }
        return row;
    }
}
