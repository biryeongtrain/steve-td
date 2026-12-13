package kim.biryeong.semiontd.mixin;

import kim.biryeong.semiontd.tower.hero.FakePlayerTowerVisuals;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerboundInteractPacketMixin {
    @Redirect(method = {"handleInteract", "handleAttack"}, require = 2, at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getEntityOrPart(I)Lnet/minecraft/world/entity/Entity;"))
    private Entity semiontd$resolveHeroFakePlayer(ServerLevel level, int entityId) {
        Entity entity = level.getEntityOrPart(entityId);
        return entity == null ? FakePlayerTowerVisuals.resolveInteractionAnchor(level, entityId) : entity;
    }
}
