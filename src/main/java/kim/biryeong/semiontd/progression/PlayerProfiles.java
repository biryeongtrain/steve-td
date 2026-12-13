package kim.biryeong.semiontd.progression;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import kim.biryeong.semiontd.game.MatchResult;
import kim.biryeong.semiontd.persistence.ServerIo;

/** Main-thread view of the last completed write plus immediately visible preference changes. */
public final class PlayerProfiles {
    private final ServerIo storage;
    private ProgressionService service;
    private Map<UUID, SemionPlayerProfile> committed;
    private final Map<UUID, List<Change>> pending = new HashMap<>();

    public PlayerProfiles(ServerIo storage, ProgressionService service) {
        this.storage = storage;
        replaceStore(service).run();
    }

    /** Called at bootstrap or in the FIFO. Later writes must use the new store immediately,
     * but the read snapshot is installed on the server in order with write completions. */
    public Runnable replaceStore(ProgressionService next) {
        var snapshot = next.snapshot();
        service = next;
        return () -> committed = snapshot;
    }

    public SemionPlayerProfile profile(Executor main, UUID id, String name) {
        SemionPlayerProfile profile = current(id);
        if (profile == null || !profile.updateName(name).equals(profile)) {
            return update(main, id, name, UnaryOperator.identity());
        }
        return profile;
    }

    private SemionPlayerProfile current(UUID id) {
        SemionPlayerProfile value = committed.get(id);
        for (Change change : pending.getOrDefault(id, List.of())) {
            value = change.apply(value);
        }
        return value;
    }

    public SemionPlayerProfile update(Executor main, UUID id, String name, UnaryOperator<SemionPlayerProfile> operation) {
        Change change = new Change(name, operation);
        SemionPlayerProfile before = current(id);
        SemionPlayerProfile after = change.apply(before);
        if (!after.equals(before)) {
            List<Change> changes = pending.computeIfAbsent(id, ignored -> new ArrayList<>());
            changes.add(change);
            write(main, store -> store.update(id, name, operation)).whenComplete((saved, error) -> {
                changes.remove(change);
                if (changes.isEmpty()) {
                    pending.remove(id);
                }
            });
        }
        return after;
    }

    /** Purchases, rewards and other durable updates only become visible after the store accepts them. */
    public <T> CompletableFuture<T> write(Executor main, Function<ProgressionService, T> operation) {
        return storage.submit(main, () -> new Saved<>(operation.apply(service), service.snapshot()))
                .thenApply(this::publish);
    }

    public CompletableFuture<Map<UUID, MatchProgressionReward>> applyMatch(Executor main, MatchResult match) {
        return storage.submitMatch(main, () -> new Saved<>(service.applyMatchResult(match), service.snapshot()))
                .thenApply(this::publish);
    }

    private <T> T publish(Saved<T> saved) {
        committed = saved.profiles();
        return saved.result();
    }

    private record Saved<T>(T result, Map<UUID, SemionPlayerProfile> profiles) {}

    private record Change(String name, UnaryOperator<SemionPlayerProfile> operation) {
        SemionPlayerProfile apply(SemionPlayerProfile current) {
            return operation.apply(current == null ? SemionPlayerProfile.fresh(name) : current.updateName(name));
        }
    }
}
