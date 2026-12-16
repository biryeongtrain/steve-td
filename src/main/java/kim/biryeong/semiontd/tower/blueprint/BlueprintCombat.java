package kim.biryeong.semiontd.tower.blueprint;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;

/** Pure decisions for player-designed towers. Draws and world mutations stay in BlueprintTower. */
final class BlueprintCombat {
    enum SlayerTarget { NONE, BOSS, TANK }

    private BlueprintCombat() {}

    static double hit(double base, double health, double maximum, double threshold, double execute,
                      SlayerTarget kind, double slayer, double tankRatio, double roll, double chance, double crit) {
        if (!CombatRuntime.enabled()) {
            return referenceHit(base, health, maximum, threshold, execute, kind, slayer, tankRatio, roll, chance, crit);
        }
        return CombatRuntime.decide(CombatRule.BLUEPRINT_HIT,
                () -> referenceHit(base, health, maximum, threshold, execute, kind, slayer, tankRatio, roll, chance, crit),
                base, health, maximum, threshold, execute, kind.ordinal(), slayer, tankRatio, roll, chance, crit);
    }

    private static double referenceHit(double damage, double health, double maximum, double threshold, double execute,
                                       SlayerTarget kind, double slayer, double tankRatio, double roll, double chance, double crit) {
        if (maximum > 0.0 && health / maximum <= threshold) damage *= 1.0 + execute;
        if (kind == SlayerTarget.BOSS) damage *= 1.0 + slayer;
        else if (kind == SlayerTarget.TANK) damage *= 1.0 + slayer * tankRatio;
        if (roll < chance) damage *= crit;
        return damage;
    }

    static double focus(double damage, int stacks, double perStack) {
        if (!CombatRuntime.enabled()) return damage * (1.0 + stacks * perStack);
        return CombatRuntime.decide(CombatRule.BLUEPRINT_FOCUS, () -> damage * (1.0 + stacks * perStack),
                damage, stacks, perStack);
    }

    static int frenzy(int base, int stacks, double perStack) {
        return (int) CombatRuntime.decide(CombatRule.BLUEPRINT_FRENZY,
                () -> Math.max(1, (int) Math.round(base / (1.0 + stacks * perStack))), base, stacks, perStack);
    }

    static double guard(double damage, double armor, double taunt) {
        return CombatRuntime.decide(CombatRule.BLUEPRINT_GUARD,
                () -> damage * Math.max(0.0, 1.0 - armor) * Math.max(0.0, 1.0 - taunt), damage, armor, taunt);
    }

    static double poison(double dealt, double ratio, int duration, int interval) {
        return CombatRuntime.decide(CombatRule.BLUEPRINT_POISON, () -> dealt * ratio / Math.max(1, duration / interval),
                dealt, ratio, duration, interval);
    }

    static double push(double progress, double distance, double length) {
        return CombatRuntime.decide(CombatRule.BLUEPRINT_PUSH, () -> Math.max(0.0, progress - distance / length),
                progress, distance, length);
    }

    static double scale(double value, double ratio) {
        if (!CombatRuntime.enabled()) return value * ratio;
        return CombatRuntime.decide(CombatRule.BLUEPRINT_SCALE, () -> value * ratio, value, ratio);
    }

    static boolean roll(double draw, double chance) {
        if (!CombatRuntime.enabled()) return draw < chance;
        return CombatRuntime.decide(CombatRule.BLUEPRINT_ROLL, () -> draw < chance ? 1 : 0, draw, chance) != 0;
    }

    static int stack(int current, int cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, current + 1);
        return (int) CombatRuntime.decide(CombatRule.BLUEPRINT_STACK, () -> Math.min(cap, current + 1), current, cap);
    }

    static boolean repeat(int hits, double every) {
        return CombatRuntime.decide(CombatRule.BLUEPRINT_REPEAT, () -> hits >= every ? 1 : 0, hits, every) != 0;
    }

    static boolean prefer(int level, double distance, int bestLevel, double bestDistance) {
        return CombatRuntime.decide(CombatRule.BLUEPRINT_FUSION,
                () -> level > bestLevel || level == bestLevel && distance < bestDistance ? 1 : 0,
                level, distance, bestLevel, bestDistance) != 0;
    }
}
