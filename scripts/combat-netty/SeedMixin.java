package local.combat.mixin;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test mod only. Assign stable identities before an entity is inserted in the world's UUID index. */
@Mixin({SemionMonsterEntity.class, SemionTowerEntity.class})
abstract class SeedMixin {
    @Unique
    private static final AtomicLong netqa$sequence = new AtomicLong();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void netqa$init(CallbackInfo callback) {
        if (!Boolean.getBoolean("semion.qa.local") || !Boolean.getBoolean("semion.qa.seeded")) return;
        Entity entity = (Entity) (Object) this;
        long kind = entity instanceof SemionTowerEntity ? 0x51d01000L : 0x51d02000L;
        long index = netqa$sequence.incrementAndGet();
        // Mob AI alternates ticks based on the numeric ID. Other world spawns must not shift that phase.
        int first = entity instanceof SemionTowerEntity ? 5_000_000 : 6_000_000;
        if (index >= 1_000_000) throw new IllegalStateException("Fixture ID range exhausted");
        if ("catalog".equals(System.getProperty("semion.qa.match"))) {
            // LivingEntity draws a random heading in super(), before our RNG reset below.
            entity.setYRot(0);
            entity.setYHeadRot(0);
            entity.setYBodyRot(0);
        }
        entity.setId(first + (int) index);
        entity.setUUID(new UUID(kind, index));
        entity.getRandom().setSeed(263L ^ (kind << 32) ^ index);
    }
}
