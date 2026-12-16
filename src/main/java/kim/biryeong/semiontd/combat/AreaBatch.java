package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

/** Resolve one radius query. Java owns the custom predicate and invokes it once in encounter order. */
public final class AreaBatch {
    private AreaBatch() {}

    public static <T> List<T> select(List<T> candidates, Vec3 center, double radiusSqr, int limit,
                                    Function<T, Vec3> position, Function<T, UUID> logicalId, Predicate<T> filter) {
        if (candidates.isEmpty()) return List.of();
        try (var batch = CombatRuntime.lane(LaneBatch.Task.AREA, 1 + candidates.size())) {
            if (batch == null || !Double.isFinite(radiusSqr)) {
                return original(candidates, center, radiusSqr, limit, position, logicalId, filter);
            }
            boolean capped = candidates.size() > limit;
            batch.add(center.x, center.y, center.z, radiusSqr, limit);
            Vec3[] points = new Vec3[candidates.size()];
            for (int i = 0; i < points.length; i++) {
                T target = candidates.get(i);
                Vec3 p = points[i] = position.apply(target);
                if (!capped) {
                    batch.add(p.x, p.y, p.z);
                } else {
                    var id = logicalId.apply(target);
                    long high = id.getMostSignificantBits();
                    long low = id.getLeastSignificantBits();
                    batch.add(p.x, p.y, p.z, high >> 32, high & 0xffff_ffffL, low >> 32, low & 0xffff_ffffL);
                }
            }
            if (!batch.resolve()) return original(candidates, center, radiusSqr, limit, position, logicalId, filter);
            if (batch.compare()) {
                for (int i = 0; i < points.length; i++) {
                    if (!batch.verify(i + 1, points[i].distanceToSqr(center) <= radiusSqr ? 1 : 0)) {
                        return original(candidates, center, radiusSqr, limit, position, logicalId, filter);
                    }
                }
            }
            var accepted = new ArrayList<T>();
            boolean[] keep = capped ? new boolean[points.length] : null;
            boolean moved = false;
            for (int i = 0; i < points.length; i++) {
                T target = candidates.get(i);
                Vec3 current = position.apply(target);
                if (!points[i].equals(current)) moved = true;
                boolean inside = moved || !batch.nativeMode()
                        ? current.distanceToSqr(center) <= radiusSqr : batch.value(i + 1, 0) == 1;
                if (inside && filter.test(target)) {
                    accepted.add(target);
                    if (capped) keep[i] = true;
                }
            }
            if (accepted.size() <= limit) {
                if (!moved) batch.use(points.length);
                return accepted;
            }
            for (int i = 0; i < points.length && !moved; i++) {
                if (keep[i] && !position.apply(candidates.get(i)).equals(points[i])) moved = true;
            }
            if (moved) return nearest(accepted, center, limit, position, logicalId);
            List<T> ranked = new ArrayList<>(limit);
            int inRadius = (int) batch.value(0, 0);
            for (int row = 1; row <= inRadius && ranked.size() < limit; row++) {
                int index = (int) batch.value(row, 1);
                if (keep[index]) ranked.add(candidates.get(index));
            }
            if (batch.compare()) {
                var java = nearest(accepted, center, limit, position, logicalId);
                for (int i = 0; i < limit; i++) {
                    if (ranked.size() <= i || ranked.get(i) != java.get(i)) {
                        batch.reject("nearest=" + i + " candidates=" + candidates.size() + " limit=" + limit);
                        return java;
                    }
                }
                if (!batch.use(points.length)) return java;
            } else {
                batch.use(points.length);
            }
            return ranked;
        }
    }

    private static <T> List<T> original(List<T> candidates, Vec3 center, double radiusSqr, int limit,
                                        Function<T, Vec3> position, Function<T, UUID> logicalId, Predicate<T> filter) {
        List<T> accepted = candidates.stream().filter(t -> position.apply(t).distanceToSqr(center) <= radiusSqr)
                .filter(filter).toList();
        return accepted.size() <= limit ? accepted : nearest(accepted, center, limit, position, logicalId);
    }

    private static <T> List<T> nearest(List<T> accepted, Vec3 center, int limit,
                                        Function<T, Vec3> position, Function<T, UUID> logicalId) {
        return accepted.stream().sorted(Comparator.comparingDouble((T t) -> position.apply(t).distanceToSqr(center))
                .thenComparing(logicalId)).limit(limit).toList();
    }
}
