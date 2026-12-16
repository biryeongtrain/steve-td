//! First-wave bonuses, molting, repeated hatch delays and damage for insects.
#[derive(Default, Debug, Clone, Copy)]
pub struct Profile {
    pub owner: u32,
    pub tier: u32,
    pub advanced: bool,
    pub contact: f64,
    pub radius: f64,
    pub ratio: f64,
    pub base_ticks: u32,
    pub increment: u32,
    pub link: f64,
    pub fresh_hp: f64,
    pub fresh_taken: f64,
    pub loss: f64,
    pub penalty: f64,
    pub initial: f64,
    pub molt: f64,
    pub reduction: f64,
    pub evolution_hp: f64,
    pub evolution_taken: f64,
    pub shell: bool,
    pub colony: bool,
    pub hatch_count: u32,
    pub hatch_discount: f64,
    pub hatch_radius: f64,
    pub hatch_limit: usize,
    pub hatch_ticks: u32,
    pub brood: usize,
    pub capacity: usize,
    pub scale: f64,
    pub larva: bool,
    pub reserve: bool,
}

pub fn molting(start: f64, step: f64, tier: f64, revivals: f64) -> f64 {
    start + revivals.min(tier) * step
}
pub fn health(base: f64, retention: f64, fresh: f64) -> f64 {
    (base * retention * fresh).max(1.)
}
pub fn taken(fresh: f64, revivals: f64, penalty: f64, evolution: f64) -> f64 {
    fresh * (1. + revivals * penalty) * (1. + evolution)
}
pub fn incoming(damage: f64, reduction: f64, multiplier: f64) -> f64 {
    damage * (1. - reduction) * multiplier
}
pub fn wait(base: f64, increment: f64, revivals: f64, fast: bool, discount: f64) -> f64 {
    let ticks = (base + revivals * increment).min(i32::MAX as f64);
    if fast {
        (ticks * (1. - discount)).ceil().max(1.)
    } else {
        ticks
    }
}
pub fn burst(max: f64, ratio: f64) -> f64 {
    max * ratio
}
pub fn larvae(brood: f64, capacity: f64, used: f64) -> f64 {
    brood.min((capacity - used).max(0.))
}
pub fn shorten(wait: f64, reduction: f64) -> f64 {
    (wait - reduction).max(0.)
}
impl Profile {
    pub fn max_hp(&self, base: f64, count: u32) -> f64 {
        let retention = if self.advanced {
            molting(self.initial, self.molt, self.tier.into(), count.into())
        } else {
            (1. - self.loss).powf(count.into())
        };
        let value = if self.tier == 0 {
            base
        } else {
            health(base, retention, self.fresh_hp)
        };
        value * (1. + self.evolution_hp)
    }
    pub fn hit(&self, damage: f64, count: u32) -> f64 {
        let mult = if self.tier == 0 {
            1. + self.evolution_taken
        } else if self.advanced {
            1.
        } else {
            taken(
                self.fresh_taken,
                count.into(),
                self.penalty,
                self.evolution_taken,
            )
        };
        incoming(damage, self.reduction, mult)
    }
    pub fn delay(&self, count: u32) -> u64 {
        wait(
            self.base_ticks.into(),
            self.increment.into(),
            count.into(),
            count < self.hatch_count,
            self.hatch_discount,
        ) as u64
    }
}
