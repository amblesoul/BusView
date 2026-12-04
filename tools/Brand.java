import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Builds every brand asset from the BusView artwork: launcher icons (all densities), the adaptive-icon
 * background, the in-app logo, and the website logo/favicon. Usage: java Brand <source.png> <app/res> <site>
 */
public class Brand {
    // crop around the bus in the source (zoomed in so "BUS" / "VIEW" and the body read clearly)
    static final int CROP_X = 305, CROP_Y = 320, CROP = 1000;

    public static void main(String[] args) throws Exception {
        BufferedImage src = ImageIO.read(new File(args[0]));
        File res = new File(args[1]);
        File site = new File(args[2]);
        site.mkdirs();
        BufferedImage crop = src.getSubimage(CROP_X, CROP_Y, CROP, CROP);

        BufferedImage wide = src.getSubimage(200, 220, 1200, 1200);   // whole bus with its text, less zoomed
        int[] dp = {48, 72, 96, 144, 192};
        String[] names = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        for (int i = 0; i < dp.length; i++) {
            File dir = new File(res, "mipmap-" + names[i]);
            dir.mkdirs();
            ImageIO.write(rounded(scale(wide, dp[i]), dp[i] * 0.24), "png", new File(dir, "ic_launcher.png"));
        }
        // adaptive icon: the artwork as the full-bleed background layer (108dp @xxxhdpi = 432px), transparent foreground
        File fdir = new File(res, "drawable-xxxhdpi");
        fdir.mkdirs();
        ImageIO.write(scale(src, 432), "png", new File(fdir, "ic_launcher_image.png"));   // full artwork: the launcher mask keeps the whole bus in view
        BufferedImage empty = new BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB);
        ImageIO.write(empty, "png", new File(fdir, "ic_launcher_foreground.png"));
        // in-app logo (header mark + About sheet)
        ImageIO.write(rounded(scale(crop, 192), 192 * 0.26), "png", new File(fdir, "logo.png"));

        // website + README
        ImageIO.write(rounded(scale(crop, 512), 512 * 0.22), "png", new File(site, "logo.png"));
        ImageIO.write(rounded(scale(crop, 180), 180 * 0.22), "png", new File(site, "apple-touch-icon.png"));
        ImageIO.write(scale(crop, 64), "png", new File(site, "favicon.png"));
        ImageIO.write(scale(crop, 640), "png", new File(site, "social-card.png"));
        System.out.println("brand assets written");
    }

    static BufferedImage scale(BufferedImage in, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(in, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    /** Applies a rounded-rectangle alpha mask. */
    static BufferedImage rounded(BufferedImage in, double radius) {
        int w = in.getWidth(), h = in.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setClip(new RoundRectangle2D.Double(0, 0, w, h, radius * 2, radius * 2));
        g.drawImage(in, 0, 0, null);
        g.dispose();
        return out;
    }
}
