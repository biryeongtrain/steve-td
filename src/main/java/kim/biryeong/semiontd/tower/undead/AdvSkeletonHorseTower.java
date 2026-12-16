package kim.biryeong.semiontd.tower.undead;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import kim.biryeong.semiontd.tower.area.TowerAreaDamage;

public final class AdvSkeletonHorseTower extends UndeadAnimalTower {
    public AdvSkeletonHorseTower(TowerType type, UUID owner, TeamId team, int lane,
                                 GridPosition original, GridPosition current) {
        super(type, owner, team, lane, original, current);
    }

    public double legacySplashRatio() {
        return legacyProgress() * TowerBalanceRuntime.ability(type().id(), "legacySplashMaxRatio");
    }

    @Override
    public void onAttackResolved(SemionTowerEntity source, SemionMonsterEntity target, double attempted,
                                 double outgoing, double dealt, boolean killed) {
        super.onAttackResolved(source, target, attempted, outgoing, dealt, killed);
        if (dealt <= 0 || isTemporaryCopy()) return;
        double ratio = legacySplashRatio();
        if (ratio <= 0) return;

        var request = MonsterAreaEffectRequest.aroundTarget(
                AreaEffectIds.tower(this, "legacy_splash"), source, target,
                TowerBalanceRuntime.ability(type().id(), "legacySplashRadius"),
                AreaVfxSpec.onTrigger(AreaVfxStyles.SPLASH)
        ).nearestTargets(TowerBalanceRuntime.abilityInt(type().id(), "legacySplashTargets"));
        TowerAreaDamage.applyBasicAttackSplash(this, source, request, enemy -> attempted * ratio, true);
    }

    @Override
    public List<String> runtimeDetailLines() {
        var lines = new ArrayList<>(super.runtimeDetailLines());
        lines.add("주변 적에게 주는 피해 " + percent(legacySplashRatio()) + " / "
                + percent(TowerBalanceRuntime.ability(type().id(), "legacySplashMaxRatio")));
        return List.copyOf(lines);
    }
}
