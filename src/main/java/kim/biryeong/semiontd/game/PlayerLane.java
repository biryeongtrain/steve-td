package kim.biryeong.semiontd.game;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.LaneBatch;
import kim.biryeong.semiontd.combat.DeathGrowth;
import kim.biryeong.semiontd.combat.TowerActions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.StreamSupport;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.augment.AugmentEconomyService;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.WaveMonsterEntry;
import kim.biryeong.semiontd.config.WaveSpawnMode;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.defender.DefenderEntity;
import kim.biryeong.semiontd.entity.defender.DefenderEntityState;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.entity.monster.MonsterState;
import kim.biryeong.semiontd.entity.monster.MonsterSupportMetrics;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.monster.WaveHealingState;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerRoundMetricsTracker;
import kim.biryeong.semiontd.tower.demonlord.DemonLordService;
import kim.biryeong.semiontd.tower.frost.FrostFullOperationService;
import kim.biryeong.semiontd.tower.succubus.SuccubusDreams;
import kim.biryeong.semiontd.tower.plant.PlantSoilEnvironment;
import kim.biryeong.semiontd.tower.illager.IllagerRaidStates;
import kim.biryeong.semiontd.tower.resonance.ResonanceService;
import kim.biryeong.semiontd.tower.villager.VillagerAdvStates;
import kim.biryeong.semiontd.trait.BuiltInTraits;
import kim.biryeong.semiontd.trait.TraitEffects;
import kim.biryeong.semiontd.trait.TraitLoadout;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public final class PlayerLane {
    private static final double FINAL_DEFENSE_MONSTER_PROGRESS = Monster.FINAL_DEFENSE_PROGRESS;
    private static final int FORCED_FINAL_DEFENSE_COLUMNS = 5;
    private static final int FORCED_FINAL_DEFENSE_ROWS = 20;
    private static final double FORCED_FINAL_DEFENSE_COLUMN_SPACING = 0.9;
    private static final double FORCED_FINAL_DEFENSE_ROW_SPACING = 0.9;
    private final TeamId teamId;
    private final int laneId;
    private final UUID ownerPlayer;
    private final ServerLevel arenaWorld;
    private final LaneRegionLayout laneLayout;
    private final WaveSpawnPositionPolicy waveSpawnPositionPolicy;
    private final List<Monster> activeMonsters = new ArrayList<>();
    private final List<Monster> waveMonsterSpawnQueue = new ArrayList<>();
    private final List<Monster> summonedMonsterSpawnQueue = new ArrayList<>();
    private final List<Monster> nextRoundSummonedMonsterSpawnQueue = new ArrayList<>();
    private final Map<UUID, Monster> roundMonsters = new LinkedHashMap<>();
    private String waveTemplateId;
    private Integer naturalWaveCount;
    private Double naturalWaveStartingHealth;
    private final List<Tower> towers = new ArrayList<>();
    private final List<Tower> towerView = Collections.unmodifiableList(towers);
    private final Set<Tower> towerMembership = Collections.newSetFromMap(new IdentityHashMap<>());
    // Preserve registration order when merging floating-point metrics from same-type towers.
    private final Set<TowerRoundMetricsTracker> roundTowerTrackers = new LinkedHashSet<>();
    private final List<DefenderEntity> defenderEntities = new ArrayList<>();
    private boolean clearedThisRound;
    private boolean leakedThisRound;
    private double leakedThreatThisRound;
    private int leakedCountThisRound;
    private boolean towersMovedToFinalDefense;
    private boolean laneDefenseBroken;
    private int waveMonsterSpawnIntervalTicks = 1;
    private int waveMonsterSpawnCooldownTicks;
    private FinalDefenseSlotAllocator finalDefenseSlotAllocator;
    private TeamLaneGroup teamLaneGroup;
    private TraitLoadout traitLoadout = TraitLoadout.none();
    private boolean transcendenceTriggeredThisRound;
    private int trackedRound;
    private int trackedRoundTick;
    private AugmentSnapshot augmentSnapshot = AugmentSnapshot.none();
    private AugmentTelemetry augmentTelemetry;

    public PlayerLane(
            TeamId teamId,
            int laneId,
            UUID ownerPlayer,
            ServerLevel arenaWorld,
            LaneRegionLayout laneLayout
    ) {
        this.teamId = teamId;
        this.laneId = laneId;
        this.ownerPlayer = ownerPlayer;
        this.arenaWorld = arenaWorld;
        this.laneLayout = laneLayout;
        this.waveSpawnPositionPolicy = new WaveSpawnPositionPolicy(laneLayout);
        this.finalDefenseSlotAllocator = FinalDefenseSlotAllocator.fromLayouts(List.of(laneLayout));
    }

    public TeamId teamId() {
        return teamId;
    }

    public int laneId() {
        return laneId;
    }

    public UUID ownerPlayer() {
        return ownerPlayer;
    }

    public LaneRegionLayout laneLayout() {
        return laneLayout;
    }

    public PlayerLane finalDefensePathLane() {
        return teamLaneGroup == null
                ? this
                : teamLaneGroup.lane(SemionTeam.MAX_PLAYERS).orElse(this);
    }

    public ServerLevel arenaWorld() {
        return arenaWorld;
    }

    public List<Monster> activeMonsters() {
        return activeMonsters;
    }

    public MonsterSupportMetrics.Snapshot utilitySupportMetrics(UUID purchaser) {
        MonsterSupportMetrics.Snapshot total = MonsterSupportMetrics.Snapshot.empty();
        for (Monster monster : roundMonsters.values()) {
            if (monster.origin() == MonsterOrigin.NORMAL_PAID && monster.ownerPlayer().filter(purchaser::equals).isPresent()) {
                total = total.plus(monster.supportMetrics().snapshot());
            }
        }
        return total;
    }

    public MonsterSupportMetrics.Snapshot naturalWaveSupportMetrics() {
        MonsterSupportMetrics.Snapshot total = MonsterSupportMetrics.Snapshot.empty();
        for (Monster monster : roundMonsters.values()) {
            if (monster.origin() == MonsterOrigin.NATURAL_WAVE) {
                total = total.plus(monster.supportMetrics().snapshot());
            }
        }
        return total;
    }

    public WaveHealingState.Snapshot waveSupportMetrics() {
        WaveHealingState.Snapshot total = WaveHealingState.Snapshot.empty();
        for (Monster monster : roundMonsters.values()) {
            if (monster.origin() == MonsterOrigin.NATURAL_WAVE && monster.waveHealing() != null) {
                total = total.plus(monster.waveHealingState().snapshot());
            }
        }
        return total;
    }

    public String waveTemplateId() {return waveTemplateId;}

    public Integer naturalWaveCount() {return naturalWaveCount;}

    public Double naturalWaveStartingHealth() {return naturalWaveStartingHealth;}

    /** Call after all participants have captured the round, or at runtime shutdown. */
    public void clearRoundMonsterMetrics() {
        roundMonsters.clear();
        waveTemplateId = null;
        naturalWaveCount = null;
        naturalWaveStartingHealth = null;
    }

    private void retainRoundMonster(Monster monster) {
        roundMonsters.putIfAbsent(monster.logicalId(), monster);
    }

    private void beginNaturalWaveMetrics(String templateId) {
        if (templateId != null) {waveTemplateId = templateId;}
        if (naturalWaveCount == null) {
            naturalWaveCount = 0;
            naturalWaveStartingHealth = 0.0;
        }
    }

    private void queueNaturalWaveMonster(WaveMonsterEntry entry) {
        Monster monster = Monster.fromWaveEntry(entry, teamId, laneId, MonsterOrigin.NATURAL_WAVE);
        waveMonsterSpawnQueue.add(monster);
        retainRoundMonster(monster);
        naturalWaveCount++;
        naturalWaveStartingHealth += monster.maxHealth();
    }

    public int queuedSummonCount() {
        return summonedMonsterSpawnQueue.size();
    }

    public double queuedSummonDirectDps(kim.biryeong.semiontd.entity.monster.DamageType type) {
        return summonedMonsterSpawnQueue.stream().filter(monster -> monster.damageType() == type)
                .mapToDouble(monster -> monster.attackDamage() * 20.0 / monster.attackIntervalTicks()).sum();
    }

    public double queuedSummonThreat() {
        return summonedMonsterSpawnQueue.stream()
                .mapToDouble(Monster::attributionThreat)
                .sum();
    }

    public int pendingNextRoundSummonCount() {
        return nextRoundSummonedMonsterSpawnQueue.size();
    }

    public double pendingNextRoundSummonThreat() {
        return nextRoundSummonedMonsterSpawnQueue.stream()
                .mapToDouble(Monster::attributionThreat)
                .sum();
    }

    public List<Tower> towers() {
        return towerView;
    }

    public AugmentSnapshot augmentSnapshot() {
        return augmentSnapshot;
    }

    public AugmentTelemetry augmentTelemetry() {
        return augmentTelemetry;
    }

    public void assignAugmentTelemetry(AugmentTelemetry telemetry) {
        augmentTelemetry = telemetry;
    }

    public void assignAugmentSnapshot(AugmentSnapshot snapshot) {
        augmentSnapshot = snapshot == null ? AugmentSnapshot.none() : snapshot;
        var demonLord = kim.biryeong.semiontd.tower.demonlord.DemonLordStates.get(ownerPlayer);
        if (demonLord != null) demonLord.syncAugments(augmentSnapshot);
        for (Tower tower : towers) {
            tower.syncAugments(augmentSnapshot, this);
        }
        kim.biryeong.semiontd.tower.pet.PetBondService.refresh(this);
    }

    public TraitLoadout traitLoadout() {
        return traitLoadout;
    }

    public void assignTraitLoadout(TraitLoadout traitLoadout) {
        clearTranscendence();
        this.traitLoadout = traitLoadout == null ? TraitLoadout.none() : traitLoadout;
        for (Tower tower : towers) {
            tower.attachToLane(this, this.traitLoadout);
            syncStaticTraitEffects(tower);
            clearRoundTraitEffects(tower);
        }
    }

    public List<TowerCompositionEntry> towerComposition() {
        Map<TowerCompositionKey, Integer> counts = new LinkedHashMap<>();
        for (Tower tower : towers) {
            if (tower.health() <= 0.0) {
                continue;
            }
            TowerCompositionKey key = new TowerCompositionKey(
                    tower.type().id(),
                    ProductionTowerCatalog.entry(tower.type())
                            .map(ProductionTowerCatalog.CatalogEntry::tier)
                            .orElse(0)
            );
            counts.merge(key, 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(TowerCompositionKey::towerTypeId)
                        .thenComparingInt(TowerCompositionKey::tier)))
                .map(entry -> new TowerCompositionEntry(
                        entry.getKey().towerTypeId(),
                        entry.getKey().tier(),
                        entry.getValue()
                ))
                .toList();
    }

    public List<DefenderEntity> defenderEntities() {
        return defenderEntities;
    }

    private record TowerCompositionKey(String towerTypeId, int tier) {
    }

    public boolean clearedThisRound() {
        return clearedThisRound;
    }

    public boolean leakedThisRound() {
        return leakedThisRound;
    }

    public double leakedThreatThisRound() {
        return leakedThreatThisRound;
    }

    public int leakedCountThisRound() {
        return leakedCountThisRound;
    }

    public boolean laneDefenseBroken() {
        return laneDefenseBroken;
    }

    public void resetForRound() {
        kim.biryeong.semiontd.tower.legion.LegionAugments.clear(this);
        kim.biryeong.semiontd.tower.undead.UndeadAugments.resetRound(this);
        kim.biryeong.semiontd.tower.villager.VillagerAdvAugments.resetWave(this);
        kim.biryeong.semiontd.tower.frost.FrostAugments.endWave(this);
        kim.biryeong.semiontd.tower.pirate.PirateAugments.endWave(this);
        for (Tower copy : towers.stream().filter(Tower::isTemporaryCopy).toList()) {removeTower(copy);}
        FrostFullOperationService.endWave(this);
        // markWaveStarted 의 짝: 여기서 전투를 풀지 않으면 준비 단계까지 스킬 핫바가 유지됩니다.
        DemonLordService.endRound(ownerPlayer);
        clearTranscendence();
        SuccubusDreams.clearLane(this);
        clearedThisRound = false;
        leakedThisRound = false;
        leakedThreatThisRound = 0.0;
        leakedCountThisRound = 0;
        towersMovedToFinalDefense = false;
        laneDefenseBroken = false;
        trackedRound = 0;
        trackedRoundTick = 0;
        roundTowerTrackers.clear();
        for (DefenderEntity defenderEntity : defenderEntities) {
            defenderEntity.remove();
        }
        defenderEntities.clear();
        for (Tower tower : towers) {
            tower.resetForRound(this);
        }
        for (Tower tower : towers) {
            tower.finishRoundReset(this);
        }
        clearRoundMonsterMetrics();
        summonedMonsterSpawnQueue.forEach(this::retainRoundMonster);
        moveNextRoundSummonsToCurrentRound();
    }

    public void enqueueWaveMonster(WaveMonsterEntry entry) {
        beginNaturalWaveMetrics(null);
        for (int i = 0; i < entry.count(); i++) {
            queueNaturalWaveMonster(entry);
        }
    }

    public void enqueueWave(List<WaveMonsterEntry> entries, WaveSpawnMode spawnMode, int spawnIntervalTicks) {
        enqueueWave(entries, spawnMode, spawnIntervalTicks, null);
    }

    public void enqueueWave(List<WaveMonsterEntry> entries, WaveSpawnMode spawnMode, int spawnIntervalTicks, Long rewardBudget) {
        enqueueWave(entries, spawnMode, spawnIntervalTicks, rewardBudget, null);
    }

    public void enqueueWave(List<WaveMonsterEntry> entries, WaveSpawnMode spawnMode, int spawnIntervalTicks,
            Long rewardBudget, String templateId) {
        beginNaturalWaveMetrics(templateId);
        waveMonsterSpawnIntervalTicks = Math.max(1, spawnIntervalTicks);
        waveMonsterSpawnCooldownTicks = 0;
        for (WaveMonsterEntry entry : expandWaveEntries(entries, spawnMode, rewardBudget)) {
            queueNaturalWaveMonster(entry);
        }
    }

    static List<WaveMonsterEntry> expandWaveEntries(List<WaveMonsterEntry> entries, WaveSpawnMode spawnMode) {
        return expandWaveEntries(entries, spawnMode, null);
    }

    static List<WaveMonsterEntry> expandWaveEntries(List<WaveMonsterEntry> entries, WaveSpawnMode spawnMode, Long rewardBudget) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        List<WaveMonsterEntry> expanded = new ArrayList<>();
        List<WaveMonsterEntry> healers = entries.stream().filter(entry -> entry.healing() != null && entry.count() > 0).toList();
        if (healers.size() > 1 || healers.stream().mapToInt(WaveMonsterEntry::count).sum() > 5) {
            throw new IllegalArgumentException("A natural wave supports one healer type with at most five units.");
        }
        entries = entries.stream().filter(entry -> entry.healing() == null).toList();
        if (spawnMode != WaveSpawnMode.ROUND_ROBIN) {
            for (WaveMonsterEntry entry : entries) {
                for (int i = 0; i < entry.count(); i++) {
                    expanded.add(entry);
                }
            }
        } else {
            int maxCount = entries.stream().mapToInt(WaveMonsterEntry::count).max().orElse(0);
            for (int index = 0; index < maxCount; index++) {
                for (WaveMonsterEntry entry : entries) {
                    if (index < entry.count()) {
                        expanded.add(entry);
                    }
                }
            }
        }
        if (!healers.isEmpty()) {
            WaveMonsterEntry healer = healers.getFirst();
            int combatCount = expanded.size();
            int intervals = Math.max(1, healer.count() - 1);
            for (int i = 0; i < healer.count(); i++) {
                int combatIndex = (int) ((long) combatCount * (55L * intervals + 30L * i) / (100L * intervals));
                expanded.add(combatIndex + i, healer);
            }
        }
        if (rewardBudget != null) {
            if (rewardBudget < 0) {throw new IllegalArgumentException("Wave reward budget cannot be negative.");}
            int size = expanded.size();
            for (int i = 0; i < size; i++) {
                // Quotient/remainder form avoids overflowing i * rewardBudget.
                long reward = rewardBudget / size + ((long) (i + 1) * (rewardBudget % size) / size)
                        - ((long) i * (rewardBudget % size) / size);
                expanded.set(i, expanded.get(i).withMineralReward(reward));
            }
        }
        return expanded;
    }

    public void enqueueSummonedMonster(Monster monster) {
        summonedMonsterSpawnQueue.add(monster);
        retainRoundMonster(monster);
    }

    public void enqueueNextRoundSummonedMonster(Monster monster) {
        nextRoundSummonedMonsterSpawnQueue.add(monster);
    }

    public void addTower(Tower tower) {
        Objects.requireNonNull(tower, "tower");
        if (towerMembership.contains(tower)) {return;}
        tower.attachToLane(this, traitLoadout);
        towers.add(tower);
        towerMembership.add(tower);
        trackTowerDuringWave(tower, false);
        tower.onPlaced(this);
        syncStaticTraitEffects(tower);
    }

    public boolean canPlaceTowerAt(BlockPos blockPos) {
        return laneLayout.laneArea().contains(blockPos);
    }

    public boolean hasTowerAt(GridPosition position) {
        return towers.stream().anyMatch(tower -> tower.reservesPlacementPosition(position));
    }

    public Tower towerAt(GridPosition position) {
        Tower current = towers.stream().filter(tower -> tower.position().equals(position)).findFirst().orElse(null);
        return current != null ? current : towers.stream()
                .filter(tower -> tower.managementPosition().equals(position))
                .findFirst().orElse(null);
    }

    public boolean replaceTower(Tower existing, Tower replacement) {
        Objects.requireNonNull(replacement, "replacement");
        int index = towers.indexOf(existing);
        if (index < 0) {
            return false;
        }
        if (existing == replacement) {return true;}
        if (towerMembership.contains(replacement)) {return false;}

        TowerRoundMetricsTracker previousTracker = existing.roundMetricsTracker();
        trackTowerDuringWave(replacement, false);
        if (previousTracker != null && previousTracker != replacement.roundMetricsTracker()) {
            previousTracker.markRemoved();
        }

        existing.onRemoved(this);
        existing.detachFromLane(this);
        replacement.attachToLane(this, traitLoadout);
        towers.set(index, replacement);
        towerMembership.remove(existing);
        towerMembership.add(replacement);
        replacement.onPlaced(this);
        syncStaticTraitEffects(replacement);
        return true;
    }

    public boolean removeTower(Tower tower) {
        if (!towers.remove(tower)) {
            return false;
        }
        towerMembership.remove(tower);
        kim.biryeong.semiontd.tower.legion.LegionAugments.onRemoved(tower, this);
        kim.biryeong.semiontd.tower.undead.UndeadAugments.onRemoved(this, tower);
        for (Tower copy : towers.stream().filter(Tower::isTemporaryCopy)
                .filter(candidate -> tower.logicalId().equals(candidate.temporaryCopySourceId())).toList()) {
            removeTower(copy);
        }
        AugmentCombat.onTowerUnavailable(this, tower);
        AugmentCombat.onTowerRemoved(this, tower);
        if (tower.roundMetricsTracker() != null) {
            tower.roundMetricsTracker().markRemoved();
        }
        tower.onRemoved(this);
        tower.detachFromLane(this);
        return true;
    }

    public boolean killTower(Tower tower) {
        return tower != null && !killTowers(List.of(tower)).isEmpty();
    }

    public List<Tower> killTowers(List<? extends Tower> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<Tower> notificationTargets = List.copyOf(towers);
        Set<Tower> processed = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayList<Tower> killed = new ArrayList<>();
        for (Tower tower : candidates) {
            if (tower == null || !towerMembership.contains(tower) || !processed.add(tower)) {
                continue;
            }
            tower.syncHealth(0.0);
            if (tower.notifyDeath(this)) {
                notifyNearbyTowerDeath(tower, notificationTargets);
            }
            tower.onRemoved(this);
            killed.add(tower);
        }
        return List.copyOf(killed);
    }

    public void markWaveStarted(int currentRound) {
        AugmentCombat.startWave(this, currentRound);
        FrostFullOperationService.beginWave(this);
        clearTranscendence();
        trackedRound = Math.max(1, currentRound);
        trackedRoundTick = 0;
        roundTowerTrackers.clear();
        kim.biryeong.semiontd.tower.legion.LegionAugments.onWaveStarted(this);
        kim.biryeong.semiontd.tower.villager.VillagerAdvAugments.startWave(this);
        IllagerRaidStates.onWaveStarted(this);
        kim.biryeong.semiontd.tower.frost.FrostAugments.beginWave(this);
        for (Tower tower : List.copyOf(towers)) {
            tower.markWaveStarted(currentRound);
            roundTowerTrackers.add(tower.roundMetricsTracker());
            tower.onWaveStarted(this, currentRound);
            syncStaticTraitEffects(tower);
        }
        applyRoundTraitEffects();
        applyOpeningAttackSpeed();
        ResonanceService.captureWaveStart(this);
        AugmentCombat.captureWaveStartHealth(this);
        kim.biryeong.semiontd.tower.adversary.AdversaryAugments.captureWaveStart(this);
        kim.biryeong.semiontd.tower.futureagency.FutureAgencyAgentTower.captureWaveStart(this);
        kim.biryeong.semiontd.tower.pirate.PirateAugments.beginWave(this);
        kim.biryeong.semiontd.tower.army.ArmyStates.spawnReserves(this, currentRound);
        // 마왕은 여기서 전투 상태가 됩니다. 라운드 시작(준비 단계)에 걸면 상점을 열 수 없는
        // 채로 준비 시간을 보내게 되고, 스스로 물러난 뒤 웨이브가 시작돼도 복귀하지 못합니다.
        DemonLordService.beginWave(this, currentRound);
        TowerRoundMetricsTracker demonLordTracker = DemonLordService.roundMetricsTracker(ownerPlayer);
        if (demonLordTracker != null) {
            roundTowerTrackers.add(demonLordTracker);
        }
    }

    public void addDefenderEntity(DefenderEntity defenderEntity) {
        defenderEntities.add(defenderEntity);
    }

    public void tick(MinecraftServer server) {
        tick(server, null, Map.of());
    }

    public void tick(MinecraftServer server, EconomyService economyService, Map<UUID, SemionPlayer> players) {
        tick(server, economyService, players, MonsterScalingConfig.defaultConfig(), 0);
    }

    public void tick(
            MinecraftServer server,
            EconomyService economyService,
            Map<UUID, SemionPlayer> players,
            MonsterScalingConfig monsterScalingConfig,
            int roundElapsedTicks
    ) {
        updateRoundTowerTrackers(roundElapsedTicks);
        spawnQueuedWaveMonster(players);
        spawnQueuedMonster(summonedMonsterSpawnQueue, players, false);

        applyTranscendenceIfReady(roundElapsedTicks);
        SuccubusDreams.tick(this);
        tickTowers();
        FrostFullOperationService.tick(this);
        kim.biryeong.semiontd.tower.frost.FrostAugments.tick(this);
        kim.biryeong.semiontd.tower.pirate.PirateAugments.tick(this);
        PlantSoilEnvironment.tick(this);
        DemonLordService.tick(this, players);

        var survival = CombatRuntime.survival(activeMonsters, monsterScalingConfig, roundElapsedTicks, laneLayout, arenaWorld);
        int slot = 0;
        Iterator<Monster> iterator = activeMonsters.iterator();
        while (iterator.hasNext()) {
            Monster monster = iterator.next();
            syncMonsterEntityState(monster, players, monsterScalingConfig, roundElapsedTicks, survival, slot++);
            if (monster.state() == MonsterState.DEAD) {
                AugmentCombat.withKillOrigin(monster, () -> {
                    if (economyService != null) {
                        economyService.awardMonsterKillReward(monster, players);
                    }
                    IllagerRaidStates.onMonsterKilled(players, monster);
                    notifyNearbyMonsterDeath(monster, monsterDeathPosition(monster));
                });
                if (monster.hasMinecraftEntity()
                        && arenaWorld.getEntity(monster.minecraftEntityId()) instanceof SemionMonsterEntity dying) {
                    dying.showDeathVisual();
                }
                discardMinecraftEntity(monster);
                monster.markRemoved();
                iterator.remove();
                continue;
            }
            if (monster.isRemoved()) {
                discardMinecraftEntity(monster);
                iterator.remove();
            }
        }

        // 지배당한 적처럼 라인 수에서 빠지는 몬스터만 남았다면 라인이 정리된 것으로 봅니다. 그대로 두면 지배가
        // 끝날 때까지 라운드가 끝나지 않습니다. 남은 것은 지배한 쪽(정원사)이 미드로 데려가고, 지배가 풀리면 치웁니다.
        if (!clearedThisRound && activeMonsters.stream().allMatch(Monster::excludedFromLaneCount)
                && waveMonsterSpawnQueue.isEmpty() && summonedMonsterSpawnQueue.isEmpty()) {
            for (Tower tower : List.copyOf(towers)) {
                tower.onLaneCleared(this);
            }
            clearedThisRound = true;
        }
        IllagerRaidStates.playPendingActivationEffects(server, this);
    }

    void tickTowers() {
        TowerActions.tick(this, List.copyOf(towers));
        kim.biryeong.semiontd.tower.legion.LegionAugments.tick(this);
        kim.biryeong.semiontd.tower.undead.UndeadAugments.tick(this);
        kim.biryeong.semiontd.tower.villager.VillagerAdvAugments.tick(this);
        ResonanceService.tickAugments(this);
        IllagerRaidStates.tick(this);
        syncTowerStates();
        kim.biryeong.semiontd.tower.insect.InsectAugments.flush(this);
    }

    public void clearTowers() {
        kim.biryeong.semiontd.tower.legion.LegionAugments.clear(this);
        kim.biryeong.semiontd.tower.undead.UndeadAugments.resetRound(this);
        kim.biryeong.semiontd.tower.frost.FrostAugments.endWave(this);
        kim.biryeong.semiontd.tower.pirate.PirateAugments.endWave(this);
        kim.biryeong.semiontd.tower.insect.InsectAugments.clear(ownerPlayer);
        for (Tower tower : List.copyOf(towers)) {
            AugmentCombat.onTowerRemoved(this, tower);
            if (tower.roundMetricsTracker() != null) {
                tower.roundMetricsTracker().markRemoved();
            }
            tower.onRemoved(this);
            tower.detachFromLane(this);
        }
        towers.clear();
        towerMembership.clear();
    }

    public List<TowerRoundMetricsSnapshot> roundTowerMetrics() {
        Map<String, TowerRoundMetricsSnapshot> byType = new LinkedHashMap<>();
        for (TowerRoundMetricsTracker tracker : roundTowerTrackers) {
            TowerRoundMetricsSnapshot snapshot = tracker.snapshot();
            byType.merge(snapshot.towerTypeId(), snapshot, TowerRoundMetricsSnapshot::merge);
        }
        return byType.values().stream()
                .sorted(Comparator.comparing(TowerRoundMetricsSnapshot::towerTypeId))
                .toList();
    }

    private void trackTowerDuringWave(Tower tower, boolean presentAtWaveStart) {
        if (trackedRound <= 0 || tower == null) {
            return;
        }
        if (tower.roundMetricsTracker() == null || tower.currentRound() != trackedRound) {
            tower.markWaveStarted(trackedRound, presentAtWaveStart);
        }
        tower.roundMetricsTracker().setCurrentTick(trackedRoundTick);
        roundTowerTrackers.add(tower.roundMetricsTracker());
    }

    private void updateRoundTowerTrackers(int roundElapsedTicks) {
        if (trackedRound <= 0) {
            return;
        }
        trackedRoundTick = Math.max(0, roundElapsedTicks);
        for (TowerRoundMetricsTracker tracker : roundTowerTrackers) {
            tracker.setCurrentTick(trackedRoundTick);
        }
        for (Tower tower : towers) {
            TowerRoundMetricsTracker tracker = tower.roundMetricsTracker();
            if (tracker != null) {
                tracker.setCurrentTick(trackedRoundTick);
                tracker.recordSurvivalTick(tower.health() > 0.0);
                roundTowerTrackers.add(tracker);
            }
        }
    }

    private void applyOpeningAttackSpeed() {
        double magnitude = TraitEffects.openingAttackSpeedBonus(traitLoadout);
        if (magnitude <= 0.0) {
            return;
        }
        for (Tower tower : towers) {
            if (tower.health() <= 0.0 || !tower.receivesTraitEffects()) {
                continue;
            }
            SemionTowerEntity towerEntity = towerEntity(tower);
            if (towerEntity != null && towerEntity.isAlive()) {
                towerEntity.refreshTimedEffect(
                        TimedEffectType.TOWER_ATTACK_SPEED_BONUS,
                        BuiltInTraits.OPENING_SALVO_ID,
                        magnitude,
                        TraitEffects.openingAttackSpeedDurationTicks()
                );
            }
        }
    }

    private void applyTranscendenceIfReady(int roundElapsedTicks) {
        if (transcendenceTriggeredThisRound
                || roundElapsedTicks < TraitEffects.transcendenceActivationDelayTicks()) {
            return;
        }
        transcendenceTriggeredThisRound = true;
        double magnitude = TraitEffects.transcendenceDamageBonus(traitLoadout);
        if (magnitude <= 0.0) {
            return;
        }
        List<SemionTowerEntity> targets = towerEntities().stream()
                .filter(entity -> entity.isAlive() && !entity.isRemoved())
                .filter(entity -> entity.runtimeTower().health() > 0.0)
                .filter(entity -> entity.runtimeTower().receivesTraitEffects())
                .toList();
        for (SemionTowerEntity target : targets) {
            target.setPersistentEffect(
                    TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                    BuiltInTraits.TRANSCENDENCE_ID,
                    magnitude
            );
        }
        TowerVfxService.showTranscendence(targets);
    }

    public void clearTranscendence() {
        if (!transcendenceTriggeredThisRound) {
            return;
        }
        for (SemionTowerEntity target : towerEntities()) {
            target.setPersistentEffect(
                    TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                    BuiltInTraits.TRANSCENDENCE_ID,
                    0.0
            );
        }
        transcendenceTriggeredThisRound = false;
    }

    private List<SemionTowerEntity> towerEntities() {
        return StreamSupport.stream(arenaWorld.getAllEntities().spliterator(), false)
                .filter(SemionTowerEntity.class::isInstance)
                .map(SemionTowerEntity.class::cast)
                .filter(entity -> ownerPlayer.equals(entity.ownerPlayer()))
                .filter(entity -> entity.teamId() == teamId)
                .filter(entity -> entity.laneId() == laneId)
                .filter(entity -> entity.runtimeTower() != null)
                .toList();
    }

    private void syncStaticTraitEffects(Tower tower) {
        if (!tower.receivesTraitEffects()) {
            return;
        }
        SemionTowerEntity towerEntity = towerEntity(tower);
        if (towerEntity == null) {
            return;
        }
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_TRAIT_INCOME_DAMAGE_BONUS,
                BuiltInTraits.INTERCEPTION_DOCTRINE_ID,
                TraitEffects.incomeTargetDamageBonus(traitLoadout)
        );
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_TRAIT_WAVE_DAMAGE_BONUS,
                BuiltInTraits.WAVEBREAKER_DOCTRINE_ID,
                TraitEffects.waveTargetDamageBonus(traitLoadout)
        );
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_FINAL_DAMAGE_BONUS,
                BuiltInTraits.DOUBLE_EDGED_SWORD_ID,
                TraitEffects.doubleEdgedOutgoingDamageBonus(traitLoadout)
        );
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_DAMAGE_TAKEN_BONUS,
                BuiltInTraits.DOUBLE_EDGED_SWORD_ID,
                TraitEffects.doubleEdgedIncomingDamageBonus(traitLoadout)
        );
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_TRAIT_MAX_HEALTH_BONUS,
                BuiltInTraits.FORTITUDE_ID,
                TraitEffects.towerMaxHealthBonus(traitLoadout, tower)
        );
    }

    private void applyRoundTraitEffects() {
        for (Tower tower : towers) {
            if (tower.health() <= 0.0 || !tower.receivesTraitEffects()) {
                continue;
            }
            SemionTowerEntity towerEntity = towerEntity(tower);
            if (towerEntity == null || !towerEntity.isAlive()) {
                continue;
            }
            towerEntity.setPersistentEffect(
                    TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                    BuiltInTraits.STRENGTH_IN_NUMBERS_ID,
                    TraitEffects.sameTypeDamageBonus(traitLoadout, this, tower)
            );
            towerEntity.setPersistentEffect(
                    TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                    BuiltInTraits.DIVERSITY_ID,
                    TraitEffects.diversityDamageBonus(traitLoadout, this, tower)
            );
        }
    }

    private void clearRoundTraitEffects(Tower tower) {
        SemionTowerEntity towerEntity = towerEntity(tower);
        if (towerEntity == null) {
            return;
        }
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                BuiltInTraits.STRENGTH_IN_NUMBERS_ID,
                0.0
        );
        towerEntity.setPersistentEffect(
                TimedEffectType.TOWER_TRAIT_DAMAGE_BONUS,
                BuiltInTraits.DIVERSITY_ID,
                0.0
        );
    }

    private SemionTowerEntity towerEntity(Tower tower) {
        if (arenaWorld == null || !(tower instanceof EntityBackedTower entityBackedTower)) {
            return null;
        }
        return entityBackedTower.runtimeEntity(this).orElse(null);
    }

    public List<DefenderEntity> forceFinalDefense() {
        spawnAllQueuedMonsters(waveMonsterSpawnQueue);
        spawnAllQueuedMonsters(summonedMonsterSpawnQueue);

        Vec3[] positions = forcedPositions(activeMonsters.size());
        for (int index = 0; index < activeMonsters.size(); index++) {
            Monster monster = activeMonsters.get(index);
            Vec3 finalDefenseMonsterPosition = positions == null || index >= positions.length
                    ? forcedFinalDefensePosition(index) : positions[index];
            monster.enterFinalDefenseCombat();
            monster.syncLaneProgress(laneLayout.progressAt(finalDefenseMonsterPosition));
            if (monster.hasMinecraftEntity()) {
                var entity = arenaWorld.getEntity(monster.minecraftEntityId());
                if (entity instanceof SemionMonsterEntity monsterEntity && !monsterEntity.isRemoved()) {
                    Vec3 movement = finalDefenseMonsterPosition.subtract(monsterEntity.position());
                    if (!arenaWorld.noCollision(monsterEntity, monsterEntity.getBoundingBox().move(movement))) {
                        finalDefenseMonsterPosition = laneLayout.positionAt(monster.laneProgress());
                    }
                    monsterEntity.teleportTo(finalDefenseMonsterPosition.x, finalDefenseMonsterPosition.y, finalDefenseMonsterPosition.z);
                    monsterEntity.getNavigation().stop();
                }
            }
        }

        moveTowersToFinalDefense();
        List<DefenderEntity> defenders = releaseDefendersToFinalDefense();
        for (DefenderEntity defender : defenders) {
            defender.arriveFinalDefense();
        }
        return defenders;
    }

    Vec3[] forcedPositions(int count) {
        if (!CombatRuntime.enabled() || count <= 0) return null;
        try (LaneBatch batch = CombatRuntime.lane(LaneBatch.Task.FORM_UP, count + 2)) {
            if (batch == null) return null;
            Vec3 center = laneLayout.positionAt(FINAL_DEFENSE_MONSTER_PROGRESS);
            Vec3 previous = laneLayout.positionAt(FINAL_DEFENSE_MONSTER_PROGRESS - .10);
            var area = laneLayout.laneArea();
            batch.add(center.x, center.y, center.z, previous.x, previous.y, previous.z);
            batch.add(area.min().getX() + .5, area.max().getX() + .5, area.min().getZ() + .5,
                    area.max().getZ() + .5, FORCED_FINAL_DEFENSE_COLUMNS, FORCED_FINAL_DEFENSE_ROWS,
                    FORCED_FINAL_DEFENSE_COLUMN_SPACING, FORCED_FINAL_DEFENSE_ROW_SPACING);
            for (int i = 0; i < count; i++) batch.add();
            if (!batch.resolve()) return null;
            var result = new Vec3[count];
            for (int i = 0; i < count; i++) {
                int row = i + 2;
                if (batch.compare()) {
                    var expected = forcedFinalDefensePosition(i);
                    if (!batch.verify(row, expected.x, expected.y, expected.z)) return null;
                }
                result[i] = new Vec3(batch.value(row, 0), batch.value(row, 1), batch.value(row, 2));
            }
            return batch.use(count) ? result : null;
        }
    }

    Vec3 forcedFinalDefensePosition(int index) {
        int positionIndex = Math.floorMod(index, FORCED_FINAL_DEFENSE_COLUMNS * FORCED_FINAL_DEFENSE_ROWS);
        int row = positionIndex / FORCED_FINAL_DEFENSE_COLUMNS;
        int column = positionIndex % FORCED_FINAL_DEFENSE_COLUMNS;
        Vec3 center = laneLayout.positionAt(FINAL_DEFENSE_MONSTER_PROGRESS);
        Vec3 previous = laneLayout.positionAt(FINAL_DEFENSE_MONSTER_PROGRESS - 0.10);
        Vec3 direction = center.subtract(previous);
        Vec3 forward = direction.horizontalDistanceSqr() <= 1.0E-6
                ? new Vec3(0.0, 0.0, 1.0)
                : new Vec3(direction.x, 0.0, direction.z).normalize();
        center = center.subtract(forward.scale(row * FORCED_FINAL_DEFENSE_ROW_SPACING));
        Vec3 lateral = direction.horizontalDistanceSqr() <= 1.0E-6
                ? new Vec3(1.0, 0.0, 0.0)
                : new Vec3(-forward.z, 0.0, forward.x);
        double lateralOffset = (column - (FORCED_FINAL_DEFENSE_COLUMNS - 1) / 2.0)
                * FORCED_FINAL_DEFENSE_COLUMN_SPACING;
        Vec3 candidate = center.add(lateral.scale(lateralOffset));
        var bounds = laneLayout.laneArea();
        return new Vec3(
                Math.max(bounds.min().getX() + 0.5, Math.min(bounds.max().getX() + 0.5, candidate.x)),
                candidate.y,
                Math.max(bounds.min().getZ() + 0.5, Math.min(bounds.max().getZ() + 0.5, candidate.z))
        );
    }

    public void disableMonsters() {
        for (Monster monster : activeMonsters) {
            discardMinecraftEntity(monster);
            monster.markRemoved();
        }
        activeMonsters.clear();
        waveMonsterSpawnQueue.clear();
        waveMonsterSpawnCooldownTicks = 0;
        summonedMonsterSpawnQueue.clear();
        nextRoundSummonedMonsterSpawnQueue.clear();
        clearedThisRound = true;
    }

    public List<DefenderEntity> releaseDefendersToFinalDefense() {
        List<DefenderEntity> released = new ArrayList<>();
        Iterator<DefenderEntity> iterator = defenderEntities.iterator();
        while (iterator.hasNext()) {
            DefenderEntity defenderEntity = iterator.next();
            if (defenderEntity.state() == DefenderEntityState.DEFENDING_LANE) {
                defenderEntity.moveToFinalDefense();
                released.add(defenderEntity);
                iterator.remove();
            }
        }
        return released;
    }

    public void moveTowersToFinalDefense() {
        if (towersMovedToFinalDefense) {
            return;
        }

        var snapshot = List.copyOf(towers);
        var assignments = finalDefenseSlotAllocator.plan(snapshot);
        for (int i = 0; i < snapshot.size(); i++) {
            Tower tower = snapshot.get(i);
            if (!tower.participatesInFinalDefense()) {
                tower.moveToFinalDefense(this, tower.position());
                continue;
            }
            tower.moveToFinalDefense(this, nextFinalDefenseTowerPosition(tower,
                    assignments == null ? null : assignments[i]));
        }
        towersMovedToFinalDefense = true;
    }

    public GridPosition nextFinalDefenseTowerPosition(Tower tower) {
        return nextFinalDefenseTowerPosition(tower, null);
    }

    private GridPosition nextFinalDefenseTowerPosition(Tower tower, FinalDefenseSlotAllocator.Assignment plan) {
        GridPosition slot = finalDefenseSlotAllocator.allocate(tower, plan)
                .orElseGet(() -> GridPosition.from(BlockPos.containing(laneLayout.bossPosition())));
        return finalDefenseTowerPosition(slot);
    }

    void setFinalDefenseSlotAllocator(FinalDefenseSlotAllocator finalDefenseSlotAllocator) {
        this.finalDefenseSlotAllocator = finalDefenseSlotAllocator == null
                ? FinalDefenseSlotAllocator.fromLayouts(List.of(laneLayout))
                : finalDefenseSlotAllocator;
    }

    void attachTeamLaneGroup(TeamLaneGroup teamLaneGroup) {
        this.teamLaneGroup = teamLaneGroup;
    }

    private GridPosition finalDefenseTowerPosition(GridPosition slot) {
        BlockPos slotPos = new BlockPos(slot.x(), slot.y(), slot.z());
        BlockPos below = slotPos.below();
        if (arenaWorld.getBlockState(slotPos).isAir() && !arenaWorld.getBlockState(below).isAir()) {
            return GridPosition.from(below);
        }
        return slot;
    }

    private void moveNextRoundSummonsToCurrentRound() {
        if (nextRoundSummonedMonsterSpawnQueue.isEmpty()) {
            return;
        }
        nextRoundSummonedMonsterSpawnQueue.forEach(this::enqueueSummonedMonster);
        nextRoundSummonedMonsterSpawnQueue.clear();
    }

    private void syncTowerStates() {
        // 마왕 레인은 마왕 본인이 지킵니다. 증강으로 받은 타워가 전부 쓰러져도 레인이 무너진 것이
        // 아닙니다 - 예전에는 무적 제단이 서 있어서 저절로 그렇게 됐습니다.
        boolean allTowersDestroyed = !towers.isEmpty()
                && kim.biryeong.semiontd.tower.demonlord.DemonLordStates.get(ownerPlayer) == null;
        for (Tower tower : towers) {
            if (!tower.countsForLaneDefense()) {
                continue;
            }
            boolean destroyed = tower.isDestroyed(this);
            if (destroyed) {
                if (tower.notifyDeath(this)) {
                    notifyNearbyTowerDeath(tower);
                }
                if (kim.biryeong.semiontd.tower.undead.UndeadAugments.hasPendingRevival(tower)
                        || tower instanceof kim.biryeong.semiontd.tower.nether.NetherTower nether && nether.hasPendingRevival()) {
                    allTowersDestroyed = false;
                }
            } else {
                allTowersDestroyed = false;
            }
        }
        boolean destroyed = allTowersDestroyed;
        boolean pending = !laneDefenseBroken && destroyed
                && kim.biryeong.semiontd.tower.insect.InsectAugments.hasPendingDefender(this);
        laneDefenseBroken = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.BROKEN, () -> laneDefenseBroken || (destroyed && !pending) ? 1 : 0,
                        laneDefenseBroken ? 1 : 0, destroyed ? 1 : 0, pending ? 1 : 0) != 0
                : laneDefenseBroken || (destroyed && !pending);
        if (laneDefenseBroken) {
            activeMonsters.forEach(Monster::enterFinalDefenseCombat);
        }
    }

    private void notifyNearbyMonsterDeath(Monster monster, Vec3 deathPosition) {
        for (PlayerLane recipientLane : notificationLanes()) {
            kim.biryeong.semiontd.tower.frost.FrostAugments.onMonsterDeath(recipientLane, monster, deathPosition);
            var targets = List.copyOf(recipientLane.towers);
            var growth = DeathGrowth.plan(targets, null, deathPosition);
            for (int i = 0; i < targets.size(); i++) {
                var tower = targets.get(i);
                if (recipientLane.towerMembership.contains(tower)
                        && (growth == null || !growth.dispatch(i, recipientLane, tower, null, monster))) {
                    tower.onNearbyMonsterDeath(recipientLane, monster, deathPosition);
                }
            }
        }
    }

    private void notifyNearbyTowerDeath(Tower destroyedTower) {
        notifyNearbyTowerDeath(destroyedTower, List.copyOf(towers));
    }

    private void notifyNearbyTowerDeath(Tower destroyedTower, List<Tower> notificationTargets) {
        if (!destroyedTower.triggersNearbyDeathEffects()) {
            return;
        }
        IllagerRaidStates.onTowerDeath(this, destroyedTower);
        for (PlayerLane recipientLane : notificationLanes()) {
            List<Tower> targets = recipientLane == this
                    ? notificationTargets
                    : List.copyOf(recipientLane.towers);
            var growth = DeathGrowth.plan(targets, destroyedTower, null);
            for (int i = 0; i < targets.size(); i++) {
                var tower = targets.get(i);
                if (tower != destroyedTower && recipientLane.towerMembership.contains(tower)
                        && (growth == null || !growth.dispatch(i, recipientLane, tower, destroyedTower, null))) {
                    tower.onNearbyTowerDeath(recipientLane, destroyedTower);
                }
            }
        }
    }

    /** 같은 팀의 모든 라인(자기 포함). */
    public List<PlayerLane> teamLanes() {
        return notificationLanes();
    }

    private List<PlayerLane> notificationLanes() {
        return teamLaneGroup == null ? List.of(this) : List.copyOf(teamLaneGroup.lanes());
    }

    public Vec3 monsterDeathPosition(Monster monster) {
        if (monster == null) {
            return null;
        }
        if (monster.hasMinecraftEntity()) {
            var entity = arenaWorld.getEntity(monster.minecraftEntityId());
            if (entity != null) {
                return entity.position();
            }
        }
        return laneLayout.positionAt(monster.laneProgress());
    }

    private void spawnQueuedMonster(List<Monster> queue, Map<UUID, SemionPlayer> players, boolean distributeWaveSpawn) {
        if (!queue.isEmpty()) {
            Monster monster = queue.removeFirst();
            spawnMinecraftEntity(monster, distributeWaveSpawn);
            recordIncomingThreat(monster, players);
            activeMonsters.add(monster);
        }
    }

    private void spawnQueuedWaveMonster(Map<UUID, SemionPlayer> players) {
        if (waveMonsterSpawnQueue.isEmpty()) {
            waveMonsterSpawnCooldownTicks = 0;
            return;
        }
        if (waveMonsterSpawnCooldownTicks > 0) {
            waveMonsterSpawnCooldownTicks--;
            return;
        }
        spawnQueuedMonster(waveMonsterSpawnQueue, players, true);
        waveMonsterSpawnCooldownTicks = waveMonsterSpawnIntervalTicks - 1;
    }

    private void spawnAllQueuedMonsters(List<Monster> queue) {
        while (!queue.isEmpty()) {
            Monster monster = queue.removeFirst();
            spawnMinecraftEntity(monster, false);
            activeMonsters.add(monster);
        }
    }

    private void spawnMinecraftEntity(Monster monster, boolean distributeWaveSpawn) {
        Vec3 spawn = distributeWaveSpawn ? waveSpawnPositionPolicy.next() : laneLayout.spawn();
        spawnMinecraftEntity(monster, spawn);
    }

    /**
     * 레인 도중의 지정한 자리에 몬스터를 바로 세웁니다(강령술사가 부르는 해골처럼 레인 입구가 아닌 곳에서 나타나는 유닛).
     * 레인 진행도와 다음 경로점은 서 있는 자리에서 알아서 이어집니다. 세운 몬스터 엔티티를 돌려줍니다.
     */
    public java.util.Optional<SemionMonsterEntity> spawnMonsterAt(Monster monster, Vec3 position) {
        if (monster == null || position == null || arenaWorld == null || laneLayout == null) {
            return java.util.Optional.empty();
        }
        spawnMinecraftEntity(monster, position);
        if (!monster.hasMinecraftEntity()) {
            return java.util.Optional.empty();
        }
        activeMonsters.add(monster);
        return arenaWorld.getEntity(monster.minecraftEntityId()) instanceof SemionMonsterEntity entity
                ? java.util.Optional.of(entity)
                : java.util.Optional.empty();
    }

    private void spawnMinecraftEntity(Monster monster, Vec3 spawn) {
        if (monster.hasMinecraftEntity()) {
            return;
        }

        SemionMonsterEntity entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, arenaWorld);
        entity.configureFrom(monster, laneLayout);

        entity.setPos(spawn.x, spawn.y, spawn.z);

        if (arenaWorld.addFreshEntity(entity)) {
            monster.markMinecraftEntitySpawned(entity.getId(), spawn.x, spawn.y, spawn.z);
            retainRoundMonster(monster);
            AugmentEconomyService.onForecastSpawn(monster, trackedRound);
        }
    }

    private void syncMonsterEntityState(
            Monster monster,
            Map<UUID, SemionPlayer> players,
            MonsterScalingConfig monsterScalingConfig,
            int roundElapsedTicks,
            kim.biryeong.semiontd.combat.SurvivalBatch survival,
            int slot
    ) {
        if (!monster.hasMinecraftEntity()) {
            restoreMinecraftEntity(monster);
            return;
        }

        var entity = arenaWorld.getEntity(monster.minecraftEntityId());
        if (monster.state() == MonsterState.DEAD) {
            return;
        }

        if (!(entity instanceof SemionMonsterEntity monsterEntity) || entity.isRemoved()) {
            if (monster.health() <= 0) {
                monster.syncHealth(0);
            } else {
                monster.clearMinecraftEntityReference();
                restoreMinecraftEntity(monster);
            }
            return;
        }

        monster.syncLaneProgress(survival == null ? laneLayout.progressAt(monsterEntity.position())
                : survival.progress(slot, laneLayout, monsterEntity.position()));
        if (monster.health() < monsterEntity.getHealth()) {
            monsterEntity.setHealth((float) Math.max(0.1, monster.health()));
        } else {
            monster.syncHealth(monsterEntity.getHealth());
        }
        if (monster.state() == MonsterState.REACHED_BOSS) {
            recordLaneLeak(monster, players);
        }
        if (monster.tickSurvivalScaling(monsterScalingConfig, roundElapsedTicks, survival, slot)) {
            monsterEntity.syncAttributesFromRuntimeMonster();
            monsterEntity.setHealth((float) Math.max(0.1, monster.health()));
        }
    }

    private void restoreMinecraftEntity(Monster monster) {
        if (monster == null || monster.isRemoved() || monster.health() <= 0.0) {
            return;
        }
        Vec3 position = laneLayout.positionAt(monster.laneProgress());
        BlockPos blockPos = BlockPos.containing(position);
        if (!arenaWorld.getChunkSource().hasChunk(blockPos.getX() >> 4, blockPos.getZ() >> 4)) {
            return;
        }
        spawnMinecraftEntity(monster, position);
    }

    private void recordIncomingThreat(Monster monster, Map<UUID, SemionPlayer> players) {
        if (monster == null || players == null) {
            return;
        }
        SemionPlayer laneOwner = players.get(ownerPlayer);
        if (laneOwner != null) {
            laneOwner.matchStats().recordOwnLaneIncomingThreat(monster.attributionThreat(), monster.ownerPlayer().isPresent());
        }
    }

    private void recordLaneLeak(Monster monster, Map<UUID, SemionPlayer> players) {
        if (monster == null || monster.laneLeakRecorded() || players == null) {
            return;
        }
        double threat = monster.attributionThreat();
        SemionPlayer laneOwner = players.get(ownerPlayer);
        if (laneOwner != null) {
            leakedThisRound = true;
            leakedThreatThisRound += Math.max(0.0, threat);
            leakedCountThisRound++;
            laneOwner.matchStats().recordOwnLaneLeakedThreat(threat);
            VillagerAdvStates.onLaneLeak(laneOwner, this);
        }
        monster.ownerPlayer()
                .map(players::get)
                .ifPresent(owner -> owner.matchStats().recordIncomeAttackSuccessThreat(threat));
        monster.markLaneLeakRecorded();
    }

    private void discardMinecraftEntity(Monster monster) {
        retainRoundMonster(monster);
        if (!monster.hasMinecraftEntity()) {
            return;
        }

        var entity = arenaWorld.getEntity(monster.minecraftEntityId());
        if (entity != null) {
            entity.discard();
        }
    }
}
