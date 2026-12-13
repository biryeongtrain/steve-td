package kim.biryeong.semiontd;

import static org.junit.jupiter.api.Assertions.assertEquals;

import kim.biryeong.semiontd.mixin.accessor.ServerTaskDepthAccessor;
import org.junit.jupiter.api.Test;

class ServerShutdownTest {
    @Test
    void staleDepthIsResetAfterTickLoopExits() {
        class Loop implements ServerTaskDepthAccessor {
            int depth;
            public int semiontd$taskDepth() { return depth; }
            public void semiontd$taskDepth(int depth) { this.depth = depth; }
        }
        Loop loop = new Loop();
        for (int depth : new int[]{-7, 0, 1, 38}) {
            loop.depth = depth;
            ServerShutdown.restoreTaskDepth(loop);
            assertEquals(0, loop.depth);
        }
    }
}
