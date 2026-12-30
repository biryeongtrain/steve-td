package kim.biryeong.semiontd.tower.queen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import xyz.nucleoid.map_templates.BlockBounds;

final class QueenLowHandTest {
    private static final List<Boolean> NATURAL = Collections.nCopies(5, false);

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void lowCardsMustAvoidPairsFlushesAndBothAceStraights() {
        assertEquals(0, hand(1, 2, 3, 4).bonus());
        assertEquals(0, hand(1, 2, 3, 4, 4).bonus());
        assertEquals(0, hand(1, 2, 3, 4, 5).bonus());
        assertEquals(0, hand(2, 3, 4, 5, 6).bonus());
        assertEquals(0, hand(10, 11, 12, 13, 1).bonus());
        var flush = cards(1, 2, 3, 4, 6).stream().map(c -> new QueenCard(QueenCard.Suit.HEART, c.rank())).toList();
        assertEquals(0, QueenLowHand.evaluate(flush, NATURAL).bonus());
        double[] bonuses = {1, .65, .4, .25, .15, .1, .05, .05};
        for (int highest = 6; highest <= 13; highest++) {
            assertEquals(bonuses[highest - 6], hand(1, 2, 3, 4, highest).bonus());
        }
    }

    @Test
    void jokersFillMissingNumbersWithoutChangingSuitsOrClearingDuplicates() {
        var flags = List.of(false, false, false, true, true);
        var cards = cards(1, 2, 3, 12, 13);
        var low = QueenLowHand.evaluate(cards, flags);
        assertEquals(6, low.highest());
        assertEquals(.4, low.bonus());
        assertEquals(cards(1, 2, 3, 12, 13), cards);
        assertEquals(0, QueenLowHand.evaluate(cards(1, 2, 2, 12, 13), flags).bonus());
        var flush = cards.stream().map(c -> new QueenCard(QueenCard.Suit.CLUB, c.rank())).toList();
        assertEquals(0, QueenLowHand.evaluate(flush, flags).bonus());
        assertEquals(6, QueenLowHand.evaluate(cards, Collections.nCopies(5, true)).highest());
    }

    private static PlayerLane lane(UUID owner) {
        return new PlayerLane(TeamId.RED, 1, owner, null, new LaneRegionLayout(1,
                new Vec3(.5, 64, .5), List.of(new Vec3(5.5, 64, .5)), new Vec3(10.5, 64, .5),
                BlockBounds.of(new BlockPos(0, 63, 0), new BlockPos(10, 66, 12)),
                List.of(new GridPosition(10, 63, 0))));
    }

    @Test
    void overlappingWindowsUseOneBestBonusPerCardAndOnePerWaveForTheQueen() {
        UUID owner = UUID.randomUUID();
        var lane = lane(owner);
        QueenStates.begin(owner, null, QueenBalance.Rules.ADV);
        try {
            List<QueenCardTower> row = new ArrayList<>();
            for (QueenCard card : cards(13, 1, 2, 3, 4, 6)) {
                var pos = new GridPosition(3, 64, row.size());
                var tower = new QueenCardTower(AdvTowers.RANDOM_CARD_SOLDIER.type(), owner, TeamId.RED, 1, pos, pos);
                tower.assignCard(card);
                row.add(tower);
                lane.addTower(tower);
            }
            QueenPoker.snapshotLow(lane, owner, 1);
            assertEquals(70 * 1.05 + 12.5, row.getFirst().currentMaxHealth(), .001);
            assertEquals(50 * 2 + 250, row.get(1).currentMaxHealth());
            assertEquals(1, QueenStates.state(owner).pokerHealthBonus());
            QueenPoker.snapshotLow(lane, owner, 1);
            assertEquals(1, QueenStates.state(owner).pokerHealthBonus());
            lane.removeTower(row.get(2));
            assertEquals("이 자리에 놓으면 · 가로로 다섯 장 필요 · +0%",
                    QueenPoker.previewLow(lane, new GridPosition(7, 64, 0), new QueenCard(QueenCard.Suit.HEART, 3)));
            var missing = row.get(2).originalPosition();
            assertEquals("이 자리에 놓으면 · 가장 큰 숫자 6 · +100%",
                    QueenPoker.previewLow(lane, missing, row.get(2).card().orElseThrow()));
            assertEquals("이 자리에 놓으면 · 3 중복 · +0%",
                    QueenPoker.previewLow(lane, missing, new QueenCard(QueenCard.Suit.HEART, 3)));
            assertEquals(1, QueenStates.state(owner).pokerHealthBonus());
            QueenPoker.snapshotLow(lane, owner, 2);
            assertEquals(50, row.get(1).currentMaxHealth());
            assertEquals(1, QueenStates.state(owner).pokerHealthBonus());
            lane.addTower(row.get(2));
            for (int round = 3; round <= 6; round++) QueenPoker.snapshotLow(lane, owner, round);
            assertEquals(3, QueenStates.state(owner).pokerHealthBonus());
        } finally {
            QueenStates.clear(owner);
        }
    }

    @Test
    void mirrorUsesBothChosenRanksForPreviewAndBattleButKeepsTheOriginalHand() {
        UUID owner = UUID.randomUUID();
        var lane = lane(owner);
        QueenStates.begin(owner, null, QueenBalance.Rules.ADV);
        try {
            List<QueenCardTower> row = new ArrayList<>();
            for (QueenCard card : cards(13, 12, 3, 4, 6)) {
                var pos = new GridPosition(3, 64, row.size());
                var tower = new QueenCardTower(AdvTowers.RANDOM_CARD_SOLDIER.type(), owner, TeamId.RED, 1, pos, pos);
                tower.assignCard(card);
                row.add(tower);
            }
            row.subList(0, 4).forEach(lane::addTower);
            var king = row.getFirst();
            var queen = row.get(1);
            lane.assignAugmentSnapshot(mirror(king.logicalId(), queen.logicalId()));
            assertEquals(new QueenCard(QueenCard.Suit.HEART, 1), king.card().orElseThrow());
            assertEquals(new QueenCard(QueenCard.Suit.DIAMOND, 2), queen.card().orElseThrow());
            assertEquals("이 자리에 놓으면 · 가장 큰 숫자 6 · +100%",
                    QueenPoker.previewLow(lane, row.getLast().position(), row.getLast().card().orElseThrow()));
            assertEquals(0, QueenStates.state(owner).pokerHealthBonus());
            lane.addTower(row.getLast());
            QueenPoker.snapshotLow(lane, owner, 1);
            assertEquals(1, queen.pokerBonus());
            assertEquals(1, QueenStates.state(owner).pokerHealthBonus());

            lane.assignAugmentSnapshot(mirror(null, null));
            assertEquals(13, king.card().orElseThrow().rank());
            assertEquals(12, queen.card().orElseThrow().rank());
            QueenPoker.snapshotLow(lane, owner, 2);
            assertEquals(.05, queen.pokerBonus());
            var joker = new QueenCardTower(AdvTowers.JOKER.type(), owner, TeamId.RED, 1, king.position(), king.position());
            joker.assignCard(new QueenCard(QueenCard.Suit.CLUB, 9));
            joker.syncAugments(mirror(joker.logicalId(), null), null);
            assertEquals(9, joker.card().orElseThrow().rank());
        } finally {
            QueenStates.clear(owner);
        }
    }

    private static AugmentSnapshot mirror(UUID first, UUID second) {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                new PlayerAugmentState.Selection(25, AugmentRarity.PRISMATIC, "job_queen_adv_towers_p",
                        PlayerAugmentState.Outcome.SELECTED, null, new AugmentChoice(first, second, ""))));
    }

    @Test
    void paperSoldierOnlyScalesTheFlatHealthAndSpeedOfValidAdvHands() {
        var pos = new GridPosition(3, 64, 0);
        var tower = new QueenCardTower(AdvTowers.RANDOM_CARD_SOLDIER.type(), UUID.randomUUID(), TeamId.RED, 1, pos, pos);
        tower.assignCard(new QueenCard(QueenCard.Suit.DIAMOND, 8));
        var valid = hand(1, 2, 3, 4, 8);
        tower.applyLowSnapshot(valid);
        assertEquals(8, tower.adjustAttackInterval(99));
        assertEquals(170, tower.currentMaxHealth(), .001);
        String id = "job_queen_adv_towers_g2";
        var custom = new AugmentConfig(true, true, null, Map.of(id,
                Map.of("flatHealthMultiplier", .25, "speedMultiplier", 1.5)), Set.of());
        tower.syncAugments(new AugmentSnapshot(custom, List.of(
                new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, id,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))), null);
        tower.applyLowSnapshot(valid);
        assertEquals(7, tower.adjustAttackInterval(99));
        assertEquals(95, tower.currentMaxHealth(), .001);
        assertEquals(.4, tower.pokerBonus());
        tower.applyLowSnapshot(hand(1, 2, 3, 4, 5));
        assertEquals(10, tower.adjustAttackInterval(99));
        assertEquals(50, tower.currentMaxHealth(), .001);
    }

    private static QueenLowHand hand(int... ranks) {
        return QueenLowHand.evaluate(cards(ranks), NATURAL);
    }

    private static List<QueenCard> cards(int... ranks) {
        List<QueenCard> result = new ArrayList<>();
        for (int rank : ranks) result.add(new QueenCard(QueenCard.Suit.values()[result.size() % 4], rank));
        return result;
    }
}
