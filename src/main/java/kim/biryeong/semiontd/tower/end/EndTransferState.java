package kim.biryeong.semiontd.tower.end;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import kim.biryeong.semiontd.tower.Tower;

final class EndTransferState {
    private final Map<Tower, Progress> progressByTower = new IdentityHashMap<>();
    private final Set<Tower> presentTowerSnapshot = Collections.newSetFromMap(new IdentityHashMap<>());
    private double roundHealthContribution;
    private double permanentHealthBonus;
    private double roundDamageContribution;
    private double permanentDamageBonus;

    void beginSnapshot() {
        presentTowerSnapshot.clear();
    }

    void markPresent(Tower tower) {
        presentTowerSnapshot.add(tower);
    }

    boolean isPresent(Tower tower) {
        return presentTowerSnapshot.contains(tower);
    }

    void ensureProgress(Tower tower, Function<Tower, Progress> factory) {
        progressByTower.computeIfAbsent(tower, factory);
    }

    Set<Map.Entry<Tower, Progress>> progressEntries() {
        return progressByTower.entrySet();
    }

    void clearProgress() {
        progressByTower.clear();
    }

    void resetRoundContributions() {
        roundHealthContribution = 0.0;
        roundDamageContribution = 0.0;
    }

    boolean apply(Progress progress) {
        double ratio = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.END_RATIO,
                        () -> Math.min(1.0, progress.elapsedTicks / (double) progress.durationTicks),
                        progress.elapsedTicks, progress.durationTicks)
                : Math.min(1.0, progress.elapsedTicks / (double) progress.durationTicks);
        double delta = Math.max(0.0, ratio - progress.appliedRatio);
        if (delta <= 0.0) {
            return false;
        }
        progress.appliedRatio = ratio;
        roundHealthContribution += progress.roundHealthBonus * delta;
        permanentHealthBonus += progress.permanentHealthBonus * delta;
        roundDamageContribution += progress.roundDamageBonus * delta;
        permanentDamageBonus += progress.permanentDamageBonus * delta;
        return true;
    }

    boolean rollback(Progress progress) {
        if (progress == null || progress.appliedRatio <= 0.0) {
            return false;
        }
        roundHealthContribution = subtract(roundHealthContribution, progress.roundHealthBonus, progress.appliedRatio);
        permanentHealthBonus = subtract(permanentHealthBonus, progress.permanentHealthBonus, progress.appliedRatio);
        roundDamageContribution = subtract(roundDamageContribution, progress.roundDamageBonus, progress.appliedRatio);
        permanentDamageBonus = subtract(permanentDamageBonus, progress.permanentDamageBonus, progress.appliedRatio);
        progress.appliedRatio = 0.0;
        return true;
    }

    void restore(EndTransferSnapshot snapshot) {
        roundHealthContribution = snapshot.roundHealthContribution();
        permanentHealthBonus = snapshot.permanentHealthContribution();
        roundDamageContribution = snapshot.roundDamageContribution();
        permanentDamageBonus = snapshot.permanentDamageContribution();
    }

    EndTransferSnapshot snapshot(EndTransferStacks stacks) {
        return new EndTransferSnapshot(
                stacks,
                roundHealthContribution,
                permanentHealthBonus,
                roundDamageContribution,
                permanentDamageBonus
        );
    }

    EndTransferSnapshot committedSnapshot(EndTransferStacks stacks) {
        double committedRoundHealth = roundHealthContribution;
        double committedPermanentHealth = permanentHealthBonus;
        double committedRoundDamage = roundDamageContribution;
        double committedPermanentDamage = permanentDamageBonus;
        for (Progress progress : progressByTower.values()) {
            committedRoundHealth = subtract(committedRoundHealth, progress.roundHealthBonus, progress.appliedRatio);
            committedPermanentHealth = subtract(committedPermanentHealth, progress.permanentHealthBonus, progress.appliedRatio);
            committedRoundDamage = subtract(committedRoundDamage, progress.roundDamageBonus, progress.appliedRatio);
            committedPermanentDamage = subtract(committedPermanentDamage, progress.permanentDamageBonus, progress.appliedRatio);
        }
        return new EndTransferSnapshot(
                stacks,
                committedRoundHealth,
                committedPermanentHealth,
                committedRoundDamage,
                committedPermanentDamage
        );
    }

    private static double subtract(double value, double gain, double ratio) {
        if (!CombatRuntime.enabled()) return Math.max(0.0, value - gain * ratio);
        return CombatRuntime.decide(CombatRule.END_ROLLBACK, () -> Math.max(0.0, value - gain * ratio),
                value, gain, ratio);
    }

    static final class Progress {
        final int durationTicks;
        final double roundHealthBonus;
        final double permanentHealthBonus;
        final double roundDamageBonus;
        final double permanentDamageBonus;
        final double completionHealing;
        final double periodicHealingPerSecond;
        int elapsedTicks;
        double appliedRatio;
        double sourceMaxHealth;

        Progress(
                int durationTicks,
                double roundHealthBonus,
                double permanentHealthBonus,
                double roundDamageBonus,
                double permanentDamageBonus,
                double completionHealing,
                double periodicHealingPerSecond
        ) {
            this.durationTicks = durationTicks;
            this.roundHealthBonus = roundHealthBonus;
            this.permanentHealthBonus = permanentHealthBonus;
            this.roundDamageBonus = roundDamageBonus;
            this.permanentDamageBonus = permanentDamageBonus;
            this.completionHealing = completionHealing;
            this.periodicHealingPerSecond = periodicHealingPerSecond;
        }

        void advance() {
            elapsedTicks++;
        }

        boolean isComplete() {
            return elapsedTicks >= durationTicks;
        }
    }
}
