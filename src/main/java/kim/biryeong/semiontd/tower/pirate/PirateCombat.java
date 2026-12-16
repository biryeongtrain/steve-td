package kim.biryeong.semiontd.tower.pirate;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;

final class PirateCombat {
    private PirateCombat() {}

    static double scale(double value, double ratio) {
        if (!CombatRuntime.enabled()) return value * ratio;
        return CombatRuntime.decide(CombatRule.PIRATE_SCALE, () -> value * ratio, value, ratio);
    }

    static double guard(double old, double increment, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, old + increment);
        return CombatRuntime.decide(CombatRule.PIRATE_GUARD, () -> Math.min(cap, old + increment), old, increment, cap);
    }

    static double wealth(long coins, double rate, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, coins / 100 * rate);
        return CombatRuntime.decide(CombatRule.PIRATE_RICH, () -> Math.min(cap, coins / 100 * rate), coins, rate, cap);
    }

    static double wound(double max, double hp, double ratio) {
        if (!CombatRuntime.enabled()) return Math.max(0, max - hp) * ratio;
        return CombatRuntime.decide(CombatRule.PIRATE_LOST, () -> Math.max(0, max - hp) * ratio, max, hp, ratio);
    }

    static double spend(long spent, double step, double amount) {
        if (!CombatRuntime.enabled() || step <= 0) return Math.floor(spent / step) * amount;
        return CombatRuntime.decide(CombatRule.PIRATE_STEP, () -> Math.floor(spent / step) * amount, spent, step, amount);
    }
}
