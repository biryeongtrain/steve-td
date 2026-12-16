package kim.biryeong.semiontd.combat;

import java.util.Objects;
import java.util.function.Supplier;

/** Each fixture creates and tears down a fresh board for both passes. */
public final class CombatReplay {
    private CombatReplay() {}

    public static <T> T compare(String name, Supplier<T> run) {
        T reference = CombatRuntime.javaReference(run);
        if (CombatRuntime.enabled() && !Objects.equals(reference, run.get())) {
            throw new AssertionError("Combat trace changed for " + name);
        }
        return reference;
    }
}
