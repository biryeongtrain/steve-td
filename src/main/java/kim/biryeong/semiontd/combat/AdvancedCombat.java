package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.animal.FoxTower;
import kim.biryeong.semiontd.tower.undead.LegacyRecipientTower;

/** Snapshot a wave-start ADV roster in lane registration order. Pass unmodified base stats in unit. */
public final class AdvancedCombat {
    private AdvancedCombat() {}

    public static int spawn(CombatMatch match, CombatMatch.Unit unit, EntityBackedTower tower) {
        var type = tower.type();
        var entry = AdvTowers.find(type);
        if (unit.monster() || entry == null) throw new IllegalArgumentException("Expected an ADV tower");
        return switch (entry.family()) {
            case ANIMAL -> animal(match, unit, tower, entry);
            case UNDEAD -> undead(match, unit, tower, entry);
            default -> throw new IllegalArgumentException("Unsupported ADV role " + type.id());
        };
    }

    private static int animal(CombatMatch match, CombatMatch.Unit unit, EntityBackedTower tower, AdvTowers role) {
        int family = switch (role) {
            case T1_PIG_TOWER, T2_PIG_TOWER, T3_PIG_TOWER, T4_PIG_LEADER_TOWER -> 1;
            case T1_WOLF_TOWER, T2_WOLF_DPS_TOWER, T3_WOLF_DPS_TOWER, T4_WOLF_LEADER_TOWER -> 2;
            case T1_RABBIT_TOWER, T2_RABBIT_TOWER, T3_RABBIT_TOWER, T4_RABBIT_LEADER_TOWER -> 3;
            case T1_FOX_TOWER, T2_FOX_TOWER, T3_FOX_TOWER, T4_FOX_LEADER_TOWER -> 4;
            default -> throw new IllegalArgumentException("Unknown ADV animal " + role);
        };
        String id = tower.type().id();
        var prior = tower instanceof FoxTower fox ? fox.deathStack() : null;
        int slot = match.spawn(unit, CombatMatch.Skills.NONE);
        match.advancedAnimal(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), family, role.tier()},
                {value(id, "maxStacks"), value("adv_animal_global", "fullStackSurvivorMultiplier"), value(id, "damagePerStack")},
                {value(id, "healthPerStack"), value(id, "intervalReductionPerStack"), value(id, "maxStackExtraIntervalReduction")},
                {value(id, "maxStackDamageBonus"), value(id, "damageReduction"), value(id, "extraAttackDamageRatio")},
                {value(id, "splashRadius"), value(id, "splashDamageRatio"), value(id, "leaderMaxHealthBonus")},
                {value(id, "leaderDamageBonus"), Math.round(value(id, "leaderAttackIntervalReductionTicks")), value(id, "leaderRangeBonus")},
                {value(id, "leaderDamageReductionBonus"), value(id, "leaderSplashDamageRatioBonus"), value(id, "leaderExecuteThresholdBonus")},
                {value(id, "leaderExecuteThresholdCap"), value(id, "leaderExecuteDamageBonus"), value(id, "executeHealthThreshold")},
                {value(id, "executeThresholdPerStack"), value(id, "maxExecuteHealthThreshold"), value(id, "executeDamageBonusRatio")},
                {value(id, "executeDamageBonusPerStack"), value(id, "killBonusDamage"), value(id, "killBonusDamageCap")},
                {tower.isTemporaryCopy() ? 1 : 0, prior == null ? 0 : prior.value(), 0}
        });
        return slot;
    }

    private static int undead(CombatMatch match, CombatMatch.Unit unit, EntityBackedTower tower, AdvTowers role) {
        int kind = switch (role) {
            case T1_SKELETON_TOWER -> 0;
            case T2_MELEE_TOWER, T3_MELEE_TOWER -> 1;
            case T2_RANGED_SKELETON_TOWER, T3_RANGED_SKELETON_TOWER -> 2;
            case T1_ZOMBIE_TOWER, T2_ZOMBIE_TOWER -> 3;
            case T3_ZOMBIE_TOWER -> 4;
            case T1_UNDEAD_ANIMAL_TOWER -> 5;
            case T2_UNDEAD_ANIMAL_TOWER -> 6;
            default -> throw new IllegalArgumentException("Unknown ADV undead " + role);
        };
        int slot = UndeadCombat.spawn(match, unit, tower.type());
        String id = tower.type().id();
        String global = "adv_undead_global";
        var saved = LegacyRecipientTower.snapshot(tower);
        match.advancedUndead(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), kind, tower.isTemporaryCopy() ? 1 : 0},
                {value(id, "legacyRadius"), value(id, "legacyBonus"),
                        value(id, kind == 2 ? "legacyHorseAttack" : "legacyDrownedHealth")},
                {value(global, "attackCap"), value(global, "healthCap"), value(global, "horseAttackCap")},
                {value(global, "drownedHealthCap"), saved.attack(), saved.health()},
                {saved.horse(), saved.drowned(), value(id, "legacySplashRadius")},
                {value(id, "legacySplashMaxRatio"), value(id, "legacySplashTargets"), saved.received() ? 1 : 0},
                {tower.type().maxHealth(), tower.type().damage(), saved.given() ? 1 : 0}
        });
        return slot;
    }

    private static double value(String id, String key) {
        return TowerBalanceRuntime.ability(id, key, 0);
    }
}
