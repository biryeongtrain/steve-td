//! One wave of the plant builder. Tile ownership and purchases are fixed at wave start.
pub const TERRAFORM: u32 = 1;
pub const FLOWER: u32 = 2;
pub const MINE: u32 = 3;
pub const PANDA: u32 = 4;
pub const GARDENER: u32 = 5;
pub const MEADOW: u32 = 1;
pub const MYCELIUM: u32 = 2;
pub const DESERT: u32 = 3;
pub const PODZOL: u32 = 4;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub role: u32,
    pub owner: u32,
    pub soil: u32,
    pub start: f64,
    pub cooldown: u32,
    pub magic: bool,
    pub rounds: u32,
    pub tree: f64,
    pub flat: f64,
    pub seed_hi: i32,
    pub seed_lo: i32,
    pub dash_ticks: u32,
    pub power: f64,
    pub bloom_rate: f64,
    pub bloom_cap: f64,
    pub hp_per: f64,
    pub hp_cap: f64,
    pub hp_share: f64,
    pub hp_share_cap: f64,
    pub damage_per: f64,
    pub damage_cap: f64,
    pub damage_share: f64,
    pub damage_share_cap: f64,
    pub speed: f64,
    pub range_gain: f64,
    pub heal: f64,
    pub heal_radius: f64,
    pub window: u32,
    pub overlap: f64,
    pub effect_base: f64,
    pub thorn: f64,
    pub aura: f64,
    pub fatigue: f64,
    pub aura_time: u32,
    pub environment: u32,
    pub root_time: u32,
    pub burn_rate: f64,
    pub burn_cap: f64,
    pub frail_rate: f64,
    pub frail_cap: f64,
    pub weak: f64,
    pub slow: f64,
    pub slow_time: u32,
    pub desert_speed: f64,
    pub desert_time: u32,
    pub crit: f64,
    pub multiplier: f64,
    pub special: f64,
    pub super_rate: f64,
    pub splash: f64,
    pub splash_radius: f64,
    pub cone: f64,
    pub missing: f64,
    pub snare: f64,
    pub snare_time: u32,
    pub nova: f64,
    pub nova_radius: f64,
    pub trigger: f64,
    pub check: u32,
    pub delay: u32,
    pub blast: f64,
    pub blast_rate: f64,
    pub blast_hp: f64,
    pub disable: u32,
    pub blast_slow: f64,
    pub limit: u32,
    pub rearm: u32,
    pub repeat: f64,
    pub distance: f64,
    pub dash_rate: f64,
    pub hit_radius: f64,
    pub push: f64,
    pub dash_time: u32,
    pub dash_speed: f64,
    pub dash_range: f64,
    pub dash_delay: u32,
    pub skill_range: f64,
    pub width: f64,
    pub line: f64,
    pub field: f64,
    pub regen: f64,
    pub field_time: u32,
    pub field_delay: u32,
    pub charm_radius: f64,
    pub charm: f64,
    pub charm_time: u32,
    pub charm_delay: u32,
    pub drain: f64,
    pub drain_radius: f64,
    pub drain_heal: f64,
    pub drain_delay: u32,
    pub meadow_window: u32,
    pub podzol_window: u32,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub attacks: u32,
    pub hits: u32,
    pub secondary: u32,
    pub damage: f64,
    pub critical: u32,
    pub cooldown: u32,
    pub explosions: u32,
    pub fuse: bool,
    pub first: f64,
    pub dashing: u32,
    pub dash_hits: u32,
    pub dx: f64,
    pub dz: f64,
    pub knock_x: f64,
    pub knock_z: f64,
    pub healed: f64,
    pub field: f64,
    pub controlled: u32,
    pub drain_casts: u32,
    pub rooted: bool,
    pub speed: f64,
    pub weak: f64,
    pub reduction: f64,
    pub range_loss: f64,
    pub regen: f64,
    pub bloom: f64,
    pub growth: f64,
    pub hp_share: f64,
    pub damage_share: f64,
    pub power: f64,
    pub reach: f64,
    pub period: u32,
}

pub fn bounded(n: f64, rate: f64, cap: f64) -> f64 {
    (n * rate).min(cap).max(0.)
}
pub fn field(n: f64, rate: f64, cap: f64) -> f64 {
    let amount = n * rate;
    if cap > 0. { cap.min(amount) } else { amount }
}
pub fn outgoing(amount: f64, bloom: f64, growth: f64, crit: f64) -> f64 {
    amount * (1. + bloom + growth) * crit
}
pub fn thorn(incoming: f64, ratio: f64, flat: f64) -> f64 {
    incoming * ratio + flat
}
pub fn lost(missing: f64, ratio: f64) -> f64 {
    missing.max(0.) * ratio.max(0.)
}
pub fn haste(period: f64, bonus: f64, minimum: f64) -> f64 {
    (period / (1. + bonus.max(0.))).ceil().max(minimum)
}
pub fn burn(max: f64, ratio: f64, interval: f64) -> f64 {
    max * ratio * (interval / 20.)
}
pub fn scale(amount: f64, ratio: f64) -> f64 {
    amount * ratio
}
pub fn blast(damage: f64, tree: f64, rate: f64, hp: f64, ratio: f64, bloom: f64) -> f64 {
    (damage * (1. + tree) * rate + hp * ratio) * (1. + bloom)
}
pub fn step(distance: f64, ticks: f64) -> f64 {
    distance / ticks.max(1.)
}
pub fn overlap(amount: f64, ratio: f64) -> f64 {
    amount * (1. - ratio).max(0.)
}
pub fn square(radius: f64) -> f64 {
    radius * radius
}
pub fn boost(amount: f64, ratio: f64) -> f64 {
    amount * (1. + ratio)
}
pub fn crit(sample: f64, chance: f64, rate: f64) -> f64 {
    if sample < chance { rate.max(1.) } else { 1. }
}
pub fn pool(damage: f64, rate: f64, count: f64) -> f64 {
    damage * rate / count.max(1.)
}

impl Profile {
    pub fn meadow(&self) -> bool {
        self.role == GARDENER || (self.role == FLOWER && self.soil == MEADOW)
    }
    pub fn podzol(&self) -> bool {
        self.role == GARDENER || (self.role == FLOWER && self.soil == PODZOL)
    }
    pub fn desert(&self) -> bool {
        self.role == GARDENER || (self.role == FLOWER && self.soil == DESERT)
    }
    pub fn hp_growth(&self) -> f64 {
        if self.meadow() {
            bounded(
                self.rounds.into(),
                self.hp_per * self.power,
                self.hp_cap * self.power,
            )
        } else {
            0.
        }
    }
    pub fn growth(&self) -> f64 {
        if self.podzol() {
            bounded(
                self.rounds.into(),
                self.damage_per * self.power,
                self.damage_cap * self.power,
            )
        } else {
            0.
        }
    }
    pub fn health(&self, base: f64) -> f64 {
        boost(boost(base, self.hp_growth()), self.tree)
    }
    pub fn bloom(&self, counts: &[u32; 5]) -> f64 {
        let n = match self.role {
            GARDENER => counts[1] + counts[3] + counts[4],
            FLOWER | MINE => counts[self.soil as usize],
            _ => 0,
        };
        bounded(n.into(), self.bloom_rate, self.bloom_cap)
    }
    pub fn period(&self, base: u32) -> u32 {
        if self.podzol() {
            haste(base.into(), self.speed * self.power, 1.) as u32
        } else {
            base
        }
    }
    pub fn reach(&self, base: f64) -> f64 {
        if self.podzol() {
            base + self.range_gain * self.power
        } else {
            base
        }
    }
}
