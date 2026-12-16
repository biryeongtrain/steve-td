//! Mage board rules. Mana is shared by owner. Income tags are assigned by the host,
//! not derived from a display name or a potentially colliding string hash.
use crate::spatial::Position;

pub fn credit(old: i32, gain: i32, capacity: i32) -> i32 {
    old.wrapping_add(gain.max(0)).max(0).min(capacity)
}
pub fn loss(old: i32, ratio: f64) -> i32 {
    ((f64::from(old) * (1.0 - ratio.clamp(0.0, 1.0))).floor() as i32).max(0)
}
pub fn multiplier(
    ratio: f64,
    bonus: f64,
    boost: bool,
    amplification: f64,
    rank: f64,
    maximum: f64,
) -> f64 {
    maximum
        .min((1.0 + ratio.clamp(0.0, 1.0) * bonus + if boost { amplification } else { 0.0 }) * rank)
}
pub fn ray(offset: Position, dir: Position, range: f64, width: f64) -> bool {
    let dot = offset.x * dir.x + offset.y * dir.y + offset.z * dir.z;
    if dot < 0.0 || dot > range {
        return false;
    }
    let x = offset.x - dir.x * dot;
    let y = offset.y - dir.y * dot;
    let z = offset.z - dir.z * dot;
    x * x + y * y + z * z <= width * width
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum Role {
    #[default]
    Core,
    Wizard,
    Prophet,
    Missile,
    Wind,
    Bomb,
    Chain,
    Frost,
    Collapse,
    Amplification,
    Barrier,
}

impl Role {
    pub fn decode(index: u32) -> Option<Self> {
        Some(match index {
            0 => Self::Core,
            1 => Self::Wizard,
            2 => Self::Prophet,
            3 => Self::Missile,
            4 => Self::Wind,
            5 => Self::Bomb,
            6 => Self::Chain,
            7 => Self::Frost,
            8 => Self::Collapse,
            9 => Self::Amplification,
            10 => Self::Barrier,
            _ => return None,
        })
    }
    pub fn wizard(self) -> bool {
        !matches!(self, Self::Core | Self::Prophet)
    }
    pub fn support(self) -> bool {
        matches!(self, Self::Amplification | Self::Barrier)
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: Role,
    pub prediction: u32,
    pub capacity: i32,
    pub core_loss: f64,
    pub prophecy: i32,
    pub cost: i32,
    pub cooldown: u32,
    pub retry: u32,
    pub range: f64,
    pub mana_bonus: f64,
    pub maximum: f64,
    pub amplification: f64,
    pub support_radius: f64,
    pub barrier: f64,
    pub ranks: [u32; 2],
    pub rank_bonus: [f64; 2],
    pub damage: [f64; 6],
    pub radius: f64,
    pub cap: usize,
    pub ticks: u32,
    pub slow: f64,
    pub refund: f64,
    pub repeat_every: u32,
    pub repeat_ratio: f64,
    pub wide_cost: i32,
    pub wide_cap: usize,
    pub natural: i32,
    pub production: f64,
    pub flood: bool,
    pub prior_casts: u32,
}

#[derive(Clone, Copy, Debug, Default)]
pub(crate) enum Delay {
    #[default]
    Ready,
    Cooldown(u32),
    Missiles(usize, u32),
    Bomb(Position, u32),
    Collapse(u32),
}

#[derive(Clone, Copy, Debug, Default)]
pub(crate) struct Caster {
    pub actor: usize,
    pub profile: Profile,
    pub used: bool,
    pub attacks: u32,
    pub casts: u32,
    pub pending: Delay,
    pub wide: bool,
    pub repeat: bool,
    pub refund: i32,
}

#[derive(Default, Clone, Copy, Debug)]
pub(crate) struct Target {
    pub income: u32,
    pub progress: f64,
    pub ranged: bool,
}
