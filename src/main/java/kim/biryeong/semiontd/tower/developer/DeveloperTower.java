package kim.biryeong.semiontd.tower.developer;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * Runtime tower for the 개발자 family.
 *
 * <p>Base stats here are ordinary — close to the live medians for their tier. Everything that makes
 * the family strong is layered on at query time from {@link DeveloperTowerData}: accumulated
 * patches, whichever of the 25 defects landed on this particular tower, and the permanent
 * optimisation trades. None of it is ever written back into the shared balance runtime, so one
 * player's patches cannot leak into another lane.
 *
 * <p>Two mechanics deliberately reuse a single existing lever. Instability stalls, 널 포인터 and
 * 긴급 점검 all express "this tower does nothing right now" by returning a zero attack range:
 * {@code TowerAttackMonsterGoal.tick} bails out on {@code attackRange() <= 0.0} and already handles
 * clearing the target, stopping navigation and dropping to the idle animation.
 */
public class DeveloperTower extends ProductionTower {
    /** Ticks the residual 오버킬 field keeps pulsing after a kill. */
    private static final int OVERKILL_DURATION_TICKS = 40;

    /** How long 지연 로딩 stays in its weak phase. */
    private static final int LAZY_LOADING_WARMUP_TICKS = 200;

    /** Window 은신 uses to decide the tower has been left alone. */
    private static final int STEALTH_QUIET_TICKS = 60;

    /** Extra ticks 캐시 미스 adds to the first attack after switching target. */
    private static final int CACHE_MISS_PENALTY_TICKS = 10;

    private boolean waveActive;
    private int waveTicks;
    private int currentRoundNumber;

    /** Rolled once per wave; a tower that failed the roll is dead weight for the whole wave. */
    private boolean nullPointerDown;

    /** Instability stall, also rolled per wave. */
    private int stallTicksRemaining;
    private boolean stallRolled;

    /** 첫 공격 헛방 consumes one swing at the start of every wave. */
    private boolean firstMissPending;

    /** 무한 루프 holds this target until it dies. */
    private UUID lockedTargetId;

    /** 캐시 미스 needs to know when the target changed. */
    private UUID lastTargetId;
    private int cacheMissTicks;

    /** 은신 pays out only while nothing has touched the tower. */
    private long lastDamagedGameTick = Long.MIN_VALUE;
    private long gameTick;

    /** 예외 처리 fires once and then halves this tower for the rest of the wave. */
    private boolean exceptionTriggeredThisWave;

    /** 가비지 컬렉션 fires once per wave when a patch can pay for the recovery. */
    private boolean garbageCollectionTriggeredThisWave;

    /** 좀비 프로세스 grace period once health hits zero. */
    private int zombieTicksRemaining;
    private boolean zombieConsumedThisRound;

    /** 버퍼 오버런 reads the candidate list captured during target selection. */
    private int lastCandidateCount;

    /** 오버킬 residual field. */
    private Vec3 overkillPosition;
    private int overkillTicksRemaining;

    /**
     * Kept so the residual field can still name a source after the target is gone.
     *
     * <p>{@link MonsterAreaEffectRequest} requires a non-null tower entity and {@code execute}
     * receives only the lane, so the reference has to be captured while the tower is alive.
     */
    private SemionTowerEntity spawnedEntity;

    private RandomSource random = RandomSource.create();

    /** Snapshot after onWaveStarted. Seed is for the next attack, after any failure rolls. */
    public double[][] combatProfile(long seed, int species) {
        if (!waveActive || waveTicks != 0) {
            throw new IllegalStateException("Capture developer at wave start");
        }
        int role = 0;
        var all = DeveloperTowers.all();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(type().id())) role = i + 1;
        }
        if (role == 0) throw new IllegalStateException("Unknown developer tower " + type().id());
        int bugs = 0;
        int copied = 0;
        int opts = 0;
        for (var bug : DeveloperTowerData.bugs(this)) bugs |= 1 << bug.ordinal();
        for (var bug : DeveloperTowerData.copiedBugs(this)) copied |= 1 << bug.ordinal();
        for (var opt : DeveloperTowerData.optimizations(this)) opts |= 1 << opt.ordinal();
        return new double[][] {
                {role,
                        bugs,
                        opts},
                {copied,
                        augmentSnapshot().has(DeveloperAugments.INTENDED) ? 1 : 0,
                        augmentSnapshot().parameter(DeveloperAugments.COPIER, "bonusRatio", .5)},
                {stallTicksRemaining,
                        nullPointerDown || DeveloperTowerData.underMaintenance(this, currentRoundNumber) ? 1 : 0,
                        situationalDamageMultiplier() - 1.0},
                {(int) (seed >>> 32),
                        (int) seed,
                        species},
                {health(),
                        type().maxHealth(),
                        quietTicks()},
                {DeveloperTowerData.activeAmount(this, DeveloperPatch.ATTACK),
                        DeveloperTowerData.activeAmount(this, DeveloperPatch.RANGE),
                        DeveloperTowerData.activeAmount(this, DeveloperPatch.FIRE_RATE)},
                {DeveloperTowerData.activeAmount(this, DeveloperPatch.HEALTH),
                        DeveloperTowerData.activeAmount(this, DeveloperPatch.AGGRO),
                        DeveloperTowerData.activeCount(this, DeveloperPatch.ATTACK)},
                {DeveloperTowerData.activeCount(this, DeveloperPatch.RANGE),
                        DeveloperTowerData.activeCount(this, DeveloperPatch.FIRE_RATE),
                        DeveloperTowerData.activeCount(this, DeveloperPatch.HEALTH)},
                {DeveloperTowerData.activeCount(this, DeveloperPatch.AGGRO),
                        DeveloperTowerData.leakRounds(this),
                        canReceiveAllyHealing() ? 0 : 1},
                {DeveloperBalance.patchMilestoneThreshold(1),
                        DeveloperBalance.patchMilestoneThreshold(2),
                        DeveloperBalance.patchMilestoneThreshold(3)},
                {DeveloperBalance.attackSplashRadius(1),
                        DeveloperBalance.attackSplashRadius(2),
                        DeveloperBalance.attackSplashRadius(3)},
                {DeveloperBalance.attackSplashRatio(1),
                        DeveloperBalance.attackSplashRatio(2),
                        DeveloperBalance.attackSplashRatio(3)},
                {DeveloperBalance.defenseDamageReduction(1),
                        DeveloperBalance.defenseDamageReduction(2),
                        DeveloperBalance.defenseDamageReduction(3)},
                {DeveloperOptimization.RANGE.cost(),
                        DeveloperOptimization.RANGE.gain(),
                        DeveloperOptimization.JUDGEMENT.gain()},
                {DeveloperOptimization.DURABILITY.cost(),
                        DeveloperOptimization.DURABILITY.gain(),
                        DeveloperOptimization.SLOT.gain()},
                {DeveloperOptimization.FIRE_RATE.cost(),
                        DeveloperOptimization.FIRE_RATE.gain(),
                        DeveloperOptimization.ACCURACY.cost()},
                {DeveloperOptimization.ACCURACY.gain(),
                        DeveloperOptimization.ATTACK.cost(),
                        DeveloperOptimization.ATTACK.gain()},
                {DeveloperBug.PRIMITIVE.primary(),
                        DeveloperBug.PRIMITIVE.secondary(),
                        DeveloperBug.BOUNDARY.primary()},
                {DeveloperBug.BOUNDARY.secondary(),
                        DeveloperBug.FLOATING_POINT.primary(),
                        DeveloperBug.INTEGER_OVERFLOW.primary()},
                {DeveloperBug.INTEGER_OVERFLOW.secondary(),
                        DeveloperBug.TIMEOUT.primary(),
                        DeveloperBug.TIMEOUT.secondary()},
                {DeveloperBug.BUFFER_OVERRUN.primary(),
                        DeveloperBug.BUFFER_OVERRUN.secondary(),
                        DeveloperBug.HARDCODED.primary()},
                {DeveloperBug.HARDCODED.secondary(),
                        (int) DeveloperBug.OVERKILL.primary(),
                        DeveloperBug.OVERKILL.secondary()},
                {DeveloperBug.AGGRO_STORM.primary(),
                        DeveloperBug.STEALTH.primary(),
                        DeveloperBug.STEALTH.secondary()},
                {(int) DeveloperBug.ZOMBIE_PROCESS.primary(),
                        DeveloperBug.EXCEPTION_HANDLING.primary(),
                        DeveloperBug.EXCEPTION_HANDLING.secondary()},
                {DeveloperBug.GARBAGE_COLLECTION.primary(),
                        DeveloperBug.SIGN_FLIP.primary(),
                        DeveloperBug.MEMORY_LEAK.primary()},
                {DeveloperBug.MEMORY_LEAK.secondary(),
                        (int) DeveloperBug.CACHE_MISS.primary(),
                        DeveloperBug.LAZY_LOADING.primary()},
                {DeveloperBug.LAZY_LOADING.secondary(),
                        cooldownTicksRemaining(),
                        isTemporaryCopy() ? 1 : 0}
        };
    }

    private int quietTicks() {
        return lastDamagedGameTick == Long.MIN_VALUE ? STEALTH_QUIET_TICKS
                : (int) Math.min(STEALTH_QUIET_TICKS, gameTick - lastDamagedGameTick);
    }

    record Counters(long ticks, long stall, long offline, long cache, long quiet, long overkill,
                    long action, long candidates, long exception, long collected, long zombie,
                    long locks, long attackCount, long defenseCount, double attack, double health) {}

    Counters combatCounters() {
        return new Counters(waveTicks, stallTicksRemaining, isOffline() ? 1 : 0, cacheMissTicks, quietTicks(),
                overkillTicksRemaining, cooldownTicksRemaining(), lastCandidateCount,
                exceptionTriggeredThisWave ? 1 : 0, garbageCollectionTriggeredThisWave ? 1 : 0, zombieTicksRemaining,
                lockedTargetId != null ? 1 : 0, DeveloperTowerData.activeAttackPatchCount(this),
                DeveloperTowerData.activeDefensePatchCount(this), DeveloperTowerData.activeAmount(this, DeveloperPatch.ATTACK),
                DeveloperTowerData.activeAmount(this, DeveloperPatch.HEALTH));
    }

    public DeveloperTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public DeveloperTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    /**
     * Replaces the random source.
     *
     * <p>Bug rolls, 정확도 misses and instability stalls all draw from here. Tests and GameTests
     * need this deterministic, and retrofitting an injection point after the fact would mean
     * touching every call site.
     */
    public void useRandom(RandomSource source) {
        if (source != null) {
            this.random = source;
        }
    }

    public RandomSource random() {
        return random;
    }

    SemionTowerEntity spawnedEntity() {
        return spawnedEntity;
    }

    @Override
    protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) {
        super.configureEntityAfterSpawn(entity, lane);
        this.spawnedEntity = entity;
    }

    // ------------------------------------------------------------------ 슬롯과 어그로

    /**
     * Ability towers cost nothing to keep.
     *
     * <p>This is the single most important balance decision in the family. With ability towers on
     * the normal one-slot budget the builder spends three of its opening five slots on things that
     * cannot attack, which put it around 40% of everyone else's damage. Diamonds are the real cost
     * instead — the full ability set runs 620.
     */
    @Override
    public int slotWeight() {
        if (DeveloperTowers.isAbilityTower(type())) {
            return 0;
        }
        return 1 + (hasOptimization(DeveloperOptimization.SLOT) ? DeveloperOptimization.SLOT.extraSlotWeight() : 0);
    }

    @Override
    protected int builderAggroPriority() {
        int base = super.builderAggroPriority();
        double bonus = DeveloperTowerData.activeAmount(this, DeveloperPatch.AGGRO);
        double storm = hasBug(DeveloperBug.AGGRO_STORM) ? DeveloperBug.AGGRO_STORM.primary() : 0;
        double stealth = hasBug(DeveloperBug.STEALTH) ? DeveloperBug.STEALTH.primary() : 0;
        int attack = hasOptimization(DeveloperOptimization.ATTACK) ? 40 : 0;
        if (!CombatRuntime.enabled()) return priority(base, bonus, storm, stealth, attack);
        return (int) CombatRuntime.decide(CombatRule.DEV_PRIORITY,
                () -> priority(base, bonus, storm, stealth, attack), base, bonus, storm, stealth, attack);
    }

    private static int priority(int base, double bonus, double storm, double stealth, int attack) {
        return clampAggro(base + (int) Math.round(bonus) + (int) Math.round(storm)
                - (int) Math.round(stealth) + attack);
    }

    /** Ability towers are bookkeeping, not defence: a lane holding only them counts as fallen. */
    @Override
    public boolean countsForLaneDefense() {
        return !DeveloperTowers.isAbilityTower(type());
    }

    @Override
    public boolean canReceiveAllyHealing() {
        return !hasBug(DeveloperBug.SIGN_FLIP);
    }

    // ------------------------------------------------------------------ 사거리와 간격

    @Override
    public double adjustAttackRange(double baseRange) {
        if (DeveloperTowers.isAbilityTower(type())) {
            return 0.0;
        }
        if (isOffline()) {
            return 0.0;
        }
        double patch = DeveloperTowerData.activeAmount(this, DeveloperPatch.RANGE);
        double cost = hasOptimization(DeveloperOptimization.RANGE) ? DeveloperOptimization.RANGE.costMultiplier() : 1;
        double gain = hasOptimization(DeveloperOptimization.JUDGEMENT) ? 1 + DeveloperOptimization.JUDGEMENT.gain() : 1;
        double primitive = hasBug(DeveloperBug.PRIMITIVE) ? DeveloperBug.PRIMITIVE.primary() : 1;
        if (!CombatRuntime.enabled()) return Math.max(0, baseRange * (1 + patch) * cost * gain * primitive);
        return CombatRuntime.decide(CombatRule.DEV_RANGE,
                () -> Math.max(0, baseRange * (1 + patch) * cost * gain * primitive), baseRange, patch, cost, gain, primitive);
    }

    @Override
    public int adjustAttackInterval(int baseIntervalTicks) {
        // Divide rather than subtract. Subtracting a sum that converges on 1.0 saturates — with the
        // shipped rates the accumulated value passes 100% and the interval would go negative, only
        // to be clamped to one tick for a sixteenfold damage spike. Dividing approaches a finite
        // ceiling instead, so stacking 연사 has diminishing returns rather than a cliff.
        double patch = DeveloperTowerData.activeAmount(this, DeveloperPatch.FIRE_RATE);
        double reach = hasOptimization(DeveloperOptimization.RANGE) ? 1 + DeveloperOptimization.RANGE.gain() : 1;
        double cost = hasOptimization(DeveloperOptimization.FIRE_RATE)
                ? DeveloperOptimization.FIRE_RATE.costMultiplier() : 1;
        double timeout = hasBug(DeveloperBug.TIMEOUT) ? 1 + DeveloperBug.TIMEOUT.primary() : 1;
        double leak = hasBug(DeveloperBug.MEMORY_LEAK) ? 1 + Math.min(DeveloperBug.MEMORY_LEAK.secondary(),
                DeveloperBug.MEMORY_LEAK.primary() * DeveloperTowerData.leakRounds(this)) : 1;
        int cache = cacheMissTicks;
        int ticks = CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.DEV_INTERVAL,
                        () -> period(baseIntervalTicks, patch, reach, cost, timeout, leak, cache),
                        baseIntervalTicks, patch, reach, cost, timeout, leak, cache)
                : period(baseIntervalTicks, patch, reach, cost, timeout, leak, cache);
        return Math.max(minimumAttackIntervalTicks(), ticks);
    }

    private static int period(double base, double patch, double reach, double cost, double timeout, double leak, int cache) {
        return Math.max(1, (int) Math.round(base / (1 + patch) / reach * cost * timeout * leak + cache));
    }

    /**
     * Max health including patches and permanent trades.
     *
     * <p>Overriding {@code effectBaseMaxHealth} rather than only calling {@code syncMaxHealth} keeps
     * timed effects rebasing against the patched value instead of the catalog value, so a shield
     * buff on a heavily patched tower is not silently reverted when it expires.
     */
    @Override
    public double effectBaseMaxHealth() {
        double base = type().maxHealth();
        double patch = DeveloperTowerData.activeAmount(this, DeveloperPatch.HEALTH);
        double durability = hasOptimization(DeveloperOptimization.DURABILITY)
                ? DeveloperOptimization.DURABILITY.costMultiplier() : 1;
        double gain = hasOptimization(DeveloperOptimization.ATTACK) ? 1 + DeveloperOptimization.ATTACK.gain() : 1;
        double slot = hasOptimization(DeveloperOptimization.SLOT) ? 1 + DeveloperOptimization.SLOT.gain() : 1;
        if (!CombatRuntime.enabled()) return Math.max(1, base * (1 + patch) * durability * gain * slot);
        return CombatRuntime.decide(CombatRule.DEV_HP,
                () -> Math.max(1, base * (1 + patch) * durability * gain * slot), base, patch, durability, gain, slot);
    }

    /** Call after anything changes the health multiplier so the entity picks the new value up. */
    public void resyncHealth(PlayerLane lane, boolean healIncrease) {
        syncMaxHealth(effectBaseMaxHealth(), healIncrease);
        onStateChanged(lane);
    }

    // ------------------------------------------------------------------ 피해

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (towerEntity != null) {
            spawnedEntity = towerEntity;
        }
        if (firstMissPending && hasBug(DeveloperBug.FIRST_MISS)) {
            firstMissPending = false;
            return 0.0;
        }
        if (hasOptimization(DeveloperOptimization.ACCURACY)
                && random.nextDouble() < DeveloperOptimization.ACCURACY.cost()) {
            return 0.0;
        }

        double patch = DeveloperTowerData.activeAmount(this, DeveloperPatch.ATTACK);
        double optimization = optimizationDamageMultiplier();
        double bugs = bugDamageMultiplier(towerEntity, target);
        double situational = situationalDamageMultiplier();
        if (!CombatRuntime.enabled()) return Math.max(0, damageAmount * (1 + patch) * optimization * bugs * situational);
        return CombatRuntime.decide(CombatRule.DEV_DAMAGE,
                () -> Math.max(0, damageAmount * (1 + patch) * optimization * bugs * situational),
                damageAmount, patch, optimization, bugs, situational);
    }

    private double optimizationDamageMultiplier() {
        double multiplier = 1.0;
        if (hasOptimization(DeveloperOptimization.DURABILITY)) {
            multiplier *= 1.0 + DeveloperOptimization.DURABILITY.gain();
        }
        if (hasOptimization(DeveloperOptimization.FIRE_RATE)) {
            multiplier *= 1.0 + DeveloperOptimization.FIRE_RATE.gain();
        }
        if (hasOptimization(DeveloperOptimization.ACCURACY)) {
            multiplier *= 1.0 + DeveloperOptimization.ACCURACY.gain();
        }
        if (hasOptimization(DeveloperOptimization.ATTACK)) {
            multiplier *= DeveloperOptimization.ATTACK.costMultiplier();
        }
        if (hasOptimization(DeveloperOptimization.SLOT)) {
            multiplier *= 1.0 + DeveloperOptimization.SLOT.gain();
        }
        return multiplier;
    }

    private double bugDamageMultiplier(SemionTowerEntity towerEntity, SemionMonsterEntity target) {
        double multiplier = 1.0;
        if (hasBug(DeveloperBug.PRIMITIVE)) {
            multiplier *= DeveloperBug.PRIMITIVE.secondary();
        }
        if (hasBug(DeveloperBug.TIMEOUT)) {
            multiplier *= 1.0 + DeveloperBug.TIMEOUT.secondary();
        }
        if (hasBug(DeveloperBug.FLOATING_POINT)) {
            double spread = DeveloperBug.FLOATING_POINT.primary();
            double roll = random.nextDouble();
            multiplier *= CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.DEV_SPREAD,
                    () -> 1.0 + (roll * 2.0 - 1.0) * spread, roll, spread) : 1.0 + (roll * 2.0 - 1.0) * spread;
        }
        boolean unconditional = augmentSnapshot().has(DeveloperAugments.INTENDED);
        if (DeveloperAugments.bonusScale(this, DeveloperBug.BOUNDARY) > 0.0) {
            double edge = adjustAttackRange(type().range()) * DeveloperBug.BOUNDARY.primary();
            if (unconditional || (towerEntity != null && target != null && towerEntity.distanceTo(target) >= edge)) {
                multiplier *= conditionalBugMultiplier(DeveloperBug.BOUNDARY, DeveloperBug.BOUNDARY.secondary() - 1.0);
            }
        }
        if (unconditional || lastCandidateCount >= 5) {
            multiplier *= conditionalBugMultiplier(DeveloperBug.BUFFER_OVERRUN, DeveloperBug.BUFFER_OVERRUN.primary());
        }
        if (hasBug(DeveloperBug.BUFFER_OVERRUN) && lastCandidateCount <= 2) {
            multiplier *= 1.0 - DeveloperBug.BUFFER_OVERRUN.secondary();
        }
        if (DeveloperAugments.bonusScale(this, DeveloperBug.HARDCODED) > 0.0) {
            String latched = DeveloperTowerData.hardcodedType(this);
            String current = monsterId(target);
            if (unconditional || (!latched.isEmpty() && latched.equals(current))) {
                multiplier *= conditionalBugMultiplier(DeveloperBug.HARDCODED, DeveloperBug.HARDCODED.primary() - 1.0);
            }
            if (hasBug(DeveloperBug.HARDCODED) && !latched.isEmpty() && !current.isEmpty() && !latched.equals(current)) {
                multiplier *= DeveloperBug.HARDCODED.secondary();
            }
        }
        if (unconditional || lastDamagedGameTick == Long.MIN_VALUE
                || gameTick - lastDamagedGameTick >= STEALTH_QUIET_TICKS) {
            multiplier *= conditionalBugMultiplier(DeveloperBug.STEALTH, DeveloperBug.STEALTH.secondary());
        }
        if (hasBug(DeveloperBug.EXCEPTION_HANDLING) && exceptionTriggeredThisWave) {
            multiplier *= 1.0 - DeveloperBug.EXCEPTION_HANDLING.secondary();
        }
        if (hasBug(DeveloperBug.ZOMBIE_PROCESS) && zombieTicksRemaining > 0) {
            multiplier *= DeveloperBug.ZOMBIE_PROCESS.secondary();
        }
        if (hasBug(DeveloperBug.LAZY_LOADING) && waveTicks < LAZY_LOADING_WARMUP_TICKS) {
            multiplier *= DeveloperBug.LAZY_LOADING.primary();
        }
        if (unconditional || waveTicks >= LAZY_LOADING_WARMUP_TICKS) {
            multiplier *= conditionalBugMultiplier(DeveloperBug.LAZY_LOADING, DeveloperBug.LAZY_LOADING.secondary() - 1.0);
        }
        return multiplier;
    }

    private double conditionalBugMultiplier(DeveloperBug bug, double bonus) {
        double scale = DeveloperAugments.bonusScale(this, bug);
        if (!CombatRuntime.enabled()) return 1 + Math.max(0, bonus) * scale;
        return CombatRuntime.decide(CombatRule.DEV_EDGE, () -> 1 + Math.max(0, bonus) * scale, bonus, scale);
    }

    private double situationalDamageMultiplier() {
        return DeveloperTowerData.hasMaintenanceBonus(this, currentRoundNumber)
                ? 1.0 + DeveloperBalance.maintenanceDamageBonus()
                : 1.0;
    }

    /**
     * 정수 오버플로 lands here rather than in {@link #modifyAttackDamage} on purpose.
     *
     * <p>The cap has to be checked against the number that actually leaves the tower, after every
     * other multiplier. Checking earlier would let a later bonus push the total past the ceiling
     * without ever tripping it, which is exactly the interaction with 공속 포기 that makes this
     * defect interesting.
     */
    @Override
    public double modifyResolvedAttackDamage(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double damageAmount
    ) {
        if (!hasBug(DeveloperBug.INTEGER_OVERFLOW)) {
            return damageAmount;
        }
        double base = type().damage();
        double threshold = DeveloperBug.INTEGER_OVERFLOW.primary();
        double ratio = DeveloperBug.INTEGER_OVERFLOW.secondary();
        if (!CombatRuntime.enabled()) return damageAmount <= base * threshold ? damageAmount : Math.max(0, base * ratio);
        return CombatRuntime.decide(CombatRule.DEV_OVERFLOW,
                () -> damageAmount <= base * threshold ? damageAmount : Math.max(0, base * ratio),
                damageAmount, base, threshold, ratio);
    }

    private static boolean shouldCollect(double hp, double damage, double max, double ratio) {
        if (!CombatRuntime.enabled()) return hp - damage <= max * ratio;
        return CombatRuntime.decide(CombatRule.DEV_RECOVER, () -> hp - damage <= max * ratio ? 1 : 0,
                hp, damage, max, ratio) != 0;
    }

    @Override
    public double modifyIncomingDamage(
            SemionTowerEntity towerEntity,
            DamageSource damageSource,
            double damageAmount
    ) {
        double damage = damageAmount;
        if (hasBug(DeveloperBug.SIGN_FLIP)) {
            damage *= 1.0 - DeveloperBug.SIGN_FLIP.primary();
        }
        if (hasBug(DeveloperBug.EXCEPTION_HANDLING) && !exceptionTriggeredThisWave) {
            double threshold = currentMaxHealth() * DeveloperBug.EXCEPTION_HANDLING.primary();
            if (damage >= threshold && threshold > 0.0) {
                exceptionTriggeredThisWave = true;
                damage = 1.0;
            }
        }
        if (waveActive
                && hasBug(DeveloperBug.GARBAGE_COLLECTION)
                && !garbageCollectionTriggeredThisWave
                && shouldCollect(health(), damage, currentMaxHealth(), DeveloperBug.GARBAGE_COLLECTION.primary())
                && DeveloperTowerData.dropOneActivePatch(this)) {
            garbageCollectionTriggeredThisWave = true;
            syncMaxHealth(effectBaseMaxHealth(), false);
            syncHealth(currentMaxHealth());
            if (towerEntity != null) {
                spawnedEntity = towerEntity;
                towerEntity.syncTowerState(this);
            }
            DeveloperVfx.show(this, AreaVfxStyles.PULSE, "garbage_collection");
            return 0.0;
        }
        int milestone = DeveloperBalance.patchMilestone(DeveloperTowerData.activeDefensePatchCount(this));
        double incoming = damage;
        double guard = DeveloperBalance.defenseDamageReduction(milestone);
        if (!CombatRuntime.enabled()) return incoming * (1 - guard);
        return CombatRuntime.decide(CombatRule.DEV_MITIGATE, () -> incoming * (1 - guard), incoming, guard);
    }

    @Override
    public void onDamaged(
            SemionTowerEntity towerEntity,
            DamageSource damageSource,
            double damageAmount,
            double previousHealth,
            double currentHealth
    ) {
        super.onDamaged(towerEntity, damageSource, damageAmount, previousHealth, currentHealth);
        lastDamagedGameTick = gameTick;
        if (towerEntity != null) {
            spawnedEntity = towerEntity;
        }
    }

    // ------------------------------------------------------------------ 타겟 선정

    @Override
    public Optional<SemionMonsterEntity> selectAttackTarget(
            SemionTowerEntity towerEntity,
            List<SemionMonsterEntity> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            lastCandidateCount = 0;
            return Optional.empty();
        }
        lastCandidateCount = candidates.size();

        if (hasBug(DeveloperBug.INFINITE_LOOP) && lockedTargetId != null) {
            for (SemionMonsterEntity candidate : candidates) {
                if (lockedTargetId.equals(candidate.getUUID())) {
                    return Optional.of(candidate);
                }
            }
            lockedTargetId = null;
        }

        Optional<SemionMonsterEntity> chosen = chooseByBug(towerEntity, candidates);
        if (chosen.isEmpty() && hasOptimization(DeveloperOptimization.JUDGEMENT) && towerEntity != null) {
            chosen = CombatRuntime.enabled()
                    ? CombatRuntime.targets().select(Policy.NEAREST, towerEntity, candidates,
                            () -> candidates.stream().min(Comparator.comparingDouble(towerEntity::distanceToSqr)))
                    : candidates.stream().min(Comparator.comparingDouble(towerEntity::distanceToSqr));
        }
        chosen.ifPresent(target -> {
            if (hasBug(DeveloperBug.INFINITE_LOOP)) {
                lockedTargetId = target.getUUID();
            }
        });
        return chosen;
    }

    private Optional<SemionMonsterEntity> chooseByBug(
            SemionTowerEntity towerEntity,
            List<SemionMonsterEntity> candidates
    ) {
        if (hasBug(DeveloperBug.AGGRO_INVERSION)) {
            if (CombatRuntime.enabled()) {
                return CombatRuntime.targets().select(Policy.HIGHEST_HEALTH, towerEntity, candidates,
                        () -> candidates.stream().max(Comparator.comparingDouble(SemionMonsterEntity::getHealth)));
            }
            return candidates.stream().max(Comparator.comparingDouble(SemionMonsterEntity::getHealth));
        }
        if (hasBug(DeveloperBug.REVERSE_SORT) && towerEntity != null) {
            if (CombatRuntime.enabled()) {
                return CombatRuntime.targets().select(Policy.FARTHEST, towerEntity, candidates,
                        () -> candidates.stream().max(Comparator.comparingDouble(towerEntity::distanceToSqr)));
            }
            return candidates.stream().max(Comparator.comparingDouble(towerEntity::distanceToSqr));
        }
        if (hasBug(DeveloperBug.INFINITE_LOOP)) {
            return candidates.stream().findFirst();
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------ 공격 후처리

    @Override
    public void onAttackResolved(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double attemptedDamage,
            double resolvedOutgoingDamage,
            double dealtDamage,
            boolean killedTarget
    ) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        if (towerEntity != null) {
            spawnedEntity = towerEntity;
        }
        applyPatchSplash(towerEntity, target, resolvedOutgoingDamage);
        if (DeveloperAugments.bonusScale(this, DeveloperBug.HARDCODED) > 0.0 && target != null) {
            DeveloperTowerData.latchHardcodedType(this, monsterId(target));
        }
        if (hasBug(DeveloperBug.CACHE_MISS) && target != null) {
            UUID targetId = target.getUUID();
            cacheMissTicks = targetId.equals(lastTargetId) ? 0 : (int) DeveloperBug.CACHE_MISS.primary();
            lastTargetId = targetId;
        }
        if (killedTarget) {
            if (hasBug(DeveloperBug.INFINITE_LOOP)) {
                lockedTargetId = null;
            }
            if (hasBug(DeveloperBug.OVERKILL) && target != null) {
                overkillPosition = target.position();
                overkillTicksRemaining = (int) DeveloperBug.OVERKILL.primary();
            }
        }
    }

    private void applyPatchSplash(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double resolvedOutgoingDamage
    ) {
        int milestone = DeveloperBalance.patchMilestone(DeveloperTowerData.activeAttackPatchCount(this));
        double radius = DeveloperBalance.attackSplashRadius(milestone);
        double ratio = DeveloperBalance.attackSplashRatio(milestone);
        if (towerEntity == null || target == null || resolvedOutgoingDamage <= 0.0 || radius <= 0.0 || ratio <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "patch_splash"),
                towerEntity,
                target,
                radius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyResolved(
                this,
                towerEntity,
                request,
                ignored -> CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.DEV_SPLASH,
                        () -> resolvedOutgoingDamage * ratio, resolvedOutgoingDamage, ratio) : resolvedOutgoingDamage * ratio,
                true,
                (ignored, damage, killed) -> {}
        );
    }

    /**
     * Drives the 오버킬 residual field.
     *
     * <p>{@code ProductionTower} inherits an empty {@code execute}, so overriding it costs nothing.
     * The residual is a countdown plus repeated one-shot area damage rather than a persistent
     * ground effect — {@link MonsterAreaEffectRequest} accepts an arbitrary centre, so the recorded
     * death position works directly and no new pipeline is needed.
     */
    @Override
    protected boolean execute(PlayerLane lane) {
        if (overkillTicksRemaining <= 0 || overkillPosition == null || spawnedEntity == null) {
            return false;
        }
        double radius = Math.max(0.5, DeveloperBug.OVERKILL.secondary() * 2.0);
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, "overkill"),
                spawnedEntity,
                overkillPosition,
                radius,
                Set.of(),
                monster -> true,
                AreaVfxSpec.onTrigger(AreaVfxStyles.CORPSE_EXPLOSION)
        );
        double share = DeveloperBug.OVERKILL.secondary();
        TowerAreaDamage.apply(this, spawnedEntity, request, monster -> type().damage() * share, true);
        return true;
    }

    /**
     * Paces the residual field independently of the tower's own fire rate.
     *
     * <p>Without this the residual would inherit {@code attackIntervalTicks}, and a slow tower —
     * exactly the kind that benefits from 오버킬 — would only get one or two pulses out of it.
     */
    @Override
    protected int cooldownTicksAfterExecute(PlayerLane lane) {
        return overkillTicksRemaining > 0 ? 5 : super.cooldownTicksAfterExecute(lane);
    }

    // ------------------------------------------------------------------ 틱과 라운드

    @Override
    public void tick(PlayerLane lane) {
        gameTick++;
        if (waveActive) {
            waveTicks++;
        }
        if (stallTicksRemaining > 0) {
            stallTicksRemaining--;
            if (stallTicksRemaining == 0) {
                // The entity caches attackRange at sync time rather than asking every tick, so a
                // stall that simply runs out would leave the tower switched off for the rest of the
                // wave. Push a resync the moment it lifts.
                onStateChanged(lane);
            }
        }
        if (cacheMissTicks > 0) {
            cacheMissTicks--;
        }
        if (overkillTicksRemaining > 0) {
            overkillTicksRemaining--;
            if (overkillTicksRemaining == 0) {
                overkillPosition = null;
            }
        }
        if (zombieTicksRemaining > 0) {
            zombieTicksRemaining--;
        }
        super.tick(lane);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        super.onWaveStarted(lane, currentRound);
        currentRoundNumber = currentRound;
        waveActive = true;
        waveTicks = 0;
        exceptionTriggeredThisWave = false;
        garbageCollectionTriggeredThisWave = false;
        zombieConsumedThisRound = false;
        firstMissPending = hasBug(DeveloperBug.FIRST_MISS);
        lockedTargetId = null;
        lastTargetId = null;
        cacheMissTicks = 0;

        // Reviewed patches queued last round take hold now, which is the whole point of the
        // 정식 패치 / 핫픽스 split.
        if (DeveloperTowerData.promotePendingPatches(this)) {
            resyncHealth(lane, true);
        }

        rollWaveFailures();
        onStateChanged(lane);
    }

    /**
     * Rolls the two "this tower is simply gone this wave" outcomes.
     *
     * <p>널 포인터 and an instability stall share the same expression — a zero attack range — but
     * differ in shape: the defect takes the whole wave, instability takes a few seconds. Rolling
     * both once at wave start keeps them cheap and, more importantly, deterministic per wave so a
     * player can read the outcome instead of being nibbled at random.
     */
    private void rollWaveFailures() {
        nullPointerDown = hasBug(DeveloperBug.NULL_POINTER)
                && random.nextDouble() < DeveloperBug.NULL_POINTER.primary();

        stallRolled = false;
        stallTicksRemaining = 0;
        int instability = DeveloperTowerData.instability(this);
        if (instability > 0) {
            double rate = DeveloperBalance.instabilityStallChance();
            double chance = CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.DEV_CHANCE,
                    () -> Math.min(1, instability * rate), instability, rate) : Math.min(1, instability * rate);
            if (random.nextDouble() < chance) {
                stallTicksRemaining = DeveloperBalance.instabilityStallTicks();
                stallRolled = true;
            }
        }
    }

    @Override
    public void onLaneCleared(PlayerLane lane) {
        super.onLaneCleared(lane);
        waveActive = false;
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        waveActive = false;
        waveTicks = 0;
        nullPointerDown = false;
        stallTicksRemaining = 0;
        overkillTicksRemaining = 0;
        overkillPosition = null;
        zombieTicksRemaining = 0;
        garbageCollectionTriggeredThisWave = false;

        if (hasBug(DeveloperBug.MEMORY_LEAK) && !DeveloperTowerData.underMaintenance(this, currentRoundNumber)) {
            DeveloperTowerData.advanceLeak(this);
        }
        super.resetForRound(lane);
    }

    /**
     * 좀비 프로세스 buys a few seconds at zero health.
     *
     * <p>Once per round only. Without that limit a tower on the wall would flicker in and out of
     * the grace period every time it was healed for a sliver and knocked down again.
     */
    @Override
    public boolean isDestroyed(PlayerLane lane) {
        boolean destroyed = super.isDestroyed(lane);
        if (!destroyed || !hasBug(DeveloperBug.ZOMBIE_PROCESS)) {
            return destroyed;
        }
        if (zombieTicksRemaining > 0) {
            return false;
        }
        if (!zombieConsumedThisRound) {
            zombieConsumedThisRound = true;
            zombieTicksRemaining = (int) DeveloperBug.ZOMBIE_PROCESS.primary();
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 판매

    @Override
    public long sellRefundAmount() {
        if (hasBug(DeveloperBug.PRICE_TAG)) {
            return Math.round(paidMineralCost() * DeveloperBug.PRICE_TAG.primary());
        }
        return super.sellRefundAmount();
    }

    // ------------------------------------------------------------------ 상태 조회

    /** True while the tower is switched off for any reason. Expressed as a zero attack range. */
    public boolean isOffline() {
        return nullPointerDown
                || stallTicksRemaining > 0
                || DeveloperTowerData.underMaintenance(this, currentRoundNumber);
    }

    public boolean stalledByInstability() {
        return stallRolled;
    }

    public int currentRoundNumber() {
        return currentRoundNumber;
    }

    public boolean hasBug(DeveloperBug bug) {
        return DeveloperTowerData.hasBug(this, bug);
    }

    public boolean hasOptimization(DeveloperOptimization optimization) {
        return DeveloperTowerData.hasOptimization(this, optimization);
    }

    /**
     * Patch efficiency for this tower, including the 테스트 빌드 aura and 읽기 전용.
     *
     * <p>Read at application time, not at query time: the resolved amount is baked into the tower
     * data so a patch keeps the value it shipped with.
     */
    public double patchEfficiency(PlayerLane lane) {
        double scale = DeveloperBalance.patchScale(type());
        if (hasBug(DeveloperBug.READ_ONLY)) {
            scale *= 1.0 + DeveloperBug.READ_ONLY.primary();
        }
        scale *= 1.0 + testBuildAura(lane);
        return scale;
    }

    private double testBuildAura(PlayerLane lane) {
        if (lane == null) {
            return 0.0;
        }
        double radius = DeveloperBalance.testBuildAuraRadius();
        if (radius <= 0.0) {
            return 0.0;
        }
        double radiusSqr = radius * radius;
        double bonus = 0.0;
        for (var tower : lane.towers()) {
            if (tower == this || !DeveloperTowers.isTestBuild(tower.type())) {
                continue;
            }
            if (!ownerPlayer().equals(tower.ownerPlayer())) {
                continue;
            }
            if (distanceSqr(tower.position(), position()) <= radiusSqr) {
                bonus += DeveloperBalance.testBuildAuraBonus();
            }
        }
        return bonus;
    }

    private static double distanceSqr(GridPosition a, GridPosition b) {
        if (a == null || b == null) {
            return Double.MAX_VALUE;
        }
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }

    private static String monsterId(SemionMonsterEntity target) {
        if (target == null || target.runtimeMonster() == null) {
            return "";
        }
        String id = target.runtimeMonster().id();
        return id == null ? "" : id;
    }

    private static int clampAggro(int value) {
        return Math.max(-100, Math.min(100, value));
    }

    @Override
    public List<String> runtimeDetailLines() {
        return DeveloperTowerLines.describe(this);
    }
}
