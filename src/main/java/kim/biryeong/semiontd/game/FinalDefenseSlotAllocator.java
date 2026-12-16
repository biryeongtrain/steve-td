package kim.biryeong.semiontd.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.LaneBatch;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.Tower;
import net.minecraft.world.phys.Vec3;

final class FinalDefenseSlotAllocator {
    static final double RANGED_TOWER_RANGE_THRESHOLD = 3.0;

    private final List<GridPosition> slots;
    private final Vec3 bossPosition;
    private final Map<GridPosition, Integer> occupancy = new HashMap<>();
    private long generation;

    record Assignment(FinalDefenseSlotAllocator owner, long generation, Tower tower, boolean ranged, GridPosition slot) {}


    private FinalDefenseSlotAllocator(List<GridPosition> slots, Vec3 bossPosition) {
        this.slots = List.copyOf(slots);
        this.bossPosition = bossPosition;
    }

    static FinalDefenseSlotAllocator fromLanes(List<PlayerLane> lanes) {
        List<LaneRegionLayout> layouts = lanes == null
                ? List.of()
                : lanes.stream().map(PlayerLane::laneLayout).toList();
        return fromLayouts(layouts);
    }

    static FinalDefenseSlotAllocator fromLayouts(List<LaneRegionLayout> layouts) {
        if (layouts == null || layouts.isEmpty()) {
            return new FinalDefenseSlotAllocator(List.of(), Vec3.ZERO);
        }

        Set<GridPosition> uniqueSlots = new LinkedHashSet<>();
        for (LaneRegionLayout layout : layouts) {
            if (layout != null) {
                uniqueSlots.addAll(layout.finalDefenseTowerSlots());
            }
        }
        return new FinalDefenseSlotAllocator(new ArrayList<>(uniqueSlots), layouts.getFirst().bossPosition());
    }

    // Use the same occupancy pool across every lane. No reservations are committed here.
    Assignment[] plan(List<Tower> towers) {
        if (!CombatRuntime.enabled() || towers.isEmpty() || slots.isEmpty()) return null;
        int offset = slots.size() + 1;
        try (LaneBatch batch = CombatRuntime.lane(LaneBatch.Task.SLOTS, offset + towers.size())) {
            if (batch == null) return null;
            batch.add(slots.size(), bossPosition.x, bossPosition.y, bossPosition.z, RANGED_TOWER_RANGE_THRESHOLD);
            for (var slot : slots) batch.add(slot.x(), slot.y(), slot.z(), occupancy(slot));
            for (var tower : towers) batch.add(tower.type().range(), tower.participatesInFinalDefense() ? 1 : 0);
            if (!batch.resolve()) return null;
            var simulated = batch.compare() ? new HashMap<>(occupancy) : null;
            var result = new Assignment[towers.size()];
            long next = generation;
            int assigned = 0;
            for (int i = 0; i < towers.size(); i++) {
                var tower = towers.get(i);
                boolean ranged = tower.type().range() > RANGED_TOWER_RANGE_THRESHOLD;
                int row = i + offset;
                int index = (int) batch.value(row, 0);
                if (!tower.participatesInFinalDefense()) {
                    if (!batch.verify(row, -1) || index != -1) return null;
                    continue;
                }
                if (simulated != null) {
                    GridPosition expected = select(ranged, simulated);
                    int count = simulated.getOrDefault(expected, 0);
                    if (!batch.verify(row, slots.indexOf(expected), count)) return null;
                    simulated.put(expected, count + 1);
                }
                if (index < 0 || index >= slots.size()) return null;
                result[i] = new Assignment(this, next++, tower, ranged, slots.get(index));
                assigned++;
            }
            return batch.use(assigned) ? result : null;
        }
    }

    Optional<GridPosition> allocate(Tower tower) {
        return allocate(tower, null);
    }

    Optional<GridPosition> allocate(Tower tower, Assignment plan) {
        if (tower == null || slots.isEmpty()) {
            return Optional.empty();
        }

        boolean ranged = tower.type().range() > RANGED_TOWER_RANGE_THRESHOLD;
        // A move callback can allocate slots for clones before the next tower moves.
        GridPosition selected = plan != null && plan.owner == this && plan.generation == generation
                && plan.tower == tower && plan.ranged == ranged ? plan.slot : select(ranged, occupancy);
        occupancy.merge(selected, 1, Integer::sum);
        generation++;
        return Optional.of(selected);
    }

    private GridPosition select(boolean ranged, Map<GridPosition, Integer> used) {
        Comparator<GridPosition> preferredOrder = Comparator
                .comparingInt((GridPosition slot) -> used.getOrDefault(slot, 0))
                .thenComparing(ranged ? distanceToBoss() : distanceToBoss().reversed())
                .thenComparingInt(GridPosition::x)
                .thenComparingInt(GridPosition::z);
        return slots.stream().min(preferredOrder).orElseThrow();
    }

    void reset() {
        occupancy.clear();
        generation++;
    }

    int occupancy(GridPosition slot) {
        return occupancy.getOrDefault(slot, 0);
    }

    private Comparator<GridPosition> distanceToBoss() {
        return Comparator.comparingDouble(slot -> bossPosition.distanceTo(
                new Vec3(slot.x() + 0.5, slot.y(), slot.z() + 0.5)
        ));
    }
}
