package local.combat.mixin;

import kim.biryeong.semiontd.tower.undead.UndeadRangedSkeletonTower;
import local.combat.Invasion;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Do not change the shared world RNG or the algorithm under test. Replay its input seed at the call site. */
@Mixin(UndeadRangedSkeletonTower.class)
abstract class ArcherSeedMixin {
    @Redirect(method = "pickExtraTargets",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextLong()J"))
    private long netqa$seed(RandomSource source) {
        long seed = source.nextLong();
        if (!Boolean.getBoolean("semion.qa.local") || !Boolean.getBoolean("semion.qa.seeded")) return seed;
        return switch (System.getProperty("semion.qa.match", "")) {
            case "catalog", "invasion" -> Invasion.archerSeed();
            default -> seed;
        };
    }
}
