package kim.biryeong.semiontd.augment;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** One reusable item; ownership and targets live in PlayerAugmentState, never in client item data. */
public final class AugmentTargetTool {
    private static final String MARKER = "semiontd_augment_target_tool";

    private AugmentTargetTool() {}

    public static boolean isTool(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return stack.is(Items.STICK) && data != null && data.copyTag().getBooleanOr(MARKER, false);
    }

    public static boolean grant(ServerPlayer online, PlayerAugmentState state, PlayerLane lane) {
        var selection = state.targetToolSelection().orElse(null);
        if (selection == null) {return false;}
        int slot = -1;
        for (int index = 0; index < online.getInventory().getContainerSize(); index++) {
            ItemStack existing = online.getInventory().getItem(index);
            if (!isTool(existing)) {continue;}
            if (slot < 0) {slot = index;} else {online.getInventory().setItem(index, ItemStack.EMPTY);}
        }
        if (slot < 0) {slot = online.getInventory().getFreeSlot();}
        if (slot < 0) {return false;}
        ItemStack item = new ItemStack(Items.STICK);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putBoolean(MARKER, true));
        String name = AugmentCatalog.find(selection.augmentId()).orElseThrow().displayName();
        item.set(DataComponents.CUSTOM_NAME, Component.literal("증강 지정 · " + name).withStyle(ChatFormatting.AQUA));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal(targetLabel(selection, lane)));
        lore.add(Component.literal(switch (AugmentService.shortId(selection.augmentId())) {
            case AugmentService.MIRROR -> "일반 병정을 눌러 뒤집고 다시 눌러 되돌립니다.";
            case "job_animal_adv_towers_p" -> "동물을 누르면 그 종류 전체가 선택됩니다.";
            case "job_undead_adv_towers_p" -> "유산을 빌려줄 좀비나 말을 누르세요.";
            case "frontline_specialization" -> "타워 좌클릭: 선봉 · 우클릭: 포대";
            default -> "타워 좌클릭·우클릭: 지정";
        }));
        lore.add(Component.literal("웅크리고 우클릭: 다음 증강 · 공중 우클릭: 해제"));
        lore.add(Component.literal("준비 시간에 변경 가능 · 들고 있으면 지정 타워 발광"));
        item.set(DataComponents.LORE, new ItemLore(lore));
        if (!ItemStack.matches(online.getInventory().getItem(slot), item)) {
            online.getInventory().setItem(slot, item);
            online.containerMenu.broadcastChanges();
        }
        return true;
    }

    public static String targetLabel(PlayerAugmentState.Selection selection, PlayerLane lane) {
        if (AugmentService.shortId(selection.augmentId()).equals(AugmentService.MIRROR)) {
            AugmentChoice choice = selection.choice();
            String label = mirrorLabel(choice);
            if (lane == null || choice.primaryTargetId() == null) return label;
            for (var tower : lane.towers()) {
                if (tower instanceof QueenCardTower card && (card.logicalId().equals(choice.primaryTargetId())
                        || card.logicalId().equals(choice.secondaryTargetId()))) {
                    label += " · " + card.cardLabel();
                }
            }
            return label;
        }
        String primary = name(lane, selection.choice().primaryTargetId());
        return AugmentService.targetCount(selection.augmentId()) == 2
                ? "선봉: " + primary + " · 포대: " + name(lane, selection.choice().secondaryTargetId())
                : "대상: " + primary;
    }

    static String mirrorLabel(AugmentChoice choice) {
        return "이번 전투에 뒤집은 병정 " + mirrorCount(choice);
    }

    static String mirrorCount(AugmentChoice choice) {
        int flipped = (choice.primaryTargetId() == null ? 0 : 1) + (choice.secondaryTargetId() == null ? 0 : 1);
        return flipped + "/2장";
    }

    private static String name(PlayerLane lane, UUID id) {
        return lane == null || id == null ? "미지정" : lane.towers().stream().filter(tower -> tower.logicalId().equals(id))
                .map(tower -> tower.type().displayName()).findFirst().orElse("미지정");
    }

    public static void clear(ServerPlayer online) {
        for (int index = 0; index < online.getInventory().getContainerSize(); index++) {
            if (isTool(online.getInventory().getItem(index))) {online.getInventory().setItem(index, ItemStack.EMPTY);}
        }
    }
}
