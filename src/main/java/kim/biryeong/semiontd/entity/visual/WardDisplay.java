package kim.biryeong.semiontd.entity.visual;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.EntityAttachment;
import eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement;
import java.util.ArrayList;
import java.util.List;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import net.minecraft.util.Brightness;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 타워 둘레를 도는 수정판. 판의 수가 곧 남은 보호막 중첩입니다. */
public final class WardDisplay extends ElementHolder {
    private static final int UPDATE_TICKS = 10;
    private static final float TURN_PER_UPDATE = (float) Math.toRadians(20.0);
    private static final float RADIUS = 1.05F;
    private static final float HEIGHT = 0.75F;
    private static final Vector3f PLATE = new Vector3f(0.3F, 0.3F, 0.07F);

    private final List<BlockDisplayElement> plates = new ArrayList<>();
    private int age;
    private float turn;

    private WardDisplay() {
    }

    public static WardDisplay attach(SemionTowerEntity tower) {
        WardDisplay display = new WardDisplay();
        EntityAttachment.ofTicking(display, tower);
        return display;
    }

    public int plates() {
        return plates.size();
    }

    public void setPlates(int count) {
        if (count == plates.size()) {
            return;
        }
        while (plates.size() > count) {
            removeElement(plates.removeLast());
        }
        while (plates.size() < count) {
            BlockDisplayElement plate = new BlockDisplayElement(Blocks.AMETHYST_BLOCK.defaultBlockState());
            plate.setScale(PLATE);
            plate.setBrightness(new Brightness(15, 15));
            plate.setTeleportDuration(3);
            plate.setInterpolationDuration(UPDATE_TICKS);
            plates.add(plate);
            pose();
            addElement(plate);
        }
        pose();
    }

    @Override
    protected void onTick() {
        if (++age % UPDATE_TICKS == 0) {
            turn += TURN_PER_UPDATE;
            pose();
        }
    }

    private void pose() {
        for (int i = 0; i < plates.size(); i++) {
            // 마름모꼴로 세워 바깥을 보게 두고, 남은 수만큼 고르게 벌립니다.
            Quaternionf rotation = new Quaternionf()
                    .rotateY(turn + (float) (Math.PI * 2.0 * i / plates.size()))
                    .rotateZ((float) (Math.PI / 4.0));
            Vector3f corner = new Vector3f(-PLATE.x / 2.0F, -PLATE.y / 2.0F, RADIUS - PLATE.z / 2.0F);
            BlockDisplayElement plate = plates.get(i);
            plate.setLeftRotation(rotation);
            plate.setTranslation(rotation.transform(corner).add(0.0F, HEIGHT, 0.0F));
            plate.startInterpolationIfDirty();
        }
    }
}
