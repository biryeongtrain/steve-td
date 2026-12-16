package kim.biryeong.semiontd.tower.villager;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.DeathGrowth;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.TargetBatch.Policy;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.summon.SummonRole;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.world.phys.Vec3;

public class AntiTankerCatTower extends EntityBackedTower implements DeathGrowth.Listener {
    private double killStackDamage;

    public AntiTankerCatTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public AntiTankerCatTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public Optional<SemionMonsterEntity> selectAttackTarget(
            SemionTowerEntity towerEntity,
            List<SemionMonsterEntity> candidates
    ) {
        if (candidates == null) {
            return Optional.empty();
        }
        if (CombatRuntime.enabled()) {
            return CombatRuntime.targets().select(Policy.STRONGEST, towerEntity,
                    candidates.stream().filter(t -> t != null && t.isAlive()).toList(), () -> strongest(candidates));
        }
        return strongest(candidates);
    }

    private Optional<SemionMonsterEntity> strongest(List<SemionMonsterEntity> candidates) {
        return candidates.stream()
                .filter(candidate -> candidate != null && candidate.isAlive())
                .max(Comparator.comparingDouble(candidate -> {
                    Monster monster = candidate.runtimeMonster();
                    return monster == null ? candidate.getMaxHealth() : monster.maxHealth();
                }));
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        Monster monster = target == null ? null : target.runtimeMonster();
        double bonus = monster == null || monster.senderTeam().isEmpty() ? 0
                : value(monster.summonRoles().contains(SummonRole.TANK) ? "tankBonus" : "nonWaveBonus");
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.VILLAGE_CAT, () -> (damageAmount + killStackDamage) * (1 + bonus),
                        damageAmount, killStackDamage, bonus)
                : (damageAmount + killStackDamage) * (1 + bonus);
    }

    @Override
    public void onKill(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
    }

    @Override
    public DeathGrowth.Stack deathStack() {
        if (getClass() != AntiTankerCatTower.class) return null;
        return new DeathGrowth.Stack(position(), type().range(), false, killStackDamage, stackDamageStep(), stackDamageCap());
    }

    @Override
    public boolean acceptsDeathAt(Vec3 position) {
        return isWithinDeathStackRange(position);
    }

    @Override
    public void applyDeathStack(PlayerLane lane, Monster monster, double next) {
        killStackDamage = next;
    }

    @Override
    public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
        if (isWithinDeathStackRange(deathPosition)) {
            incrementDeathStack();
        }
    }

    @Override
    public void onNearbyTowerDeath(PlayerLane lane, Tower destroyedTower) {
        if (destroyedTower != null && isWithinDeathStackRange(destroyedTower.position())) {
            incrementDeathStack();
        }
    }

    @Override
    public java.util.List<String> runtimeDetailLines() {
        return java.util.List.of(killStackLine(killStackDamage, stackDamageStep(), stackDamageCap()));
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (previousTower instanceof AntiTankerCatTower catTower) {
            this.killStackDamage = Math.min(stackDamageCap(), catTower.killStackDamage);
        }
    }

    private double stackDamageStep() {
        return value("stackDamage");
    }

    private double stackDamageCap() {
        return value("stackDamageCap");
    }

    private String killStackLine(double damage, double step, double cap) {
        int stacks = step <= 0.0 ? 0 : (int) Math.round(damage / step);
        int maxStacks = step <= 0.0 ? 0 : (int) Math.round(cap / step);
        return "사망 스택 " + stacks + "/" + maxStacks + " (공격력 +" + oneDecimal(damage) + ")";
    }

    private void incrementDeathStack() {
        killStackDamage = Math.min(stackDamageCap(), killStackDamage + stackDamageStep());
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }
}
