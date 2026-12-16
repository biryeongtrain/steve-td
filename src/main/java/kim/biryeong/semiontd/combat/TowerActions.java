package kim.biryeong.semiontd.combat;

import java.util.List;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;
import kim.biryeong.semiontd.tower.succubus.SuccubusDreams;

/** One plan per lane tick. No native memory is borrowed while a tower callback runs. */
public final class TowerActions {
    private static final int LIMIT = 4096;
    private static final int PAUSED = 0;
    private static final int ADVANCE = 1;
    private static final int READY = 2;
    public static final long FALLBACK = Long.MIN_VALUE;

    private final int[] remaining = new int[LIMIT];
    private final int[] original = new int[LIMIT];
    private final byte[] state = new byte[LIMIT];
    private final byte[] action = new byte[LIMIT];
    private final CombatBatch owner;
    private boolean running;
    private Tower selected;
    private PlayerLane lane;
    private int cursor;

    TowerActions(CombatBatch owner) {
        this.owner = owner;
    }

    public static void tick(PlayerLane lane, List<Tower> snapshot) {
        TowerActions plan = CombatRuntime.enabled() ? CombatRuntime.actions() : null;
        if (plan == null || plan.running || !plan.prepare(snapshot)) {
            for (Tower tower : snapshot) {
                if (lane.towers().contains(tower)) tower.tick(lane);
            }
            return;
        }
        plan.running = true;
        plan.lane = lane;
        try {
            for (int i = 0; i < snapshot.size(); i++) {
                Tower tower = snapshot.get(i);
                if (!lane.towers().contains(tower)) continue;
                plan.selected = tower;
                plan.cursor = i;
                tower.tick(lane);
                plan.selected = null;
            }
        } finally {
            plan.selected = null;
            plan.running = false;
            plan.lane = null;
        }
    }

    private static byte state(Tower tower) {
        if (tower.health() <= 0) return 0;
        return SuccubusDreams.isAsleep(tower) ? (byte) 1 : (byte) 2;
    }

    private boolean prepare(List<Tower> snapshot) {
        int count = snapshot.size();
        try (var batch = owner.lane(LaneBatch.Task.ACTIONS, count)) {
            if (batch == null) return false;
            for (int i = 0; i < count; i++) {
                Tower tower = snapshot.get(i);
                original[i] = tower.cooldownTicksRemaining();
                state[i] = state(tower);
                batch.add(original[i], state[i]);
            }
            if (!batch.resolve()) return false;
            for (int i = 0; i < count; i++) {
                int ticks = original[i];
                if (batch.compare()) {
                    int kind = state[i] < 2 ? PAUSED : ticks > 0 ? ADVANCE : READY;
                    if (!batch.verify(i, kind, kind == ADVANCE ? ticks - 1 : ticks)) return false;
                }
                action[i] = (byte) batch.value(i, 0);
                remaining[i] = (int) batch.value(i, 1);
            }
            return batch.use(count);
        }
    }

    /** Returns -1 to execute or a nonnegative remaining cooldown. Stale rows use the normal tick. */
    public long take(Tower tower, PlayerLane current, int cooldown) {
        if (selected != tower || lane != current) return FALLBACK;
        selected = null;
        if (owner.failure() != null || cooldown != original[cursor] || state(tower) != state[cursor]) return FALLBACK;
        if (action[cursor] == READY) return -1L;
        return remaining[cursor] >= 0 ? remaining[cursor] : FALLBACK;
    }
}
