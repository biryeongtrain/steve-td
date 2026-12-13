package kim.biryeong.semiontd.persistence;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One FIFO per storage domain. A slow external lookup must never hold up local saves. */
public final class ServerIo implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(ServerIo.class);
    // Queries and preference spam cannot take the last slots needed to finish a match.
    private static final int MATCH_RESERVE = 8;
    private final ThreadPoolExecutor worker;

    public ServerIo(String name, int threads, int capacity) {
        worker = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(capacity + MATCH_RESERVE),
                Thread.ofPlatform().daemon().name("semion-" + name + "-", 1).factory());
        worker.allowCoreThreadTimeOut(true);
    }

    /** Single-worker completions are posted to the server in the same order as their writes. */
    public <T> CompletableFuture<T> submit(Executor main, Supplier<T> operation) {
        if (worker.getQueue().remainingCapacity() <= MATCH_RESERVE) {
            LOGGER.warn("Semion I/O queue is full");
            return CompletableFuture.failedFuture(new RejectedExecutionException("Semion I/O queue is full"));
        }
        return enqueue(main, operation);
    }

    public <T> CompletableFuture<T> submitMatch(Executor main, Supplier<T> operation) {
        return enqueue(main, operation);
    }

    private <T> CompletableFuture<T> enqueue(Executor main, Supplier<T> operation) {
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            worker.execute(() -> {
                // A queued lookup may have timed out before a worker became available.
                if (result.isDone()) {
                    return;
                }
                try {
                    T value = operation.get();
                    main.execute(() -> result.complete(value));
                } catch (Exception error) {
                    LOGGER.error("Semion I/O task failed", error);
                    main.execute(() -> result.completeExceptionally(error));
                }
            });
        } catch (RejectedExecutionException error) {
            LOGGER.warn("Semion I/O queue is full or closed", error);
            result.completeExceptionally(error);
        }
        return result;
    }

    @Override
    public void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(15, TimeUnit.SECONDS)) {
                LOGGER.error("Timed out draining Semion I/O, {} queued operations remain", worker.getQueue().size());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Interrupted while draining Semion I/O");
        }
    }
}
