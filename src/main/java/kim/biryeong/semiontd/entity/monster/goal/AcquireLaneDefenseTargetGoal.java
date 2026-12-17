package kim.biryeong.semiontd.entity.monster.goal;

import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.ArrayList;
import java.util.Comparator;
import kim.biryeong.semiontd.entity.monster.LaneSpatialIndex;
import java.util.EnumSet;
import java.util.List;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.tower.augment.AugmentTowers;
import kim.biryeong.semiontd.entity.defender.LaneDefenseEntity;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.tower.demonlord.DemonLordState;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStates;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;

public final class AcquireLaneDefenseTargetGoal extends Goal {
    private final SemionMonsterEntity monster;
    private final List<LivingEntity> nearby = new ArrayList<>();

    public AcquireLaneDefenseTargetGoal(SemionMonsterEntity monster) {
        this.monster = monster;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (!monster.isAlive() || monster.runtimeMonster() == null || monster.getTarget() != null) {
            return false;
        }

        LivingEntity target = findTarget();
        return target != null;
    }

    @Override
    public void start() {
        LivingEntity target = findTarget();
        if (target != null) {
            if (target instanceof SemionTowerEntity towerEntity
                    && towerEntity.deployedAtFinalDefense()
                    && monster.runtimeMonster() != null) {
                monster.runtimeMonster().enterFinalDefenseCombat();
            }
            monster.setTarget(target);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    private LivingEntity findTarget() {
        if (monster.runtimeMonster() == null) {
            return null;
        }
        LivingEntity defender = findDefenseTarget();
        return defender != null ? defender : findDemonLordTarget();
    }

    /**
     * 마왕은 타워가 아니라 플레이어라 {@link LaneDefenseEntity} 필터에 걸리지 않습니다.
     *
     * <p>마왕 빌더의 제단은 어그로를 끌지 않으므로, 방어 타워를 못 찾았을 때만 마왕 본인을 노리게
     * 하면 다른 빌더의 타게팅은 전혀 건드리지 않으면서 마왕만 표적이 됩니다.
     *
     * <p>남의 레인 타워의 어그로를 뺏지는 않습니다. 이 경로는 방어 대상을 하나도 못
     * 찾았을 때만 도는 차선책이라, 그 레인에 지킬 타워가 있으면 그쪽이 먼저입니다.
     */
    private LivingEntity findDemonLordTarget() {
        double targetRange = monster.defenseTargetSearchRange();
        AABB targetBox = monster.getBoundingBox().inflate(targetRange);
        ServerPlayer best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (var player : monster.level().players()) {
            if (!(player instanceof ServerPlayer serverPlayer) || !player.isAlive()
                    || !player.getBoundingBox().intersects(targetBox)) continue;
            double distance = monster.distanceToSqr(player);
            if (distance > targetRange * targetRange || distance > nearest) continue;
            var state = DemonLordStates.get(player.getUUID());
            if (state == null || !state.inCombat() || !state.canFight(monster.runtimeMonster())) continue;
            if (distance == nearest) return findDemonLordInWorld(targetBox, targetRange);
            nearest = distance;
            best = serverPlayer;
        }
        return best;
    }

    private LivingEntity findDemonLordInWorld(AABB targetBox, double targetRange) {
        return monster.level().getEntities(monster, targetBox, entity -> {
                    if (!(entity instanceof ServerPlayer player) || !player.isAlive()) {
                        return false;
                    }
                    DemonLordState state = DemonLordStates.get(player.getUUID());
                    return state != null && state.inCombat() && state.canFight(monster.runtimeMonster());
                }).stream()
                .filter(LivingEntity.class::isInstance)
                .map(LivingEntity.class::cast)
                .filter(entity -> monster.distanceToSqr(entity) <= targetRange * targetRange)
                .min(Comparator.comparingDouble(monster::distanceToSqr))
                .orElse(null);
    }

    private LivingEntity findDefenseTarget() {
        var index = LaneSpatialIndex.forMonster(monster);
        nearby.clear();
        if (index == null || !index.collect(monster, monster.defenseTargetSearchRange(), nearby)) {
            return choose(worldCandidates());
        }
        if (!nearby.isEmpty()) {
            var box = monster.defenseSearchBox();
            nearby.removeIf(entity -> !entity.isAlive() || !entity.getBoundingBox().intersects(box)
                    || !((LaneDefenseEntity) entity).drawsAggro() || !monster.canTargetDefense(entity)
                    || entity instanceof SemionTowerEntity tower && tower.runtimeTower() != null
                    && !tower.runtimeTower().targetableByMonsters());
        }
        // Vanilla iterates sections in world order. Preserve that order for exact ties.
        for (int i = 1; i < nearby.size(); i++) {
            double distance = monster.distanceToSqr(nearby.get(i));
            for (int j = 0; j < i; j++) {
                if (distance == monster.distanceToSqr(nearby.get(j))) {
                    nearby.clear();
                    return choose(worldCandidates());
                }
            }
        }
        LivingEntity result = nearby.isEmpty() ? null : choose(nearby);
        nearby.clear();
        if (CombatRuntime.verifyingDirect()) {
            var reference = chooseDefense(worldCandidates());
            if (reference != result) {
                CombatRuntime.reject("defense index entity=" + monster.getId());
                return reference;
            }
        }
        return result;
    }

    private List<LivingEntity> worldCandidates() {
        AABB searchBox = monster.defenseSearchBox();
        return monster.level().getEntities(
                        monster,
                        searchBox,
                        entity -> entity instanceof LivingEntity livingEntity
                                && entity instanceof LaneDefenseEntity laneDefenseEntity
                                && entity.isAlive()
                                && laneDefenseEntity.defendsLane(monster.runtimeMonster().targetLaneId())
                                && laneDefenseEntity.drawsAggro()
                                && monster.canTargetDefense(livingEntity)
                ).stream()
                .filter(LivingEntity.class::isInstance)
                .map(LivingEntity.class::cast)
                .filter(entity -> !(entity instanceof SemionTowerEntity towerEntity)
                        || towerEntity.runtimeTower() == null
                        || towerEntity.runtimeTower().targetableByMonsters())
                .toList();
    }

    private LivingEntity choose(List<LivingEntity> candidates) {
        if (CombatRuntime.enabled()) {
            return CombatRuntime.targets().defense(monster, candidates, AcquireLaneDefenseTargetGoal::prefersEqualDistance,
                    () -> chooseDefense(candidates));
        }
        return chooseDefense(candidates);
    }

    private LivingEntity chooseDefense(List<LivingEntity> candidates) {
        Comparator<LivingEntity> priority = Comparator
                .comparingInt((LivingEntity entity) -> ((LaneDefenseEntity) entity).aggroPriority()).reversed()
                .thenComparingDouble(monster::distanceToSqr);
        LivingEntity baseline = candidates.stream().min(priority).orElse(null);
        if (baseline == null) return null;
        double distance = monster.distanceToSqr(baseline);
        return candidates.stream().filter(entity -> prefersEqualDistance(entity)
                        && Math.abs(monster.distanceToSqr(entity) - distance) < 1.0e-9)
                .min(priority).orElse(baseline);
    }

    private static boolean prefersEqualDistance(LivingEntity entity) {
        if (!(entity instanceof SemionTowerEntity tower) || tower.runtimeTower() == null) return false;
        return AugmentTowers.is(tower.runtimeTower().type(), AugmentTowers.FOLDING_BARRICADE)
                || AugmentCombat.prefersEqualDistance(tower.runtimeTower());
    }
}
