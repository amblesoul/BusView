import java.awt.*;
import java.awt.geom.*;
import java.awt.font.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders the BusView launcher icon (navy background, cream bus front with "BUS" roof band, windshield, "VIEW" band, tyres). */
public class Logo {
    public static void main(String[] args) throws Exception {
        File out = new File(args[0]);
        out.mkdirs();
        int[] dp = {48, 72, 96, 144, 192};
        String[] names = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        for (int i = 0; i < dp.length; i++) {
            BufferedImage img = new BufferedImage(dp[i], dp[i], BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.scale(dp[i] / 108.0, dp[i] / 108.0);
            drawBackground(g, 108, 108);
            drawBus(g, 54, 54, 54, 56, 62);
            g.dispose();
            File dir = new File(out, "mipmap-" + names[i]);
            dir.mkdirs();
            ImageIO.write(img, "png", new File(dir, "ic_launcher.png"));
        }
        // adaptive foreground: 108dp canvas at xxxhdpi = 432px, transparent, artwork inside the 66dp safe zone
        BufferedImage fg = new BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = fg.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(4.0, 4.0);
        drawBus(g, 54, 54, 54, 54, 58);
        g.dispose();
        File fdir = new File(out, "drawable-xxxhdpi");
        fdir.mkdirs();
        ImageIO.write(fg, "png", new File(fdir, "ic_launcher_foreground.png"));
        System.out.println("logo rendered to " + out);
    }

    static void drawBackground(Graphics2D g, int w, int h) {
        g.setColor(new Color(0x0D1B2A));
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, 24, 24));
    }

    /** Bus front centred at (cx, cy): roof band "BUS", windshield, band "VIEW", tyres. size = overall width. */
    static void drawBus(Graphics2D g, float cx, float cy, float w, float h, float size) {
        float bodyW = size, bodyH = size * 1.08f;
        float left = cx - bodyW / 2, top = cy - bodyH / 2 - size * 0.04f, r = size * 0.14f;
        // drop shadow
        g.setColor(new Color(0, 0, 0, 60));
        g.fill(new RoundRectangle2D.Float(left + 1.5f, top + 2.5f, bodyW, bodyH, r, r));
        // body
        g.setColor(new Color(0xF4F1DE));
        g.fill(new RoundRectangle2D.Float(left, top, bodyW, bodyH, r, r));
        // windshield (navy) in the upper-middle
        float wsH = bodyH * 0.40f, wsTop = top + bodyH * 0.24f;
        g.setColor(new Color(0x0D1B2A));
        g.fill(new RoundRectangle2D.Float(left + size * 0.10f, wsTop, bodyW - size * 0.20f, wsH, r * 0.7f, r * 0.7f));
        // wiper hint
        g.setColor(new Color(0xF4F1DE, true));
        g.setStroke(new BasicStroke(size * 0.025f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(left + size * 0.18f, wsTop + wsH * 0.85f, left + size * 0.40f, wsTop + wsH * 0.35f));
        // text bands
        g.setColor(new Color(0x0D1B2A));
        drawWord(g, "BUS", left + bodyW / 2, top + bodyH * 0.125f, bodyW * 0.60f, bodyH * 0.15f);
        drawWord(g, "VIEW", left + bodyW / 2, top + bodyH * 0.80f, bodyW * 0.76f, bodyH * 0.13f);
        // headlights
        g.setColor(new Color(0xD4C4A8));
        float hlR = size * 0.045f, hlY = top + bodyH * 0.905f;
        g.fill(new Ellipse2D.Float(left + size * 0.10f, hlY, hlR * 2, hlR * 2));
        g.fill(new Ellipse2D.Float(left + bodyW - size * 0.10f - hlR * 2, hlY, hlR * 2, hlR * 2));
        // tyres
        float tw = size * 0.26f, ty = top + bodyH - tw * 0.42f;
        tyre(g, left + size * 0.22f - tw / 2, ty, tw);
        tyre(g, left + bodyW - size * 0.22f - tw / 2, ty, tw);
        // mirror
        g.setColor(new Color(0xF4F1DE));
        g.setStroke(new BasicStroke(size * 0.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(left + 1, top + bodyH * 0.30f, left - size * 0.05f, top + bodyH * 0.30f));
        g.fill(new RoundRectangle2D.Float(left - size * 0.12f, top + bodyH * 0.22f, size * 0.08f, bodyH * 0.14f, 3, 3));
    }

    static void tyre(Graphics2D g, float x, float y, float d) {
        g.setColor(new Color(0x0D1B2A));
        g.fill(new Ellipse2D.Float(x, y, d, d));
        g.setColor(new Color(0xF4F1DE));
        float h = d * 0.42f;
        g.fill(new Ellipse2D.Float(x + (d - h) / 2, y + (d - h) / 2, h, h));
    }

    // ---- mono-line wordmark (no fonts needed): letters as stroked paths in a 0.7 × 1.6 box ----
    static void drawWord(Graphics2D g, String word, float cx, float cy, float maxW, float maxH) {
        float gap = 0.30f, boxW = 0.7f;
        float totalUnits = word.length() * boxW + (word.length() - 1) * gap;
        float scale = Math.min(maxW / totalUnits, maxH / 1.6f);
        float startX = cx - totalUnits * scale / 2, topY = cy - 1.6f * scale / 2;
        g.setStroke(new BasicStroke(0.26f * scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float x = startX;
        for (char ch : word.toCharArray()) {
            Path2D.Float path = letter(ch);
            Path2D.Float placed = new Path2D.Float();
            placed.append(path, false);
            placed.transform(java.awt.geom.AffineTransform.getScaleInstance(scale, scale));
            placed.transform(java.awt.geom.AffineTransform.getTranslateInstance(x, topY));
            g.draw(placed);
            x += (boxW + gap) * scale;
        }
    }

    static Path2D.Float letter(char ch) {
        Path2D.Float p = new Path2D.Float();
        switch (ch) {
            case 'B':
                p.moveTo(0, 0); p.lineTo(0, 1.6);
                p.moveTo(0, 0); p.lineTo(0.35, 0); p.quadTo(0.72, 0.02, 0.72, 0.38); p.quadTo(0.72, 0.76, 0.35, 0.78); p.lineTo(0, 0.78);
                p.moveTo(0, 0.78); p.lineTo(0.38, 0.78); p.quadTo(0.78, 0.82, 0.78, 1.2); p.quadTo(0.78, 1.58, 0.38, 1.6); p.lineTo(0, 1.6);
                break;
            case 'U':
                p.moveTo(0, 0); p.lineTo(0, 1.1); p.quadTo(0, 1.6, 0.35, 1.6); p.quadTo(0.7, 1.6, 0.7, 1.1); p.lineTo(0.7, 0);
                break;
            case 'S':
                p.moveTo(0.7, 0.25); p.quadTo(0.62, 0.02, 0.3, 0.02); p.quadTo(0.0, 0.04, 0.0, 0.38); p.quadTo(0.0, 0.72, 0.35, 0.8); p.quadTo(0.7, 0.88, 0.7, 1.22); p.quadTo(0.7, 1.58, 0.35, 1.58); p.quadTo(0.02, 1.58, 0.0, 1.35);
                break;
            case 'V':
                p.moveTo(0, 0); p.lineTo(0.35, 1.6); p.lineTo(0.7, 0);
                break;
            case 'I':
                p.moveTo(0.35, 0); p.lineTo(0.35, 1.6);
                break;
            case 'E':
                p.moveTo(0.7, 0); p.lineTo(0, 0); p.lineTo(0, 1.6); p.lineTo(0.7, 1.6);
                p.moveTo(0, 0.8); p.lineTo(0.6, 0.8);
                break;
            case 'L':
                p.moveTo(0, 0); p.lineTo(0, 1.6); p.moveTo(0, 1.6); p.lineTo(0.55, 1.6);
                break;
            case 'W':
                p.moveTo(0, 0); p.lineTo(0.2, 1.6); p.lineTo(0.45, 0.7); p.lineTo(0.7, 1.6); p.lineTo(0.9, 0);
                break;
            default:
                p.moveTo(0, 0); p.lineTo(0.7, 1.6); p.moveTo(0.7, 0); p.lineTo(0, 1.6);
        }
        return p;
    }
}
