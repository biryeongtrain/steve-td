package kim.biryeong.semiontd.tower.fantasy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.model.SemionBilModelCache;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.job.FantasyTowerJob;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.SemionJob;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.description.TowerDescriptionRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FantasyTowerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void reload() {
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
    }

    private static void assertSettled(FantasyPeriod period, long darkness,
            FantasyPeriod before, long beforeDarkness, long dawn, long dusk) {
        assertEquals(new FantasyStates.State(period, darkness),
                FantasyStates.settle(new FantasyStates.State(before, beforeDarkness), dawn, dusk, 3000));
    }

    @Test
    void largerProductionDecidesThePeriodAndAlwaysDrainsDarkness() {
        assertSettled(FantasyPeriod.DAWN, 0, FantasyPeriod.NONE, 0, 10, 5);
        assertSettled(FantasyPeriod.DUSK, 75, FantasyPeriod.GOLDEN, 100, 5, 30);
        assertSettled(FantasyPeriod.DAWN, 99, FantasyPeriod.DUSK, 100, 6, 5);
    }

    @Test
    void balanceBringsGoldenUntilDarknessReachesTheThreshold() {
        assertSettled(FantasyPeriod.GOLDEN, 20, FantasyPeriod.NONE, 0, 10, 10);
        assertSettled(FantasyPeriod.GOLDEN, 2999, FantasyPeriod.GOLDEN, 2979, 10, 10);
        assertSettled(FantasyPeriod.DARK, 3000, FantasyPeriod.GOLDEN, 2980, 10, 10);
        assertSettled(FantasyPeriod.DARK, 3120, FantasyPeriod.DARK, 3100, 10, 10);
    }

    @Test
    void darkEndsOnlyBelowTheThreshold() {
        assertSettled(FantasyPeriod.DARK, 3000, FantasyPeriod.DARK, 3010, 10, 0);
        assertSettled(FantasyPeriod.DUSK, 2999, FantasyPeriod.DARK, 3009, 0, 10);
    }

    @Test
    void noProductionIsNotBalance() {
        assertSettled(FantasyPeriod.NONE, 0, FantasyPeriod.NONE, 0, 0, 0);
        assertSettled(FantasyPeriod.DARK, 3000, FantasyPeriod.DARK, 3000, 0, 0);
    }

    @Test
    void scalingEffectsStopAtTheirCaps() {
        String spring = FantasyTowers.RADIANT_SPRING_FAIRY.id();
        assertEquals(0.11, FantasyBalance.damageReduction(spring, 1), 1.0E-9);
        assertEquals(0.20, FantasyBalance.damageReduction(spring, 10), 1.0E-9);
        assertEquals(0.20, FantasyBalance.damageReduction(spring, 25), 1.0E-9);
        String star = FantasyTowers.DUSK_STAR_FAIRY.id();
        assertEquals(0.52, FantasyBalance.splashRatio(star, 1), 1.0E-9);
        assertEquals(0.70, FantasyBalance.splashRatio(star, 25), 1.0E-9);
    }

    @Test
    void oneStarterBranchesIntoDawnAndDuskRoutes() {
        SemionJob job = JobRegistry.find(FantasyTowerJob.ID).orElseThrow();
        List<TowerType> starters = ProductionTowerCatalog.all().stream()
                .filter(entry -> FantasyTowers.isFantasyTower(entry.type()) && entry.starter())
                .map(ProductionTowerCatalog.CatalogEntry::type).toList();
        assertEquals(List.of(FantasyTowers.COLORLESS_FAIRY.id()), starters.stream().map(TowerType::id).toList());
        for (TowerType type : FantasyTowers.all()) {
            assertEquals(List.of(job), JobRegistry.all().stream()
                    .filter(candidate -> candidate.includesTowerInCatalog(type)).toList(), type.id());
            assertInstanceOf(FantasyTower.class, ProductionTowerCatalog.find(type.id()).orElseThrow()
                    .create(UUID.randomUUID(), TeamId.RED, 1, new GridPosition(0, 80, 0)));
        }
        assertUpgrade(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.SPRING_FAIRY, 60);
        assertUpgrade(FantasyTowers.SPRING_FAIRY, FantasyTowers.RADIANT_SPRING_FAIRY, 110);
        assertUpgrade(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.STAR_FAIRY, 60);
        assertUpgrade(FantasyTowers.STAR_FAIRY, FantasyTowers.DUSK_STAR_FAIRY, 110);
    }

    private static void assertUpgrade(TowerType from, TowerType to, long cost) {
        var option = ProductionTowerCatalog.upgrade(from, to.id()).orElseThrow();
        assertEquals(to.id(), option.targetType().id());
        assertEquals(cost, option.mineralCost());
    }

    @Test
    void everyStageLoadsItsOwnCrystalModelWithAnimations() {
        assertEquals(FantasyTowers.all().size(), FantasyTowers.all().stream()
                .map(type -> type.visual().blockbenchModel().orElseThrow()).distinct().count());
        for (TowerType type : FantasyTowers.all()) {
            var model = SemionBilModelCache.load(type.visual().blockbenchModel().orElseThrow()).orElseThrow();
            assertTrue(model.animations().keySet().containsAll(Set.of("idle", "walk", "attack")),
                    type.id() + " " + model.animations().keySet());
        }
    }

    @Test
    void descriptionsResolveEveryPlaceholder() {
        for (TowerType type : FantasyTowers.all()) {
            String text = String.join("\n", TowerDescriptionRegistry.describe(type).orElseThrow());
            assertFalse(text.contains("{"), type.id() + ": " + text);
        }
    }

    @Test
    void bundledDefaultsMatchTheSourceDefinitions() throws Exception {
        TowerBalanceConfig defaults = TowerBalanceConfig.defaultConfig();
        TowerBalanceConfig source = new TowerBalanceConfig(Map.of(), Map.of(), Map.of()).withMissingDefaults(defaults);
        for (TowerType type : FantasyTowers.all()) {
            TowerType resolved = TowerBalanceRuntime.resolve(type);
            assertEquals(type.mineralCost(), resolved.mineralCost(), type.id());
            assertEquals(type.maxHealth(), resolved.maxHealth(), type.id());
            assertEquals(type.range(), resolved.range(), type.id());
            assertEquals(type.damage(), resolved.damage(), type.id());
            assertEquals(type.attackIntervalTicks(), resolved.attackIntervalTicks(), type.id());
            assertEquals(type.aggroPriority(), resolved.aggroPriority(), type.id());
        }
        assertEquals(100.0, defaults.towers().get(FantasyTowers.SPRING_FAIRY.id()).maxHealth());
        assertEquals(3000, source.abilityInt(FantasyBalance.CONFIG_ID, "darkThreshold", -1));
        try (var input = getClass().getResourceAsStream("/semiontd/balance-defaults/tower_balance.json")) {
            var abilities = JsonParser.parseReader(new InputStreamReader(
                    Objects.requireNonNull(input), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("abilities");
            for (TowerType type : FantasyTowers.all()) {
                assertEquals(defaults.abilities().get(type.id()).keySet(), abilities.getAsJsonObject(type.id()).keySet());
            }
        }
    }

    @Test
    void invalidThresholdAndProductionAreRejected() {
        assertInvalid(FantasyBalance.CONFIG_ID, "darkThreshold", 0.0);
        assertInvalid(FantasyBalance.CONFIG_ID, "darkMaxHealthPenalty", 1.0);
        assertInvalid(FantasyTowers.SPRING_FAIRY.id(), "dawnProduction", 2.5);
    }

    private static void assertInvalid(String id, String key, double value) {
        TowerBalanceConfig config = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(id, Map.of(key, value)))
                .withMissingDefaults(TowerBalanceConfig.defaultConfig());
        assertThrows(IllegalArgumentException.class, config::validateForRuntime, id + "." + key);
    }
}
