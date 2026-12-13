package kim.biryeong.semiontd.entity.ysm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure viewer-local decisions. No game state or network packets are changed here. */
final class YsmPolicy {
    enum Tier {
        HIGH(10_240, 1), MEDIUM(2_560, 4), LOW(512, 8), BASE(0, 0);

        final int estimatedBytes;
        final int perTick;

        Tier(int estimatedBytes, int perTick) {
            this.estimatedBytes = estimatedBytes;
            this.perTick = perTick;
        }
    }

    record Candidate<T>(T key, int id, double distanceSquared, Tier previous, boolean selected, boolean hold) {
    }

    record Assignment<T>(T key, Tier tier) {
    }

    /** Nonzero while Vistack should own the pair. Only distance hides need hysteresis. */
    static int reentryRange(int cutoff, double distanceSquared, boolean chunkReady) {
        if (cutoff == 0) {
            return 0;
        }
        if (distanceSquared > cutoff * cutoff) {
            return cutoff - 4;
        }
        return chunkReady ? 0 : cutoff;
    }

    static <T> List<Assignment<T>> rank(List<Candidate<T>> candidates, int highLimit, int mediumLimit) {
        candidates = new ArrayList<>(candidates);
        List<Assignment<T>> result = new ArrayList<>(candidates.size());
        select(candidates, result, Tier.HIGH, highLimit, 16, 18);
        select(candidates, result, Tier.MEDIUM, mediumLimit, 28, 31);
        for (var c : candidates) {
            int range = c.previous() != Tier.BASE ? 52 : 48;
            result.add(new Assignment<>(c.key(), c.distanceSquared() <= range * range ? Tier.LOW : Tier.BASE));
        }
        return result;
    }

    private static <T> void select(List<Candidate<T>> candidates, List<Assignment<T>> result,
                                   Tier tier, int limit, int enter, int exit) {
        // A hold protects the current tier only. A recent M assignment must never
        // displace a nearer H just because the latter's hold expired first.
        candidates.sort(Comparator.<Candidate<T>, Boolean>comparing(c -> !c.selected())
                .thenComparing(c -> !(c.hold() && c.previous() == tier))
                .thenComparingDouble(Candidate::distanceSquared)
                .thenComparing(Candidate::previous)
                .thenComparingInt(Candidate::id));
        for (var it = candidates.iterator(); limit > 0 && it.hasNext();) {
            var c = it.next();
            int range = c.previous() == tier ? exit : enter;
            if (c.distanceSquared() <= range * range) {
                result.add(new Assignment<>(c.key(), tier));
                it.remove();
                limit--;
            }
        }
    }

    /** Track actual occupancy while queued changes are spread over multiple ticks. */
    static final class Capacity {
        private final int[] free = new int[Tier.values().length];

        Capacity(int highLimit, int mediumLimit) {
            free[Tier.HIGH.ordinal()] = highLimit;
            free[Tier.MEDIUM.ordinal()] = mediumLimit;
        }

        void occupy(Tier tier) {
            free[tier.ordinal()]--;
        }

        Tier admit(Tier current, Tier goal) {
            if (goal == Tier.LOW || free[goal.ordinal()] > 0) {
                return goal;
            }
            // A full H/M swap can release the H slot via L without oversubscribing M.
            return current == Tier.BASE || current == Tier.HIGH ? Tier.LOW : current;
        }

        void replace(Tier current, Tier next) {
            free[current.ordinal()]++;
            occupy(next);
        }
    }

    static final class Budget {
        private final int[] used = new int[Tier.values().length];
        private int remaining;

        Budget(int serverRemaining) {
            remaining = Math.min(16 * 1024, serverRemaining);
        }

        boolean reserve(Tier tier) {
            if (used[tier.ordinal()] >= tier.perTick || remaining < tier.estimatedBytes) {
                return false;
            }
            remaining -= tier.estimatedBytes;
            used[tier.ordinal()]++;
            return true;
        }
    }

    private YsmPolicy() {
    }
}
