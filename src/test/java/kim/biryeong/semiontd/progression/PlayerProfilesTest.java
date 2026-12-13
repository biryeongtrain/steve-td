package kim.biryeong.semiontd.progression;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import kim.biryeong.semiontd.config.ProgressionConfig;
import kim.biryeong.semiontd.persistence.ServerIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(10)
class PlayerProfilesTest {
    @TempDir Path directory;

    @Test
    void blockedWriterDoesNotBlockReadsAndDrainsInOrder() throws Exception {
        Path file = directory.resolve("profiles.json");
        UUID id = UUID.randomUUID();
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var main = Thread.currentThread();
        var worker = new AtomicReference<Thread>();
        var gate = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        try (var io = new ServerIo("test-storage", 1, 8)) {
            var profiles = new PlayerProfiles(io, new ProgressionService(ProgressionConfig.defaultConfig(), file));
            try {
                io.submit(callbacks::add, () -> {
                    worker.set(Thread.currentThread());
                    started.countDown();
                    try {
                        return gate.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        throw new IllegalStateException(interrupted);
                    }
                });
                assertTrue(started.await(2, TimeUnit.SECONDS));
                assertNotSame(main, worker.get());
                profiles.profile(callbacks::add, id, "test");
                var grant = profiles.write(callbacks::add, store -> store.grantCosmeticCurrency(id, "test", 50));
                profiles.update(callbacks::add, id, "test", p -> p.updateTipsEnabled("test", false));
                assertFalse(grant.isDone());
                assertFalse(profiles.profile(callbacks::add, id, "test").tipsEnabled());
                assertFalse(Files.exists(file));
                gate.countDown();
                for (int i = 0; i < 4; i++) {
                    var callback = callbacks.poll(2, TimeUnit.SECONDS);
                    assertNotNull(callback);
                    callback.run();
                    assertFalse(profiles.profile(callbacks::add, id, "test").tipsEnabled());
                }
                assertTrue(grant.isDone());
                assertEquals(50, profiles.profile(callbacks::add, id, "test").cosmeticCurrency());
                profiles.update(callbacks::add, id, "test", p -> p.updateSelectedSkybox("test", "night"));
            } finally {
                gate.countDown();
            }
        }
        var reloaded = new SemionProgressionStore(file).getOrCreateProfile(id, "test");
        assertEquals(50, reloaded.cosmeticCurrency());
        assertFalse(reloaded.tipsEnabled());
        assertEquals("night", reloaded.selectedSkyboxId());
    }

    @Test
    void queuedStoreReloadKeepsWritesAndPreferencesOnBothSides() throws Exception {
        Path file = directory.resolve("profiles.json");
        UUID id = UUID.randomUUID();
        var config = ProgressionConfig.defaultConfig();
        var callbacks = new LinkedBlockingQueue<Runnable>();
        try (var io = new ServerIo("test-reload", 1, 8)) {
            var profiles = new PlayerProfiles(io, new ProgressionService(config, file));
            profiles.update(callbacks::add, id, "test", p -> p.updateTipsEnabled("test", false));
            var reload = io.submit(callbacks::add, () -> profiles.replaceStore(new ProgressionService(config, file)))
                    .thenAccept(Runnable::run);
            var grant = profiles.write(callbacks::add, store -> store.grantCosmeticCurrency(id, "test", 15));
            profiles.update(callbacks::add, id, "test", p -> p.updateSelectedSkybox("test", "night"));
            for (int i = 0; i < 4; i++) {
                var callback = callbacks.poll(2, TimeUnit.SECONDS);
                assertNotNull(callback);
                callback.run();
                var profile = profiles.profile(callbacks::add, id, "test");
                assertFalse(profile.tipsEnabled());
                assertEquals("night", profile.selectedSkyboxId());
                assertEquals(i >= 2 ? 15 : 0, profile.cosmeticCurrency());
            }
            assertTrue(reload.isDone() && !reload.isCompletedExceptionally());
            assertTrue(grant.getNow(null).isPresent());
        }
        var saved = new SemionProgressionStore(file).getOrCreateProfile(id, "test");
        assertFalse(saved.tipsEnabled());
        assertEquals("night", saved.selectedSkyboxId());
        assertEquals(15, saved.cosmeticCurrency());
    }

    @Test
    void failedPurchaseDoesNotPublishAnUncommittedProfile() throws Exception {
        Path file = directory.resolve("profiles.json");
        UUID id = UUID.randomUUID();
        var callbacks = new LinkedBlockingQueue<Runnable>();
        new SemionProgressionStore(file).putProfile(id, SemionPlayerProfile.fresh("test").grantCosmeticCurrency("test", 100));
        try (var io = new ServerIo("test-save", 1, 8)) {
            var profiles = new PlayerProfiles(io, new ProgressionService(ProgressionConfig.defaultConfig(), file));
            Files.move(file, directory.resolve("saved.json"));
            Files.createDirectory(file);
            var result = profiles.write(callbacks::add, store -> store.purchaseCosmetic(id, "test", "hat", 50));
            callbacks.poll(2, TimeUnit.SECONDS).run();
            assertEquals(ProgressionService.CosmeticUpdateResult.PERSISTENCE_FAILED, result.getNow(null));
            assertEquals(100, profiles.profile(callbacks::add, id, "test").cosmeticCurrency());
            assertFalse(profiles.profile(callbacks::add, id, "test").ownsCosmetic("hat"));
        }
    }
}
