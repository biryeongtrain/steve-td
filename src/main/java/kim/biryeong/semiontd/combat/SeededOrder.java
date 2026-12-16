package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** A pair of independent lists shuffled with the same stream, in order. */
public final class SeededOrder {
    private SeededOrder() {}

    public static <T> void shuffle(long seed, List<T> items) {
        shuffle(seed, items, List.of());
    }

    public static <T, U> void shuffle(long seed, List<T> first, List<U> second) {
        int size = first.size() + second.size();
        if (size < 2) return;
        try (var batch = CombatRuntime.lane(LaneBatch.Task.SHUFFLE, size)) {
            if (batch != null) {
                batch.add((int) (seed >>> 32), (int) seed, first.size());
                for (int i = 1; i < size; i++) batch.add();
                if (batch.resolve()) {
                    int[] order = readOrder(batch, size, first.size());
                    if (order != null) {
                        if (batch.compare()) {
                            var random = new Random(seed);
                            check(batch, random, 0, first.size());
                            check(batch, random, first.size(), second.size());
                        }
                        if (batch.use(size)) {
                            apply(first, order, 0);
                            apply(second, order, first.size());
                            return;
                        }
                    }
                }
            }
        }
        var random = new Random(seed);
        Collections.shuffle(first, random);
        Collections.shuffle(second, random);
    }

    private static int[] readOrder(LaneBatch batch, int size, int split) {
        var seen = new boolean[size];
        var order = new int[size];
        for (int i = 0; i < size; i++) {
            int base = i < split ? 0 : split;
            double value = batch.value(i, 0);
            int index = (int) value;
            if (index != value || index < 0 || index >= (i < split ? split : size - split) || seen[base + index]) {
                batch.reject("Invalid permutation at " + i);
                return null;
            }
            seen[base + index] = true;
            order[i] = index;
        }
        return order;
    }

    private static void check(LaneBatch batch, Random random, int offset, int count) {
        var reference = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) reference.add(i);
        Collections.shuffle(reference, random);
        for (int i = 0; i < count; i++) {
            if (!batch.verify(offset + i, reference.get(i))) return;
        }
    }

    private static <T> void apply(List<T> items, int[] order, int offset) {
        if (items.size() < 2) return;
        var snapshot = new ArrayList<>(items);
        for (int i = 0; i < items.size(); i++) items.set(i, snapshot.get(order[offset + i]));
    }
}
