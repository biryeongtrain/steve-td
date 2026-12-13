package kim.biryeong.semiontd.ui;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentDefinition;
import kim.biryeong.semiontd.augment.AugmentService.Button;
import kim.biryeong.semiontd.augment.PlayerAugmentState.Offer;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack;
import kim.biryeong.semiontd.ui.rp.AugmentLiveText;
import kim.biryeong.semiontd.ui.rp.AugmentTextShader;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Stacked artwork is a direct mouse target. Detailed comparison also exposes native keyboard controls. */
public record AugmentOfferDialog(int milestone, int selected, int rerolls, List<Card> cards,
                                 Button reroll, Button history, Button help, Button skip, Button details) {
    public record Card(AugmentDefinition definition, String summary, boolean self, boolean reduced, Button action) {}

    public AugmentOfferDialog {
        cards = List.copyOf(cards);
    }

    public boolean show(ServerPlayer player) {
        var printed = AugmentCardPack.printedSummaries();
        if (!PolymerResourcePackUtils.hasMainPack(player) || !AugmentCatalog.MILESTONES.contains(milestone)
                || cards.size() != 3 || cards.stream().anyMatch(c -> !printed.containsKey(c.definition().id()))) {
            return false;
        }
        player.connection.send(new ClientboundShowDialogPacket(Holder.direct(dialog(printed))));
        return true;
    }

    public static boolean showPanel(ServerPlayer player, Offer offer, AugmentCardPack.Panel panel,
                                    Optional<Button> confirm, Button back) {
        if (offer == null || !PolymerResourcePackUtils.hasMainPack(player) || !AugmentCardPack.available()) return false;
        var title = AugmentCardPack.banner(offer.rarity(), offer.milestoneRound());
        var body = Component.empty().append(AugmentCardPack.panel(panel)).append("\n".repeat(9)).append(" ");
        var common = new CommonDialogData(title, Optional.empty(), true, false, DialogAction.CLOSE,
                List.of(new PlainMessage(body, 308)), List.of());
        List<ActionButton> actions = new ArrayList<>();
        confirm.ifPresent(button -> actions.add(action(AugmentCardPack.confirm(panel), button, Component.literal(button.label()), 98)));
        actions.add(action(AugmentCardPack.back(), back, Component.literal(back.label()), 98));
        var dialog = new MultiActionDialog(common, actions, Optional.empty(), actions.size());
        player.connection.send(new ClientboundShowDialogPacket(Holder.direct(dialog)));
        return true;
    }

    MultiActionDialog dialog(Map<String, String> printed) {
        var definitions = cards.stream().map(Card::definition).toList();
        var title = AugmentCardPack.banner(definitions.getFirst().rarity(), milestone);
        var art = AugmentCardPack.portraits(definitions);
        var portraits = Component.empty();
        var descriptions = Component.empty();
        var choices = Component.empty();
        var summaries = new ArrayList<List<String>>();
        for (int i = 0; i < cards.size(); i++) {
            var option = cards.get(i);
            var definition = option.definition();
            var pick = new ClickEvent.RunCommand(option.action().command());
            var tooltip = Component.literal(definition.displayName()).withColor(0xFFE2A5)
                    .append(Component.literal("\n" + option.action().description()).withColor(0xEEEAE1));
            portraits.append(art.get(i).withStyle(style -> style.withClickEvent(pick)));
            boolean live = !option.summary().equals(printed.get(definition.id()));
            summaries.add(live ? AugmentLiveText.lines(option.summary(), false) : List.of());
            descriptions.append(AugmentCardPack.description(definition, live).withStyle(style -> style.withClickEvent(pick)));
            choices.append(AugmentCardPack.choice(definition, option.self(), option.reduced())
                    .withStyle(style -> style.withClickEvent(pick)
                            .withHoverEvent(new HoverEvent.ShowText(AugmentTextShader.text(tooltip)))));
        }
        // Native text lines are 9 units tall. Each part owns its complete click region.
        var body = Component.empty().append(portraits).append("\n".repeat(8)).append(descriptions);
        if (summaries.stream().allMatch(List::isEmpty)) {
            body.append("\n".repeat(8));
        } else {
            body.append("\n".repeat(3));
            for (int row = 0; row < AugmentLiveText.CARD_LINES; row++) {
                for (int i = 0; i < cards.size(); i++) {
                    var pick = new ClickEvent.RunCommand(cards.get(i).action().command());
                    body.append(AugmentLiveText.line(summaries.get(i), row, false)
                            .withStyle(style -> style.withClickEvent(pick)));
                }
                body.append("\n");
            }
        }
        body.append(choices).append("\n ");
        var common = new CommonDialogData(title, Optional.of(Component.literal("R" + milestone + " 증강 선택")),
                true, false, DialogAction.CLOSE, List.of(new PlainMessage(body, 316)), List.of());
        var actions = List.of(
                control(AugmentCardPack.history(selected), history, "획득한 증강과 지정 상태를 확인합니다."),
                control(AugmentCardPack.details(), details, "효과를 자세히 비교하고 키보드로 선택합니다."),
                control(AugmentCardPack.reroll(rerolls), reroll, rerolls == 0
                        ? "이번 경기의 리롤을 모두 사용했습니다." : "같은 등급의 카드 3장을 다시 뽑습니다. 확인 시 1회 소모됩니다."),
                control(AugmentCardPack.help(), help, "증강 도움말 열기 · Esc로 닫기 · /증강으로 다시 열기"),
                control(AugmentCardPack.skip(), skip, "이번 증강을 포기합니다. 확인 후에는 되돌릴 수 없습니다."));
        return new MultiActionDialog(common, actions, Optional.empty(), actions.size());
    }

    private static ActionButton control(Component label, Button button, String hint) {
        return action(label, button, Component.literal(hint), 58);
    }

    private static ActionButton action(Component label, Button button, Component hint, int width) {
        return new ActionButton(new CommonButtonData(label, Optional.of(AugmentTextShader.text(hint)), width),
                Optional.of(new StaticAction(new ClickEvent.RunCommand(button.command()))));
    }
}
