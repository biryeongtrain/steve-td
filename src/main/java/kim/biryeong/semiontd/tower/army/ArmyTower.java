package kim.biryeong.semiontd.tower.army;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaEffectRequest;
import kim.biryeong.semiontd.api.area.TowerAreaTargetMode;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.entity.visual.TowerEquipmentVisual;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Runtime tower for the 군대 family.
 *
 * <p>Service is accumulated rather than derived from {@code currentRound - placedRound}, because the
 * 조교 and 초소장 change how fast it accrues. It is carried across upgrades in
 * {@link #copyRuntimeStateFrom(Tower)} so buying a higher tier never resets a tower's rank — tier is
 * bought with minerals, rank is earned with time, and the two must not leak into each other.
 */
public class ArmyTower extends ProductionTower {
    /** Single source key so the summed command bonus stays capped in one place. */
    private static final Identifier COMMAND_SOURCE =
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "army_command");

    private int service;
    private int pendingServiceGain;
    private boolean dischargePending;
    private boolean dischargeCompleted;
    private ArmyRank appliedRank;
    private long lastCommandTick = Long.MIN_VALUE;
    private boolean commanded;
    private int promotionKills;
    private boolean promotedThisRound;
    private int veteranAttacks;
    private boolean ignoreRankPenalty;
    private ArmyStates.Retirement retirement;
    private transient ArmorStand equipmentVisual;

    /**
     * Kept so {@link #sellRefundAmount()} can still see the lane.
     *
     * <p>That override receives no arguments, and the discharge payout depends on which 보급관 are
     * currently standing on the lane, so the reference has to be captured while ticking.
     */
    private PlayerLane currentLane;

    public ArmyTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public ArmyTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    /** Controls 385–396 capture service, the command clock and per-owner effects at wave start. */
    public double[][] combatProfile(int owner) {
        var cards = augmentSnapshot();
        String id = type().id();
        int kind = 1 + ArmyTowers.all().stream().map(TowerType::id).toList().indexOf(id);
        if (kind == 0) throw new IllegalArgumentException("Unknown Army tower " + id);
        boolean veteran = cards.has("job_army_g1");
        // Match tick() even when subtracting the initial Long.MIN_VALUE timestamp overflows.
        long elapsed = attachedLane().arenaWorld().getGameTime() - lastCommandTick;
        long nextScan = elapsed < 0 ? -1 : Math.max(0, ArmyBalance.COMMAND_SCAN_INTERVAL_TICKS - elapsed);
        return new double[][]{
                {owner, kind, ranks() ? 1 : 0},
                {service, health(), isTemporaryCopy() ? 1 : 0},
                {ArmyBalance.corporalService(), ArmyBalance.sergeantService(), ArmyBalance.staffSergeantService()},
                {ArmyBalance.corporalAttackMultiplier(), ArmyBalance.sergeantAttackMultiplier(),
                        ArmyBalance.staffSergeantAttackMultiplier()},
                {ArmyBalance.corporalDamageBuff(), ArmyBalance.sergeantDamageBuff(), ArmyBalance.staffSergeantDamageBuff()},
                {ArmyBalance.staffSergeantAttackSpeedBuff(), ArmyBalance.commandRadius(), ArmyBalance.maxCommandBonus()},
                {ArmyBalance.COMMAND_SCAN_INTERVAL_TICKS, nextScan, ArmyStates.medalBonus(ownerPlayer())},
                {ArmyBalance.serviceRateBonus(id), ArmyBalance.serviceRateRadius(id), ArmyBalance.damageReduction(id)},
                {ArmyBalance.splashDamageRatio(id), ArmyBalance.splashRadius(id), ArmyBalance.dischargeService()},
                {ArmyBalance.medalValueBonus(id), ArmyBalance.dischargeRefundBonus(id), ArmyBalance.dischargeRefundRatio()},
                {cards.has("job_army_s") ? (int) cards.parameter("job_army_s", "killsRequired", 3) : 0,
                        veteran ? (int) cards.parameter("job_army_g1", "attacksRequired", 3) : 0,
                        veteran ? cards.parameter("job_army_g1", "damageRatio", 1.5) : 0},
                {ArmyStates.canGrantTicket(this) ? 1 : 0, position().x(), position().z()}
        };
    }

    int promotionKills() {
        return promotionKills;
    }

    boolean promotedThisRound() {
        return promotedThisRound;
    }

    int veteranAttacks() {
        return veteranAttacks;
    }

    int pendingServiceGain() {
        return pendingServiceGain;
    }

    public int service() {
        return service;
    }

    public ArmyRank rank() {
        return ArmyRank.of(service);
    }

    /** Whether this tower's damage is scaled by rank. Only the 전투 line is. */
    public boolean ranks() {
        return !isTemporaryCopy() && ArmyTowers.ranks(type());
    }

    @Override
    public boolean receivesTraitEffects() {
        return !isTemporaryCopy() && super.receivesTraitEffects();
    }

    @Override
    public void refreshType(TowerType type, PlayerLane lane) {
        if (!isTemporaryCopy()) super.refreshType(type, lane);
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        super.copyRuntimeStateFrom(previousTower);
        if (previousTower instanceof ArmyTower army) {
            service = army.service;
            pendingServiceGain = army.pendingServiceGain;
            dischargePending = army.dischargePending;
            dischargeCompleted = army.dischargeCompleted;
            appliedRank = army.appliedRank;
            promotionKills = army.promotionKills;
            promotedThisRound = army.promotedThisRound;
            veteranAttacks = army.veteranAttacks;
        }
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        super.onPlaced(lane);
        currentLane = lane;
    }

    @Override
    protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) {
        super.configureEntityAfterSpawn(entity, lane);
        currentLane = lane;
        appliedRank = null;
        applyAppearance(entity);
    }

    @Override
    public void onRemoved(PlayerLane lane) {
        if (ranks() && service >= ArmyBalance.dischargeService() && !dischargeCompleted) {
            retirement = new ArmyStates.Retirement(type(), originalPosition(), currentMaxHealth(),
                    attackDamageBeforeRankPenalty(entity(lane).orElse(null), null));
        }
        TowerEquipmentVisual.remove(equipmentVisual);
        equipmentVisual = null;
        super.onRemoved(lane);
    }

    private Optional<SemionTowerEntity> entity(PlayerLane lane) {
        if (lane == null || lane.arenaWorld() == null || entityId().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(lane.arenaWorld().getEntity(entityId().getAsInt()))
                .filter(SemionTowerEntity.class::isInstance)
                .map(SemionTowerEntity.class::cast);
    }

    // ------------------------------------------------------------------ service

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        super.onWaveStarted(lane, currentRound);
        currentLane = lane;
        promotionKills = 0;
        promotedThisRound = false;
        veteranAttacks = 0;
        if (!ranks()) {
            return;
        }
        pendingServiceGain = serviceGainThisWave(lane);
    }

    /** Applies the wave-start snapshot after the round, even if this lane or tower fell in combat. */
    public void completeServiceWave(PlayerLane lane) {
        int gain = pendingServiceGain;
        pendingServiceGain = 0;
        if (!ranks()) {
            return;
        }
        ArmyRank before = rank();
        service = CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.ARMY_SERVICE, () -> Math.max(0, service + gain), service, gain)
                : Math.max(0, service + gain);
        dischargePending = service >= ArmyBalance.dischargeService();
        if (rank() != before && !isDestroyed(lane)) {
            entity(lane).ifPresent(this::applyAppearance);
            onStateChanged(lane);
            playRankVfx(lane, AreaVfxStyles.BUFF, "promotion");
        }
    }

    public boolean promoteOneRank(PlayerLane lane) {
        if (!ranks() || rank() == ArmyRank.STAFF_SERGEANT) return false;
        service = ArmyRank.values()[rank().ordinal() + 1].requiredService();
        entity(lane).ifPresent(this::applyAppearance);
        onStateChanged(lane);
        playRankVfx(lane, AreaVfxStyles.BUFF, "special_promotion");
        return true;
    }

    @Override
    public void onKill(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        super.onKill(towerEntity, target, damageAmount);
        if (target == null || target.runtimeMonster() == null
                || target.runtimeMonster().origin() != MonsterOrigin.NATURAL_WAVE) return;
        recordPromotionKill(currentLane);
    }

    void recordPromotionKill(PlayerLane lane) {
        if (!AugmentCombat.allowsTriggers() || !ranks() || promotedThisRound
                || !augmentSnapshot().has("job_army_s")) return;
        promotionKills++;
        if (promotionKills >= (int) augmentSnapshot().parameter("job_army_s", "killsRequired", 3)) {
            promotedThisRound = true;
            promoteOneRank(lane);
        }
    }

    /**
     * How much service this tower accrues this wave.
     *
     * <p>One by default, shifted by every support tower whose radius covers this one. 조교 pushes it
     * up, 초소장 pushes it down, and a lane holding both cancels out — which is intended, since the
     * two are the same dial turned in opposite directions.
     *
     * <p>Floored at zero rather than one: a player who commits hard to 초소장 should be able to hold
     * a roster in place, and the medal economy already punishes never rotating.
     */
    private int serviceGainThisWave(PlayerLane lane) {
        double gain = 1.0;
        if (lane == null) {
            return (int) Math.round(gain);
        }
        for (Tower tower : lane.towers()) {
            if (tower == this || !ownerPlayer().equals(tower.ownerPlayer())) {
                continue;
            }
            double bonus = ArmyBalance.serviceRateBonus(tower.type().id());
            if (bonus == 0.0) {
                continue;
            }
            double radius = ArmyBalance.serviceRateRadius(tower.type().id());
            if (radius > 0.0 && withinRadius(tower, radius)) {
                gain += bonus;
            }
        }
        double total = gain;
        if (!CombatRuntime.enabled()) return (int) Math.round(Math.max(0.0, total));
        return (int) CombatRuntime.decide(CombatRule.ARMY_GAIN, () -> Math.round(Math.max(0.0, total)), total);
    }

    private boolean withinRadius(Tower other, double radius) {
        GridPosition here = position();
        GridPosition there = other.position();
        if (here == null || there == null) {
            return false;
        }
        double dx = here.x() - there.x();
        double dz = here.z() - there.z();
        if (!CombatRuntime.enabled()) return dx * dx + dz * dz <= radius * radius;
        return CombatRuntime.decide(CombatRule.ARMY_WITHIN, () -> dx * dx + dz * dz <= radius * radius ? 1 : 0,
                dx, dz, radius) != 0;
    }

    // ------------------------------------------------------------------ rank scaling

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double damage = super.modifyAttackDamage(towerEntity, target, damageAmount);
        if (isTemporaryCopy()) return damage;
        double rank = ranks() && !ignoreRankPenalty ? rank().attackMultiplier() : 1.0;
        double medals = ArmyStates.medalBonus(ownerPlayer());
        if (!CombatRuntime.enabled()) return damage * rank * (1.0 + medals);
        return CombatRuntime.decide(CombatRule.ARMY_DAMAGE, () -> damage * rank * (1.0 + medals),
                damage, rank, medals);
    }

    double attackDamageBeforeRankPenalty(SemionTowerEntity source, SemionMonsterEntity target) {
        ignoreRankPenalty = true;
        try {
            return source == null
                    ? modifyAttackDamage(null, target, type().damage() + permanentFlatDamageBonus())
                    : source.attackDamageAmount(target);
        } finally {
            ignoreRankPenalty = false;
        }
    }

    @Override
    public double adjustAttackRange(double baseRange) {
        return ranks() && rank().attackMultiplier() <= 0.0 ? 0.0 : super.adjustAttackRange(baseRange);
    }

    /**
     * The guard route sheds part of every hit.
     *
     * <p>Routed through {@code modifyIncomingDamage} rather than a timed effect because it is an
     * always-on property, matching how the ocean and 람쥐썬더 families apply their own reductions.
     */
    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        double damage = super.modifyIncomingDamage(towerEntity, damageSource, damageAmount);
        double reduction = ArmyBalance.damageReduction(type().id());
        if (reduction <= 0.0) return damage;
        if (!CombatRuntime.enabled()) return damage * (1.0 - reduction);
        return CombatRuntime.decide(CombatRule.ARMY_GUARD, () -> damage * (1.0 - reduction), damage, reduction);
    }

    // ------------------------------------------------------------------ command

    @Override
    public void tick(PlayerLane lane) {
        super.tick(lane);
        if (lane == null || lane.arenaWorld() == null) {
            return;
        }
        currentLane = lane;
        equipmentVisual = TowerEquipmentVisual.sync(equipmentVisual, entity(lane).orElse(null));
        long now = lane.arenaWorld().getGameTime();
        if (now - lastCommandTick < ArmyBalance.COMMAND_SCAN_INTERVAL_TICKS) {
            return;
        }
        lastCommandTick = now;
        refreshCommand(lane);
    }

    /**
     * Pulls the command bonus this tower is receiving from nearby seniors.
     *
     * <p>Written as a pull rather than a push so the cap has exactly one place to live. Sourced
     * timed effects sum across sources, so letting every senior write its own entry would make
     * {@link ArmyBalance#MAX_COMMAND_BONUS} unenforceable without bookkeeping here anyway.
     *
     * <p>Only strictly higher ranks count. Two 병장 standing together buff nobody, which is what
     * forces a mixed roster instead of a wall of top-rank towers.
     */
    private void refreshCommand(PlayerLane lane) {
        if (!ranks()) {
            return;
        }
        ArmyRank myRank = rank();
        double radius = ArmyBalance.commandRadius();
        double damageBonus = 0.0;
        double speedBonus = 0.0;

        for (Tower tower : lane.towers()) {
            if (tower == this || !ownerPlayer().equals(tower.ownerPlayer())) {
                continue;
            }
            if (!(tower instanceof ArmyTower senior) || !senior.ranks()) {
                continue;
            }
            ArmyRank seniorRank = senior.rank();
            if (!seniorRank.isSuperiorTo(myRank) || !withinRadius(tower, radius)) {
                continue;
            }
            damageBonus += seniorRank.damageBuff();
            speedBonus += seniorRank.attackSpeedBuff();
        }

        double cap = ArmyBalance.maxCommandBonus();
        double damage = Math.min(damageBonus, cap);
        double speed = Math.min(speedBonus, cap);
        int duration = ArmyBalance.COMMAND_SCAN_INTERVAL_TICKS * 3;

        entity(lane).ifPresent(entity -> {
            entity.refreshTimedEffect(TimedEffectType.TOWER_DAMAGE_BONUS, COMMAND_SOURCE, damage, duration);
            entity.refreshTimedEffect(TimedEffectType.TOWER_ATTACK_SPEED_BONUS, COMMAND_SOURCE, speed, duration);
        });

        // Without this the pyramid is invisible: a player could not tell whether a junior was
        // actually inside a senior's radius without opening the tower dialog.
        boolean nowCommanded = damage > 0.0;
        if (nowCommanded != commanded) {
            commanded = nowCommanded;
            if (nowCommanded) {
                playRankVfx(lane, AreaVfxStyles.BUFF, "command");
            }
        }
    }

    // ------------------------------------------------------------------ artillery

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
        if (AugmentCombat.allowsTriggers() && ranks() && towerEntity != null && target != null
                && dealtDamage > 0.0 && augmentSnapshot().has("job_army_g1") && currentLane != null) {
            for (Tower tower : List.copyOf(currentLane.towers())) {
                if (tower instanceof ArmyTower senior && senior.acceptVeteranAttack(this, currentLane)) {
                    senior.fireVeteranShot(target, currentLane);
                }
            }
        }
        if (towerEntity == null || target == null || !ArmyTowers.isArtillery(type())) {
            return;
        }
        double ratio = ArmyBalance.splashDamageRatio(type().id());
        double radius = ArmyBalance.splashRadius(type().id());
        if (ratio <= 0.0 || radius <= 0.0 || resolvedOutgoingDamage <= 0.0) {
            return;
        }
        double splash = CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.ARMY_POWER, () -> resolvedOutgoingDamage * ratio, resolvedOutgoingDamage, ratio)
                : resolvedOutgoingDamage * ratio;
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, "barrage"),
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

    boolean acceptVeteranAttack(ArmyTower junior, PlayerLane lane) {
        if (!AugmentCombat.allowsTriggers() || !ranks() || rank() != ArmyRank.STAFF_SERGEANT
                || junior == this || junior == null || !junior.ranks()
                || !rank().isSuperiorTo(junior.rank()) || !type().id().equals(junior.type().id())
                || !ownerPlayer().equals(junior.ownerPlayer()) || isDestroyed(lane)
                || !withinRadius(junior, ArmyBalance.commandRadius())
                || !augmentSnapshot().has("job_army_g1")) return false;
        int required = (int) augmentSnapshot().parameter("job_army_g1", "attacksRequired", 3);
        int next = veteranAttacks + 1;
        veteranAttacks = CombatRuntime.enabled()
                ? (int) CombatRuntime.decide(CombatRule.ARMY_CYCLE, () -> next < required ? next : 0, veteranAttacks, required)
                : next < required ? next : 0;
        return veteranAttacks == 0;
    }

    private void fireVeteranShot(SemionMonsterEntity target, PlayerLane lane) {
        SemionTowerEntity source = entity(lane).orElse(null);
        if (source == null || !source.isAlive() || target == null || !target.isAlive()) return;
        double damage = attackDamageBeforeRankPenalty(source, target)
                * augmentSnapshot().parameter("job_army_g1", "damageRatio", 1.5);
        AugmentCombat.runWithoutTriggers(() -> {
            DamageResult result = damageBasicAttackTargetResult(source, target, damage, primaryDamageType());
            if (result.killed()) onKill(source, target, result.dealtDamage());
        });
        TowerVfxService.showSecondaryAttack(source, target);
    }

    // ------------------------------------------------------------------ discharge

    /**
     * Discharge pays more than a sale and leaves a medal behind.
     *
     * <p>Kept under the purchase price on purpose: a refund above cost would turn the rotation into
     * a mineral printer. The permanent medal is the real reward, and it is capped so a player cannot
     * farm the cycle forever.
     */
    @Override
    public long sellRefundAmount() {
        if (!ranks() || service < ArmyBalance.dischargeService()) {
            return super.sellRefundAmount();
        }
        double ratio = dischargeRefundRatio(ArmyBalance.dischargeRefundRatio(), supportBonus(currentLane, true));
        return Math.max(super.sellRefundAmount(), Math.round(paidMineralCost() * ratio));
    }

    static double dischargeRefundRatio(double baseRatio, double supportBonus) {
        if (!CombatRuntime.enabled()) return refundRatio(baseRatio, supportBonus);
        return CombatRuntime.decide(CombatRule.ARMY_REFUND, () -> refundRatio(baseRatio, supportBonus),
                baseRatio, supportBonus);
    }

    private static double refundRatio(double baseRatio, double supportBonus) {
        double base = Math.max(0.0, Math.min(1.0, baseRatio));
        return base + (1.0 - base) * Math.max(0.0, Math.min(1.0, supportBonus));
    }

    @Override
    public void onSold(PlayerLane lane) {
        super.onSold(lane);
        completeDischarge(lane);
    }

    /** The only reward path for both an automatic discharge and a normal sale. */
    public boolean completeDischarge(PlayerLane lane) {
        if (dischargeCompleted || !ranks() || service < ArmyBalance.dischargeService()) {
            return false;
        }
        dischargeCompleted = true;
        ArmyStates.recordRetirement(this, retirement != null ? retirement
                : new ArmyStates.Retirement(type(), originalPosition(), currentMaxHealth(),
                        attackDamageBeforeRankPenalty(entity(lane).orElse(null), null)));
        ArmyStates.awardMedal(ownerPlayer(), 1.0 + supportBonus(lane, false));
        return true;
    }

    /** Aggregate of every 보급관 bonus currently on the lane. */
    private double supportBonus(PlayerLane lane, boolean refund) {
        if (lane == null) {
            return 0.0;
        }
        double total = 0.0;
        for (Tower tower : lane.towers()) {
            if (!ownerPlayer().equals(tower.ownerPlayer())) {
                continue;
            }
            if (tower.isDestroyed(lane)) {
                continue;
            }
            total += refund
                    ? ArmyBalance.dischargeRefundBonus(tower.type().id())
                    : ArmyBalance.medalValueBonus(tower.type().id());
        }
        return total;
    }

    public boolean dischargePending() {
        return dischargePending;
    }

    // ------------------------------------------------------------------ appearance

    /** Keeps the rank name and the shared armor-stand equipment overlay in sync. */
    private void applyAppearance(SemionTowerEntity entity) {
        if (entity == null) {
            return;
        }
        applyEquipment(entity);
        if (ranks()) {
            ArmyRank current = rank();
            if (current != appliedRank) {
                appliedRank = current;
                entity.setCustomName(Component.literal(type().displayName() + " [" + rankTitle(current) + "]"));
                entity.setCustomNameVisible(true);
            }
        }
        equipmentVisual = TowerEquipmentVisual.sync(equipmentVisual, entity);
    }

    private void applyEquipment(SemionTowerEntity entity) {
        entity.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        entity.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        entity.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);

        String id = type().id();
        if (id.equals(ArmyTowers.CLERK.id())
                || id.equals(ArmyTowers.DRILL_SERGEANT.id())
                || id.equals(ArmyTowers.QUARTERMASTER.id())) {
            entity.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COMPASS));
            return;
        }
        if (!ArmyTowers.ranks(type())) {
            entity.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            entity.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            return;
        }
        entity.setItemSlot(EquipmentSlot.HEAD, new ItemStack(switch (rank()) {
            case PRIVATE -> Items.LEATHER_HELMET;
            case CORPORAL -> Items.CHAINMAIL_HELMET;
            case SERGEANT -> Items.IRON_HELMET;
            case STAFF_SERGEANT -> Items.DIAMOND_HELMET;
        }));
        entity.setItemSlot(EquipmentSlot.MAINHAND,
                new ItemStack(ArmyTowers.isArtillery(type()) ? Items.TNT : Items.CROSSBOW));
    }

    /** Rank title on this tower's ladder: 병사 / 부사관 / 장교. */
    public String rankTitle(ArmyRank rank) {
        return ArmyTowers.trackOf(type()).titleOf(rank);
    }

    /**
     * A coloured burst when something changes rank state.
     *
     * <p>Deliberately reuses the shared builtin styles rather than a bespoke family VFX: the point
     * is only that promotion, command and discharge are visible at all, and the palette already
     * differs per style, so 승진(BUFF, green) and 전역(PULSE) read differently without new art.
     */
    private boolean playRankVfx(PlayerLane lane, net.minecraft.resources.Identifier style, String tag) {
        SemionTowerEntity source = entity(lane).orElse(null);
        if (source == null || !source.isAlive()) {
            return false;
        }
        SemionTdApi.areaEffects().applyToTowers(
                TowerAreaEffectRequest.aroundTower(
                        AreaEffectIds.tower(this, tag),
                        source,
                        Math.max(1.0, ArmyBalance.commandRadius() * 0.5),
                        TowerAreaTargetMode.REGISTERED,
                        AreaVfxSpec.onTrigger(style)
                ).withFilter(target -> target.tower() == this),
                target -> AreaEffectOutcome.APPLIED);
        return true;
    }

    public boolean showDebugVfx(PlayerLane lane, DebugVfx kind) {
        if (kind == null || isDestroyed(lane) || (kind == DebugVfx.BARRAGE && !ArmyTowers.isArtillery(type()))) {
            return false;
        }
        return playRankVfx(lane, kind.style(), kind.name().toLowerCase(java.util.Locale.ROOT));
    }

    public enum DebugVfx {
        PROMOTION(AreaVfxStyles.BUFF),
        COMMAND(AreaVfxStyles.BUFF),
        BARRAGE(AreaVfxStyles.SPLASH),
        DISCHARGE(AreaVfxStyles.PULSE);

        private final Identifier style;

        DebugVfx(Identifier style) {
            this.style = style;
        }

        private Identifier style() {
            return style;
        }
    }


    // ------------------------------------------------------------------ dialog

    @Override
    public List<String> runtimeDetailLines() {
        ArrayList<String> lines = new ArrayList<>();
        if (isTemporaryCopy()) {
            lines.add("예비군 · 라운드 종료까지 참전 · 계급 오라와 전역 보상 없음");
            return lines;
        }
        if (!ranks()) {
            lines.add("계급 없음 · 짬의 영향을 받지 않습니다");
            addSupportLines(lines);
            return lines;
        }

        ArmyRank current = rank();
        lines.add("계급 " + rankTitle(current) + " (짬 " + service + ")");
        lines.add("공격력 " + percentInteger(current.attackMultiplier()) + " · 후임 버프 +"
                + percentInteger(current.damageBuff()));

        int untilPromotion = ArmyRank.wavesUntilPromotion(service);
        int untilDischarge = ArmyRank.wavesUntilDischarge(service);
        if (untilDischarge <= ArmyBalance.dischargeNoticeWaves()) {
            lines.add("<red>전역까지 " + untilDischarge + "웨이브</red>");
        } else if (untilPromotion > 0) {
            lines.add("다음 진급까지 " + untilPromotion + "웨이브 · 전역까지 " + untilDischarge + "웨이브");
        } else {
            lines.add("전역까지 " + untilDischarge + "웨이브");
        }

        double medal = ArmyStates.medalBonus(ownerPlayer());
        if (medal > 0.0) {
            lines.add("훈장 " + ArmyStates.medalCount(ownerPlayer()) + "개 · 공격력 +" + percentInteger(medal));
        }
        return lines;
    }

    private void addSupportLines(ArrayList<String> lines) {
        double bonus = ArmyBalance.serviceRateBonus(type().id());
        if (bonus != 0.0) {
            String sign = bonus > 0 ? "+" : "";
            lines.add("주변 아군 짬 " + sign + Math.round(bonus) + "/웨이브");
        }
    }
}
