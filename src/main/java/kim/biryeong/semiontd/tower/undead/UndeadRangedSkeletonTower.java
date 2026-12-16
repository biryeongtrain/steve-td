package kim.biryeong.semiontd.tower.undead;

import kim.biryeong.semiontd.combat.SeededOrder;
import kim.biryeong.semiontd.combat.DeathGrowth;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.world.phys.Vec3;

public class UndeadRangedSkeletonTower extends EntityBackedTower implements DeathGrowth.Listener {
    private double killStackDamage;

    public UndeadRangedSkeletonTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public UndeadRangedSkeletonTower(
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
        return UndeadAugments.copyDamage(this, damageAmount + killStackDamage);
    }

    @Override
    protected double builderCurrentMaxHealth() {
        return UndeadAugments.copyHealth(this, super.builderCurrentMaxHealth());
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int round) {
        super.onWaveStarted(lane, round);
        LegacyRecipientTower.armGift(this);
    }

    @Override
    public void onDeath(PlayerLane lane) {
        super.onDeath(lane);
        LegacyRecipientTower.give(this, lane, true);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        LegacyRecipientTower.resetGift(this);
        super.resetForRound(lane);
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        if (LegacyRecipientTower.advanced(this)) return LegacyRecipientTower.donorDetails(this);
        double step = stackDamageStep();
        int stacks = step <= 0.0 ? 0 : (int) Math.round(killStackDamage / step);
        int maxStacks = step <= 0.0 ? 0 : (int) Math.round(stackDamageCap() / step);
        return java.util.List.of("사망 스택 " + stacks + "/" + maxStacks + " (공격력 +" + oneDecimal(killStackDamage) + ")");
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        heal(towerEntity, damageAmount);
        for (SemionMonsterEntity extraTarget : pickExtraTargets(towerEntity, target, extraTargetCount())) {
            boolean killed = damageBasicAttackTargetResult(towerEntity, extraTarget, damageAmount).killed();
            TowerVfxService.showSecondaryAttack(towerEntity, extraTarget);
            heal(towerEntity, damageAmount);
            if (killed) {
                onKill(towerEntity, extraTarget, damageAmount);
            }
        }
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
        if (getClass() != UndeadRangedSkeletonTower.class || LegacyRecipientTower.advanced(this) || isTemporaryCopy()) return null;
        return new DeathGrowth.Stack(position(), type().range(), false, killStackDamage, stackDamageStep(), stackDamageCap());
    }

    @Override
    public boolean acceptsDeathAt(Vec3 position) {
        return isWithinDeathStackRange(position);
    }

    @Override
    public void applyDeathStack(PlayerLane lane, Monster monster, double next) {
        if (monster != null) UndeadAugments.onMonsterDeath(this, lane, monster, killStackDamage >= stackDamageCap());
        killStackDamage = next;
    }

    @Override
    public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
        if (!LegacyRecipientTower.advanced(this) && !isTemporaryCopy() && isWithinDeathStackRange(deathPosition)) {
            UndeadAugments.onMonsterDeath(this, lane, monster, killStackDamage >= stackDamageCap());
            incrementDeathStack();
        }
    }

    @Override
    public void onNearbyTowerDeath(PlayerLane lane, Tower destroyedTower) {
        if (!LegacyRecipientTower.advanced(this) && !isTemporaryCopy() && destroyedTower != null && destroyedTower.triggersNearbyDeathEffects()
                && isWithinDeathStackRange(destroyedTower.position())) {
            incrementDeathStack();
        }
    }

    private void incrementDeathStack() {
        killStackDamage = CombatRuntime.cappedStack(killStackDamage, stackDamageStep(), stackDamageCap());
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (LegacyRecipientTower.advanced(this)) return;
        if (previousTower instanceof UndeadRangedSkeletonTower skeletonTower) {
            killStackDamage = Math.min(stackDamageCap(), skeletonTower.killStackDamage);
        }
    }

    private List<SemionMonsterEntity> pickExtraTargets(SemionTowerEntity towerEntity, SemionMonsterEntity primary, int count) {
        if (towerEntity == null || count <= 0) {
            return List.of();
        }
        double extraTargetRange = towerEntity.attackRange() + Math.max(0.0, value("extraTargetRangeBonus"));
        List<SemionMonsterEntity> candidates = new ArrayList<>(towerEntity.level().getEntities(
                towerEntity,
                towerEntity.targetSearchBox(),
                entity -> entity instanceof SemionMonsterEntity monster
                        && monster.isAlive()
                        && monster != primary
                        && monster.runtimeMonster() != null
                        && towerEntity.defendsLane(monster.runtimeMonster().targetLaneId())
                        && towerEntity.distanceToSqr(monster) <= extraTargetRange * extraTargetRange
        ).stream()
                .filter(SemionMonsterEntity.class::isInstance)
                .map(SemionMonsterEntity.class::cast)
                .toList());
        SeededOrder.shuffle(towerEntity.level().getRandom().nextLong(), candidates);
        return candidates.stream().limit(count).toList();
    }

    private void heal(SemionTowerEntity towerEntity, double damageAmount) {
        if (towerEntity != null && damageAmount > 0.0) {
            UndeadAugments.healFromLifeSteal(towerEntity, damageAmount * lifeStealRatio());
        }
    }

    private int extraTargetCount() {
        return TowerBalanceRuntime.abilityInt(type().id(), "extraTargets");
    }

    private double lifeStealRatio() {
        return value("lifeStealRatio");
    }

    private double stackDamageStep() {
        return value("stackDamage");
    }

    private double stackDamageCap() {
        return value("stackDamageCap");
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }
}
