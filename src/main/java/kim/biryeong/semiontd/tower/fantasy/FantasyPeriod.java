package kim.biryeong.semiontd.tower.fantasy;

/** 판타지 빌더의 시기. 다음 라운드 전투에서 어떤 효과가 켜지는지를 정합니다. */
public enum FantasyPeriod {
    NONE("시기 없음", "gray", false, false),
    DAWN("여명", "yellow", true, false),
    DUSK("황혼", "light_purple", false, true),
    GOLDEN("황금기", "gold", true, true),
    DARK("암흑기", "red", false, false);

    private final String displayName;
    private final String color;
    private final boolean dawnActive;
    private final boolean duskActive;

    FantasyPeriod(String displayName, String color, boolean dawnActive, boolean duskActive) {
        this.displayName = displayName;
        this.color = color;
        this.dawnActive = dawnActive;
        this.duskActive = duskActive;
    }

    public String displayName() {
        return displayName;
    }

    public String markup() {
        return paint(displayName);
    }

    String paint(String text) {
        return "<" + color + ">" + text + "</" + color + ">";
    }

    public boolean dawnActive() {
        return dawnActive;
    }

    public boolean duskActive() {
        return duskActive;
    }

    public double maxHealthMultiplier() {
        return switch (this) {
            case GOLDEN -> 1.0 + FantasyBalance.goldenMaxHealthBonus();
            case DARK -> 1.0 - FantasyBalance.darkMaxHealthPenalty();
            default -> 1.0;
        };
    }

    public double damageMultiplier() {
        return this == DARK ? 1.0 - FantasyBalance.darkDamagePenalty() : 1.0;
    }
}
