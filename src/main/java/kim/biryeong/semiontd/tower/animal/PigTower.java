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
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.world.damagesource.DamageSource;

public class PigTower extends AnimalStackTower {
    public PigTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public PigTower(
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
    protected double builderCurrentMaxHealth() {
        double value = applyTraitMaxHealth(maxHealth() + powerStacks() * value("healthPerStack"));
        return value * animalHealthMultiplier();
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        return super.modifyAttackDamage(towerEntity, target,
                CombatRuntime.stackDamage(damageAmount, powerStacks(), value("damagePerStack"), 0));
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount) {
        double aura = auraValue(AnimalTowers.T4_PIG_LEADER_TOWER, "leaderDamageReductionBonus");
        double full = !is(AnimalTowers.T1_PIG_TOWER) && atMaxStacks() ? value("damageReduction") : 0;
        if (!CombatRuntime.enabled()) return damageAmount * (1.0 - Math.min(.95, Math.max(0.0, aura + full)));
        return CombatRuntime.decide(CombatRule.PACK_MITIGATION,
                () -> damageAmount * (1.0 - Math.min(.95, Math.max(0.0, aura + full))), damageAmount, aura, full);
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>(super.runtimeDetailLines());
        lines.add("무리 효과 체력 +" + oneDecimal(powerStacks() * value("healthPerStack"))
                + ", 공격력 +" + oneDecimal(powerStacks() * value("damagePerStack")));
        if (!is(AnimalTowers.T1_PIG_TOWER) && atMaxStacks()) {
            lines.add("최대 무리 효과 받는 피해 -" + percent(value("damageReduction")));
        }
        if (isT3OrLeader() && atMaxStacks()) {
            lines.add("최대 무리 효과 스플래시 활성");
        }
        if (hasLeaderAura()) {
            lines.add("우두머리 효과 최대 체력 +" + percent(leaderValue("leaderMaxHealthBonus"))
                    + ", 받는 피해 -" + percent(leaderValue("leaderDamageReductionBonus")) + "p");
        }
        return lines;
    }

    @Override
    public void onAttack(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount, boolean killedTarget) {
        if (isT3OrLeader() && atMaxStacks()) {
            splash(towerEntity, target, damageAmount);
        }
    }

    @Override
    protected void onStacksChanged(PlayerLane lane, int previousStacks, int currentStacks) {
        double healthDelta = (currentStacks - previousStacks) * value("healthPerStack");
        if (healthDelta > 0.0) {
            syncHealth(health() + healthDelta);
        } else if (healthDelta < 0.0) {
            syncHealth(health());
        }
        if (previousStacks != currentStacks) {
            onStateChanged(lane);
        }
    }

    @Override
    protected void onLeaderAuraChanged(PlayerLane lane, boolean previousActive, boolean currentActive) {
        double baseMaxHealth = applyTraitMaxHealth(maxHealth() + powerStacks() * value("healthPerStack"));
        double previousMaxHealth = baseMaxHealth * (previousActive ? 1.0 + leaderValue("leaderMaxHealthBonus") : 1.0);
        double currentMaxHealth = baseMaxHealth * (currentActive ? 1.0 + leaderValue("leaderMaxHealthBonus") : 1.0);
        if (currentMaxHealth > previousMaxHealth) {
            syncHealth(health() + currentMaxHealth - previousMaxHealth);
        } else {
            syncHealth(health());
        }
    }

    @Override
    protected boolean isStackFamily(Tower tower) {
        return tower instanceof PigTower other && other.advanced() == advanced();
    }

    @Override
    protected int maxStacks() {
        return TowerBalanceRuntime.abilityInt(type().id(), "maxStacks");
    }

    @Override
    protected TowerType leaderBaseType() {
        return variant(AnimalTowers.T3_PIG_TOWER);
    }

    @Override
    protected TowerType leaderType() {
        return variant(AnimalTowers.T4_PIG_LEADER_TOWER);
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
        return is(AnimalTowers.T3_PIG_TOWER) || isLeader();
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }
}
