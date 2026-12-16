package kim.biryeong.semiontd.job;

import java.util.List;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.adv.AdvTowers;
import kim.biryeong.semiontd.tower.description.TowerDescriptionTemplate;
import kim.biryeong.semiontd.ui.SemionText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class AnimalAdvTowerJob extends SemionJob {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, "animal_adv_towers");

    public AnimalAdvTowerJob() {
        super(ID, Component.literal("동물 ADV 빌더"), List.of());
    }

    @Override
    public List<Component> description() {
        String multiplier = TowerDescriptionTemplate.formatNumber(
                TowerBalanceRuntime.ability("adv_animal_global", "fullStackSurvivorMultiplier"));
        return List.of(
                SemionText.mini("<green><bold>시작</bold></green> <gray>같은 종류의 동물을 모으고, 끝까지 지킬 한 마리는 뒤에 두세요.</gray>"),
                SemionText.mini("<aqua><bold>운영</bold></aqua> <gray>같은 종류의 동물이 쓰러질 때마다 무리 스택이 쌓입니다. 전투가 끝나면 스택은 사라집니다.</gray>"),
                SemionText.mini("<yellow><bold>성장</bold></yellow> <gray>3단계 이상이 스택을 가득 채우고 혼자 남으면 공격력과 최대 체력이 "
                        + multiplier + "배가 됩니다. 최대 체력이 오른 만큼 바로 회복합니다.</gray>"));
    }

    @Override
    public boolean canUseTower(JobContext context, TowerType type) {
        return AdvTowers.belongsTo(type, AdvTowers.Family.ANIMAL);
    }
}
