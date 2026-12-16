package kim.biryeong.semiontd.combat;

import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.effect.TimedEffectType;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.summon.SummonRole;
import kim.biryeong.semiontd.tower.EntityBackedTower;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.villager.AllayTower;
import kim.biryeong.semiontd.tower.villager.AntiTankerCatTower;
import kim.biryeong.semiontd.tower.villager.LaneClearCatTower;
import kim.biryeong.semiontd.tower.villager.VillagerAdvAugments;
import kim.biryeong.semiontd.tower.villager.VillagerAdvStates;
import kim.biryeong.semiontd.tower.villager.VillagerAugments;
import kim.biryeong.semiontd.tower.villager.VillagerSplashTower;
import kim.biryeong.semiontd.tower.villager.VillagerThornTower;
import kim.biryeong.semiontd.tower.villager.VillagerTowers;

/** Send a wave snapshot, including existing death stacks. Reconfigure after an asynchronous ADV award. */
public final class VillageCombat {
    private static final String CHAIN = "job_villager_towers_g2";

    private VillageCombat() {}

    public static void target(CombatMatch match, int slot, Monster monster) {
        match.villageEnemy(slot, monster.senderTeam().isPresent(), monster.summonRoles().contains(SummonRole.TANK));
    }

    private static int role(Tower tower) {
        return switch (tower) {
            case VillagerSplashTower ranged ->
                    VillagerTowers.matches(ranged.type(), VillagerTowers.T3_CLERIC_TOWER) ? 2 : 1;
            case VillagerThornTower ignored -> 3;
            case AllayTower support -> support.type().id().contains("weapon_smith") ? 5
                    : support.type().id().contains("armorer") ? 6 : 4;
            case AntiTankerCatTower ignored -> 7;
            case LaneClearCatTower ignored -> 8;
            default -> 0;
        };
    }

    private static double value(Tower tower, String key) {
        return TowerBalanceRuntime.ability(tower.type().id(), key, 0);
    }

    public static void configure(CombatMatch match, int slot, EntityBackedTower tower, PlayerLane lane) {
        var type = tower.type();
        if (!VillagerTowers.isVillagerTower(type)) throw new IllegalArgumentException("Unknown villager " + type.id());
        var source = tower.runtimeEntity(lane).orElseThrow();
        var cards = tower.augmentSnapshot();
        var adv = VillagerTowers.isAdvVillagerTower(type);
        var config = TowerBalanceRuntime.villagerAdv();
        int family = type.id().contains("splash") ? 0 : type.id().contains("golem") ? 1 : type.id().contains("cat") ? 3 : 2;
        var support = tower instanceof AllayTower allay ? allay : null;
        var stack = tower instanceof DeathGrowth.Listener listener ? listener.deathStack() : null;
        int survived = VillagerAugments.permanentStacks(tower);
        var longLife = VillagerAugments.LONGEVITY;
        var inheritance = VillagerAugments.INHERITANCE;
        var giant = VillagerAugments.GIANT;
        var graduate = VillagerAdvAugments.GRADUATE;
        var contest = VillagerAdvAugments.CONTEST;
        var mentor = VillagerAdvAugments.MENTOR;
        boolean chain = cards.has(CHAIN);
        boolean grows = VillagerAugments.grows(tower);
        int order = (int) lane.towers().stream().filter(other -> other.logicalId().compareTo(tower.logicalId()) < 0).count();
        double step = value(tower, tower instanceof VillagerThornTower ? "healthBonusPerSurvivedRound" : "bonusPerSurvivedRound");
        match.villager(slot, new double[][]{
                {match.ownerSlot(tower.ownerPlayer()), role(tower), family},
                {survived, step * VillagerAdvStates.survivalBonusMultiplier(tower), value(tower, "maxSurvivalStacks")},
                {(float) value(tower, "splashRadius"), (float) value(tower, "splashDamageRatio"), value(tower, "extraAttackEvery")},
                {value(tower, "thornDamage"), (float) value(tower, "thornRadius"), value(tower, "thornCooldownTicks")},
                {value(tower, "healAmount") * (1 + source.activeTimedEffectMagnitude(TimedEffectType.TOWER_HEAL_AMOUNT_BONUS)),
                        value(tower, "weaponBuff"), value(tower, "damageReduction")},
                {value(tower, "radius"), support == null ? 0 : support.supportBlockTicks(lane), value(tower, "buffDurationTicks")},
                {support == null ? 0 : support.supportPeriod(lane), value(tower, "nonWaveBonus"), value(tower, "tankBonus")},
                {value(tower, "waveBonus"), value(tower, "stackDamage"), value(tower, "stackDamageCap")},
                {value(tower, "explosionRadius") + (chain ? cards.parameter(CHAIN, "radiusBonus", 1) : 0),
                        chain ? Math.ceil(cards.parameter(CHAIN, "maxChainDepth", 2)) : 0,
                        grows && cards.has(longLife) ? Math.min(survived, (int) cards.parameter(longLife, "maxExtraAttacks", 5)) : 0},
                {cards.has(inheritance) ? cards.parameter(inheritance, "inheritRatio", .5) : 0,
                        (int) cards.parameter(inheritance, "capMultiplier", 3),
                        VillagerAugments.isGiant(tower) ? Math.ceil(cards.parameter(giant, "intervalTicks", 60)) : 0},
                {cards.parameter(giant, "radius", 4), cards.parameter(giant, "healthDamageRatio", .12),
                        (int) cards.parameter(giant, "maxTargets", 12)},
                {VillagerAdvStates.experience(tower), cards.parameter(graduate, "damageRatio", .6),
                        adv && cards.has(graduate) ? (int) cards.parameter(graduate, "extraTargets", 2) : 0},
                {adv && cards.has(contest) ? Math.max(1, (int) cards.parameter(contest, "intervalTicks", 120)) : 0,
                        (int) cards.parameter(contest, "requiredKinds", 3), order},
                {source.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_BONUS),
                        source.activeTimedEffectMagnitude(TimedEffectType.TOWER_ATTACK_SPEED_BONUS),
                        source.activeTimedEffectMagnitude(TimedEffectType.TOWER_DAMAGE_REDUCTION)},
                {source.activeTimedEffectMagnitude(TimedEffectType.TOWER_WAVE_DAMAGE_BONUS),
                        source.activeTimedEffectMagnitude(TimedEffectType.TOWER_INCOME_DAMAGE_BONUS), stack == null ? 0 : stack.value()},
                {tower instanceof VillagerSplashTower splash ? splash.attackAttempts() : 0,
                        tower instanceof VillagerThornTower thorn ? thorn.thornCooldown() : 0, tower.cooldownTicksRemaining()},
                {type.range(), adv ? config.resolvedEffectDurationTicks() : 0, cards.has(mentor) ? cards.parameter(mentor, "experienceRatio", .5) : 0},
                {adv ? VillagerAdvStates.normalExperienceGain(tower, config) : 0, adv ? config.resolvedExperienceMax() : 0,
                        VillagerAdvStates.reputation(tower.ownerPlayer())},
                {adv ? 1 : 0, source.attackRange(), type.attackIntervalTicks()}
        });
    }
}
