package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class AreaBatchTest {
    private record Target(Vec3 point, UUID id, int slot) {}

    @Test
    void radiusPredicateOrderAndNearestLimitMatchIncludingUuidTiesAndDuplicates() {
        var random = new Random(0x260315);
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (int sample = 0; sample < 1000; sample++) {
                var input = new ArrayList<Target>();
                Vec3 center = new Vec3(random.nextInt(25_000_000), 70, random.nextInt(25_000_000));
                double radius = random.nextInt(1, 9);
                for (int i = 0; i < 1 + sample % 100; i++) {
                    var location = center.add(random.nextInt(-4, 5), random.nextInt(-4, 5), random.nextInt(-4, 5));
                    if (i < 4) location = center.add(radius, 0, 0);
                    var id = new UUID(random.nextLong(), random.nextLong());
                    if (i == 2) id = input.getFirst().id();
                    input.add(new Target(location, id, i));
                }
                int limit = sample % 7 == 0 ? Integer.MAX_VALUE : sample % 8 + 1;
                var inside = input.stream().filter(t -> t.point.distanceToSqr(center) <= radius * radius).toList();
                Predicate<Target> eligible = target -> target.slot % 3 != 1;
                var expected = inside.stream().filter(eligible).toList();
                if (expected.size() > limit) {
                    expected = expected.stream().sorted(Comparator.comparingDouble((Target t) -> t.point.distanceToSqr(center))
                            .thenComparing(Target::id)).limit(limit).toList();
                }
                List<Target> calls = new ArrayList<>();
                var actual = AreaBatch.select(input, center, radius * radius, limit, Target::point, Target::id, t -> {
                    calls.add(t);
                    return eligible.test(t);
                });
                assertEquals(inside, calls, "predicate order " + sample);
                assertEquals(expected, actual, "order " + sample);
                CombatRuntime.finishTick();
            }
        } finally {
            CombatRuntime.stop();
        }
    }

    @Test
    void catSplashUsesNearestSixAcrossChunkBoundariesAtLargeCoordinates() {
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (int offset = 0; offset < 16; offset++) {
                Vec3 center = new Vec3(11_393_288.5 + offset, 6.5, 4_369_054.5 + offset);
                var input = new ArrayList<Target>();
                for (int i = 7; i >= 1; i--) {
                    input.add(new Target(center.add(2.5 * i / 8, 0, 0), new UUID(0, -i), i));
                }
                input.add(new Target(center.add(3, 0, 0), new UUID(0, 8), 8));
                var selected = AreaBatch.select(input, center, 2.5 * 2.5, 6,
                        Target::point, Target::id, target -> true);
                assertEquals(List.of(1, 2, 3, 4, 5, 6), selected.stream().map(Target::slot).toList());
                CombatRuntime.finishTick();
            }
        } finally {
            CombatRuntime.stop();
        }
    }

    @Test
    void nestedAreaEffectAndMovingTargetDoNotReuseStalePositions() {
        var points = new ArrayList<>(List.of(new Vec3(1, 0, 0), new Vec3(2, 0, 0), new Vec3(3, 0, 0)));
        var slots = List.of(0, 1, 2);
        CombatRuntime.start();
        try {
            var calls = new ArrayList<Integer>();
            var result = AreaBatch.select(slots, Vec3.ZERO, 9, 1, points::get, i -> new UUID(0, i), i -> {
                calls.add(i);
                if (i == 0) {
                    points.set(1, new Vec3(5, 0, 0));
                    points.set(2, new Vec3(.5, 0, 0));
                    var inner = AreaBatch.select(slots, Vec3.ZERO, 9, 2, points::get, j -> new UUID(0, j), j -> true);
                    assertEquals(List.of(0, 2), inner);
                }
                return true;
            });
            assertEquals(List.of(0, 2), calls);
            assertEquals(List.of(2), result);
        } finally {
            CombatRuntime.stop();
        }
    }
}
