package com.infobus.live;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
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
        public int arriving = 0, passed = 0;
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
    public static Status status(Model.Route r, List<Model.Bus> buses, List<Model.Pred> preds, List<Model.Station> stations, double userLat, double userLon) {
        Status s = new Status();
        Theme t = Theme.get();
        if (buses == null) buses = new ArrayList<>();
        if (stations == null) stations = new ArrayList<>();
        List<Model.Station> fwd = new ArrayList<>(), bwd = new ArrayList<>();
        for (int i = 0; i < stations.size(); i++) (stations.get(i).forward ? fwd : bwd).add(stations.get(i));
        int bestEta = Integer.MAX_VALUE;
        Model.Station yourStop = null;
        for (int i = 0; i < buses.size(); i++) {
            Model.Bus b = buses.get(i);
            Arrivals.Info info = Arrivals.evaluate(fwd, bwd, b, userLat, userLon);
            if (info.passed) { s.passed++; continue; }
            s.arriving++;
            int eta = info.etaSec;
            if (preds != null) for (int j = 0; j < preds.size(); j++) {
                Model.Pred p = preds.get(j);
                if (p.imei.equals(b.imei) && p.routeId == r.id && p.main) { eta = Math.min(eta, p.sec); break; }
            }
            if (eta < bestEta) { bestEta = eta; yourStop = info.yourStop; }
        }
        s.stopName = yourStop == null ? "" : yourStop.displayName();
        String counts = s.arriving + " arriving" + (s.passed > 0 ? " · " + s.passed + " passed" : "");
        if (buses.isEmpty()) { s.label = "No buses"; s.color = t.gray; s.sub = counts; }
        else if (s.arriving > 0) { s.label = "In ~" + mins(bestEta); s.color = t.green; s.sub = counts; }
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

    /** Route row: number badge, title, subtitle, status pill, an eye (on the map?) and a star (favorite). Tap = open. */
    public static final class Card {
        public LinearLayout view;
        public FrameLayout badge;
        public ImageView busIcon, star, eye;
        public TextView number, title, sub, pill;
    }

    public static Card card(Context c) {
        Theme t = Theme.get();
        Card k = new Card();
        LinearLayout card = Ui.row(c);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(10);
        card.setPadding(p, p, p, p);
        card.setBackground(Ui.ripple(t.surface, 16, t.outline, 1f));
        card.setClipToOutline(true);
        k.view = card;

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
        cp.leftMargin = Ui.dp(12); cp.rightMargin = Ui.dp(4);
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
        card.addView(badge);
        card.addView(col, cp);

        LinearLayout right = Ui.col(c);
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        k.pill = Ui.pill(c, "", t.blue);
        right.addView(k.pill, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout icons = Ui.row(c);
        icons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        k.eye = iconButton(c, R.drawable.ic_eye_off, t.onSurfaceVariant);
        k.star = iconButton(c, R.drawable.ic_star_off, t.onSurfaceVariant);
        icons.addView(k.eye);
        icons.addView(k.star);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-2, -2);
        ip.topMargin = Ui.dp(2);
        right.addView(icons, ip);
        card.addView(right);
        return k;
    }

    private static ImageView iconButton(Context c, int res, int tint) {
        ImageView iv = Ui.icon(c, res, tint, 20);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32)));
        iv.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        iv.setBackground(Ui.rippleOnly(16));   // no visible circle: the glyph itself carries the state colour
        iv.setClickable(true);
        return iv;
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
        // star: filled + strong colour when favorited; eye: open when on the map, orange eye-off when a favorite is hidden
        k.star.setImageResource(favorite ? R.drawable.ic_star : R.drawable.ic_star_off);
        if (favorite) k.star.setImageTintList(android.content.res.ColorStateList.valueOf(selected ? t.onPrimary : t.primary));
        else k.star.setImageTintList(android.content.res.ColorStateList.valueOf(t.onSurfaceVariant));
        k.eye.setImageResource(shown ? R.drawable.ic_eye : R.drawable.ic_eye_off);
        int eyeColor = shown ? (selected ? t.onPrimary : t.primary) : (favorite ? t.orange : Ui.withAlpha(t.onSurfaceVariant, 0.55f));
        k.eye.setImageTintList(android.content.res.ColorStateList.valueOf(eyeColor));
        k.eye.setAlpha(1f);
        k.view.setContentDescription(r.title() + (favorite ? ", favorite" : "") + (shown ? ", on map" : ""));
    }

    /** Serif section title with an optional action on the right. */
    public static LinearLayout sectionHeader(Context c, TextView[] titleOut, String initialTitle, String action, View.OnClickListener l) {
        Theme t = Theme.get();
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(18), Ui.dp(4), Ui.dp(10), Ui.dp(2));
        TextView title = Ui.text(c, initialTitle == null ? "" : initialTitle, 19, Ui.SERIF, t.onSurface);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (titleOut != null && titleOut.length > 0) titleOut[0] = title;
        if (action != null) {
            TextView a = Ui.text(c, action, 12, Ui.MEDIUM, t.onSurfaceVariant);
            a.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(4), Ui.dp(6));
            a.setBackground(Ui.ripple(t.surface, 10));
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
