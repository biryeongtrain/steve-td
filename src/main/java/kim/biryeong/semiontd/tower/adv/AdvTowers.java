package kim.biryeong.semiontd.tower.adv;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.description.TowerDescriptionRegistry;
import kim.biryeong.semiontd.tower.animal.AnimalTowers;
import kim.biryeong.semiontd.tower.animal.FoxTower;
import kim.biryeong.semiontd.tower.animal.PigTower;
import kim.biryeong.semiontd.tower.animal.RabbitTower;
import kim.biryeong.semiontd.tower.animal.WolfTower;
import kim.biryeong.semiontd.tower.insect.InsectSpawnerTower;
import kim.biryeong.semiontd.tower.insect.InsectTowers;
import kim.biryeong.semiontd.tower.insect.InsectUnitTower;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import kim.biryeong.semiontd.tower.queen.QueenTower;
import kim.biryeong.semiontd.tower.queen.QueenTowers;
import kim.biryeong.semiontd.tower.undead.AdvSkeletonHorseTower;
import kim.biryeong.semiontd.tower.undead.UndeadAnimalTower;
import kim.biryeong.semiontd.tower.undead.UndeadBasicSkeletonTower;
import kim.biryeong.semiontd.tower.undead.UndeadDrownedTower;
import kim.biryeong.semiontd.tower.undead.UndeadHuskTower;
import kim.biryeong.semiontd.tower.undead.UndeadMeleeSkeletonTower;
import kim.biryeong.semiontd.tower.undead.UndeadRangedSkeletonTower;
import kim.biryeong.semiontd.tower.undead.UndeadTowers;
import kim.biryeong.semiontd.tower.undead.UndeadZombieTower;

/** Dedicated catalog entries. Only the model, name and combat role come from the original unit. */
public enum AdvTowers {
    T1_PIG_TOWER(Family.ANIMAL, AnimalTowers.T1_PIG_TOWER, PigTower::new,
            null, 40, 88, 2, 6, 20, 65),
    T2_PIG_TOWER(Family.ANIMAL, AnimalTowers.T2_PIG_TOWER, PigTower::new,
            T1_PIG_TOWER, 95, 165, 2.2, 8, 20, 50),
    T3_PIG_TOWER(Family.ANIMAL, AnimalTowers.T3_PIG_TOWER, PigTower::new,
            T2_PIG_TOWER, 150, 375, 2.5, 17, 20, 45),
    T4_PIG_LEADER_TOWER(Family.ANIMAL, AnimalTowers.T4_PIG_LEADER_TOWER, PigTower::new,
            T3_PIG_TOWER, 350, 445, 2.5, 21, 20, 35),
    T1_WOLF_TOWER(Family.ANIMAL, AnimalTowers.T1_WOLF_TOWER, WolfTower::new,
            null, 50, 48, 4, 7, 19, 30),
    T2_WOLF_DPS_TOWER(Family.ANIMAL, AnimalTowers.T2_WOLF_DPS_TOWER, WolfTower::new,
            T1_WOLF_TOWER, 90, 78, 5, 13, 19, 15),
    T3_WOLF_DPS_TOWER(Family.ANIMAL, AnimalTowers.T3_WOLF_DPS_TOWER, WolfTower::new,
            T2_WOLF_DPS_TOWER, 180, 105, 6, 22, 19, 0),
    T4_WOLF_LEADER_TOWER(Family.ANIMAL, AnimalTowers.T4_WOLF_LEADER_TOWER, WolfTower::new,
            T3_WOLF_DPS_TOWER, 400, 125, 6.5, 26, 18, -20),
    T1_RABBIT_TOWER(Family.ANIMAL, AnimalTowers.T1_RABBIT_TOWER, RabbitTower::new,
            null, 50, 35, 5, 7, 15, 15),
    T2_RABBIT_TOWER(Family.ANIMAL, AnimalTowers.T2_RABBIT_TOWER, RabbitTower::new,
            T1_RABBIT_TOWER, 100, 62, 6, 11, 15, 5),
    T3_RABBIT_TOWER(Family.ANIMAL, AnimalTowers.T3_RABBIT_TOWER, RabbitTower::new,
            T2_RABBIT_TOWER, 200, 80, 7, 15, 14, -5),
    T4_RABBIT_LEADER_TOWER(Family.ANIMAL, AnimalTowers.T4_RABBIT_LEADER_TOWER, RabbitTower::new,
            T3_RABBIT_TOWER, 450, 100, 8, 18, 13, -20),
    T1_FOX_TOWER(Family.ANIMAL, AnimalTowers.T1_FOX_TOWER, FoxTower::new,
            null, 60, 48, 4.5, 13, 19, 25),
    T2_FOX_TOWER(Family.ANIMAL, AnimalTowers.T2_FOX_TOWER, FoxTower::new,
            T1_FOX_TOWER, 150, 70, 6, 21, 16, 10),
    T3_FOX_TOWER(Family.ANIMAL, AnimalTowers.T3_FOX_TOWER, FoxTower::new,
            T2_FOX_TOWER, 225, 92, 8, 30, 12, 0),
    T4_FOX_LEADER_TOWER(Family.ANIMAL, AnimalTowers.T4_FOX_LEADER_TOWER, FoxTower::new,
            T3_FOX_TOWER, 500, 115, 8.5, 36, 11, -20),
    T1_ZOMBIE_TOWER(Family.UNDEAD, UndeadTowers.T1_ZOMBIE_TOWER, UndeadZombieTower::new,
            null, 40, 120, 2.5, 7, 16, 35),
    T2_ZOMBIE_TOWER(Family.UNDEAD, UndeadTowers.T2_ZOMBIE_TOWER, UndeadHuskTower::new,
            T1_ZOMBIE_TOWER, 100, 260, 3, 12, 15, 45),
    T3_ZOMBIE_TOWER(Family.UNDEAD, UndeadTowers.T3_ZOMBIE_TOWER, UndeadDrownedTower::new,
            T2_ZOMBIE_TOWER, 200, 400, 3, 21, 15, 50),
    T1_SKELETON_TOWER(Family.UNDEAD, UndeadTowers.T1_SKELETON_TOWER, UndeadBasicSkeletonTower::new,
            null, 40, 55, 4, 6, 12, 10),
    T2_RANGED_SKELETON_TOWER(Family.UNDEAD, UndeadTowers.T2_RANGED_SKELETON_TOWER, UndeadRangedSkeletonTower::new,
            T1_SKELETON_TOWER, 100, 65, 3.5, 11, 12, 75),
    T2_MELEE_TOWER(Family.UNDEAD, UndeadTowers.T2_MELEE_TOWER, UndeadMeleeSkeletonTower::new,
            T1_SKELETON_TOWER, 110, 110, 2, 12, 12, 90),
    T3_RANGED_SKELETON_TOWER(Family.UNDEAD, UndeadTowers.T3_RANGED_SKELETON_TOWER, UndeadRangedSkeletonTower::new,
            T2_RANGED_SKELETON_TOWER, 160, 105, 4, 18, 12, 80),
    T3_MELEE_TOWER(Family.UNDEAD, UndeadTowers.T3_MELEE_TOWER, UndeadMeleeSkeletonTower::new,
            T2_MELEE_TOWER, 180, 200, 2.5, 18, 12, 100),
    T1_UNDEAD_ANIMAL_TOWER(Family.UNDEAD, UndeadTowers.T1_UNDEAD_ANIMAL_TOWER, UndeadAnimalTower::new,
            null, 80, 110, 3, 10, 15, 5),
    T2_UNDEAD_ANIMAL_TOWER(Family.UNDEAD, UndeadTowers.T2_UNDEAD_ANIMAL_TOWER, AdvSkeletonHorseTower::new,
            T1_UNDEAD_ANIMAL_TOWER, 150, 125, 4, 18, 12, 5),
    QUEEN(Family.QUEEN, QueenTowers.QUEEN, QueenTower::new,
            null, 70, 78, 9, 0, 110, 1),
    RANDOM_CARD_SOLDIER(Family.QUEEN, QueenTowers.RANDOM_CARD_SOLDIER, QueenCardTower::new,
            null, 25, 50, 8, 0, 10, 0),
    JOKER(Family.QUEEN, QueenTowers.JOKER, QueenCardTower::new,
            null, 0, 50, 7, 0, 12, 0),
    SILVERFISH(Family.INSECT, InsectTowers.SILVERFISH, InsectUnitTower::new,
            null, 30, 100, 2.5, 8, 15, 40),
    ENDERMITE(Family.INSECT, InsectTowers.ENDERMITE, InsectUnitTower::new,
            SILVERFISH, 75, 185, 2.7, 15, 14, 45),
    ENHANCED_ENDERMITE(Family.INSECT, InsectTowers.ENHANCED_ENDERMITE, InsectUnitTower::new,
            ENDERMITE, 140, 280, 3, 25, 12, 50),
    CAVE_SPIDER(Family.INSECT, InsectTowers.CAVE_SPIDER, InsectUnitTower::new,
            null, 40, 170, 2.4, 5, 20, 85),
    SPIDER(Family.INSECT, InsectTowers.SPIDER, InsectUnitTower::new,
            CAVE_SPIDER, 90, 310, 2.5, 8, 19, 105),
    ENHANCED_SPIDER(Family.INSECT, InsectTowers.ENHANCED_SPIDER, InsectUnitTower::new,
            SPIDER, 160, 500, 2.7, 13, 17, 120),
    BEE(Family.INSECT, InsectTowers.BEE, InsectUnitTower::new,
            null, 40, 60, 1.5, 0, 16, 0),
    ENHANCED_BEE(Family.INSECT, InsectTowers.ENHANCED_BEE, InsectUnitTower::new,
            BEE, 90, 100, 1.5, 0, 13, 0),
    QUEEN_BEE(Family.INSECT, InsectTowers.QUEEN_BEE, InsectUnitTower::new,
            ENHANCED_BEE, 170, 145, 1.5, 0, 10, 0),
    SPAWNER(Family.INSECT, InsectTowers.SPAWNER, InsectSpawnerTower::new,
            null, 45, 320, 0, 0, 20, 10);

    public enum Family { ANIMAL, UNDEAD, QUEEN, INSECT }

    private static final Map<String, AdvTowers> BY_ID = new HashMap<>();
    private static final Map<String, AdvTowers> BY_ROLE = new HashMap<>();

    static {
        for (AdvTowers entry : values()) {
            BY_ID.put(entry.type.id(), entry);
            BY_ROLE.put(entry.role.id(), entry);
        }
    }

    private final Family family;
    private final TowerType role;
    private final ProductionTowerCatalog.TowerFactory factory;
    private final AdvTowers previous;
    private final int tier;
    private final TowerType type;

    AdvTowers(Family family, TowerType role, ProductionTowerCatalog.TowerFactory factory, AdvTowers previous,
              long cost, double health, double range, double damage, int interval, int aggro) {
        this.family = family;
        this.role = role;
        this.factory = factory;
        this.previous = previous;
        this.tier = previous == null ? 1 : previous.tier + 1;
        List<String> description = AdvDescriptions.lines(family, role, tier);
        String name = role.displayName().replaceFirst(" 타워$", "") + " ADV";
        type = new TowerType("adv_" + role.id(), name, role.category(),
                cost, health, range, damage, interval, aggro, description, role.visual(), List.of(),
                role.primaryDamageType());
        TowerDescriptionRegistry.registerTemplate(type, description);
    }

    public TowerType type() {return type;}
    public Family family() {return family;}
    public int tier() {return tier;}
    public AdvTowers previous() {return previous;}

    public static AdvTowers find(TowerType type) {
        return type == null ? null : BY_ID.get(type.id());
    }

    public static boolean belongsTo(TowerType type, Family family) {
        AdvTowers entry = find(type);
        return entry != null && entry.family == family;
    }

    public static TowerType roleOf(TowerType type) {
        AdvTowers entry = find(type);
        return entry == null ? type : entry.role;
    }

    public static TowerType forRole(TowerType role) {
        return BY_ROLE.get(role.id()).type;
    }

    public static void register() {
        for (AdvTowers entry : values()) {
            TowerType resolved = TowerBalanceRuntime.resolve(entry.type);
            if (entry.previous == null) ProductionTowerCatalog.registerStarter(resolved, entry.factory);
            else ProductionTowerCatalog.register(resolved, entry.factory, entry.tier);
        }
        for (AdvTowers entry : values()) {
            if (entry.previous == null) continue;
            TowerType from = ProductionTowerCatalog.entry(entry.previous.type).orElseThrow().type();
            TowerType to = ProductionTowerCatalog.entry(entry.type).orElseThrow().type();
            ProductionTowerCatalog.linkUpgrade(from, to.id(), to.displayName(), to,
                    TowerBalanceRuntime.upgradeCost(from, to.id()));
        }
    }
}
