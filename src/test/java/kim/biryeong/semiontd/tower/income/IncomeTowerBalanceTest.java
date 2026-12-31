package kim.biryeong.semiontd.tower.income;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import kim.biryeong.semiontd.config.SummonConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.summon.SummonBalancePolicy;
import kim.biryeong.semiontd.tower.demonlord.DemonLordTowers;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class IncomeTowerBalanceTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void levelCostsIncomeAndStatsGrowPerLevel() {
        assertEquals(100, IncomeTowerBalance.upgradeCost(100, 1));
        assertEquals(150, IncomeTowerBalance.upgradeCost(100, 2));
        assertEquals(250, IncomeTowerBalance.upgradeCost(100, 4));
        assertEquals(3, IncomeTowerBalance.incomeAt(3, 1));
        assertEquals(15, IncomeTowerBalance.incomeAt(3, 5));
        assertEquals(0.85, IncomeTowerBalance.statMultiplier(1), 1.0E-9);
        assertEquals(2.04, IncomeTowerBalance.statMultiplier(5), 1.0E-9);
        assertEquals(55, IncomeTowerBalance.sellRefund(110));
    }

    @Test
    void enemyDispatchMatchesGuardsByDefaultAndCanBeTunedSeparately() {
        var original = TowerBalanceRuntime.current();
        var defaults = TowerBalanceConfig.defaultConfig();
        var wave = new IncomeTowerBalance.RoundScale(7.5, 5.0);
        try {
            TowerBalanceRuntime.apply(defaults);
            double[] ratios = {0.85, 1.1475, 1.445, 1.7425, 2.04};
            for (int level = 1; level <= IncomeTowerBalance.MAX_LEVEL; level++) {
                var enemy = IncomeTowerBalance.dispatchScale(wave, level, true);
                var ally = IncomeTowerBalance.dispatchScale(wave, level, false);
                double growth = 0.85 * (1.0 + 0.35 * (level - 1));
                assertEquals(7.5 * growth, ally.health(), 1.0E-9);
                assertEquals(5.0 * growth, ally.attackDamage(), 1.0E-9);
                assertEquals(wave.health() * ratios[level - 1], enemy.health(), 1.0E-9);
                assertEquals(wave.attackDamage() * ratios[level - 1], enemy.attackDamage(), 1.0E-9);
            }
            for (double step : new double[] {0.0, 0.03}) {
                var custom = new TowerBalanceConfig(Map.of(), Map.of(),
                        Map.of(DemonLordTowers.GLOBAL_CONFIG_ID, Map.of(
                                "enemyDispatchStatRatio", 0.80, "enemyDispatchRatioPerLevel", step)));
                TowerBalanceRuntime.apply(custom.withMissingDefaults(defaults));
                var enemy = IncomeTowerBalance.dispatchScale(wave, 5, true);
                assertEquals(7.5 * (0.80 + step * 4), enemy.health(), 1.0E-9);
                assertEquals(5.0 * (0.80 + step * 4), enemy.attackDamage(), 1.0E-9);
                assertEquals(7.5 * 0.85, IncomeTowerBalance.dispatchScale(wave, 1, false).health(), 1.0E-9);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
    }

    @Test
    void unitsFollowTheOrdinarySummonRoundCurve() {
        assertEquals(IncomeTowerBalance.RoundScale.NONE, IncomeTowerBalance.roundScale(0));
        assertEquals(IncomeTowerBalance.RoundScale.NONE, IncomeTowerBalance.roundScale(1));
        for (int round = 1; round <= 40; round++) {
            var scale = IncomeTowerBalance.roundScale(round);
            assertEquals(SummonBalancePolicy.summonHealthMultiplier(round), scale.health(), 1.0E-9);
            assertEquals(SummonBalancePolicy.summonAttackDamageMultiplier(round), scale.attackDamage(), 1.0E-9);
        }
    }

    @Test
    void bundledOgreReachesTheIntendedLateRoundStats() {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var ogre = SummonConfig.defaultConfig().summons().get("ogre_champion");
            for (boolean enemyLane : new boolean[] {true, false}) {
                var scale = IncomeTowerBalance.dispatchScale(IncomeTowerBalance.roundScale(20), 5, enemyLane);
                assertEquals(590 * 0.85 * 2.4 * 2.25, ogre.maxHealth() * scale.health(), 1.0E-6);
                assertEquals(42 * 0.85 * 2.4 * 2.4, ogre.attackDamage() * scale.attackDamage(), 1.0E-6);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
    }

    /** 비싼 유닛일수록 타워 수를 더 차지하고, 번들 설정과 코드 기본값이 같습니다. */
    @Test
    void expensiveIncomeTowersTakeMoreTowerSlots() {
        kim.biryeong.semiontd.config.TowerBalanceConfig bundled = kim.biryeong.semiontd.config.TowerBalanceConfig.defaultConfig();
        kim.biryeong.semiontd.config.TowerBalanceConfig code = kim.biryeong.semiontd.config.TowerBalanceConfig.codeDefaults();
        for (String id : IncomeTowerBalance.UNIT_IDS) {
            String towerId = IncomeTowerBalance.towerId(id);
            double slots = bundled.ability(towerId, kim.biryeong.semiontd.tower.TowerCapacity.CONFIG_KEY, -1);
            assertTrue(slots >= 1.0, id + " must take at least one slot");
            assertEquals(code.abilities().get(towerId), bundled.abilities().get(towerId), id + " drifted between code and bundle");
        }
        assertEquals(1.0, bundled.ability(IncomeTowerBalance.towerId("goblin_scout"), "towerSlotCost", -1));
        assertEquals(3.0, bundled.ability(IncomeTowerBalance.towerId("ogre_champion"), "towerSlotCost", -1));
    }

    @Test
    void invasionUnitStatsMatchOrdinarySummonsWithoutEconomyChanges() {
        SummonConfig defaults = SummonConfig.defaultConfig();
        double[] health = {27, 66, 84, 102, 160, 205, 230, 350, 390, 490, 590};
        double[] damage = {2.3, 5.5, 7, 9, 13, 13, 15, 23, 25, 33, 42};
        long[] costs = {35, 110, 140, 170, 230, 290, 350, 420, 470, 590, 710};
        long[] income = {2, 5, 6, 8, 10, 13, 15, 18, 20, 25, 30};
        for (int i = 0; i < health.length; i++) {
            String id = IncomeTowerBalance.UNIT_IDS.get(i);
            var unit = defaults.summons().get(id);
            assertEquals(health[i], unit.maxHealth(), 1.0e-9, id);
            assertEquals(damage[i], unit.attackDamage(), 1.0e-9, id);
            assertEquals(costs[i], unit.emeraldCost(), id);
            assertEquals(income[i], unit.incomeGain(), id);
        }
        assertEquals(IncomeTowerBalance.UNIT_IDS.size(), health.length);
    }

    @Test
    void everyIncomeTowerUnitHasAnInvasionModelInTheDefaults() {
        SummonConfig defaults = SummonConfig.defaultConfig();
        for (String id : IncomeTowerBalance.UNIT_IDS) {
            SummonConfig.SummonDefinition definition = defaults.summons().get(id);
            assertTrue(definition != null && definition.enabled(), "Missing default summon " + id);
            if ("creaking".equals(id)) {
                // The creaking keeps the vanilla model instead of a Blockbench one.
                assertEquals("minecraft:creaking", definition.entityTypeId());
                assertEquals(null, definition.blockbenchModelId());
            } else {
                assertEquals("semion-td:invasion/" + id, definition.blockbenchModelId());
            }
            assertTrue(definition.emeraldCost() > 0 && definition.incomeGain() > 0, "Unit " + id + " must cost and pay.");
        }
    }
}
