package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** One server thread, one reusable pair of buffers. No entity or inventory references cross the ABI. */
final class CombatBatch implements AutoCloseable {
    private static final int CAPACITY = 4096;
    private static final int CACHE_SIZE = 8192;
    private static final CombatRule[] RULES = CombatRule.values();
    private final CombatLibrary library;
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment input = arena.allocate(CAPACITY * CombatLibrary.INPUT_BYTES, 8);
    private final MemorySegment output = arena.allocate(CAPACITY * CombatLibrary.OUTPUT_BYTES, 8);
    private final Entry[] pending = new Entry[CAPACITY];
    private final Entry[] verified;
    private final SurvivalBatch survival;
    private final TargetBatch targets;
    private final FormationBatch formations;
    private final LaneBatch lanes;
    final MonsterOrders monsters;
    final TowerActions actions = new TowerActions(this);
    private final long[] compared = new long[RULES.length];
    private final long[] applied = new long[RULES.length];
    private long batches;
    private long nanos;
    private int count;
    private long tick;
    private String failure;

    CombatBatch(CombatLibrary library, boolean nativeMode) {
        this.library = library;
        verified = nativeMode ? new Entry[CACHE_SIZE] : null;
        monsters = new MonsterOrders(this, library, arena, nativeMode);
        survival = new SurvivalBatch(this, arena, library, nativeMode);
        targets = new TargetBatch(this, arena, library, nativeMode);
        formations = new FormationBatch(this, arena, library, nativeMode);
        lanes = new LaneBatch(this, arena, library, nativeMode);
    }

    LaneBatch lane(LaneBatch.Task task, int size) {
        return lanes.open(task, size);
    }

    FormationBatch formations() {
        return formations;
    }

    void recordDecisions(CombatRule rule, int count, boolean useNative) {
        (useNative ? applied : compared)[rule.ordinal()] += count;
    }

    TargetBatch targets() {
        return targets;
    }

    void reject(String reason) {
        if (failure == null) failure = "tick=" + tick + " " + reason;
    }

    SurvivalBatch survival() {
        return survival;
    }

    CombatRuntime.Metrics metrics() {
        return new CombatRuntime.Metrics(verified == null ? "shadow" : "native", batches, nanos);
    }

    void recordCall(long duration) {
        batches++;
        nanos += duration;
    }

    void survivalResult(boolean nativeMode, String error) {
        if (error != null) {
            failure = "tick=" + tick + " rule=SURVIVAL " + error;
        } else if (nativeMode) {
            applied[CombatRule.SURVIVAL.ordinal()]++;
        } else {
            compared[CombatRule.SURVIVAL.ordinal()]++;
        }
    }

    record Result(double first, double second, double third, double fourth) {
        Result(double first) {
            this(first, 0, 0, 0);
        }
    }

    private record Entry(CombatRule rule, double[] args, Result result, String context) {
    }

    private static int slot(CombatRule rule, double[] args) {
        int hash = 31 * rule.code + Arrays.hashCode(args);
        return (hash ^ (hash >>> 16)) & (CACHE_SIZE - 1);
    }

    CombatMatch match(int capacity) {
        return new CombatMatch(library, capacity);
    }

    Result lookup(CombatRule rule, double[] args) {
        if (verified == null || failure != null) {
            return null;
        }
        Entry entry = verified[slot(rule, args)];
        if (entry != null && entry.rule == rule && Arrays.equals(entry.args, args)) {
            applied[rule.ordinal()]++;
            return entry.result;
        }
        return null;
    }

    // Takes ownership of args. Never place mutable world state in the cache.
    void observe(CombatRule rule, double[] args, Result result, String context) {
        if (failure != null) return;
        if (args.length != rule.arity) {
            failure = "Invalid input length for " + rule;
            return;
        }
        for (double value : args) {
            if (!Double.isFinite(value)) return;
        }
        long offset = (long) count * CombatLibrary.INPUT_BYTES;
        input.set(JAVA_LONG, offset, rule.code);
        for (int i = 0; i < 11; i++) {
            input.set(JAVA_DOUBLE, offset + 8L * (i + 1), i < args.length ? args[i] : 0.0);
        }
        pending[count++] = new Entry(rule, args, result, context);
        if (count == CAPACITY) flush();
    }

    void finishTick() {
        monsters.finishTick();
        flush();
        tick++;
    }

    private void flush() {
        if (count == 0 || failure != null) return;
        try {
            long start = System.nanoTime();
            int status = library.evaluate(input, output, count);
            nanos += System.nanoTime() - start;
            batches++;
            if (status != 0) {
                Entry rejected = status > 0 && status <= count ? pending[status - 1] : null;
                failure = "native status=" + status + " tick=" + tick
                        + (rejected == null ? "" : " rule=" + rejected.rule + " args=" + Arrays.toString(rejected.args)
                        + " expected=" + rejected.result + " " + rejected.context);
                return;
            }
            for (int i = 0; i < count; i++) {
                Entry entry = pending[i];
                long offset = (long) i * CombatLibrary.OUTPUT_BYTES;
                Result rust = new Result(output.get(JAVA_DOUBLE, offset), output.get(JAVA_DOUBLE, offset + 8),
                        output.get(JAVA_DOUBLE, offset + 16), output.get(JAVA_DOUBLE, offset + 24));
                compared[entry.rule.ordinal()]++;
                if (!rust.equals(entry.result)) {
                    failure = "tick=" + tick + " row=" + i + " rule=" + entry.rule + " " + entry.context
                            + " args=" + Arrays.toString(entry.args) + " java=" + entry.result + " rust=" + rust;
                    return;
                }
                if (verified != null) {
                    verified[slot(entry.rule, entry.args)] = new Entry(entry.rule, entry.args, rust, null);
                }
            }
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            failure = error.toString();
        } finally {
            Arrays.fill(pending, 0, count, null);
            count = 0;
        }
    }

    String failure() {
        return failure;
    }

    long compared(CombatRule rule) {
        return compared[rule.ordinal()];
    }

    long applied(CombatRule rule) {
        return applied[rule.ordinal()];
    }

    String report() {
        StringBuilder report = new StringBuilder("Combat results batches=").append(batches)
                .append(" nativeNs=").append(nanos).append(" compared=").append(Arrays.stream(compared).sum())
                .append(" applied=").append(Arrays.stream(applied).sum()).append(" failure=").append(failure);
        for (CombatRule rule : RULES) {
            report.append(' ').append(rule).append('=').append(compared(rule)).append('/').append(applied(rule));
        }
        return report.append(lanes.report()).append(targets.report()).append(monsters.report()).toString();
    }

    @Override
    public void close() {
        flush();
        arena.close();
    }
}
