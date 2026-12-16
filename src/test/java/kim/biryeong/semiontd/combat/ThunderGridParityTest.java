package kim.biryeong.semiontd.combat;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.thunder.ThunderPower;
import kim.biryeong.semiontd.tower.thunder.ThunderStates;
import kim.biryeong.semiontd.tower.thunder.ThunderTower;
import kim.biryeong.semiontd.tower.thunder.ThunderTowers;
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
final class ThunderGridParityTest {
    private static final UUID A = new UUID(263, 1);
    private static final UUID B = new UUID(263, 2);

    @BeforeAll
    static void initialize() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
    }

    private static PlayerLane lane() {
        var layout = new LaneRegionLayout(1, Vec3.ZERO, List.of(new Vec3(3, 0, 0)), new Vec3(3, 0, 5),
                BlockBounds.of(new BlockPos(-4, -2, -4), new BlockPos(72, 6, 8)), List.of(new GridPosition(0, 0, 0)));
        return new PlayerLane(TeamId.RED, 1, A, null, layout);
    }

    @Test
    void randomGridsIncludeSharedStormRollDestroyedRodsAndInsulationPerOwner() {
        var random = new Random(263);
        var roles = ThunderTowers.all();
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (int n = 1; n <= 200; n++) {
                ThunderStates.rollStorm(A, n, random.nextDouble());
                ThunderStates.rollStorm(B, n + 1, random.nextDouble());
                var lane = lane();
                if (n % 2 == 0) lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                        new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "job_thunder_g1",
                                PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
                for (int i = 0; i < 24; i++) {
                    var type = roles.get(random.nextInt(roles.size()));
                    var tower = new ThunderTower(type, random.nextBoolean() ? A : B, TeamId.RED, 1, new GridPosition(i, 0, 0));
                    lane.addTower(tower);
                    tower.syncHealth(random.nextInt(4) == 0 ? 0 : tower.maxHealth() * random.nextDouble());
                }
                for (UUID owner : List.of(A, B)) {
                    var expected = CombatRuntime.javaReference(() -> ThunderPower.snapshot(owner, lane));
                    var nativeGrid = ThunderPower.snapshot(owner, lane);
                    assertEquals(expected, nativeGrid, "grid " + n);
                }
                lane.clearTowers();
                CombatRuntime.finishTick();
            }
        } finally {
            ThunderStates.clear(A);
            ThunderStates.clear(B);
            CombatRuntime.stop();
        }
    }

    @Test
    void sixSurgeTowersDrawPowerFromTheirOwnGridAndMatchJavaUnderShortage() {
        CombatRuntime.start();
        try (var match = CombatRuntime.match(7)) {
            var lane = lane();
            var type = ThunderTowers.SURGE_T3;
            for (int i = 0; i < 6; i++) {
                var tower = new ThunderTower(type, A, TeamId.RED, 1, new GridPosition(i, 0, 0));
                lane.addTower(tower);
                int slot = match.spawn(new CombatMatch.Unit(new UUID(91, i), false, 1, 0,
                        type.attackIntervalTicks(), 0, 0, 0, 0, type.maxHealth(), type.damage(), type.range(),
                        0, 0, 0, 1), CombatMatch.Skills.NONE);
                ThunderCombat.configure(match, slot, tower);
            }
            match.spawn(new CombatMatch.Unit(B, true, 1, 0, 20, 0, 1, 0, 0, 5000, 0, 0, 0, 0, 0, 0),
                    CombatMatch.Skills.NONE);
            var grid = CombatRuntime.javaReference(() -> ThunderPower.snapshot(A, lane));
            assertTrue(grid.shortage());
            match.step();
            for (int i = 0; i < 6; i++) {
                var state = match.state(i);
                assertEquals(grid.generation(), state.generation());
                assertEquals(grid.consumption(), state.consumption());
                assertEquals(Math.round(type.attackIntervalTicks() / grid.attackSpeedMultiplier()), state.cooldownTicks());
                double expected = type.damage() * grid.damageMultiplier();
                assertEquals(expected * 100 / 100, state.damage());
            }
        } finally {
            CombatRuntime.stop();
        }
    }
}
