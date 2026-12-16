package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** Borrowed workspace for a single ordered event. Release it before invoking world callbacks. */
public final class LaneBatch implements AutoCloseable {
    public enum Task {
        SLOTS(101), FORM_UP(102), DEATH(103), REVIVAL(104), AREA(105), SHUFFLE(106), PACK(107), ACTIONS(108), POWER(109), ORDERED_TARGETS(110),
        PRESSURE_WALL(111), BOSS(112);

        private final int op;
        Task(int op) {
            this.op = op;
        }
    }

    private static final int LIMIT = 4096;
    private final MemorySegment input;
    private final MemorySegment output;
    private final CombatBatch owner;
    private final CombatLibrary library;
    private final boolean apply;
    private final boolean compare;
    private final long[] comparisons = new long[Task.values().length];
    private final long[] applied = new long[Task.values().length];
    private int size;
    private int cursor;
    private Task task;
    private boolean resolved;

    LaneBatch(CombatBatch owner, Arena arena, CombatLibrary library, boolean nativeMode) {
        this.owner = owner;
        this.library = library;
        apply = nativeMode;
        compare = CombatRuntime.compareDirect(nativeMode);
        input = arena.allocate(LIMIT * CombatLibrary.INPUT_BYTES, 8);
        output = arena.allocate(LIMIT * CombatLibrary.OUTPUT_BYTES, 8);
    }

    LaneBatch open(Task next, int count) {
        if (task != null || count < 1 || count > LIMIT || owner.failure() != null) return null;
        task = next;
        size = count;
        cursor = 0;
        resolved = false;
        return this;
    }

    public void add(double... values) {
        if (task == null || cursor >= size || values.length > 11) throw new IllegalStateException("Invalid lane row");
        long base = cursor++ * CombatLibrary.INPUT_BYTES;
        input.set(JAVA_LONG, base, task.op);
        for (int i = 0; i < 11; i++) {
            input.set(JAVA_DOUBLE, base + 8L * (i + 1), i < values.length ? values[i] : 0.0);
        }
    }

    public boolean resolve() {
        if (task == null || resolved || cursor != size) throw new IllegalStateException("Incomplete lane batch");
        if (owner.failure() != null) return false;
        try {
            long start = System.nanoTime();
            int status = library.evaluate(input, output, size);
            owner.recordCall(System.nanoTime() - start);
            if (status != 0) {
                owner.reject(task + " status=" + status + " rows=" + size);
                return false;
            }
            resolved = true;
            return true;
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            owner.reject(task + " " + error);
            return false;
        }
    }

    public double value(int row, int column) {
        if (!resolved || row < 0 || row >= size || column < 0 || column >= 4) {
            throw new IllegalStateException("Invalid lane result");
        }
        return output.get(JAVA_DOUBLE, row * CombatLibrary.OUTPUT_BYTES + 8L * column);
    }

    boolean nativeMode() {
        return apply && owner.failure() == null;
    }

    public boolean compare() {
        return compare;
    }

    public boolean verify(int row, double... expected) {
        if (!compare) return true;
        comparisons[task.ordinal()]++;
        for (int i = 0; i < expected.length; i++) {
            if (Double.compare(expected[i], value(row, i)) != 0) {
                owner.reject(task + " row=" + row + " column=" + i + " java="
                        + Arrays.toString(expected) + " rust=" + value(row, i));
                return false;
            }
        }
        return true;
    }

    void reject(String detail) {
        owner.reject(task + " " + detail);
    }

    public boolean use(int count) {
        if (!resolved || !apply || owner.failure() != null) return false;
        applied[task.ordinal()] += count;
        return true;
    }

    String report() {
        var result = new StringBuilder(" lane");
        for (Task operation : Task.values()) {
            int i = operation.ordinal();
            result.append(' ').append(operation).append('=').append(comparisons[i]).append('/').append(applied[i]);
        }
        return result.toString();
    }

    @Override
    public void close() {
        task = null;
        resolved = false;
    }
}
