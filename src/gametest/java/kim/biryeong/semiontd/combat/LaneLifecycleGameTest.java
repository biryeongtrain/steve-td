package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.boss.BossMonster;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TeamLaneGroup;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.undead.UndeadAugments;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class LaneLifecycleGameTest {
    private record Sample(String id, double current, double max, double damage, boolean pending,
                          boolean present, boolean broken, GridPosition position) {}

    private static void compare(Supplier<List<Sample>> scenario) {
        var java = CombatRuntime.javaReference(scenario);
        if (!CombatRuntime.enabled()) return;
        var actual = scenario.get();
        check(java.size() == actual.size(), "Different sample counts");
        for (int i = 0; i < java.size(); i++) {
            check(java.get(i).equals(actual.get(i)), "sample " + i + " java=" + java.get(i) + " rust=" + actual.get(i));
        }
    }

    @GameTest
    public void neighboringDeathsAndFinalDefensePreserveTeamOrder(GameTestHelper context) {
        compare(() -> sharedDeaths(context));
        context.succeed();
    }

    @GameTest
    public void simultaneousRevivalAndSecondDeathBreakLaneExactlyOnce(GameTestHelper context) {
        compare(() -> revival(context));
        context.succeed();
    }

    private static List<Sample> sharedDeaths(GameTestHelper context) {
        var group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        List<Sample> trace = new ArrayList<>();
        try {
            PlayerLane left = lane(context, group, 31);
            PlayerLane right = lane(context, group, 32);
            Tower victim = place(context, left, "t1_zombie_tower", 5);
            Tower other = place(context, left, "t1_skeleton_tower", 6);
            var fox = place(context, right, "t1_fox_tower", 4);
            var melee = place(context, right, "t2_melee_tower", 5);
            var ranged = place(context, right, "t2_ranged_skeleton_tower", 6);
            var cat = place(context, right, "t2_anti_tanker_cat_tower", 7);
            var distant = place(context, right, "t2_lane_clear_cat_tower", 24);
            capture(trace, right);
            double firstMax = melee.currentMaxHealth();
            var enemy = new Monster("combat-nearby", TeamId.RED, left.laneId(), Optional.empty(), Optional.empty(),
                    100, 0, 1, AttackKind.MELEE, "minecraft:zombie", 3);
            Vec3 position = Vec3.atCenterOf(context.absolutePos(new BlockPos(5, 2, 5))).add(0, .5, 0);
            var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
            entity.configureFrom(enemy, null);
            entity.setNoAi(true);
            entity.setPos(position);
            check(context.getLevel().addFreshEntity(entity), "monster spawn");
            enemy.markMinecraftEntitySpawned(entity.getId(), position.x, position.y, position.z);
            left.activeMonsters().add(enemy);
            enemy.damage(1_000);
            left.tick(context.getLevel().getServer());
            capture(trace, right);
            check(left.activeMonsters().isEmpty(), "death must resolve");
            check(melee.currentMaxHealth() > firstMax, "cross-lane melee growth");
            double afterMonster = damage(fox);
            check(afterMonster > trace.getFirst().damage(), "fox stack");
            check(damage(ranged) > trace.get(2).damage() && damage(cat) > trace.get(3).damage(), "other recipients");
            check(damage(distant) == trace.get(4).damage(), "out of range recipient");
            check(left.killTowers(List.of(victim, victim, other)).size() == 2, "duplicate victims");
            capture(trace, right);
            check(damage(fox) == afterMonster, "a tower must not charge the fox");
            check(melee.currentMaxHealth() > trace.get(6).max(), "tower death must charge the skeleton");
            left.tick(context.getLevel().getServer());
            capture(trace, right);
            check(trace.subList(10, 15).equals(trace.subList(15, 20)), "duplicate death notifications");
            group.forceFinalDefense();
            capture(trace, right);
            group.forceFinalDefense();
            capture(trace, right);
            check(trace.subList(20, 25).equals(trace.subList(25, 30)), "double final defense");
            return trace;
        } finally {
            group.closeRuntime();
        }
    }

    private static List<Sample> revival(GameTestHelper context) {
        var group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        List<Sample> trace = new ArrayList<>();
        try {
            var lane = lane(context, group, 33);
            var a = place(context, lane, "t1_zombie_tower", 3);
            var b = place(context, lane, "t1_zombie_tower", 6);
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(15, AugmentRarity.GOLD, UndeadAugments.SECOND_CHANCE,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
            for (var tower : List.of(a, b)) tower.runtimeEntity(lane).orElseThrow().setHealth(0);
            for (int tick = 0; tick <= 20; tick++) {
                lane.tick(context.getLevel().getServer());
                capture(trace, lane);
                check(!lane.laneDefenseBroken(), "premature lane collapse at " + tick);
                for (var tower : List.of(a, b)) {
                    check(UndeadAugments.hasPendingRevival(tower) == (tick < 20), "unexpected revive time " + tick);
                    if (tick == 20) {
                        check(tower.runtimeEntity(lane).orElseThrow().isAlive(), "respawn");
                        check(Math.abs(tower.health() / tower.currentMaxHealth() - .6) < .00001, "revive ratio");
                    }
                }
            }
            for (var tower : List.of(a, b)) tower.runtimeEntity(lane).orElseThrow().setHealth(0);
            lane.tick(context.getLevel().getServer());
            check(lane.laneDefenseBroken(), "second deaths must collapse lane");
            capture(trace, lane);
            return trace;
        } finally {
            group.closeRuntime();
        }
    }

    private static PlayerLane lane(GameTestHelper context, TeamLaneGroup group, int index) {
        var origin = context.absolutePos(new BlockPos(0, 2, 0));
        var start = Vec3.atCenterOf(origin);
        var layout = new LaneRegionLayout(index, start, List.of(start.add(6, 0, 0)), start.add(6, 0, 9),
                BlockBounds.of(origin.offset(-1, -2, -1), origin.offset(26, 5, 14)),
                List.of(GridPosition.from(origin.offset(4, 0, 10)), GridPosition.from(origin.offset(6, 0, 8))));
        var lane = new PlayerLane(TeamId.RED, index, UUID.randomUUID(), context.getLevel(), layout);
        group.addLane(lane);
        return lane;
    }

    private static EntityBackedTower place(GameTestHelper context, PlayerLane lane, String id, int x) {
        var tower = (EntityBackedTower) ProductionTowerCatalog.find(id).orElseThrow().create(lane.ownerPlayer(),
                TeamId.RED, lane.laneId(), GridPosition.from(context.absolutePos(new BlockPos(x, 2, 5))));
        lane.addTower(tower);
        tower.runtimeEntity(lane).orElseThrow().setNoAi(true);
        return tower;
    }

    private static double damage(Tower tower) {
        return tower.modifyAttackDamage(null, null, tower.type().damage());
    }

    private static void capture(List<Sample> trace, PlayerLane lane) {
        for (var tower : lane.towers()) {
            trace.add(new Sample(tower.type().id(), tower.health(), tower.currentMaxHealth(), damage(tower),
                    UndeadAugments.hasPendingRevival(tower), ((EntityBackedTower) tower).runtimeEntity(lane)
                    .filter(e -> e.isAlive()).isPresent(), lane.laneDefenseBroken(), tower.position()));
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
