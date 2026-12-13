package kim.biryeong.semiontd.util;

import eu.pb4.polymer.core.api.item.PolymerItem;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lets clients without Fabric API join a server that runs apel.
 *
 * <p>apel registers its debug wands as plain items. Fabric then expects every client to have the same
 * items and refuses clients that cannot take part in registry sync. A Polymer overlay marks the items as
 * server-only and shows them to clients as a vanilla item; they keep working on the server.
 */
public final class ApelItems {
    public static final String NAMESPACE = "apel";

    private static final PolymerItem AS_STICK = new PolymerItem() {
        @Override
        public Item getPolymerItem(ItemStack stack, PacketContext context) {
            return Items.STICK;
        }

        @Override
        public Identifier getPolymerItemModel(ItemStack stack, PacketContext context, HolderLookup.Provider lookup) {
            // apel ships no models for its items, so their own model id would draw as a missing texture.
            return Items.STICK.components().get(DataComponents.ITEM_MODEL);
        }
    };

    private ApelItems() {
    }

    public static void hideFromClients() {
        // apel may register its items before or after this mod initializes.
        BuiltInRegistries.ITEM.entrySet().forEach(entry -> overlay(entry.getKey().identifier(), entry.getValue()));
        RegistryEntryAddedCallback.event(BuiltInRegistries.ITEM).register((rawId, id, item) -> overlay(id, item));
    }

    private static void overlay(Identifier id, Item item) {
        if (id.getNamespace().equals(NAMESPACE) && !(item instanceof PolymerItem)) {
            PolymerItem.registerOverlay(item, AS_STICK);
        }
    }
}
