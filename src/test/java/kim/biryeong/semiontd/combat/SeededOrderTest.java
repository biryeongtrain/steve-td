package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class SeededOrderTest {
    @Test
    void consumesTheJavaStreamAcrossBothPermutationsAndFallsBackAboveCapacity() {
        var seeds = new Random(263);
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (int i = 0; i < 2048; i++) {
                long seed = switch (i) {
                    case 0 -> Long.MIN_VALUE;
                    case 1 -> Long.MAX_VALUE;
                    case 2 -> 0L;
                    case 3 -> -1L;
                    default -> seeds.nextLong();
                };
                int a = i < 4 ? 4093 : i % 67;
                int b = i < 4 ? 3 : i % 113;
                compare(seed, a, b);
            }
            long calls = CombatRuntime.metrics().calls();
            assertTrue(calls > 2000);
            compare(-1, 4096, 1);
            compare(0, 0, 1);
            assertEquals(calls, CombatRuntime.metrics().calls());
        } finally {
            CombatRuntime.stop();
        }
    }

    private static void compare(long seed, int a, int b) {
        var left = new ArrayList<>(IntStream.range(0, a).boxed().toList());
        var right = new ArrayList<>(IntStream.range(0, b).mapToObj(Integer::toString).toList());
        var expectedLeft = new ArrayList<>(left);
        var expectedRight = new ArrayList<>(right);
        var rng = new Random(seed);
        Collections.shuffle(expectedLeft, rng);
        Collections.shuffle(expectedRight, rng);
        SeededOrder.shuffle(seed, left, right);
        assertEquals(expectedLeft, left);
        assertEquals(expectedRight, right);
    }
}
