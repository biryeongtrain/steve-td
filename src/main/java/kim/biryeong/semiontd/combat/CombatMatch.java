package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** One match per instance. Only call on the owning server thread. Output is replaced on each step. */
public final class CombatMatch implements AutoCloseable {
    static final int SPAWN_BYTES = 224;
    static final int STATE_BYTES = 3944;
    static final int CONTROLS_PER_SLOT = 32;
    static final int CONTROL_BYTES = 32;

    public record Unit(UUID id, boolean monster, int lane, int damageType, int interval, long reward,
                       double x, double y, double z, double maxHealth, double damage, double range,
                       double speed, double armor, double resistance, double priority) {
    }

    public record Skills(double executeThreshold, double executeBonus, double stackRange, int stackLimit,
                         double stackDamage, double stackHealth, double splashRadius, double splashRatio,
                         double lifesteal, int reviveDelay, double reviveRatio, double physicalShield, double magicShield) {
        public static final Skills NONE = new Skills(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    public record State(int target, double health, double x, double y, double z, long stacks,
                        double damage, long kills, long reward, long cooldownTicks, long pendingHitTicks,
                        long revivalTicks, double physicalShield, double magicShield, long waypoint,
                        double generation, double consumption, long stunTicks, long storedShots,
                        long pulses, double skinReduction, double slow, long pressureStacks,
                        double pressureField, double supportSpeed, long supportCooldown,
                        double barrier, long spellCooldown, long casts, double impulseX, double impulseY, double impulseZ,
                        long mana, long mageCasts, boolean mageUsed, long roundMana,
                        double chill, boolean refrigerated, long frostCooldown, long frostActivations,
                        boolean frostReady, boolean frostActive, double frostArmor,
                        double refrigerantDamageReduction, double refrigerantSpeedReduction,
                        double queenScale, double queenVisual, double queenPoints, double effectiveMaxHealth,
                        double queenSlow, double queenCharge, double executionHealth, long executions, long heartCooldown,
                        boolean giantActive, double giantX, double giantY, double giantZ,
                        long clericAttempts, long thornCooldown, long allayCooldown, double catGain, double villageDefense,
                        double villagePower, long inherited, long longevity, long assists, boolean graduate, double experience,
                        double nextExperience, long packStacks, long packPower, boolean lastSurvivor, boolean packLeader,
                        long packRemaining, double foxBonus, double legacyAttack, double legacyHealth,
                        double horseAttack, double drownedHealth, boolean legacyReceived, boolean legacyGiven,
                        double legacyProgress, double packRange, long packInterval, double packReduction,
                        long insectDeaths, long insectRevivals, boolean insectShell, long insectSpawned,
                        boolean insectLarva, long insectExplosions,
                        long endShulkers, long endCrystals, long endCompleted, double endPermanentHealth,
                        double endRoundHealth, double endPermanentDamage, double endRoundDamage, double endProgress,
                        boolean endDragon, double endAttack, double endRange, long endInterval,
                        double endSplash, long endMines, boolean endCharged, long endBreaths,
                        double endReduction, double endSteal, double endRegen,
                        WarlockState warlock, CityState city, GambleState gamble, PetState pet, NeutralState neutral,
                        NetherState nether, ResonanceState resonance, IllagerState illager,
                        OceanState ocean, ArmyState army, DreamState dream, FoxState fox, DeveloperState developer, LegionState legion, PirateState pirate, AgencyState agency, EngineerState engineer, HeroState hero, PlantState plant) {
    }

    public record PlantState(long attacks, long hits, long secondary, double damage, long critical,
                            long cooldown, long explosions, boolean fuse, double first, long dashing,
                            long dashHits, double dx, double dz, double knockX, double knockZ,
                            double healed, double field, long controlled, long drainCasts, boolean rooted,
                            double speed, double weak, double reduction, double rangeLoss, double regen,
                            double bloom, double growth, double hpShare, double damageShare, double power,
                            double reach, long period) {
    }

    public record HeroState(long attacks, long augment, long pulses, long cooldown, double power,
                            long interval, double speed, double bonus, double guard, double focus,
                            double healed, long heals, long shots, long secondary, long party,
                            long slashes, long previous, double defended, double slow, double fatigue,
                            double mark, double damage, long deaths, long hits) {
    }

    public record EngineerState(long active, long cooldown, long fuse, long armed, long used,
                            long delay, long queue, long plate, long distance, long powered,
                            long presses, long total, long chosen, long shot, long bursts,
                            long blast, long pushed, long forced, double slow, long immunity,
                            double guard, long pressed, long actions, long hits) {
    }

    public record AgencyState(double power, double range, long interval, long survivors, long linked,
                            double haste, long opening, double guard, long loopUsed, long roots,
                            long rooted, double movement, double fatigue, double saveHp, double carryHp,
                            long carryCount, long canDeploy, double priority, double lastDamage, long hits,
                            double slow, double bonus, long active, long ticks) {
    }

    public record PirateState(double opening, long openingLeft, long first, double power, long interval,
                            double range, double guard, double haste, long fleet, long shells,
                            long fired, long shots, double cannon, long stock, double earned,
                            double diamonds, double gems, long blastHits, double slow, long matured,
                            long free, long opened, long progress, double bounty) {
    }

    public record LegionState(long role, long active, long original, long copies, long generation,
                            long materials, long total, long additional, long saved, long empowered,
                            long attacks, long stacks, long regen, long cooldown, double bonus,
                            double guard, double scale, double base, double amount, long interval,
                            long expiry, long spawned, long queue) {
    }

    public record DeveloperState(long ticks, long stall, long offline, long misses, long cache,
                            long quiet, long overkill, long action, long pulses, long candidates,
                            long exception, long collected, long zombie, long latched, long locks,
                            long attackCount, long defenseCount, double attack, double health, double range,
                            double priority, long interval, long attempts) {
    }

    public record FoxState(long score, long earned, long credited, double bonus, double absorbedHp,
                            double absorbedPower, double healed, double buff, long finale, long golden,
                            long echo, long spyglass, long shield, long channel, long streak,
                            double received, long pending, long strikes, long blasts, double weakness,
                            double fatigue, double taken, long restores, long explosions) {
    }

    public record DreamState(long stacks, long left, long sleep, long immunity, long times,
                            double lost, long depth, long progress, double power, double haste,
                            double slow, double fatigue, long action, long attacks, double selfDamage,
                            long absorbed, double storedDamage, double storedHealth, long wakes, long executions,
                            long spreads, long walks, long pulses) {
    }

    public record ArmyState(long service, long rank, long gain, long after, boolean retire,
                            long kills, boolean promoted, long veteran, long shots, double power,
                            double speed, double medal, double refund, boolean ticket) {
    }

    public record OceanState(double water, long action, long dry, long transfer, double spent,
                             long charges, boolean tide, double power, double speed, long supplies,
                             long bursts, long casts, long moves) {
    }

    public record IllagerState(boolean active, long count, long gauge, long extra,
                               long pending, long volleys, long shots, boolean used,
                               double attack, double speed, double defense, double bonus,
                               double force, long markLeft, double omen, long omenLeft,
                               long transfers, long markOwner, long period) {
    }

    public record ResonanceState(long links, long level, long friend, double auraSpeed,
                                 double auraDamage, long pulse, long harmony, long cycle,
                                 double protect, double fatigue, long period, long cycles,
                                 long bursts) {
    }

    public record NetherState(boolean zombie, long attacks, long reduced, long pulse,
                              long marks, boolean critical, double loss, long charges,
                              long phase, boolean used, boolean revived, long kill,
                              long boost, double damage, double speed, double reduction) {
    }

    public record NeutralState(long tier, boolean hatched, long successes, long charges,
                               long idle, long discharged, long shells,
                               long fired, double special, long explosions, long attempts,
                               long healed, double absorbed, long linked,
                               long generated, long triggered, long first, long second,
                               boolean firstReady, boolean secondReady, long cooldown) {
    }

    public record PetState(double bond, long partial, double praise, boolean adult, long owner, boolean active,
                           long neighbors, long size, boolean family,
                           boolean solo, double multiplier,
                           long leaderHits, long assists) {
    }

    public record GambleState(double score, long bets, boolean insured, double healthDelta,
                              double damageDelta, double rangeDelta, double magicDelta, long charges,
                              double hp, double range, double physical, double magic,
                              double regen, long form, long links, long face,
                              long reels, long diamonds, long hand, long debuffs,
                              long discharged, double armor, double slow, double weaken) {
    }

    public record CityState(long casts, long cooldown, long retaliation, long pulses,
                            long pulseTicks, long territory, long growth, double resonance,
                            boolean active, double mark, long hits, long sites) {
    }

    public record WarlockState(long total, long round, double permanentHealth, double permanentDamage,
                               double roundHealth, double roundDamage, double reduction, long interval,
                               double attack, double splash, double steal, boolean awakened, long kills,
                               boolean unlocked, long pets, long regenTicks) {
    }

    private final java.util.Map<String, Integer> summonIds = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> fieldTypes = new java.util.HashMap<>();
    private final java.util.Map<UUID, Integer> owners = new java.util.HashMap<>();
    private final java.util.Map<Integer, List<Vec3>> waterPaths = new java.util.HashMap<>();
    private final CombatLibrary library;
    private final long handle;
    private final Thread owner = Thread.currentThread();
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment input;
    private final MemorySegment output;
    private MemorySegment controls;
    private int floorRows;
    private final java.util.Set<UUID> cityOwners = new java.util.HashSet<>();
    private final java.util.Set<UUID> plantOwners = new java.util.HashSet<>();
    private int changes;
    private final int capacity;
    private int size;
    private int pending;
    private long tick;
    private boolean closed;

    CombatMatch(CombatLibrary library, int capacity) {
        if (capacity < 1 || capacity > 65536) throw new IllegalArgumentException("Invalid match capacity");
        this.library = library;
        this.capacity = capacity;
        input = arena.allocate((long) capacity * SPAWN_BYTES, 8);
        output = arena.allocate((long) capacity * STATE_BYTES, 8);
        controls = arena.allocate((long) CONTROLS_PER_SLOT * capacity * CONTROL_BYTES, 8);
        try {
            handle = library.create();
            if (handle <= 0) throw new IllegalStateException("Out of combat handles");
        } catch (Throwable e) {
            arena.close();
            throw new IllegalStateException("Cannot create combat match", e);
        }
    }

    public int spawn(Unit unit, Skills skills) {
        requireOpen();
        if (pending + size >= capacity) throw new IllegalStateException("Match at capacity");
        if (unit.interval <= 0 || unit.reward < 0 || unit.lane < 0 || unit.maxHealth <= 0
                || unit.range < 0 || unit.speed < 0 || unit.damageType < 0 || unit.damageType > 2
                || skills.physicalShield < 0 || skills.magicShield < 0 || skills.reviveDelay < 0 || skills.stackLimit < 0) {
            throw new IllegalArgumentException("Invalid combatant");
        }
        long base = (long) pending * SPAWN_BYTES;
        input.set(JAVA_LONG, base, unit.id.getMostSignificantBits());
        input.set(JAVA_LONG, base + 8, unit.id.getLeastSignificantBits());
        input.set(JAVA_INT, base + 16, unit.monster ? 1 : 0);
        input.set(JAVA_INT, base + 20, unit.lane);
        input.set(JAVA_INT, base + 24, unit.damageType);
        input.set(JAVA_INT, base + 28, unit.interval);
        input.set(JAVA_LONG, base + 32, unit.reward);
        double[] values = {unit.x, unit.y, unit.z, unit.maxHealth, unit.damage, unit.range, unit.speed,
                unit.armor, unit.resistance, unit.priority, skills.executeThreshold, skills.executeBonus, skills.stackRange,
                skills.stackLimit, skills.stackDamage, skills.stackHealth, skills.splashRadius, skills.splashRatio,
                skills.lifesteal, skills.reviveDelay, skills.reviveRatio, skills.physicalShield, skills.magicShield};
        for (int i = 0; i < values.length; i++) {
            if (!Double.isFinite(values[i])) throw new IllegalArgumentException("Non-finite unit field " + i);
            input.set(JAVA_DOUBLE, base + 40L + 8L * i, values[i]);
        }
        return size + pending++;
    }

    /** Controls are applied in call order after spawns and before the next combat tick. */
    private void update(int slot, int op, double a, double b, double c) {
        requireOpen();
        Objects.checkIndex(slot, size + pending);
        if (changes - floorRows >= CONTROLS_PER_SLOT * capacity) throw new IllegalStateException("Too many combat controls in one tick");
        if (!Double.isFinite(a) || !Double.isFinite(b) || !Double.isFinite(c)) {
            throw new IllegalArgumentException("Non-finite combat update");
        }
        long offset = changes++ * (long) CONTROL_BYTES;
        controls.set(JAVA_INT, offset, slot);
        controls.set(JAVA_INT, offset + 4, op);
        controls.set(JAVA_DOUBLE, offset + 8, a);
        controls.set(JAVA_DOUBLE, offset + 16, b);
        controls.set(JAVA_DOUBLE, offset + 24, c);
    }

    private void link(int slot, int op, int target) {
        if (slot == target || target < -1 || target >= size + pending) throw new IllegalArgumentException("Invalid target");
        update(slot, op, target, 0, 0);
    }

    public void forcedTarget(int slot, int target) { link(slot, 1, target); }
    public void sharedTarget(int slot, int owner) { link(slot, 2, owner); }
    public void flags(int slot, boolean stealth, boolean dominated) { update(slot, 3, stealth ? 1 : 0, dominated ? 1 : 0, 0); }

    private void count(int slot, int op, int value) {
        if (value < 0) throw new IllegalArgumentException("Negative combat parameter");
        update(slot, op, value, 0, 0);
    }

    public void defendingTeam(int slot, int team) { count(slot, 4, team); }
    public void stun(int slot, int ticks) { count(slot, 5, ticks); }
    public void sleep(int slot, int ticks) { count(slot, 6, ticks); }
    public void hitDelay(int slot, int ticks) { count(slot, 7, ticks); }
    public void vanguard(int slot, boolean active) { update(slot, 8, active ? 1 : 0, 0, 0); }
    public void finalDefense(int slot, boolean active) { update(slot, 9, active ? 1 : 0, 0, 0); }
    public void relocate(int slot, double x, double y, double z) { update(slot, 10, x, y, z); }
    public void shield(int slot, double physical, double magic) {
        if (physical < 0 || magic < 0) throw new IllegalArgumentException("Negative shield");
        update(slot, 11, physical, magic, 0);
    }
    public void damageCap(int slot, double ratio) {
        if (ratio < 0 || ratio > 1) throw new IllegalArgumentException("Invalid damage cap");
        update(slot, 12, ratio, 0, 0);
    }
    public void ready(int slot) { update(slot, 13, 0, 0, 0); }
    public void addWaypoint(int slot, double x, double y, double z) { update(slot, 14, x, y, z); }
    public void clearPath(int slot) { update(slot, 15, 0, 0, 0); }

    /** Consumed on the next multi-target attack, even if no additional target is available. */
    public void volleySeed(int slot, long seed) {
        update(slot, 16, (int) (seed >>> 32), (int) seed, 0);
    }

    public void volley(int slot, int extra, double bonusRange, double stackDamageCap) {
        nonnegative(extra, bonusRange, stackDamageCap);
        update(slot, 17, extra, bonusRange, stackDamageCap);
    }

    public void retaliation(int slot, double boost, int boostTicks, int standTicks,
                            double radius, int cooldown, double heal) {
        nonnegative(boost, boostTicks, standTicks, radius, cooldown, heal);
        requirePair();
        update(slot, 18, boost, boostTicks, standTicks);
        update(slot, 19, radius, cooldown, heal);
    }

    public void weakeningAura(int slot, double radius, int duration, int interval, double weaken, double vulnerable) {
        nonnegative(radius, duration, interval, weaken, vulnerable);
        requirePair();
        update(slot, 20, radius, duration, interval);
        update(slot, 21, weaken, vulnerable, 0);
    }

    public void killBoost(int slot, double boost, int ticks) {
        nonnegative(boost, ticks);
        update(slot, 22, boost, ticks, 0);
    }

    int ownerSlot(UUID ownerId) {
        requireOpen();
        return owners.computeIfAbsent(Objects.requireNonNull(ownerId), ignored -> owners.size() + 1);
    }

    void thunder(int slot, double[][] profile) {
        profile(slot, profile, 23, 12);
    }

    void body(int slot, double[][] profile) {
        profile(slot, profile, 35, 8);
    }

    public void owner(int slot, UUID ownerId) {
        update(slot, 56, ownerSlot(ownerId), 0, 0);
    }

    void atlantis(int slot, double[][] profile, int lane, List<Vec3> points) {
        requireOpen();
        List<Vec3> path = List.copyOf(points);
        boolean writePath = !path.isEmpty() && !path.equals(waterPaths.get(lane));
        if (writePath) {
            if (path.size() < 2) throw new IllegalArgumentException("Incomplete pressure path");
            if (path.size() > CONTROLS_PER_SLOT * capacity - (changes - floorRows) - profile.length - 1) {
                throw new IllegalStateException("Too many lane waypoints");
            }
            for (Vec3 point : path) {
                if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) {
                    throw new IllegalArgumentException("Non-finite water path");
                }
            }
        }
        profile(slot, profile, 43, 13);
        if (writePath) {
            update(slot, 57, 0, 0, 0);
            for (Vec3 point : path) update(slot, 58, point.x, point.y, point.z);
            waterPaths.put(lane, path);
        }
    }

    /** Reserve a second, initially inactive combatant for the summoned fiend, or pass -1. */
    public void lord(int hero, int companion) {
        link(hero, 59, companion);
    }

    void cast(int hero, int skill, int cooldown, double multiplier, double[] parameters, Vec3 point,
              Vec3 direction, double open) {
        if (parameters.length != 9 || skill < 0 || skill > 12 || cooldown < 1 || multiplier < 0 || open < 0) {
            throw new IllegalArgumentException("Invalid skill");
        }
        for (double parameter : parameters) {
            if (parameter < 0) throw new IllegalArgumentException("Negative skill parameter");
        }
        profile(hero, new double[][]{
                {skill, cooldown, multiplier},
                {parameters[0], parameters[1], parameters[2]},
                {parameters[3], parameters[4], parameters[5]},
                {parameters[6], parameters[7], parameters[8]},
                {point.x, point.y, point.z},
                {direction.x, direction.z, open}
        }, 60, 6);
    }

    private int summonId(String key) {
        requireOpen();
        return key == null ? 0 : summonIds.computeIfAbsent(key, ignored -> summonIds.size() + 1);
    }

    void mage(int slot, String prediction, double[][] rows) {
        rows[0][2] = summonId(prediction);
        profile(slot, rows, 66, 13);
    }

    public void mana(int slot, UUID ownerId, int mana) {
        if (mana < 0) throw new IllegalArgumentException("Negative mana");
        update(slot, 79, ownerSlot(ownerId), mana, 0);
    }

    public void waveTarget(int slot, String incomeId, double progress, boolean ranged) {
        update(slot, 80, summonId(incomeId), progress, ranged ? 1 : 0);
    }

    /** A complete End transfer snapshot is validated together before the first tick. */
    public int endTower(Unit unit, kim.biryeong.semiontd.tower.end.EndTower tower, int order) {
        if (unit.monster()) throw new IllegalArgumentException("Expected an End defender");
        var rows = kim.biryeong.semiontd.tower.end.EndWave.profile(tower, ownerSlot(tower.ownerPlayer()), order);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 169, 24);
        return slot;
    }

    /** Bind the beginning of a wave, including each eligible sacrifice in lane order. */
    public int warlockTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower,
                            kim.biryeong.semiontd.entity.tower.SemionTowerEntity entity) {
        if (unit.monster()) throw new IllegalArgumentException("Expected a Warlock defender");
        var rows = kim.biryeong.semiontd.tower.warlock.WarlockWave.profile(tower, ownerSlot(tower.ownerPlayer()), entity);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 193, 24);
        return slot;
    }

    /** Capture the eligible floor once per owner, then run spread locally for this wave. */
    public int cityTower(Unit unit, kim.biryeong.semiontd.tower.ancientcity.AncientCityTower tower,
                         kim.biryeong.semiontd.game.PlayerLane lane) {
        if (unit.monster() || !lane.towers().contains(tower)) throw new IllegalArgumentException("Expected a City defender");
        int owner = ownerSlot(tower.ownerPlayer());
        var rows = kim.biryeong.semiontd.tower.ancientcity.AncientCityWave.profile(tower, lane, owner);
        boolean first = !cityOwners.contains(tower.ownerPlayer());
        var floor = first ? kim.biryeong.semiontd.tower.ancientcity.AncientCityWave.floor(tower, lane) : null;
        int extra = floor == null ? 0 : floor.size();
        reserveFloor(rows.length, extra);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 217, 12);
        if (floor != null) {
            cityOwners.add(tower.ownerPlayer());
            floorRows += extra;
            for (var cell : floor) {
                var pos = cell.position();
                update(slot, 229 + cell.layer(), pos.getX(), pos.getY(), pos.getZ());
            }
        }
        return slot;
    }

    private void reserveFloor(int rows, int extra) {
        if (changes - floorRows + rows > capacity * CONTROLS_PER_SLOT) {
            throw new IllegalStateException("Too many combat profiles");
        }
        if (extra > 65536 - floorRows) throw new IllegalArgumentException("Combat floor too large");
        long bytes = ((long) capacity * CONTROLS_PER_SLOT + floorRows + extra) * CONTROL_BYTES;
        if (bytes > controls.byteSize()) {
            var larger = arena.allocate(Math.min(((long) capacity * CONTROLS_PER_SLOT + 65536) * CONTROL_BYTES,
                    Math.max(bytes, controls.byteSize() * 2)), 8);
            MemorySegment.copy(controls, 0, larger, 0, (long) changes * CONTROL_BYTES);
            controls = larger;
        }
    }

    public void cityEnemy(int slot, boolean income, int logicalOrder, boolean grantsGrowth) {
        if (logicalOrder < 0) throw new IllegalArgumentException("Negative logical order");
        update(slot, 232, income ? 1 : 0, logicalOrder, grantsGrowth ? 1 : 0);
    }

    /** Register in lane order. Growth, skills, soil ownership and purchases are fixed for this wave. */
    public int plantTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower, long seed) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed plant");
        }
        var rows = kim.biryeong.semiontd.tower.plant.PlantCombat.profile(tower, ownerSlot(tower.ownerPlayer()), seed);
        boolean first = !plantOwners.contains(tower.ownerPlayer());
        var floor = first ? kim.biryeong.semiontd.tower.plant.PlantSoilStates.snapshot(tower.ownerPlayer()) : null;
        reserveFloor(rows.length, first ? floor.size() : 0);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 589, 31);
        if (first) {
            plantOwners.add(tower.ownerPlayer());
            floorRows += floor.size();
            for (var cell : floor) update(slot, 620, cell.x(), cell.z(), cell.soil().ordinal() + 1);
        }
        return slot;
    }

    /** Set the game time used by this step for environment pulses and timed skills. */
    public void plantClock(int slot, int gameTime) {
        update(slot, 621, gameTime, 0, 0);
    }

    public void plantRoll(int slot, double special, double regular) {
        update(slot, 622, special, regular, 0);
    }

    /** The endpoint of the next panda dash step after Minecraft's collision check. */
    public void pandaCollision(int slot, Vec3 endpoint) {
        update(slot, 623, endpoint.x, endpoint.y, endpoint.z);
    }

    /** Register a party member after equipment, adventure and opening health are settled. */
    public int heroTower(Unit unit, kim.biryeong.semiontd.tower.hero.HeroPartyTower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Hero Party tower");
        }
        var rows = kim.biryeong.semiontd.tower.hero.HeroCombat.profile(tower, ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 561, 26);
        return slot;
    }

    public void heroEnemy(int slot, boolean income, boolean boss, int order) {
        update(slot, 587, income ? 1 : 0, boss ? 1 : 0, order);
    }

    /** Pass -1 to count the monsters targeting this member in the simulation. */
    public void heroFocus(int slot, int count) {
        update(slot, 588, count, 0, 0);
    }

    /** Register circuits, golems and traps in lane order before advancing time. */
    public int engineerTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower, double height) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Engineer device");
        }
        var rows = kim.biryeong.semiontd.tower.engineer.EngineerCombat.profile(tower,
                ownerSlot(tower.ownerPlayer()), height);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 543, 14);
        return slot;
    }

    public void engineerEnemy(int slot, double progress, double width, double height) {
        update(slot, 557, progress, width, height);
    }

    public void engineerClock(int slot, int elapsed) {
        update(slot, 558, elapsed, 0, 0);
    }

    public void engineerSignal(int slot, boolean powered) {
        update(slot, 559, powered ? 1 : 0, 0, 0);
    }

    public void engineerPress(int slot, int at, int hold) {
        update(slot, 560, at, hold, 0);
    }

    /** Agents and carried copies from the same original use the same link. */
    public int agencyTower(Unit unit, kim.biryeong.semiontd.tower.ProductionTower tower, int link) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || link < 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Future Agency tower at wave start");
        }
        var rows = kim.biryeong.semiontd.tower.futureagency.AgencyCombat.profile(tower,
                ownerSlot(tower.ownerPlayer()), link);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 518, 22);
        return slot;
    }

    public void agencyEnemy(int slot, double progress, int flags, int order) {
        update(slot, 540, progress, flags, order);
    }

    public void agencyClock(int slot, int elapsed) {
        update(slot, 541, elapsed, 0, 0);
    }

    public void agencyCarry(int slot) {
        update(slot, 542, 0, 0, 0);
    }

    /** Snapshot values after the lane opens the wave and chooses a bombardment source. */
    public int pirateTower(Unit unit, kim.biryeong.semiontd.tower.pirate.PirateTower tower, int seed) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Pirate tower at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()), seed);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 490, 24);
        return slot;
    }

    public void pirateEnemy(int slot, double progress, int logicalOrder, int encounterOrder) {
        update(slot, 514, progress, logicalOrder, encounterOrder);
    }

    public void pirateClock(int slot, int elapsed) {
        update(slot, 515, elapsed, 0, 0);
    }

    public void pirateWallet(int slot, int rollSeed, double diamonds, double emeralds) {
        update(slot, 516, rollSeed, diamonds, emeralds);
    }

    public void pirateCloseRound(int slot) {
        update(slot, 517, 0, 0, 0);
    }

    /** Register original towers in lane order. Reserve clone slots before the first step. */
    public int legionTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Legion tower at wave start");
        }
        var rows = kim.biryeong.semiontd.tower.legion.LegionWave.profile(tower, ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 474, 15);
        return slot;
    }

    public int legionReserve(Unit unit) {
        if (tick != 0 || unit.monster()) throw new IllegalArgumentException("Reserve an illusion before combat");
        double[][] rows = new double[15][3];
        rows[0][2] = 1;
        rows[9][1] = 1;
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 474, 15);
        return slot;
    }

    public void legionRemove(int original) {
        update(original, 489, 0, 0, 0);
    }

    /** The replay starts after patch promotion and the opening failure rolls.
     * Supply the seed used for subsequent attack rolls, independently for each tower. */
    public int developerTower(Unit unit, kim.biryeong.semiontd.tower.developer.DeveloperTower tower, long attackSeed) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed developer tower at wave start");
        }
        String species = kim.biryeong.semiontd.tower.developer.DeveloperTowerData.hardcodedType(tower);
        var rows = tower.combatProfile(attackSeed, species.isEmpty() ? 0 : summonId(species));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 446, 27);
        return slot;
    }

    public void developerEnemy(int slot, String type, int order) {
        update(slot, 473, type == null || type.isEmpty() ? 0 : summonId(type), order, 0);
    }

    /** Capture after AdversaryAugments.captureWaveStart. The clock starts on the first tower tick. */
    public int foxTower(Unit unit, kim.biryeong.semiontd.tower.adversary.AdversaryFoxTower tower, long gameTime) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Adversary fox at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()), gameTime);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 415, 28);
        return slot;
    }

    public void foxRival(int slot, kim.biryeong.semiontd.tower.adversary.AdversaryRivalTower tower) {
        update(slot, 443, ownerSlot(tower.ownerPlayer()), tower.rivalKind().scorePerKill(tower.enhanced()),
                tower.enhanced() ? 1 : 0);
    }

    /** Rank in the level entity query, refreshed when targets move between sections. */
    public void foxEnemy(int slot, kim.biryeong.semiontd.entity.monster.Monster enemy, int encounterOrder) {
        update(slot, 444, enemy.laneProgress(),
                enemy.ownerPlayer().isPresent() || enemy.senderTeam().isPresent() ? 1 : 0, encounterOrder);
    }

    public void foxAlly(int slot, kim.biryeong.semiontd.tower.Tower tower) {
        var cards = tower.augmentSnapshot();
        String id = "job_adversary_towers_s";
        if (!tower.isTemporaryCopy() && cards.has(id)) {
            update(slot, 445, ownerSlot(tower.ownerPlayer()), cards.parameter(id, "healthRatio", .25),
                    cards.parameter(id, "radius", 3));
        }
    }

    /** Register before the first dream counter tick of the wave. */
    public int dreamTower(Unit unit, kim.biryeong.semiontd.tower.succubus.SuccubusTower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Succubus tower at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 398, 16);
        return slot;
    }

    public void addDream(int source, int target, int amount) {
        if (source < 0 || source >= size + pending || amount <= 0) throw new IllegalArgumentException("Invalid dream");
        update(target, 414, source, amount, 0);
    }

    /** Capture Army towers after onWaveStarted, before the first tick. */
    public int armyTower(Unit unit, kim.biryeong.semiontd.tower.army.ArmyTower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Army tower at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 385, 12);
        return slot;
    }

    public void armyEnemy(int slot, boolean naturalWave) {
        update(slot, 397, naturalWave ? 1 : 0, 0, 0);
    }

    /** Register the whole lane in placement order before any opening water is supplied. */
    public int oceanTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Ocean tower before wave start");
        }
        var rows = kim.biryeong.semiontd.tower.ocean.OceanWave.profile(tower, ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 367, 18);
        return slot;
    }

    /** Register after onWaveStarted, before the first lane tick. */
    public int illagerTower(Unit unit, kim.biryeong.semiontd.tower.illager.IllagerTower tower, boolean raidOwner) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.currentMaxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed Illager tower at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()), raidOwner);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 350, 16);
        return slot;
    }

    public void illagerEnemy(int slot, boolean owned, int logicalOrder) {
        if (logicalOrder < 0) throw new IllegalArgumentException("Negative monster order");
        update(slot, 366, owned ? 1 : 0, logicalOrder, 0);
    }

    /** Register the formation in lane placement order before ResonanceService.captureWaveStart. */
    public int resonanceTower(Unit unit, kim.biryeong.semiontd.tower.resonance.ResonanceTower tower) {
        if (tick != 0 || unit.monster() || tower.health() <= 0 || tower.attachedLane() == null
                || unit.maxHealth() != tower.maxHealth() || unit.lane() != tower.laneId()) {
            throw new IllegalArgumentException("Expected a placed resonance tower at wave start");
        }
        var rows = tower.combatProfile(ownerSlot(tower.ownerPlayer()));
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 326, 24);
        return slot;
    }

    /** Capture a Nether tower after preparation, before its first tick of this wave. */
    public int netherTower(Unit unit, kim.biryeong.semiontd.tower.nether.NetherTower tower) {
        if (unit.monster() || tower.health() <= 0 || unit.maxHealth() != tower.currentMaxHealth()) {
            throw new IllegalArgumentException("Expected a living Nether tower with matching maximum health");
        }
        var rows = tower.combatProfile();
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 304, 22);
        return slot;
    }

    /** Capture a prepared augment tower immediately before the wave opens. */
    public int augmentTower(Unit unit, kim.biryeong.semiontd.tower.augment.AugmentTower tower, int round) {
        if (unit.monster() || round < 1 || tower.health() <= 0 || tower.attachedLane() == null) {
            throw new IllegalArgumentException("Expected a living augment tower in its preparation phase");
        }
        var rows = kim.biryeong.semiontd.tower.augment.AugmentWave.profile(tower, ownerSlot(tower.ownerPlayer()), round);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 285, 11);
        return slot;
    }

    /** Link metadata for an existing tower slot. Order is its rank by logical UUID in this lane. */
    public void augmentAlly(int slot, kim.biryeong.semiontd.tower.Tower tower, int order) {
        if (order < 0 || tower.health() <= 0) throw new IllegalArgumentException("Invalid ally");
        if (!kim.biryeong.semiontd.augment.AugmentCombat.isFieldTower(tower)) return;
        int type = fieldTypes.computeIfAbsent(tower.type().id(), id -> fieldTypes.size() + 1);
        int flags = (kim.biryeong.semiontd.augment.AugmentCombat.isNormalAttacker(tower) ? 1 : 0)
                | (tower.canReceiveAllyHealing() ? 2 : 0);
        var pos = tower.position();
        profile(slot, new double[][] {
                {ownerSlot(tower.ownerPlayer()), type, flags},
                {pos.x(), pos.y(), pos.z()},
                {order, tower.health(), 0}
        }, 296, 3);
    }

    /** Call after the host moves the workshop. Previously spent points stay spent. */
    public void augmentGround(int slot, kim.biryeong.semiontd.tower.augment.AugmentTower tower) {
        profile(slot, kim.biryeong.semiontd.tower.augment.AugmentWave.ground(tower), 300, 4);
    }

    public void augmentEnemy(int slot, kim.biryeong.semiontd.entity.monster.SemionMonsterEntity entity, int order) {
        if (order < 0) throw new IllegalArgumentException("Invalid enemy order");
        update(slot, 299, kim.biryeong.semiontd.tower.augment.AugmentWave.flags(entity), order, 0);
    }

    /** The grid is the original placement, independent of the moving combat entity. */
    public int petTower(Unit unit, kim.biryeong.semiontd.tower.pet.PetTower tower, int rounds) {
        if (unit.monster() || rounds < 0 || rounds > 1000 || tower.health() <= 0) {
            throw new IllegalArgumentException("Expected a living pet tower and 0..1000 wave starts");
        }
        var rows = kim.biryeong.semiontd.tower.pet.PetWave.profile(tower, ownerSlot(tower.ownerPlayer()), rounds);
        int slot = spawn(unit, Skills.NONE);
        profile(slot, rows, 270, 15);
        return slot;
    }

    /** Reproduce a preparation sequence with a dedicated seed, without consuming the host RNG. */
    public int gambleTower(Unit unit, kim.biryeong.semiontd.tower.Tower tower, long seed,
                           List<kim.biryeong.semiontd.tower.gamble.GambleBet> purchases, int pokerBet) {
        if (unit.monster()) throw new IllegalArgumentException("Expected a Gamble defender");
        var rows = kim.biryeong.semiontd.tower.gamble.GambleWave.profile(tower, ownerSlot(tower.ownerPlayer()),
                seed, purchases, pokerBet);
        if (changes - floorRows + rows.length > capacity * CONTROLS_PER_SLOT) {
            throw new IllegalStateException("Too many Gamble profiles");
        }
        int tail = switch ((int) rows[0][1]) {
            case 0 -> 239;
            case 1, 2 -> 259;
            case 3 -> 265;
            default -> throw new IllegalArgumentException("Unknown Gamble role");
        };
        int slot = spawn(unit, Skills.NONE);
        for (int i = 0; i < rows.length; i++) {
            var row = rows[i];
            update(slot, i < 6 ? 233 + i : tail + i - 6, row[0], row[1], row[2]);
        }
        return slot;
    }

    void insect(int slot, double[][] rows) {
        profile(slot, rows, 159, 10);
    }

    void advancedAnimal(int slot, double[][] rows) {
        profile(slot, rows, 141, 11);
    }

    void advancedUndead(int slot, double[][] rows) {
        profile(slot, rows, 152, 7);
    }

    void villager(int slot, double[][] rows) {
        profile(slot, rows, 121, 19);
    }

    public void villageEnemy(int slot, boolean sent, boolean tank) {
        update(slot, 140, sent ? 1 : 0, tank ? 1 : 0, 0);
    }

    void queen(int slot, double[][] rows, List<Vec3> path) {
        requireOpen();
        if (path.size() == 1 || changes - floorRows + rows.length + path.size() > capacity * CONTROLS_PER_SLOT) {
            throw new IllegalArgumentException("Invalid giant route size");
        }
        for (var point : path) {
            if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) {
                throw new IllegalArgumentException("Non-finite giant route");
            }
        }
        profile(slot, rows, 105, 15);
        for (var point : path) update(slot, 120, point.x, point.y, point.z);
    }

    void frost(int slot, double[][] rows) {
        profile(slot, rows, 81, 22);
    }

    public void fullOperation(int slot, boolean automatic) {
        update(slot, 103, automatic ? 1 : 0, 0, 0);
    }

    public void frostEnemy(int slot, boolean sent, boolean rival) {
        update(slot, 104, sent ? 1 : 0, rival ? 1 : 0, 0);
    }

    private void profile(int slot, double[][] profile, int first, int length) {
        requireOpen();
        if (profile.length != length) throw new IllegalArgumentException("Incomplete ability profile");
        if (changes - floorRows + profile.length > CONTROLS_PER_SLOT * capacity) throw new IllegalStateException("Too many controls");
        for (var row : profile) {
            if (row.length != 3) throw new IllegalArgumentException("Bad profile row");
            for (double value : row) {
                if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite profile row");
            }
        }
        for (int i = 0; i < profile.length; i++) {
            var row = profile[i];
            update(slot, first + i, row[0], row[1], row[2]);
        }
    }

    private void requirePair() {
        if (changes - floorRows + 2 > CONTROLS_PER_SLOT * capacity) throw new IllegalStateException("Too many combat controls in one tick");
    }

    private static void nonnegative(double... values) {
        for (double value : values) {
            if (value < 0 || !Double.isFinite(value)) throw new IllegalArgumentException("Invalid ability parameter");
        }
    }

    public void step() {
        requireOpen();
        try {
            int result = library.step(handle, tick + 1, input, pending, output, capacity, controls, changes, floorRows);
            if (result != size + pending) throw new IllegalStateException("Combat step returned " + result);
            tick++;
            size = result;
            pending = 0;
            changes = 0;
            floorRows = 0;
        } catch (Throwable e) {
            throw new IllegalStateException("Unable to resolve combat tick " + (tick + 1), e);
        }
    }

    public State state(int slot) {
        requireOpen();
        long base = (long) Objects.checkIndex(slot, size) * STATE_BYTES;
        return new State(Math.toIntExact(output.get(JAVA_LONG, base)), output.get(JAVA_DOUBLE, base + 8),
                output.get(JAVA_DOUBLE, base + 16), output.get(JAVA_DOUBLE, base + 24),
                output.get(JAVA_DOUBLE, base + 32), output.get(JAVA_LONG, base + 40),
                output.get(JAVA_DOUBLE, base + 48), output.get(JAVA_LONG, base + 56), output.get(JAVA_LONG, base + 64),
                output.get(JAVA_LONG, base + 72), output.get(JAVA_LONG, base + 80), output.get(JAVA_LONG, base + 88),
                output.get(JAVA_DOUBLE, base + 96), output.get(JAVA_DOUBLE, base + 104), output.get(JAVA_LONG, base + 112),
                output.get(JAVA_DOUBLE, base + 120), output.get(JAVA_DOUBLE, base + 128),
                output.get(JAVA_LONG, base + 136), output.get(JAVA_LONG, base + 144),
                output.get(JAVA_LONG, base + 152), output.get(JAVA_DOUBLE, base + 160), output.get(JAVA_DOUBLE, base + 168),
                output.get(JAVA_LONG, base + 176), output.get(JAVA_DOUBLE, base + 184),
                output.get(JAVA_DOUBLE, base + 192), output.get(JAVA_LONG, base + 200),
                output.get(JAVA_DOUBLE, base + 208), output.get(JAVA_LONG, base + 216), output.get(JAVA_LONG, base + 224),
                output.get(JAVA_DOUBLE, base + 232), output.get(JAVA_DOUBLE, base + 240), output.get(JAVA_DOUBLE, base + 248),
                output.get(JAVA_LONG, base + 256), output.get(JAVA_LONG, base + 264),
                output.get(JAVA_LONG, base + 272) != 0, output.get(JAVA_LONG, base + 280),
                output.get(JAVA_DOUBLE, base + 288), output.get(JAVA_LONG, base + 296) != 0,
                output.get(JAVA_LONG, base + 304), output.get(JAVA_LONG, base + 312),
                output.get(JAVA_LONG, base + 320) != 0, output.get(JAVA_LONG, base + 328) != 0,
                output.get(JAVA_DOUBLE, base + 336), output.get(JAVA_DOUBLE, base + 344),
                output.get(JAVA_DOUBLE, base + 352),
                output.get(JAVA_DOUBLE, base + 360), output.get(JAVA_DOUBLE, base + 368),
                output.get(JAVA_DOUBLE, base + 376), output.get(JAVA_DOUBLE, base + 384),
                output.get(JAVA_DOUBLE, base + 392), output.get(JAVA_DOUBLE, base + 400),
                output.get(JAVA_DOUBLE, base + 408), output.get(JAVA_LONG, base + 416),
                output.get(JAVA_LONG, base + 424), output.get(JAVA_LONG, base + 432) != 0,
                output.get(JAVA_DOUBLE, base + 440), output.get(JAVA_DOUBLE, base + 448),
                output.get(JAVA_DOUBLE, base + 456),
                output.get(JAVA_LONG, base + 464), output.get(JAVA_LONG, base + 472),
                output.get(JAVA_LONG, base + 480), output.get(JAVA_DOUBLE, base + 488),
                output.get(JAVA_DOUBLE, base + 496), output.get(JAVA_DOUBLE, base + 504),
                output.get(JAVA_LONG, base + 512), output.get(JAVA_LONG, base + 520),
                output.get(JAVA_LONG, base + 528), output.get(JAVA_LONG, base + 536) != 0,
                output.get(JAVA_DOUBLE, base + 544), output.get(JAVA_DOUBLE, base + 552),
                output.get(JAVA_LONG, base + 560), output.get(JAVA_LONG, base + 568),
                output.get(JAVA_LONG, base + 576) != 0, output.get(JAVA_LONG, base + 584) != 0,
                output.get(JAVA_LONG, base + 592), output.get(JAVA_DOUBLE, base + 600),
                output.get(JAVA_DOUBLE, base + 608), output.get(JAVA_DOUBLE, base + 616),
                output.get(JAVA_DOUBLE, base + 624), output.get(JAVA_DOUBLE, base + 632),
                output.get(JAVA_LONG, base + 640) != 0, output.get(JAVA_LONG, base + 648) != 0,
                output.get(JAVA_DOUBLE, base + 656), output.get(JAVA_DOUBLE, base + 664),
                output.get(JAVA_LONG, base + 672), output.get(JAVA_DOUBLE, base + 680),
                output.get(JAVA_LONG, base + 688), output.get(JAVA_LONG, base + 696),
                output.get(JAVA_LONG, base + 704) != 0, output.get(JAVA_LONG, base + 712),
                output.get(JAVA_LONG, base + 720) != 0, output.get(JAVA_LONG, base + 728),
                output.get(JAVA_LONG, base + 736), output.get(JAVA_LONG, base + 744),
                output.get(JAVA_LONG, base + 752), output.get(JAVA_DOUBLE, base + 760),
                output.get(JAVA_DOUBLE, base + 768), output.get(JAVA_DOUBLE, base + 776),
                output.get(JAVA_DOUBLE, base + 784), output.get(JAVA_DOUBLE, base + 792),
                output.get(JAVA_LONG, base + 800) != 0, output.get(JAVA_DOUBLE, base + 808),
                output.get(JAVA_DOUBLE, base + 816), output.get(JAVA_LONG, base + 824),
                output.get(JAVA_DOUBLE, base + 832), output.get(JAVA_LONG, base + 840),
                output.get(JAVA_LONG, base + 848) != 0, output.get(JAVA_LONG, base + 856),
                output.get(JAVA_DOUBLE, base + 864), output.get(JAVA_DOUBLE, base + 872),
                output.get(JAVA_DOUBLE, base + 880), warlockState(base), cityState(base), gambleState(base), petState(base),
                neutralState(base), netherState(base), resonanceState(base), illagerState(base), oceanState(base),
                armyState(base),
                dreamState(base),
                foxState(base),
                developerState(base),
                legionState(base),
                pirateState(base),
                agencyState(base),
                engineerState(base),
                heroState(base),
                plantState(base));
    }

    private PlantState plantState(long base) {
        return new PlantState(output.get(JAVA_LONG, base + 3688), output.get(JAVA_LONG, base + 3696),
                output.get(JAVA_LONG, base + 3704), output.get(JAVA_DOUBLE, base + 3712),
                output.get(JAVA_LONG, base + 3720), output.get(JAVA_LONG, base + 3728),
                output.get(JAVA_LONG, base + 3736), output.get(JAVA_LONG, base + 3744) != 0,
                output.get(JAVA_DOUBLE, base + 3752), output.get(JAVA_LONG, base + 3760),
                output.get(JAVA_LONG, base + 3768), output.get(JAVA_DOUBLE, base + 3776),
                output.get(JAVA_DOUBLE, base + 3784), output.get(JAVA_DOUBLE, base + 3792),
                output.get(JAVA_DOUBLE, base + 3800), output.get(JAVA_DOUBLE, base + 3808),
                output.get(JAVA_DOUBLE, base + 3816), output.get(JAVA_LONG, base + 3824),
                output.get(JAVA_LONG, base + 3832), output.get(JAVA_LONG, base + 3840) != 0,
                output.get(JAVA_DOUBLE, base + 3848), output.get(JAVA_DOUBLE, base + 3856),
                output.get(JAVA_DOUBLE, base + 3864), output.get(JAVA_DOUBLE, base + 3872),
                output.get(JAVA_DOUBLE, base + 3880), output.get(JAVA_DOUBLE, base + 3888),
                output.get(JAVA_DOUBLE, base + 3896), output.get(JAVA_DOUBLE, base + 3904),
                output.get(JAVA_DOUBLE, base + 3912), output.get(JAVA_DOUBLE, base + 3920),
                output.get(JAVA_DOUBLE, base + 3928), output.get(JAVA_LONG, base + 3936));
    }

    private HeroState heroState(long base) {
        return new HeroState(output.get(JAVA_LONG, base + 3496), output.get(JAVA_LONG, base + 3504),
                output.get(JAVA_LONG, base + 3512), output.get(JAVA_LONG, base + 3520),
                output.get(JAVA_DOUBLE, base + 3528), output.get(JAVA_LONG, base + 3536),
                output.get(JAVA_DOUBLE, base + 3544), output.get(JAVA_DOUBLE, base + 3552),
                output.get(JAVA_DOUBLE, base + 3560), output.get(JAVA_DOUBLE, base + 3568),
                output.get(JAVA_DOUBLE, base + 3576), output.get(JAVA_LONG, base + 3584),
                output.get(JAVA_LONG, base + 3592), output.get(JAVA_LONG, base + 3600),
                output.get(JAVA_LONG, base + 3608), output.get(JAVA_LONG, base + 3616),
                output.get(JAVA_LONG, base + 3624), output.get(JAVA_DOUBLE, base + 3632),
                output.get(JAVA_DOUBLE, base + 3640), output.get(JAVA_DOUBLE, base + 3648),
                output.get(JAVA_DOUBLE, base + 3656), output.get(JAVA_DOUBLE, base + 3664),
                output.get(JAVA_LONG, base + 3672), output.get(JAVA_LONG, base + 3680));
    }

    private EngineerState engineerState(long base) {
        return new EngineerState(output.get(JAVA_LONG, base + 3304), output.get(JAVA_LONG, base + 3312),
                output.get(JAVA_LONG, base + 3320), output.get(JAVA_LONG, base + 3328),
                output.get(JAVA_LONG, base + 3336), output.get(JAVA_LONG, base + 3344),
                output.get(JAVA_LONG, base + 3352), output.get(JAVA_LONG, base + 3360),
                output.get(JAVA_LONG, base + 3368), output.get(JAVA_LONG, base + 3376),
                output.get(JAVA_LONG, base + 3384), output.get(JAVA_LONG, base + 3392),
                output.get(JAVA_LONG, base + 3400), output.get(JAVA_LONG, base + 3408),
                output.get(JAVA_LONG, base + 3416), output.get(JAVA_LONG, base + 3424),
                output.get(JAVA_LONG, base + 3432), output.get(JAVA_LONG, base + 3440),
                output.get(JAVA_DOUBLE, base + 3448), output.get(JAVA_LONG, base + 3456),
                output.get(JAVA_DOUBLE, base + 3464), output.get(JAVA_LONG, base + 3472),
                output.get(JAVA_LONG, base + 3480), output.get(JAVA_LONG, base + 3488));
    }

    private AgencyState agencyState(long base) {
        return new AgencyState(output.get(JAVA_DOUBLE, base + 3112), output.get(JAVA_DOUBLE, base + 3120),
                output.get(JAVA_LONG, base + 3128), output.get(JAVA_LONG, base + 3136),
                output.get(JAVA_LONG, base + 3144), output.get(JAVA_DOUBLE, base + 3152),
                output.get(JAVA_LONG, base + 3160), output.get(JAVA_DOUBLE, base + 3168),
                output.get(JAVA_LONG, base + 3176), output.get(JAVA_LONG, base + 3184),
                output.get(JAVA_LONG, base + 3192), output.get(JAVA_DOUBLE, base + 3200),
                output.get(JAVA_DOUBLE, base + 3208), output.get(JAVA_DOUBLE, base + 3216),
                output.get(JAVA_DOUBLE, base + 3224), output.get(JAVA_LONG, base + 3232),
                output.get(JAVA_LONG, base + 3240), output.get(JAVA_DOUBLE, base + 3248),
                output.get(JAVA_DOUBLE, base + 3256), output.get(JAVA_LONG, base + 3264),
                output.get(JAVA_DOUBLE, base + 3272), output.get(JAVA_DOUBLE, base + 3280),
                output.get(JAVA_LONG, base + 3288), output.get(JAVA_LONG, base + 3296));
    }

    private PirateState pirateState(long base) {
        return new PirateState(output.get(JAVA_DOUBLE, base + 2920), output.get(JAVA_LONG, base + 2928),
                output.get(JAVA_LONG, base + 2936), output.get(JAVA_DOUBLE, base + 2944),
                output.get(JAVA_LONG, base + 2952), output.get(JAVA_DOUBLE, base + 2960),
                output.get(JAVA_DOUBLE, base + 2968), output.get(JAVA_DOUBLE, base + 2976),
                output.get(JAVA_LONG, base + 2984), output.get(JAVA_LONG, base + 2992),
                output.get(JAVA_LONG, base + 3000), output.get(JAVA_LONG, base + 3008),
                output.get(JAVA_DOUBLE, base + 3016), output.get(JAVA_LONG, base + 3024),
                output.get(JAVA_DOUBLE, base + 3032), output.get(JAVA_DOUBLE, base + 3040),
                output.get(JAVA_DOUBLE, base + 3048), output.get(JAVA_LONG, base + 3056),
                output.get(JAVA_DOUBLE, base + 3064), output.get(JAVA_LONG, base + 3072),
                output.get(JAVA_LONG, base + 3080), output.get(JAVA_LONG, base + 3088),
                output.get(JAVA_LONG, base + 3096), output.get(JAVA_DOUBLE, base + 3104));
    }

    private LegionState legionState(long base) {
        return new LegionState(output.get(JAVA_LONG, base + 2736), output.get(JAVA_LONG, base + 2744),
                output.get(JAVA_LONG, base + 2752), output.get(JAVA_LONG, base + 2760),
                output.get(JAVA_LONG, base + 2768), output.get(JAVA_LONG, base + 2776),
                output.get(JAVA_LONG, base + 2784), output.get(JAVA_LONG, base + 2792),
                output.get(JAVA_LONG, base + 2800), output.get(JAVA_LONG, base + 2808),
                output.get(JAVA_LONG, base + 2816), output.get(JAVA_LONG, base + 2824),
                output.get(JAVA_LONG, base + 2832), output.get(JAVA_LONG, base + 2840),
                output.get(JAVA_DOUBLE, base + 2848), output.get(JAVA_DOUBLE, base + 2856),
                output.get(JAVA_DOUBLE, base + 2864), output.get(JAVA_DOUBLE, base + 2872),
                output.get(JAVA_DOUBLE, base + 2880), output.get(JAVA_LONG, base + 2888),
                output.get(JAVA_LONG, base + 2896), output.get(JAVA_LONG, base + 2904),
                output.get(JAVA_LONG, base + 2912));
    }

    private DeveloperState developerState(long base) {
        return new DeveloperState(output.get(JAVA_LONG, base + 2552), output.get(JAVA_LONG, base + 2560),
                output.get(JAVA_LONG, base + 2568), output.get(JAVA_LONG, base + 2576),
                output.get(JAVA_LONG, base + 2584), output.get(JAVA_LONG, base + 2592),
                output.get(JAVA_LONG, base + 2600), output.get(JAVA_LONG, base + 2608),
                output.get(JAVA_LONG, base + 2616), output.get(JAVA_LONG, base + 2624),
                output.get(JAVA_LONG, base + 2632), output.get(JAVA_LONG, base + 2640),
                output.get(JAVA_LONG, base + 2648), output.get(JAVA_LONG, base + 2656),
                output.get(JAVA_LONG, base + 2664), output.get(JAVA_LONG, base + 2672),
                output.get(JAVA_LONG, base + 2680), output.get(JAVA_DOUBLE, base + 2688),
                output.get(JAVA_DOUBLE, base + 2696), output.get(JAVA_DOUBLE, base + 2704),
                output.get(JAVA_DOUBLE, base + 2712), output.get(JAVA_LONG, base + 2720),
                output.get(JAVA_LONG, base + 2728));
    }

    private FoxState foxState(long base) {
        return new FoxState(output.get(JAVA_LONG, base + 2360), output.get(JAVA_LONG, base + 2368),
                output.get(JAVA_LONG, base + 2376), output.get(JAVA_DOUBLE, base + 2384),
                output.get(JAVA_DOUBLE, base + 2392), output.get(JAVA_DOUBLE, base + 2400),
                output.get(JAVA_DOUBLE, base + 2408), output.get(JAVA_DOUBLE, base + 2416),
                output.get(JAVA_LONG, base + 2424), output.get(JAVA_LONG, base + 2432),
                output.get(JAVA_LONG, base + 2440), output.get(JAVA_LONG, base + 2448),
                output.get(JAVA_LONG, base + 2456), output.get(JAVA_LONG, base + 2464),
                output.get(JAVA_LONG, base + 2472), output.get(JAVA_DOUBLE, base + 2480),
                output.get(JAVA_LONG, base + 2488), output.get(JAVA_LONG, base + 2496),
                output.get(JAVA_LONG, base + 2504), output.get(JAVA_DOUBLE, base + 2512),
                output.get(JAVA_DOUBLE, base + 2520), output.get(JAVA_DOUBLE, base + 2528),
                output.get(JAVA_LONG, base + 2536), output.get(JAVA_LONG, base + 2544));
    }

    private DreamState dreamState(long base) {
        return new DreamState(output.get(JAVA_LONG, base + 2176), output.get(JAVA_LONG, base + 2184),
                output.get(JAVA_LONG, base + 2192), output.get(JAVA_LONG, base + 2200),
                output.get(JAVA_LONG, base + 2208), output.get(JAVA_DOUBLE, base + 2216),
                output.get(JAVA_LONG, base + 2224), output.get(JAVA_LONG, base + 2232),
                output.get(JAVA_DOUBLE, base + 2240), output.get(JAVA_DOUBLE, base + 2248),
                output.get(JAVA_DOUBLE, base + 2256), output.get(JAVA_DOUBLE, base + 2264),
                output.get(JAVA_LONG, base + 2272), output.get(JAVA_LONG, base + 2280),
                output.get(JAVA_DOUBLE, base + 2288), output.get(JAVA_LONG, base + 2296),
                output.get(JAVA_DOUBLE, base + 2304), output.get(JAVA_DOUBLE, base + 2312),
                output.get(JAVA_LONG, base + 2320), output.get(JAVA_LONG, base + 2328),
                output.get(JAVA_LONG, base + 2336), output.get(JAVA_LONG, base + 2344),
                output.get(JAVA_LONG, base + 2352));
    }

    private ArmyState armyState(long base) {
        return new ArmyState(output.get(JAVA_LONG, base + 2064), output.get(JAVA_LONG, base + 2072),
                output.get(JAVA_LONG, base + 2080), output.get(JAVA_LONG, base + 2088),
                output.get(JAVA_LONG, base + 2096) != 0, output.get(JAVA_LONG, base + 2104),
                output.get(JAVA_LONG, base + 2112) != 0, output.get(JAVA_LONG, base + 2120),
                output.get(JAVA_LONG, base + 2128), output.get(JAVA_DOUBLE, base + 2136),
                output.get(JAVA_DOUBLE, base + 2144), output.get(JAVA_DOUBLE, base + 2152),
                output.get(JAVA_DOUBLE, base + 2160), output.get(JAVA_LONG, base + 2168) != 0);
    }

    private OceanState oceanState(long base) {
        return new OceanState(output.get(JAVA_DOUBLE, base + 1960), output.get(JAVA_LONG, base + 1968),
                output.get(JAVA_LONG, base + 1976), output.get(JAVA_LONG, base + 1984),
                output.get(JAVA_DOUBLE, base + 1992), output.get(JAVA_LONG, base + 2000),
                output.get(JAVA_LONG, base + 2008) != 0, output.get(JAVA_DOUBLE, base + 2016),
                output.get(JAVA_DOUBLE, base + 2024), output.get(JAVA_LONG, base + 2032),
                output.get(JAVA_LONG, base + 2040), output.get(JAVA_LONG, base + 2048),
                output.get(JAVA_LONG, base + 2056));
    }

    private IllagerState illagerState(long base) {
        return new IllagerState(output.get(JAVA_LONG, base + 1808) != 0, output.get(JAVA_LONG, base + 1816),
                output.get(JAVA_LONG, base + 1824), output.get(JAVA_LONG, base + 1832),
                output.get(JAVA_LONG, base + 1840), output.get(JAVA_LONG, base + 1848),
                output.get(JAVA_LONG, base + 1856), output.get(JAVA_LONG, base + 1864) != 0,
                output.get(JAVA_DOUBLE, base + 1872), output.get(JAVA_DOUBLE, base + 1880),
                output.get(JAVA_DOUBLE, base + 1888), output.get(JAVA_DOUBLE, base + 1896),
                output.get(JAVA_DOUBLE, base + 1904), output.get(JAVA_LONG, base + 1912),
                output.get(JAVA_DOUBLE, base + 1920), output.get(JAVA_LONG, base + 1928),
                output.get(JAVA_LONG, base + 1936), output.get(JAVA_LONG, base + 1944),
                output.get(JAVA_LONG, base + 1952));
    }

    private ResonanceState resonanceState(long base) {
        return new ResonanceState(output.get(JAVA_LONG, base + 1704), output.get(JAVA_LONG, base + 1712),
                output.get(JAVA_LONG, base + 1720), output.get(JAVA_DOUBLE, base + 1728),
                output.get(JAVA_DOUBLE, base + 1736), output.get(JAVA_LONG, base + 1744),
                output.get(JAVA_LONG, base + 1752), output.get(JAVA_LONG, base + 1760),
                output.get(JAVA_DOUBLE, base + 1768), output.get(JAVA_DOUBLE, base + 1776),
                output.get(JAVA_LONG, base + 1784), output.get(JAVA_LONG, base + 1792),
                output.get(JAVA_LONG, base + 1800));
    }

    private NetherState netherState(long base) {
        return new NetherState(output.get(JAVA_LONG, base + 1576) != 0, output.get(JAVA_LONG, base + 1584),
                output.get(JAVA_LONG, base + 1592), output.get(JAVA_LONG, base + 1600),
                output.get(JAVA_LONG, base + 1608), output.get(JAVA_LONG, base + 1616) != 0,
                output.get(JAVA_DOUBLE, base + 1624), output.get(JAVA_LONG, base + 1632),
                output.get(JAVA_LONG, base + 1640), output.get(JAVA_LONG, base + 1648) != 0,
                output.get(JAVA_LONG, base + 1656) != 0, output.get(JAVA_LONG, base + 1664),
                output.get(JAVA_LONG, base + 1672), output.get(JAVA_DOUBLE, base + 1680),
                output.get(JAVA_DOUBLE, base + 1688), output.get(JAVA_DOUBLE, base + 1696));
    }

    private NeutralState neutralState(long base) {
        return new NeutralState(output.get(JAVA_LONG, base + 1408), output.get(JAVA_LONG, base + 1416) != 0,
                output.get(JAVA_LONG, base + 1424), output.get(JAVA_LONG, base + 1432),
                output.get(JAVA_LONG, base + 1440), output.get(JAVA_LONG, base + 1448),
                output.get(JAVA_LONG, base + 1456), output.get(JAVA_LONG, base + 1464),
                output.get(JAVA_DOUBLE, base + 1472), output.get(JAVA_LONG, base + 1480),
                output.get(JAVA_LONG, base + 1488), output.get(JAVA_LONG, base + 1496),
                output.get(JAVA_DOUBLE, base + 1504), output.get(JAVA_LONG, base + 1512),
                output.get(JAVA_LONG, base + 1520), output.get(JAVA_LONG, base + 1528),
                output.get(JAVA_LONG, base + 1536), output.get(JAVA_LONG, base + 1544),
                output.get(JAVA_LONG, base + 1552) != 0, output.get(JAVA_LONG, base + 1560) != 0,
                output.get(JAVA_LONG, base + 1568));
    }

    private PetState petState(long base) {
        return new PetState(output.get(JAVA_DOUBLE, base + 1304), output.get(JAVA_LONG, base + 1312),
                output.get(JAVA_DOUBLE, base + 1320), output.get(JAVA_LONG, base + 1328) != 0,
                output.get(JAVA_LONG, base + 1336), output.get(JAVA_LONG, base + 1344) != 0,
                output.get(JAVA_LONG, base + 1352), output.get(JAVA_LONG, base + 1360),
                output.get(JAVA_LONG, base + 1368) != 0, output.get(JAVA_LONG, base + 1376) != 0,
                output.get(JAVA_DOUBLE, base + 1384), output.get(JAVA_LONG, base + 1392),
                output.get(JAVA_LONG, base + 1400));
    }

    private GambleState gambleState(long base) {
        return new GambleState(output.get(JAVA_DOUBLE, base + 1112), output.get(JAVA_LONG, base + 1120),
                output.get(JAVA_LONG, base + 1128) != 0, output.get(JAVA_DOUBLE, base + 1136),
                output.get(JAVA_DOUBLE, base + 1144), output.get(JAVA_DOUBLE, base + 1152),
                output.get(JAVA_DOUBLE, base + 1160), output.get(JAVA_LONG, base + 1168),
                output.get(JAVA_DOUBLE, base + 1176), output.get(JAVA_DOUBLE, base + 1184),
                output.get(JAVA_DOUBLE, base + 1192), output.get(JAVA_DOUBLE, base + 1200),
                output.get(JAVA_DOUBLE, base + 1208), output.get(JAVA_LONG, base + 1216),
                output.get(JAVA_LONG, base + 1224), output.get(JAVA_LONG, base + 1232),
                output.get(JAVA_LONG, base + 1240), output.get(JAVA_LONG, base + 1248),
                output.get(JAVA_LONG, base + 1256), output.get(JAVA_LONG, base + 1264),
                output.get(JAVA_LONG, base + 1272), output.get(JAVA_DOUBLE, base + 1280),
                output.get(JAVA_DOUBLE, base + 1288), output.get(JAVA_DOUBLE, base + 1296));
    }

    private CityState cityState(long base) {
        return new CityState(output.get(JAVA_LONG, base + 1016), output.get(JAVA_LONG, base + 1024),
                output.get(JAVA_LONG, base + 1032), output.get(JAVA_LONG, base + 1040),
                output.get(JAVA_LONG, base + 1048), output.get(JAVA_LONG, base + 1056),
                output.get(JAVA_LONG, base + 1064), output.get(JAVA_DOUBLE, base + 1072),
                output.get(JAVA_LONG, base + 1080) != 0, output.get(JAVA_DOUBLE, base + 1088),
                output.get(JAVA_LONG, base + 1096), output.get(JAVA_LONG, base + 1104));
    }

    private WarlockState warlockState(long base) {
        return new WarlockState(output.get(JAVA_LONG, base + 888), output.get(JAVA_LONG, base + 896),
                output.get(JAVA_DOUBLE, base + 904), output.get(JAVA_DOUBLE, base + 912),
                output.get(JAVA_DOUBLE, base + 920), output.get(JAVA_DOUBLE, base + 928),
                output.get(JAVA_DOUBLE, base + 936), output.get(JAVA_LONG, base + 944),
                output.get(JAVA_DOUBLE, base + 952), output.get(JAVA_DOUBLE, base + 960),
                output.get(JAVA_DOUBLE, base + 968), output.get(JAVA_LONG, base + 976) != 0,
                output.get(JAVA_LONG, base + 984), output.get(JAVA_LONG, base + 992) != 0,
                output.get(JAVA_LONG, base + 1000), output.get(JAVA_LONG, base + 1008));
    }

    private void requireOpen() {
        if (closed || Thread.currentThread() != owner) {
            throw new IllegalStateException("Closed combat match or wrong thread");
        }
    }

    @Override
    public void close() {
        if (closed) return;
        requireOpen();
        closed = true;
        try {
            if (library.close(handle) != 0) throw new IllegalStateException("Invalid combat handle");
        } catch (Throwable e) {
            throw new IllegalStateException("Could not release combat match", e);
        } finally {
            arena.close();
        }
    }
}
