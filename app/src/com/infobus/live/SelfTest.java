package com.infobus.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import java.util.Random;

/**
 * Headless self-test (not reachable from the UI): plays every arcade game at every difficulty with random input and
 * renders each frame to a software canvas. Run from a shell:
 *   CLASSPATH=<path to base.apk> app_process /system/bin com.infobus.live.SelfTest
 */
public final class SelfTest {
    public static void main(String[] args) {
        int failures = 0;
        try {
            android.os.Looper.prepareMainLooper();
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("systemMain").invoke(null);
            Context sys = (Context) at.getMethod("getSystemContext").invoke(thread);
            App.ctx = sys.createPackageContext("com.infobus.live", Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            App.store = new Store(App.ctx);
            Theme.init(App.ctx);
        } catch (Throwable t) {
            System.out.println("SETUP FAILED: " + t);
            Throwable c = t; while (c.getCause() != null) c = c.getCause();
            System.out.println("CAUSE: " + c);
            for (StackTraceElement el : c.getStackTrace()) System.out.println("      at " + el);
            System.exit(2);
        }
        boolean draw = System.getenv("BUSVIEW_HEADLESS") == null;   // the font-less shell runtime cannot draw text
        Canvas canvas = draw ? new Canvas(Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888)) : null;
        Random rnd = new Random(7);
        int w = 1080, h = 1900;
        for (int g = 1; g < ArcadeActivity.NAMES.length; g++) {
            for (int d = 0; d < 3; d++) {
                String name = ArcadeActivity.NAMES[g] + "/" + ArcadeActivity.DIFF[d];
                try {
                    MiniGame game = ArcadeActivity.make(g);
                    game.start(w, h, d);
                    long now = SystemClock.uptimeMillis();
                    for (int f = 0; f < 400; f++) {
                        now += 20;
                        game.step(now);
                        if (f % 3 == 0) {
                            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
                            int action = rnd.nextInt(10) < 6 ? MotionEvent.ACTION_DOWN : rnd.nextBoolean() ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_UP;
                            MotionEvent e = MotionEvent.obtain(now, now, action, x, y, 0);
                            game.touch(e);
                            e.recycle();
                        }
                        if (draw && f % 7 == 0) game.draw(canvas, Theme.get());
                    }
                    // also a swipe for gesture games
                    MiniGame game2 = ArcadeActivity.make(g);
                    game2.start(w, h, d);
                    long t = SystemClock.uptimeMillis();
                    MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 500, 900, 0); game2.touch(down); down.recycle();
                    MotionEvent up = MotionEvent.obtain(t + 100, t + 100, MotionEvent.ACTION_UP, 300, 900, 0); game2.touch(up); up.recycle();
                    if (draw) game2.draw(canvas, Theme.get());
                    System.out.println("ok   " + name + (game.over() ? "  (over: " + game.result() + ")" : ""));
                } catch (Throwable t) {
                    failures++;
                    Throwable c = t; while (c.getCause() != null) c = c.getCause();
                    System.out.println("FAIL " + name + ": " + t + "  cause: " + c);
                    for (StackTraceElement el : c.getStackTrace()) if (el.getClassName().startsWith("com.infobus")) { System.out.println("      at " + el); break; }
                }
            }
        }
        // Sudoku generator validity
        try {
            for (int d = 0; d < 3; d++) {
                GamesC.Sudoku s = new GamesC.Sudoku();
                s.start(w, h, d);
                int blanks = 0;
                for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (!s.given[r][c]) blanks++;
                boolean valid = true;
                for (int i = 0; i < 9 && valid; i++) {
                    boolean[] row = new boolean[10], col = new boolean[10], box = new boolean[10];
                    for (int j = 0; j < 9; j++) {
                        int rv = s.sol[i][j], cv = s.sol[j][i], bv = s.sol[(i / 3) * 3 + j / 3][(i % 3) * 3 + j % 3];
                        if (row[rv] || col[cv] || box[bv]) valid = false;
                        row[rv] = col[cv] = box[bv] = true;
                    }
                }
                if (!valid) { failures++; System.out.println("FAIL Sudoku generator invalid at " + ArcadeActivity.DIFF[d]); }
                else System.out.println("ok   Sudoku generator " + ArcadeActivity.DIFF[d] + " (" + blanks + " blanks)");
            }
        } catch (Throwable t) { failures++; System.out.println("FAIL Sudoku generator: " + t); }
        System.out.println(failures == 0 ? "ALL PASSED" : (failures + " FAILURE(S)"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
