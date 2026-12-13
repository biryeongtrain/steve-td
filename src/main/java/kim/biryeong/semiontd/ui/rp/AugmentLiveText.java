package kim.biryeong.semiontd.ui.rp;

import com.google.gson.JsonArray;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

/** Typesets changed summaries on top of unprinted cards. All rasterization happens at pack build time. */
public final class AugmentLiveText {
    private AugmentLiveText() {}

    public static final int CARD_LINES = 5;
    private static final int SCALE = 3;
    private static final int CELL = 10 * SCALE;
    private static final int COLUMNS = 32;

    private static int advance(char c) {
        return switch (c) {
            case ' ' -> 2;
            case '.', ',', ':', '·', '/', '(', ')', '-' -> 3;
            case '+', '×', '%' -> 6;
            default -> c < 128 ? 5 : 8;
        };
    }

    static BufferedImage alphabet(AugmentCardArt art, JsonArray chars) {
        var font = art.bodyFont();
        var letters = new StringBuilder();
        for (char c = '!'; c < '\uE000'; c++) {
            if (!Character.isWhitespace(c) && font.canDisplay(c)) letters.append(c);
        }
        while (letters.length() % COLUMNS != 0) letters.append('\0');
        int rows = letters.length() / COLUMNS;
        var image = new BufferedImage(COLUMNS * CELL, rows * CELL, BufferedImage.TYPE_INT_ARGB);
        for (int row = 0; row < rows; row++) {
            chars.add(letters.substring(row * COLUMNS, (row + 1) * COLUMNS));
        }
        for (int index = 0; index < letters.length(); index++) {
            char c = letters.charAt(index);
            if (c == 0) continue;
            int x = index % COLUMNS * CELL, y = index / COLUMNS * CELL;
            // The bitmap provider adds one GUI unit after the last non-transparent pixel.
            int pixels = (advance(c) - 1) * SCALE;
            var g = image.createGraphics();
            try {
                art.prepare(g);
                g.translate(x, y);
                g.clipRect(0, 0, pixels, CELL);
                g.scale(SCALE, SCALE);
                var letter = font.createGlyphVector(g.getFontRenderContext(), String.valueOf(c));
                var ink = letter.getVisualBounds();
                g.scale(Math.min(1, (advance(c) - 1) / ink.getWidth()), 1);
                g.setColor(Color.WHITE);
                g.drawGlyphVector(letter, (float) -ink.getX(), 7.5f);
            } finally {
                g.dispose();
            }
            image.setRGB(x + pixels - 1, y, 0x01FFFFFF);
        }
        return image;
    }

    static int width(String text) {
        int result = 0;
        for (int i = 0; i < text.length(); i++) result += advance(text.charAt(i));
        return result;
    }

    public static List<String> lines(String text, boolean list) {
        return AugmentCardArt.wrap(text, list ? 191 : 84, list ? 2 : CARD_LINES, AugmentLiveText::width);
    }

    /** Preserve column positions, including when only the middle card needs live text. */
    public static MutableComponent line(List<String> lines, int index, boolean list) {
        int offset = list ? 0 : (CARD_LINES - lines.size()) / 2;
        int row = index - offset;
        String content = row < 0 || row >= lines.size() ? "" : lines.get(row);
        int length = width(content);
        int left = (list ? 185 : 49) - length / 2;
        int right = (list ? 289 : 99) - length - left;
        var result = Component.empty().append(SemionUiFont.space(left));
        var numbers = AugmentCardArt.VALUE_TOKEN.matcher(content);
        int start = 0;
        while (numbers.find()) {
            append(result, content.substring(start, numbers.start()), AugmentCardArt.BODY);
            append(result, numbers.group(), AugmentCardArt.VALUE);
            start = numbers.end();
        }
        append(result, content.substring(start), AugmentCardArt.BODY);
        return result.append(SemionUiFont.space(right));
    }

    private static void append(MutableComponent result, String text, Color color) {
        if (!text.isEmpty()) {
            result.append(Component.literal(text).setStyle(AugmentCardPack.STYLE.withColor(color.getRGB() & 0xFFFFFF)));
        }
    }
}
