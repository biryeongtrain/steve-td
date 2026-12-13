package kim.biryeong.semiontd.ui;

import com.google.common.base.Ticker;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import de.tomalbrc.avatarrenderer.impl.SkinLoader;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Function;

public final class AvatarSkins {
    public static final AvatarSkins SHARED = new AvatarSkins(Ticker.systemTicker(), SkinLoader::load);
    private final LoadingCache<String, Optional<BufferedImage>> recent;

    // avatar-renderer queues 256 offsets at two sizes on join. Share even a missing
    // result, otherwise every variant retries the same profile over HTTP.
    AvatarSkins(Ticker ticker, Function<String, Optional<BufferedImage>> loader) {
        recent = CacheBuilder.newBuilder().maximumSize(512).expireAfterWrite(Duration.ofMinutes(1))
                .ticker(ticker).build(CacheLoader.from(loader::apply));
    }

    public Optional<BufferedImage> load(String name) {
        return recent.getUnchecked(name);
    }
}
