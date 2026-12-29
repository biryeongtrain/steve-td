package kim.biryeong.semiontd.tower.fantasy;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 하나만 놓을 수 있는 차원날개. 공격을 서로 다른 적들에게 나누고, 여명에는 보호막을 쌓고, 황혼에는 뒤로 순간이동합니다. */
public final class FantasyDimensionWingTower extends FantasyTower {
    /** 이 안에서 차원날개를 노리던 적은 순간이동 때 대상을 다시 고릅니다. */
    private static final double RETARGET_RANGE = 32.0;

    private long blinkReadyAt;
    private long hiddenUntil;

    public FantasyDimensionWingTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyDimensionWingTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public DamageType primaryDamageType() {
        return DamageType.MAGIC;
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        clearBlink();
        super.onWaveStarted(lane, currentRound);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        clearBlink();
        super.resetForRound(lane);
    }

    private void clearBlink() {
        blinkReadyAt = 0;
        hiddenUntil = 0;
    }

    private double attackRatio() {
        return ability("attackDamageRatio") + waveDusk() * ability("attackDamagePerDusk");
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        return super.modifyAttackDamage(towerEntity, target, damageAmount) * attackRatio();
    }

    /** 서로 다른 적을 한 번씩, 저마다 피해 전부로 때립니다. 적이 모자라면 처음 적부터 다시 때려 횟수를 채웁니다. */
    @Override
    protected DamageResult damageResolvedBasicAttackTargetResult(
            SemionTowerEntity source, SemionMonsterEntity target, double outgoingDamage) {
        int hits = Math.max(1, (int) ability("attackHits"));
        List<SemionMonsterEntity> targets = attackTargets(source, target, hits);
        double dealt = 0.0;
        double outgoing = 0.0;
        double attempted = 0.0;
        double healthBefore = 0.0;
        boolean killed = false;
        int next = 0;
        for (int i = 0; i < hits; i++) {
            SemionMonsterEntity victim = null;
            for (int tried = 0; tried < targets.size() && victim == null; tried++) {
                SemionMonsterEntity candidate = targets.get(next++ % targets.size());
                victim = candidate.isAlive() ? candidate : null;
            }
            if (victim == null) {
                break;
            }
            if (victim != target) {
                gainWard(source, hitOther(source, victim));
                continue;
            }
            DamageResult hit = super.damageResolvedBasicAttackTargetResult(source, target, outgoingDamage);
            if (outgoing == 0.0) {
                healthBefore = hit.healthBeforeHit();
            }
            outgoing += outgoingDamage;
            dealt += hit.dealtDamage();
            attempted += hit.healthDamageAttempted();
            killed |= hit.killed();
            gainWard(source, hit.dealtDamage());
        }
        return new DamageResult(killed, dealt, outgoing, attempted, healthBefore);
    }

    /** 피해를 줄 때마다 보호막을 하나 얻고, 가득 차 있으면 다른 내 타워 하나에게 넘깁니다. */
    private void gainWard(SemionTowerEntity source, double dealtDamage) {
        int max = (int) ability("dawnWardMaxStacks");
        if (dealtDamage <= 0.0 || max <= 0 || !wavePeriod().dawnActive() || addWard(max, ability("dawnWardDamage"))) {
            return;
        }
        PlayerLane lane = attachedLane();
        if (lane == null) {
            return;
        }
        List<FantasyTower> others = FantasyStates.ownTowers(ownerPlayer(), lane).stream()
                .filter(tower -> tower != this)
                .filter(FantasyTower.class::isInstance)
                .map(FantasyTower.class::cast)
                .filter(tower -> tower.canGainWard(lane, max))
                .toList();
        if (!others.isEmpty()) {
            others.get(source.getRandom().nextInt(others.size())).addWard(max, ability("dawnWardDamage"));
        }
    }

    @Override
    protected int builderAggroPriority() {
        return hidden() ? 0 : super.builderAggroPriority();
    }

    private boolean hidden() {
        PlayerLane lane = attachedLane();
        return hiddenUntil > 0 && lane != null && lane.arenaWorld() != null
                && lane.arenaWorld().getGameTime() < hiddenUntil;
    }

    @Override
    public void onDamaged(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount,
            double previousHealth, double currentHealth) {
        super.onDamaged(towerEntity, damageSource, damageAmount, previousHealth, currentHealth);
        if (wavePeriod().duskActive() && currentHealth > 0.0
                && currentHealth <= currentMaxHealth() * ability("duskBlinkHealthRatio")
                && towerEntity.level() instanceof ServerLevel level && level.getGameTime() >= blinkReadyAt) {
            blink(level, towerEntity);
        }
    }

    private void blink(ServerLevel level, SemionTowerEntity entity) {
        Vec3 origin = entity.position();
        blinkReadyAt = level.getGameTime() + (long) ability("duskBlinkCooldownTicks");
        hiddenUntil = level.getGameTime() + (long) ability("duskBlinkHiddenTicks");
        Vec3 destination = retreat(level, entity, origin);
        entity.getNavigation().stop();
        entity.teleportTo(destination.x, destination.y, destination.z);
        entity.getMoveControl().setWantedPosition(destination.x, destination.y, destination.z, 0.0);
        entity.setDeltaMovement(Vec3.ZERO);
        // 적은 한 번 고른 대상을 놓지 않으므로, 놓아 주어야 낮아진 어그로로 다시 고릅니다.
        level.getEntitiesOfClass(SemionMonsterEntity.class, new AABB(origin, origin).inflate(RETARGET_RANGE),
                monster -> monster.getTarget() == entity).forEach(monster -> monster.setTarget(null));

        for (Vec3 point : List.of(origin, destination)) {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, point.x, point.y + 0.8, point.z, 40, 0.4, 0.6, 0.4, 0.08);
            level.sendParticles(ParticleTypes.END_ROD, point.x, point.y + 0.8, point.z, 12, 0.4, 0.5, 0.4, 0.05);
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.7F, 1.4F);

        // 배율은 공격력 기준이라, 기본 공격에만 붙는 배율은 뺍니다.
        double ratio = ability("duskBlinkDamageRatio") / attackRatio();
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(AreaEffectIds.tower(this, "dusk_blink"), entity,
                origin, ability("duskBlinkRadius"), null, null, AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE));
        TowerAreaDamage.applyResolved(this, entity, request,
                monster -> resolveBasicAttackOutgoingDamage(entity, monster, entity.attackDamageAmount(monster) * ratio),
                true, (monster, damage, killed) -> gainWard(entity, damage));
    }

    /** 레인을 따라 보스 쪽으로 물러납니다. 막혀 있거나 레인 밖이면 설 수 있는 가장 먼 자리로 줄입니다. */
    private Vec3 retreat(ServerLevel level, SemionTowerEntity entity, Vec3 origin) {
        PlayerLane lane = attachedLane();
        double length = lane == null ? 0.0 : lane.laneLayout().pathLength();
        if (length <= 0.0) {
            return origin;
        }
        LaneRegionLayout layout = lane.laneLayout();
        double progress = layout.progressAt(origin);
        for (double distance = ability("duskBlinkDistance"); distance >= 1.0; distance--) {
            Vec3 step = layout.positionAt(progress + distance / length).subtract(layout.positionAt(progress));
            for (int rise : new int[] {0, 1, -1}) {
                Vec3 candidate = origin.add(step.x, rise, step.z);
                if (canStand(level, entity, layout, origin, candidate)) {
                    return candidate;
                }
            }
        }
        return origin;
    }

    private static boolean canStand(ServerLevel level, SemionTowerEntity entity, LaneRegionLayout layout,
            Vec3 origin, Vec3 candidate) {
        boolean inside = entity.deployedAtFinalDefense()
                ? layout.isInsideFinalDefenseTowerArea(candidate)
                : layout.laneArea().contains(BlockPos.containing(
                        candidate.x, layout.laneArea().min().getY(), candidate.z));
        AABB box = entity.getBoundingBox().move(candidate.subtract(origin));
        return inside && level.noCollision(entity, box) && !level.noCollision(entity, box.move(0.0, -0.6, 0.0));
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }
}
