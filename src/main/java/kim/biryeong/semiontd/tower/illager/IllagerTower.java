package kim.biryeong.semiontd.tower.illager;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.raid.Raid;

public class IllagerTower extends EntityBackedTower {
    private static final String OMEN = "job_illager_towers_s";
    public static final String NEXT_TARGET = "job_illager_towers_g2";
    private static final TowerDataKey<Boolean> OMEN_USED = TowerDataKey.of(raidSource("omen_used"), Boolean.class);
    private static final Identifier RAID_DAMAGE_SOURCE = raidSource("damage");
    private static final Identifier RAID_ATTACK_SPEED_SOURCE = raidSource("attack_speed");
    private static final Identifier RAID_DAMAGE_REDUCTION_SOURCE = raidSource("damage_reduction");

    private final IllagerTargetPolicy targetPolicy;

    public IllagerTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        this(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition, IllagerTargetPolicy.DEFAULT);
    }

    public IllagerTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition,
            IllagerTargetPolicy targetPolicy
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
        this.targetPolicy = targetPolicy == null ? IllagerTargetPolicy.DEFAULT : targetPolicy;
    }

    @Override
    protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) {
        if (!IllagerTowers.isCaptainTower(type())) {
            return;
        }
        var patterns = entity.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
        entity.setItemSlot(EquipmentSlot.HEAD, Raid.getOminousBannerInstance(patterns));
    }

    @Override
    public Optional<SemionMonsterEntity> selectAttackTarget(SemionTowerEntity towerEntity, List<SemionMonsterEntity> candidates) {
        Optional<SemionMonsterEntity> forced = selectForcedAttackTarget(towerEntity, candidates);
        if (forced.isPresent()) {
            return forced;
        }
        if (CombatRuntime.enabled() && targetPolicy != IllagerTargetPolicy.DEFAULT) {
            Policy policy = switch (targetPolicy) {
                case LOW_HEALTH -> Policy.WEAKEST;
                case HIGH_HEALTH -> Policy.STRONGEST;
                case INCOME -> Policy.PRIORITY;
                default -> throw new IllegalStateException("No custom policy");
            };
            var valid = candidates.stream().filter(this::validRuntimeMonster)
                    .filter(t -> targetPolicy != IllagerTargetPolicy.INCOME || t.runtimeMonster().ownerPlayer().isPresent()).toList();
            return CombatRuntime.targets().select(policy, towerEntity, valid, () -> chooseTarget(candidates));
        }
        return chooseTarget(candidates);
    }

    private Optional<SemionMonsterEntity> chooseTarget(List<SemionMonsterEntity> candidates) {
        return switch (targetPolicy) {
            case LOW_HEALTH -> candidates.stream()
                    .filter(this::validRuntimeMonster)
                    .min(Comparator.comparingDouble(monster -> monster.runtimeMonster().health()));
            case HIGH_HEALTH -> candidates.stream()
                    .filter(this::validRuntimeMonster)
                    .max(Comparator.comparingDouble(monster -> monster.runtimeMonster().maxHealth()));
            case INCOME -> candidates.stream()
                    .filter(this::validRuntimeMonster)
                    .filter(monster -> monster.runtimeMonster().ownerPlayer().isPresent())
                    .max(Comparator.comparingDouble(monster -> monster.runtimeMonster().targetPriorityScore()));
            case DEFAULT -> Optional.empty();
        };
    }

    @Override
    public boolean supportsForcedAttackTargeting() {
        return true;
    }

    @Override
    public Optional<SemionMonsterEntity> selectForcedAttackTarget(SemionTowerEntity towerEntity, List<SemionMonsterEntity> candidates) {
        return forcedMarkedTarget(candidates);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        // With Omen, resolve marks per victim at the shared outgoing boundary, including splash.
        return augmentSnapshot().has(OMEN) ? damageAmount : damageAmount * targetDamageMultiplier(target);
    }

    @Override
    public double modifyOutgoingDamage(SemionTowerEntity source, SemionMonsterEntity target, double damageAmount) {
        return augmentSnapshot().has(OMEN) ? damageAmount * targetDamageMultiplier(target) : damageAmount;
    }

    private double targetDamageMultiplier(SemionMonsterEntity target) {
        Monster monster = target == null ? null : target.runtimeMonster();
        boolean raidActive = IllagerRaidStates.active(ownerPlayer());
        var mark = IllagerMarks.activeMark(monster, ownerPlayer());
        boolean owned = monster != null && monster.ownerPlayer().isPresent();
        double marked = mark.map(IllagerMark::damageTakenBonus).orElse(0.0);
        double raidMarked = mark.isPresent() && raidActive ? ability("raidMarkedDamageBonus") : 0;
        double income = owned ? ability("incomeDamageBonus") : 0;
        double raidIncome = owned && raidActive ? ability("raidIncomeDamageBonus") : 0;
        double omen = IllagerMarks.omenBonus(monster, ownerPlayer());
        return CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.ILLAGER_MULTIPLIER,
                () -> Math.max(0, 1 + marked + raidMarked + income + raidIncome + omen),
                marked, raidMarked, income, raidIncome, omen)
                : Math.max(0, 1 + marked + raidMarked + income + raidIncome + omen);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int round) {
        super.onWaveStarted(lane, round);
        setData(OMEN_USED, false);
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attemptedDamage,
                                 double outgoingDamage, double dealtDamage, boolean killed) {
        super.onAttackResolved(source, target, attemptedDamage, outgoingDamage, dealtDamage, killed);
        if (!kim.biryeong.semiontd.augment.AugmentCombat.allowsTriggers()
                || !augmentSnapshot().has(OMEN) || dealtDamage <= 0 || getDataOrDefault(OMEN_USED, false)) {return;}
        setData(OMEN_USED, true);
        if (target == null || killed || !target.isAlive()) {return;}
        int ticks = (int) augmentSnapshot().parameter(OMEN, "markDurationTicks", 80);
        IllagerMarks.applyOmen(target.runtimeMonster(), ownerPlayer(),
                augmentSnapshot().parameter(OMEN, "markDamageBonus", .20), ticks);
        target.applyTimedEffect(TimedEffectType.MONSTER_MARKED, 1, ticks);
    }

    @Override
    public void tick(PlayerLane lane) {
        refreshRaidTimedEffects(lane);
        super.tick(lane);
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        applyMark(target);
        applySplash(towerEntity, target, damageAmount);
    }

    @Override
    public List<String> runtimeDetailLines() {
        var state = IllagerRaidStates.get(ownerPlayer()).orElse(null);
        if (state == null || state.grandRaidThreshold() <= 0) {return super.runtimeDetailLines();}
        return List.of("대습격 추가 게이지 " + state.extraGauge() + "/" + state.grandRaidThreshold());
    }

    protected void applyMark(SemionMonsterEntity target) {
        Monster monster = target == null ? null : target.runtimeMonster();
        if (monster == null) {
            return;
        }
        int duration = abilityTicks("markDurationTicks");
        double damageBonus = ability("markDamageTakenBonus");
        double forceTargetRadius = ability("forceTargetRadius");
        if (IllagerRaidStates.active(ownerPlayer())) {
            duration += abilityTicks("raidMarkDurationBonusTicks");
            double base = damageBonus;
            double raid = ability("raidMarkDamageTakenBonus");
            double policy = raidTargetPolicyMarkBonus();
            damageBonus = CombatRuntime.enabled() ? CombatRuntime.decide(CombatRule.ILLAGER_MARK,
                    () -> base + raid + policy, base, raid, policy) : base + raid + policy;
            forceTargetRadius += ability("raidForceTargetRadiusBonus");
        }
        if (duration <= 0 || damageBonus <= 0) {
            return;
        }
        IllagerMarks.apply(
                monster,
                ownerPlayer(),
                damageBonus,
                duration,
                position(),
                forceTargetRadius
        );
        target.applyTimedEffect(TimedEffectType.MONSTER_MARKED, 1.0, duration);
    }

    protected void applySplash(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (towerEntity == null || target == null) {
            return;
        }
        double splashRadius = ability("splashRadius");
        double splashRatio = ability("splashDamageRatio");
        if (IllagerRaidStates.active(ownerPlayer())) {
            splashRadius += ability("raidSplashRadiusBonus");
            splashRatio += ability("raidSplashDamageRatioBonus");
        }
        if (splashRadius <= 0 || splashRatio <= 0) {
            return;
        }

        double finalSplashRatio = splashRatio;
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "splash"), towerEntity, target, splashRadius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyBasicAttackSplash(this, towerEntity, request, entity -> scaled(damageAmount, finalSplashRatio), true);
    }

    boolean omenUsed() {return getDataOrDefault(OMEN_USED, false);}

    /** Export the resolved balance, charge and shared ownership at wave start. */
    public double[][] combatProfile(int player, boolean raidOwner) {
        var raid = IllagerRaidStates.get(ownerPlayer()).orElseThrow();
        if (omenUsed() || raid.pendingVolleys() > 0) throw new IllegalStateException("Expected wave start");
        int policy = switch (targetPolicy) {
            case DEFAULT -> 0;
            case LOW_HEALTH -> 1;
            case HIGH_HEALTH -> 2;
            case INCOME -> 3;
        };
        return new double[][] {
                {player, policy, isTemporaryCopy() ? 1 : 0},
                {position().x(), position().y(), position().z()},
                {IllagerRaidStates.gaugeMax(),
                        IllagerRaidStates.abilityInt("waveKillGauge", 3),
                        IllagerRaidStates.abilityInt("incomeKillGauge", 8)},
                {IllagerRaidStates.abilityInt("illagerTowerDeathGauge", 20),
                        IllagerRaidStates.abilityInt("markedKillBonusGauge", 7),
                        IllagerRaidStates.abilityInt("timedEffectDurationTicks", 40)},
                {IllagerRaidStates.ability("damagePercentPerTower", .06),
                        IllagerRaidStates.ability("damageBonusCap", .6),
                        IllagerRaidStates.ability("attackSpeedPercentPerTower", .02)},
                {IllagerRaidStates.ability("attackSpeedBonusCap", .2),
                        ability("raidDamageReduction"),
                        ability("incomeDamageBonus")},
                {ability("raidIncomeDamageBonus"), ability("raidMarkedDamageBonus"), ability("markDamageTakenBonus")},
                {abilityTicks("markDurationTicks"),
                        ability("forceTargetRadius"),
                        abilityTicks("raidMarkDurationBonusTicks")},
                {ability("raidMarkDamageTakenBonus"),
                        ability("raidForceTargetRadiusBonus"),
                        ability("raidLowHealthMarkDamageTakenBonus")},
                {ability("raidHighHealthMarkDamageTakenBonus"), ability("splashDamageRatio"), ability("splashRadius")},
                {ability("raidSplashDamageRatioBonus"),
                        ability("raidSplashRadiusBonus"),
                        augmentSnapshot().has(OMEN) ? 1 : 0},
                {(int) selected(OMEN, "markDurationTicks", 80),
                        selected(OMEN, "markDamageBonus", .2),
                        augmentSnapshot().has(IllagerRaidStates.AMBUSH) ? 1 : 0},
                {selected(IllagerRaidStates.AMBUSH, "attackSpeedBonus", .3),
                        (int) selected(IllagerRaidStates.AMBUSH, "durationTicks", 160),
                        selected(NEXT_TARGET, "radius", 3)},
                {(int) selected(NEXT_TARGET, "targetCount", 3),
                        selected(NEXT_TARGET, "damageRatio", 1.5),
                        (int) selected(IllagerRaidStates.GRAND_RAID, "gaugePerVolley", 50)},
                {selected(IllagerRaidStates.GRAND_RAID, "damageRatio", 3), raid.gauge(), raid.extraGauge()},
                {raid.roundStartTowerCount(), health(), raidOwner ? 1 : 0}
        };
    }

    private double selected(String card, String key, double fallback) {
        return augmentSnapshot().has(card) ? augmentSnapshot().parameter(card, key, fallback) : 0;
    }

    static double scaled(double amount, double ratio) {
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.ILLAGER_POWER, () -> amount * ratio, amount, ratio)
                : amount * ratio;
    }

    protected double ability(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    protected int abilityTicks(String key) {
        return TowerBalanceRuntime.abilityTicks(type().id(), key);
    }

    private void refreshRaidTimedEffects(PlayerLane lane) {
        if (lane == null || lane.arenaWorld() == null || health() <= 0.0 || !IllagerRaidStates.active(ownerPlayer()) || entityId().isEmpty()) {
            return;
        }
        if (!(lane.arenaWorld().getEntity(entityId().getAsInt()) instanceof SemionTowerEntity towerEntity)) {
            return;
        }

        int ticks = Math.max(1, TowerBalanceRuntime.abilityTicks(IllagerRaidStates.RAID_CONFIG_ID, "timedEffectDurationTicks", 40));
        refreshTimedEffect(towerEntity, TimedEffectType.TOWER_DAMAGE_BONUS, RAID_DAMAGE_SOURCE, IllagerRaidStates.damageBonus(ownerPlayer()), ticks);
        refreshTimedEffect(towerEntity, TimedEffectType.TOWER_ATTACK_SPEED_BONUS, RAID_ATTACK_SPEED_SOURCE, IllagerRaidStates.attackSpeedBonus(ownerPlayer()), ticks);
        refreshTimedEffect(towerEntity, TimedEffectType.TOWER_DAMAGE_REDUCTION, RAID_DAMAGE_REDUCTION_SOURCE, ability("raidDamageReduction"), ticks);
    }

    private void refreshTimedEffect(
            SemionTowerEntity towerEntity,
            TimedEffectType type,
            Identifier sourceId,
            double magnitude,
            int ticks
    ) {
        if (magnitude > 0.0) {
            towerEntity.refreshTimedEffect(type, sourceId, magnitude, ticks);
        }
    }

    private double raidTargetPolicyMarkBonus() {
        return switch (targetPolicy) {
            case LOW_HEALTH -> ability("raidLowHealthMarkDamageTakenBonus");
            case HIGH_HEALTH -> ability("raidHighHealthMarkDamageTakenBonus");
            case DEFAULT, INCOME -> 0.0;
        };
    }

    private Optional<SemionMonsterEntity> forcedMarkedTarget(List<SemionMonsterEntity> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        var marked = candidates.stream()
                .filter(this::validRuntimeMonster)
                .filter(monster -> IllagerMarks.activeMark(monster.runtimeMonster(), ownerPlayer())
                        .map(mark -> mark.forcesTargetFor(position()))
                        .orElse(false)).toList();
        var priority = Comparator.comparingDouble((SemionMonsterEntity t) -> t.runtimeMonster().targetPriorityScore());
        return CombatRuntime.enabled()
                ? CombatRuntime.targets().select(Policy.PRIORITY, null, marked, () -> marked.stream().max(priority))
                : marked.stream().max(priority);
    }

    private boolean validRuntimeMonster(SemionMonsterEntity monster) {
        return monster != null && monster.runtimeMonster() != null;
    }

    private static Identifier raidSource(String path) {
        return Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "illager_raid/" + path);
    }
}
