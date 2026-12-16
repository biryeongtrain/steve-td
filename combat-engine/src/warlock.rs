//! Warlock cores keep two independent counters and share only raw growth with partners.
use crate::battle::Stats;
use crate::end::{self, Stack};
use crate::spatial::Position;

pub const BASE: u8 = 0;
pub const RANGED: u8 = 1;
pub const MELEE: u8 = 2;
pub const OTHER: u8 = 3;

#[derive(Default, Debug, Clone, Copy)]
pub struct Profile {
    pub owner: u32,
    pub path: u8,
    pub core: bool,
    pub excluded: bool,
    pub partner: bool,
    pub g2: bool,
    pub priority: f64,
    pub center_y: f64,
    pub sacrifice_damage: f64,
    pub radius: f64,
    pub trigger: f64,
    pub completion: f64,
    pub hp_keep: f64,
    pub damage_keep: f64,
    pub round_stat: f64,
    pub hp_threshold: f64,
    pub hp_scale: f64,
    pub damage_threshold: f64,
    pub damage_scale: f64,
    pub speed_step: f64,
    pub speed_cap: u32,
    pub minimum: u32,
    pub pet_health: f64,
    pub pet_health_cap: f64,
    pub pet_damage: f64,
    pub pet_damage_cap: f64,
    pub splash_ratio: f64,
    pub required: u32,
    pub awaken_threshold: f64,
    pub awaken_heal: f64,
    pub awaken_damage: f64,
    pub movement: f64,
    pub regen: f64,
    pub regen_interval: u32,
    pub death_radius: f64,
    pub death_ticks: u32,
    pub debuff: f64,
    pub testament: f64,
    pub growth: f64,
    pub explosion_radius: f64,
    pub explosion_limit: usize,
    pub explosion_ratio: f64,
    pub g2_damage: f64,
    pub total: u32,
    pub permanent_health: f64,
    pub permanent_damage: f64,
    pub kills: u32,
    pub unlocked: bool,
    pub initial_hp: f64,
    pub trait_factor: f64,
    pub augment_factor: f64,
    pub relative_box: bool,
    pub box_min: Position,
    pub box_max: Position,
    pub sacrifice_interval: u32,
    pub source_max: f64,
    pub grid: Position,
    pub life: Stack,
    pub defense: Stack,
    pub splash: Stack,
}

#[derive(Default, Debug, Clone, Copy, PartialEq)]
pub struct State {
    pub total: u32,
    pub round: u32,
    pub permanent_health: f64,
    pub permanent_damage: f64,
    pub round_health: f64,
    pub round_damage: f64,
    pub reduction: f64,
    pub interval: u32,
    pub attack: f64,
    pub splash: f64,
    pub steal: f64,
    pub awakened: bool,
    pub kills: u32,
    pub unlocked: bool,
    pub pets: u32,
    pub regen_ticks: u32,
    pub speed_gain: u32,
}

#[derive(Default, Debug, Clone, Copy)]
pub struct Gain {
    pub permanent_health: f64,
    pub permanent_damage: f64,
    pub round_health: f64,
    pub round_damage: f64,
    pub interval: u32,
}

pub fn scale(raw: f64, threshold: f64, factor: f64) -> f64 {
    if threshold > 0. && factor > 0. {
        end::scale(raw, threshold, factor)
    } else if raw.is_finite() {
        raw.max(0.)
    } else {
        0.
    }
}

pub fn passive(pets: f64, step: f64, cap: f64) -> f64 {
    (pets.max(0.) * step).min(cap)
}

pub fn max_health(base: f64, passive: f64, extra: f64) -> f64 {
    base * (1. + passive) + extra
}

pub fn attack(base: f64, extra: f64, awakened: f64, passive: f64) -> f64 {
    (base + extra + awakened) * (1. + passive)
}

pub fn melee_speed(round: f64, step: f64, cap: f64) -> f64 {
    (round.max(0.) * step).floor().min(cap)
}

pub fn can_awaken(unlocked: bool, last: bool, ratio: f64, threshold: f64) -> bool {
    unlocked
        && last
        && ratio.is_finite()
        && threshold.is_finite()
        && ratio > 0.
        && ratio <= threshold
}

pub fn in_radius(d2: f64, radius: f64) -> bool {
    d2.is_finite() && d2 >= 0. && (radius <= 0. || d2 <= radius * radius)
}

pub fn healing(previous: f64, current: f64, completion: f64) -> f64 {
    (current - previous).max(0.) + completion
}

impl Profile {
    pub fn gain(&self, base_interval: u32, hp: f64, damage: f64, interval: u32) -> Gain {
        Gain {
            permanent_health: hp * self.hp_keep * (1. + self.growth),
            permanent_damage: damage * self.damage_keep * (1. + self.growth),
            round_health: hp * self.round_stat,
            round_damage: damage * self.round_stat,
            interval: if self.path == RANGED {
                base_interval.saturating_sub(interval)
            } else {
                0
            },
        }
    }
    pub fn apply(&self, s: &mut State, g: Gain, shared: bool) {
        s.permanent_health += g.permanent_health;
        s.permanent_damage += g.permanent_damage;
        s.round_health += g.round_health;
        s.round_damage += g.round_damage;
        if !shared {
            s.total = s.total.saturating_add(1);
            s.round = s.round.saturating_add(1);
            s.speed_gain = (s.speed_gain.saturating_add(g.interval)).min(self.speed_cap);
        }
    }

    pub fn health(&self, s: State, base: f64) -> f64 {
        let extra = scale(
            s.permanent_health + s.round_health,
            self.hp_threshold,
            self.hp_scale,
        );
        max_health(
            base,
            passive(s.pets.into(), self.pet_health, self.pet_health_cap),
            extra,
        ) * (1. + self.trait_factor)
            * (1. + self.augment_factor)
    }

    pub fn attack(&self, s: State, base: f64) -> f64 {
        let extra = scale(
            s.permanent_damage + s.round_damage,
            self.damage_threshold,
            self.damage_scale,
        );
        attack(
            base,
            extra,
            if s.awakened { self.awaken_damage } else { 0. },
            passive(s.pets.into(), self.pet_damage, self.pet_damage_cap),
        )
    }
    pub fn final_factor(&self, s: State) -> f64 {
        if s.awakened && self.g2 {
            1. + self.g2_damage
        } else {
            1.
        }
    }
    pub fn refresh(&self, s: &mut State, base: Stats, last: bool) {
        let melee = self.path == MELEE;
        s.attack = self.attack(*s, base.damage);
        s.reduction = self.defense.value(if melee { s.total } else { s.round });
        let count = if melee { s.round } else { s.total };
        s.splash = self.splash.value(count);
        s.steal = if melee && !last {
            0.
        } else {
            self.life.value(count)
        };
        let speed = if melee {
            melee_speed(s.round.into(), self.speed_step, self.speed_cap.into()) as u32
        } else {
            s.speed_gain
        };
        s.interval = if self.path == BASE && base.interval == 0 {
            0
        } else {
            base.interval.saturating_sub(speed).max(self.minimum)
        };
    }
}
