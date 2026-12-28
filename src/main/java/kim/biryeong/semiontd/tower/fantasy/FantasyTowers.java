package kim.biryeong.semiontd.tower.fantasy;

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

/** 판타지 빌더의 타워. 무색 요정, 생명의 샘, 비늘 수호자는 시기별 갈래로 나뉘고, 차원날개와 밀랍비늘은 하나씩만 놓을 수 있습니다. */
public final class FantasyTowers {
    /** 단계별 결정 모델. {@code tools/fantasy-models/generate.mjs}로 만듭니다. */
    public static final String COLORLESS_MODEL = "semion-td:tower/fantasy_colorless_crystal";
    public static final String SPRING_MODEL = "semion-td:tower/fantasy_spring_crystal";
    public static final String RADIANT_SPRING_MODEL = "semion-td:tower/fantasy_radiant_spring_crystal";
    public static final String STAR_MODEL = "semion-td:tower/fantasy_star_crystal";
    public static final String DUSK_STAR_MODEL = "semion-td:tower/fantasy_dusk_star_crystal";

    public static final TowerType COLORLESS_FAIRY = tower(
            "fantasy_colorless_fairy", "무색 요정", 20, 30.0, 5.0, 3.0, 20, 10,
            model(COLORLESS_MODEL, 0.75),
            List.of(
                    "<gray>샘의 요정이나 별의 요정으로 성장합니다.</gray>",
                    "<yellow>[여명]</yellow> <green>라운드 동안 체력 +{ability.dawnHealth:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 공격력 +{ability.duskDamage:number}</green>"
            )
    );

    public static final TowerType SPRING_FAIRY = tower(
            "fantasy_spring_fairy", "샘의 요정", 60, 100.0, 5.0, 5.0, 17, 15,
            model(SPRING_MODEL, 0.85),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>여명을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType RADIANT_SPRING_FAIRY = tower(
            "fantasy_radiant_spring_fairy", "빛나는 샘의 요정", 110, 170.0, 6.0, 12.5, 17, 20,
            model(RADIANT_SPRING_MODEL, 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<yellow>[여명]</yellow> <green>받는 피해 {ability.dawnDamageReduction:percent} 감소. 여명을 생산하는 내 타워당 {ability.dawnDamageReductionPerTower:percent}씩 추가 (최대 +{ability.dawnDamageReductionCap:percent})</green>",
                    "<light_purple>[황혼]</light_purple> <green>여명을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType STAR_FAIRY = tower(
            "fantasy_star_fairy", "별의 요정", 60, 70.0, 5.0, 10.0, 17, 10,
            model(STAR_MODEL, 0.85),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>황혼을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType DUSK_STAR_FAIRY = tower(
            "fantasy_dusk_star_fairy", "어스름 별의 요정", 110, 120.0, 6.0, 17.5, 15, 10,
            model(DUSK_STAR_MODEL, 1.0),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>황혼을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>공격 시 대상 주위 {ability.duskSplashRadius:blocks}의 적에게 {ability.duskSplashRatio:percent} 피해. 황혼을 생산하는 내 타워당 {ability.duskSplashRatioPerTower:percent}씩 추가 (최대 +{ability.duskSplashRatioCap:percent})</green>"
            )
    );

    // 샘 모델은 폭 1.4칸입니다. tools/fantasy-models/springs.mjs로 만듭니다.
    public static final TowerType LIFE_SPRING = tower(
            "fantasy_life_spring", "생명의 샘", 80, 100.0, 7.0, 5.0, 29, 20,
            model("semion-td:tower/fantasy_life_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다. 보호, 폭풍, 칠흑의 샘으로 성장합니다.</gray>",
                    "<yellow>[여명]</yellow> <green>사거리 안에서 체력이 가장 낮은 다친 타워의 체력을 {ability.dawnHealAmount:number} + 잃은 체력의 {ability.dawnHealMissingRatio:percent} 회복 (재사용 {ability.dawnHealCooldownTicks:seconds})</green>",
                    "<light_purple>[황혼]</light_purple> <green>사거리 안에서 체력이 가장 낮은 적 하나에게 {ability.duskStrikeDamage:number} + 잃은 체력의 {ability.duskStrikeMissingRatio:percent} 피해 (재사용 {ability.duskStrikeCooldownTicks:seconds})</green>"
            )
    );

    public static final TowerType GUARDIAN_SPRING = tower(
            "fantasy_guardian_spring", "보호의 샘", 220, 400.0, 7.0, 12.5, 33, 50,
            model("semion-td:tower/fantasy_guardian_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>사거리 안에서 체력이 가장 낮은 다친 타워의 체력을 {ability.dawnHealAmount:number} + 잃은 체력의 {ability.dawnHealMissingRatio:percent} 회복 (재사용 {ability.dawnHealCooldownTicks:seconds})</green>",
                    "<yellow>[여명]</yellow> <green>자신이 받는 피해 {ability.dawnDamageReduction:percent} 감소</green>",
                    "<yellow>[여명]</yellow> <green>라운드 시작 때 {ability.dawnAuraRadius:blocks} 안의 다른 내 타워가 받는 피해 {ability.dawnAuraDamageReduction:percent} 감소 (최대 {ability.dawnAuraMaxStacks:integer}중첩)</green>",
                    "<light_purple>[황혼]</light_purple> <green>사거리 안에서 체력이 가장 낮은 적 하나에게 {ability.duskStrikeDamage:number} + 잃은 체력의 {ability.duskStrikeMissingRatio:percent} 피해 (재사용 {ability.duskStrikeCooldownTicks:seconds})</green>",
                    "<light_purple>[황혼]</light_purple> <green>맞은 적이 받는 피해 +{ability.duskStrikeVulnerability:percent} ({ability.duskStrikeVulnerabilityTicks:seconds})</green>"
            )
    );

    public static final TowerType SUN_SPRING = tower(
            "fantasy_sun_spring", "태양이 깃든 샘", 360, 600.0, 7.0, 22.5, 33, 55,
            model("semion-td:tower/fantasy_sun_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>사거리 안에서 체력이 가장 낮은 다친 타워의 체력을 {ability.dawnHealAmount:number} + 잃은 체력의 {ability.dawnHealMissingRatio:percent} 회복 (재사용 {ability.dawnHealCooldownTicks:seconds})</green>",
                    "<yellow>[여명]</yellow> <green>자신이 받는 피해 {ability.dawnDamageReduction:percent} 감소</green>",
                    "<yellow>[여명]</yellow> <green>라운드 시작 때 {ability.dawnAuraRadius:blocks} 안의 다른 내 타워가 받는 피해 {ability.dawnAuraDamageReduction:percent} 감소, 최대 체력 +{ability.dawnAuraMaxHealth:percent} (최대 {ability.dawnAuraMaxStacks:integer}중첩)</green>",
                    "<light_purple>[황혼]</light_purple> <green>사거리 안에서 체력이 가장 낮은 적 {ability.duskStrikeTargets:integer}마리에게 {ability.duskStrikeDamage:number} + 잃은 체력의 {ability.duskStrikeMissingRatio:percent} 피해 (재사용 {ability.duskStrikeCooldownTicks:seconds})</green>",
                    "<light_purple>[황혼]</light_purple> <green>맞은 적이 받는 피해 +{ability.duskStrikeVulnerability:percent} ({ability.duskStrikeVulnerabilityTicks:seconds})</green>"
            )
    );

    public static final TowerType STORM_SPRING = tower(
            "fantasy_storm_spring", "폭풍의 샘", 250, 200.0, 9.0, 25.0, 15, 25,
            model("semion-td:tower/fantasy_storm_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>피해를 받으면 {ability.dawnRetaliationChance:percent} 확률로 공격한 적에게 {ability.dawnRetaliationDamage:number} + 내 황혼 생산량의 {ability.dawnRetaliationPerDusk:percent} 피해</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드의 첫 공격이 대상 자리 {ability.duskBurnRadius:blocks}에 {ability.duskBurnTicks:seconds} 동안 불타는 장판 생성. 장판 위의 모든 적에게 초당 {ability.duskBurnDamage:number} 마법 피해 (중첩 불가)</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 황혼을 생산하는 내 타워의 공격력 +{ability.duskAllyDamage:percent}</green>"
            )
    );

    public static final TowerType RAGNAROK_SPRING = tower(
            "fantasy_ragnarok_spring", "라그나로크의 샘", 400, 300.0, 9.0, 50.0, 15, 25,
            model("semion-td:tower/fantasy_ragnarok_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>피해를 받으면 {ability.dawnRetaliationChance:percent} 확률로 공격한 적에게 {ability.dawnRetaliationDamage:number} + 내 황혼 생산량의 {ability.dawnRetaliationPerDusk:percent} 피해, {ability.dawnRetaliationStunTicks:seconds} 기절</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드의 첫 공격이 대상 자리 {ability.duskBurnRadius:blocks}에 {ability.duskBurnTicks:seconds} 동안 불타는 장판 생성. 장판 위의 모든 적에게 초당 {ability.duskBurnDamage:number} 마법 피해 (중첩 불가)</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 황혼을 생산하는 내 타워의 공격력 +{ability.duskAllyDamage:percent}, 공격 속도 +{ability.duskAllyAttackSpeed:percent}</green>"
            )
    );

    public static final TowerType PITCH_BLACK_SPRING = tower(
            "fantasy_pitch_black_spring", "칠흑의 샘", 300, 100.0, 7.0, 5.0, 29, 20,
            model("semion-td:tower/fantasy_pitch_black_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<yellow>[여명]</yellow> <green>라운드 동안 체력 +{ability.dawnHealth:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 공격력 +{ability.duskDamage:number}</green>",
                    "<red>[암흑기]</red> <green>라운드 동안 체력 +{ability.darkHealth:number}, 공격력 +{ability.darkDamage:number}, 공격 속도 +{ability.darkAttackSpeed:percent}</green>",
                    "<red>[암흑기]</red> <green>공격 시 대상 주위 {ability.darkSplashRadius:blocks}의 적에게 {ability.darkSplashRatio:percent} 피해</green>",
                    "<red>[암흑기]</red> <green>라운드가 끝나면 암흑기 수치 +{ability.darkGauge:integer}</green>"
            )
    );

    public static final TowerType CHAOS_SPRING = tower(
            "fantasy_chaos_spring", "혼돈의 샘", 400, 200.0, 9.0, 15.0, 20, 50,
            model("semion-td:tower/fantasy_chaos_spring", 1.0),
            List.of(
                    "<gray>움직이지 않습니다.</gray>",
                    "<yellow>[여명]</yellow> <green>라운드 동안 체력 +{ability.dawnHealth:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 공격력 +{ability.duskDamage:number}</green>",
                    "<red>[암흑기]</red> <green>라운드 동안 체력 +{ability.darkHealth:number}, 공격력 +{ability.darkDamage:number}, 공격 속도 +{ability.darkAttackSpeed:percent}</green>",
                    "<red>[암흑기]</red> <green>공격 시 대상 주위 {ability.darkSplashRadius:blocks}의 적에게 {ability.darkSplashRatio:percent} 피해</green>",
                    "<red>[암흑기]</red> <green>레인의 무작위 적 하나에게 {ability.darkBoltDamage:number} 마법 피해 (재사용 {ability.darkBoltCooldownTicks:seconds}, 내 타워가 쓰러지면 초기화)</green>",
                    "<red>[암흑기]</red> <green>라운드가 끝나면 암흑기 수치 +{ability.darkGauge:integer}</green>"
            )
    );

    public static final TowerType SCALE_GUARDIAN = tower(
            "fantasy_scale_guardian", "비늘 수호자", 120, 160.0, 5.0, 8.0, 20, 30,
            model("semion-td:tower/fantasy_scale_guardian", 1.0),
            List.of(
                    "<gray>푸른비늘 수호자, 태양 문지기, 달빛 문지기로 성장합니다.</gray>",
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow>, <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<gold>[황금기]</gold> <green>인컴 유닛에게 입히는 피해 +{ability.goldenIncomeDamage:percent}</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워의 황혼 생산 +{ability.duskAllyProduction:integer}</green>"
            )
    );

    public static final TowerType BLUE_SCALE_GUARDIAN = tower(
            "fantasy_blue_scale_guardian", "푸른비늘 수호자", 230, 330.0, 6.0, 18.0, 20, 35,
            model("semion-td:tower/fantasy_blue_scale_guardian", 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow>, <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<gold>[황금기]</gold> <green>인컴 유닛에게 입히는 피해 +{ability.goldenIncomeDamage:percent}</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워의 황혼 생산 +{ability.duskAllyProduction:integer}</green>"
            )
    );

    public static final TowerType SUN_GATEKEEPER = tower(
            "fantasy_sun_gatekeeper", "태양 문지기", 200, 320.0, 5.0, 12.0, 25, 45,
            model("semion-td:tower/fantasy_sun_gatekeeper", 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<green>공격한 적을 {ability.burnTicks:seconds} 동안 태워 초당 공격 피해의 {ability.burnRatio:percent} 마법 피해. 화상 피해만큼 체력 회복</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<yellow>[여명]</yellow> <red>황혼을 생산하는 내 타워의 공격력 -{ability.dawnDuskTowerDamagePenalty:percent} (중첩 불가)</red>",
                    "<light_purple>[황혼]</light_purple> <red>자신의 공격력 -{ability.duskSelfDamagePenalty:percent}</red>"
            )
    );

    public static final TowerType RADIANT_GATEKEEPER = tower(
            "fantasy_radiant_gatekeeper", "찬란한 문지기", 300, 500.0, 6.0, 20.0, 25, 50,
            model("semion-td:tower/fantasy_radiant_gatekeeper", 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<green>공격한 적을 {ability.burnTicks:seconds} 동안 태워 초당 공격 피해의 {ability.burnRatio:percent} 마법 피해. 화상 피해만큼 체력 회복</green>",
                    "<green>불붙은 적이 처치되면 {ability.burnSpreadRadius:blocks} 안의 무작위 적 하나에게 옮겨붙음</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<yellow>[여명]</yellow> <red>황혼을 생산하는 내 타워의 공격력 -{ability.dawnDuskTowerDamagePenalty:percent} (중첩 불가)</red>",
                    "<light_purple>[황혼]</light_purple> <red>자신의 공격력 -{ability.duskSelfDamagePenalty:percent}</red>"
            )
    );

    public static final TowerType JUDGE = tower(
            "fantasy_judge", "심판자", 450, 800.0, 7.0, 32.0, 25, 55,
            model("semion-td:tower/fantasy_judge", 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<green>웨이브 시작 때 내 여명 생산량이 {ability.finalDawnProduction:integer} 이상이면 내 모든 타워의 사거리 +{ability.finalRange:number}, {ability.finalDodge:percent} 확률로 공격 회피 (중첩 불가)</green>",
                    "<green>공격한 적을 {ability.burnTicks:seconds} 동안 태워 초당 공격 피해의 {ability.burnRatio:percent} 마법 피해. 화상 피해만큼 체력 회복</green>",
                    "<green>불붙은 적이 처치되면 {ability.burnSpreadRadius:blocks} 안의 무작위 적 하나에게 옮겨붙음</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<yellow>[여명]</yellow> <red>황혼을 생산하는 내 타워의 공격력 -{ability.dawnDuskTowerDamagePenalty:percent} (중첩 불가)</red>",
                    "<light_purple>[황혼]</light_purple> <red>자신의 공격력 -{ability.duskSelfDamagePenalty:percent}</red>"
            )
    );

    public static final TowerType MOONLIGHT_GATEKEEPER = tower(
            "fantasy_moonlight_gatekeeper", "달빛 문지기", 200, 170.0, 7.0, 16.0, 17, 15,
            model("semion-td:tower/fantasy_moonlight_gatekeeper", 1.0),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<gold>[황금기]</gold> <green>공격력 +{ability.goldenDamage:percent}. 피해를 입힌 적의 공격력 {ability.goldenWeaken:percent} 감소 (최대 {ability.goldenWeakenMaxStacks:integer}중첩)</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워의 황혼 생산 +{ability.duskAllyProduction:integer}</green>"
            )
    );

    public static final TowerType FULL_MOON_GATEKEEPER = tower(
            "fantasy_full_moon_gatekeeper", "보름달 문지기", 300, 230.0, 8.0, 28.0, 17, 15,
            model("semion-td:tower/fantasy_full_moon_gatekeeper", 1.0),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<gold>[황금기]</gold> <green>공격력 +{ability.goldenDamage:percent}. 피해를 입힌 적의 공격력 {ability.goldenWeaken:percent} 감소 (최대 {ability.goldenWeakenMaxStacks:integer}중첩)</green>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워의 여명 생산 +{ability.dawnAllyProduction:integer}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워의 황혼 생산 +{ability.duskAllyProduction:integer}</green>"
            )
    );

    public static final TowerType ENFORCER = tower(
            "fantasy_enforcer", "집행자", 450, 320.0, 9.0, 45.0, 17, 20,
            model("semion-td:tower/fantasy_enforcer", 1.0),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<green>웨이브 시작 때 내 황혼 생산량이 {ability.finalDuskProduction:integer} 이상이면 내 모든 타워의 최대 체력 +{ability.finalMaxHealth:percent}, 공격 시 {ability.finalBonusHitChance:percent} 확률로 피해 +{ability.finalBonusHitDamage:percent} (중첩 불가)</green>",
                    "<green>같은 적을 공격할 때마다 피해 +{ability.rampDamage:percent} (최대 +{ability.rampDamageCap:percent})</green>",
                    "<green>적을 처치하면 이번 라운드 동안 공격력 +{ability.killDamage:percent}</green>",
                    "<yellow>[여명]</yellow> <red>자신의 공격력 -{ability.dawnSelfDamagePenalty:percent}</red>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워의 황혼 생산 +{ability.duskAllyProduction:integer}</green>",
                    "<light_purple>[황혼]</light_purple> <red>여명을 생산하는 내 타워의 최대 체력 -{ability.duskDawnTowerHealthPenalty:percent} (중첩 불가)</red>"
            )
    );

    public static final TowerType DIMENSION_WING = tower(
            "fantasy_dimension_wing", "차원날개", 800, 300.0, 8.0, 70.0, 17, 15,
            model("semion-td:tower/fantasy_dimension_wing", 1.0),
            List.of(
                    "<gold>하나만 건설 가능</gold>",
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<green>공격 시 공격력의 {ability.attackDamageRatio:percent} + 내 황혼 생산 1당 {ability.attackDamagePerDusk:percent}의 마법 피해를 {ability.attackHits:integer}회에 나누어 입힘</green>",
                    "<yellow>[여명]</yellow> <green>피해를 줄 때마다 다음 피해를 {ability.dawnWardDamage:integer}로 줄이는 보호막 획득 (최대 {ability.dawnWardMaxStacks:integer}중첩). 가득 차면 다른 무작위 내 타워에게 부여</green>",
                    "<light_purple>[황혼]</light_purple> <green>체력 {ability.duskBlinkHealthRatio:percent} 이하에서 피해를 받으면 뒤로 {ability.duskBlinkDistance:blocks} 순간이동, {ability.duskBlinkHiddenTicks:seconds} 동안 어그로 0. 있던 자리 주위 {ability.duskBlinkRadius:blocks}의 적에게 공격력의 {ability.duskBlinkDamageRatio:percent} 피해 (재사용 {ability.duskBlinkCooldownTicks:seconds})</green>"
            )
    );

    public static final TowerType WAXSCALE = tower(
            "fantasy_waxscale", "밀랍비늘", 700, 500.0, 12.0, 30.0, 15, 15,
            model("semion-td:tower/fantasy_waxscale", 1.0),
            List.of(
                    "<gold>하나만 건설 가능</gold>",
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<green>라운드 동안 내 여명 생산 1당 최대 체력 +{ability.healthPerDawn:number}</green>",
                    "<yellow>[여명]</yellow> <green>공격받을 때마다 라운드 동안 받는 피해 {ability.dawnHarden:percent} 감소 (최대 {ability.dawnHardenMaxStacks:integer}중첩)</green>",
                    "<yellow>[여명]</yellow> <green>쓰러지면 체력 비율이 가장 낮은 내 타워에게 이 타워 최대 체력의 {ability.dawnLegacyHealthRatio:percent} 부여. 받은 타워가 쓰러지면 다시 옮겨감</green>",
                    "<light_purple>[황혼]</light_purple> <green>공격 시 대상 주위 {ability.duskSlowRadius:blocks}의 적 이동 속도와 공격 속도 {ability.duskSlowTicks:seconds} 동안 {ability.duskSlow:percent} 감소 (최대 {ability.duskSlowMaxStacks:integer}중첩)</green>"
            )
    );

    private static final List<TowerType> ALL = List.of(
            COLORLESS_FAIRY, SPRING_FAIRY, RADIANT_SPRING_FAIRY, STAR_FAIRY, DUSK_STAR_FAIRY,
            LIFE_SPRING, GUARDIAN_SPRING, SUN_SPRING, STORM_SPRING, RAGNAROK_SPRING, PITCH_BLACK_SPRING, CHAOS_SPRING,
            SCALE_GUARDIAN, BLUE_SCALE_GUARDIAN, SUN_GATEKEEPER, RADIANT_GATEKEEPER, JUDGE,
            MOONLIGHT_GATEKEEPER, FULL_MOON_GATEKEEPER, ENFORCER, DIMENSION_WING, WAXSCALE
    );
    private static final Set<String> GUARDIAN_IDS = Stream.of(
            SCALE_GUARDIAN, BLUE_SCALE_GUARDIAN, SUN_GATEKEEPER, RADIANT_GATEKEEPER, JUDGE,
            MOONLIGHT_GATEKEEPER, FULL_MOON_GATEKEEPER, ENFORCER
    ).map(TowerType::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> SPRING_IDS = Stream.of(
            LIFE_SPRING, GUARDIAN_SPRING, SUN_SPRING, STORM_SPRING, RAGNAROK_SPRING, PITCH_BLACK_SPRING, CHAOS_SPRING
    ).map(TowerType::id).collect(Collectors.toUnmodifiableSet());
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
