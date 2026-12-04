package com.infobus.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Easter-egg mini game (tap the logo 7 times fast): endless top-down driving. Drag a finger to steer;
 * the road scrolls forever and gets faster; rocks, stones, bricks and trees end the run when hit.
 */
public final class GameActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Theme.get().background);
        final GameView v = new GameView(this);
        v.setFitsSystemWindows(false);
        setContentView(v);
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                view.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
    }

    static void vibrate(Context c, long ms) {
        try {
            Vibrator v = Build.VERSION.SDK_INT >= 31 ? ((VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator() : (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(ms);
        } catch (Exception ignore) {}
    }

    /** One obstacle on the road. */
    static final class Ob {
        float x, y, r;
        int kind;   // 0 rock, 1 stone, 2 brick, 3 tree
    }

    static final class GameView extends View {
        private final Random rnd = new Random();
        private final List<Ob> obs = new ArrayList<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();
        private float carX, targetX, roadW, roadCenter;
        private float speed = 5f, dist;
        private boolean crashed, started;
        private long lastSpawn, crashAt;
        private String hint = "Drag to steer — avoid rocks, bricks and trees";
        private int ticks;

        GameView(Context c) { super(c); setWillNotDraw(false); }

        private float carY() { return getHeight() - Ui.dp(120); }

        void reset() {
            obs.clear(); dist = 0; speed = 5f; crashed = false; started = false; hint = "Drag to steer — avoid rocks, bricks and trees";
            carX = targetX = getWidth() / 2f;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (crashed) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN && System.currentTimeMillis() - crashAt > 600) reset();
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN || e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                targetX = e.getX();
                if (!started) { started = true; hint = ""; }
            }
            return true;
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { carX = targetX = w / 2f; }

        private void step() {
            if (!started || crashed) return;
            ticks++;
            if (ticks % 600 == 0) speed += 0.8f;
            dist += speed * 0.6f;
            // steer towards the finger
            carX += (targetX - carX) * 0.18f;
            float half = Ui.dp(16);
            if (carX < roadCenter - roadW / 2 + half) carX = roadCenter - roadW / 2 + half;
            if (carX > roadCenter + roadW / 2 - half) carX = roadCenter + roadW / 2 - half;
            // scroll + spawn
            long now = System.currentTimeMillis();
            for (int i = obs.size() - 1; i >= 0; i--) { obs.get(i).y += speed * 2.2f; if (obs.get(i).y > getHeight() + 80) obs.remove(i); }
            if (now - lastSpawn > Math.max(260, 760 - speed * 40)) {
                lastSpawn = now;
                Ob o = new Ob();
                o.kind = rnd.nextInt(4);
                o.r = Ui.dp(o.kind == 3 ? 22 : o.kind == 2 ? 16 : o.kind == 1 ? 11 : 18);
                o.x = roadCenter + (rnd.nextFloat() - 0.5f) * (roadW - o.r * 2);
                o.y = -o.r * 2;
                obs.add(o);
            }
            // collision (car = 16dp half-width circle, a bit forgiving)
            float cx = carX, cy = carY();
            for (Ob o : obs) {
                float d = (float) Math.hypot(o.x - cx, o.y - cy);
                if (d < o.r + Ui.dp(11)) {
                    crashed = true; crashAt = now;
                    vibrate(getContext(), 380);
                    break;
                }
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            step();
            Theme t = Theme.get();
            int w = getWidth(), h = getHeight();
            // grass
            p.setColor(t.dark ? 0xFF1E2A22 : 0xFF9FB39F);
            canvas.drawRect(0, 0, w, h, p);
            roadW = Math.min(w * 0.78f, Ui.dp(330));
            roadCenter = w / 2f;
            // road
            p.setColor(t.dark ? 0xFF2B2F36 : 0xFF5C6066);
            canvas.drawRect(roadCenter - roadW / 2, 0, roadCenter + roadW / 2, h, p);
            // edge lines + dashes
            p.setColor(0xFFF4F1DE);
            canvas.drawRect(roadCenter - roadW / 2, 0, roadCenter - roadW / 2 + Ui.dp(4), h, p);
            canvas.drawRect(roadCenter + roadW / 2 - Ui.dp(4), 0, roadCenter + roadW / 2, h, p);
            p.setColor(0xFFE8E2C8);
            float dashH = Ui.dp(34), gap = Ui.dp(26), off = (ticks * speed * 2.2f) % (dashH + gap);
            for (float y = -dashH + off; y < h; y += dashH + gap) canvas.drawRect(roadCenter - Ui.dp(2), y, roadCenter + Ui.dp(2), y + dashH, p);
            // obstacles
            for (Ob o : obs) drawOb(canvas, o);
            // car
            drawCar(canvas, carX, carY());
            // HUD
            p.setColor(t.dark ? 0xFFF4F1DE : 0xFF0D1B2A);
            p.setTextSize(sp(16));
            p.setTypeface(Ui.MEDIUM);
            p.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(Math.round(dist) + " m", Ui.dp(20), Ui.dp(40), p);
            p.setTextSize(sp(12));
            p.setTypeface(Ui.REGULAR);
            p.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText("back to exit", w - Ui.dp(20), Ui.dp(40), p);
            if (!hint.isEmpty()) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(sp(14));
                canvas.drawText(hint, w / 2f, h / 2f, p);
            }
            if (crashed) {
                p.setColor(0x99000000);
                canvas.drawRect(0, 0, w, h, p);
                p.setColor(0xFFF4F1DE);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Ui.SERIF);
                p.setTextSize(sp(34));
                canvas.drawText("Crashed!", w / 2f, h / 2f - Ui.dp(30), p);
                p.setTypeface(Ui.REGULAR);
                p.setTextSize(sp(16));
                canvas.drawText("You drove " + Math.round(dist) + " m", w / 2f, h / 2f + Ui.dp(10), p);
                p.setTextSize(sp(14));
                canvas.drawText("tap to drive again", w / 2f, h / 2f + Ui.dp(44), p);
            }
            postInvalidateOnAnimation();
        }

        private void drawOb(Canvas c, Ob o) {
            float x = o.x, y = o.y, r = o.r;
            switch (o.kind) {
                case 0: // rock — faceted gray
                    p.setColor(0xFF8A8F98); c.drawCircle(x, y, r, p);
                    p.setColor(0xFF6B7078); tmp.set(x - r * 0.6f, y - r * 0.2f, x + r * 0.2f, y + r * 0.7f); c.drawOval(tmp, p);
                    p.setColor(0xFFB9BDC4); c.drawCircle(x - r * 0.3f, y - r * 0.4f, r * 0.28f, p);
                    break;
                case 1: // stone — small dark
                    p.setColor(0xFF5F6368); tmp.set(x - r, y - r * 0.7f, x + r, y + r * 0.7f); c.drawOval(tmp, p);
                    p.setColor(0xFF8A8F98); c.drawCircle(x - r * 0.3f, y - r * 0.2f, r * 0.3f, p);
                    break;
                case 2: // brick — orange with mortar lines
                    p.setColor(0xFFB5651D); c.drawRoundRect(x - r, y - r * 0.75f, x + r, y + r * 0.75f, Ui.dp(3), Ui.dp(3), p);
                    p.setColor(0xFFE8D2B8); p.setStrokeWidth(Ui.dp(1.5f)); c.drawLine(x - r, y, x + r, y, p); c.drawLine(x, y - r * 0.75f, x, y + r * 0.75f, p);
                    break;
                default: // tree — trunk + canopy
                    p.setColor(0xFF6B4A2B); c.drawRect(x - Ui.dp(4), y - Ui.dp(6), x + Ui.dp(4), y + Ui.dp(12), p);
                    p.setColor(0xFF2F6B3A); c.drawCircle(x, y - r * 0.5f, r, p);
                    p.setColor(0xFF3F8A4C); c.drawCircle(x - r * 0.3f, y - r * 0.8f, r * 0.55f, p);
                    break;
            }
        }

        private void drawCar(Canvas c, float x, float y) {
            float w = Ui.dp(30), h = Ui.dp(52);
            c.save();
            c.rotate((targetX - x) * 0.08f, x, y);
            p.setColor(0x66000000); c.drawRoundRect(x - w / 2 + Ui.dp(2), y - h / 2 + Ui.dp(3), x + w / 2 + Ui.dp(2), y + h / 2 + Ui.dp(3), Ui.dp(8), Ui.dp(8), p);
            p.setColor(0xFF0D1B2A); c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, Ui.dp(8), Ui.dp(8), p);
            p.setColor(0xFFF4F1DE); c.drawRoundRect(x - w / 2 + Ui.dp(3), y - h / 2 + Ui.dp(5), x + w / 2 - Ui.dp(3), y + h / 2 - Ui.dp(5), Ui.dp(6), Ui.dp(6), p);
            p.setColor(0xFF0D1B2A); tmp.set(x - w / 2 + Ui.dp(5), y - h / 2 + Ui.dp(14), x + w / 2 - Ui.dp(5), y - h / 2 + Ui.dp(24)); c.drawRoundRect(tmp, Ui.dp(3), Ui.dp(3), p);
            p.setColor(0xFFB07D4B); tmp.set(x - w / 2 + Ui.dp(5), y + h / 2 - Ui.dp(22), x + w / 2 - Ui.dp(5), y + h / 2 - Ui.dp(10)); c.drawRoundRect(tmp, Ui.dp(3), Ui.dp(3), p);
            c.restore();
        }

        private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
    }
}
