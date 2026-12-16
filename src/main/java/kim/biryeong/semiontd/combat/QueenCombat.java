package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.Collections;
import kim.biryeong.semiontd.augment.AugmentCombat;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.tower.queen.QueenCard;
import kim.biryeong.semiontd.tower.queen.QueenCardTower;
import kim.biryeong.semiontd.tower.queen.QueenStates;
import kim.biryeong.semiontd.tower.queen.QueenTower;
import net.minecraft.world.phys.Vec3;

/** Transfer the wave snapshot after hand resolution. Cards are drawn once by the host. */
public final class QueenCombat {
    private static final String TRANSFER = "job_queen_towers_s";
    private static final String GUARD = "job_queen_towers_g1";
    private static final String RETURN = "job_queen_towers_p";

    private QueenCombat() {}

    public static void configure(CombatMatch match, int slot, EntityBackedTower tower, PlayerLane lane) {
        if (!(tower instanceof QueenTower || tower instanceof QueenCardTower)) {
            throw new IllegalArgumentException("Not a Queen tower");
        }
        var source = tower.runtimeEntity(lane).orElseThrow();
        var card = tower instanceof QueenCardTower soldier ? soldier : null;
        var type = tower.type();
        var state = QueenStates.state(tower.ownerPlayer());
        var rules = QueenBalance.rules(type);
        var cards = tower.augmentSnapshot();
        var suit = card == null ? null : card.card().orElseThrow().suit();
        boolean spade = suit == QueenCard.Suit.SPADE;
        double bonus = card == null ? 0 : card.pokerBonus();
        double defense = bonus + (suit == QueenCard.Suit.CLUB ? rules.clubDamageReduction() : 0);
        int period = card == null || card.isJoker() ? type.attackIntervalTicks() : rules.cardInterval(suit);
        var route = (tower.deployedAtFinalDefense() ? lane.finalDefensePathLane() : lane).laneLayout();
        var path = new ArrayList<Vec3>();
        if (card == null) {
            if (tower.deployedAtFinalDefense()) {
                path.addAll(route.pathPoints());
            } else {
                path.add(route.spawn());
                path.addAll(route.personalWaypoints().isEmpty() ? route.waypoints() : route.personalWaypoints());
            }
            Collections.reverse(path);
            if (path.size() < 2) path.clear();
        }
        var area = route.spawnArea();
        double speed = AugmentCombat.beneficialBonus(tower, "attackSpeedBonus")
                + source.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS)
                - source.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_REDUCTION);
        match.queen(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), suit == null ? 0 : suit.ordinal() + 1,
                        rules == QueenBalance.Rules.ADV ? 1 : 0},
                {rules.shrinkFactorPerPoint(), rules.minimumStatScale(), rules.minimumVisualScale()},
                {rules.giantInitialExecutionHealth(), rules.giantExecutionVisualShrink(),
                        card == null ? rules.queenShrinkPoints() : rules.cardShrinkPoints() * (1 + bonus)},
                {spade ? rules.spadeRadius() : rules.cardSplashRadius(),
                        spade ? rules.spadeExtraTargets() : rules.cardSplashExtraTargets(),
                        rules.cardDeathShrinkPoints() * (1 + bonus)},
                {rules.cardDeathRadius(), Math.min(defense, rules.pokerDamageReductionCap()),
                        rules.heartHealAmount() * (1 + bonus)},
                {rules.heartHealRadius(), rules.heartHealIntervalTicks(), rules.giantAccelerationRadius()},
                {rules.giantAccelerationMemoryTicks(), rules.giantChargeTicks(), rules.giantSpeed()},
                {rules.giantContactRadius(), rules.giantSlow(), rules.giantSlowTicks()},
                {rules.giantGrowthTargetCapMultiplier(), rules.giantExecutionGrowthRatio(),
                        cards.has(TRANSFER) ? cards.parameter(TRANSFER, "transferRatio", .5) : 0},
                {cards.parameter(TRANSFER, "radius", 3), cards.has(RETURN) ? 1 : 0, card == null ? state.charge() : 0},
                {state.executionHealth(), cards.has(GUARD) ? cards.parameter(GUARD, "attackSpeedBonus", .5) : 0,
                        cards.parameter(GUARD, "radius", 5)},
                {period, bonus, card == null ? 0 : card.jokerRowBonus()},
                {area.min().getX(), area.max().getX() + 1., area.min().getZ()},
                {area.max().getZ() + 1., route.spawn().y, state.pokerHealthBonus()},
                {source.convertedQueenAttackSpeedBonus(), speed, tower.minimumAttackIntervalTicks()}
        }, path);
    }
}
