package kim.biryeong.semiontd.entity.monster.goal;

import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.EnumSet;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
import kim.biryeong.semiontd.tower.succubus.SuccubusDreams;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

public final class MonsterAttackTargetGoal extends Goal {
    private final SemionMonsterEntity monster;
    private final double speedModifier;
    private int cooldownTicks;

    public MonsterAttackTargetGoal(SemionMonsterEntity monster, double speedModifier) {
        this.monster = monster;
        this.speedModifier = speedModifier;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return monster.isAlive() && monster.getTarget() != null && monster.getTarget().isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void tick() {
        if (SuccubusDreams.isAsleep(monster)) {
            monster.getNavigation().stop();
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }
        if (cooldownTicks > 0) {
            cooldownTicks = CombatRuntime.countdown(cooldownTicks);
        }
        if (monster.isStunned()) {
            monster.getNavigation().stop();
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }

        LivingEntity target = monster.getTarget();
        if (target == null || !target.isAlive()) {
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }
        if (!monster.canTargetDefense(target)) {
            monster.setTarget(null);
            monster.getNavigation().stop();
            monster.playAnimation(SemionAnimationState.WALK);
            return;
        }

        monster.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double attackRange = monster.attackRange();
        double attackRangeSqr = attackRange * attackRange;
        double distanceSqr = monster.distanceToSqr(target);
        if (distanceSqr > attackRangeSqr) {
            monster.playAnimation(SemionAnimationState.WALK);
            double adjustedSpeed = speedModifier * monster.movementSpeedMultiplier();
            monster.getNavigation().moveTo(target, adjustedSpeed);
            monster.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), adjustedSpeed);
            return;
        }

        monster.getNavigation().stop();
        if (cooldownTicks > 0) {
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }

        // 공격 방식이 있는 몬스터는 애니메이션에서 무기가 닿는 틱에 피해가 들어갑니다(startAttack).
        monster.startAttack(target);
        cooldownTicks = monster.attackIntervalTicks();
    }
}
