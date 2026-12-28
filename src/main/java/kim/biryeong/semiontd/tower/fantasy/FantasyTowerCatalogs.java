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

        link(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.SPRING_FAIRY);
        link(FantasyTowers.SPRING_FAIRY, FantasyTowers.RADIANT_SPRING_FAIRY);
        link(FantasyTowers.COLORLESS_FAIRY, FantasyTowers.STAR_FAIRY);
        link(FantasyTowers.STAR_FAIRY, FantasyTowers.DUSK_STAR_FAIRY);

        if (JobRegistry.find(FantasyTowerJob.ID).isEmpty()) {
            JobRegistry.registerIfAbsent(new FantasyTowerJob());
        }
    }

    private static void register(TowerType type, int tier) {
        if (ProductionTowerCatalog.find(type.id()).isPresent()) {
            return;
        }
        TowerType resolved = TowerBalanceRuntime.resolve(type);
        if (tier == 1) {
            ProductionTowerCatalog.registerStarter(resolved, FantasyTower::new);
        } else {
            ProductionTowerCatalog.register(resolved, FantasyTower::new, tier);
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
