package kim.biryeong.semiontd.job;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.fantasy.FantasyBalance;
import kim.biryeong.semiontd.tower.fantasy.FantasyStates;
import kim.biryeong.semiontd.tower.fantasy.FantasyTowers;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class FantasyTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_towers");

    public FantasyTowerJob() {
        super(
                ID,
                Component.literal("판타지 빌더"),
                List.of(
                        SemionText.mini("<green><bold>시작</bold></green> <gray>무색 요정을 놓고 여명을 만드는 샘이나 황혼을 만드는 별로 키우세요.</gray>"),
                        SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>라운드가 끝날 때 많이 생산한 쪽이 다음 시기가 되고, 둘이 같으면 황금기가 열립니다.</gray>"),
                        SemionText.mini("<yellow><bold>주의</bold></yellow> <gray>황금기를 오래 끌면 암흑기가 찾아와 효과가 꺼지고 타워가 약해집니다.</gray>")
                )
        );
    }

    @Override
    public boolean canUseTower(JobContext context, TowerType towerType) {
        return FantasyTowers.isFantasyTower(towerType);
    }

    @Override
    public void onMatchStarted(JobContext context) {
        FantasyStates.clear(context.player().uuid());
    }

    @Override
    public void onRoundEnded(JobContext context, int round) {
        UUID playerId = context.player().uuid();
        context.game().playerLane(playerId).ifPresent(lane -> {
            FantasyStates.State state = FantasyStates.settleRound(playerId, lane);
            if (lane.arenaWorld() == null) {
                return;
            }
            ServerPlayer player = lane.arenaWorld().getServer().getPlayerList().getPlayer(playerId);
            if (player != null) {
                player.sendSystemMessage(SemionText.prefixedMini("<bold>" + state.period().markup()
                        + "</bold> <gray>· 암흑기 수치 " + state.darkness() + " / "
                        + FantasyBalance.darkThreshold() + "</gray>"));
            }
        });
    }

    @Override
    public void onEliminated(JobContext context) {
        FantasyStates.clear(context.player().uuid());
    }

    @Override
    public void onMatchClosed(JobContext context) {
        FantasyStates.clear(context.player().uuid());
    }
}
