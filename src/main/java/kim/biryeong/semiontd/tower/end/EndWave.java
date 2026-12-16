package kim.biryeong.semiontd.tower.end;

import java.util.IdentityHashMap;
import java.util.Map;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;

/** Immutable input values captured after hatching and before the first transfer. */
public final class EndWave {
    private EndWave() {}

    /** Preserve the order in which the transfer controller visits its IdentityHashMap. */
    public static Map<Tower, Integer> transferOrder(PlayerLane lane, EndTower core) {
        var order = new IdentityHashMap<Tower, Integer>();
        for (var tower : lane.towers()) {
            if (tower != core && !tower.isTemporaryCopy() && tower.health() > 0
                    && tower.ownerPlayer().equals(core.ownerPlayer()) && EndTowers.isTransferableTower(tower.type())) {
                order.put(tower, 0);
            }
        }
        int next = 0;
        for (var entry : order.entrySet()) entry.setValue(next++);
        return order;
    }

    public static double[][] profile(EndTower tower, int owner, int order) {
        var type = tower.type();
        boolean core = tower.isCoreTower();
        if ((core && !tower.state().hatched()) || (!core && !EndTowers.isTransferableTower(type)) || order < 0) {
            throw new IllegalArgumentException("Incomplete End wave input " + type.id());
        }
        var cfg = EndConfig.RUNTIME;
        var trans = cfg.transfer();
        var splash = cfg.splash();
        var points = splash.thresholds();
        var speed = cfg.attackSpeed();
        var round = cfg.roundAttackSpeed();
        var totals = tower.waveProgression();
        var cards = tower.augmentSnapshot();
        boolean mine = cards.has(EndAugments.MINE);
        boolean growth = cards.has(EndAugments.GROWTH);
        boolean breath = cards.has(EndAugments.BREATH);
        var frozen = tower.frozenCombat();
        int role = core ? 0 : EndTowers.isShulkerLine(type) ? 1 : 2;
        var entity = tower.attachedLane() == null ? null : tower.runtimeEntity(tower.attachedLane()).orElse(null);
        var box = entity == null ? null : entity.getBoundingBox();
        return new double[][]{
                {owner, role, core ? 0 : EndTowers.transferTier(type)},
                {tower.isTemporaryCopy() ? 1 : 0, frozen == null ? 0 : 1, role == 1 ? cfg.towerDamageReduction(type) : 0},
                {EndTransferFactory.duration(trans.durationTicks(), tower.transferDurationMultiplier()),
                        trans.completionHealing(), trans.periodicHealingRatio()},
                {trans.roundHealthRatio(), trans.permanentHealthRatio(), trans.roundDamageRatio()},
                {trans.permanentDamageRatio(), cfg.healthScaling().threshold(), cfg.healthScaling().scale()},
                {cfg.damageScaling().threshold(), cfg.damageScaling().scale(), cfg.dragon().evolutionHealth()},
                {cfg.dragon().finalDamageBonus(), cfg.dragon().rangeBonus(), splash.damageRatio()},
                stack(cfg.lifeSteal()), stack(cfg.damageReduction()), stack(cfg.regeneration()), stack(cfg.attackRange()),
                {speed.stacksPerStep(), speed.ticksPerStep(), speed.maximumReductionTicks()},
                {speed.minimumIntervalTicks(), round.transfersPerStep(), round.ticksPerStep()},
                {points.get(0), points.get(1), points.get(2)},
                {points.get(3), points.get(4), splash.radiusPerStep()},
                {splash.maximumRadius(), cards.parameter(EndAugments.MINE, "radius", 3),
                        cards.parameter(EndAugments.MINE, "healthRatio", 1)},
                {mine ? (int) cards.parameter(EndAugments.MINE, "maxTargets", 8) : 0,
                        growth ? Math.max(1, (int) cards.parameter(EndAugments.GROWTH, "transfersPerCharge", 3)) : 0,
                        cards.parameter(EndAugments.GROWTH, "damageRatio", 1.5)},
                {breath ? Math.max(1, (int) cards.parameter(EndAugments.BREATH, "intervalTicks", 120)) : 0,
                        (int) cards.parameter(EndAugments.BREATH, "shots", 2),
                        (int) cards.parameter(EndAugments.BREATH, "burstIntervalTicks", 4)},
                {cards.parameter(EndAugments.BREATH, "length", 12), cards.parameter(EndAugments.BREATH, "width", 3),
                        cards.parameter(EndAugments.BREATH, "damageRatio", .75)},
                {(int) cards.parameter(EndAugments.BREATH, "maxTargets", 12),
                        totals.stacks().shulkerCount(), totals.stacks().endCrystalCount()},
                {totals.stacks().roundCompletedCount(), totals.permanentHealthContribution(), totals.permanentDamageContribution()},
                {totals.roundHealthContribution(), totals.roundDamageContribution(), frozen == null ? 0 : frozen.attackDamage()},
                {box == null ? 0 : box.getXsize(), box == null ? 0 : box.getYsize(), box == null ? 0 : box.getZsize()},
                {order, tower.currentMaxHealth(), tower.state() == EndTowerState.DRAGON ? 1 : 0}
        };
    }

    private static double[] stack(EndConfig.StackRule rule) {
        return new double[]{rule.stacksPerStep(), rule.bonusPerStep(), rule.maximum()};
    }
}
