package kim.biryeong.semiontd.combat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static java.util.Comparator.comparingDouble;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class TargetBatchTest {
    private record Row(double hp, double maximum, double priority, double progress, double distance,
                       double feature, double secondary, UUID uuid) {
        double ratio() {
            return maximum > 0 ? (float) hp / (float) maximum : 1;
        }
    }

    @Test
    void targetOrderMatchesJavaForEveryPolicy() throws Throwable {
        var library = new CombatLibrary(Path.of(System.getProperty("semion.combat.library")));
        try (var batch = new CombatBatch(library, true)) {
            var targets = batch.targets();
            Random r = new Random(0x26_03_1216L);
            for (int run = 0; run < 600; run++) {
                List<Row> choices = new ArrayList<>();
                int length = 1 + r.nextInt(48);
                for (int i = 0; i < length; i++) {
                    Row candidate = new Row(r.nextInt(10), r.nextInt(16), r.nextInt(4) - 2,
                            r.nextInt(7) / 6.0, r.nextInt(6), r.nextInt(3), r.nextInt(5),
                            new UUID(r.nextLong(), r.nextLong()));
                    if (i > 0 && i % 5 == 0) {
                        Row first = choices.getFirst();
                        candidate = new Row(first.hp, first.maximum, first.priority, first.progress, first.distance,
                                first.feature, first.secondary, first.uuid);
                    }
                    choices.add(candidate);
                    targets.write(i, candidate.hp, candidate.maximum, candidate.priority, candidate.progress,
                            candidate.distance, candidate.feature, candidate.secondary,
                            candidate.uuid.getMostSignificantBits(), candidate.uuid.getLeastSignificantBits());
                }
                for (var policy : Policy.values()) {
                    double threshold = policy == Policy.WITHER ? 2 : 0.3;
                    var java = select(policy, choices, threshold);
                    var rust = targets.resolve(policy, threshold, choices, () -> java);
                    assertNull(batch.failure(), batch.failure());
                    assertSame(java.orElse(null), rust.orElse(null), policy.name());
                }
            }
        }
    }

    private static Optional<Row> select(Policy policy, List<Row> candidates, double threshold) {
        Comparator<Row> near = comparingDouble(Row::distance);
        Comparator<Row> priority = comparingDouble(Row::priority).reversed();
        Comparator<Row> high = comparingDouble(Row::maximum).reversed();
        Comparator<Row> progress = comparingDouble(Row::progress).reversed();
        Comparator<Row> feature = comparingDouble(Row::feature).reversed();
        Stream<Row> all = candidates.stream();
        return switch (policy) {
            case STANDARD -> all.min(priority.thenComparing(Comparator.comparingLong(
                    (Row row) -> row.uuid.getMostSignificantBits()).reversed()).thenComparing(near));
            case NEAREST -> all.min(near);
            case FARTHEST -> all.max(near);
            case STRONGEST -> all.min(high);
            case WEAKEST -> all.min(comparingDouble(Row::hp));
            case FRONT -> all.min(progress);
            case PRIORITY -> all.min(priority);
            case PROGRESS_PRIORITY -> all.min(progress.thenComparing(priority));
            case STRONG_PRIORITY -> all.min(high.thenComparing(priority));
            case RATIO -> all.min(comparingDouble(Row::ratio));
            case FOX -> all.filter(t -> t.feature != 0 && t.maximum > 0 && t.hp / t.maximum <= threshold)
                    .min(comparingDouble((Row t) -> t.hp / t.maximum).thenComparing(near));
            case QUEEN -> all.filter(t -> t.feature > 0).min(feature.thenComparingDouble(Row::secondary))
                    .or(() -> candidates.stream().min(high));
            case INVASION -> all.filter(t -> t.feature != 0).min(high.thenComparing(priority).thenComparing(near));
            case REFRIGERATED -> all.filter(t -> t.feature != 0).min(priority.thenComparing(near));
            case GIANT -> all.min(feature.thenComparing(high).thenComparing(near).thenComparing(Row::uuid));
            case DREAM -> all.min(feature.thenComparing(comparingDouble(Row::secondary).reversed()).thenComparing(near));
            case ARCHER -> all.min(feature.thenComparing(high).thenComparing(near));
            case ROGUE -> all.min(comparingDouble((Row t) -> t.hp / Math.max(1, t.maximum)).thenComparing(near));
            case CLUSTER -> all.min(feature.thenComparing(near));
            case DEFENSE -> {
                Comparator<Row> defense = priority.thenComparing(near);
                Row base = all.min(defense).orElseThrow();
                yield candidates.stream().filter(t -> t.feature != 0 && Math.abs(t.distance - base.distance) < 1.0e-9)
                        .min(defense).or(() -> Optional.of(base));
            }
            case WITHER -> all.filter(t -> t.feature >= threshold).min(feature)
                    .or(() -> candidates.stream().min(comparingDouble(Row::ratio)));
            case HIGHEST_HEALTH -> all.max(comparingDouble(Row::hp));
        };
    }
}
