package kim.biryeong.semiontd.entity.ysm;

import static kim.biryeong.semiontd.entity.ysm.YsmPolicy.Tier.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YsmPolicyTest {
    private static YsmPolicy.Candidate<Integer> candidate(int id, double distance, YsmPolicy.Tier old) {
        return new YsmPolicy.Candidate<>(id, id, distance * distance, old, false, false);
    }

    @Test
    void distanceHysteresisPreservesPreviousTierOnlyInTheExitBand() {
        for (var t : List.of(HIGH, MEDIUM, LOW)) {
            double d = switch (t) {
                case HIGH -> 17;
                case MEDIUM -> 30;
                default -> 51;
            };
            var slots = new ArrayList<>(List.of(candidate(1, d, t), candidate(2, d, BASE)));
            var ranked = YsmPolicy.rank(slots, 8, 16);
            assertEquals(t, ranked.getFirst().tier());
            assertNotEquals(t, ranked.getLast().tier());
        }
        var far = new ArrayList<>(List.of(candidate(1, 52.1, LOW)));
        assertEquals(BASE, YsmPolicy.rank(far, 8, 16).getFirst().tier());
    }

    @Test
    void denseBoardUsesStableViewerLocalLimitsAndHonorsSelection() {
        var slots = new ArrayList<YsmPolicy.Candidate<Integer>>();
        for (int i = 0; i < 63; i++) {
            slots.add(candidate(i, 8, BASE));
        }
        slots.add(new YsmPolicy.Candidate<>(63, 63, 200.0, LOW, true, false));
        Collections.reverse(slots);
        var choices = YsmPolicy.rank(slots, 8, 16);
        assertEquals(63, choices.getFirst().key());
        assertEquals(0, choices.get(1).key());
        assertEquals(8, choices.stream().filter(c -> c.tier() == HIGH).count());
        assertEquals(16, choices.stream().filter(c -> c.tier() == MEDIUM).count());
        assertEquals(40, choices.stream().filter(c -> c.tier() == LOW).count());
        assertTrue(YsmPolicy.rank(slots, 0, 0).stream().allMatch(c -> c.tier() == LOW));
    }

    @Test
    void missingChunkKeepsThePairEvenWhenTheTowerSpawnsInsideTheCutoff() {
        assertEquals(56, YsmPolicy.reentryRange(56, 54 * 54, false));
        assertEquals(0, YsmPolicy.reentryRange(56, 54 * 54, true));
        assertEquals(52, YsmPolicy.reentryRange(56, 57 * 57, true));
        assertEquals(52, YsmPolicy.reentryRange(56, 57 * 57, false));
        assertEquals(0, YsmPolicy.reentryRange(0, 15 * 15, false));
    }

    @Test
    void returningPlayersDoNotChurnBetweenTiersAsStaggeredHoldsExpire() {
        var slots = List.of(candidate(1, 8, HIGH),
                new YsmPolicy.Candidate<>(2, 2, 144, MEDIUM, false, true),
                new YsmPolicy.Candidate<>(3, 3, 225, LOW, false, true));
        assertEquals(List.of(new YsmPolicy.Assignment<>(1, HIGH),
                new YsmPolicy.Assignment<>(2, MEDIUM), new YsmPolicy.Assignment<>(3, LOW)),
                YsmPolicy.rank(slots, 1, 1));
    }

    @Test
    void aQueuedSwapCannotExceedEitherActualViewerLimit() {
        var capacity = new YsmPolicy.Capacity(1, 1);
        capacity.occupy(HIGH);
        capacity.occupy(MEDIUM);
        assertEquals(MEDIUM, capacity.admit(MEDIUM, HIGH));
        assertEquals(LOW, capacity.admit(BASE, HIGH));
        assertEquals(LOW, capacity.admit(HIGH, MEDIUM));
        capacity.replace(HIGH, LOW);
        assertEquals(HIGH, capacity.admit(MEDIUM, HIGH));
        capacity.replace(MEDIUM, HIGH);
        assertEquals(MEDIUM, capacity.admit(LOW, MEDIUM));
        capacity.replace(LOW, MEDIUM);
        assertEquals(LOW, capacity.admit(LOW, HIGH));
        assertEquals(LOW, capacity.admit(LOW, MEDIUM));
    }

    @Test
    void limitsBytesAndPerTierCountsTogether() {
        var budget = new YsmPolicy.Budget(128 * 1024);
        for (int i = 0; i < 8; i++) {
            assertTrue(budget.reserve(LOW));
        }
        assertFalse(budget.reserve(LOW));
        assertTrue(budget.reserve(HIGH));
        assertFalse(budget.reserve(MEDIUM));
        assertFalse(new YsmPolicy.Budget(511).reserve(LOW));
        assertFalse(new YsmPolicy.Budget(16 * 1024).reserve(BASE));
    }

    @Test
    void requiresOptInAndValidLimits(@TempDir Path folder) throws Exception {
        Path path = folder.resolve("ysm_towers.json");
        assertEquals(YsmSettings.OFF, YsmSettings.load(path));
        Files.writeString(path, """
                {"enabled":true,"towers":{"t1_pet_bird":"dafeiyu"}}
                """);
        YsmSettings settings = YsmSettings.load(path);
        assertEquals(8, settings.highLimit());
        assertEquals(16, settings.mediumLimit());
        assertEquals(0, settings.hideBeyondBlocks());
        Files.writeString(path, """
                {"enabled":true,"hideBeyondBlocks":10}
                """);
        assertThrows(IllegalArgumentException.class, () -> YsmSettings.load(path));
    }
}
