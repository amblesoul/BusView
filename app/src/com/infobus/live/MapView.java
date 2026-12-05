package com.infobus.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight slippy map (Web Mercator). Gestures: one-finger pan/fling, double-tap zoom in,
 * two-finger tap zoom out, and a hand-rolled pinch-zoom (no ScaleGestureDetector) that is never
 * fought by panning. Draws route polylines, stops, the user's position and live buses that glide
 * between GPS updates. Zoom buttons are available for devices with quirky multi-touch.
 */
public class MapView extends View {
    public interface Listener { void onTap(double lat, double lon); void onBusTap(Model.Bus bus); void onStopTap(Model.Station stop); }
    public interface TouchNotify { void onStart(); void onEnd(); }

    public static final double MAX_SCALE = 1L << 19;
    private static final int[] PALETTE = {
            0xFF6B2BD9, 0xFF1A73E8, 0xFFE8710A, 0xFF0B8043, 0xFFD93025,
            0xFF00897B, 0xFFC2185B, 0xFF5D4037, 0xFF3F51B5, 0xFF7CB342};

    double cx = 0.5, cy = 0.5, scale = 1 << 13;
    double minScale = 1 << 9, maxScale = MAX_SCALE;
    int topInset, bottomInset;

    private final List<Model.Route> routes = new ArrayList<>();
    private final List<Model.Station> stops = new ArrayList<>();
    private final Set<Integer> emphasized = new HashSet<>();
    private List<Model.Station> minorStops;
    private double minorStopsMinScale = 1L << 15;
    private final Map<Long, BusPos> pos = new LinkedHashMap<>();
    private final Map<Long, Model.Bus> busById = new HashMap<>();
    private final Map<Integer, Integer> routeColors = new HashMap<>();
    private int paletteIdx = 0;

    private final List<com.infobus.live.logic.FriendList.Friend> friends = new ArrayList<>();
    boolean interactive = true, showStops = false, showAttribution = true;
    String attributionText;
    int selectedStopId = -1;
    long selectedBusId = -1;
    double userLat, userLon;
    boolean hasUser;
    private double walkLat, walkLon;
    private boolean hasWalk;
    Listener listener;
    TouchNotify touchNotify;
    private TileCache cache;

    private GestureDetector gd;
    private OverScroller fling;
    private int flingLastX, flingLastY;
    private ValueAnimator anim;

    // manual pinch state
    private boolean pinching, suppressScroll;
    private float pinchSpan0;
    private double pinchScale0, pinchWX, pinchWY;
    private long twoFingerDown;
    private float twoFingerX, twoFingerY;
    private boolean twoFingerTap;

    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint parentPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** Inverted + dimmed: turns standard OpenStreetMap tiles into a dark map for the dark theme. */
    private static final android.graphics.ColorMatrix DARK_OSM = new android.graphics.ColorMatrix(new float[]{
            -0.82f, 0, 0, 0, 225, 0, -0.82f, 0, 0, 225, 0, 0, -0.82f, 0, 225, 0, 0, 0, 1, 0});
    private final Paint bgPaint = new Paint();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lineHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint busFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint busRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint busText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint userPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint userHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint walkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFriendRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFriendFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFriendText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint attrText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint attrBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Rect src = new Rect();
    private final Path path = new Path();
    private final float density;

    static final class BusPos {
        long id; int routeId; String number = "";
        float lat, lon, tLat, tLon, dir, tDir; long seen; float speed; boolean stale;
    }

    public MapView(Context c) { super(c); density = c.getResources().getDisplayMetrics().density; init(); }
    public MapView(Context c, AttributeSet a) { super(c, a); density = c.getResources().getDisplayMetrics().density; init(); }

    private void init() {
        cache = TileCache.get();
        cache.setVariant(Theme.get().dark ? "Dark_Gray_Base" : "Light_Gray_Base");
        setWillNotDraw(false);
        linePaint.setStyle(Paint.Style.STROKE); linePaint.setStrokeCap(Paint.Cap.ROUND); linePaint.setStrokeJoin(Paint.Join.ROUND); linePaint.setStrokeWidth(3.5f * density);
        lineHalo.setStyle(Paint.Style.STROKE); lineHalo.setStrokeCap(Paint.Cap.ROUND); lineHalo.setStrokeJoin(Paint.Join.ROUND); lineHalo.setStrokeWidth(8 * density);
        stopFill.setColor(Color.WHITE); stopStroke.setStyle(Paint.Style.STROKE); stopStroke.setStrokeWidth(1.5f * density);
        busRing.setStyle(Paint.Style.STROKE); busRing.setStrokeWidth(1.5f * density); busRing.setColor(Color.WHITE);
        busText.setTextAlign(Paint.Align.CENTER); busText.setTypeface(Ui.MEDIUM); busText.setColor(Color.WHITE);
        arrowPaint.setStyle(Paint.Style.STROKE); arrowPaint.setStrokeWidth(2.5f * density); arrowPaint.setStrokeCap(Paint.Cap.ROUND);
        userPaint.setColor(0xFF2D6C9F); userHalo.setColor(0x332D6C9F);
        walkPaint.setStyle(Paint.Style.STROKE); walkPaint.setStrokeWidth(3f * density); walkPaint.setStrokeCap(Paint.Cap.ROUND);
        walkPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{9f * density, 7f * density}, 0));
        pFriendText.setTextAlign(Paint.Align.CENTER); pFriendText.setTypeface(Ui.MEDIUM); pFriendText.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        tagText.setTypeface(Ui.MEDIUM); tagText.setTextAlign(Paint.Align.CENTER); tagText.setColor(0xFF0D1B2A);
        tagBg.setColor(0xFFF4F1DE);
        attrText.setTypeface(Ui.REGULAR); attrText.setColor(0xFF333333);
        attrBg.setColor(0xAAFFFFFF);

        gd = new GestureDetector(getContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { stopAnim(); suppressScroll = false; return true; }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (pinching || suppressScroll) return false;   // never pan while / right after pinching
                pan(dx, dy);
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) { if (pinching) return false; startFling(vx, vy); return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) { if (!pinching) handleTap(e.getX(), e.getY()); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { zoomTo(Math.min(maxScale, scale * 2), e.getX(), e.getY()); return true; }
        });
        fling = new OverScroller(getContext());
    }

    // ---- projection ----
    static double lonToX(double lon) { return (lon + 180) / 360; }
    static double latToY(double lat) { double r = Math.toRadians(lat); return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2; }
    static double xToLon(double x) { return x * 360 - 180; }
    static double yToLat(double y) { return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y)))); }

    /** Vertical centre of the *visible* area (between the top bar and the bottom sheet). */
    private float cyPx() { return getHeight() / 2f + (topInset - bottomInset) / 2f; }

    public double getCenterLat() { return yToLat(cy); }
    public double getCenterLon() { return xToLon(cx); }
    public double getScale() { return scale; }

    double sx(double lon) { return (lonToX(lon) - cx) * 256 * scale + getWidth() / 2.0; }
    double sy(double lat) { return (latToY(lat) - cy) * 256 * scale + cyPx(); }
    double toLon(float x) { return xToLon((x - getWidth() / 2.0) / (256 * scale) + cx); }
    double toLat(float y) { return yToLat((y - cyPx()) / (256 * scale) + cy); }

    /** Insets covered by the top bar (top) and the bottom sheet (bottom); the map centres in what remains. */
    public void setViewportInsets(int top, int bottom) {
        if (top == topInset && bottom == bottomInset) return;
        topInset = top; bottomInset = bottom;
        invalidate();
    }

    public void setUserLocation(double lat, double lon) { userLat = lat; userLon = lon; hasUser = true; invalidate(); }
    public void clearUser() { hasUser = false; invalidate(); }

    /** Dashed walking line from your position to a stop (a different colour from any bus route). */
    public void setWalkTo(double lat, double lon) { walkLat = lat; walkLon = lon; hasWalk = true; invalidate(); }
    public void clearWalk() { hasWalk = false; invalidate(); }

    public void setCenter(double lat, double lon, double newScale) {
        cy = latToY(Math.max(-85, Math.min(85, lat)));
        cx = lonToX(lon);
        if (newScale > 0) scale = clamp(newScale, minScale, maxScale);
        clampCenter();
        invalidate();
    }

    /** Zoom to a scale keeping the map point under (px, py) fixed (screen pixels). */
    public void zoomTo(double targetScale, float px, float py) {
        stopAnim();
        final double fCx = cx, fCy = cy, fScale = scale;
        final double tScale = clamp(targetScale, minScale, maxScale);
        double wx = (px - getWidth() / 2.0) / (256 * scale) + cx;
        double wy = (py - cyPx()) / (256 * scale) + cy;
        final double tCx = wx - (px - getWidth() / 2.0) / (256 * tScale);
        final double tCy = wy - (py - cyPx()) / (256 * tScale);
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(250);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                scale = fScale * Math.pow(tScale / fScale, t);
                cx = fCx + (tCx - fCx) * t;
                cy = fCy + (tCy - fCy) * t;
                clampCenter();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator a) { anim = null; } });
        anim.start();
    }

    /** Button zoom centred on the visible area. */
    public void zoomIn() { zoomTo(Math.min(maxScale, scale * 2), getWidth() / 2f, cyPx()); }
    public void zoomOut() { zoomTo(Math.max(minScale, scale / 2), getWidth() / 2f, cyPx()); }

    public void animateTo(final double lat, final double lon, final double targetScale, int duration) {
        stopAnim();
        final double fCx = cx, fCy = cy, fScale = scale;
        final double tCy = latToY(Math.max(-85, Math.min(85, lat))), tCx = lonToX(lon);
        final double tScale = clamp(targetScale > 0 ? targetScale : scale, minScale, maxScale);
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(duration);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                double s = fScale * Math.pow(tScale / fScale, t);
                scale = s;
                cx = fCx + (tCx - fCx) * t;
                cy = fCy + (tCy - fCy) * t;
                clampCenter();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator a) { anim = null; } });
        anim.start();
    }

    private void stopAnim() {
        if (anim != null) { anim.cancel(); anim = null; }
        if (!fling.isFinished()) fling.forceFinished(true);
    }

    private void pan(float dx, float dy) {
        cx += dx / (256 * scale);
        cy += dy / (256 * scale);
        clampCenter();
        invalidate();
    }

    private void startFling(float vx, float vy) {
        flingLastX = 0; flingLastY = 0;
        // fling deltas are applied with pan(dx, dy) like scroll distances (previous - current), hence negated;
        // damped so a swipe glides a screen or two instead of crossing the region
        fling.fling(0, 0, -(int) (vx * 0.35f), -(int) (vy * 0.35f), -1000000, 1000000, -1000000, 1000000);
        postInvalidateOnAnimation();
    }

    private void clampCenter() { cy = Math.max(latToY(85), Math.min(latToY(-85), cy)); }

    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    @Override public void computeScroll() {
        if (fling.computeScrollOffset()) {
            int nx = fling.getCurrX(), ny = fling.getCurrY();
            pan(nx - flingLastX, ny - flingLastY);
            flingLastX = nx; flingLastY = ny;
            postInvalidateOnAnimation();
        }
    }

    private static float span(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }
    private static float midX(MotionEvent e) { return (e.getX(0) + e.getX(1)) / 2f; }
    private static float midY(MotionEvent e) { return (e.getY(0) + e.getY(1)) / 2f; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!interactive) return false;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN && touchNotify != null) touchNotify.onStart();
        switch (a) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    stopAnim();
                    pinching = true; suppressScroll = true;
                    pinchSpan0 = span(e); pinchScale0 = scale;
                    float mx = midX(e), my = midY(e);
                    pinchWX = (mx - getWidth() / 2.0) / (256 * scale) + cx;
                    pinchWY = (my - cyPx()) / (256 * scale) + cy;
                    twoFingerDown = e.getEventTime(); twoFingerX = mx; twoFingerY = my; twoFingerTap = true;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pinching && e.getPointerCount() >= 2) {
                    float s = span(e);
                    if (s > 10f && pinchSpan0 > 0) {
                        scale = clamp(pinchScale0 * s / pinchSpan0, minScale, maxScale);
                        float mx = midX(e), my = midY(e);
                        cx = pinchWX - (mx - getWidth() / 2.0) / (256 * scale);
                        cy = pinchWY - (my - cyPx()) / (256 * scale);
                        clampCenter();
                        invalidate();
                    }
                    return true;
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pinching && a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) {
                    // one finger lifted: a short, still two-finger touch counts as a tap → zoom out
                    if (twoFingerTap && e.getPointerCount() >= 2 && Math.hypot(midX(e) - twoFingerX, midY(e) - twoFingerY) < Ui.dp(14)
                            && e.getEventTime() - twoFingerDown < 300 && Math.abs(scale - pinchScale0) < 0.04) {
                        pinching = false;
                        zoomOut();
                        return true;
                    }
                    pinching = false;   // keep suppressScroll until all fingers lift
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { pinching = false; suppressScroll = false; twoFingerTap = false; }
                break;
            default:
                break;
        }
        gd.onTouchEvent(e);
        if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && touchNotify != null) touchNotify.onEnd();
        return true;
    }

    private void handleTap(float x, float y) {
        float best = Ui.dp(22);
        Model.Bus hit = null;
        for (BusPos b : pos.values()) {
            float d = (float) Math.hypot(sx(b.lon) - x, sy(b.lat) - y);
            if (d < best) { best = d; hit = busById.get(b.id); }
        }
        if (hit != null && listener != null) { listener.onBusTap(hit); performClick(); return; }
        if (showStops) {
            for (Model.Station s : stops) {
                if (Math.hypot(sx(s.lon) - x, sy(s.lat) - y) < Ui.dp(14)) {
                    if (listener != null) listener.onStopTap(s);
                    performClick(); return;
                }
            }
        }
        if (minorStops != null && scale >= minorStopsMinScale) {
            Model.Station hitS = null; float bd = Ui.dp(14);
            for (Model.Station s : minorStops) {
                float d = (float) Math.hypot(sx(s.lon) - x, sy(s.lat) - y);
                if (d < bd) { bd = d; hitS = s; }
            }
            if (hitS != null && listener != null) { listener.onStopTap(hitS); performClick(); return; }
        }
        selectedBusId = -1;
        if (listener != null) listener.onTap(toLat(y), toLon(x));
        performClick();
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    // ---- data ----
    public int colorFor(int routeId) {
        Integer c = routeColors.get(routeId);
        if (c == null) { c = PALETTE[paletteIdx++ % PALETTE.length]; routeColors.put(routeId, c); }
        return c;
    }

    public void setRoutes(List<Model.Route> rs) {
        routes.clear();
        if (rs != null) routes.addAll(rs);
        for (Model.Route r : routes) colorFor(r.id);
        invalidate();
    }

    /** Stops drawn on the map; stops in the current direction are emphasised (primary outline). */
    public void setStops(List<Model.Station> ss, List<Model.Station> emphasize) {
        stops.clear();
        if (ss != null) stops.addAll(ss);
        emphasized.clear();
        if (emphasize != null) for (Model.Station s : emphasize) emphasized.add(s.id);
        showStops = !stops.isEmpty();
        invalidate();
    }

    /** Friends' positions: sage rings with their initial, never mixed up with bus tags. */
    public void setFriends(List<com.infobus.live.logic.FriendList.Friend> list) {
        friends.clear();
        if (list != null) for (com.infobus.live.logic.FriendList.Friend f : list) if (f.showOnMap && f.t > 0 && (f.lat != 0 || f.lon != 0)) friends.add(f);
        invalidate();
    }

    /** Secondary stops (e.g. every stop of the routes on the home map) drawn small when zoomed in. */
    public void setMinorStops(List<Model.Station> ss, double minScale) {
        minorStops = ss;
        minorStopsMinScale = minScale;
        invalidate();
    }

    /** Replaces the buses of one route, keeping the others; markers glide to the new positions. */
    public void updateRoute(int routeId, List<Model.Bus> buses) {
        long now = System.currentTimeMillis();
        Set<Long> seen = new HashSet<>();
        if (buses != null) {
            for (Model.Bus b : buses) {
                if (b.offline) continue;
                seen.add(b.id);
                busById.put(b.id, b);
                BusPos p = pos.get(b.id);
                if (p == null) { p = new BusPos(); p.id = b.id; p.routeId = routeId; p.lat = (float) b.lat; p.lon = (float) b.lon; p.dir = b.direction; pos.put(b.id, p); }
                p.routeId = routeId; p.number = busNumber(b); p.tLat = (float) b.lat; p.tLon = (float) b.lon; p.tDir = b.direction; p.seen = now; p.speed = (float) b.speed; p.stale = Health.isStale(b);
            }
        }
        java.util.Iterator<Map.Entry<Long, BusPos>> it = pos.entrySet().iterator();
        while (it.hasNext()) {
            BusPos p = it.next().getValue();
            if (now - p.seen > 90000 || (p.routeId == routeId && !seen.contains(p.id))) { it.remove(); busById.remove(p.id); }
        }
        invalidate();
    }

    public void clearBuses() { pos.clear(); busById.clear(); invalidate(); }

    /** Drops every marker of a route that is no longer selected. */
    public void removeRoute(int routeId) {
        java.util.Iterator<Map.Entry<Long, BusPos>> it = pos.entrySet().iterator();
        while (it.hasNext()) if (it.next().getValue().routeId == routeId) { it.remove(); }
        invalidate();
    }

    /** Route ids that currently have markers on the map. */
    public java.util.Set<Integer> trackedRoutes() {
        java.util.Set<Integer> out = new java.util.HashSet<>();
        for (BusPos b : pos.values()) out.add(b.routeId);
        return out;
    }

    private static String busNumber(Model.Bus b) {
        if (b.routeId == 0) return "";
        Model.Route r = App.state.routeById.get(b.routeId);
        return r != null ? r.number : "";
    }

    public int busCount() { return pos.size(); }

    public void fitToRoutes(float paddingDp) {
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        boolean any = false;
        for (Model.Route r : routes) for (double[] pt : r.points()) { minLat = Math.min(minLat, pt[0]); maxLat = Math.max(maxLat, pt[0]); minLon = Math.min(minLon, pt[1]); maxLon = Math.max(maxLon, pt[1]); any = true; }
        for (Model.Station s : stops) { minLat = Math.min(minLat, s.lat); maxLat = Math.max(maxLat, s.lat); minLon = Math.min(minLon, s.lon); maxLon = Math.max(maxLon, s.lon); any = true; }
        if (!any || getWidth() == 0 || getHeight() == 0) return;
        fitBounds(minLat, minLon, maxLat, maxLon, paddingDp);
    }

    private void fitBounds(double minLat, double minLon, double maxLat, double maxLon, float paddingDp) {
        double pad = Ui.dp(paddingDp);
        double visTop = topInset + pad, visBottom = getHeight() - bottomInset - pad;
        double x0 = lonToX(minLon), x1 = lonToX(maxLon), y0 = latToY(maxLat), y1 = latToY(minLat);
        double sx = (getWidth() - 2 * pad) / Math.max(1e-9, (x1 - x0) * 256), sy = (visBottom - visTop) / Math.max(1e-9, (y1 - y0) * 256);
        scale = clamp(Math.min(sx, sy) * 0.95, minScale, maxScale);
        cx = (x0 + x1) / 2; cy = (y0 + y1) / 2;
        clampCenter();
        invalidate();
    }

    public void fitToPoints(double lat1, double lon1, double lat2, double lon2, float paddingDp) {
        if (getWidth() == 0 || getHeight() == 0) return;
        fitBounds(Math.min(lat1, lat2), Math.min(lon1, lon2), Math.max(lat1, lat2), Math.max(lon1, lon2), paddingDp);
    }

    // ---- drawing ----
    @Override protected void onDraw(Canvas canvas) {
        Theme t = Theme.get();
        bgPaint.setColor(App.ctx.getResources().getColor(R.color.map_bg));
        canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);

        int z = (int) clamp(Math.floor(Math.log(scale) / Math.log(2) + 1e-9), 0, 19);
        tilePaint.setColorFilter(t.dark && z >= 17 ? new android.graphics.ColorMatrixColorFilter(DARK_OSM) : null);   // z≥17 tiles are OpenStreetMap
        double ts = 256 * scale / (1L << z);
        int n = 1 << z;
        double x0 = ((0 - getWidth() / 2.0) / (256 * scale) + cx) * n;
        double y0 = ((0 - cyPx()) / (256 * scale) + cy) * n;
        int tx0 = (int) Math.floor(x0), ty0 = (int) Math.floor(y0);
        int tx1 = (int) Math.floor(x0 + getWidth() / ts), ty1 = (int) Math.floor((y0 * ts + getHeight()) / ts);
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                if (tx < 0 || tx >= n || ty < 0 || ty >= n) continue;
                float left = (float) ((tx - x0) * ts), top = (float) ((ty - y0) * ts);
                tmp.set(left, top, left + (float) ts, top + (float) ts);
                Bitmap b = cache.get(z, tx, ty);
                if (b != null) canvas.drawBitmap(b, null, tmp, tilePaint);
                else { drawParent(canvas, z, tx, ty, left, top, ts); cache.request(z, tx, ty, this); }
            }
        }

        // route polylines
        for (Model.Route r : routes) {
            List<double[]> pts = r.points();
            if (pts.size() < 2) continue;
            path.reset();
            path.moveTo((float) sx(pts.get(0)[1]), (float) sy(pts.get(0)[0]));
            for (int i = 1; i < pts.size(); i++) path.lineTo((float) sx(pts.get(i)[1]), (float) sy(pts.get(i)[0]));
            path.close();
            lineHalo.setColor(Ui.withAlpha(t.dark ? Color.BLACK : Color.WHITE, 0.4f));
            canvas.drawPath(path, lineHalo);
            linePaint.setColor(Ui.withAlpha(colorFor(r.id), 0.85f));
            canvas.drawPath(path, linePaint);
        }

        // secondary stops (home map when zoomed in)
        if (minorStops != null && scale >= minorStopsMinScale) {
            stopStroke.setStrokeWidth(1.5f * density);
            stopStroke.setColor(t.outline);
            float rr = Ui.dp(4);
            for (Model.Station s : minorStops) {
                float x = (float) sx(s.lon), y = (float) sy(s.lat);
                if (x < -10 || y < -10 || x > getWidth() + 10 || y > getHeight() + 10) continue;
                canvas.drawCircle(x, y, rr, stopFill);
                canvas.drawCircle(x, y, rr, stopStroke);
            }
            stopStroke.setStrokeWidth(1.5f * density);
        }

        // walking line to your stop (sage, dashed) + user location
        if (hasWalk && hasUser) {
            path.reset();
            path.moveTo((float) sx(userLon), (float) sy(userLat));
            path.lineTo((float) sx(walkLon), (float) sy(walkLat));
            walkPaint.setColor(t.dark ? 0xFF9DB8A0 : 0xFF5F7A63);
            canvas.drawPath(path, walkPaint);
        }
        if (hasUser) {
            float ux = (float) sx(userLon), uy = (float) sy(userLat);
            canvas.drawCircle(ux, uy, Ui.dp(18), userHalo);
            canvas.drawCircle(ux, uy, Ui.dp(7), userPaint);
            canvas.drawCircle(ux, uy, Ui.dp(7), busRing);
        }

        // stops of the route (both directions; the shown direction in primary)
        if (showStops) {
            for (Model.Station s : stops) {
                float x = (float) sx(s.lon), y = (float) sy(s.lat);
                boolean sel = s.id == selectedStopId;
                boolean emph = emphasized.contains(s.id);
                float rr = Ui.dp(sel ? 6 : (emph ? 4 : 3));
                if (sel) stopStroke.setColor(t.primary);
                else stopStroke.setColor(emph ? t.primary : t.outlineVariant);
                if (sel) { stopFill.setColor(t.primary); canvas.drawCircle(x, y, rr, stopFill); canvas.drawCircle(x, y, rr, busRing); stopFill.setColor(Color.WHITE); }
                else { canvas.drawCircle(x, y, rr, stopFill); canvas.drawCircle(x, y, rr, stopStroke); }
            }
        }

        // buses: top-down bus icon rotated to its heading (+ route tag), gliding to the latest GPS fix
        boolean moving = false;
        boolean detailed = pos.size() <= 6 || scale >= (1L << 14);
        float bw = Ui.dp(detailed ? 12 : 9), bh = Ui.dp(detailed ? 20 : 15);
        tagText.setTextSize(sp(9));
        for (BusPos b : pos.values()) {
            double dLat = b.tLat - b.lat, dLon = b.tLon - b.lon;
            if (Math.abs(dLat) + Math.abs(dLon) > 1e-6) { b.lat += dLat * 0.12f; b.lon += dLon * 0.12f; moving = true; }
            float dd = b.tDir - b.dir;
            if (dd > 180) dd -= 360; else if (dd < -180) dd += 360;
            if (Math.abs(dd) > 1) { b.dir += dd * 0.15f; moving = true; }
            float x = (float) sx(b.lon), y = (float) sy(b.lat);
            if (x < -bw * 2 || y < -bh * 2 || x > getWidth() + bw * 2 || y > getHeight() + bh * 2) continue;
            int col = b.stale ? t.gray : colorFor(b.routeId);   // off-route / silent for minutes = shown as offline
            if (b.id == selectedBusId) {
                busFill.setColor(Ui.withAlpha(col, 0.28f));
                canvas.drawCircle(x, y, bh * 0.95f, busFill);
            }
            drawBusIcon(canvas, x, y, b.dir, col, bw, bh);
            if (detailed && !b.number.isEmpty()) {
                String label = b.number;
                if (b.stale) label = label + " ⚠";
                float tw = tagText.measureText(label), th = sp(9) + Ui.dp(4);
                float left = x + bw * 0.7f, top = y - bh * 0.5f - th * 0.55f;
                tmp.set(left, top, left + tw + Ui.dp(7), top + th);
                canvas.drawRoundRect(tmp, th / 2, th / 2, tagBg);
                tagText.setColor(b.stale ? 0xFF6B6F76 : 0xFF0D1B2A);
                canvas.drawText(label, left + Ui.dp(3.5f) + tw / 2, top + sp(9) + Ui.dp(1.5f), tagText);
            }
        }
        // friends
        for (com.infobus.live.logic.FriendList.Friend f : friends) {
            float x = (float) sx(f.lon), y = (float) sy(f.lat);
            if (x < -40 || y < -40 || x > getWidth() + 40 || y > getHeight() + 40) continue;
            boolean stale = !com.infobus.live.logic.Crypto.fresh(f.t, System.currentTimeMillis());
            pFriendRing.setColor(stale ? Ui.withAlpha(0xFF5F7A63, 0.45f) : 0xFF5F7A63);
            canvas.drawCircle(x, y, Ui.dp(15), pFriendRing);
            pFriendFill.setColor(stale ? Ui.withAlpha(0xFFF4F1DE, 0.6f) : 0xFFF4F1DE);
            canvas.drawCircle(x, y, Ui.dp(12), pFriendFill);
            pFriendText.setColor(stale ? Ui.withAlpha(0xFF0D1B2A, 0.5f) : 0xFF0D1B2A);
            String initial = f.name.isEmpty() ? "?" : f.name.substring(0, 1).toUpperCase();
            canvas.drawText(initial, x, y + Ui.dp(4.5f), pFriendText);
        }

        if (moving) postInvalidateOnAnimation();

        if (showAttribution && getWidth() > 0) {
            attrText.setTextSize(sp(9));
            String a = attributionText != null ? attributionText : getContext().getString(R.string.attribution);
            float w = attrText.measureText(a), h = sp(9) + Ui.dp(6);
            float left = Ui.dp(8), bottom = getHeight() - bottomInset - Ui.dp(6);
            tmp.set(left, bottom - h, left + w + Ui.dp(8), bottom);
            canvas.drawRoundRect(tmp, Ui.dp(3), Ui.dp(3), attrBg);
            canvas.drawText(a, left + Ui.dp(4), bottom - Ui.dp(5), attrText);
        }
    }

    /** Top-down bus body pointing "up", rotated so the windshield faces the direction of travel. */
    private void drawBusIcon(Canvas canvas, float x, float y, float dir, int color, float w, float h) {
        canvas.save();
        canvas.rotate(dir, x, y);
        float r = w * 0.32f;
        tmp.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        busFill.setColor(Ui.withAlpha(0xFF000000, 0.18f));
        canvas.drawRoundRect(tmp.left + Ui.dp(1), tmp.top + Ui.dp(1.5f), tmp.right + Ui.dp(1), tmp.bottom + Ui.dp(1.5f), r, r, busFill);
        busFill.setColor(color);
        canvas.drawRoundRect(tmp, r, r, busFill);
        busRing.setStrokeWidth(Ui.dp(1.4f));
        canvas.drawRoundRect(tmp, r, r, busRing);
        float wy = y - h / 2 + h * 0.2f;
        tmp.set(x - w * 0.3f, wy, x + w * 0.3f, wy + h * 0.15f);
        busFill.setColor(Ui.blend(color, Color.WHITE, 0.65f));
        canvas.drawRoundRect(tmp, 2, 2, busFill);
        busFill.setColor(0xFFFFE9A8);
        canvas.drawCircle(x - w * 0.27f, y - h / 2 + h * 0.08f, w * 0.07f, busFill);
        canvas.drawCircle(x + w * 0.27f, y - h / 2 + h * 0.08f, w * 0.07f, busFill);
        busRing.setStrokeWidth(Ui.dp(0.8f));
        canvas.drawLine(x, y - h * 0.02f, x, y + h * 0.38f, busRing);
        canvas.restore();
    }

    /** Draws a cached ancestor tile in place of a missing one so zooming never shows blank squares. */
    private void drawParent(Canvas canvas, int z, int tx, int ty, float left, float top, double ts) {
        for (int pz = z - 1; pz >= 0 && z - pz <= 4; pz--) {
            int shift = z - pz, px = tx >> shift, py = ty >> shift;
            Bitmap b = cache.get(pz, px, py);
            if (b == null) continue;
            int sub = 1 << shift, fx = tx & (sub - 1), fy = ty & (sub - 1);
            int q = 256 / sub;
            src.set(fx * q, fy * q, (fx + 1) * q, (fy + 1) * q);
            tmp.set(left, top, left + (float) ts, top + (float) ts);
            canvas.drawBitmap(b, src, tmp, parentPaint);
            return;
        }
    }

    private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
}
