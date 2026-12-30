package kim.biryeong.semiontd.tower.animal;

import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;

/** Per-wave roster and augment settings. A designated ally may itself be the first casualty. */
final class AnimalAdvPack {
    private final Set<UUID> allies;
    private final int initialSize;
    private final int firstDeathStacks;
    private final int survivorThreshold;
    private final double survivorMultiplier;
    private final double damagePerStack;
    private final double damageCap;

    AnimalAdvPack(UUID self, Set<UUID> allies, AugmentSnapshot snapshot) {
        this.allies = allies;
        initialSize = allies.size() + 1;
        boolean early = snapshot.has(AnimalStackTower.EARLY_INDEPENDENCE);
        firstDeathStacks = early ? (int) snapshot.parameter(AnimalStackTower.EARLY_INDEPENDENCE, "firstDeathStacks", 2) : 1;
        survivorMultiplier = early ? snapshot.parameter(AnimalStackTower.EARLY_INDEPENDENCE, "survivorMultiplier", 1.6)
                : TowerBalanceRuntime.ability("adv_animal_global", "fullStackSurvivorMultiplier");
        damagePerStack = snapshot.has(AnimalStackTower.REVENGE)
                ? snapshot.parameter(AnimalStackTower.REVENGE, "damagePerStack", .05) : 0;
        damageCap = snapshot.parameter(AnimalStackTower.REVENGE, "damageCap", .20);
        UUID selected = snapshot.choice(AnimalStackTower.LAST_PAIR).primaryTargetId();
        int threshold = (int) snapshot.parameter(AnimalStackTower.LAST_PAIR, "survivors", 2);
        survivorThreshold = initialSize > threshold && (self.equals(selected) || allies.contains(selected)) ? threshold : 1;
    }

    int initialSize() {return initialSize;}
    int remainingAllies() {return allies.size();}
    boolean contains(UUID id) {return allies.contains(id);}
    boolean lastSurvivor() {return initialSize > 1 && allies.size() < survivorThreshold;}
    double survivorMultiplier() {return survivorMultiplier;}

    int lose(UUID id, int limit) {
        allies.remove(id);
        int deaths = initialSize - allies.size() - 1;
        return Math.min(limit, firstDeathStacks + deaths - 1);
    }

    double revengeBonus(int stacks) {
        return Math.min(damageCap, stacks * damagePerStack);
    }
}
