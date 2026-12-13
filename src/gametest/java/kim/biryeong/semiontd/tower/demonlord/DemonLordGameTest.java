package kim.biryeong.semiontd.tower.demonlord;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.*;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.KillSourceKind;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.MonsterState;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.monster.goal.AcquireLaneDefenseTargetGoal;
import kim.biryeong.semiontd.entity.monster.goal.MonsterAttackTargetGoal;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.job.DemonLordTowerJob;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class DemonLordGameTest {
    @GameTest
    public void skillEffectsSnapToTheGroundSurfaceUnderTheirOrigin(GameTestHelper context) {
        var level = context.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        BlockPos floor = context.absolutePos(new BlockPos(2, 1, 2));
        BlockPos slab = context.absolutePos(new BlockPos(4, 1, 2));
        for (BlockPos pos : List.of(floor, slab)) {
            level.setBlockAndUpdate(pos.above(), air);
            level.setBlockAndUpdate(pos.above(2), air);
        }
        level.setBlockAndUpdate(floor, stone);
        level.setBlockAndUpdate(slab, net.minecraft.world.level.block.Blocks.STONE_SLAB.defaultBlockState());

        double top = floor.getY() + 1.0;
        double x = floor.getX() + 0.5, z = floor.getZ() + 0.5;
        requireClose(top, DemonLordVfx.onGround(level, new Vec3(x, top - 0.1, z)).y, "A sunken origin rises to the surface.");
        requireClose(top, DemonLordVfx.onGround(level, new Vec3(x, top + 0.2, z)).y, "A barely floating origin drops to the surface.");
        requireClose(top + 2.0, DemonLordVfx.onGround(level, new Vec3(x, top + 2.0, z)).y, "Effects in the air stay where they are.");
        double slabTop = slab.getY() + 0.5;
        requireClose(slabTop, DemonLordVfx.onGround(level, new Vec3(slab.getX() + 0.5, slabTop + 0.1, slab.getZ() + 0.5)).y,
                "A partial block snaps to its own collision top.");
        context.succeed();
    }

    @GameTest
    public void selfDesignationsBoostBladeAndAltarDamageExactlyOnce(GameTestHelper context) {
        net.minecraft.world.level.ChunkPos.rangeClosed(net.minecraft.world.level.ChunkPos.containing(context.getLevel().getRespawnData().pos()), 2)
                .forEach(pos -> context.getLevel().getChunk(pos.x(), pos.z()));
        context.runAfterDelay(10, () -> checkSelfDesignationDamage(context));
    }

    private static void checkSelfDesignationDamage(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = augmentLane(context, player.getUUID());
        DemonLordSkillTower altar = altar(context, player.getUUID(), DemonLordSkill.WAVE_OF_MALICE, 1, 3, 3);
        SpawnedTarget target = null;
        try {
            lane.addTower(altar);
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            double baseline = state.maxHealth();
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(5, AugmentRarity.PRISMATIC, "one_man_show",
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                    new PlayerAugmentState.Selection(15, AugmentRarity.PRISMATIC, "tactical_designation_3_assault",
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
            lane.markWaveStarted(15);
            requireClose(baseline * 1.2, state.maxHealth(), "The reduced health bonus belongs to the Demon Lord, not the altar.");
            target = spawnTarget(context, lane, new BlockPos(5, 2, 5), 10000, 0);
            for (DemonLordSkillTower source : java.util.Arrays.asList(null, altar)) {
                double health = target.runtime().health();
                target.entity().damageCooldownTime = 0;
                var result = DemonLordService.dealDamage(player, lane, source, target.entity(), 20, DamageType.MAGIC);
                requireClose(32, result.dealtDamage(), "Blade and skill damage must each receive the reduced 1.6x modifier once.");
                requireClose(health - 32, target.runtime().health(), "Actual enemy HP must match the reported damage.");
            }
        } finally {
            if (target != null) target.entity().discard();
            lane.clearTowers();
            DemonLordStates.clearAllForTesting();
        }
        context.succeed();
    }

    @GameTest(maxTicks = 120)
    public void augmentThronesReplayDamageOnlyWithoutCombatTowersOrCooldowns(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        Vec3 playerPosition = Vec3.atCenterOf(context.absolutePos(new BlockPos(3, 2, 3)));
        player.teleportTo(playerPosition.x, playerPosition.y, playerPosition.z);
        PlayerLane lane = augmentLane(context, player.getUUID());
        DemonLordSkillTower first = altar(context, player.getUUID(), DemonLordSkill.WAVE_OF_MALICE, 1, 3, 3);
        DemonLordSkillTower second = altar(context, player.getUUID(), DemonLordSkill.SOUL_DRAIN, 1, 4, 3);
        SpawnedTarget target = null;
        prepareFloor(context, 7);
        try {
            lane.addTower(first);
            lane.addTower(second);
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), List.of(
                    new PlayerAugmentState.Selection(5, AugmentRarity.PRISMATIC, "job_demon_lord_towers_p",
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()),
                    new PlayerAugmentState.Selection(15, AugmentRarity.SILVER, "job_demon_lord_towers_s",
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none()))));
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            state.enterCombat();
            target = spawnTarget(context, lane, new BlockPos(5, 2, 5), 1000, 0);
            state.startCooldown(first.skill(), 0, 500);
            state.startCooldown(second.skill(), 0, 500);
            state.augments().beginSpell(first);
            DemonLordService.dealDamage(player, lane, first, target.entity(), 20, DamageType.MAGIC);
            state.augments().finishSpell(player, lane, state, 0);
            state.augments().beginSpell(second);
            DemonLordService.dealDamage(player, lane, second, target.entity(), 30, DamageType.MAGIC);
            state.augments().finishSpell(player, lane, state, 1);
            requireClose(875, target.runtime().health(), "Two original skills and their 150% replays must deal 125 total.");
            require(lane.towers().size() == 2, "Echoes must not register targetable combat towers or use tower slots.");
            require(state.remainingCooldownTicks(first.skill(), 1) == 499
                            && state.remainingCooldownTicks(second.skill(), 1) == 499,
                    "Echoes must not restart skill cooldowns.");
            requireClose(2, state.augments().consumeFinisher(lane.augmentSnapshot(), 2),
                    "Only the original successful skill grants one finisher.");
            requireClose(0, state.augments().consumeFinisher(lane.augmentSnapshot(), 2),
                    "Replays must not grant extra finisher charges.");
            state.augments().beginSpell(first);
            DemonLordService.dealDamage(player, lane, first, target.entity(), 20, DamageType.MAGIC);
            state.augments().finishSpell(player, lane, state, 2);
            requireClose(855, target.runtime().health(), "Throne cooldown must suppress another pair of replays.");
            var visuals = context.getLevel().getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class,
                    player.getBoundingBox().inflate(3), entity -> entity.entityTags().contains(SemionEntityTypes.RUNTIME_NO_SAVE_TAG));
            require(visuals.size() == 2 && visuals.stream().allMatch(net.minecraft.world.entity.decoration.ArmorStand::isMarker),
                    "Exactly two untargetable marker visuals must represent the echoes.");
            state.standDown();
            require(visuals.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved),
                    "Ending combat must remove both echo visuals.");
            context.succeed();
        } finally {
            if (target != null) {target.entity().discard();}
            lane.clearTowers();
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    @GameTest
    public void cleanupOnlyRestoresFlightForAnExistingDemonLordState(GameTestHelper context) {
        // The vanilla mock overrides gameMode() to CREATIVE even after setGameMode().
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(UUID.randomUUID(), "demon-flight-test"), false);
        ServerPlayer player = new ServerPlayer(context.getLevel().getServer(), context.getLevel(),
                cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        context.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.ADVENTURE);
            require(!player.isCreative() && !player.isSpectator(),
                    "Flight restoration must be tested in the gameplay mode.");
            player.getAbilities().mayfly = false;
            DemonLordStates.clear(player.getUUID());
            DemonLordService.cleanupPlayer(player);
            require(!player.getAbilities().mayfly, "Cleanup must not grant flight to an unrelated player.");

            DemonLordStates.getOrCreate(player.getUUID());
            player.getInventory().setItem(0, DemonLordKitItems.mark(new ItemStack(Items.NETHERITE_SWORD)));
            DemonLordService.cleanupPlayer(player);
            require(player.getAbilities().mayfly, "Demon lord cleanup must restore flight.");
            require(DemonLordStates.get(player.getUUID()) == null, "Demon lord state must be cleared.");
            require(player.getInventory().getItem(0).isEmpty(), "Marked combat kit items must be removed.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord cleanup GameTest failed: " + failure.getMessage()));
        } finally {
            DemonLordStates.clear(player.getUUID());
            context.getLevel().getServer().getPlayerList().remove(player);
            player.discard();
            channel.finishAndReleaseAll();
        }
    }

    @GameTest
    public void altarDamageUsesSharedDefenseStatisticsAndKillAttribution(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        UUID owner = player.getUUID();
        PlayerLane lane = testLane(context, owner);
        prepareFloor(context);
        DemonLordSkillTower altar = altar(context, owner, DemonLordSkill.WAVE_OF_MALICE, 1, 3, 3);
        ArrayList<SpawnedTarget> targets = new ArrayList<>();
        try {
            lane.addTower(altar);
            DemonLordState state = DemonLordStates.getOrCreate(owner);
            state.setLaneId(1);
            state.enterCombat();
            SpawnedTarget armored = spawnTarget(context, lane, new BlockPos(5, 2, 5), 100.0, 100.0);
            SpawnedTarget magic = spawnTarget(context, lane, new BlockPos(6, 2, 5), 100.0, 100.0);
            targets.add(armored);
            targets.add(magic);

            Tower.DamageResult physical = DemonLordService.dealDamage(
                    player, lane, altar, armored.entity(), 50.0, DamageType.PHYSICAL);
            Tower.DamageResult magical = DemonLordService.dealDamage(
                    player, lane, altar, magic.entity(), 50.0, DamageType.MAGIC);

            requireClose(25.0, physical.dealtDamage(), "Physical damage must respect armor.");
            requireClose(50.0, magical.dealtDamage(), "Magic damage must ignore armor when resistance is zero.");
            requireClose(25.0, state.roundPhysicalDamageDealt(), "Physical damage must be recorded on the demon lord once.");
            requireClose(50.0, state.roundMagicDamageDealt(), "Magic damage must be recorded on the demon lord once.");
            requireClose(0.0, altar.roundPhysicalDamageDealt(), "The altar must not duplicate the demon lord's physical statistics.");
            requireClose(0.0, altar.roundMagicDamageDealt(), "The altar must not duplicate the demon lord's magic statistics.");

            DemonLordService.dealDamage(player, lane, altar, magic.entity(), 1_000.0, DamageType.TRUE);
            require(!magic.runtime().isAlive(), "True damage must finish the target.");
            require(state.roundMetrics().killCount() == 1, "The demon lord must record the skill kill once.");
            require(owner.equals(magic.runtime().lastHitPlayerId().orElse(null))
                            && magic.runtime().lastHitSourceKind() == KillSourceKind.TOWER,
                    "Demon lord skill kills must stay attributed to the altar owner.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord damage GameTest failed: " + failure.getMessage()));
        } finally {
            targets.forEach(target -> target.entity().discard());
            lane.clearTowers();
            DemonLordStates.clear(owner);
            player.discard();
        }
    }

    /**
     * 스킬은 레인에 짓지 않습니다. 배정한 슬롯마다 보이지 않는 운반체가 떠서 공용 연출·범위 경로의
     * 출처가 되고, 레인의 타워 목록·칸·타워 수에는 끼지 않습니다.
     */
    @GameTest
    public void slotCarriersFollowTheLoadoutWithoutJoiningTheLane(GameTestHelper context) {
        UUID owner = stableUuid("demon-lord-carrier-owner");
        PlayerLane lane = testLane(context, owner);
        prepareFloor(context);
        try {
            DemonLordState state = DemonLordStates.getOrCreate(owner);
            DemonLordSkill[] skills = DemonLordSkill.values();
            DemonLordBinding[] bindings = DemonLordBinding.values();
            for (int i = 0; i < bindings.length; i++) {
                require(state.loadout().assign(bindings[i], skills[i], 0), "Every key slot must accept a skill.");
            }
            DemonLordService.syncCarriers(lane, state);

            List<DemonLordSkillTower> carriers = DemonLordService.orderedAltars(lane, owner);
            require(carriers.size() == bindings.length, "One carrier per filled slot.");
            require(lane.towers().isEmpty(), "Carriers must not join the lane's tower list.");
            for (int i = 0; i < bindings.length; i++) {
                DemonLordSkillTower carrier = carriers.get(i);
                require(carrier.skill() == skills[i] && carrier.binding() == bindings[i],
                        "Carriers must follow slot order, not purchase order.");
                var entity = carrier.entity(lane);
                require(entity != null, carrier.skill() + " must have a hidden entity to act as the effect source.");
                require(entity.isNoGravity() && !entity.isCustomNameVisible(),
                        "The carrier entity must hover without a nameplate.");
            }

            DemonLordSkillTower before = carriers.get(1);
            require(state.loadout().upgrade(DemonLordBinding.SLOT_2, 0), "The second slot must upgrade.");
            DemonLordService.syncCarriers(lane, state);
            DemonLordSkillTower upgraded = DemonLordService.orderedAltars(lane, owner).get(1);
            require(upgraded != before && upgraded.tier() == 2 && upgraded.binding() == DemonLordBinding.SLOT_2,
                    "Upgrading must swap in the next tier on the same key.");
            require(before.entity(lane) == null, "The replaced carrier's entity must be discarded.");

            state.loadout().remove(DemonLordBinding.SLOT_1);
            DemonLordService.syncCarriers(lane, state);
            require(DemonLordService.orderedAltars(lane, owner).size() == bindings.length - 1,
                    "Removing a skill must drop its carrier.");

            // 모든 스킬이 디스플레이 엔티티 연출을 띄워야 합니다. 슬롯은 일곱 개라 하나씩 돌려 봅니다.
            TowerVfxService.resetStats();
            for (DemonLordBinding binding : bindings) {
                state.loadout().remove(binding);
            }
            int activeBefore = kim.biryeong.semiontd.vfx.DisplayEffect.activeCount();
            for (DemonLordSkill skill : skills) {
                state.loadout().remove(DemonLordBinding.SLOT_1);
                state.loadout().assign(DemonLordBinding.SLOT_1, skill, 0);
                DemonLordService.syncCarriers(lane, state);
                DemonLordSkillTower carrier = DemonLordService.orderedAltars(lane, owner).getFirst();
                require(DemonLordVfx.showDebug(carrier, lane, carrier.entity(lane).position()),
                        skill + " must spawn its display-entity effect.");
            }
            require(kim.biryeong.semiontd.vfx.DisplayEffect.activeCount() - activeBefore == skills.length,
                    "Every skill must be a live display effect: "
                            + (kim.biryeong.semiontd.vfx.DisplayEffect.activeCount() - activeBefore));
            require(!TowerVfxService.statsSummary().contains("queued="),
                    "Demon lord skills must no longer spray the shared area particles: "
                            + TowerVfxService.statsSummary());
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord carrier GameTest failed: " + failure.getMessage()));
        } finally {
            DemonLordService.clearPlayerState(owner);
            TowerVfxService.resetStats();
        }
    }

    /** 키 슬롯에 산 스킬이 그 키로 시전됩니다. 레인에 제단이 하나도 없어도 됩니다. */
    @GameTest
    public void slotBoundSkillsCastThroughTheirKey(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        try {
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            require(state.loadout().assign(DemonLordBinding.DROP, DemonLordSkill.DEMON_BARRIER, 0),
                    "The barrier must fit into the Q slot.");
            DemonLordService.syncCarriers(lane, state);
            state.enterCombat();
            long now = context.getLevel().getGameTime();

            require(!DemonLordService.tryCast(player, lane, state, DemonLordBinding.SLOT_1, now),
                    "An empty key must not swallow the input.");
            require(DemonLordService.tryCast(player, lane, state, DemonLordBinding.DROP, now),
                    "The Q key must cast the skill bought into it.");
            require(state.shield() > 0.0, "Demon barrier must grant its shield through the carrier.");
            require(!state.isSkillReady(DemonLordSkill.DEMON_BARRIER, now), "Casting must start the cooldown.");
            require(lane.towers().isEmpty(), "Casting must not need a tower in the lane.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord slot cast GameTest failed: " + failure.getMessage()));
        } finally {
            DemonLordService.clearPlayerState(player.getUUID());
            player.discard();
        }
    }

    @GameTest
    public void demonLordStaysInOwnLaneThenMovesToFinalDefense(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        try {
            SemionPlayer semionPlayer = demonLordPlayer(player);
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.enterCombat();
            state.consumePendingSpawn();

            BlockBounds laneArea = lane.laneLayout().laneArea();
            player.teleportTo(laneArea.max().getX() + 4.0, player.getY(), laneArea.max().getZ() + 4.0);
            DemonLordService.tick(lane, Map.of(player.getUUID(), semionPlayer));
            require(player.getX() >= laneArea.min().getX() && player.getX() < laneArea.max().getX() + 1.0,
                    "Before clearing, the demon lord must be returned to their own lane.");

            lane.disableMonsters();
            DemonLordService.tick(lane, Map.of(player.getUUID(), semionPlayer));
            require(state.centralDefense(), "Clearing the lane must switch the demon lord to final defense.");
            require(lane.laneLayout().isInsideFinalDefenseTowerArea(player.position()),
                    "After clearing, the demon lord must move into the final-defense area.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord combat-area GameTest failed: " + failure.getMessage()));
        } finally {
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    @GameTest
    public void demonLordBlocksOtherLanesUntilFinalDefenseAndReleasesAggro(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        DemonLordSkillTower altar = altar(context, player.getUUID(), DemonLordSkill.WAVE_OF_MALICE, 1, 3, 3);
        ArrayList<SpawnedTarget> targets = new ArrayList<>();
        try {
            lane.addTower(altar);
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            state.enterCombat();
            SpawnedTarget ownLane = spawnTarget(context, lane, new BlockPos(5, 2, 5), 1, 100.0, 0.0);
            SpawnedTarget otherLane = spawnTarget(context, lane, new BlockPos(6, 2, 5), 2, 100.0, 0.0);
            targets.add(ownLane);
            targets.add(otherLane);

            require(DemonLordService.dealDamage(
                            player, lane, altar, ownLane.entity(), 10.0, DamageType.TRUE).dealtDamage() > 0.0,
                    "Before clearing, the demon lord must damage their own lane.");
            require(DemonLordService.dealDamage(
                            player, lane, altar, otherLane.entity(), 10.0, DamageType.TRUE).dealtDamage() == 0.0,
                    "Before clearing, the demon lord must not damage another lane.");

            state.enterCentralDefense();
            otherLane.runtime().enterFinalDefenseCombat();
            require(DemonLordService.dealDamage(
                            player, lane, altar, otherLane.entity(), 10.0, DamageType.TRUE).dealtDamage() > 0.0,
                    "At final defense, the demon lord must damage final-defense monsters.");
            otherLane.runtime().syncLaneProgress(1.0);
            requireClose(10.0, DemonLordService.dealDamage(
                            player, lane, altar, otherLane.entity(), 10.0, DamageType.TRUE).dealtDamage(),
                    "Altar-backed skills must also damage reached-boss monsters during final defense.");

            otherLane.entity().setTarget(player);
            state.leaveCombat();
            new MonsterAttackTargetGoal(otherLane.entity(), 1.1).tick();
            require(otherLane.entity().getTarget() == null,
                    "Monsters must drop a demon lord target after they leave combat.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord targeting GameTest failed: " + failure.getMessage()));
        } finally {
            targets.forEach(target -> target.entity().discard());
            lane.clearTowers();
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    // The final-defense fixture extends 14 blocks beyond the empty structure.
    @GameTest(padding = 16)
    public void demonLordDrawsAggroOnlyInsideDefenseRange(GameTestHelper context) {
        // 26.3 Mob.setTarget rejects creative players, including the vanilla GameTest mock.
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(UUID.randomUUID(), "aggro-test"), false);
        ServerPlayer player = new ServerPlayer(context.getLevel().getServer(), context.getLevel(),
                cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        context.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.ADVENTURE);
        PlayerLane lane = failedLane(context, player.getUUID());
        prepareFloor(context);
        SpawnedTarget target = spawnTarget(context, lane, new BlockPos(3, 2, 3), 2, 100.0, 0.0);
        try {
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            state.enterCombat();
            state.enterCentralDefense();
            target.runtime().syncLaneProgress(1.0);
            require(target.runtime().state() == MonsterState.REACHED_BOSS,
                    "A monster that broke through must enter the reached-boss state.");
            Vec3 center = Vec3.atCenterOf(context.absolutePos(new BlockPos(12, 2, 3)));
            player.teleportTo(center.x, center.y, center.z);

            AcquireLaneDefenseTargetGoal goal = new AcquireLaneDefenseTargetGoal(target.entity());
            require(!goal.canUse(), "A distant final-defense monster must keep following its lane path.");

            Vec3 nearby = Vec3.atCenterOf(context.absolutePos(new BlockPos(10, 2, 3)));
            player.teleportTo(nearby.x, nearby.y, nearby.z);
            require(!target.entity().defenseSearchBox().contains(player.position()),
                    "The other lane's defense box must not hide the cross-lane regression.");
            require(goal.canUse(), "A monster inside defense range must be able to target the demon lord.");
            goal.start();
            require(target.entity().getTarget() == player,
                    "The nearby final-defense monster must acquire the demon lord.");
            requireClose(10.0, DemonLordService.dealDamage(
                            player, lane, null, target.entity(), 10.0, DamageType.TRUE).dealtDamage(),
                    "The demon lord must be able to damage a failed monster from another lane.");
            requireClose(90.0, target.runtime().health(), "Reached-boss damage must reduce runtime health.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Demon lord aggro-range GameTest failed: " + failure.getMessage()));
        } finally {
            target.entity().discard();
            DemonLordStates.clear(player.getUUID());
            context.getLevel().getServer().getPlayerList().remove(player);
            player.discard();
            channel.finishAndReleaseAll();
        }
    }

    @GameTest
    public void gripOfDoomTargetsReachedBossOnlyDuringFinalDefense(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        DemonLordSkillTower altar = altar(context, player.getUUID(), DemonLordSkill.GRIP_OF_DOOM, 1, 3, 3);
        SpawnedTarget target = null;
        try {
            lane.addTower(altar);
            target = spawnTarget(context, lane, new BlockPos(5, 2, 6), 2, 500.0, 0.0);
            target.runtime().syncLaneProgress(1.0);
            require(target.runtime().state() == MonsterState.REACHED_BOSS,
                    "The skill regression must use a reached-boss monster.");
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            state.enterCombat();
            Vec3 start = Vec3.atCenterOf(context.absolutePos(new BlockPos(5, 2, 3)));
            player.teleportTo(start.x, start.y, start.z);
            player.setYRot(0.0F);
            player.setXRot(0.0F);

            DemonLordSkills.cast(player, lane, state, DemonLordSkill.GRIP_OF_DOOM, altar, context.getLevel().getGameTime());
            requireClose(500.0, target.runtime().health(),
                    "The single-target skill must not hit another lane before final defense.");
            state.enterCentralDefense();
            DemonLordSkills.cast(player, lane, state, DemonLordSkill.GRIP_OF_DOOM, altar, context.getLevel().getGameTime());
            require(target.runtime().health() < 500.0,
                    "The single-target skill must acquire a reached-boss monster during final defense.");
            requireClose(500.0 - target.runtime().health(), state.roundMagicDamageDealt(),
                    "The reached-boss skill damage must enter the player statistics once.");
            context.succeed();
        } finally {
            if (target != null) target.entity().discard();
            lane.clearTowers();
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    @GameTest
    public void skyBreakerAppliesSharedStunWithoutChangingLiftOrDuration(GameTestHelper context) {
        TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        DemonLordSkillTower altar = altar(context, player.getUUID(), DemonLordSkill.SKY_BREAKER, 1, 3, 3);
        SpawnedTarget target = null;
        AreaEffectLaneIndex.register(lane);
        try {
            lane.addTower(altar);
            target = spawnTarget(context, lane, new BlockPos(5, 2, 6), 500.0, 0.0);
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.setLaneId(1);
            state.enterCombat();
            Vec3 start = Vec3.atCenterOf(context.absolutePos(new BlockPos(5, 2, 3)));
            player.teleportTo(start.x, start.y, start.z);
            player.setYRot(0.0F);
            player.setXRot(0.0F);

            DemonLordSkills.cast(player, lane, state, DemonLordSkill.SKY_BREAKER, altar, context.getLevel().getGameTime());

            require(target.entity().isStunned(), "Sky Breaker must apply the same stun as electric shock.");
            require(target.entity().activeTimedEffectTicks(TimedEffectType.MONSTER_STUN) == 40,
                    "The first-tier stun must retain its configured 40-tick duration.");
            requireClose(0.8, target.entity().getDeltaMovement().y, "Sky Breaker's forced lift must remain unchanged.");
            requireClose(0.0, target.entity().activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                    "Sky Breaker must not leave a simulated movement debuff.");
            requireClose(0.0, target.entity().activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION),
                    "Sky Breaker must not multiply the next attack cooldown.");
            requireClose(0.0, target.entity().activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION),
                    "Sky Breaker must not implement stun as zero attack damage.");
            context.succeed();
        } finally {
            if (target != null) target.entity().discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    /** 손아귀를 슬롯에 넣으면 처형 임계값 이하의 적만 그 마왕에게 빨갛게 표시되고, 회복하거나 손아귀를 빼면 꺼집니다. */
    @GameTest
    public void gripOfDoomMarksOnlyExecutableMonsters(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        PlayerLane lane = testLane(context, player.getUUID());
        prepareFloor(context);
        try {
            SemionPlayer semionPlayer = demonLordPlayer(player);
            DemonLordState state = DemonLordStates.getOrCreate(player.getUUID());
            state.enterCombat();
            state.consumePendingSpawn();
            require(state.loadout().assign(DemonLordBinding.SLOT_1, DemonLordSkill.GRIP_OF_DOOM, 0), "Grip must be slotted.");
            SpawnedTarget weak = spawnTarget(context, lane, new BlockPos(4, 2, 4), 100.0, 0.0);
            SpawnedTarget healthy = spawnTarget(context, lane, new BlockPos(6, 2, 6), 100.0, 0.0);
            weak.runtime().damage(70.0, kim.biryeong.semiontd.entity.monster.DamageType.TRUE);
            DemonLordService.tick(lane, Map.of(player.getUUID(), semionPlayer));

            DemonLordExecuteMarks.tick(player, lane, state, DemonLordExecuteMarks.INTERVAL_TICKS);
            var marked = DemonLordExecuteMarks.markedFor(player.getUUID());
            require(marked.contains(weak.entity().getId()), "A monster at 30% health must be marked for execution.");
            require(!marked.contains(healthy.entity().getId()), "A healthy monster must not be marked.");

            weak.runtime().heal(60.0);
            DemonLordExecuteMarks.tick(player, lane, state, DemonLordExecuteMarks.INTERVAL_TICKS * 2L);
            require(DemonLordExecuteMarks.markedFor(player.getUUID()).isEmpty(), "Healing past the threshold must clear the mark.");

            weak.runtime().damage(70.0, kim.biryeong.semiontd.entity.monster.DamageType.TRUE);
            DemonLordExecuteMarks.tick(player, lane, state, DemonLordExecuteMarks.INTERVAL_TICKS * 3L);
            require(!DemonLordExecuteMarks.markedFor(player.getUUID()).isEmpty(), "The mark must come back.");
            state.loadout().remove(DemonLordBinding.SLOT_1);
            DemonLordService.tick(lane, Map.of(player.getUUID(), semionPlayer));
            DemonLordExecuteMarks.tick(player, lane, state, DemonLordExecuteMarks.INTERVAL_TICKS * 4L);
            require(DemonLordExecuteMarks.markedFor(player.getUUID()).isEmpty(), "Without the grip nothing is marked.");
            context.succeed();
        } catch (Throwable failure) {
            context.fail(Component.literal("Execute mark GameTest failed: " + failure.getMessage()));
        } finally {
            DemonLordStates.clear(player.getUUID());
            player.discard();
        }
    }

    private static SemionPlayer demonLordPlayer(ServerPlayer player) {
        SemionPlayer semionPlayer = new SemionPlayer(
                player.getUUID(), player.getGameProfile().name(), TeamId.RED, 1,
                new PlayerEconomy(EconomyConfig.defaultConfig()));
        semionPlayer.assignJob(new DemonLordTowerJob());
        return semionPlayer;
    }

    private static DemonLordSkillTower altar(
            GameTestHelper context,
            UUID owner,
            DemonLordSkill skill,
            int tier,
            int x,
            int z
    ) {
        GridPosition position = grid(context, new BlockPos(x, 2, z));
        return new DemonLordSkillTower(
                DemonLordTowers.tower(skill, tier), owner, TeamId.RED, 1, position, position);
    }

    private static SpawnedTarget spawnTarget(
            GameTestHelper context,
            PlayerLane lane,
            BlockPos relative,
            double health,
            double armor
    ) {
        return spawnTarget(context, lane, relative, 1, health, armor);
    }

    private static SpawnedTarget spawnTarget(
            GameTestHelper context,
            PlayerLane lane,
            BlockPos relative,
            int targetLaneId,
            double health,
            double armor
    ) {
        Monster runtime = new Monster(
                "demon-lord-target-" + relative.toShortString(),
                TeamId.RED,
                targetLaneId,
                Optional.empty(),
                Optional.empty(),
                health,
                armor,
                1.0,
                AttackKind.MELEE,
                "minecraft:zombie",
                0L
        );
        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        entity.configureFrom(runtime, lane.laneLayout());
        Vec3 position = Vec3.atCenterOf(context.absolutePos(relative));
        entity.setPos(position.x, position.y, position.z);
        require(context.getLevel().addFreshEntity(entity), "Demon lord test target must spawn.");
        runtime.markMinecraftEntitySpawned(entity.getId(), position.x, position.y, position.z);
        lane.activeMonsters().add(runtime);
        return new SpawnedTarget(runtime, entity);
    }

    private static PlayerLane augmentLane(GameTestHelper context, UUID owner) {
        BlockPos min = context.absolutePos(new BlockPos(0, 1, 0));
        BlockPos max = context.absolutePos(new BlockPos(7, 6, 7));
        LaneRegionLayout layout = new LaneRegionLayout(
                1, Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 2, 2))),
                BlockBounds.of(min, min),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 3)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(6, 2, 6))),
                BlockBounds.of(min, max), List.of(grid(context, new BlockPos(5, 2, 6))), 1);
        return new PlayerLane(TeamId.RED, 1, owner, context.getLevel(), layout);
    }

    private static PlayerLane testLane(GameTestHelper context, UUID owner) {
        BlockPos min = context.absolutePos(new BlockPos(0, 1, 0));
        BlockPos max = context.absolutePos(new BlockPos(16, 6, 16));
        LaneRegionLayout layout = new LaneRegionLayout(
                1,
                Vec3.atCenterOf(context.absolutePos(new BlockPos(2, 2, 2))),
                BlockBounds.of(min, min),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(7, 2, 7)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(13, 2, 13))),
                BlockBounds.of(min, max),
                List.of(grid(context, new BlockPos(10, 2, 10))),
                1
        );
        return new PlayerLane(TeamId.RED, 1, owner, context.getLevel(), layout);
    }

    private static PlayerLane failedLane(GameTestHelper context, UUID owner) {
        BlockPos corner = context.absolutePos(new BlockPos(0, 1, 0));
        LaneRegionLayout layout = new LaneRegionLayout(
                2,
                Vec3.atCenterOf(context.absolutePos(new BlockPos(1, 2, 1))),
                BlockBounds.of(corner, corner),
                List.of(Vec3.atCenterOf(context.absolutePos(new BlockPos(1, 2, 1)))),
                Vec3.atCenterOf(context.absolutePos(new BlockPos(1, 2, 1))),
                BlockBounds.of(corner, corner),
                List.of(grid(context, new BlockPos(1, 2, 1))),
                1
        );
        return new PlayerLane(TeamId.RED, 2, owner, context.getLevel(), layout);
    }

    private static GridPosition grid(GameTestHelper context, BlockPos relative) {
        return GridPosition.from(context.absolutePos(relative));
    }

    private static void prepareFloor(GameTestHelper context) {
        prepareFloor(context, 16);
    }

    private static void prepareFloor(GameTestHelper context, int max) {
        for (int x = 0; x <= max; x++) {
            for (int z = 0; z <= max; z++) {
                BlockPos floor = context.absolutePos(new BlockPos(x, 1, z));
                context.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
                context.getLevel().setBlock(floor.above(), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    private static UUID stableUuid(String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void requireClose(double expected, double actual, String message) {
        if (Math.abs(expected - actual) > 0.001) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private record SpawnedTarget(Monster runtime, SemionMonsterEntity entity) {
    }
}
