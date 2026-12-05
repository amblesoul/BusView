package com.infobus.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.List;
import static com.infobus.live.MiniGame.G.*;

/** Snake, Flappy, Dino Run and Bricks — reflex games. */
final class GamesA {

    /** Classic snake: swipe to turn (or tap a side), eat, grow; walls wrap on easy and are solid on medium/hard. */
    static final class Snake implements MiniGame {
        int cols = 20, rows = 24, cell, ox, oy, w, h, dir = 1, nextDir = 1, foodX, foodY, score, interval = 200;
        long last;
        boolean wrap, dead, started;
        final List<int[]> body = new ArrayList<>();
        float tx, ty;
        boolean turned;

        public String title() { return "Snake"; }
        public String hint() { return "Swipe to turn · eat the apples"; }

        public void start(int w, int h, int d) {
            this.w = w; this.h = h;
            cols = 20; cell = w / cols; rows = Math.max(12, (h - dp(40) - top()) / cell); ox = (w - cols * cell) / 2; oy = dp(20) + top();
            wrap = d == 0; interval = d == 0 ? 230 : d == 1 ? 170 : 120; dir = nextDir = 1; score = 0; dead = false; started = false;
            body.clear(); int cy = rows / 2; for (int i = 0; i < 4; i++) body.add(new int[]{6 - i, cy});
            placeFood(); last = 0;
        }

        void placeFood() {
            while (true) {
                foodX = rnd.nextInt(cols); foodY = rnd.nextInt(rows);
                boolean on = false; for (int[] b : body) if (b[0] == foodX && b[1] == foodY) on = true;
                if (!on) return;
            }
        }

        public void step(long now) {
            if (dead || !started || now - last < interval) return;
            last = now;
            dir = nextDir;
            int[] head = body.get(0);
            int nx = head[0] + (dir == 1 ? 1 : dir == 3 ? -1 : 0), ny = head[1] + (dir == 2 ? 1 : dir == 0 ? -1 : 0);
            if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) {
                if (!wrap) { dead = true; return; }
                nx = (nx + cols) % cols; ny = (ny + rows) % rows;
            }
            for (int[] b : body) if (b[0] == nx && b[1] == ny) { dead = true; return; }
            body.add(0, new int[]{nx, ny});
            if (nx == foodX && ny == foodY) { score += 10; placeFood(); } else body.remove(body.size() - 1);
        }

        public boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { tx = e.getX(); ty = e.getY(); turned = false; started = true; }
            if (a == MotionEvent.ACTION_MOVE && !turned) {
                float dx = e.getX() - tx, dy = e.getY() - ty;
                if (Math.abs(dx) > dp(18) || Math.abs(dy) > dp(18)) {
                    int nd = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 1 : 3) : (dy > 0 ? 2 : 0);
                    if (nd != (dir == 1 ? 3 : dir == 3 ? 1 : dir == 2 ? 0 : 2) && nd != dir) { nextDir = nd; turned = true; }
                }
            }
            return true;
        }

        public boolean over() { return dead; }
        public String result() { return "Score " + score; }

        public void draw(Canvas c, Theme t) {
            box(c, ox, oy, ox + cols * cell, oy + rows * cell, t.dark ? 0xFF16202F : 0xFFEFEADB, 14);
            box(c, ox + cell * foodX + cell * 0.2f, oy + cell * foodY + cell * 0.2f, ox + cell * (foodX + 1) - cell * 0.2f, oy + cell * (foodY + 1) - cell * 0.2f, 0xFFC44E52, 6);
            for (int i = body.size() - 1; i >= 0; i--) {
                int[] b = body.get(i);
                int col = i == 0 ? (t.dark ? 0xFFF4F1DE : 0xFF0D1B2A) : (t.dark ? 0xFF9DB8A0 : 0xFF5F7A63);
                box(c, ox + cell * b[0] + 2, oy + cell * b[1] + 2, ox + cell * (b[0] + 1) - 2, oy + cell * (b[1] + 1) - 2, col, 5);
            }
            text(c, score + "", ox + dp(12), oy + dp(26), 18, t.onSurface, true, Paint.Align.LEFT);
            if (!started && !dead) text(c, "swipe to start", ox + cols * cell / 2f, oy + rows * cell / 2f, 16, t.onSurfaceVariant, false, Paint.Align.CENTER);
            if (dead) { box(c, 0, oy, ox + cols * cell, oy + rows * cell, alpha(0xFF0D1B2A, 0.45f), 0); bigText(c, "Game over", ox + cols * cell / 2f, oy + rows * cell / 2f, 30, 0xFFF4F1DE); }
        }
    }

    /** Flappy: tap to flap, hold to rise a little longer; slip through the gaps. */
    static final class Flappy implements MiniGame {
        int w, h, score, period; float gap, speed, y, vy, birdX; long last, lastPipe; boolean dead, started, held; long heldSince;
        final List<float[]> pipes = new ArrayList<>();   // x, gapTop, scored
        public String title() { return "Flappy"; }
        public String hint() { return "Tap to flap · hold to rise"; }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; gap = dp(d == 0 ? 230 : d == 1 ? 200 : 170); speed = dp(d == 0 ? 250 : d == 1 ? 310 : 370); period = 1600 - d * 200;
            y = h / 2f; vy = 0; score = 0; dead = false; started = false; held = false; pipes.clear(); lastPipe = 0; birdX = dp(70); last = 0;
        }
        public void step(long now) {
            if (dead || !started) return;
            float dt = last == 0 ? 0.016f : Math.min(0.04f, (now - last) / 1000f);
            last = now;
            boolean boost = held && (now - heldSince) < 260 && vy < 0;
            vy += dp(1500) * (boost ? 0.6f : 1f) * dt;
            vy = Math.min(vy, dp(900));
            y += vy * dt;
            for (int i = pipes.size() - 1; i >= 0; i--) { float[] q = pipes.get(i); q[0] -= speed * dt; if (q[0] < -dp(60)) pipes.remove(i); }
            if (now - lastPipe > period) { lastPipe = now; pipes.add(new float[]{w + dp(40), dp(40) + rnd.nextFloat() * Math.max(dp(40), h - gap - dp(120)), 0}); }
            for (float[] q : pipes) {
                float left = q[0], right = q[0] + dp(56);
                if (right > birdX - dp(12) && left < birdX + dp(12)) {
                    if (y - dp(11) < q[1] || y + dp(11) > q[1] + gap) dead = true;
                    if (q[2] == 0 && left < birdX - dp(12)) { q[2] = 1; score++; }
                }
            }
            if (y > h - dp(16) || y < dp(10)) dead = true;
        }
        public boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN && !dead) { started = true; vy = -dp(520); held = true; heldSince = System.currentTimeMillis(); }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) held = false;
            return true;
        }
        public boolean over() { return dead; }
        public String result() { return "Score " + score; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF1B263B : 0xFFCFE3EE, 0);
            p.setColor(t.dark ? 0xFF22314A : 0xFFE3EEF5);
            for (int i = 0; i < 3; i++) { float cx = ((i * 0.37f * w) - (score * 0.3f)) % w; c.drawCircle(cx, dp(90 + i * 50), dp(26), p); c.drawCircle(cx + dp(30), dp(90 + i * 50), dp(20), p); }
            for (float[] q : pipes) {
                box(c, q[0] - dp(3), 0, q[0] + dp(59), q[1], t.dark ? 0xFF2A3850 : 0xFF778D7A, 4);
                box(c, q[0] - dp(3), q[1] + gap, q[0] + dp(59), h, t.dark ? 0xFF2A3850 : 0xFF778D7A, 4);
                box(c, q[0] - dp(6), q[1] - dp(14), q[0] + dp(62), q[1], t.dark ? 0xFF415A77 : 0xFF5F7A63, 4);
                box(c, q[0] - dp(6), q[1] + gap, q[0] + dp(62), q[1] + gap + dp(14), t.dark ? 0xFF415A77 : 0xFF5F7A63, 4);
            }
            box(c, 0, h - dp(14), w, h, 0xFF8FA68F, 0);
            // bird with a wing that flaps
            p.setColor(0xFFFFD166); c.drawCircle(birdX, y, dp(14), p);
            p.setColor(0xFFE8710A); c.drawOval(birdX - dp(14), y + dp(2), birdX - dp(2), y + dp(10), p);
            p.setColor(0xFF0D1B2A); c.drawCircle(birdX + dp(5), y - dp(4), dp(3), p);
            p.setColor(0xFFE8710A); c.drawRoundRect(birdX + dp(11), y - dp(2), birdX + dp(20), y + dp(4), dp(2), dp(2), p);
            bigText(c, score + "", dp(44), dp(62), 40, t.onSurface);
            if (!started) text(c, "tap to start", w / 2f, h / 2f, 15, t.onSurfaceVariant, false, Paint.Align.CENTER);
            if (dead) { box(c, 0, h / 2f - dp(50), w, h / 2f + dp(50), alpha(0xFF0D1B2A, 0.85f), 0); bigText(c, "Game over", w / 2f, h / 2f, 30, 0xFFF4F1DE); }
        }
    }

    /** Dino run: tap to jump, hold to jump higher; a proper dinosaur, cacti, speed builds with distance. */
    static final class Dino implements MiniGame {
        int w, h, score; float y, vy; boolean dead, jumped, held; long last; float speed, runPhase;
        final List<float[]> cacti = new ArrayList<>(); long lastCactus; int clouds;
        public String title() { return "Dino Run"; }
        public String hint() { return "Tap to jump · hold to jump higher"; }
        public void start(int w, int h, int d) { this.w = w; this.h = h; score = 0; y = 0; vy = 0; dead = false; held = false; jumped = false; cacti.clear(); lastCactus = System.currentTimeMillis() + 800; speed = dp(4 + d * 1.3f) / 2; base = h - dp(70); last = System.currentTimeMillis(); runPhase = 0; }
        float base;
        public void step(long now) {
            if (dead) return;
            int ticks = Math.min(4, (int) ((now - last) / 16)); last = now;
            for (int k = 0; k < ticks; k++) {
                // variable jump: reduced gravity while the finger is held and the dino is still rising
                vy += (held && vy < 0) ? 0.34f : 0.62f;
                y += vy;
                if (y > 0) { y = 0; vy = 0; jumped = false; }
                speed += 0.0015f;
                runPhase += speed * 0.08f;
                for (int i = cacti.size() - 1; i >= 0; i--) { float[] o = cacti.get(i); o[0] -= speed; if (o[0] < -dp(40)) cacti.remove(i); }
                if (now - lastCactus > (long) (1400 - speed * 60) && cacti.size() < 3) { lastCactus = now; cacti.add(new float[]{w + dp(40), dp(22 + rnd.nextInt(3) * 10)}); }
                score += 1;
                float dx = dp(60), feet = base + y;
                for (float[] o : cacti) if (o[0] < dx + dp(16) && o[0] + dp(20) > dx - dp(10) && feet > base - o[1] + dp(4)) dead = true;
            }
        }
        public boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN && !dead && !jumped) { vy = -16.5f; jumped = true; held = true; }   // ~85 dp, ~145 dp when held
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) held = false;
            return true;
        }
        public boolean over() { return dead; }
        public String result() { return "Score " + (score / 10); }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF1E9D2, 0);
            // distant hills
            p.setColor(t.dark ? 0xFF1B263B : 0xFFE3D9BD);
            for (int i = 0; i < 4; i++) { float hx = ((i * 0.27f * w) - (runPhase * 0.6f) % w + w) % w - dp(60); c.drawCircle(hx, base + dp(12), dp(70), p); c.drawCircle(hx + dp(90), base + dp(12), dp(50), p); }
            // ground
            box(c, 0, base + dp(10), w, base + dp(14), t.onSurfaceVariant, 0);
            p.setColor(t.dark ? 0xFF2A3850 : 0xFFD4C4A8);
            for (int i = 0; i < 14; i++) { float sx = ((i * 0.09f * w) - (runPhase * 2.2f) % (0.09f * w) + w) % w; c.drawRect(sx, base + dp(22 + (i % 3) * 6), sx + dp(10), base + dp(23 + (i % 3) * 6), p); }
            for (float[] o : cacti) drawCactus(c, o[0], base + dp(10), o[1]);
            c.save(); c.scale(1.2f, 1.2f, dp(60), base); drawDino(c, dp(60), base + y, t); c.restore();
            text(c, (score / 10) + "", dp(18), dp(30), 18, t.onSurface, true, Paint.Align.LEFT);
            if (dead) { box(c, 0, h / 2f - dp(50), w, h / 2f + dp(50), alpha(0xFF0D1B2A, 0.85f), 0); bigText(c, "Game over", w / 2f, h / 2f, 30, 0xFFF4F1DE); }
        }
        private void drawCactus(Canvas c, float x, float ground, float hgt) {
            p.setColor(0xFF5F7A63);
            c.drawRoundRect(x, ground - hgt, x + dp(14), ground, dp(7), dp(7), p);
            c.drawRoundRect(x - dp(8), ground - hgt * 0.7f, x + dp(2), ground - hgt * 0.4f, dp(5), dp(5), p);
            c.drawRoundRect(x + dp(12), ground - hgt * 0.85f, x + dp(22), ground - hgt * 0.5f, dp(5), dp(5), p);
            p.setColor(0xFF3F8A4C);
            c.drawRoundRect(x + dp(2), ground - hgt + dp(2), x + dp(6), ground - dp(2), dp(3), dp(3), p);
        }
        /** Side-view dinosaur facing right: body, belly, tail, neck, head with snout and eye, legs on a run cycle. */
        private void drawDino(Canvas c, float x, float feet, Theme t) {
            int body = t.dark ? 0xFFF4F1DE : 0xFF0D1B2A, belly = t.dark ? 0xFFD4C4A8 : 0xFFB8C0CC, eye = t.dark ? 0xFF0D1B2A : 0xFFF4F1DE;
            float lift = -y;
            p.setColor(0x55000000); c.drawOval(x - dp(20), feet - dp(2) + dp(4), x + dp(22), feet + dp(8), p);
            // tail
            p.setColor(body); p.setStrokeWidth(dp(9)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(x - dp(8), feet - dp(24) - lift, x - dp(30), feet - dp(30) - lift, p);
            // legs (run cycle)
            p.setStrokeWidth(dp(7));
            float sw = (float) Math.sin(runPhase) * dp(6);
            boolean airborne = y < -dp(2);
            c.drawLine(x - dp(6), feet - dp(16) - lift, x - dp(6) + (airborne ? -dp(4) : sw), feet - lift, p);
            c.drawLine(x + dp(6), feet - dp(16) - lift, x + dp(6) + (airborne ? dp(4) : -sw), feet - lift, p);
            // body
            c.drawOval(x - dp(16), feet - dp(38) - lift, x + dp(16), feet - dp(12) - lift, p);
            p.setColor(belly); c.drawOval(x - dp(8), feet - dp(28) - lift, x + dp(12), feet - dp(14) - lift, p);
            // neck + head
            p.setColor(body);
            c.drawRoundRect(x + dp(6), feet - dp(54) - lift, x + dp(22), feet - dp(30) - lift, dp(6), dp(6), p);
            c.drawRoundRect(x + dp(8), feet - dp(60) - lift, x + dp(38), feet - dp(44) - lift, dp(8), dp(8), p);
            // jaw
            c.drawRoundRect(x + dp(20), feet - dp(46) - lift, x + dp(38), feet - dp(40) - lift, dp(3), dp(3), p);
            // eye + nostril + arm
            p.setColor(eye); c.drawCircle(x + dp(16), feet - dp(54) - lift, dp(2.6f), p);
            p.setColor(body); p.setStrokeWidth(dp(4)); c.drawLine(x + dp(10), feet - dp(30) - lift, x + dp(18), feet - dp(24) - lift, p);
        }
    }

    /** Bricks: drag the paddle, clear the wall. */
    static final class Bricks implements MiniGame {
        int w, h, cols = 8, rows, lives, score; float px, bx, by, vx, vy, bw, bh, pw, ph; boolean dead, won, started; boolean[][] brick; long last;
        public String title() { return "Bricks"; }
        public String hint() { return "Drag to move the paddle · tap to launch"; }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; rows = 3 + d * 2; lives = 3 - d; score = 0; dead = false; won = false; started = false;
            bw = (w - dp(20)) / cols - dp(4); bh = dp(20); pw = dp(d == 2 ? 80 : d == 1 ? 100 : 130); ph = dp(12);
            brick = new boolean[rows][cols]; for (int r = 0; r < rows; r++) for (int c2 = 0; c2 < cols; c2++) brick[r][c2] = true;
            px = w / 2f; bx = w / 2f; by = h - dp(60); vx = 0; vy = 0; last = 0;
        }
        public void step(long now) {
            int ticks = Math.min(4, (int) ((now - last) / 16)); last = now;
            for (int k = 0; k < ticks && started && !dead && !won; k++) {
                bx += vx; by += vy;
                if (bx < dp(8)) { bx = dp(8); vx = -vx; } if (bx > w - dp(8)) { bx = w - dp(8); vx = -vx; } if (by < dp(8)) { by = dp(8); vy = -vy; }
                if (vy > 0 && by > h - dp(50) - dp(6) && by < h - dp(50) + dp(8) && Math.abs(bx - px) < pw / 2 + dp(6)) { vy = -Math.abs(vy); vx += (bx - px) / dp(40); }
                if (by > h + dp(10)) { lives--; if (lives <= 0) dead = true; else { started = false; bx = px; by = h - dp(62); vx = 0; vy = 0; } }
                for (int r = 0; r < rows; r++) for (int c2 = 0; c2 < cols; c2++) if (brick[r][c2]) {
                    float l = dp(10) + c2 * (bw + dp(4)), tp = brickTop() + r * (bh + dp(4));
                    if (bx > l && bx < l + bw && by > tp && by < tp + bh) { brick[r][c2] = false; score += 10; vy = -vy; boolean any = false; for (boolean[] row : brick) for (boolean b : row) if (b) any = true; if (!any) won = true; }
                }
            }
        }
        private float brickTop() { return dp(40) + top(); }
        public boolean touch(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_DOWN) px = Math.max(pw / 2, Math.min(w - pw / 2, e.getX()));
            if (e.getActionMasked() == MotionEvent.ACTION_UP && !started && !dead && !won) { started = true; float sp = dp(5) / 2; vx = (rnd.nextBoolean() ? 1 : -1) * sp * 0.7f; vy = -sp; }
            return true;
        }
        public boolean over() { return dead || won; }
        public String result() { return (won ? "Cleared! " : "") + "Score " + score; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFEFEADB, 0);
            int[] cols4 = {0xFF6B2BD9, 0xFF1A73E8, 0xFF0B8043, 0xFFE8710A, 0xFFC2185B, 0xFF00897B, 0xFF5D4037};
            for (int r = 0; r < rows; r++) for (int c2 = 0; c2 < cols; c2++) if (brick[r][c2]) box(c, dp(10) + c2 * (bw + dp(4)), brickTop() + r * (bh + dp(4)), dp(10) + c2 * (bw + dp(4)) + bw, brickTop() + r * (bh + dp(4)) + bh, cols4[r % cols4.length], 4);
            box(c, px - pw / 2, h - dp(50), px + pw / 2, h - dp(50) + ph, t.onSurface, 6);
            p.setColor(0xFFB07D4B); c.drawCircle(bx, by, dp(7), p);
            text(c, "Score " + score + "   Lives " + lives, dp(18), dp(30), 13, t.onSurfaceVariant, false, Paint.Align.LEFT);
            if (!started && !dead && !won) text(c, "tap to launch", w / 2f, h - dp(80), 14, t.onSurfaceVariant, false, Paint.Align.CENTER);
            if (dead) bigText(c, "Game over", w / 2f, h / 2f, 30, t.onSurface);
            if (won) bigText(c, "Cleared!", w / 2f, h / 2f, 30, t.onSurface);
        }
    }

    private GamesA() {}
}
