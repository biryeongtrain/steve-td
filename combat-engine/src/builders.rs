//! Shared hero-free builder calculations. All configurable coefficients come from the host.
pub fn stack_damage(base: f64, stacks: f64, per_stack: f64, flat: f64) -> f64 {
    base + stacks * per_stack + flat
}

pub fn pack_interval(base: i32, stacks: f64, per_stack: f64, full_bonus: i32) -> i32 {
    let raw = stacks * per_stack;
    let rounded = raw.floor() + if raw - raw.floor() >= 0.5 { 1.0 } else { 0.0 };
    base.wrapping_sub(rounded as i64 as i32)
        .wrapping_sub(full_bonus)
}

pub fn pack_mitigation(damage: f64, leader: f64, full: f64) -> f64 {
    damage * (1.0 - (leader + full).clamp(0.0, 0.95))
}

pub fn execute_threshold(initial: f64, stacks: f64, per_stack: f64, limit: f64) -> f64 {
    (initial + stacks.max(0.0) * per_stack).min(limit)
}

pub fn boost_until(now: u64, expires: u64, base: f64, boost: f64) -> f64 {
    if now < expires { base + boost } else { base }
}

/// Post-mitigation HP and shield. Server handles telemetry, phase and death hooks once.
pub fn lord_hit(health: f64, shield: f64, amount: f64, armor: f64, augment: f64) -> [f64; 4] {
    let reduced = amount * (1.0 - armor) * (1.0 - augment);
    let absorbed = if shield > 0.0 {
        shield.min(reduced)
    } else {
        0.0
    };
    let remaining = reduced - absorbed;
    [
        if remaining > 0.0 {
            (health - remaining).max(0.0)
        } else {
            health
        },
        shield - absorbed,
        remaining,
        0.0,
    ]
}

/// Expiry is refreshed on equal strength. A weaker shield cannot extend it.
pub fn barrier(old: f64, expiry: f64, amount: f64, new_expiry: f64) -> [f64; 4] {
    if amount >= old {
        [amount, new_expiry, 0.0, 0.0]
    } else {
        [old, expiry, 0.0, 0.0]
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn equal_recast_and_full_absorb_do_not_damage_hp() {
        assert_eq!(barrier(25.0, 10.0, 20.0, 50.0), [25.0, 10.0, 0.0, 0.0]);
        assert_eq!(barrier(25.0, 10.0, 25.0, 11.0), [25.0, 11.0, 0.0, 0.0]);
        assert_eq!(
            lord_hit(100.0, 25.0, 50.0, 0.5, 0.5),
            [100.0, 12.5, 0.0, 0.0]
        );
        assert_eq!(
            lord_hit(100.0, 25.0, 250.0, 0.5, 0.0),
            [0.0, 0.0, 100.0, 0.0]
        );
    }

    #[test]
    fn pack_interval_rounds_and_pig_keeps_minimum_incoming() {
        assert_eq!(pack_interval(20, 2.0, 1.25, 3), 14);
        assert_eq!(pack_interval(20, 1.0, 1.25, 0), 19);
        assert_eq!(pack_mitigation(100.0, 0.5, 0.6), 100.0 * (1.0 - 0.95));
        assert_eq!(boost_until(99, 100, 2.0, 1.0), 3.0);
        assert_eq!(boost_until(100, 100, 2.0, 1.0), 2.0);
    }
}
