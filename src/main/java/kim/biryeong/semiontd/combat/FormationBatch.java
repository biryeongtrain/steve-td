package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** Single lane snapshot taken before wave-start mutations. No world handles in native code. */
public final class FormationBatch {
    public record Opening(boolean triangle, boolean twin, boolean independent, boolean overheated) {}
    public record Board(List<Opening> openings, int twinGroups, double twinRatio) {}
    private static final int CAPACITY = 1024;
    private final MemorySegment input;
    private final MemorySegment output;
    private final CombatBatch owner;
    private final CombatLibrary library;
    private final boolean nativeMode;
    private final boolean compare;

    FormationBatch(CombatBatch owner, Arena arena, CombatLibrary library, boolean nativeMode) {
        this.owner = owner;
        this.library = library;
        this.nativeMode = nativeMode;
        this.compare = CombatRuntime.compareDirect(nativeMode);
        input = arena.allocate(CAPACITY * CombatLibrary.INPUT_BYTES, 8);
        output = arena.allocate(CAPACITY * CombatLibrary.OUTPUT_BYTES, 8);
    }

    boolean accepts(int size) {
        return size > 0 && size <= CAPACITY && owner.failure() == null;
    }

    public void write(int index, int kind, double x, double y, double z, double triangleRadius,
                      double independentRadius, int neighbors, int heat, int limit, int weight,
                      boolean field, boolean attacker, boolean blocksIndependent, boolean role,
                      boolean triangle, boolean twin, boolean independent, boolean target, boolean heatType) {
        int flags = (field ? 1 : 0) | (attacker ? 2 : 0) | (blocksIndependent ? 4 : 0)
                | (role ? 8 : 0) | (triangle ? 16 : 0) | (twin ? 32 : 0) | (independent ? 64 : 0)
                | (target ? 128 : 0) | (heatType ? 256 : 0);
        long base = index * CombatLibrary.INPUT_BYTES;
        input.set(JAVA_LONG, base, CombatRule.FORMATION.code);
        input.set(JAVA_DOUBLE, base + 8, flags);
        input.set(JAVA_DOUBLE, base + 16, kind);
        input.set(JAVA_DOUBLE, base + 24, x);
        input.set(JAVA_DOUBLE, base + 32, y);
        input.set(JAVA_DOUBLE, base + 40, z);
        input.set(JAVA_DOUBLE, base + 48, triangleRadius);
        input.set(JAVA_DOUBLE, base + 56, independentRadius);
        input.set(JAVA_DOUBLE, base + 64, neighbors);
        input.set(JAVA_DOUBLE, base + 72, heat);
        input.set(JAVA_DOUBLE, base + 80, limit);
        input.set(JAVA_DOUBLE, base + 88, weight);
    }

    public Board resolve(int count, Supplier<Board> original) {
        if (!accepts(count)) return original.get();
        int status;
        try {
            long start = System.nanoTime();
            status = library.evaluate(input, output, count);
            owner.recordCall(System.nanoTime() - start);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            owner.reject("formation " + error);
            return original.get();
        }
        if (status != 0) {
            owner.reject("formation status=" + status);
            return original.get();
        }
        Opening[] openings = new Opening[count];
        for (int i = 0; i < count; i++) {
            int bits = (int) output.get(JAVA_DOUBLE, i * CombatLibrary.OUTPUT_BYTES);
            openings[i] = new Opening((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0);
        }
        Board board = new Board(List.of(openings), (int) output.get(JAVA_DOUBLE, 8), output.get(JAVA_DOUBLE, 16));
        if (compare) {
            Board reference = original.get();
            if (!reference.equals(board)) {
                owner.reject("formation java=" + reference + " rust=" + board);
                return reference;
            }
            owner.recordDecisions(CombatRule.FORMATION, count, false);
            if (!nativeMode) return reference;
        }
        owner.recordDecisions(CombatRule.FORMATION, count, true);
        return board;
    }
}
