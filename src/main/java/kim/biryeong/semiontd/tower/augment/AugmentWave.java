package kim.biryeong.semiontd.tower.augment;

import static kim.biryeong.semiontd.tower.augment.AugmentTowers.*;

import kim.biryeong.semiontd.augment.AugmentEconomyService;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;

/** Host facts that cannot be inferred from combat stats or flat simulation geometry. */
public final class AugmentWave {
    private AugmentWave() {}

    public static int flags(SemionMonsterEntity entity) {
        var monster = entity.runtimeMonster();
        return (entity.onGround() && !entity.isNoGravity() ? 1 : 0)
                | (AugmentEconomyService.isLowPressure(monster) ? 2 : 0)
                | (monster.origin() == MonsterOrigin.BUILDER_PROXY ? 4 : 0)
                | (monster.origin() == MonsterOrigin.NATURAL_WAVE && monster.id().equals("warden_boss_15") ? 8 : 0);
    }

    private static double param(AugmentTower tower, String key, double fallback) {
        return tower.augmentSnapshot().parameter(augmentId(tower.type()), key, fallback);
    }

    private static int integer(AugmentTower tower, String key, int fallback) {
        return Math.max(1, (int) param(tower, key, fallback));
    }

    public static double[][] profile(AugmentTower tower, int player, int round) {
        var t = tower.type();
        int kind = is(t, FOLDING_BARRICADE) ? 1 : is(t, PULSE_RELAY) ? 2 : is(t, BARRIER_CORE) ? 3
                : is(t, GIANT_HUNTER) ? 4 : is(t, EMERGENCY_BELL) ? 5 : is(t, CAPACITOR_POST) ? 6
                : is(t, AMBUSH_WORKSHOP) ? 7 : is(t, STARLIGHT_COCOON) ? 8 : is(t, ORDNANCE_FACTORY) ? 9 : 0;
        if (kind == 0) throw new IllegalArgumentException("Unknown augment tower " + t.id());
        int limit = switch (kind) {
            case 5 -> (int) param(tower, "maxHeals", 3);
            case 6 -> integer(tower, "maxCharges", 3);
            case 7 -> (int) param(tower, "mineTargets", 2);
            case 9 -> integer(tower, "maxShells", 4);
            default -> 0;
        };
        int interval = switch (kind) {
            case 6 -> integer(tower, "chargeTicks", 40);
            case 8 -> integer(tower, "hatchedIntervalTicks", 30);
            case 9 -> integer(tower, "shellIntervalTicks", 100);
            default -> 0;
        };
        double amount = switch (kind) {
            case 1 -> param(tower, "damagePerHitCap", 15);
            case 4 -> param(tower, "bossMaxHealthDamageRatio", .02);
            case 5 -> param(tower, "healCap", 90);
            case 6 -> param(tower, "chargeDamage", 70);
            case 7 -> param(tower, "mineDamage", 100);
            case 8 -> param(tower, "hatchedDamage", 110);
            case 9 -> param(tower, "shellDamage", 120);
            default -> 0;
        };
        double ratio = switch (kind) {
            case 2 -> param(tower, "chargedDamageRatio", .5);
            case 3 -> param(tower, "redirectRatio", .25);
            case 4 -> param(tower, "maxHealthDamageRatio", .08);
            case 5 -> param(tower, "healRatio", .25);
            default -> 0;
        };
        double threshold = switch (kind) {
            case 4 -> param(tower, "minimumRange", 3);
            case 5 -> param(tower, "healthThreshold", .4);
            case 7 -> param(tower, "triggerRadius", 1.25);
            default -> 0;
        };
        double radius = kind == 7 ? param(tower, "damageRadius", 2) : param(tower, "shellRadius", 3);
        int hits = kind == 2 ? (int) param(tower, "attacksPerCharge", 5) : integer(tower, "shellTargets", 5);
        var offensive = tower instanceof OffensiveAugmentTower o ? o : null;
        long paid = offensive == null ? 0 : offensive.paidForRound(round);
        double[][] rows = {
                {kind, player, round},
                {param(tower, "healthPerTier", 1), param(tower, "powerPerTier", .5), param(tower, "areaPerTier", .15)},
                {integer(tower, "checkTicks", kind == 7 ? 5 : 20), limit, interval},
                {amount, ratio, radius},
                {threshold, hits, integer(tower, "hatchWaves", 2)},
                {offensive == null ? 0 : offensive.successes(), offensive != null && offensive.hatched() ? 1 : 0,
                        param(tower, "hatchedHealth", 600)},
                {param(tower, "hatchedRange", 5), integer(tower, "emeraldPerShell", 100), paid >>> 32},
                {0, tower.growthTier(), tower.health()},
                new double[3], new double[3], new double[3]
        };
        // Factory profiles use the first otherwise unused point to carry the low half of a long.
        if (kind == 9) rows[8][0] = paid & 0xffff_ffffL;
        if (kind == 7) {
            var cells = ground(tower);
            rows[7][0] = cells[0][0];
            System.arraycopy(cells, 1, rows, 8, 3);
        }
        return rows;
    }

    public static double[][] ground(AugmentTower tower) {
        if (!is(tower.type(), AMBUSH_WORKSHOP)) throw new IllegalArgumentException("Expected workshop");
        double[][] rows = new double[4][3];
        var lane = tower.attachedLane();
        var offsets = AmbushMines.captureOffsets(tower);
        for (int i = 0; i < offsets.size(); i++) {
            var point = AmbushMines.ground(lane, tower.position(), offsets.get(i), tower.deployedAtFinalDefense());
            if (point.isEmpty()) continue;
            var p = point.orElseThrow();
            rows[0][0] += 1 << i;
            rows[1 + i] = new double[]{p.x, p.y, p.z};
        }
        return rows;
    }
}
