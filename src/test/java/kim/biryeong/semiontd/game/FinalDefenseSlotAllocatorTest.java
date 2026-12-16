package kim.biryeong.semiontd.game;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import java.util.Random;
import java.util.ArrayList;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.tower.Tower;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.test.tower.TestTower;
import kim.biryeong.semiontd.tower.TowerCategory;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import xyz.nucleoid.map_templates.BlockBounds;

final class FinalDefenseSlotAllocatorTest {
    private static final GridPosition FRONT = new GridPosition(0, 64, 2);
    private static final GridPosition MIDDLE = new GridPosition(0, 64, 5);
    private static final GridPosition BACK = new GridPosition(0, 64, 8);
    private static final Vec3 BOSS = new Vec3(0.5, 65.0, 10.5);

    @Test
    void meleeUsesFrontAndRangedUsesBackWithoutDuplicates() {
        FinalDefenseSlotAllocator allocator = allocator();

        assertEquals(FRONT, allocator.allocate(tower("melee-1", 3.0)).orElseThrow());
        assertEquals(BACK, allocator.allocate(tower("ranged-1", 6.0)).orElseThrow());
        assertEquals(MIDDLE, allocator.allocate(tower("melee-2", 3.0)).orElseThrow());
    }

    @Test
    void allocationWrapsFromEachRoleDirectionAfterEverySlotIsUsed() {
        FinalDefenseSlotAllocator allocator = allocator();

        allocator.allocate(tower("melee-1", 3.0));
        allocator.allocate(tower("ranged-1", 6.0));
        allocator.allocate(tower("melee-2", 3.0));

        assertEquals(BACK, allocator.allocate(tower("ranged-2", 6.0)).orElseThrow());
        assertEquals(2, allocator.occupancy(BACK));
        assertEquals(1, allocator.occupancy(MIDDLE));
        assertEquals(1, allocator.occupancy(FRONT));
    }

    @Test
    void duplicateSlotsFromMultipleLanesShareOneOccupancyPool() {
        LaneRegionLayout lane = layout();
        FinalDefenseSlotAllocator allocator = FinalDefenseSlotAllocator.fromLayouts(List.of(lane, lane));

        allocator.allocate(tower("melee-1", 3.0));
        allocator.allocate(tower("ranged-1", 6.0));
        allocator.allocate(tower("melee-2", 3.0));

        assertEquals(1, allocator.occupancy(FRONT));
        assertEquals(1, allocator.occupancy(MIDDLE));
        assertEquals(1, allocator.occupancy(BACK));
    }

    @Test
    @EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
    void batchesRespectNestedAllocationsResetAndEveryStableTie() {
        CombatRuntime.start();
        try {
            var random = new Random(26304);
            for (int run = 0; run < 100; run++) {
                var slots = new ArrayList<GridPosition>();
                for (int i = 0; i < 1 + run % 22; i++) {
                    slots.add(new GridPosition(random.nextInt(7), random.nextInt(3), random.nextInt(7)));
                }
                var layout = new LaneRegionLayout(1, Vec3.ZERO, List.of(), new Vec3(3.5, 1, 3.5),
                        layout().laneArea(), slots);
                var actual = FinalDefenseSlotAllocator.fromLayouts(List.of(layout, layout));
                var expected = FinalDefenseSlotAllocator.fromLayouts(List.of(layout));
                List<Tower> board = new ArrayList<>();
                for (int i = 0; i < 50; i++) board.add(tower("slot-" + i, random.nextBoolean() ? 3 : Math.nextUp(3.0)));
                for (int wave = 0; wave < 3; wave++) {
                    var plan = actual.plan(board);
                    if (CombatRuntime.metrics().mode().equals("native")) org.junit.jupiter.api.Assertions.assertNotNull(plan);
                    for (int i = 0; i < board.size(); i++) {
                        Tower current = board.get(i);
                        if (wave == 1 && i == 5) assertEquals(expected.allocate(current), actual.allocate(current));
                        if (wave == 2 && i == 10) {
                            expected.reset();
                            actual.reset();
                        }
                        assertEquals(expected.allocate(current), actual.allocate(current, plan == null ? null : plan[i]));
                    }
                    for (var slot : slots) assertEquals(expected.occupancy(slot), actual.occupancy(slot));
                }
                CombatRuntime.finishTick();
            }
        } finally {
            CombatRuntime.stop();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
    void monsterPlacementMatchesTheExactPathAndWrapsAfterOneHundred() {
        CombatRuntime.start();
        try {
            var random = new Random(20261215);
            for (int i = 0; i < 80; i++) {
                Vec3 end = new Vec3(random.nextDouble(-5, 5), random.nextDouble(50, 70), random.nextDouble(-5, 5));
                Vec3 start = i % 4 == 0 ? end : new Vec3(-21, 65, 37);
                var layout = new LaneRegionLayout(1, start, List.of(start, end), end, layout().laneArea(), List.of());
                var lane = new PlayerLane(TeamId.RED, 1, UUID.randomUUID(), null, layout);
                var positions = lane.forcedPositions(203);
                CombatRuntime.finishTick();
                if (CombatRuntime.metrics().mode().equals("native")) {
                    for (int j = 0; j < 203; j++) assertEquals(lane.forcedFinalDefensePosition(j), positions[j]);
                }
            }
        } finally {
            CombatRuntime.stop();
        }
    }

    private static FinalDefenseSlotAllocator allocator() {
        return FinalDefenseSlotAllocator.fromLayouts(List.of(layout()));
    }

    private static LaneRegionLayout layout() {
        return new LaneRegionLayout(
                1,
                new Vec3(0.5, 65.0, 0.5),
                List.of(new Vec3(0.5, 65.0, 5.5)),
                BOSS,
                BlockBounds.of(new BlockPos(-4, 63, 0), new BlockPos(4, 70, 10)),
                List.of(BACK, FRONT, MIDDLE)
        );
    }

    private static TestTower tower(String id, double range) {
        TowerType type = new TowerType(id, id, TowerCategory.DIRECT, 0, 100.0, range, 1.0, 20, 0);
        return new TestTower(type, UUID.nameUUIDFromBytes(id.getBytes()), TeamId.RED, 1, FRONT);
    }
}
