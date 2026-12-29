package kim.biryeong.semiontd.tower.fantasy;

import java.util.ArrayList;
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
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.entity.visual.CandleDisplay;
import kim.biryeong.semiontd.entity.visual.WardDisplay;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** 웨이브 시작 때 시기와 생산 타워 수를 고정하고, 라운드가 끝나면 효과를 걷어 냅니다. */
public class FantasyTower extends ProductionTower {
    private FantasyPeriod wavePeriod = FantasyPeriod.NONE;
    private int waveProducers;
    private long waveDawn;
    private long waveDusk;
    private double auraDamageReduction;
    private double auraMaxHealth;
    private double allyDamage;
    private double allyAttackSpeed;
    private double finalRange;
    private double finalDodge;
    private double finalMaxHealth;
    private double finalBonusHitChance;
    private double finalBonusHitDamage;
    private double savedTicks;
    private int intervalCut;
    private double inheritedHealth;
    private CandleDisplay legacyCandle;
    private int wardStacks;
    private double wardDamage;
    private WardDisplay wardDisplay;
    private int regenerationTicks;

    public FantasyTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        super.onPlaced(lane);
        FantasyStates.refresh(ownerPlayer(), lane);
    }

    @Override
    public void onRemoved(PlayerLane lane) {
        clearWard();
        clearLegacyCandle();
        super.onRemoved(lane);
        // 부활이나 레인 정리 때도 불리므로, 목록에서 실제로 빠졌을 때(판매)만 다시 셉니다.
        if (lane != null && !lane.towers().contains(this)) {
            FantasyStates.refresh(ownerPlayer(), lane);
        }
    }

    @Override
    public void onDeath(PlayerLane lane) {
        clearWard();
        double legacy = isTemporaryCopy() ? 0.0 : healthLegacy();
        Vec3 candle = candleOrigin(lane);
        Vec3 fallen = currentPlace(lane);
        inheritedHealth = 0.0;
        clearLegacyCandle();
        if (legacy > 0.0) {
            passHealthLegacy(lane, legacy, fallen, candle);
        }
        super.onDeath(lane);
    }

    /** 쓰러질 때 다른 타워에 물려줄 최대 체력. 받은 만큼만 그대로 다시 넘기므로 옮겨 다녀도 불어나지 않습니다. */
    protected double healthLegacy() {
        return inheritedHealth;
    }

    /** 쓰러진 자리에서 가장 가까운 내 타워 하나의 최대 체력과 현재 체력을 함께 늘립니다. */
    private void passHealthLegacy(PlayerLane lane, double amount, Vec3 fallen, Vec3 candle) {
        FantasyStates.ownTowers(ownerPlayer(), lane).stream()
                .filter(tower -> tower != this && tower.health() > 0.0)
                .filter(FantasyTower.class::isInstance)
                .map(FantasyTower.class::cast)
                .filter(tower -> tower.runtimeEntity(lane).filter(SemionTowerEntity::isAlive).isPresent())
                .min(Comparator.comparingDouble(tower -> tower.currentPlace(lane).distanceToSqr(fallen)))
                .ifPresent(heir -> {
                    heir.inheritHealth(lane, amount);
                    heir.showHealthLegacy(lane, candle);
                });
    }

    private void inheritHealth(PlayerLane lane, double amount) {
        double before = currentMaxHealth();
        double health = health();
        inheritedHealth += amount;
        SemionTowerEntity entity = runtimeEntity(lane).orElseThrow();
        entity.refreshMaxHealthEffects(false);
        syncHealth(health + currentMaxHealth() - before);
        entity.setHealth((float) health());
    }

    /** 지금 든 양초, 없으면 이 타워의 몸에서 양초가 날아갑니다. */
    private Vec3 candleOrigin(PlayerLane lane) {
        if (legacyCandle != null) {
            return legacyCandle.position();
        }
        return currentPlace(lane).add(0.0, 1.0, 0.0);
    }

    /** 배치한 칸이 아니라 전투 중에 움직인 지금 위치. */
    private Vec3 currentPlace(PlayerLane lane) {
        return runtimeEntity(lane).map(SemionTowerEntity::position)
                .orElseGet(() -> new Vec3(anchorX(), anchorY(), anchorZ()));
    }

    private void showHealthLegacy(PlayerLane lane, Vec3 from) {
        clearLegacyCandle();
        SemionTowerEntity entity = runtimeEntity(lane).orElseThrow();
        legacyCandle = CandleDisplay.fly(entity, from);
        lane.arenaWorld().playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                SoundEvents.HONEYCOMB_WAX_ON, SoundSource.NEUTRAL, 1.0F, 0.8F);
    }

    private void clearLegacyCandle() {
        if (legacyCandle != null) {
            legacyCandle.destroy();
            legacyCandle = null;
        }
    }

    /** 물려받은 체력이 있는 동안 머리 위에 떠 있는 양초. */
    public final Optional<CandleDisplay> legacyCandle() {
        return Optional.ofNullable(legacyCandle);
    }

    final boolean canGainWard(PlayerLane lane, int maxStacks) {
        return wardStacks < maxStacks && health() > 0.0
                && runtimeEntity(lane).filter(SemionTowerEntity::isAlive).isPresent();
    }

    /** 다음 피해 하나를 damage까지 줄이는 보호막. 이미 가득 차 있으면 false입니다. */
    final boolean addWard(int maxStacks, double damage) {
        if (wardStacks >= maxStacks) {
            return false;
        }
        wardStacks++;
        wardDamage = damage;
        syncWardDisplay();
        return true;
    }

    public final int wardStacks() {
        return wardStacks;
    }

    private void clearWard() {
        wardStacks = 0;
        syncWardDisplay();
    }

    private void syncWardDisplay() {
        if (wardStacks <= 0) {
            if (wardDisplay != null) {
                wardDisplay.destroy();
                wardDisplay = null;
            }
            return;
        }
        if (wardDisplay == null) {
            wardDisplay = runtimeEntity(attachedLane()).map(WardDisplay::attach).orElse(null);
        }
        if (wardDisplay != null) {
            wardDisplay.setPlates(wardStacks);
        }
    }

    /** 모든 감소를 거친 뒤에도 남은 피해만 보호막을 씁니다. */
    @Override
    public double modifyFinalIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource,
            double originalDamage, double normallyReducedDamage) {
        double damage = super.modifyFinalIncomingDamage(towerEntity, damageSource, originalDamage, normallyReducedDamage);
        if (wardStacks <= 0 || damage <= wardDamage) {
            return damage;
        }
        wardStacks--;
        syncWardDisplay();
        return wardDamage;
    }

    @Override
    public void tick(PlayerLane lane) {
        super.tick(lane);
        if (health() <= 0.0 || dawnProduction() <= 0
                || !augmentSnapshot().has(FantasyAugments.FIVE_MORE_MINUTES)
                || ++regenerationTicks < FantasyAugments.REGENERATION_INTERVAL_TICKS) {
            return;
        }
        regenerationTicks = 0;
        runtimeEntity(lane).filter(SemionTowerEntity::isAlive)
                .ifPresent(entity -> FantasyAugments.regenerate(this, entity));
    }

    private void clearRegeneration(PlayerLane lane) {
        regenerationTicks = 0;
        runtimeEntity(lane).ifPresent(entity -> entity.setAbsorptionAmount(0.0F));
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        clearWard();
        clearRegeneration(lane);
        super.onWaveStarted(lane, currentRound);
        FantasyStates.Production production = FantasyStates.production(ownerPlayer(), lane);
        // 자기가 생산하는 쪽의 타워 수로 성장합니다. 무색 요정은 생산하지 않아 고정 수치만 받습니다.
        int producers = 0;
        if (dawnProduction() > 0) {
            producers = production.dawnTowers();
        } else if (duskProduction() > 0) {
            producers = production.duskTowers();
        }
        waveDawn = production.dawn();
        waveDusk = production.dusk();
        FantasyPeriod period = FantasyStates.state(ownerPlayer()).period();
        collectAllyEffects(lane, period, production);
        applyWaveEffects(lane, period, producers);
    }

    /** 다른 샘이 주는 효과를 웨이브 시작 위치로 고정합니다. 샘이 쓰러져도 라운드 동안 남습니다. */
    private void collectAllyEffects(PlayerLane lane, FantasyPeriod period, FantasyStates.Production production) {
        clearAllyEffects();
        List<Tower> own = FantasyStates.ownTowers(ownerPlayer(), lane);
        boolean makesDusk = duskProduction() > 0;
        // 최종 단계 효과는 겹치지 않고 가장 강한 하나만 받습니다.
        for (Tower tower : own) {
            String id = tower.type().id();
            if (reaches(production.dawn(), id, "finalDawnProduction")) {
                finalRange = Math.max(finalRange, FantasyBalance.value(id, "finalRange"));
                finalDodge = Math.max(finalDodge, FantasyBalance.value(id, "finalDodge"));
            }
            if (reaches(production.dusk(), id, "finalDuskProduction")) {
                finalMaxHealth = Math.max(finalMaxHealth, FantasyBalance.value(id, "finalMaxHealth"));
                finalBonusHitChance = Math.max(finalBonusHitChance, FantasyBalance.value(id, "finalBonusHitChance"));
                finalBonusHitDamage = Math.max(finalBonusHitDamage, FantasyBalance.value(id, "finalBonusHitDamage"));
            }
        }
        if (period.dawnActive()) {
            List<String> auras = own.stream()
                    .filter(tower -> tower != this && inAura(tower))
                    .map(tower -> tower.type().id())
                    .sorted(Comparator.comparingDouble(
                            (String id) -> FantasyBalance.value(id, "dawnAuraDamageReduction")).reversed())
                    .toList();
            int stacks = 0;
            for (String id : auras) {
                if (stacks >= (int) FantasyBalance.value(id, "dawnAuraMaxStacks")) {
                    continue;
                }
                stacks++;
                auraDamageReduction += FantasyBalance.value(id, "dawnAuraDamageReduction");
                auraMaxHealth += FantasyBalance.value(id, "dawnAuraMaxHealth");
            }
            auraDamageReduction = Math.min(1.0, auraDamageReduction);
        }
        if (period.duskActive() && makesDusk) {
            for (Tower tower : own) {
                allyDamage += FantasyBalance.value(tower.type().id(), "duskAllyDamage");
                allyAttackSpeed += FantasyBalance.value(tower.type().id(), "duskAllyAttackSpeed");
            }
        }
    }

    private static boolean reaches(long production, String id, String key) {
        double threshold = FantasyBalance.value(id, key);
        return threshold > 0.0 && production >= threshold;
    }

    private boolean inAura(Tower tower) {
        double radius = FantasyBalance.value(tower.type().id(), "dawnAuraRadius");
        double x = tower.position().x() - position().x();
        double y = tower.position().y() - position().y();
        double z = tower.position().z() - position().z();
        return radius > 0.0 && x * x + y * y + z * z <= radius * radius;
    }

    private void clearAllyEffects() {
        auraDamageReduction = 0.0;
        auraMaxHealth = 0.0;
        allyDamage = 0.0;
        allyAttackSpeed = 0.0;
        finalRange = 0.0;
        finalDodge = 0.0;
        finalMaxHealth = 0.0;
        finalBonusHitChance = 0.0;
        finalBonusHitDamage = 0.0;
        savedTicks = 0.0;
        intervalCut = 0;
        inheritedHealth = 0.0;
        clearLegacyCandle();
    }

    int dawnProduction() {
        return FantasyBalance.dawnProduction(type().id());
    }

    int duskProduction() {
        return FantasyBalance.duskProduction(type().id());
    }

    protected final FantasyPeriod wavePeriod() {
        return wavePeriod;
    }

    /** 웨이브 시작 때 내 타워가 생산하던 여명의 합. */
    protected final long waveDawn() {
        return waveDawn;
    }

    /** 웨이브 시작 때 내 타워가 생산하던 황혼의 합. */
    protected final long waveDusk() {
        return waveDusk;
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        clearWard();
        clearRegeneration(lane);
        waveDawn = 0;
        waveDusk = 0;
        clearAllyEffects();
        applyWaveEffects(lane, FantasyPeriod.NONE, 0);
        super.resetForRound(lane);
    }

    /** 최대 체력이 바뀌어도 체력 비율은 유지합니다. */
    private void applyWaveEffects(PlayerLane lane, FantasyPeriod period, int producers) {
        double ratio = health() / Math.max(1.0, currentMaxHealth());
        wavePeriod = period;
        waveProducers = producers;
        SemionTowerEntity entity = runtimeEntity(lane).filter(SemionTowerEntity::isAlive).orElse(null);
        if (entity == null) {
            syncMaxHealth(effectBaseMaxHealth(), false);
        } else {
            entity.refreshMaxHealthEffects(false);
            entity.refreshCombatStats();
        }
        syncHealth(currentMaxHealth() * ratio);
        if (entity != null) {
            onStateChanged(lane);
        }
    }

    @Override
    protected void refreshMaxHealthAfterTypeChange(PlayerLane lane) {
        syncMaxHealth(effectBaseMaxHealth(), false);
    }

    @Override
    public double effectBaseMaxHealth() {
        return super.effectBaseMaxHealth() + waveHealthBonus();
    }

    @Override
    protected double builderCurrentMaxHealth() {
        return super.builderCurrentMaxHealth() * (1.0 + auraMaxHealth) * (1.0 + finalMaxHealth)
                * wavePeriod.maxHealthMultiplier() + inheritedHealth;
    }

    @Override
    public double permanentFlatDamageBonus() {
        return super.permanentFlatDamageBonus() + waveDamageBonus();
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double damage = super.modifyAttackDamage(towerEntity, target, damageAmount) * attackPowerMultiplier();
        // 대상이 없는 호출은 능력치 표시용이라 확률을 굴리지 않습니다.
        if (finalBonusHitChance > 0.0 && towerEntity != null && target != null
                && towerEntity.getRandom().nextDouble() < finalBonusHitChance) {
            damage *= 1.0 + finalBonusHitDamage;
        }
        return damage;
    }

    protected double attackPowerMultiplier() {
        double self = 1.0;
        if (wavePeriod.dawnActive()) {
            self *= 1.0 - FantasyBalance.value(type().id(), "dawnSelfDamagePenalty");
        }
        if (wavePeriod.duskActive()) {
            self *= 1.0 - FantasyBalance.value(type().id(), "duskSelfDamagePenalty");
        }
        return self * (1.0 + allyDamage) * wavePeriod.damageMultiplier();
    }

    @Override
    public double adjustAttackRange(double baseRange) {
        return super.adjustAttackRange(baseRange) + finalRange;
    }

    @Override
    public int adjustAttackInterval(int baseIntervalTicks) {
        return Math.max(minimumAttackIntervalTicks(), super.adjustAttackInterval(baseIntervalTicks) - intervalCut);
    }

    /** 공격 간격은 정수 틱이라, 1% 같은 작은 증가는 모아 두었다가 한 틱씩 줄입니다. */
    private void bankAttackSpeed() {
        double speed = waveAttackSpeed();
        int interval = type().attackIntervalTicks();
        savedTicks += interval - interval / (1.0 + speed);
        intervalCut = (int) Math.floor(savedTicks + 1.0E-9);
        savedTicks -= intervalCut;
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        if (finalDodge > 0.0 && towerEntity != null && damageSource != null
                && damageSource.getEntity() instanceof SemionMonsterEntity
                && towerEntity.getRandom().nextDouble() < finalDodge) {
            return 0.0;
        }
        return super.modifyIncomingDamage(towerEntity, damageSource, damageAmount)
                * (1.0 - waveDamageReduction()) * (1.0 - auraDamageReduction);
    }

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
        bankAttackSpeed();
        boolean dark = wavePeriod == FantasyPeriod.DARK;
        double splash = resolvedOutgoingDamage * waveSplashRatio();
        double radius = dark ? FantasyBalance.value(type().id(), "darkSplashRadius")
                : FantasyBalance.splashRadius(type().id());
        if (towerEntity == null || target == null || splash <= 0.0 || radius <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, dark ? "dark_splash" : "dusk_splash"),
                towerEntity,
                target.position(),
                radius,
                Set.of(target.getUUID()),
                null,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyResolved(this, towerEntity, request, monster -> splash, true,
                (monster, damage, killed) -> {});
    }

    /** 노리던 적과, 그 적에게 가까운 순서로 고른 사거리 안의 다른 적들. */
    protected final List<SemionMonsterEntity> attackTargets(SemionTowerEntity source, SemionMonsterEntity target, int count) {
        double range = source.attackRange();
        List<SemionMonsterEntity> targets = new ArrayList<>();
        targets.add(target);
        source.level().getEntitiesOfClass(SemionMonsterEntity.class, source.targetSearchBox(),
                        monster -> monster != target && source.isValidAttackTarget(monster) && !monster.isStealthed()
                                && !monster.isDominated() && canAttackTarget(source, monster)
                                && source.distanceToSqr(monster) <= range * range).stream()
                .sorted(Comparator.comparingDouble(target::distanceToSqr))
                .limit(count - 1L)
                .forEach(targets::add);
        return targets;
    }

    /** 노리던 적이 아닌 적에게 기본 공격 피해를 주고, 실제 피해를 돌려줍니다. */
    protected final double hitOther(SemionTowerEntity source, SemionMonsterEntity victim) {
        double base = source.attackDamageAmount(victim);
        DamageResult hit = damageResolvedTargetResult(source, victim,
                resolveBasicAttackOutgoingDamage(source, victim, base), primaryDamageType());
        source.applyIgniteFromBasicAttack(victim, base, hit.killed());
        TowerVfxService.showSecondaryAttack(source, victim);
        if (hit.killed()) {
            onKill(source, victim, base);
        }
        return hit.dealtDamage();
    }

    protected double waveHealthBonus() {
        if (wavePeriod == FantasyPeriod.DARK) {
            return FantasyBalance.darkHealth(type().id());
        }
        return wavePeriod.dawnActive() ? FantasyBalance.healthBonus(type().id(), waveProducers) : 0.0;
    }

    protected double waveDamageBonus() {
        if (wavePeriod == FantasyPeriod.DARK) {
            return FantasyBalance.darkDamage(type().id());
        }
        return wavePeriod.duskActive() ? FantasyBalance.damageBonus(type().id(), waveProducers) : 0.0;
    }

    protected double waveAttackSpeed() {
        return allyAttackSpeed + (wavePeriod == FantasyPeriod.DARK ? FantasyBalance.darkAttackSpeed(type().id()) : 0.0);
    }

    protected double waveDamageReduction() {
        return wavePeriod.dawnActive() ? FantasyBalance.damageReduction(type().id(), waveProducers) : 0.0;
    }

    private double waveSplashRatio() {
        if (wavePeriod == FantasyPeriod.DARK) {
            return FantasyBalance.value(type().id(), "darkSplashRatio");
        }
        return wavePeriod.duskActive() ? FantasyBalance.splashRatio(type().id(), waveProducers) : 0.0;
    }

    @Override
    public List<String> runtimeDetailLines() {
        FantasyStates.State state = FantasyStates.state(ownerPlayer());
        FantasyStates.Production production = FantasyStates.production(ownerPlayer(), attachedLane());
        List<String> lines = new ArrayList<>();
        lines.add("시기 " + state.period().markup());
        if (wavePeriod != FantasyPeriod.NONE && wavePeriod != state.period()) {
            lines.add("이번 전투 " + wavePeriod.markup());
        }
        lines.add("생산 <yellow>여명 " + production.dawn() + "</yellow> / <light_purple>황혼 "
                + production.dusk() + "</light_purple>");
        lines.add(FantasyText.paint("암흑기 수치 " + state.darkness() + " / "
                + FantasyStates.darkThreshold(ownerPlayer(), attachedLane())));
        double reduction = 1.0 - (1.0 - waveDamageReduction()) * (1.0 - auraDamageReduction);
        if (reduction > 0.0) {
            lines.add("받는 피해 감소 " + percentInteger(reduction));
        }
        addChange(lines, "최대 체력 ", (1.0 + auraMaxHealth) * (1.0 + finalMaxHealth) - 1.0);
        addChange(lines, "공격력 ", attackPowerMultiplier() / wavePeriod.damageMultiplier() - 1.0);
        if (finalRange > 0.0) {
            lines.add("사거리 +" + oneDecimal(finalRange) + " / 회피 " + percentInteger(finalDodge));
        }
        if (finalBonusHitChance > 0.0) {
            lines.add(percentInteger(finalBonusHitChance) + " 확률로 피해 +" + percentInteger(finalBonusHitDamage));
        }
        if (waveAttackSpeed() > 0.0) {
            lines.add("공격 속도 +" + percentInteger(waveAttackSpeed()));
        }
        if (inheritedHealth > 0.0) {
            lines.add("부여받은 최대 체력 +" + Math.round(inheritedHealth));
        }
        if (wardStacks > 0) {
            lines.add("보호막 " + wardStacks);
        }
        double shield = runtimeEntity(attachedLane()).map(SemionTowerEntity::getAbsorptionAmount).orElse(0.0F);
        if (shield >= 1.0) {
            lines.add("보호막 체력 " + Math.round(shield));
        }
        if (waveSplashRatio() > 0.0) {
            lines.add("주위 피해 " + percentInteger(waveSplashRatio()));
        }
        return lines;
    }

    private static void addChange(List<String> lines, String label, double change) {
        if (Math.abs(change) >= 0.005) {
            lines.add(label + (change > 0.0 ? "+" : "") + percentInteger(change));
        }
    }
}
