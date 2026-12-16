package kim.biryeong.semiontd.tower.warlock;

import static kim.biryeong.semiontd.tower.warlock.WarlockTowers.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.end.EndAugmentGameTest.Fixture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class WarlockParityGameTest {
    private record Frame(double hp, double max, double damage, long interval, long total, long round,
                         double rawHealth, double rawDamage, boolean awakened, double reduction, double splash,
                         double steal, double primary, double secondary, double partnerHp, double partnerMax,
                         int consumed) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void allDonorsAndFatalBaseHit(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (var donor : List.of(T1_SLAVE, T2_SLAVE, T3_SLAVE, T1_RANGED_SLAVE, T2_RANGED_SLAVE, T3_RANGED_SLAVE)) {
                var type = isRangedSlave(donor) ? RANGED_WARLOCK_TOWER : MELEE_WARLOCK_TOWER;
                var frames = CombatReplay.compare(donor.id(), () -> run(helper, type, List.of(donor), 80, 1, 42, false));
                if (frames.getFirst().round() != 1 || frames.getLast().primary() >= 50000) {
                    throw new AssertionError("Skipped donor or attack " + donor.id());
                }
            }
            var frames = CombatReplay.compare("base lethal", () -> run(helper, BASE_WARLOCK_TOWER,
                    List.of(T1_SLAVE, T1_RANGED_SLAVE), 500, 1, 3, false));
            if (frames.getLast().hp() <= 0 || frames.getFirst().consumed() != 2) {
                throw new AssertionError("Lowest priority sacrifice failed to save base " + frames);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void prioritiesSplashAndSharedGrowth(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var frames = CombatReplay.compare("shared", () -> run(helper, MELEE_WARLOCK_TOWER,
                    List.of(T1_SLAVE, T2_SLAVE, T3_SLAVE, T1_RANGED_SLAVE), 106, 3, 42, true,
                    WarlockAugments.TESTAMENT, WarlockAugments.EXPLOSIVE, WarlockAugments.PARTNERSHIP));
            if (frames.getFirst().consumed() != 4 || frames.getLast().consumed() != 7
                    || frames.getLast().secondary() >= 50000 || frames.getLast().partnerMax() <= 120) {
                throw new AssertionError("Growth, splash or selection missing " + frames.getLast());
            }
            var ranged = CombatReplay.compare("ranged", () -> run(helper, RANGED_WARLOCK_TOWER,
                    List.of(T1_RANGED_SLAVE, T2_RANGED_SLAVE, T3_RANGED_SLAVE, T1_RANGED_SLAVE),
                    115, 4, 40, false));
            if (ranged.getFirst().consumed() != 2 || ranged.getLast().reduction() != .15
                    || ranged.getLast().interval() != 5 || ranged.getLast().secondary() >= 50000) {
                throw new AssertionError("Ranged stacks missing " + ranged.getLast());
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void awakeningThresholdRegenerationAndLethalExclusion(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            var all = new LinkedHashMap<>(defaults.abilities());
            for (var type : List.of(MELEE_WARLOCK_TOWER, RANGED_WARLOCK_TOWER)) {
                var abilities = new LinkedHashMap<>(all.get(type.id()));
                abilities.put("awakeningHeal", 5.);
                abilities.put("lifeCap", type == MELEE_WARLOCK_TOWER ? .14 : .08);
                if (type == MELEE_WARLOCK_TOWER) abilities.put("lifeStep", .2);
                all.put(type.id(), abilities);
            }
            TowerBalanceRuntime.apply(new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), all));
            var saved = CombatReplay.compare("fatal melee absorption", () -> run(helper, MELEE_WARLOCK_TOWER,
                    List.of(T1_SLAVE), 500, 1, 30, false));
            if (saved.getFirst().steal() != .14 || saved.getFirst().hp() <= 0
                    || saved.getLast().hp() <= saved.getFirst().hp()) {
                throw new AssertionError("Lethal absorption did not enable last-survivor lifesteal");
            }
            for (var type : List.of(MELEE_WARLOCK_TOWER, RANGED_WARLOCK_TOWER)) {
                var frames = CombatReplay.compare(type.id(), () -> run(helper, type, List.of(),
                        type.maxHealth() * .4, 1, 41, true, WarlockAugments.AWAKENING));
                if (!frames.getFirst().awakened() || (type == RANGED_WARLOCK_TOWER
                        && frames.get(20).hp() <= frames.get(19).hp())) {
                    throw new AssertionError("Missing awakening or regeneration " + frames.getLast());
                }
                var fatal = CombatReplay.compare("fatal", () -> run(helper, type, List.of(),
                        400, 1, 1, false, WarlockAugments.AWAKENING));
                if (fatal.getFirst().awakened() || fatal.getFirst().hp() > 0) throw new AssertionError("Revived by awakening");
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private record Carry(double hp, double max, double damage, long interval, long total, long round,
                         double rawHealth, double rawDamage, double defense, double steal, boolean awakened, long kills) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void permanentGrowthAndTheUnlockingKill(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            var abilities = new LinkedHashMap<>(defaults.abilities());
            var ranged = new LinkedHashMap<>(abilities.get(RANGED_WARLOCK_TOWER.id()));
            ranged.put("healthThreshold", 10.);
            ranged.put("damageThreshold", 1.);
            ranged.put("lifeStep", .1);
            ranged.put("lifeCap", .08);
            abilities.put(RANGED_WARLOCK_TOWER.id(), ranged);
            TowerBalanceRuntime.apply(new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), abilities));
            var frames = CombatReplay.compare("warlock history", () -> twoWaves(helper));
            var first = frames.getFirst();
            var next = frames.getLast();
            if (first.round() != 10 || first.interval() != 5 || first.defense() != .15 || first.awakened()
                    || next.total() != 10 || next.round() != 0 || next.defense() != 0 || next.interval() != 20
                    || next.steal() != .08 || next.max() >= first.max() || next.rawHealth() != 17.5 || next.rawDamage() != 2.5
                    || next.kills() != 1400 || !next.awakened() || next.hp() != next.max()) {
                throw new AssertionError("Lost or incorrectly carried Warlock stats " + frames);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static List<Carry> twoWaves(GameTestHelper helper) {
        try (var f = new Fixture(helper)) {
            var core = new WarlockTower(RANGED_WARLOCK_TOWER, f.owner, TeamId.RED, 1, f.position(0));
            f.add(core);
            var donors = new ArrayList<WarlockSacrificeTower>();
            for (int i = 0; i < 10; i++) {
                var donor = new WarlockSacrificeTower(T1_RANGED_SLAVE, f.owner, TeamId.RED, 1, f.position(1 + i % 6));
                donors.add(donor);
                f.add(donor);
            }
            var frames = new ArrayList<Carry>();
            try {
                for (int i = 0; i < 1399; i++) WarlockAwakeningProgress.recordKill(f.owner);
                f.lane.markWaveStarted(1);
                var actor = f.entity(core);
                try (var match = CombatRuntime.enabled() ? CombatRuntime.match(12) : null) {
                    if (match != null) {
                        add(match, f, core);
                        for (var tower : donors) match.sleep(add(match, f, tower), 100);
                        int hitter = match.spawn(new CombatMatch.Unit(UUID.randomUUID(), true, 1, 0, 1, 0, actor.getX() + 40,
                                actor.getY(), actor.getZ(), 1000, 1000, 45, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                        match.forcedTarget(hitter, 0);
                        match.sleep(0, 100);
                    }
                    for (int i = 0; i < 10; i++) {
                        core.tick(f.lane);
                        core.isDestroyed(f.lane);
                        actor.applyTransferredDamage(core.modifyIncomingDamage(actor, actor.damageSources().generic(), 1000));
                        if (match != null) match.step();
                        var frame = checkCarry(f, core, match);
                        if (i == 9) frames.add(frame);
                    }
                }
                f.lane.resetForRound();
                for (var tower : donors) f.lane.removeTower(tower);
                f.lane.markWaveStarted(2);
                core.syncHealth(Math.floor(core.currentMaxHealth() * .39));
                core.onStateChanged(f.lane);
                var e = f.entity(core);
                var target = f.target(e.position().add(1, 0, 0), 1);
                try (var match = CombatRuntime.enabled() ? CombatRuntime.match(2) : null) {
                    if (match != null) {
                        add(match, f, core);
                        match.spawn(new CombatMatch.Unit(target.getUUID(), true, 1, 0, 1, 1, target.getX(), target.getY(),
                                target.getZ(), 1, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                    }
                    core.tick(f.lane);
                    core.isDestroyed(f.lane);
                    new TowerAttackMonsterGoal(e).tick();
                    if (target.runtimeMonster().health() > 0 || !WarlockAwakeningProgress.recordKill(f.owner)) {
                        throw new AssertionError("Expected the unlocking kill");
                    }
                    WarlockTower.onAwakeningUnlocked(f.lane, f.owner);
                    if (match != null) match.step();
                    frames.add(checkCarry(f, core, match));
                }
            } finally {
                WarlockAwakeningProgress.clear(f.owner);
            }
            return frames;
        }
    }

    private static Carry checkCarry(Fixture f, WarlockTower core, CombatMatch match) {
        var progress = core.progressionSnapshot();
        var actor = f.entity(core);
        var frame = new Carry(core.health(), core.currentMaxHealth(), actor.attackDamageAmount(null), actor.attackIntervalTicks(),
                progress.totalSacrificeCount(), progress.roundSacrificeCount(), core.rawHealthBonus(), core.rawDamageBonus(),
                core.damageReduction(), new WarlockCombat(WarlockConfig.RUNTIME).lifeStealRatio(core),
                core.awakenedThisRound(), progress.awakening().kills());
        if (match != null) {
            var out = match.state(0);
            var actual = new Carry(out.health(), out.effectiveMaxHealth(), out.warlock().attack(), out.warlock().interval(),
                    out.warlock().total(), out.warlock().round(), out.warlock().permanentHealth() + out.warlock().roundHealth(),
                    out.warlock().permanentDamage() + out.warlock().roundDamage(), out.warlock().reduction(), out.warlock().steal(),
                    out.warlock().awakened(), out.warlock().kills());
            if (!frame.equals(actual) || progress.awakening().unlocked() != out.warlock().unlocked()) {
                throw new AssertionError("Warlock history java=" + frame + " rust=" + actual);
            }
        }
        return frame;
    }

    private static int add(CombatMatch match, Fixture f, EntityBackedTower tower) {
        var e = f.entity(tower);
        var t = tower.type();
        return match.warlockTower(new CombatMatch.Unit(e.getUUID(), false, 1, 0, t.attackIntervalTicks(), 0,
                e.getX(), e.getY(), e.getZ(), tower.maxHealth(), t.damage(), t.range(), 0, 0, 0, tower.aggroPriority()), tower, e);
    }

    private static List<Frame> run(GameTestHelper helper, TowerType type, List<TowerType> donors, double hit,
                                   int hits, int ticks, boolean partner, String... cards) {
        try (var f = new Fixture(helper, cards)) {
            var core = new WarlockTower(type, f.owner, TeamId.RED, 1, f.position(0));
            var board = new ArrayList<EntityBackedTower>();
            board.add(core);
            for (var d : donors) board.add(new WarlockSacrificeTower(d, f.owner, TeamId.RED, 1, f.position(board.size())));
            var peer = partner ? new WarlockTower(type, f.owner, TeamId.RED, 1, f.position(6)) : null;
            if (partner) board.add(peer);
            board.forEach(f::add);
            for (var tower : board) {
                tower.syncHealth(tower.currentMaxHealth());
                tower.onStateChanged(f.lane);
            }
            f.lane.markWaveStarted(1);
            var actor = f.entity(core);
            var main = f.target(actor.position().add(1, 0, 0), 50000);
            main.runtimeMonster().syncLaneProgress(.6);
            var second = f.target(main.position().add(0, 0, .125), 50000);
            var goal = new TowerAttackMonsterGoal(actor);
            var trace = new ArrayList<Frame>();
            int n = board.size();
            try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 2 + hits) : null) {
                if (match != null) {
                    for (var tower : board) {
                        int slot = add(match, f, tower);
                        if (tower != core) match.sleep(slot, ticks + 1);
                    }
                    for (var enemy : List.of(main, second)) {
                        int slot = match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, 1, 0, 1, 0, enemy.getX(),
                                enemy.getY(), enemy.getZ(), 50000, 0, 0, 0, 0, 0, enemy.runtimeMonster().targetPriorityScore()),
                                CombatMatch.Skills.NONE);
                        match.sleep(slot, ticks + 1);
                    }
                    // Remote one-shot attackers keep the incoming hit schedule independent of pet debuffs.
                    for (int i = 0; i < hits; i++) {
                        int slot = match.spawn(new CombatMatch.Unit(UUID.randomUUID(), true, 1, 0, 500, 0, actor.getX() + 40,
                                actor.getY(), actor.getZ(), 1000, hit, 45, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                        match.sleep(slot, i);
                        match.forcedTarget(slot, 0);
                    }
                }
                for (int tick = 1; tick <= ticks; tick++) {
                    for (var tower : f.lane.towers()) tower.tick(f.lane);
                    // Match PlayerLane.tickTowers and its syncTowerStates pass before entity AI runs.
                    for (var tower : f.lane.towers()) {
                        if (tower.isDestroyed(f.lane) && tower instanceof WarlockTower) {
                            throw new AssertionError("Unexpected core death before tick " + tick);
                        }
                    }
                    goal.tick();
                    if (tick <= hits) {
                        var source = actor.damageSources().generic();
                        actor.applyTransferredDamage(core.modifyIncomingDamage(actor, source, (float) hit));
                    }
                    var prog = core.progressionSnapshot();
                    int consumed = 0;
                    for (int i = 0; i < donors.size(); i++) if (board.get(i + 1).health() <= 0) consumed |= 1 << i;
                    var frame = new Frame(core.health(), core.currentMaxHealth(), actor.attackDamageAmount(main),
                            actor.attackIntervalTicks(), prog.totalSacrificeCount(), prog.roundSacrificeCount(),
                            core.rawHealthBonus(), core.rawDamageBonus(), core.awakenedThisRound(), core.damageReduction(),
                            core.splashRadius(), new WarlockCombat(WarlockConfig.RUNTIME).lifeStealRatio(core),
                            main.runtimeMonster().health(), second.runtimeMonster().health(), peer == null ? 0 : peer.health(),
                            peer == null ? 0 : peer.currentMaxHealth(), consumed);
                    trace.add(frame);
                    if (match == null) continue;
                    match.step();
                    var out = match.state(0);
                    int mask = 0;
                    for (int i = 0; i < donors.size(); i++) if (match.state(i + 1).health() <= 0) mask |= 1 << i;
                    var other = partner ? match.state(n - 1) : null;
                    var actual = new Frame(out.health(), out.effectiveMaxHealth(), out.warlock().attack(), out.warlock().interval(),
                            out.warlock().total(), out.warlock().round(), out.warlock().permanentHealth() + out.warlock().roundHealth(),
                            out.warlock().permanentDamage() + out.warlock().roundDamage(), out.warlock().awakened(),
                            out.warlock().reduction(), out.warlock().splash(), out.warlock().steal(), match.state(n).health(),
                            match.state(n + 1).health(), partner ? other.health() : 0, partner ? other.effectiveMaxHealth() : 0, mask);
                    if (!frame.equals(actual) || partner && other.warlock().round() != 0) {
                        throw new AssertionError(type.id() + " tick=" + tick + " java=" + frame + " rust=" + actual);
                    }
                }
            }
            return trace;
        }
    }
}
