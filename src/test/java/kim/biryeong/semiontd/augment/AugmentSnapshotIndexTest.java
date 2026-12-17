package kim.biryeong.semiontd.augment;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AugmentSnapshotIndexTest {
    @Test
    void cachesCommittedAliasesWithoutMergingChoicesOrDrafts() {
        var target = UUID.randomUUID();
        var entries = new ArrayList<>(List.of(
                new PlayerAugmentState.Selection(5, AugmentRarity.SILVER, null, PlayerAugmentState.Outcome.SKIPPED,
                        PlayerAugmentState.SkipReason.TIMEOUT, null),
                selected("engagement_plan_long", new AugmentChoice(target, null, "")),
                selected("engagement_plan_quick", null),
                selected("triangle_formation", null)));
        var snapshot = new AugmentSnapshot(null, entries);
        entries.clear();
        assertTrue(snapshot.has("semiontd:engagement_plan"));
        assertTrue(snapshot.has("triangle_formation"));
        assertFalse(snapshot.has("other:triangle_formation"));
        assertEquals(new AugmentChoice(target, null, "LONG"), snapshot.choice("engagement_plan"));
        assertSame(snapshot.choice("engagement_plan_long"), snapshot.choice("semiontd:engagement_plan"));
        assertEquals("QUICK", snapshot.choice("engagement_plan_quick").mode());
        assertFalse(new AugmentSnapshot(null, entries).has("engagement_plan"));
        assertThrows(IllegalArgumentException.class, () -> snapshot.has(""));
        assertThrows(IllegalArgumentException.class, () -> snapshot.choice(null));
    }

    @Test
    void compiledKeysMatchEveryCardAndStance() {
        for (var card : AugmentCatalog.definitions()) {
            var snapshot = new AugmentSnapshot(null, List.of(selected(card.id(), null)));
            assertTrue(snapshot.has(card.id()));
            assertTrue(snapshot.has(AugmentCatalog.effectId(card.id())));
            assertEquals(AugmentCatalog.fixedMode(card.id()), snapshot.choice(card.id()).mode());
        }
    }

    private static PlayerAugmentState.Selection selected(String id, AugmentChoice choice) {
        return new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, id,
                PlayerAugmentState.Outcome.SELECTED, null, choice);
    }
}
