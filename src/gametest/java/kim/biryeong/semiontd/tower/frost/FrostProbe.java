package kim.biryeong.semiontd.tower.frost;

import java.util.UUID;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.Tower;

public final class FrostProbe {
    private FrostProbe() {}

    public static int activations(UUID owner) {
        return FrostFullOperationService.stateForTest(owner).totalActivations();
    }

    public static void tick(PlayerLane lane, long time) {
        FrostAugments.tick(lane, time);
    }

    public static double charge(Tower tower) {
        return switch (tower) {
            case FrostHealingTower healer -> healer.chillForTest();
            case FrostVanguardTower vanguard -> vanguard.chillForTest();
            case FrostEruptionCoolingTower device -> device.operationChill();
            case FrostSplashTower splash -> splash.chill();
            default -> 0;
        };
    }
}
