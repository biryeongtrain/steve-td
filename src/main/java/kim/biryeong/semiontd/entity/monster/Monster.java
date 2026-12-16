package kim.biryeong.semiontd.entity.monster;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;

import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.MonsterScalingConfig;
import kim.biryeong.semiontd.config.WaveMonsterEntry;
import kim.biryeong.semiontd.config.WaveHealingConfig;
import kim.biryeong.semiontd.entity.model.SemionBilModelCache;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.summon.SummonBalancePolicy;
import kim.biryeong.semiontd.summon.SummonRole;
import kim.biryeong.semiontd.summon.SummonTier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class Monster {
    private static final double DEFAULT_PROGRESS_PER_TICK = 0.004;
    public static final double FINAL_DEFENSE_ATTACK_RANGE = 2.0;
    public static final double FINAL_DEFENSE_PROGRESS = 0.90;

    private final String id;
    private final TeamId targetTeam;
    private final int targetLaneId;
    private final Optional<UUID> ownerPlayer;
    private final Optional<TeamId> senderTeam;
    private String senderName;
    private double maxHealth;
    private final double armor;
    private final double resistance;
    private double attackDamage;
    private final AttackKind attackKind;
    private final DamageType damageType;
    private final String entityTypeId;
    private final String blockbenchModelId;
    private final MonsterDimensions dimensions;
    private final long mineralReward;
    private final SummonTier summonTier;
    private final List<SummonRole> summonRoles;
    private final double targetPriority;
    private double movementSpeedMultiplier;
    private double attackRange;
    private int attackIntervalTicks;
    private double attackDamageMultiplier = 1.0;
    private double permanentStatScale = 1.0;
    private double minimumVisualScale = 0.10;
    private double attackSpeedMultiplier = 1.0;
    private double health;
    private double laneProgress;
    private int minecraftEntityId = -1;
    private double spawnX;
    private double spawnY;
    private double spawnZ;
    private MonsterState state = MonsterState.SPAWNING;
    private Optional<UUID> lastHitPlayerId = Optional.empty();
    private KillSourceKind lastHitSourceKind = KillSourceKind.UNKNOWN;
    private boolean rewardGranted;
    private boolean laneLeakRecorded;
    private int activeTicks;
    private int laneBreachTicks;
    private int survivalScalingIntervalTicks;
    private int survivalScalingStacks;
    private boolean finalDefenseCombat;
    private final Map<MonsterDataKey<?>, Object> data = new HashMap<>();
    private final UUID logicalId = UUID.randomUUID();
    private MonsterOrigin origin = MonsterOrigin.BUILDER_PROXY;
    private UUID transactionId;
    private long paidEmerald;
    private long baseIncomeGain;
    private final MonsterSupportMetrics supportMetrics = new MonsterSupportMetrics();
    private final MonsterShield physicalShield = new MonsterShield(DamageType.PHYSICAL);
    private final MonsterShield magicShield = new MonsterShield(DamageType.MAGIC);
    private long supportGameTime;
    private WaveHealingConfig waveHealing;
    private final WaveHealingState waveHealingState = new WaveHealingState();

    public Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            long mineralReward
    ) {
        this(
                id,
                targetTeam,
                targetLaneId,
                ownerPlayer,
                senderTeam,
                maxHealth,
                armor,
                attackDamage,
                attackKind,
                entityTypeId,
                null,
                DamageType.PHYSICAL,
                0,
                MonsterDimensions.DEFAULT,
                null,
                List.of(),
                mineralReward
        );
    }

    public Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            String blockbenchModelId,
            MonsterDimensions dimensions,
            long mineralReward
    ) {
        this(
                id,
                targetTeam,
                targetLaneId,
                ownerPlayer,
                senderTeam,
                maxHealth,
                armor,
                attackDamage,
                attackKind,
                entityTypeId,
                blockbenchModelId,
                DamageType.PHYSICAL,
                0,
                dimensions,
                null,
                List.of(),
                mineralReward
        );
    }

    public Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            String blockbenchModelId,
            long mineralReward
    ) {
        this(
                id,
                targetTeam,
                targetLaneId,
                ownerPlayer,
                senderTeam,
                maxHealth,
                armor,
                attackDamage,
                attackKind,
                entityTypeId,
                blockbenchModelId,
                DamageType.PHYSICAL,
                0,
                MonsterDimensions.DEFAULT,
                null,
                List.of(),
                mineralReward
        );
    }

    public Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            String blockbenchModelId,
            DamageType damageType,
            double resistance,
            SummonTier summonTier,
            List<SummonRole> summonRoles,
            long mineralReward
    ) {
        this(
                id,
                targetTeam,
                targetLaneId,
                ownerPlayer,
                senderTeam,
                maxHealth,
                armor,
                attackDamage,
                attackKind,
                entityTypeId,
                blockbenchModelId,
                damageType,
                resistance,
                MonsterDimensions.DEFAULT,
                summonTier,
                summonRoles,
                mineralReward
        );
    }

    public Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            String blockbenchModelId,
            DamageType damageType,
            double resistance,
            MonsterDimensions dimensions,
            SummonTier summonTier,
            List<SummonRole> summonRoles,
            long mineralReward
    ) {
        this(
                id,
                targetTeam,
                targetLaneId,
                ownerPlayer,
                senderTeam,
                maxHealth,
                armor,
                attackDamage,
                attackKind,
                entityTypeId,
                blockbenchModelId,
                damageType,
                resistance,
                dimensions,
                summonTier,
                summonRoles,
                mineralReward,
                0.0,
                WaveMonsterEntry.DEFAULT_MOVEMENT_SPEED_MULTIPLIER,
                WaveMonsterEntry.defaultAttackRange(attackKind),
                WaveMonsterEntry.DEFAULT_ATTACK_INTERVAL_TICKS
        );
    }

    private Monster(
            String id,
            TeamId targetTeam,
            int targetLaneId,
            Optional<UUID> ownerPlayer,
            Optional<TeamId> senderTeam,
            double maxHealth,
            double armor,
            double attackDamage,
            AttackKind attackKind,
            String entityTypeId,
            String blockbenchModelId,
            DamageType damageType,
            double resistance,
            MonsterDimensions dimensions,
            SummonTier summonTier,
            List<SummonRole> summonRoles,
            long mineralReward,
            double targetPriority,
            double movementSpeedMultiplier,
            double attackRange,
            int attackIntervalTicks
    ) {
        this.id = id;
        this.targetTeam = targetTeam;
        this.targetLaneId = targetLaneId;
        this.ownerPlayer = ownerPlayer;
        this.senderTeam = senderTeam;
        this.maxHealth = maxHealth;
        this.armor = armor;
        this.resistance = Math.max(0, resistance);
        this.attackDamage = attackDamage;
        this.attackKind = attackKind;
        this.damageType = damageType == null ? DamageType.PHYSICAL : damageType;
        String normalizedEntityTypeId = SemionBilModelCache.normalize(entityTypeId);
        this.blockbenchModelId = SemionBilModelCache.normalize(blockbenchModelId);
        this.entityTypeId = normalizedEntityTypeId == null && this.blockbenchModelId == null ? "minecraft:zombie" : normalizedEntityTypeId;
        this.dimensions = MonsterDimensions.orDefault(dimensions);
        this.mineralReward = mineralReward;
        this.summonTier = summonTier;
        this.summonRoles = summonRoles == null ? List.of() : List.copyOf(summonRoles);
        this.targetPriority = targetPriority;
        this.movementSpeedMultiplier = movementSpeedMultiplier;
        this.attackRange = attackRange;
        this.attackIntervalTicks = attackIntervalTicks;
        this.health = maxHealth;
    }

    public static Monster fromWaveEntry(WaveMonsterEntry entry, TeamId targetTeam, int targetLaneId) {
        return fromWaveEntry(entry, targetTeam, targetLaneId, MonsterOrigin.BUILDER_PROXY);
    }

    public static Monster fromWaveEntry(WaveMonsterEntry entry, TeamId targetTeam, int targetLaneId, MonsterOrigin origin) {
        Monster monster = new Monster(
                entry.id(),
                targetTeam,
                targetLaneId,
                Optional.empty(),
                Optional.empty(),
                entry.health(),
                entry.armor(),
                entry.attackDamage(),
                entry.attackKind(),
                entry.entityType(),
                entry.blockbenchModelId(),
                DamageType.PHYSICAL,
                0.0,
                entry.dimensions(),
                null,
                List.of(),
                entry.mineralReward(),
                entry.targetPriority(),
                entry.movementSpeedMultiplier(),
                entry.attackRange(),
                entry.attackIntervalTicks()
        );
        monster.setOrigin(java.util.Objects.requireNonNull(origin, "origin"));
        monster.waveHealing = entry.healing();
        return monster;
    }

    public WaveHealingConfig waveHealing() {
        return waveHealing;
    }

    public WaveHealingState waveHealingState() {
        return waveHealingState;
    }

    public String id() {
        return id;
    }

    public UUID logicalId() {
        return logicalId;
    }

    public MonsterOrigin origin() {
        return origin;
    }

    public void setOrigin(MonsterOrigin origin) {
        this.origin = java.util.Objects.requireNonNull(origin, "origin");
    }

    public Optional<UUID> transactionId() {
        return Optional.ofNullable(transactionId);
    }

    public long paidEmerald() {
        return paidEmerald;
    }

    public long baseIncomeGain() {
        return baseIncomeGain;
    }

    public void setSummonTransaction(UUID transactionId, long paidEmerald, long baseIncomeGain) {
        if (transactionId == null || paidEmerald < 0 || baseIncomeGain < 0) {
            throw new IllegalArgumentException("Summon transaction must have an ID and non-negative values.");
        }
        if (this.transactionId != null && (!this.transactionId.equals(transactionId)
                || this.paidEmerald != paidEmerald || this.baseIncomeGain != baseIncomeGain)) {
            throw new IllegalStateException("A logical monster cannot change purchase transaction.");
        }
        this.transactionId = transactionId;
        this.paidEmerald = paidEmerald;
        this.baseIncomeGain = baseIncomeGain;
    }

    public MonsterSupportMetrics supportMetrics() {
        return supportMetrics;
    }

    public void expireShields(long gameTime) {
        supportGameTime = gameTime;
        physicalShield.expire(gameTime);
        magicShield.expire(gameTime);
    }

    public boolean grantShield(DamageType type, double amount, int durationTicks, long gameTime, Monster source) {
        if (!canReceiveUtilitySupportFrom(source) || type == null || type == DamageType.TRUE) {
            return false;
        }
        supportGameTime = gameTime;
        return shield(type).grant(amount, gameTime, durationTicks, source);
    }

    public boolean canReceiveUtilitySupportFrom(Monster source) {
        return source != null && source.isAlive() && source.health() > 0.0 && !source.laneLeakRecorded()
                && isAlive() && health > 0.0 && !laneLeakRecorded
                && origin != MonsterOrigin.BUILDER_PROXY && !id.equals("warden_boss_15")
                && targetTeam == source.targetTeam() && targetLaneId == source.targetLaneId();
    }

    public double shieldRemaining(DamageType type, long gameTime) {
        return type == DamageType.TRUE ? 0.0 : shield(type).remaining(gameTime);
    }

    public Optional<UUID> shieldBuyer(DamageType type, long gameTime) {
        return type == DamageType.TRUE ? Optional.empty() : shield(type).buyer(gameTime);
    }

    private MonsterShield shield(DamageType type) {
        return switch (type) {
            case PHYSICAL -> physicalShield;
            case MAGIC -> magicShield;
            case TRUE -> throw new IllegalArgumentException("True damage has no shield.");
        };
    }

    public TeamId targetTeam() {
        return targetTeam;
    }

    public int targetLaneId() {
        return targetLaneId;
    }

    public Optional<UUID> ownerPlayer() {
        return ownerPlayer;
    }

    public Optional<TeamId> senderTeam() {
        return senderTeam;
    }

    public Optional<String> senderName() {
        return Optional.ofNullable(senderName);
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public double laneProgress() {
        return laneProgress;
    }

    public double health() {
        return health;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double armor() {
        return armor;
    }

    public double resistance() {
        return resistance;
    }

    public double attackDamage() {
        return attackDamage * attackDamageMultiplier * permanentStatScale;
    }

    /**
     * Permanently scales this monster without allowing the scale operation itself to kill it.
     * The maximum-health change preserves the current health ratio; attack and visual scale are
     * retained independently so later survival-scaling updates do not erase the effect.
     */
    public void applyPermanentStatScale(double factor, double minimumVisualScale) {
        applyPermanentStatScale(factor, factor, minimumVisualScale);
    }

    public void applyPermanentStatScale(double factor, double healthFactor, double minimumVisualScale) {
        if (!Double.isFinite(factor) || factor <= 0.0 || factor > 1.0
                || !Double.isFinite(healthFactor) || healthFactor <= 0.0 || healthFactor > 1.0
                || !Double.isFinite(minimumVisualScale) || minimumVisualScale <= 0.0 || minimumVisualScale > 1.0) {
            throw new IllegalArgumentException("Permanent monster stat and visual scales must be in (0, 1].");
        }
        double previousMaxHealth = Math.max(0.000001, maxHealth);
        double healthRatio = Math.max(0.0, Math.min(1.0, health / previousMaxHealth));
        maxHealth = Math.max(0.000001, maxHealth * healthFactor);
        health = Math.max(0.000001, maxHealth * healthRatio);
        permanentStatScale = Math.max(Double.MIN_NORMAL, permanentStatScale * factor);
        this.minimumVisualScale = minimumVisualScale;
    }

    public double permanentStatScale() {
        return permanentStatScale;
    }

    /** Purchase-time body modifiers survive entity recreation and preserve the health ratio. */
    public void applyAugmentBodyModifiers(double healthMultiplier, double damageMultiplier) {
        if (!Double.isFinite(healthMultiplier) || healthMultiplier <= 0
                || !Double.isFinite(damageMultiplier) || damageMultiplier <= 0) {
            throw new IllegalArgumentException("Augment body multipliers must be positive and finite.");
        }
        maxHealth *= healthMultiplier;
        health *= healthMultiplier;
        attackDamage *= damageMultiplier;
    }

    public double visualScale() {
        return Math.max(minimumVisualScale, permanentStatScale);
    }

    public AttackKind attackKind() {
        return attackKind;
    }

    public DamageType damageType() {
        return damageType;
    }

    public Optional<SummonTier> summonTier() {
        return Optional.ofNullable(summonTier);
    }

    public List<SummonRole> summonRoles() {
        return summonRoles;
    }

    public double targetPriority() {
        return targetPriority;
    }

    /**
     * 유닛마다 다른 이동 속도·사거리·공격 간격을 줍니다(침공군처럼 소환 기본값과 다른 유닛).
     * 공격 간격은 공격 애니메이션 길이에 맞춰, 모션이 끝나기 전에 다음 공격이 시작되지 않게 잡습니다.
     */
    public void applyCombatProfile(double movementSpeedMultiplier, double attackRange, int attackIntervalTicks) {
        this.movementSpeedMultiplier = movementSpeedMultiplier;
        this.attackRange = attackRange;
        this.attackIntervalTicks = Math.max(1, attackIntervalTicks);
    }

    public double movementSpeedMultiplier() {
        return movementSpeedMultiplier;
    }

    public double attackRange() {
        return inFinalDefenseCombat() ? FINAL_DEFENSE_ATTACK_RANGE : attackRange;
    }

    public int attackIntervalTicks() {
        return Math.max(1, (int) Math.ceil(attackIntervalTicks / attackSpeedMultiplier));
    }

    public void applyAttackModifiers(double damageMultiplier, double speedMultiplier) {
        attackDamageMultiplier = Math.max(0.0, damageMultiplier);
        attackSpeedMultiplier = Math.max(0.01, speedMultiplier);
    }

    public void enterFinalDefenseCombat() {
        finalDefenseCombat = true;
    }

    public boolean inFinalDefenseCombat() {
        return finalDefenseCombat;
    }

    public double targetPriorityScore() {
        double rolePriority = summonRoles.stream()
                .mapToInt(SummonRole::targetPriority)
                .max()
                .orElse(0);
        double threatBonus = summonRoles.contains(SummonRole.SIEGE)
                && laneProgress >= SummonBalancePolicy.SIEGE_NEAR_BOSS_PROGRESS
                ? SummonBalancePolicy.SIEGE_NEAR_BOSS_TARGET_BONUS
                : 0;
        if (CombatRuntime.enabled()) {
            return CombatRuntime.decide(CombatRule.PRIORITY,
                    () -> laneProgress * 100.0 + targetPriority + rolePriority + threatBonus,
                    laneProgress, targetPriority, rolePriority, summonRoles.contains(SummonRole.SIEGE) ? 1 : 0,
                    SummonBalancePolicy.SIEGE_NEAR_BOSS_PROGRESS, SummonBalancePolicy.SIEGE_NEAR_BOSS_TARGET_BONUS);
        }
        return (laneProgress * 100.0) + targetPriority + rolePriority + threatBonus;
    }

    public long mineralReward() {
        return mineralReward;
    }

    public String entityTypeId() {
        return entityTypeId == null ? "minecraft:zombie" : entityTypeId;
    }

    public Optional<String> blockbenchModelId() {
        return Optional.ofNullable(blockbenchModelId);
    }

    public MonsterDimensions dimensions() {
        return dimensions;
    }

    public int minecraftEntityId() {
        return minecraftEntityId;
    }

    public boolean hasMinecraftEntity() {
        return minecraftEntityId >= 0;
    }

    public double spawnX() {
        return spawnX;
    }

    public double spawnY() {
        return spawnY;
    }

    public double spawnZ() {
        return spawnZ;
    }

    public MonsterState state() {
        return state;
    }

    public Optional<UUID> lastHitPlayerId() {
        return lastHitPlayerId;
    }

    public KillSourceKind lastHitSourceKind() {
        return lastHitSourceKind;
    }

    public boolean rewardGranted() {
        return rewardGranted;
    }

    public boolean laneLeakRecorded() {
        return laneLeakRecorded;
    }

    public int activeTicks() {
        return activeTicks;
    }

    public int laneBreachTicks() {
        return laneBreachTicks;
    }

    public int survivalScalingIntervalTicks() {
        return survivalScalingIntervalTicks;
    }

    public int survivalScalingStacks() {
        return survivalScalingStacks;
    }

    public double attributionThreat() {
        return Math.max(1.0, maxHealth + Math.max(0.0, attackDamage));
    }

    public <T> void setData(MonsterDataKey<T> key, T value) {
        if (key == null) {
            return;
        }
        if (value == null) {
            removeData(key);
            return;
        }
        if (!key.type().isInstance(value)) {
            throw new IllegalArgumentException("Monster data " + key.id() + " requires " + key.type().getName());
        }
        data.put(key, value);
    }

    public <T> Optional<T> getData(MonsterDataKey<T> key) {
        if (key == null) {
            return Optional.empty();
        }
        Object value = data.get(key);
        return value == null ? Optional.empty() : Optional.of(key.cast(value));
    }

    public void removeData(MonsterDataKey<?> key) {
        if (key != null) {
            data.remove(key);
        }
    }

    public boolean isAlive() {
        return state == MonsterState.ALIVE || state == MonsterState.SPAWNING;
    }

    public boolean isRemoved() {
        return state == MonsterState.DEAD || state == MonsterState.REMOVED;
    }

    public void tickLaneMovement() {
        if (state == MonsterState.SPAWNING) {
            state = MonsterState.ALIVE;
        }
        if (state != MonsterState.ALIVE) {
            return;
        }

        laneProgress = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.PROGRESS, () -> Math.min(1.0, laneProgress + DEFAULT_PROGRESS_PER_TICK),
                        laneProgress, DEFAULT_PROGRESS_PER_TICK)
                : Math.min(1.0, laneProgress + DEFAULT_PROGRESS_PER_TICK);
        if (laneProgress >= 1.0) {
            state = MonsterState.REACHED_BOSS;
        }
    }

    public void syncLaneProgress(double laneProgress) {
        this.laneProgress = Math.max(0.0, Math.min(1.0, laneProgress));
        if (state == MonsterState.SPAWNING) {
            state = MonsterState.ALIVE;
        }
        if (this.laneProgress >= FINAL_DEFENSE_PROGRESS) {
            enterFinalDefenseCombat();
        }
        if (state == MonsterState.ALIVE && this.laneProgress >= 1.0) {
            state = MonsterState.REACHED_BOSS;
        }
    }

    public void syncHealth(double health) {
        this.health = Math.max(0.0, Math.min(maxHealth, health));
        if (state == MonsterState.SPAWNING && this.health > 0) {
            state = MonsterState.ALIVE;
        }
        if (this.health <= 0) {
            state = MonsterState.DEAD;
        }
    }

    public void damage(double amount) {
        damage(amount, DamageType.PHYSICAL);
    }

    private double maxHitHealthRatio;

    /** 라인에 남은 몬스터 수에서 빠지는지(정원사에게 지배당한 적 등). 이것만 남으면 라인이 정리된 것으로 봅니다. */
    private boolean excludedFromLaneCount;

    public boolean excludedFromLaneCount() {
        return excludedFromLaneCount;
    }

    public void setExcludedFromLaneCount(boolean excluded) {
        excludedFromLaneCount = excluded;
    }

    /** 한 번에 받는 피해의 상한(최대 체력 비율). 0이면 상한이 없습니다. */
    public void setMaxHitHealthRatio(double ratio) {
        maxHitHealthRatio = Math.max(0.0, ratio);
    }

    public double maxHitHealthRatio() {
        return maxHitHealthRatio;
    }

    public void damage(double amount, DamageType incomingDamageType) {
        damageResult(amount, incomingDamageType);
    }

    /** Temporary physical armor reduction; the monster's permanent defenses remain unchanged. */
    public void damage(double amount, DamageType incomingDamageType, double armorReduction) {
        damageResult(amount, incomingDamageType, armorReduction);
    }

    public DamageResult damageResult(double amount, DamageType incomingDamageType) {
        return damageResult(amount, incomingDamageType, 0.0);
    }

    public DamageResult damageResult(double amount, DamageType incomingDamageType, double armorReduction) {
        if (!Double.isFinite(amount) || amount <= 0 || (!isAlive() && state != MonsterState.REACHED_BOSS)) {
            return new DamageResult(0.0, 0.0, 0.0);
        }
        DamageType damageType = incomingDamageType == null ? DamageType.PHYSICAL : incomingDamageType;
        if (!CombatRuntime.enabled()) {
            return applyDamage(amount, damageType, armorReduction);
        }
        double held = damageType == DamageType.TRUE ? 0.0 : shield(damageType).remaining(supportGameTime);
        double before = health;
        double reduction = Double.isFinite(armorReduction) ? armorReduction : 0.0;
        int kind = switch (damageType) {
            case PHYSICAL -> 0;
            case MAGIC -> 1;
            case TRUE -> 2;
        };
        var nativeHit = CombatRuntime.hit(kind, amount, armor, resistance, reduction, held, before, maxHealth, maxHitHealthRatio);
        if (nativeHit != null) {
            if (damageType != DamageType.TRUE) {
                shield(damageType).absorb(nativeHit.absorbed(), supportGameTime);
            }
            health = nativeHit.health();
            if (health <= 0) state = MonsterState.DEAD;
            return new DamageResult(nativeHit.attempted(), nativeHit.applied(), nativeHit.absorbed());
        }
        DamageResult result = applyDamage(amount, damageType, armorReduction);
        CombatRuntime.observeHit(id,
                new CombatRuntime.Damage(result.healthDamageAttempted(), result.appliedDamage(), result.absorbedDamage(), health),
                kind, amount, armor, resistance, reduction, held, before, maxHealth, maxHitHealthRatio);
        return result;
    }

    private DamageResult applyDamage(double amount, DamageType damageType, double armorReduction) {
        double defense = switch (damageType) {
            case PHYSICAL -> armor * (1.0 - (Double.isFinite(armorReduction) ? Math.clamp(armorReduction, 0.0, 1.0) : 0.0));
            case MAGIC -> resistance;
            case TRUE -> 0;
        };
        double effectiveDamage = damageType == DamageType.TRUE
                ? amount
                : amount * 100.0 / (100.0 + Math.max(0.0, defense));
        double absorbed = damageType == DamageType.TRUE ? 0.0 : shield(damageType).absorb(effectiveDamage, supportGameTime);
        effectiveDamage -= absorbed;
        if (maxHitHealthRatio > 0.0) {
            // 크리킹처럼 한 번에 받는 피해에 상한이 있는 몬스터.
            effectiveDamage = Math.min(effectiveDamage, maxHealth * maxHitHealthRatio);
        }
        double applied = Math.min(health, effectiveDamage);
        health = Math.max(0, health - effectiveDamage);
        if (health <= 0) {
            state = MonsterState.DEAD;
        }
        return new DamageResult(effectiveDamage, applied, absorbed);
    }

    public record DamageResult(double healthDamageAttempted, double appliedDamage, double absorbedDamage) {
    }

    public void heal(double amount) {
        if (!Double.isFinite(amount) || amount <= 0 || !isAlive() || health <= 0.0) {
            return;
        }
        health = Math.min(maxHealth, health + amount);
    }

    public boolean tickSurvivalScaling(MonsterScalingConfig config, int roundElapsedTicks,
                                       kim.biryeong.semiontd.combat.SurvivalBatch batch, int slot) {
        if (batch == null || !batch.matches(slot, this, config, roundElapsedTicks)) {
            return tickSurvivalScaling(config, roundElapsedTicks);
        }
        if (state != MonsterState.ALIVE && state != MonsterState.SPAWNING && state != MonsterState.REACHED_BOSS) {
            return false;
        }
        if (batch.useNative()) {
            activeTicks = batch.activeTicks(slot);
            laneBreachTicks = batch.breachTicks(slot);
            survivalScalingIntervalTicks = batch.intervalTicks(slot);
            boolean scale = batch.grows(slot);
            if (scale) applySurvivalScaling(config);
            return scale;
        }
        boolean scaled = tickSurvivalScaling(config, roundElapsedTicks);
        batch.compare(slot, this, scaled);
        return scaled;
    }

    public boolean tickSurvivalScaling(MonsterScalingConfig config, int roundElapsedTicks) {
        if (state != MonsterState.ALIVE && state != MonsterState.SPAWNING && state != MonsterState.REACHED_BOSS) {
            return false;
        }

        activeTicks++;
        if (state == MonsterState.REACHED_BOSS) {
            laneBreachTicks++;
        } else {
            laneBreachTicks = 0;
        }

        MonsterScalingConfig safeConfig = config == null ? MonsterScalingConfig.defaultConfig() : config;
        if (!safeConfig.enabled() || !scalingAppliesToSource(safeConfig)) {
            survivalScalingIntervalTicks = 0;
            return false;
        }

        boolean survivedLongEnough = activeTicks >= safeConfig.survivalDelayTicks();
        boolean roundDelayReached = roundElapsedTicks >= safeConfig.survivalDelayTicks();
        boolean breachDelayReached = laneBreachTicks >= safeConfig.laneBreachDelayTicks();
        if (!survivedLongEnough || (!roundDelayReached && !breachDelayReached)) {
            survivalScalingIntervalTicks = 0;
            return false;
        }

        survivalScalingIntervalTicks++;
        if (survivalScalingIntervalTicks < safeConfig.intervalTicks()) {
            return false;
        }

        survivalScalingIntervalTicks = 0;
        applySurvivalScaling(safeConfig);
        return true;
    }

    private boolean scalingAppliesToSource(MonsterScalingConfig config) {
        return ownerPlayer.isPresent() ? config.scaleIncomeMonsters() : config.scaleWaveMonsters();
    }

    private void applySurvivalScaling(MonsterScalingConfig config) {
        double healthMultiplier = 1.0 + config.healthGrowthPercentPerInterval() / 100.0;
        double attackDamageMultiplier = 1.0 + config.attackDamageGrowthPercentPerInterval() / 100.0;
        maxHealth *= healthMultiplier;
        health = Math.min(maxHealth, health * healthMultiplier);
        attackDamage *= attackDamageMultiplier;
        survivalScalingStacks++;
    }

    public void recordLastHit(UUID playerId, KillSourceKind sourceKind) {
        lastHitPlayerId = Optional.ofNullable(playerId);
        lastHitSourceKind = sourceKind == null ? KillSourceKind.UNKNOWN : sourceKind;
    }

    public void recordBossHit() {
        lastHitPlayerId = Optional.empty();
        lastHitSourceKind = KillSourceKind.BOSS;
    }

    public void markRewardGranted() {
        rewardGranted = true;
    }

    public void markLaneLeakRecorded() {
        laneLeakRecorded = true;
    }

    public void markRemoved() {
        state = MonsterState.REMOVED;
    }

    public void clearMinecraftEntityReference() {
        minecraftEntityId = -1;
    }

    public void markMinecraftEntitySpawned(int minecraftEntityId, double spawnX, double spawnY, double spawnZ) {
        this.minecraftEntityId = minecraftEntityId;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
    }
}
