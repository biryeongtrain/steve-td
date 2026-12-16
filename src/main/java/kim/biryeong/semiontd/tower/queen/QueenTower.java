package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.entity.visual.TowerEquipmentVisual;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;

public final class QueenTower extends ProductionTower {
    private final QueenBalance.Rules rules;
    private transient PlayerLane lane;
    private boolean waveActive;
    private boolean accelerationActive;
    private int rangePulseTicks;
    private transient ArmorStand equipmentVisual;

    public QueenTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
                      GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
        rules = QueenBalance.rules(type);
    }

    @Override public boolean canBeSold() {return false;}
    @Override public boolean supportsForcedAttackTargeting() {return true;}

    @Override
    public double effectBaseMaxHealth() {
        double roundHealth = type().maxHealth()
                + Math.max(0, currentRound() - 1) * rules.queenMaxHealthPerRound();
        return roundHealth * (1.0 + QueenStates.state(ownerPlayer()).pokerHealthBonus());
    }

    @Override
    protected void refreshMaxHealthAfterTypeChange(PlayerLane lane) {
        this.lane = lane;
        refreshRoundHealth(false);
    }

    @Override
    public Optional<SemionMonsterEntity> selectForcedAttackTarget(SemionTowerEntity source, List<SemionMonsterEntity> candidates) {
        List<SemionMonsterEntity> valid = candidates.stream()
                .filter(target -> target.runtimeMonster() != null)
                .toList();
        if (CombatRuntime.enabled()) {
            return CombatRuntime.targets().select(Policy.QUEEN, source, valid, 0,
                    target -> QueenGiantRunner.hasRequiredVisualShrink(target.runtimeMonster(), rules) ? 0 : 1,
                    target -> target.runtimeMonster().permanentStatScale(), () -> chooseGiant(valid));
        }
        return chooseGiant(valid);
    }

    private Optional<SemionMonsterEntity> chooseGiant(List<SemionMonsterEntity> valid) {
        return valid.stream()
                .filter(target -> !QueenGiantRunner.hasRequiredVisualShrink(target.runtimeMonster(), rules))
                .min(Comparator.comparingDouble(target -> target.runtimeMonster().permanentStatScale()))
                .or(() -> valid.stream()
                        .max(Comparator.comparingDouble(target -> target.runtimeMonster().maxHealth())));
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        this.lane = lane;
        super.onPlaced(lane);
        syncEquipmentVisual();
        showAccelerationRange(lane);
        rangePulseTicks = rules.rangeVfxIntervalTicks();
    }

    @Override
    protected void configureEntityAfterSpawn(SemionTowerEntity entity, PlayerLane lane) {
        ItemStack chestplate = new ItemStack(Items.LEATHER_CHESTPLATE);
        chestplate.set(DataComponents.DYED_COLOR, new DyedItemColor(0xB02E26));
        entity.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        entity.setItemSlot(EquipmentSlot.CHEST, chestplate);
        entity.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        entity.setCustomName(Component.literal(type().displayName()));
        entity.setCustomNameVisible(true);
    }

    @Override
    public void onStateChanged(PlayerLane lane) {
        super.onStateChanged(lane);
        syncEquipmentVisual();
    }

    @Override
    public void onRemoved(PlayerLane lane) {
        TowerEquipmentVisual.remove(equipmentVisual);
        equipmentVisual = null;
        super.onRemoved(lane);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        if (rules == QueenBalance.Rules.ADV && (waveActive || isTemporaryCopy())) return;
        this.lane = lane;
        waveActive = true;
        if (rules == QueenBalance.Rules.ADV) QueenPoker.snapshotLow(lane, ownerPlayer(), currentRound);
        else QueenPoker.snapshot(lane, ownerPlayer());
        refreshRoundHealth(true);
        showAccelerationRange(lane);
        rangePulseTicks = rules.rangeVfxIntervalTicks();
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        waveActive = false;
        accelerationActive = false;
        QueenStates.state(ownerPlayer()).endRunner();
        super.resetForRound(lane);
    }

    @Override
    public void tick(PlayerLane lane) {
        this.lane = lane;
        super.tick(lane);
        syncEquipmentVisual();
        if (waveActive && !isDestroyed(lane) && --rangePulseTicks <= 0) {
            showAccelerationRange(lane);
            rangePulseTicks = rules.rangeVfxIntervalTicks();
        }
        QueenStates.PlayerState state = QueenStates.state(ownerPlayer());
        if (state.runnerActive()) {
            state.runner().tick(this, lane, state);
        }
        accelerationActive = false;
        if (!waveActive || isDestroyed(lane) || !hasActiveEnemies(state, lane)) return;
        long now = lane.arenaWorld().getGameTime();
        double radiusSqr = rules.giantAccelerationRadius() * rules.giantAccelerationRadius();
        accelerationActive = lane.towers().stream().filter(QueenCardTower.class::isInstance)
                .map(QueenCardTower.class::cast).filter(card -> card.ownerPlayer().equals(ownerPlayer()))
                .anyMatch(card -> card.recentlyActive(now) && distanceSqr(card) <= radiusSqr);
        state.addCharge(accelerationActive ? 2.0 : 1.0);
        if (state.ready() && !state.runnerActive() && QueenGiantRunner.dispatch(this, lane, state)) {
            state.consumeCharge();
        }
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        QueenShrink.apply(target, rules.queenShrinkPoints(), rules);
    }

    @Override
    public List<String> runtimeDetailLines() {
        QueenStates.PlayerState state = QueenStates.state(ownerPlayer());
        int required = rules.giantChargeTicks();
        int current = Math.min(required, (int) Math.floor(state.charge()));
        return List.of(
                "축소 위력: " + oneDecimal(rules.queenShrinkPoints())
                        + "점 (점당 " + percentInteger(1.0 - rules.shrinkFactorPerPoint()) + " 감소)",
                (rules == QueenBalance.Rules.ADV ? "작은 패 체력 누적 +" : "족보 체력 누적: +") + percentInteger(state.pokerHealthBonus())
                        + " / +" + percentInteger(rules.queenPokerHealthBonusCap()),
                "공격력 하한: 원본의 " + percentInteger(rules.minimumStatScale()),
                "체력 감소: 처형선까지 별도 적용 · 공속 감소 최대 70%",
                "외형 하한: 원본의 " + percentInteger(rules.minimumVisualScale()),
                "처형 조건: 원본보다 외형 "
                        + percentInteger(rules.giantExecutionVisualShrink())
                        + " 이상 축소 + 현재 체력 " + oneDecimal(state.executionHealth()) + " 이하",
                "처형선 성장: 최소 " + oneDecimal(rules.giantInitialExecutionHealth()
                        * rules.giantExecutionGrowthRatio()) + " · 최대 현재 수치의 "
                        + percentInteger(rules.giantGrowthTargetCapMultiplier()
                        * rules.giantExecutionGrowthRatio()),
                "저놈의 목을 쳐라!: " + current + "/" + required,
                "남은 충전: " + oneDecimal(Math.max(0.0, required - state.charge()) / 20.0) + "초",
                "가속: " + (accelerationActive ? "활성 (2배)" : "비활성")
        );
    }

    Optional<SemionTowerEntity> entity() {
        if (lane == null || entityId().isEmpty()) return Optional.empty();
        return Optional.ofNullable(lane.arenaWorld().getEntity(entityId().getAsInt()))
                .filter(SemionTowerEntity.class::isInstance).map(SemionTowerEntity.class::cast);
    }

    private double distanceSqr(QueenCardTower card) {
        double dx = card.position().x() - position().x();
        double dy = card.position().y() - position().y();
        double dz = card.position().z() - position().z();
        return dx * dx + dy * dy + dz * dz;
    }

    private boolean hasActiveEnemies(QueenStates.PlayerState state, PlayerLane ownLane) {
        if (!deployedAtFinalDefense() || state.laneGroup() == null) {
            return ownLane.activeMonsters().stream().anyMatch(monster -> monster.isAlive());
        }
        return state.laneGroup().lanes().stream()
                .flatMap(teamLane -> teamLane.activeMonsters().stream())
                .anyMatch(monster -> monster.isAlive());
    }

    private void showAccelerationRange(PlayerLane lane) {
        if (lane == null || lane.arenaWorld() == null) return;
        entity().ifPresent(source -> TowerVfxService.showAreaEffect(
                source,
                AreaEffectIds.tower(this, "giant_charge_range"),
                AreaVfxStyles.BUFF,
                source.position().add(0.0, 0.08, 0.0),
                rules.giantAccelerationRadius(),
                List.of(), 0, 0, 0
        ));
    }

    private void syncEquipmentVisual() {
        equipmentVisual = TowerEquipmentVisual.sync(equipmentVisual, entity().orElse(null));
    }

    private void refreshRoundHealth(boolean healIncrease) {
        entity().ifPresentOrElse(
                entity -> entity.refreshMaxHealthEffects(healIncrease),
                () -> syncMaxHealth(effectBaseMaxHealth(), healIncrease)
        );
    }
}
