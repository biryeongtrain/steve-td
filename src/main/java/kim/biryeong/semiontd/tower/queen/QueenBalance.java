package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;

public final class QueenBalance {
    public static final String GLOBAL_ID = "queen_global";

    public static final String ADV_ID = "adv_queen_global";

    private QueenBalance() {}

    public static Rules rules(TowerType type) {
        return AdvTowers.belongsTo(type, AdvTowers.Family.QUEEN) ? Rules.ADV : Rules.NORMAL;
    }

    public static double handBonus(PokerHand hand) {
        return Rules.NORMAL.ability("hand." + hand.name().toLowerCase(), hand.defaultBonus());
    }

    // Preserve existing callers of the standard builder's public balance API.
    public static double shrinkFactorPerPoint() {return Rules.NORMAL.shrinkFactorPerPoint();}
    public static double minimumStatScale() {return Rules.NORMAL.minimumStatScale();}
    public static double minimumVisualScale() {return Rules.NORMAL.minimumVisualScale();}
    public static double queenShrinkPoints() {return Rules.NORMAL.queenShrinkPoints();}
    public static double cardShrinkPoints() {return Rules.NORMAL.cardShrinkPoints();}
    public static double cardDeathShrinkPoints() {return Rules.NORMAL.cardDeathShrinkPoints();}
    public static double cardDeathRadius() {return Rules.NORMAL.cardDeathRadius();}
    public static int heartHealIntervalTicks() {return Rules.NORMAL.heartHealIntervalTicks();}
    public static double heartHealAmount() {return Rules.NORMAL.heartHealAmount();}
    public static double heartHealRadius() {return Rules.NORMAL.heartHealRadius();}
    public static double clubDamageReduction() {return Rules.NORMAL.clubDamageReduction();}
    public static double pokerDamageReductionCap() {return Rules.NORMAL.pokerDamageReductionCap();}
    public static double cardSplashRadius() {return Rules.NORMAL.cardSplashRadius();}
    public static int cardSplashExtraTargets() {return Rules.NORMAL.cardSplashExtraTargets();}
    public static double spadeRadius() {return Rules.NORMAL.spadeRadius();}
    public static int spadeExtraTargets() {return Rules.NORMAL.spadeExtraTargets();}
    public static int giantChargeTicks() {return Rules.NORMAL.giantChargeTicks();}
    public static double giantAccelerationRadius() {return Rules.NORMAL.giantAccelerationRadius();}
    public static int giantAccelerationMemoryTicks() {return Rules.NORMAL.giantAccelerationMemoryTicks();}
    public static double giantExecutionVisualShrink() {return Rules.NORMAL.giantExecutionVisualShrink();}
    public static double giantInitialExecutionHealth() {return Rules.NORMAL.giantInitialExecutionHealth();}
    public static double giantExecutionGrowthRatio() {return Rules.NORMAL.giantExecutionGrowthRatio();}
    public static double giantGrowthTargetCapMultiplier() {return Rules.NORMAL.giantGrowthTargetCapMultiplier();}
    public static double queenMaxHealthPerRound() {return Rules.NORMAL.queenMaxHealthPerRound();}
    public static double queenPokerHealthBonusCap() {return Rules.NORMAL.queenPokerHealthBonusCap();}
    public static double cardPokerFlatHealthBonusCap() {return Rules.NORMAL.cardPokerFlatHealthBonusCap();}
    public static double giantContactRadius() {return Rules.NORMAL.giantContactRadius();}
    public static double giantSpeed() {return Rules.NORMAL.giantSpeed();}
    public static double giantSlow() {return Rules.NORMAL.giantSlow();}
    public static int giantSlowTicks() {return Rules.NORMAL.giantSlowTicks();}
    public static int rangeVfxIntervalTicks() {return Rules.NORMAL.rangeVfxIntervalTicks();}
    public static double cardMaxHealth(QueenCard.Suit suit) {return Rules.NORMAL.cardMaxHealth(suit);}
    public static double cardRange(QueenCard.Suit suit) {return Rules.NORMAL.cardRange(suit);}
    public static int cardInterval(QueenCard.Suit suit) {return Rules.NORMAL.cardInterval(suit);}
    public static int cardAggro(QueenCard.Suit suit) {return Rules.NORMAL.cardAggro(suit);}

    public enum Rules {
        NORMAL(GLOBAL_ID), ADV(ADV_ID);

        private final String id;

        Rules(String id) {this.id = id;}

        public double shrinkFactorPerPoint() {return ability("shrinkFactorPerPoint", 0.98);}
        public double minimumStatScale() {return ability("minimumStatScale", 0.20);}
        public double minimumVisualScale() {return ability("minimumVisualScale", 0.50);}
        public double queenShrinkPoints() {return ability("queenShrinkPoints", 7.0);}
        public double cardShrinkPoints() {return ability("cardShrinkPoints", 0.75);}
        public double cardDeathShrinkPoints() {return ability("cardDeathShrinkPoints", 1.5);}
        public double cardDeathRadius() {return ability("cardDeathRadius", 3.0);}
        public int heartHealIntervalTicks() {return abilityInt("heartHealIntervalTicks", 60);}
        public double heartHealAmount() {return ability("heartHealAmount", 12.0);}
        public double heartHealRadius() {return ability("heartHealRadius", 5.0);}
        public double clubDamageReduction() {return ability("clubDamageReduction", 0.15);}
        public double pokerDamageReductionCap() {return ability("pokerDamageReductionCap", 0.40);}
        public double cardSplashRadius() {return ability("cardSplashRadius", 2.0);}
        public int cardSplashExtraTargets() {return abilityInt("cardSplashExtraTargets", 5);}
        public double spadeRadius() {return ability("spadeRadius", 2.5);}
        public int spadeExtraTargets() {return abilityInt("spadeExtraTargets", 5);}
        public int giantChargeTicks() {return abilityInt("giantChargeTicks", 400);}
        public double giantAccelerationRadius() {return ability("giantAccelerationRadius", 6.0);}
        public int giantAccelerationMemoryTicks() {return abilityInt("giantAccelerationMemoryTicks", 40);}
        public double giantExecutionVisualShrink() {return ability("giantExecutionVisualShrink", 0.20);}
        public double giantInitialExecutionHealth() {return ability("giantInitialExecutionHealth", 5.0);}
        public double giantExecutionGrowthRatio() {return ability("giantExecutionGrowthRatio", 0.05);}
        public double giantGrowthTargetCapMultiplier() {return ability("giantGrowthTargetCapMultiplier", 2.0);}
        public double queenMaxHealthPerRound() {return ability("queenMaxHealthPerRound", 8.0);}
        public double queenPokerHealthBonusCap() {return ability("queenPokerHealthBonusCap", 3.0);}
        public double cardPokerFlatHealthBonusCap() {return ability("cardPokerFlatHealthBonusCap", 300.0);}
        public double giantContactRadius() {return ability("giantContactRadius", 4.0);}
        public double giantSpeed() {return ability("giantSpeed", 0.65);}
        public double giantSlow() {return ability("giantSlow", 0.55);}
        public int giantSlowTicks() {return abilityInt("giantSlowTicks", 40);}
        public int rangeVfxIntervalTicks() {return abilityInt("rangeVfxIntervalTicks", 80);}
        public double cardMaxHealth(QueenCard.Suit suit) {return ability("card." + key(suit) + ".maxHealth", switch (suit) {case HEART -> 60; case DIAMOND -> 45; case CLUB -> 125; case SPADE -> 75;});}
        public double cardRange(QueenCard.Suit suit) {return ability("card." + key(suit) + ".range", switch (suit) {case HEART -> 6; case DIAMOND -> 8; case CLUB -> 2.5; case SPADE -> 3;});}
        public int cardInterval(QueenCard.Suit suit) {return abilityInt("card." + key(suit) + ".intervalTicks", switch (suit) {case HEART -> 20; case DIAMOND -> 10; case CLUB -> 24; case SPADE -> 18;});}
        public int cardAggro(QueenCard.Suit suit) {
            return abilityInt("card." + key(suit) + ".aggro", switch (suit) {
                case HEART -> 55;
                case DIAMOND -> 45;
                case CLUB -> 110;
                case SPADE -> 80;
            });
        }

        private String key(QueenCard.Suit suit) {return suit.name().toLowerCase();}

        private double ability(String key, double fallback) {
            return this == ADV ? TowerBalanceRuntime.ability(id, key) : TowerBalanceRuntime.ability(id, key, fallback);
        }

        private int abilityInt(String key, int fallback) {
            return this == ADV ? TowerBalanceRuntime.abilityInt(id, key) : TowerBalanceRuntime.abilityInt(id, key, fallback);
        }
    }
}
