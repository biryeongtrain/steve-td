package kim.biryeong.semiontd.config;

import java.util.Map;
import kim.biryeong.semiontd.tower.adv.AdvTowers;

final class AdvTowerBalance {
    private AdvTowerBalance() {}

    static void addAbilities(Map<String, Map<String, Double>> abilities) {
        abilities.put("adv_animal_global", Map.of("fullStackSurvivorMultiplier", 2.0));
        abilities.put(AdvTowers.T1_PIG_TOWER.type().id(), Map.ofEntries(
                Map.entry("damagePerStack", 2.5),
                Map.entry("maxStacks", 2.0),
                Map.entry("healthPerStack", 12.0)
        ));
        abilities.put(AdvTowers.T2_PIG_TOWER.type().id(), Map.ofEntries(
                Map.entry("damagePerStack", 5.0),
                Map.entry("healthPerStack", 25.0),
                Map.entry("maxStacks", 2.0),
                Map.entry("damageReduction", 0.1)
        ));
        abilities.put(AdvTowers.T3_PIG_TOWER.type().id(), Map.ofEntries(
                Map.entry("damagePerStack", 12.0),
                Map.entry("splashRadius", 1.0),
                Map.entry("healthPerStack", 70.0),
                Map.entry("maxStacks", 2.0),
                Map.entry("damageReduction", 0.3),
                Map.entry("splashDamageRatio", 0.5)
        ));
        abilities.put(AdvTowers.T4_PIG_LEADER_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStacks", 2.0),
                Map.entry("healthPerStack", 75.0),
                Map.entry("damagePerStack", 13.0),
                Map.entry("damageReduction", 0.3),
                Map.entry("splashRadius", 1.0),
                Map.entry("splashDamageRatio", 0.5),
                Map.entry("leaderMaxHealthBonus", 0.15),
                Map.entry("leaderDamageReductionBonus", 0.05)
        ));
        abilities.put(AdvTowers.T1_WOLF_TOWER.type().id(), Map.ofEntries(
                Map.entry("intervalReductionPerStack", 1.25),
                Map.entry("damagePerStack", 2.0),
                Map.entry("maxStacks", 4.0)
        ));
        abilities.put(AdvTowers.T2_WOLF_DPS_TOWER.type().id(), Map.ofEntries(
                Map.entry("damagePerStack", 4.0),
                Map.entry("splashRadius", 1.25),
                Map.entry("intervalReductionPerStack", 1.25),
                Map.entry("maxStacks", 4.0),
                Map.entry("maxStackExtraIntervalReduction", 3.0),
                Map.entry("splashDamageRatio", 0.5)
        ));
        abilities.put(AdvTowers.T3_WOLF_DPS_TOWER.type().id(), Map.ofEntries(
                Map.entry("splashRadius", 2.0),
                Map.entry("maxStackDamageBonus", 5.0),
                Map.entry("maxStacks", 4.0),
                Map.entry("maxStackExtraIntervalReduction", 5.0),
                Map.entry("splashDamageRatio", 0.75),
                Map.entry("intervalReductionPerStack", 1.25),
                Map.entry("damagePerStack", 7.0)
        ));
        abilities.put(AdvTowers.T4_WOLF_LEADER_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStacks", 4.0),
                Map.entry("damagePerStack", 8.0),
                Map.entry("intervalReductionPerStack", 1.25),
                Map.entry("splashRadius", 2.0),
                Map.entry("splashDamageRatio", 0.75),
                Map.entry("maxStackExtraIntervalReduction", 5.0),
                Map.entry("maxStackDamageBonus", 5.0),
                Map.entry("leaderAttackIntervalReductionTicks", 1.0),
                Map.entry("leaderSplashDamageRatioBonus", 0.1)
        ));
        abilities.put(AdvTowers.T1_RABBIT_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStacks", 4.0),
                Map.entry("damagePerStack", 2.5)
        ));
        abilities.put(AdvTowers.T2_RABBIT_TOWER.type().id(), Map.ofEntries(
                Map.entry("damagePerStack", 5.0),
                Map.entry("maxStacks", 4.0),
                Map.entry("maxStackExtraIntervalReduction", 5.0)
        ));
        abilities.put(AdvTowers.T3_RABBIT_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStackExtraIntervalReduction", 5.0),
                Map.entry("damagePerStack", 8.0),
                Map.entry("maxStacks", 4.0),
                Map.entry("extraAttackDamageRatio", 1.5)
        ));
        abilities.put(AdvTowers.T4_RABBIT_LEADER_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStacks", 4.0),
                Map.entry("damagePerStack", 9.0),
                Map.entry("maxStackExtraIntervalReduction", 5.0),
                Map.entry("extraAttackDamageRatio", 1.5),
                Map.entry("leaderDamageBonus", 0.08),
                Map.entry("leaderRangeBonus", 1.0)
        ));
        abilities.put(AdvTowers.T1_FOX_TOWER.type().id(), Map.ofEntries(
                Map.entry("executeDamageBonusPerStack", 0.2),
                Map.entry("executeHealthThreshold", 0.3),
                Map.entry("maxStacks", 4.0),
                Map.entry("executeDamageBonusRatio", 0.5),
                Map.entry("executeThresholdPerStack", 0.02),
                Map.entry("maxExecuteHealthThreshold", 0.4),
                Map.entry("killBonusDamage", 0.1),
                Map.entry("killBonusDamageCap", 10.0)
        ));
        abilities.put(AdvTowers.T2_FOX_TOWER.type().id(), Map.ofEntries(
                Map.entry("executeDamageBonusPerStack", 0.22),
                Map.entry("executeHealthThreshold", 0.35),
                Map.entry("maxStacks", 4.0),
                Map.entry("executeDamageBonusRatio", 0.5),
                Map.entry("executeThresholdPerStack", 0.025),
                Map.entry("maxExecuteHealthThreshold", 0.5),
                Map.entry("killBonusDamage", 0.2),
                Map.entry("killBonusDamageCap", 20.0)
        ));
        abilities.put(AdvTowers.T3_FOX_TOWER.type().id(), Map.ofEntries(
                Map.entry("executeDamageBonusPerStack", 0.24),
                Map.entry("executeHealthThreshold", 0.4),
                Map.entry("maxStacks", 4.0),
                Map.entry("executeDamageBonusRatio", 0.75),
                Map.entry("executeThresholdPerStack", 0.04),
                Map.entry("maxExecuteHealthThreshold", 0.6),
                Map.entry("killBonusDamage", 0.4),
                Map.entry("killBonusDamageCap", 40.0)
        ));
        abilities.put(AdvTowers.T4_FOX_LEADER_TOWER.type().id(), Map.ofEntries(
                Map.entry("maxStacks", 4.0),
                Map.entry("executeHealthThreshold", 0.4),
                Map.entry("executeThresholdPerStack", 0.04),
                Map.entry("maxExecuteHealthThreshold", 0.6),
                Map.entry("executeDamageBonusRatio", 0.75),
                Map.entry("executeDamageBonusPerStack", 0.25),
                Map.entry("killBonusDamage", 0.4),
                Map.entry("killBonusDamageCap", 40.0),
                Map.entry("leaderExecuteThresholdBonus", 0.05),
                Map.entry("leaderExecuteThresholdCap", 0.65),
                Map.entry("leaderExecuteDamageBonus", 0.25)
        ));
        abilities.put(AdvTowers.T1_ZOMBIE_TOWER.type().id(), Map.ofEntries(
                Map.entry("killDamageBoost", 2.0),
                Map.entry("damageBoostTicks", 100.0),
                Map.entry("lifeStealRatio", 0.2)
        ));
        abilities.put(AdvTowers.T2_ZOMBIE_TOWER.type().id(), Map.ofEntries(
                Map.entry("damageBoostTicks", 100.0),
                Map.entry("thornHealPerHit", 2.0),
                Map.entry("damageBoostOnHit", 2.5),
                Map.entry("thornRadius", 3.0),
                Map.entry("lifeStealRatio", 0.25),
                Map.entry("thornCooldownTicks", 80.0)
        ));
        abilities.put(AdvTowers.T3_ZOMBIE_TOWER.type().id(), Map.ofEntries(
                Map.entry("lifeStealRatio", 0.4),
                Map.entry("thornRadius", 4.0),
                Map.entry("thornCooldownTicks", 50.0),
                Map.entry("thornHealPerHit", 2.0),
                Map.entry("damageBoostOnHit", 8.0),
                Map.entry("damageBoostTicks", 100.0),
                Map.entry("lastStandTicks", 40.0)
        ));
        abilities.put(AdvTowers.T2_RANGED_SKELETON_TOWER.type().id(), Map.ofEntries(
                Map.entry("extraTargets", 1.0),
                Map.entry("lifeStealRatio", 0.1),
                Map.entry("extraTargetRangeBonus", 2.0),
                Map.entry("legacyRadius", 6.0),
                Map.entry("legacyBonus", 0.04),
                Map.entry("legacyHorseAttack", 5.25)
        ));
        abilities.put(AdvTowers.T2_MELEE_TOWER.type().id(), Map.ofEntries(
                Map.entry("splashRadius", 1.25),
                Map.entry("splashDamageRatio", 0.6),
                Map.entry("lifeStealRatio", 0.07),
                Map.entry("legacyRadius", 5.0),
                Map.entry("legacyBonus", 0.06),
                Map.entry("legacyDrownedHealth", 25.0)
        ));
        abilities.put(AdvTowers.T3_RANGED_SKELETON_TOWER.type().id(), Map.ofEntries(
                Map.entry("extraTargets", 2.0),
                Map.entry("lifeStealRatio", 0.2),
                Map.entry("extraTargetRangeBonus", 2.0),
                Map.entry("legacyRadius", 6.0),
                Map.entry("legacyBonus", 0.08),
                Map.entry("legacyHorseAttack", 10.5)
        ));
        abilities.put(AdvTowers.T3_MELEE_TOWER.type().id(), Map.ofEntries(
                Map.entry("splashRadius", 1.75),
                Map.entry("splashDamageRatio", 0.75),
                Map.entry("lifeStealRatio", 0.125),
                Map.entry("legacyRadius", 5.0),
                Map.entry("legacyBonus", 0.12),
                Map.entry("legacyDrownedHealth", 50.0)
        ));
        abilities.put(AdvTowers.T1_UNDEAD_ANIMAL_TOWER.type().id(), Map.ofEntries(
                Map.entry("radius", 4.0),
                Map.entry("debuffDurationTicks", 40.0),
                Map.entry("attackDamageReduction", 0.1),
                Map.entry("scanIntervalTicks", 100.0)
        ));
        abilities.put(AdvTowers.T2_UNDEAD_ANIMAL_TOWER.type().id(), Map.ofEntries(
                Map.entry("debuffDurationTicks", 40.0),
                Map.entry("radius", 4.0),
                Map.entry("scanIntervalTicks", 100.0),
                Map.entry("attackDamageReduction", 0.2),
                Map.entry("towerDamageTakenBonus", 0.1),
                Map.entry("legacySplashRadius", 2.5),
                Map.entry("legacySplashTargets", 2.0),
                Map.entry("legacySplashMaxRatio", 0.96)
        ));
        abilities.put(AdvTowers.CAVE_SPIDER.type().id(), Map.ofEntries(
                Map.entry("damageReduction", 0.08)
        ));
        abilities.put(AdvTowers.SPIDER.type().id(), Map.ofEntries(
                Map.entry("damageReduction", 0.16)
        ));
        abilities.put(AdvTowers.ENHANCED_SPIDER.type().id(), Map.ofEntries(
                Map.entry("damageReduction", 0.25)
        ));
        abilities.put(AdvTowers.SPAWNER.type().id(), Map.ofEntries(
                Map.entry("reviveRadius", 6.0)
        ));
        abilities.put("adv_undead_global", Map.ofEntries(
                Map.entry("attackCap", 0.64),
                Map.entry("healthCap", 0.96),
                Map.entry("horseAttackCap", 84.0),
                Map.entry("drownedHealthCap", 400.0)
        ));
        abilities.put("adv_insect_global", Map.ofEntries(
                Map.entry("reviveIncrementTicks", 40.0),
                Map.entry("reviveBaseTicks", 80.0),
                Map.entry("radiusVfxIntervalTicks", 80.0),
                Map.entry("beeReviveBaseTicks", 40.0),
                Map.entry("beeReviveIncrementTicks", 30.0),
                Map.entry("deathExplosionHealthRatio", 0.5),
                Map.entry("deathExplosionRadius", 3.0),
                Map.entry("tier1DeathExplosionHealthRatio", 0.25),
                Map.entry("tier2DeathExplosionHealthRatio", 0.4),
                Map.entry("tier1DeathExplosionRadius", 2.0),
                Map.entry("contactDetonationRange", 1.5),
                Map.entry("initialHealthRatio", 0.8),
                Map.entry("healthPerRevival", 0.3)
        ));
        abilities.put("adv_queen_global", Map.ofEntries(
                Map.entry("shrinkFactorPerPoint", 0.98),
                Map.entry("minimumStatScale", 0.2),
                Map.entry("minimumVisualScale", 0.5),
                Map.entry("queenShrinkPoints", 7.0),
                Map.entry("cardShrinkPoints", 0.75),
                Map.entry("cardDeathShrinkPoints", 1.5),
                Map.entry("cardDeathRadius", 3.0),
                Map.entry("heartHealIntervalTicks", 60.0),
                Map.entry("heartHealAmount", 12.0),
                Map.entry("heartHealRadius", 5.0),
                Map.entry("clubDamageReduction", 0.15),
                Map.entry("pokerDamageReductionCap", 0.4),
                Map.entry("cardSplashRadius", 2.0),
                Map.entry("cardSplashExtraTargets", 5.0),
                Map.entry("spadeRadius", 2.5),
                Map.entry("spadeExtraTargets", 5.0),
                Map.entry("giantChargeTicks", 400.0),
                Map.entry("giantAccelerationRadius", 6.0),
                Map.entry("giantAccelerationMemoryTicks", 40.0),
                Map.entry("giantExecutionVisualShrink", 0.2),
                Map.entry("giantInitialExecutionHealth", 5.0),
                Map.entry("giantExecutionGrowthRatio", 0.05),
                Map.entry("giantGrowthTargetCapMultiplier", 2.0),
                Map.entry("queenMaxHealthPerRound", 8.0),
                Map.entry("queenPokerHealthBonusCap", 3.0),
                Map.entry("cardPokerFlatHealthBonusCap", 250.0),
                Map.entry("giantContactRadius", 4.0),
                Map.entry("giantSpeed", 0.65),
                Map.entry("giantSlow", 0.55),
                Map.entry("giantSlowTicks", 40.0),
                Map.entry("rangeVfxIntervalTicks", 80.0),
                Map.entry("card.heart.maxHealth", 70.0),
                Map.entry("card.heart.range", 6.0),
                Map.entry("card.heart.intervalTicks", 18.0),
                Map.entry("card.heart.aggro", 55.0),
                Map.entry("card.diamond.maxHealth", 50.0),
                Map.entry("card.diamond.range", 8.0),
                Map.entry("card.diamond.intervalTicks", 10.0),
                Map.entry("card.diamond.aggro", 45.0),
                Map.entry("card.club.maxHealth", 140.0),
                Map.entry("card.club.range", 2.5),
                Map.entry("card.club.intervalTicks", 24.0),
                Map.entry("card.club.aggro", 110.0),
                Map.entry("card.spade.maxHealth", 85.0),
                Map.entry("card.spade.range", 3.0),
                Map.entry("card.spade.intervalTicks", 17.0),
                Map.entry("card.spade.aggro", 80.0),
                Map.entry("jokerBonusCap", 0.4),
                Map.entry("low6", 1.0),
                Map.entry("low7", 0.65),
                Map.entry("low8", 0.4),
                Map.entry("low9", 0.25),
                Map.entry("low10", 0.15),
                Map.entry("low11", 0.1),
                Map.entry("low12", 0.05),
                Map.entry("low13", 0.05)
        ));
    }
}
