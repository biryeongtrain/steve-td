package kim.biryeong.semiontd.job;

import java.util.List;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class InsectAdvTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "insect_adv_towers");

    public InsectAdvTowerJob() {
        super(ID, Component.literal("벌레 ADV 빌더"), List.of(
                SemionText.mini("<green><bold>시작</bold></green> <gray>스포너를 지킬 거미와 먼저 터질 벌레를 함께 놓으세요.</gray>"),
                SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>부활할 때마다 최대 체력과 다음 사망 폭발의 피해가 늘어납니다.</gray>"),
                SemionText.mini("<yellow><bold>주의</bold></yellow> <gray>탈피 횟수는 단계까지 쌓이고 부활 대기는 계속 길어집니다. 새 전투가 시작되면 다시 작아집니다.</gray>")));
    }

    @Override
    public boolean canUseTower(JobContext context, TowerType type) {
        return AdvTowers.belongsTo(type, AdvTowers.Family.INSECT);
    }
}
