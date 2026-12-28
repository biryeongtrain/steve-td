package kim.biryeong.semiontd.tower;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.tower.fantasy.FantasyTowers;
import kim.biryeong.semiontd.tower.gamble.GamblePoker;
import kim.biryeong.semiontd.tower.gamble.PokerTableTower;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentEconomyService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.RoundPhase;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.game.SemionTeam;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.game.TowerSellResult;
import kim.biryeong.semiontd.game.TowerUpgradeResult;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.SemionJob;
import kim.biryeong.semiontd.tower.augment.AugmentTowerService;
import kim.biryeong.semiontd.tower.augment.AugmentTowers;
import kim.biryeong.semiontd.tower.army.ArmyStates;
import kim.biryeong.semiontd.tower.army.ArmyTower;
import kim.biryeong.semiontd.tower.villager.VillagerAdvAugments;
import kim.biryeong.semiontd.tower.villager.VillagerAdvStates;
import kim.biryeong.semiontd.tower.ocean.OceanTowers;
import kim.biryeong.semiontd.tower.ocean.OceanWaterTower;
import kim.biryeong.semiontd.tower.plant.PlantSoilStates;
import kim.biryeong.semiontd.tower.plant.PlantTowers;
import kim.biryeong.semiontd.tower.pirate.PirateStates;
import kim.biryeong.semiontd.tower.pirate.PirateTower;
import kim.biryeong.semiontd.tower.pirate.PirateAugments;
import kim.biryeong.semiontd.tower.warlock.WarlockTower;
import net.minecraft.core.BlockPos;

public final class ProductionTowerService {
    private ProductionTowerService() {
    }

    public static TowerPlacementResult placeTower(SemionGame game, UUID playerId, BlockPos blockPos, String towerId) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return laneContext.failureResult;
        }

        Optional<ProductionTowerCatalog.CatalogEntry> entry = ProductionTowerCatalog.find(towerId);
        if (entry.isEmpty() || !entry.get().starter()) {
            return TowerPlacementResult.UNKNOWN_TOWER;
        }
        Optional<BlockPos> placementPos = TowerPlacementPositions.resolve(laneContext.lane, blockPos);
        if (placementPos.isEmpty()) {
            return TowerPlacementResult.OUTSIDE_LANE_AREA;
        }

        GridPosition position = GridPosition.from(placementPos.get());
        if (laneContext.lane.towers().stream().anyMatch(tower ->
                tower.position().x() == position.x() && tower.position().z() == position.z())) {
            return TowerPlacementResult.OCCUPIED;
        }

        TowerType towerType = entry.get().type();
        if (AugmentTowers.isAugment(towerType)) {
            if (!AugmentTowerService.underPlacementLimit(laneContext.lane, playerId, towerType)) {
                return TowerPlacementResult.TOWER_LIMIT_REACHED;
            }
            if (!AugmentTowerService.legalPosition(laneContext.lane, position, towerType)) {
                return TowerPlacementResult.OUTSIDE_LANE_AREA;
            }
        }
        if (OceanTowers.isWaterTower(towerType) && !OceanWaterTower.canPlaceAt(laneContext.lane, position)) {
            return TowerPlacementResult.OCCUPIED;
        }
        if (PlantTowers.isPlantTower(towerType)
                && !PlantSoilStates.canPlantAt(laneContext.lane, laneContext.player.uuid(), position, towerType)) {
            return TowerPlacementResult.OCCUPIED;
        }
        // 정원사는 한 명에 하나입니다.
        if (PlantTowers.isGardener(towerType) && laneContext.lane.towers().stream().anyMatch(existing ->
                PlantTowers.isGardener(existing.type()) && laneContext.player.uuid().equals(existing.ownerPlayer())
                        && !existing.isTemporaryCopy())) {
            return TowerPlacementResult.TOWER_LIMIT_REACHED;
        }
        // 차원날개와 밀랍비늘도 한 명에 하나씩입니다.
        if (FantasyTowers.isUnique(towerType) && laneContext.lane.towers().stream().anyMatch(existing ->
                towerType.id().equals(existing.type().id()) && laneContext.player.uuid().equals(existing.ownerPlayer())
                        && !existing.isTemporaryCopy())) {
            return TowerPlacementResult.TOWER_LIMIT_REACHED;
        }
        if (!canUseTower(game, laneContext.player, towerType)) {
            return TowerPlacementResult.TOWER_NOT_ALLOWED;
        }
        if (!game.canFitTower(playerId, towerType)) {
            return TowerPlacementResult.TOWER_LIMIT_REACHED;
        }

        long mineralCost = placementCost(laneContext.lane, towerType);
        if (!laneContext.player.economy().spendMineral(mineralCost)) {
            return TowerPlacementResult.NOT_ENOUGH_MINERAL;
        }
        Tower tower = entry.get().create(
                laneContext.player.uuid(),
                laneContext.player.teamId(),
                laneContext.player.laneId(),
                position
        );
        tower.recordPlacementEconomy(mineralCost, game.currentRound());
        laneContext.lane.addTower(tower);
        PirateAugments.onPlaced(laneContext.lane, tower);
        if (mineralCost == 0 && tower instanceof ArmyTower army
                && ArmyStates.consumeFreeStarter(playerId, towerType)) {
            army.promoteOneRank(laneContext.lane);
        }
        AugmentTowerService.onPlaced(game, laneContext.player, tower);
        PirateStates.recordDiamondSpend(laneContext.player, mineralCost);
        VillagerAdvStates.refreshTowerEffects(laneContext.player, laneContext.lane, tower);
        game.recordTowerPlacement(playerId, towerType.id(), position, mineralCost);
        return TowerPlacementResult.SUCCESS;
    }

    public static SaleResult sellTower(SemionGame game, UUID playerId, BlockPos blockPos) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return SaleResult.failure(mapSellFailure(laneContext.failureResult));
        }
        return TowerPlacementPositions.resolveGrid(laneContext.lane, blockPos)
                .map(position -> sellTower(game, laneContext, playerId, position))
                .orElseGet(() -> SaleResult.failure(TowerSellResult.NO_TOWER_AT_POSITION));
    }

    public static SaleResult sellTower(SemionGame game, UUID playerId, GridPosition position) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return SaleResult.failure(mapSellFailure(laneContext.failureResult));
        }
        return sellTower(game, laneContext, playerId, position);
    }

    private static SaleResult sellTower(SemionGame game, LaneContext laneContext, UUID playerId, GridPosition position) {
        Tower tower = laneContext.lane.towerAt(position);
        if (tower == null) {
            return SaleResult.failure(TowerSellResult.NO_TOWER_AT_POSITION);
        }
        if (!tower.ownerPlayer().equals(playerId)) {
            return SaleResult.failure(TowerSellResult.TOWER_NOT_OWNED);
        }
        if (tower.isTemporaryCopy() || !tower.canBeSold()) {
            return SaleResult.failure(TowerSellResult.TOWER_NOT_SELLABLE);
        }

        long refund = tower.sellRefundAmount();
        if (!laneContext.lane.removeTower(tower)) {
            return SaleResult.failure(TowerSellResult.NO_TOWER_AT_POSITION);
        }
        tower.clearPermanentStatBonuses(laneContext.lane);
        laneContext.player.economy().addMineral(refund);
        PirateStates.grantFerrymanSaleIncome(laneContext.player, tower.paidMineralCost(), refund);
        PirateTower.notifyTowerSold(laneContext.lane, tower);
        tower.onSold(laneContext.lane);
        game.recordTowerSale(playerId, tower.type().id(), position, refund);
        return SaleResult.success(refund);
    }

    public static List<ProductionTowerCatalog.CatalogEntry> availableTowers(SemionGame game, UUID playerId) {
        SemionPlayer player = game.players().get(playerId);
        if (player == null) {
            return List.of();
        }
        return ProductionTowerCatalog.all().stream()
                .filter(ProductionTowerCatalog.CatalogEntry::starter)
                .filter(entry -> canUseTower(game, player, entry.type()))
                .toList();
    }

    public static long placementCost(PlayerLane lane, TowerType type) {
        long cost = WarlockTower.placementCost(lane, type, Math.max(0, type.mineralCost()));
        cost = PirateAugments.placementCost(lane, type, cost);
        cost = kim.biryeong.semiontd.tower.blueprint.BlueprintAugments.placementCost(lane, type, cost);
        return lane != null && ArmyStates.hasFreeStarter(lane.ownerPlayer(), type) ? 0 : Math.max(0, cost);
    }

    public static long upgradeCost(Tower tower, TowerUpgradeOption upgrade) {
        return Math.max(0, VillagerAdvAugments.upgradeCost(tower, Math.max(0, upgrade.mineralCost())));
    }

    public static List<TowerUpgradeOption> availableUpgrades(SemionGame game, UUID playerId, BlockPos blockPos) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return List.of();
        }
        return TowerPlacementPositions.resolveGrid(laneContext.lane, blockPos)
                .map(position -> availableUpgrades(game, laneContext, playerId, position))
                .orElseGet(List::of);
    }

    public static List<TowerUpgradeOption> availableUpgrades(SemionGame game, UUID playerId, GridPosition position) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return List.of();
        }
        return availableUpgrades(game, laneContext, playerId, position);
    }

    private static List<TowerUpgradeOption> availableUpgrades(SemionGame game, LaneContext laneContext, UUID playerId, GridPosition position) {
        Tower tower = laneContext.lane.towerAt(position);
        if (tower == null || !tower.ownerPlayer().equals(playerId) || tower.isTemporaryCopy()) {
            return List.of();
        }
        return ProductionTowerCatalog.upgrades(tower.type()).stream()
                .filter(option -> option.targetType().id().equals(tower.type().id())
                        || canUseTower(game, laneContext.player, option.targetType()))
                .filter(option -> tower.meetsUpgradeRequirements(laneContext.lane, option)
                        || tower.showsUnavailableUpgrade(laneContext.lane, option))
                .toList();
    }

    public static boolean eligibleTicketUpgrade(SemionGame game, SemionPlayer player, Tower tower, TowerUpgradeOption upgrade) {
        if (game == null || player == null || tower == null || upgrade == null
                || game.phase() != RoundPhase.PREPARE_AND_SUMMON || !player.uuid().equals(tower.ownerPlayer())
                || !AugmentCombat.isNormalPermanent(tower) || upgradeCost(tower, upgrade) <= 0) return false;
        LaneContext context = resolveLaneContext(game, player.uuid());
        if (context.failureResult != null || !context.lane.towers().contains(tower)
                || ProductionTowerCatalog.upgrade(tower.type(), upgrade.id()).filter(upgrade::equals).isEmpty()
                || ProductionTowerCatalog.entry(upgrade.targetType()).isEmpty()
                || (!upgrade.targetType().id().equals(tower.type().id()) && !canUseTower(game, player, upgrade.targetType()))
                || !tower.meetsUpgradeRequirements(context.lane, upgrade)
                || !game.canFitUpgrade(player.uuid(), tower.type(), upgrade.targetType())
                || !VillagerAdvStates.canUpgrade(player, tower, upgrade)) return false;
        long ticketValue = (long) game.augmentConfig().parameter("semiontd:forbidden_blueprint", "ticketValue", 300);
        return player.economy().mineral() >= Math.max(0, upgradeCost(tower, upgrade) - ticketValue);
    }

    public static TowerUpgradeResult upgradeTower(SemionGame game, UUID playerId, BlockPos blockPos, String upgradeId) {
        return upgradeTower(game, playerId, blockPos, upgradeId, false);
    }

    public static TowerUpgradeResult upgradeTower(SemionGame game, UUID playerId, BlockPos blockPos, String upgradeId, boolean useTicket) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return mapPlacementFailure(laneContext.failureResult);
        }
        return TowerPlacementPositions.resolveGrid(laneContext.lane, blockPos)
                .map(position -> upgradeTower(game, laneContext, playerId, position, upgradeId, useTicket))
                .orElse(TowerUpgradeResult.NO_TOWER_AT_POSITION);
    }

    public static TowerUpgradeResult upgradeTower(SemionGame game, UUID playerId, GridPosition position, String upgradeId) {
        return upgradeTower(game, playerId, position, upgradeId, false);
    }

    public static TowerUpgradeResult upgradeTower(SemionGame game, UUID playerId, GridPosition position, String upgradeId, boolean useTicket) {
        LaneContext laneContext = resolveLaneContext(game, playerId);
        if (laneContext.failureResult != null) {
            return mapPlacementFailure(laneContext.failureResult);
        }
        return upgradeTower(game, laneContext, playerId, position, upgradeId, useTicket);
    }

    public static TowerUpgradeResult betPoker(SemionGame game, UUID playerId, GridPosition position,
                                             UUID betToken, long amount) {
        if (betToken == null || !GamblePoker.validBet(amount)) {
            return TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET;
        }
        LaneContext context = resolveLaneContext(game, playerId);
        if (context.failureResult != null) {
            return mapPlacementFailure(context.failureResult);
        }
        return upgradeTower(game, context, playerId, position, GamblePoker.UPGRADE_ID, false, betToken, amount);
    }

    private static TowerUpgradeResult upgradeTower(SemionGame game, LaneContext laneContext, UUID playerId, GridPosition position, String upgradeId, boolean useTicket) {
        return upgradeTower(game, laneContext, playerId, position, upgradeId, useTicket, null, 0L);
    }

    private static TowerUpgradeResult upgradeTower(SemionGame game, LaneContext laneContext, UUID playerId,
                                                  GridPosition position, String upgradeId,
                                                  boolean useTicket, UUID pokerToken, long pokerAmount) {
        Tower tower = laneContext.lane.towerAt(position);
        if (tower == null) {
            return TowerUpgradeResult.NO_TOWER_AT_POSITION;
        }
        if (!tower.ownerPlayer().equals(playerId)) {
            return TowerUpgradeResult.TOWER_NOT_OWNED;
        }
        if (tower.isTemporaryCopy() || !ProductionTowerCatalog.hasUpgrades(tower.type())) {
            return TowerUpgradeResult.TOWER_NOT_UPGRADABLE;
        }

        TowerUpgradeOption upgrade = ProductionTowerCatalog.upgrade(tower.type(), upgradeId).orElse(null);
        if (upgrade == null) {
            return TowerUpgradeResult.UNKNOWN_UPGRADE;
        }

        if (GamblePoker.UPGRADE_ID.equals(upgradeId)) {
            if (!(tower instanceof PokerTableTower poker) || !poker.betToken().equals(pokerToken)
                    || !GamblePoker.validBet(pokerAmount)) {
                return TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET;
            }
            upgrade = new TowerUpgradeOption(upgrade.id(), upgrade.displayName(), upgrade.targetType(), pokerAmount);
        }

        TowerType targetType = upgrade.targetType();
        Optional<ProductionTowerCatalog.CatalogEntry> targetEntry = ProductionTowerCatalog.entry(targetType);
        if (targetEntry.isEmpty()) {
            return TowerUpgradeResult.UNKNOWN_TARGET_TYPE;
        }
        if (!targetType.id().equals(tower.type().id()) && !canUseTower(game, laneContext.player, targetType)) {
            return TowerUpgradeResult.TOWER_NOT_ALLOWED;
        }
        if (!tower.meetsUpgradeRequirements(laneContext.lane, upgrade)) {
            return TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET;
        }
        if (!game.canFitUpgrade(playerId, tower.type(), targetType)) {
            return TowerUpgradeResult.TOWER_LIMIT_REACHED;
        }
        if (!VillagerAdvStates.canUpgrade(laneContext.player, tower, upgrade)) {
            return TowerUpgradeResult.NOT_ENOUGH_ADV_EXPERIENCE;
        }

        AugmentEconomyService.UpgradePlan ticketPlan = null;
        long mineralCost = upgradeCost(tower, upgrade);
        if (useTicket) {
            ticketPlan = AugmentEconomyService.quoteUpgrade(laneContext.player, UUID.randomUUID(), game.currentRound(),
                    tower.logicalId(), AugmentCombat.isNormalPermanent(tower), mineralCost, true).orElse(null);
            if (ticketPlan == null) return TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET;
            mineralCost = ticketPlan.cost();
        }
        if (!laneContext.player.economy().spendMineral(mineralCost)) {
            return TowerUpgradeResult.NOT_ENOUGH_MINERAL;
        }
        Tower upgradedTower = targetEntry.get().create(
                tower.ownerPlayer(),
                tower.teamId(),
                tower.laneId(),
                tower.originalPosition(),
                tower.position()
        );
        long saleValueCost = tower.upgradeCostAddsToSaleValue(upgrade) ? mineralCost : 0L;
        upgradedTower.copyFrom(tower, saleValueCost);
        if (!laneContext.lane.replaceTower(tower, upgradedTower)) {
            laneContext.player.economy().addMineral(mineralCost);
            return TowerUpgradeResult.NO_TOWER_AT_POSITION;
        }
        if (ticketPlan != null && !AugmentEconomyService.commitUpgrade(laneContext.player, ticketPlan)) {
            laneContext.lane.replaceTower(upgradedTower, tower);
            laneContext.player.economy().addMineral(mineralCost);
            return TowerUpgradeResult.UPGRADE_REQUIREMENTS_NOT_MET;
        }
        PirateStates.recordDiamondSpend(laneContext.player, mineralCost);
        upgradedTower.onUpgradeApplied(laneContext.lane, upgrade);
        VillagerAdvStates.refreshTowerEffects(laneContext.player, laneContext.lane, upgradedTower);
        upgradedTower.onUpgradeCompleted(laneContext.lane, tower, upgrade);
        game.recordTowerUpgrade(playerId, upgradeId, position, mineralCost);
        return TowerUpgradeResult.SUCCESS;
    }

    private static boolean canUseTower(SemionGame game, SemionPlayer player, TowerType towerType) {
        if (ProductionTowerCatalog.entry(towerType).map(entry -> entry.availability() == ProductionTowerCatalog.Availability.AUGMENT).orElse(false)) {
            return AugmentTowerService.canUse(player, towerType);
        }
        SemionJob job = player.job().orElse(JobRegistry.defaultJob());
        return job.canUseTower(new JobContext(game, player), towerType);
    }

    private static LaneContext resolveLaneContext(SemionGame game, UUID playerId) {
        if (game.phase() != RoundPhase.PREPARE_AND_SUMMON) {
            return LaneContext.failure(TowerPlacementResult.INVALID_PHASE);
        }
        return resolveActiveLaneContext(game, playerId);
    }

    private static LaneContext resolveActiveLaneContext(SemionGame game, UUID playerId) {
        SemionPlayer player = game.players().get(playerId);
        if (player == null) {
            return LaneContext.failure(TowerPlacementResult.PLAYER_NOT_IN_GAME);
        }

        SemionTeam team = game.teams().get(player.teamId());
        if (team == null || team.eliminated()) {
            return LaneContext.failure(TowerPlacementResult.PLAYER_TEAM_ELIMINATED);
        }

        Optional<PlayerLane> lane = team.laneGroup().lane(player.laneId());
        if (lane.isEmpty()) {
            return LaneContext.failure(TowerPlacementResult.UNKNOWN_LANE);
        }

        return new LaneContext(player, lane.get(), null);
    }

    private static TowerSellResult mapSellFailure(TowerPlacementResult result) {
        return switch (result) {
            case INVALID_PHASE -> TowerSellResult.INVALID_PHASE;
            case PLAYER_NOT_IN_GAME -> TowerSellResult.PLAYER_NOT_IN_GAME;
            case PLAYER_TEAM_ELIMINATED -> TowerSellResult.PLAYER_TEAM_ELIMINATED;
            case UNKNOWN_LANE -> TowerSellResult.UNKNOWN_LANE;
            case UNKNOWN_TOWER, TOWER_NOT_ALLOWED, OUTSIDE_LANE_AREA, OCCUPIED, TOWER_LIMIT_REACHED, NOT_ENOUGH_MINERAL, SUCCESS -> throw new IllegalStateException(
                    "Unexpected sell failure " + result
            );
        };
    }

    private static TowerUpgradeResult mapPlacementFailure(TowerPlacementResult result) {
        return switch (result) {
            case INVALID_PHASE -> TowerUpgradeResult.INVALID_PHASE;
            case PLAYER_NOT_IN_GAME -> TowerUpgradeResult.PLAYER_NOT_IN_GAME;
            case PLAYER_TEAM_ELIMINATED -> TowerUpgradeResult.PLAYER_TEAM_ELIMINATED;
            case UNKNOWN_LANE -> TowerUpgradeResult.UNKNOWN_LANE;
            case UNKNOWN_TOWER, TOWER_NOT_ALLOWED, OUTSIDE_LANE_AREA, OCCUPIED, TOWER_LIMIT_REACHED, NOT_ENOUGH_MINERAL, SUCCESS -> throw new IllegalStateException(
                    "Unexpected placement-only failure " + result
            );
        };
    }

    public record SaleResult(TowerSellResult result, long refundAmount) {
        public static SaleResult success(long refundAmount) {
            return new SaleResult(TowerSellResult.SUCCESS, Math.max(0, refundAmount));
        }

        public static SaleResult failure(TowerSellResult result) {
            return new SaleResult(result, 0);
        }
    }

    private record LaneContext(
            SemionPlayer player,
            PlayerLane lane,
            TowerPlacementResult failureResult
    ) {
        private static LaneContext failure(TowerPlacementResult result) {
            return new LaneContext(null, null, result);
        }
    }
}
