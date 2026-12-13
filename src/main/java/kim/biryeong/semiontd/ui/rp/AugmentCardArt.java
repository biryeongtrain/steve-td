package kim.biryeong.semiontd.ui.rp;

import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentDefinition;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentService;
import kim.biryeong.semiontd.augment.PlayerAugmentState;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.regex.Pattern;

/** Rendered at pack creation, with all coordinates expressed in Minecraft GUI units. */
final class AugmentCardArt {
    static final Color OBSIDIAN = new Color(0x061325);
    static final Color SURFACE = new Color(0x102538);
    static final Color SECONDARY = new Color(0x0B1C2C);
    static final Color TITLE = new Color(0xFFF6E5);
    static final Color BODY = new Color(0xEEEAE1);
    static final Color MUTED = new Color(0xCEC6B9);
    static final Color ACTION = new Color(0xEAC484);
    static final Color VALUE = new Color(0xFFDC99);
    static final Color CAUTION = new Color(0xFFAA93);
    private static final Color HAIRLINE = new Color(0x786951);
    static final Pattern VALUE_TOKEN = Pattern.compile("[+×-]?[0-9]+(?:[./][0-9]+)?%?");
    static final int WIDTH = 98, HEIGHT = 162;
    static final double SCALE = 2.5;
    static final float BODY_SIZE = 7.9f;
    private static final double TEXT_WIDTH = 78;
    private final EnumMap<AugmentRarity, AugmentOfferFrame> frames = new EnumMap<>(AugmentRarity.class);
    private final BufferedImage sheet;
    private final Font sans;
    private final Font serif;

    AugmentCardArt() throws IOException, FontFormatException {
        try (var font = asset("cards.ttf"); var heading = asset("titles.ttf"); var art = asset("sigils.png")) {
            sans = Font.createFont(Font.TRUETYPE_FONT, font);
            serif = Font.createFont(Font.TRUETYPE_FONT, heading);
            sheet = ImageIO.read(art);
            for (var tier : AugmentRarity.values()) {
                frames.put(tier, AugmentOfferFrame.render(tier));
            }
        }
    }

    private static InputStream asset(String name) throws IOException {
        InputStream stream = AugmentCardArt.class.getResourceAsStream("/semiontd/augment-ui/" + name);
        if (stream == null) throw new IOException("Missing augment resource " + name);
        return stream;
    }

    static Color accent(AugmentRarity rarity) {
        return switch (rarity) {
            case SILVER -> new Color(0xCCDFEC);
            case GOLD -> new Color(0xF7CA78);
            case PRISMATIC -> new Color(0xDFC0FF);
        };
    }

    void prepare(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setStroke(new BasicStroke(0.5f));
    }

    private static void label(Graphics2D g, Font face, String text, double x, double y, float size,
                              double max, Color color) {
        Font font = face.deriveFont(size);
        double width = font.getStringBounds(text, g.getFontRenderContext()).getWidth();
        if (width > max) font = font.deriveFont((float) (size * max / width));
        g.setFont(font);
        g.setColor(color);
        var ink = font.createGlyphVector(g.getFontRenderContext(), text).getVisualBounds();
        g.drawString(text, (float) (x - ink.getCenterX()), (float) (y - ink.getCenterY()));
    }

    // Align the edge of the same frame across the three glyphs, including page breaks.
    private void base(Graphics2D g, AugmentRarity tier, int offset) {
        g.drawImage(frames.get(tier).card(), 0, -offset, WIDTH, HEIGHT, null);
    }

    void portrait(Graphics2D g, AugmentRarity rarity, int icon) {
        base(g, rarity, 0);
        sigil(g, rarity, icon);
    }

    private void emblem(Graphics2D g, AugmentRarity rarity, int icon) {
        g.drawImage(frames.get(rarity).medallion(), 0, 0, WIDTH, AugmentOfferFrame.MEDALLION_HEIGHT, null);
        sigil(g, rarity, icon);
    }

    private void sigil(Graphics2D g, AugmentRarity rarity, int icon) {
        Color light = switch (rarity) {
            case SILVER -> new Color(0x83C7FF);
            case GOLD -> new Color(0xFFBB32);
            case PRISMATIC -> new Color(0xC87BFF);
        };
        g.setPaint(new RadialGradientPaint(49, 40, 27, new float[]{0, 0.58f, 1},
                new Color[]{alpha(light, 58), alpha(light, 25), alpha(light, 0)}));
        g.fillOval(22, 13, 54, 54);
        int sx = sheet.getWidth() * (icon % 4) / 4, sy = sheet.getHeight() * (icon / 4) / 4;
        int w = sheet.getWidth() / 4;
        var mark = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < w; y++) {
            for (int x = 0; x < w; x++) {
                int coverage = sheet.getRGB(sx + x, sy + y) >> 8 & 255;
                if (coverage < 32) continue;
                float shift = (float) (0.5 + 0.5 * Math.sin(7.0 * (x + y * 1.3) / w));
                int color = switch (rarity) {
                    case SILVER -> Color.HSBtoRGB(0.56f, 0.08f + 0.22f * y / w, 1f);
                    case GOLD -> Color.HSBtoRGB(0.108f + 0.032f * shift, 0.32f + 0.54f * y / w, 1f);
                    case PRISMATIC -> Color.HSBtoRGB(0.49f + 0.38f * shift, 0.36f * shift + 0.09f, 1f);
                };
                mark.setRGB(x, y, coverage << 24 | color & 0xFFFFFF);
            }
        }
        g.drawImage(mark, 25, 16, 48, 48, null);
    }

    private static Color alpha(Color c, int opacity) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), opacity);
    }

    private static void glint(Graphics2D g, double x, double y, double radius) {
        var path = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double r = i % 2 == 0 ? radius : radius * 0.26;
            if (i == 0) path.moveTo(x + r, y);
            else path.lineTo(x + Math.cos(a) * r, y + Math.sin(a) * r * 1.3);
        }
        path.closePath();
        g.fill(path);
    }

    void description(Graphics2D g, AugmentDefinition card, String summary) {
        base(g, card.rarity(), 72);
        label(g, serif, card.displayName(), 49, 11, 11.6f, TEXT_WIDTH, TITLE);
        g.setColor(HAIRLINE);
        g.draw(new Line2D.Double(22, 21, 45, 21));
        g.draw(new Line2D.Double(53, 21, 76, 21));
        g.setColor(accent(card.rarity()));
        glint(g, 49, 21, 2.1);
        if (summary.isEmpty()) return;
        g.setFont(sans.deriveFont(BODY_SIZE));
        List<String> rows = wrap(g, summary);
        float step = rows.size() >= 5 ? 9.1f : 10.6f;
        float baseline = 48 - (rows.size() - 1) * step / 2;
        for (String row : rows) {
            float left = (float) (49 - width(g, row) / 2);
            int index = 0;
            var numbers = VALUE_TOKEN.matcher(row);
            while (numbers.find()) {
                g.setColor(BODY);
                g.drawString(row.substring(index, numbers.start()), left + (float) width(g, row.substring(0, index)), baseline);
                g.setColor(VALUE);
                g.drawString(numbers.group(), left + (float) width(g, row.substring(0, numbers.start())), baseline);
                index = numbers.end();
            }
            g.setColor(BODY);
            g.drawString(row.substring(index), left + (float) width(g, row.substring(0, index)), baseline);
            baseline += step;
        }
    }

    private static double width(Graphics2D g, String text) {
        return g.getFont().getStringBounds(text, g.getFontRenderContext()).getWidth();
    }

    static List<String> wrap(Graphics2D g, String text) {
        return wrap(text, TEXT_WIDTH, 5, s -> width(g, s));
    }

    static List<String> wrap(String text, double limit, int maxRows, ToDoubleFunction<String> width) {
        List<String> rows = new ArrayList<>();
        String rest = text.strip();
        while (!rest.isEmpty()) {
            int end = 1, space = -1;
            while (end <= rest.length() && width.applyAsDouble(rest.substring(0, end)) <= limit) {
                if (rest.charAt(end - 1) == ' ') space = end;
                end++;
            }
            if (end > rest.length()) {
                rows.add(rest);
                break;
            }
            if (rows.size() == maxRows - 1) {
                while (end > 1 && width.applyAsDouble(rest.substring(0, end - 1) + "…") > limit) end--;
                rows.add(rest.substring(0, end - 1).stripTrailing() + "…");
                break;
            }
            int cut = space > 0 ? space : Math.max(end - 1, 1);
            rows.add(rest.substring(0, cut).stripTrailing());
            rest = rest.substring(cut).stripLeading();
        }
        // Keep a single trailing word from dangling, without splitting a value from its unit.
        if (rows.size() >= 2) {
            int last = rows.size() - 1;
            String prev = rows.get(last - 1);
            int cut = prev.lastIndexOf(' ');
            if (cut > 0 && width.applyAsDouble(rows.get(last)) < 38) {
                String moved = prev.substring(cut + 1) + " " + rows.get(last);
                if (width.applyAsDouble(moved) <= limit && width.applyAsDouble(moved) < width.applyAsDouble(prev)) {
                    rows.set(last - 1, prev.substring(0, cut));
                    rows.set(last, moved);
                }
            }
        }
        return rows;
    }

    BufferedImage information(String state) {
        var badge = new BufferedImage(72, 72, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = badge.createGraphics();
        try {
            g.scale(3, 3);
            prepare(g);
            boolean highlighted = state.equals("_highlighted");
            boolean disabled = state.equals("_disabled");
            g.setColor(highlighted ? TITLE : HAIRLINE);
            g.drawOval(1, 1, 22, 22);
            Color top = disabled ? SECONDARY : new Color(highlighted ? 0x10AAB4 : 0x08606C);
            g.setPaint(new GradientPaint(0, 3, top, 0, 20, OBSIDIAN));
            g.fillOval(3, 3, 18, 18);
            g.setColor(disabled ? MUTED : ACTION);
            g.setStroke(new BasicStroke(1));
            g.drawOval(3, 3, 18, 18);
            glint(g, 12, 2.8, 2.1);
            label(g, serif, "i", 12, 12.3, 13.5f, 9, TITLE);
            return badge;
        } finally {
            g.dispose();
        }
    }

    void slot(Graphics2D g, int slot) {
        g.setColor(SURFACE);
        g.fillRect(0, 0, 48, 36);
        g.setColor(HAIRLINE);
        g.drawLine(47, 6, 47, 30);
        label(g, serif, slot < 3 ? "R" + AugmentCatalog.MILESTONES.get(slot) : "0" + (slot - 2),
                24, 18, 13, 39, VALUE);
    }

    private static void band(Graphics2D g, int part) {
        g.translate(-80 * part, 0);
        g.setColor(OBSIDIAN);
        g.fillRect(0, 0, 240, 36);
        g.setColor(HAIRLINE);
        g.drawLine(0, 0, 240, 0);
        g.drawLine(0, 35, 240, 35);
    }

    void emptyEntry(Graphics2D g, int part, AugmentCardPack.EmptySlot empty) {
        band(g, part);
        g.setColor(HAIRLINE);
        g.drawPolygon(new int[]{12, 23, 34, 23}, new int[]{18, 7, 18, 29}, 4);
        glint(g, 23, 18, 3.5);
        boolean pending = empty == AugmentCardPack.EmptySlot.OFFERED;
        label(g, serif, empty.title, 74, 18, 9.6f, 55, pending ? VALUE : MUTED);
        label(g, sans, empty.description, 166, 18, 7.3f, 131, pending ? TITLE : MUTED);
    }

    void listEmblem(Graphics2D g, AugmentRarity rarity, int icon) {
        band(g, 0);
        Graphics2D miniature = (Graphics2D) g.create();
        try {
            miniature.translate(4, 3.5);
            miniature.scale(0.39, 0.39);
            emblem(miniature, rarity, icon);
        } finally {
            miniature.dispose();
        }
    }

    void listEntry(Graphics2D g, int part, AugmentDefinition card, String summary, int icon) {
        if (summary.isEmpty()) {
            // The first 48 units come from a shared emblem. Two 96-unit slices complete the row.
            g.translate(-48 - 96 * part, 0);
            band(g, 0);
        } else if (part == 0) {
            listEmblem(g, card.rarity(), icon);
        } else {
            band(g, part);
        }
        boolean compact = summary.isEmpty() || sans.deriveFont(7.6f).getStringBounds(summary, g.getFontRenderContext()).getWidth() > 181;
        int center = compact ? 8 : 11;
        label(g, serif, card.displayName(), 93, center, 10.2f, 91, TITLE);
        String tier = switch (card.rarity()) {
            case SILVER -> "실버";
            case GOLD -> "골드";
            case PRISMATIC -> "프리즘";
        };
        String type = card.requiredJobId() != null ? "직업 전용" : switch (card.category()) {
            case GENERAL -> "범용";
            case TRADE_OFF -> "대가형";
            case TOWER -> "전용 타워";
            case GAME_CHANGER -> "게임 체인저";
            case INCOME -> "인컴";
        };
        label(g, sans, tier + "  ·  " + type, 187, center, 7.8f, 82, accent(card.rarity()));
        if (summary.isEmpty()) return;
        if (compact) {
            int split = summary.length() / 2;
            int before = summary.lastIndexOf(' ', split), after = summary.indexOf(' ', split);
            if (before > 0 && (after < 0 || split - before <= after - split)) split = before;
            else if (after > 0) split = after;
            label(g, sans, summary.substring(0, split).strip(), 137, 19, 7.5f, 182, BODY);
            label(g, sans, summary.substring(split).strip(), 137, 28, 7.5f, 182, BODY);
        } else {
            label(g, sans, summary, 137, 25, 7.6f, 182, BODY);
        }
    }

    Font bodyFont() {
        return sans.deriveFont(BODY_SIZE);
    }

    void listButton(Graphics2D g, AugmentCardPack.ListAction action) {
        boolean pick = switch (action) {
            case FIRST, SECOND, THIRD -> true;
            default -> false;
        };
        g.setColor(pick ? new Color(0x462F13) : SURFACE);
        g.fillRect(0, 0, 70, 18);
        g.setColor(pick ? ACTION : HAIRLINE);
        g.drawRect(0, 0, 70, 18);
        label(g, sans, action.label, 35, 9, 8.6f, 60, pick ? VALUE : BODY);
    }

    void banner(Graphics2D g, int part, String text, AugmentRarity rarity) {
        // Keep even transparent header cells at the same text advance.
        g.setColor(new Color(0x01000000, true));
        g.fillRect(0, 0, 88, 24);
        if (part == 1) {
            g.setColor(HAIRLINE);
            g.drawLine(0, 12, 17, 12);
            label(g, serif, text, 59, 12, 15, 75, TITLE);
            return;
        }
        Color color = part == 0 ? MUTED : accent(rarity);
        g.setColor(HAIRLINE);
        if (part == 0) g.drawLine(80, 12, 88, 12);
        else g.drawLine(12, 12, 36, 12);
        if (part == 2) {
            // The cut of the crystal, as well as its colour and name, signals rarity.
            g.setColor(color);
            g.translate(46, 12);
            int points = 4 + rarity.ordinal() * 2;
            Path2D cut = new Path2D.Double();
            for (int i = 0; i < points; i++) {
                double angle = 2 * Math.PI * i / points;
                double x = 4 * Math.sin(angle), y = 5 * Math.cos(angle);
                if (i == 0) cut.moveTo(x, y);
                else cut.lineTo(x, y);
            }
            cut.closePath();
            g.fill(cut);
            g.setColor(OBSIDIAN);
            g.drawLine(0, -4, 1, 0);
            g.drawLine(1, 0, 0, 4);
            g.drawLine(1, 0, 4, -1);
            g.translate(-46, -12);
        }
        label(g, sans, text, part == 2 ? 68 : part == 0 ? 44 : 62, 12, 9.8f, part == 0 ? 59 : 43, color);
    }

    void choice(Graphics2D g, AugmentRarity rarity, String text) {
        base(g, rarity, 144);
        label(g, sans, text, 49, 4, 6.9f, 62, accent(rarity));
    }

    void panel(Graphics2D g, AugmentCardPack.Panel panel, int part) {
        g.translate(-part * 96, 0);
        if (panel == AugmentCardPack.Panel.SKIP || panel == AugmentCardPack.Panel.HELP) {
            g.setColor(OBSIDIAN);
            g.fillRect(0, 0, 288, 90);
        }
        if (panel == AugmentCardPack.Panel.HELP) {
            guideLine(g, 17, "선택", "5 · 15 · 25라운드에 같은 등급 세 장 중 하나를 고릅니다.",
                    "등급은 모두 같고 후보는 개인별로 다릅니다. 전용 타워는 경기당 한 장입니다.");
            guideLine(g, 45, "획득", "선택은 취소할 수 없습니다. 지정형은 획득 후 도구로 타워를 고르세요.",
                    "리롤은 경기당 " + PlayerAugmentState.MAX_REROLLS
                            + "회입니다. 후보가 부족하면 다이아·인컴·생산 보너스가 나옵니다.");
            guideLine(g, 73, "시간", "시간이 끝나면 무작위로 획득합니다. Esc로 닫고 /증강으로 다시 여세요.",
                    "선택 " + AugmentService.PREPARE_TICKS / 20
                            + "초간 에메랄드 자동 생산이 멈춥니다. 이후 일반 준비 25초에 재개됩니다.");
            return;
        }
        Graphics2D medallion = (Graphics2D) g.create();
        try {
            medallion.translate(2, 8);
            emblem(medallion, AugmentRarity.GOLD, panel == AugmentCardPack.Panel.SKIP ? 1 : 9);
        } finally {
            medallion.dispose();
        }
        label(g, serif, panel.title, 189, 26, 12.5f, 179, TITLE);
        label(g, sans, panel.detail, 189, 47, 8.6f, 179, BODY);
        label(g, sans, panel.note, 189, 63, 8.6f, 179, panel == AugmentCardPack.Panel.SKIP ? CAUTION : VALUE);
    }

    private void guideLine(Graphics2D g, int y, String heading, String line, String note) {
        label(g, serif, heading, 21, y, 10, 32, VALUE);
        label(g, sans, line, 161, y - 5, 8.5f, 235, BODY);
        label(g, sans, note, 161, y + 6, 7.7f, 235, MUTED);
    }

    enum Action { TAKE, REROLL, HISTORY, SKIP, BACK, CONCEDE, HELP, LIST }

    void button(Graphics2D g, String text, Action action) {
        boolean primary = action == Action.TAKE || action == Action.REROLL;
        boolean wide = action == Action.BACK || action == Action.TAKE || action == Action.CONCEDE;
        int width = wide ? 96 : 56;
        Color label = primary ? VALUE : action == Action.CONCEDE ? CAUTION : BODY;
        g.setPaint(new GradientPaint(0, 0, primary ? new Color(0x654413) : SURFACE,
                0, 17, primary ? new Color(0x32200E) : SECONDARY));
        g.fillRect(0, 0, width, 18);
        g.setColor(primary ? ACTION : HAIRLINE);
        g.drawRect(0, 0, width, 18);
        label(g, sans, text, width / 2 + 6, 9, wide ? 8.6f : 7.6f, width - 17, label);
        g.setColor(label);
        g.setStroke(new BasicStroke(1, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.translate(wide ? 15 : 8, 9);
        switch (action) {
            case HELP -> label(g, serif, "?", 0, 0, 10, 8, VALUE);
            case LIST -> {
                for (int y = -3; y <= 3; y += 3) g.drawLine(-3, y, 3, y);
            }
            case TAKE -> g.drawPolyline(new int[]{-3, -1, 4}, new int[]{0, 3, -3}, 3);
            case REROLL -> {
                g.draw(new Arc2D.Double(-4, -4, 8, 8, 25, 300, Arc2D.OPEN));
                g.drawPolyline(new int[]{3, 4, 1}, new int[]{-5, -2, -2}, 3);
            }
            case HISTORY -> {
                g.drawOval(-4, -4, 8, 8);
                g.drawPolyline(new int[]{0, 0, 2}, new int[]{-2, 0, 1}, 3);
            }
            case SKIP, CONCEDE -> {
                g.drawPolyline(new int[]{-3, 1, -3}, new int[]{-3, 0, 3}, 3);
                g.drawLine(3, -3, 3, 3);
            }
            case BACK -> {
                g.drawLine(-4, 0, 4, 0);
                g.drawPolyline(new int[]{-1, -4, -1}, new int[]{-3, 0, 3}, 3);
            }
        }
    }
}
