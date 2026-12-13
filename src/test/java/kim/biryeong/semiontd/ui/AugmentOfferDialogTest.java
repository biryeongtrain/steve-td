package kim.biryeong.semiontd.ui;

import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentService.Button;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack.EmptySlot;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack.ListAction;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class AugmentOfferDialogTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Button button(String route) {
        return new Button(route, "/semiontd augment session token " + route, "상세 효과 " + route);
    }

    @Test
    void eachVisibleColumnAndItsActionKeepTheOriginalSlotRevisionAndSession() {
        var options = IntStream.range(0, 3).mapToObj(slot -> new AugmentOfferDialog.Card(
                AugmentCatalog.definitions().get(slot), "효과", false, false,
                button("draft 21 " + slot + " request" + slot))).toList();
        var dialog = new AugmentOfferDialog(5, 0, 5, options, button("ui reroll"), button("ui history"),
                button("ui help"), button("ui skip"), button("ui details")).dialog(printed(options));
        assertEquals(5, dialog.columns());
        assertTrue(dialog.common().canCloseWithEscape());
        assertTrue(dialog.exitAction().isEmpty());
        var body = (PlainMessage) dialog.common().body().getFirst();
        assertEquals(18, body.contents().getString().split("\\n", -1).length);
        for (int row : new int[]{0, 2, 4}) {
            var glyphs = body.contents().getSiblings().get(row).getSiblings();
            assertEquals(3, glyphs.size());
            for (int slot = 0; slot < 3; slot++) {
                var style = glyphs.get(slot).getStyle();
                assertEquals(options.get(slot).action().command(), ((ClickEvent.RunCommand) style.getClickEvent()).command());
                assertEquals(0, style.getShadowColor());
                assertEquals(row == 4, style.getHoverEvent() != null);
            }
        }
        var commands = dialog.actions().stream().map(action -> (StaticAction) action.action().orElseThrow())
                .map(action -> ((ClickEvent.RunCommand) action.value()).command()).toList();
        assertEquals(List.of(button("ui history").command(), button("ui details").command(),
                button("ui reroll").command(), button("ui help").command(), button("ui skip").command()), commands);
    }

    private static Map<String, String> printed(List<AugmentOfferDialog.Card> cards) {
        return cards.stream().collect(Collectors.toMap(c -> c.definition().id(), AugmentOfferDialog.Card::summary));
    }

    @Test
    void rerollWithOneChangedRewardKeepsCardLayoutLiveValuesAndScopedActions() {
        var ids = List.of("beneficial_effect_1", "reserve_diamonds_silver", "reserve_income_silver");
        var options = IntStream.range(0, 3).mapToObj(slot -> new AugmentOfferDialog.Card(
                AugmentCatalog.find(ids.get(slot)).orElseThrow(), slot == 1 ? "즉시 다이아 +79" : "효과", false, false,
                button("draft 22 " + slot + " request" + slot))).toList();
        var pack = printed(options);
        pack.put(options.get(1).definition().id(), "즉시 다이아 +60");
        var dialog = new AugmentOfferDialog(5, 0, 4, options, button("ui reroll"), button("ui history"),
                button("ui help"), button("ui skip"), button("ui details")).dialog(pack);
        assertEquals(5, dialog.columns());
        assertEquals(AugmentCardPack.reroll(4).getString(), dialog.actions().get(2).button().label().getString());
        var body = ((PlainMessage) dialog.common().body().getFirst()).contents();
        assertEquals(18, body.getString().split("\\n", -1).length);
        assertTrue(body.getString().contains("즉시 다이아 +79"));
        var parts = body.getSiblings();
        for (int slot = 0; slot < 3; slot++) {
            var card = options.get(slot);
            assertEquals(AugmentCardPack.description(card.definition(), slot == 1).getString(),
                    parts.get(2).getSiblings().get(slot).getString());
            for (int row = 0; row < 5; row++) {
                var line = parts.get(4 + row * 4 + slot);
                assertEquals(card.action().command(), ((ClickEvent.RunCommand) line.getStyle().getClickEvent()).command());
            }
        }
        var comparison = AugmentListDialog.comparison(options, button("ui offer back"));
        var history = new AugmentListDialog(true, comparison.entries(), "", List.of());
        for (var list : List.of(comparison, history)) {
            var rows = ((PlainMessage) list.dialog(pack).common().body().getFirst()).contents();
            assertTrue(rows.getString().contains("즉시 다이아 +79"));
            assertFalse(rows.getString().contains(AugmentCardPack.listRow(list.history(), 1,
                    options.get(1).definition(), null, false).getString()));
        }
    }

    @Test
    void historyIncludesVacantRoundsAndTheSameScopedControlAfterSkipping() {
        var entries = List.of(AugmentListDialog.Entry.vacant(EmptySlot.SKIPPED),
                AugmentListDialog.Entry.vacant(EmptySlot.OFFERED), AugmentListDialog.Entry.vacant(EmptySlot.LOCKED));
        var history = new AugmentListDialog(true, entries, "승급권 1",
                List.of(new AugmentListDialog.Control(ListAction.RETURN, button("ui offer back")))).dialog(Map.of());
        var body = (PlainMessage) history.common().body().getFirst();
        assertTrue(body.contents().getString().endsWith("승급권 1"));
        assertEquals(1, history.actions().size());
        var action = (StaticAction) history.actions().getFirst().action().orElseThrow();
        assertEquals(button("ui offer back").command(), ((ClickEvent.RunCommand) action.value()).command());
        var end = new AugmentListDialog(true, entries, "", List.of()).dialog(Map.of());
        assertTrue(end.actions().getFirst().action().isEmpty());
    }

    @Test
    void comparisonButtonsPreserveAllThreeScopedRequests() {
        var options = IntStream.range(0, 3).mapToObj(slot -> new AugmentOfferDialog.Card(
                AugmentCatalog.definitions().get(slot), "효과", false, false,
                button("draft 19 " + slot + " request" + slot))).toList();
        var dialog = AugmentListDialog.comparison(options, button("ui offer back")).dialog(printed(options));
        assertEquals(4, dialog.columns());
        for (int i = 0; i < 3; i++) {
            var action = (StaticAction) dialog.actions().get(i).action().orElseThrow();
            assertEquals(options.get(i).action().command(), ((ClickEvent.RunCommand) action.value()).command());
        }
    }
}
