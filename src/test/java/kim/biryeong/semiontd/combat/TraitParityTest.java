package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TraitBalanceConfig;
import kim.biryeong.semiontd.config.TraitBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.trait.BuiltInTraits;
import kim.biryeong.semiontd.trait.SemionTrait;
import kim.biryeong.semiontd.trait.TraitEffects;
import kim.biryeong.semiontd.trait.TraitLoadout;
import kim.biryeong.semiontd.trait.TraitRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class TraitParityTest {
    @Test
    void everyPairOfTraitSlotsAgreesAfterBalanceReload() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInTraits.register();
        var original = TraitBalanceRuntime.current();
        var ids = TraitRegistry.all().stream().map(SemionTrait::id).toList();
        assertTrue(ids.size() >= 20);
        List<TraitLoadout> pairs = new ArrayList<>();
        for (var main : ids) {
            for (var secondary : ids) {
                pairs.add(new TraitLoadout(main, secondary));
            }
        }
        var changed = new TraitBalanceConfig(Map.of(
                "weekly_holiday_pay", Map.of("intervalSeconds", 12.5, "incomeRatio", 0.275),
                "performance_bonus", Map.of("firstPayoutRound", 4.0, "teamIncomeRatio", 0.33),
                "opening_salvo", Map.of("durationSeconds", 3.0),
                "strength_in_numbers", Map.of("damageBonusPerTower", 0.38),
                "supply_depot", Map.of("towerLimitBonus", 5.0),
                "ignite", Map.of("flatDamagePerTick", 0.25, "durationSeconds", 0.025),
                "fortitude", Map.of("maxHealthBonus", 0.22)));
        var configs = List.of(original, changed, original);
        try {
            var baseline = configs.stream().map(config -> {
                TraitBalanceRuntime.apply(config);
                return scenarios(pairs);
            }).toList();
            CombatRuntime.start();
            assertTrue(CombatRuntime.enabled());
            for (int i = 0; i < configs.size(); i++) {
                TraitBalanceRuntime.apply(configs.get(i));
                for (int repeat = 0; repeat < 2; repeat++) {
                    var results = scenarios(pairs);
                    CombatRuntime.finishTick();
                    for (int index = 0; index < pairs.size(); index++) {
                        assertEquals(baseline.get(i).get(index), results.get(index), pairs.get(index).toString());
                    }
                }
            }
        } finally {
            TraitBalanceRuntime.apply(original);
            CombatRuntime.stop();
        }
    }

    private static List<List<Number>> scenarios(List<TraitLoadout> pairs) {
        var target = new Monster("trait-test", TeamId.RED, 1, Optional.empty(), Optional.empty(), 1000, 0, 10,
                AttackKind.MELEE, "minecraft:zombie", 10);
        return pairs.stream().map(choice -> List.<Number>of(
                TraitEffects.startingMineralBonus(choice),
                TraitEffects.cleanLaneBonus(choice, 825),
                TraitEffects.sellRefundRate(choice, true),
                TraitEffects.sellRefundRate(choice, false),
                TraitEffects.incomeAttackDamageMultiplier(choice),
                TraitEffects.incomeAttackSpeedMultiplier(choice),
                TraitEffects.incomeTargetDamageBonus(choice),
                TraitEffects.waveTargetDamageBonus(choice),
                TraitEffects.openingAttackSpeedBonus(choice),
                TraitEffects.openingAttackSpeedDurationTicks(),
                TraitEffects.towerLimitBonus(choice),
                TraitEffects.towerMaxHealthBonus(choice, null),
                TraitEffects.doubleEdgedOutgoingDamageBonus(choice),
                TraitEffects.doubleEdgedIncomingDamageBonus(choice),
                TraitEffects.transcendenceActivationDelayTicks(),
                TraitEffects.transcendenceDamageBonus(choice),
                TraitEffects.weeklyHolidayPayIntervalTicks(),
                TraitEffects.weeklyHolidayPay(choice, 600),
                TraitEffects.performanceBonus(choice, 1245, 2),
                TraitEffects.performanceBonus(choice, 1245, 4),
                TraitEffects.conditionalTargetDamageBonus(choice, target, true),
                TraitEffects.igniteDamagePerTick(choice, 89, 12),
                TraitEffects.igniteDurationTicks(),
                TraitEffects.igniteTickIntervalTicks()
        )).toList();
    }
}
