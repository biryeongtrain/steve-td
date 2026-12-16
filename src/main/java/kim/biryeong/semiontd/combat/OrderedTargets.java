package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Highest priority, nearest and nearest N with ties kept in the source's encounter order. */
public final class OrderedTargets {
    private OrderedTargets() {}

    public static <T> T best(List<T> items, ToDoubleFunction<T> score) {
        return first(items, score, 0);
    }

    public static <T> T nearest(List<T> items, ToDoubleFunction<T> distance) {
        return first(items, distance, 1);
    }

    private static <T> T first(List<T> items, ToDoubleFunction<T> value, int mode) {
        if (items.size() <= 1) return items.isEmpty() ? null : items.getFirst();
        if (!CombatRuntime.enabled()) {
            var order = Comparator.comparingDouble(value);
            return (mode == 0 ? items.stream().max(order) : items.stream().min(order)).orElse(null);
        }
        return select(items, value, mode, 1).getFirst();
    }

    public static <T> List<T> nearest(List<T> items, ToDoubleFunction<T> distance, int count) {
        if (count <= 0 || items.isEmpty()) return List.of();
        if (!CombatRuntime.enabled() || items.size() == 1) {
            return items.stream().sorted(Comparator.comparingDouble(distance)).limit(count).toList();
        }
        return select(items, distance, 2, Math.min(count, items.size()));
    }

    private static <T> List<T> select(List<T> items, ToDoubleFunction<T> key, int mode, int count) {
        double[] scores = new double[items.size()];
        boolean valid = true;
        for (int i = 0; i < scores.length; i++) {
            scores[i] = key.applyAsDouble(items.get(i));
            valid &= Double.isFinite(scores[i]);
        }
        List<Integer> reference = null;
        try (var batch = valid ? CombatRuntime.lane(LaneBatch.Task.ORDERED_TARGETS, items.size() + 1) : null) {
            if (batch != null) {
                batch.add(mode, count);
                for (double value : scores) batch.add(value);
                if (batch.resolve()) {
                    boolean accepted = batch.value(0, 0) == count;
                    if (batch.compare()) {
                        reference = original(scores, mode, count);
                        accepted &= batch.verify(0, count);
                        for (int i = 0; i < count; i++) accepted &= batch.verify(i + 1, reference.get(i));
                    }
                    var result = new ArrayList<T>(count);
                    var seen = new boolean[items.size()];
                    for (int i = 1; i <= count && accepted; i++) {
                        double row = batch.value(i, 0);
                        int idx = (int) row;
                        if (idx < 0 || idx >= items.size() || row != idx || seen[idx]) {
                            accepted = false;
                        } else {
                            result.add(items.get(idx));
                            seen[idx] = true;
                        }
                    }
                    if (accepted && batch.use(count)) return result;
                    if (!accepted && !batch.compare()) batch.reject("Invalid target order");
                }
            }
        }
        if (reference == null) reference = original(scores, mode, count);
        return reference.stream().map(items::get).toList();
    }

    private static List<Integer> original(double[] scores, int mode, int count) {
        var sequence = java.util.stream.IntStream.range(0, scores.length).boxed();
        Comparator<Integer> order = Comparator.comparingDouble(i -> scores[i]);
        if (mode == 2) return sequence.sorted(order).limit(count).toList();
        return List.of((mode == 0 ? sequence.max(order) : sequence.min(order)).orElseThrow());
    }
}
