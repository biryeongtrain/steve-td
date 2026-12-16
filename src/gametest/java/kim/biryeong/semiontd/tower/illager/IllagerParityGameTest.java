package kim.biryeong.semiontd.tower.illager;

import static kim.biryeong.semiontd.tower.illager.IllagerTowers.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.job.IllagerTowerJob;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class IllagerParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private static final List<TowerType> ALL = List.of(T1_VINDICATOR, T2_VINDICATOR_CAPTAIN, T3_RAVAGER,
            T1_PILLAGER, T2_PILLAGER_CAPTAIN_SINGLE, T2_PILLAGER_CAPTAIN_SPLASH, T3_EVOKER_SINGLE,
            T3_EVOKER_SPLASH, T1_VEX, T2_WITCH_LOW, T2_WITCH_HIGH, T3_ILLUSIONER_LOW, T3_ILLUSIONER_HIGH);
    private enum Scenario { BASE, AMBUSH, TRANSFER, GAUGE, GRAND }
    private record Actor(double hp, long target, long interval, boolean used, double damage, double speed, double reduction) {}
    private record Enemy(double hp, double mark, long duration, double force, double omen) {}
    private record Frame(long count, boolean active, long gauge, long extra, long pending, List<Actor> actors, List<Enemy> enemies) {}

    @GameTest(structure = ARENA)
    public void allPoliciesWithAndWithoutAmbush(GameTestHelper helper) {
        for (var type : ALL) {
            for (var mode : List.of(Scenario.BASE, Scenario.AMBUSH)) {
                var frames = CombatReplay.compare(type.id() + mode,
                        () -> run(helper, List.of(type), mode, mode == Scenario.BASE ? 26 : 162, false));
                if (frames.getFirst().actors().getFirst().target() < 0
                        || frames.getFirst().active() != (mode == Scenario.AMBUSH)) {
                    throw new AssertionError("Invalid raid state for " + type.id());
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void packagedAndDefaultRaidSettingsWithForcedTargets(GameTestHelper helper) {
        var board = List.of(T3_ILLUSIONER_LOW, T3_EVOKER_SPLASH, T3_EVOKER_SINGLE, T3_ILLUSIONER_HIGH);
        var defaults = CombatReplay.compare("default", () -> run(helper, board, Scenario.AMBUSH, 41, false));
        var pack = CombatReplay.compare("pack", () -> run(helper, board, Scenario.AMBUSH, 41, true));
        if (defaults.equals(pack) || defaults.getFirst().actors().get(1).target() != 1
                || pack.getFirst().actors().getFirst().damage() != .32) {
            throw new AssertionError("Expected separate raid settings and forced focus");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void markTransferAndOmenDamageDoNotRecurse(GameTestHelper helper) {
        var frames = CombatReplay.compare("transfer",
                () -> run(helper, List.of(T1_VEX, T1_PILLAGER), Scenario.TRANSFER, 7, true));
        var first = frames.getFirst().enemies();
        if (first.getFirst().hp() != 0 || first.get(1).omen() != .2 || first.get(1).mark() != .2
                || first.get(4).hp() != 5000) throw new AssertionError("Transfer did not stop at three " + first);
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void delayedGaugeAndOverflowVolleyDoNotTriggerExtraGauge(GameTestHelper helper) {
        var board = List.of(T1_PILLAGER, T1_VINDICATOR);
        var wave = CombatReplay.compare("kills", () -> run(helper, board, Scenario.GAUGE, 27, false));
        if (wave.getFirst().active() || !wave.get(1).active() || wave.get(1).actors().getFirst().damage() != 0
                || wave.get(2).actors().getFirst().damage() <= 0) throw new AssertionError("Unexpected activation tick");
        var grand = CombatReplay.compare("grand", () -> run(helper, board, Scenario.GRAND, 25, false));
        if (grand.get(1).pending() != 1 || grand.get(2).pending() != 0 || grand.get(2).extra() != 2) {
            throw new AssertionError("Expected exactly one volley and preserved overflow " + grand.get(2));
        }
        helper.succeed();
    }

    private static TowerBalanceConfig pack() {
        var d = TowerBalanceConfig.defaultConfig();
        var abilities = new HashMap<>(d.abilities());
        var raid = new HashMap<>(abilities.get("illager_raid"));
        raid.put("damagePercentPerTower", .08);
        raid.put("attackSpeedPercentPerTower", .04);
        raid.put("damageBonusCap", 1.);
        raid.put("attackSpeedBonusCap", .4);
        abilities.put("illager_raid", raid);
        var single = new HashMap<>(abilities.get(T3_EVOKER_SINGLE.id()));
        single.put("markDamageTakenBonus", .12);
        abilities.put(T3_EVOKER_SINGLE.id(), single);
        var splash = new HashMap<>(abilities.get(T3_EVOKER_SPLASH.id()));
        splash.put("splashRadius", 1.75);
        abilities.put(T3_EVOKER_SPLASH.id(), splash);
        return new TowerBalanceConfig(d.towers(), d.upgradeCosts(), abilities);
    }

    private static AugmentSnapshot cards(Scenario mode) {
        List<String> ids = switch (mode) {
            case BASE, GAUGE -> List.of();
            case TRANSFER -> List.of("job_illager_towers_s", IllagerTower.NEXT_TARGET);
            case GRAND -> List.of(IllagerRaidStates.AMBUSH, IllagerRaidStates.GRAND_RAID);
            case AMBUSH -> List.of("job_illager_towers_s", IllagerRaidStates.AMBUSH, IllagerTower.NEXT_TARGET, IllagerRaidStates.GRAND_RAID);
        };
        return new AugmentSnapshot(AugmentConfig.defaults(), ids.stream().map(card -> new PlayerAugmentState.Selection(
                5, AugmentRarity.GOLD, card, PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, Scenario mode, int ticks, boolean pack) {
        var previous = TowerBalanceRuntime.current();
        var lane = IllagerAugmentsGameTest.lane(helper);
        if (pack) TowerBalanceRuntime.apply(pack());
        var player = new SemionPlayer(lane.ownerPlayer(), "raid", lane.teamId(), lane.laneId(),
                new PlayerEconomy(EconomyConfig.defaultConfig()));
        player.assignJob(new IllagerTowerJob());
        var players = Map.of(lane.ownerPlayer(), player);
        var towers = new ArrayList<IllagerTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int n = board.size();
        double[] hp = switch (mode) {
            case TRANSFER -> new double[] {9, 5000, 5000, 5000, 5000};
            case GAUGE, GRAND -> new double[] {1, 2000};
            default -> new double[] {20000, 10000, 30000};
        };
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + hp.length) : null) {
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var factory = ProductionTowerCatalog.entry(type).orElseThrow().factory();
                var cell = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 4 + i)));
                var tower = (IllagerTower) factory.create(type, lane.ownerPlayer(), lane.teamId(), lane.laneId(), cell, cell);
                lane.addTower(tower);
                var a = tower.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                towers.add(tower);
                actors.add(a);
            }
            lane.assignAugmentSnapshot(cards(mode));
            IllagerRaidStates.onWaveStarted(lane);
            var raid = IllagerRaidStates.get(lane.ownerPlayer()).orElseThrow();
            if (mode == Scenario.GAUGE) raid.addGauge(99, 100);
            if (mode == Scenario.GRAND) raid.addExtraGauge(49);
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                t.onWaveStarted(lane, 1);
                var a = actors.get(i);
                if (match != null) {
                    match.illagerTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0, t.type().attackIntervalTicks(), 0,
                            a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(), t.type().damage(), t.type().range(),
                            0, 0, 0, t.aggroPriority()), t, true);
                }
            }
            var goals = actors.stream().map(TowerAttackMonsterGoal::new).toList();
            for (int i = 0; i < hp.length; i++) {
                var pos = actors.getFirst().position().add(.65 + i * .55, 0, .25);
                var e = IllagerAugmentsGameTest.target(helper, lane, pos, hp[i], i == 2);
                e.runtimeMonster().syncLaneProgress(.95 - .15 * i);
                enemies.add(e);
            }
            if (match != null) for (int i = 0; i < hp.length; i++) {
                var e = enemies.get(i);
                var m = e.runtimeMonster();
                int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 20, 0,
                        e.getX(), e.getY(), e.getZ(), hp[i], 0, 0, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                int order = (int) enemies.stream().filter(o -> o.runtimeMonster().logicalId().compareTo(m.logicalId()) < 0).count();
                match.illagerEnemy(slot, m.ownerPlayer().isPresent(), order);
                match.sleep(slot, 500);
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var t : towers) t.tick(lane);
                IllagerRaidStates.tick(lane);
                for (var t : towers) if (t.isDestroyed(lane) && t.notifyDeath(lane)) IllagerRaidStates.onTowerDeath(lane, t);
                for (var e : enemies) {
                    var m = e.runtimeMonster();
                    if (m.health() <= 0 && lane.activeMonsters().remove(m)) {
                        AugmentCombat.withKillOrigin(m, () -> IllagerRaidStates.onMonsterKilled(players, m));
                    } else if (m.health() > 0) m.tickSurvivalScaling(MonsterScalingConfig.defaultConfig(), tick);
                }
                for (var goal : goals) goal.tick();
                var units = new ArrayList<Actor>();
                var foes = new ArrayList<Enemy>();
                for (int i = 0; i < n; i++) {
                    var a = actors.get(i);
                    units.add(new Actor(towers.get(i).health(), enemies.indexOf(a.currentAttackTarget()), a.attackIntervalTicks(),
                            towers.get(i).omenUsed(), a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION)));
                }
                for (var e : enemies) {
                    var m = e.runtimeMonster();
                    var mark = IllagerMarks.activeMark(m, lane.ownerPlayer()).orElse(null);
                    foes.add(new Enemy(m.health(), mark == null ? 0 : mark.damageTakenBonus(),
                            mark == null ? 0 : mark.expiresAtMonsterTick() - m.activeTicks() + 1,
                            mark == null ? 0 : mark.forceTargetRadius(), IllagerMarks.omenBonus(m, lane.ownerPlayer())));
                }
                var frame = new Frame(raid.roundStartTowerCount(), raid.active(), raid.gauge(), raid.extraGauge(),
                        raid.pendingVolleys(), units, foes);
                frames.add(frame);
                if (match != null) {
                    match.step();
                    var actual = snapshot(match, n, hp.length);
                    if (!frame.equals(actual)) throw new AssertionError(board.getFirst().id() + " " + mode
                            + " tick=" + tick + " java=" + frame + " rust=" + actual);
                }
                for (var a : actors) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            IllagerAugmentsGameTest.cleanup(lane, enemies);
            TowerBalanceRuntime.apply(previous);
        }
    }

    private static Frame snapshot(CombatMatch match, int n, int count) {
        var units = new ArrayList<Actor>();
        var foes = new ArrayList<Enemy>();
        for (int i = 0; i < n; i++) {
            var out = match.state(i);
            var a = out.illager();
            long j = out.target() - n;
            units.add(new Actor(out.health(), j < 0 || match.state(out.target()).health() <= 0 ? -1 : j,
                    a.period(), a.used(), a.attack(), a.speed(), a.defense()));
        }
        for (int j = 0; j < count; j++) {
            var out = match.state(n + j);
            var e = out.illager();
            foes.add(new Enemy(out.health(), e.bonus(), e.markLeft(), e.force(), e.omen()));
        }
        var raid = match.state(0).illager();
        return new Frame(raid.count(), raid.active(), raid.gauge(), raid.extra(), raid.pending(), units, foes);
    }
}
