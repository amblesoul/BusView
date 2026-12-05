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
import android.view.WindowInsets;
import android.view.Gravity;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static com.infobus.live.MiniGame.G.*;

/**
 * Easter-egg mini game (7 quick taps on the logo): endless top-down driving in the BusView palette.
 * Three lanes of traffic that never overlap (per-lane speeds, clear-lane spawning), collectible stars,
 * rocks, bikes, cars and buses; trees and bushes line the roadside; speed rises gently with distance.
 */
public final class GameActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Theme.get().background);
        final GameView v = new GameView(this);
        v.diff = Math.max(0, Math.min(2, getIntent().getIntExtra("diff", 1)));
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                view.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                placeMini(insets.getSystemWindowInsetTop());
                return insets;
            }
        });
        // small translucent live map (top-right): the routes you follow keep moving while you drive
        mini = new LiveMap(this);
        root.addView(mini, LiveMap.params(Ui.dp(62)));
    }

    private LiveMap mini;

    void placeMini(int insetTop) {
        if (mini == null) return;
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) mini.getLayoutParams();
        lp.topMargin = insetTop + Ui.dp(62);
        mini.setLayoutParams(lp);
    }

    static void vibrate(Context c, long ms) {
        try {
            Vibrator v = Build.VERSION.SDK_INT >= 31 ? ((VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator() : (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(ms);
        } catch (Exception ignore) {}
    }

    /** The three rides: bus (long, steady), coupe (short, nimble), hatch (balanced). */
    static final class Car {
        final String name;
        final int body, roof, accent;
        final float grip, width, length, boost;
        final int shape;   // 0 bus, 1 coupe, 2 hatch
        Car(String n, int body, int roof, int accent, float grip, float width, float length, float boost, int shape) {
            this.name = n; this.body = body; this.roof = roof; this.accent = accent; this.grip = grip; this.width = width; this.length = length; this.boost = boost; this.shape = shape;
        }
    }
    static final Car[] CARS = {
            new Car("BusView Bus", 0xFFF4F1DE, 0xFF0D1B2A, 0xFFD4C4A8, 0.11f, 32, 62, -0.3f, 0),
            new Car("Cream Coupe", 0xFFD4C4A8, 0xFF0D1B2A, 0xFFF4F1DE, 0.22f, 26, 46, 0.5f, 1),
            new Car("Slate Hatch", 0xFF415A77, 0xFFB8C0CC, 0xFFF4F1DE, 0.16f, 28, 52, 0.1f, 2),
    };

    static final int ROCK = 0, BIKE = 1, CAR_OB = 2, BUS = 3, TREE = 4, BUSH = 5, STAR = 6;
    /** Relative speed of traffic per lane (fraction of the player's speed) — same within a lane, so vehicles never collide. */
    static final float[] LANE_SPEED = {0.74f, 0.68f, 0.82f};

    static final class Ob {
        float x, y, w, h, speed;
        int kind, variant, lane = -1;
    }

    static final class Spark { float x, y, vx, vy; int life; Spark(float x, float y, float vx, float vy, int life) { this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.life = life; } }

    static final class GameView extends View {
        private final Random rnd = new Random();
        private final List<Ob> obs = new ArrayList<>();
        private final List<Spark> sparks = new ArrayList<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();
        private final Path star = new Path();
        private final RectF back = new RectF(), restart = new RectF();
        private float carX, targetX, roadW, roadCenter, dist;
        private int stars, ticks, padTop, padBottom, diff = 1;
        private boolean picked, crashed, held;
        private long crashAt, lastFrame;
        private float ps;              // player speed, px/s — hold to accelerate, release to stop
        private float travel;          // px travelled: drives the dashes and distance-based spawning
        private float nextTraffic, nextStar, nextTree;
        private final RectF again = new RectF();
        private Car car = CARS[0];

        private float maxSpeed() { return Ui.dp(diff == 0 ? 740 : diff == 1 ? 840 : 940) + Ui.dp(car.boost * 50); }
        private float cruise() { return Ui.dp(diff == 0 ? 360 : diff == 1 ? 390 : 420); }

        GameView(Context c) {
            super(c);
            setWillNotDraw(false);
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
        }

        private float laneX(int lane) { return roadCenter + (lane - 1) * roadW / 3f; }
        private float laneW() { return roadW / 3f; }
        private float carY() { return getHeight() - padBottom - Ui.dp(130); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            float x = e.getX(), y = e.getY();
            float bs = Ui.dp(36), top = padTop + Ui.dp(16);
            back.set(getWidth() - Ui.dp(14) - bs, top, getWidth() - Ui.dp(14), top + bs);
            restart.set(back.left - Ui.dp(8) - bs, top, back.left - Ui.dp(8), top + bs);
            float pad = Ui.dp(6);   // 36dp visual, 48dp touch target
            if (a == MotionEvent.ACTION_DOWN && x >= back.left - pad && x <= back.right + pad && y >= back.top - pad && y <= back.bottom + pad) { if (getContext() instanceof Activity) ((Activity) getContext()).finish(); return true; }
            if (a == MotionEvent.ACTION_DOWN && x >= restart.left - pad && x <= restart.right + pad && y >= restart.top - pad && y <= restart.bottom + pad) { picked = false; obs.clear(); sparks.clear(); return true; }
            if (!picked) {
                if (a == MotionEvent.ACTION_DOWN) {
                    int i = pickAt(x, y);
                    if (i >= 0) { car = CARS[i]; picked = true; resetRun(); }
                }
                return true;
            }
            if (crashed) {
                if (a == MotionEvent.ACTION_DOWN && System.currentTimeMillis() - crashAt > 500 && again.contains(x, y)) { picked = false; obs.clear(); sparks.clear(); }
                return true;
            }
            if (a == MotionEvent.ACTION_DOWN) { held = true; targetX = x; }
            else if (a == MotionEvent.ACTION_MOVE) targetX = x;
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) held = false;
            return true;
        }

        private int pickAt(float x, float y) {
            float cy = getHeight() * 0.52f;
            if (Math.abs(y - cy) > Ui.dp(70)) return -1;
            float w = getWidth() / (CARS.length + 1f);
            for (int i = 0; i < CARS.length; i++) if (Math.abs(x - w * (i + 1)) < w / 2) return i;
            return -1;
        }

        private void resetRun() {
            obs.clear(); sparks.clear(); dist = 0; stars = 0; crashed = false; held = false; ps = 0; travel = 0; lastFrame = 0;
            carX = targetX = getWidth() / 2f;
            nextTraffic = Ui.dp(750); nextStar = Ui.dp(1300); nextTree = 0;
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { carX = targetX = w / 2f; }

        @Override protected void onDraw(Canvas canvas) {
            padTop = getPaddingTop(); padBottom = getPaddingBottom();
            Theme t = Theme.get();
            int w = getWidth(), h = getHeight();
            roadW = Math.min(w * 0.78f, Ui.dp(330));
            roadCenter = w / 2f;
            if (picked && !crashed) step();
            drawWorld(canvas, w, h, t);
            if (!picked) drawPicker(canvas, w, h, t);
            else {
                drawCar(canvas, carX, carY(), car, (targetX - carX) * 0.08f);
                if (!crashed && !held && ps < dp(20)) {
                    float hintY = carY() - dp(78);
                    box(canvas, w / 2f - dp(150), hintY - dp(16), w / 2f + dp(150), hintY + dp(10), alpha(0xFF0D1B2A, 0.6f), 12);
                    text(canvas, fit("Hold to drive · drag to steer · release to slow", dp(290), 13), w / 2f, hintY, 13, 0xFFF4F1DE, false, Paint.Align.CENTER);
                }
                drawHud(canvas, w, h, t);
                if (crashed) drawCrash(canvas, w, h, t);
            }
            postInvalidateOnAnimation();
        }

        private void step() {
            long now = System.currentTimeMillis();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.04f, (now - lastFrame) / 1000f);
            lastFrame = now;
            stepSparks();
            if (crashed) return;
            ticks++;
            float target = held ? maxSpeed() : 0;
            float accel = Ui.dp(held ? 1600 : 2100);   // full speed in ~0.5 s, stopped in ~0.45 s
            if (ps < target) ps = Math.min(target, ps + accel * dt); else ps = Math.max(target, ps - accel * dt);
            float scrollPx = ps * dt;
            travel += scrollPx;
            dist += scrollPx / Ui.dp(1) * 0.45f;
            float k = 1f - (float) Math.pow(1f - Math.min(0.9f, car.grip * 1.6f), dt * 60f);
            carX += (targetX - carX) * k;
            float half = Ui.dp(car.width / 2 + 2);
            if (carX < roadCenter - roadW / 2 + half) carX = roadCenter - roadW / 2 + half;
            if (carX > roadCenter + roadW / 2 - half) carX = roadCenter + roadW / 2 - half;
            for (int i = obs.size() - 1; i >= 0; i--) {
                Ob o = obs.get(i);
                boolean moving = o.kind == BIKE || o.kind == CAR_OB || o.kind == BUS;   // traffic has its own speed
                o.y += ((moving ? ps - o.speed : ps)) * dt;
                if (o.y > getHeight() + 160 || o.y < -700) { obs.remove(i); continue; }
                if (o.kind == STAR) {
                    if (Math.hypot(o.x - carX, o.y - carY()) < Ui.dp(26)) {
                        stars++; vibrate(getContext(), 15); obs.remove(i);
                        for (int q = 0; q < 10; q++) sparks.add(new Spark(o.x, o.y, (rnd.nextFloat() - 0.5f) * 8, (rnd.nextFloat() - 0.5f) * 8, 14));
                    }
                    continue;
                }
                if (o.kind >= TREE) continue;
                float cw = Ui.dp(car.width) * 0.36f, ch = Ui.dp(car.length) * 0.40f;
                if (Math.abs(o.x - carX) < cw + o.w / 2 && Math.abs(o.y - carY()) < ch + o.h / 2) {
                    crashed = true; crashAt = now; vibrate(getContext(), 380);
                    for (int q = 0; q < 18; q++) sparks.add(new Spark(o.x, o.y, (rnd.nextFloat() - 0.5f) * 14, (rnd.nextFloat() - 0.5f) * 14, 22));
                    break;
                }
            }
            if (travel >= nextTraffic) { nextTraffic = travel + Ui.dp(620 + rnd.nextFloat() * 260); spawnTraffic(); }
            if (travel >= nextStar) { nextStar = travel + Ui.dp(1000 + rnd.nextFloat() * 500); spawnStar(); }
            if (travel >= nextTree) { nextTree = travel + Ui.dp(170 + rnd.nextFloat() * 130); spawnTree(); }
        }

        /** Traffic and rocks spawn only into a clear lane, so nothing ever overlaps; traffic speed is absolute (lane factor × cruise). */
        private void spawnTraffic() {
            int k = rnd.nextInt(10);
            int kind = k < 2 ? ROCK : k < 4 ? BIKE : k < 8 ? CAR_OB : BUS;
            int lane = pickLane(kind == ROCK);
            if (lane < 0) return;
            Ob o = new Ob();
            o.kind = kind; o.lane = lane;
            float laneFactor = LANE_SPEED[lane];
            switch (kind) {
                case ROCK: o.w = Ui.dp(30); o.h = o.w; o.speed = 0; break;
                case BIKE: o.w = Ui.dp(12); o.h = Ui.dp(26); o.speed = cruise() * laneFactor; break;
                case CAR_OB: Car c = CARS[rnd.nextInt(CARS.length)]; o.variant = rnd.nextInt(CARS.length); o.w = Ui.dp(c.width); o.h = Ui.dp(c.length); o.speed = cruise() * laneFactor; break;
                default: o.w = Ui.dp(34); o.h = Ui.dp(78); o.speed = cruise() * laneFactor;
            }
            o.x = laneX(lane);
            o.y = -o.h * 2;
            obs.add(o);
        }

        private void spawnStar() {
            int lane = pickLane(false);
            if (lane < 0) return;
            Ob s = new Ob(); s.kind = STAR; s.lane = lane; s.w = s.h = Ui.dp(24); s.x = laneX(lane); s.y = -40; s.speed = 0;
            obs.add(s);
        }

        private void spawnTree() {
            Ob s = new Ob(); s.kind = rnd.nextBoolean() ? TREE : BUSH; s.variant = rnd.nextInt(3);
            s.w = Ui.dp(s.kind == TREE ? 44 : 34); s.h = s.w; s.speed = 0;
            float side = rnd.nextBoolean() ? -1 : 1;
            s.x = roadCenter + side * (roadW / 2 + Ui.dp(24) + rnd.nextFloat() * (w() / 2 - roadW / 2 - Ui.dp(66)));
            if (Math.abs(s.x - roadCenter) > roadW / 2 + Ui.dp(20)) { s.y = -s.h * 2; obs.add(s); }
        }

        private void stepSparks() {
            for (int i = sparks.size() - 1; i >= 0; i--) { Spark sp = sparks.get(i); sp.x += sp.vx; sp.y += sp.vy; sp.vy += 0.3f; if (--sp.life <= 0) sparks.remove(i); }
        }

        /** True when a lane has no road object in the vertical band [y0, y1]. */
        private boolean laneClear(int lane, float y0, float y1) {
            for (Ob o : obs) {
                if (o.lane != lane || o.kind >= TREE) continue;
                if (o.y + o.h / 2 > y0 && o.y - o.h / 2 < y1) return false;
            }
            return true;
        }

        private int pickLane(boolean anywhere) {
            List<Integer> free = new ArrayList<>();
            for (int l = 0; l < 3; l++) if (laneClear(l, anywhere ? -600 : -200, anywhere ? getHeight() + 200 : Ui.dp(40))) free.add(l);
            if (free.isEmpty()) return -1;
            return free.get(rnd.nextInt(free.size()));
        }

        private float w() { return getWidth(); }

        // ---------------- drawing ----------------
        private void drawWorld(Canvas c, int w, int h, Theme t) {
            p.setShader(new LinearGradient(0, 0, 0, h, t.dark ? 0xFF1B2620 : 0xFFA7BAA7, t.dark ? 0xFF141C18 : 0xFF8FA68F, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            p.setColor(t.dark ? 0xFF3A3F47 : 0xFF6B7078);
            c.drawRect(roadCenter - roadW / 2 - Ui.dp(6), 0, roadCenter + roadW / 2 + Ui.dp(6), h, p);
            p.setShader(new LinearGradient(roadCenter - roadW / 2, 0, roadCenter + roadW / 2, 0, t.dark ? 0xFF262A31 : 0xFF555A61, t.dark ? 0xFF2F343B : 0xFF60656C, Shader.TileMode.CLAMP));
            c.drawRect(roadCenter - roadW / 2, 0, roadCenter + roadW / 2, h, p);
            p.setShader(null);
            p.setColor(0xFFF4F1DE);
            c.drawRect(roadCenter - roadW / 2, 0, roadCenter - roadW / 2 + Ui.dp(4), h, p);
            c.drawRect(roadCenter + roadW / 2 - Ui.dp(4), 0, roadCenter + roadW / 2, h, p);
            p.setColor(0xFFE6DFCC);
            float dashH = Ui.dp(30), gap = Ui.dp(28), off = travel % (dashH + gap);
            for (int lane = 0; lane < 2; lane++) {
                float lx = roadCenter - roadW / 2 + roadW * (lane + 1) / 3f;
                for (float y = -dashH + off; y < h; y += dashH + gap) c.drawRoundRect(lx - Ui.dp(2), y, lx + Ui.dp(2), y + dashH, 2, 2, p);
            }
            for (Ob o : obs) if (o.kind == TREE || o.kind == BUSH) drawTree(c, o, t);
            for (Ob o : obs) if (o.kind == ROCK) drawRock(c, o);
            for (Ob o : obs) if (o.kind == STAR) drawStar(c, o.x, o.y, Ui.dp(12), 0xFFFFD166, 1f);
            for (Ob o : obs) if (o.kind == BIKE) drawBike(c, o);
            for (Ob o : obs) if (o.kind == CAR_OB || o.kind == BUS) drawVehicle(c, o);
            for (Spark sp : sparks) { p.setColor(0xFFFFD166); p.setAlpha(Math.max(0, sp.life * 15)); c.drawCircle(sp.x, sp.y, Ui.dp(2.5f), p); }
            p.setAlpha(255);
        }

        private void drawRock(Canvas c, Ob o) {
            float x = o.x, y = o.y, r = o.w / 2;
            p.setShader(new RadialGradient(x - r * 0.35f, y - r * 0.4f, r * 1.4f, 0xFFB9BDC4, 0xFF5F6368, Shader.TileMode.CLAMP));
            c.drawOval(x - r, y - r * 0.8f, x + r, y + r * 0.8f, p);
            p.setShader(null);
            p.setColor(0x55FFFFFF);
            tmp.set(x - r * 0.5f, y - r * 0.55f, x + r * 0.1f, y - r * 0.1f);
            c.drawOval(tmp, p);
        }

        private void drawTree(Canvas c, Ob o, Theme t) {
            float x = o.x, y = o.y, r = o.w / 2;
            if (o.kind == TREE) {
                p.setColor(0x66000000); c.drawOval(x - r * 0.9f, y + r * 0.5f, x + r * 0.9f, y + r * 0.95f, p);
                p.setColor(0xFF6B4A2B); c.drawRect(x - Ui.dp(3), y - Ui.dp(4), x + Ui.dp(3), y + r * 0.8f, p);
                p.setShader(new RadialGradient(x - r * 0.3f, y - r * 0.6f, r * 1.5f, 0xFF6FAF7C, 0xFF2F6B3A, Shader.TileMode.CLAMP));
                c.drawCircle(x, y - r * 0.3f, r, p);
                p.setShader(null);
                p.setColor(0x40FFFFFF); c.drawCircle(x - r * 0.35f, y - r * 0.7f, r * 0.35f, p);
            } else {
                p.setShader(new RadialGradient(x - r * 0.3f, y - r * 0.4f, r * 1.4f, 0xFF8FBF8A, 0xFF4E7A52, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r, p);
                c.drawCircle(x - r * 0.7f, y + r * 0.2f, r * 0.7f, p);
                c.drawCircle(x + r * 0.7f, y + r * 0.25f, r * 0.65f, p);
                p.setShader(null);
            }
        }

        private void drawStar(Canvas c, float x, float y, float r, int color, float alpha) {
            c.save(); c.translate(x, y); c.scale(r, r); c.rotate(ticks * 2f);
            p.setColor(color); p.setAlpha((int) (255 * alpha));
            c.drawPath(star, p);
            p.setAlpha(255);
            c.restore();
        }

        private void drawBike(Canvas c, Ob o) {
            float x = o.x, y = o.y;
            p.setColor(0x66000000); c.drawRoundRect(x - Ui.dp(5) + 2, y - Ui.dp(12) + 3, x + Ui.dp(5) + 2, y + Ui.dp(12) + 3, 6, 6, p);
            p.setColor(0xFF1B263B); c.drawRoundRect(x - Ui.dp(2.5f), y - Ui.dp(13), x + Ui.dp(2.5f), y + Ui.dp(13), 3, 3, p);
            p.setColor(0xFF0D1B2A); c.drawCircle(x, y - Ui.dp(12), Ui.dp(4), p); c.drawCircle(x, y + Ui.dp(12), Ui.dp(4), p);
            p.setColor(0xFFD4C4A8); c.drawCircle(x, y - Ui.dp(12), Ui.dp(1.5f), p); c.drawCircle(x, y + Ui.dp(12), Ui.dp(1.5f), p);
            p.setColor(0xFFB07D4B); c.drawCircle(x, y - Ui.dp(2), Ui.dp(5), p);
            p.setColor(0xFFF4F1DE); c.drawCircle(x, y - Ui.dp(5), Ui.dp(3.2f), p);
        }

        /** Draws any vehicle (player or traffic) by shape: bus / coupe / hatch. */
        private void drawBody(Canvas c, float x, float y, int body, int roof, int accent, float widthDp, float lengthDp, int shape) {
            float w = Ui.dp(widthDp), h = Ui.dp(lengthDp);
            p.setShader(new LinearGradient(x - w / 2, 0, x + w / 2, 0, lighten(body, 0.15f), darken(body, 0.2f), Shader.TileMode.CLAMP));
            c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, Ui.dp(shape == 1 ? 12 : 9), Ui.dp(shape == 1 ? 12 : 9), p);
            p.setShader(null);
            if (shape == 0) {   // bus: navy roof band, windows along the sides, cream stripe
                p.setColor(roof); c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(13), x + w / 2 - Ui.dp(4), y + h / 2 - Ui.dp(10), Ui.dp(5), Ui.dp(5), p);
                p.setColor(0xFF1B263B);
                for (int i = 0; i < 3; i++) c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(19 + i * 13), x + w / 2 - Ui.dp(4), y - h / 2 + Ui.dp(26 + i * 13), 3, 3, p);
                p.setColor(accent); c.drawRoundRect(x - w / 2 + Ui.dp(5), y + h / 2 - Ui.dp(9), x + w / 2 - Ui.dp(5), y + h / 2 - Ui.dp(4), Ui.dp(2), Ui.dp(2), p);
            } else if (shape == 1) {   // coupe: low roof, stripe over the middle, rear spoiler
                p.setColor(roof); c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(15), x + w / 2 - Ui.dp(4), y + h / 2 - Ui.dp(10), Ui.dp(6), Ui.dp(6), p);
                p.setColor(accent); c.drawRect(x - Ui.dp(2.5f), y - h / 2 + Ui.dp(2), x + Ui.dp(2.5f), y + h / 2 - Ui.dp(2), p);
                p.setColor(darken(body, 0.35f)); c.drawRoundRect(x - w / 2 + Ui.dp(3), y + h / 2 - Ui.dp(6), x + w / 2 - Ui.dp(3), y + h / 2 - Ui.dp(2), 3, 3, p);
            } else {   // hatch: roof rack rails
                p.setColor(roof); c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(14), x + w / 2 - Ui.dp(4), y + h / 2 - Ui.dp(10), Ui.dp(6), Ui.dp(6), p);
                p.setColor(accent);
                c.drawRect(x - w / 2 + Ui.dp(7), y - h / 2 + Ui.dp(16), x - w / 2 + Ui.dp(9), y + h / 2 - Ui.dp(12), p);
                c.drawRect(x + w / 2 - Ui.dp(9), y - h / 2 + Ui.dp(16), x + w / 2 - Ui.dp(7), y + h / 2 - Ui.dp(12), p);
            }
            p.setColor(0xFF1B263B);
            c.drawRoundRect(x - w / 2 + Ui.dp(5), y - h / 2 + Ui.dp(shape == 0 ? 4 : 5), x + w / 2 - Ui.dp(5), y - h / 2 + Ui.dp(shape == 0 ? 11 : 11), Ui.dp(3), Ui.dp(3), p);
            p.setColor(0xFFFFE9A8);
            c.drawCircle(x - w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
            c.drawCircle(x + w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
        }

        private void drawVehicle(Canvas c, Ob o) {
            float x = o.x, y = o.y;
            p.setColor(0x66000000); c.drawRoundRect(x - o.w / 2 + Ui.dp(3), y - o.h / 2 + Ui.dp(4), x + o.w / 2 + Ui.dp(3), y + o.h / 2 + Ui.dp(4), Ui.dp(9), Ui.dp(9), p);
            if (o.kind == BUS) drawBody(c, x, y, 0xFF778D7A, 0xFFF4F1DE, 0xFF0D1B2A, 34, 78, 0);
            else { Car car = CARS[o.variant]; drawBody(c, x, y, car.body, car.roof, car.accent, car.width, car.length, car.shape); }
        }

        private void drawCar(Canvas c, float x, float y, Car car, float tilt) {
            c.save();
            c.rotate(tilt, x, y);
            float w = Ui.dp(car.width), h = Ui.dp(car.length);
            p.setColor(0x335F7A63); c.drawCircle(x, y, Math.max(w, h) * 0.72f, p);   // soft ring: this one is you
            p.setColor(0x77000000); c.drawRoundRect(x - w / 2 + Ui.dp(3), y - h / 2 + Ui.dp(5), x + w / 2 + Ui.dp(3), y + h / 2 + Ui.dp(5), Ui.dp(10), Ui.dp(10), p);
            drawBody(c, x, y, car.body, car.roof, car.accent, car.width, car.length, car.shape);
            c.restore();
        }

        private String distText() { return dist < 1000 ? Math.round(dist) + " m" : String.format(java.util.Locale.getDefault(), "%.1f km", dist / 1000.0); }

        private void drawHud(Canvas c, int w, int h, Theme t) {
            float top = padTop + Ui.dp(12);
            float bs = Ui.dp(36), btop = padTop + Ui.dp(16);
            back.set(w - Ui.dp(14) - bs, btop, w - Ui.dp(14), btop + bs);
            restart.set(back.left - Ui.dp(8) - bs, btop, back.left - Ui.dp(8), btop + bs);
            String d = distText();
            p.setTypeface(Ui.MEDIUM); p.setTextSize(sp(16));
            float dw = p.measureText(d);
            String starText = "  " + stars;
            float sw = p.measureText(starText);
            float boxW = Ui.dp(24) + dw + Ui.dp(22) + Ui.dp(16) + sw + Ui.dp(16);
            p.setColor(0xAA0D1B2A); c.drawRoundRect(Ui.dp(14), top, Ui.dp(14) + boxW, top + Ui.dp(36), Ui.dp(12), Ui.dp(12), p);
            p.setColor(0xFFF4F1DE); p.setTextAlign(Paint.Align.LEFT);
            c.drawText(d, Ui.dp(26), top + Ui.dp(24), p);
            float sx = Ui.dp(26) + dw + Ui.dp(24);
            drawStar(c, sx, top + Ui.dp(18), Ui.dp(8), 0xFFFFD166, 1f);
            c.drawText(starText, sx + Ui.dp(6), top + Ui.dp(24), p);
            // same ↻ / ✕ buttons as the arcade HUD
            MiniGame.G.button(c, restart, "\u21BB", t.surfaceVariant, t.onSurface, 18);
            MiniGame.G.button(c, back, "\u2715", t.surfaceVariant, t.onSurface, 18);
        }

        private void drawPicker(Canvas c, int w, int h, Theme t) {
            p.setColor(t.dark ? 0xE60D1B2A : 0xE6F4F1DE);
            c.drawRect(0, 0, w, h, p);
            p.setColor(t.onSurface); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.SERIF); p.setTextSize(sp(34));
            c.drawText("Choose your ride", w / 2f, padTop + h * 0.26f, p);
            p.setTypeface(Ui.REGULAR); p.setTextSize(sp(14)); p.setColor(t.onSurfaceVariant);
            c.drawText("Drag to steer · collect ★ · avoid rocks and traffic", w / 2f, padTop + h * 0.26f + Ui.dp(30), p);
            float cy = h * 0.52f, slot = w / (CARS.length + 1f);
            for (int i = 0; i < CARS.length; i++) {
                float cx = slot * (i + 1);
                p.setColor(t.surface); c.drawRoundRect(cx - slot / 2 + Ui.dp(5), cy - Ui.dp(62), cx + slot / 2 - Ui.dp(5), cy + Ui.dp(62), Ui.dp(18), Ui.dp(18), p);
                p.setColor(t.outline); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(1));
                c.drawRoundRect(cx - slot / 2 + Ui.dp(5), cy - Ui.dp(62), cx + slot / 2 - Ui.dp(5), cy + Ui.dp(62), Ui.dp(18), Ui.dp(18), p);
                p.setStyle(Paint.Style.FILL);
                c.save(); c.scale(1.25f, 1.25f, cx, cy); drawCar(c, cx, cy - Ui.dp(10), CARS[i], 0); c.restore();
                p.setColor(t.onSurface); p.setTypeface(Ui.MEDIUM); p.setTextSize(sp(10)); p.setTextAlign(Paint.Align.CENTER);
                String name = CARS[i].name;
                int sp1 = name.indexOf(' ');
                if (sp1 > 0) { c.drawText(name.substring(0, sp1), cx, cy + Ui.dp(40), p); c.drawText(name.substring(sp1 + 1), cx, cy + Ui.dp(53), p); }
                else c.drawText(name, cx, cy + Ui.dp(46), p);
            }
            p.setColor(t.onSurfaceVariant); p.setTypeface(Ui.REGULAR); p.setTextSize(sp(13));
            c.drawText("tap a car to start", w / 2f, cy + Ui.dp(94), p);
        }

        private void drawCrash(Canvas c, int w, int h, Theme t) {
            box(c, 0, h / 2f - dp(86), w, h / 2f + dp(86), alpha(0xFF0D1B2A, 0.9f), 0);
            bigText(c, "Crashed!", w / 2f, h / 2f - dp(40), 30, 0xFFF4F1DE);
            text(c, "You drove " + distText() + "  ·  ★ " + stars, w / 2f, h / 2f - dp(8), 15, 0xFFD4C4A8, false, Paint.Align.CENTER);
            float bw = dp(200), bh = dp(50);
            again.set(w / 2f - bw / 2f, h / 2f + dp(14), w / 2f + bw / 2f, h / 2f + dp(14) + bh);
            button(c, again, "Play again", 0xFFF4F1DE, 0xFF0D1B2A, 15);
        }

        static int lighten(int c, float f) { return Ui.blend(c, 0xFFFFFFFF, f); }
        static int darken(int c, float f) { return Ui.blend(c, 0xFF000000, f); }

        private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
    }
}
