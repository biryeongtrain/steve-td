package kim.biryeong.semiontd.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.config.WaveMonsterEntry;
import kim.biryeong.semiontd.config.WaveSpawnMode;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.boss.BossMonster;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.entity.monster.LaneSpatialIndex;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.MonsterDimensions;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.monster.goal.AcquireLaneDefenseTargetGoal;
import kim.biryeong.semiontd.entity.monster.goal.LaneFollowGoal;
import kim.biryeong.semiontd.entity.monster.goal.MonsterAttackTargetGoal;
import kim.biryeong.semiontd.entity.goal.SiegeTrueDamageGoal;
import kim.biryeong.semiontd.entity.goal.NaturalWaveHealGoal;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamLaneGroup;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerRoundMetricsSnapshot;
import kim.biryeong.semiontd.map.GameArena;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.test.tower.TestTower;
import kim.biryeong.semiontd.test.tower.TestTowerTypes;
import kim.biryeong.semiontd.tower.TowerCategory;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.end.EndTower;
import kim.biryeong.semiontd.tower.end.EndTowers;
import kim.biryeong.semiontd.tower.nether.NetherTower;
import kim.biryeong.semiontd.tower.nether.NetherTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class SemionWaveGameTest {
    @GameTest
    public void runtimeEntitiesAreNotSavedWithChunks(GameTestHelper context) {
        if (SemionEntityTypes.MONSTER.canSerialize()
                || SemionEntityTypes.BOSS.canSerialize()
                || SemionEntityTypes.TOWER.canSerialize()) {
            throw new AssertionError("Runtime-only Semion entities must not be serialized with chunks.");
        }
        context.succeed();
    }

    @GameTest
    public void roundTowerMetricsAggregateUpgradesDynamicTowersAndElimination(GameTestHelper context) {
        PlayerLane lane = lane(context, "round-tower-metrics");
        GridPosition firstPosition = GridPosition.from(context.absolutePos(new BlockPos(1, 1, 2)));
        GridPosition secondPosition = GridPosition.from(context.absolutePos(new BlockPos(2, 1, 2)));
        TestTower first = new TestTower(TestTowerTypes.TEST_DIRECT, lane.ownerPlayer(), TeamId.RED, 1, firstPosition);
        TestTower second = new TestTower(TestTowerTypes.TEST_DIRECT, lane.ownerPlayer(), TeamId.RED, 1, secondPosition);
        lane.addTower(first);
        lane.addTower(second);
        lane.markWaveStarted(1);

        first.roundMetricsTracker().setCurrentTick(5);
        first.recordDamageDealt(100.0, DamageType.PHYSICAL);
        first.recordDamageTaken(25.0);
        first.recordHealingDone(15.0);
        first.recordKill();
        TestTower upgraded = new TestTower(TestTowerTypes.TEST_SNIPER, lane.ownerPlayer(), TeamId.RED, 1, firstPosition);
        upgraded.copyFrom(first, 50);
        if (!lane.replaceTower(first, upgraded)) {
            throw new AssertionError("Upgrade replacement should succeed.");
        }
        upgraded.roundMetricsTracker().setCurrentTick(15);
        upgraded.recordDamageDealt(50.0, DamageType.PHYSICAL);
        upgraded.syncHealth(0.0);

        TestTower dynamic = new TestTower(
                TestTowerTypes.TEST_SNIPER,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(context.absolutePos(new BlockPos(3, 1, 2)))
        );
        lane.addTower(dynamic);
        dynamic.roundMetricsTracker().setCurrentTick(20);
        dynamic.recordDamageDealt(40.0, DamageType.MAGIC);
        lane.removeTower(second);
        lane.clearTowers();

        List<TowerRoundMetricsSnapshot> metrics = lane.roundTowerMetrics();
        TowerRoundMetricsSnapshot direct = metrics.stream()
                .filter(snapshot -> snapshot.towerTypeId().equals(TestTowerTypes.TEST_DIRECT.id()))
                .findFirst()
                .orElseThrow();
        TowerRoundMetricsSnapshot sniper = metrics.stream()
                .filter(snapshot -> snapshot.towerTypeId().equals(TestTowerTypes.TEST_SNIPER.id()))
                .findFirst()
                .orElseThrow();
        if (direct.sampleCount() != 2 || direct.startCount() != 2 || direct.deathCount() != 1
                || direct.endAliveCount() != 0 || direct.physicalDamageDealt() != 150.0
                || direct.damageTaken() != 25.0 || direct.healingDone() != 15.0 || direct.killCount() != 1) {
            throw new AssertionError("Upgraded and removed tower metrics were not preserved: " + direct);
        }
        if (sniper.sampleCount() != 1 || sniper.startCount() != 0 || sniper.magicDamageDealt() != 40.0) {
            throw new AssertionError("Dynamic tower participation was not preserved: " + sniper);
        }
        context.succeed();
    }

    @GameTest
    public void fallingBelowWorldKillsTowerWaveAndIncomeMonstersImmediately(GameTestHelper context) {
        PlayerLane lane = lane(context, "void-death");
        BlockPos towerBlock = context.absolutePos(new BlockPos(1, 1, 2));
        TestTower tower = new TestTower(
                TestTowerTypes.TEST_DIRECT,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(towerBlock)
        );
        lane.addTower(tower);
        lane.enqueueWave(
                List.of(entry("void-wave", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 13)),
                WaveSpawnMode.SEQUENTIAL,
                1
        );
        Monster incomeMonster = new Monster(
                "void-income",
                TeamId.RED,
                1,
                java.util.Optional.of(UUID.nameUUIDFromBytes("void-income-owner".getBytes())),
                java.util.Optional.of(TeamId.BLUE),
                100.0,
                0.0,
                1.0,
                AttackKind.MELEE,
                "minecraft:husk",
                0
        );
        lane.enqueueSummonedMonster(incomeMonster);
        lane.tick(context.getLevel().getServer());

        SemionTowerEntity towerEntity = (SemionTowerEntity) context.getLevel()
                .getEntity(tower.entityId().orElseThrow());
        Monster waveMonster = lane.activeMonsters().stream()
                .filter(monster -> "void-wave".equals(monster.id()))
                .findFirst()
                .orElseThrow();
        SemionMonsterEntity waveEntity = (SemionMonsterEntity) context.getLevel()
                .getEntity(waveMonster.minecraftEntityId());
        SemionMonsterEntity incomeEntity = (SemionMonsterEntity) context.getLevel()
                .getEntity(incomeMonster.minecraftEntityId());
        double voidY = context.getLevel().getMinY() - 1.0;
        towerEntity.setPos(towerEntity.getX(), voidY, towerEntity.getZ());
        waveEntity.setPos(waveEntity.getX(), voidY, waveEntity.getZ());
        incomeEntity.setPos(incomeEntity.getX(), voidY, incomeEntity.getZ());

        context.runAfterDelay(1, () -> {
            if (towerEntity.isAlive() || tower.health() > 0.0) {
                throw new AssertionError("A tower below the world must die immediately.");
            }
            if (waveEntity.isAlive() || waveMonster.health() > 0.0) {
                throw new AssertionError("A wave monster below the world must die immediately.");
            }
            if (incomeEntity.isAlive() || incomeMonster.health() > 0.0) {
                throw new AssertionError("An income monster below the world must die immediately.");
            }
            context.succeed();
        });
    }

    @GameTest
    public void roundRobinWaveUsesConfiguredIntervalAndCombatStats(GameTestHelper context) {
        PlayerLane lane = lane(context, "wave-runtime");
        WaveMonsterEntry tank = entry("tank", AttackKind.MELEE, 2, 45.0, 0.9, 3.0, 20);
        WaveMonsterEntry ranged = entry("ranged", AttackKind.RANGED, 1, 0.0, 0.75, 9.0, 24);

        lane.enqueueWave(List.of(tank, ranged), WaveSpawnMode.ROUND_ROBIN, 3);
        lane.tick(context.getLevel().getServer());
        assertIds(lane, "tank");

        lane.tick(context.getLevel().getServer());
        lane.tick(context.getLevel().getServer());
        assertIds(lane, "tank");

        lane.tick(context.getLevel().getServer());
        assertIds(lane, "tank", "ranged");

        Monster runtime = lane.activeMonsters().get(1);
        if (!(context.getLevel().getEntity(runtime.minecraftEntityId()) instanceof SemionMonsterEntity entity)) {
            throw new AssertionError("Configured ranged wave entity was not spawned.");
        }
        assertClose(0.75, entity.movementSpeedMultiplier(), "movement speed multiplier");
        assertClose(9.0, entity.attackRange(), "attack range");
        if (entity.attackIntervalTicks() != 24) {
            throw new AssertionError("Expected attack interval 24, got " + entity.attackIntervalTicks());
        }
        context.succeed();
    }

    @GameTest
    public void generalTowerTargetsHigherPriorityWaveMonster(GameTestHelper context) {
        PlayerLane lane = lane(context, "wave-priority");
        BlockPos towerBlock = context.absolutePos(new BlockPos(1, 1, 2));
        TestTower tower = new TestTower(
                TestTowerTypes.TEST_DIRECT,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(towerBlock)
        );
        lane.addTower(tower);
        lane.enqueueWave(
                List.of(
                        entry("backline", AttackKind.RANGED, 1, 0.0, 1.0, 6.0, 13),
                        entry("tank", AttackKind.MELEE, 1, 45.0, 1.0, 2.5, 13)
                ),
                WaveSpawnMode.ROUND_ROBIN,
                1
        );
        lane.tick(context.getLevel().getServer());
        lane.tick(context.getLevel().getServer());

        context.runAfterDelay(5, () -> {
            if (!(context.getLevel().getEntity(tower.entityId().orElseThrow()) instanceof SemionTowerEntity towerEntity)) {
                throw new AssertionError("Test tower entity was not spawned.");
            }
            SemionMonsterEntity target = towerEntity.currentAttackTarget();
            if (target == null || target.runtimeMonster() == null || !"tank".equals(target.runtimeMonster().id())) {
                throw new AssertionError("General tower should target the higher-priority tank.");
            }
            context.succeed();
        });
    }

    @GameTest
    public void forcedFinalDefenseCapsMonsterAttackRangeAtTwoBlocks(GameTestHelper context) {
        PlayerLane lane = lane(context, "wave-final-defense-range");
        WaveMonsterEntry artillery = entry("artillery", AttackKind.RANGED, 1, 0.0, 0.7, 11.0, 24);

        lane.enqueueWave(List.of(artillery), WaveSpawnMode.SEQUENTIAL, 1);
        lane.tick(context.getLevel().getServer());
        Monster monster = lane.activeMonsters().getFirst();
        assertClose(11.0, monster.attackRange(), "line attack range");

        lane.forceFinalDefense();

        if (!monster.inFinalDefenseCombat()) {
            throw new AssertionError("Wave timeout should mark the monster as final-defense combat.");
        }
        assertClose(Monster.FINAL_DEFENSE_ATTACK_RANGE, monster.attackRange(), "forced final-defense attack range");
        context.succeed();
    }

    @GameTest
    public void indexedDefensesFollowMovesAllegianceAndUnloads(GameTestHelper context) {
        var lane = lane(context, "indexed-defense");
        var level = context.getLevel();
        var entry = entry("index-test", AttackKind.MELEE, 1, 0.0, 1.0, 2.0, 10);
        var origin = lane.laneLayout().positionAt(0.4);
        var enemy = new SemionMonsterEntity(SemionEntityTypes.MONSTER, level);
        var ally = new SemionMonsterEntity(SemionEntityTypes.MONSTER, level);
        var tower = new SemionTowerEntity(SemionEntityTypes.TOWER, level);
        for (var mob : List.of(enemy, ally)) {
            mob.configureFrom(Monster.fromWaveEntry(entry, TeamId.RED, 1), lane.laneLayout());
            mob.setPos(origin);
            level.addFreshEntity(mob);
        }
        var index = LaneSpatialIndex.forMonster(enemy);
        if (index == null) throw new AssertionError("Loaded monsters must participate in the lane index");
        var hits = new java.util.ArrayList<net.minecraft.world.entity.LivingEntity>();
        tower.configure(new TestTower(TestTowerTypes.TEST_DIRECT, lane.ownerPlayer(), TeamId.RED, 1,
                GridPosition.from(BlockPos.containing(origin))), lane.laneLayout());
        tower.setPos(origin.add(1, 0, 0));
        level.addFreshEntity(tower);
        index.collect(enemy, 5, hits);
        if (!hits.contains(tower) || hits.contains(ally)) throw new AssertionError("Unexpected initial defenders");
        tower.setPos(origin.add(12, 0, 0));
        ally.setDominatedFor(1);
        hits.clear();
        index.collect(enemy, 5, hits);
        if (hits.contains(tower) || !hits.contains(ally)) throw new AssertionError("Stale move or allegiance");
        tower.setPos(origin.add(-1, 0, 0));
        ally.setDominatedFor(-1);
        hits.clear();
        index.collect(enemy, 5, hits);
        if (!hits.contains(tower) || hits.contains(ally)) throw new AssertionError("Failed to restore original lane");
        tower.discard();
        hits.clear();
        index.collect(enemy, 5, hits);
        if (hits.contains(tower)) throw new AssertionError("Removed tower leaked into the index");
        enemy.discard();
        ally.discard();
        if (LaneSpatialIndex.forMonster(enemy) != null) throw new AssertionError("Removed monster stayed scheduled");
        context.succeed();
    }

    @GameTest
    public void monsterDisplayKeepsPositionUpdatesAndForcedVelocitySync(GameTestHelper context) {
        if (SemionEntityTypes.MONSTER.trackDeltas() || SemionEntityTypes.MONSTER.updateInterval() != 2) {
            throw new AssertionError("Routine movement should send positions every two ticks without velocity echoes");
        }
        var lane = lane(context, "monster-proxy");
        var model = new WaveMonsterEntry("proxy", 50, 0, 1, AttackKind.MELEE, "minecraft:zombie",
                "semion-td:invasion/ogre_champion", MonsterDimensions.DEFAULT, 0, 1, 0, 1, 2, 10);
        var mob = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        mob.configureFrom(Monster.fromWaveEntry(model, TeamId.RED, 1), lane.laneLayout());
        mob.setPos(lane.laneLayout().spawn());
        context.getLevel().addFreshEntity(mob);
        try {
            if (!(mob.getHolder() instanceof kim.biryeong.semiontd.entity.model.SemionAnimationHolder<?> holder)) {
                throw new AssertionError("Expected an attached model");
            }
            if (mob.getPolymerEntityType(null) != net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY
                    || holder.getElements().isEmpty()) throw new AssertionError("Missing virtual display elements");
            mob.playAnimation(kim.biryeong.semiontd.entity.visual.SemionAnimationState.WALK);
            holder.tick();
            if (mob.animationState() != kim.biryeong.semiontd.entity.visual.SemionAnimationState.WALK) {
                throw new AssertionError("No watchers must not reset the animation");
            }
            var sent = new java.util.ArrayList<Packet<? super ClientGamePacketListener>>();
            var sync = new ServerEntity.Synchronizer() {
                public void sendToTrackingPlayers(Packet<? super ClientGamePacketListener> p) { sent.add(p); }
                public void sendToTrackingPlayersAndSelf(Packet<? super ClientGamePacketListener> p) { sent.add(p); }
                public void sendToTrackingPlayersFiltered(Packet<? super ClientGamePacketListener> p,
                                                         java.util.function.Predicate<ServerPlayer> filter) { sent.add(p); }
            };
            var tracker = new ServerEntity(context.getLevel(), mob,
                    net.minecraft.world.entity.UpdateInterval.periodic(mob.getType().updateInterval()),
                    mob.getType().trackDeltas(), sync);
            mob.needsSync = false;
            mob.setDeltaMovement(0.1, 0, 0);
            mob.setPos(mob.position().add(0.1, 0, 0));
            tracker.sendChanges();
            if (sent.stream().anyMatch(ClientboundSetEntityMotionPacket.class::isInstance)
                    || sent.stream().noneMatch(net.minecraft.network.protocol.game.MovementPacket.class::isInstance)) {
                throw new AssertionError("Expected a position update without a duplicate velocity packet");
            }
            sent.clear();
            mob.setDeltaMovement(0, 0.8, 0);
            mob.needsSync = true;
            tracker.sendChanges();
            if (sent.stream().noneMatch(ClientboundSetEntityMotionPacket.class::isInstance)) {
                throw new AssertionError("Forced motion must still reach the observer");
            }
        } finally {
            mob.discard();
        }
        context.succeed();
    }

    @GameTest
    public void monsterDefenseSearchUsesEightBlockMinimumAndConfiguredAttackRange(GameTestHelper context) {
        PlayerLane lane = lane(context, "monster-defense-search-range");
        Monster runtimeMonster = Monster.fromWaveEntry(
                entry("artillery-search", AttackKind.RANGED, 1, 0.0, 1.0, 11.0, 24),
                TeamId.RED,
                1
        );
        SemionMonsterEntity monster = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        monster.configureFrom(runtimeMonster, lane.laneLayout());
        Vec3 origin = lane.laneLayout().positionAt(0.4);
        monster.setPos(origin);
        context.getLevel().addFreshEntity(monster);

        TowerType towerType = new TowerType("search-target", "Search Target", TowerCategory.DIRECT, 0, 100.0, 2.0, 0.0, 20, 0);
        SemionTowerEntity tower = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        tower.configure(new TestTower(towerType, lane.ownerPlayer(), TeamId.RED, 1, GridPosition.from(BlockPos.containing(origin))), lane.laneLayout());
        tower.setPos(origin.add(10.5, 0.0, 0.0));
        context.getLevel().addFreshEntity(tower);

        assertClose(11.0, monster.defenseTargetSearchRange(), "artillery defense search range");
        if (!monster.canTargetDefense(tower)) {
            throw new AssertionError("An artillery monster should find a tower inside its configured attack range.");
        }
        tower.setPos(origin.add(11.5, 0.0, 0.0));
        if (monster.canTargetDefense(tower)) {
            throw new AssertionError("An artillery monster should not find a tower beyond its configured attack range.");
        }

        runtimeMonster.enterFinalDefenseCombat();
        assertClose(8.0, monster.defenseTargetSearchRange(), "final-defense minimum search range");
        tower.setPos(origin.add(7.5, 0.0, 0.0));
        if (!monster.canTargetDefense(tower)) {
            throw new AssertionError("A final-defense monster should find a tower inside eight blocks.");
        }
        tower.setPos(origin.add(8.5, 0.0, 0.0));
        if (monster.canTargetDefense(tower)) {
            throw new AssertionError("A final-defense monster should not find a tower beyond eight blocks.");
        }
        context.succeed();
    }

    @GameTest
    public void forcedFinalDefenseSpreadsMonstersAcrossDistinctPositions(GameTestHelper context) {
        PlayerLane lane = lane(context, "forced-final-defense-spread");
        lane.enqueueWave(
                List.of(entry("spread", AttackKind.MELEE, 10, 0.0, 1.0, 2.5, 13)),
                WaveSpawnMode.SEQUENTIAL,
                1
        );
        lane.forceFinalDefense();
        Set<Vec3> positions = lane.activeMonsters().stream()
                .map(monster -> context.getLevel().getEntity(monster.minecraftEntityId()))
                .map(entity -> entity == null ? null : entity.position())
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        if (positions.size() != 10) {
            throw new AssertionError("Forced final defense should spread ten monsters across ten positions, got " + positions.size());
        }
        if (lane.activeMonsters().stream().anyMatch(monster -> !monster.inFinalDefenseCombat())) {
            throw new AssertionError("Every forced monster should enter final-defense combat.");
        }
        context.succeed();
    }

    @GameTest
    public void teamFinalDefenseSlotsKeepEarlierLaneStableAndAvoidDuplicates(GameTestHelper context) {
        GameArena arena = SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO));
        PlayerLane firstLane = lane(context, arena, "slot-first", 1);
        PlayerLane secondLane = lane(context, arena, "slot-second", 2);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(firstLane);
        group.addLane(secondLane);

        TowerType meleeType = new TowerType("slot-melee", "Slot Melee", TowerCategory.DIRECT, 0, 100.0, 3.0, 0.0, 20, 0);
        TowerType rangedType = new TowerType("slot-ranged", "Slot Ranged", TowerCategory.DIRECT, 0, 100.0, 6.0, 0.0, 20, 0);
        TestTower melee = new TestTower(meleeType, firstLane.ownerPlayer(), TeamId.RED, 1, GridPosition.from(context.absolutePos(new BlockPos(1, 1, 2))));
        TestTower ranged = new TestTower(rangedType, secondLane.ownerPlayer(), TeamId.RED, 2, GridPosition.from(context.absolutePos(new BlockPos(2, 1, 2))));
        firstLane.addTower(melee);
        secondLane.addTower(ranged);
        secondLane.enqueueWave(List.of(entry("slot-blocker", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 13)), WaveSpawnMode.SEQUENTIAL, 1);

        group.tick(context.getLevel().getServer());
        GridPosition firstAssignedPosition = melee.position();
        int firstEntityId = melee.entityId().orElseThrow();
        if (!melee.deployedAtFinalDefense() || ranged.deployedAtFinalDefense()) {
            throw new AssertionError("Only the cleared first lane should deploy on the first tick.");
        }

        secondLane.disableMonsters();
        group.tick(context.getLevel().getServer());

        if (!ranged.deployedAtFinalDefense()) {
            throw new AssertionError("The second lane should deploy after it clears.");
        }
        if (!firstAssignedPosition.equals(melee.position()) || firstEntityId != melee.entityId().orElseThrow()) {
            throw new AssertionError("An earlier final-defense tower must not be reassigned or respawned.");
        }
        if (melee.position().equals(ranged.position())) {
            throw new AssertionError("Different lanes should share one final-defense slot occupancy pool.");
        }
        Vec3 bossPosition = firstLane.laneLayout().bossPosition();
        double meleeDistance = bossPosition.distanceTo(new Vec3(melee.position().x() + 0.5, melee.position().y(), melee.position().z() + 0.5));
        double rangedDistance = bossPosition.distanceTo(new Vec3(ranged.position().x() + 0.5, ranged.position().y(), ranged.position().z() + 0.5));
        if (meleeDistance <= rangedDistance) {
            throw new AssertionError("Melee towers should deploy farther from the boss than ranged towers.");
        }
        context.succeed();
    }

    @GameTest
    public void teamLanesShareNearbyDeathEventsExactlyOnce(GameTestHelper context) {
        GameArena arena = SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO));
        PlayerLane sourceLane = lane(context, arena, "team-death-source", 1);
        PlayerLane recipientLane = lane(context, arena, "team-death-recipient", 2);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(sourceLane);
        group.addLane(recipientLane);

        RecordingTower recipient = new RecordingTower(
                recipientLane.ownerPlayer(),
                2,
                GridPosition.from(context.absolutePos(new BlockPos(2, 1, 2)))
        );
        TestTower destroyed = new TestTower(
                sourceLane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(context.absolutePos(new BlockPos(1, 1, 2)))
        );
        recipientLane.addTower(recipient);
        sourceLane.addTower(destroyed);
        sourceLane.enqueueWave(List.of(entry("team-death", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 20)), WaveSpawnMode.SEQUENTIAL, 1);

        group.tick(context.getLevel().getServer());
        sourceLane.activeMonsters().getFirst().damage(1_000.0);
        group.tick(context.getLevel().getServer());
        sourceLane.killTower(destroyed);

        if (recipient.monsterDeaths != 1 || recipient.towerDeaths != 1) {
            throw new AssertionError("A teammate tower should receive each nearby death event exactly once.");
        }
        if (recipient.monsterDeathLane != recipientLane || recipient.towerDeathLane != recipientLane) {
            throw new AssertionError("Cross-lane death callbacks must receive the recipient tower's lane context.");
        }
        context.succeed();
    }

    @GameTest
    public void finalDefenseNetherTowerStopsDecayWhileTeammateLaneFights(GameTestHelper context) {
        GameArena arena = SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO));
        PlayerLane clearedLane = lane(context, arena, "nether-final-cleared", 1);
        PlayerLane fightingLane = lane(context, arena, "nether-final-fighting", 2);
        TeamLaneGroup group = new TeamLaneGroup(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        group.addLane(clearedLane);
        group.addLane(fightingLane);

        NetherTower netherTower = new NetherTower(
                NetherTowers.T1_STRIDER,
                clearedLane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(context.absolutePos(new BlockPos(1, 1, 2)))
        );
        clearedLane.addTower(netherTower);
        NetherTower fightingTower = new NetherTower(
                NetherTowers.T1_STRIDER,
                fightingLane.ownerPlayer(),
                TeamId.RED,
                2,
                GridPosition.from(context.absolutePos(new BlockPos(2, 1, 2)))
        );
        fightingLane.addTower(fightingTower);
        fightingLane.enqueueWave(List.of(entry("nether-final-target", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 20)), WaveSpawnMode.SEQUENTIAL, 1);

        group.tick(context.getLevel().getServer());
        if (!netherTower.deployedAtFinalDefense() || fightingLane.activeMonsters().isEmpty()) {
            throw new AssertionError("The first lane should be at final defense while the teammate lane is still fighting.");
        }
        double previousHealth = netherTower.health();
        double fightingPreviousHealth = fightingTower.health();
        group.tick(context.getLevel().getServer());
        if (netherTower.health() != previousHealth) {
            throw new AssertionError("A final-defense Nether tower must not decay while waiting for leaked enemies.");
        }
        if (fightingTower.health() >= fightingPreviousHealth) {
            throw new AssertionError("A Nether tower still fighting in its own lane must keep its normal decay.");
        }
        context.succeed();
    }

    @GameTest
    public void unloadedLivingMonsterEntityIsRestoredWithoutClearingLane(GameTestHelper context) {
        PlayerLane lane = lane(context, "monster-unload-restore");
        lane.enqueueWave(List.of(entry("restore", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 13)), WaveSpawnMode.SEQUENTIAL, 1);
        lane.tick(context.getLevel().getServer());
        Monster runtimeMonster = lane.activeMonsters().getFirst();
        int previousEntityId = runtimeMonster.minecraftEntityId();
        SemionMonsterEntity entity = (SemionMonsterEntity) context.getLevel().getEntity(previousEntityId);
        runtimeMonster.syncLaneProgress(0.4);
        entity.setPos(lane.laneLayout().positionAt(0.4));
        entity.remove(RemovalReason.UNLOADED_TO_CHUNK);

        lane.tick(context.getLevel().getServer());

        if (lane.clearedThisRound() || lane.activeMonsters().size() != 1) {
            throw new AssertionError("An unloaded living monster must keep the lane active.");
        }
        if (runtimeMonster.minecraftEntityId() == previousEntityId
                || !(context.getLevel().getEntity(runtimeMonster.minecraftEntityId()) instanceof SemionMonsterEntity)) {
            throw new AssertionError("An unloaded living monster should be restored with a new entity.");
        }
        assertClose(0.4, runtimeMonster.laneProgress(), "restored lane progress");
        context.succeed();
    }

    @GameTest
    public void missingMonsterEntityDoesNotForceItsChunkToLoad(GameTestHelper context) {
        BlockPos remoteBlock = context.absolutePos(BlockPos.ZERO).offset(16_384, 0, 16_384);
        Vec3 remotePosition = Vec3.atCenterOf(remoteBlock);
        LaneRegionLayout layout = new LaneRegionLayout(
                1,
                remotePosition,
                List.of(),
                remotePosition,
                BlockBounds.of(remoteBlock, remoteBlock),
                List.of(GridPosition.from(remoteBlock))
        );
        PlayerLane lane = new PlayerLane(
                TeamId.RED,
                1,
                UUID.nameUUIDFromBytes("monster-unloaded-chunk".getBytes()),
                context.getLevel(),
                layout
        );
        Monster monster = Monster.fromWaveEntry(
                entry("unloaded-chunk", AttackKind.MELEE, 1, 0.0, 1.0, 2.5, 13),
                TeamId.RED,
                1
        );
        monster.markMinecraftEntitySpawned(Integer.MAX_VALUE, remotePosition.x, remotePosition.y, remotePosition.z);
        lane.activeMonsters().add(monster);
        int chunkX = remoteBlock.getX() >> 4;
        int chunkZ = remoteBlock.getZ() >> 4;
        if (context.getLevel().getChunkSource().hasChunk(chunkX, chunkZ)) {
            throw new AssertionError("Remote test chunk must start unloaded.");
        }

        lane.tick(context.getLevel().getServer());

        if (context.getLevel().getChunkSource().hasChunk(chunkX, chunkZ)) {
            throw new AssertionError("A missing runtime monster must not force its chunk to load.");
        }
        context.succeed();
    }

    @GameTest
    public void unloadedLivingTowerEntityIsRestoredWithoutKillingTower(GameTestHelper context) {
        PlayerLane lane = lane(context, "tower-unload-restore");
        TestTower tower = new TestTower(
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(lane.laneLayout().laneArea().min())
        );
        lane.addTower(tower);
        int previousEntityId = tower.entityId().orElseThrow();
        SemionTowerEntity entity = (SemionTowerEntity) context.getLevel().getEntity(previousEntityId);
        entity.remove(RemovalReason.UNLOADED_TO_CHUNK);

        lane.tick(context.getLevel().getServer());

        if (tower.isDestroyed(lane) || tower.health() <= 0.0) {
            throw new AssertionError("An unloaded living tower must not be treated as destroyed.");
        }
        if (tower.entityId().orElseThrow() == previousEntityId
                || !(context.getLevel().getEntity(tower.entityId().orElseThrow()) instanceof SemionTowerEntity)) {
            throw new AssertionError("An unloaded living tower should be restored with a new entity.");
        }
        context.succeed();
    }

    @GameTest
    public void destroyingAllLaneTowersCapsWaveAndIncomeAttackRange(GameTestHelper context) {
        PlayerLane lane = lane(context, "broken-lane-range");
        BlockPos towerBlock = context.absolutePos(new BlockPos(1, 1, 2));
        TestTower tower = new TestTower(
                TestTowerTypes.TEST_DIRECT,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(towerBlock)
        );
        lane.addTower(tower);
        lane.enqueueWave(List.of(entry("wave-artillery", AttackKind.RANGED, 1, 0.0, 0.7, 11.0, 24)), WaveSpawnMode.SEQUENTIAL, 1);
        Monster incomeMonster = new Monster(
                "income-ranged",
                TeamId.RED,
                1,
                java.util.Optional.of(UUID.nameUUIDFromBytes("income-owner".getBytes())),
                java.util.Optional.of(TeamId.BLUE),
                100.0,
                0.0,
                1.0,
                AttackKind.RANGED,
                "minecraft:pillager",
                0
        );
        lane.enqueueSummonedMonster(incomeMonster);
        lane.tick(context.getLevel().getServer());

        Monster waveMonster = lane.activeMonsters().stream()
                .filter(monster -> "wave-artillery".equals(monster.id()))
                .findFirst()
                .orElseThrow();
        assertClose(11.0, waveMonster.attackRange(), "wave line attack range");
        assertClose(6.0, incomeMonster.attackRange(), "income line attack range");

        if (!(context.getLevel().getEntity(tower.entityId().orElseThrow()) instanceof SemionTowerEntity towerEntity)) {
            throw new AssertionError("Lane tower entity should be available before destruction.");
        }
        towerEntity.setHealth(0.0F);
        lane.tick(context.getLevel().getServer());

        if (!waveMonster.inFinalDefenseCombat() || !incomeMonster.inFinalDefenseCombat()) {
            throw new AssertionError("Wave and income monsters should enter final-defense combat after all lane towers die.");
        }
        assertClose(Monster.FINAL_DEFENSE_ATTACK_RANGE, waveMonster.attackRange(), "wave final-defense attack range");
        assertClose(Monster.FINAL_DEFENSE_ATTACK_RANGE, incomeMonster.attackRange(), "income final-defense attack range");
        context.succeed();
    }

    @GameTest
    public void reachingBossNaturallyCapsMonsterAttackRangeAtTwoBlocks(GameTestHelper context) {
        PlayerLane lane = lane(context, "natural-final-defense-range");
        WaveMonsterEntry artillery = entry("natural-artillery", AttackKind.RANGED, 1, 0.0, 0.95, 11.0, 24);
        Monster runtimeMonster = Monster.fromWaveEntry(artillery, TeamId.RED, 1);
        SemionMonsterEntity monsterEntity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        monsterEntity.configureFrom(runtimeMonster, lane.laneLayout());
        monsterEntity.setPos(lane.laneLayout().bossPosition());
        context.getLevel().addFreshEntity(monsterEntity);

        SemionBossEntity boss = new SemionBossEntity(SemionEntityTypes.BOSS, context.getLevel());
        boss.configure(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        boss.setPos(lane.laneLayout().bossPosition());
        context.getLevel().addFreshEntity(boss);

        SemionBossEntity distantBoss = new SemionBossEntity(SemionEntityTypes.BOSS, context.getLevel());
        distantBoss.configure(TeamId.RED, BossMonster.defaultBoss(TeamId.RED));
        distantBoss.setPos(lane.laneLayout().bossPosition().add(8.0, 0.0, 0.0));
        context.getLevel().addFreshEntity(distantBoss);

        LaneFollowGoal goal = new LaneFollowGoal(monsterEntity, 1.0);
        goal.start();
        goal.tick();

        if (monsterEntity.getTarget() != boss) {
            throw new AssertionError("A monster at the end of its lane should target the team boss.");
        }
        if (!runtimeMonster.inFinalDefenseCombat()) {
            throw new AssertionError("Natural lane completion should enter final-defense combat.");
        }
        assertClose(2.0, runtimeMonster.attackRange(), "natural final-defense attack range");
        assertClose(2.0, SemionBossEntity.FINAL_DEFENSE_ENGAGEMENT_RANGE, "boss engagement range");
        context.succeed();
    }

    @GameTest
    public void targetingFinalDefenseTowerBeforeBossCapsAttackRangeImmediately(GameTestHelper context) {
        PlayerLane lane = lane(context, "final-defense-tower-interception");
        WaveMonsterEntry artillery = new WaveMonsterEntry(
                "intercepted-artillery",
                100.0,
                4.0,
                1.0,
                AttackKind.RANGED,
                "minecraft:skeleton",
                null,
                MonsterDimensions.DEFAULT,
                0,
                1,
                0.0,
                1.0,
                11.0,
                24
        );
        Monster runtimeMonster = Monster.fromWaveEntry(artillery, TeamId.RED, 1);
        SemionMonsterEntity monsterEntity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        monsterEntity.configureFrom(runtimeMonster, lane.laneLayout());
        Vec3 finalDefensePosition = lane.laneLayout().bossPosition();
        monsterEntity.setPos(finalDefensePosition.add(0.0, 0.0, -3.0));
        context.getLevel().addFreshEntity(monsterEntity);

        GridPosition finalDefenseBlock = GridPosition.from(BlockPos.containing(finalDefensePosition.add(0.0, -1.0, 0.0)));
        TestTower finalDefenseTower = new TestTower(
                TestTowerTypes.TEST_DIRECT,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                finalDefenseBlock
        );
        finalDefenseTower.moveToFinalDefense(lane, finalDefenseBlock);
        SemionTowerEntity towerEntity = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        towerEntity.configure(finalDefenseTower, lane.laneLayout());
        towerEntity.setPos(finalDefensePosition);
        context.getLevel().addFreshEntity(towerEntity);

        AcquireLaneDefenseTargetGoal targetGoal = new AcquireLaneDefenseTargetGoal(monsterEntity);
        if (!targetGoal.canUse()) {
            context.fail(Component.literal("A ranged monster should detect the final-defense tower before reaching the boss."));
            return;
        }
        targetGoal.start();

        if (monsterEntity.getTarget() != towerEntity || !runtimeMonster.inFinalDefenseCombat()) {
            context.fail(Component.literal("Targeting a final-defense tower should immediately enter final-defense combat."));
            return;
        }
        if (Math.abs(runtimeMonster.attackRange() - Monster.FINAL_DEFENSE_ATTACK_RANGE) > 0.0001) {
            context.fail(Component.literal("Targeting final defense should cap attack range to "
                    + Monster.FINAL_DEFENSE_ATTACK_RANGE + ", got " + runtimeMonster.attackRange() + "."));
            return;
        }

        float towerHealth = towerEntity.getHealth();
        new MonsterAttackTargetGoal(monsterEntity, 1.1).tick();
        if (towerEntity.getHealth() != towerHealth || !monsterEntity.getMoveControl().hasWanted()) {
            context.fail(Component.literal("The monster should approach the tower instead of attacking beyond two blocks. health="
                    + towerEntity.getHealth() + "/" + towerHealth
                    + ", moveWanted=" + monsterEntity.getMoveControl().hasWanted()
                    + ", distance=" + Math.sqrt(monsterEntity.distanceToSqr(towerEntity))
                    + ", canTarget=" + monsterEntity.canTargetDefense(towerEntity)));
            return;
        }
        context.succeed();
    }

    @GameTest
    public void siegeAbilityRespectsFinalDefenseRangeAndProgress(GameTestHelper context) {
        PlayerLane lane = lane(context, "siege-final-defense-range");
        Monster runtimeMonster = Monster.fromWaveEntry(
                entry("siege-artillery", AttackKind.RANGED, 1, 0.0, 1.0, 11.0, 24),
                TeamId.RED,
                1
        );
        runtimeMonster.enterFinalDefenseCombat();
        runtimeMonster.syncLaneProgress(0.64);

        Vec3 towerPosition = lane.laneLayout().bossPosition();
        SemionMonsterEntity monsterEntity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        monsterEntity.configureFrom(runtimeMonster, lane.laneLayout());
        monsterEntity.setPos(towerPosition.add(7.0, 0.0, 0.0));
        context.getLevel().addFreshEntity(monsterEntity);

        GridPosition towerBlock = GridPosition.from(BlockPos.containing(towerPosition.add(0.0, -1.0, 0.0)));
        TestTower tower = new TestTower(TestTowerTypes.TEST_DIRECT, lane.ownerPlayer(), TeamId.RED, 1, towerBlock);
        SemionTowerEntity towerEntity = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        towerEntity.configure(tower, lane.laneLayout());
        towerEntity.setPos(towerPosition);
        context.getLevel().addFreshEntity(towerEntity);
        monsterEntity.setTarget(towerEntity);

        float initialHealth = towerEntity.getHealth();
        new SiegeTrueDamageGoal(monsterEntity, 10.0, 20, 1, 0.65).tick();
        if (towerEntity.getHealth() != initialHealth) {
            throw new AssertionError("A final-defense siege monster must not deal damage beyond two blocks.");
        }

        monsterEntity.setPos(towerPosition.add(1.0, 0.0, 0.0));
        new SiegeTrueDamageGoal(monsterEntity, 10.0, 20, 1, 0.65).tick();
        if (towerEntity.getHealth() != initialHealth) {
            throw new AssertionError("A siege ability must wait for its configured progress threshold.");
        }

        runtimeMonster.syncLaneProgress(0.65);
        new SiegeTrueDamageGoal(monsterEntity, 10.0, 20, 1, 0.65).tick();
        if (towerEntity.getHealth() >= initialHealth) {
            throw new AssertionError("A siege ability should work inside two blocks after its progress threshold.");
        }
        context.succeed();
    }

    @GameTest
    public void reachingFinalDefenseProgressCapsMonsterAttackRange(GameTestHelper context) {
        Monster runtimeMonster = Monster.fromWaveEntry(
                entry("area-artillery", AttackKind.RANGED, 1, 0.0, 1.0, 11.0, 24),
                TeamId.RED,
                1
        );
        runtimeMonster.syncLaneProgress(Monster.FINAL_DEFENSE_PROGRESS);

        assertClose(Monster.FINAL_DEFENSE_ATTACK_RANGE, runtimeMonster.attackRange(), "final-defense progress attack range");
        if (!runtimeMonster.inFinalDefenseCombat()) {
            throw new AssertionError("Reaching final-defense progress should enter final-defense combat.");
        }
        context.succeed();
    }

    @GameTest
    public void preNotifiedDestroyedTowerStillBreaksLaneDefense(GameTestHelper context) {
        PlayerLane lane = lane(context, "pre-notified-destroyed-tower");
        BlockPos towerBlock = context.absolutePos(new BlockPos(1, 1, 2));
        TestTower tower = new TestTower(
                TestTowerTypes.TEST_DIRECT,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(towerBlock)
        );
        lane.addTower(tower);
        lane.enqueueWave(
                List.of(entry("pre-notified-artillery", AttackKind.RANGED, 1, 0.0, 1.0, 11.0, 24)),
                WaveSpawnMode.SEQUENTIAL,
                1
        );
        lane.tick(context.getLevel().getServer());
        Monster monster = lane.activeMonsters().getFirst();

        if (!lane.killTower(tower)) {
            throw new AssertionError("The last lane tower should be killed by the test setup.");
        }
        lane.tick(context.getLevel().getServer());

        if (!monster.inFinalDefenseCombat()) {
            throw new AssertionError("A pre-notified destroyed tower should still break lane defense.");
        }
        assertClose(Monster.FINAL_DEFENSE_ATTACK_RANGE, monster.attackRange(), "pre-notified final-defense attack range");
        context.succeed();
    }

    @GameTest
    public void destroyedEndCoreStopsAbsorbing(GameTestHelper context) {
        PlayerLane lane = lane(context, "destroyed-end-core");
        EndTower core = new EndTower(
                EndTowers.BASE_END_TOWER,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(context.absolutePos(new BlockPos(4, 1, 1)))
        );
        EndTower source = new EndTower(
                EndTowers.T1_ENDERMITE_TOWER,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                GridPosition.from(context.absolutePos(new BlockPos(1, 1, 1)))
        );
        lane.addTower(core);
        lane.addTower(source);
        core.onWaveStarted(lane, 1);

        SemionTowerEntity coreEntity = (SemionTowerEntity) context.getLevel().getEntity(core.entityId().orElseThrow());
        coreEntity.setHealth(0.0F);
        lane.tick(context.getLevel().getServer());

        assertClose(0.0, core.transferStats().roundDamageBonus(), "destroyed core round damage bonus");
        assertClose(0.0, core.transferStats().permanentDamageBonus(), "destroyed core permanent damage bonus");
        if (source.health() <= 0.0) {
            throw new AssertionError("A destroyed End core must not finish absorbing feeder towers.");
        }
        context.succeed();
    }

    @GameTest
    public void endTransferDoesNotSpawnEndCrystals(GameTestHelper context) {
        PlayerLane lane = lane(context, "end-transfer-enchant-particles");
        GridPosition sourcePosition = GridPosition.from(context.absolutePos(new BlockPos(1, 1, 1)));
        GridPosition dragonPosition = GridPosition.from(context.absolutePos(new BlockPos(4, 1, 1)));
        EndTower egg = new EndTower(
                EndTowers.BASE_END_TOWER,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                dragonPosition
        );
        EndTower source = new EndTower(
                EndTowers.T1_ENDERMITE_TOWER,
                lane.ownerPlayer(),
                TeamId.RED,
                1,
                sourcePosition
        );
        lane.addTower(egg);
        lane.addTower(source);
        int coreEntityId = egg.entityId().orElseThrow();
        egg.onWaveStarted(lane, 1);

        for (int tick = 0; tick < 100; tick++) {
            egg.tick(lane);
        }
        EndTower dragon = egg;
        if (!lane.towers().contains(dragon)
                || dragon.state() != kim.biryeong.semiontd.tower.end.EndTowerState.PHANTOM
                || dragon.entityId().isEmpty()
                || dragon.entityId().getAsInt() != coreEntityId) {
            throw new AssertionError("Hatching should switch the existing core tower and entity from EGG to PHANTOM state.");
        }
        dragon.tick(lane);

        AABB beamArea = new AABB(
                sourcePosition.x() - 1.0,
                sourcePosition.y(),
                sourcePosition.z() - 1.0,
                dragonPosition.x() + 2.0,
                dragonPosition.y() + 4.0,
                dragonPosition.z() + 2.0
        );
        if (!context.getLevel().getEntitiesOfClass(EndCrystal.class, beamArea).isEmpty()) {
            throw new AssertionError("An active End transfer must not spawn a visible End Crystal entity.");
        }

        for (int tick = 0; tick < 99; tick++) {
            dragon.tick(lane);
        }

        if (!context.getLevel().getEntitiesOfClass(EndCrystal.class, beamArea).isEmpty()) {
            throw new AssertionError("A completed End transfer must not leave an End Crystal entity behind.");
        }
        if (!lane.towers().contains(source) || source.health() > 0.0) {
            throw new AssertionError("A completed transfer should kill its source without selling or removing it.");
        }

        lane.resetForRound();
        if (!lane.towers().contains(source)
                || source.health() <= 0.0
                || source.entityId().isEmpty()
                || context.getLevel().getEntity(source.entityId().getAsInt()) == null) {
            throw new AssertionError("A source killed by completed transfer should return on the next round.");
        }
        context.succeed();
    }

    @GameTest
    public void fiveNaturalHealersKeepIndependentCastsAndAggregateEffectiveHealing(GameTestHelper context) {
        PlayerLane lane = lane(context, "five-natural-healers");
        Vec3 origin = lane.laneLayout().spawn();
        WaveMonsterEntry healing = WaveConfig.defaultConfig().withSeason3Stages(false, false, Set.of("overworld_assault"))
                .candidatesForRound(20).stream().filter(wave -> "overworld_assault".equals(wave.templateId()))
                .findFirst().orElseThrow().entriesForLane("lane_1").stream()
                .filter(entry -> entry.healing() != null).findFirst().orElseThrow();
        lane.enqueueWaveMonster(healing);
        for (int i = 0; i < 5; i++) { lane.tick(context.getLevel().getServer()); }
        List<SemionMonsterEntity> casters = lane.activeMonsters().stream()
                .map(monster -> (SemionMonsterEntity) context.getLevel().getEntity(monster.minecraftEntityId())).toList();
        if (casters.size() != 5) { throw new AssertionError("The fixture must spawn five independent logical healers."); }
        casters.forEach(caster -> caster.setPos(origin));
        WaveMonsterEntry combat = new WaveMonsterEntry("multi_heal_target", 2000, 0, 1, AttackKind.MELEE, "minecraft:husk", null, 1);
        List<SemionMonsterEntity> targets = List.of(
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 0), 1600),
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 0), 1600),
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(3, 0, 0), 1600));
        List<NaturalWaveHealGoal> goals = casters.stream().map(NaturalWaveHealGoal::new).toList();
        goals.forEach(NaturalWaveHealGoal::tick);
        assertClose(2400, lane.waveSupportMetrics().effectiveHealing(), "five first casts in lane metrics");
        targets.forEach(target -> assertClose(1200, target.runtimeMonster().health(), "five first casts on shared targets"));

        Identifier stun = Identifier.fromNamespaceAndPath("semiontd", "multi_healer_test_stun");
        casters.getFirst().setPersistentEffect(TimedEffectType.MONSTER_STUN, stun, 1);
        for (int tick = 0; tick < 160; tick++) { goals.forEach(NaturalWaveHealGoal::tick); }
        assertClose(4320, lane.waveSupportMetrics().effectiveHealing(), "other healers cast independently during stun");
        if (casters.getFirst().runtimeMonster().waveHealingState().remainingCooldownTicks() != 0) {
            throw new AssertionError("The stunned healer's cooldown must continue.");
        }
        casters.getFirst().setPersistentEffect(TimedEffectType.MONSTER_STUN, stun, 0);
        goals.getFirst().tick();
        for (int tick = 0; tick < 500; tick++) { goals.forEach(NaturalWaveHealGoal::tick); }
        targets.forEach(target -> assertClose(2000, target.runtimeMonster().health(), "no overhealing or delayed third cast"));
        if (casters.stream().anyMatch(caster -> caster.runtimeMonster().waveHealingState().successfulCasts() != 2)
                || lane.waveSupportMetrics().successfulCasts() != 10) {
            throw new AssertionError("Five healers must each retain their own two-cast cap.");
        }
        casters.getFirst().discard();
        assertClose(4800, lane.waveSupportMetrics().effectiveHealing(), "aggregate remains after an entity is removed");
        lane.disableMonsters();
        lane.clearRoundMonsterMetrics();
        assertClose(0, lane.waveSupportMetrics().effectiveHealing(), "next round cannot retain previous healer contribution");
        targets.forEach(SemionMonsterEntity::discard);
        context.succeed();
    }

    @GameTest
    public void consecutiveHealersRecheckSharedInjuryAndDeadCasterCannotHeal(GameTestHelper context) {
        PlayerLane lane = lane(context, "consecutive-natural-healers");
        Vec3 origin = lane.laneLayout().spawn();
        WaveMonsterEntry healing = WaveConfig.defaultConfig().withSeason3Stages(false, true, Set.of())
                .configForRound(18).orElseThrow().entriesForLane("lane_1").stream()
                .filter(entry -> entry.healing() != null).findFirst().orElseThrow();
        SemionMonsterEntity first = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin, 10);
        SemionMonsterEntity second = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin.add(0, 0, 1), 10);
        SemionMonsterEntity third = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin.add(0, 0, 2), 10);
        WaveMonsterEntry combat = new WaveMonsterEntry("shared_heal_target", 200, 0, 1, AttackKind.MELEE, "minecraft:husk", null, 1);
        List<SemionMonsterEntity> targets = List.of(
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 0), 120),
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 0), 120),
                spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(3, 0, 0), 120));
        new NaturalWaveHealGoal(first).tick();
        new NaturalWaveHealGoal(second).tick();
        NaturalWaveHealGoal thirdGoal = new NaturalWaveHealGoal(third);
        thirdGoal.tick();
        assertClose(240, first.runtimeMonster().waveHealingState().snapshot().effectiveHealing(), "first caster contribution");
        assertClose(120, second.runtimeMonster().waveHealingState().snapshot().effectiveHealing(), "second caster rechecks remaining injury");
        assertClose(120, second.runtimeMonster().waveHealingState().snapshot().overhealing(), "unused second cast healing is not effective healing");
        if (third.runtimeMonster().waveHealingState().successfulCasts() != 0) {
            throw new AssertionError("A later healer must not spend a cast on already healed targets.");
        }
        for (SemionMonsterEntity caster : List.of(first, second, third)) {
            assertClose(healing.health() - 10, caster.runtimeMonster().health(), "self and other healers are excluded");
        }
        targets.forEach(target -> {
            assertClose(200, target.runtimeMonster().health(), "shared target health cap");
            target.runtimeMonster().damage(80, DamageType.TRUE);
            target.setHealth((float) target.runtimeMonster().health());
        });
        third.runtimeMonster().damage(healing.health(), DamageType.TRUE);
        for (int tick = 0; tick < 200; tick++) { thirdGoal.tick(); }
        targets.forEach(target -> assertClose(120, target.runtimeMonster().health(), "logically dead caster cannot heal"));
        for (SemionMonsterEntity entity : List.of(first, second, third)) { entity.discard(); }
        targets.forEach(SemionMonsterEntity::discard);
        context.succeed();
    }

    @GameTest
    public void naturalHealerUsesInjuryPriorityAndExcludesOtherSources(GameTestHelper context) {
        PlayerLane lane = lane(context, "natural-healer-filter");
        Vec3 origin = lane.laneLayout().spawn();
        WaveMonsterEntry healing = WaveConfig.defaultConfig().withSeason3Stages(false, true, Set.of())
                .configForRound(16).orElseThrow().entriesForLane("lane_1").stream()
                .filter(entry -> entry.healing() != null).findFirst().orElseThrow();
        SemionMonsterEntity caster = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin, 0);
        WaveMonsterEntry combat = new WaveMonsterEntry("test_combat", 200, 0, 1, AttackKind.MELEE, "minecraft:husk", null, 1);
        SemionMonsterEntity light = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(0.5, 0, 0), 40);
        SemionMonsterEntity heavy = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 0), 100);
        SemionMonsterEntity middle = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 0), 80);
        SemionMonsterEntity third = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1.5, 0, 0), 60);
        SemionMonsterEntity proxy = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.BUILDER_PROXY, origin.add(1, 0, 1), 190);
        SemionMonsterEntity income = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NORMAL_PAID, origin.add(1, 0, 2), 190);
        SemionMonsterEntity otherHealer = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 1), 110);
        SemionMonsterEntity leaked = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 2), 190);
        leaked.runtimeMonster().markLaneLeakRecorded();
        WaveMonsterEntry boss = WaveConfig.defaultConfig().configForRound(15).orElseThrow().entriesForLane("lane_1").getFirst();
        SemionMonsterEntity bossEntity = spawnNaturalTestMonster(context, lane, boss, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 1.5), 1000);
        SemionMonsterEntity far = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(7, 0, 0), 190);
        SemionMonsterEntity dead = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 1.5), 200);

        new NaturalWaveHealGoal(caster).tick();

        assertClose(160, light.runtimeMonster().health(), "unselected light injury");
        assertClose(180, heavy.runtimeMonster().health(), "highest injury");
        assertClose(200, middle.runtimeMonster().health(), "second injury");
        assertClose(200, third.runtimeMonster().health(), "third injury capped at max health");
        assertClose(10, proxy.runtimeMonster().health(), "proxy exclusion");
        assertClose(10, income.runtimeMonster().health(), "income exclusion");
        assertClose(10, otherHealer.runtimeMonster().health(), "healer exclusion");
        assertClose(10, leaked.runtimeMonster().health(), "leaked exclusion");
        assertClose(100, bossEntity.runtimeMonster().health(), "natural boss exclusion");
        assertClose(10, far.runtimeMonster().health(), "radius exclusion");
        assertClose(0, dead.runtimeMonster().health(), "dead units cannot revive");
        assertClose(220, caster.runtimeMonster().waveHealingState().snapshot().effectiveHealing(), "effective healing metric");
        assertClose(20, caster.runtimeMonster().waveHealingState().snapshot().overhealing(), "overhealing metric");
        if (!caster.getName().getString().contains("1회")) {throw new AssertionError("Remaining successful casts must be visible.");}
        context.succeed();
    }

    @GameTest
    public void naturalHealerRecreationPreservesCooldownAndTwoCastCap(GameTestHelper context) {
        PlayerLane lane = lane(context, "natural-healer-recreation");
        Vec3 origin = lane.laneLayout().spawn();
        WaveMonsterEntry healing = WaveConfig.defaultConfig().withSeason3Stages(false, true, Set.of())
                .configForRound(16).orElseThrow().entriesForLane("lane_1").stream()
                .filter(entry -> entry.healing() != null).findFirst().orElseThrow();
        SemionMonsterEntity caster = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin, 0);
        WaveMonsterEntry combat = new WaveMonsterEntry("injured_target", 1000, 0, 1, AttackKind.MELEE, "minecraft:husk", null, 1);
        SemionMonsterEntity first = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 0), 500);
        SemionMonsterEntity second = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 0), 500);
        new NaturalWaveHealGoal(caster).tick();
        Monster logical = caster.runtimeMonster();
        caster.discard();
        SemionMonsterEntity restored = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        restored.configureFrom(logical, lane.laneLayout());
        restored.setPos(origin);
        context.getLevel().addFreshEntity(restored);
        NaturalWaveHealGoal goal = new NaturalWaveHealGoal(restored);
        Identifier stunSource = Identifier.fromNamespaceAndPath("semiontd", "healer_test_stun");
        restored.setPersistentEffect(TimedEffectType.MONSTER_STUN, stunSource, 1);
        for (int tick = 0; tick < 200; tick++) {goal.tick();}
        assertClose(580, first.runtimeMonster().health(), "cooldown survives recreation");
        if (logical.waveHealingState().remainingCooldownTicks() != 0) {throw new AssertionError("Stun must not freeze healing cooldown.");}
        restored.setPersistentEffect(TimedEffectType.MONSTER_STUN, stunSource, 0);
        goal.tick();
        assertClose(660, first.runtimeMonster().health(), "second cast");
        assertClose(660, second.runtimeMonster().health(), "second target");
        for (int tick = 0; tick < 500; tick++) {goal.tick();}
        assertClose(660, first.runtimeMonster().health(), "no third cast");
        if (logical.waveHealingState().successfulCasts() != 2) {throw new AssertionError("Entity recreation must not restore successful cast allowance.");}
        context.succeed();
    }

    @GameTest
    public void naturalHealerWaitsForExactInjuryThresholdWithoutSpendingCast(GameTestHelper context) {
        PlayerLane lane = lane(context, "natural-healer-threshold");
        Vec3 origin = lane.laneLayout().spawn();
        WaveMonsterEntry healing = WaveConfig.defaultConfig().withSeason3Stages(false, true, Set.of())
                .configForRound(16).orElseThrow().entriesForLane("lane_1").stream()
                .filter(entry -> entry.healing() != null).findFirst().orElseThrow();
        SemionMonsterEntity caster = spawnNaturalTestMonster(context, lane, healing, MonsterOrigin.NATURAL_WAVE, origin, 0);
        WaveMonsterEntry combat = new WaveMonsterEntry("threshold_target", 200, 0, 1, AttackKind.MELEE, "minecraft:husk", null, 1);
        SemionMonsterEntity first = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(1, 0, 0), 79);
        SemionMonsterEntity second = spawnNaturalTestMonster(context, lane, combat, MonsterOrigin.NATURAL_WAVE, origin.add(2, 0, 0), 40);
        NaturalWaveHealGoal goal = new NaturalWaveHealGoal(caster);
        goal.tick();
        if (caster.runtimeMonster().waveHealingState().successfulCasts() != 0
                || caster.runtimeMonster().waveHealingState().snapshot().insufficientInjury() != 1) {
            throw new AssertionError("119 recoverable injury must retry without spending a successful cast.");
        }
        second.runtimeMonster().damage(1, DamageType.TRUE);
        second.setHealth((float) second.runtimeMonster().health());
        for (int tick = 0; tick < 19; tick++) {goal.tick();}
        assertClose(121, first.runtimeMonster().health(), "retry delay");
        goal.tick();
        assertClose(200, first.runtimeMonster().health(), "exact threshold first target");
        assertClose(200, second.runtimeMonster().health(), "exact threshold second target");
        assertClose(120, caster.runtimeMonster().waveHealingState().snapshot().effectiveHealing(), "threshold effective healing");
        context.succeed();
    }

    private static SemionMonsterEntity spawnNaturalTestMonster(GameTestHelper context, PlayerLane lane, WaveMonsterEntry entry,
            MonsterOrigin origin, Vec3 position, double missingHealth) {
        Monster logical = Monster.fromWaveEntry(entry, lane.teamId(), lane.laneId(), origin);
        logical.damage(missingHealth, DamageType.TRUE);
        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(logical, lane.laneLayout());
        entity.setPos(position);
        context.getLevel().addFreshEntity(entity);
        return entity;
    }

    private static PlayerLane lane(GameTestHelper context, String seed) {
        GameArena arena = SyntheticArenaFactory.create(context.getLevel(), context.absolutePos(BlockPos.ZERO));
        return lane(context, arena, seed, 1);
    }

    private static PlayerLane lane(GameTestHelper context, GameArena arena, String seed, int laneId) {
        return new PlayerLane(
                TeamId.RED,
                laneId,
                UUID.nameUUIDFromBytes(seed.getBytes()),
                context.getLevel(),
                arena.lane(TeamId.RED, laneId).orElseThrow()
        );
    }

    private static WaveMonsterEntry entry(
            String id,
            AttackKind attackKind,
            int count,
            double targetPriority,
            double movementSpeedMultiplier,
            double attackRange,
            int attackIntervalTicks
    ) {
        return new WaveMonsterEntry(
                id,
                100.0,
                0.0,
                1.0,
                attackKind,
                attackKind == AttackKind.RANGED ? "minecraft:skeleton" : "minecraft:husk",
                null,
                MonsterDimensions.DEFAULT,
                0,
                count,
                targetPriority,
                movementSpeedMultiplier,
                attackRange,
                attackIntervalTicks
        );
    }

    private static void assertIds(PlayerLane lane, String... expected) {
        List<String> actual = lane.activeMonsters().stream().map(Monster::id).toList();
        if (!actual.equals(List.of(expected))) {
            throw new AssertionError("Expected wave order " + List.of(expected) + ", got " + actual);
        }
    }

    private static void assertClose(double expected, double actual, String label) {
        if (Math.abs(expected - actual) > 0.0001) {
            throw new AssertionError("Expected " + label + " " + expected + ", got " + actual);
        }
    }

    private static final class RecordingTower extends TestTower {
        private int monsterDeaths;
        private int towerDeaths;
        private PlayerLane monsterDeathLane;
        private PlayerLane towerDeathLane;

        private RecordingTower(UUID ownerPlayer, int laneId, GridPosition position) {
            super(ownerPlayer, TeamId.RED, laneId, position);
        }

        @Override
        public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
            monsterDeaths++;
            monsterDeathLane = lane;
        }

        @Override
        public void onNearbyTowerDeath(PlayerLane lane, Tower destroyedTower) {
            towerDeaths++;
            towerDeathLane = lane;
        }
    }
}
