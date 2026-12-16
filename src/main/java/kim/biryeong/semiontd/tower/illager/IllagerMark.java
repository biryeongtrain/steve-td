package kim.biryeong.semiontd.tower.illager;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.UUID;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.GridPosition;

public record IllagerMark(
        UUID ownerPlayer,
        double damageTakenBonus,
        int expiresAtMonsterTick,
        GridPosition forceTargetCenter,
        double forceTargetRadius,
        int durationTicks
) {
    public boolean activeFor(Monster monster, UUID playerId) {
        return monster != null
                && ownerPlayer != null
                && ownerPlayer.equals(playerId)
                && active(monster.activeTicks(), expiresAtMonsterTick, false);
    }

    static boolean active(int now, int until, boolean omen) {
        return CombatRuntime.enabled() && now >= 0 && until >= 0
                ? CombatRuntime.decide(CombatRule.ILLAGER_ACTIVE,
                        () -> (omen ? now < until : now <= until) ? 1 : 0, now, until, omen ? 1 : 0) != 0
                : omen ? now < until : now <= until;
    }

    public boolean forcesTargetFor(GridPosition towerPosition) {
        if (towerPosition == null || forceTargetCenter == null || forceTargetRadius <= 0) {
            return false;
        }
        double dx = towerPosition.x() - forceTargetCenter.x();
        double dy = towerPosition.y() - forceTargetCenter.y();
        double dz = towerPosition.z() - forceTargetCenter.z();
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.ILLAGER_FORCE,
                        () -> dx * dx + dy * dy + dz * dz <= forceTargetRadius * forceTargetRadius ? 1 : 0,
                        dx, dy, dz, forceTargetRadius) != 0
                : dx * dx + dy * dy + dz * dz <= forceTargetRadius * forceTargetRadius;
    }
}
