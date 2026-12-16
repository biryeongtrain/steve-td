package kim.biryeong.semiontd.entity.boss.goal;

import java.util.EnumSet;
import java.util.List;
import kim.biryeong.semiontd.combat.AreaBatch;
import kim.biryeong.semiontd.combat.BossCombat;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BossAttackLaneMonsterGoal extends Goal {
    private static final double SPLASH_RADIUS = 3.0;
    private static final double RANGED_PULL_RANGE = 10.0;
    private static final double RANGED_PULL_STEP = 0.45;

    private final SemionBossEntity boss;
    private int cooldownTicks;

    public BossAttackLaneMonsterGoal(SemionBossEntity boss) {
        this.boss = boss;
        setFlags(EnumSet.of(Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return boss.isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return boss.isAlive();
    }

    @Override
    public void tick() {
        if (cooldownTicks > 0) {
            cooldownTicks--;
        }

        List<SemionMonsterEntity> targets = candidates(boss.getBoundingBox().inflate(RANGED_PULL_RANGE), null);
        if (targets.isEmpty()) return;
        Vec3 origin = boss.position();
        var snapshots = targets.stream().map(BossAttackLaneMonsterGoal::candidate).toList();
        var decision = BossCombat.choose(origin, attackRangeSqr(), cooldownTicks, RANGED_PULL_STEP, snapshots);
        int index = decision.index();
        if (index < 0) return;

        SemionMonsterEntity target = targets.get(index);
        boss.setTarget(target);
        boss.lookAt(target, 30.0F, 30.0F);
        // Target-change callbacks can move the entities. Keep the chosen target, recheck the action.
        var current = candidate(target);
        if (!boss.position().equals(origin) || !current.equals(snapshots.get(index))) {
            decision = BossCombat.action(index, current, boss.position(), attackRangeSqr(), cooldownTicks, RANGED_PULL_STEP);
        }
        switch (decision.action()) {
            case WAIT -> {}
            case STRIKE -> {
                attackTargetAndSplash(target);
                cooldownTicks = boss.attackIntervalTicks();
            }
            case PULL -> {
                target.teleportTo(decision.x(), target.getY(), decision.z());
                target.getNavigation().stop();
            }
        }
    }

    private static BossCombat.Candidate candidate(SemionMonsterEntity entity) {
        Monster monster = entity.runtimeMonster();
        return new BossCombat.Candidate(entity.getId(), entity.position(),
                monster != null && monster.attackKind() == AttackKind.RANGED);
    }

    private List<SemionMonsterEntity> candidates(AABB box, SemionMonsterEntity excluded) {
        return boss.level().getEntities(boss, box,
                        entity -> entity instanceof SemionMonsterEntity monster
                                && monster != excluded && monster.isAlive() && monster.runtimeMonster() != null
                                && monster.runtimeMonster().targetTeam() == boss.teamId())
                .stream().map(SemionMonsterEntity.class::cast).toList();
    }

    private void attackTargetAndSplash(SemionMonsterEntity primaryTarget) {
        damage(primaryTarget);

        AABB splashBox = primaryTarget.getBoundingBox().inflate(SPLASH_RADIUS);
        AreaBatch.select(candidates(splashBox, primaryTarget), primaryTarget.position(), SPLASH_RADIUS * SPLASH_RADIUS,
                Integer.MAX_VALUE, SemionMonsterEntity::position, SemionMonsterEntity::getUUID, ignored -> true)
                .forEach(this::damage);
    }

    private void damage(SemionMonsterEntity target) {
        Monster runtimeMonster = target.runtimeMonster();
        double damageAmount = boss.attackDamageAgainst(runtimeMonster);
        if (damageAmount <= 0.0) {
            return;
        }
        double previousHealth = runtimeMonster == null ? 0.0 : runtimeMonster.health();
        target.applyRuntimeDamage(
                boss.damageSources().mobAttack(boss),
                damageAmount,
                DamageType.PHYSICAL
        );
        if (runtimeMonster != null && runtimeMonster.health() < previousHealth) {
            runtimeMonster.recordBossHit();
        }
    }

    private static double attackRangeSqr() {
        return SemionBossEntity.FINAL_DEFENSE_ENGAGEMENT_RANGE
                * SemionBossEntity.FINAL_DEFENSE_ENGAGEMENT_RANGE;
    }
}
