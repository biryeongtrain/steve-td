package kim.biryeong.semiontd.entity.ysm;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

record YsmSettings(Map<String, String> towers, int highLimit, int mediumLimit, int hideBeyondBlocks) {
    static final YsmSettings OFF = new YsmSettings(Map.of(), 0, 0, 0);

    YsmSettings {
        towers = Map.copyOf(towers);
        towers.forEach((id, model) -> {
            if (!id.matches("[a-z0-9_-]+") || !model.matches("[a-z0-9_-]+")) {
                throw new IllegalArgumentException("Invalid YSM tower or model ID");
            }
        });
        if (highLimit < 0 || highLimit > 16 || mediumLimit < 0 || mediumLimit > 32
                || hideBeyondBlocks != 0 && (hideBeyondBlocks < 52 || hideBeyondBlocks > 128)) {
            throw new IllegalArgumentException("Invalid YSM limits");
        }
    }

    static YsmSettings load(Path file) throws IOException {
        if (!Files.exists(file)) {
            return OFF;
        }
        try (var reader = Files.newBufferedReader(file)) {
            var raw = new Gson().fromJson(reader, Config.class);
            if (raw == null || !raw.enabled) {
                return OFF;
            }
            return new YsmSettings(raw.towers, raw.highLimit, raw.mediumLimit, raw.hideBeyondBlocks);
        }
    }

    private static final class Config {
        boolean enabled;
        Map<String, String> towers = Map.of();
        int highLimit = 8;
        int mediumLimit = 16;
        int hideBeyondBlocks;
    }
}
