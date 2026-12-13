package kim.biryeong.semiontd.entity.ysm;

import java.util.EnumMap;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
import kim.biryeong.semiontd.entity.ysm.YsmPolicy.Tier;
import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.mod.platform.ModLocation;
import kr.toxicity.model.api.mod.platform.ModPlayer;
import kr.toxicity.model.api.tracker.DummyTracker;
import net.minecraft.server.level.ServerPlayer;

/** A tracker is shared only by spectators of the same tier of the same tower. */
final class YsmModel implements AutoCloseable {
    private final SemionTowerEntity tower;
    private final String model;
    private final Set<UUID> paused;
    private final EnumMap<Tier, DummyTracker> trackers = new EnumMap<>(Tier.class);
    private boolean walking;
    private int busyUntil;

    YsmModel(SemionTowerEntity tower, String model, Set<UUID> paused) {
        this.tower = tower;
        this.model = model;
        this.paused = paused;
    }

    static boolean available(String model) {
        return BetterModel.model(model + "_h").isPresent()
                && BetterModel.model(model + "_m").isPresent()
                && BetterModel.model(model + "_l").isPresent();
    }

    private ModLocation position() {
        return ModLocation.of(tower.level(), tower.position(), 0, tower.getYRot());
    }

    private DummyTracker create(Tier tier) {
        String suffix = switch (tier) {
            case HIGH -> "_h";
            case MEDIUM -> "_m";
            case LOW -> "_l";
            case BASE -> throw new IllegalArgumentException("Base uses the original entity");
        };
        var tracker = BetterModel.model(model + suffix).orElseThrow().create(position());
        tracker.getPipeline().viewFilter(viewer -> !paused.contains(viewer.uuid()));
        if (walking && tier != Tier.LOW) {
            tracker.animate("walk");
        }
        return tracker;
    }

    void attach(ServerPlayer player, Tier tier) {
        var tracker = trackers.computeIfAbsent(tier, this::create);
        tracker.spawn(ModPlayer.of(player.connection));
        if (!tracker.isSpawned(player.getUUID())) {
            throw new IllegalStateException("BetterModel rejected spawn of " + model);
        }
    }

    void detach(ServerPlayer player, Tier tier) {
        var tracker = trackers.get(tier);
        if (tracker != null) {
            tracker.remove(ModPlayer.of(player.connection));
            if (tracker.playerCount() == 0) {
                trackers.remove(tier);
                tracker.close();
            }
        }
    }

    int[] displayIds(Tier tier) {
        var tracker = trackers.get(tier);
        return tracker == null ? new int[0] : tracker.displays().mapToInt(display -> display.id()).toArray();
    }

    void animate(SemionAnimationState state, int tick) {
        boolean walk = state == SemionAnimationState.WALK;
        if (walking != walk) {
            walking = walk;
            trackers.forEach((tier, tracker) -> {
                if (tier != Tier.LOW) {
                    if (walk) {
                        tracker.stopAnimation("idle");
                        tracker.animate("walk");
                    } else {
                        tracker.stopAnimation("walk");
                    }
                }
            });
        }
        if (state != SemionAnimationState.IDLE && !walk) {
            busyUntil = tick + 40;
            for (var tracker : trackers.values()) {
                tracker.stopAnimation("idle");
                tracker.animate(state.animationId());
            }
        }
    }

    void tick(int tick) {
        if (trackers.isEmpty()) {
            return;
        }
        var position = position();
        for (var tracker : trackers.values()) {
            if (tracker.isClosed()) {
                throw new IllegalStateException("Closed BetterModel tracker for " + model);
            }
            if (!position.equals(tracker.location())) {
                tracker.location(position);
            }
        }
        // H has a short, non-looping blink/ear clip. Offset the pulses across towers.
        var high = trackers.get(Tier.HIGH);
        if (high != null && !walking && tick >= busyUntil && (tick + tower.getId()) % 80 == 0) {
            high.animate("idle");
        }
    }

    @Override
    public void close() {
        trackers.values().forEach(DummyTracker::close);
        trackers.clear();
    }
}
