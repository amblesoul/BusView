package com.infobus.live;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.OverScroller;

/** Horizontal pager with swipe + fling snapping. Vertical scrolls inside pages keep working. */
public final class SwipePager extends ViewGroup {
    public interface OnPage { void onPage(int index); }

    private int cur = 0, offset = 0, lastX;
    private float downX, downY;
    private boolean dragging, locked;
    private final int slop;
    private VelocityTracker vt;
    private final OverScroller sc = new OverScroller(getContext());
    private OnPage listener;

    public SwipePager(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void setOnPage(OnPage l) { listener = l; }
    public void setLocked(boolean b) { locked = b; }
    public int getPage() { return cur; }

    public void setPage(int i, boolean anim) {
        int n = getChildCount();
        if (n == 0) return;
        if (i < 0) i = 0; if (i >= n) i = n - 1;
        cur = i;
        if (listener != null) listener.onPage(i);
        if (getWidth() == 0) { requestLayout(); return; }
        int target = -i * getWidth();
        if (anim && offset != target) {
            sc.startScroll(offset, 0, target - offset, 0, 320);
            postInvalidateOnAnimation();
        } else { offset = target; apply(); }
    }

    private void apply() {
        // children are laid out at index * width already; only the scroll offset is translated
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setTranslationX(offset);
    }

    @Override protected void onMeasure(int wms, int hms) {
        int w = MeasureSpec.getSize(wms), h = MeasureSpec.getSize(hms);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = getWidth(), h = getHeight();
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).layout(i * w, 0, (i + 1) * w, h);
        offset = -cur * w;
        apply();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (locked) return false;
        int a = e.getActionMasked();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); lastX = (int) e.getX();
                dragging = false;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (vt != null) vt.addMovement(e);
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) { dragging = true; lastX = (int) e.getX(); }
                return dragging;
            }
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
                lastX = (int) e.getX();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                offset += (int) e.getX() - lastX;
                lastX = (int) e.getX();
                apply();
                return true;
            case MotionEvent.ACTION_UP: {
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getXVelocity();
                    vt.recycle();
                    vt = null;
                    int w = getWidth(), base = -cur * w;
                    boolean next = v < -600 || offset < base - w / 3;
                    boolean prev = v > 600 || offset > base + w / 3;
                    int target = cur + (next ? 1 : 0) - (prev ? 1 : 0);
                    snapTo(target);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                snapTo(cur);
                return true;
            default:
                return true;
        }
    }

    private void snapTo(int i) {
        int n = getChildCount();
        if (i < 0) i = 0; if (i >= n) i = n - 1;
        int target = -i * getWidth();
        cur = i;
        if (listener != null) listener.onPage(i);
        sc.startScroll(offset, 0, target - offset, 0, 300);
        postInvalidateOnAnimation();
    }

    @Override public void computeScroll() {
        if (sc.computeScrollOffset()) { offset = sc.getCurrX(); apply(); postInvalidateOnAnimation(); }
    }
}
