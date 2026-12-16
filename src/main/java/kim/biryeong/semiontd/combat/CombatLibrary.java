package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

final class CombatLibrary {
    static final int INPUT_BYTES = 96;
    static final int OUTPUT_BYTES = 32;
    private final MethodHandle batch;
    private final MethodHandle select;
    private final MethodHandle lane;
    private final MethodHandle createMatch;
    private final MethodHandle stepMatch;
    private final MethodHandle closeMatch;

    CombatLibrary(Path path) throws Throwable {
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("Use an absolute path for the Semion combat library.");
        }
        SymbolLookup library = SymbolLookup.libraryLookup(path.toRealPath(), Arena.global());
        Linker linker = Linker.nativeLinker();
        MethodHandle abi = linker.downcallHandle(library.findOrThrow("semion_combat_abi"),
                FunctionDescriptor.of(JAVA_INT));
        if ((int) abi.invokeExact() != 39) {
            throw new IllegalStateException("Unsupported Semion combat ABI");
        }
        lane = linker.downcallHandle(library.findOrThrow("semion_lane_step"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
        select = linker.downcallHandle(library.findOrThrow("semion_select_target"),
                FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_DOUBLE, ADDRESS, JAVA_INT));
        createMatch = linker.downcallHandle(library.findOrThrow("semion_match_new"), FunctionDescriptor.of(JAVA_LONG));
        stepMatch = linker.downcallHandle(library.findOrThrow("semion_match_step"),
                FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));
        closeMatch = linker.downcallHandle(library.findOrThrow("semion_match_close"),
                FunctionDescriptor.of(JAVA_INT, JAVA_LONG));
        batch = linker.downcallHandle(library.findOrThrow("semion_combat_batch"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
    }

    int select(int code, double threshold, MemorySegment input, int count) throws Throwable {
        if (count < 1 || count > 65536 || !input.isNative() || input.byteSize() < count * TargetBatch.BYTES) {
            throw new IllegalArgumentException("Invalid target list");
        }
        return (int) select.invokeExact(code, threshold, input, count);
    }

    long create() throws Throwable {
        return (long) createMatch.invokeExact();
    }

    int step(long handle, long tick, MemorySegment input, int count, MemorySegment output, int capacity) throws Throwable {
        return step(handle, tick, input, count, output, capacity, MemorySegment.NULL, 0);
    }

    int step(long handle, long tick, MemorySegment input, int count, MemorySegment output, int capacity,
             MemorySegment controls, int changes) throws Throwable {
        return step(handle, tick, input, count, output, capacity, controls, changes, 0);
    }

    int step(long handle, long tick, MemorySegment input, int count, MemorySegment output, int capacity,
             MemorySegment controls, int changes, int floorRows) throws Throwable {
        checkBuffers(input, output, count, capacity);
        if (floorRows < 0 || floorRows > 65536 || changes < floorRows
                || changes - floorRows > CombatMatch.CONTROLS_PER_SLOT * capacity || !controls.isNative()
                || controls.byteSize() < changes * CombatMatch.CONTROL_BYTES
                || controls.asOverlappingSlice(output).isPresent() || controls.asOverlappingSlice(input).isPresent()) {
            throw new IllegalArgumentException("Invalid combat updates");
        }
        return (int) stepMatch.invokeExact(handle, tick, input, count, output, capacity, controls, changes);
    }

    private static void checkBuffers(MemorySegment input, MemorySegment output, int count, int capacity) {
        if (capacity <= 0 || capacity > 65536 || count < 0 || count > capacity
                || input.byteSize() < count * CombatMatch.SPAWN_BYTES || output.byteSize() < capacity * CombatMatch.STATE_BYTES
                || !input.isNative() || !output.isNative() || output.isReadOnly()
                || input.asOverlappingSlice(output).isPresent()) {
            throw new IllegalArgumentException("Invalid Semion match buffers");
        }
    }

    int close(long handle) throws Throwable {
        return (int) closeMatch.invokeExact(handle);
    }

    int lane(MemorySegment input, MemorySegment output, int count,
             MemorySegment positions, MemorySegment path, int points) throws Throwable {
        checkBatch(input, output, count);
        if (count > 4096 || points < 2 || points > 4096 || !positions.isNative() || !path.isNative()
                || positions.isReadOnly() || positions.byteSize() < 40L * count || path.byteSize() < 24L * points
                || positions.asOverlappingSlice(path).isPresent() || positions.asOverlappingSlice(input).isPresent()
                || positions.asOverlappingSlice(output).isPresent() || path.asOverlappingSlice(output).isPresent()
                || path.asOverlappingSlice(input).isPresent()) {
            throw new IllegalArgumentException("Invalid lane buffers");
        }
        return (int) lane.invokeExact(input, output, count, positions, path, points);
    }

    private static void checkBatch(MemorySegment input, MemorySegment output, int count) {
        if (count <= 0 || count > 65536 || input.byteSize() < count * INPUT_BYTES
                || output.byteSize() < count * OUTPUT_BYTES || !input.isNative() || !output.isNative()
                || output.isReadOnly() || input.asOverlappingSlice(output).isPresent()) {
            throw new IllegalArgumentException("Invalid Semion combat buffers");
        }
    }

    int evaluate(MemorySegment input, MemorySegment output, int count) throws Throwable {
        checkBatch(input, output, count);
        return (int) batch.invokeExact(input, output, count);
    }
}
