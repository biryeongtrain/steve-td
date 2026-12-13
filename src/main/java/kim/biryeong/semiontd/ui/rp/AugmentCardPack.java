package kim.biryeong.semiontd.ui.rp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentDefinition;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentService;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** Dedicated art font for Semion augment dialogs. */
public final class AugmentCardPack {
    static final Style STYLE = Style.EMPTY.withColor(0xFFFFFF).withShadowColor(0)
            .withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "augments")));
    private static final int BANNER = 0xE010, CHOICE = 0xE030, CONTROL = 0xE050, PORTRAIT = 0xE080, COPY = 0xE100;
    private static final int ICONS = 16;
    private static final int PANEL = 0xE300, BACK = 0xE320;
    private static final int JOIN = 0xE003;
    private static final int LIST_SLOT = 0xE370, LIST_CONTROL = 0xE380, LIST_ROW = 0xE400;
    private static final int LIVE_COPY = 0xE700, LIVE_EMBLEM = 0xE800, LIVE_LIST = 0xE900;

    public enum EmptySlot {
        LOCKED("미공개", "해당 라운드에 증강이 공개됩니다."),
        OFFERED("선택 대기", "카드로 돌아가 이번 증강을 선택하세요."),
        SKIPPED("건너뜀", "이번 라운드의 증강을 받지 않았습니다."),
        TIMEOUT("시간 초과", "선택 시간이 지나 증강을 받지 못했습니다.");

        final String title, description;

        EmptySlot(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    public enum ListAction {
        R5("R5 설정"), R15("R15 설정"), R25("R25 설정"),
        FIRST("1번 선택"), SECOND("2번 선택"), THIRD("3번 선택"),
        TOOL("지정 도구"), CONTRACT("인컴 계약"), RETURN("카드로"), CLOSE("닫기");

        final String label;

        ListAction(String label) {
            this.label = label;
        }
    }

    private static final int LIST_HEAD = 0xE360;

    public enum Panel {
        REROLL("세 장을 다시 뽑을까요?", "현재 카드가 같은 등급의 새 카드로 바뀝니다.", "리롤 1회를 사용합니다."),
        EMPTY("리롤을 모두 사용했습니다", "이번 경기에서는 더 뽑을 수 없습니다.", "현재 카드 중 한 장을 골라 주세요."),
        NO_POOL("바꿀 카드가 없습니다", "조건에 맞는 새 카드가 부족합니다.", "리롤 횟수는 그대로 유지됩니다."),
        SKIP("이번 증강을 건너뛸까요?", "이 라운드의 증강을 받지 않고 진행합니다.", "건너뛴 선택은 되돌릴 수 없습니다."),
        HELP("증강 도움말", "", "");

        final String title, detail, note;

        Panel(String title, String detail, String note) {
            this.title = title;
            this.detail = detail;
            this.note = note;
        }
    }

    private static final List<String> CHOICES = List.of("즉시 획득", "획득 후 지정", "방식 선택", "자동 적용", "지정 · 20%", "자동 적용 · 20%");
    private static final List<AugmentDefinition> CARDS = AugmentCatalog.definitions();
    private static final int HISTORY = PlayerAugmentState.MAX_REROLLS + 1;
    private static volatile Map<String, String> printed = Map.of();
    private final JsonArray providers = new JsonArray();
    private final AugmentCardArt art;
    private final BiConsumer<String, byte[]> sink;

    AugmentCardPack(BiConsumer<String, byte[]> sink) throws IOException, FontFormatException {
        this.sink = sink;
        art = new AugmentCardArt();
    }

    public static void init(Supplier<AugmentConfig> config) {
        PolymerResourcePackUtils.RESOURCE_PACK_AFTER_INITIAL_CREATION_EVENT.register(builder -> {
            try {
                AugmentTextShader.install(builder);
                printed = new AugmentCardPack(builder::addData).build(config.get());
            } catch (IOException | FontFormatException | RuntimeException failure) {
                printed = Map.of();
                SemionTd.LOGGER.error("Augment artwork unavailable, using text dialogs", failure);
            }
        });
    }

    public static Map<String, String> printedSummaries() {
        return printed;
    }

    private static MutableComponent glyph(int code) {
        return Component.literal(Character.toString(code)).setStyle(STYLE);
    }

    public static MutableComponent banner(AugmentRarity rarity, int milestone) {
        int base = BANNER + rarity.ordinal() * 5;
        return heading(glyph(base + AugmentCatalog.MILESTONES.indexOf(milestone)), glyph(base + 3), glyph(base + 4));
    }

    public static Component listHeading(boolean history, int selected) {
        if (!history) {
            return heading(glyph(LIST_HEAD + 3), glyph(LIST_HEAD + 1), glyph(LIST_HEAD + 8));
        }
        return heading(glyph(LIST_HEAD + 2), glyph(LIST_HEAD), glyph(LIST_HEAD + 4 + selected));
    }

    private static MutableComponent heading(Component left, Component center, Component right) {
        // Align the information badge with the client's clickable notice.
        return Component.empty().append(left).append(glyph(JOIN)).append(center).append(glyph(JOIN)).append(right)
                .append(glyph(0xE007)).append(glyph(0xE006)).append(glyph(0xE008));
    }

    public static MutableComponent listRow(boolean history, int slot, AugmentDefinition card, EmptySlot empty, boolean live) {
        var row = glyph(LIST_SLOT + (history ? 0 : 3) + slot);
        if (live) {
            int emblem = LIVE_EMBLEM + card.rarity().ordinal() * ICONS + icon(card);
            int label = LIVE_LIST + 2 * CARDS.indexOf(card);
            return row.append(glyph(JOIN)).append(glyph(emblem))
                    .append(glyph(JOIN)).append(glyph(label)).append(glyph(JOIN)).append(glyph(label + 1));
        }
        int start = LIST_ROW + 3 * (card != null ? CARDS.indexOf(card) : CARDS.size() + empty.ordinal());
        for (int i = 0; i < 3; i++) row.append(glyph(JOIN)).append(glyph(start + i));
        return row;
    }

    public static Component listButton(ListAction action) {
        return control(LIST_CONTROL + action.ordinal() - CONTROL);
    }

    public static boolean available() {
        return !printed.isEmpty();
    }

    public static Component panel(Panel panel) {
        int base = PANEL + panel.ordinal() * 3;
        return glyph(base).append(glyph(JOIN)).append(glyph(base + 1)).append(glyph(JOIN)).append(glyph(base + 2));
    }

    public static Component back() {
        return control(BACK - CONTROL);
    }

    public static Component confirm(Panel panel) {
        return control(BACK - CONTROL + (panel == Panel.SKIP ? 2 : 1));
    }

    public static List<MutableComponent> portraits(List<AugmentDefinition> cards) {
        var used = new HashSet<Integer>();
        return cards.stream().map(card -> {
            int icon = icon(card);
            // Same-family offers (e.g. three income cards) still need distinct silhouettes.
            if (!used.add(icon)) {
                for (int alt : alternatives(card)) {
                    if (used.add(alt)) {
                        icon = alt;
                        break;
                    }
                }
            }
            return glyph(PORTRAIT + card.rarity().ordinal() * ICONS + icon);
        }).toList();
    }

    public static MutableComponent description(AugmentDefinition definition, boolean live) {
        return glyph((live ? LIVE_COPY : COPY) + CARDS.indexOf(definition));
    }

    public static MutableComponent choice(AugmentDefinition card, boolean self, boolean reduced) {
        int kind = !AugmentService.modes(card.id()).isEmpty() ? 2
                : AugmentService.targetCount(card.id()) == 0 ? 0 : self ? (reduced ? 5 : 3) : (reduced ? 4 : 1);
        return glyph(CHOICE + card.rarity().ordinal() * CHOICES.size() + kind);
    }

    public static Component reroll(int left) {
        return control(left);
    }

    public static Component history(int selected) {
        return control(HISTORY + selected);
    }

    public static Component skip() {
        return control(HISTORY + 4);
    }

    public static Component help() {
        return control(HISTORY + 5);
    }

    public static Component details() {
        return control(HISTORY + 6);
    }

    // Leave one GUI unit of native focus/hover outline. Compensate for button text margins.
    private static Component control(int index) {
        return glyph(0xE001).append(glyph(CONTROL + index)).append(glyph(0xE002));
    }

    private static int[] alternatives(AugmentDefinition card) {
        return switch (card.category()) {
            case GENERAL -> new int[]{8, 6, 7};
            case TRADE_OFF -> new int[]{9, 4, 3};
            case TOWER -> new int[]{6, 5, 8};
            case GAME_CHANGER -> new int[]{11, 10, 9};
            case INCOME -> new int[]{10, 7, 9};
        };
    }

    private static int icon(AugmentDefinition card) {
        String id = card.id();
        if (id.endsWith("_cover") || id.contains("armor") || id.contains("barrier")) return 6;
        if (id.contains("bell") || id.contains("heal")) return 14;
        if (id.contains("cocoon") || id.contains("growth")) return 7;
        if (id.contains("diamonds") || id.contains("capacitor")) return 12;
        if (id.contains("production") || id.contains("factory")) return 15;
        if (id.contains("speed") || id.contains("mobilization")) return 13;
        if (id.contains("engagement") || id.contains("forecast") || id.contains("overheat")) return 9;
        if (id.contains("one_man") || id.contains("mastery")) return 10;
        if (id.contains("payload") || id.contains("independent")) return 11;
        if (id.contains("blueprint") && !card.towerAugment()) return 8;
        if (id.contains("fire") || id.contains("barrage") || id.endsWith("_assault")) return 5;
        if (card.requiredJobId() != null) {
            return switch (id.substring(id.lastIndexOf('_') + 1)) {
                case "s" -> 11;
                case "g1" -> 8;
                case "g2" -> 9;
                default -> 10;
            };
        }
        return switch (card.category()) {
            case GENERAL -> 0;
            case TRADE_OFF -> 1;
            case TOWER -> 2;
            case GAME_CHANGER -> 3;
            case INCOME -> 4;
        };
    }

    Map<String, String> build(AugmentConfig config) throws IOException {
        Map<String, String> summaries = new HashMap<>();
        for (var card : CARDS) summaries.put(card.id(), AugmentService.offerSummary(card, config));
        JsonObject spaces = new JsonObject();
        spaces.addProperty("type", "space");
        JsonObject advances = new JsonObject();
        advances.addProperty(" ", 2);
        advances.addProperty("\uE001", -2);
        advances.addProperty("\uE002", -3);
        advances.addProperty(Character.toString(JOIN), -1);
        advances.addProperty("\uE007", 10);
        advances.addProperty("\uE008", -31);
        spaces.add("advances", advances);
        providers.add(spaces);

        BufferedImage info = art.information("");
        atlas("notice", 0xE006, 1, 20, 20, 13, (g, i) -> g.drawImage(info, 0, 0, 20, 20, null));
        // The client draws its custom-screen notice last. Reskin just those three
        // dialog sprites, leaving the button, focus state, tooltip and notice screen intact.
        for (String state : List.of("", "_highlighted", "_disabled")) {
            BufferedImage badge = state.isEmpty() ? info : art.information(state);
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(badge, "png", bytes);
            sink.accept("assets/minecraft/textures/gui/sprites/dialog/warning_button" + state + ".png", bytes.toByteArray());
        }
        atlas("places", LIST_SLOT, 6, 48, 36, 7, art::slot);
        atlas("list_actions", LIST_CONTROL, ListAction.values().length, 70, 18, 12,
                (g, i) -> art.listButton(g, ListAction.values()[i]));
        atlas("list", LIST_ROW, 3 * (CARDS.size() + EmptySlot.values().length), 80, 36, 7, (g, i) -> {
            int slot = i / 3;
            if (slot < CARDS.size()) {
                var card = CARDS.get(slot);
                art.listEntry(g, i % 3, card, summaries.get(card.id()), icon(card));
            } else {
                art.emptyEntry(g, i % 3, EmptySlot.values()[slot - CARDS.size()]);
            }
        });
        atlas("headings", LIST_HEAD, 9, 88, 24, 16, (g, i) -> {
            String text = switch (i) {
                case 0 -> "증강 목록";
                case 1 -> "상세 비교";
                case 2 -> "획득 기록";
                case 3 -> "선택 후보";
                case 8 -> "3장";
                default -> "보유 " + (i - 4) + "/3";
            };
            art.banner(g, i < 2 ? 1 : i < 4 ? 0 : 3, text, AugmentRarity.GOLD);
        });
        var tiers = AugmentRarity.values();
        atlas("banner", BANNER, tiers.length * 5, 88, 24, 16, (g, i) -> {
            var rarity = tiers[i / 5];
            int part = i % 5;
            String text = switch (part) {
                case 3 -> "증강 선택";
                case 4 -> switch (rarity) {
                    case SILVER -> "실버";
                    case GOLD -> "골드";
                    case PRISMATIC -> "프리즘";
                };
                default -> "ROUND   " + (part == 0 ? "05" : AugmentCatalog.MILESTONES.get(part));
            };
            art.banner(g, Math.max(0, part - 2), text, rarity);
        });
        atlas("choice", CHOICE, tiers.length * CHOICES.size(), 98, 18, 7, (g, i) ->
                art.choice(g, tiers[i / CHOICES.size()], CHOICES.get(i % CHOICES.size())));
        atlas("actions", CONTROL, HISTORY + 7, 56, 18, 12, (g, i) -> {
            if (i < HISTORY) {
                art.button(g, "리롤 " + i + "/" + PlayerAugmentState.MAX_REROLLS, AugmentCardArt.Action.REROLL);
            } else if (i < HISTORY + 4) {
                art.button(g, "기록 " + (i - HISTORY) + "/3", AugmentCardArt.Action.HISTORY);
            } else {
                switch (i - HISTORY) {
                    case 4 -> art.button(g, "건너뛰기", AugmentCardArt.Action.SKIP);
                    case 5 -> art.button(g, "도움말", AugmentCardArt.Action.HELP);
                    case 6 -> art.button(g, "상세 비교", AugmentCardArt.Action.LIST);
                }
            }
        });
        atlas("panels", PANEL, Panel.values().length * 3, 96, 90, 7,
                (g, i) -> art.panel(g, Panel.values()[i / 3], i % 3));
        atlas("confirm", BACK, 3, 96, 18, 12, (g, i) -> {
            switch (i) {
                case 0 -> art.button(g, "카드로 돌아가기", AugmentCardArt.Action.BACK);
                case 1 -> art.button(g, "리롤 1회 사용", AugmentCardArt.Action.TAKE);
                case 2 -> art.button(g, "증강 없이 진행", AugmentCardArt.Action.CONCEDE);
            }
        });
        atlas("portraits", PORTRAIT, tiers.length * ICONS, 98, 72, 7,
                (g, i) -> art.portrait(g, tiers[i / ICONS], i % ICONS));
        atlas("cards", COPY, CARDS.size(), 98, 72, 7, (g, i) -> {
            var card = CARDS.get(i);
            art.description(g, card, summaries.get(card.id()));
        });
        // After a balance reload the match and pack can legitimately describe different values.
        // Keep the same frames and headings, leaving only the affected summaries for the dialog.
        atlas("live_cards", LIVE_COPY, CARDS.size(), 98, 72, 7,
                (g, i) -> art.description(g, CARDS.get(i), ""));
        atlas("live_emblems", LIVE_EMBLEM, tiers.length * ICONS, 48, 36, 7,
                (g, i) -> art.listEmblem(g, tiers[i / ICONS], i % ICONS));
        atlas("live_list", LIVE_LIST, 2 * CARDS.size(), 96, 36, 7,
                (g, i) -> art.listEntry(g, i % 2, CARDS.get(i / 2), "", 0));
        var letters = new JsonArray();
        var alphabet = AugmentLiveText.alphabet(art, letters);
        bitmap("live_text", alphabet, letters, 10, 7);
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        sink.accept("assets/semion-td/font/augments.json", font.toString().getBytes(StandardCharsets.UTF_8));
        return Map.copyOf(summaries);
    }

    // 26.3 glyph textures must fit 256x256. Limit each sheet to 8x8 cells.
    private void atlas(String name, int first, int count, int width, int height, int ascent,
                       BiConsumer<Graphics2D, Integer> draw) throws IOException {
        int w = (int) (width * AugmentCardArt.SCALE), h = (int) (height * AugmentCardArt.SCALE);
        for (int offset = 0; offset < count; offset += 64) {
            int size = Math.min(64, count - offset);
            int columns = Math.min(8, size), rows = Math.ceilDiv(size, columns);
            BufferedImage image = new BufferedImage(w * columns, h * rows, BufferedImage.TYPE_INT_ARGB);
            JsonArray chars = new JsonArray();
            for (int row = 0; row < rows; row++) {
                StringBuilder line = new StringBuilder();
                for (int col = 0; col < columns; col++) {
                    int cell = row * columns + col;
                    if (cell >= size) {
                        line.append('\0');
                        continue;
                    }
                    line.appendCodePoint(first + offset + cell);
                    Graphics2D g = image.createGraphics();
                    try {
                        g.translate(col * w, row * h);
                        g.clipRect(0, 0, w, h);
                        g.scale(AugmentCardArt.SCALE, AugmentCardArt.SCALE);
                        art.prepare(g);
                        // Preserve the advance of transparent card and panel slices without covering their artwork.
                        if (width == AugmentCardArt.WIDTH || first == PANEL) {
                            image.setRGB(col * w + w - 1, row * h + h / 2, 0x01000000);
                        }
                        draw.accept(g, offset + cell);
                    } finally {
                        g.dispose();
                    }
                }
                chars.add(line.toString());
            }
            bitmap(name + "_" + offset / 64, image, chars, height, ascent);
        }
    }

    private void bitmap(String name, BufferedImage image, JsonArray chars, int height, int ascent) throws IOException {
        String path = "font/augments/" + name + ".png";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        sink.accept("assets/semion-td/textures/" + path, out.toByteArray());
        JsonObject bitmap = new JsonObject();
        bitmap.addProperty("type", "bitmap");
        bitmap.addProperty("file", "semion-td:" + path);
        bitmap.addProperty("ascent", ascent);
        bitmap.addProperty("height", height);
        bitmap.add("chars", chars);
        providers.add(bitmap);
    }
}
