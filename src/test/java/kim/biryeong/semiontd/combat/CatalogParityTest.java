package kim.biryeong.semiontd.combat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentDefinition;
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
import kim.biryeong.semiontd.trait.BuiltInTraits;
import kim.biryeong.semiontd.trait.TraitEffects;
import kim.biryeong.semiontd.trait.TraitLoadout;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import xyz.nucleoid.map_templates.BlockBounds;

import static org.junit.jupiter.api.Assertions.*;

/** Compare factory combat stats before placement, and cards on a placed reference board.
 * This deliberately does not claim to exercise a card's UI, purchase or special event triggers.
 */
@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class CatalogParityTest {
    private static final TraitLoadout TRAITS = new TraitLoadout(
            BuiltInTraits.STRENGTH_IN_NUMBERS_ID, BuiltInTraits.DIVERSITY_ID);
    private static final LaneRegionLayout LAYOUT = new LaneRegionLayout(1, Vec3.ZERO,
            List.of(new Vec3(2, 1, 12)), new Vec3(12, 0, 12),
            BlockBounds.of(new BlockPos(-5, -2, -5), new BlockPos(40, 5, 40)), List.of(new GridPosition(35, 0, 35)));

    @BeforeAll
    static void initialize() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInTraits.register();
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
    }

    private record Stats(String id, double health, double maximum, double bonus, double damage, double speed,
                         double same, double diversity, int interval, double range, boolean basic, int aggro) {
        static Stats measure(Tower tower, PlayerLane lane) {
            var type = tower.type();
            return new Stats(type.id(), tower.health(), tower.currentMaxHealth(), AugmentCombat.maxHealthBonus(tower),
                    AugmentCombat.damageBonus(tower, null), AugmentCombat.beneficialBonus(tower, "attackSpeedBonus"),
                    TraitEffects.sameTypeDamageBonus(TRAITS, lane, tower), TraitEffects.diversityDamageBonus(TRAITS, lane, tower),
                    tower.adjustAttackInterval(type.attackIntervalTicks()), tower.adjustAttackRange(type.range()),
                    tower.canUseBasicAttacks(), AugmentCombat.aggroPriority(tower, type.aggroPriority()));
        }
    }

    private static PlayerAugmentState.Selection pick(AugmentDefinition definition, AugmentChoice choice) {
        return new PlayerAugmentState.Selection(definition.milestoneRounds().stream().min(Integer::compareTo).orElse(5),
                definition.rarity(), definition.id(), PlayerAugmentState.Outcome.SELECTED, null, choice);
    }

    private static List<Stats> run(ProductionTowerCatalog.CatalogEntry entry, AugmentDefinition card) {
        String name = entry.type().id() + "/" + (card == null ? "base" : card.id());
        UUID owner = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        PlayerLane lane = new PlayerLane(TeamId.RED, 1, owner, null, LAYOUT);
        List<Stats> results = new ArrayList<>();
        try {
            Tower tower = entry.create(owner, TeamId.RED, 1, new GridPosition(0, 0, 0));
            if (card != null) {
                lane.addTower(tower);
                lane.addTower(entry.create(owner, TeamId.RED, 1, new GridPosition(4, 0, 0)));
                lane.addTower(ProductionTowerCatalog.find("t1_skeleton_tower").orElseThrow()
                        .create(owner, TeamId.RED, 1, new GridPosition(2, 0, 0)));
            }
            results.add(Stats.measure(tower, lane));
            List<PlayerAugmentState.Selection> selections = card == null
                    ? List.of(pick(AugmentCatalog.find("beneficial_effect_2").orElseThrow(), AugmentChoice.none()),
                            pick(AugmentCatalog.find("wartime_economy").orElseThrow(), AugmentChoice.none()))
                    : List.of(pick(card, new AugmentChoice(tower.logicalId(), lane.towers().get(1).logicalId(), "ASSAULT")));
            var snapshot = new AugmentSnapshot(AugmentConfig.defaults(), selections);
            if (card == null) {
                // World-affecting placement (for example water) belongs in a Fabric GameTest.
                tower.syncAugments(snapshot, null);
                results.add(Stats.measure(tower, lane));
                tower.syncAugments(AugmentSnapshot.none(), null);
                results.add(Stats.measure(tower, lane));
                return results;
            }
            lane.assignAugmentSnapshot(snapshot);
            AugmentCombat.startWave(lane, 25);
            for (Tower member : lane.towers()) results.add(Stats.measure(member, lane));
            AugmentCombat.settleWave(lane, 25);
            results.add(Stats.measure(tower, lane));
            return results;
        } catch (RuntimeException failure) {
            throw new AssertionError("Fixture " + name, failure);
        } finally {
            lane.clearTowers();
        }
    }

    @Test
    void comparesFactoryPreviewsAndOpeningAndSettledStatsForEveryCard() {
        var factories = List.copyOf(ProductionTowerCatalog.all());
        var cards = AugmentCatalog.definitions();
        var reference = ProductionTowerCatalog.find("t1_fox_tower").orElseThrow();
        assertTrue(factories.size() >= 600);
        assertTrue(cards.size() >= 182);
        assertFalse(CombatRuntime.enabled());
        var baseline = factories.stream().map(entry -> run(entry, null)).toList();
        var cardStats = cards.stream().map(card -> run(reference, card)).toList();
        try {
            CombatRuntime.start();
            assertTrue(CombatRuntime.enabled());
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < factories.size(); i++) {
                    var entry = factories.get(i);
                    assertEquals(baseline.get(i), run(entry, null), entry.type().id());
                    CombatRuntime.finishTick();
                }
                for (int i = 0; i < cards.size(); i++) {
                    var card = cards.get(i);
                    assertEquals(cardStats.get(i), run(reference, card), card.id());
                    CombatRuntime.finishTick();
                }
            }
            System.out.printf("Combat catalog parity factories=%d cards=%d passes=2%n", factories.size(), cards.size());
        } finally {
            CombatRuntime.stop();
        }
    }
}
