import re, sys

# ---- RouteMakerScreen: add map stop tap flow ----
p = 'app/src/com/infobus/live/RouteMakerScreen.java'
s = open(p).read()

if 'onMapStopTap' not in s:
    marker = '    @Override public void onShow() {'
    new_methods = '''    /** Called from the map: fill the next empty From/To slot. */
    public static void onMapStopTap(Model.Station s) {
        if (me != null) me.onMapStopPicked(s);
    }

    /** True if Trip tab is open and waiting for map input. */
    public static boolean isPlanningFromMap() {
        return me != null && me.isOnTripTab && (me.from == null || me.to == null);
    }

    boolean isOnTripTab;

    void setOnTripTab(boolean on) { isOnTripTab = on; }

    void onMapStopPicked(Model.Station s) {
        if (from == null) {
            from = s;
            updateStops();
            if (host != null) host.toast("From: " + s.displayName() + " — now tap another stop");
        } else if (to == null) {
            to = s;
            updateStops();
            if (host != null) host.toast("To: " + s.displayName() + " — searching routes…");
            find();
        } else {
            from = s;
            to = null;
            updateStops();
            if (host != null) host.toast("From: " + s.displayName() + " — now tap another stop");
        }
    }

''' + marker
    s = s.replace(marker, new_methods, 1)
    # set isOnTripTab in onShow
    s = s.replace(
        '    @Override public void onShow() {',
        '    @Override public void onShow() { isOnTripTab = true;',
        1
    )
    # restore me field + lifecycle
    s = s.replace(
        '    private TextView fromRoutes, toRoutes;',
        '    private TextView fromRoutes, toRoutes;\n    private static RouteMakerScreen me;'
    )
    s = s.replace(
        '    public void startFromStop(Model.Station s) {',
        '    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); me = this; }\n    @Override protected void onDetachedFromWindow() { me = null; super.onDetachedFromWindow(); }\n\n    public void startFromStop(Model.Station s) {'
    )
    open(p, 'w').write(s)

# ---- MainActivity: Trip tab map tap flow ----
p = 'app/src/com/infobus/live/MainActivity.java'
s = open(p).read()
if 'isPlanningFromMap' not in s:
    s = s.replace(
        '''                if (TripPlan.active()) {
                    tripScreen.setDestinationStop(stop);
                    TripPlan.cancel();
                    tripBanner.setVisibility(View.GONE);
                    pager.setPage(3, true);
                    root.setExpanded(true, true);
                    return;
                }
                showStop(stop);''',
        '''                if (RouteMakerScreen.isPlanningFromMap()) {
                    RouteMakerScreen.onMapStopTap(stop);
                    return;
                }
                showStop(stop);'''
    )
    open(p, 'w').write(s)

print("patched")
