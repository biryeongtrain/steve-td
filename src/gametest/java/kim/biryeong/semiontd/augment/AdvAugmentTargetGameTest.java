package kim.biryeong.semiontd.augment;

import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.addTower;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.createTower;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.forceAndReveal;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.handle;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.holdTargetTool;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.prepare;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.require;
import static kim.biryeong.semiontd.augment.JobAugmentSelectionGameTest.setField;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.game.RoundPhase;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

public final class AdvAugmentTargetGameTest {
    private record Target(String id, AdvTowers first, AdvTowers upgraded, AdvTowers other, AdvTowers rejected) {}

    @GameTest
    public void designatedAdvAnimalAndLegacyRecipientSurviveUpgradeButNotSale(GameTestHelper context) {
        for (Target target : List.of(
                new Target("job_animal_adv_towers_p", AdvTowers.T1_PIG_TOWER, AdvTowers.T2_PIG_TOWER,
                        AdvTowers.T1_WOLF_TOWER, AdvTowers.T1_ZOMBIE_TOWER),
                new Target("job_undead_adv_towers_p", AdvTowers.T1_ZOMBIE_TOWER, AdvTowers.T2_ZOMBIE_TOWER,
                        AdvTowers.T2_UNDEAD_ANIMAL_TOWER, AdvTowers.T2_RANGED_SKELETON_TOWER))) {
            ServerPlayer online = context.makeMockServerPlayerInLevel();
            UUID owner = online.getUUID();
            SemionGame game = prepare(context, online, target.id());
            try {
                var lane = game.playerLane(owner).orElseThrow();
                var player = game.players().get(owner);
                var state = player.augments();
                var service = game.augmentService();
                var first = addTower(context, game, owner, target.first().type(), 3, 3);
                var other = addTower(context, game, owner, target.other().type(), 4, 3);
                var wrong = addTower(context, game, owner, target.rejected().type(), 5, 3);
                var foreign = createTower(context, UUID.randomUUID(), target.first().type(), 3, 4);
                var copy = createTower(context, owner, target.first().type(), 4, 4).markTemporaryCopy(first.logicalId());
                lane.addTower(foreign);
                lane.addTower(copy);
                acquire(game, online, target.id());
                var eligible = service.eligibleTargets(game, player, target.id());
                require(eligible.size() == 2 && eligible.containsAll(List.of(first, other)),
                        "Only permanent, eligible ADV towers owned by this player may be designated.");
                service.useTargetTool(game, online, other, true, false);
                for (Tower invalid : List.of(wrong, foreign, copy)) {
                    service.useTargetTool(game, online, invalid, false, false);
                    require(other.logicalId().equals(state.snapshot().choice(target.id()).primaryTargetId()),
                            "Rejected target replaced the original designation.");
                }
                service.useTargetTool(game, online, first, false, false);
                var upgraded = createTower(context, owner, target.upgraded().type(), 3, 3);
                upgraded.copyFrom(first, 50);
                require(lane.replaceTower(first, upgraded), "ADV tower upgrade failed.");
                setField(game, "phase", RoundPhase.ROUND_PAYOUT);
                game.tick(online.level().getServer());
                require(game.currentRound() == 6 && upgraded.logicalId().equals(state.snapshot().choice(target.id()).primaryTargetId()),
                        "Normal upgrades and new rounds must preserve the designation.");
                require(lane.removeTower(upgraded), "Designated tower removal failed.");
                service.tick(game, online.level().getServer(), game.currentTick() + 1);
                require(state.snapshot().choice(target.id()).equals(AugmentChoice.none()), "Sold tower stayed designated.");
            } finally {
                game.close();
            }
        }
        context.succeed();
    }

    @GameTest
    public void mirrorTogglesTwoSoldiersOnlyInPreparationAndClearsAtNextRound(GameTestHelper context) {
        String id = "job_queen_adv_towers_p";
        ServerPlayer online = context.makeMockServerPlayerInLevel();
        UUID owner = online.getUUID();
        SemionGame game = prepare(context, online, id);
        try {
            var player = game.players().get(owner);
            var state = player.augments();
            var lane = game.playerLane(owner).orElseThrow();
            var service = game.augmentService();
            var type = AdvTowers.RANDOM_CARD_SOLDIER.type();
            var first = (QueenCardTower) addTower(context, game, owner, type, 3, 3);
            var second = addTower(context, game, owner, type, 4, 3);
            var third = addTower(context, game, owner, type, 5, 3);
            var joker = addTower(context, game, owner, AdvTowers.JOKER.type(), 3, 4);
            var queen = addTower(context, game, owner, AdvTowers.QUEEN.type(), 4, 4);
            var original = first.card().orElseThrow();
            acquire(game, online, id);
            service.useTargetTool(game, online, joker, true, false);
            service.useTargetTool(game, online, queen, false, false);
            require(state.snapshot().choice(id).equals(AugmentChoice.none()), "The queen and joker cannot flip.");
            service.useTargetTool(game, online, first, false, false);
            require(first.card().orElseThrow().rank() == 14 - original.rank()
                    && first.card().orElseThrow().suit() == original.suit(), "Flip must invert only the rank.");
            String label = AugmentTargetTool.targetLabel(state.targetToolSelection().orElseThrow(), lane);
            require(label.contains("1/2") && label.contains(first.card().orElseThrow().label()),
                    "Mirror tool must show the effective rank and flip count.");
            String hint = AugmentService.hudHint(game, player);
            require(hint.contains("거울 나라 1/2장") && !hint.contains("설정 필요"), "One mirror target is valid.");
            service.useTargetTool(game, online, second, false, false);
            service.useTargetTool(game, online, third, true, false);
            var pair = new AugmentChoice(first.logicalId(), second.logicalId(), "");
            require(pair.equals(state.snapshot().choice(id)), "A third flip must preserve both previous cards.");
            state.beginPrepare(5);
            require(pair.equals(state.snapshot().choice(id)), "Repeated preparation cannot reset the selection.");
            service.useTargetTool(game, online, first, true, false);
            require(first.card().orElseThrow().equals(original), "Clicking again must undo the flip.");
            service.useTargetTool(game, online, third, false, false);
            require(lane.removeTower(second), "Could not sell the flipped card.");
            service.tick(game, online.level().getServer(), game.currentTick() + 1);
            require(new AugmentChoice(third.logicalId(), null, "").equals(state.snapshot().choice(id)),
                    "Only the sold card should disappear.");
            service.useTargetTool(game, online, null, false, true);
            require(state.snapshot().choice(id).equals(AugmentChoice.none()), "Air clear must remove every flip.");
            service.useTargetTool(game, online, first, true, false);
            setField(game, "phase", RoundPhase.LANE_WAVE);
            service.useTargetTool(game, online, first, true, false);
            require(first.logicalId().equals(state.snapshot().choice(id).primaryTargetId()), "Cannot toggle during combat.");
            setField(game, "phase", RoundPhase.ROUND_PAYOUT);
            game.tick(online.level().getServer());
            require(game.currentRound() == 6 && state.snapshot().has(id)
                    && state.snapshot().choice(id).equals(AugmentChoice.none()) && first.card().orElseThrow().equals(original),
                    "The next preparation clears both flips while preserving the card and its original rank.");
        } finally {
            game.close();
        }
        context.succeed();
    }

    private static void acquire(SemionGame game, ServerPlayer online, String id) {
        var offer = forceAndReveal(game, online, id);
        require(handle(game, online, "draft " + offer.revision() + " 0 " + UUID.randomUUID()) == 1,
                "ADV card must be granted by the real selection controller.");
        holdTargetTool(online);
    }
}
