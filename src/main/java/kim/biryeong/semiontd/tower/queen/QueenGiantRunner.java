package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.api.SemionTdApi;
import kim.biryeong.semiontd.api.area.AreaEffectOutcome;
import kim.biryeong.semiontd.api.area.AreaVfxSpec;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.api.area.MonsterAreaEffectRequest;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.DamageType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.map.LaneRegionLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class QueenGiantRunner {
    private static final Identifier EFFECT_ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "queen_giant_run");
    private static final Identifier SPAWN_EFFECT_ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "queen_giant_spawn");
    private final Entity entity;
    private final SemionTowerEntity source;
    private final List<Vec3> path;
    private final LaneRegionLayout route;
    private final Set<UUID> contacted = new HashSet<>();
    private int segment = 1;
    private boolean active = true;
    private boolean returning;

    private QueenGiantRunner(Entity entity, SemionTowerEntity source, LaneRegionLayout route, List<Vec3> path) {
        this.entity = entity;
        this.source = source;
        this.route = route;
        this.path = path;
    }

    static boolean dispatch(QueenTower queen, PlayerLane lane, QueenStates.PlayerState state) {
        if (queen == null || lane == null || state == null || state.runnerActive()) return false;
        SemionTowerEntity source = queen.entity().orElse(null);
        if (source == null) return false;
        boolean finalDefense = queen.deployedAtFinalDefense();
        LaneRegionLayout route = (finalDefense ? lane.finalDefensePathLane() : lane).laneLayout();
        List<Vec3> path = finalDefense ? finalDefensePath(route) : reverseLanePath(route);
        if (path.size() < 2) return false;
        Entity giant = net.minecraft.world.entity.EntityTypes.GIANT.create(lane.arenaWorld(), EntitySpawnReason.TRIGGERED);
        if (giant == null) return false;
        giant.setPermanentlyInvulnerable(true);
        giant.setSilent(true);
        giant.setCustomName(Component.literal("자이언트"));
        giant.setCustomNameVisible(true);
        if (giant instanceof Mob mob) mob.setNoAi(true);
        Vec3 start = path.getFirst();
        giant.setPos(start.x, start.y, start.z);
        orientToward(giant, path.get(1));
        if (!lane.arenaWorld().addFreshEntity(giant)) return false;
        TowerVfxService.showAreaEffect(
                source, SPAWN_EFFECT_ID, AreaVfxStyles.PULSE, start, 2.5, List.of(), 0, 0, 0
        );
        state.runner(new QueenGiantRunner(giant, source, route, path));
        return true;
    }

    boolean active() {return active && !entity.isRemoved();}
    Vec3 position() {return entity.position();}
    float yaw() {return entity.getYRot();}

    void tick(QueenTower queen, PlayerLane lane, QueenStates.PlayerState state) {
        if (!active() || queen == null || lane == null || state == null) {
            remove();
            if (state != null) state.runner(null);
            return;
        }
        move(state.rules());
        contact(queen, state);
        if (segment >= path.size()) {
            if (!returning && queen.augmentSnapshot().has("job_queen_towers_p") && AugmentCombat.allowsTriggers()) {
                Collections.reverse(path);
                segment = 1;
                returning = true;
                contacted.clear();
            } else {
                remove();
            }
        }
        if (!active) state.runner(null);
    }

    void remove() {
        active = false;
        if (!entity.isRemoved()) entity.discard();
    }

    private void move(QueenBalance.Rules rules) {
        double remaining = rules.giantSpeed();
        Vec3 current = entity.position();
        while (remaining > 0.0 && segment < path.size()) {
            Vec3 target = path.get(segment);
            Vec3 delta = target.subtract(current);
            double distance = delta.length();
            if (distance > 0.0001) orientToward(entity, target);
            if (distance <= remaining + 0.0001) {
                current = target;
                remaining -= distance;
                segment++;
                continue;
            }
            Vec3 step = delta.normalize().scale(remaining);
            current = current.add(step);
            remaining = 0.0;
        }
        entity.setPos(current.x, current.y, current.z);
    }

    private void contact(QueenTower queen, QueenStates.PlayerState state) {
        Vec3 center = entity.position();
        double radius = state.rules().giantContactRadius();
        // Spawn positions use the entire X/Z footprint at spawn Y, even on asymmetric maps.
        AABB spawn = !returning && segment >= path.size() ? spawnFootprint(radius) : null;
        double searchRadius = radius;
        if (spawn != null) {
            double dx = Math.max(center.x - spawn.minX, spawn.maxX - center.x);
            double dz = Math.max(center.z - spawn.minZ, spawn.maxZ - center.z);
            searchRadius = Math.sqrt(dx * dx + dz * dz + radius * radius);
        }
        MonsterAreaEffectRequest request = new MonsterAreaEffectRequest(
                EFFECT_ID, source, center, searchRadius, Set.of(),
                target -> target.runtimeMonster() != null
                        && target.runtimeMonster().targetTeam() == queen.teamId()
                        && !contacted.contains(target.getUUID())
                        && (spawn == null || target.distanceToSqr(center) <= radius * radius
                            || spawn.contains(target.position()) && canExecute(target.runtimeMonster(), state.executionHealth(), state.rules())),
                AreaVfxSpec.onChange(AreaVfxStyles.DEBUFF));
        SemionTdApi.areaEffects().applyToMonsters(request, target -> {
            contacted.add(target.getUUID());
            if (target.runtimeMonster() == null) return AreaEffectOutcome.UNCHANGED;
            if (canExecute(target.runtimeMonster(), state.executionHealth(), state.rules())) {
                double shrinkPoints = QueenShrink.points(target);
                double effectiveMaxHealth = target.runtimeMonster().maxHealth();
                double lethalDamage = Math.max(1.0, effectiveMaxHealth * 1_000_000.0);
                var damageResult = queen.damageResolvedTargetResult(source, target, lethalDamage, DamageType.TRUE);
                if (damageResult.killed()) {
                    queen.onKill(source, target, damageResult.outgoingDamage());
                    state.growExecutionHealth(effectiveMaxHealth);
                    transferShrink(queen, target, shrinkPoints);
                    return AreaEffectOutcome.KILLED;
                }
            }
            target.refreshTimedEffect(TimedEffectType.MONSTER_ATTACK_SPEED_REDUCTION, QueenShrink.GIANT_DEBUFF_SOURCE,
                    state.rules().giantSlow(), state.rules().giantSlowTicks());
            return AreaEffectOutcome.APPLIED;
        });
    }

    private AABB spawnFootprint(double radius) {
        var bounds = route.spawnArea();
        return new AABB(bounds.min().getX(), route.spawn().y - radius, bounds.min().getZ(),
                bounds.max().getX() + 1.0, route.spawn().y + radius, bounds.max().getZ() + 1.0);
    }

    private void transferShrink(QueenTower queen, SemionMonsterEntity executed, double points) {
        if (!AugmentCombat.allowsTriggers() || !queen.augmentSnapshot().has("job_queen_towers_s")) return;
        double radius = queen.augmentSnapshot().parameter("job_queen_towers_s", "radius", 3);
        double ratio = queen.augmentSnapshot().parameter("job_queen_towers_s", "transferRatio", 0.5);
        boolean[] transferred = {false};
        var request = MonsterAreaEffectRequest.aroundTarget(EFFECT_ID, source, executed, radius,
                AreaVfxSpec.onChange(AreaVfxStyles.DEBUFF));
        SemionTdApi.areaEffects().applyToMonsters(request, target -> {
            if (transferred[0]) return AreaEffectOutcome.UNCHANGED;
            if (!QueenShrink.apply(target, points * ratio, QueenBalance.rules(queen.type()))) return AreaEffectOutcome.UNCHANGED;
            transferred[0] = true;
            return AreaEffectOutcome.APPLIED;
        });
    }

    static boolean canExecute(Monster target, double executionHealth) {
        return canExecute(target, executionHealth, QueenBalance.Rules.NORMAL);
    }

    static boolean canExecute(Monster target, double executionHealth, QueenBalance.Rules rules) {
        return target != null
                && target.health() <= executionHealth
                && hasRequiredVisualShrink(target, rules);
    }

    static boolean hasRequiredVisualShrink(Monster target) {
        return hasRequiredVisualShrink(target, QueenBalance.Rules.NORMAL);
    }

    static boolean hasRequiredVisualShrink(Monster target, QueenBalance.Rules rules) {
        if (target == null) return false;
        double scale = target.visualScale();
        double shrink = rules.giantExecutionVisualShrink();
        return CombatRuntime.enabled()
                ? CombatRuntime.decide(CombatRule.QUEEN_VISUAL,
                        () -> scale <= 1.0 - shrink + 1.0e-9 ? 1 : 0, scale, shrink) != 0
                : scale <= 1.0 - shrink + 1.0e-9;
    }

    private static List<Vec3> finalDefensePath(LaneRegionLayout route) {
        ArrayList<Vec3> path = new ArrayList<>(route.pathPoints());
        Collections.reverse(path);
        return path;
    }

    private static List<Vec3> reverseLanePath(LaneRegionLayout route) {
        List<Vec3> waypoints = route.personalWaypoints();
        if (waypoints.isEmpty()) waypoints = route.waypoints();
        ArrayList<Vec3> path = new ArrayList<>(waypoints.size() + 1);
        path.add(route.spawn());
        path.addAll(waypoints);
        Collections.reverse(path);
        return path;
    }

    private static void orientToward(Entity entity, Vec3 target) {
        Vec3 delta = target.subtract(entity.position());
        if (delta.horizontalDistanceSqr() <= 0.000001) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        entity.setYRot(yaw);
        if (entity instanceof Mob mob) {
            mob.setYHeadRot(yaw);
            mob.setYBodyRot(yaw);
        }
    }
}
