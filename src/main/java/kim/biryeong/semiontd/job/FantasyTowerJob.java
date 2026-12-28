package kim.biryeong.semiontd.job;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.fantasy.FantasyStates;
import kim.biryeong.semiontd.tower.fantasy.FantasyTowers;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class FantasyTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "fantasy_towers");

    public FantasyTowerJob() {
        super(
                ID,
                Component.literal("판타지 빌더"),
                List.of(
                        SemionText.mini("<green><bold>시작</bold></green> <gray>무색 요정, 생명의 샘, 비늘 수호자를 여명이나 황혼을 만드는 쪽으로 키우고, 차원날개와 밀랍비늘은 하나씩만 놓을 수 있습니다.</gray>"),
                        SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>많이 생산한 쪽의 시기가 바로 열리고, 둘이 같으면 황금기가 됩니다. 전투에는 라운드 시작 때의 시기가 적용됩니다.</gray>"),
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
            FantasyStates.settleRound(playerId, lane);
            FantasyStates.announce(playerId, lane);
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
