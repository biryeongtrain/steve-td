package kim.biryeong.semiontd.trait;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.Objects;
import kim.biryeong.semiontd.config.TraitBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.end.EndTowers;
import kim.biryeong.semiontd.tower.warlock.WarlockTowers;
import net.minecraft.resources.Identifier;

public final class TraitEffects {
    private static final double BASE_WAVE_STARTED_SELL_REFUND_RATE = 0.50;

    private TraitEffects() {
    }

    public static double effectScale(TraitLoadout loadout, Identifier traitId) {
        if (loadout == null || traitId == null) {
            return 0.0;
        }
        if (CombatRuntime.enabled()) {
            return CombatRuntime.decide(CombatRule.TRAIT_SLOT, () -> javaScale(loadout, traitId),
                    traitId.equals(loadout.primaryTraitId()) ? 1 : 0, traitId.equals(loadout.secondaryTraitId()) ? 1 : 0,
                    TraitSlot.PRIMARY.effectScale(), TraitSlot.SECONDARY.effectScale());
        }
        return javaScale(loadout, traitId);
    }

    private static double javaScale(TraitLoadout loadout, Identifier traitId) {
        double scale = 0.0;
        if (traitId.equals(loadout.primaryTraitId())) {
            scale += TraitSlot.PRIMARY.effectScale();
        }
        if (traitId.equals(loadout.secondaryTraitId())) {
            scale += TraitSlot.SECONDARY.effectScale();
        }
        return scale;
    }

    public static long startingMineralBonus(TraitLoadout loadout) {
        double flat = value(BuiltInTraits.MOBILIZATION_GRANT_ID, "startingDiamond");
        return reward(flat, 0, 0, effectScale(loadout, BuiltInTraits.MOBILIZATION_GRANT_ID), false);
    }

    public static long cleanLaneBonus(TraitLoadout loadout, long income) {
        return reward(0, income, value(BuiltInTraits.CLEAN_LANE_BONUS_ID, "incomeRatio"),
                effectScale(loadout, BuiltInTraits.CLEAN_LANE_BONUS_ID), false);
    }

    public static double incomeAttackDamageMultiplier(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.BERSERK_SUMMONS_ID, "attackDamageBonus", 1.0, 1.0);
    }

    public static double incomeAttackSpeedMultiplier(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.BERSERK_SUMMONS_ID, "attackSpeedBonus", 1.0, 1.0);
    }

    public static double sellRefundRate(TraitLoadout loadout, boolean waveStartedAfterPlacement) {
        if (!waveStartedAfterPlacement) {
            return 1.0;
        }
        double scale = effectScale(loadout, BuiltInTraits.RAPID_DEPLOYMENT_ID);
        return scaledSellRefundRate(scale);
    }

    public static double openingAttackSpeedBonus(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.OPENING_SALVO_ID, "attackSpeedBonus", 0.0, 1.0);
    }

    public static int towerLimitBonus(TraitLoadout loadout) {
        return rounded(value(BuiltInTraits.SUPPLY_DEPOT_ID, "towerLimitBonus"),
                effectScale(loadout, BuiltInTraits.SUPPLY_DEPOT_ID), 0);
    }

    public static double transcendenceDamageBonus(TraitLoadout loadout) {
        double bonus = value(BuiltInTraits.TRANSCENDENCE_ID, "damageBonus");
        double scale = effectScale(loadout, BuiltInTraits.TRANSCENDENCE_ID);
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.TRANSCENDENCE, () -> Math.max(0.0, bonus * scale), bonus, scale)
                : Math.max(0.0, bonus * scale);
    }

    public static int transcendenceActivationDelayTicks() {
        return rounded(value(BuiltInTraits.TRANSCENDENCE_ID, "activationDelaySeconds"), 20.0, 0);
    }

    public static int openingAttackSpeedDurationTicks() {
        return rounded(openingAttackSpeedDurationSeconds(), 20.0, 0);
    }

    public static double towerMaxHealthBonus(TraitLoadout loadout, Tower tower) {
        boolean isCoreTower = tower != null && (WarlockTowers.isWarlockCore(tower.type()) || EndTowers.isBaseEndTower(tower.type()));

        double scale = effectScale(loadout, BuiltInTraits.FORTITUDE_ID);
        double core = value(BuiltInTraits.FORTITUDE_ID, "CoreMaxHealthBonus");
        double normal = value(BuiltInTraits.FORTITUDE_ID, "maxHealthBonus");
        if (!CombatRuntime.enabled()) return (isCoreTower ? core : normal) * scale;
        return CombatRuntime.decide(CombatRule.FORTITUDE, () -> (isCoreTower ? core : normal) * scale,
                isCoreTower ? 1 : 0, core, scale, normal);
    }

    public static double targetDamageBonus(TraitLoadout loadout, Monster target) {
        if (target == null) {
            return 0.0;
        }
        return target.senderTeam().isPresent()
                ? incomeTargetDamageBonus(loadout)
                : waveTargetDamageBonus(loadout);
    }

    public static double incomeTargetDamageBonus(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.INTERCEPTION_DOCTRINE_ID, "damageBonus", 0.0, 1.0);
    }

    public static double waveTargetDamageBonus(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.WAVEBREAKER_DOCTRINE_ID, "damageBonus", 0.0, 1.0);
    }

    public static double doubleEdgedOutgoingDamageBonus(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.DOUBLE_EDGED_SWORD_ID, "outgoingDamageBonus", 0.0, 1.0);
    }

    public static double doubleEdgedIncomingDamageBonus(TraitLoadout loadout) {
        return modifier(loadout, BuiltInTraits.DOUBLE_EDGED_SWORD_ID, "incomingDamageBonus", 0.0, 1.0);
    }

    public static int weeklyHolidayPayIntervalTicks() {
        return rounded(value(BuiltInTraits.WEEKLY_HOLIDAY_PAY_ID, "intervalSeconds"), 20.0, 1);
    }

    public static boolean weeklyHolidayPayDue(long activeMatchTicks) {
        return activeMatchTicks > 0L
                && activeMatchTicks % weeklyHolidayPayIntervalTicks() == 0L;
    }

    public static long weeklyHolidayPay(TraitLoadout loadout, long income) {
        double scale = effectScale(loadout, BuiltInTraits.WEEKLY_HOLIDAY_PAY_ID);
        return reward(value(BuiltInTraits.WEEKLY_HOLIDAY_PAY_ID, "flatDiamond"), income,
                value(BuiltInTraits.WEEKLY_HOLIDAY_PAY_ID, "incomeRatio"), scale, true);
    }

    public static int performanceBonusFirstRound() {
        return rounded(value(BuiltInTraits.PERFORMANCE_BONUS_ID, "firstPayoutRound"), 1.0, 1);
    }

    public static long performanceBonus(TraitLoadout loadout, long teamIncome, int round) {
        if (round < performanceBonusFirstRound()) {
            return 0L;
        }
        return reward(0, teamIncome, value(BuiltInTraits.PERFORMANCE_BONUS_ID, "teamIncomeRatio"),
                effectScale(loadout, BuiltInTraits.PERFORMANCE_BONUS_ID), true);
    }

    public static double conditionalTargetDamageBonus(
            TraitLoadout loadout,
            Monster target,
            boolean debuffed
    ) {
        if (target == null) {
            return 0.0;
        }
        if (CombatRuntime.enabled()) {
            double ruthless = value(BuiltInTraits.RUTHLESS_ID, "damageBonus");
            double ruthlessScale = effectScale(loadout, BuiltInTraits.RUTHLESS_ID);
            double threshold = value(BuiltInTraits.GIANT_SLAYER_ID, "currentHealthThreshold");
            double giant = value(BuiltInTraits.GIANT_SLAYER_ID, "damageBonus");
            double giantScale = effectScale(loadout, BuiltInTraits.GIANT_SLAYER_ID);
            double ratio = value(BuiltInTraits.FINISHING_BLOW_ID, "healthRatioThreshold");
            double finishing = value(BuiltInTraits.FINISHING_BLOW_ID, "damageBonus");
            double finishingScale = effectScale(loadout, BuiltInTraits.FINISHING_BLOW_ID);
            return CombatRuntime.decide(CombatRule.CONDITIONAL,
                    () -> conditionalBonus(loadout, target, debuffed), debuffed ? 1 : 0, ruthless,
                    ruthlessScale, target.health(), threshold, giant, giantScale, target.maxHealth(),
                    ratio, finishing, finishingScale);
        }
        return conditionalBonus(loadout, target, debuffed);
    }

    private static double conditionalBonus(TraitLoadout loadout, Monster target, boolean debuffed) {
        double bonus = debuffed
                ? value(BuiltInTraits.RUTHLESS_ID, "damageBonus")
                * effectScale(loadout, BuiltInTraits.RUTHLESS_ID)
                : 0.0;
        if (target.health() >= value(BuiltInTraits.GIANT_SLAYER_ID, "currentHealthThreshold")) {
            bonus += value(BuiltInTraits.GIANT_SLAYER_ID, "damageBonus")
                    * effectScale(loadout, BuiltInTraits.GIANT_SLAYER_ID);
        }
        double maxHealth = target.maxHealth();
        if (maxHealth > 0.0
                && target.health() / maxHealth <= value(BuiltInTraits.FINISHING_BLOW_ID, "healthRatioThreshold")) {
            bonus += value(BuiltInTraits.FINISHING_BLOW_ID, "damageBonus")
                    * effectScale(loadout, BuiltInTraits.FINISHING_BLOW_ID);
        }
        return Math.max(0.0, bonus);
    }

    public static double igniteDamagePerTick(TraitLoadout loadout, double attackDamage, int round) {
        double scale = effectScale(loadout, BuiltInTraits.IGNITE_ID);
        if (CombatRuntime.enabled()) {
            double flat = value(BuiltInTraits.IGNITE_ID, "flatDamagePerTick");
            double ratio = value(BuiltInTraits.IGNITE_ID, "attackDamageRatioPerRound");
            return CombatRuntime.decide(CombatRule.IGNITE, () -> Math.max(0.0, (flat + Math.max(0.0, attackDamage)
                    * Math.max(1, round) * ratio) * scale), flat, attackDamage, round, ratio, scale);
        }
        return Math.max(0.0, (
                value(BuiltInTraits.IGNITE_ID, "flatDamagePerTick")
                        + Math.max(0.0, attackDamage)
                        * Math.max(1, round)
                        * value(BuiltInTraits.IGNITE_ID, "attackDamageRatioPerRound")
        ) * scale);
    }

    public static int igniteDurationTicks() {
        return rounded(value(BuiltInTraits.IGNITE_ID, "durationSeconds"), 20.0, 1);
    }

    public static int igniteTickIntervalTicks() {
        return rounded(value(BuiltInTraits.IGNITE_ID, "tickIntervalSeconds"), 20.0, 1);
    }

    public static double sameTypeDamageBonus(TraitLoadout loadout, PlayerLane lane, Tower tower) {
        if (lane == null || tower == null) {
            return 0.0;
        }
        long sameTypeTowers = lane.towers().stream()
                .filter(candidate -> candidate.health() > 0.0)
                .filter(candidate -> Objects.equals(candidate.ownerPlayer(), tower.ownerPlayer()))
                .filter(candidate -> Objects.equals(candidate.type().id(), tower.type().id()))
                .count();
        return modifier(loadout, BuiltInTraits.STRENGTH_IN_NUMBERS_ID, "damageBonusPerTower", 0.0, sameTypeTowers);
    }

    public static double diversityDamageBonus(TraitLoadout loadout, PlayerLane lane, Tower tower) {
        if (lane == null || tower == null) {
            return 0.0;
        }
        long distinctTypes = lane.towers().stream()
                .filter(candidate -> candidate.health() > 0.0)
                .filter(candidate -> Objects.equals(candidate.ownerPlayer(), tower.ownerPlayer()))
                .map(candidate -> candidate.type().id())
                .distinct()
                .count();
        return modifier(loadout, BuiltInTraits.DIVERSITY_ID, "damageBonusPerType", 0.0, distinctTypes);
    }

    static double sellRefundRate(TraitSlot slot) {
        return scaledSellRefundRate(slot.effectScale());
    }

    static double openingAttackSpeedDurationSeconds() {
        return value(BuiltInTraits.OPENING_SALVO_ID, "durationSeconds");
    }

    private static double scaledSellRefundRate(double scale) {
        double configuredRate = value(BuiltInTraits.RAPID_DEPLOYMENT_ID, "refundRateAfterWave");
        double base = BASE_WAVE_STARTED_SELL_REFUND_RATE;
        if (!CombatRuntime.enabled()) return Math.clamp(base + (configuredRate - base) * scale, 0.0, 1.0);
        return CombatRuntime.decide(CombatRule.REFUND, () -> Math.clamp(base + (configuredRate - base) * scale, 0.0, 1.0),
                base, configuredRate, scale);
    }

    private static double modifier(TraitLoadout loadout, Identifier id, String key, double base, double count) {
        double ratio = value(id, key);
        double scale = effectScale(loadout, id);
        if (!CombatRuntime.enabled()) return base + count * ratio * scale;
        return CombatRuntime.decide(CombatRule.TRAIT_MODIFIER, () -> base + count * ratio * scale, base, count, ratio, scale);
    }

    private static int rounded(double value, double multiplier, int minimum) {
        if (!CombatRuntime.enabled()) return Math.max(minimum, (int) Math.round(value * multiplier));
        return (int) CombatRuntime.decide(CombatRule.TRAIT_TIMING,
                () -> Math.max(minimum, (int) Math.round(value * multiplier)), value, multiplier, minimum);
    }

    private static long reward(double flat, long income, double ratio, double scale, boolean clamp) {
        double raw = (flat + Math.max(0L, income) * ratio) * scale;
        if (raw < 0 && !clamp) return Math.round(raw);
        if (!CombatRuntime.enabled() || raw >= (1L << 53)) return Math.max(0L, Math.round(raw));
        return (long) CombatRuntime.decide(CombatRule.TRAIT_REWARD,
                () -> Math.max(0L, Math.round(raw)), flat, income, ratio, scale);
    }

    private static double value(Identifier traitId, String key) {
        return TraitBalanceRuntime.value(traitId, key);
    }
}
