package kim.biryeong.semiontd.combat;

import java.nio.file.Path;
import java.util.function.DoubleSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Java is authoritative on a first encounter. Shadow never consumes native results.
 * Native reuses only exact inputs checked against Java in a completed batch.
 */
public final class CombatRuntime {
    private static final Logger LOG = LoggerFactory.getLogger("SemionCombat");
    private static final ThreadLocal<CombatBatch> CURRENT = new ThreadLocal<>();

    private CombatRuntime() {
    }

    public static void start() {
        start("java", Path.of(""));
    }

    static Path libraryPath(Path gameDir, String override) {
        if (override != null) return Path.of(override);
        return gameDir.toAbsolutePath().resolve("combat").resolve(System.mapLibraryName("semion_combat")).normalize();
    }

    public static void start(String configuredMode, Path gameDir) {
        if (CURRENT.get() != null) return;
        String mode = System.getProperty("semion.combat.mode", configuredMode);
        if ("java".equals(mode)) return;
        try {
            if (!"shadow".equals(mode) && !"native".equals(mode)) {
                throw new IllegalArgumentException("Unknown semion.combat.mode " + mode);
            }
            Path path = libraryPath(gameDir, System.getProperty("semion.combat.library"));
            CURRENT.set(new CombatBatch(new CombatLibrary(path), mode.equals("native")));
            LOG.info("Combat mode={} library={}", mode, path);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            if (Boolean.getBoolean("semion.combat.required")) {
                throw new IllegalStateException("Cannot start required combat engine", error);
            }
            LOG.error("Combat library unavailable, continuing in Java", error);
        }
    }

    /** Synchronously replay an isolated fixture using only Java while preserving the server's pending batch. */
    static <T> T javaReference(java.util.function.Supplier<T> run) {
        CombatBatch active = CURRENT.get();
        if (active == null) return run.get();
        CURRENT.remove();
        try {
            return run.get();
        } finally {
            CURRENT.set(active);
        }
    }

    public static boolean enabled() {
        return CURRENT.get() != null;
    }

    public static SurvivalBatch survival(java.util.List<kim.biryeong.semiontd.entity.monster.Monster> monsters,
                                         kim.biryeong.semiontd.config.MonsterScalingConfig config, int roundTick,
                                         kim.biryeong.semiontd.map.LaneRegionLayout layout,
                                         net.minecraft.server.level.ServerLevel level) {
        if (!enabled() || monsters.isEmpty() || config == null) return null;
        return CURRENT.get().survival().prepare(monsters, config, roundTick, layout, level);
    }

    public static TowerActions actions() {
        return CURRENT.get().actions;
    }

    public static LaneBatch lane(LaneBatch.Task task, int size) {
        return enabled() ? CURRENT.get().lane(task, size) : null;
    }

    public static FormationBatch formations(int size) {
        if (!enabled()) return null;
        FormationBatch batch = CURRENT.get().formations();
        return batch.accepts(size) ? batch : null;
    }

    public static TargetBatch targets() {
        return CURRENT.get().targets();
    }

    public static CombatMatch match(int capacity) {
        if (!enabled()) throw new IllegalStateException("Native combat is not enabled");
        return CURRENT.get().match(capacity);
    }

    static boolean compareDirect(boolean nativeMode) {
        return !nativeMode || Boolean.parseBoolean(System.getProperty("semion.combat.verifyDirect",
                System.getProperty("semion.combat.required", "false")));
    }

    public record Metrics(String mode, long calls, long nativeNanos) {}

    public static boolean verifyingDirect() {
        var batch = CURRENT.get();
        return batch != null && batch.monsters.verify();
    }

    public static void reject(String reason) {
        var batch = CURRENT.get();
        if (batch != null) batch.reject(reason);
    }

    public static MonsterOrders monsters() {
        var batch = CURRENT.get();
        return batch == null || batch.failure() != null ? null : batch.monsters;
    }

    public static Metrics metrics() {
        CombatBatch batch = CURRENT.get();
        return batch == null ? new Metrics("java", 0, 0) : batch.metrics();
    }

    public static void finishTick() {
        if (!enabled()) return;
        CombatBatch batch = CURRENT.get();
        batch.finishTick();
        if (batch.failure() != null) {
            LOG.error("Combat divergence, reverting to Java. {}", batch.failure());
            stop();
            if (Boolean.getBoolean("semion.combat.required")) {
                throw new IllegalStateException(batch.failure());
            }
        }
    }

    public static void stop() {
        CombatBatch batch = CURRENT.get();
        if (batch == null) return;
        CURRENT.remove();
        batch.close();
        LOG.info("{}", batch.report());
        if (Boolean.getBoolean("semion.combat.required") && batch.failure() != null) {
            throw new IllegalStateException(batch.failure());
        }
    }

    public static double decide(CombatRule rule, DoubleSupplier javaRule, double... args) {
        CombatBatch batch = CURRENT.get();
        if (batch == null) return javaRule.getAsDouble();
        CombatBatch.Result cached = batch.lookup(rule, args);
        if (cached != null) return cached.first();
        double expected = javaRule.getAsDouble();
        batch.observe(rule, args, new CombatBatch.Result(expected), "");
        return expected;
    }

    public record Pressure(int stacks, int remaining, double damage, boolean stronger) {}

    public static Pressure pressure(int stacks, int remaining, double damage, int gain, int cap, int duration, double source) {
        CombatBatch batch = CURRENT.get();
        double[] args = batch == null ? null : new double[]{stacks, remaining, damage, gain, cap, duration, source};
        if (batch != null) {
            var cached = batch.lookup(CombatRule.PRESSURE_ADD, args);
            if (cached != null) return new Pressure((int) cached.first(), (int) cached.second(),
                    cached.third(), cached.fourth() != 0);
        }
        var next = new Pressure(Math.min(Math.max(1, cap), stacks + gain), Math.max(remaining, duration),
                source > damage ? source : damage, source > damage);
        if (batch != null) {
            batch.observe(CombatRule.PRESSURE_ADD, args, new CombatBatch.Result(next.stacks, next.remaining,
                    next.damage, next.stronger ? 1 : 0), "");
        }
        return next;
    }

    public static double zoneShare(double value, double cap, int overlap) {
        if (!enabled()) return Math.min(value, cap / overlap);
        return decide(CombatRule.ZONE_SHARE, () -> Math.min(value, cap / overlap), value, cap, overlap);
    }

    public record SkinLoss(double remaining, boolean pulse) {}

    public static SkinLoss skinLoss(double previous, double amount, double threshold) {
        CombatBatch batch = CURRENT.get();
        double[] args = batch == null ? null : new double[]{previous, amount, threshold};
        if (batch != null) {
            var cached = batch.lookup(CombatRule.SKIN_LOSS, args);
            if (cached != null) return new SkinLoss(cached.first(), cached.second() != 0);
        }
        double next = previous;
        boolean pulse = false;
        if (threshold > 0 && amount > 0) {
            next += amount;
            pulse = next + 1.0e-9 >= threshold;
            if (pulse) next = Math.max(0.0, next - Math.floor((next + 1.0e-9) / threshold) * threshold);
        }
        if (batch != null) {
            batch.observe(CombatRule.SKIN_LOSS, args, new CombatBatch.Result(next, pulse ? 1 : 0, 0, 0), "");
        }
        return new SkinLoss(next, pulse);
    }

    public record Power(double damage, double speed, double headroom) {}

    public static Power power(java.util.function.Supplier<Power> reference, double... inputs) {
        CombatBatch batch = CURRENT.get();
        if (batch == null) return reference.get();
        var cached = batch.lookup(CombatRule.POWER_CURVE, inputs);
        if (cached != null) return new Power(cached.first(), cached.second(), cached.third());
        var expected = reference.get();
        batch.observe(CombatRule.POWER_CURVE, inputs,
                new CombatBatch.Result(expected.damage(), expected.speed(), expected.headroom(), 0), "");
        return expected;
    }

    public record Battery(int idle, int shots) {}

    public static Battery charge(int idle, int shots, double threshold, int cap) {
        CombatBatch batch = CURRENT.get();
        double[] args = batch == null ? null : new double[]{idle, shots, threshold, cap};
        if (batch != null) {
            var cached = batch.lookup(CombatRule.BATTERY, args);
            if (cached != null) return new Battery((int) cached.first(), (int) cached.second());
        }
        var expected = idle + 1 >= threshold
                ? new Battery(0, Math.min(cap, shots + 1)) : new Battery(idle + 1, shots);
        if (batch != null) {
            batch.observe(CombatRule.BATTERY, args, new CombatBatch.Result(expected.idle, expected.shots, 0, 0), "");
        }
        return expected;
    }

    public record Stand(double damage, boolean activated) {}

    public static Stand lastStand(double damage, float health, boolean used, boolean immune) {
        CombatBatch batch = CURRENT.get();
        double[] args = batch == null ? null : new double[]{damage, health, used ? 1 : 0, immune ? 1 : 0};
        if (batch != null) {
            var cached = batch.lookup(CombatRule.LAST_STAND, args);
            if (cached != null) return new Stand(cached.first(), cached.second() != 0);
        }
        boolean activated = damage > 0 && !immune && !used && (float) damage >= health;
        double result = damage > 0 && immune ? 0.0 : activated ? Math.max(0.0, health - 1.0) : damage;
        if (batch != null) {
            batch.observe(CombatRule.LAST_STAND, args, new CombatBatch.Result(result, activated ? 1 : 0, 0, 0), "");
        }
        return new Stand(result, activated);
    }

    public record DeathCounter(int remainder, int earned) {}

    public static DeathCounter deathCounter(int current, int interval) {
        interval = Math.max(1, interval);
        CombatBatch batch = CURRENT.get();
        double[] args = batch == null ? null : new double[]{current, interval};
        if (batch != null) {
            var cached = batch.lookup(CombatRule.DEATH_COUNTER, args);
            if (cached != null) return new DeathCounter((int) cached.first(), (int) cached.second());
        }
        int kills = current + 1;
        var result = new DeathCounter(kills % interval, kills / interval);
        if (batch != null) {
            batch.observe(CombatRule.DEATH_COUNTER, args, new CombatBatch.Result(result.remainder, result.earned, 0, 0), "");
        }
        return result;
    }

    public static int countdown(int ticks) {
        if (!enabled()) return Math.max(0, ticks - 1);
        return (int) decide(CombatRule.COUNTDOWN, () -> Math.max(0, ticks - 1), ticks);
    }

    public record Step(double x, double z) {
    }

    public static Step move(double x, double z, double speed, double javaX, double javaZ) {
        CombatBatch batch = CURRENT.get();
        double[] args = {x, z, speed};
        CombatBatch.Result cached = batch.lookup(CombatRule.MOVE, args);
        if (cached != null) return new Step(cached.first(), cached.second());
        batch.observe(CombatRule.MOVE, args, new CombatBatch.Result(javaX, javaZ, 0, 0), "");
        return new Step(javaX, javaZ);
    }

    public record LordHit(double health, double shield, double remaining) {}

    public static LordHit lordHit(double hp, double shield, double damage, double defense, double augment) {
        CombatBatch batch = CURRENT.get();
        double[] args = {hp, shield, damage, defense, augment};
        CombatBatch.Result cached = batch.lookup(CombatRule.LORD_HIT, args);
        if (cached != null) return new LordHit(cached.first(), cached.second(), cached.third());
        double remaining = damage * (1 - defense) * (1 - augment);
        if (shield > 0) {
            double absorbed = Math.min(shield, remaining);
            shield -= absorbed;
            remaining -= absorbed;
        }
        if (remaining > 0) hp = Math.max(0, hp - remaining);
        batch.observe(CombatRule.LORD_HIT, args, new CombatBatch.Result(hp, shield, remaining, 0), "");
        return new LordHit(hp, shield, remaining);
    }

    public record Barrier(double amount, long expiry) {}

    public static Barrier barrier(double shield, long until, double added, long expiry) {
        CombatBatch batch = CURRENT.get();
        double[] args = {shield, until, added, expiry};
        CombatBatch.Result cached = batch.lookup(CombatRule.BARRIER, args);
        if (cached != null) return new Barrier(cached.first(), (long) cached.second());
        Barrier result = added >= shield ? new Barrier(added, expiry) : new Barrier(shield, until);
        batch.observe(CombatRule.BARRIER, args, new CombatBatch.Result(result.amount(), result.expiry(), 0, 0), "");
        return result;
    }

    public record Effect(double magnitude, int remaining) {
    }

    public static Effect effect(double current, int ticks, double added, int duration) {
        CombatBatch batch = CURRENT.get();
        double[] args = {current, ticks, added, duration};
        CombatBatch.Result cached = batch.lookup(CombatRule.EFFECT, args);
        if (cached != null) return new Effect(cached.first(), (int) cached.second());
        double value = Math.max(current, added);
        int length = added > current ? duration : added == current ? Math.max(ticks, duration) : ticks;
        batch.observe(CombatRule.EFFECT, args, new CombatBatch.Result(value, length, 0, 0), "");
        return new Effect(value, length);
    }

    public static double stackDamage(double base, int stacks, double perStack, double bonus) {
        if (!enabled()) return base + stacks * perStack + bonus;
        return decide(CombatRule.STACK_DAMAGE, () -> base + stacks * perStack + bonus,
                base, stacks, perStack, bonus);
    }

    public static double cappedStack(double previous, double increment, double cap) {
        if (!enabled()) return Math.min(cap, previous + increment);
        return decide(CombatRule.STACK, () -> Math.min(cap, previous + increment), previous, increment, cap);
    }

    public record Damage(double attempted, double applied, double absorbed, double health) {
    }

    public static Damage hit(double type, double amount, double armor, double resistance,
                             double reduction, double shield, double hp, double maxHealth, double cap) {
        CombatBatch batch = CURRENT.get();
        double[] args = {type, amount, armor, resistance, reduction, shield, hp, maxHealth, cap};
        CombatBatch.Result cached = batch.lookup(CombatRule.HIT, args);
        if (cached != null) {
            return new Damage(cached.first(), cached.second(), cached.third(), cached.fourth());
        }
        return null;
    }

    public static void observeHit(String id, Damage expected, double... args) {
        CURRENT.get().observe(CombatRule.HIT, args, new CombatBatch.Result(expected.attempted(),
                expected.applied(), expected.absorbed(), expected.health()), id);
    }
}
