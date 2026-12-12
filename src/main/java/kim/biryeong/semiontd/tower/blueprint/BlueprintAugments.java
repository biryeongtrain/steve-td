package kim.biryeong.semiontd.tower.blueprint;

import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.TowerType;

/** Match-only modifiers. Saved designs and their list prices remain unchanged. */
public final class BlueprintAugments {
    public static final String MINIMALISM = "job_blueprint_s";
    public static final String PRODUCTION = "job_blueprint_g1";
    public static final String FUSION = "job_blueprint_g2";
    public static final String COMPRESSION = "job_blueprint_p";

    private BlueprintAugments() { }

    public static int slotCost(int base, AugmentSnapshot snapshot) {
        return snapshot.has(COMPRESSION)
                ? Math.max(1, base - (int) snapshot.parameter(COMPRESSION, "slotReduction", 1)) : base;
    }

    public static long placementCost(PlayerLane lane, TowerType type, long cost) {
        return BlueprintStates.find(type).filter(design -> lane != null && design.owner().equals(lane.ownerPlayer()))
                .map(design -> placementCost(lane, design.stats(), type.mineralCost(), cost)).orElse(cost);
    }

    public static long placementCost(PlayerLane lane, BlueprintStats stats, long listPrice, long cost) {
        if (lane == null || !lane.augmentSnapshot().has(PRODUCTION)) return cost;
        boolean alreadyOwned = lane.towers().stream().anyMatch(tower -> tower instanceof BlueprintTower blueprint
                && lane.ownerPlayer().equals(tower.ownerPlayer()) && !tower.isTemporaryCopy()
                && tower.slotWeight() > 0 && stats.equals(blueprint.blueprintStats()));
        return alreadyOwned ? Math.max(0, Math.round(cost - listPrice
                * lane.augmentSnapshot().parameter(PRODUCTION, "discountRatio", .3))) : cost;
    }
}
