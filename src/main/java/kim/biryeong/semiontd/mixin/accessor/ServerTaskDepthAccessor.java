package kim.biryeong.semiontd.mixin.accessor;

import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ReentrantBlockableEventLoop.class)
public interface ServerTaskDepthAccessor {
    @Accessor("reentrantCount")
    int semiontd$taskDepth();

    @Accessor("reentrantCount")
    void semiontd$taskDepth(int depth);
}
