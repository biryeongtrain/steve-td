package kim.biryeong.semiontd.gametest;

import java.util.UUID;
import kim.biryeong.semiontd.entity.SemionEntityTypes;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.visual.SemionAnimationState;
import kim.biryeong.semiontd.entity.ysm.YsmTowers;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.pet.PetTowers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;

public final class YsmTowerGameTest {
    @GameTest
    public void unconfiguredTowerKeepsItsProxyAndCombatState(GameTestHelper context) {
        var pos = context.absolutePos(new BlockPos(1, 2, 1));
        var tower = new ProductionTower(PetTowers.BIRD_T1, UUID.randomUUID(), TeamId.RED, 1, GridPosition.from(pos));
        var entity = new SemionTowerEntity(SemionEntityTypes.TOWER, context.getLevel());
        entity.configure(tower, null);
        entity.setPos(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        YsmTowers.beforeSpawn(entity);
        if (!context.getLevel().addFreshEntity(entity)) {
            throw new AssertionError("Tower spawn failed");
        }
        double hp = tower.health();
        entity.playAnimation(SemionAnimationState.ATTACK);
        entity.playAnimation(SemionAnimationState.ATTACK);
        entity.playHealingAnimation();
        if (!entity.acceptsYsmModel() || entity.getPolymerEntityType(null) != EntityTypes.PARROT
                || entity.animationState() != SemionAnimationState.HEAL || entity.isInvisible()
                || tower.health() != hp || entity.runtimeTower() != tower) {
            throw new AssertionError("Render hooks must preserve the vanilla tower and combat state");
        }
        entity.discard();
        YsmTowers.remove(entity, true);
        context.succeed();
    }
}
