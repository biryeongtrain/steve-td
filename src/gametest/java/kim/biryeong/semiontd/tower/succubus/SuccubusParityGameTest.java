package kim.biryeong.semiontd.tower.succubus;

import static kim.biryeong.semiontd.tower.succubus.SuccubusTowers.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class SuccubusParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { TIER, REST, LUCID, NIGHTMARE, INFECTION, WALK, EXECUTE, ABSORB, COUNTER }

    private record Member(double hp, double max, int target, SuccubusDreams.Counters status, long action,
                          long hits, double received, double power, double haste, long kills, double damage, double health) {}
    private record Enemy(double hp, SuccubusDreams.Counters status, double slow, double fatigue) {}
    private record Frame(List<Member> units, List<Enemy> foes) {}

    @GameTest(structure = ARENA)
    public void allTiersWithDefaultAndPackAbilities(GameTestHelper helper) {
        var boards = List.of(List.of(SLEEPWALKER_T1, DREAM_DUST_T1, NIGHTMARE_T1, LULLABY_T1),
                List.of(SLEEPWALKER_T2, DREAM_DUST_T2, NIGHTMARE_T2, LULLABY_T2),
                List.of(SLEEPWALKER_T3, DREAM_DUST_T3, NIGHTMARE_T3, LULLABY_T3, SUCCUBUS));
        for (boolean pack : new boolean[]{false, true}) {
            for (var board : boards) {
                var frames = CombatReplay.compare(board.getFirst().id() + pack,
                        () -> run(helper, board, Mode.TIER, 74, pack));
                var first = frames.getFirst();
                if (first.units().get(3).action() <= 0 || first.foes().getFirst().slow() <= 0
                        || frames.getLast().foes().getFirst().hp() >= 50000) {
                    throw new AssertionError("Expected pulse, slowdown and attacks");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void sleepingAttackAndLucidDream(GameTestHelper helper) {
        var board = List.of(DREAM_DUST_T1);
        var rest = CombatReplay.compare("sleeping attack", () -> run(helper, board, Mode.REST, 42, false));
        var lucid = CombatReplay.compare("lucid dream", () -> run(helper, board, Mode.LUCID, 42, false));
        if (rest.get(38).foes().getFirst().hp() != 50000 || rest.get(39).foes().getFirst().hp() >= 50000
                || rest.get(39).units().getFirst().status().immunity() != 60
                || lucid.getFirst().units().getFirst().status().sleep() != 0
                || lucid.getFirst().units().getFirst().power() <= rest.getFirst().units().getFirst().power()) {
            throw new AssertionError("Expected attack on wake and enhanced lucid stacks");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void wakingDamageAndImmunityBlockImmediateRestacking(GameTestHelper helper) {
        var board = List.of(NIGHTMARE_T3);
        var first = CombatReplay.compare("wake", () -> run(helper, board, Mode.NIGHTMARE, 20, false));
        var second = CombatReplay.compare("wake pack", () -> run(helper, board, Mode.NIGHTMARE, 20, true));
        if (first.getFirst().foes().getFirst().status().immunity() != 60
                || first.getFirst().foes().get(1).status().stacks() != 2
                || second.getFirst().foes().get(1).hp() >= first.getFirst().foes().get(1).hp()) {
            throw new AssertionError("Expected spread before secondary magic damage");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void twoVictimContagionAndSleepingEnemyAttacks(GameTestHelper helper) {
        var infection = CombatReplay.compare("contagion", () -> run(helper, List.of(NIGHTMARE_T3),
                Mode.INFECTION, 6, false));
        var walks = CombatReplay.compare("sleepwalking", () -> run(helper, List.of(LULLABY_T1), Mode.WALK, 22, false));
        if (infection.getFirst().foes().stream().filter(e -> e.status().depth() == 1).count() != 2
                || walks.get(18).foes().stream().anyMatch(e -> e.hp() != 50000)
                || walks.get(19).foes().stream().mapToDouble(e -> 50000 - e.hp()).sum() != 45) {
            throw new AssertionError("Missing contagion or three sleeping enemy attacks");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void absorbDirectKillAndExecuteAtConfiguredSleepCount(GameTestHelper helper) {
        var board = List.of(SUCCUBUS);
        var direct = CombatReplay.compare("absorb", () -> run(helper, board, Mode.ABSORB, 34, false));
        var two = CombatReplay.compare("execute pack", () -> run(helper, board, Mode.EXECUTE, 162, true));
        var three = CombatReplay.compare("execute", () -> run(helper, board, Mode.EXECUTE, 322, false));
        if (direct.getFirst().units().getFirst().kills() != 1 || two.getLast().units().getFirst().kills() != 1
                || three.get(161).units().getFirst().kills() != 0 || three.getLast().units().getFirst().kills() != 1) {
            throw new AssertionError("Missing execution or absorption");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void counterReductionAndSelfDreamUseActualHealthLoss(GameTestHelper helper) {
        for (var type : List.of(SLEEPWALKER_T1, SLEEPWALKER_T2, SLEEPWALKER_T3)) {
            for (boolean pack : new boolean[]{false, true}) {
                var frames = CombatReplay.compare("counter " + type.id() + pack,
                        () -> run(helper, List.of(type), Mode.COUNTER, 4, pack));
                var f = frames.getFirst();
                if (f.units().getFirst().status().stacks() < 1 || f.foes().getFirst().status().stacks() <= 1) {
                    throw new AssertionError("Missing counter or self dream");
                }
            }
        }
        helper.succeed();
    }

    private static TowerBalanceConfig pack() {
        var config = TowerBalanceConfig.defaultConfig();
        var stats = new HashMap<>(config.towers());
        var abilities = new HashMap<>(config.abilities());
        Map.of(LULLABY_T1, 6., LULLABY_T2, 6., LULLABY_T3, 60.).forEach((type, range) -> {
            var v = config.statsFor(type);
            stats.put(type.id(), new TowerBalanceConfig.TowerStats(v.mineralCost(), v.maxHealth(), range,
                    v.damage(), v.attackIntervalTicks(), v.aggroPriority()));
        });
        for (var entry : Map.of("succubus_global", Map.of("monsterWakeBonusDamage", .25, "executionSleepCount", 2.),
                SLEEPWALKER_T2.id(), Map.of("dreamDamageReduction", .2),
                SLEEPWALKER_T3.id(), Map.of("dreamDamageReduction", .3),
                NIGHTMARE_T1.id(), Map.of("sleepingDamageBonus", .25),
                NIGHTMARE_T2.id(), Map.of("sleepingDamageBonus", .5),
                NIGHTMARE_T3.id(), Map.of("minimumStacks", 1., "sleepingDamageBonus", .75)).entrySet()) {
            var values = new HashMap<>(abilities.get(entry.getKey()));
            values.putAll(entry.getValue());
            abilities.put(entry.getKey(), values);
        }
        return new TowerBalanceConfig(stats, config.upgradeCosts(), abilities);
    }

    private static AugmentSnapshot cards(Mode mode) {
        List<String> ids = switch (mode) {
            case INFECTION -> List.of("g2");
            case LUCID -> List.of("s", "g1");
            case REST -> List.of("s");
            case WALK -> List.of("p");
            default -> List.of();
        };
        return new AugmentSnapshot(AugmentConfig.defaults(), ids.stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_succubus_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, Mode mode, int ticks, boolean pack) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(pack ? pack() : TowerBalanceConfig.defaultConfig());
        UUID owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        var towers = new ArrayList<SuccubusTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int count = mode == Mode.WALK || mode == Mode.INFECTION ? 5 : 3;
        int n = board.size();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var pos = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 4 + i)));
                var t = new SuccubusTower(type, owner, TeamId.RED, 1, pos, pos);
                lane.addTower(t);
                t.onWaveStarted(lane, 1);
                var a = t.entity(lane);
                a.setNoAi(true);
                a.setNoGravity(true);
                actors.add(a);
                towers.add(t);
            }
            lane.assignAugmentSnapshot(cards(mode));
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                var a = actors.get(i);
                if (match != null) match.dreamTower(new CombatMatch.Unit(a.getUUID(), false, 1, 1,
                        t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                        t.type().damage(), t.type().range(), 0, 0, 0, t.aggroPriority()), t);
            }
            var goals = actors.stream().map(TowerAttackMonsterGoal::new).toList();
            for (int j = 0; j < count; j++) {
                boolean counter = mode == Mode.COUNTER && j == 0;
                var pos = actors.getFirst().position().add(.85 + j * .16 + j * j * .05, 0, 0);
                double hp = j == 0 ? switch (mode) {
                    case NIGHTMARE -> 150;
                    case INFECTION, ABSORB -> 10;
                    case EXECUTE -> 10000;
                    default -> 50000;
                } : 50000;
                var m = new Monster("dream_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, counter ? 100 : 10, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setNoAi(true);
                e.setNoGravity(true);
                e.setPos(pos);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), pos.x, pos.y, pos.z);
                m.syncLaneProgress(.95 - .1 * j);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 20, 0,
                            pos.x, pos.y, pos.z, hp, m.attackDamage(), counter ? 4 : 0, 0, 0, 0, m.targetPriorityScore()),
                            CombatMatch.Skills.NONE);
                    if (counter) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            var first = towers.getFirst();
            for (int tick = 1; tick <= ticks; tick++) {
                if (tick == 1 && (mode == Mode.REST || mode == Mode.LUCID)) {
                    SuccubusDreams.add(first, lane, first, 10);
                    if (match != null) match.addDream(0, 0, 10);
                }
                if (tick == 1 && (mode == Mode.INFECTION || mode == Mode.NIGHTMARE || mode == Mode.COUNTER
                        || mode == Mode.WALK) || mode == Mode.EXECUTE && (tick - 1) % 160 == 0) {
                    for (int j = 0; j < (mode == Mode.WALK ? 4 : 1); j++) {
                        int amount = mode == Mode.COUNTER ? 1 : 10;
                        SuccubusDreams.add(enemies.get(j), lane, first, amount);
                        if (match != null) match.addDream(0, n + j, amount);
                    }
                }
                SuccubusDreams.tick(lane);
                for (var t : towers) t.tick(lane);
                for (var t : towers) if (t.isDestroyed(lane)) t.notifyDeath(lane);
                for (int i = 0; i < n; i++) if (actors.get(i).isAlive()) goals.get(i).tick();
                if (mode == Mode.COUNTER && tick == 1) {
                    var a = actors.getFirst();
                    var source = helper.getLevel().damageSources().mobAttack(enemies.getFirst());
                    a.hurtIgnoringReductions(source, first.modifyIncomingDamage(a, source, 100));
                }
                var members = new ArrayList<Member>();
                for (int i = 0; i < n; i++) {
                    var a = actors.get(i);
                    var t = towers.get(i);
                    boolean hero = SuccubusTowers.isSuccubus(t.type());
                    members.add(new Member(t.health(), t.currentMaxHealth(), enemies.indexOf(a.currentAttackTarget()),
                            SuccubusDreams.counters(t), t.cooldownTicksRemaining(), t.attackCount(), t.damageTowardSelfDream(),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                            hero ? SuccubusAbsorption.kills(owner) : 0, hero ? SuccubusAbsorption.attack(owner) : 0,
                            hero ? SuccubusAbsorption.health(owner) : 0));
                }
                var foes = enemies.stream().map(e -> new Enemy(e.runtimeMonster().health(), SuccubusDreams.counters(e),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION))).toList();
                frames.add(new Frame(members, foes));
                if (match != null) {
                    match.step();
                    for (int i = 0; i < n; i++) {
                        var out = match.state(i);
                        var s = out.dream();
                        int target = out.target() < 0 || match.state(out.target()).health() <= 0 ? -1 : out.target() - n;
                        var actual = new Member(out.health(), out.effectiveMaxHealth(), target, counters(s), s.action(),
                                s.attacks(), s.selfDamage(), s.power(), s.haste(), s.absorbed(), s.storedDamage(), s.storedHealth());
                        check(mode, first.type(), tick, i, members.get(i), actual);
                    }
                    for (int j = 0; j < count; j++) {
                        var out = match.state(n + j);
                        var s = out.dream();
                        var actual = new Enemy(out.health(), counters(s), s.slow(), s.fatigue());
                        check(mode, first.type(), tick, n + j, foes.get(j), actual);
                    }
                }
                for (var a : actors) if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            SuccubusDreams.clearLane(lane);
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            SuccubusAbsorption.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static SuccubusDreams.Counters counters(CombatMatch.DreamState s) {
        return new SuccubusDreams.Counters(s.stacks(), s.left(), s.sleep(), s.immunity(), s.times(), s.lost(),
                s.depth(), s.progress());
    }

    private static void check(Mode mode, TowerType type, int tick, int slot, Object java, Object rust) {
        if (!java.equals(rust)) {
            throw new AssertionError(mode + " " + type.id() + " tick=" + tick + " slot=" + slot + " java=" + java + " rust=" + rust);
        }
    }
}
