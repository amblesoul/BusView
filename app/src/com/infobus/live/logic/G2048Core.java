package com.infobus.live.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pure 2048 rules: board, slide with per-tile move records (for animation), spawn, can-move. No Android imports. */
public final class G2048Core {
    /** One tile's journey during a slide. mergedValue 0 = plain move, otherwise the value this tile merged into. */
    public static final class Move {
        public int fr, fc, tr, tc, value, mergedValue;
        Move(int fr, int fc, int tr, int tc, int value, int mergedValue) { this.fr = fr; this.fc = fc; this.tr = tr; this.tc = tc; this.value = value; this.mergedValue = mergedValue; }
        @Override public String toString() { return value + "@(" + fr + "," + fc + ")->(" + tr + "," + tc + ")" + (mergedValue != 0 ? " merge " + mergedValue : ""); }
    }

    private final int[][] b = new int[4][4];
    private int score;
    private Random rnd = new Random();

    public int[][] board() { return b; }
    public int score() { return score; }
    public void setRandom(Random r) { rnd = r; }

    public void reset() {
        for (int[] row : b) java.util.Arrays.fill(row, 0);
        score = 0;
        spawn();
        spawn();
    }

    /** Test hook: copy a board and reset the score. */
    public void setBoard(int[][] src) {
        for (int r = 0; r < 4; r++) System.arraycopy(src[r], 0, b[r], 0, 4);
        score = 0;
    }

    /** dir 0 up, 1 right, 2 down, 3 left. Returns the move records; empty when nothing moved. */
    public List<Move> slide(int dir) {
        List<Move> moves = new ArrayList<>();
        for (int line = 0; line < 4; line++) {
            // collect the source cells of this line in movement order
            int[] vals = new int[4], sr = new int[4], sc = new int[4];
            int n = 0;
            for (int i = 0; i < 4; i++) {
                int r = rowOf(dir, line, i), c = colOf(dir, line, i);
                if (b[r][c] != 0) { vals[n] = b[r][c]; sr[n] = r; sc[n] = c; n++; }
            }
            // merge equal neighbours (each tile merges once) and assign destinations from the far end
            int[] out = new int[4], mergeInto = new int[4];
            int m = 0;
            for (int j = 0; j < n; j++) {
                if (j + 1 < n && vals[j] == vals[j + 1]) {
                    out[m] = vals[j] * 2; mergeInto[m] = -1;
                    score += vals[j] * 2;
                    moves.add(new Move(sr[j], sc[j], rowOf(dir, line, m), colOf(dir, line, m), vals[j], 0));
                    moves.add(new Move(sr[j + 1], sc[j + 1], rowOf(dir, line, m), colOf(dir, line, m), vals[j + 1], vals[j] * 2));
                    j++;
                } else {
                    out[m] = vals[j]; mergeInto[m] = -1;
                    moves.add(new Move(sr[j], sc[j], rowOf(dir, line, m), colOf(dir, line, m), vals[j], 0));
                }
                m++;
            }
            // write the line back and detect whether anything changed
            for (int i = 0; i < 4; i++) {
                int r = rowOf(dir, line, i), c = colOf(dir, line, i);
                int v = i < m ? out[i] : 0;
                b[r][c] = v;
            }
        }
        // keep every source tile's record (a tile that stays put may still pop as part of a merge);
        // an entirely settled board returns no records at all
        boolean changed = false;
        for (Move mv : moves) if (mv.fr != mv.tr || mv.fc != mv.tc) { changed = true; break; }
        return changed ? moves : new ArrayList<Move>();
    }

    private static int rowOf(int dir, int line, int i) { return dir == 0 ? i : dir == 2 ? 3 - i : line; }
    private static int colOf(int dir, int line, int i) { return dir == 1 ? 3 - i : dir == 3 ? i : line; }

    public void spawn() {
        List<Integer> empty = new ArrayList<>();
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) if (b[r][c] == 0) empty.add(r * 4 + c);
        if (empty.isEmpty()) return;
        int k = empty.get(rnd.nextInt(empty.size()));
        b[k / 4][k % 4] = rnd.nextInt(10) < 9 ? 2 : 4;
    }

    public boolean canMove() {
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) {
            if (b[r][c] == 0) return true;
            if (c < 3 && b[r][c] == b[r][c + 1]) return true;
            if (r < 3 && b[r][c] == b[r + 1][c]) return true;
        }
        return false;
    }
}
