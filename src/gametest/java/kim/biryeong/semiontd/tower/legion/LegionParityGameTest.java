package kim.biryeong.semiontd.tower.legion;

import static kim.biryeong.semiontd.tower.legion.LegionTowers.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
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
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class LegionParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { SIMPLE, FACTORY, MERGE, GLOBAL, SACRIFICE, GOATS, SELL }
    private record Member(double hp, double max, int target, int stacks, int regen, int cooldown, double damage,
                          int period, double bonus, double guard, int count, int generation, boolean empowered) {}
    private record Frame(List<Member> members, List<Double> enemies, int additional) {}

    @GameTest(structure = ARENA)
    public void originalBoardAndQueue(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            for (var type : List.of(T1_CHICKEN, T2_CHICKEN_TOWER, T2_DPS_CHICKEN_TOWER,
                    T1_SLIME_TOWER, T2_SLIME_TOWER, T1_PENGUIN, T2_PENGUIN, T1_PARROT_TOWER, T2_PARROT_TOWER,
                    ILLUSION_TOWER)) {
                var frames = CombatReplay.compare(type.id() + pack,
                        () -> run(helper, List.of(type), Mode.SIMPLE, pack, 117));
                if (frames.getLast().enemies().getFirst() >= 50000) {
                    throw new AssertionError("Missing primary attack " + type.id());
                }
                if (type == T2_PENGUIN || type == T2_SLIME_TOWER) {
                    int due = pack ? 102 : 22;
                    if (frames.get(due - 2).members().size() != 2 || frames.get(due - 1).members().size() != 3) {
                        throw new AssertionError("Spread mismatch " + type.id() + pack);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void goatStackingAndRegen(GameTestHelper helper) {
        var board = List.of(T2_SLIME_TOWER, T1_GOAT_TOWER, T2_STRONG_GOAT_TOWER, T3_EXTREME_GOAT_TOWER,
                T1_GOAT_TOWER, T2_PARROT_TOWER);
        var frames = CombatReplay.compare("goats", () -> run(helper, board, Mode.GOATS, false, 124));
        var first = frames.getFirst().members();
        if (first.getFirst().bonus() <= .15 || first.get(6).guard() <= .16
                || frames.get(20).members().getFirst().hp() <= first.getFirst().hp()) {
            throw new AssertionError("Missing goat bonuses or regeneration " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void generationEmpowermentAndMerging(GameTestHelper helper) {
        for (var mode : List.of(Mode.FACTORY, Mode.MERGE)) {
            for (boolean pack : new boolean[]{false, true}) {
                var frames = CombatReplay.compare("factory " + mode + pack,
                        () -> run(helper, List.of(T2_PENGUIN), mode, pack, 147));
                var last = frames.getLast();
                if (last.additional() != 4 || last.members().size() != (mode == Mode.MERGE ? 2 : 7)) {
                    throw new AssertionError("Missing generation " + last);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void globalDeathAndCloneSacrifice(GameTestHelper helper) {
        var save = CombatReplay.compare("trick", () -> run(helper, List.of(T1_CHICKEN), Mode.SACRIFICE, false, 16));
        var death = CombatReplay.compare("global", () -> run(helper,
                List.of(ILLUSION_TOWER, T1_PARROT_TOWER, T2_DPS_CHICKEN_TOWER), Mode.GLOBAL, false, 38));
        if (save.getFirst().members().size() != 1 || save.getFirst().members().getFirst().hp() <= 0
                || death.getLast().members().size() != 5) {
            throw new AssertionError("Missing sacrifice or global copies");
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void mergedCloneLosesOnlySoldOriginal(GameTestHelper helper) {
        var frames = CombatReplay.compare("sale", () -> run(helper,
                List.of(T1_CHICKEN, T1_CHICKEN), Mode.SELL, false, 26));
        if (frames.get(5).members().getLast().count() != 2 || frames.get(6).members().getLast().count() != 1) {
            throw new AssertionError("Expected one surviving material after sale");
        }
        helper.succeed();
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
        List<String> ids = switch (mode) {
            case FACTORY -> List.of("g2", "p");
            case MERGE -> List.of("g1", "g2", "p");
            case SACRIFICE -> List.of("s");
            case SELL -> List.of("g1");
            default -> List.of("g2");
        };
        return new AugmentSnapshot(AugmentConfig.defaults(), ids.stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_legion_towers_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static Member member(SemionTowerEntity a, List<SemionMonsterEntity> enemies) {
        var t = a.runtimeTower();
        var m = LegionAugments.counters(t);
        return new Member(t.health(), t.currentMaxHealth(), a.isAlive() ? enemies.indexOf(a.currentAttackTarget()) : -1,
                t instanceof LegionParrotTower bird ? bird.attackStacks() : 0,
                t instanceof LegionSlimeTower slime ? slime.regenTicks() : 0, t.cooldownTicksRemaining(),
                a.attackDamageAmount(null), a.attackIntervalTicks(),
                a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                m.materials(), m.generation(), m.empowered());
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, Mode mode, boolean pack, int ticks) {
        var old = TowerBalanceRuntime.current();
        var config = TowerBalanceConfig.defaultConfig();
        var queue = pack ? new TowerBalanceConfig.IllusionCloneQueueConfig(200, 1)
                : TowerBalanceConfig.IllusionCloneQueueConfig.defaultConfig();
        TowerBalanceRuntime.apply(new TowerBalanceConfig(config.towers(), config.upgradeCosts(), config.abilities(), queue));
        var owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        var originals = new ArrayList<EntityBackedTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var goals = new IdentityHashMap<SemionTowerEntity, TowerAttackMonsterGoal>();
        var frames = new ArrayList<Frame>();
        int n = board.size();
        int reserve = 15;
        int count = 3;
        int hit = switch (mode) {
            case SACRIFICE, GLOBAL -> 900;
            case GOATS -> 15;
            default -> 0;
        };
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + reserve + count) : null) {
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 4 + i)));
                var tower = (EntityBackedTower) ProductionTowerCatalog.entry(type).orElseThrow().factory()
                        .create(type, owner, TeamId.RED, 1, grid, grid);
                lane.addTower(tower);
                var actor = tower.runtimeEntity(lane).orElseThrow();
                actor.setNoAi(true);
                actor.setNoGravity(true);
                originals.add(tower);
                actors.add(actor);
            }
            lane.assignAugmentSnapshot(cards(mode));
            lane.markWaveStarted(5);
            if (match != null) {
                for (int i = 0; i < n; i++) {
                    var t = originals.get(i);
                    var a = actors.get(i);
                    match.legionTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0,
                            t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                            t.type().damage(), t.type().range(), a.canChaseTargets() ? a.chaseSpeedModifier() : 0, 0, 0, t.aggroPriority()), t);
                }
                for (int j = 0; j < reserve; j++) {
                    match.legionReserve(new CombatMatch.Unit(new UUID(0, j + 1), false, 1, 0, 1, 0,
                            0, 0, 0, 1, 0, 0, 0, 0, 0, 0));
                }
            }
            for (int j = 0; j < count; j++) {
                var at = actors.getFirst().position().add(1 + j * .2, 0, j * .15);
                double hp = 50000;
                var m = new Monster("clone_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, j == 0 ? hit : 10, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.95 - .1 * j);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            hp, m.attackDamage(), 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (hit > 0 && j == 0) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            var slots = new IdentityHashMap<SemionTowerEntity, Integer>();
            for (int i = 0; i < n; i++) slots.put(actors.get(i), i);
            for (int tick = 1; tick <= ticks; tick++) {
                boolean sold = mode == Mode.SELL && tick >= 7;
                if (sold && tick == 7) {
                    lane.removeTower(originals.getFirst());
                    if (match != null) match.legionRemove(0);
                }
                IllusionCloneSpawnQueue.tick();
                for (var t : originals) {
                    if (sold && t == originals.getFirst()) continue;
                    t.tick(lane);
                    if (t.isDestroyed(lane)) t.notifyDeath(lane);
                }
                LegionAugments.tick(lane);
                var all = new ArrayList<>(actors.subList(sold ? 1 : 0, n));
                all.addAll(LegionAugments.clones(lane));
                for (var a : all) slots.putIfAbsent(a, slots.size());
                for (var a : all) {
                    if (!a.isAlive()) continue;
                    a.setNoAi(true);
                    a.setNoGravity(true);
                    goals.computeIfAbsent(a, TowerAttackMonsterGoal::new).tick();
                }
                if (tick == 1 && hit > 0) {
                    actors.getFirst().hurtServer(helper.getLevel(),
                            helper.getLevel().damageSources().mobAttack(enemies.getFirst()), hit);
                    all.removeIf(a -> a.isRemoved() && !actors.contains(a));
                }
                var expected = new Frame(all.stream().map(a -> member(a, enemies)).toList(),
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList(), LegionAugments.additionalSpawns(lane));
                frames.add(expected);
                if (match != null) {
                    match.step();
                    for (var a : all) {
                        var state = match.state(slots.get(a));
                        if (state.x() != a.getX() || state.y() != a.getY() || state.z() != a.getZ()) {
                            throw new AssertionError("Unexpected clone position " + a.position() + " tick " + tick
                                    + " rust=" + new Vec3(state.x(), state.y(), state.z()));
                        }
                    }
                    var members = new ArrayList<Member>();
                    long extra = 0;
                    for (int j = 0; j < n + reserve; j++) {
                        var out = match.state(j);
                        var s = out.legion();
                        if (j >= n && s.active() == 0 || j == 0 && sold) continue;
                        extra += s.additional();
                        int target = out.target() < 0 || out.health() <= 0 ? -1 : out.target() - n - reserve;
                        members.add(new Member(out.health(), out.effectiveMaxHealth(), target,
                                (int) s.stacks(), (int) s.regen(), (int) s.cooldown(), s.amount(), (int) s.interval(),
                                s.bonus(), s.guard(), (int) s.materials(), (int) s.generation(), s.empowered() != 0));
                    }
                    var hp = new ArrayList<Double>();
                    for (int j = n + reserve; j < n + reserve + count; j++) hp.add(match.state(j).health());
                    var actual = new Frame(members, hp, (int) extra);
                    if (!expected.equals(actual)) {
                        int diff = 0;
                        while (diff < Math.min(actual.members().size(), expected.members().size())
                                && actual.members().get(diff).equals(expected.members().get(diff))) diff++;
                        throw new AssertionError(board.getFirst().id() + " " + mode + " pack=" + pack + " tick=" + tick
                                + " index=" + diff + " java=" + describe(expected, diff) + " rust=" + describe(actual, diff));
                    }
                }
                for (var a : all) if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            IllusionCloneSpawnQueue.clear();
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static String describe(Frame f, int diff) {
        return (diff < f.members().size() ? f.members().get(diff).toString() : "-") + " n=" + f.members().size()
                + " hp=" + f.enemies() + " extra=" + f.additional();
    }
}
