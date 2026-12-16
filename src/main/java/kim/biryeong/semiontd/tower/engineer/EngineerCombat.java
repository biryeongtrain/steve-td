package kim.biryeong.semiontd.tower.engineer;

import static kim.biryeong.semiontd.config.TowerBalanceRuntime.ability;
import static kim.biryeong.semiontd.config.TowerBalanceRuntime.abilityInt;
import static kim.biryeong.semiontd.tower.engineer.EngineerBalance.*;
import static kim.biryeong.semiontd.tower.engineer.EngineerTowers.*;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;

public final class EngineerCombat {
    private static final String SILVER = "job_engineer_towers_s";
    private static final String SALVO = "job_engineer_towers_g1";
    private static final String REPEAT = "job_engineer_towers_g2";
    private static final String AUTO = "job_engineer_towers_p";

    private EngineerCombat() {}

    static int role(TowerType type) {
        if (isDust(type)) return 1;
        var direction = repeaterDirection(type);
        if (direction.isPresent()) {
            return switch (direction.get()) {
                case NORTH -> 2;
                case EAST -> 3;
                case SOUTH -> 4;
                case WEST -> 5;
                default -> throw new IllegalArgumentException("Expected a horizontal repeater");
            };
        }
        var plate = plateKind(type);
        if (plate.isPresent()) return 6 + plate.get().ordinal();
        if (isGolem(type)) return 10;
        return 11 + trapKind(type).orElseThrow().ordinal();
    }

    /** Snapshot the build at its original grid coordinates before the golem takes its first step. */
    public static double[][] profile(Tower tower, int owner, double height) {
        var type = tower.type();
        var id = type.id();
        var cards = tower.augmentSnapshot();
        var kind = trapKind(type).orElse(null);
        var start = tower.attachedLane().laneLayout().positionAt(0);
        return new double[][] {
                {role(type),
                        owner,
                        EngineerPressStates.count(tower.ownerPlayer())},
                {tower instanceof EngineerTrapTower trap ? trap.activationDurationTicks() : 0,
                        plateCooldownTicks(),
                        golemMoveSpeed()},
                {pistonImmunityTicks(),
                        doorRetargetTicks(),
                        tntFuseTicks()},
                {ability(GLOBAL_ID, "plateDamageBonusPerTier", PLATE_DAMAGE_BONUS_PER_TIER),
                        ability(GLOBAL_ID, "dispenserDamagePerPlateBlock", DISPENSER_DAMAGE_PER_PLATE_BLOCK),
                        dispenserMaxPlateDistance()},
                {ability(GLOBAL_ID, "dispenserDamageBonusPerGolemPress", DISPENSER_DAMAGE_BONUS_PER_GOLEM_PRESS),
                        dispenserDamageBonusCap(),
                        ability(GLOBAL_ID, "doorDamageReductionPerGolemPress", DOOR_DAMAGE_REDUCTION_PER_GOLEM_PRESS)},
                {doorDamageReductionCap(),
                        abilityInt(GLOBAL_ID, "golemPressesPerExtraTarget", GOLEM_PRESSES_PER_EXTRA_TARGET),
                        kind == TrapKind.PISTON ? pistonExtraTargetCap() : tntExtraTargetCap()},
                {ability(GLOBAL_ID, "slimeSlowPerGolemPress", SLIME_SLOW_PER_GOLEM_PRESS),
                        slimeSlowCap(),
                        ability(id, "radius", 0)},
                {abilityInt(id, "maxTargets", 0),
                        ability(id, "damage", 0),
                        abilityInt(id, "intervalTicks", 1)},
                {ability(id, "range", 0),
                        ability(id, "slow", 0),
                        cards.has(SILVER) ? (int) cards.parameter(SILVER, "extraTargets", 1) : 0},
                {(int) cards.parameter(SALVO, "shotSpacingTicks", 4),
                        cards.parameter(SALVO, "followupRatio", .5),
                        cards.has(SALVO) ? 1 : 0},
                {(int) cards.parameter(REPEAT, "delayTicks", 40),
                        cards.parameter(REPEAT, "repeatDamageRatio", .8),
                        cards.has(REPEAT) ? 1 : 0},
                {cards.has(AUTO) ? Math.max(1, (int) cards.parameter(AUTO, "intervalTicks", 120)) : 0,
                        cards.has(AUTO) ? cards.parameter(AUTO, "damageBonus", 1) : 0,
                        activeTicks()},
                {start.x,
                        start.y,
                        start.z},
                {height,
                        isGolem(type) ? 1 : 0,
                        tower.health()}
        };
    }

    static double boost(int distance, int cap, double bonus) {
        if (!CombatRuntime.enabled()) return 1.0 + Math.min(Math.max(0, distance), cap) * bonus;
        return CombatRuntime.decide(CombatRule.ENGINEER_BOOST,
                () -> 1.0 + Math.min(Math.max(0, distance), cap) * bonus, distance, cap, bonus);
    }

    static double tier(int level, double bonus) {
        if (!CombatRuntime.enabled()) return 1.0 + level * bonus;
        return CombatRuntime.decide(CombatRule.ENGINEER_TIER,
                () -> 1.0 + level * bonus, level, bonus);
    }

    static double shot(int count, double rate, double cap) {
        if (!CombatRuntime.enabled()) return 1.0 + Math.min(Math.max(0, count) * rate, cap);
        return CombatRuntime.decide(CombatRule.ENGINEER_SHOT,
                () -> 1.0 + Math.min(Math.max(0, count) * rate, cap), count, rate, cap);
    }

    static double door(int count, double rate, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(Math.max(0, count) * rate, cap);
        return CombatRuntime.decide(CombatRule.ENGINEER_DOOR,
                () -> Math.min(Math.max(0, count) * rate, cap), count, rate, cap);
    }

    static double slow(double base, int count, double rate, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(Math.max(0.0, base) + Math.max(0, count) * rate, cap);
        return CombatRuntime.decide(CombatRule.ENGINEER_SLOW,
                () -> Math.min(Math.max(0.0, base) + Math.max(0, count) * rate, cap), base, count, rate, cap);
    }

    static int extra(int count, int per, int cap) {
        if (!CombatRuntime.enabled()) return Math.min(Math.max(0, count) / Math.max(1, per), cap);
        return (int) CombatRuntime.decide(CombatRule.ENGINEER_EXTRA,
                () -> Math.min(Math.max(0, count) / Math.max(1, per), cap), count, per, cap);
    }

    static double reduce(double amount, double guard) {
        if (!CombatRuntime.enabled()) return amount * (1.0 - guard);
        return CombatRuntime.decide(CombatRule.ENGINEER_REDUCE,
                () -> amount * (1.0 - guard), amount, guard);
    }

    static double step(double distance, double speed) {
        if (!CombatRuntime.enabled()) return Math.min(distance, Math.max(0.01, speed));
        return CombatRuntime.decide(CombatRule.ENGINEER_STEP,
                () -> Math.min(distance, Math.max(0.01, speed)), distance, speed);
    }

    static double dist(double x, double z) {
        if (!CombatRuntime.enabled()) return x * x + z * z;
        return CombatRuntime.decide(CombatRule.ENGINEER_DIST,
                () -> x * x + z * z, x, z);
    }

    static double fire(double amount, double distance, double tier, double rate) {
        if (!CombatRuntime.enabled()) return amount * distance * tier * rate;
        return CombatRuntime.decide(CombatRule.ENGINEER_FIRE,
                () -> amount * distance * tier * rate, amount, distance, tier, rate);
    }

    static double scale(double amount, double multiplier) {
        if (!CombatRuntime.enabled()) return amount * multiplier;
        return CombatRuntime.decide(CombatRule.ENGINEER_SCALE,
                () -> amount * multiplier, amount, multiplier);
    }

    static int gap(int tick, int spacing, int shot) {
        if (!CombatRuntime.enabled()) return tick + spacing * shot;
        return (int) CombatRuntime.decide(CombatRule.ENGINEER_GAP,
                () -> tick + spacing * shot, tick, spacing, shot);
    }

    static double rad(double radius) {
        if (!CombatRuntime.enabled()) return radius * radius;
        return CombatRuntime.decide(CombatRule.ENGINEER_RAD,
                () -> radius * radius, radius);
    }
}
