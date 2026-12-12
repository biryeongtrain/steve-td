package kim.biryeong.semiontd.gametest;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.job.BlueprintTowerJob;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.blueprint.Blueprint;
import kim.biryeong.semiontd.tower.blueprint.BlueprintDesign;
import kim.biryeong.semiontd.tower.blueprint.BlueprintLibrary;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStates;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStats;
import kim.biryeong.semiontd.tower.blueprint.BlueprintTower;
import kim.biryeong.semiontd.tower.blueprint.BlueprintVisuals;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class BlueprintBuilderGameTest {
    @GameTest
    public void blueprintDiscountAndCompressionSharePurchaseAndDisplayRules(GameTestHelper context) {
        UUID owner = UUID.randomUUID();
        SemionGame game = new SemionGame(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(),
                SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO)));
        try {
            require(game.selectJob(owner, BlueprintTowerJob.ID), "Select blueprint builder.");
            require(game.start(context.getLevel().getServer(), new ParticipantSelectionPlan(MatchMode.NORMAL,
                    List.of(new AssignedParticipant(owner, "blueprint-economy", TeamId.RED, 1)), java.util.Set.of(), 1)), "Start test match.");
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            var economy = game.players().get(owner).economy();
            economy.addMineral(10000);
            String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
            var modules = new java.util.LinkedHashMap<kim.biryeong.semiontd.tower.blueprint.BlueprintModule, Integer>();
            modules.put(kim.biryeong.semiontd.tower.blueprint.BlueprintModule.SLOW, 1);
            modules.put(kim.biryeong.semiontd.tower.blueprint.BlueprintModule.ARMOR, 1);
            BlueprintStats stats = new BlueprintStats(200, 20, 20, 6, 25, DamageType.PHYSICAL)
                    .withModules(modules, kim.biryeong.semiontd.tower.blueprint.BlueprintTargetPriority.FIRST);
            Blueprint design = BlueprintStates.create(owner, "원본", stats, visual).blueprint();
            var reversed = new java.util.LinkedHashMap<kim.biryeong.semiontd.tower.blueprint.BlueprintModule, Integer>();
            reversed.put(kim.biryeong.semiontd.tower.blueprint.BlueprintModule.ARMOR, 1);
            reversed.put(kim.biryeong.semiontd.tower.blueprint.BlueprintModule.SLOW, 1);
            Blueprint renamed = BlueprintStates.create(owner, "다른 이름", stats.withModules(reversed, stats.targetPriority()),
                    BlueprintVisuals.options().getLast().sourceTowerId()).blueprint();
            require(design.slotCost() == 2, "Fixture must occupy two undiscounted slots.");
            long price = design.price();
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), design.towerId()) == TowerPlacementResult.SUCCESS, "Build first tower at full price.");
            Tower original = lane.towers().getFirst();
            lane.assignAugmentSnapshot(snapshot("job_blueprint_g1"));
            long quote = Math.round(price * .7);
            require(ProductionTowerService.placementCost(lane, renamed.towerType()) == quote, "Names, appearance and module order do not evade same-design matching.");
            require(original.paidMineralCost() == price, "Selection cannot refund previous purchases.");
            original.syncHealth(0);
            require(ProductionTowerService.placementCost(lane, renamed.towerType()) == quote, "A combat-dead permanent tower still qualifies.");
            long before = economy.mineral();
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), renamed.towerId()) == TowerPlacementResult.SUCCESS, "Build discounted tower.");
            Tower second = lane.towers().getLast();
            require(before - economy.mineral() == quote && second.paidMineralCost() == quote, "Quote, payment and investment must agree.");
            require(game.towerCapacityUsed(owner) == 4, "Discount does not shrink slots.");
            lane.assignAugmentSnapshot(snapshot("job_blueprint_g1", "job_blueprint_p"));
            require(game.towerCapacityUsed(owner) == 2 && game.canFitTower(owner, design.towerType()), "Existing towers compress immediately.");
            require(kim.biryeong.semiontd.tower.TowerCapacity.slotCost(design.towerType()) == 2, "Global design capacity is unchanged.");
            require(kim.biryeong.semiontd.tower.blueprint.BlueprintTexts.purchaseSummary(stats, lane)
                    .equals("가격 " + quote + " (정가 " + price + ") · 타워 수 1"), "GUI must show the actual quote and owner capacity.");
            for (int base = 1; base <= 3; base++) require(kim.biryeong.semiontd.tower.blueprint.BlueprintAugments.slotCost(base, lane.augmentSnapshot())
                    == Math.max(1, base - 1), "Slot mapping 1/2/3 must be 1/1/2.");
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), design.towerId()) == TowerPlacementResult.SUCCESS, "Compressed capacity must allow the next purchase.");
            long refund = second.sellRefundAmount();
            before = economy.mineral();
            ProductionTowerService.sellTower(game, owner, second.position());
            require(!lane.towers().contains(second) && economy.mineral() == before + refund && refund <= quote,
                    "Sale refunds only the actual investment.");
            // Reattaching the same snapshot models reconnect/config refresh without duplicating discounts or capacity.
            lane.assignAugmentSnapshot(snapshot("job_blueprint_g1", "job_blueprint_p"));
            kim.biryeong.semiontd.tower.ProductionTowerCatalogs.reloadBuiltIns(kim.biryeong.semiontd.config.TowerBalanceConfig.defaultConfig());
            require(game.towerCapacityUsed(owner) == 2 && ProductionTowerService.placementCost(lane, design.towerType()) == quote,
                    "Reload cannot stack the discount or slot reduction.");
            for (Tower tower : List.copyOf(lane.towers())) lane.removeTower(tower);
            Tower copy = ProductionTowerCatalog.find(design.towerId()).orElseThrow().create(owner, TeamId.RED, 1, GridPosition.from(emptyPosition(lane)));
            copy.markTemporaryCopy(UUID.randomUUID());
            lane.addTower(copy);
            require(ProductionTowerService.placementCost(lane, design.towerType()) == price, "Temporary copies never qualify for production.");
            lane.removeTower(copy);
            economy.spendMineral(economy.mineral());
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), design.towerId()) == TowerPlacementResult.NOT_ENOUGH_MINERAL,
                    "Discount cannot bypass insufficient funds.");
            require(lane.towers().isEmpty(), "Failed purchases do not create a discount source.");
            lane.assignAugmentSnapshot(kim.biryeong.semiontd.augment.AugmentSnapshot.none());
            require(ProductionTowerService.placementCost(lane, design.towerType()) == price, "Removing match effects restores base pricing.");
        } finally {
            game.close();
            BlueprintLibrary.forget(owner);
        }
        require(BlueprintStates.of(owner).isEmpty(), "Next match starts without runtime designs or effects.");
        context.succeed();
    }

    private static kim.biryeong.semiontd.augment.AugmentSnapshot snapshot(String... cards) {
        return new kim.biryeong.semiontd.augment.AugmentSnapshot(kim.biryeong.semiontd.augment.AugmentConfig.defaults(),
                java.util.Arrays.stream(cards).map(id -> new kim.biryeong.semiontd.augment.PlayerAugmentState.Selection(5,
                        kim.biryeong.semiontd.augment.AugmentCatalog.find(id).orElseThrow().rarity(), id,
                        kim.biryeong.semiontd.augment.PlayerAugmentState.Outcome.SELECTED, null,
                        kim.biryeong.semiontd.augment.AugmentChoice.none())).toList());
    }

    private static BlockPos emptyPosition(PlayerLane lane) {
        var bounds = lane.laneLayout().laneArea();
        for (int x = bounds.min().getX(); x <= bounds.max().getX(); x++) {
            for (int z = bounds.min().getZ(); z <= bounds.max().getZ(); z++) {
                BlockPos pos = new BlockPos(x, bounds.min().getY(), z);
                if (lane.canPlaceTowerAt(pos) && !lane.hasTowerAt(GridPosition.from(pos))) return pos;
            }
        }
        throw new AssertionError("No empty placement.");
    }

    /** 빌더 빌더: 저장된 설계도는 경기 시작 때 타워가 되고, 경기 중에 설계도를 만들면 주인만 세울 수 있는 1단계 타워가 되고, 설계한 능력치·가격 그대로 서며, 경기가 끝나면 사라집니다. */
    @GameTest
    public void designedBlueprintBuildsWithItsStatsAndIsClearedWhenTheMatchCloses(GameTestHelper context) {
        UUID owner = UUID.nameUUIDFromBytes("blueprint-builder-owner".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        SemionGame game = new SemionGame(
                EconomyConfig.defaultConfig(),
                WaveConfig.defaultConfig(),
                SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO))
        );
        String towerId = null;
        String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
        // 계정에 저장된 설계도는 경기가 시작하면 그 사람의 타워가 됩니다.
        BlueprintLibrary.load(owner, List.of(BlueprintDesign.of("저장된 궁수",
                new BlueprintStats(120.0, 10.0, 20, 6.0, 25, DamageType.PHYSICAL), visual)));
        try {
            require(game.selectJob(owner, BlueprintTowerJob.ID), "Blueprint job selection must succeed.");
            require(game.start(
                    context.getLevel().getServer(),
                    new ParticipantSelectionPlan(
                            MatchMode.NORMAL,
                            List.of(new AssignedParticipant(owner, "blueprint-tester", TeamId.RED, 1)),
                            java.util.Set.of(),
                            1
                    )
            ), "Blueprint test game must start.");
            require(ProductionTowerService.availableTowers(game, owner).size() == 1
                            && ProductionTowerService.availableTowers(game, owner).getFirst().type().displayName().equals("저장된 궁수"),
                    "The saved library must be installed as this match's towers.");

            BlueprintStates.Creation creation = BlueprintStates.create(owner, "시험 궁수",
                    new BlueprintStats(150.0, 15.0, 20, 7.0, 25, DamageType.MAGIC), visual);
            require(creation.success(), "Blueprint creation must succeed: " + creation.message());
            Blueprint blueprint = creation.blueprint();
            towerId = blueprint.towerId();
            require(ProductionTowerService.availableTowers(game, owner).stream()
                            .anyMatch(entry -> entry.type().id().equals(blueprint.towerId())),
                    "The owner's shop must list the new blueprint.");

            game.players().get(owner).economy().addMineral(5_000);
            long before = game.players().get(owner).economy().mineral();
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            BlockPos spot = BlockPos.containing(lane.laneLayout().positionAt(0.4));
            require(ProductionTowerService.placeTower(game, owner, spot, blueprint.towerId()) == TowerPlacementResult.SUCCESS,
                    "The owner must be able to build the blueprint.");
            Tower tower = lane.towerAt(GridPosition.from(spot));
            require(tower instanceof BlueprintTower, "A blueprint must build a BlueprintTower.");
            require(game.players().get(owner).economy().mineral() == before - blueprint.price(),
                    "Building must charge the blueprint's price.");
            require(tower.type().maxHealth() == 150.0 && tower.type().damage() == 15.0
                            && tower.type().range() == 7.0 && tower.type().primaryDamageType() == DamageType.MAGIC,
                    "The tower must carry the designed stats.");
        } finally {
            game.close();
            BlueprintLibrary.forget(owner);
        }
        require(towerId == null || ProductionTowerCatalog.find(towerId).isEmpty(),
                "Closing the match must drop the blueprint from the catalog.");
        require(BlueprintStates.of(owner).isEmpty(), "Closing the match must clear the owner's blueprints.");
        context.succeed();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
