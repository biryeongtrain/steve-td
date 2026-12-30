package kim.biryeong.semiontd.job;

import java.util.List;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class UndeadAdvTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "undead_adv_towers");

    public UndeadAdvTowerJob() {
        super(ID, Component.literal("언데드 ADV 빌더"), List.of(
                SemionText.mini("<green><bold>시작</bold></green> <gray>좀비나 말 앞에 뼈 타워를 놓고 보그드나 위더 스켈레톤으로 승급하세요.</gray>"),
                SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>승급한 해골이 쓰러지면 가까운 좀비와 말 중 최대 두 기가 공격력이나 체력 스택을 받습니다.</gray>"),
                SemionText.mini("<yellow><bold>성장</bold></yellow> <gray>한 전투에 한 번만 받습니다. 받은 스택은 쓰러져도 남습니다. 스켈 말은 스택이 쌓일수록 주변 피해도 커집니다.</gray>")));
    }

    @Override
    public boolean canUseTower(JobContext context, TowerType type) {
        return AdvTowers.belongsTo(type, AdvTowers.Family.UNDEAD);
    }
}
