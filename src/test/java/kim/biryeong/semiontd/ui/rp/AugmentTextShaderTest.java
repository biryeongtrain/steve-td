package kim.biryeong.semiontd.ui.rp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AugmentTextShaderTest {
    @Test
    void existingTextureSamplesDoNotTriggerBackdropProjection() {
        String input = "#ifdef IS_GUI\n#endif\nin vec4 Color;\nvoid main() {\n"
                + "vec4 col = round(textureLod(Sampler0, UV0, 0.0) * 255.0);\n"
                + "    gl_Position = mix(mix(worldPos, screenPos, bvec4(screenFx)), hudPos, bvec4(hud));\n}";
        String patched = AugmentTextShader.patch(input);
        assertNotNull(patched);
        assertTrue(patched.contains("vec4 col = round(textureLod(Sampler0, UV0, 0.0) * 255.0);"));
        assertTrue(patched.contains("semionAugmentShadow"));
        assertFalse(patched.contains("semionAugmentTile"));
        assertFalse(patched.contains("semionTextPosition.xy"));
    }

    @Test
    void onlyMarkedGuiShadowsAreClippedAndExistingTransformsArePreserved() {
        for (String position : new String[]{"ProjMat * ModelViewMat * vec4(Position, 1.0)",
                "mix(mix(worldPos, screenPos, bvec4(screenFx)), hudPos, bvec4(hud))"}) {
            String source = "#ifndef IS_GUI\n#endif\nin vec4 Color;\nvoid main() {\n    gl_Position = "
                    + position + ";\n    effectId = 2;\n}";
            String patched = AugmentTextShader.patch(source);
            assertNotNull(patched);
            assertTrue(patched.contains("semionTextPosition = " + position + ";"));
            assertTrue(patched.contains("#ifdef IS_GUI\n    bool semionAugmentShadow"));
            assertTrue(patched.contains("vec3(1.0, 3.0, 2.0)"));
            assertTrue(patched.contains("effectId = 2;"));
            assertEquals(1, patched.lines().filter(line -> line.contains("gl_Position =")).count());
            assertEquals(patched, AugmentTextShader.patch(patched));
        }
        assertNull(AugmentTextShader.patch(null));
        assertNull(AugmentTextShader.patch("// IS_GUI\nin vec4 Color;\nvoid main() { gl_Position = ownTransform(); }"));
    }
}
