package kim.biryeong.semiontd.tower.legion;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Queue;
import java.util.TreeMap;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;
import net.minecraft.world.phys.Vec3;

public final class IllusionCloneSpawnQueue {
    private static final NavigableMap<Integer, Queue<PendingCloneSpawn>> PENDING_CLONE_SPAWNS = new TreeMap<>();
    private static int currentTick;

    public static void enqueue(
            IllusionSummonerTower owner,
            PlayerLane lane,
            Tower sourceTower,
            IllusionProfile profile,
            List<Vec3> offsets
    ) {
        if (owner == null || lane == null || sourceTower == null || profile.cloneCount() <= 0
                || sourceTower.health() <= 0.0 || offsets == null || offsets.isEmpty()) {
            return;
        }
        int spreadTicks = TowerBalanceRuntime.illusionCloneSpawnSpreadTicks();
        for (int index = 0; index < profile.cloneCount(); index++) {
            Vec3 offset = offsets.get(index % offsets.size());
            int slot = index;
            int delay = CombatRuntime.enabled() ? (int) CombatRuntime.decide(CombatRule.LEGION_DUE,
                    () -> spawnDelay(slot, spreadTicks, profile.cloneCount()), slot, spreadTicks, profile.cloneCount())
                    : spawnDelay(slot, spreadTicks, profile.cloneCount());
            int dueTick = currentTick + delay;
            PENDING_CLONE_SPAWNS
                    .computeIfAbsent(dueTick, ignored -> new ArrayDeque<>())
                    .add(new PendingCloneSpawn(owner, lane, sourceTower, profile, offset));
        }
    }

    private static int spawnDelay(int slot, int spreadTicks, int count) {
        int delay = (int) Math.floor(slot * (double) spreadTicks / count);
        return delay + (delay > 0 ? 1 : 0);
    }

    public static void tick() {
        if (PENDING_CLONE_SPAWNS.isEmpty()) {
            return;
        }

        int maxSpawnsPerTick = TowerBalanceRuntime.illusionCloneMaxSpawnsPerTick();
        int spawnedThisTick = 0;
        while (spawnedThisTick < maxSpawnsPerTick && !PENDING_CLONE_SPAWNS.isEmpty()) {
            Map.Entry<Integer, Queue<PendingCloneSpawn>> entry = PENDING_CLONE_SPAWNS.firstEntry();
            if (entry.getKey() > currentTick) {
                break;
            }

            Queue<PendingCloneSpawn> readySpawns = entry.getValue();
            PendingCloneSpawn pending = readySpawns.poll();
            if (readySpawns.isEmpty()) {
                PENDING_CLONE_SPAWNS.pollFirstEntry();
            }
            if (!pending.isValid()) {
                continue;
            }
            if (pending.child != null) {
                pending.owner().spawnQueuedChild(pending.lane(), pending.sourceTower(), pending.child, pending.offset());
            } else {
                pending.owner().spawnQueuedClone(pending.lane(), pending.sourceTower(), pending.profile(), pending.offset());
            }
            spawnedThisTick++;
        }
        currentTick++;
    }

    public static void cancel(IllusionSummonerTower owner) {
        if (owner == null || PENDING_CLONE_SPAWNS.isEmpty()) {
            return;
        }
        Iterator<Queue<PendingCloneSpawn>> iterator = PENDING_CLONE_SPAWNS.values().iterator();
        while (iterator.hasNext()) {
            Queue<PendingCloneSpawn> pendingSpawns = iterator.next();
            pendingSpawns.removeIf(pending -> pending.owner() == owner && pending.child == null);
            if (pendingSpawns.isEmpty()) {
                iterator.remove();
            }
        }
    }

    static void enqueueChild(IllusionSummonerTower owner, PlayerLane lane, Tower parent,
                             LegionAugments.Material material, Vec3 position, LegionAugments.Wave wave) {
        PendingCloneSpawn spawn = new PendingCloneSpawn(owner, lane, parent, null, position);
        spawn.child = material;
        spawn.wave = wave;
        PENDING_CLONE_SPAWNS.computeIfAbsent(currentTick + 1, ignored -> new ArrayDeque<>()).add(spawn);
    }

    static void cancelAugmentChildren(PlayerLane lane, java.util.UUID original) {
        Iterator<Queue<PendingCloneSpawn>> iterator = PENDING_CLONE_SPAWNS.values().iterator();
        while (iterator.hasNext()) {
            Queue<PendingCloneSpawn> pending = iterator.next();
            pending.removeIf(spawn -> spawn.child != null && spawn.lane == lane
                    && (original == null || original.equals(spawn.child.original)));
            if (pending.isEmpty()) iterator.remove();
        }
    }

    public static void clear() {
        PENDING_CLONE_SPAWNS.clear();
        currentTick = 0;
    }

    private IllusionCloneSpawnQueue() throws IllegalAccessException {
        throw new IllegalAccessException("Utility Class");
    }

    private static final class PendingCloneSpawn {
        private final IllusionSummonerTower owner;
        private final PlayerLane lane;
        private final Tower sourceTower;
        private final IllusionProfile profile;
        private final Vec3 offset;
        private LegionAugments.Material child;
        private LegionAugments.Wave wave;

        private PendingCloneSpawn(
                IllusionSummonerTower owner,
                PlayerLane lane,
                Tower sourceTower,
                IllusionProfile profile,
                Vec3 offset
        ) {
            this.owner = owner;
            this.lane = lane;
            this.sourceTower = sourceTower;
            this.profile = profile;
            this.offset = offset;
        }

        private IllusionSummonerTower owner() {
            return owner;
        }

        private PlayerLane lane() {
            return lane;
        }

        private Tower sourceTower() {
            return sourceTower;
        }

        private IllusionProfile profile() {
            return profile;
        }

        private Vec3 offset() {
            return offset;
        }

        private boolean isValid() {
            if (child != null) return LegionAugments.validChild(lane, wave, child);
            return lane.towers().contains(owner)
                    && sourceTower.health() > 0.0
                    && (sourceTower == owner || lane.towers().contains(sourceTower));
        }
    }
}
