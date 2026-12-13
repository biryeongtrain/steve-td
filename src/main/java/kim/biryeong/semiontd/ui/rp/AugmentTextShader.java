package kim.biryeong.semiontd.ui.rp;

import eu.pb4.polymer.resourcepack.api.ResourcePackBuilder;
import kim.biryeong.semiontd.SemionTd;
import net.minecraft.network.chat.Component;

/** Mark only native shadows belonging to our dialogs. Glyph images already skip the shadow pass. */
public final class AugmentTextShader {
    private static final String PATH = "assets/minecraft/shaders/core/text.vsh";
    private static final int SHADOW = 0xFF010302;
    private static final String DISPLAY_HUD = "mix(mix(worldPos, screenPos, bvec4(screenFx)), hudPos, bvec4(hud))";
    private static final String VANILLA = "ProjMat * ModelViewMat * vec4(Position, 1.0)";
    private static volatile boolean installed;

    private AugmentTextShader() {}

    static void install(ResourcePackBuilder builder) {
        installed = false;
        String patched = patch(builder.getStringDataOrSource(PATH));
        if (patched == null) {
            SemionTd.LOGGER.warn("Unrecognized text shader, disabling augment shadows in text styles only");
            return;
        }
        builder.addStringData(PATH, patched);
        installed = true;
    }

    static String patch(String source) {
        if (source == null || source.contains("semionAugmentShadow")) return source;
        if (!source.contains("in vec4 Color;") || !source.contains("IS_GUI")) return null;
        // Keep the existing branchless DisplayHud/ShaderFX position calculation and single output write.
        for (String position : new String[]{DISPLAY_HUD, VANILLA}) {
            String original = "gl_Position = " + position + ";";
            if (source.contains("    " + original)) {
                return source.replace("    " + original, """
                        vec4 semionTextPosition = %s;
                    #ifdef IS_GUI
                        bool semionAugmentShadow = all(equal(round(Color.rgb * 255.0), vec3(%d.0, %d.0, %d.0)));
                        semionTextPosition = mix(semionTextPosition, vec4(2.0, 2.0, 2.0, 1.0), bvec4(semionAugmentShadow));
                    #endif
                        gl_Position = semionTextPosition;""".formatted(position,
                        (SHADOW >> 16) & 255, (SHADOW >> 8) & 255, SHADOW & 255));
            }
        }
        return null;
    }

    public static Component text(Component component) {
        return component.copy().withStyle(style -> style.withShadowColor(installed ? SHADOW : 0));
    }
}
