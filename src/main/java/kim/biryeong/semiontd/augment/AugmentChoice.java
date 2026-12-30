package kim.biryeong.semiontd.augment;

import java.util.UUID;

/** Logical tower IDs survive normal upgrades and entity reconstruction. */
public record AugmentChoice(UUID primaryTargetId, UUID secondaryTargetId, String mode) {
    public AugmentChoice {
        mode = mode == null ? "" : mode;
    }

    public static AugmentChoice none() {
        return new AugmentChoice(null, null, "");
    }

    /** Mirror slots are interchangeable, unlike the two distinct frontline roles. */
    AugmentChoice toggleMirror(UUID target) {
        if (target.equals(primaryTargetId)) return new AugmentChoice(secondaryTargetId, null, mode);
        if (target.equals(secondaryTargetId)) return new AugmentChoice(primaryTargetId, null, mode);
        if (primaryTargetId == null) return new AugmentChoice(target, secondaryTargetId, mode);
        if (secondaryTargetId == null) return new AugmentChoice(primaryTargetId, target, mode);
        return this;
    }
}
