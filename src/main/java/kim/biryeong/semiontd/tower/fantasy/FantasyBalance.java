package kim.biryeong.semiontd.tower.fantasy;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;

/** {@code fantasy_global}과 타워별 능력값 조회. */
public final class FantasyBalance {
    public static final String CONFIG_ID = "fantasy_global";

    public static final int DARK_THRESHOLD = 3000;
    public static final double GOLDEN_MAX_HEALTH_BONUS = 0.10;
    public static final double DARK_MAX_HEALTH_PENALTY = 0.15;
    public static final double DARK_DAMAGE_PENALTY = 0.10;

    private FantasyBalance() {
    }

    public static int darkThreshold() {
        return Math.max(1, TowerBalanceRuntime.abilityInt(CONFIG_ID, "darkThreshold", DARK_THRESHOLD));
    }

    public static double goldenMaxHealthBonus() {
        return TowerBalanceRuntime.ability(CONFIG_ID, "goldenMaxHealthBonus", GOLDEN_MAX_HEALTH_BONUS);
    }

    public static double darkMaxHealthPenalty() {
        return TowerBalanceRuntime.ability(CONFIG_ID, "darkMaxHealthPenalty", DARK_MAX_HEALTH_PENALTY);
    }

    public static double darkDamagePenalty() {
        return TowerBalanceRuntime.ability(CONFIG_ID, "darkDamagePenalty", DARK_DAMAGE_PENALTY);
    }

    public static int dawnProduction(String towerId) {
        return TowerBalanceRuntime.abilityInt(towerId, "dawnProduction", 0);
    }

    public static int duskProduction(String towerId) {
        return TowerBalanceRuntime.abilityInt(towerId, "duskProduction", 0);
    }

    public static double healthBonus(String towerId, int producers) {
        return value(towerId, "dawnHealth") + value(towerId, "dawnHealthPerTower") * producers;
    }

    public static double damageBonus(String towerId, int producers) {
        return value(towerId, "duskDamage") + value(towerId, "duskDamagePerTower") * producers;
    }

    public static double damageReduction(String towerId, int producers) {
        return scaled(towerId, "dawnDamageReduction", producers);
    }

    public static double splashRatio(String towerId, int producers) {
        return scaled(towerId, "duskSplashRatio", producers);
    }

    public static double splashRadius(String towerId) {
        return value(towerId, "duskSplashRadius");
    }

    /** 기본값에 타워당 증가량을 더합니다. {@code Cap}은 증가분만 제한합니다. */
    private static double scaled(String towerId, String key, int producers) {
        double growth = Math.min(value(towerId, key + "Cap"), value(towerId, key + "PerTower") * producers);
        return Math.min(1.0, value(towerId, key) + growth);
    }

    private static double value(String towerId, String key) {
        return Math.max(0.0, TowerBalanceRuntime.ability(towerId, key, 0.0));
    }
}
