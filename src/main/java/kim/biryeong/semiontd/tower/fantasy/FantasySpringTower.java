package kim.biryeong.semiontd.tower.fantasy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** 움직이지 않는 샘 계열. 시기마다 회복, 타격, 반격, 불타는 장판, 마법 포격을 씁니다. */
public final class FantasySpringTower extends FantasyTower {
    private static final Identifier BURN = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_spring_burn");
    private static final int FIELD_INTERVAL_TICKS = 20;
    private static final int FIELD_VFX_INTERVAL_TICKS = 10;
    /** 대상이 없을 때 다시 찾기까지의 간격. */
    private static final int RETRY_TICKS = 5;

    private int healCooldown;
    private int strikeCooldown;
    private int boltCooldown;
    private boolean firstAttackPending;
    private Vec3 fieldCenter;
    private long fieldStartedAt;
    private int fieldElapsed;

    public FantasySpringTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasySpringTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public boolean canChaseTargets() {
        return false;
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        super.onWaveStarted(lane, currentRound);
        healCooldown = 0;
        strikeCooldown = 0;
        boltCooldown = 0;
        firstAttackPending = true;
        fieldCenter = null;
    }

    @Override
    protected boolean execute(PlayerLane lane) {
        healCooldown = Math.max(0, healCooldown - 1);
        strikeCooldown = Math.max(0, strikeCooldown - 1);
        boltCooldown = Math.max(0, boltCooldown - 1);
        SemionTowerEntity source = runtimeEntity(lane).filter(SemionTowerEntity::isAlive).orElse(null);
        if (source == null) {
            return false;
        }
        tickField(lane, source);
        if (wavePeriod().dawnActive() && healCooldown == 0 && ability("dawnHealAmount") > 0.0) {
            healCooldown = healLowest(lane, source) ? abilityTicks("dawnHealCooldownTicks") : RETRY_TICKS;
        }
        if (wavePeriod().duskActive() && strikeCooldown == 0 && ability("duskStrikeDamage") > 0.0) {
            strikeCooldown = strikeLowest(source) ? abilityTicks("duskStrikeCooldownTicks") : RETRY_TICKS;
        }
        if (wavePeriod() == FantasyPeriod.DARK && boltCooldown == 0 && ability("darkBoltDamage") > 0.0) {
            boltCooldown = boltRandom(lane, source) ? abilityTicks("darkBoltCooldownTicks") : RETRY_TICKS;
        }
        return false;
    }

    /** 사거리 안의 다친 타워 중 현재 체력이 가장 낮은 하나를 회복합니다. */
    private boolean healLowest(PlayerLane lane, SemionTowerEntity source) {
        double rangeSqr = source.attackRange() * source.attackRange();
        Optional<SemionTowerEntity> lowest = lane.towers().stream()
                .filter(EntityBackedTower.class::isInstance)
                .flatMap(tower -> ((EntityBackedTower) tower).runtimeEntity(lane).stream())
                .filter(target -> target.isAlive() && target.canReceiveHealing()
                        && target.distanceToSqr(source) <= rangeSqr)
                .min(Comparator.comparingDouble(target -> target.runtimeTower().health()));
        if (lowest.isEmpty()) {
            return false;
        }
        SemionTowerEntity target = lowest.get();
        double amount = ability("dawnHealAmount") + target.missingHealingHealth() * ability("dawnHealMissingRatio");
        if (!healTarget(target, amount)) {
            return false;
        }
        TowerVfxService.showPetHeal(source, target);
        return true;
    }

    /** 사거리 안에서 현재 체력이 가장 낮은 적부터 타격합니다. */
    private boolean strikeLowest(SemionTowerEntity source) {
        List<SemionMonsterEntity> candidates = new ArrayList<>();
        SemionTdApi.areaEffects().applyToMonsters(
                MonsterAreaEffectRequest.aroundTower(AreaEffectIds.tower(this, "dusk_strike"), source,
                        source.attackRange(), AreaVfxSpec.none()),
                monster -> {
                    candidates.add(monster);
                    return AreaEffectOutcome.UNCHANGED;
                });
        candidates.sort(Comparator.comparingDouble(monster -> monster.runtimeMonster().health()));
        int targets = Math.max(1, (int) ability("duskStrikeTargets"));
        double vulnerability = ability("duskStrikeVulnerability");
        for (SemionMonsterEntity target : candidates.subList(0, Math.min(targets, candidates.size()))) {
            Monster monster = target.runtimeMonster();
            double missing = Math.max(0.0, monster.maxHealth() - monster.health());
            boolean killed = hit(source, target,
                    ability("duskStrikeDamage") + missing * ability("duskStrikeMissingRatio"), DamageType.PHYSICAL);
            if (!killed && vulnerability > 0.0) {
                target.applyTimedEffect(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS, vulnerability,
                        abilityTicks("duskStrikeVulnerabilityTicks"));
            }
        }
        return !candidates.isEmpty();
    }

    /** 레인의 무작위 적 하나에게 마법 피해를 줍니다. */
    private boolean boltRandom(PlayerLane lane, SemionTowerEntity source) {
        List<SemionMonsterEntity> targets = lane.activeMonsters().stream()
                .filter(Monster::hasMinecraftEntity)
                .map(monster -> lane.arenaWorld().getEntity(monster.minecraftEntityId()))
                .filter(SemionMonsterEntity.class::isInstance)
                .map(SemionMonsterEntity.class::cast)
                .filter(monster -> monster.isAlive() && monster.runtimeMonster() != null)
                .toList();
        if (targets.isEmpty()) {
            return false;
        }
        hit(source, targets.get(source.getRandom().nextInt(targets.size())), ability("darkBoltDamage"), DamageType.MAGIC);
        return true;
    }

    private boolean hit(SemionTowerEntity source, SemionMonsterEntity target, double damage, DamageType damageType) {
        TowerVfxService.showSecondaryAttack(source, target);
        boolean killed = damageTargetResult(source, target, damage, damageType).killed();
        if (killed) {
            onKill(source, target, damage);
        }
        return killed;
    }

    /** 내 타워가 쓰러지면 마법 포격을 바로 다시 쓸 수 있습니다. */
    @Override
    public void onNearbyTowerDeath(PlayerLane lane, Tower destroyedTower) {
        super.onNearbyTowerDeath(lane, destroyedTower);
        if (destroyedTower != null && !destroyedTower.isTemporaryCopy()
                && ownerPlayer().equals(destroyedTower.ownerPlayer())) {
            boltCooldown = 0;
        }
    }

    @Override
    public void onDamaged(SemionTowerEntity towerEntity, DamageSource damageSource, double damageAmount,
            double previousHealth, double currentHealth) {
        super.onDamaged(towerEntity, damageSource, damageAmount, previousHealth, currentHealth);
        double chance = ability("dawnRetaliationChance");
        if (!wavePeriod().dawnActive() || chance <= 0.0 || damageAmount <= 0.0 || damageSource == null
                || !(damageSource.getEntity() instanceof SemionMonsterEntity attacker) || !attacker.isAlive()
                || towerEntity.getRandom().nextDouble() >= chance) {
            return;
        }
        double damage = ability("dawnRetaliationDamage") + waveDusk() * ability("dawnRetaliationPerDusk");
        int stunTicks = (int) ability("dawnRetaliationStunTicks");
        if (!hit(towerEntity, attacker, damage, DamageType.PHYSICAL) && stunTicks > 0) {
            attacker.applyTimedEffect(TimedEffectType.MONSTER_STUN, 1.0, stunTicks);
        }
    }

    @Override
    public void onAttackResolved(SemionTowerEntity towerEntity, SemionMonsterEntity target, double attemptedDamage,
            double resolvedOutgoingDamage, double dealtDamage, boolean killedTarget) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        double radius = ability("duskBurnRadius");
        if (!firstAttackPending || !wavePeriod().duskActive() || radius <= 0.0 || towerEntity == null || target == null) {
            return;
        }
        firstAttackPending = false;
        fieldCenter = target.position();
        fieldStartedAt = towerEntity.level().getGameTime();
        fieldElapsed = 0;
        PlayerLane lane = attachedLane();
        if (lane != null) {
            tickField(lane, towerEntity);
        }
    }

    /** 첫 공격 자리에 남는 장판. 1초마다 그때 장판 위에 있는 모든 적을 때리므로 나중에 들어온 적도 맞습니다. */
    private void tickField(PlayerLane lane, SemionTowerEntity source) {
        if (fieldCenter == null) {
            return;
        }
        if (fieldElapsed >= abilityTicks("duskBurnTicks")) {
            fieldCenter = null;
            return;
        }
        double radius = ability("duskBurnRadius");
        if (fieldElapsed % FIELD_VFX_INTERVAL_TICKS == 0) {
            TowerVfxService.showAreaEffect(source, AreaEffectIds.tower(this, "dusk_burn"), AreaVfxStyles.BURNING_GROUND,
                    fieldCenter, radius, List.of(), 0, 0, 0);
        }
        if (fieldElapsed % FIELD_INTERVAL_TICKS == 0) {
            MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(AreaEffectIds.tower(this, "dusk_burn"), source,
                    fieldCenter, radius, null, monster -> !strongerFieldCovers(lane, monster.position()), AreaVfxSpec.none());
            TowerAreaDamage.applyResolved(this, source, request, monster -> ability("duskBurnDamage"), true,
                    (monster, damage, killed) -> {
                        if (!killed) {
                            monster.refreshTimedEffect(TimedEffectType.MONSTER_IGNITED, BURN, 1.0, FIELD_INTERVAL_TICKS + 1);
                        }
                    }, DamageType.MAGIC);
        }
        fieldElapsed++;
    }

    /** 장판은 겹치지 않습니다. 겹친 자리는 가장 강한 장판, 같으면 먼저 깔린 장판만 때립니다. */
    private boolean strongerFieldCovers(PlayerLane lane, Vec3 position) {
        boolean listedBefore = true;
        for (Tower tower : lane.towers()) {
            if (tower == this) {
                listedBefore = false;
                continue;
            }
            if (!(tower instanceof FantasySpringTower other) || other.fieldCenter == null || other.health() <= 0.0) {
                continue;
            }
            double radius = other.ability("duskBurnRadius");
            if (position.distanceToSqr(other.fieldCenter) > radius * radius) {
                continue;
            }
            int order = Double.compare(other.ability("duskBurnDamage"), ability("duskBurnDamage"));
            if (order == 0) {
                order = Long.compare(fieldStartedAt, other.fieldStartedAt);
            }
            if (order > 0 || order == 0 && listedBefore) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        fieldCenter = null;
        super.resetForRound(lane);
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }

    private int abilityTicks(String key) {
        return Math.max(1, (int) ability(key));
    }
}
