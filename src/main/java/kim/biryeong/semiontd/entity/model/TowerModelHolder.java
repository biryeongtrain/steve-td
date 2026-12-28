package kim.biryeong.semiontd.entity.model;

import de.tomalbrc.bil.api.AnimatedEntity;
import de.tomalbrc.bil.core.holder.entity.living.LivingEntityHolder;
import de.tomalbrc.bil.core.holder.wrapper.DisplayWrapper;
import de.tomalbrc.bil.core.model.Model;
import de.tomalbrc.bil.core.model.Pose;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** 이름이 {@link #FIXED_SUFFIX}로 끝나는 뼈는 타워가 어느 쪽을 보든 돌지 않습니다. */
public final class TowerModelHolder<T extends LivingEntity & AnimatedEntity> extends LivingEntityHolder<T> {
    public static final String FIXED_SUFFIX = "_fixed";

    public TowerModelHolder(T parent, Model model) {
        super(parent, model);
    }

    @Override
    public void updateElement(ServerPlayer player, DisplayWrapper<?> display, Pose pose) {
        if (!display.name().endsWith(FIXED_SUFFIX)) {
            super.updateElement(player, display, pose);
            return;
        }
        // 상위 구현은 매번 몸 방향을 넣으므로, 방향만 빼고 같은 자세를 적용합니다.
        display.element().setYaw(0.0F);
        applyPose(player, pose == null ? display.getLastPose(player) : pose, display);
    }
}
