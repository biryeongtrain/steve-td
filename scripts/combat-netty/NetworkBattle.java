package local.combat;

import com.google.gson.Gson;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.EconomyService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerRoundMetricsSnapshot;
import kim.biryeong.semiontd.tower.TowerRoundMetricsTracker;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

/** Separate test-only mod for fresh loopback servers, never part of the Semion TD JAR. */
public final class NetworkBattle implements ModInitializer {
    private static final int ROUND = 25;
    private static final int LANES = 8;
    private static final int DURATION = Integer.getInteger("semion.qa.ticks", 240);
    private static final String TEMPLATE = "overworld_assault";
    private static final List<List<String>> BOARDS = List.of(
            List.of("t3_golem_tower", "t3_golem_tower", "villager_splash_t3",
                    "villager_splash_t3", "villager_splash_t3", "t2_allay_tower"),
            List.of("t3_pig_tower", "t3_pig_tower", "t3_pig_tower",
                    "t3_wolf_dps_tower", "t3_wolf_dps_tower", "t3_wolf_dps_tower"));
    private static final Path REQUEST = Path.of("netqa.request");
    private final Map<UUID, SemionPlayer> owners = new LinkedHashMap<>();
    private final List<TowerRoundMetricsTracker> trackers = new ArrayList<>();
    private final List<PlayerLane> lanes = new ArrayList<>();
    private final Set<UUID> monsters = new HashSet<>();
    private final ByteBuffer vitals = ByteBuffer.allocate(1 << 18);
    private String healthHash;
    private final ByteBuffer movement = ByteBuffer.allocate(1 << 18);
    private String motionHash;
    private final List<Sample> ticks = new ArrayList<>();
    private final EconomyService economy = new EconomyService(EconomyConfig.defaultConfig());
    private final MonsterScalingConfig scaling = MonsterScalingConfig.defaultConfig();
    private final com.sun.management.OperatingSystemMXBean os =
            (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    private final AugmentConfig augments;
    private NetMeter.Sampler sampler;
    private CombatRuntime.Metrics before;
    private int observers;
    private boolean initialized;
    private boolean failed;
    private int phase;
    private long begin;
    private long cpu;
    private long laneNs;
    private long entered;
    private long frameNs;
    private long beginMs;
    private String fingerprint;
    private final ByteBuffer frame = ByteBuffer.allocate(1 << 18);
    private long setupNs;
    private int highWater;

    public NetworkBattle() {
        var defaults = AugmentConfig.defaults();
        augments = new AugmentConfig(true, true, defaults.rarityWeights(), defaults.parameters(), defaults.disabledIds());
    }

    private record Sample(int tick, long wallNs, long laneNs, int alive, int minTracked, int maxTracked, String state, String healthHash, String motionHash) {}
    private record Report(String mode, boolean rechecked, int observers, int lanes, int round, int towers, long setupNs,
                          long start, long end, long startMs, long endMs, long cpuNs, long calls, long nativeNs, int spawned, int peakAlive,
                          double damage, double groupedDamage, int kills, List<TowerRoundMetricsSnapshot> towerResults,
                          List<Sample> ticks, List<NetMeter.Sample> wire) {}

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("semion.qa.local")) throw new IllegalStateException("This mod is for local tests only");
        ServerTickEvents.START_SERVER_TICK.register(server -> entered = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (failed) return;
            try {
                tick(server);
            } catch (Throwable failure) {
                failed = true;
                if (sampler != null) sampler.close();
                System.err.println("NETQA_FAILURE " + failure);
                failure.printStackTrace();
            }
        });
    }

    private void tick(MinecraftServer server) throws Exception {
        if (observers == 0) {
            if (!Files.isRegularFile(REQUEST)) return;
            int count = Integer.parseInt(Files.readString(REQUEST).strip());
            if (!server.isDedicatedServer() || !"127.0.0.1".equals(server.getLocalIp())
                    || count < 1 || count > 8 || DURATION < 60 || DURATION > 1800) {
                throw new IllegalStateException("Invalid isolated test setup");
            }
            var viewers = server.getPlayerList().getPlayers();
            if (viewers.size() != count) return;
            Files.delete(REQUEST);
            sampler = new NetMeter.Sampler(viewers);
            observers = count;
            if (!initialized) prepare(server);
            for (var player : viewers) {
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(server.overworld(), 8, 110, 0, Set.of(), 0, 45, false);
            }
            phase = -80;
            return;
        }
        var viewers = server.getPlayerList().getPlayers();
        if (viewers.size() != observers) throw new IllegalStateException("Observer disconnected");
        if (++phase < 0) return;
        if (phase == 0) {
            beginMs = System.currentTimeMillis();
            begin = System.nanoTime();
            cpu = os.getProcessCpuTime();
            before = CombatRuntime.metrics();
            setup(server);
            setupNs = System.nanoTime() - begin;
            return;
        }

        // The vanilla tick timer can close before Fabric ends this callback. Include the lane work.
        if (phase > 1) {
            int min = Integer.MAX_VALUE;
            int max = 0;
            for (var player : viewers) {
                if (player.level() != server.overworld()) throw new IllegalStateException("Viewer left arena");
                int[] tracked = {0};
                player.level().getChunkSource().chunkMap.forEachEntityTrackedBy(player, entity -> {
                    if (entity instanceof SemionTowerEntity || entity instanceof SemionMonsterEntity) tracked[0]++;
                });
                min = Math.min(min, tracked[0]);
                max = Math.max(max, tracked[0]);
            }
            int alive = lanes.stream().mapToInt(l -> l.activeMonsters().size()).sum();
            highWater = Math.max(highWater, alive);
            ticks.add(new Sample(phase - 1, frameNs, laneNs, alive, min, max, fingerprint, healthHash, motionHash));
        }
        if (phase > DURATION) {
            finish();
            return;
        }
        long start = System.nanoTime();
        for (var lane : lanes) {
            if (!lane.clearedThisRound()) lane.tick(server, economy, owners, scaling, phase);
            for (var monster : lane.activeMonsters()) monsters.add(monster.logicalId());
        }
        long done = System.nanoTime();
        laneNs = done - start;
        frameNs = done - entered;
        fingerprint = fingerprint();
    }

    // Preserve lane and spawn order, without incorporating random session or entity UUIDs.
    private String fingerprint() throws java.security.NoSuchAlgorithmException {
        frame.clear();
        vitals.clear();
        movement.clear();
        for (var lane : lanes) {
            frame.putInt(lane.leakedCountThisRound()).putInt(lane.towers().size());
            vitals.putInt(lane.leakedCountThisRound()).putInt(lane.towers().size());
            for (var tower : lane.towers()) {
                vitals.putDouble(tower.health()).putDouble(tower.currentMaxHealth());
                frame.putDouble(tower.health()).putDouble(tower.currentMaxHealth())
                        .putInt(tower.cooldownTicksRemaining());
            }
            frame.putInt(lane.activeMonsters().size());
            vitals.putInt(lane.activeMonsters().size());
            for (var enemy : lane.activeMonsters()) {
                // Measured after the frame timer. Entity IDs are fixed by SeedMixin, including their AI phase.
                movement.putInt(enemy.minecraftEntityId());
                if (lane.arenaWorld().getEntity(enemy.minecraftEntityId()) instanceof SemionMonsterEntity mob) {
                    Vec3 pos = mob.position();
                    Vec3 delta = mob.getDeltaMovement();
                    movement.put((byte) 1).putDouble(pos.x).putDouble(pos.y).putDouble(pos.z)
                            .putDouble(delta.x).putDouble(delta.y).putDouble(delta.z)
                            .putInt(mob.getTarget() == null ? -1 : mob.getTarget().getId())
                            .putInt(mob.animationState().ordinal()).put((byte) (mob.hasPendingHit() ? 1 : 0));
                } else {
                    movement.put((byte) 0);
                }
                vitals.putDouble(enemy.health()).putDouble(enemy.maxHealth());
                frame.putDouble(enemy.health()).putDouble(enemy.maxHealth()).putDouble(enemy.laneProgress());
            }
        }
        var digest = MessageDigest.getInstance("SHA-256");
        digest.update(movement.flip());
        motionHash = HexFormat.of().formatHex(digest.digest());
        digest.update(vitals.flip());
        healthHash = HexFormat.of().formatHex(digest.digest());
        digest.update(frame.flip());
        return HexFormat.of().formatHex(digest.digest());
    }

    private static BlockPos base(int index) {
        return new BlockPos((index % 4) * 22 - 36, 96, (index / 4) * 36 - 34);
    }

    private void prepare(MinecraftServer server) {
        var level = server.overworld();
        for (int id = 0; id < LANES; id++) {
            BlockPos pos = base(id);
            for (int x = pos.getX() >> 4; x <= (pos.getX() + 17) >> 4; x++) {
                for (int z = pos.getZ() >> 4; z <= (pos.getZ() + 31) >> 4; z++) {
                    level.setChunkForced(x, z, true);
                    level.getChunk(x, z);
                }
            }
            for (int x = 0; x < 18; x++) {
                for (int z = 0; z < 32; z++) {
                    var block = pos.offset(x, 0, z);
                    if (!level.getBlockState(block).isAir()) throw new IllegalStateException("Arena is occupied");
                    level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
                }
            }
        }
        // The lane layout has a 4-block gap. Keep knockback inside the same arena.
        for (int id = 0; id < LANES; id++) {
            BlockPos pos = base(id);
            for (int x = -1; x <= 18; x++) {
                for (int z = -1; z <= 32; z++) {
                    if (x >= 0 && x < 18 && z >= 0 && z < 32) continue;
                    for (int y = 0; y <= 4; y++) {
                        var block = pos.offset(x, y, z);
                        if (!level.getBlockState(block).isAir()) throw new IllegalStateException("Occupied lane edge");
                        level.setBlockAndUpdate(block, Blocks.BARRIER.defaultBlockState());
                    }
                }
            }
        }
        initialized = true;
    }

    private void setup(MinecraftServer server) {
        var wave = WaveConfig.defaultConfig().withSeason3Stages(true, true, Set.of(TEMPLATE))
                .candidatesForRound(ROUND).stream().filter(w -> TEMPLATE.equals(w.templateId())).findFirst().orElseThrow();
        for (int i = 0; i < LANES; i++) {
            TeamId team = TeamId.values()[i / 5];
            int id = i % 5 + 1;
            UUID owner = UUID.nameUUIDFromBytes(("semion-net-" + i).getBytes(StandardCharsets.UTF_8));
            var player = new SemionPlayer(owner, "net-" + i, team, id, new PlayerEconomy(EconomyConfig.defaultConfig()));
            player.assignJob(JobRegistry.find(Identifier.parse(i % 2 == 0
                    ? "semion-td:villager_towers" : "semion-td:animal_towers")).orElseThrow());
            owners.put(owner, player);
            var pos = base(i);
            PlayerLane lane = new PlayerLane(team, id, owner, server.overworld(), layout(pos, id));
            lanes.add(lane);
            AreaEffectLaneIndex.register(lane);
            var board = BOARDS.get(i % 2);
            for (int slot = 0; slot < board.size(); slot++) {
                GridPosition grid = new GridPosition(pos.getX() + 6 + (slot % 3) * 3, pos.getY(), pos.getZ() + 12 + (slot / 3) * 3);
                lane.addTower(ProductionTowerCatalog.find(board.get(slot)).orElseThrow().create(owner, team, id, grid));
            }
            lane.assignAugmentSnapshot(snapshot(augments, Group.values()[i / 2], lane.towers().getFirst().logicalId(), ROUND));
            lane.markWaveStarted(ROUND);
            for (var tower : lane.towers()) trackers.add(tower.roundMetricsTracker());
            String key = "lane_" + id;
            lane.enqueueWave(wave.entriesForLane(key), wave.spawnMode(), wave.spawnIntervalTicks(),
                    wave.rewardBudgetForLane(key), wave.templateId());
        }
    }

    private void finish() throws IOException {
        long end = System.nanoTime();
        long elapsedCpu = os.getProcessCpuTime() - cpu;
        sampler.close();
        var after = CombatRuntime.metrics();
        // Keep individual metrics for removed towers as well as the lane's per-type totals.
        var results = trackers.stream().map(TowerRoundMetricsTracker::snapshot).toList();
        double damage = results.stream().mapToDouble(TowerRoundMetricsSnapshot::damageDealt).sum();
        double groupedDamage = lanes.stream().flatMap(l -> l.roundTowerMetrics().stream())
                .mapToDouble(t -> t.physicalDamageDealt() + t.magicDamageDealt()).sum();
        int kills = owners.values().stream().mapToInt(p -> (int) p.matchStats().monsterKills()).sum();
        if (!before.mode().equals(after.mode()) || damage <= 0 || monsters.isEmpty()) {
            throw new IllegalStateException("Lost engine or no measured combat");
        }
        var report = new Report(after.mode(), !after.mode().equals("native") || Boolean.getBoolean("semion.combat.verifyDirect"), observers, LANES,
                ROUND, LANES * 6, setupNs, begin, end, beginMs, System.currentTimeMillis(), elapsedCpu, after.calls() - before.calls(),
                after.nativeNanos() - before.nativeNanos(), monsters.size(), highWater, damage, groupedDamage, kills,
                results, ticks, sampler.samples(begin, end));
        Files.writeString(Path.of("netqa.tmp"), new Gson().toJson(report));
        for (var lane : lanes) {
            lane.disableMonsters();
            lane.clearTowers();
            lane.clearRoundMonsterMetrics();
            AreaEffectLaneIndex.unregister(lane);
        }
        ticks.clear();
        trackers.clear();
        monsters.clear();
        lanes.clear();
        owners.clear();
        highWater = 0;
        Files.move(Path.of("netqa.tmp"), Path.of("netqa-" + observers + ".json"), StandardCopyOption.ATOMIC_MOVE);
        observers = 0;
    }

    private enum Group { NONE, ATTACK, DEFENSE, INCOME }

    private static LaneRegionLayout layout(BlockPos base, int laneId) {
        Vec3 spawn = Vec3.atBottomCenterOf(base.offset(9, 1, 2));
        Vec3 boss = Vec3.atBottomCenterOf(base.offset(9, 1, 30));
        return new LaneRegionLayout(laneId, spawn,
                BlockBounds.of(base.offset(7, 1, 1), base.offset(11, 1, 2)),
                List.of(Vec3.atBottomCenterOf(base.offset(9, 1, 14))), boss,
                BlockBounds.of(base.offset(0, 1, 0), base.offset(17, 6, 31)),
                List.of(new GridPosition(base.getX() + 9, base.getY(), base.getZ() + 25)));
    }

    private static AugmentSnapshot snapshot(AugmentConfig config, Group group, UUID coverTarget, int round) {
        List<PlayerAugmentState.Selection> selections = new ArrayList<>(switch (group) {
            case NONE -> List.of();
            case ATTACK -> List.of(selection(5, AugmentRarity.SILVER, "finishing_fire_1", AugmentChoice.none()),
                    selection(15, AugmentRarity.GOLD, "winning_barrage", AugmentChoice.none()));
            case DEFENSE -> List.of(selection(5, AugmentRarity.SILVER, "triangle_formation", AugmentChoice.none()),
                    selection(15, AugmentRarity.GOLD, "biased_armor", new AugmentChoice(null, null, "PHYSICAL")));
            case INCOME -> List.of(selection(5, AugmentRarity.SILVER, "additional_payload", AugmentChoice.none()),
                    selection(15, AugmentRarity.GOLD, "support_performance", AugmentChoice.none()));
        });
        if (round >= 25) {
            switch (group) {
                case ATTACK -> selections.add(selection(25, AugmentRarity.PRISMATIC, "one_man_show", new AugmentChoice(coverTarget, null, null)));
                case DEFENSE -> selections.add(selection(25, AugmentRarity.PRISMATIC, "tactical_designation_3", new AugmentChoice(coverTarget, null, "COVER")));
                case INCOME -> selections.add(selection(25, AugmentRarity.PRISMATIC, "wartime_economy", AugmentChoice.none()));
                case NONE -> { }
            }
        }
        return new AugmentSnapshot(config, selections);
    }

    private static PlayerAugmentState.Selection selection(int round, AugmentRarity rarity, String id, AugmentChoice choice) {
        return new PlayerAugmentState.Selection(round, rarity, "semiontd:" + id,
                PlayerAugmentState.Outcome.SELECTED, null, choice);
    }
}
