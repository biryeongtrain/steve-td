package kim.biryeong.semiontd.tower.fantasy;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

/** 올빼미 계통. 라운드가 끝날 때마다 생산하는 쪽을 바꾸고, 시기가 바뀐 라운드에 빨라집니다. */
public final class FantasyOwlTower extends FantasyTower {
    /** 업그레이드해도 이어지도록 타워 데이터에 둡니다. 없으면 황혼을 생산합니다. */
    private static final TowerDataKey<Boolean> MAKES_DAWN = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_owl_makes_dawn"), Boolean.class);
    private static final int[][] SUMMON_OFFSETS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private boolean dawnSwitched;
    private boolean duskSwitched;
    private double grownHealth;
    private double grownDamage;

    public FantasyOwlTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyOwlTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    private boolean makesDawn() {
        return Boolean.TRUE.equals(getData(MAKES_DAWN).orElse(false));
    }

    void switchProduction() {
        setData(MAKES_DAWN, !makesDawn());
    }

    @Override
    int dawnProduction() {
        return makesDawn() ? super.duskProduction() : 0;
    }

    @Override
    int duskProduction() {
        return makesDawn() ? 0 : super.duskProduction();
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        clearSwitch();
        super.onWaveStarted(lane, currentRound);
        FantasyPeriod previous = FantasyStates.previousPeriod(ownerPlayer());
        dawnSwitched = wavePeriod().dawnActive() && previous.duskActive();
        duskSwitched = wavePeriod().duskActive() && previous.dawnActive();
        if (dawnSwitched && ability("dawnSummonFairies") > 0.0 && !isTemporaryCopy()) {
            for (int i = 0; i < (int) ability("dawnSummonFairies"); i++) {
                summonFairy(lane, currentRound);
            }
        }
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        clearSwitch();
        super.resetForRound(lane);
    }

    private void clearSwitch() {
        dawnSwitched = false;
        duskSwitched = false;
        grownHealth = 0.0;
        grownDamage = 0.0;
    }

    /** 임시 복제본이라 생산, 타워 수, 타워 한도에 들지 않고 라운드가 끝나면 사라집니다. */
    private void summonFairy(PlayerLane lane, int currentRound) {
        FantasyTower fairy = new FantasyTower(TowerBalanceRuntime.resolve(FantasyTowers.RADIANT_SPRING_FAIRY),
                ownerPlayer(), teamId(), laneId(), summonPosition(lane));
        fairy.markTemporaryCopy(logicalId());
        lane.addTower(fairy);
        fairy.onWaveStarted(lane, currentRound);
    }

    private GridPosition summonPosition(PlayerLane lane) {
        for (int[] offset : SUMMON_OFFSETS) {
            BlockPos candidate = new BlockPos(position().x() + offset[0], position().y(), position().z() + offset[1]);
            if (lane.canPlaceTowerAt(candidate) && !lane.hasTowerAt(GridPosition.from(candidate))) {
                return GridPosition.from(candidate);
            }
        }
        return position();
    }

    /** 황금기에 두 조건이 모두 맞아도 겹치지 않습니다. */
    private double switchAttackSpeed() {
        return Math.max(dawnSwitched ? ability("dawnSwitchAttackSpeed") : 0.0,
                duskSwitched ? ability("duskSwitchAttackSpeed") : 0.0);
    }

    @Override
    protected double waveAttackSpeed() {
        return super.waveAttackSpeed() + switchAttackSpeed();
    }

    @Override
    protected double waveHealthBonus() {
        return super.waveHealthBonus() + grownHealth;
    }

    @Override
    protected double waveDamageBonus() {
        return super.waveDamageBonus() + grownDamage;
    }

    @Override
    public void onAttackResolved(SemionTowerEntity towerEntity, SemionMonsterEntity target, double attemptedDamage,
            double resolvedOutgoingDamage, double dealtDamage, boolean killedTarget) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        if (towerEntity == null || target == null) {
            return;
        }
        grow(towerEntity, dealtDamage);
        int extra = (int) (ability("extraTargets") + (duskSwitched ? ability("duskExtraTargets") : 0.0));
        if (extra > 0) {
            for (SemionMonsterEntity victim : attackTargets(towerEntity, target, extra + 1)) {
                if (victim != target) {
                    grow(towerEntity, hitOther(towerEntity, victim));
                }
            }
        }
    }

    private void grow(SemionTowerEntity entity, double dealtDamage) {
        if (dealtDamage <= 0.0) {
            return;
        }
        grownDamage = Math.min(maxGrownDamage(), grownDamage + ability("hitDamage"));
        double health = Math.min(ability("dawnHitHealthMax"), grownHealth + ability("dawnHitHealth"));
        if (wavePeriod().dawnActive() && health > grownHealth && health() > 0.0 && entity.isAlive()) {
            grownHealth = health;
            entity.refreshMaxHealthEffects(true);
        }
    }

    @Override
    public List<String> runtimeDetailLines() {
        List<String> lines = super.runtimeDetailLines();
        lines.add("이 타워 생산 " + (makesDawn() ? "<yellow>여명 " + dawnProduction() + "</yellow>"
                : "<light_purple>황혼 " + duskProduction() + "</light_purple>"));
        if (grownHealth > 0.0) {
            lines.add("성장 최대 체력 +" + Math.round(grownHealth) + " / " + Math.round(ability("dawnHitHealthMax")));
        }
        if (grownDamage > 0.0) {
            lines.add("성장 공격력 +" + Math.round(grownDamage) + " / " + Math.round(maxGrownDamage()));
        }
        return lines;
    }

    /** 공격력 성장은 늘 있고, 황혼에는 더 높이 자랍니다. */
    private double maxGrownDamage() {
        return Math.max(ability("hitDamageMax"), wavePeriod().duskActive() ? ability("duskHitDamageMax") : 0.0);
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }
}
