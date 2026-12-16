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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentDefinition;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.RoundWaveConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.game.EconomyService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.game.TowerRoundMetricsSnapshot;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.blueprint.BlueprintModule;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStates;
import kim.biryeong.semiontd.tower.blueprint.BlueprintStats;
import kim.biryeong.semiontd.tower.blueprint.BlueprintTargetPriority;
import kim.biryeong.semiontd.tower.blueprint.BlueprintTower;
import kim.biryeong.semiontd.tower.blueprint.BlueprintVisuals;
import kim.biryeong.semiontd.tower.TowerClock;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog.CatalogEntry;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.engineer.EngineerPressStates;
import kim.biryeong.semiontd.tower.engineer.EngineerTrapTower;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.tower.queen.QueenStates;
import kim.biryeong.semiontd.trait.TraitLoadout;
import kim.biryeong.semiontd.trait.TraitRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/** Test-only dedicated server. Generate the test matrix from the running mod, not a cached export. */
public final class CatalogBattle implements ModInitializer {
    private static final Gson JSON = new Gson();
    private static final BlockPos BASE = new BlockPos(0, 96, 0);
    private static final int DURATION = Integer.getInteger("semion.qa.ticks", 120);
    private static final int ROUND = 25;
    private static final String DEFAULT_JOB = "semion-td:animal_towers";
    private static final List<String> DEFAULT_BOARD = List.of("t1_fox_tower", "t1_fox_tower", "t1_pig_tower");
    private record Design(BlueprintTargetPriority priority, Map<BlueprintModule, Integer> modules,
                          Double damage, Integer interval) {}
    private record Scenario(String kind, String id, String job, List<String> board, List<List<Integer>> cells,
                            String augment, String trait, List<Design> designs) {
        Scenario(String kind, String id, String job, List<String> board) {
            this(kind, id, job, board, null, null, null, null);
        }
    }
    private record Result(Scenario scenario, int fightingTicks, int peak, int kills, boolean cleared,
                          List<TowerRoundMetricsSnapshot> metrics) {}
    private record Report(int ticks, int round, int wave, List<Result> results) {}

    private final List<Scenario> cases = new ArrayList<>();
    private final List<Result> results = new ArrayList<>();
    private final EconomyConfig config = EconomyConfig.defaultConfig();
    private final EconomyService economy = new EconomyService(config);
    private final MonsterScalingConfig scaling = MonsterScalingConfig.defaultConfig();
    private final AugmentConfig augments = AugmentConfig.defaults();
    private final RoundWaveConfig wave = WaveConfig.defaultConfig().configForRound(6).orElseThrow();
    private LaneRegionLayout layout;
    private PlayerLane lane;
    private SemionPlayer player;
    private Map<UUID, SemionPlayer> players;
    private BufferedWriter trace;
    private boolean done;
    private int elapsed;
    private int peak;
    private int fightingTicks;
    private boolean queen;
    private boolean engineer;

    private void enumerate() throws IOException {
        if (Files.exists(Path.of("lineups.json"))) {
            for (var test : JSON.fromJson(Files.readString(Path.of("lineups.json")), Scenario[].class)) {
                var job = JobRegistry.find(Identifier.parse(test.job())).orElseThrow(
                        () -> new IllegalArgumentException(test.id() + " has unknown builder " + test.job()));
                for (var id : test.board()) {
                    if (test.designs() != null) continue; // Dynamic IDs are validated after registration.
                    if (!job.includesTowerInCatalog(ProductionTowerCatalog.find(id).orElseThrow(
                            () -> new IllegalArgumentException("Unknown tower " + id)).type())) {
                        throw new IllegalArgumentException("Wrong job for " + id);
                    }
                }
                if (test.trait() != null) TraitRegistry.find(Identifier.parse(test.trait())).orElseThrow();
                if (test.augment() != null) {
                    var required = AugmentCatalog.find(test.augment()).orElseThrow().requiredJobId();
                    if (required != null && !required.equals(test.job())) throw new IllegalArgumentException(test.augment());
                }
                cases.add(test);
            }
            return;
        }
        var boards = new TreeMap<String, List<CatalogEntry>>();
        var jobs = JobRegistry.all();
        var entries = ProductionTowerCatalog.all().stream().sorted(Comparator.comparing(e -> e.type().id())).toList();
        for (var entry : entries) {
            String id = entry.type().id();
            var owners = jobs.stream().filter(job -> job.includesTowerInCatalog(entry.type())).toList();
            boolean special = entry.availability() == ProductionTowerCatalog.Availability.AUGMENT;
            if (owners.size() != (special ? 0 : 1)) throw new IllegalStateException("Ambiguous job for " + id);
            String job = special ? DEFAULT_JOB : owners.getFirst().id().toString();
            if (!special) boards.computeIfAbsent(job, unused -> new ArrayList<>()).add(entry);
            cases.add(new Scenario("tower", id, job, List.of(id)));
        }
        for (var card : AugmentCatalog.definitions().stream().sorted(Comparator.comparing(AugmentDefinition::id)).toList()) {
            String job = card.requiredJobId();
            if (job == null) {
                cases.add(new Scenario("augment", card.id(), DEFAULT_JOB, DEFAULT_BOARD));
                continue;
            }
            var candidates = boards.getOrDefault(job, List.of()).stream().sorted(Comparator
                    .comparingInt(CatalogEntry::tier).reversed().thenComparing(e -> e.type().id())).toList();
            List<String> board = new ArrayList<>();
            // Include high-tier and starter units for the required builder.
            if (!candidates.isEmpty()) {
                for (int index : new int[]{0, candidates.size() / 2, candidates.size() - 1}) {
                    board.add(candidates.get(index).type().id());
                }
            }
            cases.add(new Scenario("augment", card.id(), job, board.isEmpty() ? DEFAULT_BOARD : List.copyOf(board)));
        }
        for (var id : TraitRegistry.all().stream().map(t -> t.id().toString()).sorted().toList()) {
            cases.add(new Scenario("trait", id, DEFAULT_JOB, DEFAULT_BOARD));
        }
    }

    @Override
    public void onInitialize() {
        if (!Boolean.getBoolean("semion.qa.local") || !Boolean.getBoolean("semion.qa.seeded")
                || !"catalog".equals(System.getProperty("semion.qa.match"))) {
            throw new IllegalStateException("Requires a seeded, isolated server");
        }
        ServerTickEvents.START_SERVER_TICK.register(server -> {
            if (!done && lane != null) server.overworld().getRandom().setSeed(seed() ^ 0x7ffL);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (done) return;
            try {
                tick(server);
            } catch (Throwable failure) {
                done = true;
                System.err.println("NETQA_FAILURE catalog " + results.size() + " tick " + elapsed + " " + failure);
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

    private long seed() {
        return 263L ^ ((long) results.size() << 32) ^ elapsed;
    }

    private void tick(MinecraftServer server) throws IOException {
        var level = server.overworld();
        if (layout == null) {
            if (!Files.deleteIfExists(Path.of("match.request"))) return;
            if (!server.isDedicatedServer() || !"127.0.0.1".equals(server.getLocalIp()) || server.getPlayerCount() != 0) {
                throw new IllegalStateException("Expected an empty loopback server");
            }
            var rules = level.getGameRules();
            rules.set(GameRules.ADVANCE_TIME, false, server);
            rules.set(GameRules.ADVANCE_WEATHER, false, server);
            rules.set(GameRules.SPAWN_MOBS, false, server);
            rules.set(GameRules.MOB_GRIEFING, false, server);
            layout = MatchBattle.layout(level, BASE).lanes().get(1);
            enumerate();
            Files.writeString(Path.of("cases.json"), JSON.toJson(cases));
            return;
        }
        if (trace == null) {
            if (server.getTickCount() % 20 != 0) return;
            for (int x : new int[]{0, 16}) {
                for (int z : new int[]{0, 16}) {
                    if (!level.isPositionEntityTicking(BASE.offset(x, 1, z))) return;
                }
            }
            trace = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(
                    Files.newOutputStream(Path.of("catalog.jsonl.gz"))), StandardCharsets.UTF_8));
            server.tickRateManager().requestGameToSprint((DURATION + 2) * cases.size() + 10);
        }
        level.getRandom().setSeed(seed());
        if (lane == null) {
            start(level, cases.get(results.size()));
            frame();
            return;
        }
        elapsed++;
        if (!lane.clearedThisRound()) {
            lane.tick(server, economy, players, scaling, elapsed);
            fightingTicks++;
        }
        peak = Math.max(peak, lane.activeMonsters().size());
        frame();
        if (elapsed == DURATION) {
            finish(level);
            if (results.size() == cases.size()) {
                trace.close();
                done = true;
                server.tickRateManager().stopSprinting();
                if (MatchBattle.METRICS.size() != results.size()) throw new IllegalStateException("Missing tower metrics");
                Files.writeString(Path.of("individual.json"), JSON.toJson(MatchBattle.METRICS));
                Files.writeString(Path.of("match.tmp"), JSON.toJson(new Report(DURATION, ROUND, 6, results)));
                Files.move(Path.of("match.tmp"), Path.of("match.json"), StandardCopyOption.ATOMIC_MOVE);
            }
        }
    }

    private void start(ServerLevel level, Scenario scenario) {
        System.out.println("CATALOG_QA " + results.size() + " " + scenario.kind() + " " + scenario.id());
        UUID owner = new UUID(263, results.size() + 1);
        player = new SemionPlayer(owner, "catalog", TeamId.RED, 1, new PlayerEconomy(config));
        player.assignJob(JobRegistry.find(Identifier.parse(scenario.job())).orElseThrow());
        players = Map.of(owner, player);
        lane = new PlayerLane(TeamId.RED, 1, owner, level, layout);
        AreaEffectLaneIndex.register(lane);
        String trait = scenario.kind().equals("trait") ? scenario.id() : scenario.trait();
        if (trait != null) lane.assignTraitLoadout(new TraitLoadout(Identifier.parse(trait), null));
        queen = scenario.kind().equals("lineup") && (scenario.job().equals("semion-td:queen_towers")
                || scenario.job().equals("semion-td:queen_adv_towers"));
        engineer = scenario.kind().equals("lineup") && scenario.job().equals("semion-td:engineer_towers");
        if (queen) {
            var rules = scenario.job().equals("semion-td:queen_adv_towers") ? QueenBalance.Rules.ADV : QueenBalance.Rules.NORMAL;
            QueenStates.begin(owner, null, rules);
            if (scenario.augment() != null) QueenStates.onSelected(lane, scenario.augment(), augments);
        }
        if (scenario.designs() != null) {
            BlueprintStates.bindPlayer(player);
            String visual = BlueprintVisuals.options().getFirst().sourceTowerId();
            for (int i = 0; i < scenario.designs().size(); i++) {
                var design = scenario.designs().get(i);
                var stats = new BlueprintStats(300, design.damage() == null ? 50 : design.damage(),
                        design.interval() == null ? 20 : design.interval(), 6, 25, DamageType.PHYSICAL)
                        .withModules(design.modules(), design.priority());
                var created = BlueprintStates.create(owner, "시험" + (i + 1), stats, visual);
                if (!created.success() || !created.blueprint().towerId().equals(scenario.board().get(i))) {
                    throw new IllegalArgumentException("Invalid design " + i + " " + created.message());
                }
            }
        }
        int slot = 0;
        for (String id : scenario.board()) {
            var entry = ProductionTowerCatalog.find(id).orElseThrow();
            var cell = scenario.cells() == null ? List.of(switch (slot) {
                case 0 -> 9;
                case 1 -> 6;
                default -> 12;
            }, 8) : scenario.cells().get(slot);
            lane.addTower(entry.create(owner, TeamId.RED, 1, GridPosition.from(BASE.offset(cell.get(0), 0, cell.get(1)))));
            slot++;
        }
        String augment = scenario.kind().equals("augment") ? scenario.id() : scenario.augment();
        if (augment != null) {
            var card = AugmentCatalog.find(augment).orElseThrow();
            var targets = new AugmentChoice(lane.towers().getFirst().logicalId(), lane.towers().get(1).logicalId(), "ASSAULT");
            var choice = new PlayerAugmentState.Selection(card.milestoneRounds().stream().min(Integer::compareTo).orElse(5),
                    card.rarity(), card.id(), PlayerAugmentState.Outcome.SELECTED, null, targets);
            lane.assignAugmentSnapshot(new AugmentSnapshot(augments, List.of(choice)));
        }
        lane.markWaveStarted(ROUND);
        lane.enqueueWave(wave.entriesForLane("lane_1"), wave.spawnMode(), wave.spawnIntervalTicks(),
                wave.rewardBudgetForLane("lane_1"), wave.templateId());
    }

    private void frame() throws IOException {
        var towers = new ArrayList<List<?>>();
        for (var tower : lane.towers()) {
            var entity = tower instanceof EntityBackedTower backed ? backed.runtimeEntity(lane).orElse(null) : null;
            var target = entity == null ? null : entity.currentAttackTarget();
            towers.add(List.of(tower.type().id(), tower.health(), tower.currentMaxHealth(), TowerClock.read(tower),
                    tower.position(), MatchBattle.location(entity), target == null ? -1 : target.getId()));
        }
        var mobs = new ArrayList<List<?>>();
        for (var monster : lane.activeMonsters()) {
            mobs.add(List.of(monster.id(), monster.health(), monster.maxHealth(), monster.laneProgress(),
                    monster.inFinalDefenseCombat(), monster.armor(), monster.attackDamage(),
                    MatchBattle.location(lane.arenaWorld().getEntity(monster.minecraftEntityId()))));
        }
        var data = new ArrayList<Object>(List.of(results.size(), elapsed, towers, mobs, lane.clearedThisRound(),
                lane.laneDefenseBroken(), lane.leakedCountThisRound(), lane.leakedThreatThisRound(),
                player.matchStats().monsterKills(), player.economy().diamond(), player.economy().emerald()));
        if (queen) {
            var state = QueenStates.state(lane.ownerPlayer());
            var scales = lane.activeMonsters().stream().map(m -> List.of(m.permanentStatScale(), m.visualScale())).toList();
            data.add(List.of("queen", state.rules(), state.jokerTickets(), state.charge(), state.pokerHealthBonus(),
                    state.runnerActive(), state.executionHealth(), scales));
        } else if (engineer) {
            var active = lane.towers().stream().filter(EngineerTrapTower.class::isInstance).map(EngineerTrapTower.class::cast)
                    .map(EngineerTrapTower::activeTicksRemaining).toList();
            data.add(List.of("engineer", EngineerPressStates.count(lane.ownerPlayer()), active));
        }
        if (cases.get(results.size()).designs() != null) {
            data.add(List.of("blueprint", lane.towers().stream().map(BlueprintTower.class::cast)
                    .map(BlueprintTower::runtimeDetailLines).toList()));
        }
        trace.write(JSON.toJson(data));
        trace.newLine();
    }

    private void finish(ServerLevel level) throws IOException {
        AugmentCombat.settleWave(lane, ROUND);
        results.add(new Result(cases.get(results.size()), fightingTicks, peak, (int) player.matchStats().monsterKills(),
                lane.clearedThisRound(), lane.roundTowerMetrics()));
        lane.disableMonsters();
        lane.resetForRound();
        lane.clearTowers();
        lane.clearRoundMonsterMetrics();
        AreaEffectLaneIndex.unregister(lane);
        if (cases.get(results.size() - 1).designs() != null) BlueprintStates.clear(lane.ownerPlayer());
        if (queen) QueenStates.clear(lane.ownerPlayer());
        if (engineer) EngineerPressStates.clear(lane.ownerPlayer());
        // The next scenario must not inherit a projectile, display, water block or soil from the previous board.
        for (var entity : level.getEntities(null, new AABB(-12, 80, -12, 30, 150, 44))) entity.discard();
        for (BlockPos pos : BlockPos.betweenClosed(BASE, BASE.offset(17, 5, 31))) {
            var block = pos.getY() == BASE.getY() ? Blocks.STONE : Blocks.AIR;
            if (!level.getBlockState(pos).is(block)) level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        elapsed = peak = fightingTicks = 0;
        lane = null;
        if (results.size() % 25 == 0) trace.flush();
    }
}
