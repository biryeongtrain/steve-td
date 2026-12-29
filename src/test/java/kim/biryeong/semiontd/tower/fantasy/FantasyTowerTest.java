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
import java.util.stream.Collectors;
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
    void extraProductionDecidesThePeriodButNotTheDarkness() {
        FantasyStates.State before = new FantasyStates.State(FantasyPeriod.GOLDEN, 100);
        assertEquals(new FantasyStates.State(FantasyPeriod.GOLDEN, 600),
                FantasyStates.settle(before, 625, 625, 250, 250, 3000));
        assertEquals(new FantasyStates.State(FantasyPeriod.DAWN, 90),
                FantasyStates.settle(before, 625, 250, 60, 50, 3000));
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
    void startersBranchIntoTheirRoutes() {
        SemionJob job = JobRegistry.find(FantasyTowerJob.ID).orElseThrow();
        List<TowerType> starters = ProductionTowerCatalog.all().stream()
                .filter(entry -> FantasyTowers.isFantasyTower(entry.type()) && entry.starter())
                .map(ProductionTowerCatalog.CatalogEntry::type).toList();
        assertEquals(Set.of(FantasyTowers.COLORLESS_FAIRY.id(), FantasyTowers.LIFE_SPRING.id(),
                        FantasyTowers.SCALE_GUARDIAN.id(), FantasyTowers.DIMENSION_WING.id(),
                        FantasyTowers.WAXSCALE.id(), FantasyTowers.OWL.id(), FantasyTowers.NATURE_DEER.id()),
                starters.stream().map(TowerType::id).collect(Collectors.toSet()));
        assertEquals(7, starters.size());
        for (TowerType type : FantasyTowers.all()) {
            assertEquals(List.of(job), JobRegistry.all().stream()
                    .filter(candidate -> candidate.includesTowerInCatalog(type)).toList(), type.id());
            var created = ProductionTowerCatalog.find(type.id()).orElseThrow()
                    .create(UUID.randomUUID(), TeamId.RED, 1, new GridPosition(0, 80, 0));
            assertInstanceOf(FantasyTower.class, created);
            assertEquals(FantasyTowers.isSpring(type), created instanceof FantasySpringTower, type.id());
            assertEquals(FantasyTowers.isGuardian(type), created instanceof FantasyGuardianTower, type.id());
            assertEquals(FantasyTowers.isDimensionWing(type), created instanceof FantasyDimensionWingTower, type.id());
            assertEquals(FantasyTowers.isWaxscale(type), created instanceof FantasyWaxscaleTower, type.id());
            assertEquals(FantasyTowers.isOwl(type), created instanceof FantasyOwlTower, type.id());
            assertEquals(FantasyTowers.isDeer(type), created instanceof FantasyDeerTower, type.id());
            assertEquals(!FantasyTowers.isSpring(type), created.canChaseTargets(), type.id());
        }
        assertUpgrade(FantasyTowers.OWL, FantasyTowers.HOURGLASS_OWL, 260);
        assertUpgrade(FantasyTowers.HOURGLASS_OWL, FantasyTowers.ARCHITECT, 330);
        assertUpgrade(FantasyTowers.NATURE_DEER, FantasyTowers.LAKE_DEER, 260);
        assertUpgrade(FantasyTowers.LAKE_DEER, FantasyTowers.ARGOS, 330);
        assertUpgrade(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.SPRING_FAIRY, 60);
        assertUpgrade(FantasyTowers.SPRING_FAIRY, FantasyTowers.RADIANT_SPRING_FAIRY, 110);
        assertUpgrade(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.STAR_FAIRY, 60);
        assertUpgrade(FantasyTowers.STAR_FAIRY, FantasyTowers.DUSK_STAR_FAIRY, 110);
        assertUpgrade(FantasyTowers.LIFE_SPRING, FantasyTowers.GUARDIAN_SPRING, 220);
        assertUpgrade(FantasyTowers.GUARDIAN_SPRING, FantasyTowers.SUN_SPRING, 360);
        assertUpgrade(FantasyTowers.LIFE_SPRING, FantasyTowers.STORM_SPRING, 250);
        assertUpgrade(FantasyTowers.STORM_SPRING, FantasyTowers.RAGNAROK_SPRING, 400);
        assertUpgrade(FantasyTowers.LIFE_SPRING, FantasyTowers.PITCH_BLACK_SPRING, 300);
        assertUpgrade(FantasyTowers.PITCH_BLACK_SPRING, FantasyTowers.CHAOS_SPRING, 400);
        assertUpgrade(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.BLUE_SCALE_GUARDIAN, 230);
        assertUpgrade(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.SUN_GATEKEEPER, 200);
        assertUpgrade(FantasyTowers.SUN_GATEKEEPER, FantasyTowers.RADIANT_GATEKEEPER, 300);
        assertUpgrade(FantasyTowers.RADIANT_GATEKEEPER, FantasyTowers.JUDGE, 450);
        assertUpgrade(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.MOONLIGHT_GATEKEEPER, 200);
        assertUpgrade(FantasyTowers.MOONLIGHT_GATEKEEPER, FantasyTowers.FULL_MOON_GATEKEEPER, 300);
        assertUpgrade(FantasyTowers.FULL_MOON_GATEKEEPER, FantasyTowers.ENFORCER, 450);
    }

    private static void assertUpgrade(TowerType from, TowerType to, long cost) {
        var option = ProductionTowerCatalog.upgrade(from, to.id()).orElseThrow();
        assertEquals(to.id(), option.targetType().id());
        assertEquals(cost, option.mineralCost());
    }

    @Test
    void everyStageLoadsItsOwnModelWithAnimations() {
        List<TowerType> modeled = FantasyTowers.all();
        assertEquals(modeled.size(), modeled.stream()
                .map(type -> type.visual().blockbenchModel().orElseThrow()).distinct().count());
        for (TowerType type : modeled) {
            var model = SemionBilModelCache.load(type.visual().blockbenchModel().orElseThrow()).orElseThrow();
            assertTrue(model.animations().keySet().containsAll(Set.of("idle", "walk", "attack")),
                    type.id() + " " + model.animations().keySet());
            // 여러 축으로 기울인 큐브가 모델 없는 빈 뼈로 빠지면 게임에서 보이지 않습니다.
            assertTrue(model.nodeMap().values().stream().allMatch(node -> node.modelData() != null || "root".equals(node.name())),
                    type.id() + " has a bone without cubes");
        }
    }

    @Test
    void descriptionsResolveEveryPlaceholder() {
        for (TowerType type : FantasyTowers.all()) {
            String text = String.join("\n", TowerDescriptionRegistry.describe(type).orElseThrow());
            assertFalse(text.contains("{"), type.id() + ": " + text);
            String unpainted = text.replaceAll("<yellow>\\[?여명[^<]*</yellow>|<light_purple>\\[?황혼[^<]*</light_purple>"
                    + "|<gold>\\[?황금기[^<]*</gold>|<red>\\[?암흑기[^<]*</red>", "");
            assertFalse(unpainted.matches("(?s).*(여명|황혼|황금기|암흑기|중첩 가능|블록).*"), type.id() + ": " + unpainted);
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
                var bundled = abilities.getAsJsonObject(type.id());
                assertEquals(defaults.abilities().get(type.id()).keySet(), bundled.keySet());
                defaults.abilities().get(type.id()).forEach((key, value) ->
                        assertEquals(value, bundled.get(key).getAsDouble(), type.id() + "." + key));
            }
        }
    }

    @Test
    void invalidThresholdAndProductionAreRejected() {
        assertInvalid(FantasyBalance.CONFIG_ID, "darkThreshold", 0.0);
        assertInvalid(FantasyBalance.CONFIG_ID, "darkMaxHealthPenalty", 1.0);
        assertInvalid(FantasyTowers.SPRING_FAIRY.id(), "dawnProduction", 2.5);
        assertInvalid(FantasyTowers.CHAOS_SPRING.id(), "darkBoltCooldownTicks", 0.0);
        assertInvalid(FantasyTowers.STORM_SPRING.id(), "dawnRetaliationChance", 1.5);
        assertInvalid(FantasyTowers.JUDGE.id(), "burnTicks", 0.0);
        assertInvalid(FantasyTowers.JUDGE.id(), "finalDodge", 1.5);
        assertInvalid(FantasyTowers.ENFORCER.id(), "duskAllyProduction", 2.5);
        assertInvalid(FantasyTowers.DIMENSION_WING.id(), "attackHits", 0.0);
        assertInvalid(FantasyTowers.DIMENSION_WING.id(), "attackDamageRatio", 0.0);
        assertInvalid(FantasyTowers.DIMENSION_WING.id(), "duskBlinkHealthRatio", 1.5);
        assertInvalid(FantasyTowers.WAXSCALE.id(), "duskSlow", 1.5);
        assertInvalid(FantasyTowers.WAXSCALE.id(), "duskSlowTicks", 0.0);
        assertInvalid(FantasyTowers.ARCHITECT.id(), "duskSwitchAttackSpeed", 1.5);
        assertInvalid(FantasyTowers.ARCHITECT.id(), "settleDarknessDrain", 0.5);
        assertInvalid(FantasyTowers.ARGOS.id(), "hornMaxStacks", 0.0);
        assertInvalid(FantasyTowers.ARGOS.id(), "hornSplash", 1.5);
    }

    private static void assertInvalid(String id, String key, double value) {
        TowerBalanceConfig config = new TowerBalanceConfig(Map.of(), Map.of(), Map.of(id, Map.of(key, value)))
                .withMissingDefaults(TowerBalanceConfig.defaultConfig());
        assertThrows(IllegalArgumentException.class, config::validateForRuntime, id + "." + key);
    }
}
