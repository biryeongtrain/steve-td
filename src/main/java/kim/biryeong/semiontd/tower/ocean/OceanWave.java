package kim.biryeong.semiontd.tower.ocean;

import kim.biryeong.semiontd.tower.Tower;

import static kim.biryeong.semiontd.config.TowerBalanceRuntime.ability;
import static kim.biryeong.semiontd.config.TowerBalanceRuntime.abilityTicks;

/** Wave-start snapshot for the native battle. Row order follows controls 367–384. */
public final class OceanWave {
    private OceanWave() {
    }

    public static double[][] profile(Tower tower, int owner) {
        var type = tower.type();
        if (!(tower instanceof OceanTower || tower instanceof OceanWaterTower) || !OceanTowers.isOceanTower(type)) {
            throw new IllegalArgumentException("Expected an Ocean tower");
        }
        int role = OceanTowers.isWaterTower(type) ? 1 : OceanTowers.isTank(type) ? 2
                : OceanTowers.isSupport(type) ? 3 : OceanTowers.isHealer(type) ? 4 : OceanTowers.isSplash(type) ? 5 : 6;
        String id = type.id();
        var pos = tower.originalPosition();
        var cards = tower.augmentSnapshot();
        boolean gold = cards.has("job_ocean_g1");
        boolean current = cards.has("job_ocean_g2");
        boolean tide = cards.has("job_ocean_p");
        long order = tower.attachedLane().towers().stream()
                .filter(other -> other.logicalId().compareTo(tower.logicalId()) < 0).count();
        return new double[][]{
                {role, owner, order},
                {pos.x(), pos.y(), pos.z()},
                {tower instanceof OceanTower t ? t.water() : 0, tower.health(), tower.deployedAtFinalDefense() ? 1 : 0},
                {global("waterSoftCap"), global("waterScale"), global("dehydratedDamageMultiplier")},
                {global("dehydratedAttackSpeedReduction"), global("dehydrationMaxHealthDamagePerSecond"), global("incomeCoefficientMultiplier")},
                {global("empoweredAbilityWaterThreshold"), global("empoweredAbilityEffectMultiplier"), global("empoweredAbilityWaterCostMultiplier")},
                {global("waterSupplyStackDecay"), global("waterSupplyStopThreshold"), ability(id, "waterDamageCoefficient")},
                {ability(id, "attackWaterCost"), ability(id, "splashDamageRatio"), ability(id, "splashRadius")},
                {ability(id, "splashWaterCost"), ability(id, "incomeWaterCost"), ability(id, "abilityWaterCost")},
                {ability(id, "damageBonus"), ability(id, "attackSpeedBonus"), abilityTicks(id, "buffDurationTicks")},
                {ability(id, "supportRadius"), abilityTicks(id, "supportIntervalTicks"), ability(id, "healAmount")},
                {ability(id, "healRadius"), abilityTicks(id, "healIntervalTicks"), ability(id, "damageReduction")},
                {ability(id, "transferCap"), ability(id, "transferRadius"), abilityTicks(id, "transferCooldownTicks")},
                {ability(id, "transferWaterCost"), ability(id, "supplyRadius"), abilityTicks(id, "supplyIntervalTicks")},
                {ability(id, "waterPerSupply"), ability(id, "waveStartWater"), cards.has("job_ocean_s") ? 1 : 0},
                {gold ? cards.parameter("job_ocean_g1", "supplyMultiplier", 1.5) : 1,
                        gold ? cards.parameter("job_ocean_g1", "openingWater", 150) : 0,
                        current ? cards.parameter("job_ocean_g2", "waterPerCharge", 30) : 0},
                {current ? cards.parameter("job_ocean_g2", "damageRatio", 2) : 0,
                        current ? cards.parameter("job_ocean_g2", "radius", 3) : 0,
                        current ? (int) cards.parameter("job_ocean_g2", "targets", 12) : 0},
                {tide ? (int) cards.parameter("job_ocean_p", "periodTicks", 240) : 0,
                        tide ? (int) cards.parameter("job_ocean_p", "durationTicks", 80) : 0,
                        tower.isTemporaryCopy() ? 1 : 0}
        };
    }

    private static double global(String key) {
        return ability(OceanTower.CONFIG_ID, key);
    }
}
