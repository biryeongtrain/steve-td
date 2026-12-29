package kim.biryeong.semiontd.tower.fantasy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.server.level.ServerPlayer;

/** 플레이어별 시기와 암흑기 수치. 시기는 타워가 바뀔 때마다, 암흑기 수치는 라운드가 끝날 때만 바뀝니다. */
public final class FantasyStates {
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    /** 직전 전투의 시기. 라운드 정산 때 바뀝니다. */
    private static final Map<UUID, FantasyPeriod> PREVIOUS = new ConcurrentHashMap<>();

    /** 겨울잠을 가진 채 암흑기에서 벗어난 횟수. */
    private static final Map<UUID, Integer> ESCAPES = new ConcurrentHashMap<>();

    private FantasyStates() {
    }

    public record State(FantasyPeriod period, long darkness) {
        public static final State INITIAL = new State(FantasyPeriod.NONE, 0);
    }

    /**
     * 한 플레이어의 생산량 합(지금 시기의 추가 생산 포함), 각 쪽을 생산하는 타워 수, 추가 생산을 뺀 기본 합.
     * full은 시기와 관계없이 양쪽 추가 생산을 모두 넣은 합이며 시기를 정할 때 씁니다. 지금 시기의 추가 생산만 넣으면
     * 같은 편성도 놓은 순서에 따라 시기가 달라지고, 한 번 정해진 시기에서 벗어나지 못합니다.
     */
    public record Production(long dawn, long dusk, int dawnTowers, int duskTowers, long baseDawn, long baseDusk,
            long fullDawn, long fullDusk) {
    }

    public static State state(UUID playerId) {
        return playerId == null ? State.INITIAL : STATES.getOrDefault(playerId, State.INITIAL);
    }

    static FantasyPeriod previousPeriod(UUID playerId) {
        return playerId == null ? FantasyPeriod.NONE : PREVIOUS.getOrDefault(playerId, FantasyPeriod.NONE);
    }

    static void setPrevious(UUID playerId, FantasyPeriod period) {
        PREVIOUS.put(playerId, period);
    }

    static void set(UUID playerId, State state) {
        STATES.put(playerId, state);
    }

    public static void clear(UUID playerId) {
        if (playerId != null) {
            STATES.remove(playerId);
            PREVIOUS.remove(playerId);
            ESCAPES.remove(playerId);
        }
    }

    static long darkThreshold(UUID playerId, PlayerLane lane) {
        return FantasyAugments.darkThreshold(lane, playerId == null ? 0 : ESCAPES.getOrDefault(playerId, 0));
    }

    private static void countEscape(UUID playerId, PlayerLane lane, FantasyPeriod before, FantasyPeriod after) {
        if (before == FantasyPeriod.DARK && after != FantasyPeriod.DARK
                && lane.augmentSnapshot().has(FantasyAugments.HIBERNATION)) {
            ESCAPES.merge(playerId, 1, Integer::sum);
        }
    }

    /**
     * 생산량이 같으면 합만큼 암흑기 수치가 쌓이고, 다르면 어느 시기든 차이만큼 줄어듭니다.
     * 양쪽 모두 0이면 균형으로 보지 않습니다.
     */
    public static State settle(State current, long dawn, long dusk, long threshold) {
        return settle(current, dawn, dusk, dawn, dusk, threshold);
    }

    /** 시기는 양쪽 추가 생산을 모두 넣어 정하고, 암흑기 수치는 기본 생산량으로만 움직입니다. */
    static State settle(State current, long dawn, long dusk, long baseDawn, long baseDusk, long threshold) {
        long darkness = dawn == dusk
                ? current.darkness() + baseDawn + baseDusk
                : Math.max(0, current.darkness() - Math.abs(baseDawn - baseDusk));
        return new State(periodOf(dawn, dusk, darkness, threshold), darkness);
    }

    static FantasyPeriod periodOf(long dawn, long dusk, long darkness, long threshold) {
        if (darkness >= threshold) {
            return FantasyPeriod.DARK;
        }
        if (dawn == dusk) {
            return dawn > 0 ? FantasyPeriod.GOLDEN : FantasyPeriod.NONE;
        }
        return dawn > dusk ? FantasyPeriod.DAWN : FantasyPeriod.DUSK;
    }

    /** 설치·업그레이드·판매로 바뀐 생산량과 증강으로 바뀐 상한을 시기에 바로 반영합니다. 암흑기 수치는 그대로 둡니다. */
    public static void refresh(UUID playerId, PlayerLane lane) {
        if (playerId == null || lane == null) {
            return;
        }
        State current = state(playerId);
        Production production = production(playerId, lane);
        FantasyPeriod period = periodOf(production.fullDawn(), production.fullDusk(),
                current.darkness(), darkThreshold(playerId, lane));
        if (period != current.period()) {
            countEscape(playerId, lane, current.period(), period);
            STATES.put(playerId, new State(period, current.darkness()));
            announce(playerId, lane);
        }
    }

    public static void announce(UUID playerId, PlayerLane lane) {
        if (lane.arenaWorld() == null) {
            return;
        }
        ServerPlayer player = lane.arenaWorld().getServer().getPlayerList().getPlayer(playerId);
        if (player != null) {
            State state = state(playerId);
            player.sendSystemMessage(SemionText.prefixedMini("<bold>" + state.period().markup()
                    + "</bold> <gray>·</gray> " + FantasyText.paint("암흑기 수치 " + state.darkness() + " / "
                    + darkThreshold(playerId, lane))));
        }
    }

    /** 암흑기 수치를 정산한 뒤 올빼미의 생산 시기를 바꾸고 사슴의 뿔을 키운 다음, 바뀐 생산량으로 다음 시기를 정합니다. */
    public static State settleRound(UUID playerId, PlayerLane lane) {
        Production production = production(playerId, lane);
        State current = state(playerId);
        long threshold = darkThreshold(playerId, lane);
        List<Tower> own = ownTowers(playerId, lane);
        PREVIOUS.put(playerId, foughtPeriod(own, current.period()));
        if (current.period() == FantasyPeriod.DARK) {
            long gauge = own.stream()
                    .mapToLong(tower -> FantasyBalance.darkGauge(tower.type().id())).sum();
            current = new State(current.period(), current.darkness() + gauge);
        }
        State next = settle(current, production.fullDawn(), production.fullDusk(),
                production.baseDawn(), production.baseDusk(), threshold);
        long drain = own.stream().mapToLong(tower -> FantasyBalance.settleDarknessDrain(tower.type().id())).sum();
        long darkness = Math.max(0, next.darkness() - drain);
        for (Tower tower : own) {
            if (tower instanceof FantasyOwlTower owl) {
                owl.switchProduction();
            } else if (tower instanceof FantasyDeerTower deer) {
                deer.settleHorns(lane);
            }
        }
        Production switched = production(playerId, lane);
        next = new State(periodOf(switched.fullDawn(), switched.fullDusk(), darkness, threshold),
                darkness);
        countEscape(playerId, lane, current.period(), next.period());
        STATES.put(playerId, next);
        return next;
    }

    /** 전투 중에 타워를 바꿔도 달라지지 않도록, 타워가 웨이브 시작 때 고정한 시기를 봅니다. */
    private static FantasyPeriod foughtPeriod(List<Tower> own, FantasyPeriod fallback) {
        return own.stream()
                .filter(FantasyTower.class::isInstance)
                .map(tower -> ((FantasyTower) tower).wavePeriod())
                .filter(period -> period != FantasyPeriod.NONE)
                .findFirst().orElse(fallback);
    }

    /** 전투 중 쓰러진 타워도 설치된 타워이므로 포함합니다. 임시 복제본은 제외합니다. */
    public static Production production(UUID playerId, PlayerLane lane) {
        long dawn = 0;
        long dusk = 0;
        int dawnTowers = 0;
        int duskTowers = 0;
        long dawnBonus = 0;
        long duskBonus = 0;
        FantasyPeriod period = state(playerId).period();
        for (Tower tower : ownTowers(playerId, lane)) {
            int dawnOutput = tower instanceof FantasyTower fantasy ? fantasy.dawnProduction()
                    : FantasyBalance.dawnProduction(tower.type().id());
            int duskOutput = tower instanceof FantasyTower fantasy ? fantasy.duskProduction()
                    : FantasyBalance.duskProduction(tower.type().id());
            dawn += dawnOutput;
            dusk += duskOutput;
            dawnBonus += FantasyBalance.dawnAllyProduction(tower.type().id());
            duskBonus += FantasyBalance.duskAllyProduction(tower.type().id());
            if (dawnOutput > 0) {
                dawnTowers++;
            }
            if (duskOutput > 0) {
                duskTowers++;
            }
        }
        long fullDawn = dawn + dawnBonus * dawnTowers;
        long fullDusk = dusk + duskBonus * duskTowers;
        return new Production(period.dawnActive() ? fullDawn : dawn, period.duskActive() ? fullDusk : dusk,
                dawnTowers, duskTowers, dawn, dusk, fullDawn, fullDusk);
    }

    static List<Tower> ownTowers(UUID playerId, PlayerLane lane) {
        if (playerId == null || lane == null) {
            return List.of();
        }
        return lane.towers().stream()
                .filter(tower -> playerId.equals(tower.ownerPlayer()) && !tower.isTemporaryCopy()
                        && FantasyTowers.isFantasyTower(tower.type()))
                .toList();
    }
}
