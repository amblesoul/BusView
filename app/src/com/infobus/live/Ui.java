package com.infobus.live;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers for building the BusView UI in code (no support library needed). */
public final class Ui {
    /** Bundled fonts: DM Serif Display (display) + Poppins (UI). Falls back to system fonts if missing. */
    public static final Typeface SERIF, REGULAR, MEDIUM, BOLD;
    static {
        // BUSVIEW_HEADLESS is set only by the shell self-test, whose runtime cannot create any Typeface
        if (System.getenv("BUSVIEW_HEADLESS") == null) {
            SERIF = asset("fonts/DMSerifDisplay-Regular.ttf", system("serif", Typeface.NORMAL));
            REGULAR = asset("fonts/Poppins-Regular.ttf", system("sans-serif", Typeface.NORMAL));
            MEDIUM = asset("fonts/Poppins-Medium.ttf", system("sans-serif-medium", Typeface.NORMAL));
            BOLD = asset("fonts/Poppins-SemiBold.ttf", system("sans-serif", Typeface.BOLD));
        } else { SERIF = REGULAR = MEDIUM = BOLD = null; }
    }

    private static Typeface asset(String path, Typeface fallback) {
        try { return Typeface.createFromAsset(App.ctx.getAssets(), path); } catch (Throwable e) { return fallback; }
    }
    private static Typeface system(String family, int style) {
        try { return Typeface.create(family, style); } catch (Throwable e) { return null; }   // headless runtimes have no fonts
    }

    private Ui() {}

    /** Forces light/dark resources for an Activity regardless of the system setting (call from attachBaseContext). */
    public static void applyThemeOverride(android.app.Activity a, android.content.Context base) {
        int mode = App.store == null ? 0 : App.store.themeMode();
        if (mode == 0) return;
        android.content.res.Configuration c = new android.content.res.Configuration();
        c.uiMode = (mode == 2 ? android.content.res.Configuration.UI_MODE_NIGHT_YES : android.content.res.Configuration.UI_MODE_NIGHT_NO)
                | (base.getResources().getConfiguration().uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK);
        c.fontScale = base.getResources().getConfiguration().fontScale;
        a.applyOverrideConfiguration(c);
    }

    private static android.widget.TextView toastView;
    private static final android.os.Handler TOAST_HANDLER = new android.os.Handler(android.os.Looper.getMainLooper());

    /** In-app toast in the app's own typography (the system toast can't be styled). */
    public static void toast(final android.app.Activity a, String text) {
        if (a == null || a.isFinishing()) return;
        final ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null) return;
        if (toastView != null && toastView.getParent() == content) content.removeView(toastView);
        final TextView tv = text(a, text, 12.5f, MEDIUM, Theme.get().onPrimary);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(rounded(withAlpha(Theme.get().primary, 0.95f), 12));
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setElevation(dp(4));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(96); lp.leftMargin = dp(24); lp.rightMargin = dp(24);
        content.addView(tv, lp);
        tv.setAlpha(0f);
        tv.animate().alpha(1f).setDuration(150).start();
        toastView = tv;
        TOAST_HANDLER.removeCallbacksAndMessages(null);
        TOAST_HANDLER.postDelayed(new Runnable() {
            @Override public void run() {
                if (toastView == tv) tv.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() { @Override public void run() { if (tv.getParent() instanceof ViewGroup) ((ViewGroup) tv.getParent()).removeView(tv); } }).start();
            }
        }, 2200);
    }

    public static int dp(float v) { return Math.round(v * App.ctx.getResources().getDisplayMetrics().density); }

    /** Linear blend between two colors; t = 0 gives a, t = 1 gives b. */
    public static int blend(int a, int b, float t) {
        int aa = (a >>> 24), ba = (b >>> 24);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    public static int withAlpha(int c, float a) { return (c & 0x00FFFFFF) | (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24); }

    public static GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    public static GradientDrawable outlined(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = rounded(color, radiusDp);
        d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    public static Drawable ripple(int bgColor, float radiusDp) {
        Theme t = Theme.get();
        GradientDrawable mask = rounded(Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(t == null ? Color.BLACK : t.onSurface, 0.14f)),
                rounded(bgColor, radiusDp), mask);
    }

    /** Ripple over an outlined (hairline border) rounded background. */
    public static Drawable ripple(int bgColor, float radiusDp, int strokeColor, float strokeDp) {
        Theme t = Theme.get();
        GradientDrawable mask = rounded(Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(t == null ? Color.BLACK : t.onSurface, 0.14f)),
                outlined(bgColor, radiusDp, strokeColor, strokeDp), mask);
    }

    public static TextView text(Context c, CharSequence s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0f, 1.12f);
        return t;
    }

    public static ImageView icon(Context c, int res, int tint, float sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        if (tint != 0) iv.setImageTintList(ColorStateList.valueOf(tint));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    /** A drawable sized for use as a TextView compound drawable. */
    public static Drawable scaledIcon(int res, int tint, float sizeDp) {
        Drawable d = App.ctx.getResources().getDrawable(res).mutate();
        d.setTint(tint);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    public static LinearLayout col(Context c) { return linear(c, LinearLayout.VERTICAL); }
    public static LinearLayout row(Context c) { return linear(c, LinearLayout.HORIZONTAL); }

    private static LinearLayout linear(Context c, int orientation) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(orientation);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams lpm(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    public static FrameLayout.LayoutParams fpm(int w, int h, int l, int t, int r, int b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
            v.setLayoutParams(p);
        }
    }

    /** Rounded background with an elevation shadow; children are clipped to the rounded shape. */
    public static void card(View v, int color, float radiusDp, float elevationDp) {
        v.setBackground(rounded(color, radiusDp));
        v.setElevation(dp(elevationDp));
        v.setClipToOutline(true);
    }

    /** Ripple layered over any content drawable (rounded mask of the same radius). */
    public static Drawable rippleOver(Drawable content, float radiusDp) {
        Theme t = Theme.get();
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(t == null ? Color.BLACK : t.onSurface, 0.16f)), content, rounded(Color.WHITE, radiusDp));
    }

    /** Ripple-only background: invisible at rest, shows a tinted circle while pressed. */
    public static Drawable rippleOnly(float radiusDp) {
        Theme t = Theme.get();
        GradientDrawable mask = rounded(Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(t == null ? Color.BLACK : t.onSurface, 0.22f)), rounded(Color.TRANSPARENT, radiusDp), mask);
    }

    /** Circular ripple button (36dp touch target, 28dp visible, 18dp glyph). The whole button handles clicks. */
    public static FrameLayout iconButton(Context c, int iconRes, int tint, int bgColor, float radiusDp) {
        return iconButton(c, iconRes, tint, bgColor, radiusDp, 14);
    }

    public static FrameLayout iconButton(Context c, int iconRes, int tint, int bgColor, float radiusDp, float glyphDp) {
        FrameLayout fl = new FrameLayout(c);
        int pad = dp(4);
        fl.setPadding(pad, pad, pad, pad);            // 34dp touch target around a 26dp circle
        ImageView iv = icon(c, iconRes, tint, glyphDp);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER);
        iv.setLayoutParams(ip);
        fl.addView(iv);
        fl.setBackground(ripple(bgColor, radiusDp));
        fl.setClickable(true);
        fl.setFocusable(true);
        fl.setTag(iv);
        return fl;
    }

    public static void setIconTint(FrameLayout button, int tint) {
        View v = (View) button.getTag();
        if (v instanceof ImageView) ((ImageView) v).setImageTintList(ColorStateList.valueOf(tint));
    }

    /** Filter chip with an optional leading icon; call select() to switch styling. */
    public static TextView chip(Context c, String text, int iconRes) {
        TextView t = text(c, text, 11, MEDIUM, Theme.get().onSurface);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(30));
        t.setPadding(dp(iconRes != 0 ? 10 : 12), dp(6), dp(12), dp(6));
        t.setCompoundDrawablePadding(dp(5));
        if (iconRes != 0) t.setCompoundDrawablesRelative(scaledIcon(iconRes, Theme.get().onSurface, 14), null, null, null);
        t.setBackground(ripple(Theme.get().surface, 15));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static void selectChip(TextView chip, boolean selected) {
        Theme t = Theme.get();
        int fg = selected ? t.onPrimary : t.onSurface;
        chip.setTextColor(fg);
        chip.setBackground(ripple(selected ? t.primary : t.surface, 15));
        Drawable[] d = chip.getCompoundDrawablesRelative();
        if (d[0] != null) d[0].setTint(fg);
        chip.setSelected(selected);
    }

    /** Status pill like "Arriving" / "In 4 min" / "No buses". */
    public static TextView pill(Context c, String text, int color) {
        TextView t = text(c, text, 11, MEDIUM, color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        t.setBackground(rounded(Ui.blend(Theme.get().surface, color, 0.16f), 8));
        t.setMaxLines(1);
        return t;
    }

    public static void setPill(TextView pill, String text, int color) {
        pill.setText(text);
        pill.setTextColor(color);
        pill.setBackground(rounded(Ui.blend(Theme.get().surface, color, 0.16f), 8));
    }
}
