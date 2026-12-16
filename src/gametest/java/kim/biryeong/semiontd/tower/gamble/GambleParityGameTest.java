package kim.biryeong.semiontd.tower.gamble;

import static kim.biryeong.semiontd.tower.gamble.GambleGameTest.*;
import static kim.biryeong.semiontd.tower.gamble.GambleTowers.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;

public final class GambleParityGameTest {
    private record Account(double score, long attempts, boolean insured, double hp, double physical, double range,
                           double magic, long charges) {}
    private record Frame(Account account, double hp, double max, double physical, double magic, double range,
                         long links, long diamonds, List<Double> victims) {}
    private static final List<GambleBet> BETS = List.of(GambleBet.ODD, GambleBet.EVEN, GambleBet.TWO_DICE,
            GambleBet.SLOTS, GambleBet.TWO_DICE, GambleBet.ODD);

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void paidRollsPhysicalMagicSplitAndJackpotCap(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            for (boolean pack : List.of(false, true)) {
                TowerBalanceRuntime.apply(balance(pack));
                var insured = CombatReplay.compare("insurance", () -> run(helper, KING, List.of(),
                        List.of(GambleBet.ODD, GambleBet.EVEN), 12, 3, false));
                if (!insured.getFirst().account().insured() || insured.getFirst().account().score() != 30) {
                    throw new AssertionError("Missing insured loss " + insured.getFirst());
                }
                for (var type : List.of(GAMBLER, KING, DARK_KING)) {
                    var result = CombatReplay.compare(type.id(), () -> run(helper, type, List.of(),
                            type == GAMBLER ? List.of(GambleBet.ODD) : BETS, 0, 18, true));
                    if (result.getFirst().account().attempts() == 0 || result.getFirst().victims().getFirst() >= 50000
                            || result.getFirst().victims().getLast() != 50000) {
                        throw new AssertionError("Purchase or splash " + result.getFirst());
                    }
                }
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void diceAndSlotsUsePerSourceRollsAndRestoreOnDeath(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            for (boolean pack : List.of(false, true)) {
                TowerBalanceRuntime.apply(balance(pack));
                for (var support : List.of(DICE_T1, DICE_T2, DICE_T3, SPECTATOR_T1, SPECTATOR_T2, SPECTATOR_T3)) {
                    for (long seed : new long[]{0, 23, 55, 95, 155, -150}) {
                        var result = CombatReplay.compare(support.id(), () -> run(helper, KING, List.of(support),
                                List.of(), seed, 4, seed == 23));
                        if (result.getFirst().victims().getFirst() >= 50000 || result.getLast().links() > 0) {
                            throw new AssertionError("Support not removed " + result);
                        }
                    }
                }
            }
            var cards = List.of(DICE_T3, SPECTATOR_T2, SPECTATOR_T1, SPECTATOR_T3, SPECTATOR_T2);
            var mixed = CombatReplay.compare("support cap", () -> run(helper, DARK_KING, cards, BETS, 263, 18, true));
            if (mixed.getFirst().links() != 3) throw new AssertionError("Spectator link cap " + mixed.getFirst());
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private record Promoted(int form, double score, double hp, double physical, double magic, double range, long bets) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void promotionThresholdsChangeBaseStatsAndRetainBetHistory(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            var defaults = TowerBalanceConfig.defaultConfig();
            TowerBalanceRuntime.apply(defaults);
            kim.biryeong.semiontd.tower.ProductionTowerCatalogs.reloadBuiltIns(defaults);
            for (var bet : List.of(GambleBet.ODD, GambleBet.EVEN)) {
                var result = CombatReplay.compare("promotion " + bet, () -> promote(helper, bet));
                if (result.form() != (bet == GambleBet.ODD ? 1 : 2) || result.bets() != 6
                        || result.score() != (bet == GambleBet.ODD ? 400 : -200)) {
                    throw new AssertionError("Wrong promotion " + result);
                }
            }
        } finally {
            TowerBalanceRuntime.apply(original);
            kim.biryeong.semiontd.tower.ProductionTowerCatalogs.reloadBuiltIns(original);
        }
        helper.succeed();
    }

    private static Promoted promote(GameTestHelper helper, GambleBet bet) {
        UUID owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        var spot = floor(helper, 4, 2, 4);
        var original = new GamblerTower(GAMBLER, owner, TeamId.RED, 1, spot, spot);
        original.setData(GamblerTower.STATE, new GambleState(25, 1, 2, .5, 0,
                bet == GambleBet.ODD ? 330 : -160, java.util.Set.of(), 5, "history"));
        lane.addTower(original);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(1) : null) {
            if (match != null) add(match, lane, original, 12, List.of(bet), 0);
            original.resolvePurchase(bet, RandomSource.create(12));
            var option = kim.biryeong.semiontd.tower.ProductionTowerCatalog.upgrade(GAMBLER, bet.upgradeId()).orElseThrow();
            original.onUpgradeCompleted(lane, original, option);
            var tower = (GamblerTower) lane.towerAt(spot);
            var e = entity(lane, tower);
            var attack = tower.currentAttackDamage(e);
            var frame = new Promoted(isKing(tower.type()) ? 1 : isDarkKing(tower.type()) ? 2 : 0, tower.gambleScore(),
                    tower.currentMaxHealth(), attack.physical(), attack.magic(), e.attackRange(), tower.state().totalBets());
            if (match != null) {
                match.step();
                var g = match.state(0).gamble();
                var actual = new Promoted((int) g.form(), g.score(), g.hp(), g.physical(), g.magic(), g.range(), g.bets());
                if (!frame.equals(actual)) throw new AssertionError("Promotion java=" + frame + " rust=" + actual);
            }
            return frame;
        } finally {
            lane.clearTowers();
        }
    }

    private record PokerFrame(long score, double hp, long mask, double near, double far,
                              double attack, double speed, double armor) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void pokerWagersDrawWithoutReplacementAndResolveDeathOnce(GameTestHelper helper) {
        var original = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            for (int seed : new int[]{0, 1, 2, 4, 6, 33, 142, 385}) {
                for (int wager : new int[]{200, 1000}) {
                    var f = CombatReplay.compare("table " + seed + "/" + wager, () -> poker(helper, seed, wager));
                    if (f.far() != 3000 || seed == 2 && (f.hp() != 0 || f.near() != 3000)
                            || seed != 2 && f.near() >= 3000 || seed == 385 && wager == 1000 && f.mask() != 7) {
                        throw new AssertionError("Table " + seed + " " + f);
                    }
                }
            }
        } finally {
            TowerBalanceRuntime.apply(original);
        }
        helper.succeed();
    }

    private static PokerFrame poker(GameTestHelper helper, int seed, int wager) {
        var owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        var spot = floor(helper, 5, 2, 5);
        var table = new PokerTableTower(POKER_TABLE, owner, TeamId.RED, 1, spot, spot);
        var victims = new ArrayList<SemionMonsterEntity>();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(3) : null) {
            lane.addTower(table);
            var actor = entity(lane, table);
            if (match != null) add(match, lane, table, seed, List.of(), wager);
            for (int n = 1; n <= 2; n++) {
                var victim = spawnTarget(helper, lane, actor.position().add(n == 1 ? 1 : 3, 0, 0),
                        "poker-" + n, 3000, 20, 25);
                victims.add(victim);
                if (match != null) {
                    int j = match.spawn(new CombatMatch.Unit(victim.getUUID(), true, 1, 0, 20, 0, victim.getX(),
                            victim.getY(), victim.getZ(), 3000, n == 1 ? 5000 : 0, 4, 0, 20, 25, 0),
                            CombatMatch.Skills.NONE);
                    if (n == 1) match.forcedTarget(j, 0);
                }
            }
            var rng = RandomSource.create(seed);
            var hand = GamblePoker.draw(rng::nextInt);
            table.resolveHand(lane, wager, hand, rng::nextInt);
            long mask = 0;
            for (var debuff : table.deathDebuffs()) mask |= 1L << debuff.ordinal();
            double hp = hand.destroyed() ? 0 : table.currentMaxHealth();
            if (!hand.destroyed()) lane.killTower(table);
            var main = victims.getFirst();
            var frame = new PokerFrame(hand.score(), hp, mask, main.runtimeMonster().health(),
                    victims.getLast().runtimeMonster().health(),
                    main.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_DAMAGE_REDUCTION),
                    main.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION),
                    main.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ARMOR_REDUCTION));
            if (match != null) {
                match.step();
                var out = match.state(0).gamble();
                var target = match.state(1).gamble();
                var actual = new PokerFrame(out.hand(), out.hp(), out.debuffs(), match.state(1).health(),
                        match.state(2).health(), target.weaken(), target.slow(), target.armor());
                if (!actual.equals(frame)) throw new AssertionError("Poker " + seed + "/" + wager
                        + " java=" + frame + " rust=" + actual);
            }
            return frame;
        } finally {
            victims.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }

    private static TowerBalanceConfig balance(boolean pack) {
        var defaults = TowerBalanceConfig.defaultConfig();
        if (!pack) return defaults;
        var stats = new LinkedHashMap<>(defaults.towers());
        for (var type : GambleTowers.all()) {
            var base = defaults.statsFor(type);
            boolean support = isSpectator(type) || isDice(type);
            stats.put(type.id(), new TowerBalanceConfig.TowerStats(base.mineralCost(), support ? 10.0 : base.maxHealth(),
                    base.range(), base.damage() * 2, base.attackIntervalTicks(), base.aggroPriority()));
        }
        return new TowerBalanceConfig(stats, defaults.upgradeCosts(), defaults.abilities());
    }

    private static int add(CombatMatch match, PlayerLane lane, Tower tower, long seed, List<GambleBet> bets, int wager) {
        var t = tower.type();
        var e = entity(lane, tower);
        return match.gambleTower(new CombatMatch.Unit(e.getUUID(), false, 1, 0, t.attackIntervalTicks(), 0,
                e.getX(), e.getY(), e.getZ(), t.maxHealth(), t.damage(), t.range(), 0, 0, 0,
                tower.aggroPriority()), tower, seed, bets, wager);
    }

    private static List<Frame> run(GameTestHelper helper, TowerType type, List<TowerType> supports,
                                   List<GambleBet> bets, long seed, int ticks, boolean cards) {
        var owner = UUID.randomUUID();
        var lane = testLane(helper, owner);
        AreaEffectLaneIndex.register(lane);
        lane.assignAugmentSnapshot(augmentSnapshot(cards ? new String[]{"job_gamble_s", "job_gamble_g1",
                "job_gamble_g2", "job_gamble_p"} : new String[]{"job_gamble_s"}));
        var economy = new PlayerEconomy(EconomyConfig.defaultConfig());
        GambleSpectatorRewards.openRound(owner, economy);
        long start = economy.diamond();
        var spot = floor(helper, 5, 2, 5);
        var gambler = new GamblerTower(TowerBalanceRuntime.resolve(type), owner, TeamId.RED, 1, spot, spot);
        var sources = new ArrayList<GambleSupportTower>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var frames = new ArrayList<Frame>();
        int n = 1 + supports.size();
        int count = supports.isEmpty() ? 14 : 2;
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count + 1) : null) {
            lane.addTower(gambler);
            if (match != null) add(match, lane, gambler, seed, bets, 0);
            var rng = RandomSource.create(seed);
            for (var bet : bets) gambler.resolvePurchase(bet, rng);
            gambler.syncMaxHealth(gambler.effectBaseMaxHealth(), false);
            gambler.syncHealth(gambler.currentMaxHealth());
            gambler.onStateChanged(lane);
            var actor = entity(lane, gambler);
            actor.setNoAi(true);
            for (var sup : supports) {
                var at = floor(helper, 4 + sources.size() % 3, 2, 4 - sources.size() / 3);
                var tower = new GambleSupportTower(TowerBalanceRuntime.resolve(sup), owner, TeamId.RED, 1, at, at);
                lane.addTower(tower);
                long stream = seed + sources.size();
                if (match != null) add(match, lane, tower, stream, List.of(), 0);
                entity(lane, tower).getRandom().setSeed(stream);
                tower.onWaveStarted(lane, 1);
                sources.add(tower);
            }
            for (int i = 0; i < count; i++) {
                var pos = actor.position().add(i == count - 1 ? 4 : i * .1, 0, 1);
                var e = spawnTarget(helper, lane, pos, "gamble-" + i, 50000, 100, 25);
                e.runtimeMonster().syncLaneProgress(i == 0 ? .8 : .1);
                enemies.add(e);
                if (match != null) {
                    int j = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 20, 0, e.getX(), e.getY(), e.getZ(),
                            50000, 0, 0, 0, 100, 25, e.runtimeMonster().targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.sleep(j, 500);
                }
            }
            if (match != null && !sources.isEmpty()) {
                int hitter = match.spawn(new CombatMatch.Unit(UUID.randomUUID(), true, 1, 0, 500, 0, actor.getX() + 20,
                        actor.getY(), actor.getZ(), 50000, 50000, 30, 0, 0, 0, 1), CombatMatch.Skills.NONE);
                match.forcedTarget(hitter, 1);
                match.sleep(hitter, 1);
            }
            var goal = new TowerAttackMonsterGoal(actor);
            for (int tick = 1; tick <= ticks; tick++) {
                gambler.tick(lane);
                if (gambler.isDestroyed(lane)) throw new AssertionError("Unexpected gambler death");
                goal.tick();
                actor.aiStep();
                if (tick == 2 && !sources.isEmpty()) lane.killTower(sources.getFirst());
                var s = gambler.state();
                var split = gambler.currentAttackDamage(actor);
                var frame = new Frame(new Account(s.cumulativeScore(), s.totalBets(), s.has(GambleAbility.LOSS_INSURANCE),
                        s.maxHealthDelta(), s.damageDelta(), s.rangeDelta(), s.magicDamageDelta(), gambler.jackpotCharges()),
                        gambler.health(), gambler.currentMaxHealth(), split.physical(), split.magic(), actor.attackRange(),
                        GambleRoundEffects.spectatorLinkCount(lane, owner, spot), economy.diamond() - start,
                        enemies.stream().map(e -> e.runtimeMonster().health()).toList());
                frames.add(frame);
                if (match == null) continue;
                match.step();
                var out = match.state(0);
                var g = out.gamble();
                var victims = new ArrayList<Double>();
                for (int i = 0; i < count; i++) victims.add(match.state(n + i).health());
                long diamonds = 0;
                for (int j = 1; j < n; j++) diamonds += match.state(j).gamble().diamonds();
                var actual = new Frame(new Account(g.score(), g.bets(), g.insured(), g.healthDelta(), g.damageDelta(),
                        g.rangeDelta(), g.magicDelta(), g.charges()), out.health(), out.effectiveMaxHealth(),
                        g.physical(), g.magic(), g.range(), g.links(), diamonds, victims);
                if (!actual.equals(frame)) {
                    throw new AssertionError(type.id() + "/" + supports.stream().map(TowerType::id).toList()
                            + "/" + seed + " tick=" + tick + " java=" + frame + " rust=" + actual);
                }
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            GambleSpectatorRewards.closeRound(owner);
            GambleRoundEffects.clearAll(lane, owner);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
