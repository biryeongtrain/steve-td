package kim.biryeong.semiontd.entity.visual;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 물려받은 밀랍을 나타내는 불 켜진 양초. 넘겨준 자리에서 날아와 타워 머리 위에 머뭅니다. */
public final class CandleDisplay extends ElementHolder {
    public static final int FLIGHT_TICKS = 20;
    /** 머리 위에서 양초 밑동까지의 높이. */
    private static final double HEIGHT = 2.4;
    private static final double ARC = 1.6;
    private static final int STEP_TICKS = 2;
    private static final float CANDLE_SCALE = 1.7F;
    /** 양초 블록에서 심지 끝의 높이(블록 단위). */
    private static final float WICK = 0.44F * CANDLE_SCALE;

    private final SemionTowerEntity tower;
    private final Vec3 start;
    private final BlockDisplayElement candle = element(Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true));
    private final BlockDisplayElement flame = element(Blocks.SHROOMLIGHT);
    private final BlockDisplayElement core = element(Blocks.OCHRE_FROGLIGHT);
    private Vec3 offset;
    private int age;

    private CandleDisplay(SemionTowerEntity tower, Vec3 from) {
        this.tower = tower;
        this.start = from.subtract(tower.position());
        pose();
        addElement(candle);
        addElement(flame);
        addElement(core);
    }

    /** from은 양초가 출발하는 월드 좌표입니다. */
    public static CandleDisplay fly(SemionTowerEntity tower, Vec3 from) {
        CandleDisplay display = new CandleDisplay(tower, from);
        EntityAttachment.ofTicking(display, tower);
        return display;
    }

    /** 지금 양초가 있는 월드 좌표. 다음 타워로 넘어갈 때 여기서 출발합니다. */
    public Vec3 position() {
        return tower.position().add(offset);
    }

    public Vec3 offset() {
        return offset;
    }

    @Override
    protected void onTick() {
        age++;
        if (age % STEP_TICKS != 0) {
            return;
        }
        pose();
        if (tower.level() instanceof ServerLevel level && (age <= FLIGHT_TICKS || age % 20 == 0)) {
            Vec3 tip = position().add(0.0, WICK, 0.0);
            level.sendParticles(ParticleTypes.SMALL_FLAME, tip.x, tip.y, tip.z, 1, 0.03, 0.03, 0.03, 0.0);
            if (age <= FLIGHT_TICKS) {
                level.sendParticles(ParticleTypes.WAX_ON, tip.x, tip.y - 0.3, tip.z, 2, 0.08, 0.1, 0.08, 0.0);
            }
        }
    }

    private void pose() {
        double progress = Math.min(1.0, (double) age / FLIGHT_TICKS);
        double eased = progress * progress * (3.0 - 2.0 * progress);
        double hover = progress < 1.0 ? 0.0 : Math.sin((age - FLIGHT_TICKS) * 0.12) * 0.06;
        offset = start.lerp(new Vec3(0.0, HEIGHT, 0.0), eased)
                .add(0.0, Math.sin(Math.PI * progress) * ARC + hover, 0.0);
        float flicker = 1.0F + 0.14F * (float) Math.sin(age * 0.9);
        place(candle, CANDLE_SCALE, CANDLE_SCALE, 0.0F, 0.0F);
        place(flame, 0.15F, 0.22F * flicker, WICK, (float) (Math.PI / 4.0));
        place(core, 0.08F, 0.17F * flicker, WICK + 0.13F * flicker, (float) (Math.PI / 4.0));
    }

    private void place(BlockDisplayElement element, float width, float height, float lift, float yaw) {
        Quaternionf rotation = new Quaternionf().rotateY(yaw);
        Vector3f corner = rotation.transform(new Vector3f(-width / 2.0F, lift, -width / 2.0F));
        element.setLeftRotation(rotation);
        element.setScale(new Vector3f(width, height, width));
        element.setTranslation(corner.add((float) offset.x, (float) offset.y, (float) offset.z));
        element.startInterpolationIfDirty();
    }

    private static BlockDisplayElement element(Block block) {
        return element(block.defaultBlockState());
    }

    private static BlockDisplayElement element(BlockState state) {
        BlockDisplayElement element = new BlockDisplayElement(state);
        element.setBrightness(new Brightness(15, 15));
        element.setTeleportDuration(3);
        element.setInterpolationDuration(STEP_TICKS);
        return element;
    }
}
