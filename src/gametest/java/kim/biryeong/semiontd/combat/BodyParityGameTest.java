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
import kim.biryeong.semiontd.tower.body.BodyTower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class BodyParityGameTest {
    private record Frame(int cooldown, double skin, double primary, double secondary, double back, double slow) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void mixedOrgansPreserveOrderDamageSkinPeriodAndSlow(GameTestHelper context) {
        for (int tier : List.of(1, 2, 3)) {
            for (boolean augmented : List.of(false, true)) {
                var baseline = CombatRuntime.javaReference(() -> run(context, tier, augmented));
                if (CombatRuntime.enabled()) {
                    var active = run(context, tier, augmented);
                    if (!baseline.equals(active)) throw new AssertionError("Body T" + tier + " differing server trace");
                }
            }
        }
        context.succeed();
    }

    private static List<Frame> run(GameTestHelper context, int tier, boolean augmented) {
        int id = 4980 + tier;
        var pos = context.absolutePos(new BlockPos(12, 2, 12));
        Vec3 center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(8, 0, 0), List.of(center), center.add(-8, 0, 0),
                BlockBounds.of(pos.offset(-9, -2, -8), pos.offset(9, 5, 8)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, UUID.randomUUID(), context.getLevel(), layout);
        if (augmented) lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(),
                List.of("job_body_s", "job_body_g1").stream().map(card -> new PlayerAugmentState.Selection(
                        5, AugmentRarity.GOLD, card, PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        var enemies = new ArrayList<SemionMonsterEntity>();
        var board = new ArrayList<BodyTower>();
        var frames = new ArrayList<Frame>();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(8) : null) {
            for (var name : List.of("heart", "brain", "skin", "eye", "genital")) {
                String key = "body_" + name + "_t" + tier;
                var tower = (BodyTower) ProductionTowerCatalog.find(key).orElseThrow().create(lane.ownerPlayer(),
                        TeamId.RED, id, GridPosition.from(pos.offset(0, 0, board.size() - 2)));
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
                    BodyCombat.configure(match, slot, tower, new Vec3(1, 0, 0));
                }
            }
            lane.markWaveStarted(1);
            var origin = board.get(2).runtimeEntity(lane).orElseThrow().position();
            for (Vec3 target : List.of(origin.add(1, 0, 0), origin.add(1, 0, .75), origin.add(-1.25, 0, .25))) {
                var monster = new Monster("pulse-" + enemies.size(), TeamId.RED, id, Optional.empty(), Optional.empty(),
                        1000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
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
                            delta.x, delta.y, delta.z, 1000, 0, 1, 0, 0, 0,
                            monster.targetPriorityScore()), CombatMatch.Skills.NONE);
                }
            }
            var heart = board.getFirst();
            var skin = board.get(2).runtimeEntity(lane).orElseThrow();
            int period = heart.type().attackIntervalTicks() + 1;
            for (int tick = 1; tick <= period * 2 + 1; tick++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                Frame reference = new Frame(heart.cooldownTicksRemaining(),
                        skin.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                        enemies.get(0).runtimeMonster().health(), enemies.get(1).runtimeMonster().health(),
                        enemies.get(2).runtimeMonster().health(),
                        enemies.getFirst().activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION));
                frames.add(reference);
                if (match != null) {
                    match.step();
                    var actual = new Frame((int) match.state(0).cooldownTicks(), match.state(2).skinReduction(),
                            match.state(5).health(), match.state(6).health(), match.state(7).health(), match.state(5).slow());
                    if (!reference.equals(actual)) {
                        throw new AssertionError("T" + tier + " augmented=" + augmented + " tick=" + tick
                                + " java=" + reference + " rust=" + actual);
                    }
                }
            }
            if (frames.getFirst().primary >= 1000 || frames.getLast().slow <= 0 || frames.getLast().cooldown <= 0) {
                throw new AssertionError("Heartbeat failed to fire or lost paired-hit effect");
            }
            return frames;
        } finally {
            for (var enemy : enemies) enemy.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
