package kim.biryeong.semiontd.tower.fantasy;

import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** 판타지 빌더 전용 증강. */
public final class FantasyAugments {
    /** 5분만 더. */
    public static final String FIVE_MORE_MINUTES = "job_fantasy_towers_s";
    /** 꿈꾸던 시대가 되었나요. */
    public static final String DREAMED_GOLDEN_AGE = "job_fantasy_towers_g1";
    /** 겨울잠. */
    public static final String HIBERNATION = "job_fantasy_towers_p";

    static final int REGENERATION_INTERVAL_TICKS = 20;

    private FantasyAugments() {
    }

    /** 1초마다 불립니다. 회복하고 남은 양만 보호막이 되며, 다른 회복의 초과분은 넣지 않습니다. */
    static void regenerate(FantasyTower tower, SemionTowerEntity entity) {
        double amount = tower.augmentSnapshot().parameter(FIVE_MORE_MINUTES, "healPerSecond", 5.0);
        double healed = entity.receiveHealingAmount(amount);
        tower.recordHealingDone(healed);
        double cap = tower.currentMaxHealth()
                * tower.augmentSnapshot().parameter(FIVE_MORE_MINUTES, "shieldRatio", 0.1);
        // 흡수량은 모든 피해 감소를 거친 뒤 체력보다 먼저 깎입니다.
        entity.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(cap);
        entity.setAbsorptionAmount((float) Math.min(cap,
                entity.getAbsorptionAmount() + Math.max(0.0, amount - healed)));
    }

    /** 이번 라운드를 황금기로 싸웠으면 보상합니다. 정산으로 정해진 다음 시기는 보지 않습니다. */
    public static void settleRound(JobContext context, PlayerLane lane, int round) {
        var player = context.player();
        if (!lane.augmentSnapshot().has(DREAMED_GOLDEN_AGE)
                || FantasyStates.previousPeriod(player.uuid()) != FantasyPeriod.GOLDEN) {
            return;
        }
        long emerald = (long) lane.augmentSnapshot().parameter(DREAMED_GOLDEN_AGE, "emeraldReward", 100.0);
        long diamond = (long) lane.augmentSnapshot().parameter(DREAMED_GOLDEN_AGE, "diamondReward", 100.0);
        long before = player.economy().emerald();
        player.economy().addEmerald(emerald, context.game().economyConfig().emeraldCapForRound(round));
        player.economy().addDiamond(diamond);
        long gained = Math.max(0, player.economy().emerald() - before);
        ServerPlayer online = lane.arenaWorld() == null ? null
                : lane.arenaWorld().getServer().getPlayerList().getPlayer(player.uuid());
        if (online != null) {
            online.sendSystemMessage(SemionText.prefixedMini("<bold>" + FantasyPeriod.GOLDEN.markup()
                    + "</bold> <gray>·</gray> <green>에메랄드 +" + gained + "</green> <gray>·</gray> <aqua>다이아 +"
                    + diamond + "</aqua>"));
        }
    }

    /** 겨울잠이 있으면 기본 상한에 고정 증가분과, 암흑기에서 벗어난 횟수만큼을 더합니다. */
    static long darkThreshold(PlayerLane lane, int escapes) {
        long threshold = FantasyBalance.darkThreshold();
        if (lane == null || !lane.augmentSnapshot().has(HIBERNATION)) {
            return threshold;
        }
        return threshold + (long) lane.augmentSnapshot().parameter(HIBERNATION, "thresholdBonus", 3000.0)
                + escapes * (long) lane.augmentSnapshot().parameter(HIBERNATION, "thresholdPerEscape", 500.0);
    }
}
