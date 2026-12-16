package kim.biryeong.semiontd.combat;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** One immutable target search and decision. The host commits the action after releasing the batch. */
public final class BossCombat {
    private BossCombat() {}

    public enum Action {
        WAIT, STRIKE, PULL
    }

    public record Candidate(int entityId, Vec3 position, boolean ranged) {}
    public record Decision(int index, Action action, double x, double z) {}

    private static final Action[] ACTIONS = Action.values();
    private static final Decision EMPTY = new Decision(-1, Action.WAIT, 0, 0);

    public static Decision choose(Vec3 origin, double reachSqr, int cooldown, double step, List<Candidate> candidates) {
        if (candidates.isEmpty()) return EMPTY;
        try (var batch = CombatRuntime.lane(LaneBatch.Task.BOSS, 1 + candidates.size())) {
            return choose(batch, origin, reachSqr, cooldown, step, candidates);
        }
    }

    static Decision choose(LaneBatch batch, Vec3 origin, double reachSqr, int cooldown, double step,
                           List<Candidate> candidates) {
        if (batch == null) return reference(origin, reachSqr, cooldown, step, candidates);
        batch.add(origin.x, origin.y, origin.z, reachSqr, cooldown, step);
        for (var candidate : candidates) {
            Vec3 p = candidate.position();
            // Keep Java's hypot rounding even when the target is pulled at a diagonal.
            double length = candidate.ranged() ? Math.hypot(origin.x - p.x, origin.z - p.z) : 0;
            batch.add(p.x, p.y, p.z, candidate.entityId(), candidate.ranged() ? 1 : 0, length);
        }
        if (!batch.resolve()) return reference(origin, reachSqr, cooldown, step, candidates);
        double slot = batch.value(0, 0);
        double kind = batch.value(0, 1);
        double x = batch.value(0, 2);
        double z = batch.value(0, 3);
        if (slot != (int) slot || slot < -1 || slot >= candidates.size()
                || kind != (int) kind || kind < 0 || kind >= ACTIONS.length || (slot == -1 && kind != 0)
                || !Double.isFinite(x) || !Double.isFinite(z)) {
            batch.reject("invalid target=" + slot + " action=" + kind);
            return reference(origin, reachSqr, cooldown, step, candidates);
        }
        if (batch.compare()) {
            Decision java = reference(origin, reachSqr, cooldown, step, candidates);
            if (!batch.verify(0, java.index(), java.action().ordinal(), java.x(), java.z()) || !batch.use(1)) return java;
        } else if (!batch.use(1)) {
            return reference(origin, reachSqr, cooldown, step, candidates);
        }
        return slot == -1 ? EMPTY : new Decision((int) slot, ACTIONS[(int) kind], x, z);
    }

    private static Decision reference(Vec3 origin, double reachSqr, int cooldown, double step, List<Candidate> candidates) {
        int index = -1;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate candidate = candidates.get(i);
            double distance = origin.distanceToSqr(candidate.position());
            if (!candidate.ranged() && distance > reachSqr) continue;
            int order = Double.compare(distance, best);
            if (index < 0 || order < 0 || (order == 0 && candidate.entityId() < candidates.get(index).entityId())) {
                index = i;
                best = distance;
            }
        }
        return index < 0 ? EMPTY : action(index, candidates.get(index), origin, reachSqr, cooldown, step);
    }

    public static Decision action(int index, Candidate target, Vec3 origin, double reachSqr, int cooldown, double step) {
        Vec3 p = target.position();
        double distanceSqr = origin.distanceToSqr(p);
        if (target.ranged() && distanceSqr > reachSqr) {
            Vec3 delta = origin.subtract(p);
            double length = Math.hypot(delta.x, delta.z);
            if (length > 0.001) {
                double movement = Math.min(step, length);
                return new Decision(index, Action.PULL, p.x + delta.x / length * movement, p.z + delta.z / length * movement);
            }
        }
        Action next = cooldown <= 0 && distanceSqr <= reachSqr ? Action.STRIKE : Action.WAIT;
        return new Decision(index, next, 0, 0);
    }
}
