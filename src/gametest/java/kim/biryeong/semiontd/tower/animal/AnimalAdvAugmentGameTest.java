package kim.biryeong.semiontd.tower.animal;

import java.util.List;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class AnimalAdvAugmentGameTest {
    @GameTest
    public void selectedSpeciesKeepsBothSurvivorsAndNeverHealsTwice(GameTestHelper context) {
        PlayerLane lane = JobAdvAnimalResonanceGameTest.lane(context);
        try {
            PigTower chosen = pig(context, lane, 1, AdvTowers.T1_PIG_TOWER);
            PigTower left = pig(context, lane, 2, AdvTowers.T3_PIG_TOWER);
            PigTower right = pig(context, lane, 3, AdvTowers.T3_PIG_TOWER);
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(5, AugmentRarity.SILVER, AnimalStackTower.REVENGE,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                    new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, AnimalStackTower.EARLY_INDEPENDENCE,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                    new PlayerAugmentState.Selection(25, AugmentRarity.PRISMATIC, AnimalStackTower.LAST_PAIR,
                            PlayerAugmentState.Outcome.SELECTED, null, new AugmentChoice(chosen.logicalId(), null, "")))));
            lane.markWaveStarted(25);
            var entity = left.runtimeEntity(lane).orElseThrow();
            close(375, entity.getMaxHealth(), "No reward before the first loss");
            entity.setHealth(200);
            lane.killTower(chosen);
            close(824, entity.getMaxHealth(), "Gold survivor multiplier");
            close(649, entity.getHealth(), "Only the max HP increase heals");
            close(824, right.runtimeEntity(lane).orElseThrow().getHealth(), "Both original survivors qualify");
            close(72.16, left.modifyAttackDamage(entity, null, left.type().damage()), "Two real stacks and silver");
            left.onNearbyTowerDeath(lane, chosen);
            lane.killTower(right);
            close(649, entity.getHealth(), "No second heal for a duplicate or for becoming the sole survivor");
            close(824, entity.getMaxHealth(), "Survivor multipliers cannot stack");
            lane.resetForRound();
            close(375, left.currentMaxHealth(), "Wave-only stack reset");
            close(17, left.modifyAttackDamage(null, null, left.type().damage()), "Wave-only damage reset");
            context.succeed();
        } finally {
            JobAdvAnimalResonanceGameTest.cleanup(lane);
        }
    }

    @GameTest
    public void revengeCountsActualStacksAndTwoAnimalsDoNotStartEmpowered(GameTestHelper context) {
        PlayerLane lane = JobAdvAnimalResonanceGameTest.lane(context);
        try {
            PigTower front = pig(context, lane, 1, AdvTowers.T1_PIG_TOWER);
            PigTower rear = pig(context, lane, 2, AdvTowers.T3_PIG_TOWER);
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(5, AugmentRarity.SILVER, AnimalStackTower.REVENGE,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                    new PlayerAugmentState.Selection(15, AugmentRarity.PRISMATIC, AnimalStackTower.LAST_PAIR,
                            PlayerAugmentState.Outcome.SELECTED, null, new AugmentChoice(rear.logicalId(), null, "")))));
            lane.markWaveStarted(15);
            close(0, rear.currentStacks(), "Two starters cannot trigger the pair");
            lane.killTower(front);
            close(515, rear.runtimeEntity(lane).orElseThrow().getMaxHealth(), "Partial stack doubles only its HP gain");
            close(1, rear.currentStacks(), "Single ally lost");
            close(43.05, rear.modifyAttackDamage(null, null, 17), "Silver grants 5%, not 10%, for one doubled stack");
            context.succeed();
        } finally {
            JobAdvAnimalResonanceGameTest.cleanup(lane);
        }
    }

    private static PigTower pig(GameTestHelper context, PlayerLane lane, int x, AdvTowers type) {
        GridPosition pos = GridPosition.from(context.absolutePos(new BlockPos(x, 2, 3)));
        PigTower pig = new PigTower(type.type(), lane.ownerPlayer(), TeamId.RED, 1, pos);
        lane.addTower(pig);
        return pig;
    }

    private static void close(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > .01) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }
}
