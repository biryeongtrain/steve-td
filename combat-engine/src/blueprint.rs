//! User-designed towers. The host supplies live module levels, target category
//! (boss takes priority over tank), and one draw from the entity's RNG.
use crate::traits::java_round;

pub fn hit(mut damage: f64, execute: [f64; 4], slayer: [f64; 3], crit: [f64; 3]) -> f64 {
    let [health, maximum, threshold, bonus] = execute;
    if maximum > 0.0 && health / maximum <= threshold {
        damage *= 1.0 + bonus;
    }
    let [kind, bonus, tank_ratio] = slayer;
    if kind == 1.0 {
        damage *= 1.0 + bonus;
    } else if kind == 2.0 {
        damage *= 1.0 + bonus * tank_ratio;
    }
    let [roll, chance, multiplier] = crit;
    if roll < chance {
        damage *= multiplier;
    }
    damage
}

pub fn focus(damage: f64, stacks: f64, per_stack: f64) -> f64 {
    damage * (1.0 + stacks * per_stack)
}

pub fn frenzy(base: f64, stacks: f64, per_stack: f64) -> i32 {
    (java_round(base / (1.0 + stacks * per_stack)) as i32).max(1)
}

pub fn guard(damage: f64, armor: f64, taunt: f64) -> f64 {
    damage * (1.0 - armor).max(0.0) * (1.0 - taunt).max(0.0)
}

pub fn poison(dealt: f64, ratio: f64, duration: i32, interval: i32) -> f64 {
    let ticks = (duration / interval.max(1)).max(1);
    dealt * ratio / f64::from(ticks)
}

pub fn push(progress: f64, distance: f64, path_length: f64) -> f64 {
    (progress - distance / path_length).max(0.0)
}

pub fn prefer(level: f64, distance: f64, best_level: f64, best_distance: f64) -> bool {
    level > best_level || (level == best_level && distance < best_distance)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn execute_is_inclusive_crit_is_strict_and_slayers_never_stack() {
        let execute = [1.0, 4.0, 0.25, 0.5];
        let crit = [0.125, 0.125, 2.0];
        assert_eq!(hit(40.0, execute, [1.0, 0.5, 0.25], crit), 90.0);
        assert_eq!(hit(40.0, execute, [2.0, 0.5, 0.25], crit), 67.5);
        assert_eq!(
            hit(40.0, [1.0, 0.0, 1.0, 1.0], [0.0; 3], [0.0, 0.1, 2.0]),
            80.0
        );
    }

    #[test]
    fn round_and_apply_reductions_in_module_order() {
        assert_eq!(focus(8.0, 3.0, 0.5), 20.0);
        assert_eq!(frenzy(9.0, 2.0, 0.5), 5);
        assert_eq!(frenzy(1.0, 10.0, 1.0), 1);
        assert_eq!(guard(50.0, 0.5, 0.5), 12.5);
        assert_eq!(guard(50.0, 2.0, 1.5), 0.0);
        assert_eq!(poison(60.0, 0.5, 39, 10), 10.0);
        assert_eq!(poison(60.0, 0.5, 9, 10), 30.0);
        assert_eq!(push(0.125, 5.0, 20.0), 0.0);
    }

    #[test]
    fn fusion_prefers_level_then_distance_then_lane_order() {
        assert!(prefer(3.0, 5.0, 2.0, 1.0));
        assert!(prefer(2.0, 4.0, 2.0, 5.0));
        assert!(!prefer(2.0, 5.0, 2.0, 5.0));
        assert!(!prefer(1.0, 0.0, 2.0, 4.0));
    }
}
