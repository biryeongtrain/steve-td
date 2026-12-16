package kim.biryeong.semiontd.tower.gamble;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;

/** Input before a wave roll. The dedicated replay seed never touches a live entity's RNG. */
public final class GambleWave {
    private GambleWave() {}

    public static double[][] profile(Tower tower, int owner, long seed, List<GambleBet> purchases, int wager) {
        var type = tower.type();
        var gambler = tower instanceof GamblerTower t ? t : null;
        var table = tower instanceof PokerTableTower t ? t : null;
        int role = gambler != null ? 0 : table != null ? 3 : GambleTowers.isDice(type) ? 1 : 2;
        if (!GambleTowers.isGambleTower(type) || purchases.size() > 17 || !purchases.isEmpty() && gambler == null
                || wager != 0 && (table == null || !GamblePoker.validBet(wager) || table.hasBet())) {
            throw new IllegalArgumentException("Invalid Gamble wave input");
        }
        int form = GambleTowers.isKing(type) ? 1 : GambleTowers.isDarkKing(type) ? 2 : 0;
        long plan = 0;
        for (int i = purchases.size() - 1; i >= 0; i--) plan = (plan << 3) | (purchases.get(i).ordinal() + 1);
        var s = gambler == null ? GambleState.EMPTY : gambler.state();
        List<double[]> rows = new ArrayList<>();
        rows.add(new double[]{owner, role, form});
        rows.add(new double[]{(int) (seed >>> 32), (int) seed, plan});
        rows.add(new double[]{s.cumulativeScore(), s.totalBets(), s.has(GambleAbility.LOSS_INSURANCE) ? 1 : 0});
        rows.add(new double[]{s.maxHealthDelta(), s.damageDelta(), s.rangeDelta()});
        rows.add(new double[]{s.magicDamageDelta(), gambler == null ? 0 : gambler.jackpotCharges(),
                gambler == null ? 0 : GambleBalance.baseMagicDamage(type)});
        rows.add(new double[]{gambler == null ? 0 : gambler.splashRadius(), GambleBalance.splashDamageRatio(),
                GambleBalance.maxGambleScore()});
        if (gambler != null) addBets(rows, gambler);
        else if (table != null) addTable(rows, table, wager);
        else addSupport(rows, tower);
        return rows.toArray(double[][]::new);
    }

    private static void addBets(List<double[]> rows, GamblerTower tower) {
        var cards = tower.augmentSnapshot();
        boolean reverse = cards.has("job_gamble_g2");
        boolean jackpot = cards.has("job_gamble_p");
        rows.add(new double[]{GambleBalance.statDelta(GambleStat.MAX_HEALTH, 1),
                GambleBalance.statDelta(GambleStat.DAMAGE, 1), GambleBalance.statDelta(GambleStat.RANGE, 1)});
        rows.add(new double[]{GambleBalance.oddEvenWinScore(), GambleBalance.oddEvenLossScore(),
                GambleBalance.twoDiceCompoundMinSum()});
        rows.add(new double[]{GambleBalance.abilityRewardChance(), GambleBalance.lossInsuranceReduction(),
                reverse ? cards.parameter("job_gamble_g2", "statReversalChance", .2) : -1});
        rows.add(new double[]{reverse ? cards.parameter("job_gamble_g2", "failureScoreMultiplier", 2) : 1,
                jackpot ? (int) cards.parameter("job_gamble_p", "maxAttempts", 3) : 0,
                (int) cards.parameter("job_gamble_p", "maxCharges", 3)});
        rows.add(new double[]{cards.parameter("job_gamble_p", "allFailedScoreLoss", 3),
                cards.parameter("job_gamble_p", "jackpotDamageRatio", 6), cards.parameter("job_gamble_p", "jackpotRadius", 3)});
        rows.add(new double[]{jackpot ? (int) cards.parameter("job_gamble_p", "maxTargets", 12) : 0,
                GambleBalance.kingPromotionScore(), -GambleBalance.darkKingPromotionScore()});
        for (int sum = 2; sum < 11; sum += 3) {
            rows.add(new double[]{GambleBalance.twoDiceScore(sum), GambleBalance.twoDiceScore(sum + 1),
                    GambleBalance.twoDiceScore(sum + 2)});
        }
        rows.add(new double[]{GambleBalance.twoDiceScore(11), GambleBalance.twoDiceScore(12),
                TowerBalanceRuntime.ability(GambleBalance.GLOBAL_ID, "slotDifferentScore", GambleSlots.DIFFERENT_SCORE)});
        for (boolean triple : new boolean[]{false, true}) {
            for (int offset : new int[]{0, 3}) {
                double[] row = new double[3];
                for (int i = 0; i < row.length; i++) {
                    var symbol = GambleSlots.Symbol.values()[offset + i];
                    row[i] = TowerBalanceRuntime.ability(GambleBalance.GLOBAL_ID,
                            triple ? symbol.tripleKey() : symbol.pairKey(),
                            triple ? symbol.defaultTripleScore() : symbol.defaultPairScore());
                }
                rows.add(row);
            }
        }
        for (var royal : List.of(GambleTowers.KING, GambleTowers.DARK_KING)) {
            var type = TowerBalanceRuntime.resolve(royal);
            rows.add(new double[]{type.maxHealth(), type.damage(), GambleBalance.baseMagicDamage(type)});
            rows.add(new double[]{type.range(), type.attackIntervalTicks(), GambleBalance.gamblerSplashRadius(type)});
        }
        rows.add(new double[3]);
        rows.add(new double[]{0, tower.permanentFlatDamageBonus(), 0});
    }

    private static void addSupport(List<double[]> rows, Tower tower) {
        var type = tower.type();
        var cards = tower.augmentSnapshot();
        rows.add(new double[]{GambleBalance.minimumRoll(type), cards.has("job_gamble_g1") ? 1 : 0,
                cards.has("job_gamble_s") ? cards.parameter("job_gamble_s", "oppositeEffectRatio", .5) : 0});
        var stats = GambleSupportStat.values();
        rows.add(new double[]{GambleBalance.supportPowerMultiplier(type), GambleBalance.supportUnit(stats[0], true),
                GambleBalance.supportUnit(stats[1], true)});
        rows.add(new double[]{GambleBalance.supportUnit(stats[2], true), GambleBalance.supportUnit(stats[3], true),
                GambleBalance.supportUnit(stats[0], false)});
        rows.add(new double[]{GambleBalance.supportUnit(stats[1], false), GambleBalance.supportUnit(stats[2], false),
                GambleBalance.supportUnit(stats[3], false)});
        rows.add(new double[]{value(type, "slotBaseDamage"), value(type, "slotBaseHealth"), value(type, "slotBaseRegeneration")});
        rows.add(new double[]{GambleBalance.spectatorJackpotDiamondReward(type), GambleBalance.maxSpectatorsPerGambler(),
                GambleSpectatorRewards.hasActiveEconomy(tower.ownerPlayer()) ? 1 : 0});
    }

    private static void addTable(List<double[]> rows, PokerTableTower table, int wager) {
        var type = table.type();
        rows.add(new double[]{wager, value(type, "healthScoreDivisor"), value(type, "normalMinHealthBonus")});
        rows.add(new double[]{value(type, "normalMaxHealthBonus"), value(type, "specialScoreThreshold"), value(type, "deathRadius")});
        rows.add(new double[]{value(type, "deathDamageRatio"), value(type, "upgradedDeathDamageRatio"), value(type, "debuffReduction")});
        int mask = 0;
        for (var debuff : table.deathDebuffs()) mask |= 1 << debuff.ordinal();
        rows.add(new double[]{value(type, "debuffDurationTicks"), mask, table.effectBaseMaxHealth() - type.maxHealth()});
        rows.add(new double[]{table.hasBet() ? 1 : 0, 0, 0});
    }

    private static double value(TowerType type, String key) {
        return TowerBalanceRuntime.ability(type.id(), key);
    }
}
