package kim.biryeong.semiontd.ui;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import kim.biryeong.semiontd.augment.AugmentDefinition;
import kim.biryeong.semiontd.augment.AugmentService.Button;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack.EmptySlot;
import kim.biryeong.semiontd.ui.rp.AugmentCardPack.ListAction;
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

/** The same three slots represent milestones in history and draft positions in comparison. */
public record AugmentListDialog(boolean history, List<Entry> entries, String note, List<Control> controls) {
    public record Entry(AugmentDefinition card, String summary, String hint, EmptySlot empty) {
        public static Entry vacant(EmptySlot state) {
            return new Entry(null, "", "", state);
        }
    }

    public record Control(ListAction type, Button button) {}

    public AugmentListDialog {
        entries = List.copyOf(entries);
        controls = List.copyOf(controls);
    }

    public static AugmentListDialog comparison(List<AugmentOfferDialog.Card> cards, Button back) {
        List<Entry> entries = new ArrayList<>();
        List<Control> controls = new ArrayList<>();
        var actions = List.of(ListAction.FIRST, ListAction.SECOND, ListAction.THIRD);
        for (var card : cards) {
            controls.add(new Control(actions.get(entries.size()), card.action()));
            entries.add(new Entry(card.definition(), card.summary(), card.action().description(), null));
        }
        controls.add(new Control(ListAction.RETURN, back));
        return new AugmentListDialog(false, entries, "효과에 마우스를 올려 세부 정보를 확인하세요. 선택은 되돌릴 수 없습니다.", controls);
    }

    public boolean show(ServerPlayer player) {
        var printed = AugmentCardPack.printedSummaries();
        if (printed.isEmpty() || !PolymerResourcePackUtils.hasMainPack(player) || entries.size() != 3
                || entries.stream().anyMatch(e -> e.card() != null && !printed.containsKey(e.card().id()))) {
            return false;
        }
        player.connection.send(new ClientboundShowDialogPacket(Holder.direct(dialog(printed))));
        return true;
    }

    MultiActionDialog dialog(Map<String, String> printed) {
        var body = Component.empty();
        int selected = 0;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            boolean live = entry.card() != null && !entry.summary().equals(printed.get(entry.card().id()));
            var row = AugmentCardPack.listRow(history, i, entry.card(), entry.empty(), live);
            var content = Component.empty().append(row);
            if (live) {
                var lines = AugmentLiveText.lines(entry.summary(), true);
                content.append("\n\n").append(AugmentLiveText.line(lines, 0, true))
                        .append("\n").append(AugmentLiveText.line(lines, 1, true)).append("\n\n");
            } else {
                content.append("\n".repeat(5));
            }
            if (entry.card() != null) {
                selected++;
                var hint = Component.literal(entry.card().displayName()).withColor(0xFFDC99)
                        .append(Component.literal("\n" + entry.hint()).withColor(0xEEEAE1));
                content.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(AugmentTextShader.text(hint))));
            }
            body.append(content);
        }
        body.append(AugmentTextShader.text(Component.literal(note.strip()).withColor(0xEEEAE1)));
        var common = new CommonDialogData(AugmentCardPack.listHeading(history, selected),
                Optional.of(Component.literal(history ? "증강 목록" : "상세 비교")), true, false, DialogAction.CLOSE,
                List.of(new PlainMessage(body, 316)), List.of());
        var actions = new ArrayList<ActionButton>();
        for (Control control : controls) {
            Button button = control.button();
            var tip = AugmentTextShader.text(Component.literal(button.description()));
            actions.add(new ActionButton(new CommonButtonData(AugmentCardPack.listButton(control.type()),
                    Optional.of(tip), 72), Optional.of(new StaticAction(new ClickEvent.RunCommand(button.command())))));
        }
        if (history && controls.stream().noneMatch(c -> c.type() == ListAction.RETURN)) {
            actions.add(new ActionButton(new CommonButtonData(AugmentCardPack.listButton(ListAction.CLOSE),
                    Optional.empty(), 72), Optional.empty()));
        }
        return new MultiActionDialog(common, actions, Optional.empty(), actions.size() <= 4 ? actions.size() : 3);
    }
}
