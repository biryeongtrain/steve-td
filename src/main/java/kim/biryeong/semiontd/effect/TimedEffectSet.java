package kim.biryeong.semiontd.effect;

import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.resources.Identifier;

public final class TimedEffectSet {
    private final EnumMap<TimedEffectType, ActiveTimedEffect> effects = new EnumMap<>(TimedEffectType.class);
    private final EnumMap<TimedEffectType, Map<Identifier, ActiveTimedEffect>> sourcedEffects = new EnumMap<>(TimedEffectType.class);
    private final EnumMap<TimedEffectType, Map<Identifier, Double>> persistentEffects = new EnumMap<>(TimedEffectType.class);

    public record Snapshot(TimedEffectType type, String sourceId, double magnitude,
                           Integer remainingTicks, boolean persistent) {}

    /** Detached diagnostic values; reading must not refresh or consume effects. */
    public java.util.List<Snapshot> snapshot() {
        var result = new java.util.ArrayList<Snapshot>();
        effects.forEach((type, effect) -> result.add(new Snapshot(type, null, effect.magnitude, effect.remainingTicks, false)));
        sourcedEffects.forEach((type, sources) -> sources.forEach((source, effect) ->
                result.add(new Snapshot(type, source.toString(), effect.magnitude, effect.remainingTicks, false))));
        persistentEffects.forEach((type, sources) -> sources.forEach((source, magnitude) ->
                result.add(new Snapshot(type, source.toString(), magnitude, null, true))));
        result.sort(java.util.Comparator.comparing((Snapshot value) -> value.type().name())
                .thenComparing(value -> value.sourceId() == null ? "" : value.sourceId())
                .thenComparing(Snapshot::persistent));
        return java.util.List.copyOf(result);
    }

    public void apply(TimedEffectType type, double magnitude, int durationTicks) {
        if (type == null || durationTicks <= 0) {
            return;
        }

        double sanitizedMagnitude = Math.max(0.0, magnitude);
        if (sanitizedMagnitude <= 0.0) {
            return;
        }

        ActiveTimedEffect active = effects.get(type);
        if (CombatRuntime.enabled() && Double.isFinite(sanitizedMagnitude)) {
            var effect = CombatRuntime.effect(active == null ? 0 : active.magnitude,
                    active == null ? 0 : active.remainingTicks, sanitizedMagnitude, durationTicks);
            effects.put(type, new ActiveTimedEffect(effect.magnitude(), effect.remaining()));
            return;
        }
        if (active == null || sanitizedMagnitude > active.magnitude) {
            effects.put(type, new ActiveTimedEffect(sanitizedMagnitude, durationTicks));
            return;
        }
        if (Double.compare(sanitizedMagnitude, active.magnitude) == 0) {
            active.remainingTicks = Math.max(active.remainingTicks, durationTicks);
        }
    }

    public boolean apply(TimedEffectType type, Identifier sourceId, double magnitude, int durationTicks) {
        if (type == null || sourceId == null || durationTicks <= 0) {
            return false;
        }

        double sanitizedMagnitude = Math.max(0.0, magnitude);
        if (sanitizedMagnitude <= 0.0) {
            Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
            if (effectsBySource == null) {
                return false;
            }
            boolean removed = effectsBySource.remove(sourceId) != null;
            if (effectsBySource.isEmpty()) {
                sourcedEffects.remove(type);
            }
            return removed;
        }

        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.computeIfAbsent(type, ignored -> new HashMap<>());
        if (effectsBySource.containsKey(sourceId)) {
            return false;
        }

        effectsBySource.put(sourceId, new ActiveTimedEffect(sanitizedMagnitude, durationTicks));
        return true;
    }

    public boolean refresh(TimedEffectType type, Identifier sourceId, double magnitude, int durationTicks) {
        if (type == null || sourceId == null || durationTicks <= 0) {
            return false;
        }

        double sanitizedMagnitude = Math.max(0.0, magnitude);
        if (sanitizedMagnitude <= 0.0) {
            Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
            if (effectsBySource == null) {
                return false;
            }
            boolean removed = effectsBySource.remove(sourceId) != null;
            if (effectsBySource.isEmpty()) {
                sourcedEffects.remove(type);
            }
            return removed;
        }

        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.computeIfAbsent(type, ignored -> new HashMap<>());
        ActiveTimedEffect active = effectsBySource.get(sourceId);
        if (active == null || Double.compare(sanitizedMagnitude, active.magnitude) != 0) {
            effectsBySource.put(sourceId, new ActiveTimedEffect(sanitizedMagnitude, durationTicks));
            return true;
        }

        int previousTicks = active.remainingTicks;
        active.remainingTicks = Math.max(active.remainingTicks, durationTicks);
        return active.remainingTicks != previousTicks;
    }

    public boolean setPersistent(TimedEffectType type, Identifier sourceId, double magnitude) {
        if (type == null || sourceId == null) {
            return false;
        }

        double sanitizedMagnitude = Math.max(0.0, magnitude);
        Map<Identifier, Double> effectsBySource = persistentEffects.get(type);
        if (sanitizedMagnitude <= 0.0) {
            if (effectsBySource == null) {
                return false;
            }
            boolean removed = effectsBySource.remove(sourceId) != null;
            if (effectsBySource.isEmpty()) {
                persistentEffects.remove(type);
            }
            return removed;
        }

        effectsBySource = persistentEffects.computeIfAbsent(type, ignored -> new HashMap<>());
        Double previous = effectsBySource.put(sourceId, sanitizedMagnitude);
        return previous == null || Double.compare(previous, sanitizedMagnitude) != 0;
    }

    public double magnitude(TimedEffectType type) {
        if (type == null) {
            return 0.0;
        }
        ActiveTimedEffect active = effects.get(type);
        double totalMagnitude = active == null ? 0.0 : active.magnitude;
        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
        if (effectsBySource != null) {
            for (ActiveTimedEffect sourcedEffect : effectsBySource.values()) {
                totalMagnitude += sourcedEffect.magnitude;
            }
        }
        Map<Identifier, Double> persistentBySource = persistentEffects.get(type);
        if (persistentBySource != null) {
            for (double persistentMagnitude : persistentBySource.values()) {
                totalMagnitude += persistentMagnitude;
            }
        }
        return totalMagnitude;
    }

    public int remainingTicks(TimedEffectType type) {
        ActiveTimedEffect active = effects.get(type);
        int remainingTicks = active == null ? 0 : active.remainingTicks;
        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
        if (effectsBySource != null) {
            for (ActiveTimedEffect sourcedEffect : effectsBySource.values()) {
                remainingTicks = Math.max(remainingTicks, sourcedEffect.remainingTicks);
            }
        }
        return remainingTicks;
    }

    public boolean hasSource(TimedEffectType type, Identifier sourceId) {
        if (type == null || sourceId == null) {
            return false;
        }
        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
        return effectsBySource != null && effectsBySource.containsKey(sourceId);
    }

    public boolean hasPersistent(TimedEffectType type) {
        Map<Identifier, Double> effectsBySource = persistentEffects.get(type);
        return effectsBySource != null && !effectsBySource.isEmpty();
    }

    public boolean hasPersistent(TimedEffectType type, Identifier sourceId) {
        if (type == null || sourceId == null) {
            return false;
        }
        Map<Identifier, Double> effectsBySource = persistentEffects.get(type);
        return effectsBySource != null && effectsBySource.containsKey(sourceId);
    }

    public double magnitude(TimedEffectType type, Identifier sourceId) {
        ActiveTimedEffect active = sourcedEffect(type, sourceId);
        return active == null ? 0.0 : active.magnitude;
    }

    public double persistentMagnitude(TimedEffectType type, Identifier sourceId) {
        Map<Identifier, Double> effectsBySource = persistentEffects.get(type);
        return effectsBySource == null ? 0.0 : effectsBySource.getOrDefault(sourceId, 0.0);
    }

    public int remainingTicks(TimedEffectType type, Identifier sourceId) {
        ActiveTimedEffect active = sourcedEffect(type, sourceId);
        return active == null ? 0 : active.remainingTicks;
    }

    public void tick() {
        Iterator<Map.Entry<TimedEffectType, ActiveTimedEffect>> iterator = effects.entrySet().iterator();
        while (iterator.hasNext()) {
            ActiveTimedEffect active = iterator.next().getValue();
            active.remainingTicks--;
            if (active.remainingTicks <= 0) {
                iterator.remove();
            }
        }

        Iterator<Map.Entry<TimedEffectType, Map<Identifier, ActiveTimedEffect>>> sourcedIterator = sourcedEffects.entrySet().iterator();
        while (sourcedIterator.hasNext()) {
            Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedIterator.next().getValue();
            Iterator<Map.Entry<Identifier, ActiveTimedEffect>> sourceIterator = effectsBySource.entrySet().iterator();
            while (sourceIterator.hasNext()) {
                ActiveTimedEffect active = sourceIterator.next().getValue();
                active.remainingTicks--;
                if (active.remainingTicks <= 0) {
                    sourceIterator.remove();
                }
            }
            if (effectsBySource.isEmpty()) {
                sourcedIterator.remove();
            }
        }
    }

    private ActiveTimedEffect sourcedEffect(TimedEffectType type, Identifier sourceId) {
        if (type == null || sourceId == null) {
            return null;
        }
        Map<Identifier, ActiveTimedEffect> effectsBySource = sourcedEffects.get(type);
        return effectsBySource == null ? null : effectsBySource.get(sourceId);
    }

    private static final class ActiveTimedEffect {
        private final double magnitude;
        private int remainingTicks;

        private ActiveTimedEffect(double magnitude, int remainingTicks) {
            this.magnitude = magnitude;
            this.remainingTicks = remainingTicks;
        }
    }
}
