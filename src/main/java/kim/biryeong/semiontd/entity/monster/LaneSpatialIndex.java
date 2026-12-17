package kim.biryeong.semiontd.entity.monster;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/** Server-thread broad phase. Only candidates enter the existing lane, distance and aggro checks. */
public final class LaneSpatialIndex {
    private static final Map<ServerLevel, LaneSpatialIndex> WORLDS = new IdentityHashMap<>();
    private static final int SHARED = Integer.MIN_VALUE;
    private final Map<SemionTowerEntity, Cell> towers = new IdentityHashMap<>();
    private final Map<Integer, Long2ObjectOpenHashMap<List<SemionTowerEntity>>> grids = new java.util.HashMap<>();
    private final Set<SemionMonsterEntity> monsters = new LinkedHashSet<>();
    private final Set<SemionMonsterEntity> dominated = new LinkedHashSet<>();
    private final Set<SemionBossEntity> bosses = new LinkedHashSet<>();
    private final Set<Entity> other = Collections.newSetFromMap(new IdentityHashMap<>());

    private record Cell(int lane, long key) {}

    public static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) ->
                WORLDS.computeIfAbsent(level, ignored -> new LaneSpatialIndex()).load(entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            var index = WORLDS.get(level);
            if (index != null) index.unload(entity);
        });
        ServerLevelEvents.UNLOAD.register((server, level) -> WORLDS.remove(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WORLDS.clear());
    }

    public static LaneSpatialIndex forMonster(SemionMonsterEntity monster) {
        var index = WORLDS.get(monster.level());
        return index != null && index.monsters.contains(monster) ? index : null;
    }

    public Iterable<SemionMonsterEntity> monsters() {
        return monsters;
    }

    public Iterable<SemionBossEntity> bosses() {
        return bosses;
    }

    private void load(Entity entity) {
        if (entity instanceof SemionMonsterEntity monster) {
            monsters.add(monster);
            if (monster.isDominated()) dominated.add(monster);
        } else if (entity instanceof SemionTowerEntity tower) {
            index(tower);
        } else if (entity instanceof SemionBossEntity boss) {
            bosses.add(boss);
        } else {
            other.add(entity);
        }
    }

    private void unload(Entity entity) {
        if (entity instanceof SemionMonsterEntity monster) {
            monsters.remove(monster);
            dominated.remove(monster);
        } else if (entity instanceof SemionTowerEntity tower) {
            remove(tower);
        } else if (entity instanceof SemionBossEntity boss) {
            bosses.remove(boss);
        } else {
            other.remove(entity);
        }
    }

    static void dominationChanged(SemionMonsterEntity monster) {
        var index = forMonster(monster);
        if (index == null) return;
        if (monster.isDominated()) index.dominated.add(monster);
        else index.dominated.remove(monster);
    }

    public static void towerChanged(SemionTowerEntity tower) {
        var index = WORLDS.get(tower.level());
        if (index != null && index.towers.containsKey(tower)) index.index(tower);
    }

    private static int cell(double position) {
        return (int) Math.floor(position / 8.0);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private void index(SemionTowerEntity tower) {
        int lane = tower.deployedAtFinalDefense() ? SHARED : tower.laneId();
        long key = key(cell(tower.getX()), cell(tower.getZ()));
        Cell previous = towers.get(tower);
        if (previous != null && previous.lane == lane && previous.key == key) return;
        if (previous != null) remove(tower);
        towers.put(tower, new Cell(lane, key));
        var grid = grids.computeIfAbsent(lane, ignored -> new Long2ObjectOpenHashMap<>());
        grid.computeIfAbsent(key, ignored -> new ArrayList<>()).add(tower);
    }

    private void remove(SemionTowerEntity tower) {
        Cell previous = towers.remove(tower);
        if (previous == null) return;
        var grid = grids.get(previous.lane);
        var bucket = grid.get(previous.key);
        bucket.remove(tower);
        if (bucket.isEmpty()) grid.remove(previous.key);
        if (grid.isEmpty()) grids.remove(previous.lane);
    }

    /** Reuse caller-owned storage. Returning false requests a normal world query. */
    public boolean collect(SemionMonsterEntity mob, double range, List<LivingEntity> out) {
        if (!(range >= 0 && range <= 64)) return false;
        int lane = mob.runtimeMonster().targetLaneId();
        collect(mob, lane, range, out);
        if (lane != SHARED) collect(mob, SHARED, range, out);
        for (var defender : dominated) {
            if (mob != defender && mob.distanceToSqr(defender) <= range * range) out.add(defender);
        }
        return true;
    }

    private void collect(SemionMonsterEntity mob, int lane, double range, List<LivingEntity> out) {
        var grid = grids.get(lane);
        if (grid == null) return;
        int hiX = cell(mob.getX() + range);
        int hiZ = cell(mob.getZ() + range);
        for (int x = cell(mob.getX() - range); x <= hiX; x++) {
            for (int z = cell(mob.getZ() - range); z <= hiZ; z++) {
                var bucket = grid.get(key(x, z));
                if (bucket == null) continue;
                for (int i = 0; i < bucket.size(); i++) {
                    var tower = bucket.get(i);
                    if (mob.distanceToSqr(tower) <= range * range) out.add(tower);
                }
            }
        }
    }

    // Other entity types may be collidable (boats, shulkers, modded entities).
    public boolean mayCollide(SemionMonsterEntity mob, AABB swept) {
        if (other.size() > 32) return true;
        for (var entity : other) {
            if (entity.getBoundingBox().intersects(swept) && mob.canCollideWith(entity)) return true;
        }
        return false;
    }
}
