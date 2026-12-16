package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.tower.atlantis.AtlantisPressure;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class PressureParityTest {
    private record View(int stacks, GridPosition source, boolean expired, double burst, double slow) {}

    private static List<View> trace() {
        ArrayList<View> result = new ArrayList<>();
        var random = new Random(263);
        var owners = List.of(new UUID(91,1), new UUID(91,2));
        AtlantisPressure.clearAll();
        try {
            for (int i = 0; i < 10000; i++) {
                UUID owner = owners.get(random.nextInt(2));
                UUID enemy = new UUID(45, random.nextInt(30));
                var position = new GridPosition(random.nextInt(7), 64, random.nextInt(8));
                if (random.nextBoolean()) {
                    AtlantisPressure.addStacks(enemy, owner, position, 1 + random.nextInt(5),
                            10.0 * random.nextInt(5), 1 + random.nextInt(12), random.nextInt(1,101));
                }
                int stacks = AtlantisPressure.stacks(owner, enemy);
                var source = AtlantisPressure.sourceTower(owner, enemy);
                boolean expired = AtlantisPressure.tickExpired(owner, enemy, random.nextInt(-1,30));
                double burst = expired || random.nextInt(9) == 0
                        ? AtlantisPressure.consumeForBurst(owner, enemy, random.nextDouble(), 2.0) : 0;
                result.add(new View(stacks, source, expired, burst, AtlantisPressure.slowMagnitude(stacks)));
                if (CombatRuntime.enabled() && i % 100 == 0) CombatRuntime.finishTick();
            }
            return result;
        } finally {
            AtlantisPressure.clearAll();
        }
    }

    @Test
    void ownerAndSourceSurviveRandomHitsRefreshesConsumptionAndTimeSteps() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        var expected = trace();
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            var actual = trace();
            for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), actual.get(i), "event " + i);
            CombatRuntime.finishTick();
        } finally {
            CombatRuntime.stop();
        }
    }
}
