package kim.biryeong.semiontd.tower.undead;

import kim.biryeong.semiontd.combat.DeathGrowth;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.SplashTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.world.phys.Vec3;

public class UndeadMeleeSkeletonTower extends SplashTower implements DeathGrowth.Listener {
    private int killStacks;

    public UndeadMeleeSkeletonTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public UndeadMeleeSkeletonTower(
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
    protected double builderCurrentMaxHealth() {
        if (LegacyRecipientTower.advanced(this)) return super.builderCurrentMaxHealth();
        return UndeadAugments.copyHealth(this, applyTraitMaxHealth(maxHealth() + killStacks * healthPerStack()));
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (LegacyRecipientTower.advanced(this)) return damageAmount;
        return UndeadAugments.copyDamage(this, CombatRuntime.stackDamage(damageAmount, killStacks, damagePerStack(), 0));
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int round) {
        super.onWaveStarted(lane, round);
        LegacyRecipientTower.armGift(this);
    }

    @Override
    public void onDeath(PlayerLane lane) {
        super.onDeath(lane);
        LegacyRecipientTower.give(this, lane, false);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        LegacyRecipientTower.resetGift(this);
        super.resetForRound(lane);
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        if (LegacyRecipientTower.advanced(this)) return LegacyRecipientTower.donorDetails(this);
        return java.util.List.of("사망 스택 " + killStacks + "/" + stackCap()
                + " (공격력 +" + oneDecimal(killStacks * damagePerStack())
                + ", 체력 +" + oneDecimal(killStacks * healthPerStack()) + ")");
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        super.onAttack(towerEntity, target, damageAmount, killedTarget);
        heal(towerEntity, damageAmount);
    }

    @Override
    protected boolean damage(SemionTowerEntity tower, SemionMonsterEntity monster, double damage) {
        double splashDamage = damage * getSplashRatio();
        boolean killed = tower.damageBasicAttackSecondaryTargetResult(monster, splashDamage).killed();
        heal(tower, splashDamage);
        if (killed) {
            onKill(tower, monster, splashDamage);
        }
        return killed;
    }

    @Override
    public void onKill(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
    }

    @Override
    public void onAttackResolved(SemionTowerEntity entity, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(entity, target, attempted, outgoing, dealt, killed);
        UndeadAugments.onBasicAttack(this, entity, target, dealt);
    }

    @Override
    public DeathGrowth.Stack deathStack() {
        if (getClass() != UndeadMeleeSkeletonTower.class || LegacyRecipientTower.advanced(this) || isTemporaryCopy()) return null;
        return new DeathGrowth.Stack(position(), value("deathStackRange"), false, killStacks, 1, stackCap());
    }

    @Override
    public boolean acceptsDeathAt(Vec3 position) {
        return isWithinDeathStackRange(position);
    }

    @Override
    public void applyDeathStack(PlayerLane lane, Monster monster, double next) {
        if (monster != null) UndeadAugments.onMonsterDeath(this, lane, monster, killStacks >= stackCap());
        if (killStacks >= stackCap()) return;
        killStacks = (int) next;
        syncHealth(health() + healthPerStack());
        if (lane != null) onStateChanged(lane);
    }

    @Override
    public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
        if (!LegacyRecipientTower.advanced(this) && !isTemporaryCopy() && isWithinDeathStackRange(deathPosition)) {
            UndeadAugments.onMonsterDeath(this, lane, monster, killStacks >= stackCap());
            incrementDeathStack(lane);
        }
    }

    @Override
    public void onNearbyTowerDeath(PlayerLane lane, Tower destroyedTower) {
        if (!LegacyRecipientTower.advanced(this) && !isTemporaryCopy() && destroyedTower != null && destroyedTower.triggersNearbyDeathEffects()
                && isWithinDeathStackRange(destroyedTower.position())) {
            incrementDeathStack(lane);
        }
    }

    @Override
    protected boolean isWithinDeathStackRange(Vec3 deathPosition) {
        if (deathPosition == null) {
            return false;
        }
        double radius = Math.max(0.0, value("deathStackRange"));
        return deathPosition.distanceToSqr(
                position().x() + 0.5,
                position().y() + 1.0,
                position().z() + 0.5
        ) <= radius * radius;
    }

    private void incrementDeathStack(PlayerLane lane) {
        if (killStacks >= stackCap()) {
            return;
        }
        killStacks = (int) CombatRuntime.cappedStack(killStacks, 1, stackCap());
        syncHealth(health() + healthPerStack());
        if (lane != null) {
            onStateChanged(lane);
        }
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (LegacyRecipientTower.advanced(this)) return;
        if (previousTower instanceof UndeadMeleeSkeletonTower skeletonTower) {
            killStacks = Math.min(stackCap(), skeletonTower.killStacks);
        }
    }

    @Override
    public float getSplashRange() {
        return (float) value("splashRadius");
    }

    @Override
    public float getSplashRatio() {
        return (float) value("splashDamageRatio");
    }

    private void heal(SemionTowerEntity towerEntity, double damageAmount) {
        if (towerEntity != null && damageAmount > 0.0) {
            UndeadAugments.healFromLifeSteal(towerEntity, damageAmount * lifeStealRatio());
        }
    }

    private double lifeStealRatio() {
        return value("lifeStealRatio");
    }

    private double damagePerStack() {
        return value("damagePerStack");
    }

    private double healthPerStack() {
        return value("healthPerStack");
    }

    private int stackCap() {
        return TowerBalanceRuntime.abilityInt(type().id(), "stackCap");
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }
}
