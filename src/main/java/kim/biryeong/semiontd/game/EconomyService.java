package kim.biryeong.semiontd.game;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kim.biryeong.semiontd.config.EconomyConfig;
import kim.biryeong.semiontd.augment.AugmentEconomyService;
import kim.biryeong.semiontd.entity.monster.KillSourceKind;
import kim.biryeong.semiontd.entity.monster.Monster;
import kim.biryeong.semiontd.entity.monster.MonsterOrigin;
import kim.biryeong.semiontd.job.JobContext;
import kim.biryeong.semiontd.job.PirateTowerJob;
import kim.biryeong.semiontd.summon.SummonMonsterType;
import kim.biryeong.semiontd.tower.demonlord.DemonLordIncome;
import kim.biryeong.semiontd.tower.pirate.PirateStates;

public final class EconomyService {
    private EconomyConfig economyConfig;
    private final SemionGame game;

    public EconomyService(EconomyConfig economyConfig) {
        this(economyConfig, null);
    }

    public EconomyService(EconomyConfig economyConfig, SemionGame game) {
        this.economyConfig = economyConfig;
        this.game = game;
    }

    public EconomyConfig economyConfig() {
        return economyConfig;
    }

    public void configure(EconomyConfig economyConfig) {
        this.economyConfig = economyConfig;
    }

    public void tickEmerald(Collection<SemionPlayer> players, Map<TeamId, SemionTeam> teams, int currentRound) {
        if (game != null && game.isAugmentSelectionActive()) {
            return;
        }
        long emeraldCap = economyConfig.emeraldCapForRound(currentRound);
        long multiplier = economyConfig.emeraldIncomeMultiplierForRound(currentRound);
        for (SemionPlayer player : players) {
            if (isEconomyEligible(player, teams)) {
                long produced = player.economy().emeraldPerSec() * multiplier;
                // 마왕은 교전 중 에메랄드를 못 쓰므로 한도를 넘친 생산분을 초과분으로 쌓아 둡니다.
                if (DemonLordIncome.isDemonLord(player)) {
                    player.economy().addEmeraldWithOverflow(produced, emeraldCap);
                } else {
                    player.economy().addEmerald(produced, emeraldCap);
                }
            }
        }
    }

    public void tickGas(Collection<SemionPlayer> players, Map<TeamId, SemionTeam> teams, int currentRound) {
        tickEmerald(players, teams, currentRound);
    }

    public void payRoundIncome(Collection<SemionPlayer> players, Map<TeamId, SemionTeam> teams) {
        if (game != null) {
            payRoundIncome(game.currentRound(), players, teams);
            return;
        }
        for (SemionPlayer player : players) {
            if (isEconomyEligible(player, teams)) {
                player.economy().payIncome();
                PirateStates.grantFerrymanIncome(player);
            }
        }
    }

    public void payRoundIncome(int currentRound, Collection<SemionPlayer> players, Map<TeamId, SemionTeam> teams) {
        for (SemionPlayer player : players) {
            if (isEconomyEligible(player, teams)) {
                if (game != null && !game.augmentsEnabled()) {
                    player.economy().payIncome();
                } else if (!AugmentEconomyService.payRoundIncome(player, currentRound)) {
                    continue;
                }
                PirateStates.grantFerrymanIncome(player);
            }
        }
    }

    public boolean upgradeGasProduction(SemionPlayer player, SemionTeam team) {
        if (player == null || team == null || team.eliminated()) {
            return false;
        }
        long beforeDiamond = player.economy().diamond();
        long beforeEmerald = player.economy().emerald();
        boolean upgraded = player.economy().upgradeGasProduction(economyConfig.gasProduction());
        if (upgraded) {
            PirateStates.recordDiamondSpend(player, Math.max(0, beforeDiamond - player.economy().diamond()));
            PirateStates.recordEmeraldSpend(player, Math.max(0, beforeEmerald - player.economy().emerald()));
        }
        return upgraded;
    }

    public boolean spendForSummon(SemionPlayer player, SummonMonsterType type) {
        return player != null && type != null && spendForSummon(player, type.gasCost());
    }

    public boolean spendForSummon(SemionPlayer player, long gasCost) {
        long amount = Math.max(0, gasCost);
        boolean spent = player != null && player.economy().spendGas(amount);
        if (spent) PirateStates.recordEmeraldSpend(player, amount);
        return spent;
    }

    public void refundSummon(SemionPlayer player, SummonMonsterType type, int currentRound) {
        if (player == null || type == null) {
            return;
        }
        refundSummon(player, type.gasCost(), currentRound);
    }

    public void refundSummon(SemionPlayer player, long gasCost, int currentRound) {
        if (player == null) {
            return;
        }
        player.economy().addEmerald(Math.max(0, gasCost), economyConfig.emeraldCapForRound(currentRound));
    }

    public void applySummonIncome(SemionPlayer player, SummonMonsterType type) {
        if (player == null || type == null) {
            return;
        }
        applySummonIncome(player, type.incomeGain());
    }

    public void applySummonIncome(SemionPlayer player, long incomeGain) {
        if (player == null) {
            return;
        }
        player.economy().addIncome(Math.max(0, incomeGain));
    }

    public boolean transferDiamond(SemionPlayer sender, SemionPlayer receiver, long amount) {
        long boundedAmount = Math.max(0, amount);
        if (sender == null || receiver == null || boundedAmount <= 0) {
            return false;
        }
        if (!canTransferDiamond(sender) || !canTransferDiamond(receiver)) {
            return false;
        }
        if (!sender.economy().spendDiamond(boundedAmount)) {
            return false;
        }
        receiver.economy().addDiamond(boundedAmount);
        return true;
    }

    public void awardMonsterKillReward(Monster monster, Map<UUID, SemionPlayer> players) {
        if (monster == null || monster.rewardGranted()
                || monster.origin() == MonsterOrigin.ECHO || monster.origin() == MonsterOrigin.FREE_AUGMENT
                || (monster.mineralReward() <= 0 && monster.origin() != MonsterOrigin.NATURAL_WAVE)) {
            return;
        }
        if (monster.lastHitSourceKind() != KillSourceKind.TOWER && monster.lastHitSourceKind() != KillSourceKind.DEFENDER) {
            return;
        }

        Optional<UUID> killerId = monster.lastHitPlayerId();
        if (killerId.isEmpty()) {
            return;
        }

        SemionPlayer player = players.get(killerId.get());
        if (player == null) {
            return;
        }

        JobContext jobContext = game == null ? null : new JobContext(game, player);
        long reward = jobContext == null
                ? monster.mineralReward()
                : player.job()
                        .map(job -> Math.max(0, job.modifyKillMineralReward(jobContext, monster, monster.mineralReward())))
                        .orElse(monster.mineralReward());
        long finalReward = adjustedKillReward(player, monster, reward);
        player.economy().addDiamond(finalReward);
        PirateStates.grantFerrymanIncome(player);
        if (player.teamId() == monster.targetTeam() && player.laneId() == monster.targetLaneId()) {
            player.matchStats().recordOwnLaneMonsterKill(finalReward, monster.attributionThreat());
        } else {
            player.matchStats().recordAssistMonsterKill(finalReward, monster.attributionThreat());
        }
        if (jobContext != null) {
            player.job().ifPresent(job -> job.onMonsterKilled(jobContext, monster, finalReward));
        }
        monster.markRewardGranted();
    }

    private long adjustedKillReward(SemionPlayer player, Monster monster, long reward) {
        long boundedReward = Math.max(0, reward);
        if (boundedReward <= 0) {
            return boundedReward;
        }
        EconomyConfig.KillRewardConfig killReward = economyConfig.killReward();
        if (!killReward.crossLaneWaveReductionEnabled()) {
            return boundedReward;
        }

        boolean sameTeamCrossLaneKill = player.teamId() == monster.targetTeam()
                && player.laneId() != monster.targetLaneId();
        boolean eligibleMonster = monster.origin() == MonsterOrigin.NATURAL_WAVE || killReward.applyToIncomeUnits();
        boolean nearFinalDefense = monster.laneProgress() >= killReward.finalDefenseProgressThreshold();
        double multiplier = killReward.crossLaneFinalDefenseWaveMultiplier();
        if (CombatRuntime.enabled() && boundedReward < (1L << 53) && boundedReward * multiplier < (1L << 53)) {
            return (long) CombatRuntime.decide(CombatRule.REWARD,
                    () -> sameTeamCrossLaneKill && eligibleMonster && nearFinalDefense
                            ? Math.max(1, Math.round(boundedReward * multiplier)) : boundedReward,
                    1, sameTeamCrossLaneKill ? 1 : 0, eligibleMonster ? 1 : 0, monster.laneProgress(),
                    killReward.finalDefenseProgressThreshold(), boundedReward, multiplier);
        }
        if (sameTeamCrossLaneKill && eligibleMonster && nearFinalDefense) {
            return Math.max(1, Math.round(boundedReward * killReward.crossLaneFinalDefenseWaveMultiplier()));
        }
        return boundedReward;
    }

    private boolean isEconomyEligible(SemionPlayer player, Map<TeamId, SemionTeam> teams) {
        SemionTeam team = teams.get(player.teamId());
        return team != null && team.active() && !team.eliminated();
    }

    public static boolean canTransferDiamond(SemionPlayer player) {
        return player != null && player.job().filter(PirateTowerJob.class::isInstance).isEmpty();
    }
}
