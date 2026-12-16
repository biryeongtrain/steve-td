package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.Tower;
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
final class AnimalPackParityTest {
    private static final UUID OWNER = new UUID(263, 8);
    private static final List<String> IDS = List.of(
            "t4_fox_leader_tower", "t1_fox_tower", "t2_fox_tower", "t3_fox_tower", "t1_fox_tower",
            "t4_pig_leader_tower", "t1_pig_tower", "t2_pig_tower", "t3_pig_tower",
            "t4_wolf_leader_tower", "t1_wolf_tower", "t2_wolf_dps_tower", "t3_wolf_dps_tower", "t1_wolf_tower",
            "t4_rabbit_leader_tower", "t1_rabbit_tower", "t2_rabbit_tower", "t3_rabbit_tower", "t1_rabbit_tower");

    @BeforeAll
    static void init() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
    }

    private record Stats(String id, double health, double max, double attack, double incoming,
                         double range, int interval, List<String> details) {}

    private static void record(PlayerLane lane, List<Stats> trace) {
        for (Tower tower : lane.towers()) {
            var type = tower.type();
            trace.add(new Stats(type.id(), tower.health(), tower.currentMaxHealth(),
                    tower.modifyAttackDamage(null, null, type.damage()), tower.modifyIncomingDamage(null, null, 100),
                    tower.adjustAttackRange(type.range()), tower.adjustAttackInterval(type.attackIntervalTicks()),
                    tower.runtimeDetailLines()));
        }
    }

    private static List<Stats> scenario(String card) {
        var layout = new LaneRegionLayout(1, Vec3.ZERO, List.of(new Vec3(20, 0, 0)), new Vec3(20, 0, 20),
                BlockBounds.of(new BlockPos(-10, -2, -10), new BlockPos(400, 5, 40)),
                List.of(new GridPosition(30, 0, 30)));
        var lane = new PlayerLane(TeamId.RED, 1, OWNER, null, layout);
        if (!card.isEmpty()) {
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, card,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
        }
        var trace = new ArrayList<Stats>();
        var towers = new ArrayList<Tower>();
        for (int i = 0; i < IDS.size(); i++) {
            int x = i == 18 ? 56 : i;
            var animal = ProductionTowerCatalog.find(IDS.get(i)).orElseThrow()
                    .create(OWNER, TeamId.RED, 1, new GridPosition(x, 0, 0));
            lane.addTower(animal);
            towers.add(animal);
            record(lane, trace);
        }
        lane.addTower(ProductionTowerCatalog.find("t4_pig_leader_tower").orElseThrow()
                .create(new UUID(263, 9), TeamId.RED, 1, new GridPosition(5, 0, 1)));
        record(lane, trace);
        for (int idx : new int[]{0, 5, 9, 14}) {
            var leader = towers.get(idx);
            leader.syncHealth(0);
            towers.get(1).tick(lane);
            record(lane, trace);
            lane.removeTower(leader);
            record(lane, trace);
        }
        return trace;
    }

    @Test
    void allTiersAndFamiliesKeepOwnerAuraDeathAndRemovalState() {
        CombatRuntime.start();
        try {
            assertTrue(CombatRuntime.enabled());
            for (String card : List.of("", "job_animal_towers_s", "job_animal_towers_g1", "job_animal_towers_p")) {
                var expected = CombatRuntime.javaReference(() -> scenario(card));
                long before = CombatRuntime.metrics().calls();
                var actual = scenario(card);
                assertTrue(CombatRuntime.metrics().calls() > before + 20);
                assertEquals(expected.size(), actual.size());
                for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), actual.get(i), card + " row " + i);
                CombatRuntime.finishTick();
            }
        } finally {
            CombatRuntime.stop();
        }
    }
}
