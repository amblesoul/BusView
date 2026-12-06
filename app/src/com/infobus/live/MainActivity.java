package com.infobus.live;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Canvas;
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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Home: full-screen live map, compact bar with the tab buttons always on the map, and a peeking bottom sheet. */
public final class MainActivity extends Activity implements Screen.Host, SwipePager.OnPage, Live.Listener {
    private static final String[] CHIP_TITLES = {"Favorites", "Recent", "All Buses", "Trip"};
    private static final int[] CHIP_ICONS = {R.drawable.ic_star, R.drawable.ic_clock, R.drawable.ic_bus, R.drawable.ic_route};
    public static MainActivity instance;

    private SheetLayout root;
    private MapView map;
    private TextView cityLabel;
    private SwipePager pager;
    private TextView[] chips;
    private Screen[] screens;
    private FrameLayout pinned;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private boolean mapCentered, routesLoading;
    private int routesVersion;

    // bus card (shown when a bus marker is tapped)
    private FrameLayout busCard;
    private TextView bcTitle, bcAt, bcFill, bcEta, bcStatus, bcWarn, bcStops, bcHide;
    private FrameLayout stopCard;
    private TextView scTitle, scRoutes, scArrivals, scNear, scPlan;
    private int scToken;
    private Model.Bus selectedBus;
    private int bcToken;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Live.refresh(false);
            int p = pager.getPage();
            if (p >= 0 && p < screens.length) screens[p].refresh();
            if (App.state.city != null && System.currentTimeMillis() - App.state.routesLoadedAt > 60000) loadRoutes(false);
            if (selectedBus != null) refreshBusCard();
            timer.postDelayed(this, Config.liveRefreshMs());
        }
    };

    @Override protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(newBase);
        Ui.applyThemeOverride(this, newBase);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        instance = this;
        Theme.init(this);
        if (Config.TEST_HOOKS && getIntent().hasExtra("apiUrl")) Config.setOverrideApi(getIntent().getStringExtra("apiUrl"));   // on-device relay test hook, inert in releases
        setupWindow();
        buildUi();
        setupCity();
        timer.postDelayed(tick, Config.liveRefreshMs());
        if (!Loc.granted(this)) Loc.request(this);   // your position is always shown on the map
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
        }
        Updates.schedule(this);
        Updates.check(this, new Updates.Cb() {
            @Override public void done(final Updates.Release r, Exception err) {
                if (err != null || !Updates.isNewer(MainActivity.this, r)) return;
                try { Config.apply(new org.json.JSONObject().put("config", new org.json.JSONObject().put("reportUrl", r.reportUrl)).toString()); } catch (Exception ignore) {}
                new android.app.AlertDialog.Builder(MainActivity.this)
                        .setTitle("BusView " + r.versionName + " is available")
                        .setMessage(r.notes.isEmpty() ? "Update for the newest, bug-free experience." : r.notes)
                        .setPositiveButton("Update now", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) { UpdateInstall.start(MainActivity.this, r.apkUrl, r.versionName); }
                        })
                        .setNegativeButton("Later", null)
                        .show();
            }
        });
        handleIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

    private void handleIntent(Intent i) {
        if (i != null && i.getBooleanExtra("updates", false)) {
            root.postDelayed(new Runnable() {
                @Override public void run() { Dialogs.settings(MainActivity.this, new Runnable() { @Override public void run() { reloadForLanguage(); } }); }
            }, 500);
        }
    }

    @Override protected void onDestroy() {
        timer.removeCallbacks(tick);
        Live.removeListener(this);
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** Keyboard-aware bottom inset: on Android 15 edge-to-edge the legacy inset excludes the IME. */
    static int bottomInset(WindowInsets insets) {
        int bottom = insets.getSystemWindowInsetBottom();
        if (Build.VERSION.SDK_INT >= 30) bottom = Math.max(bottom, insets.getInsets(android.view.WindowInsets.Type.ime()).bottom);
        return bottom;
    }

    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Theme.get().background);
        View d = w.getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= 23 && !Theme.get().dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26 && !Theme.get().dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        d.setSystemUiVisibility(flags);
    }

    private void buildUi() {
        final Theme t = Theme.get();
        root = new SheetLayout(this);
        root.setBackgroundColor(t.background);

        map = new MapView(this);
        map.minScale = 1 << 10;
        map.listener = new MapView.Listener() {
            @Override public void onTap(double lat, double lon) {
                hideBusCard(); hideStopCard();
                if (tripScreen != null) tripScreen.cancelDestinationWait();   // empty map tap abandons a pending trip
            }
            @Override public void onBusTap(Model.Bus bus) { hideStopCard(); showBus(bus); }
            @Override public void onStopTap(Model.Station stop) {
                hideBusCard();
                // Trip flow: the next stop tap after "Plan trip from here" is the destination.
                if (tripScreen != null && tripScreen.takeDestinationTap(stop)) {
                    hideStopCard();
                    // Only bring the sheet back up once To is set; tapping the origin again keeps waiting,
                    // and the map must stay visible so the user can pick a different stop.
                    if (!tripScreen.isWaitingForDestination()) root.setExpanded(true, true);
                    return;
                }
                showStop(stop);
            }
        };

        // ---------- pinned bar: title + city + info, then the tab buttons ----------
        pinned = new FrameLayout(this);
        LinearLayout bar = Ui.col(this);
        bar.setBackground(Ui.rounded(t.surface, 22));
        bar.setElevation(Ui.dp(3));
        bar.setClipToOutline(true);
        LinearLayout titleRow = Ui.row(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(8), Ui.dp(0));
        final ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.logo);
        LinearLayout.LayoutParams mk = new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32));
        mk.rightMargin = Ui.dp(8);
        titleRow.addView(mark, mk);
        mark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { eggTap(mark); }   // 7 fast taps → mini game
        });
        LinearLayout brand = Ui.col(this);
        brand.addView(Ui.text(this, "BusView", 21, Ui.SERIF, t.onSurface), new LinearLayout.LayoutParams(-2, -2));
        titleRow.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));

        cityLabel = Ui.text(this, "", 11, Ui.MEDIUM, t.onSurfaceVariant);
        cityLabel.setSingleLine(true);
        cityLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cityLabel.setMaxWidth(Ui.dp(104));
        cityLabel.setCompoundDrawablePadding(Ui.dp(2));
        cityLabel.setCompoundDrawablesRelative(null, null, Ui.scaledIcon(R.drawable.ic_chevron, t.onSurfaceVariant, 11), null);
        cityLabel.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(2), Ui.dp(6));
        cityLabel.setBackground(Ui.ripple(t.surface, 8));
        cityLabel.setClickable(true);
        cityLabel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { changeCity(); }
        });
        titleRow.addView(cityLabel, new LinearLayout.LayoutParams(-2, Ui.dp(32)));
        View settings = Ui.iconButton(this, R.drawable.ic_settings, t.onSurfaceVariant, t.surface, 12);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Dialogs.settings(MainActivity.this, new Runnable() { @Override public void run() { reloadForLanguage(); } }); }
        });
        titleRow.addView(settings, new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(32)));
        View info = Ui.iconButton(this, R.drawable.ic_info, t.onSurfaceVariant, t.surface, 12);
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Dialogs.about(MainActivity.this); }
        });
        titleRow.addView(info, new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(32)));
        bar.addView(titleRow);
        TextView tagline = Ui.text(this, "by Azaan · for friends & fellow students", 10, Ui.REGULAR, t.onSurfaceVariant);
        tagline.setSingleLine(true);
        tagline.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tagline.setPadding(Ui.dp(10), Ui.dp(0), Ui.dp(14), Ui.dp(2));   // aligned with the logo, not the title
        bar.addView(tagline, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout chipsRow = Ui.row(this);
        chipsRow.setGravity(android.view.Gravity.CENTER);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipsRow.setPadding(Ui.dp(8), Ui.dp(0), Ui.dp(8), Ui.dp(8));   // equal side margins; chips share the width equally
        final int pages = CHIP_TITLES.length;
        chips = new TextView[pages];
        for (int i = 0; i < pages; i++) {
            final int idx = i;
            TextView chip = Ui.chip(this, CHIP_TITLES[i], CHIP_ICONS[i]);
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11.5f);   // navigation labels in dp: never truncate under a large system font scale
            chip.setPadding(Ui.dp(6), Ui.dp(7), Ui.dp(8), Ui.dp(7));
            chip.setCompoundDrawablePadding(Ui.dp(5));
            chip.setCompoundDrawablesRelative(Ui.scaledIcon(CHIP_ICONS[i], chip.getCurrentTextColor(), 14), null, null, null);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { pager.setPage(idx, true); }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);   // sized to the full word; the row is centred, so spacing is symmetric
            cp.leftMargin = i > 0 ? Ui.dp(4) : 0;
            cp.rightMargin = i < pages - 1 ? Ui.dp(4) : 0;
            chipsRow.addView(chip, cp);
            chips[i] = chip;
        }
        bar.addView(chipsRow);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        barLp.setMargins(Ui.dp(8), Ui.dp(6), Ui.dp(8), 0);
        pinned.addView(bar, barLp);

        // ---------- sheet: handle + swipeable pages ----------
        LinearLayout sheet = Ui.col(this);
        sheet.setBackground(Ui.rounded(t.surfaceContainer, 22));
        sheet.setElevation(Ui.dp(6));
        sheet.setClipToOutline(true);
        LinearLayout handle = SheetLayout.handleZone(this);
        sheet.addView(handle);
        pager = new SwipePager(this);
        screens = new Screen[pages];
        screens[0] = new FavoritesScreen(this); screens[1] = new RecentScreen(this); screens[2] = new RoutesScreen(this); screens[3] = (tripScreen = new RouteMakerScreen(this));
        for (Screen s : screens) { s.setHost(this); pager.addView(s, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); }
        pager.setOnPage(this);
        sheet.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.setParts(map, pinned, sheet, handle);
        root.setSheetListener(new SheetLayout.SheetListener() {
            @Override public void onSheet(int topPx, int heightPx) {
                map.setViewportInsets(pinned.getHeight(), heightPx);
                positionBusCard(heightPx);
            }
        });

        // floating map buttons on the right edge (overlay = always above the sheet, always touchable)
        final LinearLayout fab = Ui.col(this);
        View zoomIn = Ui.iconButton(this, R.drawable.ic_plus, t.onSurface, t.surface, 13, 13);
        zoomIn.setElevation(Ui.dp(2));
        zoomIn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { map.zoomIn(); }
        });
        View zoomOut = Ui.iconButton(this, R.drawable.ic_minus, t.onSurface, t.surface, 13, 13);
        zoomOut.setElevation(Ui.dp(2));
        zoomOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { map.zoomOut(); }
        });
        View locate = Ui.iconButton(this, R.drawable.ic_locate, t.primary, t.surface, 13, 13);
        locate.setElevation(Ui.dp(2));
        locate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { locateMe(); }
        });
        fab.addView(zoomIn);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2);
        fp.topMargin = Ui.dp(2);
        fab.addView(zoomOut, fp);
        fab.addView(locate, fp);
        final FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        flp.rightMargin = Ui.dp(8);
        root.overlay().addView(fab, flp);
        // follow the header card's real layout (it changes with insets, font scale and city line) instead of a one-off lookup
        pinned.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or2, int ob) {
                int top = v.getBottom() + Ui.dp(8);   // same coordinate space as the overlay
                if (flp.topMargin != top) { flp.topMargin = top; fab.setLayoutParams(flp); }
            }
        });
        flp.topMargin = Ui.dp(120);   // safe initial guess until the first layout
        fab.setLayoutParams(flp);

        busCard = buildBusCard();
        root.overlay().addView(busCard);
        busCard.setVisibility(View.GONE);


        stopCard = buildStopCard();
        root.overlay().addView(stopCard);
        stopCard.setVisibility(View.GONE);

        setContentView(root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                root.setPadding(0, insets.getSystemWindowInsetTop(), 0, bottomInset(insets));
                return insets;
            }
        });
        root.post(new Runnable() {
            @Override public void run() { map.setViewportInsets(pinned.getHeight(), root.getSheetHeight()); }
        });
        onPage(0);
    }

    private FrameLayout buildBusCard() {
        Theme t = Theme.get();
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(Ui.rounded(t.surface, 16));
        wrap.setElevation(Ui.dp(3));
        wrap.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(8));
        LinearLayout card = Ui.col(this);
        card.setPadding(0, 0, Ui.dp(24), 0);
        bcTitle = Ui.text(this, "", 14, Ui.MEDIUM, t.onSurface);
        bcAt = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        bcFill = Ui.text(this, "", 12, Ui.MEDIUM, t.onSurface);
        bcEta = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        bcStatus = Ui.text(this, "", 12, Ui.MEDIUM, t.green);
        bcWarn = Ui.text(this, "", 12, Ui.MEDIUM, t.orange);
        bcWarn.setCompoundDrawablePadding(Ui.dp(6));
        bcWarn.setVisibility(View.GONE);
        bcWarn.setCompoundDrawablesRelative(Ui.scaledIcon(R.drawable.ic_alert, t.orange, 14), null, null, null);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(-2, -2);
        p1.topMargin = Ui.dp(2);
        card.addView(bcTitle);
        card.addView(bcAt, p1);
        card.addView(bcFill, p1);
        card.addView(bcEta, p1);
        card.addView(bcStatus, p1);
        card.addView(bcWarn, p1);
        LinearLayout actions = Ui.row(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        bcStops = Ui.text(this, "View all stops ›", 12, Ui.MEDIUM, t.primary);
        bcStops.setPadding(Ui.dp(8), Ui.dp(10), Ui.dp(10), Ui.dp(4));
        bcStops.setBackground(Ui.ripple(t.surface, 8));
        bcStops.setClickable(true);
        bcStops.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (selectedBus != null) openRoute(selectedBus.routeId, -1); }
        });
        actions.addView(bcStops);
        bcHide = Ui.text(this, "Remove from map", 12, Ui.MEDIUM, t.orange);
        bcHide.setPadding(Ui.dp(8), Ui.dp(10), Ui.dp(8), Ui.dp(4));
        bcHide.setBackground(Ui.ripple(t.surface, 8));
        bcHide.setClickable(true);
        bcHide.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideRouteFromMap(); }
        });
        actions.addView(bcHide);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.topMargin = Ui.dp(4);
        card.addView(actions, ap);
        wrap.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View close = Ui.icon(this, R.drawable.ic_close, t.onSurfaceVariant, 16);
        close.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        close.setBackground(Ui.ripple(t.surface, 12));
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideBusCard(); }
        });
        wrap.addView(close, new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.TOP | Gravity.END));
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        wlp.setMargins(Ui.dp(12), 0, Ui.dp(12), Ui.dp(10));
        wrap.setLayoutParams(wlp);
        return wrap;
    }

    private void positionBusCard(int sheetHeight) {
        for (View card : new View[]{busCard, stopCard}) {
            if (card == null) continue;
            ViewGroup.LayoutParams lp0 = card.getLayoutParams();
            if (lp0 instanceof FrameLayout.LayoutParams) {
                ((FrameLayout.LayoutParams) lp0).bottomMargin = sheetHeight + Ui.dp(8);
                card.setLayoutParams(lp0);
            }
        }
    }

    /** Card for a tapped stop: name, routes serving it, next arrivals, buses near it right now. */
    private FrameLayout buildStopCard() {
        Theme t = Theme.get();
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(Ui.rounded(t.surface, 16));
        wrap.setElevation(Ui.dp(3));
        wrap.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        LinearLayout card = Ui.col(this);
        card.setPadding(0, 0, Ui.dp(24), 0);
        scTitle = Ui.text(this, "", 15, Ui.SERIF, t.onSurface);
        scRoutes = Ui.text(this, "", 12, Ui.MEDIUM, t.primary);
        scArrivals = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        scNear = Ui.text(this, "", 12, Ui.REGULAR, t.onSurfaceVariant);
        scPlan = Ui.chip(this, "Plan trip from here", R.drawable.ic_route);
        scPlan.setTextColor(t.primary);
        scPlan.setBackground(Ui.rippleOver(Ui.outlined(t.surface, 15, t.primary, 1f), 15));
        scPlan.setCompoundDrawablesRelative(Ui.scaledIcon(R.drawable.ic_route, t.primary, 14), null, null, null);
        scPlan.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startTripFromTap(); } });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(-2, -2);
        p1.topMargin = Ui.dp(3);
        card.addView(scTitle);
        card.addView(scRoutes, p1);
        card.addView(scArrivals, p1);
        card.addView(scNear, p1);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2); plp.topMargin = Ui.dp(6);
        card.addView(scPlan, plp);
        wrap.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View close = Ui.icon(this, R.drawable.ic_close, t.onSurfaceVariant, 16);
        close.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        close.setBackground(Ui.ripple(t.surface, 12));
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideStopCard(); }
        });
        wrap.addView(close, new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.TOP | Gravity.END));
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        wlp.setMargins(Ui.dp(12), 0, Ui.dp(12), Ui.dp(10));
        wrap.setLayoutParams(wlp);
        return wrap;
    }

    private void showStop(final Model.Station stop) {
        hideBusCard();
        showingStop = stop;
        // long-press the stop title to copy its name
        scTitle.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) { cm.setPrimaryClip(android.content.ClipData.newPlainText("stop", stop.displayName())); android.widget.Toast.makeText(MainActivity.this, "Copied: " + stop.displayName(), android.widget.Toast.LENGTH_SHORT).show(); }
                return true;
            }
        });
        scTitle.setText(stop.displayName());
        scRoutes.setText("Routes: …");
        scArrivals.setText("Loading arrivals…");
        scNear.setText("");
        stopCard.setVisibility(View.VISIBLE);
        final int token = ++scToken;
        StopInfo.load(this, stop, new StopInfo.Cb() {
            @Override public void done(List<Model.Route> routes, List<Model.Pred> preds) {
                if (token != scToken) return;
                StringBuilder r = new StringBuilder();
                for (Model.Route route : routes) { if (r.length() > 0) r.append(" · "); r.append(route.number); }
                scRoutes.setText(routes.isEmpty() ? "No routes listed for this stop" : "Routes here: " + r);
                StringBuilder arr = new StringBuilder();
                int n = Math.min(4, preds.size());
                for (int i = 0; i < n; i++) {
                    Model.Pred p = preds.get(i);
                    Model.Route route = App.state.routeById.get(p.routeId);
                    if (arr.length() > 0) arr.append("  ·  ");
                    arr.append("bus ").append(route != null ? route.number : "?").append(p.sec <= 60 ? " — arriving now" : " — in " + Widgets.mins(p.sec));
                }
                scArrivals.setText(arr.length() == 0 ? "No arrivals predicted right now" : "Next: " + arr);
                String near = StopInfo.nearNow(routes, stop, 700);
                scNear.setText(near.isEmpty() ? "No live bus within 700 m right now" : "Near now: " + near);
            }
        });
    }

    private Model.Station showingStop;
    private RouteMakerScreen tripScreen;

    /** "Plan trip from here" on a stop card: fill From in the Trip tab, then collapse the sheet so the
     *  user can tap a destination stop on the map (handled in MapView.Listener.onStopTap above). */
    private void startTripFromTap() {
        if (showingStop == null || tripScreen == null) return;
        hideStopCard();
        tripScreen.startFromStop(showingStop);
        pager.setPage(3, true);   // onPage(3) collapses the sheet so the map is visible
    }

    private void hideStopCard() {
        scToken++;
        if (stopCard != null) stopCard.setVisibility(View.GONE);
    }

    private void showBus(Model.Bus bus) {
        if (selectedBus != null && selectedBus.id == bus.id) { hideBusCard(); return; }   // tap again = deselect
        selectedBus = bus;
        map.selectedBusId = bus.id;
        Model.Route r = App.state.routeById.get(bus.routeId);
        bcTitle.setText("Route " + (r != null ? r.number : "?") + " · bus " + bus.name);
        bcAt.setText("Locating…");
        bcEta.setText("");
        bcStatus.setText("");
        busCard.setVisibility(View.VISIBLE);
        refreshBusCard();
    }

    private void refreshBusCard() {
        if (selectedBus == null) return;
        final Model.Bus bus = selectedBus;
        final Model.Route r = App.state.routeById.get(bus.routeId);
        if (r == null) return;
        final int token = ++bcToken;
        final int cid = App.state.city != null ? App.state.city.id : -1;
        List<Model.Station> st = App.state.stationsByRoute.get(bus.routeId);
        if (st != null) renderBusCard(token, bus, r, st);
        else if (cid > 0) Api.stations(cid, bus.routeId, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res == null) return;
                List<Model.Station> list = Model.stations(res);
                App.state.stationsByRoute.put(bus.routeId, list);
                if (token == bcToken) renderBusCard(token, bus, r, list);
            }
        });
    }

    private void renderBusCard(final int token, final Model.Bus bus, final Model.Route r, final List<Model.Station> st) {
        String at = Loc.busAt(st, bus);
        bcAt.setText((at.isEmpty() ? "" : "At " + at + " · ") + Math.round(bus.speed) + " km/h");
        bcFill.setText(bus.capacity > 0 ? "Fill " + bus.fillPct + "% " + Widgets.fillEmoji(bus.fillPct) + " · " + bus.filling + " of " + bus.capacity + " seats" : "Fill not reported by this bus");
        double off = Model.distToRoute(r, bus.lat, bus.lon);
        String stale = Health.staleReason(bus);
        String warning = bus.offline ? "This bus is offline — no GPS signal right now"
                : stale != null ? "Might be offline: " + stale
                : off > 80 ? "Looks off its route (" + Math.round(off / 10.0) * 10 + " m from the line) — it may go offline" : "";
        bcWarn.setText(warning);
        bcWarn.setVisibility(warning.isEmpty() ? View.GONE : View.VISIBLE);   // never an orphan ⚠ on an empty line
        List<Model.Station> fwdM = new ArrayList<Model.Station>(), bwdM = new ArrayList<Model.Station>();
        for (Model.Station x : st) (x.forward ? fwdM : bwdM).add(x);
        final List<Arrivals.Stop> fwd = Geo.stops(fwdM), bwd = Geo.stops(bwdM);
        final Arrivals.Bus busG = Geo.bus(bus);
        android.location.Location l = Loc.last(this);
        Theme t = Theme.get();
        if (l == null) {
            bcEta.setText("Allow location to see your stop");
            bcStatus.setTextColor(t.gray);
            bcStatus.setText("No location yet");
            return;
        }
        if (stale != null) {
            Arrivals.Info g0 = Arrivals.evaluate(fwd, bwd, busG, l.getLatitude(), l.getLongitude(), null);
            if (g0.yourStop != null) bcEta.setText("Your stop: " + g0.yourStop.name + " · " + Loc.meters(Model.dist(l.getLatitude(), l.getLongitude(), g0.yourStop.lat, g0.yourStop.lon)) + " away");
            bcStatus.setTextColor(t.gray);
            bcStatus.setText("Treated as offline — not counted as arriving");
            return;
        }
        Arrivals.Info info = Arrivals.evaluate(fwd, bwd, busG, l.getLatitude(), l.getLongitude(), null);   // refined with the server's reverse flag below
        if (info.yourStop != null) {
            bcEta.setText("Your stop: " + info.yourStop.name + " · " + Loc.meters(Model.dist(l.getLatitude(), l.getLongitude(), info.yourStop.lat, info.yourStop.lon)) + " away");
        } else bcEta.setText("");
        String distYou = info.yourStop == null ? "" : " (" + Loc.meters(Model.dist(l.getLatitude(), l.getLongitude(), info.yourStop.lat, info.yourStop.lon)) + " away)";
        if (info.uncertain) {
            bcStatus.setTextColor(t.gray);
            bcStatus.setText("Heading unclear right now · ≈ " + Math.abs(info.stopsAway) + (info.stopsAway == 1 ? " stop" : " stops") + " to " + (info.yourStop == null ? "your stop" : info.yourStop.name));
        } else if (info.passed) {
            bcStatus.setTextColor(t.orange);
            bcStatus.setText(info.stopsAway == 0 ? "At the stop nearest you" + distYou : "Already passed your stop");
        } else {
            bcStatus.setTextColor(t.green);
            bcStatus.setText("Arriving in ~" + Widgets.mins(info.etaSec) + " · " + info.stopsAway + (info.stopsAway == 1 ? " stop away" : " stops away") + distYou);
        }
        // sharpen with the prediction API when it has this bus: its "reverse" flag tells the travel direction for certain
        if (App.state.city != null && info.yourStop != null) {
            final Arrivals.Stop yourStop0 = info.yourStop;
            Api.prediction(App.state.city.id, stopIdOf(st, yourStop0), new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (token != bcToken || selectedBus == null || selectedBus.id != bus.id || res == null) return;
                    for (Model.Pred p : Model.preds(res)) {
                        if (p.routeId == bus.routeId && p.imei.equals(bus.imei)) {
                            Arrivals.Info info2 = Arrivals.evaluate(fwd, bwd, busG, l.getLatitude(), l.getLongitude(), p.reverse);
                            bcStatus.setTextColor(info2.passed ? t.orange : t.green);
                            String d2 = info2.yourStop == null ? "" : " (" + Loc.meters(Model.dist(l.getLatitude(), l.getLongitude(), info2.yourStop.lat, info2.yourStop.lon)) + " away)";
                            if (info2.passed) bcStatus.setText(info2.stopsAway == 0 ? "At the stop nearest you" + d2 : "Already passed your stop");
                            else bcStatus.setText("Arriving in " + Widgets.mins(p.sec) + " · " + info2.stopsAway + (info2.stopsAway == 1 ? " stop away" : " stops away") + d2);
                            break;
                        }
                    }
                }
            });
        }
    }

    private static int stopIdOf(List<Model.Station> st, Arrivals.Stop s) {
        for (Model.Station m : st) if (String.valueOf(m.id).equals(s.id)) return m.id;
        try { return Integer.parseInt(s.id); } catch (Exception e) { return -1; }
    }

    /** Hide the route from the map (deselect); it stays in favorites. */
    private void hideRouteFromMap() {
        if (selectedBus == null) return;
        int rid = selectedBus.routeId;
        App.store.setSelected(rid, false);
        Live.recompute();
        hideBusCard();
        applyLive();
        int p = pager.getPage();
        if (p >= 0 && p < screens.length) screens[p].refresh();
        Model.Route r = App.state.routeById.get(rid);
        toast("Route " + (r != null ? r.number : "") + " hidden from the map");
    }

    private void hideBusCard() {
        selectedBus = null;
        map.selectedBusId = -1;
        map.invalidate();
        busCard.setVisibility(View.GONE);
    }

    // ---------- pager / host ----------
    @Override public void onPage(int i) {
        for (int c = 0; c < chips.length; c++) Ui.selectChip(chips[c], c == i);
        screens[i].onShow();
        if (tripScreen == null) return;
        if (i == 3) root.setExpanded(false, true);      // Trip tab: minimise sheet so the map is visible for stop taps
        else tripScreen.cancelDestinationWait();         // leaving the Trip tab abandons a pending destination tap
    }

    @Override public void showPage(int index) { pager.setPage(index, true); }

    @Override public void openRoute(int routeId, int stationId) {
        if (App.state.city == null) return;
        App.store.addRecent(routeId);
        Live.recompute();
        Intent in = new Intent(this, RouteDetailActivity.class);
        in.putExtra("cid", App.state.city.id).putExtra("rid", routeId).putExtra("sid", stationId);
        startActivity(in);
    }

    @Override public void toast(String text) { Ui.toast(this, text); }

    @Override public void lockPager(boolean locked) { pager.setLocked(locked); }

    @Override public void selectionChanged() { Live.recompute(); applyLive(); Live.refresh(true); }

    // ---------- data ----------
    private void setupCity() {
        if (App.state.countries.isEmpty()) {
            Api.countries(new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (res != null) App.state.countries = Model.countries(res);
                    setupCity();
                }
            });
            return;
        }
        if (App.state.cities.isEmpty()) {
            Api.cities(App.store.countryId(), new Api.Cb() {
                @Override public void done(Object res, Exception err) {
                    if (res != null) App.state.cities = Model.cities(res);
                    setupCity();
                }
            });
            return;
        }
        int cid = App.store.cityId();
        boolean found = false;
        for (Model.City c : App.state.cities) if (c.id == cid) found = true;
        if (!found && !App.state.cities.isEmpty()) { cid = App.state.cities.get(0).id; App.store.setCityId(cid); }
        loadCity(cid);
    }

    private void loadCity(final int cid) {
        Api.city(cid, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                if (res == null) { cityLabel.setText("Couldn't reach infobus.kz"); return; }
                Model.City c = Model.obj(res) == null ? null : Model.City.parse(Model.obj(res));
                if (c == null) return;
                App.state.city = c;
                App.state.cityMessage = c.message;
                App.state.routes = new ArrayList<>();
                App.state.routeById.clear();
                App.state.stationsByRoute.clear();
                App.state.allStations = null;
                map.clearBuses();
                map.setRoutes(null);
                updateCityLabel();
                if (!mapCentered && c.located) { map.setCenter(c.lat, c.lon, 1L << c.zoom); mapCentered = true; }
                Live.recompute();
                Live.addListener(MainActivity.this);
                loadRoutes(true);
                loadStations();
            }
        });
    }

    private boolean stationsLoading;

    /** One-time per city: whole-city route↔stop map + station details (same model as the official app). */
    private void loadStations() {
        if (App.state.city == null || stationsLoading || App.state.allStations != null) return;
        stationsLoading = true;
        final int cid = App.state.city.id;
        final Object[] rs = new Object[1], all = new Object[1];
        final int[] pending = {2};
        final Runnable done = new Runnable() {
            @Override public void run() {
                if (--pending[0] > 0) return;
                stationsLoading = false;
                if (rs[0] == null || all[0] == null) return;
                App.state.stationsByRoute = Model.joinStations(rs[0], all[0]);
                App.state.allStations = Model.stations(all[0]);
                int p = pager.getPage();
                if (p >= 0 && p < screens.length) screens[p].refresh();
                applyLive();
            }
        };
        Api.routeStations(cid, new Api.Cb() {
            @Override public void done(Object res, Exception err) { rs[0] = res; done.run(); }
        });
        Api.allStations(cid, new Api.Cb() {
            @Override public void done(Object res, Exception err) { all[0] = res; done.run(); }
        });
    }

    /** Names are transliterated at display time, so a language switch only needs a refresh. */
    public void reloadForLanguage() {
        int p = pager.getPage();
        for (Screen sc : screens) sc.refresh();
        if (p >= 0 && p < screens.length) screens[p].onShow();
        applyLive();
        map.invalidate();
    }

    private void updateCityLabel() {
        if (App.state.city == null) return;
        String code = "";
        for (Model.Country c : App.state.countries) if (c.id == App.store.countryId()) code = c.code;
        cityLabel.setText((code.isEmpty() ? "" : code + " · ") + App.state.city.displayName());   // many phones render flag emojis as a globe → use the ISO code
    }

    /** "KZ" → 🇰🇿 (regional indicators); unknown codes → 🌐. */
    static String flag(String code) {
        if (code == null || code.length() != 2) return "\uD83C\uDF10";
        StringBuilder sb = new StringBuilder();
        for (char ch : code.toUpperCase().toCharArray()) {
            if (ch < 'A' || ch > 'Z') return "\uD83C\uDF10";
            sb.append((char) (0x1F1E6 + (ch - 'A')));
        }
        return sb.toString();
    }

    /** 7 quick taps on the logo: a little buzz + shake each time, then the mini game opens. */
    private int eggTaps;
    private long eggLast;

    private void eggTap(final View v) {
        long now = System.currentTimeMillis();
        if (now - eggLast > 2500) eggTaps = 0;
        eggLast = now;
        eggTaps++;
        GameActivity.vibrate(this, 20);
        v.animate().rotation(eggTaps % 2 == 0 ? 10 : -10).scaleX(0.92f).scaleY(0.92f).setDuration(70).withEndAction(new Runnable() {
            @Override public void run() { v.animate().rotation(0).scaleX(1f).scaleY(1f).setDuration(120).start(); }
        }).start();
        starBurst(v);
        if (eggTaps >= 7) {
            eggTaps = 0;
            startActivity(new Intent(this, ArcadeActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    /** Short star explosion from the logo (drawn in the overlay above everything). */
    private BurstView burst;

    private void starBurst(View anchor) {
        if (root == null || root.overlay() == null) return;
        if (burst != null && burst.getParent() instanceof ViewGroup) ((ViewGroup) burst.getParent()).removeView(burst);
        int[] a = new int[2], r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float cx = a[0] - r[0] + anchor.getWidth() / 2f, cy = a[1] - r[1] + anchor.getHeight() / 2f;
        burst = new BurstView(this, cx, cy);
        root.overlay().addView(burst, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    static final class BurstView extends View {
        private final float cx, cy;
        private final float[] ang, spd, size;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();
        private long t0;
        private final int[] colors = {0xFFFFD166, 0xFFF4F1DE, 0xFFD4C4A8, 0xFFB8C0CC};

        BurstView(android.content.Context c, float cx, float cy) {
            super(c);
            this.cx = cx; this.cy = cy;
            int n = 14;
            ang = new float[n]; spd = new float[n]; size = new float[n];
            java.util.Random r = new java.util.Random();
            for (int i = 0; i < n; i++) { ang[i] = (float) (r.nextFloat() * Math.PI * 2); spd[i] = Ui.dp(70 + r.nextFloat() * 70); size[i] = Ui.dp(5 + r.nextFloat() * 5); }
            for (int i = 0; i < 10; i++) {
                double an = -Math.PI / 2 + i * Math.PI / 5;
                float rr = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(an) * rr, y = (float) Math.sin(an) * rr;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            t0 = System.currentTimeMillis();
            setAlpha(0.95f);
        }

        @Override protected void onDraw(Canvas canvas) {
            float t = (System.currentTimeMillis() - t0) / 450f;
            if (t >= 1) {   // never remove a child while the parent is dispatching its draw pass
                post(new Runnable() { @Override public void run() { if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(BurstView.this); } });
                return;
            }
            float ease = 1f - (1f - t) * (1f - t);
            for (int i = 0; i < ang.length; i++) {
                float x = cx + (float) Math.cos(ang[i]) * spd[i] * ease, y = cy + (float) Math.sin(ang[i]) * spd[i] * ease + Ui.dp(20) * t * t;
                p.setColor(colors[i % colors.length]);
                p.setAlpha((int) (255 * (1f - t)));
                canvas.save(); canvas.translate(x, y); canvas.rotate(t * 300 + i * 40); canvas.scale(size[i] * (1f - t * 0.5f), size[i] * (1f - t * 0.5f));
                canvas.drawPath(star, p);
                canvas.restore();
            }
            postInvalidateOnAnimation();
        }
    }

    public void changeCity() {
        Dialogs.pickCity(this, new Runnable() {
            @Override public void run() { mapCentered = false; loadCity(App.store.cityId()); }
        });
    }

    private void loadRoutes(final boolean first) {
        if (App.state.city == null || routesLoading) return;
        routesLoading = true;
        final int v = ++routesVersion;
        Api.routes(App.state.city.id, new Api.Cb() {
            @Override public void done(Object res, Exception err) {
                routesLoading = false;
                if (res == null || v != routesVersion) { if (first && res == null) toast("Couldn't load routes"); return; }
                List<Model.Route> rs = Model.routes(res);
                Collections.sort(rs, new Comparator<Model.Route>() {
                    @Override public int compare(Model.Route a, Model.Route b) {
                        int na, nb;
                        try { na = Integer.parseInt(a.number.trim()); nb = Integer.parseInt(b.number.trim()); return na != nb ? (na < nb ? -1 : 1) : a.name.compareTo(b.name); }
                        catch (NumberFormatException e) { return a.number.compareTo(b.number); }
                    }
                });
                App.state.routes = rs;
                App.state.routeById.clear();
                for (Model.Route r : rs) App.state.routeById.put(r.id, r);
                App.state.routesLoadedAt = System.currentTimeMillis();
                Live.recompute();
                int p = pager.getPage();
                if (p >= 0 && p < screens.length) screens[p].onShow();
                applyLive();
                Live.refresh(true);
            }
        });
    }

    @Override public void onUpdate() { applyLive(); }

    private void applyLive() {
        map.setRoutes(Live.watchedRoutes());
        List<Model.Station> stops = new ArrayList<>();
        java.util.Set<Integer> watched = new java.util.HashSet<>(Live.watching());
        for (int i = 0; i < Live.watching().size(); i++) {
            int rid = Live.watching().get(i);
            map.updateRoute(rid, Live.busesFor(rid));
            List<Model.Station> l = App.state.stationsByRoute.get(rid);
            if (l != null) stops.addAll(l);
        }
        for (Integer rid : map.trackedRoutes()) if (!watched.contains(rid)) map.removeRoute(rid);   // deselected → gone at once
        if (stops.isEmpty() && App.state.allStations != null) stops.addAll(App.state.allStations);   // stops always tappable
        map.setMinorStops(stops, 1L << Config.stopDotsZoom());   // stop dots appear once you zoom in
        updateWalkLine();
    }

    private void locateMe() {
        if (!Loc.granted(this)) { Loc.request(this); return; }
        Location last = Loc.last(this);
        if (last != null) map.animateTo(last.getLatitude(), last.getLongitude(), Math.max(map.getScale(), 1L << 15), 600);
        else toast("Location not available yet – tap again");
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        Loc.onPermissionResult(this, ok);
        if (ok) locateMe();
    }

    private double userLat, userLon;
    private boolean hasUser;

    @Override protected void onStart() { super.onStart(); UpdateInstall.visible(true); }
    @Override protected void onStop() { UpdateInstall.visible(false); super.onStop(); }

    @Override protected void onResume() {
        super.onResume();
        Live.addListener(this);
        applyLive();

        Loc.start(this, new Loc.Update() {
            @Override public void onLocation(double lat, double lon) { onUserLocation(lat, lon); }
        });
    }

    @Override protected void onPause() { Loc.stop(); super.onPause(); }

    private void onUserLocation(double lat, double lon) {
        userLat = lat; userLon = lon; hasUser = true;
        map.setUserLocation(lat, lon);
        updateWalkLine();
        if (selectedBus != null) refreshBusCard();
    }

    /** Dashed walking line from you to the nearest stop of the routes on the map. */
    private void updateWalkLine() {
        if (!hasUser) { map.clearWalk(); return; }
        Model.Station best = null; double bd = Double.MAX_VALUE;
        for (int i = 0; i < Live.watching().size(); i++) {
            List<Model.Station> l = App.state.stationsByRoute.get(Live.watching().get(i));
            if (l == null) continue;
            for (Model.Station st : l) {
                if (st.lat == 0 && st.lon == 0) continue;
                double d = Model.dist(userLat, userLon, st.lat, st.lon);
                if (d < bd) { bd = d; best = st; }
            }
        }
        if (best != null) map.setWalkTo(best.lat, best.lon); else map.clearWalk();
    }
}
