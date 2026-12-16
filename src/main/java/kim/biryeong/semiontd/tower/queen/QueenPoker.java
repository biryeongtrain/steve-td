package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import net.minecraft.world.phys.Vec3;

public final class QueenPoker {
    private QueenPoker() {}

    static void snapshot(PlayerLane lane, UUID ownerPlayer) {
        List<QueenCardTower> cards = lane.towers().stream()
                .filter(QueenCardTower.class::isInstance).map(QueenCardTower.class::cast)
                .filter(card -> card.ownerPlayer().equals(ownerPlayer) && card.card().isPresent())
                .filter(card -> QueenTowers.isQueenTower(card.type()))
                .toList();
        Map<QueenCardTower, PokerHand> best = new HashMap<>();
        Map<QueenCardTower, QueenCard> jokerCards = new HashMap<>();
        cards.forEach(card -> best.put(card, PokerHand.HIGH_CARD));
        if (!cards.isEmpty()) {
            boolean pathMostlyX = pathMostlyX(lane);
            Map<RowKey, List<QueenCardTower>> rows = new HashMap<>();
            for (QueenCardTower card : cards) {
                GridPosition position = card.originalPosition();
                RowKey key = new RowKey(pathMostlyX ? position.x() : position.z(), position.y());
                rows.computeIfAbsent(key, ignored -> new ArrayList<>()).add(card);
            }
            double healthBonus = 0.0;
            for (List<QueenCardTower> row : rows.values()) {
                boolean jokerPresent = row.stream().anyMatch(QueenCardTower::isJoker);
                row.forEach(card -> card.applyJokerRowBonus(jokerPresent));
                healthBonus += evaluateRow(row, pathMostlyX, best, jokerCards);
            }
            QueenStates.state(ownerPlayer).addPokerHealthBonus(healthBonus);
        }
        jokerCards.forEach(QueenCardTower::assignCard);
        best.forEach(QueenCardTower::applyPokerSnapshot);
    }

    static void snapshotLow(PlayerLane lane, UUID owner, int round) {
        var best = lowScores(lane, owner, null);
        for (var tower : lane.towers()) {
            if (tower instanceof QueenCardTower card && isAdvCard(card, owner)) {
                card.applyLowSnapshot(best.getOrDefault(card.originalPosition(), QueenLowHand.INCOMPLETE));
            }
        }
        double maximum = best.values().stream().mapToDouble(QueenLowHand::bonus).max().orElse(0);
        QueenStates.state(owner).addLowHandBonus(round, maximum);
    }

    /** Preview uses the combat calculation without placing a tower, drawing a card or changing the queen. */
    public static String previewLow(PlayerLane lane, GridPosition position, QueenCard next) {
        QueenLowHand hand = lowScores(lane, lane.ownerPlayer(), new LowSlot(position, next, false))
                .getOrDefault(position, QueenLowHand.INCOMPLETE);
        return "이 자리에 놓으면 · " + hand.label() + " · +" + Math.round(hand.bonus() * 100) + "%";
    }

    private static boolean isAdvCard(QueenCardTower card, UUID owner) {
        return !card.isTemporaryCopy() && owner.equals(card.ownerPlayer())
                && AdvTowers.belongsTo(card.type(), AdvTowers.Family.QUEEN);
    }

    private static Map<GridPosition, QueenLowHand> lowScores(PlayerLane lane, UUID owner, LowSlot preview) {
        boolean pathX = pathMostlyX(lane);
        Map<RowKey, List<LowSlot>> rows = new HashMap<>();
        Map<GridPosition, QueenLowHand> best = new HashMap<>();
        if (preview != null) rows.computeIfAbsent(preview.row(pathX), ignored -> new ArrayList<>()).add(preview);
        for (var tower : lane.towers()) {
            if (!(tower instanceof QueenCardTower card) || !isAdvCard(card, owner)) continue;
            QueenCard value = card.card().orElse(null);
            if (value == null) continue;
            LowSlot slot = new LowSlot(card.originalPosition(), value, card.isJoker());
            if (preview != null && !preview.row(pathX).equals(slot.row(pathX))) continue;
            rows.computeIfAbsent(slot.row(pathX), ignored -> new ArrayList<>()).add(slot);
        }
        for (var row : rows.values()) {
            row.sort(Comparator.comparingInt(slot -> perpendicular(slot.position(), pathX)));
            for (int start = 0; start + 5 <= row.size(); start++) {
                var window = row.subList(start, start + 5);
                int first = perpendicular(window.getFirst().position(), pathX);
                if (perpendicular(window.getLast().position(), pathX) - first != 4) continue;
                QueenLowHand hand = QueenLowHand.evaluate(window.stream().map(LowSlot::card).toList(),
                        window.stream().map(LowSlot::joker).toList());
                for (var slot : window) {
                    best.merge(slot.position(), hand, (left, right) -> left.bonus() >= right.bonus() ? left : right);
                }
            }
        }
        return best;
    }

    private record LowSlot(GridPosition position, QueenCard card, boolean joker) {
        RowKey row(boolean pathX) {
            return new RowKey(pathX ? position.x() : position.z(), position.y());
        }
    }

    private static double evaluateRow(List<QueenCardTower> row, boolean pathMostlyX,
                                     Map<QueenCardTower, PokerHand> best, Map<QueenCardTower, QueenCard> jokerCards) {
        double healthBonus = 0.0;
        row.sort(Comparator.comparingInt(card -> perpendicular(card.originalPosition(), pathMostlyX)));
        for (int start = 0; start + 5 <= row.size(); start++) {
            List<QueenCardTower> window = row.subList(start, start + 5);
            int first = perpendicular(window.getFirst().originalPosition(), pathMostlyX);
            int last = perpendicular(window.getLast().originalPosition(), pathMostlyX);
            if (last - first != 4) continue;
            JokerHand result = bestWithJokers(window.stream().map(card -> card.card().orElseThrow()).toList(),
                    window.stream().map(QueenCardTower::isJoker).toList());
            PokerHand hand = result.hand();
            healthBonus += QueenBalance.handBonus(hand);
            for (int index = 0; index < window.size(); index++) {
                QueenCardTower card = window.get(index);
                if (hand.ordinal() > best.get(card).ordinal()) {
                    best.put(card, hand);
                    if (card.isJoker()) jokerCards.put(card, result.cards().get(index));
                }
            }
        }
        return healthBonus;
    }

    record JokerHand(PokerHand hand, List<QueenCard> cards) {}

    static JokerHand bestWithJokers(List<QueenCard> cards, List<Boolean> jokers) {
        if (cards.size() != 5 || jokers.size() != 5) return new JokerHand(PokerHand.HIGH_CARD, cards);
        if (!CombatRuntime.enabled()) return evaluateJokers(cards, jokers);
        int wild = 0;
        for (int i = 0; i < 5; i++) {
            if (jokers.get(i)) wild |= 1 << i;
        }
        long packed = (long) CombatRuntime.decide(CombatRule.QUEEN_HAND,
                () -> pack(evaluateJokers(cards, jokers)),
                face(cards.get(0)), face(cards.get(1)), face(cards.get(2)), face(cards.get(3)), face(cards.get(4)), wild);
        var resolved = new ArrayList<>(cards);
        for (int i = 4; i >= 0; i--) {
            int id = (int) (packed & 63) - 1;
            packed >>>= 6;
            if (jokers.get(i)) resolved.set(i, new QueenCard(QueenCard.Suit.values()[id / 13], id % 13 + 1));
        }
        return new JokerHand(PokerHand.values()[(int) packed], List.copyOf(resolved));
    }

    private static int face(QueenCard card) {
        return card.suit().ordinal() * 13 + card.rank();
    }

    // Five six-bit faces and a hand ordinal fit exactly in one FFM double.
    private static long pack(JokerHand result) {
        long packed = result.hand().ordinal();
        for (var card : result.cards()) packed = packed * 64 + face(card);
        return packed;
    }

    private static JokerHand evaluateJokers(List<QueenCard> cards, List<Boolean> jokers) {
        return assignJokerRanks(new ArrayList<>(cards), jokers, 0,
                new JokerHand(PokerHand.evaluate(cards), List.copyOf(cards)));
    }

    private static JokerHand assignJokerRanks(List<QueenCard> cards, List<Boolean> jokers, int index, JokerHand best) {
        if (best.hand() == PokerHand.FIVE_OF_A_KIND) return best;
        if (index == cards.size()) {
            PokerHand hand = PokerHand.evaluate(cards);
            if (hand.ordinal() > best.hand().ordinal()) best = new JokerHand(hand, List.copyOf(cards));
            // Only flushes depend on suits. Other hands retain each joker's current suit.
            List<QueenCard.Suit> fixedSuits = java.util.stream.IntStream.range(0, cards.size())
                    .filter(i -> !jokers.get(i)).mapToObj(i -> cards.get(i).suit()).distinct().toList();
            if (fixedSuits.size() == 1) {
                List<QueenCard> flushCards = new ArrayList<>(cards);
                for (int i = 0; i < cards.size(); i++) {
                    if (jokers.get(i)) flushCards.set(i, new QueenCard(fixedSuits.getFirst(), cards.get(i).rank()));
                }
                PokerHand flushHand = PokerHand.evaluate(flushCards);
                if (flushHand.ordinal() > best.hand().ordinal()) best = new JokerHand(flushHand, List.copyOf(flushCards));
            }
            return best;
        }
        if (!jokers.get(index)) return assignJokerRanks(cards, jokers, index + 1, best);
        QueenCard previous = cards.get(index);
        best = assignJokerRanks(cards, jokers, index + 1, best);
        for (int rank = 1; rank <= 13; rank++) {
            if (rank == previous.rank()) continue;
            cards.set(index, new QueenCard(previous.suit(), rank));
            best = assignJokerRanks(cards, jokers, index + 1, best);
        }
        cards.set(index, previous);
        return best;
    }

    private static int perpendicular(GridPosition position, boolean pathMostlyX) {
        return pathMostlyX ? position.z() : position.x();
    }

    private static boolean pathMostlyX(PlayerLane lane) {
        Vec3 start = lane.laneLayout().spawn();
        List<Vec3> path = lane.laneLayout().pathPoints();
        Vec3 next = path.size() > 1 ? path.get(1) : lane.laneLayout().bossPosition();
        return Math.abs(next.x - start.x) >= Math.abs(next.z - start.z);
    }

    private record RowKey(int longitudinal, int y) {}
}
