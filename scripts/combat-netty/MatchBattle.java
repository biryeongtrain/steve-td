package local.combat;

import com.google.gson.Gson;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.RoundWaveConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.game.AssignedParticipant;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.MatchMode;
import kim.biryeong.semiontd.game.MatchParticipantResult;
import kim.biryeong.semiontd.game.ParticipantSelectionPlan;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.RoundPhase;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.SemionGameManager;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TeamMatchResult;
import kim.biryeong.semiontd.game.TowerPlacementResult;
import kim.biryeong.semiontd.game.TowerRoundMetricsSnapshot;
import kim.biryeong.semiontd.game.TowerUpgradeResult;
import kim.biryeong.semiontd.map.ArenaLayout;
import kim.biryeong.semiontd.map.GameArena;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.map.TeamArena;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerClock;
import kim.biryeong.semiontd.tower.ProductionTowerService;
import kim.biryeong.semiontd.trait.BuiltInTraits;
import kim.biryeong.semiontd.trait.TraitLoadout;
import kim.biryeong.semiontd.trait.TraitSelectionSnapshot;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

/** Test mod only. Drive a real match on the dedicated server's tick thread, through the public game API. */
public final class MatchBattle implements ModInitializer {
    private static final Path REQUEST = Path.of("match.request");
    private static final Gson JSON = new Gson();
    static final Map<String, List<TowerRoundMetricsSnapshot>> METRICS = new TreeMap<>();

    public static void recordMetrics(TeamId team, int round, List<TowerRoundMetricsSnapshot> snapshots) {
        String key = "catalog".equals(System.getProperty("semion.qa.match"))
                ? Integer.toString(METRICS.size()) : team.name() + "/" + round;
        if (METRICS.putIfAbsent(key, snapshots) != null) throw new IllegalStateException("Duplicate metrics " + key);
    }

    private static final int TIMEOUT = 90_000;
    private static final long SEED = 263;
    private final String scenario = System.getProperty("semion.qa.match");
    private final boolean invasion = "invasion".equals(scenario);
    private final List<AssignedParticipant> players = invasion ? Invasion.PLAYERS : List.of(
            new AssignedParticipant(new UUID(SEED, 1), "MatchQA1", TeamId.RED, 1),
            new AssignedParticipant(new UUID(SEED, 2), "MatchQA2", TeamId.BLUE, 1));
    private final List<Action> actions = new ArrayList<>();
    private GameArena arena;
    private SemionGame game;
    private BufferedWriter trace;
    private boolean done;
    private int resultWait;
    private String victory;

    record Action(long tick, TeamId team, String command, String response) {}
    private record Result(String scenario, long seed, long augmentSeed, MatchMode mode, int round, long ticks,
                          List<Action> actions, Set<TeamId> winners, List<TeamMatchResult> teams,
                          List<MatchParticipantResult> participants) {}

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("semion.qa.local") || !Boolean.getBoolean("semion.qa.seeded")
                || !Set.of("standard", "milestones", "invasion").contains(scenario)) {
            throw new IllegalStateException("Requires a seeded, isolated match");
        }
        if (invasion) ServerTickEvents.START_SERVER_TICK.register(server -> {
            if (game != null && !done) Invasion.stationaryInputs(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (done) return;
            try {
                tick(server);
            } catch (Throwable failure) {
                done = true;
                System.err.println("NETQA_FAILURE " + failure);
                failure.printStackTrace();
                if (trace != null) {
                    try {
                        trace.close();
                    } catch (IOException ex) {
                        ex.printStackTrace();
                    }
                }
            }
        });
    }

    private void tick(MinecraftServer server) throws Exception {
        if (game == null) {
            if (arena == null) {
                if (!Files.deleteIfExists(REQUEST)) return;
                if (!server.isDedicatedServer() || !"127.0.0.1".equals(server.getLocalIp()) || server.getPlayerCount() != (invasion ? 2 : 0)) {
                    throw new IllegalStateException("Unexpected players or non-loopback server");
                }
                arena = prepare(server.overworld());
                return;
            }
            // Loading the terrain is synchronous, but enabling mob AI on forced chunks is asynchronous.
            if (server.getTickCount() % 20 != 0 || !ready(server.overworld())) return;
            start(server);
            server.tickRateManager().requestGameToSprint(TIMEOUT + 100);
        } else if (game.phase() == RoundPhase.ENDED) {
            // The game manager decrements its delay and reads the result on the following tick.
            if (invasion) Invasion.requirePlayers(server);
            if (resultWait++ < SemionGameManager.MATCH_RESULT_DELAY_TICKS) return;
            done = true;
            Files.writeString(Path.of("settlement.json"), capture());
            Files.writeString(Path.of("individual.json"), JSON.toJson(METRICS));
            Files.writeString(Path.of("delay.txt"), Integer.toString(resultWait));
            game.close();
            server.tickRateManager().stopSprinting();
            Files.writeString(Path.of("match.tmp"), victory);
            Files.move(Path.of("match.tmp"), Path.of("match.json"), StandardCopyOption.ATOMIC_MOVE);
            return;
        } else {
            if (game.currentTick() >= TIMEOUT) throw new IllegalStateException("Game stalled at " + game.currentRound());
            if (invasion) Invasion.requirePlayers(server);
            game.tick(server);
            if (invasion && game.phase() == RoundPhase.LANE_WAVE) Invasion.cast(game, server, actions);
        }
        if (game.phaseTicks() == 0 || game.phase() == RoundPhase.ENDED) {
            System.out.println("MATCH_QA " + game.currentTick() + " " + game.currentRound() + " " + game.phase());
        }
        if (game.phase() == RoundPhase.PREPARE_AND_SUMMON && game.phaseTicks() == 25) {
            for (var participant : players) purchase(participant);
        }
        trace.write(JSON.toJson(List.of(game.currentTick(), game.currentRound(), game.phase(), game.phaseTicks(),
                snapshot(players.getFirst()), snapshot(players.getLast()))));
        trace.newLine();
        if (game.phase() == RoundPhase.ENDED) {
            trace.close();
            victory = capture();
        }
    }

    private String capture() {
        var result = game.matchResult().orElseThrow();
        return JSON.toJson(new Result(scenario, SEED, game.augmentSeed(), result.matchMode(), result.finalRound(),
                game.currentTick(), actions, result.winningTeams(), result.teamResults(), result.participants()));
    }

    private GameArena prepare(ServerLevel level) {
        // Match GameArenaLoader. Natural night spawns can physically push attackers in a flat test world.
        var rules = level.getGameRules();
        rules.set(GameRules.ADVANCE_TIME, false, level.getServer());
        rules.set(GameRules.ADVANCE_WEATHER, false, level.getServer());
        rules.set(GameRules.SPAWN_MOBS, false, level.getServer());
        rules.set(GameRules.MOB_GRIEFING, false, level.getServer());
        var arenas = new EnumMap<TeamId, TeamArena>(TeamId.class);
        for (var participant : players) {
            TeamId team = participant.teamId();
            arenas.put(team, new TeamArena(team, () -> {}, level, layout(level, base(team))));
        }
        return new GameArena(arenas);
    }

    private boolean ready(ServerLevel level) {
        for (var participant : players) {
            BlockPos pos = base(participant.teamId());
            for (int x = 0; x < 18; x += 16) {
                for (int z = 0; z < 32; z += 16) {
                    if (!level.isPositionEntityTicking(pos.offset(x, 1, z))) return false;
                }
            }
        }
        return true;
    }

    private void start(MinecraftServer server) throws Exception {
        if (invasion) Invasion.seedPlayers(server);
        game = new SemionGame(EconomyConfig.defaultConfig(), waves(), arena);
        // Seed the game's existing RNG before its first draw. Keep all production draws and timings intact.
        var field = SemionGame.class.getDeclaredField("random");
        field.setAccessible(true);
        ((Random) field.get(game)).setSeed(SEED);
        var defaults = AugmentConfig.defaults();
        game.configureAugments(new AugmentConfig(true, true, defaults.rarityWeights(), defaults.parameters(), defaults.disabledIds()));
        UUID red = players.getFirst().uuid();
        UUID blue = players.getLast().uuid();
        if (!game.selectJob(red, Identifier.parse(invasion ? "semion-td:undead_towers" : "semion-td:animal_towers"))
                || !game.selectJob(blue, Identifier.parse(invasion ? "semion-td:demon_lord_towers" : "semion-td:villager_towers"))) {
            throw new IllegalStateException("Job selection failed");
        }
        var traits = new TraitSelectionSnapshot(Map.of(
                red, new TraitLoadout(BuiltInTraits.OPENING_SALVO_ID, BuiltInTraits.FORTITUDE_ID),
                blue, new TraitLoadout(BuiltInTraits.CLEAN_LANE_BONUS_ID, BuiltInTraits.RUTHLESS_ID)));
        var plan = new ParticipantSelectionPlan(MatchMode.NORMAL, players, Set.of(), 2);
        if (!game.start(server, plan, traits)) throw new IllegalStateException("Match did not start");
        trace = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(
                Files.newOutputStream(Path.of("match.jsonl.gz"))), StandardCharsets.UTF_8));
    }

    private WaveConfig waves() {
        WaveConfig defaults = WaveConfig.defaultConfig();
        if (!"milestones".equals(scenario)) return defaults;
        // Keep both players alive until all three selections. Use real stronger waves for the finish.
        List<RoundWaveConfig> rounds = new ArrayList<>();
        for (int round = 1; round <= 25; round++) {
            var template = defaults.configForRound(Math.min(round, 3)).orElseThrow();
            rounds.add(new RoundWaveConfig(round, template.spawnMode(), template.spawnIntervalTicks(),
                    template.lanes(), template.templateId(), template.mineralRewardBudget()));
        }
        return new WaveConfig(rounds, 26, defaults.configForRound(30).orElseThrow());
    }

    private static BlockPos base(TeamId team) {
        return new BlockPos(team == TeamId.RED ? 0 : 128, 96, 0);
    }

    static ArenaLayout layout(ServerLevel level, BlockPos base) {
        for (int x = (base.getX() - 1) >> 4; x <= (base.getX() + 18) >> 4; x++) {
            for (int z = (base.getZ() - 1) >> 4; z <= (base.getZ() + 32) >> 4; z++) {
                level.setChunkForced(x, z, true);
                level.getChunk(x, z);
            }
        }
        for (int x = -1; x <= 18; x++) {
            for (int z = -1; z <= 32; z++) {
                boolean edge = x < 0 || x == 18 || z < 0 || z == 32;
                var floor = base.offset(x, 0, z);
                for (int y = 0; y <= (edge ? 4 : 0); y++) {
                    var block = floor.above(y);
                    if (!level.getBlockState(block).isAir()) throw new IllegalStateException("Arena is occupied");
                    level.setBlockAndUpdate(block, (edge ? Blocks.BARRIER : Blocks.STONE).defaultBlockState());
                }
            }
        }
        Vec3 boss = Vec3.atBottomCenterOf(base.offset(9, 1, 30));
        var slots = new ArrayList<GridPosition>();
        for (int z = 26; z >= 22; z -= 2) {
            for (int x : new int[]{9, 6, 12, 3, 15}) slots.add(GridPosition.from(base.offset(x, 0, z)));
        }
        var lane = new LaneRegionLayout(1, Vec3.atBottomCenterOf(base.offset(9, 1, 1)),
                BlockBounds.of(base.offset(7, 1, 1), base.offset(11, 1, 2)),
                List.of(Vec3.atBottomCenterOf(base.offset(9, 1, 14))), boss,
                BlockBounds.of(base.offset(0, 1, 0), base.offset(17, 6, 31)), slots);
        return new ArenaLayout(lane.spawn(), boss, Map.of(1, lane));
    }

    private void purchase(AssignedParticipant participant) {
        UUID id = participant.uuid();
        TeamId team = participant.teamId();
        var lane = game.playerLane(id).orElseThrow();
        if (invasion && team == TeamId.BLUE) {
            Invasion.purchase(game, lane, base(team), actions);
            return;
        }
        var starters = invasion ? Invasion.UNDEAD : team == TeamId.RED
                ? List.of("t1_pig_tower", "t1_wolf_tower", "t1_pig_tower", "t1_wolf_tower", "t1_pig_tower", "t1_wolf_tower")
                : List.of("t1_golem_tower", "villager_splash_t1", "t1_golem_tower", "villager_splash_t1");
        for (int i = 0; i < starters.size(); i++) {
            int x = switch (i / 2) {
                case 0 -> 9;
                case 1 -> 6;
                default -> 12;
            };
            var pos = base(team).offset(x, 0, 12 + i % 2 * 3);
            if (lane.towerAt(GridPosition.from(pos)) != null) continue;
            var result = ProductionTowerService.placeTower(game, id, pos, starters.get(i));
            actions.add(new Action(game.currentTick(), team, "place " + i + " " + starters.get(i), result.name()));
            if (result != TowerPlacementResult.SUCCESS) break;
        }
        for (var tower : List.copyOf(lane.towers())) {
            var pos = tower.position();
            var options = ProductionTowerService.availableUpgrades(game, id, pos);
            if (options.isEmpty()) continue;
            var upgrade = options.getFirst();
            var result = ProductionTowerService.upgradeTower(game, id, new BlockPos(pos.x(), pos.y(), pos.z()), upgrade.id());
            actions.add(new Action(game.currentTick(), team, "upgrade " + upgrade.id(), result.name()));
            if (result != TowerUpgradeResult.SUCCESS) break;
        }
        if (game.currentRound() == 2 || game.currentRound() == 6) {
            actions.add(new Action(game.currentTick(), team, "gas", String.valueOf(game.upgradeGasProduction(id))));
        }
        if (game.currentRound() % 3 == 0) {
            var result = game.summonMonster(id, "chicken");
            actions.add(new Action(game.currentTick(), team, "summon chicken", result.type().name()));
        }
    }

    private record Side(TeamId team, double bossHp, boolean eliminated, List<?> boss, long diamond,
                        long emerald, long production, long income, long kills, List<?> augments,
                        boolean clear, boolean broken, int leaked, double threat, List<?> towers, List<?> monsters, Invasion.Lord lord, Integer archerDraws) {}

    private Side snapshot(AssignedParticipant participant) {
        var player = game.players().get(participant.uuid());
        var economy = player.economy();
        var team = game.teams().get(participant.teamId());
        var group = team.laneGroup();
        PlayerLane lane = group.lane(participant.laneId()).orElseThrow();
        var towers = new ArrayList<List<?>>();
        for (var tower : lane.towers()) {
            var entity = tower instanceof EntityBackedTower backed ? backed.runtimeEntity(lane).orElse(null) : null;
            var target = entity == null ? null : entity.currentAttackTarget();
            towers.add(List.of(tower.type().id(), tower.position(), tower.health(), tower.currentMaxHealth(),
                    TowerClock.read(tower), tower.deployedAtFinalDefense(), location(entity),
                    target == null ? -1 : target.getId()));
        }
        var monsters = new ArrayList<List<?>>();
        for (var monster : lane.activeMonsters()) {
            monsters.add(List.of(monster.id(), monster.health(), monster.maxHealth(), monster.laneProgress(),
                    monster.inFinalDefenseCombat(), monster.armor(), monster.attackDamage(),
                    location(lane.arenaWorld().getEntity(monster.minecraftEntityId()))));
        }
        return new Side(team.id(), group.boss().health(), team.eliminated(), location(group.bossEntity().orElse(null)),
                economy.diamond(), economy.emerald(), economy.emeraldPerSec(), economy.income(), player.matchStats().monsterKills(),
                player.augments().selections().stream().map(s -> List.of(s.milestoneRound(), s.rarity(), s.outcome(),
                        String.valueOf(s.augmentId()), s.choice().mode())).toList(),
                lane.clearedThisRound(), lane.laneDefenseBroken(), lane.leakedCountThisRound(),
                lane.leakedThreatThisRound(), towers, monsters,
                invasion && participant.teamId() == TeamId.BLUE ? Invasion.snapshot(lane) : null,
                invasion && participant.teamId() == TeamId.RED ? Invasion.archerDraws() : null);
    }

    static List<?> location(Entity entity) {
        if (entity == null) return List.of();
        var target = entity instanceof Mob mob ? mob.getTarget() : null;
        return List.of(entity.getId(), entity.tickCount, entity.getX(), entity.getY(), entity.getZ(),
                target == null ? -1 : Invasion.targetId(target));
    }
}
