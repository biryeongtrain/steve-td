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
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.job.VillagerAdvTowerJob;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.villager.VillagerAdvAugments;
import kim.biryeong.semiontd.tower.villager.VillagerAdvStates;
import kim.biryeong.semiontd.tower.villager.VillagerAugments;
import kim.biryeong.semiontd.tower.villager.VillagerSplashTower;
import kim.biryeong.semiontd.tower.villager.VillagerTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class VillageParityGameTest {
    private record Unit(int target, long attempts, long cooldown, double weapon, double armor, boolean graduate, double xp) {}
    private record Frame(List<Unit> board, List<Double> health) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void allVillagersAttackAndSupportOnTheSameTicks(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var types = ProductionTowerCatalog.all().stream().map(ProductionTowerCatalog.CatalogEntry::type)
                    .filter(VillagerTowers::isVillagerTower).toList();
            if (types.size() != 32) throw new AssertionError("Incomplete Villager roster " + types.size());
            for (var type : types) {
                boolean adv = VillagerTowers.isAdvVillagerTower(type);
                var partner = adv ? VillagerTowers.ADV_T1_SPLASH_TOWER : VillagerTowers.T1_SPLASH_TOWER;
                var result = compare(helper, List.of(type, partner), false);
                if (result.getLast().health().getFirst() >= 5000) throw new AssertionError("No attack " + type.id());
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void earnedSurvivalStacksAndGraduateFollowupsMatch(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var base = compare(helper, List.of(VillagerTowers.T3_CLERIC_TOWER, VillagerTowers.T2_GOLEM_TOWER), true);
            var adv = compare(helper, List.of(VillagerTowers.ADV_T3_CLERIC_TOWER, VillagerTowers.ADV_T2_GOLEM_TOWER), true);
            if (base.getFirst().health().getFirst() > 4960 || !adv.getFirst().board().getFirst().graduate()
                    || adv.getFirst().health().getLast() == 7000) {
                throw new AssertionError("No extra hits or graduate " + base.getFirst() + " " + adv.getFirst());
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static List<Frame> compare(GameTestHelper helper, List<TowerType> types, boolean enhanced) {
        var baseline = CombatRuntime.javaReference(() -> run(helper, types, enhanced));
        if (CombatRuntime.enabled() && !baseline.equals(run(helper, types, enhanced))) {
            throw new AssertionError("Village trace changed for " + types.getFirst().id());
        }
        return baseline;
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> types, boolean enhanced) {
        boolean adv = VillagerTowers.isAdvVillagerTower(types.getFirst());
        int id = enhanced ? 7720 : 7721;
        var owner = UUID.randomUUID();
        var pos = helper.absolutePos(new BlockPos(10, 2, 11));
        var center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(8, 0, 0), List.of(center), center.add(-7, 0, 0),
                BlockBounds.of(pos.offset(-9, -2, -9), pos.offset(10, 6, 9)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, owner, helper.getLevel(), layout);
        var player = new SemionPlayer(owner, "villager", TeamId.RED, id, new PlayerEconomy(EconomyConfig.defaultConfig()));
        if (adv) player.assignJob(new VillagerAdvTowerJob());
        if (enhanced) {
            var tags = adv ? List.of(VillagerAdvAugments.GRADUATE, VillagerAdvAugments.MENTOR, VillagerAdvAugments.EARLY)
                    : List.of(VillagerAugments.LONGEVITY, VillagerAugments.INHERITANCE);
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), tags.stream()
                    .map(tag -> new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, tag,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        }
        var targets = new ArrayList<SemionMonsterEntity>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var board = new ArrayList<EntityBackedTower>();
        var trace = new ArrayList<Frame>();
        int n = types.size();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 3) : null) {
            for (var type : types) {
                var actor = (EntityBackedTower) ProductionTowerCatalog.find(type.id()).orElseThrow().create(
                        owner, TeamId.RED, id, GridPosition.from(pos.offset(0, 0, board.size())));
                board.add(actor);
                lane.addTower(actor);
                if (adv) {
                    actor.setData(VillagerAdvStates.EXPERIENCE, board.size() == 1 ? 25. : 10.);
                    VillagerAdvStates.refreshTowerEffects(player, lane, actor);
                }
            }
            if (enhanced && !adv) VillagerAugments.onSelected(lane, AugmentConfig.defaults());
            lane.markWaveStarted(1);
            if (adv) {
                VillagerAdvAugments.startWave(lane);
                VillagerAdvAugments.captureGraduate(lane);
            }
            for (var tower : board) {
                var source = tower.runtimeEntity(lane).orElseThrow();
                source.setNoAi(true);
                goals.add(new TowerAttackMonsterGoal(source));
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 0,
                            tower.type().attackIntervalTicks(), 0, source.getX(), source.getY(), source.getZ(),
                            source.getHealth(), tower.type().damage(), tower.type().range(), source.chaseSpeedModifier(),
                            0, 0, tower.aggroPriority()), CombatMatch.Skills.NONE);
                    VillageCombat.configure(match, slot, tower, lane);
                }
            }
            for (int j = 0; j < 3; j++) {
                double hp = 5000 + 1000 * j;
                var monster = new Monster("village-" + j, TeamId.RED, id, Optional.empty(),
                        j == 2 ? Optional.of(TeamId.BLUE) : Optional.empty(), hp, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                entity.configureFrom(monster, layout);
                long seed = ((long) id << 32) | (j + 1);
                entity.setUUID(new UUID(seed, Long.rotateRight(seed, 16)));
                entity.setNoAi(true);
                entity.setPos(center.add(1.25 + j * .75, .5, 0));
                if (!helper.getLevel().addFreshEntity(entity)) throw new AssertionError("Missing village target");
                monster.markMinecraftEntitySpawned(entity.getId(), entity.getX(), entity.getY(), entity.getZ());
                lane.activeMonsters().add(monster);
                targets.add(entity);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(entity.getUUID(), true, id, 0, 20, 0,
                            entity.getX(), entity.getY(), entity.getZ(), hp, 0, 0, 0, 0, 0, monster.targetPriorityScore()),
                            CombatMatch.Skills.NONE);
                    VillageCombat.target(match, slot, monster);
                }
            }
            for (int tick = 1; tick <= 53; tick++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                goals.forEach(TowerAttackMonsterGoal::tick);
                var frame = new Frame(board.stream().map(tower -> {
                    var source = tower.runtimeEntity(lane).orElseThrow();
                    return new Unit(targets.indexOf(source.currentAttackTarget()),
                            tower instanceof VillagerSplashTower splash ? splash.attackAttempts() : 0,
                            tower.cooldownTicksRemaining(), source.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            source.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                            VillagerAdvAugments.isGraduate(tower), VillagerAdvStates.experience(tower));
                }).toList(), targets.stream().map(e -> e.runtimeMonster().health()).toList());
                trace.add(frame);
                if (match == null) continue;
                match.step();
                var actors = new ArrayList<Unit>();
                for (int i = 0; i < n; i++) {
                    var out = match.state(i);
                    actors.add(new Unit(out.target() < 0 ? -1 : out.target() - n, out.clericAttempts(), out.allayCooldown(),
                            out.villagePower(), out.villageDefense(), out.graduate(), out.experience()));
                }
                var actual = new Frame(actors, List.of(match.state(n).health(), match.state(n+1).health(), match.state(n+2).health()));
                if (!frame.equals(actual)) {
                    throw new AssertionError(types.getFirst().id() + " enhanced=" + enhanced + " tick=" + tick
                            + " java=" + frame + " rust=" + actual);
                }
            }
            return trace;
        } finally {
            targets.forEach(SemionMonsterEntity::discard);
            VillagerAdvStates.clear(owner);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
