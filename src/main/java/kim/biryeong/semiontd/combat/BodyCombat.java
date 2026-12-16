package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.tower.body.BodyBalance;
import kim.biryeong.semiontd.tower.body.BodyTower;
import kim.biryeong.semiontd.tower.body.BodyTowers;
import net.minecraft.world.phys.Vec3;

/** Supply the actual first/last lane tangent for the eye and the wave's resolved maximum HP. */
public final class BodyCombat {
    private BodyCombat() {}

    public static void configure(CombatMatch match, int slot, BodyTower tower, Vec3 direction) {
        var type = tower.type();
        var role = BodyTowers.roleOf(type);
        int id = switch (role) {
            case HEART -> 0;
            case BRAIN -> 1;
            case SKIN -> 2;
            case EYE -> 3;
            case GENITAL -> 4;
        };
        boolean brain = role == BodyTowers.Role.BRAIN;
        boolean paired = role == BodyTowers.Role.GENITAL;
        boolean skin = role == BodyTowers.Role.SKIN && BodyTowers.tier(type) >= 2;
        double radius = brain ? BodyBalance.brainSplashRadius(type) : paired ? BodyBalance.genitalExtraTargetRadius(type) : 0;
        int ticks = brain ? BodyBalance.brainDebuffTicks(type)
                : paired ? BodyBalance.genitalSlowTicks(type) : skin ? BodyBalance.skinReductionTicks(type) : 0;
        var cards = tower.augmentSnapshot();
        boolean adrenaline = cards.has("job_body_g2");
        match.body(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), id, radius},
                {ticks, brain ? BodyBalance.brainAttackReduction(type) : 0, brain ? BodyBalance.brainDamageTaken(type) : 0},
                {skin ? BodyBalance.skinReductionPerStack(type) : 0,
                        role == BodyTowers.Role.EYE ? BodyBalance.eyeWidth(type) : 0, cards.has("job_body_s") ? 1 : 0},
                {direction.x, direction.z, paired ? BodyBalance.genitalExtraTargets(type) : 0},
                {paired ? BodyBalance.genitalMagicDamage(type) : 0, paired ? BodyBalance.genitalSlow(type) : 0,
                        BodyBalance.heartMaxDeathStacks(type)},
                {BodyBalance.heartStacksPerIntervalReduction(type),
                        cards.has("job_body_g1") ? cards.parameter("job_body_g1", "normalBeats", 2) : 0,
                        adrenaline ? cards.parameter("job_body_g2", "healRatio", 0.3) : 0},
                {adrenaline ? cards.parameter("job_body_g2", "healthThreshold", .5) : 0,
                        adrenaline ? (int) cards.parameter("job_body_g2", "fastBeats", 8) : 0,
                        adrenaline ? cards.parameter("job_body_g2", "intervalRatio", .5) : 1},
                {cards.has("job_body_p") ? cards.parameter("job_body_p", "healthLossRatio", .15) : 0,
                        cards.parameter("job_body_p", "cooldownTicks", 20), 0}
        });
    }
}
