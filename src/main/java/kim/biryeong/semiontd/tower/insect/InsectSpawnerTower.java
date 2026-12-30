package kim.biryeong.semiontd.tower.insect;

import java.util.List;
import java.util.UUID;
import kim.biryeong.semiontd.api.area.AreaVfxStyles;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.tower.vfx.TowerVfxService;
import kim.biryeong.semiontd.game.GridPosition;
import kim.biryeong.semiontd.game.PlayerLane;
import kim.biryeong.semiontd.game.TeamId;
import kim.biryeong.semiontd.tower.ProductionTower;
import kim.biryeong.semiontd.tower.TowerType;
import kim.biryeong.semiontd.tower.area.AreaEffectIds;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.damagesource.DamageSource;

public final class InsectSpawnerTower extends ProductionTower {
    private int radiusPulseTicks;
    private boolean waveActive;
    private boolean synchronizedHatchUsed;

    boolean synchronizedHatchUsed() {
        return synchronizedHatchUsed;
    }

    void consumeSynchronizedHatch() {
        synchronizedHatchUsed = true;
    }

    public InsectSpawnerTower(
            TowerType type,
            UUID ownerPlayer,
            TeamId teamId,
            int laneId,
            GridPosition originalPosition,
            GridPosition currentPosition
    ) {
        super(type, ownerPlayer, teamId, laneId, originalPosition, currentPosition);
    }

    @Override
    public double modifyIncomingDamage(SemionTowerEntity entity, DamageSource source, double damage) {
        return damage * (1 + InsectAugments.evolutionBonus(this, "incomingDamageBonus"));
    }

    @Override
    public double modifyIncomingDamageIgnoringReductions(SemionTowerEntity entity, DamageSource source, double damage) {
        return modifyIncomingDamage(entity, source, damage);
    }

    @Override
    public void onPlaced(PlayerLane lane) {
        super.onPlaced(lane);
        showReviveRadius(lane);
        radiusPulseTicks = InsectBalance.radiusVfxIntervalTicks(type());
    }

    @Override
    public void onWaveStarted(PlayerLane lane, int currentRound) {
        waveActive = true;
        synchronizedHatchUsed = false;
        showReviveRadius(lane);
        radiusPulseTicks = InsectBalance.radiusVfxIntervalTicks(type());
    }

    @Override
    public void resetForRound(PlayerLane lane) {
        waveActive = false;
        synchronizedHatchUsed = false;
        radiusPulseTicks = InsectBalance.radiusVfxIntervalTicks(type());
        super.resetForRound(lane);
    }

    @Override
    public void tick(PlayerLane lane) {
        super.tick(lane);
        if (health() <= 0.0 || !waveActive) {
            return;
        }
        if (--radiusPulseTicks <= 0) {
            showReviveRadius(lane);
            radiusPulseTicks = InsectBalance.radiusVfxIntervalTicks(type());
        }
    }

    @Override
    public List<String> runtimeDetailLines() {
        String radius = "<light_purple>부활 반경</light_purple> <white>"
                + oneDecimal(InsectBalance.spawnerRadius(type())) + "블록</white>";
        if (InsectBalance.advanced(type()) && augmentSnapshot().has(InsectAugments.SYNCHRONIZED_HATCH)) {
            return List.of(radius, "동시 부화 · " + (synchronizedHatchUsed ? "사용 완료" : "사용 가능"));
        }
        return List.of(radius);
    }

    public boolean showDebugRadiusVfx(PlayerLane lane) {
        return showReviveRadius(lane);
    }

    private boolean showReviveRadius(PlayerLane lane) {
        if (lane == null || lane.arenaWorld() == null) {
            return false;
        }
        return entityId().stream()
                .mapToObj(lane.arenaWorld()::getEntity)
                .filter(SemionTowerEntity.class::isInstance)
                .map(SemionTowerEntity.class::cast)
                .filter(SemionTowerEntity::isAlive)
                .findFirst()
                .map(entity -> {
                    TowerVfxService.showAreaEffect(
                            entity,
                            AreaEffectIds.tower(this, "revive_radius"),
                            AreaVfxStyles.BUFF,
                            new Vec3(position().x() + 0.5, position().y() + 1.08, position().z() + 0.5),
                            InsectBalance.spawnerRadius(type()),
                            List.of(),
                            0,
                            0,
                            0
                    );
                    return true;
                })
                .orElse(false);
    }
}
