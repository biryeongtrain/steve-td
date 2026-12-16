package kim.biryeong.semiontd.tower.pirate;

import static kim.biryeong.semiontd.tower.pirate.PirateTowers.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.combat.CombatMatch;
import kim.biryeong.semiontd.combat.CombatReplay;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.config.WaveConfig;
import kim.biryeong.semiontd.game.PlayerEconomy;
import kim.biryeong.semiontd.game.SemionGame;
import kim.biryeong.semiontd.game.SemionPlayer;
import kim.biryeong.semiontd.job.PirateTowerJob;
import kim.biryeong.semiontd.map.GameArena;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class PirateParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private static final int SEED = 263;
    private enum Mode { BASIC, SALVO, GUARD, HASTE, KILL, CHESTS }
    private record Member(double hp, double max, int target, double opening, int charges, boolean first,
                          double power, int period, double range, double guard, double haste, int fleet) {}
    private record Frame(List<Member> members, List<Double> enemies, double slow, double coins, double gems,
                         int shells, int shots, double cannon, int stock, int opened, boolean free) {}

    @GameTest(structure = ARENA)
    public void everyPirateOnOpeningAndExpiry(GameTestHelper helper) {
        for (var type : PirateTowers.all()) {
            var trace = CombatReplay.compare(type.id().toString(),
                    () -> run(helper, List.of(type), Mode.BASIC, 128));
            if (type.damage() > 0 && trace.getLast().enemies().getFirst() >= 50000) {
                throw new AssertionError("Missing attack " + type.id());
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void fleetShellsAndCannonSnapshot(GameTestHelper helper) {
        var trace = CombatReplay.compare("salvo", () -> run(helper,
                List.of(FIRST_NAVIGATOR, ADMIRAL, CAPABLANCA, GUIDE), Mode.SALVO, 205));
        if (trace.getFirst().members().getFirst().power() != 43
                || trace.getFirst().shells() != 4 || trace.getFirst().shots() != 5 || trace.getLast().shots() != 0
                || trace.getLast().cannon() <= trace.getLast().members().get(2).power()) {
            throw new AssertionError("Missing opening snapshot or delayed shots " + trace.getFirst());
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void guardCapsAndSwordsmanBuffs(GameTestHelper helper) {
        var trace = CombatReplay.compare("guard", () -> run(helper,
                List.of(IRON_SWORDSMAN, DROPPED_ANCHOR, DEEP_ANCHOR, ANCIENT_ANCHOR), Mode.GUARD, 245));
        var first = trace.getFirst().members().getFirst();
        if (first.guard() < .14 || first.hp() >= first.max() || trace.getLast().members().getFirst().guard() != 0) {
            throw new AssertionError("Missing capped guard or expiry " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void soulReaverDeathBoost(GameTestHelper helper) {
        var trace = CombatReplay.compare("haste", () -> run(helper,
                List.of(SOUL_REAVER_DECKHAND, SWORDSMAN, CAPABLANCA), Mode.HASTE, 67));
        if (trace.get(1).members().size() != 2 || trace.get(1).members().getFirst().haste() < .59
                || trace.getLast().members().getFirst().haste() != 0) {
            throw new AssertionError("Missing haste " + trace.get(1));
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void deckhandIncomeWithFerrymen(GameTestHelper helper) {
        var trace = CombatReplay.compare("kills", () -> run(helper,
                List.of(LOOKOUT_DECKHAND, FERRYMAN, LEGENDARY_FERRYMAN, PARROT), Mode.KILL, 10));
        if (trace.getFirst().coins() < 1115) throw new AssertionError("Missing income " + trace.getFirst());
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void closingRoundConsumesChestsExactlyOnce(GameTestHelper helper) {
        var trace = CombatReplay.compare("chests", () -> run(helper,
                List.of(IRON_SWORDSMAN, FERRYMAN, SHABBY_CHEST, EMPIRE_CHEST, DEEP_CHEST, FANTASY_CHEST), Mode.CHESTS, 3));
        Frame last = trace.getLast();
        if (last.stock() != 1 || last.opened() != 1 || !last.free() || last.coins() <= 2900 || last.members().size() != 2) {
            throw new AssertionError("Missing settlement " + last);
        }
        helper.succeed();
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner, SemionGame game) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        var player = new SemionPlayer(owner, "pirate-test", TeamId.RED, 1, new PlayerEconomy(EconomyConfig.defaultConfig()));
        player.assignJob(new PirateTowerJob());
        player.economy().overrideStartingValues(1099, 599, 10, 1);
        game.players().put(owner, player);
        game.teams().get(TeamId.RED).activate();
        game.teams().get(TeamId.RED).addPlayer(player, helper.getLevel(), layout);
        PirateStates.open(game, player);
        PirateStates.replaySeed(owner, SEED);
        PirateStates.recordDiamondSpend(player, 333);
        PirateStates.recordEmeraldSpend(player, 50000);
        return game.playerLane(owner).orElseThrow();
    }

    private static AugmentSnapshot cards(Mode mode) {
        List<String> ids = switch (mode) {
            case SALVO -> List.of("g2", "p");
            case CHESTS -> List.of("s", "g1", "p");
            default -> List.of();
        };
        return new AugmentSnapshot(AugmentConfig.defaults(), ids.stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_pirate_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static Member member(SemionTowerEntity a, List<SemionMonsterEntity> enemies) {
        var t = (PirateTower) a.runtimeTower();
        return new Member(t.health(), t.currentMaxHealth(), enemies.indexOf(a.currentAttackTarget()),
                a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                t.remainingParrotAttacks(), t.hasIronOpening(), a.attackDamageAmount(null), a.attackIntervalTicks(),
                a.attackRange(), a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS), PirateAugments.fleetLeft(t));
    }

    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, Mode mode, int ticks) {
        var old = TowerBalanceRuntime.current();
        var config = TowerBalanceConfig.defaultConfig();
        if (mode == Mode.SALVO) {
            var abilities = new java.util.LinkedHashMap<>(config.abilities());
            var first = new java.util.LinkedHashMap<>(abilities.get(FIRST_NAVIGATOR.id()));
            first.put("spendStep", 50.0);
            abilities.put(FIRST_NAVIGATOR.id(), first);
            config = new TowerBalanceConfig(config.towers(), config.upgradeCosts(), abilities);
        }
        TowerBalanceRuntime.apply(config);
        var owner = UUID.randomUUID();
        var game = new SemionGame(EconomyConfig.defaultConfig(), WaveConfig.defaultConfig(), new GameArena(Map.of()));
        var lane = lane(helper, owner, game);
        var bank = PirateStates.player(owner).economy();
        AreaEffectLaneIndex.register(lane);
        var towers = new ArrayList<PirateTower>();
        var actors = new ArrayList<SemionTowerEntity>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var frames = new ArrayList<Frame>();
        int n = board.size();
        int count = mode == Mode.CHESTS ? 0 : 3;
        int hit = mode == Mode.GUARD ? 10 : mode == Mode.HASTE ? 500 : 0;
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(5 + i % 2, 2, 5 + i / 2)));
                var tower = (PirateTower) ProductionTowerCatalog.entry(type).orElseThrow().factory()
                        .create(type, owner, TeamId.RED, 1, grid, grid);
                tower.recordPlacementEconomy(type.mineralCost(), i == 2 ? 1 : 2);
                lane.addTower(tower);
                var actor = tower.runtimeEntity(lane).orElseThrow();
                actor.setNoAi(true);
                actor.setNoGravity(true);
                towers.add(tower);
                actors.add(actor);
                goals.add(new TowerAttackMonsterGoal(actor));
            }
            lane.assignAugmentSnapshot(cards(mode));
            if (mode == Mode.GUARD) {
                var sold = new PirateTower(BOAT_SINGER, owner, TeamId.RED, 1, towers.getFirst().position());
                PirateTower.notifyTowerSold(lane, sold);
            }
            if (lane.augmentSnapshot().has(PirateAugments.CANNON)) {
                PirateAugments.onSelected(lane, PirateAugments.CANNON, AugmentConfig.defaults());
            }
            lane.markWaveStarted(6);
            if (match != null) {
                for (int i = 0; i < n; i++) {
                    var t = towers.get(i);
                    var a = actors.get(i);
                    match.pirateTower(new CombatMatch.Unit(a.getUUID(), false, 1, 0,
                            t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                            t.type().damage(), t.type().range(), a.canChaseTargets() ? a.chaseSpeedModifier() : 0,
                            0, 0, t.aggroPriority()), t, SEED);
                }
            }
            for (int j = 0; j < count; j++) {
                var at = actors.getFirst().position().add(1.3 + j * .2, 0, j * .15);
                double hp = (mode == Mode.KILL && j < 2) || (mode == Mode.SALVO && j == 0) ? 2 : 50000;
                var m = new Monster("pirate_" + j, TeamId.RED, 1, Optional.empty(), Optional.empty(),
                        hp, 0, j == 0 ? hit : 10, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(owner.getLeastSignificantBits(), j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Failed to spawn enemy");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.95 - .1 * j);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            hp, m.attackDamage(), 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.pirateEnemy(slot, m.laneProgress(), j, j);
                    if (hit > 0 && j == 0) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                if (mode == Mode.CHESTS && tick >= 2) {
                    for (var tower : towers) tower.onRoundEnded(lane, 6);
                    if (match != null) match.pirateCloseRound(0);
                }
                for (var t : towers) {
                    if (!lane.towers().contains(t)) continue;
                    t.tick(lane);
                    if (t.isDestroyed(lane)) t.notifyDeath(lane);
                }
                PirateAugments.replayTick(lane, helper.getLevel().getGameTime() + tick - 1);
                for (int i = 0; i < n; i++) if (actors.get(i).isAlive()) goals.get(i).tick();
                if (tick == 1 && hit > 0) {
                    actors.getFirst().hurtServer(helper.getLevel(),
                            helper.getLevel().damageSources().mobAttack(enemies.getFirst()), hit);
                }
                double slow = count == 0 ? 0 : enemies.getFirst().activeTimedEffectMagnitude(
                        TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION);
                var expected = new Frame(actors.stream().filter(SemionTowerEntity::isAlive)
                        .map(a -> member(a, enemies)).toList(), enemies.stream().map(e -> e.runtimeMonster().health()).toList(),
                        slow, bank.diamond(), bank.emerald(), PirateAugments.pendingShells(owner),
                        PirateAugments.pendingCannonShots(owner), PirateAugments.cannonDamage(owner),
                        PirateAugments.cannonStacks(owner), PirateAugments.opened(owner), PirateAugments.freeChestAvailable(owner));
                frames.add(expected);
                if (match != null) {
                    match.step();
                    var members = new ArrayList<Member>();
                    int shells = 0;
                    for (int i = 0; i < n; i++) {
                        var out = match.state(i);
                        var p = out.pirate();
                        shells += (int) p.shells();
                        if (out.health() <= 0) continue;
                        int target = out.target() < 0 ? -1 : out.target() - n;
                        members.add(new Member(out.health(), out.effectiveMaxHealth(), target, p.opening(),
                                (int) p.openingLeft(), p.first() != 0, p.power(), (int) p.interval(), p.range(),
                                p.guard(), p.haste(), (int) p.fleet()));
                    }
                    var hp = new ArrayList<Double>();
                    for (int j = n; j < n + count; j++) hp.add(match.state(j).health());
                    var p = match.state(0).pirate();
                    var actual = new Frame(members, hp, count == 0 ? 0 : match.state(n).pirate().slow(), p.diamonds(),
                            p.gems(), shells, (int) p.shots(), p.cannon(), (int) p.stock(), (int) p.opened(), p.free() != 0);
                    if (!expected.equals(actual)) {
                        throw new AssertionError(board.getFirst().id() + " " + mode + " tick=" + tick
                                + " java=" + expected + " rust=" + actual);
                    }
                }
                for (var a : actors) if (a.isAlive()) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            return frames;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            PirateStates.close(owner);
            game.close();
            TowerBalanceRuntime.apply(old);
        }
    }
}
