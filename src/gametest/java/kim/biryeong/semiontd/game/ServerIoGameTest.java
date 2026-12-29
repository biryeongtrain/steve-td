package kim.biryeong.semiontd.game;

import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.MapConfig;
import kim.biryeong.semiontd.config.ProgressionConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

public final class ServerIoGameTest {
    @GameTest
    public void buildListDefersDatabaseWorkAndOnlyShowsLatestPage(GameTestHelper context) throws Exception {
        var server = context.getLevel().getServer();
        var player = context.makeMockServerPlayerInLevel();
        var playerId = player.getUUID();
        var manager = new SemionGameManager();
        manager.configure(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(), MapConfig.defaultConfig(),
                ProgressionConfig.defaultConfig(), Files.createTempDirectory("semion-list").resolve("profiles.json"));
        var guides = manager.buildGuideService();
        var release = new CountDownLatch(1);
        var stale = new AtomicBoolean();
        var shown = new AtomicBoolean();
        var blocked = manager.storageTask(server, () -> {
            try {
                return !server.isSameThread() && release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        });
        manager.requestBuild(player, () -> guides.list(playerId, List.of(), 1, 1, false), ignored -> stale.set(true));
        manager.requestBuild(player, () -> {
            if (server.isSameThread()) {
                throw new IllegalStateException("Build list accessed SQLite on the server thread");
            }
            return guides.list(playerId, List.of(), 2, 1, false);
        }, page -> {
            manager.dialogService().showBuildGuides(player, page, Optional.empty(), false);
            shown.set(server.isSameThread());
        });
        var drained = manager.storageTask(server, () -> true);
        context.runAfterDelay(3, () -> {
            boolean tickedBeforeRelease = !blocked.isDone() && !drained.isDone();
            release.countDown();
            drained.whenComplete((done, error) -> context.runAfterDelay(1, () -> {
                // 틱 사이에 끝내면 GameTest가 완료를 통지하지 않아 뒤의 묶음이 시작되지 않는다.
                manager.shutdown();
                if (error != null || !tickedBeforeRelease || !blocked.getNow(false) || stale.get() || !shown.get()) {
                    context.fail(Component.literal("Build list stalled ticks, touched SQLite on main, or opened a stale page"));
                } else {
                    context.succeed();
                }
            }));
        });
    }
}
