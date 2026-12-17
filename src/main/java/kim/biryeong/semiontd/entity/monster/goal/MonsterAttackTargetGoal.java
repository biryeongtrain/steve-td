package kim.biryeong.semiontd.entity.monster.goal;

import kim.biryeong.semiontd.combat.MonsterOrders;
import java.util.EnumSet;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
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

    public int cooldownTicks() {
        return cooldownTicks;
    }

    @Override
    public void tick() {
        LivingEntity target = monster.getTarget();
        var order = MonsterOrders.attack(monster, cooldownTicks, speedModifier);
        cooldownTicks = order.cooldown();
        switch (order.action()) {
            case STOP, IDLE -> {
                if (order.action() == MonsterOrders.Action.STOP) monster.getNavigation().stop();
                monster.playAnimation(SemionAnimationState.IDLE);
                return;
            }
            case RELEASE -> {
                monster.setTarget(null);
                monster.getNavigation().stop();
                monster.playAnimation(SemionAnimationState.WALK);
                return;
            }
            default -> {}
        }
        if (target == null || !target.isAlive()) return;
        monster.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (order.action() == MonsterOrders.Action.CHASE) {
            monster.playAnimation(SemionAnimationState.WALK);
            monster.getNavigation().moveTo(target, order.speed());
            monster.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), order.speed());
            return;
        }
        monster.getNavigation().stop();
        if (order.action() != MonsterOrders.Action.STRIKE) {
            monster.playAnimation(SemionAnimationState.IDLE);
            return;
        }
        // The hit can synchronously change the attacker's speed. Sample recovery after that callback.
        monster.startAttack(target);
        cooldownTicks = monster.attackIntervalTicks();
    }
}
