package com.infobus.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static com.infobus.live.MiniGame.G.*;

/** Minesweeper, Sudoku and Dots & Boxes — board games. */
final class GamesC {

    /** Minesweeper: tap to reveal, long-press to flag; the first tap is always safe. */
    static final class Minesweeper implements MiniGame {
        int n, mines, cell, ox, oy, w, h, opened, flags, state;   // state 0 playing, 1 won, 2 lost
        boolean[] mine, open, flag; int[] num; boolean placed; long downAt; float downX, downY;
        public String title() { return "Minesweeper"; }
        public String hint() { return "Tap to reveal · long-press to flag"; }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; n = d == 0 ? 9 : d == 1 ? 12 : 16; mines = d == 0 ? 10 : d == 1 ? 24 : 48;
            mine = new boolean[n * n]; open = new boolean[n * n]; flag = new boolean[n * n]; num = new int[n * n];
            opened = 0; flags = 0; state = 0; placed = false;
            cell = Math.min((w - dp(16)) / n, (h - dp(50) - top()) / n); ox = (w - n * cell) / 2; oy = dp(36) + top() + Math.max(0, (h - dp(36) - top() - n * cell) / 2);
        }
        int idx(float x, float y) { int c = (int) ((x - ox) / cell), r = (int) ((y - oy) / cell); return (c < 0 || r < 0 || c >= n || r >= n) ? -1 : r * n + c; }
        List<Integer> around(int i) {
            List<Integer> l = new ArrayList<>(); int r = i / n, c = i % n;
            for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) { if (dr == 0 && dc == 0) continue; int rr = r + dr, cc = c + dc; if (rr >= 0 && cc >= 0 && rr < n && cc < n) l.add(rr * n + cc); }
            return l;
        }
        void place(int safe) {
            List<Integer> banned = around(safe); banned.add(safe);
            int placedMines = 0;
            while (placedMines < mines) { int i = rnd.nextInt(n * n); if (mine[i] || banned.contains(i)) continue; mine[i] = true; placedMines++; }
            for (int i = 0; i < n * n; i++) { int k = 0; for (int j : around(i)) if (mine[j]) k++; num[i] = k; }
            placed = true;
        }
        void reveal(int i) {
            if (i < 0 || open[i] || flag[i]) return;
            if (!placed) place(i);
            if (mine[i]) { open[i] = true; state = 2; return; }
            List<Integer> stack = new ArrayList<>(); stack.add(i);
            while (!stack.isEmpty()) {
                int k = stack.remove(stack.size() - 1);
                if (open[k] || flag[k]) continue;
                open[k] = true; opened++;
                if (num[k] == 0) for (int j : around(k)) if (!open[j] && !mine[j]) stack.add(j);
            }
            if (opened == n * n - mines) state = 1;
        }
        public boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { downAt = System.currentTimeMillis(); downX = e.getX(); downY = e.getY(); }
            if (a == MotionEvent.ACTION_UP) {
                int i = idx(e.getX(), e.getY());
                boolean still = Math.hypot(e.getX() - downX, e.getY() - downY) < dp(10);
                if (i >= 0 && state == 0) {
                    if (System.currentTimeMillis() - downAt > 450 && still && !open[i]) { flag[i] = !flag[i]; flags += flag[i] ? 1 : -1; }
                    else reveal(i);
                }
            }
            return true;
        }
        public void step(long now) {}
        public boolean over() { return state != 0; }
        public String result() { return state == 1 ? "Cleared! " + mines + " mines" : "Boom! " + opened + " safe tiles"; }
        static final int[] NC = {0xFF0D1B2A, 0xFF1A73E8, 0xFF0B8043, 0xFFC44E52, 0xFF6B2BD9, 0xFFB07D4B, 0xFF00897B, 0xFF1C1B1F, 0xFF5F6368};
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            text(c, "Mines " + (mines - flags) + "   " + (state == 1 ? "Cleared!" : state == 2 ? "Boom!" : "opened " + opened), dp(18), dp(26), 13, t.onSurfaceVariant, false, Paint.Align.LEFT);
            for (int i = 0; i < n * n; i++) {
                int r = i / n, cc = i % n; float l = ox + cc * cell, tp = oy + r * cell;
                if (open[i]) {
                    box(c, l + 1, tp + 1, l + cell - 1, tp + cell - 1, mine[i] ? 0xFFC44E52 : (t.dark ? 0xFF22314A : 0xFFFBF9F1), 3);
                    if (mine[i]) { p.setColor(0xFF0D1B2A); c.drawCircle(l + cell / 2f, tp + cell / 2f, cell * 0.28f, p); }
                    else if (num[i] > 0) { p.setColor(NC[num[i]]); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.BOLD); p.setTextSize(cell * 0.5f); Paint.FontMetrics fm = p.getFontMetrics(); c.drawText(num[i] + "", l + cell / 2f, tp + cell / 2f - (fm.ascent + fm.descent) / 2, p); }
                } else {
                    box(c, l + 1, tp + 1, l + cell - 1, tp + cell - 1, t.dark ? 0xFF2A3850 : 0xFFB8C0CC, 3);
                    if (flag[i]) { p.setColor(0xFFE8710A); p.setTypeface(Ui.MEDIUM); p.setTextSize(cell * 0.5f); p.setTextAlign(Paint.Align.CENTER); Paint.FontMetrics fm = p.getFontMetrics(); c.drawText("!", l + cell / 2f, tp + cell / 2f - (fm.ascent + fm.descent) / 2, p); }
                }
            }
            if (over()) { box(c, 0, h / 2f - dp(50), w, h / 2f + dp(50), alpha(0xFF0D1B2A, 0.85f), 0); bigText(c, state == 1 ? "Cleared!" : "Boom!", w / 2f, h / 2f, 30, 0xFFF4F1DE); text(c, "tap ↻ to play again", w / 2f, h / 2f + dp(30), 14, 0xFFD4C4A8, false, Paint.Align.CENTER); }
        }
    }

    /** Sudoku with a number pad; givens are fixed, conflicts turn red. */
    static final class Sudoku implements MiniGame {
        int[][] sol = new int[9][9], cur = new int[9][9]; boolean[][] given = new boolean[9][9];
        int w, h, cell, ox, oy, padTop, padH, sel = -1, mistakes, diff; boolean won;
        public String title() { return "Sudoku"; }
        public String hint() { return "Tap a square, then a number"; }
        void shuffleArr(int[] a, int from, int to) { for (int i = to; i > from; i--) { int j = from + rnd.nextInt(i - from + 1); int tmp = a[i]; a[i] = a[j]; a[j] = tmp; } }
        public void start(int w, int h, int d) {
            this.w = w; this.h = h; diff = d; mistakes = 0; won = false; sel = -1;
            int[] rbase = {0, 1, 2}, rband = {0, 1, 2}, cbase = {0, 1, 2}, cband = {0, 1, 2}, digits = {1, 2, 3, 4, 5, 6, 7, 8, 9};
            shuffleArr(rbase, 0, 2); shuffleArr(rband, 0, 2); shuffleArr(cbase, 0, 2); shuffleArr(cband, 0, 2); shuffleArr(digits, 0, 8);
            int[] rows = new int[9], cols = new int[9];
            for (int i = 0; i < 9; i++) { rows[i] = rband[i / 3] * 3 + rbase[i % 3]; cols[i] = cband[i / 3] * 3 + cbase[i % 3]; }
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) sol[r][c] = digits[(3 * (rows[r] % 3) + rows[r] / 3 + cols[c]) % 9];
            int blanks = d == 0 ? 30 : d == 1 ? 44 : 56;
            List<Integer> cells = new ArrayList<>(); for (int i = 0; i < 81; i++) cells.add(i); Collections.shuffle(cells, rnd);
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) { cur[r][c] = sol[r][c]; given[r][c] = true; }
            for (int i = 0; i < blanks; i++) { int k = cells.get(i); cur[k / 9][k % 9] = 0; given[k / 9][k % 9] = false; }
            cell = Math.min((w - dp(16)) / 9, (h - dp(110) - top()) / 9); ox = (w - cell * 9) / 2; padH = dp(60); padTop = h - padH - dp(10); oy = dp(36) + top() + Math.max(0, (padTop - dp(36) - top() - cell * 9) / 2);   // centre the grid between the band and the pad
        }
        boolean conflict(int r, int c) {
            int v = cur[r][c]; if (v == 0) return false;
            for (int k = 0; k < 9; k++) { if (k != c && cur[r][k] == v) return true; if (k != r && cur[k][c] == v) return true; }
            int br = r / 3 * 3, bc = c / 3 * 3;
            for (int i = br; i < br + 3; i++) for (int j = bc; j < bc + 3; j++) if ((i != r || j != c) && cur[i][j] == v) return true;
            return false;
        }
        public boolean touch(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN || won) return true;
            float x = e.getX(), y = e.getY();
            if (y >= padTop) {
                int k = (int) (x / (w / 5f)); if (k < 0 || k > 4) return true;
                int col = k % 5; int row = y < padTop + padH / 2 ? 0 : 1;
                int num = row == 0 ? col * 2 + 1 : col * 2 + 2; if (col == 4) num = row == 0 ? 9 : 0;   // ⌫ = 0
                if (sel >= 0 && !given[sel / 9][sel % 9]) {
                    cur[sel / 9][sel % 9] = num;
                    if (num != 0 && num != sol[sel / 9][sel % 9]) mistakes++;
                    boolean done = true; for (int r = 0; r < 9 && done; r++) for (int c = 0; c < 9; c++) if (cur[r][c] != sol[r][c]) { done = false; break; }
                    won = done;
                }
                return true;
            }
            int c = (int) ((x - ox) / cell), r = (int) ((y - oy) / cell);
            if (r >= 0 && c >= 0 && r < 9 && c < 9) sel = given[r][c] ? -1 : r * 9 + c;
            return true;
        }
        public void step(long now) {}
        public boolean over() { return won; }
        public String result() { return "Solved with " + mistakes + " mistakes"; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            box(c, ox - dp(4), oy - dp(4), ox + cell * 9 + dp(4), oy + cell * 9 + dp(4), t.dark ? 0xFF1B263B : 0xFFFBF9F1, 10);
            for (int r = 0; r < 9; r++) for (int cc = 0; cc < 9; cc++) {
                float l = ox + cc * cell, tp = oy + r * cell;
                if (sel == r * 9 + cc) box(c, l, tp, l + cell, tp + cell, alpha(t.primary, 0.15f), 0);
                if (conflict(r, cc)) box(c, l, tp, l + cell, tp + cell, alpha(0xFFC44E52, 0.18f), 0);
                int v = cur[r][cc];
                if (v != 0) { p.setColor(conflict(r, cc) ? 0xFFC44E52 : given[r][cc] ? t.onSurface : (t.dark ? 0xFF9FB3C8 : 0xFF415A77)); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(given[r][cc] ? Ui.MEDIUM : Ui.REGULAR); p.setTextSize(cell * 0.55f); Paint.FontMetrics fm = p.getFontMetrics(); c.drawText(v + "", l + cell / 2f, tp + cell / 2f - (fm.ascent + fm.descent) / 2, p); }
            }
            p.setColor(t.outline); p.setStrokeWidth(1);
            for (int i = 1; i < 9; i++) { if (i % 3 == 0) continue; c.drawLine(ox + i * cell, oy, ox + i * cell, oy + cell * 9, p); c.drawLine(ox, oy + i * cell, ox + cell * 9, oy + i * cell, p); }
            p.setStrokeWidth(dp(2)); p.setColor(t.onSurfaceVariant);
            for (int i = 0; i <= 9; i += 3) { c.drawLine(ox + i * cell, oy, ox + i * cell, oy + cell * 9, p); c.drawLine(ox, oy + i * cell, ox + cell * 9, oy + i * cell, p); }
            // number pad: 1 2 3 4 5 / 6 7 8 9 ⌫
            float kw = w / 5f, kh = padH / 2f;
            for (int k = 0; k < 10; k++) {
                int num = k < 5 ? k + 1 : k - 4;
                String label = k == 9 ? "⌫" : String.valueOf(k < 5 ? k * 2 + 1 : (k - 5) * 2 + 2);
                r.set(k % 5 * kw + dp(3), padTop + (k / 5) * kh + dp(3), k % 5 * kw + kw - dp(3), padTop + (k / 5 + 1) * kh - dp(3));
                button(c, r, label, t.surfaceVariant, t.onSurface, 18);
            }
            text(c, "Mistakes " + mistakes, dp(18), dp(26), 13, t.onSurfaceVariant, false, Paint.Align.LEFT);
            if (won) { box(c, 0, h / 2f - dp(50), w, h / 2f + dp(50), alpha(0xFF0D1B2A, 0.85f), 0); bigText(c, "Solved!", w / 2f, h / 2f, 30, 0xFFF4F1DE); text(c, result() + " · tap ↻ for a new puzzle", w / 2f, h / 2f + dp(30), 14, 0xFFD4C4A8, false, Paint.Align.CENTER); }
        }
    }

    /** Dots & Boxes against the phone: tap a line between two dots; closing a box scores and plays again. */
    static final class DotsAndBoxes implements MiniGame {
        int n, w, h, cell, ox, oy, scoreYou, scoreAi, diff, turn; boolean[] H, V; int[] owner; boolean over;
        public String title() { return "Dots & Boxes"; }
        public String hint() { return "Tap a line · close a box to score and go again"; }
        public void start(int w, int h, int d) { this.w = w; this.h = h; diff = d; n = d == 0 ? 4 : d == 1 ? 5 : 6; H = new boolean[n * (n - 1)]; V = new boolean[(n - 1) * n]; owner = new int[(n - 1) * (n - 1)]; for (int i = 0; i < owner.length; i++) owner[i] = -1; scoreYou = scoreAi = 0; turn = 0; over = false; cell = Math.min((w - dp(40)) / (n - 1), (h - dp(90) - top()) / (n - 1)); ox = (w - cell * (n - 1)) / 2; oy = dp(50) + top() + Math.max(0, (h - dp(50) - top() - cell * (n - 1)) / 2); }
        boolean h(int i, int j) { return H[i * (n - 1) + j]; }
        boolean v(int i, int j) { return V[i * n + j]; }
        void takeH(int i, int j, int who) { H[i * (n - 1) + j] = true; score(i, j, 0, who); }
        void takeV(int i, int j, int who) { V[i * n + j] = true; score(i, j, 1, who); }
        int boxEdges(int r, int c) { int k = 0; if (h(r, c)) k++; if (h(r + 1, c)) k++; if (v(r, c)) k++; if (v(r, c + 1)) k++; return k; }
        void score(int i, int j, int kind, int who) {
            if (kind == 0) { for (int r = Math.max(0, i - 1); r <= Math.min(n - 2, i); r++) { if (owner[r * (n - 1) + j] < 0 && boxEdges(r, j) == 4) { owner[r * (n - 1) + j] = who; if (who == 0) scoreYou++; else scoreAi++; } } }
            else { for (int c = Math.max(0, j - 1); c <= Math.min(n - 2, j); c++) { if (owner[i * (n - 1) + c] < 0 && boxEdges(i, c) == 4) { owner[i * (n - 1) + c] = who; if (who == 0) scoreYou++; else scoreAi++; } } }
            boolean all = true; for (int o : owner) if (o < 0) all = false; over = all;
        }
        boolean wouldComplete(int kind, int i, int j) {
            if (kind == 0) { for (int r = Math.max(0, i - 1); r <= Math.min(n - 2, i); r++) if (owner[r * (n - 1) + j] < 0 && boxEdges(r, j) == 3) return true; }
            else { for (int c = Math.max(0, j - 1); c <= Math.min(n - 2, j); c++) if (owner[i * (n - 1) + c] < 0 && boxEdges(i, c) == 3) return true; }
            return false;
        }
        boolean wouldOffer(int kind, int i, int j) {
            if (kind == 0) { for (int r = Math.max(0, i - 1); r <= Math.min(n - 2, i); r++) if (owner[r * (n - 1) + j] < 0 && boxEdges(r, j) == 2) return true; }
            else { for (int c = Math.max(0, j - 1); c <= Math.min(n - 2, j); c++) if (owner[i * (n - 1) + c] < 0 && boxEdges(i, c) == 2) return true; }
            return false;
        }
        void aiTurn() {
            while (turn == 1 && !over) {
                List<int[]> free = new ArrayList<>(), completing = new ArrayList<>(), safe = new ArrayList<>();
                for (int i = 0; i < n; i++) for (int j = 0; j < n - 1; j++) if (!h(i, j)) { int[] e = {0, i, j}; free.add(e); if (wouldComplete(0, i, j)) completing.add(e); else if (!wouldOffer(0, i, j)) safe.add(e); }
                for (int i = 0; i < n - 1; i++) for (int j = 0; j < n; j++) if (!v(i, j)) { int[] e = {1, i, j}; free.add(e); if (wouldComplete(1, i, j)) completing.add(e); else if (!wouldOffer(1, i, j)) safe.add(e); }
                if (free.isEmpty()) { over = true; return; }
                int[] pick;
                if (diff == 0 || (diff >= 1 && completing.isEmpty() && diff == 1 && safe.isEmpty())) pick = free.get(rnd.nextInt(free.size()));
                else if (!completing.isEmpty()) pick = completing.get(0);
                else if (diff >= 1 && !safe.isEmpty()) pick = safe.get(rnd.nextInt(safe.size()));
                else pick = free.get(rnd.nextInt(free.size()));
                int before = scoreAi;
                if (pick[0] == 0) takeH(pick[1], pick[2], 1); else takeV(pick[1], pick[2], 1);
                if (scoreAi == before) turn = 0;   // no box closed → your turn
            }
        }
        public boolean touch(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN || over || turn != 0) return true;
            float x = e.getX(), y = e.getY();
            float fx = (x - ox) / cell, fy = (y - oy) / cell;
            float dx = Math.abs(fx - Math.round(fx)), dy = Math.abs(fy - Math.round(fy));
            float thr = dp(22) / (float) cell;
            int before = scoreYou;
            if (dx < thr && dx <= dy) {                      // near a dot column → vertical line
                int col = Math.round(fx), row = (int) Math.floor(fy);
                if (col < 0 || col > n - 1 || row < 0 || row > n - 2 || v(row, col)) return true;
                takeV(row, col, 0);
            } else if (dy < thr) {                            // near a dot row → horizontal line
                int row = Math.round(fy), col = (int) Math.floor(fx);
                if (row < 0 || row > n - 1 || col < 0 || col > n - 2 || h(row, col)) return true;
                takeH(row, col, 0);
            } else return true;
            if (scoreYou == before) { turn = 1; aiTurn(); }
            return true;
        }
        public void step(long now) {}
        public boolean over() { return over; }
        public String result() { return scoreYou > scoreAi ? "You win " + scoreYou + "–" + scoreAi : scoreAi > scoreYou ? "Phone wins " + scoreAi + "–" + scoreYou : "Draw " + scoreYou; }
        public void draw(Canvas c, Theme t) {
            box(c, 0, 0, w, h, t.dark ? 0xFF16202F : 0xFFF4F1DE, 0);
            text(c, "You " + scoreYou + "   Phone " + scoreAi + "   " + (turn == 0 ? "your turn" : "phone…"), dp(18), dp(28), 13, t.onSurfaceVariant, false, Paint.Align.LEFT);
            for (int r = 0; r < n - 1; r++) for (int cc = 0; cc < n - 1; cc++) if (owner[r * (n - 1) + cc] >= 0) box(c, ox + cc * cell + dp(3), oy + r * cell + dp(3), ox + (cc + 1) * cell - dp(3), oy + (r + 1) * cell - dp(3), owner[r * (n - 1) + cc] == 0 ? alpha(0xFF415A77, 0.35f) : alpha(0xFFB07D4B, 0.35f), 4);
            p.setStrokeWidth(dp(4)); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < n; i++) for (int j = 0; j < n - 1; j++) if (h(i, j)) { p.setColor(0xFF0D1B2A); c.drawLine(ox + j * cell, oy + i * cell, ox + (j + 1) * cell, oy + i * cell, p); }
            for (int i = 0; i < n - 1; i++) for (int j = 0; j < n; j++) if (v(i, j)) { p.setColor(0xFF0D1B2A); c.drawLine(ox + j * cell, oy + i * cell, ox + j * cell, oy + (i + 1) * cell, p); }
            p.setColor(t.dark ? 0xFFF4F1DE : 0xFF0D1B2A);
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) c.drawCircle(ox + j * cell, oy + i * cell, dp(4), p);
            if (over) { box(c, 0, h / 2f - dp(50), w, h / 2f + dp(50), alpha(0xFF0D1B2A, 0.85f), 0); bigText(c, result(), w / 2f, h / 2f, 26, 0xFFF4F1DE); text(c, "tap ↻ to play again", w / 2f, h / 2f + dp(30), 14, 0xFFD4C4A8, false, Paint.Align.CENTER); }
        }
    }

    private GamesC() {}
}
