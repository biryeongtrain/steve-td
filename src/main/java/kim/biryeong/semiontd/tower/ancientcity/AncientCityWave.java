package kim.biryeong.semiontd.tower.ancientcity;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import net.minecraft.core.BlockPos;

/** Immutable input for an independent wave. Minecraft owns the eligibility and height of each floor cell. */
public final class AncientCityWave {
    private AncientCityWave() {}

    public record Cell(BlockPos position, int layer) {}

    public static List<Cell> floor(AncientCityTower tower, PlayerLane lane) {
        var bounds = lane.laneLayout().laneArea();
        var main = AncientCityStates.territoryPositions(tower.ownerPlayer());
        var last = AncientCityStates.finalTerritory(tower.ownerPlayer());
        List<Cell> result = new ArrayList<>();
        for (int x = bounds.min().getX(); x <= bounds.max().getX(); x++) {
            for (int z = bounds.min().getZ(); z <= bounds.max().getZ(); z++) {
                var floor = AncientCityStates.floorAt(lane, new GridPosition(x, 0, z)).orElse(null);
                if (floor != null && !main.contains(floor) && !last.contains(floor)) result.add(new Cell(floor, 0));
            }
        }
        for (var pos : main) result.add(new Cell(pos, 1));
        for (var pos : last) result.add(new Cell(pos, 2));
        return List.copyOf(result);
    }

    public static double[][] profile(AncientCityTower tower, PlayerLane lane, int owner) {
        var id = tower.type().id();
        var cards = tower.augmentSnapshot();
        boolean sonic = cards.has("job_ancient_city_g2");
        boolean pulse = cards.has("job_ancient_city_p");
        var role = tower.role();
        int kind = switch (role) {
            case CATALYST -> 0;
            case SENSOR -> 1;
            case SHRIEKER -> 2;
            case WARDEN -> 3;
        };
        int order = (int) lane.towers().stream().filter(t -> t.logicalId().compareTo(tower.logicalId()) < 0).count();
        boolean catalyst = role == AncientCityRole.CATALYST;
        int cooldown = TowerBalanceRuntime.abilityTicks(id, catalyst ? "retaliationCooldownTicks" : "magicCooldownTicks");
        int targets = Math.max(1, TowerBalanceRuntime.abilityInt(id, "targetCount"))
                + (sonic ? (int) cards.parameter("job_ancient_city_g2", "extraTargets", 3) : 0);
        int pulseWait = Math.toIntExact(AncientCityStates.cityPulseTicksRemaining(tower.ownerPlayer(),
                lane.arenaWorld().getGameTime()));
        return new double[][]{
                {owner, kind, value(id, "magicDamage")},
                {Math.max(1, cooldown), value(id, catalyst ? "retaliationRadius" : "magicRadius"),
                        value(id, "sculkDamageReduction")},
                {value(id, "markDamageBonus"), TowerBalanceRuntime.abilityTicks(id, "markDurationTicks"),
                        value(id, role == AncientCityRole.WARDEN ? "missingHealthDamageRatio" : "currentHealthDamageRatio")},
                {value(id, "slowMagnitude"), TowerBalanceRuntime.abilityTicks(id, "slowDurationTicks"),
                        tower.sonicSecondaryRatio()},
                {targets, TowerBalanceRuntime.abilityInt(id, "sculkExtraTargets"), global("resonanceDamageCap")},
                {integer("resonanceFullAt"), integer("maxSculk"), integer("deathSpreadCapPerRound")},
                {global("maxCombinedDamageBonus"), global("incomeMagicDamageMultiplier"),
                        cards.has("job_ancient_city_s") ? 1 : 0},
                {cards.parameter("job_ancient_city_s", "radius", 3),
                        (int) cards.parameter("job_ancient_city_s", "targets", 2), cards.has("job_ancient_city_g1") ? 1 : 0},
                {sonic ? 1 : 0, pulse ? (int) cards.parameter("job_ancient_city_p", "centers", 6) : 0,
                        (int) cards.parameter("job_ancient_city_p", "targets", 8)},
                {cards.parameter("job_ancient_city_p", "radius", 2),
                        cards.parameter("job_ancient_city_p", "damageRatio", 2),
                        (int) cards.parameter("job_ancient_city_p", "cooldownTicks", 160)},
                {tower.retaliationTicksRemaining(), order, tower.cooldownTicksRemaining()},
                {tower.waveActive() ? 1 : 0, pulseWait, AncientCityStates.priorGrowth(tower.ownerPlayer())}
        };
    }

    private static double value(String id, String key) {
        return TowerBalanceRuntime.ability(id, key);
    }

    private static double global(String key) {
        return value(AncientCityStates.CONFIG_ID, key);
    }

    private static int integer(String key) {
        return TowerBalanceRuntime.abilityInt(AncientCityStates.CONFIG_ID, key);
    }
}
