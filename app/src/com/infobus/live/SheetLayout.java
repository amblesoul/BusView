package com.infobus.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Full-screen background (the map) + compact pinned top bar + draggable bottom sheet that snaps between a
 * peek state (map prominent) and an expanded state. Reports its position so the map can centre on the visible area.
 */
public final class SheetLayout extends FrameLayout {
    public interface SheetListener { void onSheet(int topPx, int heightPx); }

    private View background, pinned, sheet, handle;
    private FrameLayout overlay;
    private int sheetTop, minTop, peekTop, miniTop, handleZone = Ui.dp(44);
    private final int gap = Ui.dp(8);   // floating card: gap to the screen edges like the top card
    private boolean candidate, dragging;
    private float downY;
    private int downTop, slop;
    private VelocityTracker vt;
    private ValueAnimator anim;
    private SheetListener listener;

    public SheetLayout(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void setSheetListener(SheetListener l) { listener = l; }

    /** Container above everything (map buttons, cards). Fill-screen, passes touches through to the map. */
    public FrameLayout overlay() { return overlay; }

    public void setParts(View background, View pinned, View sheet, View handle) {
        this.background = background; this.pinned = pinned; this.sheet = sheet; this.handle = handle;
        addView(background, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(pinned, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        overlay = new FrameLayout(getContext());
        addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        handle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggle(); }
        });
    }

    public boolean isExpanded() { return sheetTop <= minTop + Ui.dp(2); }
    public boolean isMinimized() { return sheetTop >= miniTop - Ui.dp(2); }

    /** Handle tap cycles: minimized (map only) → peek → expanded → minimized. */
    public void toggle() {
        if (isMinimized()) animateTo(peekTop, true);
        else if (sheetTop >= peekTop - Ui.dp(2)) animateTo(minTop, true);
        else animateTo(miniTop, true);
    }
    public void setExpanded(boolean expanded, boolean animate) { animateTo(expanded ? minTop : peekTop, animate); }

    private int levelAbove(int top) { return top > peekTop + Ui.dp(8) ? peekTop : minTop; }
    private int levelBelow(int top) { return top < peekTop - Ui.dp(8) ? peekTop : miniTop; }
    private int nearest(int top) {
        int best = minTop, bd = Integer.MAX_VALUE;
        int[] levels = {minTop, peekTop, miniTop};
        for (int l : levels) { int d = Math.abs(l - top); if (d < bd) { bd = d; best = l; } }
        return best;
    }
    public int getSheetHeight() { return getHeight() - getPaddingBottom() - (getPaddingTop() + sheetTop); }

    private void animateTo(int target, boolean animate) {
        if (anim != null) anim.cancel();
        if (animate) {
            ValueAnimator a = ValueAnimator.ofInt(sheetTop, target);
            a.setDuration(300);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) { sheetTop = (Integer) v.getAnimatedValue(); placeSheet(); }
            });
            a.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator x) { anim = null; } });
            anim = a;
            a.start();
        } else {
            sheetTop = target;
            placeSheet();
        }
    }

    private void placeSheet() {
        if (sheet == null || getWidth() == 0) return;
        int top = getPaddingTop() + sheetTop;
        int h = getHeight() - getPaddingBottom() - top - gap;
        sheet.measure(MeasureSpec.makeMeasureSpec(getWidth() - 2 * gap, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        sheet.layout(gap, top, getWidth() - gap, getHeight() - getPaddingBottom() - gap);
        if (listener != null) listener.onSheet(top, h);
    }

    @Override protected void onMeasure(int wms, int hms) {
        int w = MeasureSpec.getSize(wms), h = MeasureSpec.getSize(hms);
        setMeasuredDimension(w, h);
        if (background == null) return;
        int innerH = h - getPaddingTop() - getPaddingBottom();
        background.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(innerH, MeasureSpec.EXACTLY));
        pinned.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        minTop = pinned.getMeasuredHeight() + Ui.dp(6);
        peekTop = Math.max(minTop, innerH - Math.max(Ui.dp(120), innerH * 30 / 100));
        miniTop = Math.max(peekTop, innerH - Ui.dp(32) - gap);
        if (sheetTop == 0) sheetTop = peekTop;
        sheetTop = Math.max(minTop, Math.min(miniTop, sheetTop));
        sheet.measure(MeasureSpec.makeMeasureSpec(w - 2 * gap, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(innerH - sheetTop - gap, MeasureSpec.EXACTLY));
        overlay.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(innerH, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (background == null) return;
        background.layout(0, getPaddingTop(), getWidth(), getHeight() - getPaddingBottom());
        pinned.layout(0, getPaddingTop(), getWidth(), getPaddingTop() + pinned.getMeasuredHeight());
        sheet.layout(gap, getPaddingTop() + sheetTop, getWidth() - gap, getHeight() - getPaddingBottom() - gap);
        overlay.layout(0, getPaddingTop(), getWidth(), getHeight() - getPaddingBottom());
        if (listener != null) listener.onSheet(getPaddingTop() + sheetTop, getHeight() - getPaddingBottom() - (getPaddingTop() + sheetTop));
    }

    private float sheetScreenTop() { return getPaddingTop() + sheetTop; }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                candidate = e.getY() >= sheetScreenTop() - Ui.dp(4) && e.getY() <= sheetScreenTop() + handleZone;
                downY = e.getY(); downTop = sheetTop; dragging = false;
                if (anim != null) { anim.cancel(); anim = null; }
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain(); vt.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                if (candidate && !dragging && Math.abs(e.getY() - downY) > slop) { dragging = true; return true; }
                return dragging;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (vt != null) { vt.recycle(); vt = null; }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                sheetTop = Math.max(minTop, Math.min(miniTop, downTop + (int) (e.getY() - downY)));
                placeSheet();
                return true;
            case MotionEvent.ACTION_UP: {
                float vy = 0;
                if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vy = vt.getYVelocity(); vt.recycle(); vt = null; }
                int target = vy < -500 ? levelAbove(sheetTop) : vy > 500 ? levelBelow(sheetTop) : nearest(sheetTop);
                dragging = false;
                animateTo(target, true);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                animateTo(isExpanded() ? minTop : peekTop, true);
                return true;
            default:
                return true;
        }
    }

    /** Small round "handle" bar view used by callers. */
    public static LinearLayout handleZone(Context c) {
        LinearLayout zone = Ui.col(c);
        zone.setGravity(Gravity.CENTER);
        zone.setPadding(0, Ui.dp(8), 0, Ui.dp(4));
        zone.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(28)));
        View bar = new View(c);
        bar.setBackground(Ui.rounded(Ui.withAlpha(Theme.get().onSurfaceVariant, 0.65f), 3));
        zone.addView(bar, new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(5)));
        return zone;
    }
}
