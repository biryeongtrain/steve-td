package kim.biryeong.semiontd.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.fabricmc.fabric.impl.networking.context.PacketContextImpl;

public final class MockPlayerNetworking implements ModInitializer {
    @Override
    public void onInitialize() {
        // GameTestHelper's embedded connections skip configuration. Polymer needs this
        // registry to transform block entity data when the first chunks are sent.
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
            if (!(server instanceof net.minecraft.gametest.framework.GameTestServer)) return;
            PacketContext context = ((PacketContextProvider) listener).getPacketContext();
            if (context.get(PacketContext.REGISTRY_ACCESS) == null) {
                context.set(PacketContextImpl.REGISTRY_ACCESS, server.registryAccess());
            }
        });
    }
}
