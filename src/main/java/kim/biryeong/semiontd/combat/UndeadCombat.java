package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;

/** Production undead. AdvancedCombat adds the persistent ADV gift snapshot at wave start. */
public final class UndeadCombat {
    private UndeadCombat() {}

    public static int spawn(CombatMatch match, CombatMatch.Unit unit, TowerType type) {
        if (unit.monster()) throw new IllegalArgumentException("Expected an undead tower");
        String id = type.id();
        boolean advanced = AdvTowers.belongsTo(type, AdvTowers.Family.UNDEAD);
        String role = advanced ? AdvTowers.roleOf(type).id() : id;
        var skills = switch (role) {
            case "t1_skeleton_tower", "t1_undead_animal_tower", "t2_undead_animal_tower" -> CombatMatch.Skills.NONE;
            case "t1_zombie_tower", "t2_zombie_tower", "t3_zombie_tower" -> new CombatMatch.Skills(
                    0, 0, 0, 0, 0, 0, 0, 0, value(id, "lifeStealRatio"), 0, 0, 0, 0);
            case "t2_ranged_skeleton_tower", "t3_ranged_skeleton_tower" -> new CombatMatch.Skills(
                    0, 0, type.range(), !advanced && value(id, "stackDamageCap") > 0 ? Integer.MAX_VALUE : 0,
                    advanced ? 0 : value(id, "stackDamage"), 0, 0, 0, value(id, "lifeStealRatio"), 0, 0, 0, 0);
            case "t2_melee_tower", "t3_melee_tower" -> new CombatMatch.Skills(
                    0, 0, advanced ? 0 : value(id, "deathStackRange"), advanced ? 0 : TowerBalanceRuntime.abilityInt(id, "stackCap"),
                    advanced ? 0 : value(id, "damagePerStack"), advanced ? 0 : value(id, "healthPerStack"),
                    (float) value(id, "splashRadius"), (float) value(id, "splashDamageRatio"),
                    value(id, "lifeStealRatio"), 0, 0, 0, 0);
            default -> throw new IllegalArgumentException("Unsupported undead role " + id);
        };
        int slot = match.spawn(unit, skills);
        switch (role) {
            case "t1_zombie_tower" -> match.killBoost(slot, value(id, "killDamageBoost"), ticks(id, "damageBoostTicks"));
            case "t2_zombie_tower", "t3_zombie_tower" -> match.retaliation(slot,
                    value(id, "damageBoostOnHit"), ticks(id, "damageBoostTicks"),
                    role.equals("t3_zombie_tower") ? ticks(id, "lastStandTicks") : 0,
                    value(id, "thornRadius"), ticks(id, "thornCooldownTicks"), value(id, "thornHealPerHit"));
            case "t2_ranged_skeleton_tower", "t3_ranged_skeleton_tower" -> match.volley(slot,
                    TowerBalanceRuntime.abilityInt(id, "extraTargets"), Math.max(0, value(id, "extraTargetRangeBonus")),
                    advanced ? 0 : value(id, "stackDamageCap"));
            case "t1_undead_animal_tower", "t2_undead_animal_tower" -> match.weakeningAura(slot,
                    value(id, "radius"), ticks(id, "debuffDurationTicks"), ticks(id, "scanIntervalTicks"),
                    value(id, "attackDamageReduction"),
                    role.equals("t2_undead_animal_tower") ? value(id, "towerDamageTakenBonus") : 0);
            default -> { }
        }
        return slot;
    }

    private static double value(String id, String key) {
        return TowerBalanceRuntime.ability(id, key);
    }

    private static int ticks(String id, String key) {
        return TowerBalanceRuntime.abilityTicks(id, key);
    }
}
