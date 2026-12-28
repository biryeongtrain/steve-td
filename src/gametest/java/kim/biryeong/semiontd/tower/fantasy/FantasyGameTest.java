package kim.biryeong.semiontd.tower.fantasy;

import java.nio.charset.StandardCharsets;
import eu.pb4.polymer.virtualentity.api.elements.GenericEntityElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.model.TowerModelHolder;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.visual.CandleDisplay;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.game.TowerSellResult;
import kim.biryeong.semiontd.game.TowerUpgradeResult;
import kim.biryeong.semiontd.gametest.SyntheticArenaFactory;
import kim.biryeong.semiontd.job.FantasyTowerJob;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class FantasyGameTest {
    @GameTest(maxTicks = 120)
    public void placementUpgradeAndRoundSettlementUseTheRealGame(GameTestHelper context) {
        TowerBalanceConfig defaults = TowerBalanceConfig.defaultConfig();
        UUID owner = stableUuid("fantasy-real-owner");
        SemionGame game = null;
        try {
            TowerBalanceRuntime.apply(defaults);
            ProductionTowerCatalogs.reloadBuiltIns(defaults);
            game = new SemionGame(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(),
                    SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO)));
            require(game.selectJob(owner, FantasyTowerJob.ID), "Fantasy job selection must succeed.");
            require(game.start(context.getLevel().getServer(), new ParticipantSelectionPlan(MatchMode.NORMAL,
                    List.of(new AssignedParticipant(owner, "fantasy-tester", TeamId.RED, 1)), Set.of(), 1)),
                    "Fantasy game must start.");
            game.players().get(owner).economy().addMineral(10_000);
            PlayerLane lane = game.playerLane(owner).orElseThrow();
            JobContext jobContext = new JobContext(game, game.players().get(owner));
            FantasyTowerJob job = new FantasyTowerJob();

            GridPosition spring = grow(game, owner, lane, FantasyTowers.SPRING_FAIRY);
            requireState(owner, FantasyPeriod.DAWN, 0, "An upgrade must open dawn before the round ends");
            job.onRoundEnded(jobContext, 1);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DAWN, 0)),
                    "A lone spring fairy must open dawn, got " + FantasyStates.state(owner));

            GridPosition star = grow(game, owner, lane, FantasyTowers.STAR_FAIRY);
            requireState(owner, FantasyPeriod.GOLDEN, 0, "Balance must open golden at once without adding darkness");
            job.onRoundEnded(jobContext, 2);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.GOLDEN, 10)),
                    "Equal production must open golden and add both outputs, got " + FantasyStates.state(owner));

            require(ProductionTowerService.upgradeTower(game, owner, spring,
                    FantasyTowers.RADIANT_SPRING_FAIRY.id()) == TowerUpgradeResult.SUCCESS, "Radiant upgrade must succeed.");
            requireState(owner, FantasyPeriod.DAWN, 10, "Breaking the balance must end golden at once");
            job.onRoundEnded(jobContext, 3);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DAWN, 5)),
                    "The difference must drain darkness outside dark periods, got " + FantasyStates.state(owner));

            require(ProductionTowerService.sellTower(game, owner, spring).result() == TowerSellResult.SUCCESS,
                    "Selling the radiant fairy must succeed.");
            requireState(owner, FantasyPeriod.DUSK, 5, "Selling must hand the period to the other side at once");
            require(ProductionTowerService.sellTower(game, owner, star).result() == TowerSellResult.SUCCESS,
                    "Selling the star fairy must succeed.");
            requireState(owner, FantasyPeriod.NONE, 5, "Without production there must be no period");

            BlockPos wing = emptyPosition(lane);
            require(ProductionTowerService.placeTower(game, owner, wing, FantasyTowers.DIMENSION_WING.id())
                    == TowerPlacementResult.SUCCESS, "The first dimension wing must be placed.");
            requireState(owner, FantasyPeriod.DUSK, 5, "The wing alone must open dusk");
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), FantasyTowers.DIMENSION_WING.id())
                    == TowerPlacementResult.TOWER_LIMIT_REACHED, "A second dimension wing must be refused.");
            require(ProductionTowerService.sellTower(game, owner, GridPosition.from(wing)).result() == TowerSellResult.SUCCESS
                    && ProductionTowerService.placeTower(game, owner, wing, FantasyTowers.DIMENSION_WING.id())
                    == TowerPlacementResult.SUCCESS, "Selling the wing must free its slot.");
            BlockPos wax = emptyPosition(lane);
            require(ProductionTowerService.placeTower(game, owner, wax, FantasyTowers.WAXSCALE.id())
                    == TowerPlacementResult.SUCCESS, "The wing must not use up the waxscale slot.");
            requireState(owner, FantasyPeriod.GOLDEN, 5, "One wing and one waxscale must balance");
            require(ProductionTowerService.placeTower(game, owner, emptyPosition(lane), FantasyTowers.WAXSCALE.id())
                    == TowerPlacementResult.TOWER_LIMIT_REACHED, "A second waxscale must be refused.");

            game.close();
            game = null;
            require(FantasyStates.state(owner).equals(FantasyStates.State.INITIAL), "Match close must clear the period.");
            context.succeed();
        } finally {
            if (game != null) {
                game.close();
            }
            FantasyStates.clear(owner);
        }
    }

    @GameTest(maxTicks = 120)
    public void periodsChangeStatsForOneRoundOnly(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = stableUuid("fantasy-period-owner");
        UUID other = stableUuid("fantasy-period-other");
        PlayerLane lane = lane(context, owner);
        AreaEffectLaneIndex.register(lane);
        prepareFloor(context);
        try {
            FantasyTower colorless = add(context, lane, FantasyTowers.COLORLESS_FAIRY, owner, new BlockPos(1, 2, 1));
            FantasyTower first = add(context, lane, FantasyTowers.RADIANT_SPRING_FAIRY, owner, new BlockPos(3, 2, 1));
            FantasyTower second = add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(5, 2, 1));
            add(context, lane, FantasyTowers.SPRING_FAIRY, other, new BlockPos(1, 2, 5));
            FantasyTower star = add(context, lane, FantasyTowers.DUSK_STAR_FAIRY, owner, new BlockPos(3, 2, 5));

            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(50, colorless.currentMaxHealth(), "Dawn colorless health");
            requireClose(200, first.currentMaxHealth(), "Dawn must count both own spring towers and no other owner's");
            requireClose(120, second.currentMaxHealth(), "Dawn spring health");
            requireClose(130, star.currentMaxHealth(), "Dawn star health");
            requireClose(200, first.health(), "A full tower must stay full");
            requireClose(200, entity(context, first).getMaxHealth(), "Entity health must match the runtime");
            requireClose(88, first.modifyIncomingDamage(entity(context, first), null, 100), "Dawn damage reduction");
            requireClose(0, first.permanentFlatDamageBonus(), "Dawn must not grant dusk damage");

            first.resetForRound(lane);
            requireClose(170, first.currentMaxHealth(), "Round reset must remove the bonus");
            requireClose(170, first.health(), "Round reset must restore full base health");

            colorless.resetForRound(lane);
            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(30, colorless.currentMaxHealth(), "Dusk must not grant dawn health");
            requireClose(2, colorless.permanentFlatDamageBonus(), "Dusk colorless damage");
            requireClose(3, first.permanentFlatDamageBonus(), "Dusk radiant damage");
            requireClose(1.5, star.permanentFlatDamageBonus(), "Dusk star damage");
            requireClose(100, first.modifyIncomingDamage(entity(context, first), null, 100), "Dusk must not reduce damage");

            startWave(lane, owner, FantasyPeriod.GOLDEN);
            requireClose(220, first.currentMaxHealth(), "Golden must add 10% on top of dawn health");
            requireClose(3, first.permanentFlatDamageBonus(), "Golden must also enable dusk");

            startWave(lane, owner, FantasyPeriod.DARK);
            requireClose(144.5, first.currentMaxHealth(), "Dark must cut health by 15%");
            requireClose(90, first.modifyAttackDamage(entity(context, first), null, 100), "Dark must cut damage by 10%");
            requireClose(0, first.permanentFlatDamageBonus(), "Dark must disable both effects");
            context.succeed();
        } finally {
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FantasyStates.clear(owner);
        }
    }

    @GameTest(maxTicks = 120)
    public void duskStarSplashesOnlyDuringDusk(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = stableUuid("fantasy-splash-owner");
        PlayerLane lane = lane(context, owner);
        List<SemionMonsterEntity> spawned = new ArrayList<>();
        AreaEffectLaneIndex.register(lane);
        prepareFloor(context);
        try {
            FantasyTower star = add(context, lane, FantasyTowers.DUSK_STAR_FAIRY, owner, new BlockPos(3, 2, 3));
            SemionTowerEntity source = entity(context, star);
            Vec3 center = source.position().add(0, 0, 2);
            Monster primary = spawn(context, lane, center, "fantasy-primary", spawned);
            Monster near = spawn(context, lane, center.add(1, 0, 0), "fantasy-near", spawned);
            Monster far = spawn(context, lane, center.add(3.5, 0, 0), "fantasy-far", spawned);

            startWave(lane, owner, FantasyPeriod.DAWN);
            star.onAttackResolved(source, spawned.getFirst(), 100, 100, 100, false);
            requireClose(1000, near.health(), "Dawn must not splash");

            startWave(lane, owner, FantasyPeriod.DUSK);
            star.onAttackResolved(source, spawned.getFirst(), 100, 100, 100, false);
            requireClose(948, near.health(), "One dusk tower must splash 52%");
            requireClose(1000, primary.health(), "Splash must exclude the primary target");
            requireClose(1000, far.health(), "Splash must stop at two blocks");
            context.succeed();
        } finally {
            spawned.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FantasyStates.clear(owner);
        }
    }

    @GameTest(maxTicks = 120)
    public void dawnSpringsHealAndShieldNearbyTowers(GameTestHelper context) {
        withLane(context, "fantasy-dawn-spring", (lane, owner, spawned) -> {
            FantasyTower guardian = add(context, lane, FantasyTowers.GUARDIAN_SPRING, owner, new BlockPos(1, 2, 1));
            FantasyTower sun = add(context, lane, FantasyTowers.SUN_SPRING, owner, new BlockPos(3, 2, 1));
            FantasyTower fairy = add(context, lane, FantasyTowers.STAR_FAIRY, owner, new BlockPos(3, 2, 3));
            FantasyTower far = add(context, lane, FantasyTowers.STAR_FAIRY, owner, new BlockPos(7, 2, 7));
            startWave(lane, owner, FantasyPeriod.DAWN);

            // 별의 요정 70 + 황혼 생산 타워 2기 x 10, 태양 오라 +3%
            requireClose(92.7, fairy.currentMaxHealth(), "Sun aura must add 3% max health");
            requireClose(89, fairy.modifyIncomingDamage(entity(context, fairy), null, 100), "Both auras must add up");
            requireClose(100, far.modifyIncomingDamage(entity(context, far), null, 100), "Auras must stop at their radius");
            requireClose(79.9, guardian.modifyIncomingDamage(entity(context, guardian), null, 100),
                    "Guardian must combine its own 15% with the sun aura");
            requireClose(71.25, sun.modifyIncomingDamage(entity(context, sun), null, 100),
                    "Sun must combine its own 25% with the guardian aura");

            entity(context, fairy).setHealth(10);
            fairy.syncHealth(10);
            guardian.tick(lane);
            requireClose(10 + 30 + 82.7 * 0.03, fairy.health(), "Guardian must heal the lowest damaged tower");
            guardian.tick(lane);
            requireClose(10 + 30 + 82.7 * 0.03, fairy.health(), "The heal must wait for its cooldown");

            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(100, fairy.modifyIncomingDamage(entity(context, fairy), null, 100), "Dusk must drop the aura");
        });
    }

    @GameTest(maxTicks = 120)
    public void auraStacksStopAtThree(GameTestHelper context) {
        withLane(context, "fantasy-aura-cap", (lane, owner, spawned) -> {
            FantasyTower fairy = add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(3, 2, 3));
            add(context, lane, FantasyTowers.GUARDIAN_SPRING, owner, new BlockPos(2, 2, 3));
            add(context, lane, FantasyTowers.GUARDIAN_SPRING, owner, new BlockPos(4, 2, 3));
            add(context, lane, FantasyTowers.GUARDIAN_SPRING, owner, new BlockPos(3, 2, 2));
            add(context, lane, FantasyTowers.SUN_SPRING, owner, new BlockPos(3, 2, 4));
            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(84, fairy.modifyIncomingDamage(entity(context, fairy), null, 100),
                    "Three stacks must keep the strongest aura first");
        });
    }

    @GameTest(maxTicks = 120)
    public void duskSpringsStrikeTheLowestEnemies(GameTestHelper context) {
        withLane(context, "fantasy-dusk-spring", (lane, owner, spawned) -> {
            FantasyTower sun = add(context, lane, FantasyTowers.SUN_SPRING, owner, new BlockPos(3, 2, 3));
            Vec3 center = entity(context, sun).position().add(0, 0, 2);
            Monster healthy = spawn(context, lane, center, "fantasy-healthy", spawned);
            Monster low = spawn(context, lane, center.add(1, 0, 0), "fantasy-low", spawned);
            Monster lower = spawn(context, lane, center.add(-1, 0, 0), "fantasy-lower", spawned);
            low.syncHealth(800);
            lower.syncHealth(700);
            startWave(lane, owner, FantasyPeriod.DUSK);
            sun.tick(lane);
            requireClose(1000, healthy.health(), "Only the two lowest enemies may be hit");
            requireClose(800 - 100 - 200 * 0.02, low.health(), "Strike must add 2% missing health");
            requireClose(700 - 100 - 300 * 0.02, lower.health(), "Strike must add 2% missing health");
            requireClose(125, spawned.get(1).towerDamageTaken(100), "Struck enemies must take 25% more damage");
            requireClose(100, spawned.get(0).towerDamageTaken(100), "Untouched enemies must not be marked");
            sun.tick(lane);
            requireClose(594, lower.health(), "The strike must wait for its cooldown");
        });
    }

    @GameTest(maxTicks = 120)
    public void stormSpringsRetaliateBurnAndEmpowerDuskTowers(GameTestHelper context) {
        withLane(context, "fantasy-storm-spring", (lane, owner, spawned) -> {
            FantasyTower ragnarok = add(context, lane, FantasyTowers.RAGNAROK_SPRING, owner, new BlockPos(3, 2, 3));
            FantasyTower storm = add(context, lane, FantasyTowers.STORM_SPRING, owner, new BlockPos(5, 2, 3));
            FantasyTower guardian = add(context, lane, FantasyTowers.GUARDIAN_SPRING, owner, new BlockPos(1, 2, 3));
            SemionTowerEntity source = entity(context, ragnarok);
            Vec3 center = source.position().add(0, 0, 2);
            Monster near = spawn(context, lane, center, "fantasy-burned", spawned);
            Monster far = spawn(context, lane, center.add(-3.5, 0, 0), "fantasy-unburned", spawned);
            SemionMonsterEntity attacker = spawned.getFirst();

            startWave(lane, owner, FantasyPeriod.DAWN);
            var hit = attacker.damageSources().mobAttack(attacker);
            for (int i = 0; i < 200 && near.health() == 1000; i++) {
                ragnarok.onDamaged(source, hit, 1, 300, 299);
            }
            requireClose(1000 - (10 + 40 * 0.5), near.health(), "Retaliation must add half of the owner's dusk output");
            require(attacker.isStunned(), "Ragnarok retaliation must stun.");

            startWave(lane, owner, FantasyPeriod.DUSK);
            near.syncHealth(1000);
            attacker.setHealth(1000);
            requireClose(102, ragnarok.modifyAttackDamage(source, attacker, 100), "Both storm springs must add 1%");
            requireClose(100, guardian.modifyAttackDamage(entity(context, guardian), attacker, 100),
                    "Towers without dusk output must not be empowered");
            int saved = 0;
            for (int i = 0; i < 100; i++) {
                ragnarok.onAttackResolved(source, attacker, 0, 0, 0, false);
                saved += 15 - ragnarok.adjustAttackInterval(15);
            }
            require(saved == 14, "1% attack speed must save about 14 ticks over 100 attacks, got " + saved);

            storm.onAttackResolved(entity(context, storm), attacker, 0, 0, 0, false);
            requireClose(1000 - 60, near.health(), "The field must strike as soon as it appears");
            SemionMonsterEntity outsider = spawned.get(1);
            Vec3 outside = outsider.position();
            for (int i = 0; i < 100; i++) {
                if (i == 30) {
                    outsider.setPos(center.add(-1, 0, 0));
                }
                if (i == 50) {
                    attacker.setPos(outside);
                }
                ragnarok.tick(lane);
                storm.tick(lane);
            }
            requireClose(1000 - 180, near.health(), "Leaving the field must stop its damage, and a weaker field must not stack");
            requireClose(1000 - 120, far.health(), "An enemy that walks in later must be struck by every remaining pulse");

            FantasyTower secondStorm = add(context, lane, FantasyTowers.STORM_SPRING, owner, new BlockPos(5, 2, 5));
            attacker.setPos(center);
            outsider.setPos(center.add(-3.5, 0, 0));
            startWave(lane, owner, FantasyPeriod.DUSK);
            near.syncHealth(1000);
            far.syncHealth(1000);
            attacker.setHealth(1000);
            outsider.setHealth(1000);
            for (FantasyTower tower : List.of(storm, secondStorm)) {
                tower.onAttackResolved(entity(context, tower), attacker, 0, 0, 0, false);
            }
            for (int i = 0; i < 100; i++) {
                storm.tick(lane);
                secondStorm.tick(lane);
            }
            requireClose(1000 - 120, near.health(), "Equal fields must not stack");
            requireClose(1000, far.health(), "The field must stop at three blocks");
        });
    }

    @GameTest(maxTicks = 120)
    public void chaosSpringsAwakenOnlyDuringDark(GameTestHelper context) {
        withLane(context, "fantasy-chaos-spring", (lane, owner, spawned) -> {
            FantasyTower chaos = add(context, lane, FantasyTowers.CHAOS_SPRING, owner, new BlockPos(3, 2, 3));
            FantasyTower pitch = add(context, lane, FantasyTowers.PITCH_BLACK_SPRING, owner, new BlockPos(5, 2, 3));
            SemionTowerEntity source = entity(context, chaos);
            Vec3 center = source.position().add(0, 0, 2);
            Monster primary = spawn(context, lane, center, "fantasy-dark-primary", spawned);

            startWave(lane, owner, FantasyPeriod.GOLDEN);
            requireClose(330, chaos.currentMaxHealth(), "Golden chaos health");
            requireClose(5, chaos.permanentFlatDamageBonus(), "Golden chaos damage");
            chaos.tick(lane);
            requireClose(1000, primary.health(), "The bolt must wait for dark");

            startWave(lane, owner, FantasyPeriod.DARK);
            requireClose(510, chaos.currentMaxHealth(), "Dark chaos health");
            requireClose(255, pitch.currentMaxHealth(), "Dark pitch black health");
            requireClose(50, chaos.permanentFlatDamageBonus(), "Dark chaos damage");
            chaos.tick(lane);
            requireClose(700, primary.health(), "Dark must fire a 300 magic bolt");
            chaos.tick(lane);
            requireClose(700, primary.health(), "The bolt must wait for its cooldown");
            chaos.onNearbyTowerDeath(lane, pitch);
            chaos.tick(lane);
            requireClose(400, primary.health(), "An own tower death must reset the bolt");

            Monster near = spawn(context, lane, center.add(2.2, 0, 0), "fantasy-dark-near", spawned);
            chaos.onAttackResolved(source, spawned.getFirst(), 100, 100, 100, false);
            requireClose(950, near.health(), "Dark must splash 50% within 2.5 blocks");

            FantasyStates.set(owner, new FantasyStates.State(FantasyPeriod.DARK, 3000));
            FantasyStates.settleRound(owner, lane);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DARK, 3090)),
                    "Dark springs must feed the gauge, got " + FantasyStates.state(owner));
            FantasyStates.set(owner, new FantasyStates.State(FantasyPeriod.GOLDEN, 100));
            FantasyStates.settleRound(owner, lane);
            require(FantasyStates.state(owner).darkness() == 100, "The gauge must not grow outside dark.");
        });
    }

    @GameTest(maxTicks = 120)
    public void springStonesStayStillWhileTheCoreTurns(GameTestHelper context) {
        withLane(context, "fantasy-fixed-stones", (lane, owner, spawned) -> {
            SemionTowerEntity source = entity(context, add(context, lane, FantasyTowers.CHAOS_SPRING, owner, new BlockPos(3, 2, 3)));
            source.yBodyRot = 90;
            var holder = (TowerModelHolder<?>) source.getHolder();
            var viewer = context.makeMockServerPlayerInLevel();
            Map<String, Float> yaws = new HashMap<>();
            for (var bone : holder.getBones()) {
                holder.updateElement(viewer, bone, bone.getDefaultPose());
                yaws.put(bone.name(), ((GenericEntityElement) bone.element()).getYaw());
            }
            context.getLevel().getServer().getPlayerList().remove(viewer);
            require(yaws.equals(Map.of("base_fixed", 0.0F, "core", 90.0F, "orbit", 90.0F)),
                    "Only the stones may ignore the tower's facing, got " + yaws);
        });
    }

    @GameTest(maxTicks = 120)
    public void guardiansBoostProductionOnlyInTheirPeriod(GameTestHelper context) {
        withLane(context, "fantasy-production", (lane, owner, spawned) -> {
            add(context, lane, FantasyTowers.SCALE_GUARDIAN, owner, new BlockPos(1, 2, 1));
            add(context, lane, FantasyTowers.SCALE_GUARDIAN, owner, new BlockPos(3, 2, 1));
            add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(5, 2, 1));
            requireProduction(lane, owner, FantasyPeriod.NONE, 25, 10);
            requireProduction(lane, owner, FantasyPeriod.DAWN, 25 + 3 * 10, 10);
            requireProduction(lane, owner, FantasyPeriod.DUSK, 25, 10 + 2 * 10);
            requireProduction(lane, owner, FantasyPeriod.DARK, 25, 10);
            requireProduction(lane, owner, FantasyPeriod.GOLDEN, 55, 30);

            FantasyStates.set(owner, new FantasyStates.State(FantasyPeriod.GOLDEN, 100));
            FantasyStates.settleRound(owner, lane);
            require(FantasyStates.state(owner).equals(new FantasyStates.State(FantasyPeriod.DAWN, 85)),
                    "Darkness must drain by the base difference of 15, got " + FantasyStates.state(owner));
        });
    }

    @GameTest(maxTicks = 120)
    public void guardianPenaltiesDoNotStack(GameTestHelper context) {
        withLane(context, "fantasy-penalty", (lane, owner, spawned) -> {
            FantasyTower sun = add(context, lane, FantasyTowers.SUN_GATEKEEPER, owner, new BlockPos(1, 2, 1));
            add(context, lane, FantasyTowers.RADIANT_GATEKEEPER, owner, new BlockPos(3, 2, 1));
            FantasyTower star = add(context, lane, FantasyTowers.STAR_FAIRY, owner, new BlockPos(5, 2, 1));
            FantasyTower enforcer = add(context, lane, FantasyTowers.ENFORCER, owner, new BlockPos(1, 2, 4));
            add(context, lane, FantasyTowers.ENFORCER, owner, new BlockPos(3, 2, 4));

            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(90, power(context, star), "Two sun towers must cut dusk damage only once");
            requireClose(45, power(context, enforcer), "Dawn must also halve the enforcer itself");
            requireClose(100, power(context, sun), "Dawn towers must keep their damage");
            requireClose(320, sun.currentMaxHealth(), "Dawn must not cut dawn tower health");

            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(100, power(context, star), "Dusk must drop the dawn penalty");
            requireClose(100, power(context, enforcer), "Dusk enforcer damage");
            requireClose(80, power(context, sun), "Dusk must cut the sun gatekeeper itself");
            requireClose(288, sun.currentMaxHealth(), "Two enforcers must cut dawn health only once");
            sun.resetForRound(lane);
            requireClose(320, sun.currentMaxHealth(), "Round reset must remove the penalty");
        });
    }

    @GameTest(maxTicks = 120)
    public void judgesGrantRangeAndDodgeAtTheirThreshold(GameTestHelper context) {
        withLane(context, "fantasy-judge", (lane, owner, spawned) -> {
            FantasyTower fairy = add(context, lane, FantasyTowers.STAR_FAIRY, owner, new BlockPos(7, 2, 7));
            addMany(context, lane, FantasyTowers.JUDGE, owner, 8);
            SemionMonsterEntity attacker = spawnAttacker(context, lane, fairy, spawned);
            var hit = attacker.damageSources().mobAttack(attacker);
            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(5, entity(context, fairy).attackRange(), "Eight judges make 1360 and must not reach 1500");
            require(countDodges(context, fairy, hit) == 0, "Nothing may dodge below the threshold.");

            add(context, lane, FantasyTowers.JUDGE, owner, new BlockPos(1, 2, 6));
            startWave(lane, owner, FantasyPeriod.DAWN);
            requireClose(6, entity(context, fairy).attackRange(), "Nine judges must add one range once");
            int dodged = countDodges(context, fairy, hit);
            require(dodged > 80 && dodged < 250, "About 8% of 2000 hits must be dodged, got " + dodged);
            fairy.resetForRound(lane);
            requireClose(5, entity(context, fairy).attackRange(), "Round reset must remove the range");
        });
    }

    @GameTest(maxTicks = 120)
    public void enforcersGrantHealthAndBonusHitsAtTheirThreshold(GameTestHelper context) {
        withLane(context, "fantasy-enforcer", (lane, owner, spawned) -> {
            FantasyTower fairy = add(context, lane, FantasyTowers.STAR_FAIRY, owner, new BlockPos(7, 2, 7));
            addMany(context, lane, FantasyTowers.ENFORCER, owner, 9);
            SemionMonsterEntity target = spawnAttacker(context, lane, fairy, spawned);
            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(77, fairy.currentMaxHealth(), "Nine enforcers must add 10% health once");
            int bonus = 0;
            for (int i = 0; i < 2000; i++) {
                double damage = fairy.modifyAttackDamage(entity(context, fairy), target, 100);
                require(Math.abs(damage - 100) < 1.0E-4 || Math.abs(damage - 150) < 1.0E-4, "Unexpected damage " + damage);
                bonus += damage > 125 ? 1 : 0;
            }
            require(bonus > 80 && bonus < 250, "About 8% of 2000 hits must deal 50% more, got " + bonus);
        });
    }

    @GameTest(maxTicks = 120)
    public void judgeBurnHealsRefreshesAndSpreads(GameTestHelper context) {
        withLane(context, "fantasy-burn", (lane, owner, spawned) -> {
            FantasyTower judge = add(context, lane, FantasyTowers.JUDGE, owner, new BlockPos(1, 2, 1));
            SemionTowerEntity source = entity(context, judge);
            Vec3 center = source.position().add(0, 0, 1);
            Monster burned = spawn(context, lane, center, "fantasy-burning", spawned);
            Monster near = spawn(context, lane, center.add(3, 0, 0), "fantasy-catches", spawned);
            Monster far = spawn(context, lane, center.add(5.5, 0, 0), "fantasy-safe", spawned);
            startWave(lane, owner, FantasyPeriod.NONE);
            source.setHealth(100);
            judge.syncHealth(100);

            judge.onAttackResolved(source, spawned.get(0), 100, 100, 100, false);
            judge.onAttackResolved(source, spawned.get(0), 100, 100, 100, false);
            for (int i = 0; i < 80; i++) {
                spawned.forEach(SemionMonsterEntity::tick);
            }
            requireClose(1000 - 105, burned.health(), "35% per second must burn for three seconds without stacking");
            requireClose(100 + 105, judge.health(), "The judge must heal by the burn damage");

            judge.onAttackResolved(source, spawned.get(0), 100, 100, 100, false);
            spawned.get(0).discard();
            judge.onNearbyMonsterDeath(lane, burned, null);
            for (int i = 0; i < 80; i++) {
                spawned.get(1).tick();
                spawned.get(2).tick();
            }
            requireClose(895, near.health(), "The fire must jump to the enemy within five blocks");
            requireClose(1000, far.health(), "The fire must not jump past five blocks");
        });
    }

    @GameTest(maxTicks = 120)
    public void goldenGuardiansWeakenAndHuntIncomeUnits(GameTestHelper context) {
        withLane(context, "fantasy-golden", (lane, owner, spawned) -> {
            FantasyTower scale = add(context, lane, FantasyTowers.SCALE_GUARDIAN, owner, new BlockPos(1, 2, 1));
            FantasyTower moon = add(context, lane, FantasyTowers.MOONLIGHT_GATEKEEPER, owner, new BlockPos(3, 2, 1));
            FantasyTower full = add(context, lane, FantasyTowers.FULL_MOON_GATEKEEPER, owner, new BlockPos(5, 2, 1));
            Vec3 center = entity(context, moon).position().add(0, 0, 2);
            spawn(context, lane, center, "fantasy-wave", spawned);
            spawn(context, lane, center.add(1, 0, 0), "fantasy-income", Optional.of(TeamId.BLUE), spawned);
            SemionMonsterEntity wave = spawned.get(0);
            SemionMonsterEntity income = spawned.get(1);
            double base = wave.attackDamageAmount();

            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(100, scale.modifyAttackDamage(entity(context, scale), income, 100), "Only golden may hunt income units");
            moon.onAttackResolved(entity(context, moon), wave, 1, 1, 1, false);
            requireClose(base, wave.attackDamageAmount(), "Only golden may weaken");

            startWave(lane, owner, FantasyPeriod.GOLDEN);
            requireClose(130, scale.modifyAttackDamage(entity(context, scale), income, 100), "Golden income damage");
            requireClose(100, scale.modifyAttackDamage(entity(context, scale), wave, 100), "Wave units must take normal damage");
            requireClose(120, power(context, moon), "Golden moonlight damage");
            requireClose(130, power(context, full), "Golden full moon damage");
            for (int i = 0; i < 5; i++) {
                moon.onAttackResolved(entity(context, moon), wave, 1, 1, 1, false);
            }
            requireClose(base * 0.85, wave.attackDamageAmount(), "Moonlight must stop at three stacks");
            for (int i = 0; i < 5; i++) {
                full.onAttackResolved(entity(context, full), wave, 1, 1, 1, false);
            }
            requireClose(base * 0.775, wave.attackDamageAmount(), "Mixed gatekeepers must share the stronger cap");
        });
    }

    @GameTest(maxTicks = 120)
    public void enforcerRampsOnOneTargetAndGrowsOnKills(GameTestHelper context) {
        withLane(context, "fantasy-ramp", (lane, owner, spawned) -> {
            FantasyTower enforcer = add(context, lane, FantasyTowers.ENFORCER, owner, new BlockPos(3, 2, 3));
            SemionTowerEntity source = entity(context, enforcer);
            Vec3 center = source.position().add(0, 0, 2);
            spawn(context, lane, center, "fantasy-first", spawned);
            spawn(context, lane, center.add(1, 0, 0), "fantasy-second", spawned);
            startWave(lane, owner, FantasyPeriod.NONE);
            requireClose(100, enforcer.modifyAttackDamage(source, spawned.get(0), 100), "The first hit has no ramp");
            enforcer.onAttackResolved(source, spawned.get(0), 1, 1, 1, false);
            requireClose(105, enforcer.modifyAttackDamage(source, spawned.get(0), 100), "Each hit must add 5%");
            for (int i = 0; i < 30; i++) {
                enforcer.onAttackResolved(source, spawned.get(0), 1, 1, 1, false);
            }
            requireClose(200, enforcer.modifyAttackDamage(source, spawned.get(0), 100), "The ramp must stop at 100%");
            requireClose(100, enforcer.modifyAttackDamage(source, spawned.get(1), 100), "Another target must start over");
            enforcer.onAttackResolved(source, spawned.get(0), 1, 1, 1, true);
            requireClose(110, enforcer.modifyAttackDamage(source, spawned.get(1), 100), "A kill must add 10% this round");
            enforcer.resetForRound(lane);
            requireClose(100, power(context, enforcer), "Round reset must clear kills");
        });
    }

    @GameTest(maxTicks = 120)
    public void periodFollowsTheLineupButCombatKeepsItsOwnPeriod(GameTestHelper context) {
        withLane(context, "fantasy-instant-period", (lane, owner, spawned) -> {
            addMany(context, lane, FantasyTowers.JUDGE, owner, 5);
            requireState(owner, FantasyPeriod.DAWN, 0, "Judges alone must open dawn");
            FantasyTower fairy = add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(1, 2, 6));
            List<FantasyTower> enforcers = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                enforcers.add(add(context, lane, FantasyTowers.ENFORCER, owner, new BlockPos(1 + i % 4 * 2, 2, 4 + i / 4)));
            }
            requireState(owner, FantasyPeriod.DAWN, 0, "The extra fairy must keep dawn ahead");
            lane.towers().forEach(tower -> tower.onWaveStarted(lane, 1));

            lane.removeTower(fairy);
            requireState(owner, FantasyPeriod.GOLDEN, 0, "Extra dawn production must not lock the lineup in dawn");
            FantasyTower enforcer = enforcers.getFirst();
            require(enforcer.wavePeriod() == FantasyPeriod.DAWN, "Combat must keep the period it started with.");
            enforcer.onWaveStarted(lane, 2);
            require(enforcer.wavePeriod() == FantasyPeriod.GOLDEN, "The next combat must use the new period.");

            FantasyStates.set(owner, new FantasyStates.State(FantasyPeriod.DARK, 3000));
            lane.removeTower(enforcer);
            requireState(owner, FantasyPeriod.DARK, 3000, "Changing towers must not escape the dark period");

            FantasyStates.clear(owner);
            lane.clearTowers();
            requireState(owner, FantasyPeriod.NONE, 0, "Clearing the lane must not bring a finished state back");
        });
    }

    @GameTest(maxTicks = 120)
    public void dimensionWingSplitsItsAttackAndSharesWards(GameTestHelper context) {
        withLane(context, "fantasy-wing-ward", (lane, owner, spawned) -> {
            FantasyTower wing = add(context, lane, FantasyTowers.DIMENSION_WING, owner, new BlockPos(3, 2, 3));
            FantasyTower ally = add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(6, 2, 3));
            SemionTowerEntity source = entity(context, wing);
            Monster target = spawn(context, lane, source.position().add(1, 0, 0), "fantasy-wing-target", spawned);
            SemionMonsterEntity enemy = spawned.getFirst();
            var hit = context.getLevel().damageSources().mobAttack(enemy);

            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(56, source.attackDamageAmount(enemy), "200 dusk must scale the attack to 80%");
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            requireClose(940, target.health(), "Three hits must add up to the whole attack");
            require(wing.wardStacks() == 0, "Wards need dawn.");

            startWave(lane, owner, FantasyPeriod.DAWN);
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            require(wing.wardStacks() == 3 && ally.wardStacks() == 0, "Each of the three hits must grant one ward.");
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            require(wing.wardStacks() == 6 && ally.wardStacks() == 0, "Two attacks must fill the wards.");
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            wing.damagePrimaryAttackTargetResult(source, enemy, 60);
            require(wing.wardStacks() == 6 && ally.wardStacks() == 6, "Extra wards must move to an ally up to six.");

            double before = ally.health();
            entity(context, ally).hurtServer(context.getLevel(), hit, 50);
            requireClose(before - 1, ally.health(), "A ward must cut one hit to 1");
            require(ally.wardStacks() == 5, "One hit must use one ward.");

            wing.resetForRound(lane);
            ally.resetForRound(lane);
            require(wing.wardStacks() == 0 && ally.wardStacks() == 0, "Wards must end with the round.");
        });
    }

    @GameTest(maxTicks = 120)
    public void dimensionWingBlinksBackAtLowHealth(GameTestHelper context) {
        withLane(context, "fantasy-wing-blink", (lane, owner, spawned) -> {
            FantasyTower wing = add(context, lane, FantasyTowers.DIMENSION_WING, owner, new BlockPos(2, 2, 2));
            SemionTowerEntity source = entity(context, wing);
            Vec3 origin = source.position();
            Monster near = spawn(context, lane, origin.add(1, 0, 0), "fantasy-blink-near", spawned);
            Monster far = spawn(context, lane, origin.add(0, 0, 4), "fantasy-blink-far", spawned);
            SemionMonsterEntity attacker = spawned.getFirst();
            var hit = context.getLevel().damageSources().mobAttack(attacker);

            startWave(lane, owner, FantasyPeriod.DAWN);
            source.hurtServer(context.getLevel(), hit, 210);
            requireClose(90, wing.health(), "The test hit must leave 30% health");
            require(source.position().equals(origin), "Dawn must not blink.");

            wing.syncHealth(300);
            source.setHealth(300);
            startWave(lane, owner, FantasyPeriod.DUSK);
            attacker.setTarget(source);
            source.hurtServer(context.getLevel(), hit, 100);
            require(source.position().equals(origin) && attacker.getTarget() == source, "67% health must not blink.");
            source.hurtServer(context.getLevel(), hit, 110);
            require(source.position().distanceTo(origin) > 3, "The wing must retreat, moved "
                    + source.position().distanceTo(origin));
            requireClose(860, near.health(), "Enemies at the old place must take 200% attack power");
            requireClose(1000, far.health(), "The blast must stop at three blocks");
            require(wing.aggroPriority() == 0 && attacker.getTarget() == null, "The wing must drop its aggro.");

            Vec3 landed = source.position();
            source.hurtServer(context.getLevel(), hit, 10);
            require(source.position().equals(landed), "The blink must wait for its cooldown.");
            startWave(lane, owner, FantasyPeriod.DUSK);
            require(wing.aggroPriority() == 15, "Aggro must return.");
        });
    }

    @GameTest(maxTicks = 120)
    public void waxscaleGrowsHardensAndSlows(GameTestHelper context) {
        withLane(context, "fantasy-waxscale", (lane, owner, spawned) -> {
            FantasyTower wax = add(context, lane, FantasyTowers.WAXSCALE, owner, new BlockPos(3, 2, 3));
            add(context, lane, FantasyTowers.SPRING_FAIRY, owner, new BlockPos(6, 2, 6));
            SemionTowerEntity source = entity(context, wax);
            Vec3 center = source.position().add(-1, 0, 0);
            spawn(context, lane, center, "fantasy-wax-target", spawned);
            spawn(context, lane, center.add(0, 0, -1.5), "fantasy-wax-near", spawned);
            spawn(context, lane, center.add(0, 0, 3), "fantasy-wax-far", spawned);
            SemionMonsterEntity target = spawned.getFirst();
            SemionMonsterEntity near = spawned.get(1);
            var hit = context.getLevel().damageSources().mobAttack(target);
            var speed = TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION;
            var haste = TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION;
            int dawn = FantasyBalance.dawnProduction(FantasyTowers.SPRING_FAIRY.id()) + 200;

            startWave(lane, owner, FantasyPeriod.DUSK);
            requireClose(500 + dawn, wax.currentMaxHealth(), "Dawn output must raise max health in every period");
            requireClose(500 + dawn, wax.health(), "The added health must be filled");
            source.hurtServer(context.getLevel(), hit, 10);
            source.hurtServer(context.getLevel(), hit, 10);
            requireClose(480 + dawn, wax.health(), "Dusk must not harden the wax");
            for (double expected : new double[] {0.15, 0.30, 0.45, 0.45}) {
                wax.onAttackResolved(source, target, 30, 30, 30, false);
                requireClose(expected, near.activeTimedEffectMagnitude(speed), "Move slow stacks");
                requireClose(expected, near.activeTimedEffectMagnitude(haste), "Attack slow stacks");
            }
            requireClose(0.45, target.activeTimedEffectMagnitude(speed), "The target itself must be slowed");
            requireClose(0, spawned.get(2).activeTimedEffectMagnitude(speed), "The slow must stop at two blocks");
            require(near.activeTimedEffectTicks(speed) == 80, "The slow must last four seconds.");

            startWave(lane, owner, FantasyPeriod.DAWN);
            wax.syncHealth(wax.currentMaxHealth());
            source.setHealth((float) wax.health());
            double full = wax.health();
            source.hurtServer(context.getLevel(), hit, 100);
            requireClose(full - 100, wax.health(), "The first hit must land in full");
            source.hurtServer(context.getLevel(), hit, 100);
            require(Math.abs(full - 199.7 - wax.health()) < 0.01, "One stack must cut 0.3%, got " + wax.health());
            for (int i = 0; i < 120; i++) {
                source.hurtServer(context.getLevel(), hit, 0.1F);
            }
            requireClose(70, wax.modifyIncomingDamage(source, hit, 100), "Hardening must stop at 100 stacks");

            wax.resetForRound(lane);
            requireClose(500, wax.currentMaxHealth(), "Health must return after the round");
            requireClose(100, wax.modifyIncomingDamage(source, hit, 100), "Hardening must end with the round");
        });
    }

    @GameTest(maxTicks = 120)
    public void waxscalePassesItsMaxHealthOnUntilTheRoundEnds(GameTestHelper context) {
        withLane(context, "fantasy-wax-legacy", (lane, owner, spawned) -> {
            FantasyTower wax = add(context, lane, FantasyTowers.WAXSCALE, owner, new BlockPos(1, 2, 1));
            FantasyTower healthy = add(context, lane, FantasyTowers.SCALE_GUARDIAN, owner, new BlockPos(4, 2, 1));
            FantasyTower hurt = add(context, lane, FantasyTowers.JUDGE, owner, new BlockPos(1, 2, 5));

            startWave(lane, owner, FantasyPeriod.DUSK);
            lane.killTower(wax);
            requireClose(160, healthy.currentMaxHealth(), "Dusk must not pass health on");
            requireClose(800, hurt.currentMaxHealth(), "Dusk must not pass health on");
            lane.towers().forEach(tower -> tower.resetForRound(lane));

            startWave(lane, owner, FantasyPeriod.GOLDEN);
            double legacy = wax.currentMaxHealth();
            double healthyMax = healthy.currentMaxHealth();
            double hurtMax = hurt.currentMaxHealth();
            // 남은 체력은 더 많아도 비율이 더 낮은 쪽이 받습니다.
            hurt.syncHealth(hurtMax * 0.5);
            SemionTowerEntity heir = entity(context, hurt);
            heir.setHealth((float) hurt.health());
            Vec3 place = heir.position().add(0.5, 0, 0);
            heir.setPos(place);
            Vec3 waxPlace = entity(context, wax).position();
            lane.killTower(wax);
            var candle = hurt.legacyCandle().orElseThrow();
            require(candle.position().distanceTo(waxPlace.add(0, 1, 0)) < 0.01, "The candle must leave from the fallen waxscale.");
            for (int i = 0; i < CandleDisplay.FLIGHT_TICKS; i++) {
                candle.tick();
            }
            require(candle.offset().distanceTo(new Vec3(0, 2.4, 0)) < 0.1, "The candle must land above its heir, got " + candle.offset());
            Vec3 held = candle.position();
            requireClose(hurtMax + legacy, hurt.currentMaxHealth(), "The lowest ratio must inherit the max health");
            requireClose(hurtMax * 0.5 + legacy, hurt.health(), "Health must grow with the max health");
            require(Math.abs(heir.getHealth() - hurt.health()) < 0.01 && Math.abs(heir.getMaxHealth() - hurt.currentMaxHealth()) < 0.01,
                    "The entity must match, got " + heir.getHealth() + " / " + heir.getMaxHealth());
            require(heir.position().equals(place), "Inheriting must not move the tower.");
            requireClose(healthyMax, healthy.currentMaxHealth(), "Only one tower may inherit");

            lane.killTower(hurt);
            require(hurt.legacyCandle().isEmpty(), "The candle must leave the first heir.");
            require(healthy.legacyCandle().orElseThrow().position().distanceTo(held) < 0.01,
                    "The candle must fly on from the first heir.");
            requireClose(healthyMax + legacy, healthy.currentMaxHealth(), "The same amount must move on");
            healthy.resetForRound(lane);
            require(healthy.legacyCandle().isEmpty(), "The candle must go out with the round.");

            lane.towers().forEach(tower -> tower.resetForRound(lane));
            requireClose(500, wax.currentMaxHealth(), "The round end must restore the waxscale");
            requireClose(800, hurt.currentMaxHealth(), "The round end must restore the first heir");
            requireClose(160, healthy.currentMaxHealth(), "The round end must restore the second heir");
        });
    }

    private static void requireState(UUID owner, FantasyPeriod period, long darkness, String message) {
        require(FantasyStates.state(owner).equals(new FantasyStates.State(period, darkness)),
                message + ", got " + FantasyStates.state(owner));
    }

    private static void requireProduction(PlayerLane lane, UUID owner, FantasyPeriod period, long dawn, long dusk) {
        FantasyStates.set(owner, new FantasyStates.State(period, 0));
        FantasyStates.Production production = FantasyStates.production(owner, lane);
        require(production.dawn() == dawn && production.dusk() == dusk,
                period + " production must be " + dawn + "/" + dusk + ", got " + production);
    }

    /** 대상 없이 계산한, 공격력 100이 받는 배율. */
    private static double power(GameTestHelper context, FantasyTower tower) {
        return tower.modifyAttackDamage(entity(context, tower), null, 100);
    }

    private static void addMany(GameTestHelper context, PlayerLane lane, TowerType type, UUID owner, int count) {
        for (int i = 0; i < count; i++) {
            add(context, lane, type, owner, new BlockPos(1 + i % 4 * 2, 2, i / 4 * 2));
        }
    }

    private static SemionMonsterEntity spawnAttacker(GameTestHelper context, PlayerLane lane, FantasyTower near,
            List<SemionMonsterEntity> spawned) {
        spawn(context, lane, entity(context, near).position().add(-1, 0, 0), "fantasy-attacker", spawned);
        return spawned.getLast();
    }

    private static int countDodges(GameTestHelper context, FantasyTower tower, net.minecraft.world.damagesource.DamageSource hit) {
        int dodged = 0;
        for (int i = 0; i < 2000; i++) {
            dodged += tower.modifyIncomingDamage(entity(context, tower), hit, 100) == 0.0 ? 1 : 0;
        }
        return dodged;
    }

    @FunctionalInterface
    private interface LaneTest {
        void run(PlayerLane lane, UUID owner, List<SemionMonsterEntity> spawned);
    }

    private static void withLane(GameTestHelper context, String name, LaneTest test) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        UUID owner = stableUuid(name);
        PlayerLane lane = lane(context, owner);
        List<SemionMonsterEntity> spawned = new ArrayList<>();
        AreaEffectLaneIndex.register(lane);
        prepareFloor(context);
        try {
            test.run(lane, owner, spawned);
            context.succeed();
        } finally {
            spawned.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            FantasyStates.clear(owner);
        }
    }

    /** 무색 요정을 놓고 지정한 2단계로 키웁니다. */
    private static GridPosition grow(SemionGame game, UUID owner, PlayerLane lane, TowerType target) {
        BlockPos position = emptyPosition(lane);
        require(ProductionTowerService.placeTower(game, owner, position, FantasyTowers.COLORLESS_FAIRY.id())
                == TowerPlacementResult.SUCCESS, "Colorless placement must succeed.");
        GridPosition grid = GridPosition.from(position);
        require(ProductionTowerService.upgradeTower(game, owner, grid, target.id())
                == TowerUpgradeResult.SUCCESS, target.id() + " upgrade must succeed.");
        return grid;
    }

    private static BlockPos emptyPosition(PlayerLane lane) {
        BlockBounds bounds = lane.laneLayout().laneArea();
        for (int x = bounds.min().getX(); x <= bounds.max().getX(); x++) {
            for (int z = bounds.min().getZ(); z <= bounds.max().getZ(); z++) {
                BlockPos candidate = new BlockPos(x, bounds.min().getY(), z);
                if (lane.canPlaceTowerAt(candidate) && !lane.hasTowerAt(GridPosition.from(candidate))) {
                    return candidate;
                }
            }
        }
        throw new AssertionError("No empty fantasy tower position was found.");
    }

    private static void startWave(PlayerLane lane, UUID owner, FantasyPeriod period) {
        FantasyStates.set(owner, new FantasyStates.State(period, 0));
        lane.towers().forEach(tower -> tower.onWaveStarted(lane, 1));
    }

    private static FantasyTower add(GameTestHelper context, PlayerLane lane, TowerType type, UUID owner, BlockPos position) {
        GridPosition grid = GridPosition.from(context.absolutePos(position));
        TowerType resolved = TowerBalanceRuntime.resolve(type);
        FantasyTower tower = FantasyTowers.isSpring(type)
                ? new FantasySpringTower(resolved, owner, TeamId.RED, 1, grid)
                : FantasyTowers.isGuardian(type) ? new FantasyGuardianTower(resolved, owner, TeamId.RED, 1, grid)
                : FantasyTowers.isDimensionWing(type) ? new FantasyDimensionWingTower(resolved, owner, TeamId.RED, 1, grid)
                : FantasyTowers.isWaxscale(type) ? new FantasyWaxscaleTower(resolved, owner, TeamId.RED, 1, grid)
                : new FantasyTower(resolved, owner, TeamId.RED, 1, grid);
        lane.addTower(tower);
        return tower;
    }

    private static SemionTowerEntity entity(GameTestHelper context, FantasyTower tower) {
        return (SemionTowerEntity) context.getLevel().getEntity(tower.entityId().orElseThrow());
    }

    private static Monster spawn(GameTestHelper context, PlayerLane lane, Vec3 position, String id,
            List<SemionMonsterEntity> spawned) {
        return spawn(context, lane, position, id, Optional.empty(), spawned);
    }

    private static Monster spawn(GameTestHelper context, PlayerLane lane, Vec3 position, String id,
            Optional<TeamId> sender, List<SemionMonsterEntity> spawned) {
        Monster runtime = new Monster(id, TeamId.RED, 1, Optional.empty(), sender, 1000.0, 0.0, 1.0,
                AttackKind.MELEE, "minecraft:zombie", 0L);
        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(runtime, lane.laneLayout());
        entity.setNoAi(true);
        entity.setPos(position.x, position.y, position.z);
        require(context.getLevel().addFreshEntity(entity), "Target monster must spawn.");
        runtime.markMinecraftEntitySpawned(entity.getId(), position.x, position.y, position.z);
        lane.activeMonsters().add(runtime);
        spawned.add(entity);
        return runtime;
    }

    private static PlayerLane lane(GameTestHelper context, UUID owner) {
        LaneRegionLayout layout = new LaneRegionLayout(
                1, Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 2, 2))),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 3)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 6))),
                BlockBounds.of(context.absolutePos(new BlockPos(0, 1, 0)), context.absolutePos(new BlockPos(7, 6, 7))),
                List.of(GridPosition.from(context.absolutePos(new BlockPos(5, 2, 6)))));
        return new PlayerLane(TeamId.RED, 1, owner, context.getLevel(), layout);
    }

    private static void prepareFloor(GameTestHelper context) {
        for (int x = 0; x <= 7; x++) {
            for (int z = 0; z <= 7; z++) {
                BlockPos floor = context.absolutePos(new BlockPos(x, 1, z));
                context.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
                context.getLevel().setBlock(floor.above(), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    private static UUID stableUuid(String seed) {
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void requireClose(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > 1.0E-4) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }
}
