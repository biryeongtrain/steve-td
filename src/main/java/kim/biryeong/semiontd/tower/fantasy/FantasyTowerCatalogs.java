package kim.biryeong.semiontd.tower.fantasy;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.job.FantasyTowerJob;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;

public final class FantasyTowerCatalogs {
    private FantasyTowerCatalogs() {
    }

    public static void register() {
        register(FantasyTowers.COLORLESS_FAIRY, 1);
        register(FantasyTowers.SPRING_FAIRY, 2);
        register(FantasyTowers.RADIANT_SPRING_FAIRY, 3);
        register(FantasyTowers.STAR_FAIRY, 2);
        register(FantasyTowers.DUSK_STAR_FAIRY, 3);

        register(FantasyTowers.LIFE_SPRING, 1);
        register(FantasyTowers.GUARDIAN_SPRING, 2);
        register(FantasyTowers.SUN_SPRING, 3);
        register(FantasyTowers.STORM_SPRING, 2);
        register(FantasyTowers.RAGNAROK_SPRING, 3);
        register(FantasyTowers.PITCH_BLACK_SPRING, 2);
        register(FantasyTowers.CHAOS_SPRING, 3);

        register(FantasyTowers.SCALE_GUARDIAN, 1);
        register(FantasyTowers.BLUE_SCALE_GUARDIAN, 2);
        register(FantasyTowers.SUN_GATEKEEPER, 2);
        register(FantasyTowers.RADIANT_GATEKEEPER, 3);
        register(FantasyTowers.JUDGE, 4);
        register(FantasyTowers.MOONLIGHT_GATEKEEPER, 2);
        register(FantasyTowers.FULL_MOON_GATEKEEPER, 3);
        register(FantasyTowers.ENFORCER, 4);

        register(FantasyTowers.DIMENSION_WING, 1);
        register(FantasyTowers.WAXSCALE, 1);

        register(FantasyTowers.OWL, 1);
        register(FantasyTowers.HOURGLASS_OWL, 2);
        register(FantasyTowers.ARCHITECT, 3);

        register(FantasyTowers.NATURE_DEER, 1);
        register(FantasyTowers.LAKE_DEER, 2);
        register(FantasyTowers.ARGOS, 3);

        link(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.SPRING_FAIRY);
        link(FantasyTowers.SPRING_FAIRY, FantasyTowers.RADIANT_SPRING_FAIRY);
        link(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.STAR_FAIRY);
        link(FantasyTowers.STAR_FAIRY, FantasyTowers.DUSK_STAR_FAIRY);
        link(FantasyTowers.LIFE_SPRING, FantasyTowers.GUARDIAN_SPRING);
        link(FantasyTowers.GUARDIAN_SPRING, FantasyTowers.SUN_SPRING);
        link(FantasyTowers.LIFE_SPRING, FantasyTowers.STORM_SPRING);
        link(FantasyTowers.STORM_SPRING, FantasyTowers.RAGNAROK_SPRING);
        link(FantasyTowers.LIFE_SPRING, FantasyTowers.PITCH_BLACK_SPRING);
        link(FantasyTowers.PITCH_BLACK_SPRING, FantasyTowers.CHAOS_SPRING);
        link(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.BLUE_SCALE_GUARDIAN);
        link(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.SUN_GATEKEEPER);
        link(FantasyTowers.SUN_GATEKEEPER, FantasyTowers.RADIANT_GATEKEEPER);
        link(FantasyTowers.RADIANT_GATEKEEPER, FantasyTowers.JUDGE);
        link(FantasyTowers.SCALE_GUARDIAN, FantasyTowers.MOONLIGHT_GATEKEEPER);
        link(FantasyTowers.MOONLIGHT_GATEKEEPER, FantasyTowers.FULL_MOON_GATEKEEPER);
        link(FantasyTowers.FULL_MOON_GATEKEEPER, FantasyTowers.ENFORCER);
        link(FantasyTowers.OWL, FantasyTowers.HOURGLASS_OWL);
        link(FantasyTowers.HOURGLASS_OWL, FantasyTowers.ARCHITECT);
        link(FantasyTowers.NATURE_DEER, FantasyTowers.LAKE_DEER);
        link(FantasyTowers.LAKE_DEER, FantasyTowers.ARGOS);

        if (JobRegistry.find(FantasyTowerJob.ID).isEmpty()) {
            JobRegistry.registerIfAbsent(new FantasyTowerJob());
        }
    }

    private static void register(TowerType type, int tier) {
        if (ProductionTowerCatalog.find(type.id()).isPresent()) {
            return;
        }
        TowerType resolved = TowerBalanceRuntime.resolve(type);
        ProductionTowerCatalog.TowerFactory factory = FantasyTowers.isSpring(type)
                ? FantasySpringTower::new
                : FantasyTowers.isGuardian(type) ? FantasyGuardianTower::new
                : FantasyTowers.isDimensionWing(type) ? FantasyDimensionWingTower::new
                : FantasyTowers.isWaxscale(type) ? FantasyWaxscaleTower::new
                : FantasyTowers.isOwl(type) ? FantasyOwlTower::new
                : FantasyTowers.isDeer(type) ? FantasyDeerTower::new : FantasyTower::new;
        if (tier == 1) {
            ProductionTowerCatalog.registerStarter(resolved, factory);
        } else {
            ProductionTowerCatalog.register(resolved, factory, tier);
        }
    }

    private static void link(TowerType from, TowerType to) {
        if (ProductionTowerCatalog.upgrade(from, to.id()).isPresent()) {
            return;
        }
        TowerType target = ProductionTowerCatalog.find(to.id())
                .map(ProductionTowerCatalog.CatalogEntry::type)
                .orElse(to);
        ProductionTowerCatalog.linkUpgrade(
                from,
                to.id(),
                to.displayName(),
                target,
                TowerBalanceRuntime.upgradeCost(from, to.id())
        );
    }
}
