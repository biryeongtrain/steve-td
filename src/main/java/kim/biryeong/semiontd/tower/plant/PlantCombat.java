package kim.biryeong.semiontd.tower.plant;

import static kim.biryeong.semiontd.config.TowerBalanceRuntime.ability;
import static kim.biryeong.semiontd.config.TowerBalanceRuntime.abilityTicks;
import static kim.biryeong.semiontd.tower.plant.PlantSoil.*;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.tower.Tower;

public final class PlantCombat {
    private PlantCombat() {}

    private static double soil(PlantSoil soil, String key) {
        return ability(soil.configId(), key, 0);
    }

    private static int time(PlantSoil soil, String key) {
        return abilityTicks(soil.configId(), key, 0);
    }

    private static int globalTicks(String key) {
        return Math.max(1, abilityTicks("plant_global", key));
    }

    private static double skill(Tower tower, GardenerTower.Skill skill, String key) {
        return tower instanceof GardenerTower gardener
                ? ability(tower.type().id(), key + "_" + gardener.level(skill)) : 0;
    }

    public static double[][] profile(Tower tower, int owner, long seed) {
        int role = switch (tower) {
            case PlantTerraformTower ignored -> 1;
            case PlantMineTower ignored -> 3;
            case PandaTower ignored -> 4;
            case GardenerTower ignored -> 5;
            case PlantCombatTower ignored -> 2;
            default -> throw new IllegalArgumentException("Expected a plant tower");
        };
        var type = tower.type();
        String id = type.id();
        var cards = tower.augmentSnapshot();
        var plant = tower instanceof PlantCombatTower member ? member : null;
        PlantSoil soil = plant == null ? PlantTowers.soilOf(type) : plant.standingSoil();
        var entity = tower instanceof PandaTower panda ? panda.runtimeEntity(tower.attachedLane()).orElse(null) : null;
        int dashTicks = entity == null ? PandaTower.ROLL_CLIENT_TICKS : PandaTower.dashTicks(entity);
        double aura = soil(DESERT, "auraRadius");
        if (aura <= 0) {
            aura = Math.max(ability("plant_global", "soilAuraMinRadius"), type.range());
            double cap = ability("plant_global", "soilAuraMaxRadius");
            if (cap > 0) aura = Math.min(aura, cap);
        }
        String spore = "job_plant_towers_g2";
        return new double[][] {
                {role, owner, soil == null ? 0 : soil.ordinal() + 1},
                {tower.health(), tower.cooldownTicksRemaining(), tower.primaryDamageType() == DamageType.MAGIC ? 1 : 0},
                {plant == null ? 0 : plant.growthRounds(),
                        role == 1 ? 0 : PlantAugments.worldTreeBonus(tower), tower.permanentFlatDamageBonus()},
                {(int) (seed >>> 32), (int) seed, dashTicks},
                {Math.max(0, ability(id, "soilPower", 1)),
                        ability("plant_global", "bloomDamagePerTile"), ability("plant_global", "bloomDamageCap")},
                {soil(MEADOW, "maxHealthGrowthPerRound"), soil(MEADOW, "maxHealthGrowthCap"), soil(MEADOW, "growthShareRatio")},
                {soil(MEADOW, "growthShareCap"), soil(PODZOL, "damageGrowthPerRound"), soil(PODZOL, "damageGrowthCap")},
                {soil(PODZOL, "growthShareRatio"), soil(PODZOL, "growthShareCap"), soil(PODZOL, "attackSpeedBonus")},
                {soil(PODZOL, "rangeBonus"), soil(MEADOW, "healPercentPerPulse"), soil(MEADOW, "supportRadius")},
                {globalTicks("soilPulseIntervalTicks"), ability("plant_global", "meadowHealOverlapReduction"), tower.effectBaseMaxHealth()},
                {soil(DESERT, "thornReflectRatio"), aura, soil(DESERT, "attackSpeedReduction")},
                {time(DESERT, "debuffDurationTicks"), globalTicks("environmentTickIntervalTicks"),
                        cards.has("job_plant_towers_s") ? (int) cards.parameter("job_plant_towers_s", "stunTicks", 20) : 0},
                {soil(DESERT, "maxHealthDamagePerSecondPerTile"), soil(DESERT, "maxHealthDamagePerSecondCap"),
                        soil(MYCELIUM, "damageTakenBonusPerTile")},
                {soil(MYCELIUM, "damageTakenBonusCap"), soil(MYCELIUM, "environmentWeakness"),
                        soil(MYCELIUM, "environmentMoveSpeedReduction")},
                {time(MYCELIUM, "environmentDurationTicks"), soil(DESERT, "environmentAttackSpeedReduction"),
                        time(DESERT, "environmentDurationTicks")},
                {ability(id, "critChance", 0),
                        ability(id, "critMultiplier", 0),
                        ability(id, "superCritChance", 0)},
                {ability(id, "superCritMultiplier", 0),
                        ability(id, "splashDamageRatio", 0),
                        ability(id, "splashRadius", 0)},
                {ability(id, "splashConeDegrees", 0),
                        ability(id, "splashMissingHealthRatio", 0),
                        ability(id, "snareMoveSpeedReduction", 0)},
                {abilityTicks(id, "snareDurationTicks", 0),
                        ability(id, "novaDamageRatio", 0),
                        ability(id, "novaRadius", 0)},
                {ability(id, "triggerRadius", 0),
                        abilityTicks(id, "triggerIntervalTicks", 0),
                        abilityTicks(id, "fuseTicks", 0)},
                {ability(id, "explosionRadius", 0),
                        ability(id, "explosionDamageMultiplier", 0),
                        ability(id, "explosionHealthRatio", 0)},
                {abilityTicks(id, "explosionDisableTicks", 0),
                        ability(id, "explosionMoveSpeedReduction", 0),
                        cards.has(spore) ? (int) cards.parameter(spore, "explosions", 3) : 1},
                {(int) cards.parameter(spore, "rearmTicks", 60),
                        cards.parameter(spore, "repeatDamageRatio", .8),
                        ability(id, "chargeDistance", 0)},
                {ability(id, "chargeHealthRatio", 0),
                        ability(id, "chargeHitRadius", 0),
                        ability(id, "chargeKnockback", 0)},
                {abilityTicks(id, "chargeDebuffTicks", 0),
                        ability(id, "chargeAttackSpeedReduction", 0),
                        ability(id, "chargeRangeReduction", 0)},
                {abilityTicks(id, "chargeIntervalTicks", 0),
                        Math.max(type.range(), ability(id, "skillRange", 10)),
                        ability(id, "lineWidth", 0)},
                {ability(id, "lineSplashRatio", 0),
                        skill(tower, GardenerTower.Skill.HEAL, "healRadius"),
                        skill(tower, GardenerTower.Skill.HEAL, "healPerSecond")},
                {(int) skill(tower, GardenerTower.Skill.HEAL, "healDurationTicks"),
                        (int) skill(tower, GardenerTower.Skill.HEAL, "healCooldownTicks"),
                        skill(tower, GardenerTower.Skill.DOMINATE, "dominatePulseRadius")},
                {skill(tower, GardenerTower.Skill.DOMINATE, "dominatePulseRatio"),
                        (int) skill(tower, GardenerTower.Skill.DOMINATE, "dominateDurationTicks"),
                        (int) skill(tower, GardenerTower.Skill.DOMINATE, "dominateCooldownTicks")},
                {skill(tower, GardenerTower.Skill.DRAIN, "drainDamageRatio"),
                        skill(tower, GardenerTower.Skill.DRAIN, "drainRadius"),
                        skill(tower, GardenerTower.Skill.DRAIN, "drainHealRatio")},
                {(int) skill(tower, GardenerTower.Skill.DRAIN, "drainCooldownTicks"),
                        time(MEADOW, "supportDurationTicks"),
                        time(PODZOL, "supportDurationTicks")}
        };
    }

    static double growth(double count, double rate, double cap) {
        if (!CombatRuntime.enabled()) return Math.max(0.0, Math.min(cap, count * rate));
        return CombatRuntime.decide(CombatRule.PLANT_GROW,
                () -> Math.max(0.0, Math.min(cap, count * rate)),
                count, rate, cap);
    }

    static double field(double tiles, double rate, double cap) {
        if (!CombatRuntime.enabled()) return cap > 0.0 ? Math.min(cap, tiles * rate) : tiles * rate;
        return CombatRuntime.decide(CombatRule.PLANT_FIELD,
                () -> cap > 0.0 ? Math.min(cap, tiles * rate) : tiles * rate,
                tiles, rate, cap);
    }

    static double outgoing(double value, double bloom, double growth, double critical) {
        if (!CombatRuntime.enabled()) return value * (1.0 + bloom + growth) * critical;
        return CombatRuntime.decide(CombatRule.PLANT_POWER,
                () -> value * (1.0 + bloom + growth) * critical,
                value, bloom, growth, critical);
    }

    static double thorn(double incoming, double rate, double flat) {
        if (!CombatRuntime.enabled()) return incoming * rate + flat;
        return CombatRuntime.decide(CombatRule.PLANT_THORN,
                () -> incoming * rate + flat,
                incoming, rate, flat);
    }

    static double missing(double lost, double ratio) {
        if (!CombatRuntime.enabled()) return Math.max(0, lost) * Math.max(0, ratio);
        return CombatRuntime.decide(CombatRule.PLANT_HURT,
                () -> Math.max(0, lost) * Math.max(0, ratio),
                lost, ratio);
    }

    static int interval(int base, double bonus, int minimum) {
        if (!CombatRuntime.enabled()) return Math.max(minimum, (int) Math.ceil(base / (1.0 + Math.max(0.0, bonus))));
        return (int) CombatRuntime.decide(CombatRule.PLANT_CAST,
                () -> Math.max(minimum, (int) Math.ceil(base / (1.0 + Math.max(0.0, bonus)))),
                base, bonus, minimum);
    }

    static double burn(double max, double rate, double ticks) {
        if (!CombatRuntime.enabled()) return max * rate * (ticks / 20.0);
        return CombatRuntime.decide(CombatRule.PLANT_BURN,
                () -> max * rate * (ticks / 20.0),
                max, rate, ticks);
    }

    static double scale(double value, double ratio) {
        if (!CombatRuntime.enabled()) return value * ratio;
        return CombatRuntime.decide(CombatRule.PLANT_SHARE,
                () -> value * ratio,
                value, ratio);
    }

    static double blast(double value, double tree, double rate, double hp, double ratio, double bloom) {
        if (!CombatRuntime.enabled()) return (value * (1.0 + tree) * rate + hp * ratio) * (1.0 + bloom);
        return CombatRuntime.decide(CombatRule.PLANT_BLAST,
                () -> (value * (1.0 + tree) * rate + hp * ratio) * (1.0 + bloom),
                value, tree, rate, hp, ratio, bloom);
    }

    static double step(double distance, double ticks) {
        if (!CombatRuntime.enabled()) return distance / Math.max(1, ticks);
        return CombatRuntime.decide(CombatRule.PLANT_STEP,
                () -> distance / Math.max(1, ticks),
                distance, ticks);
    }

    static double overlap(double amount, double reduction) {
        if (!CombatRuntime.enabled()) return amount * Math.max(0, 1.0 - reduction);
        return CombatRuntime.decide(CombatRule.PLANT_OVERLAP,
                () -> amount * Math.max(0, 1.0 - reduction),
                amount, reduction);
    }

    static double square(double radius) {
        if (!CombatRuntime.enabled()) return radius * radius;
        return CombatRuntime.decide(CombatRule.PLANT_RADIUS,
                () -> radius * radius,
                radius);
    }

    static double boost(double base, double rate) {
        if (!CombatRuntime.enabled()) return base * (1.0 + rate);
        return CombatRuntime.decide(CombatRule.PLANT_HEIGHT,
                () -> base * (1.0 + rate),
                base, rate);
    }

    static double crit(double roll, double chance, double multiplier) {
        if (!CombatRuntime.enabled()) return roll < chance ? Math.max(1, multiplier) : 1.0;
        return CombatRuntime.decide(CombatRule.PLANT_CYCLE,
                () -> roll < chance ? Math.max(1, multiplier) : 1.0,
                roll, chance, multiplier);
    }

    static double pool(double damage, double rate, double count) {
        if (!CombatRuntime.enabled()) return damage * rate / Math.max(1, count);
        return CombatRuntime.decide(CombatRule.PLANT_POOL,
                () -> damage * rate / Math.max(1, count),
                damage, rate, count);
    }
}
