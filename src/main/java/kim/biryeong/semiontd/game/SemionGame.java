package kim.biryeong.semiontd.game;

import kim.biryeong.semiontd.augment.AugmentSnapshot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import kim.biryeong.semiontd.advancement.SemionAdvancementService;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentEconomyService;
import kim.biryeong.semiontd.augment.AugmentEconomyService.Contract;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentService;
import kim.biryeong.semiontd.buildguide.BuildGuideService;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.IncomeLaneRoutingConfig;
import kim.biryeong.semiontd.config.LeaderTargetingConfig;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.RoundWaveConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.config.WaveMonsterEntry;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.entity.monster.MonsterSupportMetrics;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.SemionJob;
import kim.biryeong.semiontd.map.GameArena;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.map.TeamArena;
import kim.biryeong.semiontd.summon.SummonContext;
import kim.biryeong.semiontd.summon.SummonMonsterType;
import kim.biryeong.semiontd.summon.SummonResult;
import kim.biryeong.semiontd.summon.SummonResultType;
import kim.biryeong.semiontd.summon.SummonShop;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerCapacity;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.augment.AugmentTowerService;
import kim.biryeong.semiontd.tower.income.IncomeTower;
import kim.biryeong.semiontd.tower.income.IncomeTowerBalance;
import kim.biryeong.semiontd.tower.income.IncomeTowerService;
import kim.biryeong.semiontd.tower.adversary.AdversaryProgressStates;
import kim.biryeong.semiontd.tower.adversary.AdversaryTeamEffects;
import kim.biryeong.semiontd.tower.mage.MageStates;
import kim.biryeong.semiontd.tower.hero.HeroPartyStates;
import kim.biryeong.semiontd.tower.villager.VillagerAdvStates;
import kim.biryeong.semiontd.tower.pirate.PirateStates;
import kim.biryeong.semiontd.tower.ancientcity.AncientCityStates;
import kim.biryeong.semiontd.tower.army.ArmyStates;
import kim.biryeong.semiontd.tower.atlantis.AtlantisPressure;
import kim.biryeong.semiontd.tower.atlantis.AtlantisStates;
import kim.biryeong.semiontd.tower.demonlord.DemonLordService;
import kim.biryeong.semiontd.tower.engineer.EngineerPressStates;
import kim.biryeong.semiontd.trait.BuiltInTraits;
import kim.biryeong.semiontd.trait.SemionTrait;
import kim.biryeong.semiontd.trait.TraitContext;
import kim.biryeong.semiontd.trait.TraitEffects;
import kim.biryeong.semiontd.trait.TraitLoadout;
import kim.biryeong.semiontd.trait.TraitRegistry;
import kim.biryeong.semiontd.trait.TraitSelectionSession;
import kim.biryeong.semiontd.trait.TraitSelectionSnapshot;
import kim.biryeong.semiontd.trait.TraitSlot;
import kim.biryeong.semiontd.ui.SemionHotbarService;
import kim.biryeong.semiontd.ui.SemionLaneIndicatorService;
import kim.biryeong.semiontd.ui.SemionSidebarHudService;
import kim.biryeong.semiontd.ui.SemionText;
import kim.biryeong.semiontd.ui.SemionTitleService;
import kim.biryeong.semiontd.web.WebCatalogExporter;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

public final class SemionGame {
    public static final int DEFAULT_PREPARE_TICKS = 25 * 20;
    public static final int DEFAULT_WAVE_FINAL_DEFENSE_TICKS = 90 * 20;
    static final int LEADER_TARGET_COOLDOWN_ROUNDS = 3;
    private static final String DEMON_LORD_METRICS_ID = "semion-td:demon_lord";

    private EconomyConfig economyConfig;
    private WaveConfig waveConfig;
    private LeaderTargetingConfig leaderTargetingConfig;
    private IncomeLaneRoutingConfig incomeLaneRoutingConfig;
    private MonsterScalingConfig monsterScalingConfig;
    private final GameArena arena;
    private final EconomyService economyService;
    private IncomeLaneRoutingPolicy incomeLaneRoutingPolicy;
    private final SummonShop summonShop;
    private final BuildGuideService buildGuideService;
    private final SemionAdvancementService advancementService = new SemionAdvancementService();
    private final Random random = new Random();
    private final Map<TeamId, SemionTeam> teams = new EnumMap<>(TeamId.class);
    private final Map<UUID, SemionPlayer> players = new java.util.HashMap<>();
    private final Map<UUID, SemionJob> selectedJobs = new java.util.HashMap<>();
    private final Map<UUID, TraitLoadout> selectedTraitLoadouts = new java.util.HashMap<>();
    private final Set<UUID> readyPlayerIds = new HashSet<>();
    private final Set<UUID> initialSpectatorIds = new HashSet<>();
    private final Set<UUID> matchSpectatorIds = new HashSet<>();
    private final Set<TeamId> announcedEliminations = new HashSet<>();
    private final Set<TeamId> currentWaveTeamIds = new HashSet<>();
    private final Set<TeamId> waveSpawnDisabledTeams = new HashSet<>();
    private final Map<String, TeamMoneyTransferRequest> teamMoneyRequests = new java.util.LinkedHashMap<>();
    private final Map<UUID, Integer> lastTeamMoneyReceivedRound = new java.util.HashMap<>();
    private final Map<UUID, Set<Integer>> attemptedRoundsByPlayer = new java.util.HashMap<>();
    private final Map<UUID, Set<Integer>> clearedRoundsByPlayer = new java.util.HashMap<>();
    private final Map<UUID, Integer> skippedWaveThroughRound = new java.util.HashMap<>();
    private final Map<UUID, Long> roundKillBaselines = new java.util.HashMap<>();
    private final Map<UUID, List<PlayerRoundMetricsSnapshot>> roundMetricsByPlayer = new java.util.HashMap<>();
    private final List<TeamEliminationRecord> eliminationOrder = new ArrayList<>();
    private boolean sandboxMode;
    private boolean tutorialMode;
    private boolean freeSandboxSummons;
    private boolean selfTargetIncomeSummons;
    private MatchId matchId = MatchId.newId();
    private long startedAtEpochMillis;
    private long endedAtEpochMillis;
    private MatchMode matchMode;
    private RoundPhase phase = RoundPhase.WAITING;
    private boolean rosterLocked;
    private int currentRound = 1;
    private long tickCounter;
    private long activeMatchTicks;
    private int phaseTicks;
    private int completedWaveDurationTicks;
    private boolean finalDefenseForcedThisRound;
    private boolean tutorialFinalDefenseExplanation;
    private boolean emeraldIncomeBoostAnnounced;
    private boolean lateJoinDisabledAnnounced;
    private String catalogVersion;
    private String startBalanceRevision;
    private final List<BalancePatchEvent> balancePatchEvents = new ArrayList<>();
    private Runnable beforeBalanceMatch = () -> {};
    private Runnable beforeBalancePrepare = () -> {};
    private java.util.function.Supplier<String> balanceRevision = () -> null;
    private RoundWaveConfig selectedRoundWave;
    private AugmentConfig augmentConfig = AugmentConfig.defaults();
    private final AugmentService augmentService = new AugmentService();
    private long augmentSeed;
    private List<AugmentRarity> augmentRarities = List.of();
    private int currentPrepareDurationTicks = DEFAULT_PREPARE_TICKS;
    private int augmentSelectionDurationTicks;

    public SemionGame(EconomyConfig economyConfig, WaveConfig waveConfig, GameArena arena) {
        this(economyConfig, waveConfig, arena, null);
    }

    public SemionGame(EconomyConfig economyConfig, WaveConfig waveConfig, GameArena arena, BuildGuideService buildGuideService) {
        this(economyConfig, waveConfig, LeaderTargetingConfig.defaultConfig(), IncomeLaneRoutingConfig.defaultConfig(), MonsterScalingConfig.defaultConfig(), arena, buildGuideService);
    }

    public SemionGame(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            GameArena arena
    ) {
        this(economyConfig, waveConfig, leaderTargetingConfig, IncomeLaneRoutingConfig.defaultConfig(), MonsterScalingConfig.defaultConfig(), arena, null);
    }

    public SemionGame(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            IncomeLaneRoutingConfig incomeLaneRoutingConfig,
            GameArena arena
    ) {
        this(economyConfig, waveConfig, leaderTargetingConfig, incomeLaneRoutingConfig, MonsterScalingConfig.defaultConfig(), arena, null);
    }

    public SemionGame(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            GameArena arena,
            BuildGuideService buildGuideService
    ) {
        this(economyConfig, waveConfig, leaderTargetingConfig, IncomeLaneRoutingConfig.defaultConfig(), MonsterScalingConfig.defaultConfig(), arena, buildGuideService);
    }

    public SemionGame(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            IncomeLaneRoutingConfig incomeLaneRoutingConfig,
            GameArena arena,
            BuildGuideService buildGuideService
    ) {
        this(economyConfig, waveConfig, leaderTargetingConfig, incomeLaneRoutingConfig, MonsterScalingConfig.defaultConfig(), arena, buildGuideService);
    }

    public SemionGame(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            IncomeLaneRoutingConfig incomeLaneRoutingConfig,
            MonsterScalingConfig monsterScalingConfig,
            GameArena arena,
            BuildGuideService buildGuideService
    ) {
        this.economyConfig = economyConfig;
        this.waveConfig = waveConfig;
        this.leaderTargetingConfig = leaderTargetingConfig == null ? LeaderTargetingConfig.defaultConfig() : leaderTargetingConfig;
        this.incomeLaneRoutingConfig = incomeLaneRoutingConfig == null ? IncomeLaneRoutingConfig.defaultConfig() : incomeLaneRoutingConfig;
        this.monsterScalingConfig = monsterScalingConfig == null ? MonsterScalingConfig.defaultConfig() : monsterScalingConfig;
        this.arena = arena;
        this.economyService = new EconomyService(economyConfig, this);
        this.incomeLaneRoutingPolicy = new IncomeLaneRoutingPolicy(this.incomeLaneRoutingConfig, random);
        this.summonShop = new SummonShop();
        this.buildGuideService = buildGuideService;
        for (TeamId teamId : TeamId.values()) {
            teams.put(teamId, new SemionTeam(teamId));
        }
    }

    public RoundPhase phase() {
        return phase;
    }

    public int currentRound() {
        return currentRound;
    }

    public AugmentConfig augmentConfig() {
        return augmentConfig;
    }

    public AugmentService augmentService() {
        return augmentService;
    }

    public long augmentSeed() {
        return augmentSeed;
    }

    public List<AugmentRarity> augmentRarities() {
        return augmentRarities;
    }

    public long currentTick() {
        return tickCounter;
    }

    public MatchId matchId() {
        return matchId;
    }

    public void extendAugmentPreparation(long deadlineTickExclusive) {
        if (phase != RoundPhase.PREPARE_AND_SUMMON || deadlineTickExclusive <= tickCounter) {
            throw new IllegalArgumentException("An augment deadline must be inside a future preparation window");
        }
        augmentSelectionDurationTicks = Math.max(augmentSelectionDurationTicks,
                Math.toIntExact(phaseTicks + deadlineTickExclusive - tickCounter));
        currentPrepareDurationTicks = Math.max(currentPrepareDurationTicks,
                augmentSelectionDurationTicks + DEFAULT_PREPARE_TICKS);
    }

    public boolean isAugmentSelectionActive() {
        return phase == RoundPhase.PREPARE_AND_SUMMON && phaseTicks < augmentSelectionDurationTicks;
    }

    public int remainingAugmentSelectionSeconds() {
        return isAugmentSelectionActive() ? (augmentSelectionDurationTicks - phaseTicks + 19) / 20 : 0;
    }

    public boolean augmentsEnabled() {
        return augmentConfig.enabled() && matchMode == MatchMode.NORMAL && !sandboxMode && !tutorialMode;
    }

    public void configureAugments(AugmentConfig config) {
        if (rosterLocked) {
            return;
        }
        augmentConfig = java.util.Objects.requireNonNull(config, "config");
    }

    public MatchMode matchMode() {
        return matchMode;
    }

    public boolean isSandboxMode() {
        return sandboxMode;
    }

    public boolean isTutorialMode() {
        return tutorialMode;
    }

    public boolean summonsAreFree() {
        return freeSandboxSummons;
    }

    public int phaseTicks() {
        return phaseTicks;
    }

    public int remainingPrepareSeconds() {
        if (phase != RoundPhase.PREPARE_AND_SUMMON) {
            return -1;
        }
        int remainingTicks = Math.max(0, currentPrepareDurationTicks - phaseTicks);
        return (remainingTicks + 19) / 20;
    }

    public List<WaveMonsterEntry> upcomingWaveEntries(UUID playerId) {
        if (phase != RoundPhase.PREPARE_AND_SUMMON || selectedRoundWave == null) {
            return List.of();
        }
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return List.of();
        }
        return selectedRoundWave.entriesForLane("lane_" + player.laneId());
    }

    public Map<TeamId, SemionTeam> teams() {
        return teams;
    }

    public WaveConfig waveConfig() {
        return waveConfig;
    }

    public Map<UUID, SemionPlayer> players() {
        return players;
    }

    public SummonShop summonShop() {
        return summonShop;
    }

    public void enableSelfTargetIncomeSummons() {
        selfTargetIncomeSummons = true;
    }

    public void enableSandboxMode() {
        sandboxMode = true;
        freeSandboxSummons = true;
        enableSelfTargetIncomeSummons();
    }

    public void enableTutorialMode() {
        tutorialMode = true;
        enableSelfTargetIncomeSummons();
    }

    public void keepTutorialPrepareOpen() {
        if (tutorialMode && phase == RoundPhase.PREPARE_AND_SUMMON && remainingPrepareSeconds() <= 5) {
            phaseTicks = 0;
        }
    }

    public void startTutorialWaveCountdown() {
        if (tutorialMode && phase == RoundPhase.PREPARE_AND_SUMMON) {
            phaseTicks = DEFAULT_PREPARE_TICKS - 3 * 20;
        }
    }

    public boolean hasClearedRound(UUID playerId, int round) {
        return playerId != null && clearedRoundsByPlayer.getOrDefault(playerId, Set.of()).contains(round);
    }

    public boolean hasAttemptedRound(UUID playerId, int round) {
        return playerId != null && attemptedRoundsByPlayer.getOrDefault(playerId, Set.of()).contains(round);
    }

    public boolean moveSandboxToRound(MinecraftServer server, int round) {
        if (!sandboxMode || !rosterLocked || phase == RoundPhase.WAITING || phase == RoundPhase.ENDED || round < 1) {
            return false;
        }
        moveToRound(server, round);
        return true;
    }

    public boolean restartTutorialRound(MinecraftServer server, int round) {
        if (!tutorialMode || !rosterLocked || phase == RoundPhase.WAITING || phase == RoundPhase.ENDED || round < 1) {
            return false;
        }
        moveToRound(server, round);
        return true;
    }

    public boolean beginTutorialFinalDefenseExplanation(UUID playerId) {
        if (!tutorialMode || phase != RoundPhase.ROUND_PAYOUT) {
            return false;
        }
        PlayerLane lane = playerLane(playerId).orElse(null);
        if (lane == null || !lane.clearedThisRound() || lane.leakedThisRound() || lane.laneDefenseBroken()) {
            return false;
        }
        lane.moveTowersToFinalDefense();
        tutorialFinalDefenseExplanation = true;
        return true;
    }

    private void moveToRound(MinecraftServer server, int round) {
        for (SemionTeam team : livingTeams()) {
            team.laneGroup().disableMonsters();
        }
        currentWaveTeamIds.clear();
        finalDefenseForcedThisRound = false;
        currentRound = round;
        startPreparePhase(server);
    }

    public void disableWaveSpawnsForTeam(TeamId teamId) {
        if (teamId != null) {
            waveSpawnDisabledTeams.add(teamId);
        }
    }

    public Optional<BuildGuideService> buildGuideService() {
        return Optional.ofNullable(buildGuideService);
    }

    public GameArena arena() {
        return arena;
    }

    public EconomyConfig economyConfig() {
        return economyConfig;
    }

    public void applyConfigs(EconomyConfig economyConfig, WaveConfig waveConfig) {
        applyConfigs(economyConfig, waveConfig, leaderTargetingConfig, incomeLaneRoutingConfig, monsterScalingConfig);
    }

    public void applyConfigs(EconomyConfig economyConfig, WaveConfig waveConfig, LeaderTargetingConfig leaderTargetingConfig) {
        applyConfigs(economyConfig, waveConfig, leaderTargetingConfig, incomeLaneRoutingConfig, monsterScalingConfig);
    }

    public void applyConfigs(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            IncomeLaneRoutingConfig incomeLaneRoutingConfig
    ) {
        applyConfigs(economyConfig, waveConfig, leaderTargetingConfig, incomeLaneRoutingConfig, monsterScalingConfig);
    }

    public void applyConfigs(
            EconomyConfig economyConfig,
            WaveConfig waveConfig,
            LeaderTargetingConfig leaderTargetingConfig,
            IncomeLaneRoutingConfig incomeLaneRoutingConfig,
            MonsterScalingConfig monsterScalingConfig
    ) {
        this.economyConfig = economyConfig;
        if (!rosterLocked) {
            this.waveConfig = waveConfig;
        }
        this.leaderTargetingConfig = leaderTargetingConfig == null ? LeaderTargetingConfig.defaultConfig() : leaderTargetingConfig;
        this.incomeLaneRoutingConfig = incomeLaneRoutingConfig == null ? IncomeLaneRoutingConfig.defaultConfig() : incomeLaneRoutingConfig;
        this.monsterScalingConfig = monsterScalingConfig == null ? MonsterScalingConfig.defaultConfig() : monsterScalingConfig;
        this.incomeLaneRoutingPolicy = new IncomeLaneRoutingPolicy(this.incomeLaneRoutingConfig, random);
        this.economyService.configure(economyConfig);
    }

    public void refreshProductionTowerTypes() {
        for (SemionTeam team : teams.values()) {
            for (PlayerLane lane : team.laneGroup().lanes()) {
                for (Tower tower : lane.towers()) {
                    ProductionTowerCatalog.find(tower.type().id())
                            .ifPresent(entry -> tower.refreshType(entry.type(), lane));
                }
            }
        }
    }

    public void configureBalanceHooks(Runnable beforeMatch, Runnable beforePrepare,
                                      java.util.function.Supplier<String> revision) {
        beforeBalanceMatch = beforeMatch;
        beforeBalancePrepare = beforePrepare;
        balanceRevision = revision;
    }

    public void applyBalanceBeforeMatch(EconomyConfig economy, WaveConfig waves,
                                       MonsterScalingConfig scaling, AugmentConfig augments) {
        if (rosterLocked) {
            throw new IllegalStateException("Cannot replace balance snapshots in a started match");
        }
        economyConfig = economy;
        waveConfig = waves;
        monsterScalingConfig = scaling;
        economyService.configure(economy);
        configureAugments(augments);
        refreshSummonShop();
    }

    public void applyNonBalanceConfigs(LeaderTargetingConfig targeting, IncomeLaneRoutingConfig routing) {
        leaderTargetingConfig = targeting;
        incomeLaneRoutingConfig = routing;
        incomeLaneRoutingPolicy = new IncomeLaneRoutingPolicy(routing, random);
    }

    public void recordBalancePatch(String requestId, String previousRevision, String effectiveRevision, String mode) {
        if (rosterLocked && phase != RoundPhase.ENDED) {
            balancePatchEvents.add(new BalancePatchEvent(requestId, previousRevision, effectiveRevision,
                    currentRound, tickCounter, mode));
        }
    }

    public List<BalancePatchEvent> balancePatchEvents() {
        return List.copyOf(balancePatchEvents);
    }

    public String startBalanceRevision() {
        return startBalanceRevision;
    }

    public void refreshSummonShop() {
        summonShop.reloadFromRegistry();
    }

    public int towerLimitForCurrentRound() {
        return economyConfig.towerLimitForRound(currentRound);
    }

    public int towerLimitForPlayer(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        int purchasedBonus = player == null
                ? 0
                : economyConfig.towerLimit().purchasedBonus(player.economy().towerLimitPurchaseCount());
        int traitBonus = player == null ? 0 : TraitEffects.towerLimitBonus(player.traitLoadout());
        return towerLimitForCurrentRound() + purchasedBonus + traitBonus;
    }

    public long nextTowerLimitPurchaseDiamondCost(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return -1;
        }
        return economyConfig.towerLimit().purchaseDiamondCost(player.economy().towerLimitPurchaseCount());
    }

    public long nextTowerLimitPurchaseEmeraldCost(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return -1;
        }
        return economyConfig.towerLimit().purchaseEmeraldCost(player.economy().towerLimitPurchaseCount());
    }

    public boolean purchaseTowerLimit(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) return false;
        long beforeDiamond = player.economy().diamond();
        long beforeEmerald = player.economy().emerald();
        boolean purchased = player.economy().purchaseTowerLimit(economyConfig.towerLimit());
        if (purchased) {
            PirateStates.recordDiamondSpend(player, Math.max(0, beforeDiamond - player.economy().diamond()));
            PirateStates.recordEmeraldSpend(player, Math.max(0, beforeEmerald - player.economy().emerald()));
        }
        return purchased;
    }

    public TeamMoneyTransferResult requestTeamMoney(UUID requesterId, long amount) {
        EconomyConfig.TeamTransferConfig config = economyConfig.teamTransfer();
        pruneExpiredTeamMoneyRequests();
        if (!config.enabled()) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.DISABLED);
        }
        if (phase == RoundPhase.ENDED) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.MATCH_ENDED);
        }
        if (amount <= 0) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.INVALID_AMOUNT);
        }

        SemionPlayer requester = players.get(requesterId);
        if (requester == null) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.PLAYER_NOT_IN_GAME);
        }
        if (!teamCanTransfer(requester.teamId())) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.TEAM_NOT_ACTIVE);
        }
        if (!EconomyService.canTransferDiamond(requester)) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.BUILDER_RESTRICTED);
        }

        Optional<TeamMoneyTransferResult> cooldownResult = receiveCooldownResult(requester.uuid(), config);
        if (cooldownResult.isPresent()) {
            return cooldownResult.get();
        }
        if (teamMoneyRequests.values().stream().anyMatch(request -> request.requesterId().equals(requester.uuid()))) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.REQUEST_ALREADY_OPEN);
        }

        long maxAllowed = config.maxRequestDiamond(currentRound);
        if (amount > maxAllowed) {
            return TeamMoneyTransferResult.failure(
                    TeamMoneyTransferResultType.AMOUNT_EXCEEDS_ROUND_LIMIT,
                    0,
                    maxAllowed
            );
        }

        TeamMoneyTransferRequest request = new TeamMoneyTransferRequest(
                UUID.randomUUID().toString(),
                requester.uuid(),
                requester.teamId(),
                amount,
                currentRound
        );
        teamMoneyRequests.put(request.id(), request);
        return TeamMoneyTransferResult.requestCreated(request, maxAllowed);
    }

    public TeamMoneyTransferResult acceptTeamMoneyRequest(UUID senderId, String requestId) {
        EconomyConfig.TeamTransferConfig config = economyConfig.teamTransfer();
        if (!config.enabled()) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.DISABLED);
        }
        if (phase == RoundPhase.ENDED) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.MATCH_ENDED);
        }

        TeamMoneyTransferRequest request = requestId == null ? null : teamMoneyRequests.get(requestId);
        if (request == null) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.REQUEST_NOT_FOUND);
        }
        if (request.requestedRound() < currentRound) {
            teamMoneyRequests.remove(request.id());
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.REQUEST_EXPIRED);
        }

        SemionPlayer sender = players.get(senderId);
        if (sender == null) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.PLAYER_NOT_IN_GAME);
        }
        SemionPlayer requester = players.get(request.requesterId());
        if (requester == null || requester.teamId() != request.teamId() || !teamCanTransfer(requester.teamId())) {
            teamMoneyRequests.remove(request.id());
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.REQUESTER_NO_LONGER_ELIGIBLE);
        }
        if (sender.uuid().equals(requester.uuid())) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.SELF_TRANSFER);
        }
        if (!teamCanTransfer(sender.teamId())) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.TEAM_NOT_ACTIVE);
        }
        if (sender.teamId() != request.teamId()) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.NOT_TEAMMATE);
        }
        if (!EconomyService.canTransferDiamond(requester)) {
            teamMoneyRequests.remove(request.id());
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.BUILDER_RESTRICTED);
        }
        if (!EconomyService.canTransferDiamond(sender)) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.BUILDER_RESTRICTED);
        }

        Optional<TeamMoneyTransferResult> cooldownResult = receiveCooldownResult(requester.uuid(), config);
        if (cooldownResult.isPresent()) {
            return cooldownResult.get();
        }
        long maxAllowed = config.maxRequestDiamond(currentRound);
        if (request.amount() > maxAllowed) {
            return TeamMoneyTransferResult.failure(
                    TeamMoneyTransferResultType.AMOUNT_EXCEEDS_ROUND_LIMIT,
                    0,
                    maxAllowed
            );
        }
        if (!economyService.transferDiamond(sender, requester, request.amount())) {
            return TeamMoneyTransferResult.failure(TeamMoneyTransferResultType.NOT_ENOUGH_DIAMOND);
        }

        teamMoneyRequests.remove(request.id());
        lastTeamMoneyReceivedRound.put(requester.uuid(), currentRound);
        return TeamMoneyTransferResult.success(request, sender.uuid());
    }

    Optional<TeamMoneyTransferRequest> teamMoneyRequest(String requestId) {
        pruneExpiredTeamMoneyRequests();
        return Optional.ofNullable(teamMoneyRequests.get(requestId));
    }

    private void pruneExpiredTeamMoneyRequests() {
        teamMoneyRequests.entrySet().removeIf(entry -> entry.getValue().requestedRound() < currentRound || phase == RoundPhase.ENDED);
    }

    private boolean teamCanTransfer(TeamId teamId) {
        SemionTeam team = teams.get(teamId);
        return team != null && team.active() && !team.eliminated();
    }

    private Optional<TeamMoneyTransferResult> receiveCooldownResult(UUID requesterId, EconomyConfig.TeamTransferConfig config) {
        Integer lastReceivedRound = lastTeamMoneyReceivedRound.get(requesterId);
        if (lastReceivedRound == null || config.receiveCooldownRounds() <= 0) {
            return Optional.empty();
        }
        int nextAllowedRound = lastReceivedRound + config.receiveCooldownRounds();
        if (currentRound >= nextAllowedRound) {
            return Optional.empty();
        }
        int remainingRounds = nextAllowedRound - currentRound;
        return Optional.of(TeamMoneyTransferResult.failure(
                TeamMoneyTransferResultType.RECEIVE_COOLDOWN_ACTIVE,
                remainingRounds,
                0
        ));
    }

    public int towerCount(UUID playerId) {
        return playerLane(playerId)
                .map(lane -> lane.towers().stream()
                        .filter(tower -> tower.ownerPlayer().equals(playerId))
                        .mapToInt(tower -> Math.max(0, tower.slotWeight()))
                        .sum())
                .orElse(0);
    }

    public int towerCapacityUsed(UUID playerId) {
        return playerLane(playerId)
                .map(lane -> lane.towers().stream()
                        .filter(tower -> tower.ownerPlayer().equals(playerId))
                        .mapToInt(TowerCapacity::slotCost)
                        .sum())
                .orElse(0);
    }

    public boolean canPlaceMoreTowers(UUID playerId) {
        return towerCapacityUsed(playerId) < towerLimitForPlayer(playerId);
    }

    public boolean canFitTower(UUID playerId, TowerType towerType) {
        return towerCapacityUsed(playerId) + TowerCapacity.slotCost(towerType,
                playerLane(playerId).map(PlayerLane::augmentSnapshot).orElse(AugmentSnapshot.none())) <= towerLimitForPlayer(playerId);
    }

    public boolean canFitUpgrade(UUID playerId, TowerType currentType, TowerType targetType) {
        var snapshot = playerLane(playerId).map(PlayerLane::augmentSnapshot).orElse(AugmentSnapshot.none());
        int capacityIncrease = TowerCapacity.slotCost(targetType, snapshot) - TowerCapacity.slotCost(currentType, snapshot);
        return capacityIncrease <= 0
                || towerCapacityUsed(playerId) + capacityIncrease <= towerLimitForPlayer(playerId);
    }

    public boolean rosterLocked() {
        return rosterLocked;
    }

    public int spectatorCount() {
        return matchSpectatorIds.size();
    }

    public boolean canConfigureRoster() {
        return phase == RoundPhase.WAITING && !rosterLocked;
    }

    public Set<UUID> readyPlayerIds() {
        return java.util.Collections.unmodifiableSet(readyPlayerIds);
    }

    public int readyPlayerCount() {
        return readyPlayerIds.size();
    }

    public boolean isReady(UUID playerId) {
        return readyPlayerIds.contains(playerId);
    }

    public boolean markReady(UUID playerId) {
        if (!canConfigureRoster() || playerId == null) {
            return false;
        }
        readyPlayerIds.add(playerId);
        return true;
    }

    public boolean markNotReady(UUID playerId) {
        if (!canConfigureRoster() || playerId == null) {
            return false;
        }
        readyPlayerIds.remove(playerId);
        return true;
    }

    public boolean isActiveParticipant(UUID playerId) {
        return players.containsKey(playerId);
    }

    public boolean isMatchSpectator(UUID playerId) {
        return matchSpectatorIds.contains(playerId);
    }

    public Set<UUID> matchSpectatorIds() {
        return java.util.Collections.unmodifiableSet(matchSpectatorIds);
    }

    public Optional<SemionTeam> teamForWorld(ServerLevel world) {
        if (world == null) {
            return Optional.empty();
        }
        return teams.values().stream()
                .filter(SemionTeam::active)
                .filter(team -> arena.teamArena(team.id())
                        .map(teamArena -> teamArena.world() == world)
                        .orElse(false))
                .findFirst();
    }

    public Map<UUID, SemionJob> selectedJobs() {
        return java.util.Collections.unmodifiableMap(selectedJobs);
    }

    public boolean selectJob(UUID playerId, ResourceLocation jobId) {
        if (!canConfigureRoster()) {
            return false;
        }
        Optional<SemionJob> job = JobRegistry.find(jobId);
        if (job.isEmpty() || !JobRegistry.isEnabled(job.get())) {
            return false;
        }
        selectedJobs.put(playerId, job.get());
        return true;
    }

    public SemionJob selectedJobOrDefault(UUID playerId) {
        SemionJob selected = selectedJobs.get(playerId);
        return JobRegistry.isEnabled(selected) ? selected : JobRegistry.defaultJob();
    }

    public Map<UUID, TraitLoadout> selectedTraitLoadouts() {
        return java.util.Collections.unmodifiableMap(selectedTraitLoadouts);
    }

    public TraitLoadout selectedTraitLoadoutOrDefault(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player != null) {
            return player.traitLoadout();
        }
        return selectedTraitLoadouts.getOrDefault(playerId, TraitLoadout.none());
    }

    public TraitSelectionSession.SelectionResult selectTrait(UUID playerId, TraitSlot slot, ResourceLocation traitId) {
        boolean runningSandboxParticipant = sandboxMode && isActiveParticipant(playerId);
        if (!canConfigureRoster() && !runningSandboxParticipant) {
            return TraitSelectionSession.SelectionResult.STARTED;
        }
        ResourceLocation normalizedTraitId = traitId == null ? BuiltInTraits.NONE_ID : traitId;
        if (TraitRegistry.find(normalizedTraitId).isEmpty()) {
            return TraitSelectionSession.SelectionResult.UNKNOWN_TRAIT;
        }
        TraitLoadout next = selectedTraitLoadoutOrDefault(playerId).with(slot, normalizedTraitId);
        if (next.hasDuplicateNonNoneTrait()) {
            return TraitSelectionSession.SelectionResult.DUPLICATE_TRAIT;
        }
        selectedTraitLoadouts.put(playerId, next);
        if (runningSandboxParticipant) {
            SemionPlayer player = players.get(playerId);
            player.assignTraitLoadout(next);
            playerLane(playerId).ifPresent(lane -> lane.assignTraitLoadout(next));
        }
        return TraitSelectionSession.SelectionResult.SELECTED;
    }

    public Optional<MatchResult> matchResult() {
        if (phase != RoundPhase.ENDED || !rosterLocked) {
            return Optional.empty();
        }

        Set<TeamId> winningTeams = livingTeams().stream()
                .map(SemionTeam::id)
                .collect(Collectors.toUnmodifiableSet());
        List<MatchParticipantResult> participants = players.values().stream()
                .sorted(Comparator.comparing(SemionPlayer::name))
                .map(player -> new MatchParticipantResult(
                        player.uuid(),
                        player.name(),
                        player.teamId(),
                        winningTeams.contains(player.teamId()),
                        player.matchStats().snapshot(player.economy().income()),
                        player.job().map(job -> job.id().toString()).orElse(null),
                        recordedRounds(attemptedRoundsByPlayer, player.uuid()),
                        recordedRounds(clearedRoundsByPlayer, player.uuid()),
                        player.traitLoadoutSnapshot(),
                        finalTowerComposition(player),
                        buildGuideService == null ? List.of() : buildGuideService.recordedActions(player.uuid()),
                        roundMetricsByPlayer.getOrDefault(player.uuid(), List.of()),
                        player.builderOrigin(),
                        player.builderEnabled(),
                        augmentsEnabled() ? player.augments().selections().stream()
                                .map(selection -> new AugmentSelectionSnapshot(
                                        selection.milestoneRound(), selection.rarity().name(), selection.augmentId(),
                                        selection.outcome().name(), selection.skipReason() == null ? null : selection.skipReason().name()))
                                .toList() : null,
                        augmentsEnabled() ? player.augments().offerEvents() : null,
                        augmentsEnabled() ? player.augmentTelemetry().snapshot() : null
                ))
                .toList();
        return Optional.of(new MatchResult(
                matchId,
                startedAtEpochMillis,
                endedAtEpochMillis,
                participants,
                initialSpectatorIds,
                winningTeams,
                teamResults(winningTeams),
                currentRound,
                matchMode,
                catalogVersion,
                augmentsEnabled() ? augmentConfig.version() : null,
                startBalanceRevision,
                balancePatchEvents
        ));
    }

    public void awardMatchAdvancements(
            MinecraftServer server,
            MatchResult matchResult,
            Map<UUID, Integer> gamesPlayed
    ) {
        advancementService.awardMatch(server, matchResult, gamesPlayed);
    }

    public boolean start(MinecraftServer server, ParticipantSelectionPlan plan) {
        return start(server, plan, TraitSelectionSnapshot.empty());
    }

    public boolean start(MinecraftServer server, ParticipantSelectionPlan plan, TraitSelectionSnapshot traitSnapshot) {
        if (!canConfigureRoster() || plan.activeParticipants().isEmpty()) {
            return false;
        }

        beforeBalanceMatch.run();
        startBalanceRevision = balanceRevision.get();
        balancePatchEvents.clear();

        matchMode = plan.mode();
        if (!augmentsEnabled() || !augmentConfig.publicPoolEnabled()) {
            waveConfig = waveConfig.withSeason3Stages(false, false, Set.of());
        }
        augmentSeed = random.nextLong();
        augmentRarities = augmentsEnabled() ? AugmentCatalog.drawRarities(augmentSeed, augmentConfig) : List.of();

        initialSpectatorIds.clear();
        matchSpectatorIds.clear();
        announcedEliminations.clear();
        eliminationOrder.clear();
        attemptedRoundsByPlayer.clear();
        clearedRoundsByPlayer.clear();
        skippedWaveThroughRound.clear();
        lateJoinDisabledAnnounced = false;
        roundKillBaselines.clear();
        roundMetricsByPlayer.clear();
        initialSpectatorIds.addAll(plan.spectatorIds());
        matchSpectatorIds.addAll(plan.spectatorIds());

        Set<TeamId> activeTeams = new HashSet<>();
        for (AssignedParticipant participant : plan.activeParticipants()) {
            activeTeams.add(participant.teamId());
        }

        for (SemionTeam team : teams.values()) {
            if (activeTeams.contains(team.id())) {
                team.activate();
            } else {
                team.deactivate();
            }
        }

        for (AssignedParticipant participant : plan.activeParticipants()) {
            if (!activateParticipant(participant, traitSnapshot)) {
                return false;
            }
        }
        assignTeamLeadersFromParticipants(plan.activeParticipants());

        spawnBossesForActiveTeams(activeTeams);
        placeActivePlayers(server, plan.activeParticipants());
        sendTowerControlHint(server);
        placeSpectators(server, plan.spectatorIds());
        matchMode = plan.mode();
        matchId = MatchId.newId();
        catalogVersion = WebCatalogExporter.currentVersion().orElse(null);
        startedAtEpochMillis = System.currentTimeMillis();
        endedAtEpochMillis = 0L;
        emeraldIncomeBoostAnnounced = false;
        activeMatchTicks = 0L;
        rosterLocked = true;
        notifyMatchStarted();
        if (buildGuideService != null) {
            buildGuideService.startMatch(this);
        }
        advancementService.onMatchStarted(server, this);
        startPreparePhase(server);
        return true;
    }

    public boolean preloadWorldsForStart(ParticipantSelectionPlan plan) {
        if (!canConfigureRoster() || plan.activeParticipants().isEmpty()) {
            return false;
        }

        for (AssignedParticipant participant : plan.activeParticipants()) {
            Optional<TeamArena> teamArena = arena.teamArena(participant.teamId());
            if (teamArena.isEmpty()) {
                return false;
            }
            teamArena.get().preloadForTeleport(StartPlacement.activePlayerSpawn(teamArena.get().layout(), participant.laneId()));
        }
        Optional<TeamArena> spectatorArena = plan.activeParticipants().stream()
                .map(AssignedParticipant::teamId)
                .map(arena::teamArena)
                .flatMap(Optional::stream)
                .findFirst();
        int spectatorIndex = 0;
        for (UUID ignored : plan.spectatorIds().stream().sorted().toList()) {
            int index = spectatorIndex++;
            spectatorArena.ifPresent(teamArena -> teamArena.preloadForTeleport(
                    StartPlacement.spectatorSpawn(teamArena.layout(), index)
            ));
        }
        return true;
    }

    public void close() {
        try {
            closeRuntimeState();
        } finally {
            arena.unload();
        }
    }

    private void closeRuntimeState() {
        augmentService.clearTargetPreviews();
        for (SemionPlayer semionPlayer : players.values()) {
            semionPlayer.job().ifPresent(job ->
                    job.onMatchClosed(new JobContext(this, semionPlayer)));
        }
        for (SemionPlayer semionPlayer : players.values()) {
            ServerPlayer online = arena.teamArena(semionPlayer.teamId())
                    .map(TeamArena::world)
                    .map(ServerLevel::getServer)
                    .map(server -> server.getPlayerList().getPlayer(semionPlayer.uuid()))
                    .orElse(null);
            if (online == null) {
                DemonLordService.clearPlayerState(semionPlayer.uuid());
            } else {
                DemonLordService.cleanupPlayer(online);
            }
        }
        for (UUID playerId : players.keySet()) {
            VillagerAdvStates.clear(playerId);
            AncientCityStates.clear(playerId);
            EngineerPressStates.clear(playerId);
        }
        for (SemionTeam team : teams.values()) {
            team.laneGroup().lanes().forEach(PlayerLane::clearRoundMonsterMetrics);
            team.closeRuntime();
        }
        for (UUID playerId : players.keySet()) {
            AtlantisStates.clear(playerId);
            AtlantisPressure.clearPlayer(playerId);
        }
        // Rival tower removal reconciles its installed-score ledger while lanes close,
        // so clear Adversary state after every tower has been detached.
        for (UUID playerId : players.keySet()) {
            AdversaryProgressStates.clear(playerId);
            AdversaryTeamEffects.unregisterPlayer(playerId);
            MageStates.clear(playerId);
            kim.biryeong.semiontd.tower.futureagency.FutureAgencyStates.clear(playerId);
            kim.biryeong.semiontd.tower.queen.QueenStates.clear(playerId);
            HeroPartyStates.clear(playerId);
            ArmyStates.clear(playerId);
        }
        players.values().forEach(AugmentEconomyService::close);
        players.clear();
        selectedJobs.clear();
        selectedTraitLoadouts.clear();
        readyPlayerIds.clear();
        initialSpectatorIds.clear();
        matchSpectatorIds.clear();
        announcedEliminations.clear();
        currentWaveTeamIds.clear();
        teamMoneyRequests.clear();
        lastTeamMoneyReceivedRound.clear();
        attemptedRoundsByPlayer.clear();
        clearedRoundsByPlayer.clear();
        skippedWaveThroughRound.clear();
        roundKillBaselines.clear();
        roundMetricsByPlayer.clear();
        eliminationOrder.clear();
        advancementService.clear();
        selectedRoundWave = null;
        rosterLocked = false;
        phase = RoundPhase.ENDED;
    }

    public SummonResult summonMonster(UUID playerId, String summonId) {
        return summonMonster(playerId, summonId, null);
    }

    public SummonResult summonMonster(UUID playerId, String summonId, Contract requestedContract) {
        if (phase != RoundPhase.PREPARE_AND_SUMMON && phase != RoundPhase.LANE_WAVE) {
            return SummonResult.failure(SummonResultType.INVALID_PHASE, summonId);
        }

        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return SummonResult.failure(SummonResultType.PLAYER_NOT_IN_GAME, summonId);
        }

        SemionTeam senderTeam = teams.get(player.teamId());
        if (senderTeam == null || senderTeam.eliminated()) {
            return SummonResult.failure(SummonResultType.PLAYER_TEAM_ELIMINATED, summonId);
        }

        Optional<SummonMonsterType> type = summonShop.find(summonId);
        if (type.isEmpty()) {
            return SummonResult.failure(SummonResultType.UNKNOWN_SUMMON, summonId);
        }
        // 침공군 유닛은 마왕의 인컴 타워가 보내는 전용 유닛입니다. 인컴 몹으로는 살 수 없습니다(무료 소환 제외).
        if (!freeSandboxSummons && IncomeTowerBalance.isUnit(summonId)) {
            return SummonResult.failure(SummonResultType.SUMMON_NOT_ALLOWED_BY_JOB, summonId);
        }

        JobContext jobContext = new JobContext(this, player);
        SummonContext summonContext = new SummonContext(this, player);
        SemionJob job = player.job().orElse(JobRegistry.defaultJob());
        if (!job.canUseSummon(jobContext, type.get())) {
            return SummonResult.failure(SummonResultType.SUMMON_NOT_ALLOWED_BY_JOB, summonId);
        }
        long gasCost = freeSandboxSummons
                ? 0L
                : Math.max(0, job.modifySummonGasCost(jobContext, type.get(), type.get().gasCost()));
        long incomeGain = freeSandboxSummons
                ? 0L
                : Math.max(0, job.modifySummonIncomeGain(jobContext, type.get(), type.get().incomeGain()));

        UUID transactionId = UUID.randomUUID();
        AugmentEconomyService.PurchasePlan purchase;
        try {
            if (requestedContract != null && !augmentsEnabled()) {
                return SummonResult.failure(SummonResultType.AUGMENT_CONTRACT_UNAVAILABLE, summonId);
            }
            purchase = augmentsEnabled()
                    ? AugmentEconomyService.quotePurchase(player, transactionId, currentRound,
                        phase == RoundPhase.PREPARE_AND_SUMMON, !freeSandboxSummons,
                        AugmentEconomyService.isUtility(type.get()), AugmentEconomyService.isStandardAttack(type.get()),
                        AugmentEconomyService.isAttackEligible(type.get()), gasCost, incomeGain, requestedContract)
                    : null;
        } catch (IllegalArgumentException invalidContract) {
            return SummonResult.failure(SummonResultType.AUGMENT_CONTRACT_UNAVAILABLE, summonId);
        }
        if (purchase != null) {
            gasCost = purchase.emeraldCost();
        }
        if (player.economy().gas() < gasCost) {
            return SummonResult.failure(SummonResultType.NOT_ENOUGH_GAS, summonId);
        }
        Optional<SemionTeam> targetTeam = targetTeamForSummon(player.teamId());
        if (targetTeam.isEmpty()) {
            return SummonResult.failure(SummonResultType.NO_TARGET_TEAM, summonId);
        }
        Optional<PlayerLane> targetLane = targetLaneForSummon(targetTeam.get());
        if (targetLane.isEmpty()) {
            return SummonResult.failure(SummonResultType.NO_TARGET_LANE, summonId);
        }
        boolean forecast = purchase != null && purchase.forecast();
        int scheduledRound = phase == RoundPhase.LANE_WAVE || forecast ? currentRound + 1 : currentRound;
        Monster monster = type.get().createMonster(summonContext, targetTeam.get().id(), targetLane.get().laneId(), scheduledRound);
        monster.setSenderName(player.name());
        monster.setOrigin(freeSandboxSummons ? MonsterOrigin.BUILDER_PROXY : MonsterOrigin.NORMAL_PAID);
        monster.setSummonTransaction(transactionId, gasCost, incomeGain);
        monster.applyAttackModifiers(
                TraitEffects.incomeAttackDamageMultiplier(player.traitLoadout()),
                TraitEffects.incomeAttackSpeedMultiplier(player.traitLoadout())
        );
        if (purchase != null) {
            AugmentEconomyService.applyPurchaseBody(monster, purchase);
        }
        Monster echo = forecast ? AugmentEconomyService.createForecastEcho(monster, purchase.echoRatio()) : null;
        if (!economyService.spendForSummon(player, gasCost)) {
            return SummonResult.failure(SummonResultType.NOT_ENOUGH_GAS, summonId);
        }
        job.onSummonedMonster(jobContext, type.get(), monster);
        type.get().onSummoned(summonContext, monster);
        if (phase == RoundPhase.LANE_WAVE || forecast) {
            targetLane.get().enqueueNextRoundSummonedMonster(monster);
            if (echo != null) {
                targetLane.get().enqueueNextRoundSummonedMonster(echo);
            }
        } else {
            targetLane.get().enqueueSummonedMonster(monster);
        }
        if (purchase != null) {
            if (!AugmentEconomyService.commitPurchase(player, purchase, monster)) {
                throw new IllegalStateException("Validated summon transaction changed during synchronous commit");
            }
            incomeGain = purchase.incomeGain();
            AugmentTowerService.onPaidSummon(this, playerId, transactionId, gasCost, purchase.ordnanceEligible());
        } else {
            economyService.applySummonIncome(player, incomeGain);
            player.matchStats().recordIncomeGenerated(incomeGain);
        }
        player.matchStats().recordSummonedMonster();
        player.matchStats().recordSentIncomeThreat(monster.attributionThreat());
        advancementService.recordIncomeSent(this, playerId, targetLane.get().ownerPlayer(), monster.attributionThreat());
        if (buildGuideService != null) {
            buildGuideService.recordSummon(
                    this,
                    playerId,
                    summonId,
                    gasCost,
                    incomeGain,
                    targetTeam.get().id(),
                    targetLane.get().laneId(),
                    scheduledRound
            );
        }
        return SummonResult.success(summonId, targetTeam.get().id(), targetLane.get().laneId(), scheduledRound);
    }

    public boolean upgradeGasProduction(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return false;
        }
        SemionTeam team = teams.get(player.teamId());
        PlayerEconomy economy = player.economy();
        long emeraldPerSecBefore = economy.emeraldPerSec();
        int upgradeCountBefore = economy.emeraldProductionUpgradeCount();
        long cost = economyConfig.gasProduction().upgradeCost(upgradeCountBefore);
        boolean upgraded = economyService.upgradeGasProduction(player, team);
        if (upgraded && buildGuideService != null) {
            buildGuideService.recordEmeraldProductionUpgrade(
                    this,
                    playerId,
                    economy.emeraldProductionUpgradeCount(),
                    cost,
                    Math.max(0L, economy.emeraldPerSec() - emeraldPerSecBefore)
            );
        }
        return upgraded;
    }

    public void recordTowerPlacement(UUID playerId, String towerId, GridPosition position, long cost) {
        if (buildGuideService != null) {
            buildGuideService.recordTowerPlacement(this, playerId, towerId, position, cost);
        }
    }

    public void recordTowerUpgrade(UUID playerId, String upgradeId, GridPosition position, long cost) {
        if (buildGuideService != null) {
            buildGuideService.recordTowerUpgrade(this, playerId, upgradeId, position, cost);
        }
    }

    public void recordTowerSale(UUID playerId, String towerId, GridPosition position, long refund) {
        if (buildGuideService != null) {
            buildGuideService.recordTowerSale(this, playerId, towerId, position, refund);
        }
    }

    public boolean killBoss(TeamId teamId) {
        return killBoss(null, teamId);
    }

    public boolean killBoss(MinecraftServer server, TeamId teamId) {
        SemionTeam team = teams.get(teamId);
        if (team == null || !team.active() || team.eliminated()) {
            return false;
        }
        team.laneGroup().boss().damage(Double.MAX_VALUE);
        if (!team.eliminate()) {
            return false;
        }
        if (announcedEliminations.add(teamId)) {
            recordTeamEliminated(team);
            advancementService.onTeamEliminated(server, this);
            handleTeamEliminated(server, team);
        }
        checkVictory(server);
        return true;
    }

    public boolean restorePlayerPlacement(MinecraftServer server, ServerPlayer player) {
        SemionPlayer activePlayer = players.get(player.getUUID());
        if (activePlayer != null) {
            SemionTeam team = teams.get(activePlayer.teamId());
            if (team != null && team.active() && !team.eliminated()) {
                placeActivePlayer(player, activePlayer);
            } else {
                placeSpectatorPlayer(player, spectatorIndex(player.getUUID()), activePlayer.teamId());
            }
            return true;
        }

        if (matchSpectatorIds.contains(player.getUUID())) {
            placeSpectatorPlayer(player, spectatorIndex(player.getUUID()), null);
            return true;
        }

        return false;
    }

    public boolean addLateSpectator(UUID spectatorId) {
        if (!rosterLocked || phase == RoundPhase.WAITING || phase == RoundPhase.ENDED || spectatorId == null) {
            return false;
        }
        if (players.containsKey(spectatorId) && !matchSpectatorIds.contains(spectatorId)) {
            return false;
        }
        matchSpectatorIds.add(spectatorId);
        return true;
    }

    public boolean removeMatchSpectator(UUID spectatorId) {
        if (spectatorId == null || players.containsKey(spectatorId)) {
            return false;
        }
        return matchSpectatorIds.remove(spectatorId);
    }

    public boolean addLateSpectator(UUID spectatorId, TeamId targetTeam) {
        if (!canSpectateTeam(targetTeam)) {
            return false;
        }
        return addLateSpectator(spectatorId);
    }

    public boolean addLateSpectator(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null || !addLateSpectator(player.getUUID())) {
            return false;
        }
        VanillaTeamBridge.assignSpectator(server, player);
        placeSpectatorPlayer(player, spectatorIndex(player.getUUID()), null);
        return true;
    }

    public boolean addLateSpectator(MinecraftServer server, ServerPlayer player, TeamId targetTeam) {
        if (server == null || player == null || !addLateSpectator(player.getUUID(), targetTeam)) {
            return false;
        }
        VanillaTeamBridge.assignSpectator(server, player);
        placeSpectatorPlayerAtTeam(player, spectatorIndex(player.getUUID()), targetTeam);
        return true;
    }

    public boolean addLateParticipant(
            MinecraftServer server,
            ServerPlayer player,
            AssignedParticipant participant,
            TraitLoadout traitLoadout,
            SemionJob job,
            int requestedRound
    ) {
        if (server == null || player == null || participant == null || job == null
                || !rosterLocked || phase == RoundPhase.WAITING || phase == RoundPhase.ENDED
                || requestedRound < 1 || requestedRound > 5
                || !player.getUUID().equals(participant.uuid())) {
            return false;
        }
        TraitSelectionSnapshot snapshot = new TraitSelectionSnapshot(Map.of(
                participant.uuid(), traitLoadout == null ? TraitLoadout.none() : traitLoadout
        ));
        if (!activateParticipant(participant, snapshot, job)) {
            return false;
        }

        SemionPlayer latePlayer = players.get(participant.uuid());
        latePlayer.economy().addDiamond(lateJoinCatchUpDiamond(
                waveConfig,
                requestedRound,
                participant.laneId(),
                economyConfig.startingIncome()
        ));
        if (augmentsEnabled()) {
            augmentService.onLateJoin(latePlayer, requestedRound);
        }
        if (requestedRound >= currentRound) {
            skippedWaveThroughRound.put(participant.uuid(), requestedRound);
        }
        initialSpectatorIds.remove(participant.uuid());
        matchSpectatorIds.remove(participant.uuid());
        VanillaTeamBridge.assignPlayer(server, player, participant.teamId());
        placeActivePlayer(player, latePlayer);
        job.onMatchStarted(new JobContext(this, latePlayer));
        server.getPlayerList().broadcastSystemMessage(
                SemionText.prefixedMini(lateJoinAnnouncementMarkup(participant.teamId(), participant.name())),
                false
        );
        return true;
    }

    static long lateJoinCatchUpDiamond(WaveConfig waveConfig, int requestedRound, int laneId, long startingIncome) {
        long reward = Math.max(0, startingIncome) * 5L;
        for (int round = 1; round <= Math.min(5, Math.max(0, requestedRound)); round++) {
            reward += waveConfig.configForRound(round).stream()
                    .mapToLong(config -> config.rewardBudgetForLane("lane_" + laneId))
                    .sum();
        }
        return reward;
    }

    public boolean canSpectateTeam(TeamId targetTeam) {
        return spectatorArenaForActiveTeam(targetTeam).isPresent();
    }

    public Optional<PlayerLane> playerLane(UUID playerId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return Optional.empty();
        }
        SemionTeam team = teams.get(player.teamId());
        if (team == null || !team.active() || team.eliminated()) {
            return Optional.empty();
        }
        return team.laneGroup().lane(player.laneId());
    }

    public void tick(MinecraftServer server) {
        tickCounter++;
        advancementService.tick(server, this);
        VillagerAdvStates.applyPending(this);
        if (phase != RoundPhase.WAITING && phase != RoundPhase.ENDED) {
            activeMatchTicks++;
            if (activeMatchTicks % 20 == 0) {
                economyService.tickGas(players.values(), teams, currentRound);
                // 마왕 자동 인컴 전송은 인컴 타워로 바뀌면서 꺼 둡니다.
            }
            if (TraitEffects.weeklyHolidayPayDue(activeMatchTicks)) {
                awardWeeklyHolidayPay();
            }
        }

        switch (phase) {
            case WAITING, ENDED -> {
            }
            case PREPARE_AND_SUMMON -> tickPrepare(server);
            case LANE_WAVE -> tickWave(server);
            case ROUND_PAYOUT -> tickPayout(server);
        }
    }

    private void tickPrepare(MinecraftServer server) {
        phaseTicks++;
        if (augmentsEnabled()) {
            augmentService.tick(this, server, tickCounter);
        }
        for (SemionTeam team : livingTeams()) {
            for (PlayerLane lane : team.laneGroup().lanes()) {
                lane.tickTowers();
                // 준비 단계는 lane.tick 을 돌리지 않습니다. 마왕은 이때 핫바를 준비 도구로
                // 되돌리고 스탯 분배 도구를 쥐여 줘야 하므로 여기서도 한 번 봐 줍니다.
                DemonLordService.tick(lane, players);
            }
        }
        if (phaseTicks % 80 == 0) {
            showLaneIndicators(server);
        }
        if (phaseTicks >= currentPrepareDurationTicks) {
            startWavePhase(server);
        }
    }

    private void startWavePhase(MinecraftServer server) {
        if (augmentsEnabled()) {
            augmentService.expire(this);
            for (SemionPlayer player : players.values()) {
                AugmentEconomyService.endPrepare(player, currentRound);
                playerLane(player.uuid()).ifPresent(lane -> lane.assignAugmentSnapshot(player.augments().snapshot()));
            }
        }
        phase = RoundPhase.LANE_WAVE;
        phaseTicks = 0;
        completedWaveDurationTicks = 0;
        finalDefenseForcedThisRound = false;
        currentWaveTeamIds.clear();
        RoundWaveConfig roundWave = selectedRoundWave;
        for (SemionTeam team : livingTeams()) {
            currentWaveTeamIds.add(team.id());
            team.laneGroup().setCurrentRound(currentRound);
            for (PlayerLane lane : team.laneGroup().lanes()) {
                boolean skipWave = skippedWaveThroughRound.getOrDefault(lane.ownerPlayer(), 0) >= currentRound;
                SemionPlayer player = players.get(lane.ownerPlayer());
                if (!skipWave && player != null) {
                    roundKillBaselines.put(player.uuid(), player.matchStats().monsterKills());
                }
                if (!skipWave && roundWave != null && !waveSpawnDisabledTeams.contains(team.id())
                        && !roundWave.entriesForLane("lane_" + lane.laneId()).isEmpty()) {
                    recordBuilderRoundAttempt(lane.ownerPlayer(), currentRound);
                }
                if (!skipWave) {
                    lane.markWaveStarted(currentRound);
                }
            }
            enqueueWave(team, roundWave);
        }
        dispatchIncomeTowers();
        VillagerAdvStates.onWaveStarted(this, currentRound);
    }

    /**
     * 준비 시간이 끝날 때 인컴 타워마다 유닛을 한 마리씩 적 레인으로 보냅니다. 타워는 그대로 남습니다.
     *
     * <p>타워에 지정한 팀이 살아 있으면 그 팀으로, 아니면 소환 몹과 같은 규칙(팀장 지정 팀 → 무작위 적 팀)으로
     * 보냅니다. 레인은 소환 몹의 인컴 레인 배분 규칙을 따릅니다.
     */
    private void dispatchIncomeTowers() {
        IncomeTowerBalance.WaveScale scale = IncomeTowerBalance.waveScale(waveConfig, currentRound);
        java.util.Random guardRandom = new java.util.Random();
        for (SemionTeam team : livingTeams()) {
            for (PlayerLane lane : team.laneGroup().lanes()) {
                for (Tower tower : List.copyOf(lane.towers())) {
                    if (!(tower instanceof IncomeTower incomeTower) || tower.isTemporaryCopy()) {
                        continue;
                    }
                    SemionPlayer owner = players.get(tower.ownerPlayer());
                    if (owner == null) {
                        continue;
                    }
                    var demonLord = kim.biryeong.semiontd.tower.demonlord.DemonLordStates.get(owner.uuid());
                    if (demonLord != null && demonLord.loadout().hasPassive(
                            kim.biryeong.semiontd.tower.demonlord.DemonLordPassive.INVASION_GUARD)) {
                        // 침공군 호위: 적 레인으로 보내는 대신 무작위 아군 라인을 이 웨이브 동안 지킵니다.
                        IncomeTowerService.createDispatch(this, owner, incomeTower, owner.teamId(), lane.laneId(), scale)
                                .ifPresent(unit -> kim.biryeong.semiontd.tower.demonlord.DemonLordPassives.deployInvasionGuard(
                                        lane, incomeTower.type(), unit, currentRound, guardRandom));
                        continue;
                    }
                    // 보낼 팀은 소환 몹과 같은 규칙(팀장 지정 팀 → 무작위 적 팀)으로 정합니다.
                    Optional<SemionTeam> targetTeam = targetTeamForSummon(owner.teamId());
                    Optional<PlayerLane> targetLane = targetTeam.flatMap(this::targetLaneForSummon);
                    if (targetTeam.isEmpty() || targetLane.isEmpty()) {
                        continue;
                    }
                    IncomeTowerService.createDispatch(this, owner, incomeTower, targetTeam.get().id(),
                            targetLane.get().laneId(), scale).ifPresent(monster -> {
                        monster.setSenderName(owner.name());
                        monster.setOrigin(MonsterOrigin.NORMAL_PAID);
                        monster.applyAttackModifiers(
                                TraitEffects.incomeAttackDamageMultiplier(owner.traitLoadout()),
                                TraitEffects.incomeAttackSpeedMultiplier(owner.traitLoadout())
                        );
                        targetLane.get().enqueueSummonedMonster(monster);
                        owner.matchStats().recordSummonedMonster();
                        owner.matchStats().recordSentIncomeThreat(monster.attributionThreat());
                    });
                }
            }
        }
    }

    private void tickWave(MinecraftServer server) {
        phaseTicks++;
        if (!finalDefenseForcedThisRound && phaseTicks >= DEFAULT_WAVE_FINAL_DEFENSE_TICKS) {
            forceFinalDefenseForLivingTeams();
            finalDefenseForcedThisRound = true;
        }
        for (SemionTeam team : teams.values()) {
            team.tick(server, economyService, players, monsterScalingConfig, phaseTicks);
            if (team.active() && team.eliminated() && announcedEliminations.add(team.id())) {
                recordTeamEliminated(team);
                advancementService.onTeamEliminated(server, this);
                handleTeamEliminated(server, team);
            }
        }
        if (checkVictory(server)) {
            return;
        }
        if (currentWaveTeamIds.stream().allMatch(this::isCurrentWaveTeamResolved)) {
            clearTranscendenceEffects();
            completedWaveDurationTicks = phaseTicks;
            phase = RoundPhase.ROUND_PAYOUT;
            phaseTicks = 0;
        }
    }

    private void clearTranscendenceEffects() {
        for (SemionTeam team : teams.values()) {
            for (PlayerLane lane : team.laneGroup().lanes()) {
                lane.clearTranscendence();
            }
        }
    }

    private boolean isCurrentWaveTeamResolved(TeamId teamId) {
        SemionTeam team = teams.get(teamId);
        return team == null || team.isRoundResolved();
    }

    private void forceFinalDefenseForLivingTeams() {
        for (SemionTeam team : livingTeams()) {
            team.laneGroup().forceFinalDefense();
        }
    }

    private void tickPayout(MinecraftServer server) {
        if (tutorialFinalDefenseExplanation) {
            return;
        }
        recordBuilderRoundResults(currentRound);
        advancementService.onRoundCompleted(server, this, currentRound);
        VillagerAdvStates.onWaveCleared(this, currentRound);
        notifyRoundEnded(currentRound);
        if (augmentsEnabled()) {
            for (SemionPlayer player : players.values()) {
                playerLane(player.uuid()).ifPresent(lane -> AugmentCombat.settleWave(lane, currentRound));
            }
            AugmentTowerService.settleRound(this, true);
        }
        economyService.payRoundIncome(currentRound, players.values(), teams);
        recordRoundMetrics(currentRound, completedWaveDurationTicks);
        currentWaveTeamIds.clear();
        currentRound++;
        tickLeaderCooldowns();
        startPreparePhase(server);
    }

    private void startPreparePhase(MinecraftServer server) {
        beforeBalancePrepare.run();
        phase = RoundPhase.PREPARE_AND_SUMMON;
        phaseTicks = 0;
        augmentSelectionDurationTicks = 0;
        skippedWaveThroughRound.entrySet().removeIf(entry -> entry.getValue() < currentRound);
        selectedRoundWave = waveConfig.selectForRound(currentRound, random).orElse(null);
        for (SemionTeam team : livingTeams()) {
            team.resetForRound();
        }
        advancementService.onRoundStarted(server, this);
        prepareActivePlayers(server);
        notifyRoundStarted(currentRound);
        currentPrepareDurationTicks = DEFAULT_PREPARE_TICKS;
        if (augmentsEnabled()) {
            for (SemionPlayer player : players.values()) {
                player.augments().beginPrepare(currentRound);
                AugmentEconomyService.beginPrepare(player, currentRound);
                playerLane(player.uuid()).ifPresent(lane -> lane.assignAugmentSnapshot(player.augments().snapshot()));
            }
            AugmentTowerService.beginPrepare(this);
            if (augmentService.onPrepare(this, server, tickCounter)) {
                extendAugmentPreparation(tickCounter + AugmentService.PREPARE_TICKS);
            }
        }
        if (!sandboxMode && !tutorialMode && !lateJoinDisabledAnnounced && currentRound > 5) {
            lateJoinDisabledAnnounced = true;
            server.getPlayerList().broadcastSystemMessage(
                    SemionText.prefixedPlain("5라운드가 지나 중도 참여가 비활성화되었습니다."),
                    false
            );
        }
        announceEmeraldIncomeBoostIfNeeded(server);
        if (buildGuideService != null) {
            buildGuideService.onPreparePhaseStarted(server, this, currentRound);
        }
    }

    private void announceEmeraldIncomeBoostIfNeeded(MinecraftServer server) {
        if (server == null || emeraldIncomeBoostAnnounced || !economyConfig.emeraldIncomeBoost().activeForRound(currentRound)) {
            return;
        }
        emeraldIncomeBoostAnnounced = true;
        Set<UUID> recipientIds = new HashSet<>(players.keySet());
        recipientIds.addAll(matchSpectatorIds);
        for (UUID playerId : recipientIds) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                SemionTitleService.showEmeraldIncomeBoostActivated(player);
            }
        }
    }

    private void enqueueWave(SemionTeam team, RoundWaveConfig round) {
        if (team == null || round == null || waveSpawnDisabledTeams.contains(team.id())) {
            return;
        }

        for (PlayerLane lane : team.laneGroup().lanes()) {
            if (skippedWaveThroughRound.getOrDefault(lane.ownerPlayer(), 0) >= currentRound) {
                continue;
            }
            String laneKey = "lane_" + lane.laneId();
            lane.enqueueWave(round.entriesForLane(laneKey), round.spawnMode(), round.spawnIntervalTicks(),
                    round.rewardBudgetForLane(laneKey), round.templateId());
        }
    }

    private void recordBuilderRoundAttempt(UUID playerId, int round) {
        if (playerId == null || round <= 0) {
            return;
        }
        attemptedRoundsByPlayer.computeIfAbsent(playerId, ignored -> new HashSet<>()).add(round);
    }

    private void recordBuilderRoundResults(int round) {
        if (round <= 0) {
            return;
        }
        for (SemionTeam team : teams.values()) {
            for (PlayerLane lane : team.laneGroup().lanes()) {
                UUID playerId = lane.ownerPlayer();
                Set<Integer> attemptedRounds = attemptedRoundsByPlayer.get(playerId);
                if (attemptedRounds == null || !attemptedRounds.contains(round)) {
                    continue;
                }
                if (!team.eliminated() && lane.clearedThisRound()
                        && !lane.leakedThisRound() && !lane.laneDefenseBroken()) {
                    clearedRoundsByPlayer.computeIfAbsent(playerId, ignored -> new HashSet<>()).add(round);
                }
            }
        }
    }

    private static List<Integer> recordedRounds(Map<UUID, Set<Integer>> roundsByPlayer, UUID playerId) {
        Set<Integer> rounds = roundsByPlayer.get(playerId);
        if (rounds == null || rounds.isEmpty()) {
            return List.of();
        }
        return rounds.stream().sorted().toList();
    }

    private void recordRoundMetrics(int round, int waveDurationTicks) {
        for (UUID playerId : List.copyOf(roundKillBaselines.keySet())) {
            Long killBaseline = roundKillBaselines.remove(playerId);
            SemionPlayer player = players.get(playerId);
            SemionTeam team = player == null ? null : teams.get(player.teamId());
            PlayerLane lane = team == null
                    ? null
                    : team.laneGroup().lane(player.laneId()).orElse(null);
            if (killBaseline == null || player == null || lane == null) {
                continue;
            }

            if (augmentsEnabled()) {
                AugmentCombat.captureRoundEnd(lane, round);
                player.augmentTelemetry().recordLane(new AugmentTelemetrySnapshot.LaneRoundSample(
                        round, lane.leakedThisRound(), lane.leakedThreatThisRound(), lane.leakedCountThisRound()));
            }

            List<TowerRoundMetricsSnapshot> towerMetrics = lane.roundTowerMetrics();
            List<TowerRoundMetricsSnapshot> builderTowerMetrics = towerMetrics.stream()
                    .filter(metrics -> !DEMON_LORD_METRICS_ID.equals(metrics.towerTypeId()))
                    .filter(metrics -> ProductionTowerCatalog.find(metrics.towerTypeId())
                            .map(entry -> entry.availability() == ProductionTowerCatalog.Availability.JOB).orElse(true))
                    .toList();
            int firstCombatTick = towerMetrics.stream()
                    .mapToInt(TowerRoundMetricsSnapshot::firstCombatTick)
                    .filter(tick -> tick >= 0)
                    .min()
                    .orElse(-1);
            int lastCombatTick = towerMetrics.stream()
                    .mapToInt(TowerRoundMetricsSnapshot::lastCombatTick)
                    .max()
                    .orElse(-1);
            PlayerEconomy economy = player.economy();
            MonsterSupportMetrics.Snapshot utilitySupport = teams.values().stream()
                    .flatMap(otherTeam -> otherTeam.laneGroup().lanes().stream())
                    .map(otherLane -> otherLane.utilitySupportMetrics(playerId))
                    .reduce(MonsterSupportMetrics.Snapshot.empty(), MonsterSupportMetrics.Snapshot::plus);
            roundMetricsByPlayer.computeIfAbsent(playerId, ignored -> new ArrayList<>()).add(
                    new PlayerRoundMetricsSnapshot(
                            round,
                            waveDurationTicks,
                            firstCombatTick < 0 ? 0 : lastCombatTick - firstCombatTick + 1,
                            builderTowerMetrics.stream().mapToInt(TowerRoundMetricsSnapshot::startCount).sum(),
                            builderTowerMetrics.stream().mapToInt(TowerRoundMetricsSnapshot::endAliveCount).sum(),
                            builderTowerMetrics.stream().mapToInt(TowerRoundMetricsSnapshot::deathCount).sum(),
                            economy.emeraldProductionUpgradeCount(),
                            economy.emeraldPerSec(),
                            economy.income(),
                            economy.emerald(),
                            economy.diamond(),
                            economy.towerLimitPurchaseCount(),
                            player.matchStats().monsterKills() - killBaseline,
                            towerMetrics,
                            utilitySupport,
                            lane.naturalWaveSupportMetrics(),
                            lane.waveSupportMetrics(),
                            lane.waveTemplateId(),
                            lane.naturalWaveCount(),
                            lane.naturalWaveStartingHealth(),
                            augmentsEnabled() ? new AugmentEconomyMetricsSnapshot(
                                    player.economyAugments().diamondGranted(), player.economyAugments().incomeGranted(),
                                    player.economyAugments().incomeForgone(), player.economyAugments().payoutWithheld()) : null
                    )
            );
        }
        teams.values().forEach(team -> team.laneGroup().lanes().forEach(PlayerLane::clearRoundMonsterMetrics));
    }

    private List<TowerCompositionEntry> finalTowerComposition(SemionPlayer player) {
        SemionTeam team = teams.get(player.teamId());
        return team == null
                ? List.of()
                : team.finalTowerComposition(player.uuid(), player.laneId());
    }

    private boolean checkVictory(MinecraftServer server) {
        List<SemionTeam> living = livingTeams();
        if (living.size() <= 1 && phase != RoundPhase.WAITING) {
            if (augmentsEnabled()) {
                AugmentTowerService.settleRound(this, false);
            }
            players.values().forEach(AugmentEconomyService::close);
            recordBuilderRoundResults(currentRound);
            recordRoundMetrics(currentRound, phase == RoundPhase.LANE_WAVE ? phaseTicks : 0);
            advancementService.onRoundCompleted(server, this, currentRound);
            if (endedAtEpochMillis == 0L) {
                endedAtEpochMillis = System.currentTimeMillis();
            }
            phase = RoundPhase.ENDED;
            return true;
        }
        return false;
    }

    private List<SemionTeam> livingTeams() {
        return teams.values().stream()
                .filter(SemionTeam::active)
                .filter(team -> !team.eliminated())
                .toList();
    }

    private List<TeamMatchResult> teamResults(Set<TeamId> winningTeams) {
        List<TeamMatchResult> results = new ArrayList<>();
        List<SemionTeam> living = livingTeams().stream()
                .sorted(Comparator.comparing(SemionTeam::id))
                .toList();
        for (SemionTeam team : living) {
            results.add(new TeamMatchResult(
                    team.id(),
                    1,
                    winningTeams.contains(team.id()) ? MatchResultGroup.WIN_GROUP : MatchResultGroup.DRAW_OR_UNRATED,
                    1.0,
                    -1,
                    -1,
                    bossDamageTaken(team)
            ));
        }

        int placement = living.isEmpty() ? 1 : living.size() + 1;
        MatchResultGroup eliminatedResultGroup = winningTeams.isEmpty()
                ? MatchResultGroup.DRAW_OR_UNRATED
                : MatchResultGroup.LOSS_GROUP;
        for (int index = eliminationOrder.size() - 1; index >= 0; index--) {
            TeamEliminationRecord record = eliminationOrder.get(index);
            int resultPlacement = winningTeams.isEmpty() ? 1 : placement++;
            results.add(new TeamMatchResult(
                    record.teamId(),
                    resultPlacement,
                    eliminatedResultGroup,
                    winningTeams.isEmpty() ? 0.0 : placementWeight(resultPlacement),
                    record.round(),
                    record.tick(),
                    record.bossDamageTaken()
            ));
        }
        return List.copyOf(results);
    }

    private static double placementWeight(int placement) {
        return placement <= 1 ? 1.0 : 1.0 / placement;
    }

    private void recordTeamEliminated(SemionTeam team) {
        eliminationOrder.add(new TeamEliminationRecord(
                team.id(),
                currentRound,
                tickCounter,
                bossDamageTaken(team)
        ));
    }

    private static double bossDamageTaken(SemionTeam team) {
        return Math.max(0.0, team.laneGroup().boss().maxHealth() - team.laneGroup().boss().health());
    }

    void assignTeamLeadersFromParticipants(List<AssignedParticipant> activeParticipants) {
        for (SemionTeam team : teams.values()) {
            if (!team.active() || team.eliminated()) {
                continue;
            }
            activeParticipants.stream()
                    .filter(participant -> participant.teamId() == team.id())
                    .filter(participant -> players.containsKey(participant.uuid()))
                    .min(Comparator.comparingInt(AssignedParticipant::displayElo).reversed()
                            .thenComparingInt(AssignedParticipant::laneId))
                    .ifPresent(participant -> team.setLeader(participant.uuid()));
        }
    }

    public void announceTeamLeaders(MinecraftServer server) {
        for (SemionTeam team : teams.values()) {
            team.leaderPlayerId()
                    .map(players::get)
                    .map(player -> teamLeaderAnnouncementMarkup(team.id(), player.name()))
                    .map(SemionText::prefixedMini)
                    .ifPresent(message -> server.getPlayerList().broadcastSystemMessage(message, false));
        }
    }

    static String teamLeaderAnnouncementMarkup(TeamId teamId, String playerName) {
        return "<white>" + teamId.name() + " 팀장: </white>" + teamColoredNameMarkup(teamId, playerName);
    }

    static String lateJoinAnnouncementMarkup(TeamId teamId, String playerName) {
        return teamColoredNameMarkup(teamId, playerName)
                + "님이 " + teamColoredNameMarkup(teamId, teamId.name()) + "에 참가하셨습니다!";
    }

    private static String teamColoredNameMarkup(TeamId teamId, String playerName) {
        String color = switch (teamId) {
            case RED -> "red";
            case BLUE -> "blue";
            case GREEN -> "green";
            case YELLOW -> "yellow";
            case PURPLE -> "light_purple";
            case AQUA -> "aqua";
        };
        return "<" + color + ">" + MiniMessage.miniMessage().escapeTags(playerName) + "</" + color + ">";
    }

    public LeaderTargetResult setLeaderTarget(UUID playerId, TeamId targetTeamId) {
        SemionPlayer player = players.get(playerId);
        if (player == null) {
            return LeaderTargetResult.PLAYER_NOT_IN_GAME;
        }
        SemionTeam senderTeam = teams.get(player.teamId());
        if (senderTeam == null || senderTeam.leaderTargeting().isEmpty() || !senderTeam.hasLeader(playerId)) {
            return LeaderTargetResult.NOT_TEAM_LEADER;
        }
        if (targetTeamId == null) {
            return LeaderTargetResult.INVALID_TARGET_TEAM;
        }
        if (targetTeamId == player.teamId()) {
            return LeaderTargetResult.TARGET_SELF_TEAM;
        }
        SemionTeam targetTeam = teams.get(targetTeamId);
        if (targetTeam == null || !targetTeam.active() || targetTeam.eliminated()) {
            return LeaderTargetResult.TARGET_TEAM_NOT_ALIVE;
        }
        LeaderTargetingState leaderTargeting = senderTeam.leaderTargeting().orElseThrow();
        if (!leaderTargeting.canUse()) {
            return LeaderTargetResult.COOLDOWN_ACTIVE;
        }
        if (activeLeaderTargetCount(targetTeamId, senderTeam.id()) >= leaderTargetingConfig.maxTargetingTeamsPerTarget()) {
            return LeaderTargetResult.TARGET_TEAM_ALREADY_DESIGNATED;
        }
        leaderTargeting.use(
                targetTeamId,
                currentRound,
                LEADER_TARGET_COOLDOWN_ROUNDS,
                leaderTargetingConfig.activeTargetRounds()
        );
        return LeaderTargetResult.SUCCESS;
    }

    private long activeLeaderTargetCount(TeamId targetTeamId, TeamId excludingSenderTeamId) {
        return livingTeams().stream()
                .filter(team -> team.id() != excludingSenderTeamId)
                .map(SemionTeam::leaderTargeting)
                .flatMap(Optional::stream)
                .flatMap(state -> state.targetTeamId().stream())
                .filter(targetTeamId::equals)
                .count();
    }

    void tickLeaderCooldowns() {
        for (SemionTeam team : livingTeams()) {
            team.leaderTargeting().ifPresent(LeaderTargetingState::tickRoundCooldown);
        }
    }

    Optional<SemionTeam> targetTeamForSummon(TeamId senderTeam) {
        SemionTeam team = teams.get(senderTeam);
        if (selfTargetIncomeSummons && team != null && team.active() && !team.eliminated()) {
            return Optional.of(team);
        }
        if (team != null) {
            Optional<LeaderTargetingState> leaderTargeting = team.leaderTargeting();
            if (leaderTargeting.isPresent() && leaderTargeting.get().targetTeamId().isPresent()) {
                TeamId targetTeamId = leaderTargeting.get().targetTeamId().orElseThrow();
                SemionTeam targetTeam = teams.get(targetTeamId);
                if (targetTeam != null && targetTeam.active() && !targetTeam.eliminated() && targetTeam.id() != senderTeam) {
                    return Optional.of(targetTeam);
                }
                leaderTargeting.get().clearTarget();
            }
        }
        return randomTargetTeam(senderTeam);
    }

    private Optional<SemionTeam> randomTargetTeam(TeamId senderTeam) {
        List<SemionTeam> candidates = livingTeams().stream()
                .filter(team -> team.id() != senderTeam)
                .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(candidates.get(random.nextInt(candidates.size())));
    }

    Optional<PlayerLane> targetLaneForSummon(SemionTeam team) {
        List<PlayerLane> lanes = team.laneGroup().lanes();
        if (lanes.isEmpty()) {
            return Optional.empty();
        }
        return incomeLaneRoutingPolicy.select(lanes);
    }

    private boolean activateParticipant(AssignedParticipant participant, TraitSelectionSnapshot traitSnapshot) {
        return activateParticipant(participant, traitSnapshot, selectedJobOrDefault(participant.uuid()));
    }

    private boolean activateParticipant(
            AssignedParticipant participant,
            TraitSelectionSnapshot traitSnapshot,
            SemionJob job
    ) {
        if (players.containsKey(participant.uuid())) {
            return false;
        }

        SemionTeam team = teams.get(participant.teamId());
        if (team == null || !team.active() || team.eliminated() || team.memberIds().size() >= SemionTeam.MAX_PLAYERS) {
            return false;
        }

        Optional<TeamArena> teamArena = arena.teamArena(participant.teamId());
        if (teamArena.isEmpty()) {
            return false;
        }

        Optional<LaneRegionLayout> laneLayout = teamArena.get().layout().lane(participant.laneId());
        if (laneLayout.isEmpty()) {
            return false;
        }

        SemionPlayer player = new SemionPlayer(
                participant.uuid(),
                participant.name(),
                participant.teamId(),
                participant.laneId(),
                new PlayerEconomy(economyConfig)
        );
        player.assignJob(job);
        if (augmentsEnabled()) {
            player.augmentTelemetry().bindClock(() -> tickCounter, () -> currentRound);
            player.augments().initialize(augmentSeed, augmentConfig, augmentRarities);
        }
        player.assignTraitLoadout(traitSnapshot.loadoutOrDefault(participant.uuid()));
        applyJobStartingEconomy(player, job);
        applyTraitStartingEconomy(player);
        job.onSelected(new JobContext(this, player));
        if (!team.addPlayer(player, teamArena.get().world(), laneLayout.get())) {
            return false;
        }
        team.laneGroup().lane(participant.laneId())
                .ifPresent(lane -> {
                    lane.assignTraitLoadout(player.traitLoadout());
                    if (augmentsEnabled()) {
                        lane.assignAugmentTelemetry(player.augmentTelemetry());
                    }
                });
        players.put(participant.uuid(), player);
        return true;
    }

    private void placeActivePlayers(MinecraftServer server, List<AssignedParticipant> activeParticipants) {
        for (AssignedParticipant participant : activeParticipants) {
            ServerPlayer player = server.getPlayerList().getPlayer(participant.uuid());
            if (player == null) {
                continue;
            }
            SemionPlayer activePlayer = players.get(participant.uuid());
            if (activePlayer != null) {
                placeActivePlayer(player, activePlayer);
            }
        }
    }

    private void placeActivePlayer(ServerPlayer player, SemionPlayer activePlayer) {
        arena.teamArena(activePlayer.teamId()).ifPresent(teamArena -> {
            Vec3 position = StartPlacement.activePlayerSpawn(teamArena.layout(), activePlayer.laneId());
            player.setGameMode(GameType.ADVENTURE);
            player.teleport(PlayerTeleportTransitions.preservingFacing(teamArena.world(), position, Vec3.ZERO, player));
            SemionSidebarHudService.refreshPlayerHud(player);
            if (sandboxMode) {
                SemionHotbarService.grantSandboxTools(player);
            } else {
                SemionHotbarService.grantMatchTools(player);
            }
            if (!sandboxMode && !tutorialMode && teams.get(activePlayer.teamId()).hasLeader(activePlayer.uuid())) {
                SemionHotbarService.grantLeaderTool(player);
            }
            if (augmentsEnabled()) {
                kim.biryeong.semiontd.augment.AugmentTargetTool.grant(player, activePlayer.augments(),
                        playerLane(activePlayer.uuid()).orElse(null));
            }
            setFlight(player, true);
            playerLane(activePlayer.uuid()).ifPresent(lane -> SemionLaneIndicatorService.showLane(player, lane));
        });
    }

    private static void setFlight(ServerPlayer player, boolean enabled) {
        player.getAbilities().mayfly = enabled;
        player.getAbilities().flying = enabled;
        player.onUpdateAbilities();
    }

    private void sendTowerControlHint(MinecraftServer server) {
        if (tutorialMode) {
            return;
        }
        for (SemionPlayer activePlayer : players.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(activePlayer.uuid());
            if (player != null) {
                player.sendSystemMessage(SemionText.prefixedMini(
                        "<yellow>나침반</yellow>을 우클릭해서 <aqua>타워 설치</aqua> 창을 여세요."
                ));
            }
        }
    }

    private void placeSpectators(MinecraftServer server, Set<UUID> spectatorIdSet) {
        int spectatorIndex = 0;
        for (UUID spectatorId : spectatorIdSet.stream().sorted().toList()) {
            ServerPlayer player = server.getPlayerList().getPlayer(spectatorId);
            if (player == null) {
                continue;
            }
            placeSpectatorPlayer(player, spectatorIndex++, null);
        }
    }

    private void placeSpectatorPlayer(ServerPlayer player, int spectatorIndex, TeamId fallbackTeam) {
        spectatorArena(fallbackTeam).ifPresent(teamArena -> {
            Vec3 position = StartPlacement.spectatorSpawn(teamArena.layout(), spectatorIndex);
            player.setGameMode(GameType.SPECTATOR);
            player.teleport(PlayerTeleportTransitions.preservingFacing(teamArena.world(), position, Vec3.ZERO, player));
            SemionSidebarHudService.refreshPlayerHud(player);
            SemionHotbarService.clearMatchTools(player);
        });
    }

    private void placeSpectatorPlayerAtTeam(ServerPlayer player, int spectatorIndex, TeamId targetTeam) {
        spectatorArenaForActiveTeam(targetTeam).ifPresent(teamArena -> {
            Vec3 position = StartPlacement.spectatorSpawn(teamArena.layout(), spectatorIndex);
            player.setGameMode(GameType.SPECTATOR);
            player.teleport(PlayerTeleportTransitions.preservingFacing(teamArena.world(), position, Vec3.ZERO, player));
            SemionSidebarHudService.refreshPlayerHud(player);
            SemionHotbarService.clearMatchTools(player);
        });
    }

    private Optional<TeamArena> spectatorArenaForActiveTeam(TeamId targetTeam) {
        if (!rosterLocked || phase == RoundPhase.WAITING || phase == RoundPhase.ENDED || targetTeam == null) {
            return Optional.empty();
        }
        SemionTeam team = teams.get(targetTeam);
        if (team == null || !team.active() || team.eliminated()) {
            return Optional.empty();
        }
        return arena.teamArena(targetTeam);
    }

    private Optional<TeamArena> spectatorArena(TeamId fallbackTeam) {
        Optional<TeamArena> livingArena = teams.values().stream()
                .filter(SemionTeam::active)
                .filter(team -> !team.eliminated())
                .map(SemionTeam::id)
                .map(arena::teamArena)
                .flatMap(Optional::stream)
                .findFirst();
        if (livingArena.isPresent()) {
            return livingArena;
        }
        if (fallbackTeam != null) {
            Optional<TeamArena> fallbackArena = arena.teamArena(fallbackTeam);
            if (fallbackArena.isPresent()) {
                return fallbackArena;
            }
        }
        return teams.values().stream()
                .filter(SemionTeam::active)
                .map(SemionTeam::id)
                .map(arena::teamArena)
                .flatMap(Optional::stream)
                .findFirst();
    }

    private int spectatorIndex(UUID spectatorId) {
        List<UUID> ordered = matchSpectatorIds.stream().sorted().toList();
        int index = ordered.indexOf(spectatorId);
        return Math.max(0, index);
    }

    private void spawnBossesForActiveTeams(Set<TeamId> activeTeams) {
        for (TeamId teamId : activeTeams) {
            Optional<TeamArena> teamArena = arena.teamArena(teamId);
            Optional<SemionTeam> team = Optional.ofNullable(teams.get(teamId));
            if (teamArena.isEmpty() || team.isEmpty()) {
                continue;
            }
            team.get().laneGroup().spawnBossEntity(teamArena.get().world(), teamArena.get().layout().bossSpawn());
        }
    }

    private void handleTeamEliminated(MinecraftServer server, SemionTeam team) {
        if (sandboxMode || tutorialMode) {
            notifySandboxTeamEliminated(server, team);
            return;
        }
        for (UUID memberId : team.memberIds()) {
            matchSpectatorIds.add(memberId);
            SemionPlayer eliminated = players.get(memberId);
            if (eliminated != null) {
                AugmentEconomyService.close(eliminated);
            }
            if (server == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(memberId);
            if (player == null) {
                continue;
            }
            DemonLordService.cleanupPlayer(player);
            VanillaTeamBridge.assignSpectator(server, player);
            placeSpectatorPlayer(player, spectatorIndex(memberId), team.id());
            player.sendSystemMessage(SemionText.prefixedPlain("소속 팀이 탈락했습니다. 관전 모드로 전환됩니다."));
        }
        for (UUID memberId : team.memberIds()) {
            SemionPlayer semionPlayer = players.get(memberId);
            if (semionPlayer != null) {
                semionPlayer.job().ifPresent(job -> job.onEliminated(new JobContext(this, semionPlayer)));
            }
        }

        if (server != null) {
            server.getPlayerList().broadcastSystemMessage(
                    SemionText.prefixedMini("<red>" + team.id().name() + "</red> 팀이 탈락했습니다."),
                    false
            );
        }
    }

    private void notifySandboxTeamEliminated(MinecraftServer server, SemionTeam team) {
        if (server == null) {
            return;
        }
        for (UUID memberId : team.memberIds()) {
            ServerPlayer player = server.getPlayerList().getPlayer(memberId);
            if (player != null) {
                String message = tutorialMode
                        ? "튜토리얼 보스가 쓰러졌습니다. /튜토리얼 다시로 재도전하세요."
                        : "샌드박스 팀이 탈락했습니다. /semiontd sandbox reset으로 다시 시작할 수 있습니다.";
                player.sendSystemMessage(SemionText.prefixedPlain(message));
            }
        }
    }

    private void applyJobStartingEconomy(SemionPlayer player, SemionJob job) {
        JobContext context = new JobContext(this, player);
        PlayerEconomy economy = player.economy();
        economy.overrideStartingValues(
                job.modifyStartingMineral(context, economy.mineral()),
                job.modifyStartingGas(context, economy.gas()),
                job.modifyStartingIncome(context, economy.income()),
                job.modifyStartingGasPerSec(context, economy.gasPerSec())
        );
    }

    private void applyTraitStartingEconomy(SemionPlayer player) {
        PlayerEconomy economy = player.economy();
        TraitContext context = new TraitContext(this, player);
        long mineral = economy.mineral();
        long gas = economy.gas();
        long income = economy.income();
        long gasPerSec = economy.gasPerSec();
        mineral += TraitEffects.startingMineralBonus(player.traitLoadout());
        for (TraitSlot slot : TraitSlot.values()) {
            ResourceLocation traitId = player.traitLoadout().traitId(slot);
            Optional<SemionTrait> trait = TraitRegistry.find(traitId);
            if (trait.isEmpty()) {
                continue;
            }
            mineral = trait.get().modifyStartingMineral(context, slot, mineral);
            gas = trait.get().modifyStartingGas(context, slot, gas);
            income = trait.get().modifyStartingIncome(context, slot, income);
            gasPerSec = trait.get().modifyStartingGasPerSec(context, slot, gasPerSec);
        }
        economy.overrideStartingValues(mineral, gas, income, gasPerSec);
    }

    private void prepareActivePlayers(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (SemionPlayer activePlayer : players.values()) {
            SemionTeam team = teams.get(activePlayer.teamId());
            if (team == null || !team.active() || team.eliminated()) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(activePlayer.uuid());
            if (player != null) {
                placeActivePlayer(player, activePlayer);
            }
        }
    }

    private void showLaneIndicators(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (SemionPlayer activePlayer : players.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(activePlayer.uuid());
            if (player != null) {
                playerLane(activePlayer.uuid()).ifPresent(lane -> SemionLaneIndicatorService.showLane(player, lane));
            }
        }
    }

    private void notifyMatchStarted() {
        for (SemionPlayer player : players.values()) {
            player.job().ifPresent(job -> job.onMatchStarted(new JobContext(this, player)));
        }
    }

    private void notifyRoundStarted(int round) {
        for (SemionPlayer player : players.values()) {
            SemionTeam team = teams.get(player.teamId());
            if (team != null && team.active() && !team.eliminated()) {
                player.job().ifPresent(job -> job.onRoundStarted(new JobContext(this, player), round));
                notifyTraitRoundStarted(player, round);
                awardPerformanceBonus(player, round);
            }
        }
    }

    private void notifyRoundEnded(int round) {
        for (SemionPlayer player : players.values()) {
            SemionTeam team = teams.get(player.teamId());
            if (team != null && team.active() && !team.eliminated()) {
                player.job().ifPresent(job -> job.onRoundEnded(new JobContext(this, player), round));
                notifyTraitRoundEnded(player, round);
                awardCleanLaneBonus(player, round);
            }
        }
    }

    private void awardCleanLaneBonus(SemionPlayer player, int round) {
        if (!clearedRoundsByPlayer.getOrDefault(player.uuid(), Set.of()).contains(round)) {
            return;
        }
        long bonus = TraitEffects.cleanLaneBonus(player.traitLoadout(), player.economy().income());
        if (bonus > 0) {
            player.economy().addMineral(bonus);
        }
    }

    private void awardWeeklyHolidayPay() {
        for (SemionPlayer player : players.values()) {
            SemionTeam team = teams.get(player.teamId());
            if (team == null || !team.active() || team.eliminated()) {
                continue;
            }
            long bonus = TraitEffects.weeklyHolidayPay(player.traitLoadout(), player.economy().income());
            if (bonus > 0L) {
                player.economy().addDiamond(bonus);
            }
        }
    }

    private void awardPerformanceBonus(SemionPlayer player, int round) {
        long bonus = TraitEffects.performanceBonus(
                player.traitLoadout(),
                teamIncome(players.values(), player.teamId()),
                round
        );
        if (bonus > 0L) {
            player.economy().addEmerald(bonus, economyConfig.emeraldCapForRound(round));
        }
    }

    static long teamIncome(Collection<SemionPlayer> players, TeamId teamId) {
        if (players == null || teamId == null) {
            return 0L;
        }
        return players.stream()
                .filter(teammate -> teammate.teamId() == teamId)
                .mapToLong(teammate -> teammate.economy().income())
                .sum();
    }

    private void notifyTraitRoundStarted(SemionPlayer player, int round) {
        TraitContext context = new TraitContext(this, player);
        for (TraitSlot slot : TraitSlot.values()) {
            TraitRegistry.find(player.traitLoadout().traitId(slot))
                    .ifPresent(trait -> trait.onRoundStarted(context, slot, round));
        }
    }

    private void notifyTraitRoundEnded(SemionPlayer player, int round) {
        TraitContext context = new TraitContext(this, player);
        for (TraitSlot slot : TraitSlot.values()) {
            TraitRegistry.find(player.traitLoadout().traitId(slot))
                    .ifPresent(trait -> trait.onRoundEnded(context, slot, round));
        }
    }

    private record TeamEliminationRecord(
            TeamId teamId,
            int round,
            long tick,
            double bossDamageTaken
    ) {
    }
}
