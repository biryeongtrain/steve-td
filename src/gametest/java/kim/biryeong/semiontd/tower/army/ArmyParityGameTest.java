package kim.biryeong.semiontd.tower.army;

import static kim.biryeong.semiontd.tower.army.ArmyTowers.*;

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
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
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

public final class ArmyParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { BASE, PACK, VETERAN, PROMOTION, DISCHARGE, RESERVES }
    private record Member(double hp, int target, long service, long rank, long gain, long kills,
                          boolean promoted, long veteran, double damage, double speed) {}
    private record Frame(List<Member> units, List<Double> enemies) {}
    private record Trace(List<Frame> frames, List<Integer> service, boolean ticket, double medals) {}

    @GameTest(structure = ARENA)
    public void allThirteenTowersServiceAndGuardMitigation(GameTestHelper helper) {
        for (var type : ArmyTowers.all()) {
            var board = List.of(type, RECRUIT, CLERK);
            var result = CombatReplay.compare(type.id(), () -> run(helper, board, Mode.BASE, 46));
            var first = result.frames().getFirst().units().getFirst();
            var base = TowerBalanceRuntime.resolve(type, TowerBalanceConfig.defaultConfig());
            int expected = switch (type.id()) {
                case "army_outpost_chief_t3" -> 0;
                case "army_gop_sentry_t2" -> 1;
                case "army_drill_sergeant_t2" -> 4;
                case "army_clerk_t1", "army_quartermaster_t2" -> 3;
                default -> 2;
            };
            if (first.hp() >= base.maxHealth() || result.service().get(1) != expected) {
                throw new AssertionError(type.id() + " initial=" + base.maxHealth() + " hit=" + first
                        + " service=" + result.service().get(1) + " expected=" + expected);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void packHealthAndReductionForAllSentries(GameTestHelper helper) {
        for (var type : List.of(GUARD, MILITARY_POLICE, MP_COMMANDER, GOP_SENTRY, OUTPOST_CHIEF)) {
            var board = List.of(type, RECRUIT, DRILL_SERGEANT);
            var traces = CombatReplay.compare("army pack " + type.id(), () -> run(helper, board, Mode.PACK, 41));
            var base = TowerBalanceRuntime.resolve(type, TowerBalanceConfig.defaultConfig());
            if (traces.frames().getFirst().units().getFirst().hp() <= base.maxHealth()) {
                throw new AssertionError("Missing pack health override " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void veteranCycleUsesSameTypeOnlyAndPreservesCommandClock(GameTestHelper helper) {
        var board = List.of(RECRUIT, RECRUIT, SPECIALIST, GUNNER);
        var trace = CombatReplay.compare("army veteran", () -> run(helper, board, Mode.VETERAN, 91));
        var first = trace.frames().getFirst().units();
        if (first.getFirst().veteran() != 1 || first.get(1).damage() != 0 || first.get(1).speed() != 0
                || trace.frames().stream().noneMatch(f -> f.units().getFirst().veteran() == 2)
                || trace.frames().stream().noneMatch(f -> f.units().getFirst().veteran() == 0)) {
            throw new AssertionError("Missing senior cycle or unexpected command refresh " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void promotionCountsOnlyNaturalWaveAndCapsAtOne(GameTestHelper helper) {
        var trace = CombatReplay.compare("army promotion", () -> run(helper, List.of(BATTERY_CHIEF), Mode.PROMOTION, 33));
        var first = trace.frames().getFirst().units().getFirst();
        if (first.kills() != 3 || !first.promoted() || first.rank() != 1 || trace.service().getFirst() != 3) {
            throw new AssertionError("Expected one promotion after three wave kills " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void endOfWaveServiceMedalsRefundAndTicket(GameTestHelper helper) {
        var board = List.of(PLATOON_LEADER, DRILL_SERGEANT, QUARTERMASTER);
        var trace = CombatReplay.compare("army retirement", () -> run(helper, board, Mode.DISCHARGE, 25));
        if (trace.service().getFirst() != 13 || !trace.ticket() || trace.medals() != 7 * ArmyBalance.MEDAL_DAMAGE_BONUS) {
            throw new AssertionError("Retirement service=" + trace.service() + " ticket=" + trace.ticket()
                    + " bonus=" + trace.medals());
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void reservesRetainOnlyLastTwoAndSkipRankScaling(GameTestHelper helper) {
        var trace = CombatReplay.compare("army reserves", () -> run(helper, List.of(RECRUIT), Mode.RESERVES, 43));
        if (!trace.service().equals(List.of(1, 0, 0))) throw new AssertionError("Unexpected reserve service");
        helper.succeed();
    }

    private static TowerBalanceConfig pack() {
        var config = TowerBalanceConfig.defaultConfig();
        var values = new HashMap<>(config.towers());
        Map.of(GUARD, 322., MILITARY_POLICE, 882., MP_COMMANDER, 1365., GOP_SENTRY, 630., OUTPOST_CHIEF, 1134.)
                .forEach((type, hp) -> {
                    var v = config.statsFor(type);
                    values.put(type.id(), new TowerBalanceConfig.TowerStats(v.mineralCost(), hp, v.range(),
                            v.damage(), v.attackIntervalTicks(), v.aggroPriority()));
                });
        var abilities = new HashMap<>(config.abilities());
        var guard = new HashMap<>(abilities.get(MP_COMMANDER.id()));
        guard.put("damageReduction", .25);
        abilities.put(MP_COMMANDER.id(), guard);
        return new TowerBalanceConfig(values, config.upgradeCosts(), abilities);
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static AugmentSnapshot cards(Mode mode) {
        if (mode == Mode.BASE || mode == Mode.PACK) return AugmentSnapshot.none();
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "g2", "p").stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_army_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static Trace run(GameTestHelper helper, List<TowerType> board, Mode mode, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(mode == Mode.PACK ? pack() : TowerBalanceConfig.defaultConfig());
        UUID owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        ArmyStates.beginRound(owner, 6);
        ArmyStates.awardMedal(owner, 5.5);
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int count = mode == Mode.PROMOTION ? 7 : 3;
        int n = board.size() + (mode == Mode.RESERVES ? 2 : 0);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < board.size(); i++) {
                var pos = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 4 + i)));
                var t = new ArmyTower(TowerBalanceRuntime.resolve(board.get(i)), owner, TeamId.RED, 1, pos);
                t.recordPlacementEconomy(t.type().mineralCost(), 5);
                lane.addTower(t);
                if (i == 0 && (mode == Mode.VETERAN || mode == Mode.DISCHARGE)) {
                    for (int r = 0; r < 3; r++) t.promoteOneRank(lane);
                }
            }
            lane.assignAugmentSnapshot(cards(mode));
            if (mode == Mode.RESERVES) {
                int index = 0;
                for (var type : List.of(SPECIALIST, GUNNER, RECRUIT)) {
                    var pos = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 5 + index++)));
                    var t = TowerBalanceRuntime.resolve(type);
                    ArmyStates.recordRetirement((ArmyTower) lane.towers().getFirst(),
                            new ArmyStates.Retirement(t, pos, t.maxHealth(), t.damage()));
                }
                ArmyStates.spawnReserves(lane, 6);
                ArmyStates.spawnReserves(lane, 6);
            }
            var towers = lane.towers().stream().map(ArmyTower.class::cast).toList();
            if (towers.size() != n) throw new AssertionError("Unexpected Army roster size");
            for (var t : towers) {
                if (!t.isTemporaryCopy()) {
                    t.markWaveStarted(6);
                    t.onWaveStarted(lane, 6);
                }
                var a = t.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                actors.add(a);
                if (match != null) match.armyTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0,
                        t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                        t.type().damage(), t.type().range(), 0, 0, 0, t.aggroPriority()), t);
            }
            var goals = actors.stream().map(TowerAttackMonsterGoal::new).toList();
            for (int j = 0; j < count; j++) {
                boolean natural = j != 1;
                boolean counter = j == 0 && (mode == Mode.BASE || mode == Mode.PACK);
                var pos = actors.getFirst().position().add(.85 + j * .24, 0, 0);
                double hp = mode == Mode.PROMOTION && j < 5 ? 1 : 50000;
                var m = new Monster("army_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                m.setOrigin(natural ? MonsterOrigin.NATURAL_WAVE : MonsterOrigin.BUILDER_PROXY);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setNoAi(true);
                e.setNoGravity(true);
                e.setPos(pos);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), pos.x, pos.y, pos.z);
                m.syncLaneProgress(.95 - .1 * j);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(m.logicalId(), true, 1, 0, 20, 0,
                            pos.x, pos.y, pos.z, hp, counter ? 13 : 0, counter ? 10 : 0, 0, 0, 0,
                            m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.armyEnemy(slot, natural);
                    if (counter) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var t : towers) t.tick(lane);
                for (var t : towers) if (t.isDestroyed(lane)) t.notifyDeath(lane);
                for (int i = 0; i < n; i++) if (actors.get(i).isAlive()) goals.get(i).tick();
                if ((mode == Mode.BASE || mode == Mode.PACK) && tick % 20 == 1) {
                    var a = actors.getFirst();
                    a.applyTransferredDamage(towers.getFirst().modifyIncomingDamage(a, a.damageSources().generic(), 13));
                }
                var members = new ArrayList<Member>();
                for (int i = 0; i < n; i++) {
                    var a = actors.get(i);
                    var t = towers.get(i);
                    members.add(new Member(t.health(), enemies.indexOf(a.currentAttackTarget()), t.service(),
                            t.rank().ordinal(), t.pendingServiceGain(), t.promotionKills(), t.promotedThisRound(),
                            t.veteranAttacks(), a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS)));
                }
                var foes = enemies.stream().map(e -> e.runtimeMonster().health()).toList();
                frames.add(new Frame(members, foes));
                if (match != null) {
                    match.step();
                    for (int i = 0; i < n; i++) {
                        var out = match.state(i);
                        var s = out.army();
                        int target = out.target() < 0 || match.state(out.target()).health() <= 0 ? -1 : out.target() - n;
                        var actual = new Member(out.health(), target, s.service(), s.rank(), s.gain(), s.kills(),
                                s.promoted(), s.veteran(), s.power(), s.speed());
                        check(board.getFirst(), tick, i, members.get(i), actual);
                    }
                    for (int j = 0; j < count; j++) {
                        check(board.getFirst(), tick, n + j, foes.get(j), match.state(n + j).health());
                    }
                }
                for (var a : actors) if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                t.completeServiceWave(lane);
                var s = match == null ? null : match.state(i).army();
                if (s != null) {
                    check(t.type(), ticks, i, (long) t.service(), s.after());
                    check(t.type(), ticks, i, t.dischargePending(), s.retire());
                }
                if (t.dischargePending()) {
                    long refund = t.sellRefundAmount();
                    if (!t.completeDischarge(lane) || t.completeDischarge(lane)) {
                        throw new AssertionError("Expected exactly one retirement");
                    }
                    if (s != null) {
                        check(t.type(), ticks, i, refund, Math.round(t.paidMineralCost() * s.refund()));
                        check(t.type(), ticks, i, ArmyStates.hasFreeStarter(owner, RECRUIT), s.ticket());
                        check(t.type(), ticks, i, ArmyStates.medalBonus(owner), (5.5 + s.medal()) * ArmyBalance.medalDamageBonus());
                    }
                }
            }
            return new Trace(frames, towers.stream().map(ArmyTower::service).toList(),
                    ArmyStates.hasFreeStarter(owner, RECRUIT), ArmyStates.medalBonus(owner));
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            ArmyStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static void check(TowerType type, int tick, int slot, Object java, Object rust) {
        if (!java.equals(rust)) {
            throw new AssertionError(type.id() + " tick=" + tick + " slot=" + slot + " java=" + java + " rust=" + rust);
        }
    }
}
