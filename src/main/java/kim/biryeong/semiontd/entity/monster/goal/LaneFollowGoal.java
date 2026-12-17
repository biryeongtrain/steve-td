package kim.biryeong.semiontd.entity.monster.goal;

import java.util.Comparator;
import java.util.EnumSet;
import kim.biryeong.semiontd.combat.MonsterOrders;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.monster.LaneSpatialIndex;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class LaneFollowGoal extends Goal {
    public int waypointIndex() {
        return waypointIndex;
    }
    private static final double BOSS_SEARCH_RANGE = 16.0;

    private final SemionMonsterEntity monster;
    private final double speedModifier;
    private int waypointIndex;

    public LaneFollowGoal(SemionMonsterEntity monster, double speedModifier) {
        this.monster = monster;
        this.speedModifier = speedModifier;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return monster.hasLanePath() && monster.isAlive() && monster.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return monster.hasLanePath() && monster.isAlive() && monster.getTarget() == null;
    }

    @Override
    public void start() {
        waypointIndex = monster.nextPathPointIndex();
        monster.playAnimation(SemionAnimationState.WALK);
    }

    @Override
    public void stop() {
        monster.playAnimation(SemionAnimationState.IDLE);
    }

    @Override
    public void tick() {
        var order = MonsterOrders.follow(monster, waypointIndex, speedModifier);
        waypointIndex = order.waypoint();
        if (order.action() != MonsterOrders.Action.FOLLOW) {
            if (order.action() == MonsterOrders.Action.BOSS || order.action() == MonsterOrders.Action.REACHED) {
                SemionBossEntity boss = findBossTarget();
                if (boss != null) enterFinalDefenseCombat(boss);
            }
            if (order.action() == MonsterOrders.Action.STOP || order.action() == MonsterOrders.Action.REACHED) {
                monster.getNavigation().stop();
            }
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }
        Vec3 targetPoint = monster.pathPoints().get(waypointIndex);
        monster.playAnimation(SemionAnimationState.WALK);
        double adjustedSpeed = order.speed();
        monster.getNavigation().moveTo(targetPoint.x, targetPoint.y, targetPoint.z, adjustedSpeed);
        monster.getMoveControl().setWantedPosition(targetPoint.x, targetPoint.y, targetPoint.z, adjustedSpeed);
        monster.getLookControl().setLookAt(targetPoint.x, targetPoint.y, targetPoint.z);
    }

    private SemionBossEntity findBossTarget() {
        AABB searchBox = monster.getBoundingBox().inflate(BOSS_SEARCH_RANGE);
        var index = LaneSpatialIndex.forMonster(monster);
        if (index != null && monster.runtimeMonster() != null) {
            SemionBossEntity best = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var boss : index.bosses()) {
                if (!boss.isAlive() || boss.teamId() != monster.runtimeMonster().targetTeam()
                        || !boss.getBoundingBox().intersects(searchBox)) continue;
                double distance = monster.distanceToSqr(boss);
                if (distance == nearest) return queryBoss(searchBox);
                if (distance < nearest) {
                    nearest = distance;
                    best = boss;
                }
            }
            return best;
        }
        return queryBoss(searchBox);
    }

    private SemionBossEntity queryBoss(AABB searchBox) {
        return monster.level().getEntities(monster, searchBox, entity -> entity instanceof SemionBossEntity && entity.isAlive())
                .stream()
                .filter(SemionBossEntity.class::isInstance)
                .map(SemionBossEntity.class::cast)
                .filter(boss -> monster.runtimeMonster() != null && boss.teamId() == monster.runtimeMonster().targetTeam())
                .min(Comparator.comparingDouble(monster::distanceToSqr))
                .orElse(null);
    }

    private void enterFinalDefenseCombat(SemionBossEntity boss) {
        if (monster.runtimeMonster() != null) {
            monster.runtimeMonster().enterFinalDefenseCombat();
        }
        monster.setTarget(boss);
    }
}
