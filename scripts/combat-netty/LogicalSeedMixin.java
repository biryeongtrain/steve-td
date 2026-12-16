package local.combat.mixin;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.tower.Tower;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only input for random logical IDs, separate from the runtime entity IDs. */
@Mixin(Monster.class)
abstract class LogicalSeedMixin {
    @Unique
    private static final AtomicLong netqa$logical = new AtomicLong();

    @Shadow @Final @Mutable private UUID logicalId;
    @Unique private boolean netqa$seeded;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void netqa$logicalId(CallbackInfo callback) {
        if (netqa$seeded || !Boolean.getBoolean("semion.qa.local")
                || !"catalog".equals(System.getProperty("semion.qa.match"))) return;
        logicalId = new UUID(0x7002, netqa$logical.incrementAndGet());
        netqa$seeded = true;
    }
}

@Mixin(Tower.class)
abstract class TowerSeedMixin {
    @Unique
    private static final AtomicLong netqa$logical = new AtomicLong();

    @Redirect(method = {"logicalId", "markTemporaryCopy"},
            at = @At(value = "INVOKE", target = "Ljava/util/UUID;randomUUID()Ljava/util/UUID;"))
    private UUID netqa$logicalId() {
        if (!Boolean.getBoolean("semion.qa.local") || !"catalog".equals(System.getProperty("semion.qa.match"))) {
            return UUID.randomUUID();
        }
        return new UUID(0x7001, netqa$logical.incrementAndGet());
    }
}
