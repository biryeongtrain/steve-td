package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.tower.thunder.ThunderBalance;
import kim.biryeong.semiontd.tower.thunder.ThunderStates;
import kim.biryeong.semiontd.tower.thunder.ThunderTower;
import kim.biryeong.semiontd.tower.thunder.ThunderTowers;

/** Snapshot resolved configuration, shared storm roll and the four thunder-specific cards. */
public final class ThunderCombat {
    private ThunderCombat() {}

    public static void configure(CombatMatch match, int slot, ThunderTower tower) {
        var type = tower.type();
        if (!ThunderTowers.isThunderTower(type)) throw new IllegalArgumentException("Unknown thunder role");
        var cards = tower.augmentSnapshot();
        String id = type.id();
        boolean rod = ThunderTowers.isRod(type);
        boolean retain = rod && cards.has("job_thunder_g1");
        boolean tank = ThunderTowers.isArmadillo(type);
        boolean mark = ThunderTowers.isGrounded(type);
        boolean squirrel = ThunderTowers.isSquirrel(type);
        boolean battery = squirrel && cards.has("job_thunder_s");
        boolean relay = squirrel && cards.has("job_thunder_p");
        double lo = rod ? ThunderBalance.powerOutput(id) : 0;
        double hi = lo;
        if (rod && ThunderBalance.isStormRod(id)) {
            double[] range = ThunderBalance.stormRange(id);
            lo = range[0];
            hi = range[1];
        }
        int hits = ThunderBalance.chainTargets(id);
        double ratio = ThunderBalance.chainDamageRatio(id);
        if (hits > 0 && id.equals(ThunderTowers.SQUIRREL_T3.id()) && cards.has("job_thunder_g2")) {
            hits += (int) cards.parameter("job_thunder_g2", "extraTargets", 3);
            ratio = cards.parameter("job_thunder_g2", "damageRatio", 1.0);
        }
        match.thunder(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), squirrel ? 1 : 0, retain ? 1 : 0},
                {ThunderBalance.basePower(), ThunderBalance.surplusFloor(), ThunderBalance.surplusDamageBonus()},
                {ThunderBalance.shortageCeiling(), ThunderBalance.shortageDamagePenalty(), ThunderBalance.shortageAttackSpeedPenalty()},
                {lo, hi, ThunderStates.stormRoll(tower.ownerPlayer())},
                {ThunderBalance.powerDraw(id), ThunderTowers.isInsulated(type) ? ThunderBalance.healthToPower(id) : 0,
                        retain ? 1 + cards.parameter("job_thunder_g1", "generationBonus", 1) : 1},
                {ThunderBalance.surgeMaxMultiplier(id), ThunderBalance.damageAbsorb(id), ThunderBalance.dischargeDamage(id)},
                {Math.max(0, hits), ThunderBalance.chainRadius(id), Math.max(0, ratio)},
                {tank ? ThunderBalance.stunTicks() : 0, ThunderBalance.stunCooldownTicks(), ThunderBalance.stunImmunityTicks()},
                {mark ? ThunderBalance.markDurationTicks() : 0, ThunderBalance.markDamageBonus(id), ThunderBalance.markAttackReduction(id)},
                {battery ? cards.parameter("job_thunder_s", "chargeTicks", 20) : 0,
                        battery ? (int) cards.parameter("job_thunder_s", "maxShots", 3) : 0,
                        battery ? cards.parameter("job_thunder_s", "damageRatio", 1) : 0},
                {relay ? (int) cards.parameter("job_thunder_p", "maxRelays", 2) : 0,
                        relay ? (int) cards.parameter("job_thunder_p", "targetsPerRelay", 5) : 0,
                        relay ? cards.parameter("job_thunder_p", "damageRatio", 1) : 0},
                {ThunderBalance.dischargeRadius(id), 0, 0}
        });
    }
}
