package local.combat.mixin;

import java.util.UUID;
import kim.biryeong.semiontd.entity.boss.BossMonster;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.game.TeamId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Configure runs before world insertion. Team order in SemionGame's active set is unspecified. */
@Mixin(SemionBossEntity.class)
abstract class BossSeedMixin {
    @Inject(method = "configure", at = @At("RETURN"))
    private void netqa$boss(TeamId team, BossMonster boss, CallbackInfo callback) {
        if (!Boolean.getBoolean("semion.qa.local") || !Boolean.getBoolean("semion.qa.seeded")) return;
        SemionBossEntity entity = (SemionBossEntity) (Object) this;
        int index = team.ordinal() + 1;
        entity.setId(7_000_000 + index);
        entity.setUUID(new UUID(0x51d03000L, index));
        entity.getRandom().setSeed(263L ^ (0x51d03000L << 32) ^ index);
    }
}
