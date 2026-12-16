package kim.biryeong.semiontd.tower.resonance;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaTargetMode;
import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.world.damagesource.DamageSource;

public final class ResonanceTower extends EntityBackedTower {
    static final String FRIEND = "job_resonance_towers_s";
    static final String REMOTE = "job_resonance_towers_g1";
    static final String HARMONY = "job_resonance_towers_g2";
    static final String CYCLE = "job_resonance_towers_p";
    private int resonanceLevel;
    private int resonanceLinks;
    private int pulseCharge;
    private double auraAttackSpeedBonus;
    private double auraDamageVsSlowedBonus;
    private UUID internetFriend;
    private int harmonyCharge;
    private long augmentWaveStart = -1;
    private long lastCycle;

    public ResonanceTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    public ResonanceAspect aspect() {
        return ResonanceTowers.aspectOf(type());
    }

    public int resonanceLevel() {
        return resonanceLevel;
    }

    public int resonanceLinks() {
        return resonanceLinks;
    }

    public double auraAttackSpeedBonus() {
        return auraAttackSpeedBonus;
    }

    public double auraDamageVsSlowedBonus() {
        return auraDamageVsSlowedBonus;
    }

    void updateResonanceState(int level, int links) {
        double oldMaxHealth = currentMaxHealth();
        resonanceLevel = Math.max(0, level);
        resonanceLinks = Math.max(0, links);
        internetFriend = null;
        double newMaxHealth = currentMaxHealth();
        if (Double.compare(oldMaxHealth, newMaxHealth) != 0) {
            double before = health();
            syncHealth(CombatRuntime.enabled()
                    ? CombatRuntime.decide(CombatRule.RESONANCE_HEALTH,
                            () -> before * newMaxHealth / Math.max(1, oldMaxHealth), before, oldMaxHealth, newMaxHealth)
                    : before * newMaxHealth / Math.max(1, oldMaxHealth));
            if (attachedLane() != null) onStateChanged(attachedLane());
        }
    }

    void setInternetFriend(UUID logicalId) {internetFriend = logicalId;}

    UUID internetFriend() {return internetFriend;}

    void startAugmentWave(long tick) {
        augmentWaveStart = tick;
        lastCycle = 0;
        harmonyCharge = 0;
    }

    boolean cycleDue(long now) {
        if (augmentWaveStart < 0) return false;
        long elapsed = now - augmentWaveStart;
        long period = Math.max(1, (long) augmentSnapshot().parameter(CYCLE, "intervalTicks", 120));
        long cycle = CombatRuntime.enabled() && elapsed >= 0 && elapsed <= (1L << 53) && period <= Integer.MAX_VALUE
                ? (long) CombatRuntime.decide(CombatRule.RESONANCE_CYCLE, () -> elapsed / period, elapsed, period)
                : elapsed / period;
        if (cycle <= lastCycle) return false;
        lastCycle = cycle;
        return true;
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        augmentWaveStart = -1;
        harmonyCharge = 0;
        super.resetForRound(lane);
    }

    @Override
    protected double builderCurrentMaxHealth() {
        return super.builderCurrentMaxHealth() * (1.0 + remoteBonus("maxHealthBonus"));
    }

    private double remoteBonus(String key) {
        if (!augmentSnapshot().has(REMOTE)) return 0;
        int needed = (int) augmentSnapshot().parameter(REMOTE, "requiredLinks", 3);
        double bonus = augmentSnapshot().parameter(REMOTE, key, .50);
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.RESONANCE_REMOTE,
                        () -> resonanceLinks >= needed ? bonus : 0, resonanceLinks, needed, bonus)
                : resonanceLinks >= needed ? bonus : 0;
    }

    void updateAuraAttackSpeedBonus(double bonus) {
        auraAttackSpeedBonus = Math.max(0.0, bonus);
    }

    void updateAuraDamageVsSlowedBonus(double bonus) {
        auraDamageVsSlowedBonus = Math.max(0.0, bonus);
    }

    @Override
    public List<String> runtimeDetailLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>(List.of("무블룸 공명 Lv " + resonanceLevel
                + " (링크 " + resonanceLinks + ") / 받는 오라 공속 +" + percent(auraAttackSpeedBonus)
                + " / 둔화 대상 피해 +" + percent(auraDamageVsSlowedBonus)));
        if (internetFriend != null) lines.add("인터넷 친구 연결 +1");
        if (augmentSnapshot().has(HARMONY)) lines.add("화음 충전 " + harmonyCharge + "/"
                + (int) augmentSnapshot().parameter(HARMONY, "everyAttacks", 3));
        if (augmentSnapshot().has(CYCLE) && attachedLane() != null && attachedLane().towers().stream()
                .filter(ResonanceTower.class::isInstance).map(ResonanceTower.class::cast)
                .filter(tower -> tower.health() > 0)
                .sorted(java.util.Comparator.comparingInt(ResonanceTower::resonanceLevel).reversed()
                        .thenComparing(Tower::logicalId))
                .limit((int) augmentSnapshot().parameter(CYCLE, "maxTowers", 5)).anyMatch(tower -> tower == this)) {
            lines.add("공명 순환: 추가 공격 대상");
        }
        return lines;
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (previousTower instanceof ResonanceTower previousResonanceTower) {
            resonanceLevel = previousResonanceTower.resonanceLevel;
            resonanceLinks = previousResonanceTower.resonanceLinks;
            pulseCharge = previousResonanceTower.pulseCharge;
            auraAttackSpeedBonus = previousResonanceTower.auraAttackSpeedBonus;
            auraDamageVsSlowedBonus = previousResonanceTower.auraDamageVsSlowedBonus;
            internetFriend = previousResonanceTower.internetFriend;
            harmonyCharge = previousResonanceTower.harmonyCharge;
            augmentWaveStart = previousResonanceTower.augmentWaveStart;
            lastCycle = previousResonanceTower.lastCycle;
        }
    }

    @Override
    public int adjustAttackInterval(int baseIntervalTicks) {
        double personal = selfAttackSpeedBonus();
        double speedBonus = auraAttackSpeedBonus + personal;
        if (CombatRuntime.enabled()) {
            return (int) CombatRuntime.decide(CombatRule.RESONANCE_INTERVAL,
                    () -> Math.max(1, (int) Math.ceil(baseIntervalTicks / Math.max(.01, 1 + speedBonus))),
                    baseIntervalTicks, auraAttackSpeedBonus, personal);
        }
        return Math.max(1, (int) Math.ceil(baseIntervalTicks / Math.max(.01, 1 + speedBonus)));
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double focus = aspect() == ResonanceAspect.FOCUS ? focusDamageBonus() : 0;
        double aura = auraDamageVsSlowedBonus(target);
        double remote = remoteBonus("damageBonus");
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.RESONANCE_DAMAGE,
                        () -> damageAmount * Math.max(0, 1 + (focus + aura + remote)), damageAmount, focus, aura, remote)
                : damageAmount * Math.max(0, 1 + (focus + aura + remote));
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(source, target, attempted, outgoing, dealt, killed);
        if (!AugmentCombat.allowsTriggers() || dealt <= 0 || !augmentSnapshot().has(HARMONY)
                || resonanceLevel <= 0 || resonanceLevel < abilityInt("maxResonanceLevel")) return;
        harmonyCharge = advance(harmonyCharge, (int) augmentSnapshot().parameter(HARMONY, "everyAttacks", 3));
        if (harmonyCharge != 0) return;
        if (source == null || target == null) return;
        var request = new MonsterAreaEffectRequest(AreaEffectIds.tower(this, "augment_harmony"), source,
                target.position(), augmentSnapshot().parameter(HARMONY, "radius", 3), Set.of(), null,
                AreaVfxSpec.onTrigger(AreaVfxStyles.PULSE))
                .nearestTargets((int) augmentSnapshot().parameter(HARMONY, "maxTargets", 12));
        AugmentCombat.runWithoutTriggers(() -> TowerAreaDamage.apply(this, source, request,
                other -> power(attempted, augmentSnapshot().parameter(HARMONY, "damageRatio", 2.0)), true,
                (other, amount, dead) -> {}, DamageType.MAGIC));
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        if (aspect() != ResonanceAspect.AMPLIFY || resonanceLevel <= 0) {
            return damageAmount;
        }
        double reduction = switch (resonanceLevel) {
            case 1 -> ability("bloomLevel1DamageReduction");
            case 2 -> ability("bloomLevel2DamageReduction");
            default -> ability("bloomLevel3DamageReduction");
        };
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.RESONANCE_REDUCTION,
                        () -> damageAmount * Math.max(0, 1 - reduction), damageAmount, reduction)
                : damageAmount * Math.max(0, 1 - reduction);
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        if (resonanceLevel <= 0 || towerEntity == null || target == null) {
            return;
        }
        switch (aspect()) {
            case FOCUS -> focusStrike(towerEntity, target, damageAmount);
            case WAVE -> waveAttack(towerEntity, target, damageAmount);
            case FROST -> frostAttack(towerEntity, target, damageAmount);
            case AMPLIFY -> bloomProtect(towerEntity);
        }
    }

    private double selfAttackSpeedBonus() {
        return switch (aspect()) {
            case FOCUS -> switch (resonanceLevel) {
                case 1 -> ability("focusLevel1AttackSpeedBonus");
                case 2 -> ability("focusLevel2AttackSpeedBonus");
                default -> resonanceLevel >= 3 ? ability("focusLevel3AttackSpeedBonus") : 0.0;
            };
            case WAVE -> resonanceLevel >= 1 ? ability("waveLevel1AttackSpeedBonus") : 0.0;
            default -> 0.0;
        };
    }

    private double focusDamageBonus() {
        return switch (resonanceLevel) {
            case 2 -> ability("focusLevel2DamageBonus");
            default -> resonanceLevel >= 3 ? ability("focusLevel3DamageBonus") : 0.0;
        };
    }

    private double auraDamageVsSlowedBonus(SemionMonsterEntity target) {
        if (target == null || auraDamageVsSlowedBonus <= 0.0 || !hasFrostDebuff(target)) {
            return 0.0;
        }
        return auraDamageVsSlowedBonus;
    }

    private boolean hasFrostDebuff(SemionMonsterEntity target) {
        return target.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION) > 0.0
                || target.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION) > 0.0;
    }

    private void focusStrike(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (resonanceLevel < 3 || !chargeReady("focusStrikeEveryAttacks")) {
            return;
        }
        double strikeDamage = power(damageAmount, ability("focusStrikeDamageRatio"));
        if (strikeDamage > 0.0) {
            boolean killed = damageTarget(towerEntity, target, strikeDamage, DamageType.MAGIC);
            TowerVfxService.showSecondaryAttack(towerEntity, target);
            if (killed) {
                onKill(towerEntity, target, strikeDamage);
            }
        }
    }

    private void waveAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (resonanceLevel >= 2) {
            double splashRadius = resonanceLevel >= 3 ? ability("waveLevel3SplashRadius") : ability("waveLevel2SplashRadius");
            double splashRatio = resonanceLevel >= 3 ? ability("waveLevel3SplashDamageRatio") : ability("waveLevel2SplashDamageRatio");
            areaDamage(towerEntity, target, splashRadius, power(damageAmount, splashRatio), false, 0, 0.0, 0.0);
        }
        if (resonanceLevel >= 3 && chargeReady("wavePulseEveryAttacks")) {
            areaDamage(
                    towerEntity,
                    target,
                    ability("wavePulseRadius"),
                    power(damageAmount, ability("wavePulseDamageRatio")),
                    true,
                    0,
                    0.0,
                    0.0
            );
        }
    }

    private void frostAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        applyFrostDebuff(target);
        if (resonanceLevel >= 3 && chargeReady("frostPulseEveryAttacks")) {
            areaDamage(
                    towerEntity,
                    target,
                    ability("frostPulseRadius"),
                    power(damageAmount, ability("frostPulseDamageRatio")),
                    true,
                    abilityTicks("frostPulseSlowTicks"),
                    ability("frostPulseSlowMagnitude"),
                    ability("frostPulseAttackSpeedReductionMagnitude")
            );
        }
    }

    private void bloomProtect(SemionTowerEntity towerEntity) {
        if (resonanceLevel < 3 || !chargeReady("bloomProtectEveryAttacks")) {
            return;
        }
        double radius = ability("bloomProtectRadius");
        double healAmount = power(type().damage(), ability("bloomProtectHealRatio"));
        double reduction = ability("bloomProtectDamageReduction");
        int ticks = abilityTicks("bloomProtectTicks");
        TowerAreaEffectRequest request = new TowerAreaEffectRequest(
                AreaEffectIds.tower(this, "bloom_protect"),
                towerEntity,
                towerEntity.position(),
                radius,
                TowerAreaTargetMode.ENTITIES,
                true,
                candidate -> candidate.tower() instanceof ResonanceTower,
                AreaVfxSpec.onChange(AreaVfxStyles.BUFF)
        );
        SemionTdApi.areaEffects().applyToTowers(request, candidate ->
                protectTower(candidate.entity().orElseThrow(), healAmount, reduction, ticks)
                        ? AreaEffectOutcome.APPLIED
                        : AreaEffectOutcome.UNCHANGED);
    }

    private boolean protectTower(SemionTowerEntity towerEntity, double healAmount, double reduction, int ticks) {
        boolean changed = false;
        if (healAmount > 0.0 && healTarget(towerEntity, healAmount)) {
            towerEntity.playHealingAnimation();
            changed = true;
        }
        if (reduction > 0.0 && ticks > 0) {
            double previous = towerEntity.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION);
            towerEntity.applyTimedEffect(TimedEffectType.TOWER_DAMAGE_REDUCTION, reduction, ticks);
            changed |= Double.compare(previous,
                    towerEntity.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION)) != 0;
        }
        return changed;
    }

    private void applyFrostDebuff(SemionMonsterEntity target) {
        int ticks = switch (resonanceLevel) {
            case 1 -> abilityTicks("frostLevel1SlowTicks");
            case 2 -> abilityTicks("frostLevel2SlowTicks");
            default -> abilityTicks("frostLevel3SlowTicks");
        };
        double moveSpeedReduction = switch (resonanceLevel) {
            case 1 -> ability("frostLevel1SlowMagnitude");
            case 2 -> ability("frostLevel2SlowMagnitude");
            default -> ability("frostLevel3SlowMagnitude");
        };
        double attackSpeedReduction = switch (resonanceLevel) {
            case 1 -> ability("frostLevel1AttackSpeedReductionMagnitude");
            case 2 -> ability("frostLevel2AttackSpeedReductionMagnitude");
            default -> ability("frostLevel3AttackSpeedReductionMagnitude");
        };
        if (ticks > 0 && moveSpeedReduction > 0.0) {
            target.applyTimedEffect(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION, moveSpeedReduction, ticks);
        }
        if (ticks > 0 && attackSpeedReduction > 0.0) {
            target.applyTimedEffect(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION, attackSpeedReduction, ticks);
        }
    }

    private boolean chargeReady(String abilityKey) {
        int every = Math.max(1, abilityInt(abilityKey));
        pulseCharge = advance(pulseCharge, every);
        return pulseCharge == 0;
    }

    private static int advance(int previous, int every) {
        return CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.RESONANCE_CHARGE,
                        () -> previous + 1 >= every ? 0 : previous + 1, previous, every)
                : previous + 1 >= every ? 0 : previous + 1;
    }

    private void areaDamage(
            SemionTowerEntity towerEntity,
            SemionMonsterEntity target,
            double radius,
            double damageAmount,
            boolean includePrimaryTarget,
            int debuffTicks,
            double moveSpeedReduction,
            double attackSpeedReduction
    ) {
        if (radius <= 0.0 || damageAmount <= 0.0 && (debuffTicks <= 0 || moveSpeedReduction <= 0.0 && attackSpeedReduction <= 0.0)) {
            return;
        }
        AreaVfxSpec vfx = damageAmount > 0.0
                ? AreaVfxSpec.onTrigger(includePrimaryTarget ? AreaVfxStyles.PULSE : AreaVfxStyles.SPLASH)
                : AreaVfxSpec.onChange(AreaVfxStyles.DEBUFF);
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, damageAmount > 0.0 ? "area_damage" : "area_debuff"),
                towerEntity,
                target.position(),
                radius,
                includePrimaryTarget ? Set.of() : Set.of(target.getUUID()),
                null,
                vfx
        );
        SemionTdApi.areaEffects().applyToMonsters(request, monster -> {
            boolean killed = false;
            boolean changed = damageAmount > 0.0;
            if (damageAmount > 0.0) {
                killed = damageTarget(towerEntity, monster, damageAmount, DamageType.MAGIC);
                if (killed) {
                    onKill(towerEntity, monster, damageAmount);
                }
            }
            if (debuffTicks > 0 && moveSpeedReduction > 0.0) {
                double previous = monster.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION);
                monster.applyTimedEffect(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION, moveSpeedReduction, debuffTicks);
                changed |= Double.compare(previous,
                        monster.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION)) != 0;
            }
            if (debuffTicks > 0 && attackSpeedReduction > 0.0) {
                double previous = monster.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION);
                monster.applyTimedEffect(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION, attackSpeedReduction, debuffTicks);
                changed |= Double.compare(previous,
                        monster.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION)) != 0;
            }
            if (killed) {
                return AreaEffectOutcome.KILLED;
            }
            return changed ? AreaEffectOutcome.APPLIED : AreaEffectOutcome.UNCHANGED;
        });
    }

    int pulseCharge() {return pulseCharge;}

    int harmonyCharge() {return harmonyCharge;}

    long lastCycle() {return lastCycle;}

    /** Called once for a placed tower, before wave links and remote bonuses are recalculated. */
    public double[][] combatProfile(int player) {
        if (attachedLane() == null || !attachedLane().towers().contains(this)) {
            throw new IllegalStateException("Resonance tower needs a lane");
        }
        long order = attachedLane().towers().stream().filter(ResonanceTower.class::isInstance)
                .filter(t -> t.logicalId().compareTo(logicalId()) < 0).count();
        int role = switch (aspect()) {
            case FOCUS -> 1;
            case WAVE -> 2;
            case FROST -> 3;
            case AMPLIFY -> 4;
        };
        return new double[][] {
                {role, player, order},
                {position().x(), position().y(), position().z()},
                {health(), super.builderCurrentMaxHealth(), currentMaxHealth()},
                {ability("linkRange"), abilityInt("maxLinksPerTower"), abilityInt("maxResonanceLevel")},
                {abilityInt("level1RequiredLinks"), abilityInt("level2RequiredLinks"), abilityInt("level3RequiredLinks")},
                {ability("focusLevel1AttackSpeedBonus"),
                        ability("focusLevel2AttackSpeedBonus"),
                        ability("focusLevel3AttackSpeedBonus")},
                {ability("focusLevel2DamageBonus"),
                        ability("focusLevel3DamageBonus"),
                        ability("waveLevel1AttackSpeedBonus")},
                {ability("focusStrikeDamageRatio"),
                        abilityInt("focusStrikeEveryAttacks"),
                        abilityInt("wavePulseEveryAttacks")},
                {ability("waveLevel2SplashDamageRatio"),
                        ability("waveLevel3SplashDamageRatio"),
                        ability("waveLevel2SplashRadius")},
                {ability("waveLevel3SplashRadius"), ability("wavePulseRadius"), ability("wavePulseDamageRatio")},
                {abilityTicks("frostLevel1SlowTicks"),
                        abilityTicks("frostLevel2SlowTicks"),
                        abilityTicks("frostLevel3SlowTicks")},
                {ability("frostLevel1SlowMagnitude"),
                        ability("frostLevel2SlowMagnitude"),
                        ability("frostLevel3SlowMagnitude")},
                {ability("frostLevel1AttackSpeedReductionMagnitude"),
                        ability("frostLevel2AttackSpeedReductionMagnitude"),
                        ability("frostLevel3AttackSpeedReductionMagnitude")},
                {ability("frostAuraRange"),
                        ability("frostLevel2AuraDamageVsSlowedBonus"),
                        ability("frostLevel3AuraDamageVsSlowedBonus")},
                {abilityInt("frostPulseEveryAttacks"), ability("frostPulseRadius"), ability("frostPulseDamageRatio")},
                {ability("frostPulseSlowMagnitude"),
                        ability("frostPulseAttackSpeedReductionMagnitude"),
                        abilityTicks("frostPulseSlowTicks")},
                {ability("bloomAuraRange"),
                        ability("bloomLevel2AuraAttackSpeedBonus"),
                        ability("bloomLevel3AuraAttackSpeedBonus")},
                {ability("bloomLevel1DamageReduction"),
                        ability("bloomLevel2DamageReduction"),
                        ability("bloomLevel3DamageReduction")},
                {abilityInt("bloomProtectEveryAttacks"), ability("bloomProtectRadius"), ability("bloomProtectHealRatio")},
                {ability("bloomProtectDamageReduction"), abilityTicks("bloomProtectTicks"), pulseCharge},
                {augmentSnapshot().has(FRIEND) ? 1 : 0,
                        augmentSnapshot().has(REMOTE) ? 1 : 0,
                        (int) selected(REMOTE, "requiredLinks", 3)},
                {selected(REMOTE, "linkRange", 3),
                        selected(REMOTE, "maxHealthBonus", .5),
                        selected(REMOTE, "damageBonus", .5)},
                {(int) selected(HARMONY, "everyAttacks", 3),
                        selected(HARMONY, "radius", 3),
                        selected(HARMONY, "damageRatio", 2)},
                {(int) selected(HARMONY, "maxTargets", 12),
                        (int) selected(CYCLE, "intervalTicks", 120),
                        (int) selected(CYCLE, "maxTowers", 5)}
        };
    }

    private double selected(String card, String key, double fallback) {
        return augmentSnapshot().has(card) ? augmentSnapshot().parameter(card, key, fallback) : 0;
    }

    private static double power(double base, double ratio) {
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.RESONANCE_POWER, () -> base * ratio, base, ratio)
                : base * ratio;
    }

    private double ability(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    private int abilityInt(String key) {
        return TowerBalanceRuntime.abilityInt(type().id(), key);
    }

    private int abilityTicks(String key) {
        return TowerBalanceRuntime.abilityTicks(type().id(), key);
    }
}
