package kim.biryeong.semiontd.combat;

import java.util.List;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;
import net.minecraft.world.phys.Vec3;

/** Plans one recipient lane at a time. Notifications stay in the original lane and placement order. */
public final class DeathGrowth {
    public record Stack(GridPosition anchor, double radius, boolean monsterOnly, double value, double step, double cap) {}

    public interface Listener {
        /** Null keeps the original hooks, including specialized ADV and temporary-copy behavior. */
        Stack deathStack();
        boolean acceptsDeathAt(Vec3 position);
        void applyDeathStack(PlayerLane lane, Monster monster, double next);
    }

    private record Decision(Listener receiver, Stack before, boolean accepts, double next) {}

    private final Decision[] decisions;
    private final GridPosition destroyedAt;

    private DeathGrowth(Decision[] decisions, GridPosition destroyedAt) {
        this.decisions = decisions;
        this.destroyedAt = destroyedAt;
    }

    public static DeathGrowth plan(List<Tower> targets, Tower destroyed, Vec3 death) {
        if (!CombatRuntime.enabled() || targets.isEmpty()) return null;
        var position = destroyed == null ? null : destroyed.position();
        if (position != null) death = new Vec3(position.x() + .5, position.y() + 1.0, position.z() + .5);
        if (death == null) return null;
        Stack[] stacks = null;
        int count = 0;
        for (int i = 0; i < targets.size(); i++) {
            var tower = targets.get(i);
            if (tower == destroyed || !(tower instanceof Listener listener)) continue;
            Stack stack = listener.deathStack();
            if (stack == null || (destroyed != null && stack.monsterOnly())) continue;
            if (stacks == null) stacks = new Stack[targets.size()];
            stacks[i] = stack;
            count++;
        }
        if (stacks == null) return null;
        try (var batch = CombatRuntime.lane(LaneBatch.Task.DEATH, count + 1)) {
            if (batch == null) return null;
            batch.add(death.x, death.y, death.z, destroyed == null ? 0 : 1);
            for (var stack : stacks) {
                if (stack == null) continue;
                var anchor = stack.anchor();
                batch.add(anchor.x() + .5, anchor.y() + 1.0, anchor.z() + .5, stack.radius(),
                        stack.monsterOnly() ? 1 : 0, stack.value(), stack.step(), stack.cap());
            }
            if (!batch.resolve()) return null;
            Decision[] decisions = new Decision[stacks.length];
            int row = 0;
            for (int i = 0; i < stacks.length; i++) {
                Stack stack = stacks[i];
                if (stack == null) continue;
                Listener receiver = (Listener) targets.get(i);
                row++;
                if (batch.compare()) {
                    boolean inside = receiver.acceptsDeathAt(death);
                    double next = inside ? Math.min(stack.cap(), stack.value() + stack.step()) : 0;
                    if (!batch.verify(row, inside ? 1 : 0, next)) return null;
                }
                decisions[i] = new Decision(receiver, stack, batch.value(row, 0) == 1.0, batch.value(row, 1));
            }
            return batch.use(count) ? new DeathGrowth(decisions, position) : null;
        }
    }

    /** Recheck after earlier hooks, which can create copies, change stats, move or remove towers. */
    public boolean dispatch(int index, PlayerLane lane, Tower tower, Tower destroyed, Monster monster) {
        Decision decision = decisions[index];
        if (decision == null || decision.receiver != tower
                || (destroyed != null && !destroyed.position().equals(destroyedAt))
                || !decision.before.equals(decision.receiver.deathStack())) return false;
        if (decision.accepts) decision.receiver.applyDeathStack(lane, monster, decision.next);
        return true;
    }
}
