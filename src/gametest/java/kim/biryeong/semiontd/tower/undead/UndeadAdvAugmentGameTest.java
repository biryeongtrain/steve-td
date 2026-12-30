package kim.biryeong.semiontd.tower.undead;

import static kim.biryeong.semiontd.tower.undead.UndeadAugmentsGameTest.lane;
import static kim.biryeong.semiontd.tower.undead.UndeadAugmentsGameTest.tower;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class UndeadAdvAugmentGameTest {
    @GameTest
    public void soleHeirCapsAttackAndSharesOnlyTheOpeningBalance(GameTestHelper context) {
        PlayerLane lane = lane(context);
        try {
            var near = (AdvSkeletonHorseTower) tower(lane, AdvTowers.T2_UNDEAD_ANIMAL_TOWER.type(), context, 4);
            var other = tower(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER.type(), context, 6);
            var donor = tower(lane, AdvTowers.T3_RANGED_SKELETON_TOWER.type(), context, 5);
            var melee = tower(lane, AdvTowers.T2_MELEE_TOWER.type(), context, 7);
            lane.assignAugmentSnapshot(cards(near.logicalId(), AugmentConfig.defaults()));
            equal(100, near.modifyIncomingDamage(null, null, 100), "No shield before first gift");
            for (int round = 1; round <= 5; round++) {
                lane.markWaveStarted(round);
                double opening = 1 + .12 * (round - 1);
                equal(18 * opening, damage(donor), "Ranged skeleton opening bonus");
                equal(12 * opening, damage(melee), "Melee skeleton opening bonus");
                lane.killTower(donor);
                donor.onDeath(lane);
                equal(18 + Math.min(round, 4) * 21, damage(near), "First placed horse wins ties, flat attack capped");
                equal(10 + (round == 5 ? 21 : 0), damage(other), "Other horse only receives after cap");
                equal(Math.min(round, 4) * .24, near.legacySplashRatio(), "Splash uses normalized flat attack");
                equal(88, near.modifyIncomingDamage(null, null, 100), "Shield applies once on first gift");
                equal(12 * opening, damage(melee), "An in-wave gift must not update the opening snapshot");
                lane.killTower(near);
                equal(12 * opening, damage(melee), "Death of the selected horse cannot erase the opening snapshot");
                lane.resetForRound();
                equal(12, damage(melee), "Borrowed stats expire after combat");
            }
            lane.removeTower(near);
            lane.markWaveStarted(6);
            equal(12, damage(melee), "A stale target must not transfer a bonus");
            context.succeed();
        } finally {
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    @GameTest
    public void soleHeirConvertsHealthToFlatOnUpgradeAndSharesItNextWave(GameTestHelper context) {
        PlayerLane lane = lane(context);
        try {
            var husk = tower(lane, AdvTowers.T2_ZOMBIE_TOWER.type(), context, 5);
            var melee = tower(lane, AdvTowers.T3_MELEE_TOWER.type(), context, 4);
            var ranged = tower(lane, AdvTowers.T3_RANGED_SKELETON_TOWER.type(), context, 6);
            lane.assignAugmentSnapshot(cards(husk.logicalId(), AugmentConfig.defaults()));
            lane.markWaveStarted(1);
            lane.killTower(melee);
            lane.killTower(ranged);
            equal(260 * 1.24, husk.currentMaxHealth(), "Gold doubles the percentage health grant");
            equal(12, damage(husk), "Only one grant per wave even across stat types");
            lane.resetForRound();
            Tower drowned = ProductionTowerCatalog.find(AdvTowers.T3_ZOMBIE_TOWER.type().id()).orElseThrow()
                    .create(lane.ownerPlayer(), lane.teamId(), lane.laneId(), husk.position());
            drowned.copyFrom(husk, 0);
            if (!lane.replaceTower(husk, drowned)) throw new AssertionError("Husk upgrade failed");
            equal(500, drowned.currentMaxHealth(), "Drowned gets exactly the doubled flat grant");
            equal(88, drowned.modifyIncomingDamage(null, null, 100), "Shield follows the upgrade");
            equal(100, drowned.modifyIncomingDamageIgnoringReductions(null, null, 100), "Fixed damage bypasses shield");
            lane.markWaveStarted(2);
            equal(200 * 1.18, melee.currentMaxHealth(), "Borrowed health respects flat cap");
            equal(105 * 1.18, ranged.runtimeEntity(lane).orElseThrow().getMaxHealth(), "Borrowed health synced to entity");
            lane.killTower(melee);
            equal(600, drowned.currentMaxHealth(), "A share cannot amplify the next grant");
            equal(600, drowned.health(), "Flat health heals by the amount gained");
            equal(105 * 1.18, ranged.currentMaxHealth(), "In-wave health change is not shared");
            var entity = ((UndeadDrownedTower) drowned).runtimeEntity(lane).orElseThrow();
            double reduced = drowned.modifyIncomingDamage(entity, entity.damageSources().generic(), 620);
            equal(545.6, drowned.limitHealthDamage(entity, reduced), "Shielded nonlethal hit keeps last stand available");
            entity.hurtIgnoringReductions(entity.damageSources().generic(), 700);
            equal(1, entity.getHealth(), "A lethal fixed hit consumes last stand after reductions");
            entity.hurtIgnoringReductions(entity.damageSources().generic(), 700);
            equal(1, entity.getHealth(), "Fixed damage must respect active last stand immunity");
            context.succeed();
        } finally {
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    @GameTest
    public void configuredGiftsRespectRangesAndKeepOrdinaryUndeadSeparate(GameTestHelper context) {
        PlayerLane lane = lane(context);
        try {
            var normal = tower(lane, UndeadTowers.T1_ZOMBIE_TOWER, context, 3);
            var donor = tower(lane, AdvTowers.T2_RANGED_SKELETON_TOWER.type(), context, 4);
            var zombie = tower(lane, AdvTowers.T1_ZOMBIE_TOWER.type(), context, 6);
            var horse = tower(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER.type(), context, 7);
            var far = tower(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER.type(), context, 12);
            lane.markWaveStarted(1);
            lane.killTower(donor);
            equal(7 * 1.04, damage(zombie), "Ordinary grant applies percentage to zombies");
            equal(10 + 5.25, damage(horse), "Ordinary grant also applies flat attack to horse");
            equal(10, damage(far), "Out-of-range horse gets nothing");
            equal(normal.type().damage(), damage(normal), "Ordinary zombie never takes an ADV gift");
            lane.resetForRound();
            var config = new AugmentConfig(true, true, null, Map.of(
                    LegacyRecipientTower.SHIELD, Map.of("damageReduction", .2),
                    LegacyRecipientTower.SOLE_HEIR, Map.of("legacyMultiplier", 1.5),
                    LegacyRecipientTower.RETURNED_LEGACY, Map.of("shareRatio", .5)), Set.of());
            lane.assignAugmentSnapshot(cards(zombie.logicalId(), config));
            lane.markWaveStarted(2);
            equal(11 * 1.02, damage(donor), "Custom share ratio");
            equal(80, zombie.modifyIncomingDamage(null, null, 100), "Shield checks gifts from earlier waves");
            equal(100, normal.modifyIncomingDamage(null, null, 100), "Ordinary undead ignores ADV shield");
            lane.killTower(donor);
            equal(7 * 1.10, damage(zombie), "Custom multiplier");
            equal(10 + 5.25, damage(horse), "Only one target with sole heir");
            context.succeed();
        } finally {
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    private static AugmentSnapshot cards(UUID recipient, AugmentConfig config) {
        return new AugmentSnapshot(config, List.of(
                new PlayerAugmentState.Selection(5, AugmentRarity.SILVER, LegacyRecipientTower.SHIELD,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, LegacyRecipientTower.SOLE_HEIR,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                new PlayerAugmentState.Selection(25, AugmentRarity.PRISMATIC, LegacyRecipientTower.RETURNED_LEGACY,
                        PlayerAugmentState.Outcome.SELECTED, null, new AugmentChoice(recipient, null, ""))));
    }

    private static double damage(Tower tower) {
        return tower.modifyAttackDamage(null, null, tower.type().damage());
    }

    private static void equal(double expected, double actual, String label) {
        if (!(Math.abs(expected - actual) < .001)) {
            throw new AssertionError(label + " expected " + expected + ", got " + actual);
        }
    }
}
