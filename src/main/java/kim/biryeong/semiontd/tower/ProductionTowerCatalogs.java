package kim.biryeong.semiontd.tower;

import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.job.JobRegistry;
import kim.biryeong.semiontd.tower.ancientcity.AncientCityTowerCatalogs;
import kim.biryeong.semiontd.tower.adversary.AdversaryTowerCatalogs;
import kim.biryeong.semiontd.tower.animal.AnimalTowerCatalogs;
import kim.biryeong.semiontd.tower.augment.AugmentTowers;
import kim.biryeong.semiontd.tower.army.ArmyTowerCatalogs;
import kim.biryeong.semiontd.tower.atlantis.AtlantisTowerCatalogs;
import kim.biryeong.semiontd.tower.body.BodyTowerCatalogs;
import kim.biryeong.semiontd.tower.pet.PetTowerCatalogs;
import kim.biryeong.semiontd.tower.pirate.PirateTowerCatalogs;
import kim.biryeong.semiontd.tower.demonlord.DemonLordTowerCatalogs;
import kim.biryeong.semiontd.tower.developer.DeveloperTowerCatalogs;
import kim.biryeong.semiontd.tower.end.EndTowerCatalogs;
import kim.biryeong.semiontd.tower.engineer.EngineerTowerCatalogs;
import kim.biryeong.semiontd.tower.fantasy.FantasyTowerCatalogs;
import kim.biryeong.semiontd.tower.illager.IllagerTowerCatalogs;
import kim.biryeong.semiontd.tower.futureagency.FutureAgencyTowerCatalogs;
import kim.biryeong.semiontd.tower.frost.FrostTowerCatalogs;
import kim.biryeong.semiontd.tower.gamble.GambleTowerCatalogs;
import kim.biryeong.semiontd.tower.insect.InsectTowerCatalogs;
import kim.biryeong.semiontd.tower.hero.HeroPartyTowerCatalogs;
import kim.biryeong.semiontd.tower.legion.LegionTowerCatalogs;
import kim.biryeong.semiontd.tower.mage.MageTowerCatalogs;
import kim.biryeong.semiontd.tower.succubus.SuccubusTowerCatalogs;
import kim.biryeong.semiontd.tower.nether.NetherTowerCatalogs;
import kim.biryeong.semiontd.tower.ocean.OceanTowerCatalogs;
import kim.biryeong.semiontd.tower.queen.QueenTowerCatalogs;
import kim.biryeong.semiontd.tower.plant.PlantTowerCatalogs;
import kim.biryeong.semiontd.tower.resonance.ResonanceTowerCatalogs;
import kim.biryeong.semiontd.tower.thunder.ThunderTowerCatalogs;
import kim.biryeong.semiontd.tower.undead.UndeadTowerCatalogs;
import kim.biryeong.semiontd.tower.villager.VillagerTowerCatalogs;
import kim.biryeong.semiontd.tower.warlock.WarlockTowerCatalogs;

public final class ProductionTowerCatalogs {
    private ProductionTowerCatalogs() {
    }

    public static void reloadBuiltIns(TowerBalanceConfig config) {
        synchronized (ProductionTowerCatalog.class) {
            TowerBalanceRuntime.apply(config);
            ProductionTowerCatalog.clear();
            JobRegistry.registerBuiltIns();
            VillagerTowerCatalogs.register();
            UndeadTowerCatalogs.register();
            AnimalTowerCatalogs.register();
            WarlockTowerCatalogs.register();
            LegionTowerCatalogs.register();
            ResonanceTowerCatalogs.register();
            IllagerTowerCatalogs.register();
            NetherTowerCatalogs.register();
            EndTowerCatalogs.register();
            OceanTowerCatalogs.register();
            AncientCityTowerCatalogs.register();
            AdversaryTowerCatalogs.register();
            MageTowerCatalogs.register();
            EngineerTowerCatalogs.register();
            InsectTowerCatalogs.register();
            FutureAgencyTowerCatalogs.register();
            QueenTowerCatalogs.register();
            AdvTowers.register();
            HeroPartyTowerCatalogs.register();
            AtlantisTowerCatalogs.register();
            PlantTowerCatalogs.register();
            ArmyTowerCatalogs.register();
            ThunderTowerCatalogs.register();
            DemonLordTowerCatalogs.register();
            GambleTowerCatalogs.register();
            DeveloperTowerCatalogs.register();
            SuccubusTowerCatalogs.register();
            BodyTowerCatalogs.register();
            FrostTowerCatalogs.register();
            PetTowerCatalogs.register();
            AugmentTowers.register();
            PirateTowerCatalogs.register();
            FantasyTowerCatalogs.register();
            // 경기 중에 만든 설계도는 카탈로그를 새로 지을 때 사라지므로 다시 올립니다.
            kim.biryeong.semiontd.tower.blueprint.BlueprintStates.reinstall();
        }
    }
}
