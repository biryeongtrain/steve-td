package kim.biryeong.semiontd.augment;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable match configuration and committed selections; never a UI draft. */
public final class AugmentSnapshot {
    private static final String PREFIX = "semiontd:";
    private static final AugmentSnapshot NONE = new AugmentSnapshot(AugmentConfig.defaults(), List.of());
    private static final AugmentChoice NO_CHOICE = AugmentChoice.none();
    private final AugmentConfig config;
    private final List<PlayerAugmentState.Selection> selections;
    private final Map<String, AugmentChoice> choices;

    public AugmentSnapshot(AugmentConfig config, List<PlayerAugmentState.Selection> selections) {
        this.config = config == null ? AugmentConfig.defaults() : config;
        this.selections = List.copyOf(selections);
        Map<String, AugmentChoice> index = new HashMap<>();
        for (var selection : this.selections) {
            if (selection.outcome() != PlayerAugmentState.Outcome.SELECTED) continue;
            String id = selection.augmentId();
            String fixed = AugmentCatalog.fixedMode(id);
            AugmentChoice choice = selection.choice();
            if (!fixed.isEmpty()) {
                choice = new AugmentChoice(choice.primaryTargetId(), choice.secondaryTargetId(), fixed);
            }
            put(index, id, choice);
            if (!fixed.isEmpty()) put(index, AugmentCatalog.effectId(id), choice);
        }
        choices = Map.copyOf(index);
    }

    // Stance variants share an effect. Preserve the first match, including for old saves.
    private static void put(Map<String, AugmentChoice> index, String id, AugmentChoice choice) {
        index.putIfAbsent(id, choice);
        if (id.startsWith(PREFIX) && id.indexOf(':', PREFIX.length()) < 0) {
            index.putIfAbsent(id.substring(PREFIX.length()), choice);
        }
    }

    public static AugmentSnapshot none() {
        return NONE;
    }

    public List<PlayerAugmentState.Selection> selections() {
        return selections;
    }

    public AugmentConfig config() {
        return config;
    }

    public boolean has(String cardId) {
        if (cardId == null || cardId.isBlank()) throw new IllegalArgumentException("Augment ID is required.");
        return choices.containsKey(cardId);
    }

    public AugmentChoice choice(String cardId) {
        if (cardId == null || cardId.isBlank()) throw new IllegalArgumentException("Augment ID is required.");
        return choices.getOrDefault(cardId, NO_CHOICE);
    }

    public double parameter(String cardId, String key, double fallback) {
        return config.parameter(cardId, key, fallback);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof AugmentSnapshot that
                && config.equals(that.config) && selections.equals(that.selections);
    }

    @Override
    public int hashCode() {
        return 31 * config.hashCode() + selections.hashCode();
    }
}
