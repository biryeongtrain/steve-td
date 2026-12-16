package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.tower.atlantis.AtlantisPressure;
import kim.biryeong.semiontd.tower.atlantis.AtlantisStates;
import kim.biryeong.semiontd.tower.atlantis.AtlantisTower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class AtlantisParityGameTest {
    private record Frame(int cooldown, double speed, double reduction, double primary,
                         double secondary, double third, long firstStacks, long secondStacks, long thirdStacks) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void pressureMatchesAcrossTiersWithAndWithoutDeepPressureAndChain(GameTestHelper context) {
        for (int tier : List.of(1, 2, 3)) {
            for (boolean augmented : List.of(false, true)) {
                var baseline = CombatRuntime.javaReference(() -> run(context, tier, augmented));
                if (CombatRuntime.enabled()) {
                    var active = run(context, tier, augmented);
                    if (!baseline.equals(active)) throw new AssertionError("Atlantis T" + tier + " differing server trace");
                }
            }
        }
        context.succeed();
    }

    private static List<Frame> run(GameTestHelper context, int tier, boolean augmented) {
        int id = 4990 + tier;
        var pos = context.absolutePos(new BlockPos(12, 2, 12));
        Vec3 center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(8, 0, 0), List.of(center), center.add(-8, 0, 0),
                BlockBounds.of(pos.offset(-9, -2, -8), pos.offset(9, 5, 8)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, UUID.randomUUID(), context.getLevel(), layout);
        if (augmented) lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(),
                List.of("job_atlantis_towers_g1", "job_atlantis_towers_p").stream().map(card -> new PlayerAugmentState.Selection(
                        5, AugmentRarity.GOLD, card, PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        var enemies = new ArrayList<SemionMonsterEntity>();
        var board = new ArrayList<AtlantisTower>();
        var frames = new ArrayList<Frame>();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(8) : null) {
            for (var name : List.of("turtle", "dolphin", "axolotl", "conduit")) {
                String key = "atlantis_" + name + "_t" + tier;
                var tower = (AtlantisTower) ProductionTowerCatalog.find(key).orElseThrow().create(lane.ownerPlayer(),
                        TeamId.RED, id, GridPosition.from(pos.offset(0, 0, board.size() - 1)));
                lane.addTower(tower);
                board.add(tower);
                var source = tower.runtimeEntity(lane).orElseThrow();
                source.setNoAi(true);
                if (match != null) {
                    var delta = source.position().subtract(center);
                    var type = tower.type();
                    int slot = match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 0,
                            type.attackIntervalTicks(), 0, delta.x, delta.y, delta.z,
                            source.getHealth(), type.damage(), type.range(), 0, 0, 0, 1), CombatMatch.Skills.NONE);
                    AtlantisCombat.configure(match, slot, tower, lane, center);
                    // Only the dolphin attacks. Other stations still contribute their passive and timed effects.
                    if (slot != 1) match.stun(slot, 100);
                }
            }
            lane.markWaveStarted(1);
            var origin = board.get(1).runtimeEntity(lane).orElseThrow().position();
            for (Vec3 target : List.of(origin.add(1, 0, 0), origin.add(1, 0, .75), origin.add(1, 0, -1.5))) {
                var monster = new Monster("tide-" + enemies.size(), TeamId.RED, id, Optional.empty(), Optional.empty(),
                        5000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
                entity.configureFrom(monster, layout);
                entity.setPos(target);
                entity.setNoAi(true);
                context.getLevel().addFreshEntity(entity);
                monster.markMinecraftEntitySpawned(entity.getId(), target.x, target.y, target.z);
                monster.syncLaneProgress(.8 - .2 * enemies.size());
                lane.activeMonsters().add(monster);
                enemies.add(entity);
                if (match != null) {
                    var delta = target.subtract(center);
                    match.spawn(new CombatMatch.Unit(entity.getUUID(), true, id, 0, 20, 0,
                            delta.x, delta.y, delta.z, 5000, 0, 1, 0, 0, 0,
                            monster.targetPriorityScore()), CombatMatch.Skills.NONE);
                }
            }
            var dolphin = board.get(1).runtimeEntity(lane).orElseThrow();
            var owner = lane.ownerPlayer();
            for (int hit = 1; hit <= 7; hit++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                new TowerAttackMonsterGoal(dolphin).tick();
                Frame reference = new Frame(board.get(2).cooldownTicksRemaining(),
                        dolphin.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                        dolphin.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                        enemies.get(0).runtimeMonster().health(), enemies.get(1).runtimeMonster().health(),
                        enemies.get(2).runtimeMonster().health(), AtlantisPressure.stacks(owner, enemies.get(0).getUUID()),
                        AtlantisPressure.stacks(owner, enemies.get(1).getUUID()),
                        AtlantisPressure.stacks(owner, enemies.get(2).getUUID()));
                frames.add(reference);
                if (match != null) {
                    match.ready(1);
                    match.step();
                    var actual = new Frame((int) match.state(2).supportCooldown(), match.state(1).supportSpeed(),
                            match.state(1).pressureField(), match.state(4).health(), match.state(5).health(),
                            match.state(6).health(), match.state(4).pressureStacks(), match.state(5).pressureStacks(),
                            match.state(6).pressureStacks());
                    if (!reference.equals(actual)) {
                        throw new AssertionError("Atlantis T" + tier + " augmented=" + augmented + " hit=" + hit
                                + " java=" + reference + " rust=" + actual);
                    }
                }
            }
            if (frames.getFirst().firstStacks() <= 0 || frames.getFirst().reduction() <= 0
                    || frames.getLast().secondary() >= 5000 || frames.getLast().third() >= 5000
                    || (frames.getFirst().secondStacks() > 0) != augmented) {
                throw new AssertionError("Atlantis T" + tier + " missing pressure or burst " + frames);
            }
            return frames;
        } finally {
            for (var enemy : enemies) enemy.discard();
            lane.clearTowers();
            AtlantisStates.clear(lane.ownerPlayer());
            AtlantisPressure.clearPlayer(lane.ownerPlayer());
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
