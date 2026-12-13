package kim.biryeong.semiontd.entity.ysm;

import io.github.toxicity188.entityvisibility.api.EntityVisibility;
import io.netty.channel.Channel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
import kim.biryeong.semiontd.entity.ysm.YsmPolicy.Tier;
import kim.biryeong.semiontd.mixin.accessor.ConnectionChannelAccessor;
import kim.biryeong.semiontd.mixin.accessor.ServerConnectionAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** All mutations happen on the server thread. The model thread only reads paused UUIDs. */
public final class YsmTowers {
    private static final EntityVisibility VISIBILITY = EntityVisibility.of(SemionTd.MOD_ID);
    private static final Map<SemionTowerEntity, YsmModel> models = new HashMap<>();
    private static final Map<ServerPlayer, Viewer> viewers = new LinkedHashMap<>();
    private static final Set<UUID> paused = ConcurrentHashMap.newKeySet();
    private static final Set<String> missing = new HashSet<>();
    private static YsmSettings settings = YsmSettings.OFF;
    private static int rotation;

    private YsmTowers() {
    }

    public static void register(Path config) {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            try {
                settings = YsmSettings.load(config.resolve("ysm_towers.json"));
            } catch (IOException | RuntimeException error) {
                settings = YsmSettings.OFF;
                SemionTd.LOGGER.error("Invalid ysm_towers.json, using original tower visuals", error);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(YsmTowers::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> leave(listener.player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, current, alive) -> leave(previous));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> reset());
    }

    private static boolean eligible(SemionTowerEntity tower) {
        return !settings.towers().isEmpty() && tower.acceptsYsmModel()
                && settings.towers().containsKey(tower.runtimeTower().type().id());
    }

    private static YsmModel bind(SemionTowerEntity tower) {
        if (!eligible(tower)) {
            return null;
        }
        YsmModel current = models.get(tower);
        if (current != null) {
            return current;
        }
        String id = settings.towers().get(tower.runtimeTower().type().id());
        if (!YsmModel.available(id)) {
            if (missing.add(id)) {
                SemionTd.LOGGER.warn("Missing BetterModel tiers for {}, keeping the base tower", id);
            }
            return null;
        }
        var model = new YsmModel(tower, id, paused);
        models.put(tower, model);
        return model;
    }

    /** Called after the final position is set, but before the world first pairs the entity. */
    public static void beforeSpawn(SemionTowerEntity tower) {
        if (settings.hideBeyondBlocks() == 0 || !eligible(tower)) {
            return;
        }
        var model = bind(tower);
        if (model == null) {
            return;
        }
        for (ServerPlayer player : ((ServerLevel) tower.level()).players()) {
            int range = YsmPolicy.reentryRange(settings.hideBeyondBlocks(), player.distanceToSqr(tower),
                    chunkReady(player, tower));
            if (range > 0) {
                var viewer = viewers.computeIfAbsent(player, Viewer::new);
                viewer.watch(tower, model).hide(player, range);
            }
        }
    }

    private static boolean chunkReady(ServerPlayer player, SemionTowerEntity tower) {
        var chunk = tower.chunkPosition();
        return player.level().getChunkSource().chunkMap.isChunkTracked(player, chunk.x(), chunk.z());
    }

    public static void track(SemionTowerEntity tower, ServerPlayer player) {
        var model = bind(tower);
        if (model != null) {
            var viewer = viewers.computeIfAbsent(player, Viewer::new);
            Slot slot = viewer.watch(tower, model);
            slot.reentryRange = 0;
            slot.paired = true;
            slot.retries = 0;
            viewer.dirty = true;
        }
    }

    public static void untrack(SemionTowerEntity tower, ServerPlayer player) {
        var viewer = viewers.get(player);
        if (viewer != null) {
            var slot = viewer.slots.get(tower);
            if (slot != null && slot.reentryRange == 0) {
                // Vanilla may drop the chunk during a teleport before our distance check.
                // Keep the pair until the end of this tick so we can own the far hide and
                // restore tracking after the chunk arrives, even for a stationary viewer.
                slot.paired = false;
                slot.detach(player, false);
                if (settings.hideBeyondBlocks() == 0) {
                    viewer.slots.remove(tower);
                }
                viewer.dirty = true;
            }
        }
    }

    public static void focus(ServerPlayer player, SemionTowerEntity tower) {
        var viewer = viewers.get(player);
        if (viewer != null && viewer.slots.containsKey(tower)) {
            viewer.focus = tower;
            viewer.focusUntil = player.level().getServer().getTickCount() + 100;
            viewer.dirty = true;
        }
    }

    public static int[] highlight(ServerPlayer player, SemionTowerEntity tower, boolean value) {
        var viewer = viewers.get(player);
        var slot = viewer == null ? null : viewer.slots.get(tower);
        if (slot == null) {
            return new int[0];
        }
        slot.highlight = value;
        viewer.dirty = true;
        return slot.model.displayIds(slot.current);
    }

    public static void animate(SemionTowerEntity tower, SemionAnimationState state) {
        var model = models.get(tower);
        if (model != null) {
            model.animate(state, ((ServerLevel) tower.level()).getServer().getTickCount());
        }
    }

    public static void remove(SemionTowerEntity tower, boolean destroyed) {
        var model = models.remove(tower);
        if (model != null) {
            for (var viewer : viewers.values()) {
                var slot = viewer.slots.remove(tower);
                if (slot != null) {
                    slot.detach(viewer.player, false);
                    // Vistack forgets destroyed entities. A show here would re-pair a dying tower.
                    if (!destroyed) {
                        slot.release(viewer.player);
                    }
                    viewer.dirty = true;
                }
            }
            model.close();
        }
    }

    private static void leave(ServerPlayer player) {
        Viewer viewer = viewers.remove(player);
        if (viewer != null) {
            paused.remove(player.getUUID());
            viewer.close();
        }
    }

    private static void reset() {
        settings = YsmSettings.OFF;
        List.copyOf(viewers.keySet()).forEach(YsmTowers::leave);
        models.values().forEach(YsmModel::close);
        models.clear();
        paused.clear();
        missing.clear();
    }

    private static void tick(MinecraftServer server) {
        if (viewers.isEmpty()) {
            return;
        }
        int tick = server.getTickCount();
        int remaining = 128 * 1024;
        var active = List.copyOf(viewers.values());
        try {
            for (int i = 0; i < active.size(); i++) {
                var viewer = active.get((rotation + i) % active.size());
                var player = viewer.player;
                if (player.isRemoved() || !player.connection.isAcceptingMessages() || viewer.slots.isEmpty()) {
                    leave(player);
                    continue;
                }
                boolean writable = viewer.channel == null || viewer.channel.isWritable();
                if (!writable) {
                    paused.add(player.getUUID());
                } else if (paused.remove(player.getUUID())) {
                    viewer.dirty = true;
                }
                if (viewer.dirty || (tick + player.getId()) % 5 == 0) {
                    viewer.evaluate(tick);
                }
                if (writable && remaining > 0) {
                    remaining -= viewer.flush(remaining);
                }
            }
            rotation = (rotation + 1) % active.size();
            for (var model : models.values()) {
                model.tick(tick);
            }
        } catch (RuntimeException | LinkageError error) {
            SemionTd.LOGGER.error("YSM renderer failed, restoring base tower visuals", error);
            reset();
        }
    }

    private static final class Viewer {
        final ServerPlayer player;
        final Channel channel;
        // Entity and player object identity separate upgrades and reconnects, even with reused IDs.
        final Map<SemionTowerEntity, Slot> slots = new LinkedHashMap<>();
        final List<Slot> pending = new ArrayList<>();
        final List<Slot> returning = new ArrayList<>();
        boolean dirty = true;
        SemionTowerEntity focus;
        int focusUntil;

        Viewer(ServerPlayer player) {
            this.player = player;
            var connection = ((ServerConnectionAccessor) player.connection).semiontd$connection();
            channel = ((ConnectionChannelAccessor) connection).semiontd$channel();
        }

        Slot watch(SemionTowerEntity tower, YsmModel model) {
            return slots.computeIfAbsent(tower, key -> new Slot(tower, model));
        }

        void evaluate(int tick) {
            dirty = false;
            if (tick >= focusUntil) {
                focus = null;
            }
            var candidates = new ArrayList<YsmPolicy.Candidate<Slot>>();
            returning.clear();
            for (Slot slot : List.copyOf(slots.values())) {
                var tower = slot.tower;
                if (tower.level() != player.level() || tower.isRemoved()) {
                    slots.remove(tower);
                    slot.detach(player, false);
                    slot.release(player);
                    continue;
                }
                double distance = player.distanceToSqr(tower);
                if (slot.reentryRange > 0) {
                    if (slot.canReturn(player)) {
                        returning.add(slot);
                    }
                    continue;
                }
                int range = YsmPolicy.reentryRange(settings.hideBeyondBlocks(), distance,
                        slot.paired || chunkReady(player, tower));
                if (range > 0) {
                    slot.hide(player, range);
                    continue;
                }
                if (!slot.paired) {
                    slots.remove(tower);
                    continue;
                }
                candidates.add(new YsmPolicy.Candidate<>(slot, tower.getId(), distance,
                        slot.goal, slot.highlight || tower == focus, tick < slot.holdUntil));
            }
            pending.clear();
            for (var assignment : YsmPolicy.rank(candidates, settings.highLimit(), settings.mediumLimit())) {
                var slot = assignment.key();
                if (slot.goal != assignment.tier()) {
                    slot.goal = assignment.tier();
                    slot.holdUntil = tick + 10;
                }
                if (slot.goal == Tier.BASE) {
                    slot.detach(player, true);
                } else if (slot.current != slot.goal) {
                    pending.add(slot);
                }
            }
        }

        int flush(int remaining) {
            if (pending.isEmpty() && returning.isEmpty()) {
                return 0;
            }
            var budget = new YsmPolicy.Budget(remaining);
            int cost = 0;
            for (var it = returning.iterator(); it.hasNext();) {
                Slot slot = it.next();
                if (slots.get(slot.tower) != slot || slot.reentryRange == 0 || slot.tower.isRemoved()) {
                    it.remove();
                } else if (slot.tower.level() == player.level() && slot.canReturn(player) && budget.reserve(Tier.LOW)) {
                    cost += Tier.LOW.estimatedBytes;
                    it.remove();
                    // Vistack can only restore a vanilla pairing after chunk delivery.
                    // A synchronous startSeenByPlayer confirms that it actually happened.
                    int range = slot.reentryRange;
                    slot.release(player);
                    if (!slot.paired) {
                        if (EntityVisibility.canSee(player, slot.tower) && slot.retries++ < 3) {
                            slot.hide(player, range);
                        } else {
                            // Out of vanilla range or held by another owner. The next vanilla
                            // tracking event will create a fresh slot when that condition clears.
                            slots.remove(slot.tower);
                        }
                    }
                }
            }
            if (pending.isEmpty()) {
                return cost;
            }
            var capacity = new YsmPolicy.Capacity(settings.highLimit(), settings.mediumLimit());
            for (Slot slot : slots.values()) {
                capacity.occupy(slot.current);
            }
            // Release scarce tiers before first appearances and promotions.
            for (int pass = 0; pass < 3; pass++) {
                for (var it = pending.iterator(); it.hasNext();) {
                    Slot slot = it.next();
                    if (slots.get(slot.tower) != slot || !slot.paired || slot.tower.isRemoved()
                            || slot.tower.level() != player.level()) {
                        it.remove();
                        continue;
                    }
                    boolean demotion = slot.current.ordinal() < slot.goal.ordinal();
                    if (pass != (demotion ? 0 : slot.current == Tier.BASE ? 1 : 2)) {
                        continue;
                    }
                    Tier next = pass == 1 && pending.size() > 8 ? Tier.LOW : capacity.admit(slot.current, slot.goal);
                    if (next != slot.current && budget.reserve(next)) {
                        capacity.replace(slot.current, next);
                        cost += next.estimatedBytes;
                        slot.replace(player, next);
                        if (next == slot.goal) {
                            it.remove();
                        }
                    }
                }
            }
            return cost;
        }

        void close() {
            var previous = List.copyOf(slots.values());
            slots.clear();
            pending.clear();
            for (Slot slot : previous) {
                slot.detach(player, true);
                slot.release(player);
            }
        }
    }

    private static final class Slot {
        final SemionTowerEntity tower;
        final YsmModel model;
        Tier current = Tier.BASE;
        Tier goal = Tier.BASE;
        int reentryRange;
        boolean paired;
        int retries;
        boolean highlight;
        int holdUntil;

        Slot(SemionTowerEntity tower, YsmModel model) {
            this.tower = tower;
            this.model = model;
        }

        boolean canReturn(ServerPlayer player) {
            return player.distanceToSqr(tower) <= reentryRange * reentryRange && chunkReady(player, tower);
        }

        void hide(ServerPlayer player, int range) {
            detach(player, false);
            paired = false;
            reentryRange = range; // stopSeenByPlayer is reentrant here.
            VISIBILITY.hide(player, tower);
        }

        void release(ServerPlayer player) {
            if (reentryRange == 0 || tower.isRemoved()) {
                return;
            }
            reentryRange = 0;
            var live = ((ServerLevel) tower.level()).getServer().getPlayerList().getPlayer(player.getUUID());
            if (live != null && !live.isRemoved() && live.connection.isAcceptingMessages()) {
                VISIBILITY.show(live, tower);
            }
        }

        void replace(ServerPlayer player, Tier tier) {
            if (current != Tier.BASE) {
                model.detach(player, current);
            }
            model.attach(player, tier);
            current = tier;
            tower.ysmVisible(player, true, true);
            if (highlight) {
                tower.selectionGlowPackets(player, true).forEach(player.connection::send);
            }
        }

        void detach(ServerPlayer player, boolean restore) {
            if (current != Tier.BASE) {
                model.detach(player, current);
                current = Tier.BASE;
                tower.ysmVisible(player, false, restore);
            }
        }
    }
}
