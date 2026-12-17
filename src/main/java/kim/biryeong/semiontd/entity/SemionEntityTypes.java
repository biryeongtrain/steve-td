package kim.biryeong.semiontd.entity;

import eu.pb4.polymer.core.api.entity.PolymerEntityUtils;
import kim.biryeong.semiontd.SemionTd;
import kim.biryeong.semiontd.entity.boss.SemionBossEntity;
import kim.biryeong.semiontd.entity.tower.SemionTowerEntity;
import kim.biryeong.semiontd.entity.monster.SemionMonsterEntity;
import kim.biryeong.semiontd.mixin.accessor.RangedAttributeAccessor;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class SemionEntityTypes {
    public static final String RUNTIME_NO_SAVE_TAG = "semiontd.runtime_no_save";
    public static final EntityType<SemionMonsterEntity> MONSTER = register(
            "monster",
            EntityType.Builder.of(SemionMonsterEntity::new, MobCategory.MONSTER)
                    .noSave()
                    // Authoritative position paths still update every two ticks. Explicit
                    // impulses keep needsSync; periodic velocity deltas duplicate walking.
                    .dontTrackDeltas()
                    .sized(0.6F, 1.95F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
    );
    public static final EntityType<SemionBossEntity> BOSS = register(
            "boss",
            EntityType.Builder.of(SemionBossEntity::new, MobCategory.MONSTER)
                    .noSave()
                    .sized(1.4F, 2.9F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
    );
    public static final EntityType<SemionTowerEntity> TOWER = register(
            "tower",
            EntityType.Builder.of(SemionTowerEntity::new, MobCategory.MISC)
                    .noSave()
                    .sized(0.8F, 1.8F)
                    .clientTrackingRange(8)
                    .updateInterval(3)
    );

    private SemionEntityTypes() {
    }

    public static void register() {
        ((RangedAttributeAccessor) Attributes.MAX_HEALTH.value()).semiontd$setMaxValue(Float.MAX_VALUE);
        PolymerEntityUtils.registerType(MONSTER);
        PolymerEntityUtils.registerType(BOSS);
        PolymerEntityUtils.registerType(TOWER);
        FabricDefaultAttributeRegistry.register(
                MONSTER,
                PathfinderMob.createMobAttributes()
                        .add(Attributes.MAX_HEALTH, 20.0)
                        .add(Attributes.ATTACK_DAMAGE, 3)
                        .add(Attributes.FOLLOW_RANGE, 3.5)
                        .add(Attributes.MOVEMENT_SPEED, 0.28)
                        .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
        );
        FabricDefaultAttributeRegistry.register(
                BOSS,
                PathfinderMob.createMobAttributes()
                        .add(Attributes.MAX_HEALTH, 1000.0)
                        .add(Attributes.ATTACK_DAMAGE, 18)
                        .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
        );
        FabricDefaultAttributeRegistry.register(
                TOWER,
                PathfinderMob.createMobAttributes()
                        .add(Attributes.MAX_HEALTH, 50.0)
                        .add(Attributes.ATTACK_DAMAGE, 8)
                        .add(Attributes.FOLLOW_RANGE, 8.0)
                        .add(Attributes.MOVEMENT_SPEED, 0.0)
                        .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
        );
    }

    private static <T extends net.minecraft.world.entity.Entity> EntityType<T> register(
            String path,
            EntityType.Builder<T> builder
    ) {
        Identifier id = Identifier.fromNamespaceAndPath(SemionTd.MOD_ID, path);
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }
}
