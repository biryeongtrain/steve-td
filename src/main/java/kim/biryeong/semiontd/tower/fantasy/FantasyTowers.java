package kim.biryeong.semiontd.tower.fantasy;

import static kim.biryeong.semiontd.tower.catalog.ProductionTowerDefinitions.tower;
import static kim.biryeong.semiontd.util.EntityTypeUtil.byId;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import kim.biryeong.semiontd.entity.visual.EntityVisual;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.description.TowerDescriptionRegistry;
import net.minecraft.world.entity.EntityTypes;

/** 판타지 빌더의 타워. 무색 요정이 여명(샘)과 황혼(별) 루트로 갈라집니다. */
public final class FantasyTowers {
    /** 단계별 결정 모델. {@code tools/fantasy-models/generate.mjs}로 만듭니다. */
    public static final String COLORLESS_MODEL = "semion-td:tower/fantasy_colorless_crystal";
    public static final String SPRING_MODEL = "semion-td:tower/fantasy_spring_crystal";
    public static final String RADIANT_SPRING_MODEL = "semion-td:tower/fantasy_radiant_spring_crystal";
    public static final String STAR_MODEL = "semion-td:tower/fantasy_star_crystal";
    public static final String DUSK_STAR_MODEL = "semion-td:tower/fantasy_dusk_star_crystal";

    public static final TowerType COLORLESS_FAIRY = tower(
            "fantasy_colorless_fairy", "무색 요정", 20, 30.0, 5.0, 3.0, 20, 10,
            crystal(COLORLESS_MODEL, 0.75),
            List.of(
                    "<gray>샘의 요정이나 별의 요정으로 성장합니다.</gray>",
                    "<yellow>[여명]</yellow> <green>라운드 동안 체력 +{ability.dawnHealth:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>라운드 동안 공격력 +{ability.duskDamage:number}</green>"
            )
    );

    public static final TowerType SPRING_FAIRY = tower(
            "fantasy_spring_fairy", "샘의 요정", 60, 100.0, 5.0, 5.0, 17, 15,
            crystal(SPRING_MODEL, 0.85),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>여명을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType RADIANT_SPRING_FAIRY = tower(
            "fantasy_radiant_spring_fairy", "빛나는 샘의 요정", 110, 170.0, 6.0, 12.5, 17, 20,
            crystal(RADIANT_SPRING_MODEL, 1.0),
            List.of(
                    "<aqua>생산: <yellow>여명 {ability.dawnProduction:integer}</yellow></aqua>",
                    "<yellow>[여명]</yellow> <green>여명을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<yellow>[여명]</yellow> <green>받는 피해 {ability.dawnDamageReduction:percent} 감소. 여명을 생산하는 내 타워당 {ability.dawnDamageReductionPerTower:percent}씩 추가 (최대 +{ability.dawnDamageReductionCap:percent})</green>",
                    "<light_purple>[황혼]</light_purple> <green>여명을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType STAR_FAIRY = tower(
            "fantasy_star_fairy", "별의 요정", 60, 70.0, 5.0, 10.0, 17, 10,
            crystal(STAR_MODEL, 0.85),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>황혼을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>"
            )
    );

    public static final TowerType DUSK_STAR_FAIRY = tower(
            "fantasy_dusk_star_fairy", "어스름 별의 요정", 110, 120.0, 6.0, 17.5, 15, 10,
            crystal(DUSK_STAR_MODEL, 1.0),
            List.of(
                    "<aqua>생산: <light_purple>황혼 {ability.duskProduction:integer}</light_purple></aqua>",
                    "<yellow>[여명]</yellow> <green>황혼을 생산하는 내 타워당 체력 +{ability.dawnHealthPerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>황혼을 생산하는 내 타워당 공격력 +{ability.duskDamagePerTower:number}</green>",
                    "<light_purple>[황혼]</light_purple> <green>공격 시 대상 주위 {ability.duskSplashRadius:blocks}의 적에게 {ability.duskSplashRatio:percent} 피해. 황혼을 생산하는 내 타워당 {ability.duskSplashRatioPerTower:percent}씩 추가 (최대 +{ability.duskSplashRatioCap:percent})</green>"
            )
    );

    private static final List<TowerType> ALL = List.of(
            COLORLESS_FAIRY, SPRING_FAIRY, RADIANT_SPRING_FAIRY, STAR_FAIRY, DUSK_STAR_FAIRY
    );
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

    private static EntityVisual crystal(String model, double scale) {
        // 알레이는 판정용 기본 개체이고, 플레이어에게는 Blockbench 모델이 보입니다.
        return EntityVisual.builder(byId(EntityTypes.ALLAY)).blockbenchModel(model).scale(scale).build();
    }
}
