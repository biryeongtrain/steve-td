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
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.frost.FrostAugments;
import kim.biryeong.semiontd.tower.frost.FrostBalance;
import kim.biryeong.semiontd.tower.frost.FrostFullOperationService;
import kim.biryeong.semiontd.tower.frost.FrostMonsterStates;
import kim.biryeong.semiontd.tower.frost.FrostProbe;
import kim.biryeong.semiontd.tower.frost.FrostTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

/** Compare a frozen set of positions in two runs, using a real attack goal for each attacking tower. */
public final class FrostParityGameTest {
    private record Pulse(double charge, long delay, double armor) {}
    private record Victim(double health, double chill, boolean refrigerated, double weakness, double attackSlow) {}
    private record Frame(List<Pulse> devices, long activations, List<Victim> enemies) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void fiveAndSevenEmissionsMatchIncludingAlliedChargeAndCooldown(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            for (double ratio : new double[]{.15, .20}) {
                var abilities = new LinkedHashMap<>(original.abilities());
                var frost = new LinkedHashMap<>(abilities.get("frost_global"));
                for (String setting : List.of("chillPerHit", "refrigerantDamageReduction", "refrigerantAttackSpeedReduction")) {
                    frost.put(setting, ratio);
                }
                abilities.put("frost_global", frost);
                TowerBalanceRuntime.apply(new TowerBalanceConfig(original.towers(), original.upgradeCosts(), abilities,
                        original.illusionCloneQueue(), original.villagerAdv(), original.schemaVersion()));
                int hits = ratio == .15 ? 7 : 5;
                var types = List.of(FrostTowers.EMISSION_COOLING_DEVICE_EXPANDED,
                        FrostTowers.ERUPTION_COOLING_DEVICE_EXPANDED, FrostTowers.ICEBOX_T3,
                        FrostTowers.FROZEN_DUMPLING_T3, FrostTowers.DONGTAE);
                var trace = compare(helper, types, false, 1 + (hits - 1) * 21);
                var last = trace.getLast();
                for (int i = 0; i < trace.size() - 1; i++) {
                    if (trace.get(i).enemies().getFirst().refrigerated()) throw new AssertionError("Early freeze " + i);
                }
                var target = last.enemies().getFirst();
                if (!target.refrigerated() || target.weakness() != ratio || target.attackSlow() != ratio
                        || last.activations() != 3 || last.enemies().getLast().chill() != 0) {
                    throw new AssertionError("Wrong threshold " + ratio + " " + last);
                }
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void allFrostTowerTypesMatchOnRapidFreezeAndThaw(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (TowerType type : FrostTowers.all()) {
                verifyRapidFreeze(helper, type);
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static void verifyRapidFreeze(GameTestHelper helper, TowerType type) {
        var types = FrostTowers.isEmissionCoolingDevice(type)
                ? List.of(type, FrostTowers.ICEBOX_T1)
                : List.of(FrostTowers.EMISSION_COOLING_DEVICE_EXPANDED, type);
        var trace = compare(helper, types, true, type == FrostTowers.EMISSION_COOLING_DEVICE ? 124 : 83);
        if (trace.getFirst().enemies().getFirst().chill() != 2 * FrostBalance.chillPerHit()) {
            throw new AssertionError("Rapid freeze was not selected for " + type.id() + " " + trace.getFirst());
        }
        if (FrostTowers.isIceBreaker(type) && trace.getLast().enemies().getFirst().refrigerated()) {
            throw new AssertionError("Thaw did not fire " + type.id());
        }
    }

    private static List<Frame> compare(GameTestHelper helper, List<TowerType> types, boolean cards, int ticks) {
        var baseline = CombatRuntime.javaReference(() -> run(helper, types, cards, ticks));
        if (CombatRuntime.enabled()) {
            var results = run(helper, types, cards, ticks);
            for (int t = 0; t < ticks; t++) {
                if (!baseline.get(t).equals(results.get(t))) {
                    throw new AssertionError(types.getLast().id() + " tick=" + (t + 1) + " ref=" + baseline.get(t)
                            + " native=" + results.get(t));
                }
            }
        }
        return baseline;
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> types, boolean cards, int ticks) {
        var owner = UUID.randomUUID();
        int id = cards ? 7380 : 7379;
        var pos = helper.absolutePos(new BlockPos(10, 2, 11));
        var center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(9, 0, 0), List.of(center), center.add(-9, 0, 0),
                BlockBounds.of(pos.offset(-9, -2, -9), pos.offset(10, 6, 9)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, owner, helper.getLevel(), layout);
        if (cards) {
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "g2", "p").stream()
                    .map(tag -> new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "job_frost_" + tag,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        }
        var board = new ArrayList<EntityBackedTower>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var targets = new ArrayList<SemionMonsterEntity>();
        var trace = new ArrayList<Frame>();
        int n = types.size();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 3) : null) {
            for (TowerType role : types) {
                var tower = (EntityBackedTower) ProductionTowerCatalog.find(role.id()).orElseThrow().create(owner,
                        TeamId.RED, id, GridPosition.from(pos.offset(board.size(), 0, 0)));
                board.add(tower);
                lane.addTower(tower);
                var entity = tower.runtimeEntity(lane).orElseThrow();
                entity.setNoAi(true);
                var type = tower.type();
                boolean attacker = FrostTowers.isVanguard(type) || FrostTowers.isSplashAttacker(type);
                if (attacker) goals.add(new TowerAttackMonsterGoal(entity));
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(entity.getUUID(), false, id, 0, type.attackIntervalTicks(), 0,
                            entity.getX(), entity.getY(), entity.getZ(), entity.getHealth(), type.damage(),
                            attacker ? entity.attackRange() : 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                    FrostCombat.configure(match, slot, tower, layout);
                }
            }
            lane.markWaveStarted(1);
            var origin = board.getLast().runtimeEntity(lane).orElseThrow().position();
            for (int i = 0; i < 3; i++) {
                var monster = new Monster("frost-" + i, TeamId.RED, id, Optional.empty(), Optional.empty(),
                        5000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var target = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                target.configureFrom(monster, layout);
                // Equal UUID contributions make distance the stable tie-break across fresh tower entities.
                long seed = ((long) id << 32) | (i + 1);
                target.setUUID(new UUID(seed, Long.rotateRight(seed, 16)));
                target.setNoAi(true);
                target.setPos(origin.add(i == 1 ? 2 : 1.25, 0, i == 2 ? 4.5 : 0));
                if (!helper.getLevel().addFreshEntity(target)) throw new AssertionError("Missing Frost target");
                monster.markMinecraftEntitySpawned(target.getId(), target.getX(), target.getY(), target.getZ());
                lane.activeMonsters().add(monster);
                targets.add(target);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(target.getUUID(), true, id, 0, 20, 0,
                            target.getX(), target.getY(), target.getZ(), 5000, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                    FrostCombat.target(match, slot, monster);
                }
            }
            long start = helper.getLevel().getGameTime();
            for (int tick = 1; tick <= ticks; tick++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                FrostProbe.tick(lane, start + tick);
                goals.forEach(TowerAttackMonsterGoal::tick);
                var expected = new Frame(board.stream().map(tower -> new Pulse(FrostProbe.charge(tower),
                        tower.cooldownTicksRemaining(), tower.runtimeEntity(lane).orElseThrow()
                                .activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION))).toList(), FrostProbe.activations(owner),
                        targets.stream().map(e -> new Victim(e.runtimeMonster().health(), FrostMonsterStates.chill(e.runtimeMonster()),
                                FrostMonsterStates.isRefrigerated(e.runtimeMonster()),
                                e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION),
                                e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION))).toList());
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var pulses = new ArrayList<Pulse>();
                    var enemies = new ArrayList<Victim>();
                    for (int i = 0; i < n + 3; i++) {
                        var result = match.state(i);
                        if (i < n) pulses.add(new Pulse(result.chill(), result.frostCooldown(), result.frostArmor()));
                        else enemies.add(new Victim(result.health(), result.chill(), result.refrigerated(),
                                result.refrigerantDamageReduction(), result.refrigerantSpeedReduction()));
                    }
                    var actual = new Frame(pulses, match.state(0).frostActivations(), enemies);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(types.getLast().id() + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    }
                }
            }
            return trace;
        } finally {
            targets.forEach(SemionMonsterEntity::discard);
            FrostAugments.clearPlayer(owner);
            FrostFullOperationService.clearPlayer(owner);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
