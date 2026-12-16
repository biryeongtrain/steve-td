//! Neutral, augment-gated towers. Preparation and growth are independent of world entities.
use crate::spatial::Position;
pub const WALL: u8 = 1;
pub const RELAY: u8 = 2;
pub const BARRIER: u8 = 3;
pub const HUNTER: u8 = 4;
pub const BELL: u8 = 5;
pub const POST: u8 = 6;
pub const WORKSHOP: u8 = 7;
pub const COCOON: u8 = 8;
pub const FACTORY: u8 = 9;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub kind: u8,
    pub player: u32,
    pub round: u32,
    pub growth: [f64; 3],
    pub check: u32,
    pub limit: u32,
    pub interval: u32,
    pub amount: f64,
    pub ratio: f64,
    pub radius: f64,
    pub threshold: f64,
    pub hits: u32,
    pub needed: u32,
    pub successes: u32,
    pub hatched: bool,
    pub hatch_hp: f64,
    pub hatch_range: f64,
    pub cost: u32,
    pub paid: u64,
    pub points: [Position; 3],
    pub enabled: u8,
    pub previous_tier: u32,
    pub initial_hp: f64,
}

#[derive(Default, Clone, Copy, Debug, PartialEq)]
pub struct State {
    pub tier: u32,
    pub hatched: bool,
    pub successes: u32,
    pub charges: u32,
    pub idle: u32,
    pub discharged: u32,
    pub shells: u32,
    pub fired: u32,
    pub special: f64,
    pub explosions: u32,
    pub attempts: u32,
    pub healed: u32,
    pub absorbed: f64,
    pub linked: u32,
    pub generated: u32,
    pub triggered: u32,
    pub attacks: [u32; 2],
    pub ready: [bool; 2],
    pub cooldown: u32,
}

pub fn tier(round: u32) -> u32 {
    if round >= 25 {
        3
    } else if round >= 15 {
        2
    } else {
        1
    }
}
pub fn growth(tier: u32, rate: f64) -> f64 {
    1. + f64::from(tier.saturating_sub(1)) * rate
}
pub fn cap(amount: f64, maximum: f64) -> f64 {
    amount.min(maximum)
}
pub fn redirected(damage: f64, ratio: f64) -> f64 {
    damage * ratio.clamp(0., 1.)
}
pub fn rescue(limit: f64, max: f64, ratio: f64) -> f64 {
    limit.min(max * ratio)
}
pub fn attack(base: f64, bonus: f64, ratio: f64) -> f64 {
    base + bonus * ratio
}
pub fn range(sq: f64, minimum: f64, maximum: f64) -> bool {
    sq.is_finite() && sq >= minimum * minimum && sq <= maximum * maximum
}
pub fn shells(paid: u64, cost: u32, maximum: u32) -> u32 {
    (paid / u64::from(cost.max(1))).min(u64::from(maximum)) as u32
}
pub fn hatch(now: u32, settled: u32, successes: u32, needed: u32) -> bool {
    now > settled && successes >= needed
}
pub fn charge(charges: u32, idle: u32, enemy: bool, period: u32, limit: u32) -> (u32, u32) {
    if enemy || charges >= limit {
        (charges, 0)
    } else if idle.saturating_add(1) >= period {
        (charges + 1, 0)
    } else {
        (charges, idle + 1)
    }
}
impl State {
    pub fn relay(&mut self, idx: usize, threshold: u32) -> bool {
        let fire = self.ready[idx];
        self.ready[idx] = false;
        self.attacks[idx] += 1;
        if self.attacks[idx] >= threshold {
            self.attacks[idx] = 0;
            if !self.ready[1 - idx] {
                self.generated += 1;
            }
            self.ready[1 - idx] = true;
        }
        fire
    }
    pub fn disconnect(&mut self) {
        self.linked = 0;
        self.attacks = [0; 2];
        self.ready = [false; 2];
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Ally {
    pub player: u32,
    pub kind: u32,
    pub attacker: bool,
    pub healable: bool,
    pub grid: [i32; 3],
    pub order: u32,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct Enemy {
    pub boss: bool,
    pub low: bool,
    pub proxy: bool,
    pub grounded: bool,
    pub order: u32,
}
