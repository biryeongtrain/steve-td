package kim.biryeong.semiontd.tower.adv;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.tower.vfx.BuilderPalette;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.job.AnimalAdvTowerJob;
import kim.biryeong.semiontd.job.InsectAdvTowerJob;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.QueenAdvTowerJob;
import kim.biryeong.semiontd.job.SemionJob;
import kim.biryeong.semiontd.job.UndeadAdvTowerJob;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.animal.AnimalTowers;
import kim.biryeong.semiontd.tower.insect.InsectTowers;
import kim.biryeong.semiontd.tower.undead.AdvSkeletonHorseTower;
import kim.biryeong.semiontd.tower.undead.UndeadTowers;
import kim.biryeong.semiontd.web.WebCatalogExporter;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import xyz.nucleoid.map_templates.BlockBounds;

final class AdvTowersTest {
    private final UUID owner = UUID.randomUUID();

    @BeforeAll
    static void setup() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
    }

    @AfterEach
    void restore() {
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
    }

    @Test
    void exclusiveJobsHaveSeparateIdsGraphsPalettesDescriptionsAndExport() {
        var expected = List.of(AnimalAdvTowerJob.ID, UndeadAdvTowerJob.ID, QueenAdvTowerJob.ID, InsectAdvTowerJob.ID);
        assertEquals(expected, JobRegistry.experimentalBuilders().stream().map(SemionJob::id).toList());
        var web = WebCatalogExporter.snapshot(123);
        var builders = web.builders().stream().filter(b -> b.builderOrigin().equals("EXPERIMENTAL")).toList();
        assertEquals(4, builders.size());
        var defaults = TowerBalanceConfig.defaultConfig();
        var code = TowerBalanceConfig.codeDefaults();
        int starters = 0;
        int edges = 0;
        for (AdvTowers unit : AdvTowers.values()) {
            var entry = ProductionTowerCatalog.entry(unit.type()).orElseThrow();
            var type = entry.type();
            var normal = AdvTowers.roleOf(type);
            assertNotEquals(normal.id(), type.id());
            assertTrue(type.displayName().endsWith(" ADV"));
            assertFalse(type.displayName().endsWith(" 타워 ADV"));
            assertEquals(code.towers().get(type.id()), defaults.towers().get(type.id()));
            assertNotEquals(defaults.statsFor(normal), defaults.statsFor(type));
            assertEquals(code.abilities().get(type.id()), defaults.abilities().get(type.id()));
            assertEquals(unit.tier(), entry.tier());
            if (entry.starter()) starters++;
            var owners = JobRegistry.all().stream().filter(job -> job.includesTowerInCatalog(type)).toList();
            assertEquals(1, owners.size());
            var job = owners.getFirst();
            assertEquals(expected.get(unit.family().ordinal()), job.id());
            assertFalse(job.canUseTower(null, normal));
            assertTrue(job.canUseTower(null, type));
            assertTrue(builders.stream().anyMatch(b -> b.id().equals(job.id().toString()) && b.towerIds().contains(type.id())));
            assertFalse(type.description().isEmpty());
            assertTrue(type.description().stream().noneMatch(l -> l.contains("{")), type.id());
            assertEquals(BuilderPalette.valueOf(unit.family().name() + "_ADV"), TowerVfxService.paletteFor(type));
            for (var option : ProductionTowerCatalog.upgrades(type)) {
                edges++;
                assertEquals(unit, AdvTowers.find(option.targetType()).previous());
                assertTrue(job.canUseTower(null, option.targetType()));
                assertEquals(code.upgradeCost(type.id(), option.id(), -1), option.mineralCost());
                assertTrue(option.mineralCost() > 0);
            }
        }
        assertEquals(14, starters);
        assertEquals(25, edges);
        for (String id : List.of("adv_animal_global", "adv_queen_global", "adv_insect_global", "adv_undead_global")) {
            assertEquals(code.abilities().get(id), defaults.abilities().get(id));
        }
    }

    @Test
    void oldConfigBackfillsAdvWithoutCrossingOverridesAndRejectsBadGrowth() {
        var defaults = TowerBalanceConfig.defaultConfig();
        var normal = AnimalTowers.T1_PIG_TOWER;
        var adv = AdvTowers.T1_PIG_TOWER.type();
        var old = new TowerBalanceConfig(Map.of(normal.id(), new TowerBalanceConfig.TowerStats(90L, 600d, 3d, 9d, 19, 10)),
                Map.of("t1_pig_tower->t2_pig_tower", 999L),
                Map.of(normal.id(), Map.of("damagePerStack", 500d)));
        var merged = old.withMissingDefaults(defaults);
        ProductionTowerCatalogs.reloadBuiltIns(merged);
        assertEquals(600, ProductionTowerCatalog.entry(normal).orElseThrow().type().maxHealth());
        assertEquals(88, ProductionTowerCatalog.entry(adv).orElseThrow().type().maxHealth());
        assertEquals(95, ProductionTowerCatalog.upgrades(adv).getFirst().mineralCost());
        assertEquals(2.5, TowerBalanceRuntime.ability(adv.id(), "damagePerStack"));
        var invalid = new TowerBalanceConfig(Map.of(), Map.of(), Map.of("adv_insect_global",
                Map.of("healthPerRevival", 3d))).withMissingDefaults(merged);
        assertThrows(IllegalArgumentException.class, () -> TowerBalanceRuntime.apply(invalid));
        assertSame(merged, TowerBalanceRuntime.current());
    }

    @Test
    void animalsOnlyCountUniqueFallenOriginalsAndDoubleTheFinalSurvivorsPower() {
        var lane = lane();
        Tower pig = place(lane, AdvTowers.T2_PIG_TOWER, 1);
        Tower first = place(lane, AdvTowers.T1_PIG_TOWER, 2);
        Tower second = place(lane, AdvTowers.T1_PIG_TOWER, 3);
        Tower copy = create(AdvTowers.T1_PIG_TOWER, 4);
        copy.markTemporaryCopy(first.logicalId());
        lane.addTower(copy);
        lane.markWaveStarted(1);
        lane.killTower(copy);
        assertEquals(165, pig.currentMaxHealth());
        assertEquals(8, damage(pig));
        lane.killTower(first);
        assertEquals(190, pig.currentMaxHealth());
        assertEquals(13, damage(pig));
        pig.syncHealth(40);
        pig.onNearbyTowerDeath(lane, first);
        assertEquals(40, pig.health());
        lane.killTower(second);
        assertEquals(265, pig.currentMaxHealth());
        assertEquals(115, pig.health());
        assertEquals(28, damage(pig));
        lane.resetForRound();
        assertEquals(165, pig.currentMaxHealth());
        lane.removeTower(first);
        lane.removeTower(second);
        lane.markWaveStarted(2);
        assertEquals(8, damage(pig));
    }

    @Test
    void wolfLeadershipNeedsFiveActualWolvesAndOnlyTheLastLeaderGetsItsAura() {
        var lane = lane();
        Tower wolf = place(lane, AdvTowers.T3_WOLF_DPS_TOWER, 1);
        var upgrade = ProductionTowerCatalog.upgrades(wolf.type()).getFirst();
        var allies = new java.util.ArrayList<Tower>();
        for (int i = 0; i < 3; i++) allies.add(place(lane, AdvTowers.T1_WOLF_TOWER, i + 2));
        assertFalse(wolf.meetsUpgradeRequirements(lane, upgrade));
        allies.add(place(lane, AdvTowers.T1_WOLF_TOWER, 5));
        assertTrue(wolf.meetsUpgradeRequirements(lane, upgrade));
        Tower leader = create(AdvTowers.T4_WOLF_LEADER_TOWER, 1);
        leader.copyFrom(wolf, upgrade.mineralCost());
        lane.replaceTower(wolf, leader);
        lane.markWaveStarted(1);
        assertEquals(18, leader.adjustAttackInterval(18));
        lane.killTowers(allies.subList(0, 3));
        assertEquals(50, damage(leader));
        assertEquals(9, damage(allies.getLast()));
        lane.killTower(allies.getLast());
        assertEquals((26 + 4 * 8 + 5) * 2, damage(leader));
        assertEquals(250, leader.currentMaxHealth());
        assertTrue(leader.runtimeDetailLines().stream().anyMatch(line -> line.contains("공격력·최대 체력 ×2")));
        assertEquals(7, leader.adjustAttackInterval(18));
    }

    @Test
    void onlyFullyStackedHighTierSurvivorsDoubleStatsEvenWhenAlreadyCapped() {
        var lane = lane();
        var rabbit = place(lane, AdvTowers.T3_RABBIT_TOWER, 0);
        var first = place(lane, AdvTowers.T1_RABBIT_TOWER, 1);
        var second = place(lane, AdvTowers.T1_RABBIT_TOWER, 2);
        lane.markWaveStarted(1);
        lane.killTowers(List.of(first, second));
        assertEquals(15 + 2 * 8 * 2, damage(rabbit), "Below the cap, the last survivor still doubles its bonus.");
        lane.resetForRound();
        var third = place(lane, AdvTowers.T1_RABBIT_TOWER, 3);
        var fourth = place(lane, AdvTowers.T1_RABBIT_TOWER, 4);
        lane.markWaveStarted(2);
        lane.killTowers(List.of(first, second, third));
        assertEquals(15 + 3 * 8, damage(rabbit), "Max stacks alone are not enough.");
        assertEquals(80, rabbit.currentMaxHealth());
        rabbit.syncHealth(12);
        lane.killTower(fourth);
        assertEquals((15 + 3 * 8) * 2, damage(rabbit));
        assertEquals(160, rabbit.currentMaxHealth());
        assertEquals(92, rabbit.health());
        rabbit.onNearbyTowerDeath(lane, fourth);
        assertEquals(92, rabbit.health(), "The last death must never heal twice.");
        assertEquals(9, rabbit.adjustAttackInterval(14));
        lane.resetForRound();
        assertEquals(15, damage(rabbit));
        assertEquals(80, rabbit.currentMaxHealth());
        assertEquals(14, rabbit.adjustAttackInterval(14));
    }

    @Test
    void customSurvivorMultiplierScalesStatsOnceWithoutChangingFoxThresholdOrBonusRatio() {
        var defaults = TowerBalanceConfig.defaultConfig();
        var custom = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(
                "adv_animal_global", Map.of("fullStackSurvivorMultiplier", 2.5))).withMissingDefaults(defaults);
        ProductionTowerCatalogs.reloadBuiltIns(custom);
        var lane = lane();
        var fox = place(lane, AdvTowers.T4_FOX_LEADER_TOWER, 0);
        var allies = new java.util.ArrayList<Tower>();
        for (int i = 1; i <= 4; i++) allies.add(place(lane, AdvTowers.T1_FOX_TOWER, i));
        lane.markWaveStarted(1);
        lane.killTowers(allies);
        assertEquals(36 * 2.5, damage(fox));
        assertEquals(115 * 2.5, fox.currentMaxHealth());
        assertTrue(fox.type().description().stream().anyMatch(line -> line.contains("2.5배")));
        assertTrue(new AnimalAdvTowerJob().description().stream().anyMatch(line -> line.getString().contains("2.5배")));
        assertTrue(fox.runtimeDetailLines().stream().anyMatch(line -> line.contains("100.0%") && line.contains("61.0%")));
        var invalid = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(
                "adv_animal_global", Map.of("fullStackSurvivorMultiplier", 1.5))).withMissingDefaults(defaults);
        assertThrows(IllegalArgumentException.class, () -> TowerBalanceRuntime.apply(invalid));
        assertSame(custom, TowerBalanceRuntime.current());
    }

    @Test
    void firstSkeletonDeathPermanentlyBuffsOnlyTheTwoNearestEligibleRecipients() {
        var lane = lane();
        Tower donor = place(lane, AdvTowers.T2_RANGED_SKELETON_TOWER, 5);
        Tower zombie = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 4);
        Tower horse = place(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER, 7);
        Tower tied = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 3);
        Tower distant = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 12);
        Tower wither = place(lane, AdvTowers.T2_MELEE_TOWER, 6);
        lane.markWaveStarted(1);
        assertEquals(110, horse.currentMaxHealth());
        assertEquals(10, damage(horse));
        lane.killTower(donor);
        assertEquals(7.28, damage(zombie), .001);
        assertEquals(15.25, damage(horse), .001);
        donor.markRevived();
        donor.notifyDeath(lane);
        assertEquals(7, damage(tied));
        lane.killTower(wither);
        assertEquals(120, zombie.currentMaxHealth());
        assertEquals(127.2, tied.currentMaxHealth(), .001);
        assertEquals(120, distant.currentMaxHealth());
        lane.killTower(horse);
        assertEquals(15.25, damage(horse), .001);
        lane.resetForRound();
        Tower husk = create(AdvTowers.T2_ZOMBIE_TOWER, 4);
        husk.copyFrom(zombie, 100);
        lane.replaceTower(zombie, husk);
        assertEquals(12.48, damage(husk), .001);
        assertEquals(15.25, damage(horse), .001);
        lane.markWaveStarted(2);
        lane.killTower(donor);
        assertEquals(12.96, damage(husk), .001);
        lane.killTower(husk);
        lane.resetForRound();
        assertEquals(12.96, damage(husk), .001);
    }

    @Test
    void immediateStacksPersistThroughRevivalAndReplacementWithoutGrantingASecondStack() {
        var lane = lane();
        var zombie = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 1);
        var bogged = place(lane, AdvTowers.T2_RANGED_SKELETON_TOWER, 2);
        var wither = place(lane, AdvTowers.T3_MELEE_TOWER, 3);
        var stray = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 4);
        lane.markWaveStarted(1);
        lane.killTower(bogged);
        assertEquals(.04, zombie.diagnosticState().values().get("semion-td:legacy_attack"));
        assertTrue(zombie.runtimeDetailLines().stream().anyMatch(line -> line.contains("누적") && line.contains("+4.0%")));
        lane.killTower(zombie);
        zombie.markRevived();
        zombie.syncHealth(zombie.currentMaxHealth());
        lane.killTower(wither);
        assertEquals(120, zombie.currentMaxHealth(), .001);
        var husk = create(AdvTowers.T2_ZOMBIE_TOWER, 1);
        husk.copyFrom(zombie, 100);
        lane.replaceTower(zombie, husk);
        lane.killTower(stray);
        assertEquals(12.48, damage(husk), .001);
        lane.resetForRound();
        lane.markWaveStarted(2);
        lane.killTower(wither);
        assertEquals(291.2, husk.currentMaxHealth(), .001);
        lane.killTower(husk);
        lane.resetForRound();
        assertEquals(291.2, husk.health(), .001);
        assertEquals(12.48, damage(husk), .001);
    }

    @Test
    void noGiftsFromSetupDeathsCopiesOrSalesAndNoSkeletonKillScaling() {
        var lane = lane();
        Tower zombie = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 1);
        Tower donor = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 2);
        lane.killTower(donor);
        assertEquals(7, damage(zombie));
        lane.resetForRound();
        Tower copy = create(AdvTowers.T3_RANGED_SKELETON_TOWER, 3);
        copy.markTemporaryCopy(donor.logicalId());
        lane.addTower(copy);
        lane.markWaveStarted(1);
        donor.onNearbyTowerDeath(lane, zombie);
        assertEquals(18, damage(donor));
        lane.killTower(copy);
        lane.removeTower(donor);
        assertEquals(7, damage(zombie));
    }

    @Test
    void legacyUsesBaseStatsKeepsHealthRatioAndStopsAtBothCaps() {
        var lane = lane();
        Tower zombie = place(lane, AdvTowers.T1_ZOMBIE_TOWER, 0);
        Tower wither = place(lane, AdvTowers.T3_MELEE_TOWER, 4);
        Tower stray = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 5);
        for (int round = 1; round <= 18; round++) {
            lane.markWaveStarted(round);
            zombie.syncHealth(zombie.currentMaxHealth() / 2);
            lane.killTower(round <= 9 ? wither : stray);
            assertEquals(120 * (1 + .12 * Math.min(8, round)), zombie.currentMaxHealth(), .001);
            assertEquals(7 * (1 + .08 * Math.clamp(round - 9, 0, 8)), damage(zombie), .001);
            assertEquals(zombie.currentMaxHealth() / 2, zombie.health(), .001);
            lane.resetForRound();
        }
        assertEquals(235.2, zombie.currentMaxHealth(), .001);
        assertEquals(11.48, damage(zombie), .001);
    }

    @Test
    void horseRetainsBothKindsOfStacksAndSplashAfterDeath() {
        var lane = lane();
        var foal = place(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER, 1);
        var bogged = place(lane, AdvTowers.T2_RANGED_SKELETON_TOWER, 2);
        var wither = place(lane, AdvTowers.T3_MELEE_TOWER, 3);
        var stray = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 4);
        lane.markWaveStarted(1);
        lane.killTower(bogged);
        assertEquals(15.25, damage(foal), .001);
        assertTrue(foal.runtimeDetailLines().stream().anyMatch(l -> l.contains("공격력 +5.25") && !l.contains("5.25%")));
        lane.resetForRound();
        var horse = (AdvSkeletonHorseTower) create(AdvTowers.T2_UNDEAD_ANIMAL_TOWER, 1);
        horse.copyFrom(foal, 150);
        lane.replaceTower(foal, horse);
        assertEquals(.06, horse.legacySplashRatio(), .001);
        assertEquals(23.25, damage(horse), .001);
        lane.markWaveStarted(2);
        lane.killTower(wither);
        lane.killTower(stray);
        assertEquals(.18, horse.legacySplashRatio(), .001);
        assertEquals(140, horse.currentMaxHealth(), .001);
        assertEquals(23.25, damage(horse), .001);
        lane.killTower(horse);
        assertEquals(.18, horse.legacySplashRatio(), .001);
        lane.resetForRound();
        assertEquals(140, horse.currentMaxHealth(), .001);
        assertEquals(.18, horse.legacySplashRatio(), .001);
        for (int wave = 3; wave <= 11; wave++) {
            lane.markWaveStarted(wave);
            lane.killTower(wave % 2 == 0 ? wither : stray);
            lane.resetForRound();
            assertEquals(Math.min(.96, .18 + .12 * (wave - 2)), horse.legacySplashRatio(), .001);
        }
        assertTrue(horse.runtimeDetailLines().stream().anyMatch(line -> line.contains("96.0% / 96.0%")));
    }

    @Test
    void horseAndDrownedUseFixedBonusesAndStopAtTheirOwnCaps() {
        var lane = lane();
        var horse = place(lane, AdvTowers.T1_UNDEAD_ANIMAL_TOWER, 1);
        var drowned = place(lane, AdvTowers.T3_ZOMBIE_TOWER, 2);
        var stray = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 3);
        var wither = place(lane, AdvTowers.T3_MELEE_TOWER, 4);
        for (int round = 1; round <= 9; round++) {
            lane.markWaveStarted(round);
            lane.killTower(stray);
            assertEquals(10 + 10.5 * Math.min(round, 8), damage(horse), .001);
            assertEquals(21 * (1 + .08 * Math.min(round, 8)), damage(drowned), .001);
            lane.resetForRound();
        }
        for (int round = 1; round <= 9; round++) {
            lane.markWaveStarted(round + 9);
            drowned.syncHealth(37);
            lane.killTower(wither);
            assertEquals(37 + (round <= 8 ? 50 : 0), drowned.health(), .001);
            assertEquals(400 + 50 * Math.min(round, 8), drowned.currentMaxHealth(), .001);
            assertEquals(110 * (1 + .12 * Math.min(round, 8)), horse.currentMaxHealth(), .001);
            lane.resetForRound();
        }
        assertTrue(drowned.runtimeDetailLines().stream().anyMatch(l -> l.endsWith("체력 +400")));
        assertTrue(horse.type().description().stream().anyMatch(l -> l.contains("스트레이는 +10.5")));
        assertTrue(drowned.type().description().stream().anyMatch(l -> l.contains("강화 위더는 +50")));
    }

    @Test
    void huskHealthStacksConvertToEachDonorsFlatAmountOnDrownedUpgrade() {
        var lane = lane();
        var husk = place(lane, AdvTowers.T2_ZOMBIE_TOWER, 1);
        var wither = place(lane, AdvTowers.T2_MELEE_TOWER, 2);
        var enhanced = place(lane, AdvTowers.T3_MELEE_TOWER, 3);
        lane.markWaveStarted(1);
        lane.killTower(wither);
        lane.killTower(husk);
        lane.resetForRound();
        lane.markWaveStarted(2);
        lane.killTower(enhanced);
        lane.resetForRound();
        assertEquals(260 * 1.18, husk.currentMaxHealth(), .001);
        var drowned = create(AdvTowers.T3_ZOMBIE_TOWER, 1);
        drowned.copyFrom(husk, 200);
        lane.replaceTower(husk, drowned);
        assertEquals(400 + 25 + 50, drowned.currentMaxHealth(), .001);
        assertEquals(475, drowned.health(), .001);
        lane.markWaveStarted(3);
        lane.killTower(wither);
        assertEquals(500, drowned.currentMaxHealth(), .001);
    }

    @Test
    void horseSplashUsesAdvSettingsAndSupportsDisablingEitherStatCap() {
        var id = AdvTowers.T2_UNDEAD_ANIMAL_TOWER.type().id();
        var defaults = TowerBalanceConfig.defaultConfig();
        var merged = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(
                id, Map.of("legacySplashMaxRatio", .50),
                "adv_undead_global", Map.of("horseAttackCap", 0d, "healthCap", .60))).withMissingDefaults(defaults);
        ProductionTowerCatalogs.reloadBuiltIns(merged);
        assertEquals(2, TowerBalanceRuntime.abilityInt(id, "legacySplashTargets"));
        assertFalse(merged.abilities().get(UndeadTowers.T2_UNDEAD_ANIMAL_TOWER.id()).containsKey("legacySplashMaxRatio"));
        var lane = lane();
        var horse = (AdvSkeletonHorseTower) place(lane, AdvTowers.T2_UNDEAD_ANIMAL_TOWER, 1);
        var wither = place(lane, AdvTowers.T3_MELEE_TOWER, 2);
        var stray = place(lane, AdvTowers.T3_RANGED_SKELETON_TOWER, 3);
        lane.markWaveStarted(1);
        lane.killTower(stray);
        assertEquals(18, damage(horse));
        assertEquals(0, horse.legacySplashRatio());
        lane.killTower(wither);
        assertEquals(.1, horse.legacySplashRatio(), .001);
        for (var invalid : List.of(Map.of("legacySplashMaxRatio", 1.1), Map.of("legacySplashTargets", 1.5),
                Map.of("legacySplashTargets", 0d), Map.of("legacySplashRadius", 0d))) {
            var bad = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(id, invalid)).withMissingDefaults(merged);
            assertThrows(IllegalArgumentException.class, () -> TowerBalanceRuntime.apply(bad));
            assertSame(merged, TowerBalanceRuntime.current());
        }
    }

    @Test
    void moltingStartsWeakNeedsSuccessfulRevivalAndCannotUseNormalSpawner() {
        var lane = lane();
        var spider = place(lane, AdvTowers.ENHANCED_SPIDER, 1);
        var spawner = place(lane, AdvTowers.SPAWNER, 0);
        lane.markWaveStarted(1);
        assertEquals(400, spider.currentMaxHealth(), .001);
        for (int i = 0; i < 4; i++) {
            spider.syncHealth(0);
            assertFalse(spider.isDestroyed(lane));
            int wait = 80 + i * 40;
            for (int tick = 1; tick < wait; tick++) spider.tick(lane);
            assertEquals(0, spider.health());
            spider.tick(lane);
            assertEquals(400 + Math.min(3, i + 1) * 150, spider.health(), .001);
            assertEquals(75, spider.modifyIncomingDamage(null, null, 100), .001);
        }
        lane.resetForRound();
        assertEquals(400, spider.health(), .001);
        lane.markWaveStarted(2);
        spider.syncHealth(0);
        assertFalse(spider.isDestroyed(lane));
        lane.killTower(spawner);
        assertTrue(spider.isDestroyed(lane));
        lane.removeTower(spawner);
        lane.addTower(ProductionTowerCatalog.entry(InsectTowers.SPAWNER).orElseThrow()
                .create(owner, TeamId.RED, 1, new GridPosition(0, 64, 0)));
        lane.resetForRound();
        lane.markWaveStarted(3);
        spider.syncHealth(0);
        assertTrue(spider.isDestroyed(lane));
    }

    private Tower place(PlayerLane lane, AdvTowers entry, int x) {
        var tower = create(entry, x);
        tower.recordPlacementEconomy(entry.type().mineralCost(), 1);
        lane.addTower(tower);
        return tower;
    }

    private Tower create(AdvTowers entry, int x) {
        return ProductionTowerCatalog.entry(entry.type()).orElseThrow()
                .create(owner, TeamId.RED, 1, new GridPosition(x, 64, 0));
    }

    private static double damage(Tower tower) {
        return tower.modifyAttackDamage(null, null, tower.type().damage());
    }

    private PlayerLane lane() {
        return new PlayerLane(TeamId.RED, 1, owner, null, new LaneRegionLayout(1,
                new Vec3(.5, 64, .5), List.of(new Vec3(5.5, 64, .5)), new Vec3(10.5, 64, .5),
                BlockBounds.of(new BlockPos(0, 63, 0), new BlockPos(20, 66, 4)),
                List.of(new GridPosition(10, 63, 0))));
    }
}
