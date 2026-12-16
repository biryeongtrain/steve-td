package kim.biryeong.semiontd.combat;

import java.util.Arrays;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.demonlord.DemonLordSkillTower;
import kim.biryeong.semiontd.tower.demonlord.DemonLordState;
import net.minecraft.world.phys.Vec3;

/** Use absolute server coordinates for positions and ray impacts to preserve rounding at the edge of an area. */
public record DemonLordCombat(CombatMatch match, int hero, DemonLordSkillTower altar, DemonLordState state,
                              Vec3 point, Vec3 direction, double openDistance) {
    public void cast() {
        double reach = state.skillRangeMultiplier();
        switch (altar.skill()) {
            case WAVE_OF_MALICE -> queue(0,
                    value("damage", 34), value("range", 6) * reach,
                    value("coneDegrees", 60) / 2, value("knockback", .8));
            case DEMON_WINGS -> queue(1,
                    value("damage", 23), value("radius", 4) * reach,
                    value("leapPower", 1), value("knockback", .7));
            case SKY_BREAKER -> queue(2,
                    value("damage", 68), value("hitRadius", 2) * reach,
                    value("dashDistance", 8) * reach, value("stunTicks", 40),
                    value("liftPower", .8));
            case ARCANE_BOMBARDMENT -> queue(3,
                    value("damage", 53), value("blastRadius", 4) * reach,
                    value("projectileRange", 18) * reach, value("castDelayTicks", 10),
                    value("jumpPower", .9));
            case DEMON_BARRIER -> queue(4,
                    0, value("shieldRatio", .25),
                    value("shieldDurationTicks", 160));
            case HELLFIRE_BRAND -> queue(5,
                    value("damage", 14), value("zoneRadius", 3.5) * reach,
                    value("placementRange", 10) * reach, value("zoneDurationTicks", 100),
                    value("tickIntervalTicks", 20), value("damageTakenBonus", .1));
            case SOUL_DRAIN -> queue(6,
                    value("damage", 26), value("range", 7) * reach,
                    value("width", 1.6), value("rootDurationTicks", 40),
                    value("lifeStealRatio", .25), value("lifeStealCap", .12));
            case ROAR_OF_DREAD -> queue(7,
                    value("damage", 19), value("radius", 5) * reach,
                    value("dreadDurationTicks", 50), value("moveSpeedReduction", .5),
                    value("knockback", 1));
            case GRIP_OF_DOOM -> queue(8,
                    value("damage", 98), value("range", 9) * reach,
                    value("explosionRadius", 4) * reach, value("executeHealthRatio", .5),
                    value("missingHealthRatio", .1), value("explosionHealthRatio", 1),
                    value("areaDamage", 30), value("killRefundTicks", 60),
                    value("pullStrength", .5));
            case HELL_GUILLOTINE -> queue(9,
                    value("damage", 45), value("radius", 4) * reach,
                    value("range", 10) * reach, value("missingHealthDamageBonus", 1));
            case RIFT_CLEAVE -> queue(10,
                    value("damage", 40), value("radius", 2.5) * reach,
                    value("waveRadius", 1.8) * reach, value("waveSpacing", 1.8) * reach,
                    value("waveCount", 5), value("waveIntervalTicks", 3),
                    value("waveDamage", 18));
            case SUMMON_FIEND -> queue(11,
                    value("damage", 14), value("range", 6) * reach,
                    value("healthRatio", .5), value("durationTicks", 160),
                    value("attackRange", 3), value("attackIntervalTicks", 20));
            case ABYSS_VORTEX -> queue(12,
                    value("damage", 8), value("radius", 5) * reach,
                    value("placementRange", 10) * reach, value("durationTicks", 60),
                    value("damageIntervalTicks", 20), value("pullStrength", .16));
        }
    }

    private double value(String key, double fallback) {
        return TowerBalanceRuntime.ability(altar.type().id(), key, fallback);
    }

    private void queue(int code, double... fields) {
        int cooldown = Math.max(1, (int) Math.round(altar.cooldownTicks() * state.cooldownMultiplier()));
        match.cast(hero, code, cooldown, state.damageMultiplier(), Arrays.copyOf(fields, 9),
                point, direction, openDistance);
    }
}
