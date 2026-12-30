package kim.biryeong.semiontd.tower.insect;

import static kim.biryeong.semiontd.tower.insect.InsectGameTest.augmentSnapshot;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.floor;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.prepareFloor;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.require;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.spawnTarget;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.testLane;
import static kim.biryeong.semiontd.tower.insect.InsectGameTest.towerEntity;

import java.util.UUID;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class InsectAdvAugmentsGameTest {
    @GameTest
    public void powderRequiresALiveLinkAndMoltingStopsAtTier(GameTestHelper context) {
        PlayerLane lane = testLane(context, UUID.randomUUID());
        lane.assignAugmentSnapshot(augmentSnapshot(InsectAugments.MOLT, InsectAugments.POWDER));
        AreaEffectLaneIndex.register(lane);
        SemionMonsterEntity target = null;
        try {
            InsectSpawnerTower spawner = spawner(context, lane, 3, 4);
            InsectUnitTower spider = unit(context, lane, AdvTowers.ENHANCED_SPIDER, 5, 4);
            lane.markWaveStarted(1);
            target = spawnTarget(context, lane, towerEntity(context, spider).position().add(1, 0, 0), 5000, 0, 1);
            for (int life = 0; life <= 3; life++) {
                double health = 400 + life * 200;
                require(Math.abs(spider.currentMaxHealth() - health) < .001, "Each molt adds 40% of base health.");
                double before = target.runtimeMonster().health();
                kill(context, lane, spider);
                require(Math.abs(before - target.runtimeMonster().health() - health * .75) < .001,
                        "Linked powder explosion must add 50% to the normal 50% HP damage.");
                int wait = 120 + life * 40;
                require(spider.reviveTicksRemaining() == wait, "Powder adds exactly two seconds each time.");
                tick(lane, spider, wait);
            }
            require(Math.abs(spider.currentMaxHealth() - 1000) < .001, "The fourth revival cannot increase HP.");
            towerEntity(context, spawner).setHealth(0);
            double before = target.runtimeMonster().health();
            towerEntity(context, spider).setHealth(0);
            require(spider.isDestroyed(lane), "Without a living spawner the death is permanent.");
            require(Math.abs(before - target.runtimeMonster().health() - 500) < .001,
                    "An unlinked explosion must not get the powder bonus.");
            context.succeed();
        } finally {
            if (target != null) target.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    @GameTest
    public void groupRevivalUsesOnlyTheNearestSpawnerAndDoesNotChain(GameTestHelper context) {
        PlayerLane lane = testLane(context, UUID.randomUUID());
        lane.assignAugmentSnapshot(augmentSnapshot(InsectAugments.SYNCHRONIZED_HATCH, InsectAugments.MOLT,
                InsectAugments.POWDER));
        try {
            InsectSpawnerTower farther = spawner(context, lane, 8, 5);
            InsectSpawnerTower nearer = spawner(context, lane, 4, 5);
            InsectUnitTower bee = unit(context, lane, AdvTowers.BEE, 5, 5);
            InsectUnitTower shorter = unit(context, lane, AdvTowers.SPIDER, 6, 5);
            InsectUnitTower first = unit(context, lane, AdvTowers.SPIDER, 5, 6);
            InsectUnitTower second = unit(context, lane, AdvTowers.SPIDER, 5, 4);
            InsectUnitTower third = unit(context, lane, AdvTowers.SPIDER, 6, 4);
            lane.markWaveStarted(1);
            kill(context, lane, shorter);
            tick(lane, shorter, 10);
            kill(context, lane, first);
            kill(context, lane, second);
            kill(context, lane, third);
            kill(context, lane, bee);
            require(bee.reviveTicksRemaining() == 80, "The linked bee pays the powder delay too.");
            tick(lane, bee, 80);
            require(nearer.synchronizedHatchUsed() && !farther.synchronizedHatchUsed(),
                    "Select the nearest eligible spawner without chaining into the other.");
            require(first.reviveTicksRemaining() == -1 && second.reviveTicksRemaining() == -1,
                    "Longest waits win, with ties resolved by placement order.");
            require(shorter.reviveTicksRemaining() == 110 && third.reviveTicksRemaining() == 120,
                    "No more than two extra revivals.");
            require(Math.abs(first.currentMaxHealth() - 372) < .001 && towerEntity(context, first).isAlive(),
                    "Rescue restores the entity and grants exactly one molt.");
            towerEntity(context, farther).setHealth(0);
            kill(context, lane, first);
            require(first.reviveTicksRemaining() == 160, "The rescue counts toward future revival delays.");
            tick(lane, shorter, 110);
            require(first.reviveTicksRemaining() == 160 && third.reviveTicksRemaining() == 120,
                    "A spawner cannot repeat the group effect.");
            nearer.resetForRound(lane);
            require(!nearer.synchronizedHatchUsed(), "Round reset must restore the charge.");
            context.succeed();
        } finally {
            lane.clearTowers();
        }
    }

    @GameTest
    public void groupChargeWaitsForAPartnerSharingTheOriginalLink(GameTestHelper context) {
        PlayerLane lane = testLane(context, UUID.randomUUID());
        lane.assignAugmentSnapshot(augmentSnapshot(InsectAugments.SYNCHRONIZED_HATCH));
        try {
            InsectSpawnerTower near = spawner(context, lane, 2, 5);
            InsectSpawnerTower far = spawner(context, lane, 8, 5);
            InsectUnitTower bee = unit(context, lane, AdvTowers.BEE, 3, 5);
            InsectUnitTower peer = unit(context, lane, AdvTowers.BEE, 4, 5);
            InsectUnitTower spider = unit(context, lane, AdvTowers.SPIDER, 10, 5);
            lane.markWaveStarted(1);
            kill(context, lane, bee);
            kill(context, lane, peer);
            for (int i = 0; i < 40; i++) {
                bee.tick(lane);
                peer.tick(lane);
            }
            require(!near.synchronizedHatchUsed() && !far.synchronizedHatchUsed(),
                    "Natural revivals due on the same tick must not spend a charge.");
            kill(context, lane, spider);
            kill(context, lane, bee);
            tick(lane, bee, 70);
            require(!near.synchronizedHatchUsed() && far.synchronizedHatchUsed() && spider.reviveTicksRemaining() == -1,
                    "Skip a closer spawner without a waiting partner.");
            kill(context, lane, spider);
            towerEntity(context, far).setHealth(0);
            require(spider.isDestroyed(lane), "Losing the only linked spawner must cancel the next wait.");
            context.succeed();
        } finally {
            lane.clearTowers();
        }
    }

    private static InsectUnitTower unit(GameTestHelper context, PlayerLane lane, AdvTowers entry, int x, int z) {
        GridPosition at = floor(context, x, 2, z);
        prepareFloor(context, at);
        var unit = new InsectUnitTower(entry.type(), lane.ownerPlayer(), TeamId.RED, 1, at, at);
        lane.addTower(unit);
        return unit;
    }

    private static InsectSpawnerTower spawner(GameTestHelper context, PlayerLane lane, int x, int z) {
        GridPosition at = floor(context, x, 2, z);
        prepareFloor(context, at);
        var spawner = new InsectSpawnerTower(AdvTowers.SPAWNER.type(), lane.ownerPlayer(), TeamId.RED, 1, at, at);
        lane.addTower(spawner);
        return spawner;
    }

    private static void kill(GameTestHelper context, PlayerLane lane, InsectUnitTower unit) {
        towerEntity(context, unit).setHealth(0);
        require(!unit.isDestroyed(lane) && unit.reviveTicksRemaining() > 0, "The insect must await revival.");
    }

    private static void tick(PlayerLane lane, InsectUnitTower unit, int ticks) {
        for (int i = 0; i < ticks; i++) unit.tick(lane);
    }
}
