package kim.biryeong.semiontd;

import de.tomalbrc.avatarrenderer.AvatarRendererMod;
import java.util.concurrent.ExecutorService;
import kim.biryeong.semiontd.mixin.accessor.ServerTaskDepthAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

final class ServerShutdown {
    private ServerShutdown() {
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server.isStopped() && server.isDedicatedServer() && server.isSameThread()) {
                restoreTaskDepth((ServerTaskDepthAccessor) server);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (server.isDedicatedServer()) {
                stopAvatarRenderer();
            }
        });
    }

    // runServer has unwound all tasks before marking the server stopped. Any
    // stale nonzero depth keeps haveTime() true forever in the chunk save loop.
    static void restoreTaskDepth(ServerTaskDepthAccessor loop) {
        int depth = loop.semiontd$taskDepth();
        if (depth != 0) {
            SemionTd.LOGGER.warn("Reset invalid server task depth {} before saving worlds", depth);
            loop.semiontd$taskDepth(0);
        }
    }

    // avatar-renderer 1.0.8 keeps four non-daemon threads after a player joins.
    private static void stopAvatarRenderer() {
        try {
            var field = AvatarRendererMod.class.getDeclaredField("EXECUTOR");
            field.setAccessible(true);
            ((ExecutorService) field.get(null)).shutdownNow();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            SemionTd.LOGGER.warn("Could not stop avatar-renderer worker threads", error);
        }
    }
}
