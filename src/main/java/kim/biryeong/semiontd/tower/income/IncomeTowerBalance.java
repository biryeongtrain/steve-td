package kim.biryeong.semiontd.tower.income;

import java.util.List;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.summon.SummonBalancePolicy;
import kim.biryeong.semiontd.tower.demonlord.DemonLordTowers;

/**
 * 인컴 타워 수치.
 *
 * <p>인컴 타워는 침공군 유닛 하나를 레인에 세워 두는 설비입니다. 설치·레벨업에 에메랄드를 내고,
 * 가진 동안 레벨만큼 라운드 인컴을 올리며, 준비 시간이 끝날 때마다 그 유닛을 적 레인으로 한 마리씩
 * 보냅니다. 유닛 기본 능력치와 설치 비용·레벨당 인컴은 {@code summons.json}의 같은 id 항목에서 읽습니다.
 */
public final class IncomeTowerBalance {
    /** 인컴 타워로 세울 수 있는 유닛. 창에 이 순서로 나옵니다. */
    public static final List<String> UNIT_IDS = List.of(
            "goblin_scout",
            "elf_assassin",
            "dark_priest",
            "dwarf_gunner",
            "troll_javelineer",
            "orc_warrior",
            "necromancer",
            "creaking",
            "siege_golem",
            "legion_commander",
            "ogre_champion"
    );

    public static final String TOWER_ID_PREFIX = "income_";
    public static final int MAX_LEVEL = 5;
    /** 1레벨 유닛의 체력·공격력 배율입니다. */
    public static final double BASE_STAT_MULTIPLIER = 0.85;
    /** 레벨마다 1레벨 배율에 이 비율만큼 더해집니다. */
    public static final double STAT_BONUS_PER_LEVEL = 0.35;
    /** 적 레인 파견의 기본값은 아군 호위와 같습니다(1레벨 85%, 5레벨 204%). 설정에서 따로 바꿀 수 있습니다. */
    public static final double DEFAULT_ENEMY_DISPATCH_STAT_RATIO = BASE_STAT_MULTIPLIER;
    public static final double DEFAULT_ENEMY_DISPATCH_RATIO_PER_LEVEL = 0.2975;
    /** 판매 시 낸 에메랄드 중 돌려받는 비율. */
    public static final double SELL_REFUND_RATE = 0.50;

    private IncomeTowerBalance() {
    }

    public static boolean isUnit(String summonId) {
        return UNIT_IDS.contains(summonId);
    }

    public static String towerId(String summonId) {
        return TOWER_ID_PREFIX + summonId;
    }

    /**
     * 인컴 타워가 차지하는 타워 수(인구)의 기본값. 비싼 유닛일수록 많이 차지해, 가장 비싼 유닛을 한도만큼
     * 깔아 버리는 도배를 막습니다(T1·T2 1, T3·T4 2, T5 3). 실제 값은 {@code tower_balance.json}의
     * {@code income_<유닛>.towerSlotCost}입니다.
     */
    public static final java.util.Map<String, Integer> DEFAULT_SLOT_COSTS = java.util.Map.ofEntries(
            java.util.Map.entry("goblin_scout", 1),
            java.util.Map.entry("elf_assassin", 1),
            java.util.Map.entry("dark_priest", 1),
            java.util.Map.entry("dwarf_gunner", 2),
            java.util.Map.entry("troll_javelineer", 2),
            java.util.Map.entry("orc_warrior", 2),
            java.util.Map.entry("necromancer", 2),
            java.util.Map.entry("creaking", 2),
            java.util.Map.entry("siege_golem", 2),
            java.util.Map.entry("legion_commander", 3),
            java.util.Map.entry("ogre_champion", 3)
    );

    /** 현재 레벨에서 다음 레벨로 올리는 비용. 1→2는 설치비, 이후 레벨마다 설치비의 절반씩 비싸집니다. */
    public static long upgradeCost(long buildCost, int currentLevel) {
        return Math.round(Math.max(0, buildCost) * 0.5 * (Math.max(1, currentLevel) + 1));
    }

    /** 그 레벨의 타워가 올려 두는 라운드 인컴. */
    public static long incomeAt(long incomePerLevel, int level) {
        return Math.max(0, incomePerLevel) * Math.max(1, level);
    }

    public static double statMultiplier(int level) {
        return BASE_STAT_MULTIPLIER * (1.0 + STAT_BONUS_PER_LEVEL * (Math.max(1, level) - 1));
    }

    /** 라운드 성장 후 능력치에 대한 파견 비율입니다. 호위의 레벨 보정과 중첩하지 않습니다. */
    public static double enemyDispatchRatio(int level) {
        double base = TowerBalanceRuntime.ability(DemonLordTowers.GLOBAL_CONFIG_ID,
                "enemyDispatchStatRatio", DEFAULT_ENEMY_DISPATCH_STAT_RATIO);
        double perLevel = TowerBalanceRuntime.ability(DemonLordTowers.GLOBAL_CONFIG_ID,
                "enemyDispatchRatioPerLevel", DEFAULT_ENEMY_DISPATCH_RATIO_PER_LEVEL);
        return base + perLevel * (Math.clamp(level, 1, MAX_LEVEL) - 1);
    }

    public static RoundScale dispatchScale(RoundScale round, int level, boolean enemyLane) {
        double multiplier = enemyLane ? enemyDispatchRatio(level) : statMultiplier(level);
        return new RoundScale(round.health() * multiplier, round.attackDamage() * multiplier);
    }

    public static long sellRefund(long paidEmerald) {
        return Math.round(Math.max(0, paidEmerald) * SELL_REFUND_RATE);
    }

    /** 일반 소환 몹과 같은 라운드 성장 배율입니다. */
    public static RoundScale roundScale(int round) {
        int current = Math.max(1, round);
        return new RoundScale(SummonBalancePolicy.summonHealthMultiplier(current),
                SummonBalancePolicy.summonAttackDamageMultiplier(current));
    }

    public record RoundScale(double health, double attackDamage) {
        public static final RoundScale NONE = new RoundScale(1.0, 1.0);
    }
}
