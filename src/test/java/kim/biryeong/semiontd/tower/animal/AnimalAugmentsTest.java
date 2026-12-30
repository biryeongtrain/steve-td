package kim.biryeong.semiontd.tower.animal;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.semiontd.augment.*;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.TowerUpgradeOption;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import xyz.nucleoid.map_templates.BlockBounds;

class AnimalAugmentsTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000404");

    @BeforeAll static void bootstrap() {SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();}
    @BeforeEach void balance() {TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());}

    @Test void friendshipAddsOnlyOneVirtualAnimalAndDoesNotUnlockLeaderUpgrade() {
        PlayerLane lane = lane(AnimalStackTower.FRIENDSHIP);
        PigTower pig = new PigTower(AnimalTowers.T3_PIG_TOWER, OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        lane.addTower(pig);
        int max = pig.maxStacks();
        for (int i = 1; i < max; i++) lane.addTower(new PigTower(AnimalTowers.T1_PIG_TOWER,
                OWNER, TeamId.RED, 1, new GridPosition(i, 0, 0)));
        lane.addTower(new RabbitTower(AnimalTowers.T1_RABBIT_TOWER, OWNER, TeamId.RED, 1, new GridPosition(20, 0, 0)));
        lane.addTower(new WolfTower(AnimalTowers.T1_WOLF_TOWER, OWNER, TeamId.RED, 1, new GridPosition(21, 0, 0)));
        assertEquals(max, pig.currentStacks());
        TowerUpgradeOption upgrade = new TowerUpgradeOption("test_leader", "leader", AnimalTowers.T4_PIG_LEADER_TOWER, 1);
        assertFalse(pig.meetsUpgradeRequirements(lane, upgrade));
        lane.addTower(new PigTower(AnimalTowers.T1_PIG_TOWER, OWNER, TeamId.RED, 1, new GridPosition(22, 0, 0)));
        assertTrue(pig.meetsUpgradeRequirements(lane, upgrade));
    }

    @Test void leaderStatsApplyOnlyToActualLeader() {
        PlayerLane lane = lane(AnimalStackTower.LEADER);
        RabbitTower leader = new RabbitTower(AnimalTowers.T4_RABBIT_LEADER_TOWER, OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        lane.addTower(leader);
        assertEquals(leader.maxHealth() * 2, leader.currentMaxHealth(), 1e-6);
        assertEquals(160, leader.modifyAttackDamage(null, null, 100), 1e-6);
        WolfTower normal = new WolfTower(AnimalTowers.T1_WOLF_TOWER, OWNER, TeamId.RED, 1, new GridPosition(30, 0, 0));
        lane.addTower(normal);
        assertEquals(normal.maxHealth(), normal.currentMaxHealth(), 1e-6);
        assertEquals(100, normal.modifyAttackDamage(null, null, 100), 1e-6);
    }

    @Test void threeLeaderKindsShareDoubleAurasAcrossSpeciesAndDistanceUntilOneDies() {
        PlayerLane lane = lane(AnimalStackTower.UNION);
        PigTower pig = new PigTower(AnimalTowers.T4_PIG_LEADER_TOWER, OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        WolfTower wolf = new WolfTower(AnimalTowers.T4_WOLF_LEADER_TOWER, OWNER, TeamId.RED, 1, new GridPosition(100, 0, 0));
        RabbitTower rabbit = new RabbitTower(AnimalTowers.T4_RABBIT_LEADER_TOWER, OWNER, TeamId.RED, 1, new GridPosition(200, 0, 0));
        FoxTower fox = new FoxTower(AnimalTowers.T1_FOX_TOWER, OWNER, TeamId.RED, 1, new GridPosition(300, 0, 0));
        for (AnimalStackTower tower : List.of(pig, wolf, rabbit, fox)) lane.addTower(tower);
        assertEquals(fox.maxHealth() * 1.3, fox.currentMaxHealth(), 1e-6);
        assertEquals(116, fox.modifyAttackDamage(null, null, 100), 1e-6);
        assertEquals(18, fox.adjustAttackInterval(20));
        assertEquals(7, fox.adjustAttackRange(5), 1e-6);
        assertEquals(90, fox.modifyIncomingDamage(null, null, 100), 1e-6);
        assertEquals(pig.maxHealth() * 1.3, pig.currentMaxHealth(), 1e-6);
        rabbit.syncHealth(0);
        AnimalStackTower.refreshAnimalStacks(lane);
        assertEquals(fox.maxHealth(), fox.currentMaxHealth(), 1e-6);
        assertEquals(20, fox.adjustAttackInterval(20));
        assertEquals(5, fox.adjustAttackRange(5), 1e-6);
    }

    @Test void advOnlyCountsOriginalAlliesAndKeepsLeaderPromotionIndependentOfGold() {
        PlayerLane lane = lane(AnimalStackTower.EARLY_INDEPENDENCE);
        PigTower rear = new PigTower(AdvTowers.T3_PIG_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        PigTower front = new PigTower(AdvTowers.T1_PIG_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(1, 0, 0));
        PigTower copy = new PigTower(front.type(), OWNER, TeamId.RED, 1, new GridPosition(2, 0, 0));
        copy.markTemporaryCopy(front.logicalId());
        PigTower otherOwner = new PigTower(front.type(), UUID.randomUUID(), TeamId.RED, 1, new GridPosition(3, 0, 0));
        PigTower normal = new PigTower(AnimalTowers.T1_PIG_TOWER, OWNER, TeamId.RED, 1, new GridPosition(4, 0, 0));
        for (var tower : List.of(rear, front, copy, otherOwner, normal)) lane.addTower(tower);
        var upgrade = new TowerUpgradeOption("adv_leader", "leader", AdvTowers.T4_PIG_LEADER_TOWER.type(), 1);
        assertFalse(rear.meetsUpgradeRequirements(lane, upgrade));
        rear.onWaveStarted(lane, 5);
        for (var ignored : List.of(copy, otherOwner, normal)) rear.onNearbyTowerDeath(lane, ignored);
        assertEquals(0, rear.currentStacks());
        rear.onNearbyTowerDeath(lane, front);
        assertEquals(2, rear.currentStacks());
        assertEquals(824, rear.currentMaxHealth(), 1e-6);
        assertFalse(rear.meetsUpgradeRequirements(lane, upgrade));
        rear.resetForRound(lane);
        lane.addTower(new PigTower(front.type(), OWNER, TeamId.RED, 1, new GridPosition(5, 0, 0)));
        assertTrue(rear.meetsUpgradeRequirements(lane, upgrade));
    }

    @Test void advPairRespectsSpeciesAndUsesEachSurvivorsOwnTierAndAura() {
        PlayerLane lane = lane(AnimalStackTower.LAST_PAIR);
        PigTower leader = new PigTower(AdvTowers.T4_PIG_LEADER_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        PigTower junior = new PigTower(AdvTowers.T1_PIG_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(1, 0, 0));
        PigTower front = new PigTower(junior.type(), OWNER, TeamId.RED, 1, new GridPosition(2, 0, 0));
        PigTower spare = new PigTower(junior.type(), OWNER, TeamId.RED, 1, new GridPosition(3, 0, 0));
        WolfTower wolf = new WolfTower(AdvTowers.T3_WOLF_DPS_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(4, 0, 0));
        WolfTower a = new WolfTower(AdvTowers.T1_WOLF_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(5, 0, 0));
        WolfTower b = new WolfTower(a.type(), OWNER, TeamId.RED, 1, new GridPosition(6, 0, 0));
        lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(new PlayerAugmentState.Selection(
                5, AugmentRarity.PRISMATIC, AnimalStackTower.LAST_PAIR, PlayerAugmentState.Outcome.SELECTED,
                null, new AugmentChoice(leader.logicalId(), null, "")))));
        for (var tower : List.of(leader, junior, front, spare, wolf, a, b)) lane.addTower(tower);
        for (var tower : List.of(leader, junior, wolf)) tower.onWaveStarted(lane, 5);
        for (var fallen : List.of(front, spare, a)) {
            for (var survivor : List.of(leader, junior, wolf)) survivor.onNearbyTowerDeath(lane, fallen);
        }
        assertEquals(2, leader.currentStacks());
        assertTrue(leader.hasLeaderAura());
        assertEquals((445 + 2 * 75) * 1.15 * 2, leader.currentMaxHealth(), 1e-6);
        assertEquals(1, junior.currentStacks());
        assertFalse(junior.hasLeaderAura());
        assertEquals(88 + 2 * 12, junior.currentMaxHealth(), 1e-6);
        assertEquals(29, wolf.modifyAttackDamage(null, null, 22), 1e-6);
    }

    @Test void advConfigOverridesApplyOnceAndRevengeCannotExceedItsCap() {
        var config = new AugmentConfig(true, true, null, Map.of(
                AnimalStackTower.REVENGE, Map.of("damagePerStack", .1, "damageCap", .15),
                AnimalStackTower.EARLY_INDEPENDENCE, Map.of("firstDeathStacks", 1.0, "survivorMultiplier", 1.25)
        ), null);
        PlayerLane lane = lane(AnimalStackTower.REVENGE);
        lane.assignAugmentSnapshot(new AugmentSnapshot(config, List.of(
                new PlayerAugmentState.Selection(5, AugmentRarity.SILVER, AnimalStackTower.REVENGE,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, AnimalStackTower.EARLY_INDEPENDENCE,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
        PigTower rear = new PigTower(AdvTowers.T3_PIG_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(0, 0, 0));
        PigTower a = new PigTower(AdvTowers.T1_PIG_TOWER.type(), OWNER, TeamId.RED, 1, new GridPosition(1, 0, 0));
        PigTower b = new PigTower(a.type(), OWNER, TeamId.RED, 1, new GridPosition(2, 0, 0));
        for (var tower : List.of(rear, a, b)) lane.addTower(tower);
        rear.onWaveStarted(lane, 15);
        rear.onNearbyTowerDeath(lane, a);
        assertEquals(1, rear.currentStacks());
        assertEquals(29 * 1.1, rear.modifyAttackDamage(null, null, 17), 1e-6);
        rear.onNearbyTowerDeath(lane, b);
        assertEquals(41 * 1.25 * 1.15, rear.modifyAttackDamage(null, null, 17), 1e-6);
    }

    private static PlayerLane lane(String card) {
        var layout = new LaneRegionLayout(1, Vec3.ZERO, List.of(new Vec3(20, 0, 0)), new Vec3(20, 0, 20),
                BlockBounds.of(new BlockPos(-10, -2, -10), new BlockPos(400, 5, 40)), List.of(new GridPosition(30, 0, 30)));
        PlayerLane lane = new PlayerLane(TeamId.RED, 1, OWNER, null, layout);
        lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(new PlayerAugmentState.Selection(
                5, AugmentRarity.GOLD, card, PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
        return lane;
    }
}
