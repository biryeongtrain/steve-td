package kim.biryeong.semiontd.tower.pet;

import static kim.biryeong.semiontd.tower.pet.PetBalance.*;
import static kim.biryeong.semiontd.tower.pet.PetTower.*;

/** Capture one pre-wave board. Java keeps the exact Math.pow divisor for the current occupancy. */
public final class PetWave {
    private PetWave() {}

    public static double[][] profile(PetTower tower, int owner, int rounds) {
        var type = tower.type();
        var pos = tower.deployedAtFinalDefense() ? tower.originalPosition() : tower.position();
        var bound = tower.loyalOwnerPosition();
        var tile = bound == null ? pos : bound;
        int role = switch (tower.role()) {
            case DOG -> 1;
            case CAT -> 2;
            case BIRD -> 3;
            default -> 0;
        };
        var dog = tower.packBonusType();
        var cards = tower.augmentSnapshot();
        boolean leader = !tower.isTemporaryCopy() && cards.has(LEADER)
                && tower.logicalId().equals(cards.choice(LEADER).primaryTargetId());
        double exponent = Math.max(0, ability(type, KEY_BOND_GRANT_EXPONENT, 1));
        int count = tower.yardCompanions();
        double divisor = count == 0 ? 0 : Math.pow(count,
                Math.max(0, ability(tower.loyalOwnerType(), KEY_BOND_GRANT_EXPONENT, 1)));
        return new double[][] {
                {owner, role, tower.yardRadius()},
                {pos.x(), pos.y(), pos.z()},
                {tile.x(), tile.y(), tile.z()},
                {bound == null ? 0 : 1, tower.bond(), tower.killsTowardPraise()},
                {ability(type, KEY_BOND_GRANT_BASE, 0), exponent, Math.max(1, ability(type, KEY_BOND_CAP_MULTIPLIER, 1))},
                {ability(type, KEY_WALK_BOND_BASE, 0), ability(type, KEY_WALK_BOND_PER_EMPTY_TILE, 0),
                        ability(type, KEY_WALK_BOND_FLAT, 0)},
                {bondPerRound(), praiseKillsPerBond(), praiseCapPerRound()},
                {bondAttackPerPoint(), bondHealthPerPoint(), lostPetMultiplier()},
                {bondCap(type, null), bondToUpgrade(type), adultDamageReduction(type)},
                {packBonus(dog, 2), packHealthBonus(dog, 2), soloBonus(type)},
                {adultSplashRadius(type), adultSplashMaxTargets(type), adultSplashDamageRatio(type)},
                {healRatio(type), cards.has(GROWN_UP) ? 1 : 0,
                        Math.max(1, (int) cards.parameter(GROWN_UP, "healTargets", 1))},
                {cards.has(FAMILY) ? 1 : 0,
                        Math.max(1, (int) cards.parameter(FAMILY, "healTargets", 3)),
                        leader ? Math.max(1, (int) cards.parameter(LEADER, "hitsRequired", 3)) : 0},
                {Math.max(0, (int) cards.parameter(LEADER, "maxAllies", 2)),
                        cards.parameter(LEADER, "damageRatio", 1), tower.health()},
                {rounds, count, divisor}
        };
    }
}
