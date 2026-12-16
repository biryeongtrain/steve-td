package kim.biryeong.semiontd.tower.nether;

import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.summon.SummonRole;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;

public class NetherTower extends EntityBackedTower {
    public static final String BLOODLETTING = "job_nether_s";
    public static final String HOT_BLOODED = "job_nether_g1";
    public static final String SECOND_PHASE = "job_nether_g2";
    public static final String TOTEM = "job_nether_p";
    public static final String CONFIG_ID = "nether_global";
    private static final TowerDataKey<NetherTowerState> STATE = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether_tower_state"),
            NetherTowerState.class
    );
    private static final Identifier LOW_HEALTH_DAMAGE_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/low_health_damage");
    private static final Identifier LOW_HEALTH_DAMAGE_REDUCTION_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/low_health_damage_reduction");
    private static final Identifier LOW_HEALTH_ATTACK_SPEED_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/low_health_attack_speed");
    private static final Identifier ZOMBIE_ATTACK_SPEED_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/zombie_attack_speed");
    private static final Identifier PIGLIN_KILL_DAMAGE_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/piglin_kill_damage");
    private static final Identifier ZOMBIE_TRANSITION_DAMAGE_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "nether/zombie_transition_damage");

    private int attackCounter;
    private int decayReductionTicks;
    private int pulseCooldownTicks;
    private int markCounter;
    private boolean lastAttackWasCritical;
    private double naturalHealthLoss;
    private final ArrayDeque<Double> bloodCharges = new ArrayDeque<>();
    private int secondPhaseTicks;
    private int totemReviveTicks = -1;
    private boolean totemUsed;
    private boolean totemRevived;
    private GridPosition totemRevivePosition;

    public NetherTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
        setData(STATE, NetherTowerState.NETHER);
    }

    public NetherTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
        setData(STATE, NetherTowerState.NETHER);
    }

    public NetherTowerState state() {
        return getDataOrDefault(STATE, NetherTowerState.NETHER);
    }

    public boolean hasPendingRevival() {return totemReviveTicks > 0;}

    @Override
    public void tick(PlayerLane lane) {
        if (totemReviveTicks > 0) {
            totemReviveTicks = CombatRuntime.countdown(totemReviveTicks);
            if (totemReviveTicks == 0) {
                totemRevived = true;
                totemReviveTicks = -1;
                onRemoved(lane);
                syncPosition(totemRevivePosition);
                double maximum = currentMaxHealth();
                double ratio = augmentValue(TOTEM, "reviveHealthRatio", .5);
                syncHealth(CombatRuntime.enabled()
                        ? CombatRuntime.decide(CombatRule.REVIVE, () -> maximum * ratio, maximum, ratio) : maximum * ratio);
                markRevived();
                onPlaced(lane);
                TowerVfxService.showNetherTransition(towerEntity(lane).orElse(null));
            }
            return;
        }
        SemionTowerEntity entity = towerEntity(lane).orElse(null);
        if (entity != null) {
            refreshDynamicTimedEffects(entity);
        }
        if (decayReductionTicks > 0) {
            decayReductionTicks--;
        }
        if (pulseCooldownTicks > 0) {
            pulseCooldownTicks--;
        }
        if (entity != null && shouldDecay(lane)) {
            applyDecay(lane, entity);
        }
        if (secondPhaseTicks > 0) {secondPhaseTicks--;}
        super.tick(lane);
    }

    @Override
    public void onDeath(PlayerLane lane) {
        super.onDeath(lane);
        if (state() == NetherTowerState.ZOMBIE && !totemUsed && augmentSnapshot().has(TOTEM)) {
            totemUsed = true;
            totemReviveTicks = (int) augmentValue(TOTEM, "reviveDelayTicks", 20);
            totemRevivePosition = position();
        }
    }

    @Override
    public double limitHealthDamage(SemionTowerEntity entity, double damage) {
        if (secondPhaseTicks <= 0) return damage;
        double remaining = entity == null ? health() : entity.getHealth();
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_LIMIT, () -> Math.min(damage, Math.max(0, remaining - 1)), remaining, damage)
                : Math.min(damage, Math.max(0.0, remaining - 1.0));
    }

    @Override
    public double modifyOutgoingDamage(SemionTowerEntity entity, SemionMonsterEntity target, double damage) {
        double bonus = totemRevived ? augmentValue(TOTEM, "damageBonus", 1) : 0;
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_BOOST, () -> damage * (1 + bonus), damage, bonus)
                : damage * (1 + bonus);
    }

    @Override
    public boolean isDestroyed(PlayerLane lane) {
        if (entityWasUnloaded()) {
            return super.isDestroyed(lane);
        }
        if (state() != NetherTowerState.NETHER || entityId().isEmpty()) {
            return super.isDestroyed(lane);
        }
        Optional<SemionTowerEntity> entity = towerEntity(lane);
        if (entity.isPresent() && entity.get().isAlive() && !entity.get().isRemoved()) {
            return super.isDestroyed(lane);
        }
        reviveAsZombie(lane, entity.orElse(null));
        return false;
    }

    @Override
    public void onDamaged(
            SemionTowerEntity towerEntity,
            DamageSource damageSource,
            double damageAmount,
            double previousHealth,
            double currentHealth
    ) {
        if (state() == NetherTowerState.NETHER && currentHealth <= 0.0) {
            reviveAsZombie(null, towerEntity);
        }
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        setData(STATE, NetherTowerState.NETHER);
        attackCounter = 0;
        decayReductionTicks = 0;
        pulseCooldownTicks = 0;
        markCounter = 0;
        lastAttackWasCritical = false;
        naturalHealthLoss = 0;
        bloodCharges.clear();
        secondPhaseTicks = 0;
        totemReviveTicks = -1;
        totemUsed = false;
        totemRevived = false;
        totemRevivePosition = null;
        super.resetForRound(lane);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        Monster monster = target == null ? null : target.runtimeMonster();
        double adjusted = damageAmount;
        if (NetherTowers.isStriderLine(type()) && monster != null && monster.senderTeam().isPresent()) {
            adjusted *= 1.0 + value("incomeDamageBonus");
        }
        if (is(NetherTowers.T3_PIGLIN_BRUTE) && isCritical() && isTankOrHighHealthTarget(monster)) {
            adjusted *= 1.0 + value("tankDamageBonus");
        }
        if (NetherTowers.isSkeletonLine(type()) && healthRatio(target) <= value("lowTargetHealthThreshold")) {
            adjusted *= 1.0 + value("lowTargetDamageBonus");
        }
        if (is(NetherTowers.T3_WITHER) && monster != null && monster.maxHealth() >= value("highHealthThreshold")) {
            adjusted *= 1.0 + value("highHealthDamageBonus");
        }
        if (is(NetherTowers.T3_WITHER)
                && state() == NetherTowerState.ZOMBIE
                && healthRatio(target) <= value("zombieExecuteThreshold")) {
            adjusted *= 1.0 + value("zombieExecuteDamageBonus");
        }
        return adjusted;
    }

    @Override
    public Optional<SemionMonsterEntity> selectAttackTarget(SemionTowerEntity towerEntity, List<SemionMonsterEntity> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        if (!NetherTowers.isSkeletonLine(type())) {
            return Optional.empty();
        }
        if (CombatRuntime.enabled() && candidates.stream().allMatch(t -> t != null && t.runtimeMonster() != null)) {
            boolean wither = is(NetherTowers.T3_WITHER);
            return CombatRuntime.targets().select(wither ? Policy.WITHER : Policy.RATIO, towerEntity,
                    candidates, wither ? value("highHealthThreshold") : 0, null, null, () -> chooseSkeleton(candidates));
        }
        return chooseSkeleton(candidates);
    }

    private Optional<SemionMonsterEntity> chooseSkeleton(List<SemionMonsterEntity> candidates) {
        if (is(NetherTowers.T3_WITHER)) {
            Optional<SemionMonsterEntity> highHealthTarget = candidates.stream()
                    .filter(target -> {
                        Monster monster = target.runtimeMonster();
                        return monster != null && monster.maxHealth() >= value("highHealthThreshold");
                    })
                    .max(Comparator.comparingDouble(target -> {
                Monster monster = target.runtimeMonster();
                return monster == null ? target.getMaxHealth() : monster.maxHealth();
                    }));
            if (highHealthTarget.isPresent()) {
                return highHealthTarget;
            }
        }
        return candidates.stream().min(Comparator.comparingDouble(this::healthRatio));
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        lastAttackWasCritical = isCritical();
        heal(towerEntity, damageAmount * lifeStealRatio(target));
        attackCounter++;

        if (NetherTowers.isStriderLine(type()) && lastAttackWasCritical) {
            decayReductionTicks = Math.max(decayReductionTicks, ticks("decayReductionTicks"));
        }
        if (NetherTowers.isHoglinLine(type()) || NetherTowers.isBlazeLine(type())) {
            splashAroundTarget(towerEntity, target, damageAmount, splashRadius(), value("splashDamageRatio"));
        }
        if (NetherTowers.isBlazeLine(type()) && lastAttackWasCritical && pulseCooldownTicks <= 0) {
            damageAroundTarget(towerEntity, target, value("pulseRadius"), scaledPulseDamage("pulseDamageRatio"));
            pulseCooldownTicks = ticks("pulseIntervalTicks");
        }
        int extraAttackEvery = TowerBalanceRuntime.abilityInt(type().id(), "extraAttackEvery", 0);
        if (NetherTowers.isBlazeLine(type())
                && lastAttackWasCritical
                && extraAttackEvery > 0
                && attackCounter % extraAttackEvery == 0) {
            extraAttack(towerEntity, target, damageAmount * value("extraAttackDamageRatio"));
        }
        if (is(NetherTowers.T3_GHAST) && lastAttackWasCritical) {
            applyMonsterDamageTakenMark(target, sourceId("ghast_mark"), value("criticalMarkDamageTakenBonus"), ticks("markDurationTicks"));
        }
        if (is(NetherTowers.T2_WITHER_SKELETON) || is(NetherTowers.T3_WITHER)) {
            int maxStacks = Math.max(1, TowerBalanceRuntime.abilityInt(type().id(), "maxMarkStacks", 1));
            double bonus = value("markDamageTakenBonus") + (state() == NetherTowerState.ZOMBIE ? value("zombieMarkDamageTakenBonus") : 0.0);
            applyMonsterDamageTakenMark(target, sourceId("wither_skeleton_mark_" + (markCounter++ % maxStacks)), bonus, ticks("markDurationTicks"));
        }
        if (is(NetherTowers.T3_WITHER) && lastAttackWasCritical) {
            splashAroundTarget(towerEntity, target, damageAmount, value("criticalSplashRadius"), value("criticalSplashDamageRatio"));
            applyMonsterDamageTakenMark(target, sourceId("wither_mark"), value("criticalMarkDamageTakenBonus"), ticks("markDurationTicks"));
        }
    }

    @Override
    public void onKill(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (towerEntity != null && NetherTowers.isStriderLine(type()) && value("killDamageBonus") > 0.0) {
            towerEntity.applyTimedEffect(TimedEffectType.TOWER_DAMAGE_BONUS, PIGLIN_KILL_DAMAGE_SOURCE, value("killDamageBonus"), ticks("killDamageBonusTicks"));
        }
        if (NetherTowers.isSkeletonLine(type()) && lastAttackWasCritical) {
            heal(towerEntity, damageAmount * value("criticalKillLifeStealRatio"));
        }
    }

    @Override
    public void onAttackResolved(SemionTowerEntity entity, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(entity, target, attempted, outgoing, dealt, killed);
        if (!AugmentCombat.allowsTriggers() || entity == null || target == null || dealt <= 0) {return;}
        double bloodDamage = consumeBloodCharge();
        AugmentCombat.runWithoutTriggers(() -> {
            if (bloodDamage > 0) {damageTargetResult(entity, target, bloodDamage, DamageType.MAGIC);}
            if (secondPhaseTicks <= 0) {return;}
            var request = MonsterAreaEffectRequest.aroundTarget(AreaEffectIds.tower(this, "augment_second_phase"),
                    entity, target, augmentValue(SECOND_PHASE, "radius", 3), AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH))
                    .including(target.getUUID());
            TowerAreaDamage.applyBasicAttackSplash(this, entity, request,
                    monster -> entity.attackDamageAmount(monster) * augmentValue(SECOND_PHASE, "damageRatio", .5),
                    true);
        });
    }

    @Override
    public List<String> runtimeDetailLines() {
        ArrayList<String> lines = new ArrayList<>();
        lines.add("상태 " + (state() == NetherTowerState.NETHER ? "네더" : "좀비"));
        lines.add(deployedAtFinalDefense()
                ? "체력 감소 최종 방어선에서 중단"
                : "체력 감소 초당 " + percent(decayRatioPerSecond()));
        double damageBonus = lowHealthDamageBonus();
        if (damageBonus > 0.0) {
            lines.add("저체력 피해 +" + percent(damageBonus));
        }
        lines.add("흡혈 " + percent(lifeStealRatio(null)));
        if (augmentSnapshot().has(BLOODLETTING)) {lines.add("방혈 충전 " + bloodCharges.size());}
        if (secondPhaseTicks > 0) {lines.add("2 페이즈 " + oneDecimal(secondPhaseTicks / 20.0) + "초");}
        if (totemReviveTicks > 0) {lines.add("불사의 토템 부활 " + oneDecimal(totemReviveTicks / 20.0) + "초");}
        if (totemRevived) {lines.add("불사의 토템 피해 +" + percent(augmentValue(TOTEM, "damageBonus", 1)));}
        if (decayReductionTicks > 0) {
            lines.add("체력 감소 완화 " + oneDecimal(decayReductionTicks / 20.0) + "초");
        }
        return lines;
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (!(previousTower instanceof NetherTower netherTower)) {
            return;
        }
        attackCounter = netherTower.attackCounter;
        decayReductionTicks = netherTower.decayReductionTicks;
        pulseCooldownTicks = netherTower.pulseCooldownTicks;
        markCounter = netherTower.markCounter;
        lastAttackWasCritical = netherTower.lastAttackWasCritical;
        naturalHealthLoss = netherTower.naturalHealthLoss;
        bloodCharges.clear();
        bloodCharges.addAll(netherTower.bloodCharges);
        secondPhaseTicks = netherTower.secondPhaseTicks;
        totemReviveTicks = netherTower.totemReviveTicks;
        totemUsed = netherTower.totemUsed;
        totemRevived = netherTower.totemRevived;
        totemRevivePosition = netherTower.totemRevivePosition;
        double previousMax = Math.max(1.0, netherTower.currentMaxHealth());
        syncHealth(currentMaxHealth() * Math.max(0.0, netherTower.health() / previousMax));
    }

    private void applyDecay(PlayerLane lane, SemionTowerEntity entity) {
        double maximum = currentMaxHealth();
        double baseRate = baseDecayRatio();
        double hot = selected(HOT_BLOODED, "decayReduction", .5);
        boolean reduced = decayReductionTicks > 0;
        double reduction = reduced ? value("decayReductionRatio") : 0;
        double damage = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_DECAY,
                        () -> decayLoss(maximum, baseRate, hot, reduction), maximum, baseRate, hot, reduction, reduced ? 1 : 0)
                : decayLoss(maximum, baseRate, hot, reduction);
        double before = health();
        boolean protectedPhase = secondPhaseTicks > 0;
        double nextHealth = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_PHASE,
                        () -> protectedPhase ? Math.max(1, before - damage) : before - damage,
                        before, damage, protectedPhase ? 1 : 0)
                : protectedPhase ? Math.max(1, before - damage) : before - damage;
        recordNaturalHealthLoss(Math.max(0, health() - Math.max(0, nextHealth)));
        if (nextHealth <= 0.0 && state() == NetherTowerState.NETHER) {
            reviveAsZombie(lane, entity);
            return;
        }
        syncHealth(nextHealth);
        entity.setHealth((float) health());
        if (health() <= 0.0 && state() == NetherTowerState.ZOMBIE) {
            entity.discard();
        }
    }

    private void reviveAsZombie(PlayerLane lane, SemionTowerEntity entity) {
        setData(STATE, NetherTowerState.ZOMBIE);
        if (augmentSnapshot().has(SECOND_PHASE)) {
            secondPhaseTicks = (int) augmentValue(SECOND_PHASE, "durationTicks", 60);
        }
        syncHealth(currentMaxHealth() * Math.max(0.01, global("zombieReviveHealthRatio")));
        if (entity == null || entity.isRemoved()) {
            if (lane != null) {
                onRemoved(lane);
                onPlaced(lane);
                entity = towerEntity(lane).orElse(null);
            }
        } else {
            entity.setHealth((float) health());
        }
        if (entity != null && is(NetherTowers.T3_ZOMBIFIED_PIGLIN)) {
            entity.forceAttackReady();
        }
        if (entity != null && is(NetherTowers.T3_PIGLIN_BRUTE)) {
            entity.applyTimedEffect(
                    TimedEffectType.TOWER_DAMAGE_BONUS,
                    ZOMBIE_TRANSITION_DAMAGE_SOURCE,
                    value("zombieTransitionDamageBonus"),
                    ticks("zombieTransitionDamageBonusTicks")
            );
        }
        if (entity != null && NetherTowers.isBlazeLine(type())) {
            damageAroundTower(
                    entity,
                    value("zombieTransitionPulseRadius"),
                    scaledPulseDamage("zombieTransitionPulseDamageRatio")
            );
        }
        TowerVfxService.showNetherTransition(entity);
        if (lane != null) {
            onStateChanged(lane);
        }
    }

    private boolean shouldDecay(PlayerLane lane) {
        return lane != null
                && !deployedAtFinalDefense()
                && !lane.activeMonsters().isEmpty()
                && health() > 0.0;
    }

    private void refreshDynamicTimedEffects(SemionTowerEntity entity) {
        int refreshTicks = Math.max(2, (int) Math.round(global("effectRefreshTicks")));
        entity.refreshTimedEffect(TimedEffectType.TOWER_DAMAGE_BONUS, LOW_HEALTH_DAMAGE_SOURCE, lowHealthDamageBonus(), refreshTicks);
        entity.refreshTimedEffect(TimedEffectType.TOWER_DAMAGE_REDUCTION, LOW_HEALTH_DAMAGE_REDUCTION_SOURCE, criticalDamageReduction(), refreshTicks);
        entity.refreshTimedEffect(TimedEffectType.TOWER_ATTACK_SPEED_BONUS, LOW_HEALTH_ATTACK_SPEED_SOURCE, missingHealthAttackSpeedBonus(), refreshTicks);
        entity.refreshTimedEffect(TimedEffectType.TOWER_ATTACK_SPEED_BONUS, ZOMBIE_ATTACK_SPEED_SOURCE, zombieAttackSpeedBonus(), refreshTicks);
    }

    private double lowHealthBonus(String rateKey, String capKey) {
        double ratio = healthRatio();
        double threshold = global("lowHealthThreshold");
        if (ratio > threshold) return 0;
        double cap = global(capKey);
        double rate = global(rateKey);
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_LOW, () -> Math.min(cap, (1 - ratio) * rate), ratio, threshold, rate, cap)
                : Math.min(cap, (1 - ratio) * rate);
    }

    private double lowHealthDamageBonus() {
        return lowHealthBonus("damagePerMissingHealth", "lowHealthDamageBonusCap");
    }

    private double lowHealthLifeStealBonus() {
        return lowHealthBonus("lifeStealPerMissingHealth", "lifeStealBonusCap");
    }

    private double missingHealthAttackSpeedBonus() {
        double cap = value("missingHealthAttackSpeedBonusCap");
        boolean zombie = state() == NetherTowerState.ZOMBIE;
        double zombieCap = zombie ? value("zombieMissingHealthAttackSpeedBonusCap") : 0;
        double effective = zombieCap > 0 ? zombieCap : cap;
        double ratio = healthRatio();
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_SPEED, () -> Math.max(0, (1 - ratio) * effective),
                        ratio, cap, zombieCap, zombie ? 1 : 0)
                : Math.max(0, (1 - ratio) * effective);
    }

    private double criticalDamageReduction() {
        if (!isCritical()) {
            return 0.0;
        }
        return value("criticalDamageReduction");
    }

    private double zombieAttackSpeedBonus() {
        return state() == NetherTowerState.ZOMBIE ? value("zombieAttackSpeedBonus") : 0.0;
    }

    private double baseDecayRatio() {
        return state() == NetherTowerState.ZOMBIE
                ? global("zombieDecayMaxHealthRatioPerSecond")
                : global("netherDecayMaxHealthRatioPerSecond");
    }

    private double decayRatioPerSecond() {
        return baseDecayRatio() * (1 - selected(HOT_BLOODED, "decayReduction", .5));
    }

    private static double decayLoss(double maximum, double rate, double hot, double reduction) {
        return maximum * (rate * (1 - hot)) / 20.0 * Math.max(0.0, 1 - reduction);
    }

    void recordNaturalHealthLoss(double loss) {
        if (!augmentSnapshot().has(BLOODLETTING) || loss <= 0 || !AugmentCombat.allowsTriggers()) {return;}
        naturalHealthLoss += loss;
        double threshold = currentMaxHealth() * augmentValue(BLOODLETTING, "healthRatio", .2);
        if (threshold <= 0) {return;}
        while (naturalHealthLoss + 1.0e-9 >= threshold) {
            naturalHealthLoss = Math.max(0, naturalHealthLoss - threshold);
            bloodCharges.addLast(threshold);
        }
    }

    double consumeBloodCharge() {
        if (!AugmentCombat.allowsTriggers() || bloodCharges.isEmpty()) {return 0;}
        return bloodCharges.removeFirst();
    }

    private double augmentValue(String card, String key, double fallback) {
        return augmentSnapshot().parameter(card, key, fallback);
    }

    private double lifeStealRatio(SemionMonsterEntity target) {
        double base = state() == NetherTowerState.ZOMBIE
                ? valueOrGlobal("zombieLifeStealRatio")
                : valueOrGlobal("netherLifeStealRatio");
        double low = lowHealthLifeStealBonus();
        double extra = value("lifeStealBonus");
        Monster monster = target == null ? null : target.runtimeMonster();
        double tank = is(NetherTowers.T3_PIGLIN_BRUTE) && isCritical() && isTankOrHighHealthTarget(monster)
                ? value("tankLifeStealBonus") : 0;
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.NETHER_STEAL, () -> Math.max(0, base + low + extra + tank),
                        base, low, extra, tank)
                : Math.max(0, base + low + extra + tank);
    }

    private boolean isTankOrHighHealthTarget(Monster monster) {
        return monster != null
                && (monster.summonRoles().contains(SummonRole.TANK)
                || monster.maxHealth() >= value("highHealthThreshold"));
    }

    private double scaledPulseDamage(String ratioKey) {
        return Math.max(0.0, type().damage() * value(ratioKey));
    }

    private double valueOrGlobal(String key) {
        double value = TowerBalanceRuntime.ability(type().id(), key, Double.NaN);
        return Double.isNaN(value) ? global(key) : value;
    }

    private double splashRadius() {
        double radius = value("splashRadius");
        if (NetherTowers.isHoglinLine(type()) && state() == NetherTowerState.ZOMBIE) {
            radius += value("zombieSplashRadiusBonus");
        }
        if (is(NetherTowers.T3_GHAST) && healthRatio() <= global("lowHealthThreshold")) {
            radius += value("lowHealthSplashRadiusBonus");
        }
        return radius;
    }

    private void splashAroundTarget(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double damageAmount,
            double radius,
            double damageRatio
    ) {
        if (towerEntity == null || target == null || radius <= 0.0 || damageRatio <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "splash"), towerEntity, target, radius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyBasicAttackSplash(
                this,
                towerEntity,
                request,
                monster -> damageAmount * damageRatio,
                true,
                (monster, splashDamage, killed) -> heal(towerEntity, splashDamage * lifeStealRatio(monster))
        );
    }

    private void damageAroundTower(SemionTowerEntity towerEntity, double radius, double damageAmount) {
        if (towerEntity == null || radius <= 0.0 || damageAmount <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTower(
                AreaEffectIds.tower(this, "pulse"), towerEntity, radius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE)
        );
        TowerAreaDamage.apply(
                this,
                towerEntity,
                request,
                monster -> damageAmount,
                true,
                (monster, appliedDamage, killed) -> heal(towerEntity, appliedDamage * lifeStealRatio(monster)),
                DamageType.MAGIC
        );
    }

    private void damageAroundTarget(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double radius,
            double damageAmount
    ) {
        if (towerEntity == null || target == null || radius <= 0.0 || damageAmount <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "pulse"), towerEntity, target, radius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE)
        ).including(target.getUUID());
        TowerAreaDamage.apply(
                this,
                towerEntity,
                request,
                monster -> damageAmount,
                true,
                (monster, appliedDamage, killed) -> heal(towerEntity, appliedDamage * lifeStealRatio(monster)),
                DamageType.MAGIC
        );
    }

    private void extraAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        SemionMonsterEntity extraTarget = findSecondaryTarget(towerEntity, target).orElse(target);
        if (extraTarget == null || !extraTarget.isAlive()) {
            return;
        }
        var result = damageBasicAttackTargetResult(
                towerEntity, extraTarget, damageAmount, DamageType.MAGIC
        );
        TowerVfxService.showSecondaryAttack(towerEntity, extraTarget);
        heal(towerEntity, damageAmount * lifeStealRatio(extraTarget));
        if (result.killed()) {
            onKill(towerEntity, extraTarget, damageAmount);
        }
    }

    private Optional<SemionMonsterEntity> findSecondaryTarget(SemionTowerEntity towerEntity, SemionMonsterEntity target) {
        if (towerEntity == null || target == null) {
            return Optional.empty();
        }
        double range = Math.max(0.0, value("secondaryRange"));
        if (range <= 0.0) {
            return Optional.empty();
        }
        double rangeSqr = range * range;
        AABB box = towerEntity.getBoundingBox().inflate(range);
        return towerEntity.level().getEntities(towerEntity, box, entity ->
                        entity instanceof SemionMonsterEntity monster
                                && monster != target
                                && monster.isAlive()
                                && monster.runtimeMonster() != null
                                && towerEntity.defendsLane(monster.runtimeMonster().targetLaneId())
                                && monster.distanceToSqr(towerEntity) <= rangeSqr
                ).stream()
                .filter(SemionMonsterEntity.class::isInstance)
                .map(SemionMonsterEntity.class::cast)
                .min(Comparator.comparingDouble(towerEntity::distanceToSqr));
    }

    private void applyMonsterDamageTakenMark(
            SemionMonsterEntity target,
            Identifier sourceId,
            double magnitude,
            int durationTicks
    ) {
        if (target == null || sourceId == null || magnitude <= 0.0 || durationTicks <= 0) {
            return;
        }
        target.applyTimedEffect(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS, sourceId, magnitude, durationTicks);
    }

    private void heal(SemionTowerEntity towerEntity, double amount) {
        if (towerEntity != null && amount > 0.0) {
            towerEntity.healTarget(towerEntity, amount);
        }
    }

    private Optional<SemionTowerEntity> towerEntity(PlayerLane lane) {
        if (lane == null || lane.arenaWorld() == null || entityId().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(lane.arenaWorld().getEntity(entityId().getAsInt()))
                .filter(SemionTowerEntity.class::isInstance)
                .map(SemionTowerEntity.class::cast);
    }

    record Progress(boolean zombie, long attacks, long reduced, long pulse, long marks, boolean critical,
                    double loss, long charges, long phase, boolean used, boolean revived, long revival) {}

    Progress progress() {
        return new Progress(state() == NetherTowerState.ZOMBIE, attackCounter, decayReductionTicks,
                pulseCooldownTicks, markCounter, lastAttackWasCritical, naturalHealthLoss, bloodCharges.size(),
                secondPhaseTicks, totemUsed, totemRevived, Math.max(0, totemReviveTicks));
    }

    /** The battle engine starts at a wave boundary. Never silently drop mid-wave state. */
    public double[][] combatProfile() {
        if (state() != NetherTowerState.NETHER || attackCounter != 0 || totemUsed || naturalHealthLoss != 0
                || !bloodCharges.isEmpty() || pulseCooldownTicks != 0 || decayReductionTicks != 0) {
            throw new IllegalStateException("Nether combat capture requires a fresh wave");
        }
        int role = switch (type().id()) {
            case "nether_strider_t1" -> 1;
            case "nether_piglin_t2" -> 2;
            case "nether_piglin_brute_t3" -> 3;
            case "nether_hoglin_t1" -> 4;
            case "nether_zoglin_t2" -> 5;
            case "nether_zombified_piglin_t3" -> 6;
            case "nether_magma_cube_t1" -> 7;
            case "nether_blaze_t2" -> 8;
            case "nether_ghast_t3" -> 9;
            case "nether_skeleton_t1" -> 10;
            case "nether_wither_skeleton_t2" -> 11;
            case "nether_wither_t3" -> 12;
            default -> throw new IllegalArgumentException("Unknown Nether tower " + type().id());
        };
        return new double[][] {
                {role, global("lowHealthThreshold"), criticalThreshold()},
                {global("lowHealthDamageBonusCap"), global("damagePerMissingHealth"), global("lifeStealBonusCap")},
                {global("lifeStealPerMissingHealth"), global("netherDecayMaxHealthRatioPerSecond"), global("zombieDecayMaxHealthRatioPerSecond")},
                {global("zombieReviveHealthRatio"), valueOrGlobal("netherLifeStealRatio"), valueOrGlobal("zombieLifeStealRatio")},
                {value("lifeStealBonus"), value("missingHealthAttackSpeedBonusCap"), value("zombieMissingHealthAttackSpeedBonusCap")},
                {value("zombieAttackSpeedBonus"), value("criticalDamageReduction"), value("incomeDamageBonus")},
                {value("highHealthThreshold"), value("tankDamageBonus"), value("tankLifeStealBonus")},
                {value("decayReductionRatio"), ticks("decayReductionTicks"), value("killDamageBonus")},
                {ticks("killDamageBonusTicks"), value("zombieTransitionDamageBonus"), ticks("zombieTransitionDamageBonusTicks")},
                {value("splashDamageRatio"), value("splashRadius"), value("zombieSplashRadiusBonus")},
                {value("lowHealthSplashRadiusBonus"), value("pulseDamageRatio"), value("pulseRadius")},
                {ticks("pulseIntervalTicks"), value("zombieTransitionPulseDamageRatio"), value("zombieTransitionPulseRadius")},
                {value("extraAttackDamageRatio"), TowerBalanceRuntime.abilityInt(type().id(), "extraAttackEvery", 0), value("secondaryRange")},
                {value("markDamageTakenBonus"), value("zombieMarkDamageTakenBonus"), TowerBalanceRuntime.abilityInt(type().id(), "maxMarkStacks", 1)},
                {value("criticalMarkDamageTakenBonus"), ticks("markDurationTicks"), value("criticalSplashDamageRatio")},
                {value("criticalSplashRadius"), value("lowTargetHealthThreshold"), value("lowTargetDamageBonus")},
                {value("highHealthDamageBonus"), value("zombieExecuteThreshold"), value("zombieExecuteDamageBonus")},
                {value("criticalKillLifeStealRatio"), selected(BLOODLETTING, "healthRatio", .2), selected(HOT_BLOODED, "decayReduction", .5)},
                {(int) selected(SECOND_PHASE, "durationTicks", 60), selected(SECOND_PHASE, "radius", 3), selected(SECOND_PHASE, "damageRatio", .5)},
                {(int) selected(TOTEM, "reviveDelayTicks", 20), selected(TOTEM, "reviveHealthRatio", .5), selected(TOTEM, "damageBonus", 1)},
                {health(), markHash("wither_skeleton_mark_0"), markHash("wither_skeleton_mark_1")},
                {markHash("wither_skeleton_mark_2"), markHash(role == 9 ? "ghast_mark" : "wither_mark"), deployedAtFinalDefense() ? 1 : 0}
        };
    }

    private double selected(String card, String key, double fallback) {
        return augmentSnapshot().has(card) ? augmentValue(card, key, fallback) : 0;
    }

    private long markHash(String suffix) {
        return Integer.toUnsignedLong(sourceId(suffix).hashCode());
    }

    private double criticalThreshold() {
        return augmentSnapshot().has(HOT_BLOODED)
                ? augmentValue(HOT_BLOODED, "healthThreshold", .6) : global("criticalHealthThreshold");
    }

    private boolean isCritical() {
        return healthRatio() <= criticalThreshold();
    }

    private double healthRatio() {
        return currentMaxHealth() <= 0.0 ? 0.0 : health() / currentMaxHealth();
    }

    private double healthRatio(SemionMonsterEntity target) {
        if (target == null || target.getMaxHealth() <= 0.0F) {
            return 1.0;
        }
        return target.getHealth() / target.getMaxHealth();
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    private double global(String key) {
        return TowerBalanceRuntime.ability(CONFIG_ID, key);
    }

    private int ticks(String key) {
        return TowerBalanceRuntime.abilityTicks(type().id(), key);
    }

    private boolean is(TowerType towerType) {
        return towerType != null && type().id().equals(towerType.id());
    }

    private Identifier sourceId(String suffix) {
        String path = "nether/" + type().id() + "/" + ownerPlayer() + "/" + laneId()
                + "/" + position().x() + "_" + position().y() + "_" + position().z() + "/" + suffix;
        return Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, path);
    }
}
