package kim.biryeong.semiontd.tower.fantasy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerDataKey;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;
import net.minecraft.resources.Identifier;

/** 사슴 계통. 공격마다 네 뿔의 효과가 차례로 나가고, 시기를 겪을 때마다 그 시기의 뿔이 영구히 강해집니다. */
public final class FantasyDeerTower extends FantasyTower {
    /** 업그레이드해도 이어지도록 타워 데이터에 둡니다. */
    private static final TowerDataKey<Horns> HORNS = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_deer_horns"), Horns.class);
    /** 이번 라운드에 싸운 시기. 전투 중에 놓은 타워는 비어 있어 강해지지 않습니다. */
    private static final TowerDataKey<FantasyPeriod> FOUGHT = TowerDataKey.of(
            Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_deer_fought"), FantasyPeriod.class);
    private static final FantasyPeriod[] ORDER = {
            FantasyPeriod.DAWN, FantasyPeriod.DUSK, FantasyPeriod.GOLDEN, FantasyPeriod.DARK
    };

    private int nextHorn;

    public FantasyDeerTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId, GridPosition position) {
        super(type, ownerPlayer, teamId, laneId, position);
    }

    public FantasyDeerTower(TowerType type, UUID ownerPlayer, TeamId teamId, int laneId,
            GridPosition originalPosition, GridPosition currentPosition) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    /** 뿔마다 쌓인 중첩. */
    record Horns(int dawn, int dusk, int golden, int dark) {
        private static final Horns NONE = new Horns(0, 0, 0, 0);

        int of(FantasyPeriod period) {
            return switch (period) {
                case DAWN -> dawn;
                case DUSK -> dusk;
                case GOLDEN -> golden;
                case DARK -> dark;
                case NONE -> 0;
            };
        }

        private Horns grow(FantasyPeriod period, int max) {
            return new Horns(
                    period == FantasyPeriod.DAWN ? Math.min(max, dawn + 1) : dawn,
                    period == FantasyPeriod.DUSK ? Math.min(max, dusk + 1) : dusk,
                    period == FantasyPeriod.GOLDEN ? Math.min(max, golden + 1) : golden,
                    period == FantasyPeriod.DARK ? Math.min(max, dark + 1) : dark);
        }

        private boolean complete() {
            return dawn > 0 && dusk > 0 && golden > 0 && dark > 0;
        }
    }

    Horns horns() {
        return getData(HORNS).orElse(Horns.NONE);
    }

    /** 네 시기를 모두 겪은 아르고스. */
    boolean awakened() {
        return FantasyTowers.ARGOS.id().equals(type().id()) && horns().complete();
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        nextHorn = 0;
        super.onWaveStarted(lane, currentRound);
        setData(FOUGHT, wavePeriod());
    }

    /** 라운드 종료 정산 때 한 번 불립니다. 네 시기를 채운 라운드부터 각성 성장을 받습니다. */
    void settleHorns(PlayerLane lane) {
        FantasyPeriod fought = getData(FOUGHT).orElse(FantasyPeriod.NONE);
        removeData(FOUGHT);
        if (fought == FantasyPeriod.NONE) {
            return;
        }
        setData(HORNS, horns().grow(fought, (int) ability("hornMaxStacks")));
        if (awakened()) {
            addPermanentMaxHealthBonus(ability("awakenHealth"), lane);
            addPermanentFlatDamageBonus(ability("awakenDamage"), lane);
        }
    }

    private boolean active(FantasyPeriod horn) {
        return awakened() || ORDER[nextHorn] == horn;
    }

    private double power(String key, FantasyPeriod horn) {
        return ability(key) + horns().of(horn) * ability(key + "Step");
    }

    private double goldenMultiplier() {
        return active(FantasyPeriod.GOLDEN) ? 1.0 + power("hornDamage", FantasyPeriod.GOLDEN) : 1.0;
    }

    @Override
    public double modifyAttackDamage(SemionTowerEntity towerEntity, SemionMonsterEntity target, double damageAmount) {
        double damage = super.modifyAttackDamage(towerEntity, target, damageAmount);
        // 대상이 없는 호출은 능력치 표시용입니다.
        return target == null ? damage : damage * goldenMultiplier();
    }

    @Override
    public void onAttackResolved(SemionTowerEntity towerEntity, SemionMonsterEntity target, double attemptedDamage,
            double resolvedOutgoingDamage, double dealtDamage, boolean killedTarget) {
        super.onAttackResolved(towerEntity, target, attemptedDamage, resolvedOutgoingDamage, dealtDamage, killedTarget);
        if (towerEntity == null || target == null) {
            return;
        }
        if (active(FantasyPeriod.DAWN) && towerEntity.isAlive()) {
            healTarget(towerEntity, currentMaxHealth() * power("hornHeal", FantasyPeriod.DAWN));
        }
        if (active(FantasyPeriod.DUSK)) {
            // 황금의 뿔이 함께 나가도 그 추가 피해는 대상에게만 들어갑니다.
            splash(towerEntity, target, resolvedOutgoingDamage / goldenMultiplier()
                    * power("hornSplash", FantasyPeriod.DUSK));
        }
        if (active(FantasyPeriod.DARK) && !killedTarget && target.isAlive()) {
            target.applyTimedEffect(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS,
                    power("hornVulnerability", FantasyPeriod.DARK), (int) ability("hornVulnerabilityTicks"));
        }
        nextHorn = (nextHorn + 1) % ORDER.length;
    }

    private void splash(SemionTowerEntity source, SemionMonsterEntity target, double damage) {
        double radius = ability("hornSplashRadius");
        if (damage <= 0.0 || radius <= 0.0) {
            return;
        }
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                AreaEffectIds.tower(this, "dusk_horn"),
                source,
                target.position(),
                radius,
                Set.of(target.getUUID()),
                null,
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        );
        TowerAreaDamage.applyResolved(this, source, request, monster -> damage, true, (monster, dealt, killed) -> {});
    }

    @Override
    public List<String> runtimeDetailLines() {
        List<String> lines = super.runtimeDetailLines();
        Horns horns = horns();
        lines.add(FantasyText.paint("여명의 뿔 " + horns.dawn() + " / 황혼의 뿔 " + horns.dusk()
                + " / 황금의 뿔 " + horns.golden() + " / 암흑의 뿔 " + horns.dark()));
        if (awakened()) {
            lines.add("각성 최대 체력 +" + Math.round(permanentMaxHealthBonus())
                    + " / 공격력 +" + Math.round(permanentFlatDamageBonus() - waveDamageBonus()));
        }
        return lines;
    }

    private double ability(String key) {
        return FantasyBalance.value(type().id(), key);
    }
}
