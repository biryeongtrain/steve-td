package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import kim.biryeong.semiontd.entity.defender.LaneDefenseEntity;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import net.minecraft.world.entity.LivingEntity;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** Each query scores a complete, ordered candidate list in a single native call. */
public final class TargetBatch {
    public enum Policy {
        STANDARD(1), NEAREST(2), FARTHEST(3), STRONGEST(4), WEAKEST(5), FRONT(6), PRIORITY(7),
        PROGRESS_PRIORITY(8), STRONG_PRIORITY(9), RATIO(10), FOX(11), QUEEN(12), INVASION(13),
        REFRIGERATED(14), GIANT(15), DREAM(16), ARCHER(17), ROGUE(18), CLUSTER(19),
        DEFENSE(20), WITHER(21), HIGHEST_HEALTH(22);

        final int code;
        Policy(int code) {
            this.code = code;
        }
    }

    private static final int CAPACITY = 4096;
    static final int BYTES = 72;
    private final CombatBatch owner;
    private final CombatLibrary library;
    private final MemorySegment rows;
    private final boolean nativeMode;
    private final boolean compare;
    private final long[] comparisons = new long[Policy.values().length];
    private final long[] uses = new long[Policy.values().length];
    private boolean writing;

    TargetBatch(CombatBatch owner, Arena arena, CombatLibrary library, boolean nativeMode) {
        this.owner = owner;
        this.library = library;
        this.nativeMode = nativeMode;
        compare = CombatRuntime.compareDirect(nativeMode);
        rows = arena.allocate((long) CAPACITY * BYTES, 8);
    }

    public Optional<SemionMonsterEntity> select(Policy policy, SemionTowerEntity source, List<SemionMonsterEntity> candidates,
                                                Supplier<Optional<SemionMonsterEntity>> javaChoice) {
        return select(policy, source, candidates, 0, null, null, javaChoice);
    }

    public Optional<SemionMonsterEntity> select(Policy policy, SemionTowerEntity source, List<SemionMonsterEntity> candidates,
                                                double threshold, ToDoubleFunction<SemionMonsterEntity> feature,
                                                ToDoubleFunction<SemionMonsterEntity> secondary,
                                                Supplier<Optional<SemionMonsterEntity>> javaChoice) {
        if (!canSelect(candidates)) return javaChoice.get();
        boolean entityHealth = policy == Policy.RATIO || policy == Policy.FOX || policy == Policy.WITHER
                || policy == Policy.HIGHEST_HEALTH;
        boolean priority = switch (policy) {
            case STANDARD, PRIORITY, PROGRESS_PRIORITY, STRONG_PRIORITY, INVASION, REFRIGERATED -> true;
            default -> false;
        };
        writing = true;
        try {
            for (int i = 0; i < candidates.size(); i++) {
                var entity = candidates.get(i);
                if (entity == null) return javaChoice.get();
                var monster = entity.runtimeMonster();
                double hp = monster == null || entityHealth ? entity.getHealth() : monster.health();
                double max = monster == null || entityHealth ? entity.getMaxHealth() : monster.maxHealth();
                UUID id = policy == Policy.GIANT && monster != null ? monster.logicalId() : entity.getUUID();
                long hi = id.getMostSignificantBits();
                long lo = id.getLeastSignificantBits();
                if (policy == Policy.STANDARD) {
                    UUID towerId = source.getUUID();
                    hi = towerId.getMostSignificantBits() ^ Long.rotateLeft(towerId.getLeastSignificantBits(), 17)
                            ^ Long.rotateLeft(hi, 31) ^ Long.rotateLeft(lo, 47);
                }
                write(i, hp, max, priority && monster != null ? monster.targetPriorityScore() : 0,
                        monster == null ? 0 : monster.laneProgress(), source == null ? 0 : source.distanceToSqr(entity),
                        policy == Policy.WITHER && monster != null ? monster.maxHealth()
                                : feature == null ? 0 : feature.applyAsDouble(entity),
                        secondary == null ? 0 : secondary.applyAsDouble(entity), hi, lo);
            }
        } finally {
            writing = false;
        }
        return resolve(policy, threshold, candidates, javaChoice);
    }

    public LivingEntity defense(SemionMonsterEntity source, List<LivingEntity> candidates,
                                Predicate<LivingEntity> preferred, Supplier<LivingEntity> javaChoice) {
        if (!canSelect(candidates)) return javaChoice.get();
        writing = true;
        try {
            for (int i = 0; i < candidates.size(); i++) {
                LivingEntity entity = candidates.get(i);
                write(i, 0, 0, ((LaneDefenseEntity) entity).aggroPriority(), 0, source.distanceToSqr(entity),
                        preferred.test(entity) ? 1 : 0, 0, 0, 0);
            }
        } finally {
            writing = false;
        }
        return resolve(Policy.DEFENSE, 0, candidates, () -> Optional.ofNullable(javaChoice.get())).orElse(null);
    }

    private boolean canSelect(List<?> choices) {
        return !writing && owner.failure() == null && choices != null && !choices.isEmpty() && choices.size() <= CAPACITY;
    }

    void write(int index, double hp, double max, double priority, double progress, double distance,
               double feature, double secondary, long hi, long lo) {
        long offset = (long) index * BYTES;
        rows.set(JAVA_DOUBLE, offset, hp);
        rows.set(JAVA_DOUBLE, offset + 8, max);
        rows.set(JAVA_DOUBLE, offset + 16, priority);
        rows.set(JAVA_DOUBLE, offset + 24, progress);
        rows.set(JAVA_DOUBLE, offset + 32, distance);
        rows.set(JAVA_DOUBLE, offset + 40, feature);
        rows.set(JAVA_DOUBLE, offset + 48, secondary);
        rows.set(JAVA_LONG, offset + 56, hi);
        rows.set(JAVA_LONG, offset + 64, lo);
    }

    <T> Optional<T> resolve(Policy policy, double threshold, List<T> candidates, Supplier<Optional<T>> javaChoice) {
        int slot;
        try {
            long start = System.nanoTime();
            slot = library.select(policy.code, threshold, rows, candidates.size());
            owner.recordCall(System.nanoTime() - start);
        } catch (Throwable e) {
            if (e instanceof VirtualMachineError fatal) throw fatal;
            owner.reject("target=" + policy + " " + e);
            return javaChoice.get();
        }
        if (slot < -1 || slot >= candidates.size()) {
            owner.reject("target=" + policy + " invalid slot=" + slot + " size=" + candidates.size());
            return javaChoice.get();
        }
        Optional<T> selected = slot == -1 ? Optional.empty() : Optional.of(candidates.get(slot));
        if (compare) {
            Optional<T> reference = javaChoice.get();
            comparisons[policy.ordinal()]++;
            if (reference.orElse(null) != selected.orElse(null)) {
                owner.reject("target=" + policy + " size=" + candidates.size() + " java="
                        + reference.map(candidates::indexOf).orElse(-1) + " rust=" + slot);
                return reference;
            }
            if (!nativeMode) return reference;
        }
        uses[policy.ordinal()]++;
        return selected;
    }

    String report() {
        StringBuilder result = new StringBuilder(" targets");
        for (Policy policy : Policy.values()) {
            int i = policy.ordinal();
            if (comparisons[i] == 0 && uses[i] == 0) continue;
            result.append(' ').append(policy).append('=').append(comparisons[i]).append('/').append(uses[i]);
        }
        return result.toString();
    }
}
