package kim.biryeong.semiontd.tower.ocean;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.world.damagesource.DamageSource;

public final class OceanTower extends EntityBackedTower {
    public static final String CONFIG_ID = "ocean_global";
    private static final double EPSILON = 1.0E-9;

    private double water;
    private boolean waveActive;
    private int dehydrationTicks;
    private int transferCooldownTicks;
    private PlayerLane currentLane;
    private int waveTicks;
    private double currentWaterSpent;
    private int currentCharges;

    public OceanTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
        water = global("initialWater");
    }

    public OceanTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
        water = global("initialWater");
    }

    public double water() {
        return water;
    }

    public void addWater(double amount) {
        if (Double.isFinite(amount) && amount > 0.0) {
            water += amount;
        }
    }

    public boolean spendWater(double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) {
            return true;
        }
        if (water + EPSILON < amount) {
            return false;
        }
        drainWater(amount);
        return true;
    }

    public double waterSoftCap() {
        return global("waterSoftCap") * (augmentSnapshot().has("job_ocean_g1")
                ? augmentSnapshot().parameter("job_ocean_g1", "supplyMultiplier", 1.5) : 1.0);
    }

    public double waterDamageMultiplier() {
        if (water <= 0.0) {
            return global("dehydratedDamageMultiplier");
        }
        return normalWaterMultiplier();
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        currentLane = lane;
        super.onPlaced(lane);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        waveActive = true;
        waveTicks = 0;
        currentWaterSpent = 0.0;
        currentCharges = 0;
        if (augmentSnapshot().has("job_ocean_g1")) {
            water = Math.max(water, augmentSnapshot().parameter("job_ocean_g1", "openingWater", 150));
        }
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        waveActive = false;
        dehydrationTicks = 0;
        transferCooldownTicks = 0;
        waveTicks = 0;
        currentWaterSpent = 0.0;
        currentCharges = 0;
        currentLane = lane;
        super.resetForRound(lane);
    }

    @Override
    public void tick(PlayerLane lane) {
        currentLane = lane;
        tickTide();
        super.tick(lane);
        if (transferCooldownTicks > 0) {
            transferCooldownTicks--;
        }
        tickDehydration(lane);
    }

    @Override
    protected boolean execute(PlayerLane lane) {
        if (!waveActive || (!OceanTowers.isSupport(type()) && !OceanTowers.isHealer(type()))) {
            return false;
        }
        if (OceanTowers.isHealer(type())) {
            return healNearbyTowers(lane);
        }
        boolean empowered = empoweredAbility();
        double effectMultiplier = empowered ? global("empoweredAbilityEffectMultiplier") : 1.0;
        double cost = abilityCost(empowered);
        if (water + EPSILON < cost) {
            return false;
        }

        List<SemionTowerEntity> targets = nearbyOceanCombatTowers(lane, value("supportRadius")).stream()
                .filter(target -> target != this && target.type().damage() > 0.0)
                .map(target -> towerEntity(target, lane).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
        if (targets.isEmpty() || !spendWater(cost)) {
            return false;
        }

        int duration = ticks("buffDurationTicks");
        for (SemionTowerEntity target : targets) {
            target.applyTimedEffect(TimedEffectType.TOWER_DAMAGE_BONUS, value("damageBonus") * effectMultiplier, duration);
            target.applyTimedEffect(
                    TimedEffectType.TOWER_ATTACK_SPEED_BONUS,
                    value("attackSpeedBonus") * effectMultiplier,
                    duration
            );
        }
        return true;
    }

    @Override
    protected int cooldownTicksAfterExecute(PlayerLane lane) {
        if (OceanTowers.isHealer(type())) {
            return Math.max(1, ticks("healIntervalTicks"));
        }
        return OceanTowers.isSupport(type()) ? Math.max(1, ticks("supportIntervalTicks")) : super.cooldownTicksAfterExecute(lane);
    }

    @Override
    public Optional<SemionMonsterEntity> selectAttackTarget(
            SemionTowerEntity towerEntity,
            List<SemionMonsterEntity> candidates
    ) {
        if (!OceanTowers.isHunter(type()) || water <= 0.0) {
            return Optional.empty();
        }
        var eligible = candidates.stream().filter(t -> t != null && t.runtimeMonster() != null).toList();
        var priority = Comparator.comparingDouble((SemionMonsterEntity t) -> t.runtimeMonster().maxHealth());
        return CombatRuntime.enabled()
                ? CombatRuntime.targets().select(Policy.STRONGEST, towerEntity, eligible, () -> eligible.stream().max(priority))
                : eligible.stream().max(priority);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (water <= 0.0) {
            return damageAmount * global("dehydratedDamageMultiplier");
        }
        if (OceanTowers.isHunter(type()) && isIncomeTarget(target) && canPayAttackAndExtra("incomeWaterCost")) {
            return damageAmount * incomeWaterMultiplier();
        }
        return damageAmount * normalWaterMultiplier();
    }

    @Override
    public int adjustAttackInterval(int baseIntervalTicks) {
        if (water > 0.0 || type().damage() <= 0.0) {
            return baseIntervalTicks;
        }
        double slow = global("dehydratedAttackSpeedReduction");
        if (CombatRuntime.enabled()) {
            return (int) CombatRuntime.decide(CombatRule.OCEAN_PERIOD,
                    () -> dryInterval(baseIntervalTicks, slow), baseIntervalTicks, slow);
        }
        return dryInterval(baseIntervalTicks, slow);
    }

    private static int dryInterval(int baseIntervalTicks, double slow) {
        double remainingSpeed = Math.max(0.01, 1.0 - slow);
        return Math.max(1, (int) Math.ceil(baseIntervalTicks / remainingSpeed));
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        if (!OceanTowers.isTank(type()) || water <= 0.0) {
            return damageAmount;
        }
        double reduction = value("damageReduction");
        if (!CombatRuntime.enabled()) return damageAmount * Math.max(0.0, 1.0 - reduction);
        return CombatRuntime.decide(CombatRule.OCEAN_REDUCTION, () -> damageAmount * Math.max(0.0, 1.0 - reduction),
                damageAmount, reduction);
    }

    @Override
    public void onDamaged(
            SemionTowerEntity towerEntity,
            DamageSource damageSource,
            double damageAmount,
            double previousHealth,
            double currentHealth
    ) {
        if (deployedAtFinalDefense() || !OceanTowers.isTank(type()) || currentLane == null || currentHealth <= 0.0
                || water <= 0.0 || transferCooldownTicks > 0) {
            return;
        }
        double received = Math.max(0.0, previousHealth - currentHealth);
        double cap = value("transferCap");
        double pool = Math.min(received, cap);
        if (pool <= 0.0) {
            return;
        }
        List<OceanTower> recipients = nearbyOceanCombatTowers(currentLane, value("transferRadius")).stream()
                .filter(target -> target != this)
                .filter(target -> !OceanTowers.isTank(target.type()))
                .toList();
        if (recipients.isEmpty() || !spendWater(value("transferWaterCost"))) {
            return;
        }
        double share = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.OCEAN_TRANSFER, () -> pool / recipients.size(), received, cap, recipients.size())
                : pool / recipients.size();
        recipients.forEach(target -> target.addWater(share));
        transferCooldownTicks = Math.max(1, ticks("transferCooldownTicks"));
        OceanVfx.showWaterSupply(
                currentLane.arenaWorld(),
                new net.minecraft.world.phys.Vec3(
                        towerEntity.getX(),
                        towerEntity.getY() + towerEntity.getBbHeight() * 0.5,
                        towerEntity.getZ()
                ),
                recipients,
                true
        );
    }

    @Override
    public void onAttack(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double damageAmount,
            boolean killedTarget
    ) {
        double baseCost = value("attackWaterCost");
        double extraCost = 0.0;
        if (OceanTowers.isSplash(type()) && water + EPSILON >= baseCost + value("splashWaterCost")) {
            extraCost = value("splashWaterCost");
            splash(towerEntity, target, damageAmount);
        } else if (OceanTowers.isHunter(type()) && isIncomeTarget(target)
                && water + EPSILON >= baseCost + value("incomeWaterCost")) {
            extraCost = value("incomeWaterCost");
        }
        drainWater(baseCost + extraCost);
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attemptedDamage,
                                 double outgoingDamage, double dealtDamage, boolean killedTarget) {
        if (AugmentCombat.allowsTriggers() && dealtDamage > 0.0 && source != null && target != null
                && consumeCurrentCharge()) {
            MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                    AreaEffectIds.tower(this, "augment_ocean_current"), source, target,
                    augmentSnapshot().parameter("job_ocean_g2", "radius", 3),
                    AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH))
                    .including(target.getUUID())
                    .withFilter(source::isValidAttackTarget)
                    .nearestTargets((int) augmentSnapshot().parameter("job_ocean_g2", "targets", 12));
            double damage = source.attackDamageAmount(target)
                    * augmentSnapshot().parameter("job_ocean_g2", "damageRatio", 2);
            AugmentCombat.runWithoutTriggers(() -> TowerAreaDamage.applyResolved(this, source, request,
                    victim -> resolveBasicAttackOutgoingDamage(source, victim, damage),
                    true, (victim, amount, killed) -> {}, DamageType.MAGIC));
        }
        super.onAttackResolved(source, target, attemptedDamage, outgoingDamage, dealtDamage, killedTarget);
    }

    @Override
    public List<String> runtimeDetailLines() {
        ArrayList<String> lines = new ArrayList<>();
        lines.add("물 " + oneDecimal(water));
        if (type().damage() > 0.0) {
            lines.add("물 공격력 " + percent(waterDamageMultiplier() - 1.0));
            lines.add("물 " + oneDecimal(waterSoftCap()) + " 초과분은 공격력에 완만하게 반영");
            lines.add("공격당 물 -" + oneDecimal(value("attackWaterCost")));
        }
        if (OceanTowers.isSupport(type()) || OceanTowers.isHealer(type())) {
            lines.add("능력당 물 -" + oneDecimal(value("abilityWaterCost")));
            lines.add("물 " + oneDecimal(global("empoweredAbilityWaterThreshold"))
                    + " 이상: 소모 " + oneDecimal(global("empoweredAbilityWaterCostMultiplier"))
                    + "배, 효과 " + oneDecimal(global("empoweredAbilityEffectMultiplier")) + "배");
        }
        if (OceanTowers.isTank(type())) {
            lines.add("물 분배 최대 " + oneDecimal(value("transferCap"))
                    + " / " + oneDecimal(value("transferCooldownTicks") / 20.0) + "초");
        }
        if (water <= 0.0) {
            lines.add("탈수: 능력 정지, 공격력·공격 속도 감소");
        }
        if (augmentSnapshot().has("job_ocean_g2") && type().damage() > 0.0) {
            lines.add("거센 해류 " + currentCharges + "회 · 물 소모 " + oneDecimal(currentWaterSpent)
                    + "/" + oneDecimal(augmentSnapshot().parameter("job_ocean_g2", "waterPerCharge", 30)));
        }
        if (tideActive()) {
            lines.add("밀물: 물 " + oneDecimal(waterSoftCap()) + " 이상 유지");
        }
        return lines;
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (!(previousTower instanceof OceanTower oceanTower)) {
            return;
        }
        water = oceanTower.water;
        waveActive = oceanTower.waveActive;
        dehydrationTicks = oceanTower.dehydrationTicks;
        transferCooldownTicks = oceanTower.transferCooldownTicks;
        waveTicks = oceanTower.waveTicks;
        currentWaterSpent = oceanTower.currentWaterSpent;
        currentCharges = oceanTower.currentCharges;
    }

    private void splash(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (towerEntity == null || target == null) {
            return;
        }
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "ocean_splash"),
                towerEntity,
                target,
                value("splashRadius"),
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyBasicAttackSplash(this, towerEntity, request, ignored -> damageAmount * value("splashDamageRatio"), true);
    }

    private boolean healNearbyTowers(PlayerLane lane) {
        boolean empowered = empoweredAbility();
        double healAmount = value("healAmount")
                * (empowered ? global("empoweredAbilityEffectMultiplier") : 1.0);
        double cost = abilityCost(empowered);
        if (water + EPSILON < cost) {
            return false;
        }
        List<SemionTowerEntity> targets = nearbyOceanCombatTowers(lane, value("healRadius")).stream()
                .filter(target -> target != this && target.health() < target.currentMaxHealth())
                .map(target -> towerEntity(target, lane).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
        if (targets.isEmpty() || !spendWater(cost)) {
            return false;
        }
        targets.forEach(target -> {
            if (healTarget(target, healAmount)) {
                target.playHealingAnimation();
            }
        });
        return true;
    }

    private double abilityCost(boolean empowered) {
        double base = value("abilityWaterCost");
        double scale = empowered ? global("empoweredAbilityWaterCostMultiplier") : 1.0;
        if (!CombatRuntime.enabled()) return base * scale;
        return CombatRuntime.decide(CombatRule.OCEAN_COST, () -> base * scale, base, empowered ? 1 : 0, scale);
    }

    private boolean empoweredAbility() {
        return water + EPSILON >= global("empoweredAbilityWaterThreshold");
    }

    private void tickDehydration(PlayerLane lane) {
        if (!waveActive || water > 0.0 || health() <= 0.0) {
            dehydrationTicks = 0;
            return;
        }
        dehydrationTicks++;
        if (dehydrationTicks < 20) {
            return;
        }
        dehydrationTicks = 0;
        double hp = health();
        double max = currentMaxHealth();
        double loss = global("dehydrationMaxHealthDamagePerSecond");
        syncHealth(CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.OCEAN_LOSS, () -> hp - max * loss, hp, max, loss)
                : hp - max * loss);
        towerEntity(this, lane).ifPresent(entity -> {
            OceanVfx.showDehydrated(
                    lane.arenaWorld(),
                    new net.minecraft.world.phys.Vec3(entity.getX(), entity.getY() + 0.12, entity.getZ())
            );
            entity.setHealth((float) health());
        });
    }

    private List<OceanTower> nearbyOceanCombatTowers(PlayerLane lane, double radius) {
        if (lane == null || radius <= 0.0) {
            return List.of();
        }
        double radiusSqr = radius * radius;
        return lane.towers().stream()
                .filter(OceanTower.class::isInstance)
                .map(OceanTower.class::cast)
                .filter(target -> target.health() > 0.0 && distanceSqr(target) <= radiusSqr)
                .toList();
    }

    private double distanceSqr(Tower target) {
        double x = target.position().x() - position().x();
        double y = target.position().y() - position().y();
        double z = target.position().z() - position().z();
        return x * x + y * y + z * z;
    }

    private Optional<SemionTowerEntity> towerEntity(OceanTower target, PlayerLane lane) {
        if (target == null || lane == null || target.entityId().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(lane.arenaWorld().getEntity(target.entityId().getAsInt()))
                .filter(SemionTowerEntity.class::isInstance)
                .map(SemionTowerEntity.class::cast);
    }

    private void drainWater(double amount) {
        if (Double.isFinite(amount) && amount > 0.0) {
            double spent = Math.min(water, amount);
            water = Math.max(0.0, water - amount);
            if (waveActive && type().damage() > 0.0 && AugmentCombat.allowsTriggers()
                    && augmentSnapshot().has("job_ocean_g2")) {
                double threshold = augmentSnapshot().parameter("job_ocean_g2", "waterPerCharge", 30);
                currentWaterSpent += spent;
                int charges = CombatRuntime.enabled() && threshold > 0
                        ? (int) CombatRuntime.decide(CombatRule.OCEAN_CHARGE,
                                () -> Math.floor((currentWaterSpent + EPSILON) / threshold), currentWaterSpent, threshold)
                        : (int) Math.floor((currentWaterSpent + EPSILON) / threshold);
                currentCharges += charges;
                currentWaterSpent = Math.max(0.0, currentWaterSpent - charges * threshold);
            }
            maintainTideFloor();
        }
    }

    void tickTide() {
        if (waveActive) {
            waveTicks++;
            maintainTideFloor();
        }
    }

    boolean tideActive() {
        int period = (int) augmentSnapshot().parameter("job_ocean_p", "periodTicks", 240);
        int duration = (int) augmentSnapshot().parameter("job_ocean_p", "durationTicks", 80);
        if (!waveActive || !augmentSnapshot().has("job_ocean_p")) return false;
        if (!CombatRuntime.enabled()) return waveTicks >= period && waveTicks % period < duration;
        return CombatRuntime.decide(CombatRule.OCEAN_TIDE,
                () -> waveTicks >= period && waveTicks % period < duration ? 1 : 0, waveTicks, period, duration) != 0;
    }

    private void maintainTideFloor() {
        if (health() > 0.0 && tideActive()) {
            water = Math.max(water, waterSoftCap());
        }
    }

    boolean consumeCurrentCharge() {
        if (!waveActive || !AugmentCombat.allowsTriggers() || currentCharges <= 0
                || !augmentSnapshot().has("job_ocean_g2")) {
            return false;
        }
        currentCharges--;
        return true;
    }

    double currentWaterSpent() {
        return currentWaterSpent;
    }

    int dehydrationTicks() {
        return dehydrationTicks;
    }

    int transferCooldownTicks() {
        return transferCooldownTicks;
    }

    int currentCharges() {
        return currentCharges;
    }

    private boolean canPayAttackAndExtra(String extraCostKey) {
        return water + EPSILON >= value("attackWaterCost") + value(extraCostKey);
    }

    private double normalWaterMultiplier() {
        return waterMultiplier(1.0);
    }

    double incomeWaterMultiplier() {
        return waterMultiplier(global("incomeCoefficientMultiplier"));
    }

    private double waterMultiplier(double income) {
        double coefficient = value("waterDamageCoefficient");
        double root = waterRoot();
        if (!CombatRuntime.enabled()) return 1.0 + income * coefficient * root;
        return CombatRuntime.decide(CombatRule.OCEAN_DAMAGE, () -> 1.0 + income * coefficient * root,
                coefficient, income, root);
    }

    private double waterRoot() {
        double softCap = Math.max(EPSILON, waterSoftCap());
        double scale = Math.max(EPSILON, global("waterScale"));
        if (!CombatRuntime.enabled()) return waterRoot(water, softCap, scale);
        return CombatRuntime.decide(CombatRule.OCEAN_ROOT, () -> waterRoot(water, softCap, scale), water, softCap, scale);
    }

    private static double waterRoot(double water, double softCap, double scale) {
        double effectiveWater = water <= softCap
                ? Math.max(0.0, water)
                : softCap + softCap * Math.log1p((water - softCap) / softCap);
        return Math.sqrt(effectiveWater / scale);
    }

    private boolean isIncomeTarget(SemionMonsterEntity target) {
        Monster monster = target == null ? null : target.runtimeMonster();
        return monster != null && monster.senderTeam().isPresent();
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    private int ticks(String key) {
        return TowerBalanceRuntime.abilityTicks(type().id(), key);
    }

    private double global(String key) {
        return TowerBalanceRuntime.ability(CONFIG_ID, key);
    }
}
