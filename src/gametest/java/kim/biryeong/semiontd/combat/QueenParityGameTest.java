package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import kim.biryeong.semiontd.tower.queen.QueenProbe;
import kim.biryeong.semiontd.tower.queen.QueenShrink;
import kim.biryeong.semiontd.tower.queen.QueenStates;
import kim.biryeong.semiontd.tower.queen.QueenTower;
import kim.biryeong.semiontd.tower.queen.QueenTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class QueenParityGameTest {
    private record Victim(double hp, double max, double scale, double visual) {}
    private record Frame(double charge, double threshold, Vec3 runner, List<Victim> enemies) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void lowCardsAndPokerWithJokersMatchPerTick(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (boolean adv : new boolean[]{false, true}) compare(helper, adv, false);
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void giantExecutionAndReturnMatchBothGrowthSettings(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            for (boolean pack : new boolean[]{false, true}) {
                var abilities = new LinkedHashMap<>(TowerBalanceConfig.defaultConfig().abilities());
                var values = new LinkedHashMap<>(abilities.get("queen_global"));
                values.put("giantInitialExecutionHealth", pack ? 50. : 5.);
                values.put("giantExecutionGrowthRatio", pack ? .02 : .05);
                abilities.put("queen_global", values);
                TowerBalanceRuntime.apply(new TowerBalanceConfig(original.towers(), original.upgradeCosts(), abilities,
                        original.illusionCloneQueue(), original.villagerAdv(), original.schemaVersion()));
                var result = compare(helper, false, true);
                if (result.getLast().threshold() <= (pack ? 50 : 5) || result.getLast().runner() != null
                        || result.stream().noneMatch(frame -> frame.runner() != null)) {
                    throw new AssertionError("Giant did not execute and return " + result.getLast());
                }
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static List<Frame> compare(GameTestHelper helper, boolean adv, boolean giant) {
        var reference = CombatRuntime.javaReference(() -> run(helper, adv, giant));
        if (CombatRuntime.enabled()) {
            var actual = run(helper, adv, giant);
            for (int i = 0; i < actual.size(); i++) {
                if (!reference.get(i).equals(actual.get(i))) {
                    throw new AssertionError("Queen Java mismatch tick " + (i + 1) + " " + reference.get(i) + " vs " + actual.get(i));
                }
            }
        }
        return reference;
    }

    private static List<Frame> run(GameTestHelper helper, boolean adv, boolean giant) {
        int id = giant ? 7640 : adv ? 7641 : 7642;
        UUID owner = UUID.randomUUID();
        var rules = adv ? QueenBalance.Rules.ADV : QueenBalance.Rules.NORMAL;
        var pos = helper.absolutePos(new BlockPos(10, 2, 11));
        var center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(8, 0, 0), List.of(center.add(3, 0, 0), center),
                center.add(-7, 0, 0), BlockBounds.of(pos.offset(-9, -2, -9), pos.offset(10, 6, 9)),
                List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, owner, helper.getLevel(), layout);
        QueenStates.begin(owner, null, rules);
        var state = QueenStates.state(owner);
        var cards = adv ? List.of("job_queen_adv_towers_g1") : List.of("job_queen_towers_s", "job_queen_towers_g1",
                "job_queen_towers_g2", "job_queen_towers_p");
        lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), cards.stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        cards.forEach(tag -> QueenStates.onSelected(lane, tag, AugmentConfig.defaults()));
        var targets = new ArrayList<SemionMonsterEntity>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var board = new ArrayList<EntityBackedTower>();
        var trace = new ArrayList<Frame>();
        int n = 6;
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 3) : null) {
            var grid = GridPosition.from(pos.offset(-1, 0, 0));
            var queen = new QueenTower(TowerBalanceRuntime.resolve(adv ? AdvTowers.QUEEN.type() : QueenTowers.QUEEN),
                    owner, TeamId.RED, id, grid, grid);
            board.add(queen);
            lane.addTower(queen);
            int[] ranks = adv ? new int[]{1, 2, 3, 6, 13} : new int[]{8, 8, 8, 8, 13};
            for (int i = 0; i < ranks.length; i++) {
                var type = i == 4 ? QueenTowers.JOKER : QueenTowers.RANDOM_CARD_SOLDIER;
                var cell = GridPosition.from(pos.offset(0, 0, i - 2));
                var soldier = new QueenCardTower(TowerBalanceRuntime.resolve(adv ? AdvTowers.forRole(type) : type),
                        owner, TeamId.RED, id, cell, cell);
                QueenProbe.assign(soldier, i % 4, ranks[i]);
                board.add(soldier);
                lane.addTower(soldier);
            }
            lane.markWaveStarted(3);
            if (state.jokerTickets() != 2 || state.pokerHealthBonus() != (adv ? .4 : 1.)) {
                throw new AssertionError("Wrong hand or tickets " + adv + " " + state.pokerHealthBonus() + " " + state.jokerTickets());
            }
            if (giant) state.addCharge(rules.giantChargeTicks() - 4);
            for (var tower : board) {
                var source = tower.runtimeEntity(lane).orElseThrow();
                source.setNoAi(true);
                goals.add(new TowerAttackMonsterGoal(source));
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 0, source.attackIntervalTicks(), 0,
                            source.getX(), source.getY(), source.getZ(), source.getHealth(), 0, source.attackRange(),
                            source.chaseSpeedModifier(), 0, 0, tower.aggroPriority()), CombatMatch.Skills.NONE);
                    QueenCombat.configure(match, slot, tower, lane);
                }
            }
            for (int i = 0; i < 3; i++) {
                double hp = giant && i == 0 ? rules.giantInitialExecutionHealth() : 125 + 100 * i;
                var monster = new Monster("queen-" + i, TeamId.RED, id, Optional.empty(), Optional.empty(), hp,
                        0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                entity.configureFrom(monster, layout);
                entity.setNoAi(true);
                entity.setPos(center.add(1 + i, 0, 0));
                if (!helper.getLevel().addFreshEntity(entity)) throw new AssertionError("Missing Queen target");
                monster.markMinecraftEntitySpawned(entity.getId(), entity.getX(), entity.getY(), entity.getZ());
                lane.activeMonsters().add(monster);
                targets.add(entity);
                if (match != null) {
                    match.spawn(new CombatMatch.Unit(entity.getUUID(), true, id, 0, 20, 0, entity.getX(), entity.getY(),
                            entity.getZ(), hp, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                }
            }
            for (int tick = 1; tick <= (giant ? 35 : 88); tick++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                goals.forEach(TowerAttackMonsterGoal::tick);
                var frame = new Frame(state.charge(), state.executionHealth(), QueenProbe.position(owner),
                        targets.stream().map(e -> {
                            var m = e.runtimeMonster();
                            return new Victim(m.health(), m.maxHealth(), m.permanentStatScale(), m.visualScale());
                        }).toList());
                trace.add(frame);
                if (match == null) continue;
                match.step();
                var ruler = match.state(0);
                var victims = new ArrayList<Victim>();
                for (int j = 0; j < targets.size(); j++) {
                    var v = match.state(n + j);
                    victims.add(new Victim(v.health(), v.effectiveMaxHealth(), v.queenScale(), v.queenVisual()));
                }
                var actual = new Frame(ruler.queenCharge(), ruler.executionHealth(),
                        ruler.giantActive() ? new Vec3(ruler.giantX(), ruler.giantY(), ruler.giantZ()) : null, victims);
                for (int piece = 0; piece < n; piece++) {
                    var source = board.get(piece).runtimeEntity(lane).orElseThrow();
                    int selected = targets.indexOf(source.currentAttackTarget());
                    var out = match.state(piece);
                    if (out.target() != (selected < 0 ? -1 : n + selected)
                            || source.getX() != out.x() || source.getY() != out.y() || source.getZ() != out.z()) {
                        throw new AssertionError("Queen piece=" + piece + " tick=" + tick + " target=" + selected
                                + " nativeTarget=" + (out.target() - n) + " position=" + source.position()
                                + " nativePosition=" + new Vec3(out.x(), out.y(), out.z()));
                    }
                }
                if (!actual.equals(frame)) {
                    throw new AssertionError("Queen adv=" + adv + " giant=" + giant + " tick=" + tick
                            + " java=" + frame + " rust=" + actual);
                }
            }
            return trace;
        } finally {
            targets.forEach(SemionMonsterEntity::discard);
            QueenStates.clear(owner);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
