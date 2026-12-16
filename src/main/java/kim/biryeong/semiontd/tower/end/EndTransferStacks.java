package kim.biryeong.semiontd.tower.end;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.tower.TowerType;

record EndTransferStacks(int shulkerCount, int endCrystalCount, int roundCompletedCount) {
    static final EndTransferStacks EMPTY = new EndTransferStacks(0, 0, 0);

    EndTransferStacks {
        shulkerCount = Math.max(0, shulkerCount);
        endCrystalCount = Math.max(0, endCrystalCount);
        roundCompletedCount = Math.max(0, roundCompletedCount);
    }

    EndTransferStacks recordCompletion(TowerType sourceType) {
        int tier = EndTowers.transferTier(sourceType);
        if (EndTowers.isShulkerLine(sourceType)) {
            return new EndTransferStacks(
                    saturatedAdd(shulkerCount, tier),
                    endCrystalCount,
                    saturatedAdd(roundCompletedCount, 1)
            );
        }
        if (EndTowers.isEndCrystalLine(sourceType)) {
            return new EndTransferStacks(
                    shulkerCount,
                    saturatedAdd(endCrystalCount, tier),
                    saturatedAdd(roundCompletedCount, 1)
            );
        }
        throw new IllegalArgumentException("Not a transferable End tower: " + (sourceType == null ? "null" : sourceType.id()));
    }

    EndTransferStacks resetRound() {
        return roundCompletedCount == 0
                ? this
                : new EndTransferStacks(shulkerCount, endCrystalCount, 0);
    }

    double shulkerBonus(EndConfig.StackRule rule) {
        return cappedBonus(shulkerCount, rule);
    }

    double endCrystalBonus(EndConfig.StackRule rule) {
        return cappedBonus(endCrystalCount, rule);
    }

    long attackIntervalReduction(
            EndConfig.AttackSpeedRule permanentRule,
            EndConfig.RoundAttackSpeedRule roundRule
    ) {
        if (!CombatRuntime.enabled()) return javaReduction(permanentRule, roundRule);
        return (long) CombatRuntime.decide(CombatRule.END_SPEED, () -> javaReduction(permanentRule, roundRule),
                endCrystalCount, permanentRule.stacksPerStep(), permanentRule.ticksPerStep(),
                permanentRule.maximumReductionTicks(), roundCompletedCount, roundRule.transfersPerStep(), roundRule.ticksPerStep());
    }

    private long javaReduction(EndConfig.AttackSpeedRule permanentRule, EndConfig.RoundAttackSpeedRule roundRule) {
        long permanent = (endCrystalCount / (long) permanentRule.stacksPerStep())
                * permanentRule.ticksPerStep();
        long cappedPermanent = Math.min(permanentRule.maximumReductionTicks(), permanent);
        long round = (roundCompletedCount / (long) roundRule.transfersPerStep())
                * roundRule.ticksPerStep();
        return cappedPermanent + Math.min(Integer.MAX_VALUE, round);
    }

    private static double cappedBonus(int stackCount, EndConfig.StackRule rule) {
        int completedSteps = stackCount / rule.stacksPerStep();
        if (!CombatRuntime.enabled()) return Math.min(rule.maximum(), completedSteps * rule.bonusPerStep());
        return CombatRuntime.decide(CombatRule.END_STACK, () -> Math.min(rule.maximum(), completedSteps * rule.bonusPerStep()),
                stackCount, rule.stacksPerStep(), rule.bonusPerStep(), rule.maximum());
    }

    private static int saturatedAdd(int value, int increment) {
        if (increment <= 0 || value == Integer.MAX_VALUE) {
            return value;
        }
        return value > Integer.MAX_VALUE - increment ? Integer.MAX_VALUE : value + increment;
    }
}
