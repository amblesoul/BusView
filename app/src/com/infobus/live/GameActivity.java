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
 * Easter-egg mini game (7 quick taps on the logo): endless top-down driving in the BusView palette.
 * Pick a ride, drag a finger to steer, collect stars, overtake bikes, cars and buses, avoid rocks.
 * Trees and bushes line the roadside; speed rises with distance; hitting anything ends the run.
 */
public final class GameActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Theme.get().background);
        final GameView v = new GameView(this);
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

    /** Playable rides. */
    static final class Car {
        final String name;
        final int body, roof, accent;
        final float grip, width, length, boost;
        Car(String n, int body, int roof, int accent, float grip, float width, float length, float boost) {
            this.name = n; this.body = body; this.roof = roof; this.accent = accent; this.grip = grip; this.width = width; this.length = length; this.boost = boost;
        }
    }
    static final Car[] CARS = {
            new Car("BusView Bus", 0xFFF4F1DE, 0xFF0D1B2A, 0xFFD4C4A8, 0.12f, 30, 58, -0.4f),
            new Car("Cream Coupe", 0xFFF4F1DE, 0xFFD4C4A8, 0xFF0D1B2A, 0.20f, 26, 48, 0.6f),
            new Car("Slate Hatch", 0xFF415A77, 0xFFB8C0CC, 0xFFF4F1DE, 0.16f, 27, 50, 0.1f),
            new Car("Sand Van", 0xFFD4C4A8, 0xFF0D1B2A, 0xFFF4F1DE, 0.13f, 30, 56, -0.2f),
    };

    static final int ROCK = 0, BIKE = 1, CAR_OB = 2, BUS = 3, TREE = 4, BUSH = 5, STAR = 6;

    static final class Ob {
        float x, y, w, h, speed;   // speed: own forward speed (0 for static)
        int kind, variant;
    }

    static final class Spark { float x, y, vx, vy; int life; Spark(float x, float y, float vx, float vy, int life) { this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.life = life; } }

    static final class GameView extends View {
        private final Random rnd = new Random();
        private final List<Ob> obs = new ArrayList<>();
        private final List<Spark> sparks = new ArrayList<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();
        private final Path star = new Path();
        private float carX, targetX, roadW, roadCenter, speed = 5f, dist;
        private int stars, ticks, padTop, padBottom;
        private boolean picked, crashed;
        private long lastSpawn, lastStar, lastTree, crashAt;
        private Car car = CARS[0];
        private int pickHover = -1;

        GameView(Context c) {
            super(c);
            setWillNotDraw(false);
            // 5-point star path, unit radius
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float r = i % 2 == 0 ? 1f : 0.45f;
                float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            float x = e.getX(), y = e.getY();
            // exit button (top-right, below the status bar)
            float ex = getWidth() - Ui.dp(16) - Ui.dp(18), ey = padTop + Ui.dp(12) + Ui.dp(18);
            if (Math.hypot(x - ex, y - ey) < Ui.dp(26)) { if (a == MotionEvent.ACTION_DOWN && getContext() instanceof Activity) ((Activity) getContext()).finish(); return true; }
            if (!picked) {
                if (a == MotionEvent.ACTION_DOWN) {
                    int i = pickAt(x, y);
                    if (i >= 0) { car = CARS[i]; picked = true; resetRun(); }
                }
                return true;
            }
            if (crashed) {
                if (a == MotionEvent.ACTION_DOWN && System.currentTimeMillis() - crashAt > 600) { picked = false; obs.clear(); }
                return true;
            }
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) targetX = x;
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
            obs.clear(); sparks.clear(); dist = 0; stars = 0; speed = 3.6f; crashed = false;
            carX = targetX = getWidth() / 2f;
            lastSpawn = lastStar = lastTree = 0;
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
                drawHud(canvas, w, h, t);
                if (crashed) drawCrash(canvas, w, h, t);
            }
            postInvalidateOnAnimation();
        }

        private float carY() { return getHeight() - padBottom - Ui.dp(130); }

        private float playerSpeed() { return Math.min(11f, 3.6f + car.boost + dist / 260f * 0.6f); }

        private void step() {
            ticks++;
            speed = playerSpeed();
            dist += speed * 0.6f;
            carX += (targetX - carX) * car.grip * 1.4f;
            float half = Ui.dp(car.width / 2 + 2);
            if (carX < roadCenter - roadW / 2 + half) carX = roadCenter - roadW / 2 + half;
            if (carX > roadCenter + roadW / 2 - half) carX = roadCenter + roadW / 2 - half;
            long now = System.currentTimeMillis();
            float scroll = speed * 2.2f;
            for (int i = obs.size() - 1; i >= 0; i--) {
                Ob o = obs.get(i);
                o.y += scroll - o.speed * 2.2f;   // slower vehicles drift towards you, faster ones pull away
                if (o.y > getHeight() + 120 || o.y < -400) { obs.remove(i); continue; }
                if (o.kind == STAR) {
                    if (Math.hypot(o.x - carX, o.y - carY()) < Ui.dp(24)) {
                        stars++; vibrate(getContext(), 15); obs.remove(i);
                        for (int k = 0; k < 10; k++) sparks.add(new Spark(o.x, o.y, (rnd.nextFloat() - 0.5f) * 8, (rnd.nextFloat() - 0.5f) * 8, 14));
                    }
                    continue;
                }
                if (o.kind >= TREE) continue;   // roadside scenery never collides
                // collision: axis-aligned boxes with a little forgiveness
                float cw = Ui.dp(car.width) * 0.36f, ch = Ui.dp(car.length) * 0.40f;
                if (Math.abs(o.x - carX) < cw + o.w / 2 && Math.abs(o.y - carY()) < ch + o.h / 2) {
                    crashed = true; crashAt = now; vibrate(getContext(), 380);
                    for (int k = 0; k < 18; k++) sparks.add(new Spark(o.x, o.y, (rnd.nextFloat() - 0.5f) * 14, (rnd.nextFloat() - 0.5f) * 14, 22));
                    break;
                }
            }
            // spawn traffic / rocks / stars / scenery
            if (now - lastSpawn > Math.max(420, 1000 - speed * 40)) {
                lastSpawn = now;
                Ob o = new Ob();
                int k = rnd.nextInt(10);
                o.kind = k < 2 ? ROCK : k < 4 ? BIKE : k < 8 ? CAR_OB : BUS;
                switch (o.kind) {
                    case ROCK: o.w = Ui.dp(30); o.h = o.w; o.speed = 0; break;
                    case BIKE: o.w = Ui.dp(12); o.h = Ui.dp(26); o.speed = speed * (0.5f + rnd.nextFloat() * 0.15f); break;
                    case CAR_OB: Car c = CARS[rnd.nextInt(CARS.length)]; o.variant = rnd.nextInt(CARS.length); o.w = Ui.dp(c.width); o.h = Ui.dp(c.length); o.speed = speed * (0.68f + rnd.nextFloat() * 0.22f); break;
                    default: o.w = Ui.dp(34); o.h = Ui.dp(78); o.speed = speed * (0.62f + rnd.nextFloat() * 0.18f);
                }
                o.x = roadCenter + (rnd.nextFloat() - 0.5f) * (roadW - o.w - Ui.dp(20));
                o.y = -o.h * 2;
                obs.add(o);
            }
            if (now - lastStar > 1500) {
                lastStar = now;
                Ob s = new Ob(); s.kind = STAR; s.w = s.h = Ui.dp(24); s.x = roadCenter + (rnd.nextFloat() - 0.5f) * (roadW - Ui.dp(60)); s.y = -40;
                obs.add(s);
            }
            if (now - lastTree > 260) {
                lastTree = now;
                Ob s = new Ob(); s.kind = rnd.nextBoolean() ? TREE : BUSH; s.variant = rnd.nextInt(3);
                s.w = Ui.dp(s.kind == TREE ? 44 : 34); s.h = s.w; s.speed = 0;
                float side = rnd.nextBoolean() ? -1 : 1;
                s.x = roadCenter + side * (roadW / 2 + Ui.dp(22) + rnd.nextFloat() * (w() / 2 - roadW / 2 - Ui.dp(60)));
                if (Math.abs(s.x - roadCenter) > roadW / 2 + Ui.dp(18)) { s.y = -s.h * 2; obs.add(s); }
            }
            for (int i = sparks.size() - 1; i >= 0; i--) { Spark sp = sparks.get(i); sp.x += sp.vx; sp.y += sp.vy; sp.vy += 0.3f; if (--sp.life <= 0) sparks.remove(i); }
        }

        private float w() { return getWidth(); }

        // ---------------- drawing ----------------
        private void drawWorld(Canvas c, int w, int h, Theme t) {
            // grass with a soft vertical gradient
            p.setShader(new LinearGradient(0, 0, 0, h, t.dark ? 0xFF1B2620 : 0xFFA7BAA7, t.dark ? 0xFF141C18 : 0xFF8FA68F, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // road + shoulders
            p.setColor(t.dark ? 0xFF3A3F47 : 0xFF6B7078);
            c.drawRect(roadCenter - roadW / 2 - Ui.dp(6), 0, roadCenter + roadW / 2 + Ui.dp(6), h, p);
            p.setShader(new LinearGradient(roadCenter - roadW / 2, 0, roadCenter + roadW / 2, 0, t.dark ? 0xFF262A31 : 0xFF555A61, t.dark ? 0xFF2F343B : 0xFF60656C, Shader.TileMode.CLAMP));
            c.drawRect(roadCenter - roadW / 2, 0, roadCenter + roadW / 2, h, p);
            p.setShader(null);
            // edge lines
            p.setColor(0xFFF4F1DE);
            c.drawRect(roadCenter - roadW / 2, 0, roadCenter - roadW / 2 + Ui.dp(4), h, p);
            c.drawRect(roadCenter + roadW / 2 - Ui.dp(4), 0, roadCenter + roadW / 2, h, p);
            // two lanes of dashes
            p.setColor(0xFFE6DFCC);
            float dashH = Ui.dp(30), gap = Ui.dp(28), off = (ticks * speed * 2.2f) % (dashH + gap);
            for (int lane = -1; lane <= 1; lane += 2) {
                float lx = roadCenter + lane * roadW / 4;
                for (float y = -dashH + off; y < h; y += dashH + gap) c.drawRoundRect(lx - Ui.dp(2), y, lx + Ui.dp(2), y + dashH, 2, 2, p);
            }
            // roadside scenery first, then road objects
            for (Ob o : obs) if (o.kind == TREE || o.kind == BUSH) drawTree(c, o, t);
            for (Ob o : obs) if (o.kind == STAR) drawStar(c, o.x, o.y, Ui.dp(12), 0xFFFFD166, 1f);
            for (Ob o : obs) if (o.kind == ROCK) drawRock(c, o);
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
            p.setColor(0xFFB07D4B); c.drawCircle(x, y - Ui.dp(2), Ui.dp(5), p);   // rider
            p.setColor(0xFFF4F1DE); c.drawCircle(x, y - Ui.dp(5), Ui.dp(3.2f), p);
        }

        private void drawVehicle(Canvas c, Ob o) {
            float x = o.x, y = o.y, w = o.w, h = o.h;
            int body = o.kind == BUS ? 0xFF778D7A : CARS[o.variant].body;
            int roof = o.kind == BUS ? 0xFFF4F1DE : CARS[o.variant].roof;
            // shadow
            p.setColor(0x66000000); c.drawRoundRect(x - w / 2 + Ui.dp(3), y - h / 2 + Ui.dp(4), x + w / 2 + Ui.dp(3), y + h / 2 + Ui.dp(4), Ui.dp(9), Ui.dp(9), p);
            // body with a left-to-right gradient for depth
            p.setShader(new LinearGradient(x - w / 2, 0, x + w / 2, 0, lighten(body, 0.12f), darken(body, 0.18f), Shader.TileMode.CLAMP));
            c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, Ui.dp(9), Ui.dp(9), p);
            p.setShader(null);
            // roof panel + windshield + rear window
            p.setColor(roof);
            c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(o.kind == BUS ? 14 : 11), x + w / 2 - Ui.dp(4), y + h / 2 - Ui.dp(o.kind == BUS ? 12 : 9), Ui.dp(5), Ui.dp(5), p);
            p.setColor(0xFF1B263B);
            c.drawRoundRect(x - w / 2 + Ui.dp(5), y - h / 2 + Ui.dp(5), x + w / 2 - Ui.dp(5), y - h / 2 + Ui.dp(o.kind == BUS ? 12 : 10), Ui.dp(3), Ui.dp(3), p);
            if (o.kind == BUS) {  // windows along a bus
                p.setColor(0xFF1B263B);
                for (int i = 0; i < 3; i++) c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(20 + i * 14), x + w / 2 - Ui.dp(4), y - h / 2 + Ui.dp(28 + i * 14), 3, 3, p);
            }
            // headlights
            p.setColor(0xFFFFE9A8);
            c.drawCircle(x - w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
            c.drawCircle(x + w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
        }

        private void drawCar(Canvas c, float x, float y, Car car, float tilt) {
            c.save();
            c.rotate(tilt, x, y);
            float w = Ui.dp(car.width), h = Ui.dp(car.length);
            p.setColor(0x77000000); c.drawRoundRect(x - w / 2 + Ui.dp(3), y - h / 2 + Ui.dp(5), x + w / 2 + Ui.dp(3), y + h / 2 + Ui.dp(5), Ui.dp(10), Ui.dp(10), p);
            p.setShader(new LinearGradient(x - w / 2, 0, x + w / 2, 0, lighten(car.body, 0.15f), darken(car.body, 0.2f), Shader.TileMode.CLAMP));
            c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, Ui.dp(10), Ui.dp(10), p);
            p.setShader(null);
            p.setColor(car.roof);
            c.drawRoundRect(x - w / 2 + Ui.dp(4), y - h / 2 + Ui.dp(14), x + w / 2 - Ui.dp(4), y + h / 2 - Ui.dp(10), Ui.dp(6), Ui.dp(6), p);
            p.setColor(0xFF1B263B);
            c.drawRoundRect(x - w / 2 + Ui.dp(5), y - h / 2 + Ui.dp(5), x + w / 2 - Ui.dp(5), y - h / 2 + Ui.dp(12), Ui.dp(3), Ui.dp(3), p);
            p.setColor(car.accent);
            c.drawRoundRect(x - w / 2 + Ui.dp(6), y + h / 2 - Ui.dp(9), x + w / 2 - Ui.dp(6), y + h / 2 - Ui.dp(4), Ui.dp(2), Ui.dp(2), p);
            p.setColor(0xFFFFE9A8);
            c.drawCircle(x - w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
            c.drawCircle(x + w * 0.3f, y - h / 2 + Ui.dp(2.5f), Ui.dp(2.5f), p);
            c.restore();
        }

        private void drawHud(Canvas c, int w, int h, Theme t) {
            float top = padTop + Ui.dp(12);
            p.setColor(0xAA0D1B2A); c.drawRoundRect(Ui.dp(14), top, Ui.dp(150), top + Ui.dp(36), Ui.dp(12), Ui.dp(12), p);
            p.setColor(0xFFF4F1DE); p.setTextAlign(Paint.Align.LEFT); p.setTypeface(Ui.MEDIUM); p.setTextSize(sp(16));
            c.drawText(Math.round(dist) + " m", Ui.dp(26), top + Ui.dp(24), p);
            drawStar(c, Ui.dp(92), top + Ui.dp(18), Ui.dp(8), 0xFFFFD166, 1f);
            c.drawText(String.valueOf(stars), Ui.dp(106), top + Ui.dp(24), p);
            // exit button
            float ex = w - Ui.dp(16) - Ui.dp(18), ey = top + Ui.dp(18);
            p.setColor(0xAA0D1B2A); c.drawCircle(ex, ey, Ui.dp(18), p);
            p.setColor(0xFFF4F1DE); p.setStrokeWidth(Ui.dp(2.4f)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(ex - Ui.dp(6), ey - Ui.dp(6), ex + Ui.dp(6), ey + Ui.dp(6), p);
            c.drawLine(ex + Ui.dp(6), ey - Ui.dp(6), ex - Ui.dp(6), ey + Ui.dp(6), p);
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
                p.setColor(t.surface); c.drawRoundRect(cx - slot / 2 + Ui.dp(5), cy - Ui.dp(54), cx + slot / 2 - Ui.dp(5), cy + Ui.dp(58), Ui.dp(18), Ui.dp(18), p);
                p.setColor(t.outline); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(1));
                c.drawRoundRect(cx - slot / 2 + Ui.dp(5), cy - Ui.dp(54), cx + slot / 2 - Ui.dp(5), cy + Ui.dp(58), Ui.dp(18), Ui.dp(18), p);
                p.setStyle(Paint.Style.FILL);
                c.save(); c.scale(1.15f, 1.15f, cx, cy); drawCar(c, cx, cy - Ui.dp(10), CARS[i], 0); c.restore();
                p.setColor(t.onSurface); p.setTypeface(Ui.MEDIUM); p.setTextSize(sp(10)); p.setTextAlign(Paint.Align.CENTER);
                String name = CARS[i].name;
                int sp1 = name.indexOf(' ');
                if (sp1 > 0) { c.drawText(name.substring(0, sp1), cx, cy + Ui.dp(34), p); c.drawText(name.substring(sp1 + 1), cx, cy + Ui.dp(47), p); }
                else c.drawText(name, cx, cy + Ui.dp(40), p);
            }
            p.setColor(t.onSurfaceVariant); p.setTypeface(Ui.REGULAR); p.setTextSize(sp(13));
            c.drawText("tap a car to start", w / 2f, cy + Ui.dp(90), p);
        }

        private void drawCrash(Canvas c, int w, int h, Theme t) {
            p.setColor(0x99000000); c.drawRect(0, 0, w, h, p);
            p.setColor(0xFFF4F1DE); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.SERIF); p.setTextSize(sp(36)); c.drawText("Crashed!", w / 2f, h / 2f - Ui.dp(30), p);
            p.setTypeface(Ui.REGULAR); p.setTextSize(sp(16));
            c.drawText("You drove " + Math.round(dist) + " m  ·  ★ " + stars, w / 2f, h / 2f + Ui.dp(10), p);
            p.setTextSize(sp(14)); p.setColor(0xFFD4C4A8);
            c.drawText("tap to choose a ride again", w / 2f, h / 2f + Ui.dp(44), p);
        }

        static int lighten(int c, float f) { return Ui.blend(c, 0xFFFFFFFF, f); }
        static int darken(int c, float f) { return Ui.blend(c, 0xFF000000, f); }

        private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }
    }
}
