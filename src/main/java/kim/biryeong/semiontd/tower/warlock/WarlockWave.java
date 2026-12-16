package kim.biryeong.semiontd.tower.warlock;

import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.tower.Tower;

/** Round-start core or sacrifice snapshot. Grid distance and the moving entity's position are distinct. */
public final class WarlockWave {
    private WarlockWave() {}

    public static double[][] profile(Tower tower, int owner, SemionTowerEntity entity) {
        var type = tower.type();
        var core = tower instanceof WarlockTower warlock ? warlock : null;
        boolean family = WarlockTowers.isWarlockTower(type);
        var path = family ? WarlockPath.fromTower(type) : WarlockPath.BASE;
        var cfg = WarlockConfig.RUNTIME;
        var rule = cfg.path(path);
        var speed = cfg.combat();
        var passive = rule.passive();
        var absorption = rule.absorption();
        var splash = rule.splash();
        var defense = rule.defense();
        var life = rule.lifeSteal();
        var bonus = rule.awakeningBonus();
        var death = family && core == null ? cfg.deathEffect(type) : null;
        var progress = core == null ? null : core.progressionSnapshot();
        if (tower.health() <= 0 || WarlockTowers.isWarlockCore(type) != (core != null)
                || core != null && (progress.roundSacrificeCount() > 0 || core.awakenedThisRound())
                || entity != null && entity.runtimeTower() != tower) {
            throw new IllegalArgumentException("Expected a living Warlock wave member at round start");
        }
        int role = !family ? 3 : switch (path) {
            case BASE -> 0;
            case RANGED -> 1;
            case MELEE -> 2;
        };
        var grid = tower.position();
        var cards = tower.augmentSnapshot();
        boolean triggers = core != null && AugmentCombat.allowsTriggers();
        boolean testament = triggers && cards.has(WarlockAugments.TESTAMENT);
        boolean explosion = triggers && cards.has(WarlockAugments.EXPLOSIVE);
        boolean g2 = triggers && cards.has(WarlockAugments.AWAKENING);
        double radius = rule.sacrifice().radius();
        var box = entity != null && testament
                ? entity.targetSearchBox().move(-entity.getX(), -entity.getY(), -entity.getZ()) : null;
        return new double[][]{
                {owner, role, core != null ? 1 : 0},
                {tower.isTemporaryCopy() || tower.isAugmentTower() ? 1 : 0,
                        triggers && cards.has(WarlockAugments.PARTNERSHIP) ? 1 : 0, g2 ? 1 : 0},
                {grid.x(), grid.y(), grid.z()},
                {tower.aggroPriority(), entity == null ? 1.5 : Math.max(.35, entity.getBbHeight() * .65),
                        tower.sacrificeAttackDamage()},
                {Double.isFinite(radius) ? radius : 0, absorption.triggerHealthRatio(), rule.sacrifice().completionHealing()},
                {absorption.permanentHealthRatio(), absorption.permanentDamageRatio(), absorption.roundStatRatio()},
                {rule.healthScaling().threshold(), rule.healthScaling().scale(), rule.damageScaling().threshold()},
                {rule.damageScaling().scale(), speed.meleeReductionPerSacrifice(), speed.maximumIntervalReductionTicks()},
                {speed.minimumIntervalTicks(), passive.healthPerTower(), passive.maximumHealth()},
                {passive.damagePerTower(), passive.maximumDamage(), splash.damageRatio()},
                {life.sacrificesPerStep(), life.bonusPerStep(), life.maximum()},
                {splash.sacrificesPerStep(), splash.radiusPerStep(), splash.maximumRadius()},
                {defense.sacrificesPerStep(), defense.bonusPerStep(), defense.maximum()},
                {cfg.requiredAwakeningKills(), g2 ? core.awakeningHealthThreshold() : cfg.awakening(path).healthThreshold(),
                        bonus.healing()},
                {bonus.attackDamage(), bonus.movementSpeed(), bonus.regenerationPerSecond()},
                {bonus.regenerationIntervalTicks(), death == null ? 0 : death.radius(), death == null ? 0 : death.durationTicks()},
                {death == null ? 0 : death.magnitude(),
                        testament ? cards.parameter(WarlockAugments.TESTAMENT, "damageRatio", 3) : 0,
                        explosion ? cards.parameter(WarlockAugments.EXPLOSIVE, "growthBonus", .25) : 0},
                {cards.parameter(WarlockAugments.EXPLOSIVE, "radius", 3),
                        explosion ? (int) cards.parameter(WarlockAugments.EXPLOSIVE, "maxTargets", 12) : 0,
                        cards.parameter(WarlockAugments.EXPLOSIVE, "healthRatio", 1)},
                {cards.parameter(WarlockAugments.AWAKENING, "damageBonus", .2),
                        core == null ? 0 : progress.totalSacrificeCount(), core == null ? 0 : core.rawHealthBonus()},
                {core == null ? 0 : core.rawDamageBonus(),
                        core == null ? 0 : Math.min(Integer.MAX_VALUE, progress.awakening().kills()),
                        core != null && progress.awakening().unlocked() ? 1 : 0},
                {tower.health(), tower.captureBalanceState().traitMaxHealthBonus(), AugmentCombat.maxHealthBonus(tower)},
                {box == null ? 0 : 1, Math.max(0, type.attackIntervalTicks()), tower.currentMaxHealth()},
                box == null ? new double[3] : new double[]{box.minX, box.minY, box.minZ},
                box == null ? new double[3] : new double[]{box.maxX, box.maxY, box.maxZ}
        };
    }
}
