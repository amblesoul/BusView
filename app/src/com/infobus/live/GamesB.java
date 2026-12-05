package com.infobus.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import com.infobus.live.logic.G2048Core;
import static com.infobus.live.MiniGame.G.*;

/** 2048, Pairs (memory) and Tic-Tac-Toe — puzzle games. */
final class GamesB {

    /** 2048: swipe to slide and merge (tiles glide, merges pop); reach the target tile. */
    static final class G2048 implements MiniGame {
        final G2048Core core = new G2048Core();
        int w, h, cell, gap, ox, score, target, best, diff; float oy;
        boolean won, dead;
        float tx, ty;
        java.util.List<G2048Core.Move> anim; long animAt; final java.util.HashSet<Long> mergedCells = new java.util.HashSet<>(); int spawnR = -1, spawnC = -1;
        static final long SLIDE_MS = 110, POP_MS = 90, SPAWN_MS = 100;

        public String title() { return "2048"; }
        public String hint() { return "Swipe to slide · reach the target"; }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; diff = d; core.reset(); score = 0; won = false; dead = false; target = d == 0 ? 256 : d == 1 ? 512 : 2048;
            gap = dp(8); cell = (Math.min(w, h - dp(70) - top()) - dp(24) - gap * 3) / 4; ox = (w - (cell * 4 + gap * 3)) / 2;
            float boardH = cell * 4 + gap * 3 + dp(16);
            oy = dp(60) + top() + Math.max(0, (h - dp(60) - top() - boardH) / 2);   // centred below the band, no dead gap
            anim = null; mergedCells.clear(); spawnR = spawnC = -1;
        }
        public boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            if (over()) { if (a == MotionEvent.ACTION_DOWN && hitAgain(e.getX(), e.getY())) start(w, h, diff); return true; }
            if (a == MotionEvent.ACTION_DOWN) { tx = e.getX(); ty = e.getY(); }
            if (a == MotionEvent.ACTION_UP) {
                float dx = e.getX() - tx, dy = e.getY() - ty;
                if (Math.max(Math.abs(dx), Math.abs(dy)) < dp(24)) return true;
                int dir = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 1 : 3) : (dy > 0 ? 2 : 0);
                java.util.List<G2048Core.Move> moves = core.slide(dir);
                if (moves.isEmpty()) return true;
                // the core is already final; remember where a tile spawns so it can scale in
                core.spawn();
                int[][] bd = core.board();
                // the spawned cell is the one occupied now that no move ends on
                spawnR = spawnC = -1;
                boolean[][] ends = new boolean[4][4];
                for (G2048Core.Move m : moves) ends[m.tr][m.tc] = true;
                for (int r = 0; r < 4 && spawnR < 0; r++) for (int c = 0; c < 4; c++) if (bd[r][c] != 0 && !ends[r][c]) { spawnR = r; spawnC = c; break; }
                mergedCells.clear();
                for (G2048Core.Move m : moves) if (m.mergedValue != 0) mergedCells.add((long) (m.tr * 4 + m.tc));
                anim = moves; animAt = System.currentTimeMillis();
                score = core.score(); if (core.score() >= target) won = true;
                if (!core.canMove()) dead = true;
            }
            return true;
        }
        private static int count(int[][] bd) { int n = 0; for (int[] row : bd) for (int v : row) if (v != 0) n++; return n; }
        public void step(long now) {}
        public boolean over() { return won || dead; }
        public String result() { return (won ? "You reached " + target + "!  " : dead ? "No more moves.  " : "") + "Score " + score; }
        int color(int v) {
            int[] cs = {0xFFEFEADB, 0xFFE8E2C8, 0xFFD4C4A8, 0xFFB8C0CC, 0xFF9FB3C8, 0xFF778D7A, 0xFF5F7A63, 0xFF415A77, 0xFF2A3850, 0xFF1B263B, 0xFF0D1B2A, 0xFF0D1B2A};
            int i = 0; while (v > 1 && i < cs.length - 1) { v >>= 1; i++; }
            return cs[i];
        }
        private void tile(Canvas c, Theme t, float l, float tp, float size, int v, float scale) {
            float cx = l + size / 2f, cy = tp + size / 2f, half = size * scale / 2f;
            box(c, cx - half, cy - half, cx + half, cy + half, v == 0 ? (t.dark ? 0xFF22314A : 0xFFE6DFCC) : color(v), 8 * scale);
            if (v != 0) {
                int fg = v >= 32 ? 0xFFF4F1DE : 0xFF0D1B2A;
                p.setColor(fg); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.MEDIUM);
                float sp = (v < 100 ? 30 : v < 1000 ? 24 : 18) * scale;
                p.setTextSize(sp * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
                Paint.FontMetrics fm = p.getFontMetrics();
                c.drawText(v + "", cx, cy - (fm.ascent + fm.descent) / 2, p);
            }
        }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            text(c, "Score " + score + "   Target " + target, dp(18), dp(36), 14, t.onSurface, false, Paint.Align.LEFT);
            box(c, ox - dp(8), oy - dp(8), ox + cell * 4 + gap * 3 + dp(8), oy + cell * 4 + gap * 3 + dp(8), t.dark ? 0xFF1B263B : 0xFFD9D2BC, 14);
            // empty cells
            for (int r = 0; r < 4; r++) for (int cc = 0; cc < 4; cc++) box(c, ox + cc * (cell + gap), oy + r * (cell + gap), ox + cc * (cell + gap) + cell, oy + r * (cell + gap) + cell, t.dark ? 0xFF22314A : 0xFFE6DFCC, 8);
            long now = System.currentTimeMillis(), el = now - animAt;
            if (anim != null && el < SLIDE_MS) {
                float f = (float) el / SLIDE_MS; float ease = 1f - (1f - f) * (1f - f);
                for (G2048Core.Move m : anim) {
                    float l = ox + (m.fc + (m.tc - m.fc) * ease) * (cell + gap), tp = oy + (m.fr + (m.tr - m.fr) * ease) * (cell + gap);
                    tile(c, t, l, tp, cell, m.value, 1f);
                }
                return;
            }
            int[][] bd = core.board();
            for (int r = 0; r < 4; r++) for (int cc = 0; cc < 4; cc++) {
                int v = bd[r][cc];
                float scale = 1f;
                if (anim != null && mergedCells.contains((long) (r * 4 + cc)) && el < SLIDE_MS + POP_MS) scale = 1.15f - 0.15f * (el - SLIDE_MS) / POP_MS;
                if (anim != null && r == spawnR && cc == spawnC && el < SLIDE_MS + SPAWN_MS) scale = 0.6f + 0.4f * (el - SLIDE_MS) / SPAWN_MS;
                if (v != 0) tile(c, t, ox + cc * (cell + gap), oy + r * (cell + gap), cell, v, scale);
            }
            if (over()) gameOver(c, w, h, t, won ? "You win!" : "Game over", "Score " + score, "Play again");
        }
    }

    /** Pairs: flip two cards, keep the matches. */
    static final class Pairs implements MiniGame {
        static final String[] E = {"\uD83D\uDE8C", "\uD83D\uDE95", "\uD83D\uDEB2", "\uD83D\uDEF4", "\uD83D\uDE86", "\u2708\uFE0F", "\uD83D\uDE80", "\uD83D\uDEFB", "\uD83D\uDE9C", "\uD83D\uDEF5", "\uD83D\uDE82", "\u26F4\uFE0F"};
        int pairs, cols, rows, cell, ox, oy, w, h, first = -1, second = -1, moves, found, diff; long flipAt; boolean won;
        int[] deck; boolean[] matched;
        public String title() { return "Pairs"; }
        public String hint() { return "Flip two cards · match all pairs"; }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; diff = d; pairs = d == 0 ? 6 : d == 1 ? 8 : 12; cols = d == 2 ? 6 : 4; rows = pairs * 2 / cols;
            cell = Math.min((w - dp(24)) / cols, (h - dp(60)) / rows); ox = (w - cols * cell) / 2; oy = dp(40) + Math.max(0, (h - dp(40) - rows * cell) / 2);
            List<Integer> ids = new ArrayList<>(); for (int i = 0; i < pairs; i++) { ids.add(i); ids.add(i); } Collections.shuffle(ids, rnd);
            deck = new int[ids.size()]; for (int i = 0; i < deck.length; i++) deck[i] = ids.get(i);
            matched = new boolean[deck.length]; first = second = -1; moves = 0; found = 0; won = false;
        }
        int cellAt(float x, float y) {
            int c = (int) ((x - ox) / cell), r = (int) ((y - oy) / cell);
            if (c < 0 || r < 0 || c >= cols || r >= rows) return -1;
            int i = r * cols + c; return i < deck.length ? i : -1;
        }
        public boolean touch(MotionEvent e) {
            if (won) { if (e.getActionMasked() == MotionEvent.ACTION_DOWN && hitAgain(e.getX(), e.getY())) start(w, h, diff); return true; }
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN || second >= 0) return true;
            int i = cellAt(e.getX(), e.getY());
            if (i < 0 || matched[i] || i == first) return true;
            if (first < 0) { first = i; return true; }
            second = i; moves++; flipAt = System.currentTimeMillis();
            if (deck[first] == deck[second]) { matched[first] = matched[second] = true; found++; first = second = -1; if (found == pairs) won = true; }
            return true;
        }
        public void step(long now) { if (second >= 0 && now - flipAt > 700) { first = second = -1; } }
        public boolean over() { return won; }
        public String result() { return "All pairs in " + moves + " moves"; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            text(c, "Moves " + moves + "   Pairs " + found + "/" + pairs, dp(18), dp(28), 13, t.onSurfaceVariant, false, Paint.Align.LEFT);
            for (int i = 0; i < deck.length; i++) {
                int r = i / cols, cc = i % cols;
                float l = ox + cc * cell + dp(4), tp = oy + r * cell + dp(4);
                boolean up = matched[i] || i == first || i == second;
                box(c, l, tp, l + cell - dp(8), tp + cell - dp(8), up ? (matched[i] ? alpha(t.primaryContainer, 0.5f) : t.primaryContainer) : (t.dark ? 0xFF2A3850 : 0xFFB8C0CC), 12);
                if (up) {
                    p.setTextAlign(Paint.Align.CENTER); p.setTextSize(cell * 0.45f); c.drawText(E[deck[i]], l + (cell - dp(8)) / 2f, tp + (cell - dp(8)) * 0.68f, p);
                } else {
                    p.setColor(t.dark ? 0xFF415A77 : 0xFF778D7A); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.SERIF); p.setTextSize(cell * 0.4f);
                    c.drawText("?", l + (cell - dp(8)) / 2f, tp + (cell - dp(8)) * 0.66f, p);
                }
            }
            if (won) gameOver(c, w, h, t, "Matched!", result(), "Play again");
        }
    }

    /** Tic-tac-toe against the phone: random / block-then-random / unbeatable. */
    static final class TicTacToe implements MiniGame {
        char[] b = new char[9]; int w, h, cell, ox, oy, diff, ai; int result;   // 0 playing, 1 X wins, 2 O wins, 3 draw
        public String title() { return "Tic-Tac-Toe"; }
        public String hint() { return "You are X · tap a square"; }
        public void start(int w, int h, int d) { this.w = w; this.h = h; diff = d; for (int i = 0; i < 9; i++) b[i] = ' '; result = 0; cell = Math.min(w, h) / 4; ox = (w - cell * 3) / 2; oy = dp(50) + Math.max(0, (h - dp(50) - cell * 3) / 2); }
        int winner() {
            int[][] L = {{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
            for (int[] l : L) if (b[l[0]] != ' ' && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]]) return b[l[0]] == 'X' ? 1 : 2;
            boolean full = true; for (char c : b) if (c == ' ') full = false;
            return full ? 3 : 0;
        }
        List<Integer> empties() { List<Integer> l = new ArrayList<>(); for (int i = 0; i < 9; i++) if (b[i] == ' ') l.add(i); return l; }
        int findWinning(char who) { for (int i : empties()) { b[i] = who; int r = winner(); b[i] = ' '; if (r != 0) return i; } return -1; }
        int minimax(char turn, int depth) {
            int r = winner(); if (r == 1) return 10 - depth; if (r == 2) return depth - 10; if (r == 3) return 0;
            int best = turn == 'X' ? -100 : 100;
            for (int i : empties()) { b[i] = turn; int v = minimax(turn == 'X' ? 'O' : 'X', depth + 1); b[i] = ' '; best = turn == 'X' ? Math.max(best, v) : Math.min(best, v); }
            return best;
        }
        void aiMove() {
            List<Integer> e = empties(); if (e.isEmpty()) return;
            int win = findWinning('O'), block = findWinning('X');
            int mv;
            if (diff == 0) {
                // easy: takes an obvious win, blocks about half the time, otherwise wanders — beatable, not a punching bag
                if (win >= 0) mv = win;
                else if (block >= 0 && rnd.nextBoolean()) mv = block;
                else mv = e.get(rnd.nextInt(e.size()));
            } else if (diff == 1) {
                // medium: always wins and blocks, prefers the centre
                if (win >= 0) mv = win;
                else if (block >= 0) mv = block;
                else if (e.contains(4)) mv = 4;
                else mv = e.get(rnd.nextInt(e.size()));
            } else {
                // hard: perfect play with a 1-in-5 lapse, so a sharp player can still win
                if (rnd.nextInt(100) < 20) mv = e.get(rnd.nextInt(e.size()));
                else {
                    mv = -1; int best = 100;
                    for (int i : e) { b[i] = 'O'; int v = minimax('X', 1); b[i] = ' '; if (v < best) { best = v; mv = i; } }
                }
            }
            b[mv] = 'O'; result = winner();
        }
        public boolean touch(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            if (result != 0) { if (hitAgain(e.getX(), e.getY())) start(w, h, diff); return true; }
            int c = (int) ((e.getX() - ox) / cell), r = (int) ((e.getY() - oy) / cell);
            if (c < 0 || r < 0 || c > 2 || r > 2) return true;
            int i = r * 3 + c; if (b[i] != ' ') return true;
            b[i] = 'X'; result = winner(); if (result == 0) aiMove();
            return true;
        }
        public void step(long now) {}
        public boolean over() { return result != 0; }
        public String result() { return result == 1 ? "You win!" : result == 2 ? "Phone wins" : "Draw"; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            p.setColor(t.onSurfaceVariant); p.setStrokeWidth(dp(3)); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 1; i < 3; i++) { c.drawLine(ox + i * cell, oy + dp(6), ox + i * cell, oy + cell * 3 - dp(6), p); c.drawLine(ox + dp(6), oy + i * cell, ox + cell * 3 - dp(6), oy + i * cell, p); }
            for (int i = 0; i < 9; i++) {
                float cx = ox + (i % 3) * cell + cell / 2f, cy = oy + (i / 3) * cell + cell / 2f, r = cell * 0.28f;
                if (b[i] == 'X') { p.setColor(0xFFB07D4B); c.drawLine(cx - r, cy - r, cx + r, cy + r, p); c.drawLine(cx + r, cy - r, cx - r, cy + r, p); }
                if (b[i] == 'O') { p.setColor(0xFF415A77); p.setStyle(Paint.Style.STROKE); c.drawCircle(cx, cy, r, p); p.setStyle(Paint.Style.FILL); }
            }
            text(c, over() ? "" : "your move", dp(18), dp(28), 14, t.onSurfaceVariant, false, Paint.Align.LEFT);
            if (over()) gameOver(c, w, h, t, result(), result() == "Draw" ? "A fair fight" : null, "Play again");
        }
    }

    private GamesB() {}
}
