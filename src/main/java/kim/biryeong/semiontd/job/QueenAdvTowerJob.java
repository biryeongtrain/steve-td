package kim.biryeong.semiontd.job;

import java.util.List;
import kim.biryeong.semiontd.tower.queen.QueenBalance;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.tower.queen.QueenStates;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class QueenAdvTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "queen_adv_towers");

    public QueenAdvTowerJob() {
        super(ID, Component.literal("붉은 여왕 ADV 빌더"), List.of(
                SemionText.mini("<green><bold>시작</bold></green> <gray>여왕을 먼저 놓고 가로로 카드병정 다섯 장을 붙이세요.</gray>"),
                SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>A는 1입니다. 가장 큰 숫자가 낮을수록 강해집니다. A·2·3·4·6을 노리세요.</gray>"),
                SemionText.mini("<yellow><bold>주의</bold></yellow> <gray>중복 숫자, 연속 숫자, 같은 무늬 다섯 장은 무효입니다. 작아진 적은 자이언트가 처형합니다.</gray>")));
    }

    @Override
    public boolean canUseTower(JobContext context, TowerType type) {
        if (!includesTowerInCatalog(type)) return false;
        if (context == null) return true;
        PlayerLane lane = context.game().playerLane(context.player().uuid()).orElse(null);
        boolean hasQueen = lane != null && lane.towers().stream()
                .anyMatch(tower -> AdvTowers.find(tower.type()) == AdvTowers.QUEEN);
        return switch (AdvTowers.find(type)) {
            case QUEEN -> !hasQueen;
            case JOKER -> hasQueen && QueenStates.state(context.player().uuid()).jokerTickets() > 0;
            case RANDOM_CARD_SOLDIER -> hasQueen;
            default -> false;
        };
    }

    @Override
    public boolean includesTowerInCatalog(TowerType type) {
        return AdvTowers.belongsTo(type, AdvTowers.Family.QUEEN);
    }

    @Override
    public void onMatchStarted(JobContext context) {
        QueenStates.begin(context.player().uuid(), context.game().teams().get(context.player().teamId()).laneGroup(),
                QueenBalance.Rules.ADV);
    }

    @Override public void onEliminated(JobContext context) {QueenStates.clear(context.player().uuid());}
    @Override public void onMatchClosed(JobContext context) {QueenStates.clear(context.player().uuid());}
}
