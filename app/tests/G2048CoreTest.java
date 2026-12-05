import com.infobus.live.logic.G2048Core;
public final class G2048CoreTest {
    public static void main(String[] a) {
        G2048Core g = new G2048Core();
        g.reset();
        int tiles = 0;
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) tiles += g.board()[r][c] != 0 ? 1 : 0;
        T.eq(tiles, 2, "a fresh board has two tiles");

        int[][] b = {{2, 2, 4, 4}, {2, 0, 2, 0}, {0, 0, 0, 0}, {0, 0, 0, 0}};
        g.setBoard(b);
        java.util.List<G2048Core.Move> moves = g.slide(1);   // right
        T.eq(g.board()[0][2], 4, "row 0: the two 2s merge into 4 at column 2");
        T.eq(g.board()[0][3], 8, "row 0: the two 4s merge into 8 at column 3");
        T.eq(g.board()[1][3], 4, "row 1: the two 2s merge into 4 at the right edge");
        T.eq(g.board()[0][0], 0, "row 0 column 0 is empty after sliding right");
        T.eq(g.score(), 16, "score is the sum of merged values");
        T.eq(moves.size(), 6, "every source tile produces one move record");
        int merged = 0;
        for (G2048Core.Move m : moves) if (m.mergedValue != 0) merged++;
        T.eq(merged, 3, "three tiles merged");
        boolean mergeTo4 = false;
        for (G2048Core.Move m : moves) if (m.value == 2 && m.tr == 0 && m.tc == 2 && m.mergedValue == 4) mergeTo4 = true;
        T.check(mergeTo4, "one of the 2s ends in column 2 as a merge to 4");
        T.check(moves.get(0).value == 4 && moves.get(0).fc == 3, "records follow movement order: the leading tile comes first");

        T.check(g.slide(1).isEmpty(), "sliding right again on a settled row records no moves");
        int[][] full = {{2, 4, 2, 4}, {4, 2, 4, 2}, {2, 4, 2, 4}, {4, 2, 4, 2}};
        g.setBoard(full);
        T.check(!g.canMove(), "a full board with no equal neighbours cannot move");
        full[3][3] = 0;
        g.setBoard(full);
        T.check(g.canMove(), "one empty cell means the board can move");
        T.done("G2048CoreTest");
    }
}
