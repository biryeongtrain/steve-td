package kim.biryeong.semiontd.tower.legion;

import java.util.Comparator;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.Tower;

/** Stable combat inputs collected after the lane selects the factory source. */
public final class LegionWave {
    private LegionWave() {}

    public static double[][] profile(Tower tower, int owner) {
        var lane = tower.attachedLane();
        var cards = tower.augmentSnapshot();
        var grid = tower.position();
        String id = tower.type().id();
        int role = switch (id) {
            case "t1_chicken" -> 1;
            case "t2_legion_chicken_tower" -> 2;
            case "t2_dps_chicken_tower" -> 3;
            case "t1_slime_tower" -> 4;
            case "t2_slime_tower" -> 5;
            case "t1_penguin" -> 6;
            case "t2_penguin_tower" -> 7;
            case "t1_parrot_tower" -> 8;
            case "t2_parrot_tower" -> 9;
            case "t1_goat_tower" -> 10;
            case "t2_strong_goat_tower" -> 11;
            case "t3_extreme_goat_tower" -> 12;
            case "illusion_tower" -> 13;
            default -> throw new IllegalArgumentException("Unknown Legion tower " + id);
        };
        var p = tower instanceof IllusionSummonerTower summoner
                ? summoner.illusionProfile(lane) : new IllusionProfile(0, 0, 1, 1, 1, 1, 0, 0);
        var order = Comparator.comparingInt((Tower t) -> t.originalPosition().x())
                .thenComparingInt(t -> t.originalPosition().y()).thenComparingInt(t -> t.originalPosition().z())
                .thenComparing(t -> t.type().id());
        int rank = lane.towers().stream().sorted(order).toList().indexOf(tower);
        if (rank < 0) throw new IllegalArgumentException("Legion tower missing from lane");
        boolean merge = cards.has(LegionAugments.MERGE);
        boolean charisma = cards.has(LegionAugments.CHARISMA);
        boolean factory = cards.has(LegionAugments.FACTORY);
        return new double[][] {
                {role, owner, 0},
                {tower.health(), rank, LegionAugments.factorySource(tower) ? 1 : 0},
                {p.cloneCount(), Math.max(0, p.durationTicks()), p.healthRatio()},
                {p.damageRatio(), p.rangeRatio(), p.attackIntervalMultiplier()},
                {p.spawnRadius(), p.aggroPriorityBonus(), TowerBalanceRuntime.ability(id, "regenAmount", 0)},
                {TowerBalanceRuntime.abilityTicks(id, "regenIntervalTicks", 0),
                        TowerBalanceRuntime.ability(id, "splashDamageRatio", 0), TowerBalanceRuntime.ability(id, "splashRadius", 0)},
                {TowerBalanceRuntime.ability(id, "attackStackBonus", 0), TowerBalanceRuntime.abilityInt(id, "maxAttackStacks", 0),
                        TowerBalanceRuntime.ability(id, "radius", 0)},
                {TowerBalanceRuntime.abilityTicks(id, "buffDurationTicks", 0),
                        Math.clamp(TowerBalanceRuntime.abilityInt(id, "maxStacks", 3), 1, 3),
                        TowerBalanceRuntime.ability(id, "damageBonus", 0)},
                {TowerBalanceRuntime.ability(id, "damageReduction", 0), TowerBalanceRuntime.ability(id, "cloneDamageBonus", 0),
                        TowerBalanceRuntime.ability(id, "cloneDamageReduction", 0)},
                {TowerBalanceRuntime.illusionCloneSpawnSpreadTicks(), TowerBalanceRuntime.illusionCloneMaxSpawnsPerTick(),
                        cards.has(LegionAugments.TRICK) ? 1 : 0},
                {cards.parameter(LegionAugments.TRICK, "healRatio", .30), merge ? 1 : 0,
                        cards.parameter(LegionAugments.MERGE, "damageRatio", .25)},
                {cards.parameter(LegionAugments.MERGE, "radius", 2), cards.parameter(LegionAugments.MERGE, "scalePerClone", .05),
                        charisma ? Math.ceil(cards.parameter(LegionAugments.CHARISMA, "attacks", 5)) : 0},
                {cards.parameter(LegionAugments.CHARISMA, "damageRatio", 3),
                        factory ? Math.ceil(cards.parameter(LegionAugments.FACTORY, "maxAdditional", 12)) : 0,
                        factory ? Math.ceil(cards.parameter(LegionAugments.FACTORY, "maxGeneration", 3)) : 0},
                {cards.parameter(LegionAugments.FACTORY, "childRatio", .8), tower.cooldownTicksRemaining(),
                        tower instanceof LegionSlimeTower slime ? slime.regenTicks() : 0},
                {grid.x(), grid.y(), grid.z()}
        };
    }
}
