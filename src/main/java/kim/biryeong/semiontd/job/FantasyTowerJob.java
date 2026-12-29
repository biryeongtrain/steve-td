package kim.biryeong.semiontd.job;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.fantasy.FantasyAugments;
import kim.biryeong.semiontd.tower.fantasy.FantasyStates;
import kim.biryeong.semiontd.tower.fantasy.FantasyText;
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
                        SemionText.mini("<green><bold>시작</bold></green> <gray>" + FantasyText.paint("수비적인 여명, 공격적인 황혼을 오가며 방어 스타일을 정합니다. 여명과 황혼 중 더 많이 생산하는 쪽으로 시기가 정해집니다.") + "</gray>"),
                        SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>" + FantasyText.paint("각 타워가 생산하는 여명과 황혼의 균형을 맞추어 황금기를 이끌어내세요. 전투에는 라운드 시작 시의 시기가 적용됩니다.") + "</gray>"),
                        SemionText.mini("<yellow><bold>주의</bold></yellow> <gray>" + FantasyText.paint("너무 오래 황금기를 유지하면 암흑기가 찾아와 효과가 비활성화되고 타워들이 약해집니다.") + "</gray>")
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
            FantasyAugments.settleRound(context, lane, round);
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
