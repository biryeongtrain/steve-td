package kim.biryeong.semiontd.entity.tower.vfx;

import kim.biryeong.semiontd.api.area.AreaVfxPalette;
import kim.biryeong.semiontd.api.area.AreaVfxParticle;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;

public enum BuilderPalette {
    VILLAGER(0xD9A441, 0xFFF1A8, "minecraft:wax_on", "minecraft:end_rod"),
    VILLAGER_ADV(0x39B56A, 0xF4D35E, "minecraft:happy_villager", "minecraft:wax_on"),
    ANIMAL_ADV(0xEB792C, 0xFFE680, "minecraft:crit", "minecraft:wax_on"),
    UNDEAD_ADV(0x45CE96, 0xEDFFE7, "minecraft:sculk_soul", "minecraft:end_rod"),
    QUEEN_ADV(0xD61B53, 0xFFB6CD, "minecraft:cherry_leaves", "minecraft:crit"),
    INSECT_ADV(0x86D449, 0x4AECD4, "minecraft:infested", "minecraft:happy_villager"),
    UNDEAD(0x50B7C1, 0xB2EBF2, "minecraft:soul_fire_flame", "minecraft:sculk_soul"),
    ANIMAL(0x7CB342, 0xF4E04D, "minecraft:composter", "minecraft:happy_villager"),
    WARLOCK(0x8E5BD9, 0xE04462, "minecraft:witch", "minecraft:dragon_breath"),
    LEGION(0x26C6DA, 0xB2F7EF, "minecraft:electric_spark", "minecraft:end_rod"),
    RESONANCE(0xEC6FA8, 0x65D6E8, "minecraft:cherry_leaves", "minecraft:electric_spark"),
    ILLAGER(0x78909C, 0xC3423F, "minecraft:ash", "minecraft:damage_indicator"),
    NETHER(0xF57C00, 0x8AAA45, "minecraft:flame", "minecraft:smoke"),
    END(0xB52CFF, 0x6F2DBD, "minecraft:portal", "minecraft:dragon_breath"),
    OCEAN(0x2196F3, 0x80DEEA, "minecraft:nautilus", "minecraft:splash"),
    ANCIENT_CITY(0x0B4F57, 0x63E6E2, "minecraft:sculk_soul", "minecraft:electric_spark"),
    ADVERSARY(0xF28C28, 0xFFD166, "minecraft:crit", "minecraft:wax_on"),
    FUTURE_AGENCY(0x2DE2E6, 0xFF4FD8, "minecraft:electric_spark", "minecraft:portal"),
    QUEEN(0xC62828, 0xFFD54F, "minecraft:damage_indicator", "minecraft:totem_of_undying"),
    ENGINEER(0xE53935, 0x39E7FF, "minecraft:damage_indicator", "minecraft:electric_spark"),
    MAGE(0x5E35B1, 0x4DD0E1, "minecraft:witch", "minecraft:electric_spark"),
    HERO_PARTY(0x3B82F6, 0xF4D35E, "minecraft:enchant", "minecraft:wax_on"),
    INSECT(0xAEEA00, 0x7E57C2, "minecraft:infested", "minecraft:witch"),
    PLANT(0x43A047, 0xF48FB1, "minecraft:spore_blossom_air", "minecraft:cherry_leaves"),
    ARMY(0x556B2F, 0xD4AF37, "minecraft:smoke", "minecraft:crit"),
    THUNDER(0x38BDF8, 0xFACC15, "minecraft:electric_spark", "minecraft:end_rod"),
    DEMON_LORD(0x7B1FA2, 0xFF1744, "minecraft:soul_fire_flame", "minecraft:damage_indicator"),
    GAMBLE(0xF9C74F, 0x9B5DE5, "minecraft:crit", "minecraft:witch"),
    DEVELOPER(0x22C55E, 0x2DD4BF, "minecraft:electric_spark", "minecraft:wax_on"),
    SUCCUBUS(0x6D28D9, 0xF0ABFC, "minecraft:witch", "minecraft:portal"),
    BODY(0xE53935, 0xF48FB1, "minecraft:damage_indicator", "minecraft:cherry_leaves"),
    FROST(0x79D7FF, 0xE8FBFF, "minecraft:snowflake", "minecraft:end_rod"),
    PET(0xF59E0B, 0xF472B6, "minecraft:heart", "minecraft:happy_villager"),
    AUGMENT(0x67E8F9, 0xC084FC, "minecraft:end_rod", "minecraft:electric_spark"),
    PIRATE(0xFFD700, 0xC0C0C0, "minecraft:wax_on", "minecraft:end_rod"),
    /** 빌더 빌더: 청사진 파랑과 흰 선. */
    BLUEPRINT(0x2F6FDE, 0xE8F1FF, "minecraft:enchant", "minecraft:end_rod"),
    /** 판타지 빌더: 여명의 금빛과 황혼의 보랏빛. */
    FANTASY(0xFFB35C, 0x7A5CFF, "minecraft:end_rod", "minecraft:witch"),
    DEFAULT(0xE0E0E0, 0xFFFFFF, "minecraft:end_rod", "minecraft:crit");

    private final DustParticleOptions rayParticle;
    private final DustParticleOptions accentParticle;
    private final String gcbRayParticle;
    private final String gcbAccentParticle;

    BuilderPalette(int rayColor, int accentColor, String gcbRayParticle, String gcbAccentParticle) {
        this.rayParticle = new DustParticleOptions(rayColor, 1.2F);
        this.accentParticle = new DustParticleOptions(accentColor, 0.95F);
        this.gcbRayParticle = gcbRayParticle;
        this.gcbAccentParticle = gcbAccentParticle;
    }

    public DustParticleOptions rayParticle() {
        return rayParticle;
    }

    public DustParticleOptions accentParticle() {
        return accentParticle;
    }

    public String gcbRayParticle() {
        return gcbRayParticle;
    }

    public String gcbAccentParticle() {
        return gcbAccentParticle;
    }

    public AreaVfxPalette areaPalette() {
        return new AreaVfxPalette(
                new AreaVfxParticle(rayParticle, particleId(gcbRayParticle)),
                new AreaVfxParticle(accentParticle, particleId(gcbAccentParticle))
        );
    }

    private static Identifier particleId(String id) {
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null) {
            throw new IllegalArgumentException("Invalid particle id: " + id);
        }
        return parsed;
    }
}
