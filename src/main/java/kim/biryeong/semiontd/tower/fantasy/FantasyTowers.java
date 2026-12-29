package kim.biryeong.semiontd.tower.fantasy;

import static kim.biryeong.semiontd.tower.fantasy.FantasyText.dark;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.dawn;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.dusk;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.effect;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.golden;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.note;
import static kim.biryeong.semiontd.tower.fantasy.FantasyText.output;
import static kim.biryeong.semiontd.tower.catalog.ProductionTowerDefinitions.tower;
import static kim.biryeong.semiontd.util.EntityTypeUtil.byId;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import kim.biryeong.semiontd.entity.visual.EntityVisual;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.description.TowerDescriptionRegistry;
import net.minecraft.world.entity.EntityTypes;

/** 판타지 빌더의 타워. 무색 요정, 생명의 샘, 비늘 수호자는 시기별 갈래로 나뉘고, 차원날개와 밀랍비늘은 하나씩만 놓을 수 있습니다. 올빼미는 라운드마다 생산하는 시기가 바뀌고, 사슴은 겪은 시기마다 강해집니다. */
public final class FantasyTowers {
    /** 단계별 결정 모델. {@code tools/fantasy-models/generate.mjs}로 만듭니다. */
    public static final String COLORLESS_MODEL = "semion-td:tower/fantasy_colorless_crystal";
    public static final String SPRING_MODEL = "semion-td:tower/fantasy_spring_crystal";
    public static final String RADIANT_SPRING_MODEL = "semion-td:tower/fantasy_radiant_spring_crystal";
    public static final String STAR_MODEL = "semion-td:tower/fantasy_star_crystal";
    public static final String DUSK_STAR_MODEL = "semion-td:tower/fantasy_dusk_star_crystal";

    public static final TowerType COLORLESS_FAIRY = tower(
            "fantasy_colorless_fairy", "무색 요정", 20, 30.0, 7.0, 3.0, 20, 10,
            model(COLORLESS_MODEL, 0.75),
            List.of(
                    output("없음"),
                    dawn("라운드 시작 시, 체력 +{ability.dawnHealth:number}"),
                    dusk("라운드 시작 시, 공격력 +{ability.duskDamage:number}")
            )
    );

    public static final TowerType SPRING_FAIRY = tower(
            "fantasy_spring_fairy", "샘의 요정", 60, 100.0, 7.0, 5.0, 17, 15,
            model(SPRING_MODEL, 0.85),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    dawn("라운드 시작 시, 여명을 생산하는 내 타워 하나 당 체력 +{ability.dawnHealthPerTower:number}"),
                    dusk("라운드 시작 시, 여명을 생산하는 내 타워 하나 당 공격력 +{ability.duskDamagePerTower:number}")
            )
    );

    public static final TowerType RADIANT_SPRING_FAIRY = tower(
            "fantasy_radiant_spring_fairy", "빛나는 샘의 요정", 110, 170.0, 8.0, 12.5, 17, 20,
            model(RADIANT_SPRING_MODEL, 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    dawn("라운드 시작 시, 여명을 생산하는 내 타워 하나 당 체력 +{ability.dawnHealthPerTower:number}"),
                    dawn("받는 피해가 {ability.dawnDamageReduction:percent} 감소한다. 여명을 생산하는 내 타워 하나 당 이 수치가 {ability.dawnDamageReductionPerTower:percent}씩 증가한다. (최대 +{ability.dawnDamageReductionCap:percent})"),
                    dusk("라운드 시작 시, 여명을 생산하는 내 타워 하나 당 공격력 +{ability.duskDamagePerTower:number}")
            )
    );

    public static final TowerType STAR_FAIRY = tower(
            "fantasy_star_fairy", "별의 요정", 60, 70.0, 7.0, 10.0, 17, 10,
            model(STAR_MODEL, 0.85),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    dawn("라운드 시작 시, 황혼을 생산하는 내 타워 하나 당 체력 +{ability.dawnHealthPerTower:number}"),
                    dusk("라운드 시작 시, 황혼을 생산하는 내 타워 하나 당 공격력 +{ability.duskDamagePerTower:number}")
            )
    );

    public static final TowerType DUSK_STAR_FAIRY = tower(
            "fantasy_dusk_star_fairy", "어스름 별의 요정", 110, 120.0, 8.0, 17.5, 15, 10,
            model(DUSK_STAR_MODEL, 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    dawn("라운드 시작 시, 황혼을 생산하는 내 타워 하나 당 체력 +{ability.dawnHealthPerTower:number}"),
                    dusk("라운드 시작 시, 황혼을 생산하는 내 타워 하나 당 공격력 +{ability.duskDamagePerTower:number}"),
                    dusk("공격 시, 대상 주위 {ability.duskSplashRadius:number}칸 이내의 적들에게 {ability.duskSplashRatio:percent}의 피해를 입힌다. 황혼을 생산하는 내 타워 하나 당 이 수치가 {ability.duskSplashRatioPerTower:percent}씩 증가한다. (최대 +{ability.duskSplashRatioCap:percent})")
            )
    );

    // 샘 모델은 폭 1.4칸입니다. tools/fantasy-models/springs.mjs로 만듭니다.
    public static final TowerType LIFE_SPRING = tower(
            "fantasy_life_spring", "생명의 샘", 80, 100.0, 9.0, 5.0, 29, 20,
            model("semion-td:tower/fantasy_life_spring", 1.0),
            List.of(
                    output("없음"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("라운드 중, 사거리 이내의 가장 체력이 낮은 다친 타워 하나의 체력을 {ability.dawnHealAmount:number}+잃은 체력의 {ability.dawnHealMissingRatio:percent} 만큼 회복시킨다. (쿨타임 {ability.dawnHealCooldownTicks:seconds})"),
                    dusk("라운드 중, 사거리 이내의 가장 체력이 낮은 적 하나에게 {ability.duskStrikeDamage:number}+잃은 체력의 {ability.duskStrikeMissingRatio:percent} 만큼 피해를 입힌다. (쿨타임 {ability.duskStrikeCooldownTicks:seconds})")
            )
    );

    public static final TowerType GUARDIAN_SPRING = tower(
            "fantasy_guardian_spring", "보호의 샘", 220, 400.0, 9.0, 12.5, 33, 50,
            model("semion-td:tower/fantasy_guardian_spring", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("라운드 중, 사거리 이내의 가장 체력이 낮은 다친 타워 하나의 체력을 {ability.dawnHealAmount:number}+잃은 체력의 {ability.dawnHealMissingRatio:percent} 만큼 회복시킨다. (쿨타임 {ability.dawnHealCooldownTicks:seconds})"),
                    dawn("받는 피해가 {ability.dawnDamageReduction:percent} 감소한다."),
                    dawn("라운드 시작 시, 주위 {ability.dawnAuraRadius:number}칸 이내의 다른 내 타워들의 받는 피해가 라운드 종료까지 {ability.dawnAuraDamageReduction:percent} 감소한다. (최대 {ability.dawnAuraMaxStacks:integer}중첩)"),
                    dusk("라운드 중, 사거리 이내의 가장 체력이 낮은 적 하나에게 {ability.duskStrikeDamage:number}+잃은 체력의 {ability.duskStrikeMissingRatio:percent} 만큼 피해를 입히고, 받는 피해를 {ability.duskStrikeVulnerabilityTicks:seconds}간 {ability.duskStrikeVulnerability:percent} 증가시킨다. (쿨타임 {ability.duskStrikeCooldownTicks:seconds})")
            )
    );

    public static final TowerType SUN_SPRING = tower(
            "fantasy_sun_spring", "태양이 깃든 샘", 360, 600.0, 9.0, 22.5, 33, 55,
            model("semion-td:tower/fantasy_sun_spring", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("라운드 중, 사거리 이내의 가장 체력이 낮은 다친 타워 하나의 체력을 {ability.dawnHealAmount:number}+잃은 체력의 {ability.dawnHealMissingRatio:percent} 만큼 회복시킨다. (쿨타임 {ability.dawnHealCooldownTicks:seconds})"),
                    dawn("받는 피해가 {ability.dawnDamageReduction:percent} 감소한다."),
                    dawn("라운드 시작 시, 주위 {ability.dawnAuraRadius:number}칸 이내의 다른 내 타워들의 받는 피해가 라운드 종료까지 {ability.dawnAuraDamageReduction:percent} 감소하고, 최대 체력이 {ability.dawnAuraMaxHealth:percent} 증가한다. (최대 {ability.dawnAuraMaxStacks:integer}중첩)"),
                    dusk("라운드 중, 사거리 이내의 가장 체력이 낮은 적 {ability.duskStrikeTargets:integer}명에게 {ability.duskStrikeDamage:number}+잃은 체력의 {ability.duskStrikeMissingRatio:percent} 만큼 피해를 입히고, 받는 피해를 {ability.duskStrikeVulnerabilityTicks:seconds}간 {ability.duskStrikeVulnerability:percent} 증가시킨다. (쿨타임 {ability.duskStrikeCooldownTicks:seconds})")
            )
    );

    public static final TowerType STORM_SPRING = tower(
            "fantasy_storm_spring", "폭풍의 샘", 250, 200.0, 11.0, 25.0, 15, 25,
            model("semion-td:tower/fantasy_storm_spring", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("피해를 입으면 {ability.dawnRetaliationChance:percent}의 확률로 공격한 대상에게 ({ability.dawnRetaliationDamage:number}+생산 중인 황혼*{ability.dawnRetaliationPerDusk:number})의 피해를 입힌다."),
                    dusk("라운드 시작 후 첫 공격이 대상 지점 {ability.duskBurnRadius:number}칸 이내에 {ability.duskBurnTicks:seconds}간 불타는 장판을 남긴다. 장판 위의 적들은 초당 {ability.duskBurnDamage:number}의 마법 피해를 입는다. (중첩 불가)"),
                    dusk("라운드 동안, 황혼을 생산하는 내 타워들의 공격력이 {ability.duskAllyDamage:percent} 증가한다.")
            )
    );

    public static final TowerType RAGNAROK_SPRING = tower(
            "fantasy_ragnarok_spring", "라그나로크의 샘", 400, 300.0, 11.0, 50.0, 15, 25,
            model("semion-td:tower/fantasy_ragnarok_spring", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("피해를 입으면 {ability.dawnRetaliationChance:percent}의 확률로 공격한 대상에게 ({ability.dawnRetaliationDamage:number}+생산 중인 황혼*{ability.dawnRetaliationPerDusk:number})의 피해를 입히고 {ability.dawnRetaliationStunTicks:seconds}간 기절시킨다."),
                    dusk("라운드 시작 후 첫 공격이 대상 지점 {ability.duskBurnRadius:number}칸 이내에 {ability.duskBurnTicks:seconds}간 불타는 장판을 남긴다. 장판 위의 적들은 초당 {ability.duskBurnDamage:number}의 마법 피해를 입는다. (중첩 불가)"),
                    dusk("라운드 동안, 황혼을 생산하는 내 타워들의 공격력이 {ability.duskAllyDamage:percent}, 공격 속도가 {ability.duskAllyAttackSpeed:percent} 증가한다.")
            )
    );

    public static final TowerType PITCH_BLACK_SPRING = tower(
            "fantasy_pitch_black_spring", "칠흑의 샘", 300, 100.0, 9.0, 5.0, 29, 20,
            model("semion-td:tower/fantasy_pitch_black_spring", 1.0),
            List.of(
                    output("없음"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("라운드 시작 시, 체력 +{ability.dawnHealth:number}"),
                    dusk("라운드 시작 시, 공격력 +{ability.duskDamage:number}"),
                    dark("라운드 시작 시, 체력 +{ability.darkHealth:number}, 공격력 +{ability.darkDamage:number}, 공격 속도 +{ability.darkAttackSpeed:percent}"),
                    dark("공격 시, 대상 주위 {ability.darkSplashRadius:number}칸 이내의 적들에게 {ability.darkSplashRatio:percent}의 피해를 입힌다."),
                    dark("라운드 종료 시, 암흑기 수치를 {ability.darkGauge:integer}만큼 증가시킨다.")
            )
    );

    public static final TowerType CHAOS_SPRING = tower(
            "fantasy_chaos_spring", "혼돈의 샘", 400, 200.0, 11.0, 15.0, 20, 50,
            model("semion-td:tower/fantasy_chaos_spring", 1.0),
            List.of(
                    output("없음"),
                    note("이 타워는 직접 이동할 수 없다."),
                    dawn("라운드 시작 시, 체력 +{ability.dawnHealth:number}"),
                    dusk("라운드 시작 시, 공격력 +{ability.duskDamage:number}"),
                    dark("라운드 시작 시, 체력 +{ability.darkHealth:number}, 공격력 +{ability.darkDamage:number}, 공격 속도 +{ability.darkAttackSpeed:percent}"),
                    dark("공격 시, 대상 주위 {ability.darkSplashRadius:number}칸 이내의 적들에게 {ability.darkSplashRatio:percent}의 피해를 입힌다."),
                    dark("무작위 적 하나에게 {ability.darkBoltDamage:number}의 마법 피해를 입힌다. 내 타워가 사망하면 이 스킬의 쿨타임을 초기화한다. (쿨타임 {ability.darkBoltCooldownTicks:seconds})"),
                    dark("라운드 종료 시, 암흑기 수치를 {ability.darkGauge:integer}만큼 증가시킨다.")
            )
    );

    public static final TowerType SCALE_GUARDIAN = tower(
            "fantasy_scale_guardian", "비늘 수호자", 120, 160.0, 7.0, 8.0, 20, 30,
            model("semion-td:tower/fantasy_scale_guardian", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}, 황혼 * {ability.duskProduction:integer}"),
                    effect("황금기인 동안, 이 타워가 인컴 유닛에게 입히는 피해량 +{ability.goldenIncomeDamage:percent}"),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("황혼을 생산하는 내 타워들이 추가로 {ability.duskAllyProduction:integer}씩 더 생산한다.")
            )
    );

    public static final TowerType BLUE_SCALE_GUARDIAN = tower(
            "fantasy_blue_scale_guardian", "푸른비늘 수호자", 230, 330.0, 8.0, 18.0, 20, 35,
            model("semion-td:tower/fantasy_blue_scale_guardian", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}, 황혼 * {ability.duskProduction:integer}"),
                    effect("황금기인 동안, 이 타워가 인컴 유닛에게 입히는 피해량 +{ability.goldenIncomeDamage:percent}"),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("황혼을 생산하는 내 타워들이 추가로 {ability.duskAllyProduction:integer}씩 더 생산한다.")
            )
    );

    public static final TowerType SUN_GATEKEEPER = tower(
            "fantasy_sun_gatekeeper", "태양 문지기", 200, 320.0, 7.0, 12.0, 25, 45,
            model("semion-td:tower/fantasy_sun_gatekeeper", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    effect("공격한 적을 {ability.burnTicks:seconds}간 불태워 초당 {ability.burnRatio:percent}의 마법 피해를 입힌다. 이렇게 입힌 피해량만큼 체력을 회복한다."),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("이 타워의 공격력이 {ability.duskSelfDamagePenalty:percent} 감소한다.")
            )
    );

    public static final TowerType RADIANT_GATEKEEPER = tower(
            "fantasy_radiant_gatekeeper", "찬란한 문지기", 300, 500.0, 8.0, 20.0, 25, 50,
            model("semion-td:tower/fantasy_radiant_gatekeeper", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    effect("공격한 적을 {ability.burnTicks:seconds}간 불태워 초당 {ability.burnRatio:percent}의 마법 피해를 입힌다. 이렇게 입힌 피해량만큼 체력을 회복한다."),
                    effect("불이 붙은 적이 처치되면 주위 {ability.burnSpreadRadius:number}칸 이내의 무작위 적 하나에게 불이 옮겨 붙는다."),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("이 타워의 공격력이 {ability.duskSelfDamagePenalty:percent} 감소한다.")
            )
    );

    public static final TowerType JUDGE = tower(
            "fantasy_judge", "심판자", 450, 800.0, 9.0, 32.0, 25, 55,
            model("semion-td:tower/fantasy_judge", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    effect("라운드 시작 시 내 여명 생산량이 {ability.finalDawnProduction:integer} 이상이면, 내 모든 타워들의 사거리가 {ability.finalRange:number} 증가하고 {ability.finalDodge:percent}의 확률로 공격을 회피한다. (중첩 불가)"),
                    effect("공격한 적을 {ability.burnTicks:seconds}간 불태워 초당 {ability.burnRatio:percent}의 마법 피해를 입힌다. 이렇게 입힌 피해량만큼 체력을 회복한다."),
                    effect("불이 붙은 적이 처치되면 주위 {ability.burnSpreadRadius:number}칸 이내의 무작위 적 하나에게 불이 옮겨 붙는다."),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("이 타워의 공격력이 {ability.duskSelfDamagePenalty:percent} 감소한다.")
            )
    );

    public static final TowerType MOONLIGHT_GATEKEEPER = tower(
            "fantasy_moonlight_gatekeeper", "달빛 문지기", 200, 170.0, 9.0, 16.0, 17, 15,
            model("semion-td:tower/fantasy_moonlight_gatekeeper", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("황금기인 동안, 이 타워의 공격력이 {ability.goldenDamage:percent} 증가하고 피해를 입힌 적의 공격력을 {ability.goldenWeaken:percent} 감소시킨다. (최대 {ability.goldenWeakenMaxStacks:integer}중첩)"),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("황혼을 생산하는 내 타워들이 추가로 {ability.duskAllyProduction:integer}씩 더 생산한다.")
            )
    );

    public static final TowerType FULL_MOON_GATEKEEPER = tower(
            "fantasy_full_moon_gatekeeper", "보름달 문지기", 300, 230.0, 10.0, 28.0, 17, 15,
            model("semion-td:tower/fantasy_full_moon_gatekeeper", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("황금기인 동안, 이 타워의 공격력이 {ability.goldenDamage:percent} 증가하고 피해를 입힌 적의 공격력을 {ability.goldenWeaken:percent} 감소시킨다. (최대 {ability.goldenWeakenMaxStacks:integer}중첩)"),
                    dawn("여명을 생산하는 내 타워들이 추가로 {ability.dawnAllyProduction:integer}씩 더 생산한다."),
                    dusk("황혼을 생산하는 내 타워들이 추가로 {ability.duskAllyProduction:integer}씩 더 생산한다.")
            )
    );

    public static final TowerType ENFORCER = tower(
            "fantasy_enforcer", "집행자", 450, 320.0, 11.0, 45.0, 17, 20,
            model("semion-td:tower/fantasy_enforcer", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("라운드 시작 시 내 황혼 생산량이 {ability.finalDuskProduction:integer} 이상이면, 내 모든 타워들의 최대 체력이 {ability.finalMaxHealth:percent} 증가하고 {ability.finalBonusHitChance:percent}의 확률로 {ability.finalBonusHitDamage:percent}의 추가 피해를 입힌다. (중첩 불가)"),
                    effect("공격 시, 같은 대상에게 입히는 피해가 {ability.rampDamage:percent}씩, 최대 {ability.rampDamageCap:percent}까지 증가한다."),
                    effect("대상이 처치되면 이번 라운드 동안 공격력이 {ability.killDamage:percent} 증가한다."),
                    dawn("이 타워의 공격력이 {ability.dawnSelfDamagePenalty:percent} 감소한다."),
                    dusk("황혼을 생산하는 내 타워들이 추가로 {ability.duskAllyProduction:integer}씩 더 생산한다.")
            )
    );

    public static final TowerType DIMENSION_WING = tower(
            "fantasy_dimension_wing", "차원날개", 800, 300.0, 10.0, 80.0, 17, 15,
            model("semion-td:tower/fantasy_dimension_wing", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    note("이 타워는 하나만 건설할 수 있다."),
                    effect("공격 시, 서로 다른 적 {ability.attackHits:integer}명에게 각각 ({ability.attackDamageRatio*100:number}+생산 중인 황혼*{ability.attackDamagePerDusk*100:number})%의 마법 피해를 입힌다. 적이 모자라면 같은 적을 다시 공격한다."),
                    dawn("피해를 입히면 다음 피해를 {ability.dawnWardDamage:integer}로 줄여 받는 보호막을 얻는다. (최대 {ability.dawnWardMaxStacks:integer}중첩) 보호막이 최대 중첩일 때는 이 효과를 다른 무작위 내 타워 하나에게 전이한다."),
                    dusk("체력이 {ability.duskBlinkHealthRatio:percent} 이하가 되면 뒤로 {ability.duskBlinkDistance:number}칸 순간이동하며 {ability.duskBlinkHiddenTicks:seconds}간 어그로 수치가 0이 된다. 있던 자리 주위 {ability.duskBlinkRadius:number}칸 이내의 적들에게 {ability.duskBlinkDamageRatio:percent}의 피해를 입힌다. (쿨타임 {ability.duskBlinkCooldownTicks:seconds})")
            )
    );

    public static final TowerType WAXSCALE = tower(
            "fantasy_waxscale", "밀랍비늘", 700, 500.0, 12.0, 30.0, 15, 60,
            model("semion-td:tower/fantasy_waxscale", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}"),
                    note("이 타워는 하나만 건설할 수 있다."),
                    effect("라운드 시작 시, 이번 라운드 동안 최대 체력이 (생산 중인 여명*{ability.healthPerDawn:number})만큼 증가한다."),
                    dawn("공격받은 후 이번 라운드 동안 받는 피해가 {ability.dawnHarden:percent} 감소한다. (최대 {ability.dawnHardenMaxStacks:integer}중첩)"),
                    dawn("이 타워가 사망하면 가장 가까운 내 타워 하나에게 이 타워 최대 체력의 {ability.dawnLegacyHealthRatio:percent}를 부여한다. 이 효과는 계속해서 옮겨갈 수 있다."),
                    dusk("공격 시, 대상 주위 {ability.duskSlowRadius:number}칸 이내의 적들의 이동 속도와 공격 속도를 {ability.duskSlowTicks:seconds}간 {ability.duskSlow:percent} 감소시킨다. (최대 {ability.duskSlowMaxStacks:integer}중첩)")
            )
    );

    public static final TowerType OWL = tower(
            "fantasy_owl", "올빼미", 150, 110.0, 8.0, 7.0, 13, 10,
            model("semion-td:tower/fantasy_owl", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("라운드 종료 시, 이 타워가 생산하는 시기를 변경한다."),
                    dawn("이전 라운드가 황혼이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.dawnSwitchAttackSpeed:percent} (중첩 불가)"),
                    dusk("이전 라운드가 여명이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.duskSwitchAttackSpeed:percent} (중첩 불가)")
            )
    );

    public static final TowerType HOURGLASS_OWL = tower(
            "fantasy_hourglass_owl", "모래시계 올빼미", 260, 200.0, 9.0, 9.0, 11, 10,
            model("semion-td:tower/fantasy_hourglass_owl", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("라운드 종료 시, 이 타워가 생산하는 시기를 변경한다."),
                    effect("공격 시, 가까운 다른 대상을 추가로 {ability.extraTargets:integer}회 공격한다."),
                    dawn("이전 라운드가 황혼이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.dawnSwitchAttackSpeed:percent} (중첩 불가), '빛나는 샘의 요정' {ability.dawnSummonFairies:integer}기를 소환한다. (생산 없음)"),
                    dusk("이전 라운드가 여명이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.duskSwitchAttackSpeed:percent} (중첩 불가), 가까운 다른 대상을 추가로 {ability.duskExtraTargets:integer}회 더 공격한다.")
            )
    );

    public static final TowerType ARCHITECT = tower(
            "fantasy_architect", "아키텍트", 330, 300.0, 11.0, 17.5, 10, 15,
            model("semion-td:tower/fantasy_architect", 1.0),
            List.of(
                    output("황혼 * {ability.duskProduction:integer}"),
                    effect("라운드 종료 시, 이 타워가 생산하는 시기가 변경되고 암흑기 수치가 {ability.settleDarknessDrain:integer} 감소한다."),
                    effect("공격 시, 가까운 다른 대상을 추가로 {ability.extraTargets:integer}회 공격한다."),
                    effect("피해를 입히면 이번 라운드 동안 공격력이 {ability.hitDamage:integer} 증가한다. (최대 +{ability.hitDamageMax:integer})"),
                    dawn("이전 라운드가 황혼이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.dawnSwitchAttackSpeed:percent} (중첩 불가), '빛나는 샘의 요정' {ability.dawnSummonFairies:integer}기를 소환한다. (생산 없음)"),
                    dawn("피해를 입히면 이번 라운드 동안 최대 체력이 {ability.dawnHitHealth:integer} 증가한다. (최대 +{ability.dawnHitHealthMax:integer})"),
                    dusk("이전 라운드가 여명이거나 황금기였다면, 라운드 시작 시 공격 속도 +{ability.duskSwitchAttackSpeed:percent} (중첩 불가), 가까운 다른 대상을 추가로 {ability.duskExtraTargets:integer}회 더 공격한다."),
                    dusk("피해를 입혀 증가하는 공격력의 최대치가 +{ability.duskHitDamageMax:integer}이 된다.")
            )
    );

    public static final TowerType NATURE_DEER = tower(
            "fantasy_nature_deer", "자연의 사슴", 150, 130.0, 7.0, 9.0, 17, 20,
            model("semion-td:tower/fantasy_nature_deer", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}, 황혼 * {ability.duskProduction:integer}"),
                    effect("공격할 때마다 네 뿔의 효과가 차례로 발동한다."),
                    effect("여명의 뿔 : 최대 체력의 {ability.hornHeal:percent} 만큼 체력을 회복한다."),
                    effect("황혼의 뿔 : 대상 주위 {ability.hornSplashRadius:number}칸 이내의 다른 적들에게 {ability.hornSplash:percent}의 피해를 입힌다."),
                    effect("황금의 뿔 : 대상에게 {ability.hornDamage:percent}의 추가 피해를 입힌다."),
                    effect("암흑의 뿔 : 대상이 받는 피해를 {ability.hornVulnerabilityTicks:seconds}간 {ability.hornVulnerability:percent} 증가시킨다. (중첩 불가)"),
                    dawn("라운드 종료 시, 여명의 뿔의 회복량이 영구히 {ability.hornHealStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dusk("라운드 종료 시, 황혼의 뿔의 피해량이 영구히 {ability.hornSplashStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    golden("라운드 종료 시, 황금의 뿔의 추가 피해량이 영구히 {ability.hornDamageStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dark("라운드 종료 시, 암흑의 뿔의 받는 피해 증가량이 영구히 {ability.hornVulnerabilityStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)")
            )
    );

    public static final TowerType LAKE_DEER = tower(
            "fantasy_lake_deer", "대호수의 뿔사슴", 260, 260.0, 8.0, 17.0, 17, 20,
            model("semion-td:tower/fantasy_lake_deer", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}, 황혼 * {ability.duskProduction:integer}"),
                    effect("공격할 때마다 네 뿔의 효과가 차례로 발동한다."),
                    effect("여명의 뿔 : 최대 체력의 {ability.hornHeal:percent} 만큼 체력을 회복한다."),
                    effect("황혼의 뿔 : 대상 주위 {ability.hornSplashRadius:number}칸 이내의 다른 적들에게 {ability.hornSplash:percent}의 피해를 입힌다."),
                    effect("황금의 뿔 : 대상에게 {ability.hornDamage:percent}의 추가 피해를 입힌다."),
                    effect("암흑의 뿔 : 대상이 받는 피해를 {ability.hornVulnerabilityTicks:seconds}간 {ability.hornVulnerability:percent} 증가시킨다. (중첩 불가)"),
                    dawn("라운드 종료 시, 여명의 뿔의 회복량이 영구히 {ability.hornHealStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dusk("라운드 종료 시, 황혼의 뿔의 피해량이 영구히 {ability.hornSplashStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    golden("라운드 종료 시, 황금의 뿔의 추가 피해량이 영구히 {ability.hornDamageStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dark("라운드 종료 시, 암흑의 뿔의 받는 피해 증가량이 영구히 {ability.hornVulnerabilityStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)")
            )
    );

    public static final TowerType ARGOS = tower(
            "fantasy_argos", "아르고스", 330, 450.0, 9.0, 28.0, 16, 25,
            model("semion-td:tower/fantasy_argos", 1.0),
            List.of(
                    output("여명 * {ability.dawnProduction:integer}, 황혼 * {ability.duskProduction:integer}"),
                    effect("공격할 때마다 네 뿔의 효과가 차례로 발동한다."),
                    effect("여명의 뿔 : 최대 체력의 {ability.hornHeal:percent} 만큼 체력을 회복한다."),
                    effect("황혼의 뿔 : 대상 주위 {ability.hornSplashRadius:number}칸 이내의 다른 적들에게 {ability.hornSplash:percent}의 피해를 입힌다."),
                    effect("황금의 뿔 : 대상에게 {ability.hornDamage:percent}의 추가 피해를 입힌다."),
                    effect("암흑의 뿔 : 대상이 받는 피해를 {ability.hornVulnerabilityTicks:seconds}간 {ability.hornVulnerability:percent} 증가시킨다. (중첩 불가)"),
                    dawn("라운드 종료 시, 여명의 뿔의 회복량이 영구히 {ability.hornHealStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dusk("라운드 종료 시, 황혼의 뿔의 피해량이 영구히 {ability.hornSplashStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    golden("라운드 종료 시, 황금의 뿔의 추가 피해량이 영구히 {ability.hornDamageStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    dark("라운드 종료 시, 암흑의 뿔의 받는 피해 증가량이 영구히 {ability.hornVulnerabilityStep:percent} 증가한다. (최대 {ability.hornMaxStacks:integer}중첩)"),
                    effect("네 시기를 모두 겪으면, 공격할 때마다 네 뿔의 효과를 모두 발동하고 매 라운드 종료 시 최대 체력이 {ability.awakenHealth:integer}, 공격력이 {ability.awakenDamage:integer} 영구히 증가한다.")
            )
    );

    private static final List<TowerType> ALL = List.of(
            COLORLESS_FAIRY, SPRING_FAIRY, RADIANT_SPRING_FAIRY, STAR_FAIRY, DUSK_STAR_FAIRY,
            LIFE_SPRING, GUARDIAN_SPRING, SUN_SPRING, STORM_SPRING, RAGNAROK_SPRING, PITCH_BLACK_SPRING, CHAOS_SPRING,
            SCALE_GUARDIAN, BLUE_SCALE_GUARDIAN, SUN_GATEKEEPER, RADIANT_GATEKEEPER, JUDGE,
            MOONLIGHT_GATEKEEPER, FULL_MOON_GATEKEEPER, ENFORCER, DIMENSION_WING, WAXSCALE,
            OWL, HOURGLASS_OWL, ARCHITECT, NATURE_DEER, LAKE_DEER, ARGOS
    );
    private static final Set<String> GUARDIAN_IDS = Stream.of(
            SCALE_GUARDIAN, BLUE_SCALE_GUARDIAN, SUN_GATEKEEPER, RADIANT_GATEKEEPER, JUDGE,
            MOONLIGHT_GATEKEEPER, FULL_MOON_GATEKEEPER, ENFORCER
    ).map(TowerType::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> SPRING_IDS = Stream.of(
            LIFE_SPRING, GUARDIAN_SPRING, SUN_SPRING, STORM_SPRING, RAGNAROK_SPRING, PITCH_BLACK_SPRING, CHAOS_SPRING
    ).map(TowerType::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> OWL_IDS = Stream.of(OWL, HOURGLASS_OWL, ARCHITECT)
            .map(TowerType::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> DEER_IDS = Stream.of(NATURE_DEER, LAKE_DEER, ARGOS)
            .map(TowerType::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> IDS = ALL.stream().map(TowerType::id).collect(Collectors.toUnmodifiableSet());

    static {
        ALL.forEach(type -> TowerDescriptionRegistry.registerTemplate(type, type.description()));
    }

    private FantasyTowers() {
    }

    public static List<TowerType> all() {
        return ALL;
    }

    public static boolean isFantasyTower(TowerType type) {
        return type != null && IDS.contains(type.id());
    }

    public static boolean isSpring(TowerType type) {
        return type != null && SPRING_IDS.contains(type.id());
    }

    public static boolean isDimensionWing(TowerType type) {
        return type != null && DIMENSION_WING.id().equals(type.id());
    }

    public static boolean isWaxscale(TowerType type) {
        return type != null && WAXSCALE.id().equals(type.id());
    }

    /** 라운드마다 생산하는 시기가 바뀌는 타워. */
    public static boolean isOwl(TowerType type) {
        return type != null && OWL_IDS.contains(type.id());
    }

    /** 겪은 시기마다 뿔이 영구히 강해지는 타워. */
    public static boolean isDeer(TowerType type) {
        return type != null && DEER_IDS.contains(type.id());
    }

    /** 한 명이 종류마다 하나만 놓을 수 있는 타워. */
    public static boolean isUnique(TowerType type) {
        return isDimensionWing(type) || isWaxscale(type);
    }

    /** 비늘 수호자에서 갈라지는 타워. */
    public static boolean isGuardian(TowerType type) {
        return type != null && GUARDIAN_IDS.contains(type.id());
    }

    private static EntityVisual model(String modelId, double scale) {
        // 알레이는 판정용 기본 개체이고, 플레이어에게는 Blockbench 모델이 보입니다.
        return EntityVisual.builder(byId(EntityTypes.ALLAY)).blockbenchModel(modelId).scale(scale).build();
    }
}
