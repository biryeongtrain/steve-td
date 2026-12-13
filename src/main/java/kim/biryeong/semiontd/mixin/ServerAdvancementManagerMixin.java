package kim.biryeong.semiontd.mixin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import kim.biryeong.semiontd.SemionTd;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerAdvancementManager.class)
abstract class ServerAdvancementManagerMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/HolderLookup$RegistryLookup;listElements()Ljava/util/stream/Stream;"))
    private Stream<Holder.Reference<Advancement>> semiontd$keepSemionAdvancementsOnly(
            HolderLookup.RegistryLookup<Advancement> registry
    ) {
        Map<Identifier, Holder.Reference<Advancement>> advancements = new LinkedHashMap<>();
        registry.listElements().forEach(holder -> {
            Identifier id = holder.key().identifier();
            if (SemionTd.MOD_ID.equals(id.getNamespace())) {
                advancements.put(id, holder);
            }
        });
        while (advancements.values().removeIf(holder -> holder.value().parent()
                .filter(parent -> !advancements.containsKey(parent)).isPresent())) {
            // Removing a parent may orphan another generation.
        }
        return advancements.values().stream();
    }
}
