package kim.biryeong.nightlights;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Server-only item registrations for the three headwear families in the Semion shop. */
public final class NightLightsCosmetics implements ModInitializer {
    @Override
    public void onInitialize() {
        for (String family : List.of("mushroom", "octopus", "frog")) {
            for (DyeColor color : DyeColor.values()) {
                Identifier id = Identifier.fromNamespaceAndPath("nightlights", family + "_" + color.getSerializedName());
                ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
                Item.Properties properties = new Item.Properties().setId(key).equippable(EquipmentSlot.HEAD);
                Registry.register(BuiltInRegistries.ITEM, key, new SimplePolymerItem(properties, Items.TRIAL_KEY, true));
            }
        }
        PolymerResourcePackUtils.addModAssets("semion-nightlights");
    }
}
