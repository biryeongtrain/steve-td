//! Villager combat and ADV progression. Experience is applied to a whole snapshot at once.
use std::cmp::Ordering;

pub const BASIC: u8 = 0;
pub const SPLASH: u8 = 1;
pub const CLERIC: u8 = 2;
pub const THORN: u8 = 3;
pub const HEAL: u8 = 4;
pub const SMITH: u8 = 5;
pub const ARMORER: u8 = 6;
pub const HUNTER: u8 = 7;
pub const CLEAR: u8 = 8;
pub const RANGED: u8 = 0;
pub const GOLEM: u8 = 1;
pub const ALLAY: u8 = 2;
pub const CAT: u8 = 3;

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub owner: u32,
    pub role: u8,
    pub family: u8,
    pub survived: u32,
    pub survival_step: f64,
    pub survival_cap: u32,
    pub splash: f64,
    pub ratio: f64,
    pub every: u32,
    pub thorns: f64,
    pub thorn_radius: f64,
    pub thorn_cd: u32,
    pub heal: f64,
    pub smith: f64,
    pub armor: f64,
    pub radius: f64,
    pub lockout: u32,
    pub duration: u32,
    pub support_period: u32,
    pub nonwave: f64,
    pub tank: f64,
    pub wave: f64,
    pub gain: f64,
    pub gain_cap: f64,
    pub burst: f64,
    pub chain_depth: u32,
    pub extra: u32,
    pub inherit: f64,
    pub inherit_cap: u32,
    pub pulse: u32,
    pub pulse_radius: f64,
    pub pulse_ratio: f64,
    pub pulse_count: usize,
    pub experience: f64,
    pub graduate_ratio: f64,
    pub graduate_count: usize,
    pub contest: u32,
    pub required: u32,
    pub order: u32,
    pub power: f64,
    pub attack_speed: f64,
    pub defense: f64,
    pub wave_power: f64,
    pub income_power: f64,
    pub initial_gain: f64,
    pub attempts: u32,
    pub thorn_remaining: u32,
    pub support_remaining: u32,
    pub attack_radius: f64,
    pub timed: u32,
    pub mentor_ratio: f64,
    pub base_gain: f64,
    pub experience_max: f64,
    pub reputation: f64,
    pub advance: u32,
    pub graduate_range: f64,
    pub base_period: u32,
}
impl Profile {
    pub fn support(self) -> bool {
        matches!(self.role, HEAL | SMITH | ARMORER)
    }
    pub fn grows(self) -> bool {
        matches!(self.role, SPLASH | CLERIC | THORN)
    }
    pub fn compare(self, other: Self) -> Ordering {
        other
            .experience
            .total_cmp(&self.experience)
            .then_with(|| self.order.cmp(&other.order))
    }
    pub fn survival(self, inherited: u32) -> f64 {
        self.survival_step * f64::from(self.survived.saturating_add(inherited))
    }
}

pub fn reduced(base: f64, reduction: f64, minimum: f64) -> f64 {
    (base * (1. - reduction).max(0.01)).ceil().max(minimum)
}
pub fn cleric(interval: f64, bonus: f64) -> f64 {
    (interval * (1. - bonus)).trunc().max(1.)
}
pub fn bonus(value: f64, interval: f64, per: f64, cap: f64) -> f64 {
    (value.max(0.) / interval.max(1e-6) * per).min(cap)
}
pub fn experience(base: f64, tier: f64, per: f64, multiplier: f64) -> f64 {
    base + tier * per * multiplier
}
pub fn award(current: f64, gain: f64, mentor: f64, ratio: f64, cap: f64) -> f64 {
    (current + gain + mentor * ratio).min(cap)
}
pub fn reputation(previous: f64, change: f64, cap: f64) -> f64 {
    (previous + change).min(cap).max(0.)
}
pub fn allowed(exp: f64, requirement: f64, early: bool) -> bool {
    early || requirement <= 0. || exp + 1e-6 >= requirement
}
pub fn inheritance(dead: f64, ratio: f64, cap: f64, permanent: f64) -> f64 {
    (dead * ratio).floor().min((cap - permanent).max(0.))
}
pub fn cat_damage(base: f64, gain: f64, bonus: f64) -> f64 {
    (base + gain) * (1. + bonus)
}

pub fn gains(profiles: &[Profile]) -> Vec<f64> {
    let mut result: Vec<_> = profiles.iter().map(|p| p.experience).collect();
    let Some(first) = profiles.first() else {
        return result;
    };
    let mut mentor = first;
    let mut mentee = 0;
    for (i, p) in profiles.iter().enumerate() {
        if p.experience > mentor.experience {
            mentor = p;
        }
        if p.experience < profiles[mentee].experience {
            mentee = i;
        }
    }
    for (i, p) in profiles.iter().enumerate() {
        result[i] = award(
            p.experience,
            p.base_gain,
            mentor.base_gain,
            if i == mentee { p.mentor_ratio } else { 0. },
            p.experience_max,
        );
    }
    result
}
