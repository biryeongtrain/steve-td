package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class OrderedTargetsTest {
    private record Candidate(int id, double value) {}

    @Test
    void firstMaxFirstMinAndCappedOrdersKeepTiesAndFallback() {
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            var random = new Random(263);
            for (int i = 0; i < 1000; i++) {
                List<Candidate> data = new ArrayList<>();
                int size = i == 999 ? 4096 : i % 81;
                for (int n = 0; n < size; n++) {
                    double value = switch (n) {
                        case 0 -> -0.0;
                        case 1 -> 0.0;
                        case 2 -> i % 37 == 0 ? Double.NaN : 3;
                        default -> random.nextInt(8);
                    };
                    data.add(new Candidate(n, value));
                }
                var comparator = Comparator.comparingDouble(Candidate::value);
                assertSame(data.stream().max(comparator).orElse(null), OrderedTargets.best(data, Candidate::value));
                assertSame(data.stream().min(comparator).orElse(null), OrderedTargets.nearest(data, Candidate::value));
                int cap = i % 19;
                assertEquals(data.stream().sorted(comparator).limit(cap).toList(),
                        OrderedTargets.nearest(data, Candidate::value, cap));
            }
            assertTrue(CombatRuntime.metrics().calls() > 2500);
        } finally {
            CombatRuntime.stop();
        }
    }
}
