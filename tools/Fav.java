import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import javax.imageio.ImageIO;

/**
 * Renders the amblesoul.com favicon set in the site's own identity: near-black tile, cream "A",
 * gold italic-feel "S", and the small gold dot from the SOUL wordmark.
 * Usage: java Fav <outDir>  → favicon.ico, favicon-48.png, favicon-180.png, website_icon.png (96)
 */
public final class Fav {
    static final Color BG = new Color(0x121110);
    static final Color CREAM = new Color(0xF2EFE6);
    static final Color GOLD = new Color(0xD4B36A);

    public static void main(String[] a) throws Exception {
        File out = new File(a[0]);
        out.mkdirs();

        BufferedImage i48 = render(48);
        BufferedImage i180 = render(180);
        ImageIO.write(i48, "png", new File(out, "favicon-48.png"));
        ImageIO.write(i180, "png", new File(out, "apple-touch-icon.png"));
        ImageIO.write(render(96), "png", new File(out, "website_icon.png"));

        // real .ico container with two embedded PNGs (32 + 48)
        BufferedImage i32 = render(32);
        byte[] p32 = toPng(i32), p48 = toPng(i48);
        byte[][] imgs = {p32, p48};
        int[] sizes = {32, 48};
        ByteArrayOutputStream ic = new ByteArrayOutputStream();
        write16(ic, 0); write16(ic, 1); write16(ic, imgs.length);
        int off = 6 + 16 * imgs.length;
        for (int k = 0; k < imgs.length; k++) {
            ic.write(sizes[k] == 256 ? 0 : sizes[k]);
            ic.write(sizes[k] == 256 ? 0 : sizes[k]);
            ic.write(0); ic.write(0);
            write16(ic, 1); write16(ic, 32);
            write32(ic, imgs[k].length); write32(ic, off);
            off += imgs[k].length;
        }
        for (byte[] img : imgs) ic.write(img);
        try (OutputStream o = new FileOutputStream(new File(out, "favicon.ico"))) { ic.writeTo(o); }
        System.out.println("favicons written to " + out);
    }

    static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double s = size / 48.0;
        float r = (float) (10 * s);
        RoundRectangle2D.Float tile = new RoundRectangle2D.Float(0, 0, size, size, r, r);
        // tile background with a subtle vertical gradient
        g.setPaint(new GradientPaint(0, 0, new Color(0x181613), 0, size, BG));
        g.fill(tile);
        g.setClip(tile);
        // a gold "S" centred (the site is SOUL) with its signature cream dot, top-right
        drawLetter(g, 'S', size * 0.42 - size * 0.275, size * 0.54 - size * 0.275, size * 0.55, GOLD);
        g.setColor(CREAM);
        float dot = (float) (2.6 * s);
        g.fill(new Ellipse2D.Float((float) (size * 0.74), (float) (size * 0.12), dot, dot));
        g.dispose();
        return img;
    }

    /** Draws a mono-line letter using the shared path definitions, centred in a box of the given width/height. */
    static void drawLetter(Graphics2D g, char ch, double x, double y, double size, Color color) {
        Path2D.Float p = Logo.letter(ch);
        Rectangle2D b = p.getBounds2D();
        double sc = Math.min(size / b.getWidth(), size / b.getHeight());
        double tx = x + size / 2.0 - (b.getCenterX()) * sc;
        double ty = y + size / 2.0 - (b.getCenterY()) * sc;
        Path2D.Float placed = new Path2D.Float();
        placed.append(p, false);
        placed.transform(AffineTransform.getScaleInstance(sc, sc));
        placed.transform(AffineTransform.getTranslateInstance(tx, ty));
        g.setColor(color);
        g.setStroke(new BasicStroke((float) (0.26 * sc), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(placed);
    }

    static byte[] toPng(BufferedImage img) throws Exception {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        ImageIO.write(img, "png", b);
        return b.toByteArray();
    }
    static void write16(OutputStream o, int v) throws Exception { o.write(v & 255); o.write((v >> 8) & 255); }
    static void write32(OutputStream o, int v) throws Exception { write16(o, v); write16(o, v >> 16); }
}
