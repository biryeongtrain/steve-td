package kim.biryeong.semiontd.ui.rp;

import kim.biryeong.semiontd.augment.AugmentRarity;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** The full card spans three glyphs. Compact rows and confirmations use the same emblem on its own. */
record AugmentOfferFrame(BufferedImage card, BufferedImage medallion) {
    static final int MEDALLION_HEIGHT = 76;
    private static final Color INK = new Color(0x102335);
    private static final Color SLATE = new Color(0x1A3449);
    private static final Color EDGE = new Color(0x0D1C29);

    static AugmentOfferFrame render(AugmentRarity tier) {
        var palette = switch (tier) {
            case SILVER -> new Palette(0x738D9F, 0x9BB2C1, 0xC2D5DE, 0x93CADD);
            case GOLD -> new Palette(0xA47B45, 0xCB9F5C, 0xE5C48A, 0xEAC076);
            case PRISMATIC -> new Palette(0x8E80BB, 0xBAA6DD, 0xEAD0EA, 0x8AD5D1);
        };
        var rim = new LinearGradientPaint(12, 10, 86, 144, new float[]{0, 0.35f, 0.68f, 1},
                tier == AugmentRarity.PRISMATIC
                        ? new Color[]{palette.stone, palette.metal, new Color(0xD9A7CE), new Color(0x8ABED7)}
                        : new Color[]{palette.light, palette.metal, palette.shade, palette.metal});
        var medallion = drawMedallion(palette, rim);
        double scale = AugmentCardArt.SCALE;
        var image = new BufferedImage((int) (AugmentCardArt.WIDTH * scale),
                (int) (AugmentCardArt.HEIGHT * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            var body = polygon(5, 49, 28, 34, 70, 34, 93, 49, 93, 149, 87, 155,
                    58, 155, 49, 159, 40, 155, 11, 155, 5, 149);
            g.setPaint(new GradientPaint(0, 52, SLATE, 0, 137, INK));
            g.fill(body);
            g.setPaint(rim);
            g.draw(body);
            g.setColor(palette.metal);
            g.fill(polygon(5, 150, 5, 143, 8, 149, 16, 155, 11, 155));
            g.fill(polygon(93, 150, 93, 143, 90, 149, 82, 155, 87, 155));
            g.setColor(palette.shade);
            g.fill(polygon(44, 156, 49, 152, 54, 156, 49, 161));
            g.setColor(palette.stone);
            g.fill(polygon(46, 156, 49, 153.5, 52, 156, 49, 159));
            g.drawImage(medallion, 0, 0, AugmentCardArt.WIDTH, MEDALLION_HEIGHT, null);
        } finally {
            g.dispose();
        }
        return new AugmentOfferFrame(image, medallion);
    }

    private static BufferedImage drawMedallion(Palette palette, LinearGradientPaint rim) {
        double scale = AugmentCardArt.SCALE;
        var image = new BufferedImage((int) (AugmentCardArt.WIDTH * scale),
                (int) (MEDALLION_HEIGHT * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (int side : new int[]{1, -1}) {
                Graphics2D half = (Graphics2D) g.create();
                try {
                    if (side < 0) {
                        half.translate(AugmentCardArt.WIDTH, 0);
                        half.scale(-1, 1);
                    }
                    half.setColor(palette.shade);
                    half.fill(polygon(4, 34, 24, 51, 33, 69, 12, 62, 5, 55));
                    half.setPaint(rim);
                    half.fill(polygon(8, 20, 22, 34, 32, 65, 13, 51));
                    half.fill(polygon(4, 42, 16, 53, 30, 66, 12, 59));
                    half.setColor(INK);
                    half.fill(polygon(5, 39, 15, 51, 24, 58, 13, 52));
                } finally {
                    half.dispose();
                }
            }
            // A soft inset and two narrow strokes leave the icon as the brightest element.
            g.setColor(EDGE);
            g.fill(new Ellipse2D.Double(14, 4, 70, 70));
            g.setPaint(rim);
            g.fill(new Ellipse2D.Double(15, 5, 68, 68));
            g.setColor(INK);
            g.fill(new Ellipse2D.Double(17, 7, 64, 64));
            g.setColor(palette.shade);
            g.setStroke(new BasicStroke(0.5f));
            g.draw(new Ellipse2D.Double(18.5, 8.5, 61, 61));
            g.setColor(palette.metal);
            g.fill(polygon(38, 7, 49, 0.5, 60, 7, 49, 11));
            g.setColor(INK);
            g.fill(polygon(43, 6, 49, 1.5, 55, 6, 49, 12));
            g.setColor(palette.stone);
            g.fill(polygon(45, 6, 49, 3, 53, 6, 49, 10));
            g.setColor(palette.light);
            g.fill(polygon(45, 6, 49, 3, 49, 10));
        } finally {
            g.dispose();
        }
        return image;
    }

    private record Palette(Color shade, Color metal, Color light, Color stone) {
        Palette(int shade, int metal, int light, int stone) {
            this(new Color(shade), new Color(metal), new Color(light), new Color(stone));
        }
    }

    private static Path2D polygon(double... coordinates) {
        var path = new Path2D.Double();
        path.moveTo(coordinates[0], coordinates[1]);
        for (int i = 2; i < coordinates.length; i += 2) {
            path.lineTo(coordinates[i], coordinates[i + 1]);
        }
        path.closePath();
        return path;
    }
}
