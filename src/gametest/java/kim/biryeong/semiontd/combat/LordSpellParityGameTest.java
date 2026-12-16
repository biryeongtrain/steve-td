package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.AttackKind;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.goal.TowerAttackMonsterGoal;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import kim.biryeong.semiontd.tower.area.AreaEffectLaneIndex;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkill;
import kim.biryeong.semiontd.tower.demonlord.DemonLordBinding;
import kim.biryeong.semiontd.tower.demonlord.DemonLordService;
import kim.biryeong.semiontd.tower.demonlord.LordSpellFixture;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkills;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStates;
import kim.biryeong.semiontd.tower.demonlord.DemonLordTowers;
import kim.biryeong.semiontd.vfx.DisplayEffect;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import xyz.nucleoid.map_templates.BlockBounds;

public final class LordSpellParityGameTest {
    private record Frame(double target, double hero, double barrier, double pet, double nearby) {}

    @GameTest(structure = "semion-td-gametest:combat_arena", padding = 24)
    public void everyLordSpellAndTierPreservesCastAndPendingDamage(GameTestHelper context) {
        ServerPlayer player = context.makeMockServerPlayerInLevel();
        for (int z = 2; z < 21; z++) {
            for (int x = 6; x < 15; x++) {
                var floor = context.absolutePos(new BlockPos(x, 1, z));
                context.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
            }
        }
        for (var skill : DemonLordSkill.values()) {
            for (int tier : List.of(1, 2, 3, 4)) {
                compare(context, player, skill, tier, false);
                if (skill == DemonLordSkill.GRIP_OF_DOOM) compare(context, player, skill, tier, true);
            }
        }
        player.discard();
        context.succeed();
    }

    private static void compare(GameTestHelper context, ServerPlayer player, DemonLordSkill skill, int tier, boolean execute) {
        // All tiers cast in one server tick, before any of the effects can expire naturally.
        int before = DisplayEffect.activeCount();
        DisplayEffect.withTemporaryEffects(() -> {
            var expected = CombatRuntime.javaReference(() -> run(context, player, skill, tier, execute));
            if (CombatRuntime.enabled() && !expected.equals(run(context, player, skill, tier, execute))) {
                throw new AssertionError(skill + " T" + tier + " server spell trace changed");
            }
        });
        if (DisplayEffect.activeCount() != before) {
            throw new AssertionError(skill + " T" + tier + " retained display effects");
        }
    }

    private static List<Frame> run(GameTestHelper context, ServerPlayer player, DemonLordSkill skill, int tier,
                                   boolean execute) {
        var start = context.absolutePos(new BlockPos(10, 2, 5));
        Vec3 origin = Vec3.atCenterOf(start);
        player.teleportTo(origin.x, origin.y, origin.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.setYRot(0);
        player.setXRot(35);
        Vec3 look = player.getLookAngle();
        int id = 8990 + tier;
        var layout = new LaneRegionLayout(id, origin.add(0, 0, 14), List.of(origin.add(0, 0, 7)), origin,
                BlockBounds.of(start.offset(-5, -1, -3), start.offset(5, 5, 15)), List.of(GridPosition.from(start)));
        UUID owner = player.getUUID();
        var lane = new PlayerLane(TeamId.RED, id, owner, context.getLevel(), layout);
        var type = DemonLordTowers.tower(skill, tier);
        var monster = new Monster("spell-target", TeamId.RED, id, Optional.empty(), Optional.empty(),
                5000, 0, 1, AttackKind.MELEE, "minecraft:zombie", 0);
        var enemy = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        var bystander = new Monster("nearby-target", TeamId.RED, id, Optional.empty(), Optional.empty(),
                5000, 0, 1, AttackKind.MELEE, "minecraft:zombie", 0);
        var nearby = new SemionMonsterEntity(SemionEntityTypes.MONSTER, context.getLevel());
        var trace = new ArrayList<Frame>();
        AreaEffectLaneIndex.register(lane);
        try (var match = CombatRuntime.enabled() ? CombatRuntime.match(4) : null) {
            var state = DemonLordStates.getOrCreate(owner);
            state.setLaneId(id);
            state.enterCombat();
            var altar = LordSpellFixture.equip(lane, state, skill, tier);
            enemy.configureFrom(monster, layout);
            enemy.setPos(origin.add(skill == DemonLordSkill.ABYSS_VORTEX ? 2 : 0, 0, 3));
            enemy.setNoAi(true);
            if (!context.getLevel().addFreshEntity(enemy)) throw new AssertionError("Unable to create target");
            monster.markMinecraftEntitySpawned(enemy.getId(), enemy.getX(), enemy.getY(), enemy.getZ());
            lane.activeMonsters().add(monster);
            if (execute) {
                monster.damage(2500, DamageType.TRUE);
                enemy.setHealth((float) monster.health());
                nearby.configureFrom(bystander, layout);
                nearby.setPos(origin.add(1, 0, 3.5));
                nearby.setNoAi(true);
                if (!context.getLevel().addFreshEntity(nearby)) throw new AssertionError("Unable to create bystander");
                bystander.markMinecraftEntitySpawned(nearby.getId(), nearby.getX(), nearby.getY(), nearby.getZ());
                lane.activeMonsters().add(bystander);
            }
            // Injure the hero before casting to distinguish healing and missing-health scaling.
            state.applyDamage(90);
            if (match != null) {
                // Preserve world-coordinate rounding when a rift wave grazes its radius boundary.
                match.spawn(new CombatMatch.Unit(owner, false, id, 0, 20, 0, origin.x, origin.y, origin.z,
                        state.maxHealth(), execute ? 2500 : 0, execute ? 4 : 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                match.spawn(new CombatMatch.Unit(enemy.getUUID(), true, id, 0, 20, 0, enemy.getX(), enemy.getY(), enemy.getZ(),
                        5000, 90, 5, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                match.spawn(new CombatMatch.Unit(new UUID(26, 3), false, id, 0, 20, 0, 0, 0, 0,
                        1, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                if (execute) {
                    match.spawn(new CombatMatch.Unit(nearby.getUUID(), true, id, 0, 20, 0,
                            nearby.getX(), nearby.getY(), nearby.getZ(), 5000, 0, 0, 0, 0, 0, 0), CombatMatch.Skills.NONE);
                    match.forcedTarget(0, 1);
                }
                match.lord(0, 2);
                match.step();
                match.stun(1, 1000);
                if (match.state(0).health() != state.health()) throw new AssertionError("Initial health");
            }
            long now = context.getLevel().getGameTime();
            if (!DemonLordService.tryCast(player, lane, state, DemonLordBinding.SLOT_1, now)) {
                throw new AssertionError("Cast was not consumed " + skill);
            }
            Vec3 point = switch (skill) {
                case SKY_BREAKER, HELL_GUILLOTINE -> player.position();
                case HELLFIRE_BRAND -> state.zone().centre();
                case ABYSS_VORTEX -> state.vortex().centre();
                case ARCANE_BOMBARDMENT -> {
                    Vec3 eye = player.getEyePosition();
                    double range = TowerBalanceRuntime.ability(type.id(), "projectileRange", 18) * state.skillRangeMultiplier();
                    yield player.level().clip(new ClipContext(eye, eye.add(look.scale(range)),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
                }
                case SUMMON_FIEND -> state.fiend().runtimeEntity(lane).orElseThrow().position();
                default -> origin;
            };
            if (match != null) {
                new DemonLordCombat(match, 0, altar, state, point, look, 30).cast();
            }
            int ticks = switch (skill) {
                case HELLFIRE_BRAND -> (int) (state.zone().expiryTick() - now);
                case ABYSS_VORTEX -> (int) (state.vortex().expiryTick() - now);
                case SUMMON_FIEND -> (int) (state.fiend().expiryTick() - now);
                case RIFT_CLEAVE -> 26;
                case ARCANE_BOMBARDMENT -> 11;
                default -> 0;
            };
            var ai = state.fiend() == null ? null : new TowerAttackMonsterGoal(state.fiend().runtimeEntity(lane).orElseThrow());
            for (int t = 0; t <= ticks; t++) {
                if (t > 0) DemonLordSkills.tickPending(player, lane, state, now + t);
                if (state.fiend() != null) ai.tick();
                var expected = new Frame(monster.health(), state.health(), state.shield(),
                        state.fiend() == null ? 0 : state.fiend().health(), bystander.health());
                trace.add(expected);
                if (match != null) {
                    match.step();
                    var hero = match.state(0);
                    var actual = new Frame(match.state(1).health(), hero.health(), hero.barrier(), match.state(2).health(),
                            execute ? match.state(3).health() : 5000);
                    if (!expected.equals(actual) || hero.casts() != 1
                            || hero.spellCooldown() != state.remainingCooldownTicks(skill, now + t)) {
                        throw new AssertionError(type.id() + " t=" + t + " java=" + expected + " rust=" + actual
                                + " cd=" + hero.spellCooldown() + " casts=" + hero.casts());
                    }
                }
            }
            if (execute && (monster.health() != 0 || bystander.health() >= 5000)) {
                throw new AssertionError("Missing grip explosion " + type.id());
            }
            if (skill == DemonLordSkill.DEMON_BARRIER ? state.shield() <= 0 : monster.health() >= 5000) {
                throw new AssertionError("No spell effect from " + type.id());
            }
            return trace;
        } finally {
            enemy.discard();
            if (execute) nearby.discard();
            lane.clearTowers();
            AreaEffectLaneIndex.unregister(lane);
            DemonLordService.clearPlayerState(owner);
            DemonLordStates.resetProgression(owner);
        }
    }
}
