package kim.biryeong.semiontd.tower.fantasy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** 비늘 수호자 계열의 공격 효과. 생산 보조와 팀 효과는 {@link FantasyStates}와 {@link FantasyTower}가 맡습니다. */
public final class FantasyGuardianTower extends FantasyTower {
    private static final Identifier BURN = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_guardian_burn");
    private static final Identifier WEAKEN = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_moonlight_weaken");
    private static final int BURN_INTERVAL_TICKS = 20;

    /** 이 타워가 태우는 적과 화상 정보. 쓰러진 적의 마지막 위치를 알기 위해 개체도 둡니다. */
    private final Map<Monster, Burn> burning = new HashMap<>();
    private Monster rampTarget;
    private int rampHits;
    private int kills;

    public FantasyGuardianTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyGuardianTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        clearCombatState();
        super.onWaveStarted(lane, currentRound);
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        clearCombatState();
        super.resetForRound(lane);
    }

    private void clearCombatState() {
        burning.clear();
        rampTarget = null;
        rampHits = 0;
        kills = 0;
    }

    @Override
    protected double attackPowerMultiplier() {
        double bonus = kills * ability("killDamage");
        if (wavePeriod() == FantasyPeriod.GOLDEN) {
            bonus += ability("goldenDamage");
        }
        return super.attackPowerMultiplier() * (1.0 + bonus);
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double damage = super.modifyAttackDamage(towerEntity, target, damageAmount);
        Monster monster = target == null ? null : target.runtimeMonster();
        if (monster == null) {
            return damage;
        }
        if (wavePeriod() == FantasyPeriod.GOLDEN && monster.senderTeam().isPresent()) {
            damage *= 1.0 + ability("goldenIncomeDamage");
        }
        if (monster == rampTarget) {
            damage *= 1.0 + Math.min(ability("rampDamageCap"), rampHits * ability("rampDamage"));
        }
        return damage;
    }

    @Override
    public void onAttackResolved(SemionTowerEntity towerEntity, SemionMonsterEntity target, double attemptedDamage,
            double resolvedOutgoingDamage, double dealtDamage, boolean killedTarget) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        Monster monster = target == null ? null : target.runtimeMonster();
        if (monster == null) {
            return;
        }
        if (monster != rampTarget) {
            rampTarget = monster;
            rampHits = 0;
        }
        rampHits++;
        if (killedTarget) {
            kills++;
            return;
        }
        if (dealtDamage > 0.0 && wavePeriod() == FantasyPeriod.GOLDEN) {
            weaken(target);
        }
        ignite(target, resolvedOutgoingDamage * ability("burnRatio"));
    }

    /** 여러 문지기가 함께 때려도 적 하나에 최대 중첩까지만 쌓이고, 적이 쓰러질 때까지 남습니다. */
    private void weaken(SemionMonsterEntity target) {
        double step = ability("goldenWeaken");
        double current = target.persistentEffectMagnitude(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION, WEAKEN);
        double next = Math.min(step * ability("goldenWeakenMaxStacks"), current + step);
        if (next > current) {
            target.setPersistentEffect(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION, WEAKEN, next);
        }
    }

    /** 타워마다 적 하나에 화상 하나만 걸고, 다시 맞으면 시간을 새로 잽니다. */
    private void ignite(SemionMonsterEntity target, double damagePerSecond) {
        if (damagePerSecond <= 0.0 || !target.isAlive()) {
            return;
        }
        // 마지막 틱에는 피해 없이 사라지므로 한 틱을 더해 지속 시간만큼 모두 타게 합니다.
        int duration = Math.max(1, (int) ability("burnTicks")) + 1;
        target.applyBeePoison(ownerPlayer(), this, damagePerSecond, 1, duration, BURN_INTERVAL_TICKS);
        target.refreshTimedEffect(TimedEffectType.MONSTER_IGNITED, BURN, 1.0, duration);
        burning.put(target.runtimeMonster(), new Burn(target, damagePerSecond, target.level().getGameTime() + duration));
    }

    @Override
    public void onPoisonDamage(SemionMonsterEntity target, double dealtDamage) {
        super.onPoisonDamage(target, dealtDamage);
        runtimeEntity(attachedLane()).filter(SemionTowerEntity::isAlive)
                .ifPresent(entity -> healTarget(entity, dealtDamage));
    }

    @Override
    public void onNearbyMonsterDeath(PlayerLane lane, Monster monster, Vec3 deathPosition) {
        super.onNearbyMonsterDeath(lane, monster, deathPosition);
        Burn burn = burning.remove(monster);
        double radius = ability("burnSpreadRadius");
        if (burn == null || radius <= 0.0 || lane.arenaWorld() == null
                || lane.arenaWorld().getGameTime() > burn.endsAt()) {
            return;
        }
        Vec3 center = burn.entity().position();
        List<SemionMonsterEntity> nearby = lane.activeMonsters().stream()
                .filter(candidate -> candidate != monster && candidate.hasMinecraftEntity())
                .map(candidate -> lane.arenaWorld().getEntity(candidate.minecraftEntityId()))
                .filter(SemionMonsterEntity.class::isInstance)
                .map(SemionMonsterEntity.class::cast)
                .filter(candidate -> candidate.isAlive() && candidate.runtimeMonster() != null
                        && candidate.position().distanceToSqr(center) <= radius * radius)
                .toList();
        if (!nearby.isEmpty()) {
            ignite(nearby.get(lane.arenaWorld().getRandom().nextInt(nearby.size())), burn.damagePerSecond());
        }
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }

    private record Burn(SemionMonsterEntity entity, double damagePerSecond, long endsAt) {
    }
}
