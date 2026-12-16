package kim.biryeong.semiontd.tower.villager;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.combat.DeathGrowth;
import java.util.UUID;
import java.util.Set;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.world.phys.Vec3;

public class LaneClearCatTower extends EntityBackedTower implements DeathGrowth.Listener {
    private double killStackDamage;

    public LaneClearCatTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public LaneClearCatTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        Monster monster = target == null ? null : target.runtimeMonster();
        double bonus = monster != null && monster.senderTeam().isEmpty() ? value("waveBonus") : 0;
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.VILLAGE_CAT, () -> (damageAmount + killStackDamage) * (1 + bonus),
                        damageAmount, killStackDamage, bonus)
                : (damageAmount + killStackDamage) * (1 + bonus);
    }

    @Override
    public void onKill(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        boolean chain = augmentSnapshot().has("job_villager_towers_g2")
                && kim.biryeong.semiontd.augment.AugmentCombat.allowsTriggers();
        explode(towerEntity, target, damageAmount, 0, new java.util.HashSet<>(), chain);
    }

    @Override
    public DeathGrowth.Stack deathStack() {
        if (getClass() != LaneClearCatTower.class) return null;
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
        double step = stackDamageStep();
        int stacks = step <= 0.0 ? 0 : (int) Math.round(killStackDamage / step);
        int maxStacks = step <= 0.0 ? 0 : (int) Math.round(stackDamageCap() / step);
        return java.util.List.of("사망 스택 " + stacks + "/" + maxStacks + " (공격력 +" + oneDecimal(killStackDamage) + ")");
    }

    @Override
    protected void copyRuntimeStateFrom(Tower previousTower) {
        if (previousTower instanceof LaneClearCatTower catTower) {
            this.killStackDamage = Math.min(stackDamageCap(), catTower.killStackDamage);
        }
    }

    private void explode(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount,
                         int depth, Set<UUID> exploded, boolean chain) {
        if (towerEntity == null || target == null || !exploded.add(target.getUUID())) {
            return;
        }
        double radius = value("explosionRadius");
        String card = "job_villager_towers_g2";
        if (chain) {radius += augmentSnapshot().parameter(card, "radiusBonus", 1);}
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, "corpse_explosion"),
                towerEntity,
                target.position(),
                radius,
                Set.of(target.getUUID()),
                null,
                AreaVfxSpec.onTrigger(AreaVfxStyles.CORPSE_EXPLOSION)
        );
        Runnable detonation = () -> TowerAreaDamage.applyResolved(
                this,
                towerEntity,
                request,
                monster -> resolveBasicAttackOutgoingDamage(towerEntity, monster, damageAmount),
                false,
                (monster, damage, killed) -> {
                    if (chain && killed && depth < augmentSnapshot().parameter(card, "maxChainDepth", 2)) {
                        explode(towerEntity, monster, damageAmount, depth + 1, exploded, true);
                    }
                }
        );
        if (chain) {kim.biryeong.semiontd.augment.AugmentCombat.runWithoutTriggers(detonation);}
        else {detonation.run();}
    }

    private void incrementDeathStack() {
        killStackDamage = Math.min(stackDamageCap(), killStackDamage + stackDamageStep());
    }

    private double stackDamageStep() {
        return value("stackDamage");
    }

    private double stackDamageCap() {
        return value("stackDamageCap");
    }

    private double value(String key) {
        return TowerBalanceRuntime.ability(type().id(), key);
    }
}
