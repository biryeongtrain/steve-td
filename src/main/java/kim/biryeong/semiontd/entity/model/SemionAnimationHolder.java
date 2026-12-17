package kim.biryeong.semiontd.entity.model;

import de.tomalbrc.bil.api.AnimatedEntity;
import de.tomalbrc.bil.core.holder.entity.living.LivingEntityHolder;
import de.tomalbrc.bil.core.model.Model;
import net.minecraft.world.entity.LivingEntity;

/** Keep animation time and attachment position current even with no packet recipients. */
public final class SemionAnimationHolder<T extends LivingEntity & AnimatedEntity> extends LivingEntityHolder<T> {
    public SemionAnimationHolder(T parent, Model model) {
        super(parent, model);
    }

    @Override
    protected boolean shouldSkipTick() {
        if (super.shouldSkipTick()) return true;
        if (!getWatchingPlayers().isEmpty()) return false;
        // BIL schedules a worker for every display and interaction element after these
        // two operations. Resume the normal path as soon as a viewer starts tracking.
        onTick();
        updatePosition();
        return true;
    }
}
