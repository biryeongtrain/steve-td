package kim.biryeong.semiontd.tower.hero;

import static kim.biryeong.semiontd.tower.hero.HeroPartyBalance.*;
import static kim.biryeong.semiontd.tower.hero.HeroTower.*;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.entity.monster.DamageType;
import net.minecraft.world.phys.Vec3;

public final class HeroCombat {
    private HeroCombat() {}

    /** Weapon upgrades and quest rewards are resolved by the server before capturing the party. */
    public static double[][] profile(HeroPartyTower tower, int owner) {
        var state = tower.state();
        var type = tower.type();
        var id = type.id();
        var role = HeroPartyTowers.role(type).orElse(null);
        var hero = tower instanceof HeroTower h ? h : null;
        var weapon = state.equippedWeapon();
        int level = state.weaponLevel(weapon);
        var cards = tower.augmentSnapshot();
        boolean legend = hero != null && cards.has(LEGEND);
        boolean party = hero != null && cards.has(PARTY_ATTACK);
        var look = tower.runtimeEntity(tower.attachedLane())
                .map(a -> a.getLookAngle().multiply(1, 0, 1).normalize()).orElse(Vec3.ZERO);
        return new double[][] {
                {role == null ? 0 : role.ordinal() + 1,
                        owner,
                        hero == null ? HeroPartyTowers.tier(type) : level},
                {tower.health(),
                        state.adventurePoints(),
                        tower.permanentFlatDamageBonus()},
                {global("adventureDamagePerPoint", .003),
                        global("adventureHealingPerPoint", .003),
                        global("adventureHealthPerPoint", .0045)},
                {armorHealth(state.armorLevel()),
                        armorReduction(state.armorLevel()),
                        focusFireReductionPerExtraAttacker()},
                {focusFireReductionCap(),
                        weapon.ordinal() + 1,
                        hero == null ? 0 : hero.weaponEffectLevel()},
                {weaponDamage(weapon),
                        weaponMultiplier(level),
                        hero == null ? 1 : hero.weaponEffectStrength()},
                {weaponMaxHealthMultiplier(weapon),
                        weaponRange(weapon),
                        weaponAttackInterval(weapon, level)},
                {weaponAggroPriority(weapon),
                        weaponIncomeDamageBonus(weapon),
                        legend ? 1.0 + cards.parameter(LEGEND, "weaponDamageBonus", 2) : 1.0},
                {legend ? cards.parameter(LEGEND, "healthBonus", 1.5) : 0,
                        (int) cards.parameter(PARTY_ATTACK, "companions", 4),
                        party ? (int) cards.parameter(PARTY_ATTACK, "everyAttacks", 5) : 0},
                {cards.parameter(PARTY_ATTACK, "damageRatio", 3),
                        cards.parameter(PARTY_ATTACK, "radius", 4),
                        (int) cards.parameter(PARTY_ATTACK, "maxTargets", 12)},
                {legend ? (int) cards.parameter(LEGEND, "everyAttacks", 3) : 0,
                        cards.parameter(LEGEND, "damageRatio", 5),
                        cards.parameter(LEGEND, "length", 12)},
                {cards.parameter(LEGEND, "width", 3),
                        (int) cards.parameter(LEGEND, "maxTargets", 12),
                        cards.has(JOINT_ATTACK) ? (int) cards.parameter(JOINT_ATTACK, "everyAttacks", 3) : 0},
                {HeroPartyBalance.tower(id, "damageReduction", 0),
                        towerInt(id, "shieldBashEvery", 0),
                        HeroPartyBalance.tower(id, "shieldBashSlow", 0)},
                {towerInt(id, "shieldBashDurationTicks", 0),
                        HeroPartyBalance.tower(id, "guardRadius", 0),
                        HeroPartyBalance.tower(id, "guardDamageReduction", 0)},
                {towerInt(id, "guardDurationTicks", 0),
                        HeroPartyBalance.tower(id, "bossDamageBonus", 0),
                        HeroPartyBalance.tower(id, "incomeDamageBonus", 0)},
                {towerInt(id, "pierceEvery", 0),
                        HeroPartyBalance.tower(id, "pierceDamageRatio", 0),
                        HeroPartyBalance.tower(id, "markDamageBonus", 0)},
                {towerInt(id, "markDurationTicks", 0),
                        HeroPartyBalance.tower(id, "splashDamageRatio", 0),
                        HeroPartyBalance.tower(id, "splashRadius", 0)},
                {HeroPartyBalance.tower(id, "splashSlow", 0),
                        towerInt(id, "splashSlowDurationTicks", 0),
                        towerInt(id, "empoweredEvery", 0)},
                {HeroPartyBalance.tower(id, "empoweredSplashMultiplier", 0),
                        HeroPartyBalance.tower(id, "empoweredRadiusBonus", 0),
                        HeroPartyBalance.tower(id, "healAmount", 0)},
                {towerInt(id, "healIntervalTicks", 0),
                        HeroPartyBalance.tower(id, "healGuardReduction", 0),
                        towerInt(id, "healGuardDurationTicks", 0)},
                {HeroPartyBalance.tower(id, "secondTargetRatio", 0),
                        HeroPartyBalance.tower(id, "executeThreshold", 0),
                        HeroPartyBalance.tower(id, "executeDamageBonus", 0)},
                {towerInt(id, "comboEvery", 0),
                        HeroPartyBalance.tower(id, "comboDamageRatio", 0),
                        HeroPartyBalance.tower(id, "killAttackSpeedBonus", 0)},
                {towerInt(id, "killAttackSpeedDurationTicks", 0),
                        HeroPartyBalance.tower(id, "auraRadius", 0),
                        HeroPartyBalance.tower(id, "attackSpeedBonus", 0)},
                {HeroPartyBalance.tower(id, "damageBonus", 0),
                        towerInt(id, "encoreEveryPulses", 0),
                        HeroPartyBalance.tower(id, "encoreAttackSpeedBonus", 0)},
                {HeroPartyBalance.tower(id, "encoreDamageBonus", 0),
                        towerInt(id, "encoreDurationTicks", 0),
                        tower instanceof HeroCompanionTower companion ? companion.supportCooldown() : 0},
                {tower.primaryDamageType() == DamageType.MAGIC ? 1 : 0,
                        look.x,
                        look.z}
        };
    }

    static double gain(int points, double rate) {
        if (!CombatRuntime.enabled()) return 1.0 + Math.max(0, points) * rate;
        return CombatRuntime.decide(CombatRule.HERO_GAIN,
                () -> 1.0 + Math.max(0, points) * rate, points, rate);
    }

    static double focus(int count, double per, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, Math.max(0, count - 1) * per);
        return CombatRuntime.decide(CombatRule.HERO_FOCUS,
                () -> Math.min(cap, Math.max(0, count - 1) * per), count, per, cap);
    }

    static double armor(double value, double focus, double ratio, double share) {
        if (!CombatRuntime.enabled()) return value * (1.0 - focus) * (1.0 - ratio * share);
        return CombatRuntime.decide(CombatRule.HERO_ARMOR,
                () -> value * (1.0 - focus) * (1.0 - ratio * share), value, focus, ratio, share);
    }

    static double health(double base, double bonus, double gain) {
        if (!CombatRuntime.enabled()) return (base + Math.max(0.0, bonus)) * gain;
        return CombatRuntime.decide(CombatRule.HERO_HEALTH,
                () -> (base + Math.max(0.0, bonus)) * gain, base, bonus, gain);
    }

    static double ratio(double hp, double max) {
        if (!CombatRuntime.enabled()) return hp / Math.max(1.0, max);
        return CombatRuntime.decide(CombatRule.HERO_RATIO,
                () -> hp / Math.max(1.0, max), hp, max);
    }

    static int cycle(int base, int reduction) {
        if (!CombatRuntime.enabled()) return Math.max(1, base - reduction);
        return (int) CombatRuntime.decide(CombatRule.HERO_CYCLE,
                () -> Math.max(1, base - reduction), base, reduction);
    }

    static double edge(double value, double rate, double legend) {
        if (!CombatRuntime.enabled()) return value * rate * legend;
        return CombatRuntime.decide(CombatRule.HERO_EDGE,
                () -> value * rate * legend, value, rate, legend);
    }

    static double bow(double max, double value, double rate, double multiplier) {
        if (!CombatRuntime.enabled()) return Math.min(max * .01, value * rate * multiplier * 2.0);
        return CombatRuntime.decide(CombatRule.HERO_BOW,
                () -> Math.min(max * .01, value * rate * multiplier * 2.0), max, value, rate, multiplier);
    }

    static double scale(double value, double rate) {
        if (!CombatRuntime.enabled()) return value * rate;
        return CombatRuntime.decide(CombatRule.HERO_SCALE,
                () -> value * rate, value, rate);
    }

    static double pierce(double damage, double primary, double ratio, double secondary) {
        if (!CombatRuntime.enabled()) return damage / Math.max(.01, primary) * ratio * secondary;
        return CombatRuntime.decide(CombatRule.HERO_PIERCE,
                () -> damage / Math.max(.01, primary) * ratio * secondary, damage, primary, ratio, secondary);
    }

    static boolean align(double along, double sideways, double length, double width) {
        if (!CombatRuntime.enabled()) return along >= 0 && along <= length && Math.abs(sideways) <= width / 2.0;
        return CombatRuntime.decide(CombatRule.HERO_ALIGN,
                () -> along >= 0 && along <= length && Math.abs(sideways) <= width / 2.0 ? 1 : 0, along, sideways, length, width) != 0;
    }

    static double cover(double x, double y, double z) {
        if (!CombatRuntime.enabled()) return x * x + y * y + z * z;
        return CombatRuntime.decide(CombatRule.HERO_COVER,
                () -> x * x + y * y + z * z, x, y, z);
    }

    static double share(double value, double portion) {
        if (!CombatRuntime.enabled()) return value * portion;
        return CombatRuntime.decide(CombatRule.HERO_SHARE,
                () -> value * portion, value, portion);
    }

    static double reach(double radius) {
        if (!CombatRuntime.enabled()) return radius * radius;
        return CombatRuntime.decide(CombatRule.HERO_REACH,
                () -> radius * radius, radius);
    }

    static double bonus(double value, double amount) {
        if (!CombatRuntime.enabled()) return value * (1 + amount);
        return CombatRuntime.decide(CombatRule.HERO_BONUS,
                () -> value * (1 + amount), value, amount);
    }
}
