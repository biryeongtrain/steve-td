//! Pressure rules shared by the server adapter and isolated battles.
use crate::bridge::Input;

pub fn add(
    stacks: i32,
    remaining: i32,
    damage: f64,
    amount: i32,
    limit: i32,
    duration: i32,
    source: f64,
) -> [f64; 4] {
    let stronger = source > damage;
    [
        f64::from(stacks.wrapping_add(amount).min(limit.max(1))),
        f64::from(remaining.max(duration)),
        if stronger { source } else { damage },
        f64::from(stronger),
    ]
}

pub fn gain(base: i32, multiplier: f64, inside: bool) -> i32 {
    if inside {
        base.max((f64::from(base) * multiplier).round() as i64 as i32)
    } else {
        base
    }
}

pub fn transfer(stacks: i32, ratio: f64) -> i32 {
    (f64::from(stacks) * ratio).floor() as i32
}

pub fn burst(damage: f64, stacks: i32, ratio: f64, bonus: f64, cap: f64) -> f64 {
    if damage <= 0.0 || stacks <= 0 {
        return 0.0;
    }
    damage * (f64::from(stacks) * (ratio + bonus.max(0.0))).min(cap)
}

pub fn share(value: f64, cap: f64, overlap: i32) -> f64 {
    value.min(cap / f64::from(overlap.max(1)))
}

pub fn chain(depth: i32, limit: i32, unique: i32, max: i32, visited: bool) -> bool {
    depth < limit && unique < max && !visited
}

#[derive(Clone, Copy, Default, PartialEq, Debug)]
pub enum Role {
    #[default]
    Turtle,
    Dolphin,
    Axolotl,
    Conduit,
}

#[derive(Clone, Copy, Default, Debug)]
pub struct Profile {
    pub role: Role,
    pub turtle: Turtle,
    pub final_anchor: Option<f64>,
    pub max_zones: usize,
    pub spacing: f64,
    pub scan: u32,
    pub slow: f64,
    pub max_slow: f64,
    pub max_armor: f64,
    pub duration: u32,
    pub limit: i32,
    pub per_hit: i32,
    pub multiplier: f64,
    pub ratio: f64,
    pub ratio_bonus: f64,
    pub cap: f64,
    pub radius: f64,
    pub max_depth: i32,
    pub support_radius: f64,
    pub support_interval: u32,
    pub heal: f64,
    pub speed: f64,
    pub stack_bonus: f64,
    pub limit_bonus: f64,
    pub spread_radius: f64,
    pub spread_count: usize,
    pub spread_stacks: i32,
    pub transfer: f64,
    pub transfer_count: usize,
    pub transfer_radius: f64,
    pub max_unique: i32,
    pub death_targets: usize,
    pub pull_interval: u32,
    pub pull_distance: f64,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Turtle {
    pub progress: f64,
    pub capacity: usize,
    pub radius: f64,
    pub reduction: f64,
}

#[derive(Debug, PartialEq)]
pub struct Placement {
    pub owner: usize,
    pub progress: f64,
    pub radius: f64,
    pub reduction: f64,
}

// The rearmost turtle gets the first slots. The remaining entries retain their
// placement order, and the start of the lane is never a valid zone centre.
pub fn wall(
    turtles: &[Turtle],
    max: usize,
    step: f64,
    final_anchor: Option<f64>,
) -> Vec<Placement> {
    let mut result = Vec::new();
    if turtles.is_empty() || max == 0 {
        return result;
    }
    let mut best = 0;
    let mut radius = 0.0_f64;
    let mut reduction = 0.0_f64;
    for (idx, turtle) in turtles.iter().enumerate() {
        if final_anchor.is_none() && turtle.progress > turtles[best].progress {
            best = idx;
        }
        radius = radius.max(turtle.radius);
        reduction = reduction.max(turtle.reduction);
    }
    if radius <= 0.0 {
        radius = 2.5;
    }
    if reduction <= 0.0 {
        reduction = 0.05;
    }
    let start = final_anchor.unwrap_or(turtles[best].progress);
    for idx in std::iter::once(best).chain((0..turtles.len()).filter(|&idx| idx != best)) {
        for _ in 0..turtles[idx].capacity {
            let progress = start - step * result.len() as f64;
            if result.len() >= max || progress <= 0.0 {
                return result;
            }
            result.push(Placement {
                owner: idx,
                progress,
                radius,
                reduction,
            });
        }
    }
    result
}

pub(crate) fn evaluate(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let [size, max, step, anchor, ..] = input[0].args;
    let count = size as usize;
    if count == 0
        || count >= input.len()
        || size != count as f64
        || max < 0.0
        || max.fract() != 0.0
        || max as usize >= output.len()
        || step < 0.0
    {
        return None;
    }
    let mut rows = Vec::with_capacity(count);
    for item in &input[1..=count] {
        let [progress, capacity, radius, reduction, ..] = item.args;
        if capacity < 0.0 || capacity.fract() != 0.0 {
            return None;
        }
        rows.push(Turtle {
            progress,
            capacity: capacity as usize,
            radius,
            reduction,
        });
    }
    let plan = wall(&rows, max as usize, step, (anchor >= 0.0).then_some(anchor));
    output[0][0] = plan.len() as f64;
    for (p, out) in plan.iter().zip(&mut output[1..]) {
        *out = [p.owner as f64, p.progress, p.radius, p.reduction];
    }
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stronger_carrier_takes_over_without_shortening_refresh() {
        assert_eq!(add(4, 32, 6.0, 9, 10, 17, 13.0), [10.0, 32.0, 13.0, 1.0]);
        assert_eq!(add(4, 32, 6.0, 1, 10, 45, 6.0), [5.0, 45.0, 6.0, 0.0]);
        assert_eq!(burst(13.0, 10, 0.16, 0.12, 2.0), 26.0);
        assert_eq!(share(0.3, 0.45, 2), 0.225);
        assert!(!chain(3, 3, 1, 10, false));
        assert!(!chain(0, 3, 1, 10, true));
    }
    #[test]
    fn wall_starts_at_rearmost_then_uses_encounter_order_and_drops_spawn() {
        let a = Turtle {
            progress: 0.25,
            capacity: 2,
            radius: 3.0,
            reduction: 0.2,
        };
        let b = Turtle {
            progress: 0.75,
            capacity: 1,
            radius: 4.0,
            reduction: 0.1,
        };
        let layout = wall(&[a, b], 6, 0.25, None);
        assert_eq!(layout.len(), 3);
        assert_eq!(
            layout[0],
            Placement {
                owner: 1,
                progress: 0.75,
                radius: 4.0,
                reduction: 0.2
            }
        );
        assert_eq!(layout[1].owner, 0);
        let final_wall = wall(&[a, b], 6, 0.25, Some(0.5));
        assert_eq!(final_wall.len(), 2);
        assert_eq!(final_wall[0].owner, 0);
    }
}
