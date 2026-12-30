package kim.biryeong.semiontd.tower.adv;

import java.util.ArrayList;
import java.util.List;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.insect.InsectTowers;
import kim.biryeong.semiontd.tower.insect.InsectUnitTower;
import kim.biryeong.semiontd.tower.queen.QueenTowers;
import kim.biryeong.semiontd.tower.undead.UndeadTowers;

final class AdvDescriptions {
    private AdvDescriptions() {}

    static List<String> lines(AdvTowers.Family family, TowerType role, int tier) {
        return switch (family) {
            case ANIMAL -> animal(role.id(), tier);
            case UNDEAD -> undead(role, tier);
            case QUEEN -> queen(role);
            case INSECT -> insect(role, tier);
        };
    }

    private static List<String> animal(String id, int tier) {
        List<String> lines = new ArrayList<>();
        lines.add("같은 종류의 동물이 쓰러질 때마다 무리 스택 +1. "
                + (tier == 1 ? "한 전투에 한 번만 쌓입니다."
                : "타워 단계만큼 쌓이되 {ability.maxStacks:int}스택을 넘지 않습니다."));
        if (tier >= 3) {
            lines.add("최대 스택으로 혼자 남으면 최종 공격력과 최대 체력이 "
                    + "{ability.adv_animal_global.fullStackSurvivorMultiplier:number}배가 됩니다. 최대 체력이 오른 만큼 바로 회복합니다.");
        }
        String survivor = tier >= 3
                ? " 스택이 덜 찬 채 혼자 남으면 이 보너스만 2배로 받습니다."
                : " 마지막 한 마리는 이 보너스를 2배로 받습니다.";
        if (id.contains("pig")) {
            lines.add("스택당 체력 +{ability.healthPerStack:health}, 공격력 +{ability.damagePerStack:number}." + survivor);
            if (tier >= 2) lines.add("스택이 가득 차면 받는 피해가 {ability.damageReduction:percent} 줄어듭니다.");
            if (tier >= 3) lines.add("스택이 가득 차면 반경 {ability.splashRadius:blocks}에 {ability.splashDamageRatio:percent} 피해를 줍니다.");
        } else if (id.contains("fox")) {
            lines.add("체력 {ability.executeHealthThreshold:percent} 이하인 적에게 피해 +{ability.executeDamageBonusRatio:percent}. 스택당 체력 기준 +{ability.executeThresholdPerStack:percent}p.");
            lines.add("이 조건을 만족하는 적에게 스택당 피해 +{ability.executeDamageBonusPerStack:percent}." + survivor);
            lines.add("주변 적이 죽을 때마다 공격력이 {ability.killBonusDamage:number}씩 최대 {ability.killBonusDamageCap:number}까지 오릅니다.");
        } else {
            lines.add("스택당 공격력 +{ability.damagePerStack:number}." + survivor);
            if (id.contains("wolf")) {
                lines.add("스택당 공격 간격이 {ability.intervalReductionPerStack:number}틱 줄어듭니다.");
                if (tier >= 2) lines.add("반경 {ability.splashRadius:blocks}에 {ability.splashDamageRatio:percent} 피해를 줍니다.");
                if (tier >= 3) lines.add("스택이 가득 차면 공격력 +{ability.maxStackDamageBonus:number}.");
            } else if (tier >= 3) {
                lines.add("스택이 가득 차면 첫 공격을 버틴 적에게 {ability.extraAttackDamageRatio:percent}의 피해를 한 번 더 줍니다.");
            }
            if (tier >= 2) lines.add("스택이 가득 차면 공격 간격이 {ability.maxStackExtraIntervalReduction:int}틱 더 줄어듭니다.");
        }
        if (tier == 3) lines.add("같은 종류의 동물이 {ability.maxStacks:int}마리 더 있어야 우두머리로 승급합니다. 종류마다 한 마리만 가능합니다.");
        if (tier == 4) {
            lines.add("스택을 가득 채우고 혼자 남으면 우두머리 효과를 받습니다.");
            if (id.contains("pig")) lines.add("체력 +{ability.leaderMaxHealthBonus:percent}, 받는 피해 -{ability.leaderDamageReductionBonus:percent}.");
            if (id.contains("wolf")) lines.add("공격 간격 -{ability.leaderAttackIntervalReductionTicks:int}틱, 범위 피해 +{ability.leaderSplashDamageRatioBonus:percent}.");
            if (id.contains("rabbit")) lines.add("공격력 +{ability.leaderDamageBonus:percent}, 사거리 +{ability.leaderRangeBonus:blocks}.");
            if (id.contains("fox")) lines.add("약한 적 판정 기준 +{ability.leaderExecuteThresholdBonus:percent}, 추가 피해 +{ability.leaderExecuteDamageBonus:percent}.");
        }
        return List.copyOf(lines);
    }

    private static List<String> undead(TowerType role, int tier) {
        if (role == UndeadTowers.T1_SKELETON_TOWER) {
            return List.of("승급한 뒤 처음 쓰러질 때 가까운 좀비와 말 중 최대 두 기에게 스택을 줍니다.",
                    "보그드는 공격력 스택, 위더 스켈레톤은 체력 스택을 줍니다.");
        }
        if (role.id().contains("ranged") || role.id().contains("melee")) {
            boolean ranged = role.id().contains("ranged");
            return List.of("전투 중 처음 쓰러지면 반경 {ability.legacyRadius:blocks} 안에서 가장 가까운 내 좀비와 말 중 최대 두 기에게 "
                            + (ranged ? "공격력" : "체력") + " 스택을 줍니다.",
                    ranged ? "좀비 계열 공격력 +{ability.legacyBonus:percent} · 말 계열 공격력 +{ability.legacyHorseAttack:number}"
                            : "드라운드 최대 체력 +{ability.legacyDrownedHealth:number} · 나머지 최대 체력 +{ability.legacyBonus:percent}",
                    "전투당 한 번만 받습니다. 받은 스택은 쓰러져도 남습니다.",
                    (ranged ? "추가 표적 {ability.extraTargets:int}기" : "반경 {ability.splashRadius:blocks}에 범위 피해 {ability.splashDamageRatio:percent}")
                            + " · 흡혈 {ability.lifeStealRatio:percent}");
        }
        List<String> lines = new ArrayList<>();
        lines.add("승급한 해골이 근처에서 쓰러지면 전투당 한 번 스택을 받습니다. 받은 스택은 쓰러지거나 승급해도 남습니다.");
        if (role.id().contains("zombie")) {
            lines.add("공격력 스택 최대 +{ability.adv_undead_global.attackCap:percent} · 체력 스택 최대 +"
                    + (tier == 3 ? "{ability.adv_undead_global.drownedHealthCap:number}" : "{ability.adv_undead_global.healthCap:percent}"));
            if (tier == 3) {
                lines.add("위더 스켈레톤은 체력 +{ability.adv_t2_melee_tower.legacyDrownedHealth:number}, 강화 위더는 +{ability.adv_t3_melee_tower.legacyDrownedHealth:number}. 오른 만큼 즉시 회복합니다.");
            }
            lines.add("흡혈 {ability.lifeStealRatio:percent}. " + (tier == 1 ? "처치 시 공격력 +{ability.killDamageBoost:number}" : "피격 시 공격력 +{ability.damageBoostOnHit:number}")
                    + " 효과가 {ability.damageBoostTicks:seconds} 동안 유지됩니다.");
            if (tier >= 2) lines.add("피격 시 반경 {ability.thornRadius:blocks}의 적을 반격합니다. 재사용 대기 {ability.thornCooldownTicks:seconds}.");
            if (tier == 3) lines.add("첫 치명타를 체력 1로 견디고 {ability.lastStandTicks:seconds} 동안 무적이 됩니다.");
        } else {
            lines.add("보그드는 공격력 +{ability.adv_t2_ranged_skeleton_tower.legacyHorseAttack:number}, 스트레이는 +{ability.adv_t3_ranged_skeleton_tower.legacyHorseAttack:number}.");
            lines.add("공격력 스택 최대 +{ability.adv_undead_global.horseAttackCap:number} · 체력 스택 최대 +{ability.adv_undead_global.healthCap:percent}");
            lines.add("반경 {ability.radius:blocks} 안의 적 공격력을 {ability.attackDamageReduction:percent} 낮춥니다.");
            if (tier == 2) {
                lines.add("스택을 받으면 표적 주변 {ability.legacySplashRadius:blocks} 안에서 가까운 적 {ability.legacySplashTargets:int}기도 함께 공격합니다.");
                lines.add("공격력과 체력 스택이 쌓일수록 주변 적에게 주는 피해가 기본 공격의 최대 {ability.legacySplashMaxRatio:percent}까지 오릅니다.");
                lines.add("약해진 적이 타워에게 받는 피해가 {ability.towerDamageTakenBonus:percent} 증가합니다.");
            }
        }
        return List.copyOf(lines);
    }

    private static List<String> queen(TowerType role) {
        if (role == QueenTowers.QUEEN) {
            return List.of("공격마다 적을 {ability.adv_queen_global.queenShrinkPoints:number}점 축소합니다. 충분히 작아진 적은 자이언트가 처형합니다.",
                    "전투마다 가장 좋은 작은 패 하나만 최대 체력에 누적합니다. 최대 +{ability.adv_queen_global.queenPokerHealthBonusCap:percent}.",
                    "매 라운드 체력 +{ability.adv_queen_global.queenMaxHealthPerRound:health}. 한 기만 놓을 수 있으며 판매할 수 없습니다.");
        }
        return List.of(role == QueenTowers.JOKER
                        ? "‘작은 패의 조커’ 배치권을 씁니다. 무늬는 고정이며 가장 유리한 숫자를 대신합니다. 보너스는 최대 {ability.adv_queen_global.jokerBonusCap:percent}입니다."
                        : "공격마다 {ability.adv_queen_global.cardShrinkPoints:number}점 축소합니다. 하트는 회복, 다이아는 속공, 클로버는 방어, 스페이드는 범위 공격을 맡습니다.",
                "가로 다섯 장의 가장 큰 숫자가 낮을수록 강해집니다. A는 1입니다. 중복·연속·같은 무늬 다섯 장은 무효입니다.",
                "최고 숫자 6이면 +{ability.adv_queen_global.low6:percent}, 8이면 +{ability.adv_queen_global.low8:percent}. 체력·공속·회복·축소가 강화됩니다.");
    }

    private static List<String> insect(TowerType role, int tier) {
        if (role == InsectTowers.SPAWNER) {
            return List.of("반경 {ability.reviveRadius:blocks} 안에서 쓰러진 내 벌레를 되살립니다.",
                    "연결된 스포너가 모두 파괴되면 대기 중인 부활도 취소됩니다.");
        }
        String prefix = role.id().contains("bee") ? "beeRevive" : "revive";
        String explosion = tier == 1 ? "tier1DeathExplosion" : "deathExplosion";
        String ratio = tier == 2 ? "tier2DeathExplosion" : explosion;
        String upgrade = tier == 1 ? " " + InsectUnitTower.FIRST_UPGRADE_HINT : "";
        return List.of("기본 체력의 {ability.adv_insect_global.initialHealthRatio:percent}로 시작합니다. 부활할 때마다 기본 체력의 {ability.adv_insect_global.healthPerRevival:percent}씩 " + tier + "회까지 늘어납니다." + upgrade,
                "사망 시 반경 {ability.adv_insect_global." + explosion + "Radius:blocks}에 현재 최대 체력의 {ability.adv_insect_global." + ratio + "HealthRatio:percent}만큼 마법 피해를 줍니다.",
                "스포너 근처에서 {ability.adv_insect_global." + prefix + "BaseTicks:seconds} 뒤 부활합니다. 대기는 매번 {ability.adv_insect_global." + prefix + "IncrementTicks:seconds}씩 늘어납니다.",
                role.id().contains("bee") ? "적에게 접근해 자폭합니다."
                        : role.id().contains("spider") ? "받는 피해를 {ability.damageReduction:percent} 줄입니다."
                        : "부활해 돌아오면 같은 자리에서 다시 싸웁니다.");
    }
}
