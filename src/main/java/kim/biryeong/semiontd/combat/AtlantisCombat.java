package kim.biryeong.semiontd.combat;

import java.util.List;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.atlantis.AtlantisBalance;
import kim.biryeong.semiontd.tower.atlantis.AtlantisRole;
import kim.biryeong.semiontd.tower.atlantis.AtlantisStates;
import kim.biryeong.semiontd.tower.atlantis.AtlantisTower;
import net.minecraft.world.phys.Vec3;

/** Snapshot the placed board once. Positions and path points share the match's coordinate origin. */
public final class AtlantisCombat {
    private static final String CARDS = "job_atlantis_towers_";

    private AtlantisCombat() {}

    public static void configure(CombatMatch match, int slot, AtlantisTower tower, PlayerLane lane, Vec3 origin) {
        var id = tower.type().id();
        var cards = tower.augmentSnapshot();
        int role = switch (tower.role()) {
            case TURTLE -> 0;
            case DOLPHIN -> 1;
            case AXOLOTL -> 2;
            case CONDUIT -> 3;
        };
        List<Vec3> path = List.of();
        double progress = 0;
        boolean last = false;
        if (tower.role() == AtlantisRole.TURTLE) {
            var at = tower.position();
            progress = lane.laneLayout().progressAt(new Vec3(at.x() + .5, at.y(), at.z() + .5));
            last = tower.deployedAtFinalDefense();
            boolean finalPath = last || lane.towers().stream().anyMatch(other -> other instanceof AtlantisTower t
                    && t.role() == AtlantisRole.TURTLE && t.ownerPlayer().equals(tower.ownerPlayer())
                    && t.deployedAtFinalDefense() && !t.isDestroyed(lane));
            var layout = (finalPath ? lane.finalDefensePathLane() : lane).laneLayout();
            path = layout.pathPoints().stream().map(point -> point.subtract(origin)).toList();
        }
        boolean deep = cards.has(CARDS + "g1");
        boolean chain = cards.has(CARDS + "p");
        var radius = tower.role() == AtlantisRole.CONDUIT ? "amplifyRadius" : "supportRadius";
        match.atlantis(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), role, progress},
                {AtlantisStates.zoneCapacity(tower.type()), TowerBalanceRuntime.ability(id, "zoneRadius", 2.5),
                        TowerBalanceRuntime.ability(id, "zoneAllyDamageReduction", .05)},
                {last ? Monster.FINAL_DEFENSE_PROGRESS : -1, AtlantisBalance.maxZoneCount(), AtlantisBalance.zoneSpacingBlocks()},
                {AtlantisBalance.zoneScanIntervalTicks(), AtlantisBalance.slowPerStack(), AtlantisBalance.maxSlow()},
                {AtlantisBalance.maxZoneAllyDamageReduction(), AtlantisBalance.stackDurationTicks(),
                        AtlantisBalance.maxPressureStacks()},
                {TowerBalanceRuntime.abilityInt(id, "stackPerHit", 1), AtlantisBalance.zoneStackMultiplier(),
                        AtlantisBalance.waterPressureDamageRatio()},
                {TowerBalanceRuntime.ability(id, "waterPressureRatioBonus", 0),
                        deep ? cards.parameter(CARDS + "g1", "damageCap", 4) : AtlantisBalance.waterPressureDamageCap(),
                        AtlantisBalance.waterPressureRadius()},
                {AtlantisBalance.maxChainDepth(), TowerBalanceRuntime.ability(id, radius, 0),
                        Math.max(1, TowerBalanceRuntime.abilityTicks(id, "supportIntervalTicks", 40))},
                {TowerBalanceRuntime.ability(id, "regenAmount", 0), TowerBalanceRuntime.ability(id, "attackSpeedBonus", 0),
                        TowerBalanceRuntime.ability(id, "stackBonus", 0)},
                {TowerBalanceRuntime.ability(id, "maxStackBonus", 0), cards.parameter(CARDS + "g1", "radius", 3),
                        deep ? (int) cards.parameter(CARDS + "g1", "targets", 2) : 0},
                {(int) cards.parameter(CARDS + "g1", "stacks", 1), chain ? cards.parameter(CARDS + "p", "transferRatio", .5) : 0,
                        chain ? (int) cards.parameter(CARDS + "p", "targets", 2) : 0},
                {cards.parameter(CARDS + "p", "radius", 3), chain ? (int) cards.parameter(CARDS + "p", "chainTargets", 12) : 0,
                        cards.has(CARDS + "g2") ? (int) cards.parameter(CARDS + "g2", "targets", 12) : 0},
                {cards.has(CARDS + "s") ? (long) cards.parameter(CARDS + "s", "intervalTicks", 120) : 0,
                        cards.parameter(CARDS + "s", "distance", 2), 0}
        }, lane.laneId(), path);
    }
}
