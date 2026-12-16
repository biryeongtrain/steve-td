package kim.biryeong.semiontd.tower.queen;

import kim.biryeong.semiontd.combat.CombatRule;
import kim.biryeong.semiontd.combat.CombatRuntime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kim.biryeong.semiontd.game.TeamLaneGroup;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.augment.AugmentCatalog;
import kim.biryeong.semiontd.augment.AugmentConfig;

public final class QueenStates {
    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();

    private QueenStates() {}

    public static PlayerState state(UUID playerId) {
        return STATES.computeIfAbsent(playerId, ignored -> new PlayerState());
    }

    public static void begin(UUID playerId, TeamLaneGroup laneGroup) {
        begin(playerId, laneGroup, QueenBalance.Rules.NORMAL);
    }

    public static void begin(UUID playerId, TeamLaneGroup laneGroup, QueenBalance.Rules rules) {
        PlayerState state = new PlayerState();
        state.rules = rules;
        state.executionHealth = rules.giantInitialExecutionHealth();
        state.laneGroup = laneGroup;
        STATES.put(playerId, state);
    }

    public static void clear(UUID playerId) {
        PlayerState removed = STATES.remove(playerId);
        if (removed != null) removed.endRunner();
    }

    public static void clearAll() {
        STATES.values().forEach(PlayerState::endRunner);
        STATES.clear();
    }

    public static void onSelected(PlayerLane lane, String cardId, AugmentConfig config) {
        if (lane == null || cardId == null || cardId.isBlank()) return;
        QueenBalance.Rules owner = switch (AugmentCatalog.normalizeId(cardId)) {
            case "semiontd:job_queen_towers_g2" -> QueenBalance.Rules.NORMAL;
            case "semiontd:job_queen_adv_towers_g1" -> QueenBalance.Rules.ADV;
            default -> null;
        };
        if (owner == null) return;
        PlayerState state = state(lane.ownerPlayer());
        if (state.rules == owner) state.jokerTickets += (int) config.parameter(cardId, "tickets", 3);
    }

    public static final class PlayerState {
        private QueenBalance.Rules rules = QueenBalance.Rules.NORMAL;
        private int lastLowHandRound = -1;

        public QueenBalance.Rules rules() {return rules;}

        void addLowHandBonus(int round, double bonus) {
            if (round == lastLowHandRound) return;
            lastLowHandRound = round;
            addPokerHealthBonus(bonus);
        }

        private TeamLaneGroup laneGroup;
        private double charge;
        private double executionHealth = rules.giantInitialExecutionHealth();
        private double pokerHealthBonus;
        private QueenGiantRunner runner;
        private QueenCard nextCard;
        private int jokerTickets;

        public int jokerTickets() {return jokerTickets;}
        public boolean consumeJokerTicket() {
            if (jokerTickets <= 0) return false;
            jokerTickets--;
            return true;
        }

        public TeamLaneGroup laneGroup() {return laneGroup;}
        public double charge() {return charge;}
        public double executionHealth() {return executionHealth;}
        public double pokerHealthBonus() {return Math.min(pokerHealthBonus, rules.queenPokerHealthBonusCap());}
        public boolean runnerActive() {return runner != null && runner.active();}

        public QueenCard peekNextCard() {
            if (nextCard == null) nextCard = QueenCard.random();
            return nextCard;
        }

        public QueenCard drawNextCard() {
            QueenCard drawn = peekNextCard();
            nextCard = null;
            return drawn;
        }

        public void addCharge(double amount) {
            if (!Double.isFinite(amount) || amount <= 0.0) return;
            charge += amount;
        }

        public void addPokerHealthBonus(double amount) {
            if (!Double.isFinite(amount) || amount <= 0.0) return;
            pokerHealthBonus = Math.min(rules.queenPokerHealthBonusCap(), pokerHealthBonus + amount);
        }

        public boolean ready() {return charge >= rules.giantChargeTicks();}

        public void consumeCharge() {
            charge = Math.max(0.0, charge - rules.giantChargeTicks());
        }

        public void growExecutionHealth(double effectiveMaxHealth) {
            if (Double.isFinite(effectiveMaxHealth) && effectiveMaxHealth > 0.0) {
                double cap = rules.giantGrowthTargetCapMultiplier();
                double initial = rules.giantInitialExecutionHealth();
                double ratio = rules.giantExecutionGrowthRatio();
                double previous = executionHealth;
                executionHealth = CombatRuntime.enabled()
                        ? CombatRuntime.decide(CombatRule.QUEEN_GROW,
                                () -> previous + Math.max(initial, Math.min(effectiveMaxHealth, previous * cap)) * ratio,
                                previous, effectiveMaxHealth, cap, initial, ratio)
                        : previous + Math.max(initial, Math.min(effectiveMaxHealth, previous * cap)) * ratio;
            }
        }

        QueenGiantRunner runner() {return runner;}
        void runner(QueenGiantRunner runner) {this.runner = runner;}

        public void endRunner() {
            if (runner != null) runner.remove();
            runner = null;
        }
    }
}
