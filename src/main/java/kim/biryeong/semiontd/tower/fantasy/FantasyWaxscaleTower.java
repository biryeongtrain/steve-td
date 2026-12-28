package kim.biryeong.semiontd.tower.fantasy;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;

/** 하나만 놓을 수 있는 밀랍비늘. 여명 생산만큼 체력이 늘고, 여명에는 맞을수록 단단해지고, 황혼에는 적을 굳힙니다. */
public final class FantasyWaxscaleTower extends FantasyTower {
    /** 여러 밀랍비늘이 함께 때려도 적 하나에 최대 중첩까지만 쌓이도록 출처를 나눠 씁니다. */
    private static final Identifier WAX = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_wax_slow");

    private int hardenStacks;

    public FantasyWaxscaleTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyWaxscaleTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        hardenStacks = 0;
        super.onWaveStarted(lane, currentRound);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        hardenStacks = 0;
        super.resetForRound(lane);
    }

    @Override
    protected double waveHealthBonus() {
        return super.waveHealthBonus() + waveDawn() * ability("healthPerDawn");
    }

    @Override
    protected double waveDamageReduction() {
        return Math.min(1.0, super.waveDamageReduction() + hardenStacks * ability("dawnHarden"));
    }

    /** 여명에 쓰러지면 그때의 최대 체력을 물려줍니다. */
    @Override
    protected double healthLegacy() {
        return wavePeriod().dawnActive() ? currentMaxHealth() * ability("dawnLegacyHealthRatio") : super.healthLegacy();
    }

    /** 맞은 뒤에 쌓이므로 첫 공격은 그대로 받습니다. */
    @Override
    public void onDamaged(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount,
            double previousHealth, double currentHealth) {
        super.onDamaged(towerEntity, damageSource, damageAmount, previousHealth, currentHealth);
        if (wavePeriod().dawnActive() && damageAmount > 0.0 && damageSource != null
                && damageSource.getEntity() instanceof SemionMonsterEntity) {
            hardenStacks = Math.min((int) ability("dawnHardenMaxStacks"), hardenStacks + 1);
        }
    }

    @Override
    public void onAttackResolved(SemionTowerEntity towerEntity, SemionMonsterEntity target, double attemptedDamage,
            double resolvedOutgoingDamage, double dealtDamage, boolean killedTarget) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        double radius = ability("duskSlowRadius");
        if (!wavePeriod().duskActive() || radius <= 0.0 || towerEntity == null || target == null) {
            return;
        }
        SemionTdApi.areaEffects().applyToMonsters(new MonsterAreaEffectRequest(AreaEffectIds.tower(this, "dusk_wax"),
                towerEntity, target.position(), radius, null, null, AreaVfxSpec.onTrigger(AreaVfxStyles.DEBUFF)), monster -> {
            slow(monster, TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION);
            slow(monster, TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION);
            return AreaEffectOutcome.APPLIED;
        });
    }

    /** 한 중첩을 더하고 모든 중첩의 시간을 새로 잽니다. */
    private void slow(SemionMonsterEntity monster, TimedEffectType type) {
        double step = ability("duskSlow");
        double magnitude = Math.min(step * ability("duskSlowMaxStacks"), monster.timedEffectMagnitude(type, WAX) + step);
        monster.refreshTimedEffect(type, WAX, magnitude, (int) ability("duskSlowTicks"));
    }

    @Override
    public List<String> runtimeDetailLines() {
        List<String> lines = super.runtimeDetailLines();
        if (hardenStacks > 0) {
            lines.add("굳은 밀랍 " + hardenStacks + " / " + (int) ability("dawnHardenMaxStacks"));
        }
        return lines;
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }
}
