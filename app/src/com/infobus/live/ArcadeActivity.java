package com.infobus.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import static com.infobus.live.MiniGame.G.*;

/** The arcade hub: eleven mini games with an Easy / Medium / Hard selector. */
public final class ArcadeActivity extends Activity {
    static final String[] NAMES = {"Car Drive", "Snake", "2048", "Flappy", "Dino Run", "Minesweeper", "Sudoku", "Tic-Tac-Toe", "Pairs", "Dots & Boxes", "Bricks"};
    static final String[] ICONS = {"\uD83D\uDE97", "\uD83D\uDC0D", "\uD83D\uDD22", "\uD83D\uDC24", "\uD83E\uDD96", "\uD83D\uDCA3", "\uD83E\uDDE9", "\u2B55", "\uD83C\uDCCF", "\uD83D\uDD32", "\uD83E\uDDF1"};
    static final String[] DIFF = {"Easy", "Medium", "Hard"};

    static MiniGame make(int i) {
        switch (i) {
            case 1: return new GamesA.Snake();
            case 2: return new GamesB.G2048();
            case 3: return new GamesA.Flappy();
            case 4: return new GamesA.Dino();
            case 5: return new GamesC.Minesweeper();
            case 6: return new GamesC.Sudoku();
            case 7: return new GamesB.TicTacToe();
            case 8: return new GamesB.Pairs();
            case 9: return new GamesC.DotsAndBoxes();
            case 10: return new GamesA.Bricks();
            default: return null;
        }
    }

    int difficulty;
    TextView[] diffChips;
    boolean playing;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        difficulty = Math.max(0, Math.min(2, App.store.arcadeDifficulty()));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Theme.get().background);
        showHub();
    }

    void showHub() {
        playing = false;
        Theme t = Theme.get();
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = Ui.col(this);
        col.setPadding(Ui.dp(16), Ui.dp(18), Ui.dp(16), Ui.dp(24));
        col.addView(Ui.text(this, "Arcade", 30, Ui.SERIF, t.onSurface));
        TextView sub = Ui.text(this, "Pick a difficulty, then tap a game", 12, Ui.REGULAR, t.onSurfaceVariant);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2); slp.topMargin = Ui.dp(2); slp.bottomMargin = Ui.dp(10);
        col.addView(sub, slp);
        LinearLayout diffRow = Ui.row(this);
        diffChips = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = Ui.chip(this, DIFF[i], 0);
            Ui.selectChip(chip, i == difficulty);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    difficulty = idx; App.store.setArcadeDifficulty(idx);
                    for (int k = 0; k < 3; k++) Ui.selectChip(diffChips[k], k == idx);
                }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.rightMargin = Ui.dp(6);
            diffRow.addView(chip, cp); diffChips[i] = chip;
        }
        LinearLayout.LayoutParams drp = new LinearLayout.LayoutParams(-2, -2); drp.bottomMargin = Ui.dp(14);
        col.addView(diffRow, drp);
        for (int i = 0; i < NAMES.length; i += 2) {
            LinearLayout row = Ui.row(this);
            for (int k = 0; k < 2; k++) {
                final int idx = i + k;
                if (idx >= NAMES.length) { row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f)); continue; }
                LinearLayout card = Ui.col(this);
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                card.setPadding(Ui.dp(10), Ui.dp(14), Ui.dp(10), Ui.dp(12));
                card.setBackground(Ui.ripple(t.surface, 18, t.outline, 1f));
                card.setClipToOutline(true);
                card.addView(Ui.text(this, ICONS[idx], 30, Ui.REGULAR, t.onSurface), new LinearLayout.LayoutParams(-2, -2));
                TextView name = Ui.text(this, NAMES[idx], 13, Ui.MEDIUM, t.onSurface);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2); nlp.topMargin = Ui.dp(6);
                card.addView(name, nlp);
                TextView tap = Ui.text(this, "tap to play", 11, Ui.REGULAR, t.onSurfaceVariant);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2); tlp.topMargin = Ui.dp(2);
                card.addView(tap, tlp);
                card.setClickable(true);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { open(idx); }
                });
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (k == 1) cp.leftMargin = Ui.dp(10);
                row.addView(card, cp);
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, -2); rp.bottomMargin = Ui.dp(10);
            col.addView(row, rp);
        }
        scroll.addView(col);
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                col.setPadding(Ui.dp(16), insets.getSystemWindowInsetTop() + Ui.dp(10), Ui.dp(16), insets.getSystemWindowInsetBottom() + Ui.dp(24));
                return insets;
            }
        });
        setContentView(scroll);
    }

    void open(int i) {
        if (i == 0) { startActivity(new android.content.Intent(this, GameActivity.class)); return; }
        playing = true;
        PlayView play = new PlayView(this, make(i), difficulty);
        LiveMap live = new LiveMap(this);
        play.map = live;
        FrameLayout root = new FrameLayout(this);
        root.addView(play, new FrameLayout.LayoutParams(-1, -1));
        root.addView(live, LiveMap.params(Ui.dp(74)));
        setContentView(root);
    }

    /** Hosts one game below a small HUD (title, hint, restart, back). */
    static final class PlayView extends View {
        final MiniGame game; final int diff; int padTop, padBottom, areaTop;
        final RectF restart = new RectF(), back = new RectF();
        LiveMap map;
        long t0 = System.currentTimeMillis();

        PlayView(Context c, MiniGame g, int d) {
            super(c); game = g; diff = d; setWillNotDraw(false);
            setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                    placeMap();
                    if (getWidth() > 0) startGame();
                    return insets;
                }
            });
        }

        /** The live map sits in a reserved band right under the HUD; games keep their boards below it. */
        static final int BAND_DP = 136;

        void placeMap() {
            if (map == null) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) map.getLayoutParams();
            lp.topMargin = getPaddingTop() + Ui.dp(74);
            map.setLayoutParams(lp);
        }

        void startGame() {
            padTop = getPaddingTop(); areaTop = padTop + Ui.dp(64);
            MiniGame.G.topInsetDp = map != null ? BAND_DP : 0;
            game.start(getWidth(), getHeight() - areaTop - getPaddingBottom(), diff);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { startGame(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            Theme t = Theme.get();
            box(c, 0, 0, w, h, t.background, 0);
            // HUD
            box(c, 0, 0, w, areaTop, t.surface, 0);
            text(c, game.title(), dp(18), padTop + dp(36), 22, t.onSurface, true, Paint.Align.LEFT);
            text(c, DIFF[diff] + " · " + game.hint(), dp(18), padTop + dp(56), 11, t.onSurfaceVariant, false, Paint.Align.LEFT);
            float bs = dp(36), top = padTop + dp(16);
            back.set(w - dp(14) - bs, top, w - dp(14), top + bs);
            restart.set(back.left - dp(8) - bs, top, back.left - dp(8), top + bs);
            box(c, 0, areaTop - 1, w, areaTop, t.outlineVariant, 0);
            button(c, restart, "\u21BB", t.surfaceVariant, t.onSurface, 18);
            button(c, back, "\u2715", t.surfaceVariant, t.onSurface, 18);
            // game
            c.save(); c.translate(0, areaTop);
            game.step(System.currentTimeMillis());
            game.draw(c, t);
            c.restore();
            postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                float pad = dp(6);   // 36dp visual, 48dp touch target
                if (e.getX() >= back.left - pad && e.getX() <= back.right + pad && e.getY() >= back.top - pad && e.getY() <= back.bottom + pad) { ((Activity) getContext()).onBackPressed(); return true; }
                if (e.getX() >= restart.left - pad && e.getX() <= restart.right + pad && e.getY() >= restart.top - pad && e.getY() <= restart.bottom + pad) { game.start(getWidth(), getHeight() - areaTop - getPaddingBottom(), diff); return true; }
            }
            MotionEvent local = MotionEvent.obtain(e);
            local.offsetLocation(0, -areaTop);
            boolean handled = game.touch(local);
            local.recycle();
            return true;
        }
    }

    @Override public void onBackPressed() {
        if (!playing) { super.onBackPressed(); return; }
        showHub();
    }
}
