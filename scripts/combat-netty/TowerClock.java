package kim.biryeong.semiontd.tower;

/** QA-only bridge for versions where this read-only accessor has protected visibility. */
public final class TowerClock {
    private TowerClock() {}

    public static int read(Tower tower) {
        return tower.cooldownTicksRemaining();
    }
}
