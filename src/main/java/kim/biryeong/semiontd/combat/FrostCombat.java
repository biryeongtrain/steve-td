package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adversary.AdversaryRivalTower;
import kim.biryeong.semiontd.tower.frost.FrostAugments;
import kim.biryeong.semiontd.tower.frost.FrostBalance;
import kim.biryeong.semiontd.tower.frost.FrostCoolingTower;
import kim.biryeong.semiontd.tower.frost.FrostTowers;

/** Snapshot a placed Frost tower with its current balance, lane axis and wave augments. */
public final class FrostCombat {
    private FrostCombat() {}

    public static void target(CombatMatch match, int slot, Monster monster) {
        match.frostEnemy(slot, monster.senderTeam().isPresent(), AdversaryRivalTower.kindOf(monster).isPresent());
    }

    private static int role(TowerType type) {
        if (FrostTowers.isVanguard(type)) return FrostTowers.DONGTAE.id().equals(type.id()) ? 1 : 0;
        if (FrostTowers.isFrozenDumpling(type)) return 2;
        if (FrostTowers.isIceBreaker(type)) return FrostTowers.ICE_BREAKER_T3.id().equals(type.id()) ? 4 : 3;
        if (FrostTowers.isIcebox(type)) return 5;
        if (FrostTowers.isEmissionCoolingDevice(type)) return 6;
        if (FrostTowers.isEruptionCoolingDevice(type)) return FrostTowers.isExpandedEruptionCoolingDevice(type) ? 8 : 7;
        throw new IllegalArgumentException("Unknown Frost tower " + type.id());
    }

    private static double reduction(TowerType type, int count) {
        if (FrostTowers.isVanguard(type)) return FrostBalance.vanguardDamageReduction(type, count);
        return FrostTowers.isIcebox(type) ? FrostBalance.healerDamageReduction(count) : 0;
    }

    public static void configure(CombatMatch match, int slot, Tower tower, LaneRegionLayout layout) {
        var type = tower.type();
        var direction = FrostCoolingTower.waveDirection(layout).normalize();
        var cards = tower.augmentSnapshot();
        var ice = FrostAugments.ICE;
        var thaw = FrostAugments.THAW;
        var age = FrostAugments.AGE;
        int first = FrostBalance.firstThreshold();
        int second = FrostBalance.secondThreshold();
        int third = FrostBalance.thirdThreshold();
        match.frost(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), role(type), direction.x},
                {direction.z, FrostBalance.chillThreshold(), FrostBalance.chillPerHit()},
                {FrostBalance.refrigerantDamageReduction(), FrostBalance.refrigerantAttackSpeedReduction(),
                        FrostBalance.thawMaxHealthDamage()},
                {Math.max(.01, FrostBalance.coolingWaveRange(type)), Math.max(.01, FrostBalance.coolingWaveWidth(type)),
                        FrostAugments.emissionChill(tower)},
                {first, second, third},
                {reduction(type, first), reduction(type, second), reduction(type, third)},
                {FrostBalance.splashRadius(type), FrostBalance.frozenFoodDamageBonusAt3(type),
                        FrostBalance.frozenFoodSplashRadiusBonusAt6()},
                {FrostBalance.frozenFoodIncomeDamageBonusAt9(type), FrostBalance.frozenFoodRefrigerantBonusAttacks(),
                        FrostBalance.fullyFrozenDamageReduction()},
                {FrostBalance.fullyFrozenDurationTicks(), FrostBalance.fullyFrozenChillRadius(),
                        FrostBalance.healerCoolingAdvanceTicks()},
                {TowerBalanceRuntime.ability(type.id(), "healAmount", 0), TowerBalanceRuntime.ability(type.id(), "healRadius", 6),
                        TowerBalanceRuntime.abilityTicks(type.id(), "healIntervalTicks", 100)},
                {TowerBalanceRuntime.abilityTicks(type.id(), "damageReductionTicks", 100),
                        FrostBalance.healerRefrigerantPulseMultiplier(), FrostBalance.eruptionMaxStacks()},
                {FrostBalance.eruptionStacksForFamilyCount(first), FrostBalance.eruptionStacksForFamilyCount(second),
                        FrostBalance.eruptionStacksForFamilyCount(third)},
                {FrostBalance.eruptionDamageReduction(1, true), FrostBalance.eruptionAttackSpeedReduction(1, true),
                        FrostBalance.eruptionDamageReduction(1, false)},
                {FrostBalance.eruptionAttackSpeedReduction(1, false), FrostBalance.eruptionAuraDurationTicks(),
                        FrostBalance.eruptionAuraRefreshTicks()},
                {FrostBalance.fullOperationRequiredActivations(), FrostBalance.fullOperationMaxActivationsPerFamily(),
                        FrostBalance.fullOperationEruptionChill()},
                {FrostBalance.fullOperationDurationTicks(), FrostBalance.fullOperationDamageReduction(),
                        FrostBalance.fullOperationFixedAttackDamage()},
                {FrostBalance.fullOperationChillIntervalTicks(), FrostBalance.fullOperationChillPerPulse(),
                        FrostBalance.fullOperationAreaRadius()},
                {cards.has(ice) ? (int) cards.parameter(ice, "durationTicks", 80) : 0,
                        cards.parameter(ice, "radius", 2), cards.parameter(ice, "slow", .3)},
                {(int) cards.parameter(thaw, "cooldownTicks", 60), cards.parameter(thaw, "damageRatio", 3),
                        cards.parameter(thaw, "radius", 3)},
                {cards.has(thaw) ? (int) cards.parameter(thaw, "maxTargets", 12) : 0,
                        cards.has(age) ? (int) cards.parameter(age, "intervalTicks", 40) : 0, cards.parameter(age, "chill", .25)},
                {cards.parameter(age, "radius", 3), (int) cards.parameter(age, "maxSources", 3),
                        (int) cards.parameter(age, "maxTargets", 8)},
                {(int) cards.parameter(age, "stunTicks", 40), (int) cards.parameter(age, "stunCooldownTicks", 160), 0}
        });
    }
}
