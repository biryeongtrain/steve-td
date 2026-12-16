package kim.biryeong.semiontd.tower.adversary;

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
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class AdversaryParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private record Frame(double hp, double max, int target, long score, double buff,
                         AdversaryFoxTower.Counters status, List<Double> enemies) {}

    @GameTest(structure = ARENA)
    public void allFormsWithDefaultAndPackAbilities(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            for (var form : FoxForm.values()) {
                var frames = CombatReplay.compare(form.name() + pack,
                        () -> run(helper, form, null, false, pack, false, 86));
                if (frames.getLast().enemies().stream().allMatch(h -> h == 50000)) {
                    throw new AssertionError("No damage from " + form);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void rivalsWithAdaptationMatchAndFinale(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            for (var kind : RivalKind.values()) {
                for (boolean enhanced : new boolean[]{false, true}) {
                    var frames = CombatReplay.compare(kind.name() + enhanced + pack,
                            () -> run(helper, FoxForm.SCULK_CORE, kind, enhanced, pack, false, 78));
                    var last = frames.getLast();
                    int score = enhanced ? pack ? 8 : 6 : 4;
                    if (last.score() != score || last.buff() != 1 || last.status().absorbedHp() <= 0
                            || last.status().absorbedPower() <= 0 || last.status().finale() <= 0) {
                        throw new AssertionError("Missing rival effects " + kind + enhanced + pack + " " + last);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void counterAndBrokenFocus(GameTestHelper helper) {
        for (boolean pack : new boolean[]{false, true}) {
            for (var form : List.of(FoxForm.SHIELD_BEARER, FoxForm.MACE_EXECUTIONER)) {
                var frames = CombatReplay.compare(form.name() + " hurt " + pack,
                        () -> run(helper, form, null, false, pack, true, 8));
                var first = frames.getFirst();
                if (first.hp() >= first.max() || first.status().channel() != 0
                        || form == FoxForm.SHIELD_BEARER && first.status().shield() <= 0) {
                    throw new AssertionError("Expected counter or broken channel " + first);
                }
            }
        }
        helper.succeed();
    }

    private static TowerBalanceConfig pack() {
        var config = TowerBalanceConfig.defaultConfig();
        var stats = new HashMap<>(config.towers());
        var abilities = new HashMap<>(config.abilities());
        var base = config.statsFor(AdversaryTowers.FOX);
        stats.put(AdversaryTowers.FOX.id(), new TowerBalanceConfig.TowerStats(base.mineralCost(), 420.,
                base.range(), 19.2, base.attackIntervalTicks(), base.aggroPriority()));
        for (var form : FoxForm.values()) {
            var id = AdversaryBalance.formConfigId(form);
            var values = new HashMap<>(abilities.get(id));
            values.compute("maxHealth", (k, v) -> Math.round(v * 14) / 10.);
            values.compute("damage", (k, v) -> Math.round(v * 12) / 10.);
            abilities.put(id, values);
        }
        double[] normal = {2, 4, 3, 5};
        double[] enhanced = {6, 8, 8, 12};
        for (var kind : RivalKind.values()) {
            abilities.put(AdversaryBalance.rivalTowerId(kind, false),
                    Map.of("baseArmor", normal[kind.ordinal()], "scorePerKill", 2.));
            abilities.put(AdversaryBalance.rivalTowerId(kind, true),
                    Map.of("baseArmor", enhanced[kind.ordinal()], "scorePerKill", 4.));
        }
        return new TowerBalanceConfig(stats, config.upgradeCosts(), abilities);
    }

    private static AugmentSnapshot cards() {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of("g1", "g2", "p").stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_adversary_towers_" + tag,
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
    private static List<Frame> run(GameTestHelper helper, FoxForm form, RivalKind kind, boolean enhanced,
                                   boolean pack, boolean hit, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(pack ? pack() : TowerBalanceConfig.defaultConfig());
        UUID owner = UUID.randomUUID();
        var lane = lane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int count = 8;
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(1 + count) : null) {
            var type = form == FoxForm.BASE ? TowerBalanceRuntime.resolve(AdversaryTowers.FOX)
                    : AdversaryTowers.resolvedTypeFor(form);
            var pos = GridPosition.from(helper.absolutePos(new BlockPos(5, 2, 5)));
            var t = new AdversaryFoxTower(type, owner, TeamId.RED, 1, pos);
            lane.addTower(t);
            AdversaryRivalTower rival = null;
            if (kind != null) {
                var base = enhanced ? AdversaryTowers.enhancedRival(kind) : AdversaryTowers.baseRival(kind);
                rival = new AdversaryRivalTower(TowerBalanceRuntime.resolve(base), owner, TeamId.RED, 1,
                        GridPosition.from(helper.absolutePos(new BlockPos(7, 2, 5))));
                lane.addTower(rival);
                lane.assignAugmentSnapshot(cards());
                rival.onWaveStarted(lane, 6);
            }
            t.onWaveStarted(lane, 6);
            AdversaryAugments.captureWaveStart(lane);
            if (t.form() != form) throw new AssertionError("Unexpected form " + t.form());
            var a = t.runtimeEntity(lane).orElseThrow();
            a.setNoAi(true);
            a.setNoGravity(true);
            if (match != null) match.foxTower(new CombatMatch.Unit(a.getUUID(), false, 1,
                    form == FoxForm.SCULK_CORE ? 1 : 0, form.attackIntervalTicks(), 0,
                    a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(), t.type().damage(), form.range(),
                    0, 0, 0, t.aggroPriority()), t, helper.getLevel().getGameTime());
            var goal = new TowerAttackMonsterGoal(a);
            for (int j = 0; j < count; j++) {
                boolean counter = hit && j == 0;
                boolean proxy = rival != null && j == count - 1;
                var at = a.position().add(.8 + j * .18 + j * j * .01, 0, 0);
                Monster m;
                SemionMonsterEntity e;
                if (proxy) {
                    m = lane.activeMonsters().getFirst();
                    e = (SemionMonsterEntity) helper.getLevel().getEntity(m.minecraftEntityId());
                } else {
                    m = new Monster("fox_" + j, TeamId.RED, 1, Optional.empty(),
                            j == 2 ? Optional.of(TeamId.BLUE) : Optional.empty(),
                            50000, j, counter ? 500 : 10, AttackKind.MELEE, "minecraft:zombie", 0);
                    e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                    e.configureFrom(m, lane.laneLayout());
                    e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                    e.setPos(at);
                    if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                    lane.activeMonsters().add(m);
                }
                e.setNoAi(true);
                e.setNoGravity(true);
                e.setPos(at);
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.95 - .1 * j);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 20, 0, at.x, at.y, at.z,
                            m.maxHealth(), m.attackDamage(), counter ? 4 : 0, 0, m.armor(), m.resistance(),
                            m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    if (proxy) match.foxRival(slot, rival);
                    if (counter) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            if (match != null) {
                var order = helper.getLevel().getEntities(a, a.getBoundingBox().inflate(20), enemies::contains);
                if (order.size() != count) throw new AssertionError("Enemy query did not include the whole formation");
                for (int j = 0; j < count; j++) {
                    var e = enemies.get(j);
                    match.foxEnemy(j + 1, e.runtimeMonster(), order.indexOf(e));
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                t.tick(lane);
                if (t.isDestroyed(lane)) throw new AssertionError("Unexpected fox death");
                goal.tick();
                if (hit && tick == 1) {
                    var source = helper.getLevel().damageSources().mobAttack(enemies.getFirst());
                    a.hurtServer(helper.getLevel(), source, 500);
                }
                var expected = new Frame(t.health(), t.currentMaxHealth(), enemies.indexOf(a.currentAttackTarget()),
                        AdversaryProgressStates.state(owner).postEvolutionBonusScore(),
                        a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS), t.combatCounters(),
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList());
                frames.add(expected);
                if (match != null) {
                    match.step();
                    var out = match.state(0);
                    var s = out.fox();
                    int target = out.target() < 0 || match.state(out.target()).health() <= 0 ? -1 : out.target() - 1;
                    var hp = new ArrayList<Double>();
                    for (int j = 1; j <= count; j++) hp.add(match.state(j).health());
                    var status = new AdversaryFoxTower.Counters(s.absorbedHp(), s.absorbedPower(), s.healed(),
                            (int) s.finale(), (int) s.golden(), (int) s.echo(), (int) s.spyglass(), (int) s.shield(),
                            (int) s.channel(), (int) s.streak(), s.received(), (int) s.pending());
                    var actual = new Frame(out.health(), out.effectiveMaxHealth(), target, s.score(), s.buff(), status, hp);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(form + " " + kind + enhanced + " pack=" + pack
                                + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    }
                }
                a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AdversaryProgressStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }
}
