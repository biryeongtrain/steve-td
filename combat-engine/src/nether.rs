//! Nether towers share a wave-local, two-life state machine.
pub const STRIDER: u8 = 1;
pub const PIGLIN: u8 = 2;
pub const PIGLIN_BRUTE: u8 = 3;
pub const HOGLIN: u8 = 4;
pub const ZOGLIN: u8 = 5;
pub const ZOMBIFIED_PIGLIN: u8 = 6;
pub const MAGMA_CUBE: u8 = 7;
pub const BLAZE: u8 = 8;
pub const GHAST: u8 = 9;
pub const SKELETON: u8 = 10;
pub const WITHER_SKELETON: u8 = 11;
pub const WITHER: u8 = 12;

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u8,
    pub low: f64,
    pub critical: f64,
    pub damage_cap: f64,
    pub damage_rate: f64,
    pub steal_cap: f64,
    pub steal_rate: f64,
    pub decay: f64,
    pub zombie_decay: f64,
    pub revive: f64,
    pub steal: f64,
    pub zombie_steal: f64,
    pub steal_bonus: f64,
    pub speed: f64,
    pub zombie_speed: f64,
    pub haste: f64,
    pub reduction: f64,
    pub income: f64,
    pub high: f64,
    pub tank: f64,
    pub tank_steal: f64,
    pub slow_decay: f64,
    pub slow_ticks: u32,
    pub kill: f64,
    pub kill_ticks: u32,
    pub boost: f64,
    pub boost_ticks: u32,
    pub splash: f64,
    pub radius: f64,
    pub zombie_radius: f64,
    pub low_radius: f64,
    pub pulse: f64,
    pub pulse_radius: f64,
    pub interval: u32,
    pub burst: f64,
    pub burst_radius: f64,
    pub extra: f64,
    pub every: u32,
    pub secondary: f64,
    pub mark: f64,
    pub zombie_mark: f64,
    pub stacks: u32,
    pub critical_mark: f64,
    pub duration: u32,
    pub cleave: f64,
    pub cleave_radius: f64,
    pub execute: f64,
    pub execute_bonus: f64,
    pub giant: f64,
    pub zombie_execute: f64,
    pub zombie_bonus: f64,
    pub kill_steal: f64,
    pub blood: f64,
    pub hot: f64,
    pub phase: u32,
    pub phase_radius: f64,
    pub phase_ratio: f64,
    pub delay: u32,
    pub totem_hp: f64,
    pub totem_bonus: f64,
    pub initial: f64,
    pub mark0: u32,
    pub mark1: u32,
    pub mark2: u32,
    pub special: u32,
    pub final_defense: bool,
}

#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct State {
    pub zombie: bool,
    pub attacks: u32,
    pub reduced: u32,
    pub pulse: u32,
    pub marks: u32,
    pub critical: bool,
    pub loss: f64,
    pub charges: u64,
    pub phase: u32,
    pub used: bool,
    pub revived: bool,
    pub kill: u32,
    pub boost: u32,
    pub damage: f64,
    pub speed: f64,
    pub reduction: f64,
}

/// Preserve the order of JVM double operations before the entity rounds HP.
pub fn decay(max: f64, rate: f64, hot: f64, reduction: f64, reduced: bool) -> f64 {
    let loss = max * (rate * (1. - hot)) / 20.;
    if reduced {
        loss * (1. - reduction).max(0.)
    } else {
        loss
    }
}

pub fn remaining(hp: f64, loss: f64, phase: bool) -> f64 {
    let value = hp - loss;
    if phase { value.max(1.) } else { value }
}

pub fn limit(hp: f64, amount: f64) -> f64 {
    amount.min((hp - 1.).max(0.))
}

pub fn low(ratio: f64, threshold: f64, per_missing: f64, cap: f64) -> f64 {
    if ratio > threshold {
        0.
    } else {
        cap.min((1. - ratio) * per_missing)
    }
}

pub fn speed(ratio: f64, cap: f64, zombie_cap: f64, zombie: bool) -> f64 {
    let rate = if zombie && zombie_cap > 0. {
        zombie_cap
    } else {
        cap
    };
    ((1. - ratio) * rate).max(0.)
}

pub fn steal(base: f64, low: f64, extra: f64, tank: f64) -> f64 {
    (base + low + extra + tank).max(0.)
}

pub fn boost(base: f64, bonus: f64) -> f64 {
    base * (1. + bonus)
}
