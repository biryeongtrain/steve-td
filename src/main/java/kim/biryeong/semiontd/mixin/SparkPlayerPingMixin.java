package kim.biryeong.semiontd.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "me.lucko.spark.minecraft.MinecraftPlayerPingProvider", remap = false)
abstract class SparkPlayerPingMixin {
    // spark 1.10.199 can poll before the dedicated server installs its PlayerList.
    @WrapOperation(method = "poll()Ljava/util/Map;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private List<ServerPlayer> semionTd$playersDuringStartup(PlayerList players, Operation<List<ServerPlayer>> original) {
        return players == null ? List.of() : original.call(players);
    }
}
