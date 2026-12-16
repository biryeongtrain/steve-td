package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import kim.biryeong.semiontd.combat.BossCombat.Action;
import kim.biryeong.semiontd.combat.BossCombat.Candidate;
import kim.biryeong.semiontd.combat.BossCombat.Decision;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

final class BossCombatTest {
    @Test
    void outOfReachMeleeIsIgnoredAndRangedPullDoesNotResetCooldown() {
        var rows = List.of(new Candidate(1, new Vec3(4, 0, 0), false),
                new Candidate(2, new Vec3(8, 0, 0), true));
        assertEquals(new Decision(1, Action.PULL, 7.55, 0), BossCombat.choose(Vec3.ZERO, 9, 4, .45, rows));
        assertEquals(-1, BossCombat.choose(Vec3.ZERO, 9, 4, .45, rows.subList(0, 1)).index());
        assertEquals(-1, BossCombat.choose(Vec3.ZERO, 9, 4, .45, List.of()).index());
    }

    @Test
    void closestIdWinsOnBoundaryAndRecheckRespectsMovement() {
        var rows = List.of(new Candidate(9, new Vec3(0, 0, 3), false),
                new Candidate(3, new Vec3(0, 3, 0), true));
        assertEquals(new Decision(1, Action.STRIKE, 0, 0), BossCombat.choose(Vec3.ZERO, 9, 0, .45, rows));
        assertEquals(new Decision(1, Action.WAIT, 0, 0), BossCombat.choose(Vec3.ZERO, 9, 1, .45, rows));
        assertEquals(Action.WAIT, BossCombat.action(1, rows.getLast(), new Vec3(0, -1, 0), 9, 0, .45).action());
        assertEquals(Action.PULL, BossCombat.action(1, rows.getLast(), new Vec3(1, -1, 0), 9, 0, .45).action());
    }

    @Test
    @EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
    void randomizedPullAndAcquisitionMatchTheOriginalEntityComparator() {
        var random = new Random(0x263bd);
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (int trial = 0; trial < 2400; trial++) {
                Vec3 anchor = new Vec3(random.nextInt(-5000, 5000), 98, random.nextInt(-5000, 5000));
                var rows = new ArrayList<Candidate>();
                int cooldown = trial % 3;
                for (int i = 0; i <= trial % 17; i++) {
                    Vec3 pos = anchor.add(random.nextInt(-8, 9), random.nextInt(-3, 4), random.nextInt(-8, 9));
                    if (trial % 5 == 0) pos = anchor.add(i % 2 == 0 ? -3 : 3, 0, 0);
                    rows.add(new Candidate(random.nextInt(), pos, random.nextBoolean()));
                }
                var target = rows.stream().filter(c -> c.ranged() || c.position().distanceToSqr(anchor) <= 9)
                        .min(Comparator.comparingDouble((Candidate c) -> anchor.distanceToSqr(c.position()))
                                .thenComparingInt(Candidate::entityId)).orElse(null);
                var choice = BossCombat.choose(anchor, 9, cooldown, .45, rows);
                assertEquals(target == null ? -1 : rows.indexOf(target), choice.index());
                if (target == null) {
                    assertEquals(Action.WAIT, choice.action());
                } else if (anchor.distanceToSqr(target.position()) > 9) {
                    var delta = anchor.subtract(target.position());
                    double length = Math.hypot(delta.x, delta.z);
                    assertEquals(Action.PULL, choice.action());
                    assertEquals(target.position().x + delta.x / length * .45, choice.x());
                    assertEquals(target.position().z + delta.z / length * .45, choice.z());
                } else {
                    assertEquals(cooldown == 0 ? Action.STRIKE : Action.WAIT, choice.action());
                }
            }
            var row = new Candidate(1, Vec3.ZERO, true);
            try (var nested = CombatRuntime.lane(LaneBatch.Task.BOSS, 1)) {
                assertNotNull(nested);
                assertEquals(Action.STRIKE, BossCombat.choose(Vec3.ZERO, 9, 0, .45, List.of(row)).action());
            }
            assertEquals(Action.STRIKE, BossCombat.choose(Vec3.ZERO, 9, 0, .45,
                    java.util.Collections.nCopies(4096, row)).action());
            CombatRuntime.finishTick();
        } finally {
            CombatRuntime.stop();
        }
    }
}
