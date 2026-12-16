package kim.biryeong.semiontd.combat;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.util.stream.IntStream;
import java.nio.file.Path;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.SummonConfig;
import kim.biryeong.semiontd.config.WaveMonsterEntry;
import kim.biryeong.semiontd.summon.SummonBalancePolicy;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.summon.IncomeSummons;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.web.WebCatalogExporter;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Executed by exportCombatCatalog. Only built-in defaults are read. */
public final class ExportCombatCatalog {
    public static void main(String[] args) throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ProductionTowerCatalogs.reloadBuiltIns(TowerBalanceConfig.defaultConfig());
        IncomeSummons.reloadBuiltIns(SummonConfig.defaultConfig());
        var catalog = WebCatalogExporter.snapshot(0L);
        WebCatalogExporter.writeDocument(Path.of(args[0]), catalog);
        var waves = IntStream.rangeClosed(1, 30).mapToObj(catalog.waves()::candidatesForRound).toList();
        Files.writeString(Path.of(args[0], "web_catalog", "waves.json"), new Gson().toJson(waves));
        Files.writeString(Path.of(args[0], "web_catalog", "villager-adv.json"),
                new Gson().toJson(TowerBalanceConfig.defaultConfig().villagerAdv()));
        record IncomeRound(double health, double damage, double melee, double ranged, int interval, double speed) {}
        var scaling = IntStream.rangeClosed(1, 30).mapToObj(round -> new IncomeRound(
                SummonBalancePolicy.summonHealthMultiplier(round),
                SummonBalancePolicy.summonAttackDamageMultiplier(round),
                WaveMonsterEntry.defaultAttackRange(AttackKind.MELEE),
                WaveMonsterEntry.defaultAttackRange(AttackKind.RANGED),
                WaveMonsterEntry.DEFAULT_ATTACK_INTERVAL_TICKS, WaveMonsterEntry.DEFAULT_MOVEMENT_SPEED_MULTIPLIER
        )).toList();
        Files.writeString(Path.of(args[0], "web_catalog", "income.json"), new Gson().toJson(scaling));
        System.out.printf("Combat catalog %s: %d builders, %d towers, %d traits, %d augments%n",
                catalog.versionHash(), catalog.builders().size(), catalog.towers().size(),
                catalog.traits().size(), catalog.augments().size());
    }
}
