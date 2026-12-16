package kim.biryeong.semiontd.combat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.thunder.ThunderTower;
import kim.biryeong.semiontd.tower.thunder.ThunderTowers;
import kim.biryeong.semiontd.tower.thunder.ThunderStates;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.undead.UndeadMeleeSkeletonTower;
import xyz.nucleoid.map_templates.BlockBounds;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.TowerCategory;
import kim.biryeong.semiontd.tower.TowerType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

public final class CombatParityGameTest {
    @GameTest
    public void lordChargeAndProgressFollowServerClock(GameTestHelper context) {
        var lord = new kim.biryeong.semiontd.tower.demonlord.DemonLordState(UUID.randomUUID());
        lord.recordBladeAttack(110);
        same(110, "empty charge", 0, lord.bladeChargeScale(110, 12));
        same(116, "half charge", 0.5, lord.bladeChargeScale(116, 12));
        same(122, "full charge", 1, lord.bladeChargeScale(122, 12));
        var invader = new Monster("parity-progress", TeamId.RED, 1, Optional.empty(), Optional.empty(),
                100, 20, 0, AttackKind.MELEE, "minecraft:zombie", 10);
        for (int tick = 1; tick <= 250; tick++) invader.tickLaneMovement();
        same(250, "lane end", 1, invader.laneProgress());
        context.succeed();
    }

    @GameTest
    public void basicCombatKeepsTheSameTargetHealthCooldownAndKillEveryTick(GameTestHelper context) {
        boolean required = Boolean.getBoolean("semion.combat.required");
        if (required && !CombatRuntime.enabled()) throw new AssertionError("Native engine was not initialized");
        int lane = 4638;
        Vec3 origin = Vec3.atCenterOf(context.absolutePos(BlockPos.ZERO)).add(2, 2, 2);
        var type = new TowerType("parity_direct", "Parity", TowerCategory.DIRECT, 100, 120, 7, 30, 3, 10);
        var tower = new ProductionTower(type, UUID.randomUUID(), TeamId.RED, lane, GridPosition.from(BlockPos.containing(origin)));
        var entity = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        entity.configure(tower, null);
        entity.setPos(origin);
        entity.setNoAi(true);
        context.getLevel().addFreshEntity(entity);
        var goal = new TowerAttackMonsterGoal(entity);
        var left = target(context, lane, origin.add(1, 0, 0), "left");
        var right = target(context, lane, origin.add(2, 0, 0), "right");
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(3) : null) {
            if (match != null) {
                match.spawn(new CombatMatch.Unit(entity.getUUID(), false, lane, 0, 3, 0, 0, 0, 0,
                        120, 30, 7, 0, 0, 0, 10), CombatMatch.Skills.NONE);
                for (var enemy : new SemionMonsterEntity[]{left, right}) {
                    match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, lane, 0, 20, 10,
                            enemy.getX() - origin.x, 0, 0, 100, 0, 1, 0, 20, 0,
                            enemy.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                }
            }
            double damage = 0;
            long kills = 0;
            long reward = 0;
            for (int tick = 1; tick <= 24; tick++) {
                goal.tick();
                if (match == null) continue;
                match.step();
                var attacker = match.state(0);
                damage += attacker.damage();
                kills += attacker.kills();
                reward += attacker.reward();
                same(tick, "left HP", left.runtimeMonster().health(), match.state(1).health());
                same(tick, "right HP", right.runtimeMonster().health(), match.state(2).health());
                same(tick, "damage", tower.roundDamageDealt(), damage);
                if (entity.currentAttackTarget() != null) {
                    same(tick, "target", entity.currentAttackTarget() == left ? 1 : 2, attacker.target());
                }
            }
            same(24, "real damage", 200, tower.roundDamageDealt());
            if (match != null) {
                same(24, "kill count", 2, kills);
                same(24, "reward", 20, reward);
            }
        } finally {
            entity.discard();
            left.discard();
            right.discard();
        }
        fractionalLethalBoundary(context);
        context.succeed();
    }

    private static void fractionalLethalBoundary(GameTestHelper context) {
        int lane = 4901;
        Vec3 origin = Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 2, 2)));
        var type = ProductionTowerCatalog.find("t1_fox_tower").orElseThrow().type();
        var tower = (EntityBackedTower) ProductionTowerCatalog.find(type.id()).orElseThrow()
                .create(UUID.randomUUID(), TeamId.RED, lane, GridPosition.from(BlockPos.containing(origin)));
        var source = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        source.configure(tower, null);
        source.setPos(origin);
        source.setNoAi(true);
        context.getLevel().addFreshEntity(source);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(2) : null) {
            // The round-five llama deals 0.6 per hit. After 75 hits the 45-HP fox still has a
            // fraction of an HP in Minecraft. An all-double simulation kills it one hit too early.
            float expected = source.getHealth();
            if (match != null) {
                match.spawn(new CombatMatch.Unit(source.getUUID(), false, lane, 0, type.attackIntervalTicks(), 0,
                        0, 0, 0, expected, type.damage(), type.range(), 0, 0, 0, 1), CombatMatch.Skills.NONE);
                match.spawn(new CombatMatch.Unit(UUID.randomUUID(), true, lane, 0, 1, 0,
                        1, 0, 0, 100, .6, 2, 0, 0, 0, 1), CombatMatch.Skills.NONE);
                match.stun(0, 76);
            }
            for (int hit = 1; hit <= 76; hit++) {
                source.applyTransferredDamage(.6);
                expected = Math.max(0, expected - .6f);
                same(hit, "fox HP", expected, source.getHealth());
                if (match != null) {
                    match.step();
                    same(hit, "fractional hit", source.getHealth(), match.state(0).health());
                    same(hit, "fractional kill", hit == 76 ? 1 : 0, match.state(1).kills());
                }
            }
        } finally {
            source.discard();
        }
    }

    @GameTest
    public void realUndeadMeleeSplashDamagesStealthedNeighborInTheSameLane(GameTestHelper context) {
        int id = 4650;
        BlockPos pos = context.absolutePos(new BlockPos(3, 2, 3));
        Vec3 center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center, List.of(center.add(3, 0, 0)), center.add(3, 0, 5),
                BlockBounds.of(pos.offset(-4, -2, -4), pos.offset(8, 6, 8)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, UUID.randomUUID(), context.getLevel(), layout);
        AreaEffectLaneIndex.register(lane);
        var skeleton = (UndeadMeleeSkeletonTower) ProductionTowerCatalog.find("t2_melee_tower").orElseThrow()
                .create(lane.ownerPlayer(), TeamId.RED, id, GridPosition.from(pos));
        lane.addTower(skeleton);
        var source = skeleton.runtimeEntity(lane).orElseThrow();
        source.setNoAi(true);
        var main = target(context, id, source.position().add(1, 0, 0), "undead-main");
        var hidden = target(context, id, source.position().add(1, 0, .5), "undead-stealth");
        var outside = target(context, id + 1, source.position().add(1, 0, -.5), "undead-other");
        hidden.setStealthCapable(true);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(4) : null) {
            if (!hidden.isStealthed()) throw new AssertionError("Fixture needs stealth");
            var goal = new TowerAttackMonsterGoal(source);
            if (match != null) {
                var ability = new CombatMatch.Skills(0, 0, 0, 0, 0, 0, skeleton.getSplashRange(),
                        skeleton.getSplashRatio(), 0, 0, 0, 0, 0);
                match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 0,
                        skeleton.type().attackIntervalTicks(), 0, 0, 0, 0, skeleton.type().maxHealth(),
                        skeleton.type().damage(), skeleton.type().range(), 0, 0, 0, 1), ability);
                for (var monster : List.of(main, hidden, outside)) spawnMonster(match, monster, source.position());
                match.flags(2, true, false);
            }
            for (int tick = 1; tick <= skeleton.type().attackIntervalTicks() + 1; tick++) {
                goal.tick();
                if (source.currentAttackTarget() != main) throw new AssertionError("Only visible enemy is selectable");
                if (match != null) {
                    match.step();
                    same(tick, "skeleton target", 1, match.state(0).target());
                    same(tick, "primary", main.runtimeMonster().health(), match.state(1).health());
                    same(tick, "splash", hidden.runtimeMonster().health(), match.state(2).health());
                    same(tick, "other lane", outside.runtimeMonster().health(), match.state(3).health());
                }
            }
            if (hidden.runtimeMonster().health() >= 100 || outside.runtimeMonster().health() != 100) {
                throw new AssertionError("Splash must include stealth and exclude the other lane");
            }
        } finally {
            main.discard();
            hidden.discard();
            outside.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
        context.succeed();
    }

    @GameTest
    public void sharedTargetFollowsStealthAndImmediateAttackReset(GameTestHelper context) {
        int id = 4652;
        Vec3 origin = Vec3.atCenterOf(context.absolutePos(new BlockPos(3, 2, 3)));
        var type = new TowerType("parity_shared", "Shared", TowerCategory.DIRECT, 10, 100, 5, 5, 6, 1);
        var source = basicTower(context, id, origin, type);
        var copy = basicTower(context, id, origin, type);
        copy.useAttackTargetFrom(source);
        var first = target(context, id, origin.add(1, 0, 0), "shared-first");
        var second = target(context, id, origin.add(2, 0, 0), "shared-second");
        var primary = new TowerAttackMonsterGoal(source);
        var secondary = new TowerAttackMonsterGoal(copy);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(4) : null) {
            if (match != null) {
                for (var attacker : List.of(source, copy)) {
                    match.spawn(new CombatMatch.Unit(attacker.getUUID(), false, id, 0, 6, 0,
                            0, 0, 0, 100, 5, 5, 0, 0, 0, 1), CombatMatch.Skills.NONE);
                }
                spawnMonster(match, first, origin);
                spawnMonster(match, second, origin);
                match.sharedTarget(1, 0);
            }
            for (int tick = 1; tick <= 15; tick++) {
                boolean switchTarget = tick >= 5;
                first.setStealthCapable(switchTarget);
                second.setStealthCapable(!switchTarget);
                if (match != null) {
                    match.flags(2, switchTarget, false);
                    match.flags(3, !switchTarget, false);
                }
                if (tick == 3) {
                    copy.forceAttackReady();
                    if (match != null) match.ready(1);
                }
                primary.tick();
                secondary.tick();
                var expected = switchTarget ? second : first;
                if (source.currentAttackTarget() != expected || copy.currentAttackTarget() != expected) {
                    throw new AssertionError("Wrong shared target on tick " + tick);
                }
                if (match != null) {
                    match.step();
                    same(tick, "primary choice", switchTarget ? 3 : 2, match.state(0).target());
                    same(tick, "copy choice", switchTarget ? 3 : 2, match.state(1).target());
                    same(tick, "shared first HP", first.runtimeMonster().health(), match.state(2).health());
                    same(tick, "shared second HP", second.runtimeMonster().health(), match.state(3).health());
                }
            }
        } finally {
            source.discard();
            copy.discard();
            first.discard();
            second.discard();
        }
        context.succeed();
    }

    @GameTest
    public void productionUndeadArchersHitEveryEligibleHiddenTargetOnce(GameTestHelper context) {
        verifyRole(context, "t1_skeleton_tower", 1, 0);
        verifyRole(context, "t2_ranged_skeleton_tower", 2, 1);
        verifyRole(context, "t3_ranged_skeleton_tower", 3, 2);
        context.succeed();
    }

    @GameTest
    public void productionUndeadAnimalsWeakenTheAttackerAndAmplifyTowerDamage(GameTestHelper context) {
        verifyRole(context, "t1_undead_animal_tower", 4, 1);
        verifyRole(context, "t2_undead_animal_tower", 5, 1);
        context.succeed();
    }

    @GameTest
    public void productionZombiesRetaliateHealAndSurviveLethalDamageOnce(GameTestHelper context) {
        verifyRole(context, "t1_zombie_tower", 6, 1);
        verifyRole(context, "t2_zombie_tower", 7, 1);
        verifyRole(context, "t3_zombie_tower", 8, 1);
        context.succeed();
    }

    @GameTest
    public void productionMeleeSkeletonTiersHaveTheSameSplashAndHealing(GameTestHelper context) {
        verifyRole(context, "t2_melee_tower", 9, 1);
        verifyRole(context, "t3_melee_tower", 10, 1);
        context.succeed();
    }

    private static void verifyRole(GameTestHelper context, String role, int offset, int hiddenCount) {
        int lane = 4870 + offset;
        var expected = CombatRuntime.javaReference(() -> duel(context, role, lane, hiddenCount));
        if (CombatRuntime.enabled()) {
            var actual = duel(context, role, lane, hiddenCount);
            if (!expected.equals(actual)) {
                throw new AssertionError(role + " Java=" + expected + " active=" + actual);
            }
        }
    }

    private static List<Double> duel(GameTestHelper context, String role, int id, int hiddenCount) {
        BlockPos pos = context.absolutePos(new BlockPos(3, 2, 3));
        Vec3 center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center, List.of(center.add(3, 0, 0)), center.add(3, 0, 5),
                BlockBounds.of(pos.offset(-4, -2, -4), pos.offset(8, 6, 8)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, UUID.randomUUID(), context.getLevel(), layout);
        var tower = (EntityBackedTower) ProductionTowerCatalog.find(role).orElseThrow()
                .create(lane.ownerPlayer(), TeamId.RED, id, GridPosition.from(pos));
        var enemies = new java.util.ArrayList<SemionMonsterEntity>();
        var trace = new java.util.ArrayList<Double>();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(3 + hiddenCount) : null) {
            lane.addTower(tower);
            var source = tower.runtimeEntity(lane).orElseThrow();
            source.setNoAi(true);
            double incoming = role.equals("t3_zombie_tower") ? source.getHealth() + 1 : 10;
            var main = target(context, id, source.position().add(1, 0, 0), "duel-main", incoming);
            enemies.add(main);
            for (int n = 0; n < hiddenCount; n++) {
                var hidden = target(context, id, main.position().add(0, 0, .4 * (n + 1)), "duel-hidden-" + n);
                hidden.setStealthCapable(true);
                enemies.add(hidden);
            }
            var outside = target(context, id + 1, main.position().add(0, 0, -.5), "duel-outside");
            enemies.add(outside);
            if (match != null) {
                var type = tower.type();
                UndeadCombat.spawn(match, new CombatMatch.Unit(source.getUUID(), false, id, 0,
                        type.attackIntervalTicks(), 0, 0, 0, 0, source.getHealth(),
                        type.damage(), source.attackRange(), 0, 0, 0, source.aggroPriority()), type);
                match.spawn(new CombatMatch.Unit(main.getUUID(), true, id, 0, 1, 10, 1, 0, 0, 100,
                        incoming, 2, 0, 20, 0, main.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                for (int i = 1; i < enemies.size(); i++) {
                    spawnMonster(match, enemies.get(i), source.position());
                    if (i <= hiddenCount) match.flags(i + 1, true, false);
                }
            }
            var goal = new TowerAttackMonsterGoal(source);
            for (int tick = 1; tick <= 2; tick++) {
                tower.tick(lane);
                goal.tick();
                if (source.currentAttackTarget() != main) throw new AssertionError(role + " missed primary");
                source.applyTransferredDamage(main.attackDamageAmount());
                if (match != null) {
                    match.step();
                    same(tick, role + " tower", tower.health(), match.state(0).health());
                    same(tick, role + " target", 1, match.state(0).target());
                    for (int i = 0; i < enemies.size(); i++) {
                        same(tick, role + " enemy " + i, enemies.get(i).runtimeMonster().health(), match.state(i + 1).health());
                    }
                }
                trace.add(tower.health());
                trace.add(main.attackDamageAmount());
                for (var enemy : enemies) trace.add(enemy.runtimeMonster().health());
            }
            if (main.runtimeMonster().health() >= 100 || outside.runtimeMonster().health() != 100) {
                throw new AssertionError(role + " invalid lane hit");
            }
            if (role.contains("ranged_skeleton") || role.contains("melee") || role.endsWith("zombie_tower") && !role.startsWith("t1")) {
                for (int i = 1; i <= hiddenCount; i++) {
                    if (enemies.get(i).runtimeMonster().health() >= 100) throw new AssertionError(role + " missed secondary");
                }
            }
            if (role.contains("undead_animal") && main.attackDamageAmount() >= incoming) {
                throw new AssertionError(role + " debuff not applied");
            }
            return trace;
        } finally {
            for (var enemy : enemies) enemy.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void thunderProductionRolesMatchGridPrimaryAndChainAfterFirstAttack(GameTestHelper context) {
        for (TowerType role : ThunderTowers.all()) {
            var baseline = CombatRuntime.javaReference(() -> thunderDuel(context, role));
            if (CombatRuntime.enabled()) {
                var actual = thunderDuel(context, role);
                if (!baseline.equals(actual)) throw new AssertionError(role.id() + " Java=" + baseline + " actual=" + actual);
            }
        }
        context.succeed();
    }

    private static List<Double> thunderDuel(GameTestHelper context, TowerType role) {
        int id = 4932;
        BlockPos pos = context.absolutePos(new BlockPos(12, 2, 12));
        Vec3 center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center, List.of(center.add(3, 0, 0)), center.add(3, 0, 5),
                BlockBounds.of(pos.offset(-8, -2, -8), pos.offset(8, 5, 8)), List.of(GridPosition.from(pos)));
        UUID owner = UUID.randomUUID();
        var lane = new PlayerLane(TeamId.RED, id, owner, context.getLevel(), layout);
        ThunderStates.rollStorm(owner, 1, 0.375);
        var tower = (ThunderTower) ProductionTowerCatalog.find(role.id()).orElseThrow()
                .create(owner, TeamId.RED, id, GridPosition.from(pos));
        AreaEffectLaneIndex.register(lane);
        var enemies = new java.util.ArrayList<SemionMonsterEntity>();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(4) : null) {
            lane.addTower(tower);
            lane.markWaveStarted(1);
            var source = tower.runtimeEntity(lane).orElseThrow();
            source.setNoAi(true);
            var main = target(context, id, source.position().add(1, 0, 0), "power-main");
            enemies.add(main);
            var secondary = target(context, id, main.position().add(0, 0, 1), "power-chain");
            secondary.setStealthCapable(true);
            enemies.add(secondary);
            var outside = target(context, id + 1, main.position().add(0, 0, -.5), "power-outside");
            enemies.add(outside);
            var type = tower.type();
            if (match != null) {
                match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 0,
                        type.attackIntervalTicks(), 0, 0, 0, 0, source.getHealth(),
                        type.damage(), source.attackRange(), 0, 0, 0, source.aggroPriority()), CombatMatch.Skills.NONE);
                ThunderCombat.configure(match, 0, tower);
                for (var foe : enemies) spawnMonster(match, foe, source.position());
                match.flags(2, true, false);
            }
            new TowerAttackMonsterGoal(source).tick();
            double primary = main.runtimeMonster().health();
            double chain = secondary.runtimeMonster().health();
            int stun = main.activeTimedEffectTicks(TimedEffectType.MONSTER_STUN);
            if ((primary < 100) == ThunderTowers.isRod(type) || (chain < 100) !=
                    (kim.biryeong.semiontd.tower.thunder.ThunderBalance.chainTargets(type.id()) > 0)) {
                throw new AssertionError(type.id() + " unexpected primary or chain");
            }
            if (match != null) {
                match.step();
                var state = match.state(0);
                same(1, type.id() + " generation", tower.grid().generation(), state.generation());
                same(1, type.id() + " draw", tower.grid().consumption(), state.consumption());
                same(1, type.id() + " primary", primary, match.state(1).health());
                same(1, type.id() + " chain", chain, match.state(2).health());
                same(1, type.id() + " other lane", outside.runtimeMonster().health(), match.state(3).health());
                // The monster's own tick consumes the first tick of the stun in the simulation.
                same(1, type.id() + " stun", Math.max(0, stun - 1), match.state(1).stunTicks());
            }
            return List.of(primary, chain, (double) stun, tower.grid().generation(), tower.grid().consumption());
        } finally {
            for (var enemy : enemies) enemy.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            ThunderStates.clear(owner);
        }
    }

    private static SemionTowerEntity basicTower(GameTestHelper context, int lane, Vec3 origin, TowerType type) {
        var tower = new ProductionTower(type, UUID.randomUUID(), TeamId.RED, lane, GridPosition.from(BlockPos.containing(origin)));
        var source = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        source.configure(tower, null);
        source.setPos(origin);
        source.setNoAi(true);
        context.getLevel().addFreshEntity(source);
        return source;
    }

    private static void spawnMonster(CombatMatch match, SemionMonsterEntity target, Vec3 origin) {
        var delta = target.position().subtract(origin);
        match.spawn(new CombatMatch.Unit(target.getUUID(), true, target.runtimeMonster().targetLaneId(), 0, 20, 10,
                delta.x, delta.y, delta.z, 100, 0, 1, 0, 20, 0,
                target.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
    }

    private static SemionMonsterEntity target(GameTestHelper context, int lane, Vec3 position, String id) {
        return target(context, lane, position, id, 0);
    }

    private static SemionMonsterEntity target(GameTestHelper context, int lane, Vec3 position, String id, double attack) {
        Monster stats = new Monster(id, TeamId.RED, lane, Optional.empty(), Optional.empty(),
                100, 20, attack, AttackKind.MELEE, "minecraft:zombie", 10);
        var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(stats, null);
        entity.setPos(position);
        entity.setNoAi(true);
        context.getLevel().addFreshEntity(entity);
        return entity;
    }

    private static void same(int tick, String label, double javaValue, double rustValue) {
        if (Double.compare(javaValue, rustValue) != 0) {
            throw new AssertionError("Tick " + tick + " " + label + " Java=" + javaValue + " Rust=" + rustValue);
        }
    }
}
