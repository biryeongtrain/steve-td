package kim.biryeong.semiontd.tower.fantasy;

import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.damagesource.DamageSource;

/** 웨이브 시작 때 시기와 생산 타워 수를 고정하고, 라운드가 끝나면 효과를 걷어 냅니다. */
public class FantasyTower extends ProductionTower {
    private FantasyPeriod wavePeriod = FantasyPeriod.NONE;
    private int waveProducers;

    public FantasyTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        super.onWaveStarted(lane, currentRound);
        FantasyStates.Production production = FantasyStates.production(ownerPlayer(), lane);
        // 자기가 생산하는 쪽의 타워 수로 성장합니다. 무색 요정은 생산하지 않아 고정 수치만 받습니다.
        int producers = 0;
        if (FantasyBalance.dawnProduction(type().id()) > 0) {
            producers = production.dawnTowers();
        } else if (FantasyBalance.duskProduction(type().id()) > 0) {
            producers = production.duskTowers();
        }
        applyWaveEffects(lane, FantasyStates.state(ownerPlayer()).period(), producers);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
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
        return super.builderCurrentMaxHealth() * wavePeriod.maxHealthMultiplier();
    }

    @Override
    public double permanentFlatDamageBonus() {
        return super.permanentFlatDamageBonus() + waveDamageBonus();
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        return super.modifyAttackDamage(towerEntity, target, damageAmount) * wavePeriod.damageMultiplier();
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        return super.modifyIncomingDamage(towerEntity, damageSource, damageAmount) * (1.0 - waveDamageReduction());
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
        double splash = resolvedOutgoingDamage * waveSplashRatio();
        double radius = FantasyBalance.splashRadius(type().id());
        if (towerEntity == null || target == null || splash <= 0.0 || radius <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, "dusk_splash"),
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

    private double waveHealthBonus() {
        return wavePeriod.dawnActive() ? FantasyBalance.healthBonus(type().id(), waveProducers) : 0.0;
    }

    private double waveDamageBonus() {
        return wavePeriod.duskActive() ? FantasyBalance.damageBonus(type().id(), waveProducers) : 0.0;
    }

    private double waveDamageReduction() {
        return wavePeriod.dawnActive() ? FantasyBalance.damageReduction(type().id(), waveProducers) : 0.0;
    }

    private double waveSplashRatio() {
        return wavePeriod.duskActive() ? FantasyBalance.splashRatio(type().id(), waveProducers) : 0.0;
    }

    @Override
    public List<String> runtimeDetailLines() {
        FantasyStates.State state = FantasyStates.state(ownerPlayer());
        FantasyStates.Production production = FantasyStates.production(ownerPlayer(), attachedLane());
        List<String> lines = new ArrayList<>();
        lines.add("시기 " + state.period().markup());
        lines.add("생산 <yellow>여명 " + production.dawn() + "</yellow> / <light_purple>황혼 "
                + production.dusk() + "</light_purple>");
        lines.add("암흑기 수치 " + state.darkness() + " / " + FantasyBalance.darkThreshold());
        if (waveDamageReduction() > 0.0) {
            lines.add("받는 피해 감소 " + percentInteger(waveDamageReduction()));
        }
        if (waveSplashRatio() > 0.0) {
            lines.add("주변 피해 " + percentInteger(waveSplashRatio()));
        }
        return lines;
    }
}
