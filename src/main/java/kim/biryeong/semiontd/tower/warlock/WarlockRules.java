package kim.biryeong.semiontd.tower.warlock;

import static kim.biryeong.semiontd.combat.CombatRule.*;

import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.tower.LogarithmicScaling;

final class WarlockRules {
    private WarlockRules() {
    }

    static double healing(double previous, double current, double completion) {
        if (!CombatRuntime.enabled()) return Math.max(0.0, current - previous) + completion;
        return CombatRuntime.decide(WARLOCK_HEAL, () -> Math.max(0.0, current - previous) + completion,
                previous, current, completion);
    }

    private static double passive(int count, double perTower, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, Math.max(0, count) * perTower);
        return CombatRuntime.decide(WARLOCK_PASSIVE, () -> Math.min(cap, Math.max(0, count) * perTower),
                count, perTower, cap);
    }

    private static double stack(int count, int step, double bonus, double cap) {
        if (!CombatRuntime.enabled()) return Math.min(cap, (Math.max(0, count) / step) * bonus);
        return CombatRuntime.decide(WARLOCK_STACK, () -> Math.min(cap, (Math.max(0, count) / step) * bonus),
                count, step, bonus, cap);
    }

    record PathRule(
            SacrificeRule sacrifice,
            AbsorptionRule absorption,
            ScalingRule healthScaling,
            ScalingRule damageScaling,
            StackRule lifeSteal,
            SplashRule splash,
            DefenseRule defense,
            PassiveRule passive,
            double incomeDebuffResistance,
            AwakeningBonus awakeningBonus
    ) {
    }

    record SacrificeRule(double radius, double completionHealing) {
        SacrificeRule {
            radius = Double.isFinite(radius) && radius > 0.0
                    ? radius
                    : Double.POSITIVE_INFINITY;
            completionHealing = Double.isFinite(completionHealing)
                    ? Math.max(0.0, completionHealing)
                    : 0.0;
        }

        static SacrificeRule fromConfiguredRadius(double radius, double completionHealing) {
            return new SacrificeRule(radius, completionHealing);
        }

        boolean includes(double squaredDistance) {
            if (CombatRuntime.enabled() && Double.isFinite(radius) && Double.isFinite(squaredDistance)) {
                return CombatRuntime.decide(WARLOCK_RADIUS, () ->
                        squaredDistance >= 0.0 && squaredDistance <= radius * radius ? 1 : 0, squaredDistance, radius) != 0;
            }
            return Double.isFinite(squaredDistance)
                    && squaredDistance >= 0.0
                    && squaredDistance <= radius * radius;
        }
    }

    record AbsorptionRule(
            double triggerHealthRatio,
            double roundStatRatio,
            double permanentHealthRatio,
            double permanentDamageRatio
    ) {
    }

    record ScalingRule(double threshold, double scale) {
        static final ScalingRule NONE = new ScalingRule(0.0, 0.0);

        double value(double rawBonus) {
            if (CombatRuntime.enabled() && Double.isFinite(rawBonus) && Double.isFinite(threshold) && Double.isFinite(scale)) {
                return CombatRuntime.decide(WARLOCK_SCALE,
                        () -> enabled() ? LogarithmicScaling.logarithmicBonus(rawBonus, threshold, scale) : finiteNonNegative(rawBonus),
                        rawBonus, threshold, scale);
            }
            if (!enabled()) {
                return finiteNonNegative(rawBonus);
            }
            return LogarithmicScaling.logarithmicBonus(rawBonus, threshold, scale);
        }

        private boolean enabled() {
            return threshold > 0.0 && scale > 0.0;
        }

        private static double finiteNonNegative(double value) {
            return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
        }
    }

    record StackRule(int sacrificesPerStep, double bonusPerStep, double maximum) {
        static final StackRule NONE = new StackRule(1, 0.0, 0.0);

        double value(int sacrificeCount) {
            return stack(sacrificeCount, sacrificesPerStep, bonusPerStep, maximum);
        }
    }

    record SplashRule(int sacrificesPerStep, double radiusPerStep, double maximumRadius, double damageRatio) {
        static final SplashRule NONE = new SplashRule(1, 0.0, 0.0, 0.0);

        double radius(int sacrificeCount) {
            return stack(sacrificeCount, sacrificesPerStep, radiusPerStep, maximumRadius);
        }
    }

    record DefenseRule(int sacrificesPerStep, double bonusPerStep, double maximum, boolean fixedAfterThreshold) {
        static final DefenseRule NONE = new DefenseRule(1, 0.0, 0.0, false);

        static DefenseRule fixed(int requiredSacrifices, double magnitude) {
            return new DefenseRule(requiredSacrifices, magnitude, magnitude, true);
        }

        static DefenseRule stacking(int sacrificesPerStep, double bonusPerStep, double maximum) {
            return new DefenseRule(sacrificesPerStep, bonusPerStep, maximum, false);
        }

        double value(int sacrificeCount) {
            if (fixedAfterThreshold) {
                return sacrificeCount >= sacrificesPerStep ? maximum : 0.0;
            }
            return stack(sacrificeCount, sacrificesPerStep, bonusPerStep, maximum);
        }
    }

    record PassiveRule(double healthPerTower, double maximumHealth, double damagePerTower, double maximumDamage) {
        static final PassiveRule NONE = new PassiveRule(0.0, 0.0, 0.0, 0.0);

        double healthBonus(int towerCount) {
            return passive(towerCount, healthPerTower, maximumHealth);
        }

        double damageBonus(int towerCount) {
            return passive(towerCount, damagePerTower, maximumDamage);
        }
    }

    record AwakeningBonus(
            double healing,
            double regenerationPerSecond,
            int regenerationIntervalTicks,
            double attackDamage,
            double movementSpeed
    ) {
        static final AwakeningBonus NONE = new AwakeningBonus(0.0, 0.0, 1, 0.0, 0.0);
    }

    record CombatRule(int minimumIntervalTicks, int maximumIntervalReductionTicks, double meleeReductionPerSacrifice) {
        int meleeIntervalReduction(int roundSacrificeCount) {
            if (CombatRuntime.enabled()) {
                return (int) CombatRuntime.decide(WARLOCK_SPEED, () -> Math.min(maximumIntervalReductionTicks,
                        (int) Math.floor(Math.max(0, roundSacrificeCount) * meleeReductionPerSacrifice)),
                        roundSacrificeCount, meleeReductionPerSacrifice, maximumIntervalReductionTicks);
            }
            int reduction = (int) Math.floor(Math.max(0, roundSacrificeCount) * meleeReductionPerSacrifice);
            return Math.min(maximumIntervalReductionTicks, reduction);
        }
    }

    record AwakeningRule(double healthThreshold, AwakeningBonus bonus) {
        boolean canActivate(boolean unlocked, double currentHealthRatio, boolean lastSurvivingTower) {
            if (!Double.isFinite(currentHealthRatio) || !Double.isFinite(healthThreshold)) {
                return false;
            }
            if (CombatRuntime.enabled()) {
                return CombatRuntime.decide(WARLOCK_AWAKEN, () -> unlocked && lastSurvivingTower
                                && currentHealthRatio > 0.0 && currentHealthRatio <= Math.max(0.0, healthThreshold) ? 1 : 0,
                        unlocked ? 1 : 0, lastSurvivingTower ? 1 : 0, currentHealthRatio, healthThreshold) != 0;
            }
            return unlocked
                    && lastSurvivingTower
                    && currentHealthRatio > 0.0
                    && currentHealthRatio <= Math.max(0.0, healthThreshold);
        }
    }

    record DeathEffectRule(WarlockPath path, double radius, int durationTicks, double magnitude) {
    }
}
