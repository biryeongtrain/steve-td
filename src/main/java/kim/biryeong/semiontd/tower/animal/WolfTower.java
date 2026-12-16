package kim.biryeong.semiontd.tower.animal;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;

public class WolfTower extends AnimalStackTower {
    public WolfTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public WolfTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double amount = CombatRuntime.stackDamage(damageAmount, powerStacks(), value("damagePerStack"),
                isT3OrLeader() && atMaxStacks() ? value("maxStackDamageBonus") : 0);
        return super.modifyAttackDamage(towerEntity, target, amount);
    }

    @Override
    public int adjustAttackInterval(int baseIntervalTicks) {
        int stacks = currentStacks();
        double step = value("intervalReductionPerStack");
        int full = !is(AnimalTowers.T1_WOLF_TOWER) && atMaxStacks() ? ticks("maxStackExtraIntervalReduction") : 0;
        int interval = CombatRuntime.enabled() ? (int) CombatRuntime.decide(CombatRule.PACK_INTERVAL,
                () -> baseIntervalTicks - (int) Math.round(stacks * step) - full,
                baseIntervalTicks, stacks, step, full) : baseIntervalTicks - (int) Math.round(stacks * step) - full;
        return super.adjustAttackInterval(interval);
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>(super.runtimeDetailLines());
        lines.add("무리 효과 공격력 +" + oneDecimal(powerStacks() * value("damagePerStack"))
                + ", 공격 간격 -" + Math.round(currentStacks() * value("intervalReductionPerStack")) + "틱");
        if (!is(AnimalTowers.T1_WOLF_TOWER) && atMaxStacks()) {
            lines.add("최대 무리 효과 공격 간격 추가 -" + ticks("maxStackExtraIntervalReduction") + "틱");
        }
        if (isT3OrLeader() && atMaxStacks()) {
            lines.add("최대 무리 효과 공격력 추가 +" + oneDecimal(value("maxStackDamageBonus")));
        }
        if (hasLeaderAura()) {
            lines.add("우두머리 효과 공격 간격 -" + Math.round(leaderValue("leaderAttackIntervalReductionTicks"))
                    + "틱, 기존 스플래시 +" + percent(leaderValue("leaderSplashDamageRatioBonus")) + "p");
        }
        return lines;
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        if (is(AnimalTowers.T2_WOLF_DPS_TOWER) || isT3OrLeader()) {
            splash(towerEntity, target, damageAmount);
        }
    }

    @Override
    protected boolean isStackFamily(Tower tower) {
        return tower instanceof WolfTower other && other.advanced() == advanced();
    }

    @Override
    protected int maxStacks() {
        return TowerBalanceRuntime.abilityInt(type().id(), "maxStacks");
    }

    @Override
    protected TowerType leaderBaseType() {
        return variant(AnimalTowers.T3_WOLF_DPS_TOWER);
    }

    @Override
    protected TowerType leaderType() {
        return variant(AnimalTowers.T4_WOLF_LEADER_TOWER);
    }

    private void splash(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        if (towerEntity == null || target == null) {
            return;
        }
        double radius = value("splashRadius");
        MonsterAreaEffectRequest request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "splash"), towerEntity, target, radius,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyBasicAttackSplash(this, towerEntity, request,
                monster -> damageAmount * (value("splashDamageRatio")
                        + auraValue(AnimalTowers.T4_WOLF_LEADER_TOWER, "leaderSplashDamageRatioBonus")), true);
    }

    private boolean is(TowerType towerType) {
        return type().id().equals(variant(towerType).id());
    }

    private boolean isT3OrLeader() {
        return is(AnimalTowers.T3_WOLF_DPS_TOWER) || isLeader();
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    private int ticks(String key) {
        return TowerBalanceRuntime.abilityTicks(type().id(), key);
    }
}
