package com.infobus.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import java.util.Random;

/** A mini game rendered in a rectangular area below the arcade HUD. Coordinates passed to the game are area-local. */
interface MiniGame {
    String title();
    String hint();
    /** difficulty 0 = easy, 1 = medium, 2 = hard */
    void start(int w, int h, int difficulty);
    void step(long now);
    void draw(Canvas c, Theme t);
    boolean touch(MotionEvent e);
    boolean over();
    String result();

    /** Shared drawing helpers. */
    class G {
        static final Random rnd = new Random();
        static final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final RectF r = new RectF();

        static int dp(float v) { return Ui.dp(v); }
        /** Reserved band at the top of the game area (the live map sits there); games place their top content below it. */
        static int topInsetDp = 0;
        static int top() { return Ui.dp(topInsetDp); }

        static void box(Canvas c, float l, float t, float rr, float b, int color, float radiusDp) {
            p.setStyle(Paint.Style.FILL); p.setColor(color);
            c.drawRoundRect(l, t, rr, b, dp(radiusDp), dp(radiusDp), p);
        }

        static void text(Canvas c, String s, float x, float y, float sp, int color, boolean serif, Paint.Align align) {
            p.setColor(color); p.setTextAlign(align);
            p.setTypeface(serif ? Ui.SERIF : Ui.REGULAR);
            p.setTextSize(sp * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
            c.drawText(s, x, y, p);
        }

        static void bigText(Canvas c, String s, float cx, float y, float sp, int color) {
            p.setColor(color); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.SERIF);
            p.setTextSize(sp * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
            c.drawText(s, cx, y, p);
        }

        static void button(Canvas c, RectF b, String label, int bg, int fg, float sp) {
            box(c, b.left, b.top, b.right, b.bottom, bg, 12);
            p.setColor(fg); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.MEDIUM);
            p.setTextSize(sp * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(label, b.centerX(), b.centerY() - (fm.ascent + fm.descent) / 2, p);
        }

        static boolean inside(RectF b, float x, float y) { return b.contains(x, y); }

        static final RectF again = new RectF();

        /** Trims a line to a pixel width with an ellipsis. */
        static String fit(String s, float maxWidth, float sp) {
            p.setTextSize(sp * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
            if (p.measureText(s) <= maxWidth) return s;
            String ell = "…";
            int n = s.length();
            while (n > 0 && p.measureText(s.substring(0, n) + ell) > maxWidth) n--;
            return s.substring(0, n) + ell;
        }

        static boolean hitAgain(float x, float y) { return again.contains(x, y); }

        /** Shared game-over panel: dark band, heading, result line and a real "Play again" button under the heading. */
        static void gameOver(Canvas c, float w, float h, Theme t, String heading, String result, String label) {
            box(c, 0, h / 2f - dp(86), w, h / 2f + dp(86), alpha(0xFF0D1B2A, 0.9f), 0);
            bigText(c, heading, w / 2f, h / 2f - dp(40), 30, 0xFFF4F1DE);
            if (result != null) text(c, result, w / 2f, h / 2f - dp(8), 15, 0xFFD4C4A8, false, Paint.Align.CENTER);
            float bw = dp(200), bh = dp(50);
            again.set(w / 2f - bw / 2f, h / 2f + dp(14), w / 2f + bw / 2f, h / 2f + dp(14) + bh);
            button(c, again, label, 0xFFF4F1DE, 0xFF0D1B2A, 15);
        }

        static int alpha(int color, float a) { return Ui.withAlpha(color, a); }
    }
}
