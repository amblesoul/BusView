import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders the GitHub social preview (1280×640): navy field, bus logo, mono-line BUSVIEW wordmark, dot. */
public final class Preview {
    public static void main(String[] a) throws Exception {
        int w = 1280, h = 640;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color navy = new Color(0x0D1B2A), navy2 = new Color(0x1B263B), cream = new Color(0xF4F1DE), sand = new Color(0xD4C4A8), sage = new Color(0x5F, 0x7A, 0x63);
        g.setPaint(new GradientPaint(0, 0, navy2, w, h, navy));
        g.fillRect(0, 0, w, h);
        g.setPaint(null);
        g.setColor(new Color(0x22, 0x31, 0x4A));
        g.fillOval(w - 320, -140, 640, 640);
        g.setColor(new Color(0x1B, 0x26, 0x3B));
        g.fillOval(w - 240, -60, 480, 480);
        // logo (192px icon) scaled, left side
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        BufferedImage logo = ImageIO.read(new File(a[0]));
        g.drawImage(logo, 110, h / 2 - 170, 340, 340, null);
        // wordmark
        drawWord(g, "BUSVIEW", 520, h / 2 - 60, 640, 110, cream);
        drawWord(g, "LIVE", 524, h / 2 + 130, 150, 44, sand);
        drawWord(g, "BUSES", 710, h / 2 + 130, 190, 44, sand);
        // gold dot echo, top-right clear of the wordmark
        g.setColor(new Color(0xD4, 0xB3, 0x6A));
        g.fill(new Ellipse2D.Float(1080, 70, 30, 30));
        ImageIO.write(img, "png", new File(a[1]));
        System.out.println("preview written");
    }

    /** Draws a word in the mono-line letter style; (x, y) is the top-left of the word block. */
    static void drawWord(Graphics2D g, String word, double x, double y, double maxW, double capH, Color color) {
        double gap = 0.42, boxW = 0.7;
        double total = word.length() * boxW + (word.length() - 1) * gap;
        double sc = Math.min(maxW / total, capH / 1.6);
        g.setColor(color);
        g.setStroke(new BasicStroke((float) (0.22 * sc), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float cx = (float) x;
        float top = (float) y;
        for (char ch : word.toCharArray()) {
            Path2D p = Logo.letter(ch);
            Path2D.Float placed = new Path2D.Float();
            placed.append(p, false);
            placed.transform(AffineTransform.getScaleInstance(sc, sc));
            placed.transform(AffineTransform.getTranslateInstance(cx, top));
            g.draw(placed);
            cx += (boxW + gap) * sc;
        }
    }
}
