package kim.biryeong.semiontd.tower.queen;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

public final class QueenProbe {
    private QueenProbe() {}

    public static void assign(QueenCardTower soldier, int suit, int rank) {
        soldier.assignCard(new QueenCard(QueenCard.Suit.values()[suit], rank));
    }

    public static Vec3 position(UUID owner) {
        var state = QueenStates.state(owner);
        return state.runnerActive() ? state.runner().position() : null;
    }
}
