package kim.biryeong.semiontd.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.google.common.base.Ticker;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AvatarSkinsTest {
    @Test
    void missingProfileIsSharedAcrossVariantsAndCanRecover() {
        class Clock extends Ticker {
            long now;
            public long read() { return now; }
        }
        Clock clock = new Clock();
        AtomicInteger calls = new AtomicInteger();
        var skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var skins = new AvatarSkins(clock, name -> calls.incrementAndGet() == 1 ? Optional.empty() : Optional.of(skin));
        for (int i = 0; i < 512; i++) assertTrue(skins.load("first").isEmpty());
        assertEquals(1, calls.get());
        assertSame(skin, skins.load("second").orElseThrow());
        clock.now = Duration.ofSeconds(61).toNanos();
        assertSame(skin, skins.load("first").orElseThrow());
        assertEquals(3, calls.get());
    }
}
