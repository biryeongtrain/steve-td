package kim.biryeong.semiontd.tower.end;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class EndParityGameTest {
    private record Frame(double hp, double cap, double attack, double range, long interval, boolean dragon,
                         long shells, long crystals, long completed, double splash, double primary, double secondary) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void sixTransferTypesAndInterruptedShulkerRollback(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (var type : EndTowers.all()) {
                if (!EndTowers.isTransferableTower(type)) continue;
                var frames = CombatReplay.compare(type.id(), () -> run(helper, List.of(type), false));
                if (frames.getLast().completed() != 1 || frames.getLast().primary() >= 50000) {
                    throw new AssertionError("No attack or transfer " + type.id());
                }
            }
            var frames = CombatReplay.compare("interrupted", () -> run(helper,
                    List.of(EndTowers.T3_SHULKER_TOWER, EndTowers.T3_END_CRYSTAL_TOWER), true));
            if (frames.getLast().shells() != 0 || frames.getLast().completed() != 1 || frames.getLast().cap() != 200) {
                throw new AssertionError("Unfinished source retained " + frames.getLast());
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void chargedSplashMinesAndDragonBreathRespectTiming(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            var all = new LinkedHashMap<>(defaults.abilities());
            var config = new LinkedHashMap<>(all.get(EndTowers.CONFIG_ID));
            config.put("dragonEvolution", 285.);
            config.put("damageThreshold", 140.);
            config.put("damageScale", 20.);
            all.put(EndTowers.CONFIG_ID, config);
            TowerBalanceRuntime.apply(new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), all));
            var frames = CombatReplay.compare("End cards", () -> run(helper,
                    List.of(EndTowers.T3_SHULKER_TOWER, EndTowers.T3_END_CRYSTAL_TOWER, EndTowers.T3_END_CRYSTAL_TOWER,
                            EndTowers.T3_END_CRYSTAL_TOWER, EndTowers.T3_END_CRYSTAL_TOWER), false,
                    EndAugments.GROWTH, EndAugments.MINE, EndAugments.BREATH, EndAugments.TWIN));
            if (!frames.getLast().dragon() || frames.getLast().completed() != 5 || frames.getLast().splash() <= 0
                    || frames.get(119).secondary() >= frames.get(118).secondary()
                    || frames.get(123).secondary() >= frames.get(122).secondary()) {
                throw new AssertionError("Missing charged hits or breath " + frames.getLast());
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void permanentStatsCarryAndTheTwinFreezesBeforeEvolution(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            var abilities = new LinkedHashMap<>(defaults.abilities());
            var config = new LinkedHashMap<>(abilities.get(EndTowers.CONFIG_ID));
            config.put("transferTicks", 4.);
            config.put("dragonEvolution", 220.);
            config.put("damageThreshold", 140.);
            config.put("damageScale", 20.);
            abilities.put(EndTowers.CONFIG_ID, config);
            TowerBalanceRuntime.apply(new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), abilities));
            var frames = CombatReplay.compare("permanent End stats", () -> twoWaves(helper));
            var previous = frames.get(3);
            var next = frames.getLast();
            if (!previous.dragon() || !next.dragon() || previous.completed() != 21 || next.completed() != 0
                    || next.crystals() != 33 || next.shells() != 30 || next.cap() >= previous.cap()
                    || next.attack() >= previous.attack() || next.cap() <= 200 || next.attack() <= 10) {
                throw new AssertionError("End progression reset " + previous + " " + next);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static List<Frame> twoWaves(GameTestHelper helper) {
        try (var arena = new EndAugmentGameTest.Fixture(helper, EndAugments.TWIN)) {
            var core = arena.end(EndTowers.BASE_END_TOWER);
            var feeders = new ArrayList<EndTower>();
            for (int i = 0; i < 21; i++) {
                var at = arena.position(1 + i % 7);
                var type = i < 10 ? EndTowers.T3_SHULKER_TOWER : EndTowers.T3_END_CRYSTAL_TOWER;
                var entry = new EndTower(type, arena.owner, TeamId.RED, 1,
                        new kim.biryeong.semiontd.game.GridPosition(at.x(), at.y(), at.z() + 2 + i / 7));
                arena.add(entry);
                feeders.add(entry);
            }
            var frames = new ArrayList<Frame>();
            for (int wave = 1; wave <= 2; wave++) {
                arena.lane.markWaveStarted(wave);
                var actor = arena.entity(core);
                var copy = arena.lane.towers().stream().filter(t -> t.isTemporaryCopy()).map(EndTower.class::cast)
                        .findFirst().orElseThrow();
                var twin = arena.entity(copy);
                var board = List.of(core, copy);
                var targets = new ArrayList<EndTower>(board);
                if (wave == 1) targets.addAll(feeders);
                var goal = new TowerAttackMonsterGoal(actor);
                var copyGoal = new TowerAttackMonsterGoal(twin);
                var enemy = arena.target(actor.position().add(1, 0, 0), 50000);
                var order = EndWave.transferOrder(arena.lane, core);
                try (var match = CombatRuntime.enabled() ? CombatRuntime.match(targets.size() + 1) : null) {
                    if (match != null) {
                        for (var tower : targets) add(match, arena, tower, order.getOrDefault(tower, 0));
                        int victim = match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, 1, 0, 1, 0,
                                enemy.getX(), enemy.getY(), enemy.getZ(), 50000, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                        match.sleep(victim, 100);
                    }
                    for (int tick = 1; tick <= 46; tick++) {
                        core.tick(arena.lane);
                        copy.tick(arena.lane);
                        goal.tick();
                        copyGoal.tick();
                        var s = core.transferStats();
                        var frame = new Frame(core.health(), core.currentMaxHealth(), actor.attackDamageAmount(enemy),
                                actor.attackRange(), actor.attackIntervalTicks(), core.state() == EndTowerState.DRAGON,
                                s.shulkerCount(), s.endCrystalCount(), s.roundCompletedCount(), core.splashRadius(),
                                enemy.runtimeMonster().health(), copy.health());
                        frames.add(frame);
                        if (match == null) continue;
                        match.step();
                        var out = match.state(0);
                        var frozen = match.state(1);
                        var actual = new Frame(out.health(), out.effectiveMaxHealth(), out.endAttack(), out.endRange(),
                                out.endInterval(), out.endDragon(), out.endShulkers(), out.endCrystals(), out.endCompleted(),
                                out.endSplash(), match.state(targets.size()).health(), frozen.health());
                        if (!frame.equals(actual) || frozen.endDragon() || frozen.endAttack() != twin.attackDamageAmount(enemy)
                                || frozen.endRange() != twin.attackRange() || frozen.endInterval() != twin.attackIntervalTicks()
                                || frozen.endSplash() != copy.splashRadius()) {
                            throw new AssertionError("wave " + wave + " tick " + tick + " java=" + frame + " rust=" + actual
                                    + " twin=" + frozen.endAttack() + "/" + twin.attackDamageAmount(enemy));
                        }
                    }
                }
                enemy.discard();
                if (wave == 1) {
                    arena.lane.resetForRound();
                    for (var source : feeders) arena.lane.removeTower(source);
                    if (core.state() != EndTowerState.EGG || arena.lane.towers().size() != 1) {
                        throw new AssertionError("Incorrect wave cleanup");
                    }
                }
            }
            return frames;
        }
    }

    private static int add(CombatMatch match, EndAugmentGameTest.Fixture arena, EndTower tower, int order) {
        var e = arena.entity(tower);
        var type = tower.type();
        boolean frozen = tower.frozenCombat() != null;
        return match.endTower(new CombatMatch.Unit(e.getUUID(), false, 1, 0,
                frozen ? e.attackIntervalTicks() : type.attackIntervalTicks(), 0,
                e.getX(), e.getY(), e.getZ(), frozen ? tower.currentMaxHealth() : type.maxHealth(),
                type.damage(), frozen ? e.attackRange() : type.range(), e.chaseSpeedModifier(), 0, 0, tower.aggroPriority()),
                tower, order);
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> sources, boolean interrupt, String... cards) {
        try (var arena = new EndAugmentGameTest.Fixture(helper, cards)) {
            var core = arena.end(EndTowers.BASE_END_TOWER);
            var board = new ArrayList<EndTower>();
            board.add(core);
            for (var type : sources) {
                var source = new EndTower(type, arena.owner, TeamId.RED, 1, arena.position(board.size()));
                board.add(source);
                arena.add(source);
            }
            arena.lane.markWaveStarted(1);
            for (var t : arena.lane.towers()) {
                if (t instanceof EndTower end && t.isTemporaryCopy()) board.add(end);
            }
            int n = board.size();
            var actor = arena.entity(core);
            var primary = arena.target(actor.position().add(1, 0, 0), 50000);
            var secondary = arena.target(actor.position().add(1, 0, .5), 50000);
            primary.runtimeMonster().syncLaneProgress(.5);
            var goal = new TowerAttackMonsterGoal(actor);
            var trace = new ArrayList<Frame>();
            int duration = EndTransferFactory.duration(EndConfig.RUNTIME.transfer().durationTicks(), core.transferDurationMultiplier());
            try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 2) : null) {
                if (match != null) {
                    var order = EndWave.transferOrder(arena.lane, core);
                    for (var tower : board) {
                        int slot = add(match, arena, tower, order.getOrDefault(tower, 0));
                        if (tower.frozenCombat() != null) match.sleep(slot, 500);
                    }
                    for (var enemy : List.of(primary, secondary)) {
                        int slot = match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, 1, 0, 1, 0,
                                enemy.getX(), enemy.getY(), enemy.getZ(), 50000, 10000, 12, 0, 0, 0, enemy.runtimeMonster().targetPriorityScore()),
                                CombatMatch.Skills.NONE);
                        match.sleep(slot, interrupt && slot == n ? 29 : 500);
                    }
                    if (interrupt) match.forcedTarget(n, 1);
                }
                for (int tick = 1; tick <= duration + 30; tick++) {
                    core.tick(arena.lane);
                    goal.tick();
                    if (interrupt && tick == 30) arena.lane.killTower(board.get(1));
                    if (interrupt && tick == 31 && match != null) match.sleep(n, 500);
                    var stats = core.transferStats();
                    var frame = new Frame(core.health(), core.currentMaxHealth(), actor.attackDamageAmount(primary),
                            actor.attackRange(), actor.attackIntervalTicks(), core.state() == EndTowerState.DRAGON,
                            stats.shulkerCount(), stats.endCrystalCount(), stats.roundCompletedCount(), core.splashRadius(),
                            primary.runtimeMonster().health(), secondary.runtimeMonster().health());
                    trace.add(frame);
                    if (match == null) continue;
                    match.step();
                    var out = match.state(0);
                    var actual = new Frame(out.health(), out.effectiveMaxHealth(), out.endAttack(), out.endRange(),
                            out.endInterval(), out.endDragon(), out.endShulkers(), out.endCrystals(),
                            out.endCompleted(), out.endSplash(), match.state(n).health(), match.state(n + 1).health());
                    if (!frame.equals(actual)) {
                        throw new AssertionError(sources.getFirst().id() + " tick=" + tick + " java=" + frame + " rust=" + actual);
                    }
                    for (int j = 1; j < n; j++) {
                        var feeder = board.get(j);
                        var info = match.state(j);
                        if (info.health() != feeder.health() || info.endProgress() != EndTransferController.progress(feeder)) {
                            throw new AssertionError(feeder.type().id() + " tick=" + tick + " java=" + feeder.health()
                                    + "/" + EndTransferController.progress(feeder) + " rust=" + info.health() + "/" + info.endProgress());
                        }
                    }
                    if (cards.length > 0 && tick == 100 && out.endMines() != sources.size()) {
                        throw new AssertionError("Incorrect mine count");
                    }
                }
            }
            return trace;
        }
    }
}
