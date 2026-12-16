package local.combat.mixin;

import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import kim.biryeong.semiontd.tower.queen.QueenCard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only in the catalog fixture. Replay the same two random draws for each Queen card. */
@Mixin(QueenCard.class)
abstract class QueenSeedMixin {
    @Unique private static final Random netqa$deck = new Random(263);

    @Redirect(method = "random", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/ThreadLocalRandom;nextInt(I)I"))
    private static int netqa$suit(ThreadLocalRandom source, int bound) {
        return Boolean.getBoolean("semion.qa.local") ? netqa$deck.nextInt(bound) : source.nextInt(bound);
    }

    @Redirect(method = "random", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/ThreadLocalRandom;nextInt(II)I"))
    private static int netqa$rank(ThreadLocalRandom source, int origin, int bound) {
        return Boolean.getBoolean("semion.qa.local") ? netqa$deck.nextInt(origin, bound) : source.nextInt(origin, bound);
    }
}
