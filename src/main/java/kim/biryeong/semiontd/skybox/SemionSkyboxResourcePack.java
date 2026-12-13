package kim.biryeong.semiontd.skybox;

import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.polymer.resourcepack.api.ResourcePackBuilder;
import java.util.Objects;
import java.util.function.Supplier;
import kim.biryeong.semiontd.SemionTd;
import org.slf4j.Logger;

public final class SemionSkyboxResourcePack {
    private static final String VERTEX_SHADER_PATH =
            "assets/minecraft/shaders/core/item.vsh";
    private static final String FRAGMENT_SHADER_PATH =
            "assets/minecraft/shaders/core/item.fsh";
    // Near-white tint marks the six sky faces without sampling the atlas in the vertex stage.
    private static final int SKY_TINT = 0xFAFDFC;
    private static final String BASE_MODEL = """
            {
              "format_version": "1.21.6",
              "credit": "Semion TD skybox template",
              "textures": {
                "0": "minecraft:item/stick",
                "particle": "#0"
              },
              "elements": [
                {
                  "from": [16, 0, 0],
                  "to": [0, 16, 16],
                  "faces": {
                    "north": {"uv": [12, 8, 16, 16], "texture": "#0", "tintindex": 0},
                    "east": {"uv": [8, 8, 12, 16], "texture": "#0", "tintindex": 0},
                    "south": {"uv": [4, 8, 8, 16], "texture": "#0", "tintindex": 0},
                    "west": {"uv": [0, 8, 4, 16], "texture": "#0", "tintindex": 0},
                    "up": {"uv": [4, 0, 8, 8], "texture": "#0", "tintindex": 0},
                    "down": {"uv": [8, 8, 12, 0], "texture": "#0", "tintindex": 0}
                  }
                }
              ]
            }
            """;

    private SemionSkyboxResourcePack() {
    }

    public static void register(SemionSkyboxLibrary library, Logger logger) {
        register(() -> library, logger);
    }

    public static void register(Supplier<SemionSkyboxLibrary> librarySupplier, Logger logger) {
        Objects.requireNonNull(librarySupplier, "librarySupplier");
        PolymerResourcePackUtils.RESOURCE_PACK_AFTER_INITIAL_CREATION_EVENT.register(builder ->
                addToResourcePack(librarySupplier.get(), builder, logger));
    }

    public static void addToResourcePack(SemionSkyboxLibrary library, ResourcePackBuilder builder, Logger logger) {
        if (library.isEmpty()) {
            return;
        }
        String vertex = patchVertexShader(builder.getStringDataOrSource(VERTEX_SHADER_PATH));
        String fragment = patchFragmentShader(builder.getStringDataOrSource(FRAGMENT_SHADER_PATH));
        if (vertex != null && fragment != null) {
            builder.addStringData(VERTEX_SHADER_PATH, vertex);
            builder.addStringData(FRAGMENT_SHADER_PATH, fragment);
        } else {
            logger.warn("Cannot patch item shaders for skyboxes. Keeping both original shaders.");
        }
        builder.addStringData("assets/" + SemionTd.MOD_ID + "/models/item/skybox_base.json", BASE_MODEL);

        for (SemionSkybox skybox : library.skyboxes()) {
            String id = skybox.id();
            String textureId = SemionTd.MOD_ID + ":item/skybox/" + id;
            String modelId = SemionTd.MOD_ID + ":item/skybox/" + id;
            builder.addData(
                    "assets/" + SemionTd.MOD_ID + "/textures/item/skybox/" + id + ".png",
                    skybox.textureData()
            );
            builder.addStringData(
                    "assets/" + SemionTd.MOD_ID + "/models/item/skybox/" + id + ".json",
                    "{\n  \"parent\": \"" + SemionTd.MOD_ID + ":item/skybox_base\",\n"
                            + "  \"textures\": {\"0\": \"" + textureId + "\"}\n}\n"
            );
            builder.addStringData(
                    "assets/" + SemionTd.MOD_ID + "/items/skybox/" + id + ".json",
                    "{\n  \"model\": {\"type\": \"minecraft:model\", \"model\": \"" + modelId + "\", "
                            + "\"tints\": [{\"type\": \"minecraft:constant\", \"value\": " + SKY_TINT + "}]}\n}\n"
            );
        }
        logger.info("Added {} Semion TD skybox(es) to the generated resource pack.", library.skyboxes().size());
    }

    static String patchVertexShader(String source) {
        String main = "void main() {";
        String transform = "ProjMat * ModelViewMat * vec4(Position, 1.0)";
        if (source == null || !source.contains(main)) return null;
        if (source.contains("semionSkyCorner")) return source;
        if (!source.contains(transform) || source.contains("semionOriginalColor")) return null;

        // The server follows the eyes at tick rate. Reconstruct each camera-relative corner
        // every frame, retaining camera rotation and projection but no display translation.
        String setup = """
                layout(location = 8) out vec4 semionOriginalColor;
                void main() {
                    vec3 semionTint = vec3(%d, %d, %d) / 255.0;
                    float semionRadius = %s;
                    bool semionSky = all(lessThan(abs(Color.rgb - semionTint), vec3(0.5 / 255.0)))
                        && all(lessThan(abs(abs(Position) - vec3(semionRadius)), vec3(semionRadius * 0.5)));
                    vec3 semionSkyCorner = sign(Position) * semionRadius;
                    semionOriginalColor = mix(Color, vec4(1.0), bvec4(semionSky));
                """.formatted(SKY_TINT >> 16, (SKY_TINT >> 8) & 255, SKY_TINT & 255,
                        SemionSkyboxService.SKYBOX_SCALE / 2.0F);
        return source.replace(main, setup).replace(transform,
                "ProjMat * mix(ModelViewMat * vec4(Position, 1.0), vec4(mat3(ModelViewMat) * semionSkyCorner, 1.0), bvec4(semionSky))");
    }

    static String patchFragmentShader(String source) {
        String main = "void main() {";
        String sample = "vec4 color = texture(Sampler0, texCoord0);";
        String output = "fragColor = calculateFinalColor(color);";
        if (source == null || !source.contains(main) || !source.contains(sample) || !source.contains(output)) {
            return null;
        }
        if (source.contains("semionOriginalColor")) {
            return source;
        }
        // Preserve the stock alpha-only pass and premultiplication for OIT accumulation.
        return source.replace(main, "layout(location = 8) in vec4 semionOriginalColor;\n" + main)
                .replace(sample, sample + "\n    vec4 semionTexture = color;")
                .replace(output, """
                        if (abs(semionTexture.a - (252.0 / 255.0)) < (0.5 / 255.0)) {
                            fragColor = semionTexture * semionOriginalColor * ColorModulator;
                            #ifdef OIT_ACCUMULATE
                            fragColor = sampleColorForAccumulation(fragColor);
                            #endif
                        } else {
                            fragColor = calculateFinalColor(color);
                        }""");
    }
}
