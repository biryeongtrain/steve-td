package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.augment.AugmentChoice;
import kim.biryeong.semiontd.augment.AugmentConfig;
import kim.biryeong.semiontd.augment.AugmentRarity;
import kim.biryeong.semiontd.augment.AugmentSnapshot;
import kim.biryeong.semiontd.augment.PlayerAugmentState;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.ProductionTowerCatalog;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.mage.MageProphetTower;
import kim.biryeong.semiontd.tower.mage.MageSpell;
import kim.biryeong.semiontd.tower.mage.MageStates;
import kim.biryeong.semiontd.tower.mage.MageTowerLifecycle;
import kim.biryeong.semiontd.tower.mage.MageTowers;
import kim.biryeong.semiontd.tower.mage.MageWizardTower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class MageParityGameTest {
    private record Frame(long mana, long casts, boolean used, double wave, double income, double other) {}
    private record Trace(List<Frame> frames, int finalMana) {}

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void allSpellsMatchManaDamageAndRoundProduction(GameTestHelper helper) {
        for (MageSpell spell : MageSpell.values()) {
            for (int variant = 0; variant < 3; variant++) {
                var board = new ArrayList<>(List.of(MageTowers.MAGIC_CORE, MageTowers.WIZARD, MageTowers.PROPHET));
                if (variant == 1 && spell != MageSpell.MAGIC_AMPLIFICATION) {
                    board.add(MageTowers.spellType(MageSpell.MAGIC_AMPLIFICATION));
                }
                board.add(MageTowers.spellType(spell));
                int ticks = switch (spell) {
                    case DIMENSIONAL_COLLAPSE -> 45;
                    case MAGIC_AMPLIFICATION, PROJECTILE_BARRIER -> 4;
                    default -> 500;
                };
                var trace = compare(helper, board, variant, ticks);
                var end = trace.frames().getLast();
                if (!end.used() || end.casts() < 1 || (spell != MageSpell.PROJECTILE_BARRIER
                        && spell != MageSpell.MAGIC_AMPLIFICATION && end.wave() >= 5000)) {
                    throw new AssertionError("Spell did not fire " + spell + " " + end);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(structure = "semion-td-gametest:combat_arena")
    public void everyPredictionIgnoresTheSameNaturalMonsterAndExecutesOnlyOneIncome(GameTestHelper helper) {
        for (TowerType prediction : MageTowers.predictionTypes().values()) {
            var trace = compare(helper, List.of(MageTowers.MAGIC_CORE, prediction), 0, 3);
            var end = trace.frames().getLast();
            if (!end.used() || end.wave() != 5000 || end.income() != 0 || end.other() != 5000 || end.mana() <= 45) {
                throw new AssertionError(prediction.id() + " wrong victim or reward " + end);
            }
        }
        helper.succeed();
    }

    private static Trace compare(GameTestHelper helper, List<TowerType> types, int variant, int ticks) {
        Trace reference = CombatRuntime.javaReference(() -> run(helper, types, variant, ticks));
        if (CombatRuntime.enabled() && !reference.equals(run(helper, types, variant, ticks))) {
            throw new AssertionError("Java trace changed for " + types.getLast().id());
        }
        return reference;
    }

    private static Trace run(GameTestHelper helper, List<TowerType> types, int variant, int ticks) {
        int id = 7130 + variant;
        UUID owner = UUID.randomUUID();
        var pos = helper.absolutePos(new BlockPos(12, 2, 12));
        var center = Vec3.atCenterOf(pos);
        var layout = new LaneRegionLayout(id, center.add(9, 0, 0), List.of(center), center.add(-9, 0, 0),
                BlockBounds.of(pos.offset(-10, -2, -9), pos.offset(10, 6, 9)), List.of(GridPosition.from(pos)));
        var lane = new PlayerLane(TeamId.RED, id, owner, helper.getLevel(), layout);
        if (variant > 0) {
            var cards = variant == 1 ? List.of("s", "g1", "g2") : List.of("s", "p");
            lane.assignAugmentSnapshot(new AugmentSnapshot(AugmentConfig.defaults(), cards.stream().map(suffix ->
                    new PlayerAugmentState.Selection(5, AugmentRarity.GOLD, "job_mage_towers_" + suffix,
                            PlayerAugmentState.Outcome.SELECTED, null, AugmentChoice.none())).toList()));
        }
        var targets = new ArrayList<SemionMonsterEntity>();
        var board = new ArrayList<ProductionTower>();
        var frames = new ArrayList<Frame>();
        AreaEffectLaneIndex.register(lane);
        int n = types.size();
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(n + 3) : null) {
            for (TowerType role : types) {
                var tower = (ProductionTower) ProductionTowerCatalog.find(role.id()).orElseThrow().create(owner, TeamId.RED, id,
                        GridPosition.from(pos.offset(0, 0, board.size() - n + 1)));
                board.add(tower);
                lane.addTower(tower);
                var source = tower.runtimeEntity(lane).orElseThrow();
                source.setNoAi(true);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(source.getUUID(), false, id, 1, 20, 0,
                            source.getX(), source.getY(), source.getZ(), source.getHealth(), 0, 0, 0, 0, 0, 0),
                            CombatMatch.Skills.NONE);
                    MageCombat.configure(match, slot, tower);
                }
            }
            lane.markWaveStarted(1);
            var last = board.getLast();
            var pool = MageStates.state(owner);
            var prediction = MageTowers.predictionFor(last.type());
            if (prediction.isEmpty()) pool.addMana(800);
            if (match != null) match.mana(0, owner, pool.mana());
            Vec3 origin = last.runtimeEntity(lane).orElseThrow().position();
            UUID sender = UUID.randomUUID();
            for (int i = 0; i < 3; i++) {
                var monster = new Monster(prediction.orElse("spell-" + i), TeamId.RED, id,
                        i == 0 ? Optional.empty() : Optional.of(sender), Optional.empty(),
                        5000, 0, 0, AttackKind.MELEE, "minecraft:zombie", 0);
                var entity = new SemionMonsterEntity(SemionEntityTypes.MONSTER, helper.getLevel());
                entity.configureFrom(monster, layout);
                entity.setNoAi(true);
                entity.setPos(origin.add(3 + i, 0, i == 2 ? 1.8 : 0));
                if (!helper.getLevel().addFreshEntity(entity)) throw new AssertionError("Missing target");
                monster.markMinecraftEntitySpawned(entity.getId(), entity.getX(), entity.getY(), entity.getZ());
                monster.syncLaneProgress(.1 + .3 * i);
                lane.activeMonsters().add(monster);
                targets.add(entity);
                if (match != null) {
                    int slot = match.spawn(new CombatMatch.Unit(entity.getUUID(), true, id, 0, 20, 0,
                            entity.getX(), entity.getY(), entity.getZ(), 5000, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                    MageCombat.target(match, slot, monster);
                }
            }
            for (int tick = 1; tick <= ticks; tick++) {
                TowerActions.tick(lane, List.copyOf(lane.towers()));
                int casts = last instanceof MageWizardTower wizard ? wizard.spellCasts() : 0;
                boolean used = last instanceof MageWizardTower wizard ? wizard.spellUsed() : ((MageProphetTower) last).succeeded();
                var expected = new Frame(pool.mana(), casts, used, targets.get(0).runtimeMonster().health(),
                        targets.get(1).runtimeMonster().health(), targets.get(2).runtimeMonster().health());
                frames.add(expected);
                if (match != null) {
                    match.step();
                    var caster = match.state(n - 1);
                    var actual = new Frame(caster.mana(), caster.mageCasts(), caster.mageUsed(), match.state(n).health(),
                            match.state(n + 1).health(), match.state(n + 2).health());
                    if (!expected.equals(actual)) {
                        throw new AssertionError(last.type().id() + " mode=" + variant + " tick=" + tick
                                + " java=" + expected + " rust=" + actual);
                    }
                }
            }
            MageTowerLifecycle.finishRound(lane, owner);
            if (match != null && match.state(0).roundMana() != pool.mana()) {
                throw new AssertionError(last.type().id() + " end mana java=" + pool.mana() + " rust=" + match.state(0).roundMana());
            }
            return new Trace(frames, pool.mana());
        } finally {
            for (var entity : targets) entity.discard();
            lane.clearTowers();
            MageStates.clear(owner);
            AreaEffectLaneIndex.unregister(lane);
        }
    }
}
