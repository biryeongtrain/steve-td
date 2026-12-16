package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.List;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;

/** Ace is low for scoring, but both ace straights invalidate the window. */
record QueenLowHand(int highest, double bonus, String label) {
    static final QueenLowHand INCOMPLETE = new QueenLowHand(0, 0, "가로로 다섯 장 필요");
    private static final int BROADWAY = (1 << 1) | (15 << 10);

    static QueenLowHand evaluate(List<QueenCard> cards, List<Boolean> jokers) {
        if (cards.size() != 5 || jokers.size() != 5) return INCOMPLETE;
        int ranks = 0;
        int wild = 0;
        boolean flush = true;
        for (int i = 0; i < 5; i++) {
            QueenCard card = cards.get(i);
            flush &= card.suit() == cards.getFirst().suit();
            if (jokers.get(i)) {
                wild++;
                continue;
            }
            int rank = 1 << card.rank();
            if ((ranks & rank) != 0) return new QueenLowHand(0, 0, card.rankLabel() + " 중복");
            ranks |= rank;
        }
        if (flush) return new QueenLowHand(0, 0, "모두 " + cards.getFirst().suit().displayName());
        int mask = ranks;
        int count = wild;
        int highest = CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.QUEEN_LOW, () -> lowestHighCard(mask, count, 1), mask, count)
                : lowestHighCard(mask, count, 1);
        if (highest > 13) return new QueenLowHand(0, 0, "연속된 숫자");
        double bonus = TowerBalanceRuntime.ability(QueenBalance.ADV_ID, "low" + highest);
        if (wild > 0) bonus = Math.min(bonus, TowerBalanceRuntime.ability(QueenBalance.ADV_ID, "jokerBonusCap"));
        return new QueenLowHand(highest, bonus, "가장 큰 숫자 " + highest + (wild > 0 ? " · 조커 포함" : ""));
    }

    // Only combinations of missing ranks matter. No joker mutates its card or suit.
    private static int lowestHighCard(int ranks, int wild, int next) {
        if (wild == 0) {
            int high = 31 - Integer.numberOfLeadingZeros(ranks);
            return high - Integer.numberOfTrailingZeros(ranks) == 4 || ranks == BROADWAY ? 14 : high;
        }
        int best = 14;
        for (int rank = next; rank < best; rank++) {
            int bit = 1 << rank;
            if ((ranks & bit) == 0) {
                best = Math.min(best, lowestHighCard(ranks | bit, wild - 1, rank + 1));
            }
        }
        return best;
    }
}
