package kim.biryeong.semiontd.tower.fantasy;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 판타지 빌더 문구의 색. 시기 이름은 어디에 쓰이든 여기서 같은 색으로 칠합니다. */
public final class FantasyText {
    /** 생산량("여명 * 5"), "암흑기 수치", "여명의 뿔"은 한 덩어리로 칠합니다. */
    private static final Pattern PERIOD = Pattern.compile(
            "(여명|황혼|황금|암흑)의 뿔|\\[?(여명|황혼|황금기|암흑기)(?:]| \\* \\{[^}]+}|(?<=암흑기) 수치(?: [0-9]+ / [0-9]+)?)?");

    private FantasyText() {
    }

    public static String paint(String text) {
        Matcher matcher = PERIOD.matcher(text);
        StringBuilder painted = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(painted, Matcher.quoteReplacement(period(matcher).paint(matcher.group())));
        }
        return matcher.appendTail(painted).toString();
    }

    private static FantasyPeriod period(Matcher matcher) {
        String name = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        for (FantasyPeriod period : FantasyPeriod.values()) {
            if (period.displayName().startsWith(name)) {
                return period;
            }
        }
        throw new IllegalArgumentException(name);
    }

    static String output(String text) {
        return "<aqua>■생산 : " + paint(text) + "</aqua>";
    }

    /** 효과가 아닌 제약. */
    static String note(String text) {
        return "<gray>" + paint(text) + "</gray>";
    }

    static String effect(String text) {
        return "<green>" + paint(text) + "</green>";
    }

    static String dawn(String text) {
        return effect("[여명] " + text);
    }

    static String dusk(String text) {
        return effect("[황혼] " + text);
    }

    static String golden(String text) {
        return effect("[황금기] " + text);
    }

    static String dark(String text) {
        return effect("[암흑기] " + text);
    }
}
