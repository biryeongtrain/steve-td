package kim.biryeong.semiontd.tower.pet;

import static kim.biryeong.semiontd.tower.pet.PetGameTest.*;
import static kim.biryeong.semiontd.tower.pet.PetTowers.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.ProductionTowerCatalogs;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class PetParityGameTest {
    private record Snapshot(double hp, double max, double bond, long partial, double praise, boolean adult,
                            long owner, boolean active, long neighbors, long pack, boolean family, boolean solo,
                            double multiplier, long hits) {}
    private record Frame(List<Snapshot> pets, List<Double> enemies) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void everyOwnerEveryCompanionAndBothGrowthCurves(GameTestHelper helper) {
        withBalances(false, () -> {
            var owners = List.of(BUTLER_T1, BUTLER_T2, TRAINER_T1, TRAINER_T2, KEEPER_T1, KEEPER_T2);
            var groups = List.of(List.of(DOG_T1, CAT_T1, BIRD_T1), List.of(DOG_T2, CAT_T2, BIRD_T2),
                    List.of(DOG_T3, CAT_T3, BIRD_T3));
            for (var owner : owners) {
                for (var group : groups) {
                    var roster = List.of(owner, group.getFirst(), group.get(1), group.getLast());
                    var frame = CombatReplay.compare(owner.id() + "/" + group.getFirst().id(),
                            () -> run(helper, roster, 6, 1, false, false)).getFirst();
                    if (frame.pets().get(1).bond() <= 0 || !frame.pets().get(2).solo()
                            || frame.enemies().getFirst() >= 1000) {
                        throw new AssertionError("Missing growth or hit " + frame);
                    }
                }
            }
        });
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void leaderRallySplashAndBirdHealingWithEarlyAndActualAdulthood(GameTestHelper helper) {
        withBalances(false, () -> {
            for (int rounds : List.of(1, 12)) {
                var roster = List.of(TRAINER_T2, DOG_T1, CAT_T1, BIRD_T1, CAT_T1, DOG_T1);
                var trace = CombatReplay.compare("pet family " + rounds, () -> run(helper, roster, rounds, 39, true, false));
                var dog = trace.getFirst().pets().get(1);
                boolean family = rounds > 1;
                if (dog.family() != family || dog.pack() != (family ? 5 : 2) || dog.neighbors() != 5
                        || trace.getFirst().pets().get(2).solo() != family
                        || trace.getLast().pets().get(1).hits() != 0
                        || trace.getLast().enemies().get(1) >= 1000) {
                    throw new AssertionError("Missing family effects " + trace.getFirst() + " / " + trace.getLast());
                }
            }
        });
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void splashKillsSpendPraiseBeyondThePerRoundCap(GameTestHelper helper) {
        withBalances(true, () -> {
            var trace = CombatReplay.compare("splash praise",
                    () -> run(helper, List.of(BUTLER_T2, CAT_T3), 1, 1, false, true));
            var cat = trace.getFirst().pets().get(1);
            if (cat.partial() != 0 || cat.praise() != 5 || trace.getFirst().enemies().stream().filter(h -> h == 0).count() != 6) {
                throw new AssertionError("Wrong splash credit " + trace);
            }
        });
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void ownerDeathKeepsLoyaltyAndLosesOnlyTheOutputBonus(GameTestHelper helper) {
        withBalances(false, () -> {
            var frames = CombatReplay.compare("pet owner lost", () -> ownerLoss(helper));
            var before = frames.getFirst();
            var after = frames.getLast();
            if (!before.active() || after.active() || after.owner() != 0 || after.neighbors() != 1
                    || after.bond() != before.bond() || after.hp() != before.hp()
                    || after.multiplier() != before.multiplier() * PetBalance.lostPetMultiplier()) {
                throw new AssertionError("Unexpected loyalty change " + frames);
            }
        });
        helper.succeed();
    }

    private static List<Snapshot> ownerLoss(GameTestHelper helper) {
        var lane = testLane(helper);
        var owner = tower(KEEPER_T2, position(helper, 5, 2, 5));
        var dog = tower(DOG_T2, position(helper, 6, 2, 5));
        var frames = new ArrayList<Snapshot>();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(3) : null) {
            lane.addTower(owner);
            lane.addTower(dog);
            dog.addBond(50);
            if (match != null) {
                capture(match, owner, lane, 1);
                capture(match, dog, lane, 1);
                var e = owner.runtimeEntity(lane).orElseThrow();
                int hitter = match.spawn(new CombatMatch.Unit(java.util.UUID.randomUUID(), true, 1, 0, 100, 0,
                        e.getX() + 20, e.getY(), e.getZ(), 1000, 5000, 30, 0, 0, 0, 1), CombatMatch.Skills.NONE);
                match.forcedTarget(hitter, 0);
                match.sleep(hitter, 1);
            }
            owner.onWaveStarted(lane, 1);
            dog.onWaveStarted(lane, 1);
            for (int tick = 1; tick <= 2; tick++) {
                if (tick == 2 && !lane.killTower(owner)) throw new AssertionError("Owner must die");
                var frame = snapshot(dog);
                frames.add(frame);
                if (match == null) continue;
                match.step();
                var actual = snapshot(match.state(1));
                if (!frame.equals(actual)) {
                    throw new AssertionError("Owner death tick=" + tick + " java=" + frame + " rust=" + actual);
                }
            }
            return frames;
        } finally {
            lane.clearTowers();
        }
    }

    private static void withBalances(boolean praise, Runnable test) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            if (praise) {
                var abilities = new LinkedHashMap<>(defaults.abilities());
                var globals = new LinkedHashMap<>(abilities.get(PetBalance.CONFIG_ID));
                globals.put("praiseKillsPerBond", 1.);
                abilities.put(PetBalance.CONFIG_ID, globals);
                defaults = new TowerBalanceConfig(defaults.towers(), defaults.upgradeCosts(), abilities);
            }
            for (var config : List.of(defaults, packBalance(defaults))) {
                TowerBalanceRuntime.apply(config);
                ProductionTowerCatalogs.reloadBuiltIns(config);
                test.run();
            }
        } finally {
            TowerBalanceRuntime.apply(original);
            ProductionTowerCatalogs.reloadBuiltIns(original);
        }
    }

    private static TowerBalanceConfig packBalance(TowerBalanceConfig defaults) {
        var stats = new LinkedHashMap<>(defaults.towers());
        for (var type : List.of(DOG_T1, DOG_T2, DOG_T3)) {
            var base = defaults.statsFor(type);
            double hp = switch (PetTowers.tier(type)) {
                case 1 -> 200;
                case 2 -> 360;
                default -> 620;
            };
            stats.put(type.id(), new TowerBalanceConfig.TowerStats(base.mineralCost(), hp,
                    base.range(), base.damage(), base.attackIntervalTicks(), base.aggroPriority()));
        }
        var abilities = new LinkedHashMap<>(defaults.abilities());
        var globals = new LinkedHashMap<>(abilities.get(PetBalance.CONFIG_ID));
        globals.put("bondAttackPerPoint", .007);
        globals.put("bondHealthPerPoint", .003);
        abilities.put(PetBalance.CONFIG_ID, globals);
        return new TowerBalanceConfig(stats, defaults.upgradeCosts(), abilities);
    }

    private static AugmentSnapshot cards(PetTower leader) {
        return new AugmentSnapshot(AugmentConfig.defaults(),
                List.of(PetTower.LARGE_YARD, PetTower.LEADER, PetTower.GROWN_UP, PetTower.FAMILY).stream()
                        .map(card -> new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, card,
                                PlayerAugmentState.Outcome.SELECTED, null, card.equals(PetTower.LEADER)
                                ? new AugmentChoice(leader.logicalId(), null, "") : AugmentChoice.none())).toList());
    }

    private static void capture(CombatMatch match, PetTower t, PlayerLane lane, int rounds) {
        var e = t.runtimeEntity(lane).orElseThrow();
        var type = t.type();
        match.petTower(new CombatMatch.Unit(e.getUUID(), false, 1, 0, type.attackIntervalTicks(), 0,
                e.getX(), e.getY(), e.getZ(), type.maxHealth(), type.damage(), type.range(), 0, 0, 0,
                t.aggroPriority()), t, rounds);
    }

    private static Snapshot snapshot(PetTower t) {
        return new Snapshot(t.health(), t.currentMaxHealth(), t.bond(), t.killsTowardPraise(), t.praiseThisRound(),
                t.isAdult(), t.loyalOwnerPosition() == null ? -1 : 0, t.hasActiveOwner(), t.yardCompanions(),
                t.packSize(), t.hasFamilyYard(), t.isSoloCat(), t.isOwner() ? 0 : t.companionDamageMultiplier(), t.leaderHits());
    }

    private static Snapshot snapshot(CombatMatch.State out) {
        var s = out.pet();
        return new Snapshot(out.health(), out.effectiveMaxHealth(), s.bond(), s.partial(), s.praise(), s.adult(),
                s.owner(), s.active(), s.neighbors(), s.size(), s.family(), s.solo(), s.multiplier(), s.leaderHits());
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> types, int rounds, int ticks,
                                   boolean augmented, boolean praise) {
        var lane = testLane(helper);
        var pets = new ArrayList<PetTower>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int[][] cells = {{5, 5}, {6, 5}, {6, 6}, {5, 6}, {5, 4}, {7, 5}};
        int n = types.size();
        int count = 9;
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < n; i++) {
                var pet = tower(types.get(i), position(helper, cells[i][0], 2, cells[i][1]));
                pets.add(pet);
                lane.addTower(pet);
            }
            if (augmented) lane.assignAugmentSnapshot(cards(pets.get(1)));
            PetBondService.refresh(lane);
            for (int i = 1; i < n; i++) {
                var pet = pets.get(i);
                pet.syncHealth(pet.currentMaxHealth() * (0.25 + .05 * i));
                pet.onStateChanged(lane);
            }
            if (match != null) for (var t : pets) capture(match, t, lane, rounds);
            for (int round = 1; round <= rounds; round++) {
                for (var t : pets) t.onWaveStarted(lane, round);
            }
            var goals = pets.stream().map(t -> new TowerAttackMonsterGoal(t.runtimeEntity(lane).orElseThrow())).toList();
            var pos = pets.get(1).runtimeEntity(lane).orElseThrow().position().add(.125, 0, .5);
            for (int i = 0; i < count; i++) {
                double hp = i == 0 ? augmented ? 50000 : 1000 : praise ? 1 : 1000;
                var e = spawnMonster(helper, lane, "pet-" + i,
                        pos.add(i == count - 1 ? 4 : .125 * i, 0, 0), hp);
                e.runtimeMonster().syncLaneProgress(i == 0 ? .95 : .1);
                enemies.add(e);
                if (match != null) {
                    boolean attacks = i == 0 && pets.get(1).role() == PetRole.DOG;
                    int slot = match.spawn(new CombatMatch.Unit(e.runtimeMonster().logicalId(), true, 1, 0, 20, 0,
                            e.getX(), e.getY(), e.getZ(), hp, attacks ? 10 : 0, attacks ? 3 : 0,
                            0, 0, 0, e.runtimeMonster().targetPriorityScore()),
                            CombatMatch.Skills.NONE);
                    if (attacks) match.forcedTarget(slot, 1);
                    else match.sleep(slot, 500);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                for (var goal : goals) goal.tick();
                var front = pets.get(1);
                if (front.role() == PetRole.DOG && tick % 20 == 1) {
                    var e = front.runtimeEntity(lane).orElseThrow();
                    e.applyTransferredDamage(front.modifyIncomingDamage(e, e.damageSources().generic(), 10));
                }
                var frame = new Frame(pets.stream().map(PetParityGameTest::snapshot).toList(),
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList());
                frames.add(frame);
                if (match == null) continue;
                match.step();
                for (int i = 0; i < n; i++) {
                    var actual = snapshot(match.state(i));
                    var expected = frame.pets().get(i);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(types.get(i).id() + " tick=" + tick + " java=" + expected + " rust=" + actual);
                    }
                }
                for (int i = 0; i < count; i++) {
                    double actual = match.state(n + i).health();
                    double expected = frame.enemies().get(i);
                    if (expected != actual) {
                        throw new AssertionError(types.getFirst().id() + "/" + types.get(1).id() + " tick=" + tick
                                + " enemy=" + i + " java=" + expected + " rust=" + actual);
                    }
                }
                if (augmented && tick == ticks && match.state(1).pet().assists() != 2) {
                    throw new AssertionError("Expected one assist per other species");
                }
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
