//! Formation and activation rules for the four resonance aspects.
pub const FOCUS: u8 = 1;
pub const WAVE: u8 = 2;
pub const FROST: u8 = 3;
pub const AMPLIFY: u8 = 4;

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u8,
    pub player: u32,
    pub order: u32,
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub initial: f64,
    pub base: f64,
    pub previous: f64,
    pub range: f64,
    pub limit: u32,
    pub cap: u32,
    pub first: u32,
    pub second: u32,
    pub third: u32,
    pub focus1: f64,
    pub focus2: f64,
    pub focus3: f64,
    pub damage2: f64,
    pub damage3: f64,
    pub wave_speed: f64,
    pub strike: f64,
    pub strike_every: u32,
    pub wave_every: u32,
    pub splash2: f64,
    pub splash3: f64,
    pub radius2: f64,
    pub radius3: f64,
    pub wave_radius: f64,
    pub wave_damage: f64,
    pub ice_duration1: u32,
    pub ice_duration2: u32,
    pub ice_duration3: u32,
    pub ice1: f64,
    pub ice2: f64,
    pub ice3: f64,
    pub fatigue1: f64,
    pub fatigue2: f64,
    pub fatigue3: f64,
    pub ice_range: f64,
    pub ice_aura2: f64,
    pub ice_aura3: f64,
    pub ice_every: u32,
    pub ice_radius: f64,
    pub ice_damage: f64,
    pub pulse_slow: f64,
    pub pulse_fatigue: f64,
    pub pulse_ticks: u32,
    pub bloom_range: f64,
    pub bloom_aura2: f64,
    pub bloom_aura3: f64,
    pub reduce1: f64,
    pub reduce2: f64,
    pub reduce3: f64,
    pub bloom_every: u32,
    pub bloom_radius: f64,
    pub heal: f64,
    pub protect: f64,
    pub protect_ticks: u32,
    pub initial_pulse: u32,
    pub friend: bool,
    pub remote: bool,
    pub required: u32,
    pub remote_range: f64,
    pub health_bonus: f64,
    pub damage_bonus: f64,
    pub harmony_every: u32,
    pub harmony_radius: f64,
    pub harmony_ratio: f64,
    pub harmony_limit: u32,
    pub period: u32,
    pub maximum: u32,
}

#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct State {
    pub links: u32,
    pub level: u32,
    pub friend: Option<usize>,
    pub aura_speed: f64,
    pub aura_damage: f64,
    pub pulse: u32,
    pub harmony: u32,
    pub cycle: u64,
    pub protect: f64,
    pub fatigue: f64,
    pub period: u32,
    pub cycles: u32,
    pub bursts: u32,
}

pub fn level(links: u32, cap: u32, required: [u32; 3]) -> u32 {
    (1..=cap.min(3))
        .rev()
        .find(|&i| links >= required[(i - 1) as usize])
        .unwrap_or(0)
}
pub fn damage(base: f64, focus: f64, aura: f64, remote: f64) -> f64 {
    base * (1. + (focus + aura + remote)).max(0.)
}
pub fn period(base: u32, aura: f64, personal: f64) -> u32 {
    crate::rules::attack_period(f64::from(base), 1. + (aura + personal), 1) as u32
}
pub fn mitigate(base: f64, reduction: f64) -> f64 {
    base * (1. - reduction).max(0.)
}
pub fn charge(previous: u32, every: u32) -> u32 {
    let next = previous.saturating_add(1);
    if next >= every.max(1) { 0 } else { next }
}
pub fn power(base: f64, ratio: f64) -> f64 {
    base * ratio
}
pub fn rescale(hp: f64, before: f64, after: f64) -> f64 {
    hp * after / before.max(1.)
}
pub fn remote(links: u32, needed: u32, bonus: f64) -> f64 {
    if links >= needed { bonus } else { 0. }
}
pub fn cycle(elapsed: u64, interval: u32) -> u64 {
    elapsed / u64::from(interval.max(1))
}

impl Profile {
    pub fn distance(&self, other: &Self) -> u32 {
        self.x
            .abs_diff(other.x)
            .max(self.y.abs_diff(other.y))
            .max(self.z.abs_diff(other.z))
    }
    pub fn link_range(&self) -> f64 {
        if self.remote {
            self.remote_range
        } else {
            self.range
        }
    }
    pub fn bonus(&self, links: u32, value: f64) -> f64 {
        if self.remote {
            remote(links, self.required, value)
        } else {
            0.
        }
    }
    pub fn tier(&self, links: u32) -> u32 {
        level(links, self.cap, [self.first, self.second, self.third])
    }
    pub fn personal_speed(&self, tier: u32) -> f64 {
        match (self.role, tier) {
            (FOCUS, 1) => self.focus1,
            (FOCUS, 2) => self.focus2,
            (FOCUS, 3) => self.focus3,
            (WAVE, 1..) => self.wave_speed,
            _ => 0.,
        }
    }
    pub fn pulse_period(&self) -> u32 {
        match self.role {
            FOCUS => self.strike_every,
            WAVE => self.wave_every,
            FROST => self.ice_every,
            _ => self.bloom_every,
        }
    }
    pub fn reduction(&self, tier: u32) -> f64 {
        if self.role != AMPLIFY {
            return 0.;
        }
        match tier {
            1 => self.reduce1,
            2 => self.reduce2,
            3 => self.reduce3,
            _ => 0.,
        }
    }
}
