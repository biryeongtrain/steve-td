package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.insect.InsectAugments;
import kim.biryeong.semiontd.tower.insect.InsectBalance;
import kim.biryeong.semiontd.tower.insect.InsectTowers;
import kim.biryeong.semiontd.tower.insect.InsectUnitTower;

/** Start each wave with unmodified tower stats. Reserve separate dormant slots for the brood. */
public final class InsectCombat {
    private static final String HATCH = "job_insect_towers_g1";
    private static final String MARCH = "job_insect_towers_g2";

    private InsectCombat() {}

    public static int spawn(CombatMatch match, CombatMatch.Unit unit, EntityBackedTower tower) {
        return register(match, unit, tower, false);
    }

    public static int reserveLarva(CombatMatch match, CombatMatch.Unit unit, InsectUnitTower parent) {
        return register(match, unit, parent, true);
    }

    private static int register(CombatMatch match, CombatMatch.Unit unit, EntityBackedTower tower, boolean reserve) {
        var type = tower.type();
        if (unit.monster() || (!InsectTowers.isSpawner(type) && !(tower instanceof InsectUnitTower))) {
            throw new IllegalArgumentException("Expected an insect or spawner");
        }
        boolean advanced = AdvTowers.belongsTo(type, AdvTowers.Family.INSECT);
        boolean fresh = tower instanceof InsectUnitTower insect && insect.freshPowerActive() && !reserve;
        boolean larva = tower instanceof InsectUnitTower insect && insect.isLarva();
        boolean bee = InsectTowers.line(type) == InsectTowers.UnitLine.BEE;
        var cards = tower.augmentSnapshot();
        boolean hatch = cards.has(HATCH);
        boolean march = cards.has(MARCH);
        int slot = match.spawn(unit, CombatMatch.Skills.NONE);
        match.insect(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), InsectTowers.tier(type), advanced ? 1 : 0},
                {bee ? InsectBalance.contactDetonationRange(type) : 0,
                        InsectBalance.deathExplosionRadius(type), InsectBalance.deathExplosionHealthRatio(type)},
                {InsectBalance.reviveBaseTicks(type), InsectBalance.reviveIncrementTicks(type), InsectBalance.spawnerRadius(type)},
                {fresh ? InsectBalance.freshPowerMultiplier() : 1, fresh ? InsectBalance.freshDamageTakenMultiplier() : 1,
                        InsectBalance.reviveHealthLossRatio()},
                {InsectBalance.deathDamageTakenPerStack(),
                        advanced ? TowerBalanceRuntime.ability(InsectBalance.ADV_ID, "initialHealthRatio") : 1,
                        advanced ? TowerBalanceRuntime.ability(InsectBalance.ADV_ID, "healthPerRevival") : 0},
                {TowerBalanceRuntime.ability(type.id(), "damageReduction", 0), AugmentCombat.maxHealthBonus(tower),
                        InsectAugments.evolutionBonus(tower, "incomingDamageBonus")},
                {cards.has("job_insect_towers_s") ? 1 : 0, cards.has("job_insect_towers_p") ? 1 : 0,
                        hatch ? (int) cards.parameter(HATCH, "revivalCount", 3) : 0},
                {cards.parameter(HATCH, "waitReduction", .5), cards.parameter(HATCH, "radius", 6),
                        (int) cards.parameter(HATCH, "maxNeighbors", 2)},
                {(int) cards.parameter(HATCH, "neighborReductionTicks", 40),
                        march ? (int) cards.parameter(MARCH, "spawnCount", 2) : 0,
                        march ? (int) cards.parameter(MARCH, "activeCap", 8) : 0},
                {cards.parameter(MARCH, "statRatio", .4), larva ? 1 : 0, reserve ? 1 : 0}
        });
        return slot;
    }
}
