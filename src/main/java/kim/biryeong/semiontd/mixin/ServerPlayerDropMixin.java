package kim.biryeong.semiontd.mixin;

import kim.biryeong.semiontd.cosmetic.CosmeticItemSupport;
import kim.biryeong.semiontd.tower.demonlord.DemonLordKitItems;
import kim.biryeong.semiontd.tower.frost.FrostFullOperationService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.server.level.ServerPlayer.class)
abstract class ServerPlayerDropMixin {
    // In 26.3 drop(boolean) removes the stack before delegating to drop(ItemStack, ...).
    @Inject(method = "drop(Z)V", at = @At("HEAD"), cancellable = true)
    private void semionTd$keepSelectedItem(boolean all, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (semionTd$protectedItem(player.getInventory().getSelectedItem())) {
            ci.cancel();
            player.containerMenu.sendAllDataToRemote();
        }
    }

    private static boolean semionTd$protectedItem(ItemStack stack) {
        return CosmeticItemSupport.isLockedOffhandCosmetic(stack)
                || DemonLordKitItems.isKitItem(stack)
                || FrostFullOperationService.isActivationItem(stack);
    }

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void semionTd$preventCosmeticDrop(
            ItemStack stack,
            boolean includeThrowerName,
            net.minecraft.util.Prediction prediction,
            CallbackInfoReturnable<ItemEntity> cir
    ) {
        if (semionTd$protectedItem(stack)) {
            cir.setReturnValue(null);
        }
    }
}
