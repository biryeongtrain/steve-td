package kim.biryeong.semiontd.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import kim.biryeong.semiontd.combat.CombatRuntime;
import kim.biryeong.semiontd.entity.monster.LaneSpatialIndex;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Entity.class)
abstract class MonsterCollisionMixin {
    // A crowd of ordinary mobs can push one another, but they don't have solid collision
    // shapes. Leave block shapes, step-up, world borders and LivingEntity.pushEntities intact.
    @WrapOperation(method = "collide", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> semiontd$solidObstacles(Level world, Entity mover, AABB swept,
                                                     Operation<List<VoxelShape>> original) {
        if (mover instanceof SemionMonsterEntity mob) {
            var index = LaneSpatialIndex.forMonster(mob);
            if (index != null && !index.mayCollide(mob, swept)) {
                if (CombatRuntime.verifyingDirect()) {
                    var shapes = original.call(world, mover, swept);
                    if (!shapes.isEmpty()) CombatRuntime.reject("missed solid obstacle for " + mover.getId());
                    return shapes;
                }
                return List.of();
            }
        }
        return original.call(world, mover, swept);
    }
}
