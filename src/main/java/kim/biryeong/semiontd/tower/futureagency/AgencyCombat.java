package kim.biryeong.semiontd.tower.futureagency;

import static kim.biryeong.semiontd.tower.futureagency.FutureAgencyAgentTower.*;
import static kim.biryeong.semiontd.tower.futureagency.FutureAgencyBalance.*;
import static kim.biryeong.semiontd.tower.futureagency.FutureAgencyPolicy.*;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.tower.ProductionTower;

public final class AgencyCombat {
    private AgencyCombat() {}

    /** Capture the active player's chosen policies after carry restoration. */
    public static double[][] profile(ProductionTower tower, int owner, int link) {
        boolean leader = tower instanceof FutureAgencyLeaderTower;
        if (!leader && !(tower instanceof FutureAgencyAgentTower)) {
            throw new IllegalArgumentException("Expected a Future Agency agent or leader");
        }
        var state = FutureAgencyStates.state(tower.ownerPlayer());
        var type = tower.type();
        var role = FutureAgencyTowers.role(type);
        var area = tower.attachedLane().laneLayout().laneArea();
        boolean copy = tower instanceof FutureAgencyAgentTower agent && agent.carriedCopy();
        var cards = tower.augmentSnapshot();
        boolean cross = !leader && cards.has(CROSSFIRE);
        boolean returning = copy && cards.has(RETURN);
        boolean rescue = !leader && cards.has(RESCUE);
        return new double[][] {
                {role == null ? 0 : role.ordinal() + 1,
                        owner,
                        link},
                {copy ? 1 : 0,
                        tower.health(),
                        state.stage().ordinal()},
                {state.worldSaved() ? 1 : 0,
                        tower.deployedAtFinalDefense() ? 1 : 0,
                        leaderDamage(state)},
                {leaderHealth(state),
                        leaderAttackSpeed(state),
                        value("survivorDamagePerCopy", SURVIVOR_DAMAGE_PER_COPY)},
                {survivorMultiplier(state),
                        value("survivorDamageCap", SURVIVOR_DAMAGE_CAP),
                        stacked(state, AGENCY_TACTICS)},
                {stacked(state, COMPOSITE_ARMOR),
                        stacked(state, REACTION_TRAINING),
                        stacked(state, FORWARD_DEPLOYMENT)},
                {stacked(state, EVAC_MEDICS),
                        stacked(state, WAVE_ANALYSIS),
                        stacked(state, INCOME_INTERCEPTION)},
                {stacked(state, RANGED_ARMOR),
                        stacked(state, MELEE_TRAINING),
                        stacked(state, CENTRAL_BATTLE)},
                {stacked(state, ANOMALY_DEPARTMENT),
                        stacked(state, TANK_DEPARTMENT),
                        stacked(state, SIEGE_DEPARTMENT)},
                {stacked(state, SWARM_DEPARTMENT),
                        stacked(state, PROFESSIONAL_AGENTS),
                        stacked(state, PRECISION_FIRE)},
                {stacked(state, FAST_RELOAD),
                        stacked(state, LONG_RANGE_OPTICS),
                        stacked(state, EXECUTION_AUTHORITY)},
                {stacked(state, HIGH_VALUE_TARGET),
                        stacked(state, AREA_SUPPRESSION),
                        stacked(state, RESTRAINT_ROUNDS)},
                {Math.round(stacked(state, MULTI_TARGET)),
                        stacked(state, DISPERSION_WARHEAD),
                        stacked(state, DENSE_CONTROL)},
                {stacked(state, CERAMIC_PLATES),
                        stacked(state, SHOCK_ABSORPTION),
                        stacked(state, FORCED_TAUNT)},
                {stacked(state, ESCORT_FORMATION),
                        stacked(state, LAST_BARRIER),
                        agentAbility(type, "damageReduction", 0)},
                {agentAbility(type, "suppressionRadius", 0),
                        Math.round(agentAbility(type, "suppressionMaxTargets", 0)),
                        agentAbility(type, "suppressionDamageRatio", 0)},
                {agentAbility(type, "suppressionSlow", 0),
                        suppressionDenseRadius(),
                        suppressionDenseCap()},
                {escortRadius(),
                        damageReductionCap(),
                        slowCap()},
                {cross ? (int) cards.parameter(CROSSFIRE, "windowTicks", 40) : 0,
                        cross ? (int) cards.parameter(CROSSFIRE, "cooldownTicks", 160) : 0,
                        cross ? (int) cards.parameter(CROSSFIRE, "durationTicks", 40) : 0},
                {returning ? (int) cards.parameter(RETURN, "durationTicks", 120) : 0,
                        returning ? cards.parameter(RETURN, "damageBonus", .6) : 0,
                        Math.sqrt(area.min().distSqr(area.max())) + 2},
                {rescue ? cards.parameter(RESCUE, "damageReduction", .25) : 0,
                        rescue ? (int) cards.parameter(RESCUE, "survivorCap", 2) : 1,
                        !leader && cards.has(LOOP) ? 1 : 0},
                {FutureAgencyTowers.grade(type),
                        type.damage(),
                        type.aggroPriority()}
        };
    }

    static double power(double value, double bonus) {
        if (!CombatRuntime.enabled()) return value * (1.0 + bonus);
        return CombatRuntime.decide(CombatRule.AGENCY_POWER,
                () -> value * (1.0 + bonus), value, bonus);
    }

    static double block(double value, double guard, double cap) {
        if (!CombatRuntime.enabled()) return value * (1.0 - Math.min(cap, guard));
        return CombatRuntime.decide(CombatRule.AGENCY_BLOCK,
                () -> value * (1.0 - Math.min(cap, guard)), value, guard, cap);
    }

    static int period(int base, double bonus) {
        if (!CombatRuntime.enabled()) return Math.max(1, (int) Math.ceil(base / (1.0 + bonus)));
        return (int) CombatRuntime.decide(CombatRule.AGENCY_PERIOD,
                () -> Math.max(1, (int) Math.ceil(base / (1.0 + bonus))), base, bonus);
    }

    static double walk(double base, double bonus) {
        if (!CombatRuntime.enabled()) return Math.max(base, 0.30) * (1.0 + bonus);
        return CombatRuntime.decide(CombatRule.AGENCY_WALK,
                () -> Math.max(base, 0.30) * (1.0 + bonus), base, bonus);
    }

    static double range(double base, double bonus) {
        if (!CombatRuntime.enabled()) return base + bonus;
        return CombatRuntime.decide(CombatRule.AGENCY_RANGE,
                () -> base + bonus, base, bonus);
    }

    static double area(double damage, double ratio) {
        if (!CombatRuntime.enabled()) return damage * Math.min(1.0, ratio);
        return CombatRuntime.decide(CombatRule.AGENCY_AREA,
                () -> damage * Math.min(1.0, ratio), damage, ratio);
    }

    static double copies(long count, double per, double multiplier, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, Math.max(0, count) * per * multiplier);
        return CombatRuntime.decide(CombatRule.AGENCY_COPIES,
                () -> Math.min(cap, Math.max(0, count) * per * multiplier), count, per, multiplier, cap);
    }

    static double policy(int count, double rate) {
        if (!CombatRuntime.enabled()) return count * rate;
        return CombatRuntime.decide(CombatRule.AGENCY_POLICY,
                () -> count * rate, count, rate);
    }

    static double dense(long count, double rate, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, count * rate);
        return CombatRuntime.decide(CombatRule.AGENCY_DENSE,
                () -> Math.min(cap, count * rate), count, rate, cap);
    }

    static double carry(double hp, double max, double rate) {
        if (!CombatRuntime.enabled()) return Math.min(max, hp + max * rate);
        return CombatRuntime.decide(CombatRule.AGENCY_CARRY,
                () -> Math.min(max, hp + max * rate), hp, max, rate);
    }

    static double slow(double base, double bonus, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, base + bonus);
        return CombatRuntime.decide(CombatRule.AGENCY_SLOW,
                () -> Math.min(cap, base + bonus), base, bonus, cap);
    }

    static boolean link(long difference, long elapsed, double window, double cooldown) {
        if (!CombatRuntime.enabled()) return Math.abs(difference) <= window && elapsed >= cooldown;
        return CombatRuntime.decide(CombatRule.AGENCY_LINK,
                () -> Math.abs(difference) <= window && elapsed >= cooldown ? 1 : 0, difference, elapsed, window, cooldown) != 0;
    }

    static double ward(double x, double y, double z) {
        if (!CombatRuntime.enabled()) return x * x + y * y + z * z;
        return CombatRuntime.decide(CombatRule.AGENCY_WARD,
                () -> x * x + y * y + z * z, x, y, z);
    }

    static long extra(int cap) {
        if (!CombatRuntime.enabled()) return Math.max(0, cap - 1L);
        return (long) CombatRuntime.decide(CombatRule.AGENCY_EXTRA,
                () -> Math.max(0, cap - 1L), cap);
    }
}
