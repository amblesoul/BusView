package com.infobus.live;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Dialogs: country → city picker, searchable stop picker, map layer chooser, about. */
public final class Dialogs {
    public interface StopCb { void onPick(Model.Station s); }

    /** icon res, url, drawable carries its own brand colors (never tint), subtitle shown under the name. */
    private static final Object[][] LINKS = {
            {"Website", "https://amblesoul.com/", R.drawable.ic_website, false, "My home on the web"},
            {"YouTube", "https://youtube.com/@amblesoul", R.drawable.ic_youtube_brand, false, "Filmmaking, stories & showreels"},
            {"Instagram", "https://www.instagram.com/amble.soul", R.drawable.ic_instagram_brand, false, "Behind the scenes & daily life"},
            {"LinkedIn", "https://www.linkedin.com/in/dr-azaan/", R.drawable.ic_linkedin_brand, false, "My professional profile"},
    };

    private Dialogs() {}

    public static void pickCity(final Activity a, final Runnable onDone) {
        if (App.state.countries.isEmpty()) {
            Api.countries(new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (err != null || res == null) { toast(a, "Couldn't load countries"); return; }
                    App.state.countries = Model.countries(res);
                    showCountries(a, onDone);
                }
            });
        } else showCountries(a, onDone);
    }

    private static void showCountries(final Activity a, final Runnable onDone) {
        final List<Model.Country> all = App.state.countries;
        final List<Model.Country> cs = new ArrayList<Model.Country>();
        for (Model.Country c : all) if (isCountry(c)) cs.add(c);   // the API also lists "Организации" (code AA) — not a place anyone lives
        String[] names = new String[cs.size()];
        int checked = 0;
        for (int i = 0; i < cs.size(); i++) { names[i] = Translit.t(cs.get(i).name); if (cs.get(i).id == App.store.countryId()) checked = i; }
        AlertDialog.Builder builder = new AlertDialog.Builder(a)
                .setTitle("Country")
                .setSingleChoiceItems(adapter(a, names), checked, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        App.store.setCountryId(cs.get(which).id);
                        loadCities(a, cs.get(which).id, onDone);
                    }
                })
                .setNegativeButton("Cancel", null);
        show(builder);
    }

    private static boolean isCountry(Model.Country c) {
        String code = c.code == null ? "" : c.code.trim().toUpperCase();
        return code.length() == 2 && code.matches("[A-Z]{2}");   // ISO 3166-1 alpha-2 only
    }

    private static void loadCities(final Activity a, int countryId, final Runnable onDone) {
        Api.cities(countryId, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (err != null || res == null) { toast(a, "Couldn't load cities"); return; }
                App.state.cities = Model.cities(res);
                showCities(a, onDone);
            }
        });
    }

    private static void showCities(final Activity a, final Runnable onDone) {
        final List<Model.City> cs = App.state.cities;
        String[] names = new String[cs.size()];
        int checked = 0;
        for (int i = 0; i < cs.size(); i++) { names[i] = Translit.t(cs.get(i).name); if (cs.get(i).id == App.store.cityId()) checked = i; }
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("City")
                .setSingleChoiceItems(adapter(a, names), checked, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        App.store.setCityId(cs.get(which).id);
                        if (onDone != null) onDone.run();
                    }
                })
                .setNegativeButton("Cancel", null);
        show(b);
    }

    public static void pickStop(Activity a, final StopCb cb) {
        final List<Model.Station> all = App.state.allStations;
        if (all == null) return;
        // the source has one station id per route/direction: show one entry per distinct name, the one nearest to you
        java.util.LinkedHashMap<String, Model.Station> byName = new java.util.LinkedHashMap<>();
        android.location.Location loc = Loc.last(a);
        for (Model.Station st : all) {
            String key = st.name.trim().toLowerCase(Locale.getDefault()).replaceAll("[\\s.,;:!?_()«»-]+", " ");
            Model.Station cur = byName.get(key);
            if (cur == null) { byName.put(key, st); continue; }
            if ((cur.lat == 0 && cur.lon == 0) && (st.lat != 0 || st.lon != 0)) { byName.put(key, st); continue; }
            if (loc != null && Model.dist(st.lat, st.lon, loc.getLatitude(), loc.getLongitude()) < Model.dist(cur.lat, cur.lon, loc.getLatitude(), loc.getLongitude())) byName.put(key, st);
        }
        List<Model.Station> sorted = new ArrayList<>(byName.values());
        Collections.sort(sorted, new Comparator<Model.Station>() {
            @Override public int compare(Model.Station x, Model.Station y) { return x.displayName().compareToIgnoreCase(y.displayName()); }
        });
        final List<Model.Station> shown = new ArrayList<>(sorted);
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) names.add(sorted.get(i).displayName());

        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), 0);
        final EditText search = new EditText(a);
        search.setHint("Search stop");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(Theme.get().onSurface);
        search.setHintTextColor(Theme.get().onSurfaceVariant);
        search.setTypeface(Ui.REGULAR);
        search.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        search.setBackground(Ui.rounded(Theme.get().surfaceVariant, 12));
        col.addView(search, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2));
        final ListView list = new ListView(a);
        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(a, android.R.layout.simple_list_item_1, names) {
            @Override public View getView(int position, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convert, parent);
                t.setTextColor(Theme.get().onSurface);
                t.setTextSize(15);
                t.setPadding(Ui.dp(2), Ui.dp(10), Ui.dp(2), Ui.dp(10));
                return t;
            }
        };
        list.setAdapter(adapter);
        col.addView(list, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        col.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(420)));

        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Choose a stop")
                .setView(col)
                .setNegativeButton("Cancel", null)
                .create();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString().trim().toLowerCase(Locale.getDefault());
                shown.clear(); names.clear();
                for (int i = 0; i < sorted.size(); i++) {
                    Model.Station st = sorted.get(i);
                    String dn = st.displayName();
                    if (q.isEmpty() || dn.toLowerCase(Locale.getDefault()).contains(q) || st.name.toLowerCase(Locale.getDefault()).contains(q)) { shown.add(st); names.add(dn); }
                }
                adapter.notifyDataSetChanged();
            }
        });
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                d.dismiss();
                cb.onPick(shown.get(position));
            }
        });
        d.show();
        style(d);
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        search.requestFocus();
        InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
    }

    public static void pickRoutes(Activity a, final Runnable onDone) {
        final List<Model.Route> routes = App.state.routes;
        if (routes.isEmpty()) { toast(a, "Routes are still loading"); return; }
        List<Integer> pinned = App.store.mapRoutes();
        CharSequence[] items = new CharSequence[routes.size()];
        boolean[] checked = new boolean[routes.size()];
        for (int i = 0; i < routes.size(); i++) {
            Model.Route r = routes.get(i);
            items[i] = r.number + " · " + r.name;
            checked[i] = pinned.contains(r.id);
        }
        AlertDialog.Builder rb = new AlertDialog.Builder(a)
                .setTitle("Routes on the map — uncheck all to hide every bus")
                .setMultiChoiceItems(items, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int which, boolean isChecked) { checked[which] = isChecked; }
                })
                .setPositiveButton("Show", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        List<Integer> ids = new ArrayList<>();
                        for (int i = 0; i < checked.length; i++) if (checked[i]) ids.add(routes.get(i).id);
                        App.store.setMapRoutes(ids);
                        App.store.setMapAuto(false);
                        Live.recompute();
                        if (onDone != null) onDone.run();
                    }
                })
                .setNeutralButton("Auto", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        App.store.setMapRoutes(new ArrayList<Integer>());
                        App.store.setMapAuto(true);
                        Live.recompute();
                        if (onDone != null) onDone.run();
                    }
                })
                .setNegativeButton("Cancel", null);
        show(rb);
    }

    /** About: the developer beside the logo, the why, feedback buttons, socials and credits. */
    public static void about(final Activity a) {
        Theme t = Theme.get();
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(2));

        // logo beside the heading
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(a);
        logo.setImageResource(R.drawable.logo);
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(76), Ui.dp(76)));
        LinearLayout titles = Ui.col(a);
        titles.addView(Ui.text(a, "Developed by Azaan", 21, Ui.SERIF, t.onSurface), new LinearLayout.LayoutParams(-2, -2));
        TextView who = Ui.text(a, "for friends & fellow students", 13, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, -2); wp.topMargin = Ui.dp(2);
        titles.addView(who, wp);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f); tp.leftMargin = Ui.dp(14);
        head.addView(titles, tp);
        col.addView(head);

        TextView med = Ui.text(a, "\uD83E\uDE7A Medical student, interning at Shokan Ualikhanov Kokshetau University", 12.5f, Ui.REGULAR, t.onSurface);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2); mp.topMargin = Ui.dp(12);
        col.addView(med, mp);
        TextView place = Ui.text(a, "\uD83D\uDCCD Kokshetau, Kazakhstan", 12.5f, Ui.REGULAR, t.onSurface);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2); pp.topMargin = Ui.dp(3);
        col.addView(place, pp);
        TextView cov = Ui.text(a, "Live buses across \uD83C\uDDF0\uD83C\uDDF2 Kazakhstan · \uD83C\uDDF7\uD83C\uDDFA Russia · \uD83C\uDDFA\uD83C\uDDF2 Ukraine", 12, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams cvp = new LinearLayout.LayoutParams(-2, -2); cvp.topMargin = Ui.dp(6);
        col.addView(cov, cvp);

        TextView why = Ui.text(a, "I made BusView because the original app felt old and lacked the features I needed. BusView makes it quick to find your bus, see where it is right now, and know when it reaches you.", 12.5f, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(-2, -2); yp.topMargin = Ui.dp(12); yp.bottomMargin = Ui.dp(10);
        col.addView(why, yp);

        LinearLayout fb = Ui.row(a);
        TextView bug = Ui.chip(a, "Report a bug", R.drawable.ic_alert);
        bug.setBackground(Ui.rippleOver(Ui.outlined(t.surface, 15, t.outline, 1f), 15));
        bug.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { report(a, "bug"); } });
        TextView feat = Ui.chip(a, "Suggest a feature", R.drawable.ic_star_off);
        feat.setBackground(Ui.rippleOver(Ui.outlined(t.surface, 15, t.outline, 1f), 15));
        feat.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { report(a, "feature"); } });
        LinearLayout.LayoutParams fcp = new LinearLayout.LayoutParams(-2, -2); fcp.rightMargin = Ui.dp(8);
        fb.addView(bug, fcp); fb.addView(feat);
        col.addView(fb);

        TextView follow = Ui.text(a, "FOLLOW ME", 10, Ui.MEDIUM, t.onSurfaceVariant);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2); fp.topMargin = Ui.dp(14); fp.bottomMargin = Ui.dp(2);
        col.addView(follow, fp);
        for (final Object[] s : LINKS) {
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
            row.setBackground(Ui.rippleOnly(10));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse((String) s[1]))); } catch (Exception ignore) {}
                }
            });
            ImageView ic = new ImageView(a);
            ic.setImageResource((Integer) s[2]);
            row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30)));
            LinearLayout names = Ui.col(a);
            names.addView(Ui.text(a, (String) s[0], 14, Ui.MEDIUM, t.onSurface));
            names.addView(Ui.text(a, (String) s[3], 11, Ui.REGULAR, t.onSurfaceVariant));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, -2, 1f); nlp.leftMargin = Ui.dp(12);
            row.addView(names, nlp);
            row.addView(Ui.icon(a, R.drawable.ic_chevron, t.onSurfaceVariant, 16));
            col.addView(row);
        }
        TextView data = Ui.text(a, "Live data © Infobus / KazInterSoft · Map © Esri · OpenStreetMap contributors", 11, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(-2, -2);
        dp2.topMargin = Ui.dp(8);
        col.addView(data, dp2);

        ScrollView scroll = new ScrollView(a);
        scroll.addView(col);
        AlertDialog d = new AlertDialog.Builder(a).setCustomTitle(padded(a, Ui.text(a, "BusView", 21, Ui.SERIF, t.onSurface))).setView(scroll).setPositiveButton("OK", null).create();
        d.show();
        style(d);
    }

    public static void info(Activity a, String title, String text) {
        AlertDialog d = new AlertDialog.Builder(a).setTitle(title).setMessage(text).setPositiveButton("OK", null).create();
        d.show();
        style(d);
    }

    /** Applies the app typography to a system dialog: serif title, Poppins buttons, palette background. */
    static void style(AlertDialog d) {
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(Ui.rounded(Theme.get().surface, 22));
        int titleId = d.getContext().getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = titleId == 0 ? null : (TextView) d.findViewById(titleId);
        if (title != null) { title.setTypeface(Ui.SERIF); title.setTextSize(20); title.setTextColor(Theme.get().onSurface); }
        int[] buttons = {android.R.id.button1, android.R.id.button2, android.R.id.button3};
        for (int id : buttons) {
            View b = d.findViewById(id);
            if (b instanceof TextView) { ((TextView) b).setTypeface(Ui.MEDIUM); ((TextView) b).setTextColor(Theme.get().onSurfaceVariant); ((TextView) b).setTextSize(13); }
        }
    }

    private static TextView label(Context c, String text, int topDp) {
        TextView l = Ui.text(c, text, 10, Ui.MEDIUM, Theme.get().onSurfaceVariant);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = topDp;
        lp.bottomMargin = Ui.dp(2);
        l.setLayoutParams(lp);
        return l;
    }

    private static LinearLayout.LayoutParams pad(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = topDp;
        return lp;
    }

    private static void openUrl(Activity a, String url) {
        if (url == null || url.isEmpty()) return;
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignore) {}
    }

    /** Bug / error / feature / suggestion → filed as a GitHub issue through the report worker. */
    public static void report(final Activity a, String kind) {
        Theme t = Theme.get();
        final String[] kinds = {"Bug", "Error", "Feature request", "Suggestion"};
        final String[] codes = {"bug", "error", "feature", "suggestion"};
        final int[] picked = {0};
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(kind)) picked[0] = i;

        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(20), Ui.dp(2), Ui.dp(20), Ui.dp(2));
        final TextView[] chips = new TextView[kinds.length];
        LinearLayout chipRow = Ui.row(a);
        for (int i = 0; i < kinds.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(a, kinds[i], 0);
            Ui.selectChip(chip, i == picked[0]);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    picked[0] = idx;
                    for (int k = 0; k < chips.length; k++) Ui.selectChip(chips[k], k == idx);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(6);
            chipRow.addView(chip, cp);
            chips[i] = chip;
        }
        col.addView(chipRow);
        TextView note = Ui.text(a, "Describe it clearly and in detail so the developer can work on it promptly: what you did, what you expected, what happened, phone model, Android version. Reports that are not described properly might be left unseen.", 11.5f, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = Ui.dp(10); np.bottomMargin = Ui.dp(6);
        col.addView(note, np);
        final EditText desc = new EditText(a);
        desc.setHint("Your report…");
        desc.setHintTextColor(t.onSurfaceVariant);
        desc.setTextSize(13.5f);
        desc.setTypeface(Ui.REGULAR);
        desc.setTextColor(t.onSurface);
        desc.setGravity(Gravity.TOP | Gravity.START);
        desc.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        desc.setMinLines(5);
        desc.setMaxLines(8);
        desc.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        desc.setBackground(Ui.rounded(t.surfaceVariant, 12));
        col.addView(desc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2));
        final EditText contact = new EditText(a);
        contact.setHint("Name / email / Telegram (optional)");
        contact.setHintTextColor(t.onSurfaceVariant);
        contact.setTextSize(13);
        contact.setTypeface(Ui.REGULAR);
        contact.setTextColor(t.onSurface);
        contact.setSingleLine(true);
        contact.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        contact.setBackground(Ui.rounded(t.surfaceVariant, 12));
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2);
        cp2.topMargin = Ui.dp(8);
        col.addView(contact, cp2);

        ScrollView scroll = new ScrollView(a);
        scroll.addView(col);
        final AlertDialog d = new AlertDialog.Builder(a)
                .setCustomTitle(padded(a, Ui.text(a, picked[0] < 2 ? "Report a bug" : "Suggest a feature", 21, Ui.SERIF, t.onSurface)))
                .setView(scroll)
                .setPositiveButton("Send", null)
                .setNegativeButton("Cancel", null)
                .create();
        d.show();
        style(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String text = desc.getText().toString().trim();
                if (text.length() < 10) { desc.setError("Please describe it in a bit more detail (at least 10 characters)"); return; }
                org.json.JSONObject o = new org.json.JSONObject();
                try {
                    o.put("type", codes[picked[0]]);
                    o.put("text", text);
                    o.put("contact", contact.getText().toString().trim());
                    o.put("app", Updates.currentName(a) + " (" + Updates.currentCode(a) + ")");
                    o.put("android", android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
                    o.put("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
                    o.put("city", App.state.city == null ? "" : App.state.city.name);
                    StringBuilder routes = new StringBuilder();
                    for (Integer id : App.store.selected()) { Model.Route r = App.state.routeById.get(id); if (r != null) routes.append(r.number).append(' '); }
                    o.put("routes", routes.toString().trim());
                    o.put("lang", App.store.lang());
                    o.put("theme", new String[]{"system", "light", "dark"}[App.store.themeMode()]);
                } catch (Exception ignore) {}
                v.setEnabled(false);
                ((TextView) v).setText("Sending…");
                final String payload = o.toString();
                final Runnable doSend = new Runnable() {
                    @Override public void run() { Api.postJson(App.store.reportUrl(), payload, new Api.Cb() {
                        @Override public void done(Object res, Exception err) {
                            if (err != null) { d.dismiss(); openPrefilledIssue(a, codes[picked[0]], text, contact.getText().toString().trim(), payload); return; }
                            d.dismiss();
                            String msg = "Thanks! Your report was filed.";
                            try { org.json.JSONObject r = new org.json.JSONObject(String.valueOf(res)); if (r.optInt("number") > 0) msg = "Thanks! Filed as issue #" + r.optInt("number"); } catch (Exception ignore) {}
                            Ui.toast(a, msg);
                        }
                    }); }
                };
                // the report endpoint comes from latest.json; fetch it first if we only have the built-in fallback
                if (Updates.REPORT_URL.equals(App.store.reportUrl())) Updates.check(a, new Updates.Cb() {
                    @Override public void done(Updates.Release r, Exception err) { doSend.run(); }
                }); else doSend.run();
            }
        });
    }

    /** Secure fallback: the report never carries a token — it opens a pre-filled issue on GitHub for the user to submit. */
    private static void openPrefilledIssue(Activity a, String type, String text, String contact, String payload) {
        String label = type.equals("bug") || type.equals("error") ? "bug" : "enhancement";
        String body = text + "\n\n---\n<details><summary>Device info</summary>\n\n```\n" + payload + "\n```\n</details>" + (contact.isEmpty() ? "" : "\n\nContact: " + contact);
        String url = Updates.ISSUES_URL + "/new?labels=" + label + "&title=" + Uri.encode("[" + type + "] " + text.replace("\n", " ").substring(0, Math.min(70, text.length())))
                + "&body=" + Uri.encode(body);
        Ui.toast(a, "Opening GitHub to finish your report…");
        openUrl(a, url);
    }

    /** System list rows restyled to the app typography. */
    private static ArrayAdapter<String> adapter(Context c, String[] items) {
        return new ArrayAdapter<String>(c, android.R.layout.simple_list_item_1, items) {
            @Override public View getView(int position, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convert, parent);
                t.setTextColor(Theme.get().onSurface);
                t.setTextSize(14.5f);
                t.setTypeface(Ui.REGULAR);
                t.setPadding(Ui.dp(6), Ui.dp(12), Ui.dp(6), Ui.dp(12));
                t.setMinimumHeight(Ui.dp(44));
                return t;
            }
        };
    }

    private static View padded(Context c, View v) {
        FrameLayout wrap = new FrameLayout(c);
        wrap.setPadding(Ui.dp(20), Ui.dp(14), Ui.dp(20), 0);
        wrap.addView(v);
        return wrap;
    }

    private static AlertDialog show(AlertDialog.Builder b) { AlertDialog d = b.create(); d.show(); style(d); return d; }

    /** Appearance (System / Light / Dark) and language (English = transliterated names). */
    public static void settings(final Activity a, final Runnable onLanguageChanged) {
        Theme t = Theme.get();
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(20), Ui.dp(4), Ui.dp(20), Ui.dp(4));

        col.addView(Ui.text(a, "APPEARANCE", 10, Ui.MEDIUM, t.onSurfaceVariant));
        final String[] themes = {"System", "Light", "Dark"};
        final TextView[] themeChips = new TextView[themes.length];
        LinearLayout themeRow = Ui.row(a);
        for (int i = 0; i < themes.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(a, themes[i], 0);
            Ui.selectChip(chip, App.store.themeMode() == i);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (int k = 0; k < themeChips.length; k++) Ui.selectChip(themeChips[k], k == idx);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(6);
            themeRow.addView(chip, cp);
            themeChips[i] = chip;
        }
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(-2, -2);
        trp.topMargin = Ui.dp(6); trp.bottomMargin = Ui.dp(14);
        col.addView(themeRow, trp);

        col.addView(Ui.text(a, "STOP NAMES", 10, Ui.MEDIUM, t.onSurfaceVariant));
        final String[] langs = {"English", "Русский", "Қазақша"};
        final String[] codes = {"en", "ru", "kk"};
        final int[] picked = {0};
        String cur = App.store.lang();
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(cur)) picked[0] = i;
        final TextView[] langChips = new TextView[langs.length];
        LinearLayout langRow = Ui.row(a);
        for (int i = 0; i < langs.length; i++) {
            final int idx = i;
            TextView chip = Ui.chip(a, langs[i], 0);
            Ui.selectChip(chip, picked[0] == i);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    picked[0] = idx;
                    for (int k = 0; k < langChips.length; k++) Ui.selectChip(langChips[k], k == idx);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = Ui.dp(6);
            langRow.addView(chip, cp);
            langChips[i] = chip;
        }
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(-2, -2);
        lrp.topMargin = Ui.dp(6);
        col.addView(langRow, lrp);
        TextView note = Ui.text(a, "English shows stop names transliterated; Русский / Қазақша keep the original names.", 11.5f, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = Ui.dp(8);
        col.addView(note, np);

        // UPDATES
        col.addView(label(a, "UPDATES", Ui.dp(14)));
        LinearLayout upRow = Ui.row(a);
        upRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView version = Ui.text(a, "BusView " + Updates.currentName(a) + " (" + Updates.currentCode(a) + ")", 13, Ui.MEDIUM, t.onSurface);
        version.setOnClickListener(new View.OnClickListener() {   // hidden test hook: 5 quick taps throw a crash so the reporter can be verified
            @Override public void onClick(View v) {
                int n = (version.getTag() instanceof Integer ? (Integer) version.getTag() : 0) + 1;
                version.setTag(n);
                if (n >= 5) throw new IllegalStateException("BusView test crash");
            }
        });
        upRow.addView(version, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView check = Ui.chip(a, "Check for updates", R.drawable.ic_refresh);
        Ui.selectChip(check, false);
        upRow.addView(check);
        col.addView(upRow, pad(Ui.dp(6)));
        final TextView upStatus = Ui.text(a, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        final TextView upLink = Ui.text(a, "Download the update ›", 13, Ui.MEDIUM, t.primary);
        upLink.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        upLink.setBackground(Ui.ripple(t.surface, 8));
        upLink.setClickable(true);
        upLink.setVisibility(View.GONE);
        upStatus.setVisibility(View.GONE);
        LinearLayout upCol = Ui.col(a);
        upCol.addView(upStatus);
        upCol.addView(upLink);
        col.addView(upCol, pad(Ui.dp(4)));
        check.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                upStatus.setVisibility(View.VISIBLE);
                upLink.setVisibility(View.GONE);
                upStatus.setText("Checking…");
                Updates.check(a, new Updates.Cb() {
                    @Override public void done(final Updates.Release r, Exception err) {
                        if (err != null) { upStatus.setText("Couldn't check right now — try again."); return; }
                        if (Updates.isNewer(a, r)) {
                            upStatus.setText("Latest: " + r.versionName + (r.notes.isEmpty() ? "" : " — " + r.notes));
                            upLink.setVisibility(View.VISIBLE);
                            upLink.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) { openUrl(a, r.apkUrl); }
                            });
                        } else upStatus.setText("You're on the latest version.");
                    }
                });
            }
        });

        // FEEDBACK
        col.addView(label(a, "FEEDBACK", Ui.dp(14)));
        LinearLayout fbRow = Ui.row(a);
        TextView bug = Ui.chip(a, "Report a bug", R.drawable.ic_alert);
        TextView feat = Ui.chip(a, "Suggest a feature", R.drawable.ic_star_off);
        LinearLayout.LayoutParams fcp = new LinearLayout.LayoutParams(-2, -2);
        fcp.rightMargin = Ui.dp(6);
        fbRow.addView(bug, fcp);
        fbRow.addView(feat);
        col.addView(fbRow, pad(Ui.dp(6)));
        bug.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { report(a, "bug"); }
        });
        feat.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { report(a, "feature"); }
        });

        AlertDialog d = new AlertDialog.Builder(a).setCustomTitle(padded(a, Ui.text(a, "Settings", 21, Ui.SERIF, t.onSurface))).setView(col)
                .setPositiveButton("Done", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int which) {
                        int newTheme = 0;
                        for (int i = 0; i < themeChips.length; i++) if (themeChips[i].isSelected()) newTheme = i;
                        boolean themeChanged = newTheme != App.store.themeMode();
                        boolean langChanged = !codes[picked[0]].equals(App.store.lang());
                        App.store.setThemeMode(newTheme);
                        App.store.setLang(codes[picked[0]]);
                        if (langChanged && onLanguageChanged != null) onLanguageChanged.run();
                        if (themeChanged) a.recreate();
                    }
                }).create();
        d.show();
        style(d);
    }

    private static String[] toArr(CharSequence[] in) { String[] out = new String[in.length]; for (int i = 0; i < in.length; i++) out[i] = String.valueOf(in[i]); return out; }
    private static boolean[] toArr(boolean[] in) { return in; }

    static void toast(Context c, String s) { if (c instanceof Activity) Ui.toast((Activity) c, s); }
}
