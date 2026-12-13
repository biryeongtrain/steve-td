package kim.biryeong.semiontd.mixin;

import kim.biryeong.semiontd.cosmetic.CosmeticItemSupport;
import kim.biryeong.semiontd.tower.frost.FrostFullOperationService;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void semionTd$preventLockedOffhandCosmeticClick(
            int slotId,
            int button,
            ContainerInput clickType,
            Player player,
            CallbackInfo ci
    ) {
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        // Vanilla accepts negative click sentinels, but they never address real slots.
        boolean swap = clickType == ContainerInput.SWAP
                && (button == Inventory.SLOT_OFFHAND || button >= 0 && button < Inventory.getSelectionSize());
        if (semionTd$locked(menu.getCarried())
                || slotId >= 0 && menu.isValidSlotIndex(slotId) && semionTd$locked(menu.getSlot(slotId).getItem())
                || swap && semionTd$locked(player.getInventory().getItem(button))) {
            ci.cancel();
            menu.sendAllDataToRemote();
        }
    }

    private static boolean semionTd$locked(ItemStack stack) {
        return CosmeticItemSupport.isLockedOffhandCosmetic(stack) || FrostFullOperationService.isActivationItem(stack);
    }
}
