package local.combat.mixin;

import java.util.List;
import java.util.Set;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TowerRoundMetricsSnapshot;
import kim.biryeong.semiontd.tower.TowerRoundMetricsTracker;
import local.combat.MatchBattle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe the operands in their original order after production has already calculated the totals. */
@Mixin(PlayerLane.class)
abstract class MetricsMixin {
    @Shadow @Final private Set<TowerRoundMetricsTracker> roundTowerTrackers;
    @Shadow private int trackedRound;

    @Inject(method = "roundTowerMetrics", at = @At("RETURN"))
    private void netqa$metrics(CallbackInfoReturnable<List<TowerRoundMetricsSnapshot>> callback) {
        if (trackedRound > 0 && Boolean.getBoolean("semion.qa.local")) {
            var lane = (PlayerLane) (Object) this;
            MatchBattle.recordMetrics(lane.teamId(), trackedRound,
                    roundTowerTrackers.stream().map(TowerRoundMetricsTracker::snapshot).toList());
        }
    }
}
