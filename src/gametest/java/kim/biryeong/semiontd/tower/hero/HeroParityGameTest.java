package kim.biryeong.semiontd.tower.hero;

import static kim.biryeong.semiontd.tower.hero.HeroPartyTowers.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class HeroParityGameTest {
    private static final String ARENA = "semion-td-gametest:combat_arena";
    private enum Mode { BASE, LOADOUT, HEAL, FOCUS, EXECUTE, BLADE, TEAM, SQUAD }
    private record Member(double health, double max, int target, double damage, int period, double guard,
                          double speed, double bonus, int attacks, int augments, int pulses, int cooldown) {}
    private record Enemy(double hp, double slow, double fatigue, double mark) {}
    private record Frame(List<Member> members, List<Enemy> enemies) {}

    @GameTest(structure = ARENA)
    public void rolesAndRanks(GameTestHelper helper) {
        for (var type : all()) {
            for (boolean pack : new boolean[]{false, true}) {
                var frames = CombatReplay.compare(type.id() + pack,
                        () -> run(helper, List.of(type), HeroWeapon.SWORD, 0, Mode.BASE, pack, 91));
                if (frames.getLast().members().getFirst().attacks() < 4) {
                    throw new AssertionError("Missing attack " + type.id());
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void equipmentAndFifthLevelEffects(GameTestHelper helper) {
        for (var weapon : HeroWeapon.values()) {
            for (int level : new int[]{0, 1, 3, 5}) {
                var frames = CombatReplay.compare(weapon + " " + level, () ->
                        run(helper, List.of(HERO), weapon, level, Mode.LOADOUT, level == 5, 130));
                if (frames.getLast().members().getFirst().attacks() < 6) throw new AssertionError("Missing weapon cycle");
            }
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void greatswordAtQuarterHealth(GameTestHelper helper) {
        var frames = CombatReplay.compare("blade", () -> run(helper,
                List.of(HERO), HeroWeapon.GREATSWORD, 3, Mode.BLADE, false, 133));
        if (frames.stream().noneMatch(frame -> frame.enemies().getFirst().hp() == 29.5)) {
            throw new AssertionError("Expected 40.5 damage at 70/280 HP, got " + frames.getLast());
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void supportAndHealing(GameTestHelper helper) {
        var board = List.of(HERO, companion(HeroCompanionRole.KNIGHT, 4), companion(HeroCompanionRole.PRIEST, 4),
                companion(HeroCompanionRole.BARD, 4));
        var trace = CombatReplay.compare("healing", () -> run(helper, board, HeroWeapon.TOME, 5, Mode.HEAL, false, 109));
        var first = trace.getFirst().members().getFirst();
        if (first.guard() < .1 || trace.get(63).members().getFirst().speed() < .3
                || trace.getLast().members().getFirst().health() <= first.health()) {
            throw new AssertionError("Missing health, formation or encore " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void focusFireAndArmor(GameTestHelper helper) {
        var board = List.of(companion(HeroCompanionRole.KNIGHT, 3), HERO);
        var frames = CombatReplay.compare("focus", () -> run(helper, board, HeroWeapon.SWORD, 5, Mode.FOCUS, true, 15));
        var first = frames.getFirst().members().getFirst();
        if (first.max() - first.health() > 16 || first.health() >= first.max()) {
            throw new AssertionError("Focus defense not applied " + first);
        }
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void executeComboAndKillHaste(GameTestHelper helper) {
        var frames = CombatReplay.compare("rogue", () -> run(helper,
                List.of(companion(HeroCompanionRole.ROGUE, 4)), HeroWeapon.SWORD, 0, Mode.EXECUTE, false, 140));
        if (frames.stream().noneMatch(frame -> frame.members().getFirst().speed() > 0)
                || frames.getLast().members().getFirst().speed() != 0) throw new AssertionError("Missing pursuit cycle");
        helper.succeed();
    }

    @GameTest(structure = ARENA)
    public void jointAttacksMagicAndSlashes(GameTestHelper helper) {
        var board = List.of(HERO, companion(HeroCompanionRole.ARCHER, 4), companion(HeroCompanionRole.KNIGHT, 4),
                companion(HeroCompanionRole.MAGE, 4), companion(HeroCompanionRole.BARD, 4));
        for (var mode : List.of(Mode.TEAM, Mode.SQUAD)) {
            var trace = CombatReplay.compare("party " + mode,
                    () -> run(helper, board, HeroWeapon.SWORD, mode == Mode.TEAM ? 1 : 5, mode, true, 105));
            var last = trace.getLast();
            if (last.members().getFirst().augments() < 10 || last.enemies().get(1).hp() >= 58000) {
                throw new AssertionError("Missing party attack " + last);
            }
        }
        helper.succeed();
    }

    private static TowerBalanceConfig settings(boolean pack) {
        var base = TowerBalanceConfig.defaultConfig();
        if (!pack) return base;
        var towers = new LinkedHashMap<>(base.towers());
        var abilities = new LinkedHashMap<>(base.abilities());
        for (var t : all()) {
            double amount = isHero(t) ? 14.4 : t == companion(HeroCompanionRole.PRIEST, 4) ? 21.6 : t.damage();
            towers.put(t.id(), new TowerBalanceConfig.TowerStats(t.mineralCost(), t.maxHealth() * 1.2,
                    t.range(), amount, t.attackIntervalTicks(), t.aggroPriority()));
        }
        var global = new LinkedHashMap<>(abilities.get(HeroPartyBalance.GLOBAL_CONFIG_ID));
        for (int level = 1; level <= 5; level++) {
            global.computeIfPresent("armorHealth" + level, (key, value) -> value * 1.2);
        }
        abilities.put(HeroPartyBalance.GLOBAL_CONFIG_ID, global);
        double[] weaponDamage = {14.4, 24, 13.2, 19.2, 9.6};
        for (var weapon : HeroWeapon.values()) {
            var stats = new LinkedHashMap<>(abilities.get(weapon.configId()));
            stats.put("damage", weaponDamage[weapon.ordinal()]);
            abilities.put(weapon.configId(), stats);
        }
        return new TowerBalanceConfig(towers, base.upgradeCosts(), abilities);
    }

    private static PlayerLane lane(GameTestHelper helper, UUID owner) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        var boss = Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 13)));
        var layout = new LaneRegionLayout(1, origin, List.of(origin.add(6, 0, 6)), boss,
                BlockBounds.of(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(14, 6, 14))),
                List.of(GridPosition.from(helper.absolutePos(new BlockPos(10, 2, 11)))));
        return new PlayerLane(TeamId.RED, 1, owner, helper.getLevel(), layout);
    }

    private static AugmentSnapshot cards() {
        return new AugmentSnapshot(AugmentConfig.defaults(), List.of("s", "g1", "g2", "p").stream().map(tag ->
                new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "semiontd:job_hero_party_" + tag,
                        PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList());
    }

    private static void equip(PlayerLane lane, HeroWeapon weapon, int level, Mode mode) {
        var state = HeroPartyStates.state(lane.ownerPlayer());
        if (mode == Mode.FOCUS || mode == Mode.HEAL || mode == Mode.SQUAD) {
            lane.disableMonsters();
            state.assignQuest(null, 10, null);
            state.markHeroAtWaveStart(HeroWeapon.SWORD, null);
            if (state.finishQuest(lane, null) <= 0) throw new AssertionError("Missing quest reward");
            for (int j = 0; j < 5; j++) state.upgradeArmor();
        }
        state.addWeapon(weapon);
        if (!state.equip(weapon)) throw new AssertionError("Cannot equip " + weapon);
        for (int j = 0; j < level; j++) {
            if (!state.upgradeWeapon(weapon)) throw new AssertionError("Cannot upgrade " + weapon);
        }
    }
    private static List<Frame> run(GameTestHelper helper, List<TowerType> board, HeroWeapon weapon, int level,
                                   Mode mode, boolean pack, int ticks) {
        var old = TowerBalanceRuntime.current();
        TowerBalanceRuntime.apply(settings(pack));
        // For the seven starting quests, this UUID selects WAVE_CLEAR at round 10.
        var owner = new UUID(0, 3);
        var lane = lane(helper, owner);
        var actors = new ArrayList<SemionTowerEntity>();
        var goals = new ArrayList<TowerAttackMonsterGoal>();
        var enemies = new ArrayList<SemionMonsterEntity>();
        var trace = new ArrayList<Frame>();
        int n = board.size();
        int count = 4;
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + count) : null) {
            equip(lane, weapon, level, mode);
            if (mode == Mode.TEAM || mode == Mode.SQUAD) lane.assignAugmentSnapshot(cards());
            for (int i = 0; i < n; i++) {
                var type = TowerBalanceRuntime.resolve(board.get(i));
                var grid = GridPosition.from(helper.absolutePos(new BlockPos(5 + i % 2, 2, 5 + i / 2)));
                var tower = (HeroPartyTower) ProductionTowerCatalog.entry(type).orElseThrow().factory()
                        .create(type, owner, TeamId.RED, 1, grid, grid);
                lane.addTower(tower);
                var a = tower.runtimeEntity(lane).orElseThrow();
                a.setNoAi(true);
                a.setNoGravity(true);
                actors.add(a);
                goals.add(new TowerAttackMonsterGoal(a));
            }
            lane.markWaveStarted(11);
            for (int i = 0; i < n; i++) {
                var a = actors.get(i);
                var t = (HeroPartyTower) a.runtimeTower();
                if (mode == Mode.HEAL && i < 3) {
                    t.syncHealth(25 + i * 80);
                    t.onStateChanged(lane);
                }
                if (match != null) {
                    match.heroTower(new CombatMatch.Unit(a.getUUID(), false, 1, t.primaryDamageType().ordinal(),
                            t.type().attackIntervalTicks(), 0, a.getX(), a.getY(), a.getZ(), t.currentMaxHealth(),
                            t.type().damage(), t.type().range(), a.chaseSpeedModifier(), 0, 0, t.aggroPriority()), t);
                }
            }
            for (int j = 0; j < count; j++) {
                var at = actors.getFirst().position().add(1.2 + j * .25, 0, j * .11);
                double hp = j == 1 ? 60000 : 50000;
                if (j == 0 && mode == Mode.EXECUTE) hp = 143;
                if (j == 0 && mode == Mode.BLADE) hp = 280;
                String id = j == 2 ? "boss_hero" : "hero_" + j;
                var m = new Monster(id, TeamId.RED, 1, Optional.empty(), j == 1 ? Optional.of(TeamId.BLUE) : Optional.empty(),
                        hp, 0, 20, AttackKind.MELEE, "minecraft:zombie", 0);
                var e = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                e.configureFrom(m, lane.laneLayout());
                e.setUUID(new UUID(36, j + 1));
                e.setPos(at);
                e.setNoAi(true);
                e.setNoGravity(true);
                if (!helper.getLevel().addFreshEntity(e)) throw new AssertionError("Spawn failed");
                m.markMinecraftEntitySpawned(e.getId(), at.x, at.y, at.z);
                m.syncLaneProgress(.7 - j * .12);
                lane.activeMonsters().add(m);
                enemies.add(e);
                if (mode == Mode.FOCUS) e.setTarget(actors.getFirst());
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(e.getUUID(), true, 1, 0, 500, 0, at.x, at.y, at.z,
                            hp, 20, 4, 0, 0, 0, m.targetPriorityScore()), CombatMatch.Skills.NONE);
                    match.heroEnemy(slot, j == 1, j == 2, j);
                    if (mode == Mode.FOCUS && j == 0) match.forcedTarget(slot, 0);
                    else match.sleep(slot, ticks + 1);
                }
            }
            if (mode == Mode.FOCUS && match != null) match.heroFocus(0, count);
            for (int tick = 1; tick <= ticks; tick++) {
                for (var a : actors) a.runtimeTower().tick(lane);
                for (var goal : goals) goal.tick();
                if (mode == Mode.FOCUS && tick == 1) {
                    actors.getFirst().hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(enemies.getFirst()), 20);
                }
                var members = new ArrayList<Member>();
                for (var a : actors) {
                    var t = (HeroPartyTower) a.runtimeTower();
                    var hero = t instanceof HeroTower h ? h : null;
                    var c = t instanceof HeroCompanionTower ally ? ally : null;
                    members.add(new Member(t.health(), t.currentMaxHealth(), enemies.indexOf(a.currentAttackTarget()),
                            a.attackDamageAmount(null), a.attackIntervalTicks(),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                            a.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                            hero == null ? c.attacks() : hero.attacks(), hero == null ? 0 : hero.augmentAttacks(),
                            c == null ? 0 : c.pulses(), c == null ? 0 : c.supportCooldown()));
                }
                var expected = new Frame(members, enemies.stream().map(e -> new Enemy(e.runtimeMonster().health(),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_MOVE_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION),
                        e.activeTimedEffectMagnitude(TimedEffectType.MONSTER_TOWER_DAMAGE_TAKEN_BONUS))).toList());
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var actual = read(match, n, count);
                    if (!expected.equals(actual)) throw new AssertionError(board.getFirst().id() + " " + weapon
                            + " " + level + " " + mode + " pack=" + pack + " tick=" + tick
                            + " java=" + expected + " rust=" + actual);
                }
                for (var a : actors) a.aiStep();
                for (var e : enemies) if (e.isAlive()) e.aiStep();
            }
            if (match != null && (mode == Mode.TEAM || mode == Mode.SQUAD)) {
                var counters = match.state(0).hero();
                if (counters.shots() != counters.augment() / 3 || counters.party() != counters.augment() / 5
                        || counters.slashes() != counters.augment() / 3) {
                    throw new AssertionError("Wrong attack frequencies " + counters);
                }
            }
            return trace;
        } finally {
            enemies.forEach(SemionMonsterEntity::discard);
            lane.clearTowers();
            HeroPartyStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
            TowerBalanceRuntime.apply(old);
        }
    }

    private static Frame read(CombatMatch match, int n, int count) {
        var members = new ArrayList<Member>();
        var enemies = new ArrayList<Enemy>();
        for (int i = 0; i < n; i++) {
            var out = match.state(i);
            var s = out.hero();
            members.add(new Member(out.health(), out.effectiveMaxHealth(), out.target() < 0 ? -1 : out.target() - n,
                    s.power(), (int) s.interval(), s.guard(), s.speed(), s.bonus(), (int) s.attacks(), (int) s.augment(),
                    (int) s.pulses(), (int) s.cooldown()));
        }
        for (int i = n; i < n + count; i++) {
            var out = match.state(i);
            var s = out.hero();
            enemies.add(new Enemy(out.health(), s.slow(), s.fatigue(), s.mark()));
        }
        return new Frame(members, enemies);
    }
}
