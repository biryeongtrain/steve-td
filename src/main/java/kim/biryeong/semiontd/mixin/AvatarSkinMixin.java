package kim.biryeong.semiontd.mixin;

import de.tomalbrc.avatarrenderer.AvatarRendererMod;
import java.awt.image.BufferedImage;
import java.util.Optional;
import kim.biryeong.semiontd.ui.AvatarSkins;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AvatarRendererMod.class, remap = false)
abstract class AvatarSkinMixin {
    @Redirect(method = {"lambda$get$0", "lambda$computeNow$0"}, at = @At(value = "INVOKE",
            target = "Lde/tomalbrc/avatarrenderer/impl/SkinLoader;load(Ljava/lang/String;)Ljava/util/Optional;"), require = 0)
    private static Optional<BufferedImage> semionTd$loadOnce(String name) {
        return AvatarSkins.SHARED.load(name);
    }
}
