package kim.biryeong.semiontd.tower.fantasy;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;

/** 플레이어별 시기와 암흑기 수치. 라운드가 끝날 때 한 번만 정산합니다. */
public final class FantasyStates {
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    private FantasyStates() {
    }

    public record State(FantasyPeriod period, long darkness) {
        public static final State INITIAL = new State(FantasyPeriod.NONE, 0);
    }

    /** 한 플레이어가 설치한 타워의 생산량 합과, 각 쪽을 생산하는 타워 수. */
    public record Production(long dawn, long dusk, int dawnTowers, int duskTowers) {
        public static final Production EMPTY = new Production(0, 0, 0, 0);
    }

    public static State state(UUID playerId) {
        return playerId == null ? State.INITIAL : STATES.getOrDefault(playerId, State.INITIAL);
    }

    static void set(UUID playerId, State state) {
        STATES.put(playerId, state);
    }

    public static void clear(UUID playerId) {
        if (playerId != null) {
            STATES.remove(playerId);
        }
    }

    /**
     * 생산량이 같으면 합만큼 암흑기 수치가 쌓이고, 다르면 어느 시기든 차이만큼 줄어듭니다.
     * 양쪽 모두 0이면 균형으로 보지 않습니다.
     */
    public static State settle(State current, long dawn, long dusk, long threshold) {
        long darkness;
        FantasyPeriod period;
        if (dawn == dusk) {
            darkness = current.darkness() + dawn + dusk;
            period = dawn > 0 ? FantasyPeriod.GOLDEN : FantasyPeriod.NONE;
        } else {
            darkness = Math.max(0, current.darkness() - Math.abs(dawn - dusk));
            period = dawn > dusk ? FantasyPeriod.DAWN : FantasyPeriod.DUSK;
        }
        return new State(darkness >= threshold ? FantasyPeriod.DARK : period, darkness);
    }

    public static State settleRound(UUID playerId, PlayerLane lane) {
        Production production = production(playerId, lane);
        State next = settle(state(playerId), production.dawn(), production.dusk(), FantasyBalance.darkThreshold());
        STATES.put(playerId, next);
        return next;
    }

    /** 전투 중 쓰러진 타워도 설치된 타워이므로 포함합니다. 임시 복제본은 제외합니다. */
    public static Production production(UUID playerId, PlayerLane lane) {
        if (playerId == null || lane == null) {
            return Production.EMPTY;
        }
        long dawn = 0;
        long dusk = 0;
        int dawnTowers = 0;
        int duskTowers = 0;
        for (Tower tower : lane.towers()) {
            if (!playerId.equals(tower.ownerPlayer()) || tower.isTemporaryCopy()
                    || !FantasyTowers.isFantasyTower(tower.type())) {
                continue;
            }
            int dawnOutput = FantasyBalance.dawnProduction(tower.type().id());
            int duskOutput = FantasyBalance.duskProduction(tower.type().id());
            dawn += dawnOutput;
            dusk += duskOutput;
            if (dawnOutput > 0) {
                dawnTowers++;
            }
            if (duskOutput > 0) {
                duskTowers++;
            }
        }
        return new Production(dawn, dusk, dawnTowers, duskTowers);
    }
}
