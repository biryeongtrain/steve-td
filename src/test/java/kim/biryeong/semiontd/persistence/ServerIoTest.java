package kim.biryeong.semiontd.persistence;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ServerIoTest {
    @Test
    @Timeout(10)
    void saturatedQueuePreservesMatchSavesAndNeverRunsRejectedWorkInline() throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var ran = new AtomicBoolean();
        try (var storage = new ServerIo("test", 1, 1)) {
            try {
                storage.submit(callbacks::add, () -> {
                    started.countDown();
                    try {
                        return release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException error) {
                        throw new IllegalStateException(error);
                    }
                });
                assertTrue(started.await(2, TimeUnit.SECONDS));
                var queued = storage.submit(callbacks::add, () -> 1);
                var refused = storage.submit(callbacks::add, () -> ran.getAndSet(true));
                assertTrue(refused.isCompletedExceptionally());
                var match = storage.submitMatch(callbacks::add, () -> 2);
                assertFalse(match.isDone());
                release.countDown();
                callbacks.poll(2, TimeUnit.SECONDS).run();
                callbacks.poll(2, TimeUnit.SECONDS).run();
                assertEquals(1, queued.getNow(-1));
                assertFalse(match.isDone());
                callbacks.poll(2, TimeUnit.SECONDS).run();
                assertEquals(2, match.getNow(-1));
                assertFalse(ran.get());
            } finally {
                release.countDown();
            }
        }
    }
}
