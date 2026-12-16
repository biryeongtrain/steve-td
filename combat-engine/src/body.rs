//! Heartbeat-driven attacks. Each heart has an independent period and triggers the live
//! organs in placement order. Skin pulses and the extra beat do not recharge one another.
use crate::bridge::Input;
use std::collections::HashSet;

#[derive(Clone, Copy, Default, PartialEq, Debug)]
pub enum Role {
    #[default]
    Heart,
    Brain,
    Skin,
    Eye,
    Paired,
}

#[derive(Clone, Copy, Default, Debug)]
pub struct Profile {
    pub owner: u32,
    pub role: Role,
    pub radius: f64,
    pub ticks: u32,
    pub weaken: f64,
    pub vulnerable: f64,
    pub reduction: f64,
    pub direction: [f64; 2],
    pub align_nearest: bool,
    pub width: f64,
    pub extra: u32,
    pub magic: f64,
    pub slow: f64,
    pub cap: u32,
    pub per_reduction: u32,
    pub double_every: f64,
    pub heal: f64,
    pub threshold: f64,
    pub fast_beats: u32,
    pub fast_ratio: f64,
    pub loss_ratio: f64,
    pub trigger_cooldown: f64,
}

#[derive(Debug, Default)]
pub(crate) struct Organ {
    pub tower: usize,
    pub profile: Profile,
    pub paired: HashSet<usize>,
    pub normal: u32,
    pub fast: u32,
    pub adrenaline: bool,
    pub last_skin: Option<u64>,
    pub accumulated: f64,
    pub skin_until: u64,
    pub layers: u32,
    pub pulses: u64,
}

pub fn period(base: i32, stacks: i32, per: i32, fast: bool, ratio: f64) -> i32 {
    let interval = base.wrapping_sub(stacks / per.max(1)).max(1);
    if !fast {
        return interval;
    }
    let raw = f64::from(interval) * ratio;
    let rounded = raw.floor() + f64::from(raw - raw.floor() >= 0.5);
    (rounded as i64 as i32).max(1)
}

pub fn loss(previous: f64, amount: f64, threshold: f64) -> [f64; 4] {
    if threshold <= 0.0 || amount <= 0.0 {
        return [previous, 0.0, 0.0, 0.0];
    }
    let total = previous + amount;
    let test = total + 1.0e-9;
    if test < threshold {
        return [total, 0.0, 0.0, 0.0];
    }
    [
        (total - (test / threshold).floor() * threshold).max(0.0),
        1.0,
        0.0,
        0.0,
    ]
}

pub fn inside(dx: f64, dz: f64, dir: [f64; 2], range: f64, width: f64) -> bool {
    let projection = dx * dir[0] + dz * dir[1];
    if projection < 0.0 || projection > range {
        return false;
    }
    let perpendicular = (dx * dx + dz * dz - projection * projection).max(0.0);
    perpendicular <= width * width
}

// The same stable-order selection is used in the world and in simulated pulse scans.
pub(crate) fn targets(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let [mode, limit, ..] = input[0].args;
    if limit < 0.0 || limit.fract() != 0.0 || limit > i32::MAX as f64 {
        return None;
    }
    let count = input.len() - 1;
    match mode {
        0.0 | 1.0 => {
            if count == 0 {
                return Some(());
            }
            let mut best = 1;
            for i in 2..input.len() {
                let ord = input[i].args[0].total_cmp(&input[best].args[0]);
                if (mode == 0.0 && ord.is_gt()) || (mode == 1.0 && ord.is_lt()) {
                    best = i;
                }
            }
            output[0][0] = 1.0;
            output[1][0] = (best - 1) as f64;
        }
        2.0 => {
            let mut order: Vec<usize> = (0..count).collect();
            order.sort_by(|a, b| input[*a + 1].args[0].total_cmp(&input[*b + 1].args[0]));
            let n = count.min(limit as usize);
            output[0][0] = n as f64;
            for k in 0..n {
                output[k + 1][0] = order[k] as f64;
            }
        }
        _ => return None,
    }
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn body_boundaries() {
        assert_eq!(period(24, 14, 15, true, 0.5), 12);
        assert_eq!(period(24, 15, 15, true, 0.5), 12);
        assert_eq!(period(24, 30, 15, true, 0.5), 11);
        assert_eq!(loss(1.0, 44.0, 15.0), [0.0, 1.0, 0.0, 0.0]);
        assert_eq!(loss(0.0, 15.0 - 5.0e-10, 15.0), [0.0, 1.0, 0.0, 0.0]);
        assert!(inside(3.0, 1.0, [1.0, 0.0], 3.0, 1.0));
        assert!(!inside(-0.1, 0.0, [1.0, 0.0], 3.0, 1.0));
    }
}
