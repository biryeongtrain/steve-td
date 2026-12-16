//! Illager raid gauge and owner-specific combat profiles.
pub const DEFAULT: u8 = 0;
pub const LOW: u8 = 1;
pub const HIGH: u8 = 2;
pub const INCOME: u8 = 3;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub player: u32,
    pub policy: u8,
    pub copy: bool,
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub maximum: u32,
    pub wave: u32,
    pub income: u32,
    pub death: u32,
    pub marked: u32,
    pub duration: u32,
    pub power: f64,
    pub power_cap: f64,
    pub speed: f64,
    pub speed_cap: f64,
    pub reduction: f64,
    pub income_bonus: f64,
    pub raid_income: f64,
    pub raid_marked: f64,
    pub mark: f64,
    pub mark_time: u32,
    pub force: f64,
    pub raid_time: u32,
    pub raid_mark: f64,
    pub raid_force: f64,
    pub low: f64,
    pub high: f64,
    pub splash: f64,
    pub radius: f64,
    pub raid_splash: f64,
    pub raid_radius: f64,
    pub omen: bool,
    pub omen_time: u32,
    pub omen_bonus: f64,
    pub ambush: bool,
    pub haste: f64,
    pub haste_ticks: u32,
    pub transfer_radius: f64,
    pub transfer_count: u32,
    pub transfer_ratio: f64,
    pub threshold: u32,
    pub volley: f64,
    pub initial_gauge: u32,
    pub initial_extra: u32,
    pub initial_count: u32,
    pub initial_health: f64,
    pub origin: bool,
}

#[derive(Default, Clone, Copy, Debug, PartialEq)]
pub struct State {
    pub active: bool,
    pub count: u32,
    pub gauge: u32,
    pub extra: u32,
    pub pending: u32,
    pub volleys: u32,
    pub shots: u32,
    pub used: bool,
    pub attack: f64,
    pub speed: f64,
    pub defense: f64,
    pub bonus: f64,
    pub force: f64,
    pub mark_left: u64,
    pub omen: f64,
    pub omen_left: u64,
    pub transfers: u32,
    pub mark_owner: u32,
    pub period: u32,
}

pub fn buff(count: u32, rate: f64, cap: f64) -> f64 {
    (f64::from(count) * rate).min(cap)
}
pub fn gauge(previous: u32, amount: u32, maximum: u32) -> u32 {
    previous.saturating_add(amount).min(maximum.max(1))
}
pub fn volley(previous: u32, amount: u32, threshold: u32) -> (u32, u32) {
    if threshold == 0 {
        return (0, previous);
    }
    let total = previous.saturating_add(amount);
    (total / threshold, total % threshold)
}
pub fn multiplier(mark: f64, raid_marked: f64, income: f64, raid_income: f64, omen: f64) -> f64 {
    (1. + mark + raid_marked + income + raid_income + omen).max(0.)
}
pub fn forces(dx: f64, dy: f64, dz: f64, radius: f64) -> bool {
    radius > 0. && dx * dx + dy * dy + dz * dz <= radius * radius
}
pub fn mark(base: f64, raid: f64, policy: f64) -> f64 {
    base + raid + policy
}
pub fn active(now: u64, expires: u64, omen: bool) -> bool {
    if omen { now < expires } else { now <= expires }
}
pub fn power(amount: f64, ratio: f64) -> f64 {
    amount * ratio
}
