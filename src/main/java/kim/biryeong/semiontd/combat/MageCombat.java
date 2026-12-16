package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.mage.MageBalance;
import kim.biryeong.semiontd.tower.mage.MageTowers;
import kim.biryeong.semiontd.tower.mage.MageWizardTower;

/** Configure after placement and before the first cast. Transfer one mana balance per player. */
public final class MageCombat {
    private static final String AUGMENT = "job_mage_towers_";

    private MageCombat() {}

    public static void target(CombatMatch match, int slot, Monster monster) {
        boolean income = monster.ownerPlayer().isPresent() || monster.senderTeam().isPresent();
        match.waveTarget(slot, income ? monster.id() : null, monster.laneProgress(), monster.attackKind() == AttackKind.RANGED);
    }

    public static void configure(CombatMatch match, int slot, Tower tower) {
        var type = tower.type();
        if (!MageTowers.isMageTower(type)) throw new IllegalArgumentException("Not a mage tower");
        var spell = MageTowers.spellFor(type).orElse(null);
        int role = spell == null ? MageTowers.isCore(type) ? 0 : MageTowers.isProphet(type) ? 2 : 1 : switch (spell) {
            case MANA_MISSILE -> 3;
            case WIND_CUTTER -> 4;
            case MANA_BOMB -> 5;
            case CHAIN_LIGHTNING -> 6;
            case FROST_WAVE -> 7;
            case DIMENSIONAL_COLLAPSE -> 8;
            case MAGIC_AMPLIFICATION -> 9;
            case PROJECTILE_BARRIER -> 10;
        };
        int cost = spell == null ? 0 : integer(spell.id() + "ManaCost", spell.defaultManaCost());
        int cooldown = spell == null ? 0 : ticks(spell.id() + "CooldownTicks", spell.defaultCooldownTicks());
        double range = spell == null ? 0 : value(spell.id() + "Range", spell.defaultRange());
        var cards = tower.augmentSnapshot();
        boolean flood = cards.has(AUGMENT + "g1");
        int prior = tower instanceof MageWizardTower wizard ? wizard.spellCasts() : 0;
        int natural = switch (role) {
            case 0 -> MageBalance.coreMana();
            case 2 -> integer("prophetMana", MageBalance.PROPHET_MANA);
            default -> integer("idleWizardMana", MageBalance.IDLE_WIZARD_MANA);
        };
        double[] damage = new double[6];
        double radius = 0;
        int limit = 0;
        int duration = 0;
        if (spell != null) {
            switch (spell) {
                case MANA_MISSILE -> {
                    damage[0] = value("missileDamage", MageBalance.MISSILE_DAMAGE);
                    duration = ticks("missileIntervalTicks", MageBalance.MISSILE_INTERVAL_TICKS);
                    limit = integer("missileCount", MageBalance.MISSILE_COUNT);
                }
                case WIND_CUTTER -> {
                    damage[0] = value("windCutterDamage", MageBalance.WIND_CUTTER_DAMAGE);
                    radius = value("windCutterWidth", MageBalance.WIND_CUTTER_WIDTH);
                    limit = integer("windCutterMaxTargets", MageBalance.WIND_CUTTER_MAX_TARGETS);
                }
                case MANA_BOMB -> {
                    damage[0] = value("manaBombDamage", MageBalance.MANA_BOMB_DAMAGE);
                    radius = value("manaBombRadius", MageBalance.MANA_BOMB_RADIUS);
                    limit = integer("manaBombMaxTargets", MageBalance.MANA_BOMB_MAX_TARGETS);
                    duration = ticks("manaBombDelayTicks", MageBalance.MANA_BOMB_DELAY_TICKS);
                }
                case CHAIN_LIGHTNING -> {
                    for (int i = 0; i < damage.length; i++) {
                        damage[i] = value("chainDamage" + (i + 1), MageBalance.CHAIN_LIGHTNING_DAMAGE[i]);
                    }
                    radius = value("chainJumpRange", MageBalance.CHAIN_LIGHTNING_JUMP_RANGE);
                }
                case FROST_WAVE -> {
                    damage[0] = value("frostWaveDamage", MageBalance.FROST_WAVE_DAMAGE);
                    radius = value("frostWaveRadius", MageBalance.FROST_WAVE_RADIUS);
                    limit = integer("frostWaveMaxTargets", MageBalance.FROST_WAVE_MAX_TARGETS);
                    duration = ticks("frostWaveDurationTicks", MageBalance.FROST_WAVE_DURATION_TICKS);
                }
                case DIMENSIONAL_COLLAPSE -> {
                    damage[0] = value("collapseDamage", MageBalance.DIMENSIONAL_COLLAPSE_DAMAGE);
                    radius = value("collapseRadius", MageBalance.DIMENSIONAL_COLLAPSE_RADIUS);
                    duration = ticks("collapseDelayTicks", MageBalance.DIMENSIONAL_COLLAPSE_DELAY_TICKS);
                }
                case MAGIC_AMPLIFICATION, PROJECTILE_BARRIER -> { }
            }
        }
        match.mage(slot, MageTowers.predictionFor(type).orElse(null), new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), role, 0},
                {integer("manaCapacity", MageBalance.MANA_CAPACITY), MageBalance.coreBreakManaLossRatio(),
                        integer("prophecyReward", MageBalance.PROPHECY_REWARD)},
                {cost, cooldown, integer("manaRetryTicks", MageBalance.MANA_RETRY_TICKS)},
                {range, value("manaDamageBonusAtCapacity", MageBalance.MANA_DAMAGE_BONUS_AT_CAPACITY),
                        value("maxSpellDamageMultiplier", MageBalance.MAX_SPELL_DAMAGE_MULTIPLIER)},
                {value("amplificationBonus", MageBalance.AMPLIFICATION_BONUS), value("supportRadius", MageBalance.SUPPORT_RADIUS),
                        value("rangedBarrierReduction", MageBalance.RANGED_BARRIER_REDUCTION)},
                {integer("intermediateCasts", MageBalance.INTERMEDIATE_CASTS), integer("archmageCasts", MageBalance.ARCHMAGE_CASTS), prior},
                {value("intermediateDamageMultiplier", MageBalance.INTERMEDIATE_DAMAGE_MULTIPLIER),
                        value("archmageDamageMultiplier", MageBalance.ARCHMAGE_DAMAGE_MULTIPLIER), radius},
                {damage[0], damage[1], damage[2]},
                {damage[3], damage[4], damage[5]},
                {limit, duration, value("frostWaveSlow", MageBalance.FROST_WAVE_SLOW)},
                {cards.has(AUGMENT + "s") ? cards.parameter(AUGMENT + "s", "refundRatio", .2) : 0,
                        cards.has(AUGMENT + "g2") ? Math.max(1, (int) cards.parameter(AUGMENT + "g2", "castInterval", 3)) : 0,
                        cards.parameter(AUGMENT + "g2", "damageRatio", .6)},
                {(int) cards.parameter(AUGMENT + "p", "manaCost", 300),
                        cards.has(AUGMENT + "p") ? (int) cards.parameter(AUGMENT + "p", "maxTargets", 20) : 0, natural},
                {cards.parameter(AUGMENT + "g1", "productionMultiplier", 2), flood ? 1 : 0, 0}
        });
    }

    private static int integer(String key, int fallback) {
        return TowerBalanceRuntime.abilityInt(MageBalance.GLOBAL_ID, key, fallback);
    }

    private static int ticks(String key, int fallback) {
        return TowerBalanceRuntime.abilityTicks(MageBalance.GLOBAL_ID, key, fallback);
    }

    private static double value(String key, double fallback) {
        return TowerBalanceRuntime.ability(MageBalance.GLOBAL_ID, key, fallback);
    }
}
