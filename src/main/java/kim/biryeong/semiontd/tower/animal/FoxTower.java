package kim.biryeong.semiontd.tower.animal;

import kim.biryeong.semiontd.combat.DeathGrowth;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.world.phys.Vec3;

public class FoxTower extends AnimalStackTower implements DeathGrowth.Listener {
    private double killBonusDamage;

    public FoxTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FoxTower(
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
    public Optional<SemionMonsterEntity> selectAttackTarget(SemionTowerEntity towerEntity, List<SemionMonsterEntity> candidates) {
        if (towerEntity == null || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        double attackRangeSqr = towerEntity.attackRange() * towerEntity.attackRange();
        double threshold = effectiveExecuteThreshold();
        if (CombatRuntime.enabled()) {
            return CombatRuntime.targets().select(Policy.FOX, towerEntity, candidates, threshold,
                    target -> towerEntity.distanceToSqr(target) <= attackRangeSqr ? 1 : 0, null,
                    () -> chooseFox(towerEntity, candidates, attackRangeSqr, threshold));
        }
        return chooseFox(towerEntity, candidates, attackRangeSqr, threshold);
    }

    private Optional<SemionMonsterEntity> chooseFox(SemionTowerEntity towerEntity, List<SemionMonsterEntity> candidates,
                                                     double attackRangeSqr, double threshold) {
        List<FoxTargetCandidate> foxCandidates = candidates.stream()
                .map(candidate -> new FoxTargetCandidate(
                        candidate,
                        candidate.getHealth(),
                        candidate.getMaxHealth(),
                        towerEntity.distanceToSqr(candidate),
                        towerEntity.distanceToSqr(candidate) <= attackRangeSqr
                ))
                .toList();
        return FoxTargetingPolicy.select(foxCandidates, threshold)
                .map(FoxTargetCandidate::monster);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double adjustedDamage = damageAmount + killBonusDamage;
        if (target == null || target.getMaxHealth() <= 0.0F || target.getHealth() / target.getMaxHealth() > effectiveExecuteThreshold()) {
            return super.modifyAttackDamage(towerEntity, target, adjustedDamage);
        }
        if (CombatRuntime.enabled()) {
            double base = value("executeDamageBonusRatio");
            double stacks = powerStacks();
            double perStack = value("executeDamageBonusPerStack");
            double aura = auraValue(AnimalTowers.T4_FOX_LEADER_TOWER, "leaderExecuteDamageBonus");
            double boosted = CombatRuntime.decide(CombatRule.FOX_EXECUTE,
                    () -> adjustedDamage * (1.0 + Math.max(0.0, base + stacks * perStack + aura)),
                    target.getMaxHealth(), target.getHealth(), effectiveExecuteThreshold(), damageAmount,
                    killBonusDamage, base, stacks, perStack, aura);
            return super.modifyAttackDamage(towerEntity, target, boosted);
        }
        double bonusRatio = value("executeDamageBonusRatio") + powerStacks() * value("executeDamageBonusPerStack");
        bonusRatio += auraValue(AnimalTowers.T4_FOX_LEADER_TOWER, "leaderExecuteDamageBonus");
        return super.modifyAttackDamage(towerEntity, target, adjustedDamage * (1.0 + Math.max(0.0, bonusRatio)));
    }

    @Override
    public DeathGrowth.Stack deathStack() {
        if (getClass() != FoxTower.class) return null;
        return new DeathGrowth.Stack(position(), type().range(), true, killBonusDamage, killBonusDamageStep(), killBonusDamageCap());
    }

    @Override
    public boolean acceptsDeathAt(Vec3 position) {
        return isWithinDeathStackRange(position);
    }

    @Override
    public void applyDeathStack(PlayerLane lane, Monster monster, double next) {
        killBonusDamage = next;
    }

    @Override
    public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
        if (monster == null || !isWithinDeathStackRange(deathPosition)) {
            return;
        }
        killBonusDamage = CombatRuntime.cappedStack(killBonusDamage, killBonusDamageStep(), killBonusDamageCap());
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>(super.runtimeDetailLines());
        if (advanced()) {
            lines.add("무리 효과 · 약한 적에게 주는 피해 +" + percent(powerStacks() * value("executeDamageBonusPerStack"))
                    + " · 현재 발동 기준 " + percent(effectiveExecuteThreshold()));
        }
        double step = killBonusDamageStep();
        int stacks = step <= 0.0 ? 0 : (int) Math.round(killBonusDamage / step);
        int maxStacks = step <= 0.0 ? 0 : (int) Math.round(killBonusDamageCap() / step);
        lines.add("사망 보너스 " + stacks + "/" + maxStacks + " (공격력 +" + oneDecimal(killBonusDamage) + ")");
        if (hasLeaderAura()) {
            lines.add("우두머리 효과 처형 기준 +" + percent(leaderValue("leaderExecuteThresholdBonus"))
                    + "p, 처형 추가 피해 +" + percent(leaderValue("leaderExecuteDamageBonus")) + "p");
        }
        return lines;
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (previousTower instanceof FoxTower foxTower) {
            killBonusDamage = Math.min(killBonusDamageCap(), foxTower.killBonusDamage);
        }
    }

    @Override
    protected boolean isStackFamily(Tower tower) {
        return tower instanceof FoxTower other && other.advanced() == advanced();
    }

    @Override
    protected int maxStacks() {
        return TowerBalanceRuntime.abilityInt(type().id(), "maxStacks");
    }

    @Override
    protected TowerType leaderBaseType() {
        return variant(AnimalTowers.T3_FOX_TOWER);
    }

    @Override
    protected TowerType leaderType() {
        return variant(AnimalTowers.T4_FOX_LEADER_TOWER);
    }

    private double effectiveExecuteThreshold() {
        double threshold = FoxTargetingPolicy.effectiveThreshold(
                value("executeHealthThreshold"),
                currentStacks(),
                value("executeThresholdPerStack"),
                value("maxExecuteHealthThreshold")
        );
        double bonus = auraValue(AnimalTowers.T4_FOX_LEADER_TOWER, "leaderExecuteThresholdBonus");
        return bonus <= 0.0 ? threshold : Math.min(leaderValue("leaderExecuteThresholdCap"), threshold + bonus);
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }

    private double killBonusDamageStep() {
        return value("killBonusDamage");
    }

    private double killBonusDamageCap() {
        return value("killBonusDamageCap");
    }

    private record FoxTargetCandidate(
            SemionMonsterEntity monster,
            double currentHealth,
            double maxHealth,
            double distanceSqr,
            boolean inAttackRange
    ) implements FoxTargetingPolicy.Candidate {
    }
}
