package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.MonsterState;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** One lane, one transition per eligible monster. Does not retain mobs between ticks. */
public final class SurvivalBatch {
    private static final int CAPACITY = 4096;
    private final CombatBatch owner;
    private final CombatLibrary library;
    private final boolean nativeMode;
    private final MemorySegment input;
    private final MemorySegment output;
    private final MemorySegment positions;
    private final MemorySegment path;
    private final boolean compare;
    private LaneRegionLayout lane;
    private MonsterScalingConfig config;
    private int tick;
    private int count;

    SurvivalBatch(CombatBatch owner, Arena arena, CombatLibrary library, boolean nativeMode) {
        this.owner = owner;
        this.library = library;
        this.nativeMode = nativeMode;
        compare = CombatRuntime.compareDirect(nativeMode);
        positions = arena.allocate(CAPACITY * 40L, 8);
        path = arena.allocate(CAPACITY * 24L, 8);
        input = arena.allocate(CAPACITY * CombatLibrary.INPUT_BYTES, 8);
        output = arena.allocate(CAPACITY * CombatLibrary.OUTPUT_BYTES, 8);
    }

    SurvivalBatch prepare(List<Monster> monsters, MonsterScalingConfig config, int tick) {
        return prepare(monsters, config, tick, null, null);
    }

    SurvivalBatch prepare(List<Monster> monsters, MonsterScalingConfig config, int tick,
                          LaneRegionLayout layout, ServerLevel level) {
        count = monsters.size();
        if (count < 1 || count > CAPACITY || owner.failure() != null) return null;
        this.config = config;
        this.tick = tick;
        int points = layout == null || level == null ? 0 : setPath(layout);
        lane = points == 0 ? null : layout;
        for (int i = 0; i < count; i++) {
            Monster m = monsters.get(i);
            if (lane != null) {
                Vec3 point = m.hasMinecraftEntity() && level.getEntity(m.minecraftEntityId()) instanceof SemionMonsterEntity entity
                        ? entity.position() : Vec3.ZERO;
                setPosition(i, point);
            }
            long base = (long) i * CombatLibrary.INPUT_BYTES;
            input.set(JAVA_LONG, base, CombatRule.SURVIVAL.code);
            input.set(JAVA_DOUBLE, base + 8, m.activeTicks());
            input.set(JAVA_DOUBLE, base + 16, m.laneBreachTicks());
            input.set(JAVA_DOUBLE, base + 24, m.survivalScalingIntervalTicks());
            input.set(JAVA_DOUBLE, base + 32, tick);
            input.set(JAVA_DOUBLE, base + 40, config.survivalDelayTicks());
            input.set(JAVA_DOUBLE, base + 48, config.laneBreachDelayTicks());
            input.set(JAVA_DOUBLE, base + 56, config.intervalTicks());
            input.set(JAVA_DOUBLE, base + 64, scales(m));
            input.set(JAVA_DOUBLE, base + 72, breached(m));
        }
        try {
            long start = System.nanoTime();
            int status = lane == null ? library.evaluate(input, output, count)
                    : library.lane(input, output, count, positions, path, points);
            owner.recordCall(System.nanoTime() - start);
            if (status == 0) return this;
            owner.survivalResult(nativeMode, "status=" + status);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            owner.survivalResult(nativeMode, error.toString());
        }
        return null;
    }

    private static void put(MemorySegment segment, long offset, Vec3 p) {
        segment.set(JAVA_DOUBLE, offset, p.x);
        segment.set(JAVA_DOUBLE, offset + 8, p.y);
        segment.set(JAVA_DOUBLE, offset + 16, p.z);
    }

    private int setPath(LaneRegionLayout layout) {
        int size = layout.waypoints().size() + 2;
        if (size > CAPACITY) return 0;
        put(path, 0, layout.spawn());
        for (int i = 0; i < size - 2; i++) put(path, (i + 1L) * 24L, layout.waypoints().get(i));
        put(path, (size - 1L) * 24L, layout.bossPosition());
        return size;
    }

    private void setPosition(int slot, Vec3 point) {
        put(positions, slot * 40L, point);
    }

    public double progress(int slot, LaneRegionLayout layout, Vec3 point) {
        long offset = slot * 40L;
        if (layout != lane || slot < 0 || slot >= count || owner.failure() != null
                || point.x != positions.get(JAVA_DOUBLE, offset)
                || point.y != positions.get(JAVA_DOUBLE, offset + 8)
                || point.z != positions.get(JAVA_DOUBLE, offset + 16)) {
            return layout.progressAt(point);
        }
        double projected = positions.get(JAVA_DOUBLE, offset + 24);
        if (compare || !Double.isFinite(projected) || projected < 0 || projected > 1) {
            double reference = layout.progressAt(point);
            owner.recordDecisions(CombatRule.LANE_POSITION, 1, false);
            if (Double.compare(projected, reference) != 0) {
                owner.reject("lane=" + layout.laneId() + " slot=" + slot + " tick=" + tick + " pos=" + point
                        + " progress java=" + reference + " rust=" + projected);
                return reference;
            }
            if (!nativeMode) return reference;
        }
        owner.recordDecisions(CombatRule.LANE_POSITION, 1, true);
        return projected;
    }

    private int scales(Monster m) {
        return config.enabled() && (m.ownerPlayer().isPresent() ? config.scaleIncomeMonsters() : config.scaleWaveMonsters()) ? 1 : 0;
    }

    private static int breached(Monster m) {
        return m.state() == MonsterState.REACHED_BOSS ? 1 : 0;
    }

    // Entity synchronization and previous death hooks can change lane state during the loop.
    public boolean matches(int slot, Monster m, MonsterScalingConfig config, int tick) {
        if (owner.failure() != null || slot < 0 || slot >= count || this.config != config || this.tick != tick) return false;
        long base = (long) slot * CombatLibrary.INPUT_BYTES;
        return input.get(JAVA_DOUBLE, base + 8) == m.activeTicks()
                && input.get(JAVA_DOUBLE, base + 16) == m.laneBreachTicks()
                && input.get(JAVA_DOUBLE, base + 24) == m.survivalScalingIntervalTicks()
                && input.get(JAVA_DOUBLE, base + 64) == scales(m)
                && input.get(JAVA_DOUBLE, base + 72) == breached(m);
    }

    public boolean useNative() {
        if (nativeMode) owner.survivalResult(true, null);
        return nativeMode;
    }

    public int activeTicks(int slot) {
        return (int) output.get(JAVA_DOUBLE, (long) slot * CombatLibrary.OUTPUT_BYTES);
    }

    public int breachTicks(int slot) {
        return (int) output.get(JAVA_DOUBLE, (long) slot * CombatLibrary.OUTPUT_BYTES + 8);
    }

    public int intervalTicks(int slot) {
        return (int) output.get(JAVA_DOUBLE, (long) slot * CombatLibrary.OUTPUT_BYTES + 16);
    }

    public boolean grows(int slot) {
        return output.get(JAVA_DOUBLE, (long) slot * CombatLibrary.OUTPUT_BYTES + 24) == 1.0;
    }

    public void compare(int slot, Monster monster, boolean scaled) {
        boolean equal = monster.activeTicks() == activeTicks(slot)
                && monster.laneBreachTicks() == breachTicks(slot)
                && monster.survivalScalingIntervalTicks() == intervalTicks(slot)
                && scaled == grows(slot);
        owner.survivalResult(false, equal ? null : "roundTick=" + tick + " slot=" + slot + " monster=" + monster.id()
                + " java=" + monster.activeTicks() + "/" + monster.laneBreachTicks() + "/"
                + monster.survivalScalingIntervalTicks() + "/" + scaled + " rust=" + activeTicks(slot)
                + "/" + breachTicks(slot) + "/" + intervalTicks(slot) + "/" + grows(slot));
    }
}
