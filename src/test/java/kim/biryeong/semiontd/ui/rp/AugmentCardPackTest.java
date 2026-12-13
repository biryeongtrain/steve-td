package kim.biryeong.semiontd.ui.rp;

import com.google.gson.JsonParser;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentService;
import net.minecraft.network.chat.Component;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class AugmentCardPackTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void offerAndCollectionHeadersKeepTheirBadgeWithoutBackdropTiles() {
        for (var tier : AugmentRarity.values()) {
            for (int milestone : AugmentCatalog.MILESTONES) {
                assertPlainHeading(AugmentCardPack.banner(tier, milestone));
            }
        }
        assertPlainHeading(AugmentCardPack.listHeading(false, 0));
        for (int selected = 0; selected <= AugmentCatalog.MILESTONES.size(); selected++) {
            assertPlainHeading(AugmentCardPack.listHeading(true, selected));
        }
    }

    private static void assertPlainHeading(Component header) {
        String text = header.getString();
        assertFalse(text.codePoints().anyMatch(c -> c == 0xE005 || (c >= 0xE340 && c < 0xE360)));
        assertTrue(text.contains("\uE006"), "Keep the dialog information badge");
    }

    @Test
    void tierFramesHaveMatteTrimAndAnUnbrokenReadingSurface() {
        var accents = new HashSet<Integer>();
        for (var tier : AugmentRarity.values()) {
            var art = AugmentOfferFrame.render(tier);
            var frame = art.card();
            assertEquals(0, art.medallion().getRGB(15, 178) >>> 24, "No clipped card border in compact views");
            assertEquals(245, frame.getWidth());
            assertEquals(405, frame.getHeight());
            assertEquals(0, frame.getRGB(0, 0) >>> 24);
            int center = frame.getWidth() / 2;
            accents.add(frame.getRGB(center, 15));
            // Text and numbers may shine. The supporting trim should never reach white.
            int brightest = 0;
            for (int y = 0; y < frame.getHeight(); y++) {
                for (int x = 0; x < frame.getWidth(); x++) {
                    int pixel = frame.getRGB(x, y);
                    if (pixel >>> 24 == 255) {
                        brightest = Math.max(brightest, brightness(pixel));
                    }
                }
            }
            assertTrue(brightest > 150 && brightest < 230, tier + " peak " + brightest);
            // Span the seams between the portrait, description and action glyphs.
            for (int y = 178; y < 375; y++) {
                int pixel = frame.getRGB(center, y);
                assertEquals(255, pixel >>> 24);
                if (y >= 190) assertTrue(brightness(pixel) < 64, tier + " reading surface at " + y);
            }
        }
        assertEquals(AugmentRarity.values().length, accents.size());
    }

    private static int brightness(int pixel) {
        return ((pixel >> 16 & 255) + 2 * (pixel >> 8 & 255) + (pixel & 255)) / 4;
    }

    @Test
    void onlyRerollPanelsLetTheBoardShowThrough() throws Exception {
        var art = new AugmentCardArt();
        for (var panel : AugmentCardPack.Panel.values()) {
            var image = new BufferedImage(288, 90, BufferedImage.TYPE_INT_ARGB);
            var g = image.createGraphics();
            try {
                art.prepare(g);
                art.panel(g, panel, 0);
            } finally {
                g.dispose();
            }
            int expected = switch (panel) {
                case REROLL, EMPTY, NO_POOL -> 0;
                case SKIP, HELP -> 255;
            };
            for (int x : new int[]{5, 144, 282}) {
                assertEquals(expected, image.getRGB(x, 3) >>> 24, panel.name());
                assertEquals(expected, image.getRGB(x, 86) >>> 24, panel.name());
            }
        }
    }

    @Test
    void defaultSummariesFitAndEveryGlyphExists() throws Exception {
        var image = new BufferedImage(245, 180, BufferedImage.TYPE_INT_ARGB);
        var art = new AugmentCardArt();
        var g = image.createGraphics();
        g.scale(2.5, 2.5);
        art.prepare(g);
        var problems = new ArrayList<String>();
        try (var input = getClass().getResourceAsStream("/semiontd/augment-ui/cards.ttf")) {
            g.setFont(Font.createFont(Font.TRUETYPE_FONT, input).deriveFont(AugmentCardArt.BODY_SIZE));
            for (var card : AugmentCatalog.definitions()) {
                String summary = AugmentService.offerSummary(card, AugmentConfig.defaults());
                var rows = AugmentCardArt.wrap(g, summary);
                assertEquals(-1, g.getFont().canDisplayUpTo(card.displayName() + summary), card.id());
                if (rows.getLast().endsWith("…")) problems.add(card.id() + rows);
            }
        } finally {
            g.dispose();
        }
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test
    void liveSummaryFitsTheSameSpaceOnOffersAndLists() {
        var problems = new ArrayList<String>();
        for (var card : AugmentCatalog.definitions()) {
            String text = AugmentService.offerSummary(card, AugmentConfig.defaults());
            for (boolean list : new boolean[]{false, true}) {
                var lines = AugmentLiveText.lines(text, list);
                assertTrue(lines.size() <= (list ? 2 : 5));
                for (var line : lines) {
                    assertTrue(AugmentLiveText.width(line) <= (list ? 191 : 84), line);
                }
                if (lines.getLast().endsWith("…")) problems.add(card.id() + " list=" + list + " " + lines);
            }
        }
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test
    void polymerSheetsAreValidAndUseConfiguredValues() throws Exception {
        var json = AugmentConfig.defaults().toJson();
        json.getAsJsonObject("parameters").getAsJsonObject("semiontd:job_undead_towers_g2")
                .addProperty("damageBonus", 0.42);
        var files = new HashMap<String, byte[]>();
        var descriptions = new AugmentCardPack(files::put).build(AugmentConfig.fromJson(json));
        assertEquals(AugmentCatalog.definitions().size(), descriptions.size());
        assertTrue(descriptions.get("semiontd:job_undead_towers_g2").contains("+42%"));
        var font = JsonParser.parseString(new String(files.get("assets/semion-td/font/augments.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        var glyphs = new HashSet<Integer>();
        for (String suffix : java.util.List.of("", "_disabled", "_highlighted")) {
            assertTrue(files.containsKey("assets/minecraft/textures/gui/sprites/dialog/warning_button" + suffix + ".png"));
        }
        assertFalse(files.containsKey("assets/semion-td/textures/font/augments/observatory.png"));
        assertFalse(font.toString().contains("observatory"));
        for (var provider : font.getAsJsonArray("providers")) {
            var bitmap = provider.getAsJsonObject();
            if (!bitmap.has("file")) continue;
            String path = bitmap.get("file").getAsString().replace("semion-td:", "assets/semion-td/textures/");
            var texture = ImageIO.read(new ByteArrayInputStream(files.get(path)));
            var rows = bitmap.getAsJsonArray("chars");
            int columns = rows.get(0).getAsString().length();
            assertTrue(texture.getWidth() / columns <= 256);
            assertTrue(texture.getHeight() / rows.size() <= 256);
            if (path.endsWith("/panels_0.png")) {
                int w = texture.getWidth() / columns;
                int h = texture.getHeight() / rows.size();
                for (int i = 0; i < AugmentCardPack.Panel.values().length * 3; i++) {
                    int right = (i % columns + 1) * w - 1;
                    int middle = i / columns * h + h / 2;
                    assertNotEquals(0, texture.getRGB(right, middle) >>> 24, "Panel slice width " + i);
                }
            }
            for (var row : rows) {
                assertEquals(columns, row.getAsString().length());
                row.getAsString().codePoints().filter(c -> c != 0).forEach(c -> assertTrue(glyphs.add(c)));
            }
        }
        for (var card : AugmentCatalog.definitions()) {
            for (boolean live : new boolean[]{false, true}) {
                AugmentCardPack.listRow(true, 0, card, null, live).getString().codePoints()
                        .filter(code -> code != 0xE003).forEach(code -> assertTrue(glyphs.contains(code), card.id()));
                assertTrue(glyphs.contains(AugmentCardPack.description(card, live).getString().codePointAt(0)));
            }
            descriptions.get(card.id()).codePoints().filter(c -> c != ' ')
                    .forEach(c -> assertTrue(glyphs.contains(c), card.id() + " " + Character.toString(c)));
            for (var glyph : java.util.List.of(AugmentCardPack.portraits(java.util.List.of(card)).getFirst(),
                    AugmentCardPack.choice(card, false, false))) {
                assertTrue(glyphs.contains(glyph.getString().codePointAt(0)), card.id());
            }
        }
        var same = AugmentCatalog.definitions().getFirst();
        assertEquals(3, AugmentCardPack.portraits(java.util.List.of(same, same, same)).stream()
                .map(g -> g.getString()).distinct().count());
    }
}
