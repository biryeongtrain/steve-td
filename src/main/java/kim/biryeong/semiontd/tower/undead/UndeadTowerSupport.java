package kim.biryeong.semiontd.tower.undead;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;

abstract class UndeadTowerSupport extends LegacyRecipientTower {
    private long damageBoostExpiresAt;
    private double flatDamageBoost;

    protected UndeadTowerSupport(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    protected UndeadTowerSupport(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        damageAmount = super.modifyAttackDamage(towerEntity, target, damageAmount);
        if (towerEntity == null) return damageAmount;
        long now = towerEntity.level().getGameTime();
        if (CombatRuntime.enabled() && now >= 0 && now < (1L << 53) && damageBoostExpiresAt >= 0
                && damageBoostExpiresAt < (1L << 53)) {
            double base = damageAmount;
            return CombatRuntime.decide(CombatRule.UNDEAD_BOOST,
                    () -> damageBoostExpiresAt <= now ? base : base + flatDamageBoost,
                    now, damageBoostExpiresAt, base, flatDamageBoost);
        }
        return damageBoostExpiresAt <= now ? damageAmount : damageAmount + flatDamageBoost;
    }

    protected final void healFromDamage(SemionTowerEntity towerEntity, double damageAmount, double ratio) {
        if (towerEntity == null || damageAmount <= 0.0 || ratio <= 0.0) {
            return;
        }
        UndeadAugments.healFromLifeSteal(towerEntity, damageAmount * ratio);
    }

    protected final void applyFlatDamageBoost(SemionTowerEntity towerEntity, double amount) {
        if (towerEntity == null || amount <= 0.0) {
            return;
        }
        flatDamageBoost = amount;
        damageBoostExpiresAt = towerEntity.level().getGameTime()
                + TowerBalanceRuntime.abilityTicks(type().id(), "damageBoostTicks");
    }

}
