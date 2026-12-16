package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerCategory;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import xyz.nucleoid.map_templates.BlockBounds;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class TowerActionsTest {
    private static final UUID OWNER = new UUID(0, 263);

    @BeforeAll
    static void init() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final class Action extends Tower {
        int calls;
        Runnable before;
        boolean succeeds = true;

        Action(int position) {
            super(new TowerType("act_" + position, "Act", TowerCategory.DIRECT, 1, 100, 1, 1, 3, 0),
                    OWNER, TeamId.RED, 1, new GridPosition(position, 0, 0));
        }

        @Override
        public void tick(PlayerLane lane) {
            if (before != null) before.run();
            super.tick(lane);
        }

        void ready() {
            reduceCooldownTicks(3);
        }

        @Override
        protected boolean execute(PlayerLane lane) {
            calls++;
            return succeeds;
        }
    }

    private static List<Integer> play() {
        var layout = new LaneRegionLayout(1, Vec3.ZERO, List.of(new Vec3(3, 0, 0)), new Vec3(3, 0, 5),
                BlockBounds.of(new BlockPos(-4, -2, -4), new BlockPos(8, 6, 8)), List.of(new GridPosition(0, 0, 0)));
        var lane = new PlayerLane(TeamId.RED, 1, OWNER, null, layout);
        var first = new Action(0);
        var second = new Action(1);
        var third = new Action(2);
        var late = new Action(3);
        lane.addTower(first);
        lane.addTower(second);
        lane.addTower(third);
        var trace = new ArrayList<Integer>();
        for (int tick = 0; tick < 14; tick++) {
            first.before = switch (tick) {
                case 1 -> () -> {
                    second.ready();
                    lane.removeTower(third);
                    lane.addTower(late);
                };
                case 2 -> () -> second.syncHealth(0);
                case 4 -> () -> second.syncHealth(100);
                case 6 -> () -> first.ready();
                case 10 -> () -> late.succeeds = false;
                case 12 -> () -> late.succeeds = true;
                default -> null;
            };
            TowerActions.tick(lane, List.copyOf(lane.towers()));
            if (tick == 1) {
                assertEquals(2, second.calls);
                assertEquals(1, third.calls);
                assertEquals(0, late.calls);
            }
            if (tick == 3) assertEquals(3, second.cooldownTicksRemaining());
            for (Action action : List.of(first, second, third, late)) {
                trace.add(action.calls);
                trace.add(action.cooldownTicksRemaining());
            }
        }
        first.before = () -> { throw new IllegalStateException("test callback"); };
        assertThrows(IllegalStateException.class, () -> TowerActions.tick(lane, List.copyOf(lane.towers())));
        first.before = null;
        long before = CombatRuntime.metrics().calls();
        TowerActions.tick(lane, List.copyOf(lane.towers()));
        if (CombatRuntime.enabled()) assertTrue(CombatRuntime.metrics().calls() > before);
        return trace;
    }

    @Test
    void staleRowsCannotOverrideRemovalRevivalOrReadinessChanges() {
        var reference = play();
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            assertEquals(reference, play());
            CombatRuntime.finishTick();
        } finally {
            CombatRuntime.stop();
        }
    }
}
