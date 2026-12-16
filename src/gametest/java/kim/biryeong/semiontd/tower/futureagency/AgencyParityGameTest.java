package kim.biryeong.semiontd.tower.futureagency;

import static kim.biryeong.semiontd.tower.futureagency.FutureAgencyTowers.*;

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
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class AgencyParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { BASE, POLICIES, GUARD, RETURN, LOOP, CARRY }
    private record Member(double hp, double max, int target, double power, long interval, double range,
                          double speed, double priority, boolean loop, boolean finalDefense) {}
    private record Target(double health, double move, double attack, boolean rooted) {}
    private record Frame(List<Member> members, List<Target> enemies) {}

    @GameTest(structure = ARENA)
    public void everyGradeAtBothSettings(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            for (var type : all()) {
                var frames = CombatReplay.compare(type.id() + pack,
                        () -> run(helper, List.of(type), Mode.BASE, pack, 50));
                if (type.damage() > 0 && frames.getLast().enemies().stream().noneMatch(e -> e.health() < 50000)) {
                    throw new AssertionError("No attack " + type.id());
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void policiesProgressAndSuppression(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            var board = List.of(agent(FutureAgencyRole.COMBAT, 1), agent(FutureAgencyRole.SUPPRESSION, 5), COMMANDER);
            var trace = CombatReplay.compare("policies " + pack, () -> run(helper, board, Mode.POLICIES, pack, 61));
            var start = trace.getFirst();
            if (start.members().getFirst().target() != 2 || start.enemies().stream().noneMatch(e -> e.attack() > .2)) {
                throw new AssertionError("Expected front selection and suppression " + start);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void protectionAndEscort(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            var board = List.of(agent(FutureAgencyRole.COMBAT, 2), agent(FutureAgencyRole.PROTECTION, 1));
            var trace = CombatReplay.compare("escort " + pack, () -> run(helper, board, Mode.GUARD, pack, 8));
            var start = trace.getFirst().members();
            if (start.getFirst().hp() >= start.getFirst().max() || start.get(1).hp() >= start.get(1).max()
                    || start.get(1).priority() < 180) throw new AssertionError("Expected escort and taunt " + start);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void rescueCopiesReturnAndRoot(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            var trace = CombatReplay.compare("crossfire " + pack, () -> run(helper,
                    List.of(agent(FutureAgencyRole.COMBAT, 5)), Mode.RETURN, pack, 178));
            var start = trace.getFirst();
            if (start.members().size() != 3 || !start.enemies().get(2).rooted() || trace.get(40).enemies().get(2).rooted()
                    || !trace.getLast().enemies().get(2).rooted() || start.members().get(1).range() < 20
                    || trace.get(119).members().get(1).range() > 12) {
                throw new AssertionError("Missing root or opening expiry " + start);
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void rewindAndSecondLethal(GameTestHelper helper) {
        var trace = CombatReplay.compare("rewind", () -> run(helper,
                List.of(agent(FutureAgencyRole.COMBAT, 5)), Mode.LOOP, false, 4));
        var start = trace.getFirst().members();
        if (start.size() != 3 || !start.getFirst().loop() || trace.get(1).members().size() != 2) {
            throw new AssertionError("Time loop did not restore both survivors once " + trace);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void evacuatedSurvivorHealth(GameTestHelper helper) {
        CombatReplay.compare("evacuate", () -> run(helper,
                List.of(agent(FutureAgencyRole.PROTECTION, 2)), Mode.CARRY, false, 4));
        helper.succeed();
    }

    // Only overrides present in the 26.3 server pack for these towers.
    private static TowerBalanceConfig settings(boolean pack) {
        var base = TowerBalanceConfig.defaultConfig();
        if (!pack) return base;
        var towers = new LinkedHashMap<>(base.towers());
        int[][] hp = {{250, 180, 160, 120, 80}, {250, 200, 150, 130, 90}, {600, 400, 300, 250, 190}};
        for (var role : FutureAgencyRole.values()) {
            for (int i = 0; i < 5; i++) {
                var t = agent(role, i + 1);
                towers.put(t.id(), new TowerBalanceConfig.TowerStats(t.mineralCost(), (double) hp[role.ordinal()][i],
                        t.range(), t.damage(), t.attackIntervalTicks(), t.aggroPriority()));
            }
        }
        var abilities = new LinkedHashMap<>(base.abilities());
        var g = new LinkedHashMap<>(abilities.get(FutureAgencyBalance.GLOBAL_ID));
        g.put("rebuilderDamageBonus", .03);
        g.put("rebuilderMaxHealthBonus", .03);
        g.put("commanderDamageBonus", .05);
        g.put("commanderMaxHealthBonus", .05);
        g.put("commanderAttackSpeedBonus", .06);
        g.put("survivorDamagePerCopy", .03);
        g.put("survivorDamageCap", 1.5);
        g.put("damageReductionCap", .4);
        for (var key : List.of("central_battle", "tank_department", "siege_department",
                "swarm_department", "ceramic_plates", "last_barrier")) g.put("policy." + key, .1);
        abilities.put(FutureAgencyBalance.GLOBAL_ID, g);
        return new TowerBalanceConfig(towers, base.upgradeCosts(), abilities);
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static void setupPolicies(UUID owner, Mode mode) {
        var state = FutureAgencyStates.state(owner);
        if (mode == Mode.BASE) return;
        state.reconstruct();
        if (mode == Mode.LOOP) return;
        // Pick until every policy reaches its cap, regardless of offer shuffle.
        for (int round = 1; round <= 100; round++) {
            state.openRound(round);
            if (state.offers().isEmpty()) break;
            if (!state.choose(state.offers().getFirst())) throw new AssertionError("Policy selection failed");
        }
        for (var policy : FutureAgencyPolicy.values()) {
            if (state.stacks(policy) != policy.maxStacks()) throw new AssertionError("Incomplete policy " + policy);
        }
        state.promoteCommander();
        if (mode == Mode.POLICIES) state.saveWorld();
    }

    private static AugmentSnapshot cards() {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "g2", "p").stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_future_agency_towers_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, Mode mode, boolean pack, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(settings(pack));
        var owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        var enemies = new ArrayList<SemionMonsterEntity>();
        var goals = new java.util.IdentityHashMap<SemionTowerEntity, TowerAttackMonsterGoal>();
        var frames = new ArrayList<Frame>();
        boolean linked = mode == Mode.LOOP || mode == Mode.RETURN;
        int count = mode == Mode.POLICIES ? 11 : 3;
        int n = board.size() + (linked ? 2 : 0);
        int hit = switch (mode) {
            case GUARD -> 20;
            case RETURN -> 5;
            case LOOP -> 5000;
            case CARRY -> 350;
            default -> 0;
        };
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            setupPolicies(owner, mode);
            if (linked) lane.assignAugmentSnapshot(cards());
            for (int i = 0; i < board.size(); i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 5 + i)));
                var tower = (ProductionTower) ProductionTowerCatalog.entry(type).orElseThrow().factory()
                        .create(type, owner, TeamId.RED, 1, grid, grid);
                lane.addTower(tower);
            }
            if (linked) {
                for (int round = 1; round <= 2; round++) {
                    lane.markWaveStarted(round);
                    var t = (ProductionTower) lane.towers().getFirst();
                    t.syncHealth(30);
                    t.onStateChanged(lane);
                    for (var tower : List.copyOf(lane.towers())) tower.onLaneCleared(lane);
                    lane.resetForRound();
                }
            }
            lane.markWaveStarted(3);
            var towers = lane.towers().stream().map(ProductionTower.class::cast).toList();
            if (towers.size() != n) throw new AssertionError("Expected " + n + " participants");
            for (int i = 0; i < n; i++) {
                var t = towers.get(i);
                var a = t.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                if (match != null) {
                    match.agencyTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0, t.type().attackIntervalTicks(), 0,
                            a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(), t.type().damage(), t.type().range(),
                            a.chaseSpeedModifier(), 0, 0, t.aggroPriority()), t, linked ? 0 : i);
                }
            }
            for (int j = 0; j < count; j++) {
                var at = towers.getFirst().runtimeEntity(lane).orElseThrow().position().add(1 + j * .1, 0, j * .08);
                var m = new Monster("agent_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        50000, 0, hit, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(j == 2 ? .98 : .75 - j * .05);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            50000, m.attackDamage(), 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.agencyEnemy(slot, m.laneProgress(), 0, j);
                    if (hit > 0 && j < (mode == Mode.LOOP || mode == Mode.GUARD ? 2 : 1)) {
                        match.forcedTarget(slot, mode == Mode.LOOP ? 1 - j : j);
                    } else {
                        match.sleep(slot, ticks + 1);
                    }
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var t : towers) {
                    if (t instanceof FutureAgencyAgentTower agent) agent.replayTime(tick);
                    t.tick(lane);
                }
                for (var t : towers) {
                    var a = t.runtimeEntity(lane).orElse(null);
                    if (a == null || !a.isAlive()) continue;
                    goals.computeIfAbsent(a, TowerAttackMonsterGoal::new).tick();
                }
                if (tick == 1 && hit > 0) {
                    int attacks = mode == Mode.LOOP || mode == Mode.GUARD ? 2 : 1;
                    for (int j = 0; j < attacks; j++) {
                        var a = towers.get(mode == Mode.LOOP ? 1 - j : j).runtimeEntity(lane).orElseThrow();
                        a.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(enemies.get(j)), hit);
                    }
                }
                if (mode == Mode.LOOP && tick == 2) {
                    var a = towers.getFirst().runtimeEntity(lane).orElseThrow();
                    a.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(enemies.get(1)), hit);
                    if (match != null) match.ready(n + 1);
                }
                var team = new ArrayList<Member>();
                for (var t : towers) {
                    var a = t.runtimeEntity(lane).orElse(null);
                    if (a == null || !a.isAlive()) continue;
                    team.add(new Member(t.health(), t.currentMaxHealth(), enemies.indexOf(a.currentAttackTarget()),
                            a.attackDamageAmount(null), a.attackIntervalTicks(), a.attackRange(),
                            a.chaseSpeedModifier(), t.aggroPriority(),
                            t instanceof FutureAgencyAgentTower agent && agent.usedTimeLoop(), t.participatesInFinalDefense()));
                }
                var expected = new Frame(team, enemies.stream().map(e -> new Target(e.runtimeMonster().health(),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION), e.isRooted())).toList());
                frames.add(expected);
                if (match != null) {
                    match.step();
                    var actual = read(match, n, count);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(board.getFirst().id() + " " + mode + " pack=" + pack + " tick=" + tick
                                + " java=" + expected + " rust=" + actual);
                    }
                }
                for (var t : towers) {
                    // A time loop can replace the entity. The replay drives its goal exactly once.
                    t.runtimeEntity(lane).filter(SemionTowerEntity::isAlive).ifPresent(a -> {
                        a.setNoAi(true);
                        a.setNoGravity(true);
                        a.aiStep();
                    });
                }
                for (var e : enemies) e.aiStep();
            }
            if (mode == Mode.CARRY) {
                var original = towers.getFirst();
                var hp = original.health();
                original.onLaneCleared(lane);
                lane.resetForRound();
                var copy = (ProductionTower) lane.towers().getLast();
                if (copy == original || copy.health() <= hp) throw new AssertionError("Missing medic bonus");
                if (match != null) {
                    match.agencyCarry(0);
                    match.step();
                    var s = match.state(0).agency();
                    if (s.carryCount() != 1 || s.carryHp() != copy.health()) {
                        throw new AssertionError("Carry mismatch " + s.carryHp() + " vs " + copy.health());
                    }
                }
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FutureAgencyStates.clear(owner);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static Frame read(CombatMatch match, int n, int count) {
        var members = new ArrayList<Member>();
        var enemies = new ArrayList<Target>();
        for (int i = 0; i < n; i++) {
            var out = match.state(i);
            if (out.health() <= 0) continue;
            var s = out.agency();
            members.add(new Member(out.health(), out.effectiveMaxHealth(), out.target() < 0 ? -1 : out.target() - n,
                    s.power(), s.interval(), s.range(), s.movement(), s.priority(), s.loopUsed() != 0, s.canDeploy() != 0));
        }
        for (int i = n; i < n + count; i++) {
            var out = match.state(i);
            var s = out.agency();
            enemies.add(new Target(out.health(), s.slow(), s.fatigue(), s.rooted() != 0));
        }
        return new Frame(members, enemies);
    }
}
