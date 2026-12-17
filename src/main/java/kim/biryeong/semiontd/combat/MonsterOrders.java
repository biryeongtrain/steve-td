package kim.biryeong.semiontd.combat;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import kim.biryeong.semiontd.entity.monster.LaneSpatialIndex;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.tower.succubus.SuccubusDreams;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** The selector still commits actions in entity tick order. No pending order can survive a changed input. */
public final class MonsterOrders {
    public enum Action { IDLE, STOP, FOLLOW, BOSS, CHASE, STRIKE, WAIT, RELEASE, REACHED }
    public record Order(Action action, int cooldown, int waypoint, double speed) {}
    public record Motion(Vec3 velocity, double drag) {}

    private static final Action[] ACTIONS = Action.values();
    private static final int CAPACITY = 4096;
    private final CombatBatch owner;
    private final CombatLibrary library;
    private final boolean nativeMode;
    private final boolean verify;
    private final MemorySegment rows;
    private final MemorySegment results;
    private final MemorySegment single;
    private final MemorySegment result;
    private final Input[] requests = new Input[CAPACITY];
    private final Int2IntOpenHashMap slots = new Int2IntOpenHashMap();
    private LaneSpatialIndex world;
    private long gameTime;
    private long batches, batched, refreshed, attacks, walks, chases, plannedStrikes;

    MonsterOrders(CombatBatch owner, CombatLibrary library, Arena arena, boolean nativeMode) {
        this.owner = owner;
        this.library = library;
        this.nativeMode = nativeMode;
        verify = CombatRuntime.compareDirect(nativeMode);
        rows = arena.allocate((long) CombatLibrary.INPUT_BYTES * CAPACITY, 8);
        results = arena.allocate((long) CombatLibrary.OUTPUT_BYTES * CAPACITY, 8);
        single = arena.allocate(CombatLibrary.INPUT_BYTES, 8);
        result = arena.allocate(CombatLibrary.OUTPUT_BYTES, 8);
        slots.defaultReturnValue(-1);
    }

    boolean verify() {
        return verify;
    }

    void finishTick() {
        world = null;
        slots.clear();
    }

    public static Order follow(SemionMonsterEntity mob, int waypoint, double base) {
        return resolve(mob, Input.follow(mob, waypoint, base));
    }

    public static Order attack(SemionMonsterEntity mob, int cooldown, double base) {
        return resolve(mob, Input.attack(mob, cooldown, base));
    }

    private static Order resolve(SemionMonsterEntity mob, Input input) {
        var engine = CombatRuntime.monsters();
        return engine == null ? input.reference() : engine.evaluate(mob, input);
    }

    record Input(int kind, double distanceSquared, double range, int cooldown, int period,
                 int waypoint, int points, double speed, double base, boolean stun, boolean sleep) {
        static Input follow(SemionMonsterEntity mob, int waypoint, double base) {
            var route = mob.pathPoints();
            double distance = waypoint >= route.size() ? 0 : mob.position().distanceToSqr(route.get(waypoint));
            return new Input(0, distance, 0, 0, 1, waypoint, route.size(), mob.movementSpeedMultiplier(),
                    base, mob.isStunned(), false);
        }

        static Input attack(SemionMonsterEntity mob, int cooldown, double base) {
            var target = mob.getTarget();
            int kind = target == null || !target.isAlive() ? 3 : mob.canTargetDefense(target) ? 1 : 2;
            return new Input(kind, kind == 1 ? mob.distanceToSqr(target) : 0, mob.attackRange(), cooldown,
                    mob.attackIntervalTicks(), 0, 0, mob.movementSpeedMultiplier(), base, mob.isStunned(),
                    SuccubusDreams.isAsleep(mob));
        }

        Order reference() {
            if (sleep) return new Order(Action.STOP, cooldown, waypoint, 0);
            int left = kind == 0 ? cooldown : Math.max(0, cooldown - 1);
            if (stun) return new Order(Action.STOP, left, waypoint, 0);
            if (kind == 0) {
                if (points == 0) return new Order(Action.IDLE, 0, waypoint, 0);
                if (waypoint >= points) return new Order(Action.BOSS, 0, waypoint, 0);
                int next = Math.sqrt(distanceSquared) <= 1.2 ? waypoint + 1 : waypoint;
                return next >= points ? new Order(Action.REACHED, 0, next, 0)
                        : new Order(Action.FOLLOW, 0, next, base * speed);
            }
            if (kind == 3) return new Order(Action.IDLE, left, 0, 0);
            if (kind == 2) return new Order(Action.RELEASE, left, 0, 0);
            if (distanceSquared > range * range) return new Order(Action.CHASE, left, 0, base * speed);
            return left == 0 ? new Order(Action.STRIKE, period, 0, 0) : new Order(Action.WAIT, left, 0, 0);
        }

        void write(MemorySegment buffer, long pos) {
            buffer.set(JAVA_LONG, pos, CombatRule.MONSTER_AI.code);
            buffer.set(JAVA_DOUBLE, pos + 8, kind);
            buffer.set(JAVA_DOUBLE, pos + 16, distanceSquared);
            buffer.set(JAVA_DOUBLE, pos + 24, range);
            buffer.set(JAVA_DOUBLE, pos + 32, cooldown);
            buffer.set(JAVA_DOUBLE, pos + 40, period);
            buffer.set(JAVA_DOUBLE, pos + 48, waypoint);
            buffer.set(JAVA_DOUBLE, pos + 56, points);
            buffer.set(JAVA_DOUBLE, pos + 64, speed);
            buffer.set(JAVA_DOUBLE, pos + 72, base);
            buffer.set(JAVA_DOUBLE, pos + 80, stun ? 1 : 0);
            buffer.set(JAVA_DOUBLE, pos + 88, sleep ? 1 : 0);
        }
    }

    private boolean run(MemorySegment in, MemorySegment out, int count) {
        if (owner.failure() != null) return false;
        try {
            long start = System.nanoTime();
            int status = library.evaluate(in, out, count);
            owner.recordCall(System.nanoTime() - start);
            if (status == 0) return true;
            owner.reject("monster order status=" + status + " rows=" + count);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) throw fatal;
            owner.reject("monster order " + failure);
        }
        return false;
    }

    // Predict the selector phase of the remaining mobs. They can be pushed, stunned, or
    // acquire a new target before their turn. Revalidate all inputs at consumption time.
    private void prepare(LaneSpatialIndex index, SemionMonsterEntity first, Input current) {
        slots.clear();
        world = index;
        gameTime = first.level().getGameTime();
        int n = 0;
        for (var mob : index.monsters()) {
            if (!mob.isAlive() || mob.isNoAi() || mob.runtimeMonster() == null) continue;
            int tick = mob.tickCount + 1;
            if (mob != first && tick > 1 && ((tick + mob.getId()) & 1) != 0) continue;
            Input input = mob == first ? current : mob.getTarget() == null
                    ? Input.follow(mob, mob.laneWaypoint(), 1.0)
                    : Input.attack(mob, mob.attackCooldown(), 1.1);
            requests[n] = input;
            input.write(rows, (long) n * CombatLibrary.INPUT_BYTES);
            slots.put(mob.getId(), n++);
            if (n == CAPACITY) break;
        }
        if (n > 0 && run(rows, results, n)) batches++;
        else slots.clear();
    }

    private Order evaluate(SemionMonsterEntity mob, Input current) {
        var index = LaneSpatialIndex.forMonster(mob);
        if (index != null && (world != index || gameTime != mob.level().getGameTime())) {
            prepare(index, mob, current);
        }
        int slot = index != null ? slots.get(mob.getId()) : -1;
        MemorySegment data;
        long offset;
        boolean fromBatch = slot >= 0 && current.equals(requests[slot]);
        if (fromBatch) {
            data = results;
            offset = (long) slot * CombatLibrary.OUTPUT_BYTES;
            batched++;
        } else {
            current.write(single, 0);
            if (!run(single, result, 1)) return current.reference();
            data = result;
            offset = 0;
            refreshed++;
        }
        double code = data.get(JAVA_DOUBLE, offset);
        double cd = data.get(JAVA_DOUBLE, offset + 8);
        double waypoint = data.get(JAVA_DOUBLE, offset + 16);
        double speed = data.get(JAVA_DOUBLE, offset + 24);
        if (code < 0 || code >= ACTIONS.length || code != (int) code || cd < 0 || cd != (int) cd
                || waypoint < 0 || waypoint != (int) waypoint || !Double.isFinite(speed)
                || (code == Action.FOLLOW.ordinal() && waypoint >= current.points())) {
            owner.reject("invalid monster decision " + current);
            return current.reference();
        }
        var order = new Order(ACTIONS[(int) code], (int) cd, (int) waypoint, speed);
        if (verify) {
            Order reference = current.reference();
            owner.recordDecisions(CombatRule.MONSTER_AI, 1, false);
            if (!order.equals(reference)) {
                owner.reject("monster " + current + " expected=" + reference + " actual=" + order);
                return reference;
            }
            if (!nativeMode) return reference;
        }
        owner.recordDecisions(CombatRule.MONSTER_AI, 1, true);
        switch (order.action()) {
            case STRIKE -> {
                attacks++;
                if (fromBatch) plannedStrikes++;
            }
            case FOLLOW -> walks++;
            case CHASE -> chases++;
            default -> {}
        }
        return order;
    }

    /** Motion consumes the actual post-navigation input. Collision feedback feeds the next entity immediately. */
    public Motion travel(Vec3 velocity, Vec3 input, float yaw, float speed, float traction, float drag) {
        float radians = yaw * ((float) Math.PI / 180.0F);
        single.set(JAVA_LONG, 0, CombatRule.MONSTER_TRAVEL.code);
        single.set(JAVA_DOUBLE, 8, velocity.x);
        single.set(JAVA_DOUBLE, 16, velocity.y);
        single.set(JAVA_DOUBLE, 24, velocity.z);
        single.set(JAVA_DOUBLE, 32, input.x);
        single.set(JAVA_DOUBLE, 40, input.y);
        single.set(JAVA_DOUBLE, 48, input.z);
        single.set(JAVA_DOUBLE, 56, Mth.sin(radians));
        single.set(JAVA_DOUBLE, 64, Mth.cos(radians));
        single.set(JAVA_DOUBLE, 72, speed);
        single.set(JAVA_DOUBLE, 80, traction);
        single.set(JAVA_DOUBLE, 88, drag);
        if (!run(single, result, 1)) return null;
        Vec3 move = new Vec3(result.get(JAVA_DOUBLE, 0), result.get(JAVA_DOUBLE, 8), result.get(JAVA_DOUBLE, 16));
        double friction = result.get(JAVA_DOUBLE, 24);
        if (!Double.isFinite(move.lengthSqr()) || !(friction >= 0 && friction <= 1)) {
            owner.reject("invalid monster motion");
            return null;
        }
        return new Motion(move, friction);
    }

    public boolean apply(Motion motion, Vec3 reference, float drag) {
        if (verify) {
            owner.recordDecisions(CombatRule.MONSTER_TRAVEL, 1, false);
            if (!motion.velocity.equals(reference) || motion.drag != drag) {
                owner.reject("motion " + motion + " expected=" + reference + " drag=" + drag);
                return false;
            }
            if (!nativeMode) return false;
        }
        owner.recordDecisions(CombatRule.MONSTER_TRAVEL, 1, true);
        return true;
    }

    String report() {
        return " aiBatches=" + batches + " planned=" + batched + " refreshed=" + refreshed
                + " walks=" + walks + " chases=" + chases + " swings=" + attacks + " plannedStrikes=" + plannedStrikes;
    }
}
