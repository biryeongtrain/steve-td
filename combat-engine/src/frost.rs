//! Cooling, family thresholds and owner-scoped full operation.
#[derive(Default, Clone, Copy, Debug, PartialEq, Eq)]
pub enum Role {
    #[default]
    Vanguard,
    Dongtae,
    Dumpling,
    Breaker,
    Heater,
    Icebox,
    Emission,
    Eruption,
    ExpandedEruption,
}

impl Role {
    pub fn decode(n: u32) -> Option<Self> {
        Some(match n {
            0 => Self::Vanguard,
            1 => Self::Dongtae,
            2 => Self::Dumpling,
            3 => Self::Breaker,
            4 => Self::Heater,
            5 => Self::Icebox,
            6 => Self::Emission,
            7 => Self::Eruption,
            8 => Self::ExpandedEruption,
            _ => return None,
        })
    }
    pub fn device(self) -> bool {
        matches!(
            self,
            Self::Emission | Self::Eruption | Self::ExpandedEruption
        )
    }
    pub(crate) fn family(self) -> Option<usize> {
        match self {
            Self::Vanguard | Self::Dongtae => Some(0),
            Self::Dumpling => Some(1),
            Self::Breaker | Self::Heater => Some(2),
            Self::Icebox => Some(3),
            _ => None,
        }
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub owner: u32,
    pub role: Role,
    pub direction: [f64; 2],
    pub threshold: f64,
    pub chill: f64,
    pub refrigerant_damage: f64,
    pub refrigerant_speed: f64,
    pub thaw: f64,
    pub range: f64,
    pub width: f64,
    pub emission: f64,
    pub counts: [usize; 3],
    pub reduction: [f64; 3],
    pub radius: f64,
    pub flat: f64,
    pub area_bonus: f64,
    pub income_bonus: f64,
    pub extras: u32,
    pub fully_frozen: f64,
    pub freeze_duration: u32,
    pub freeze_radius: f64,
    pub advance: u32,
    pub heal: f64,
    pub heal_radius: f64,
    pub heal_period: u32,
    pub heal_duration: u32,
    pub heal_boost: f64,
    pub stack_cap: u32,
    pub stacks: [u32; 3],
    pub own_damage: f64,
    pub own_speed: f64,
    pub ally_damage: f64,
    pub ally_speed: f64,
    pub aura_ticks: u32,
    pub aura_period: u32,
    pub need: u32,
    pub family_cap: u32,
    pub charge: f64,
    pub duration: u32,
    pub defense: f64,
    pub fixed: f64,
    pub pulse_period: u32,
    pub pulse_chill: f64,
    pub pulse_radius: f64,
    pub ice_ticks: u32,
    pub ice_radius: f64,
    pub ice_slow: f64,
    pub thaw_cooldown: u32,
    pub thaw_ratio: f64,
    pub thaw_radius: f64,
    pub thaw_targets: usize,
    pub age_period: u32,
    pub age_chill: f64,
    pub age_radius: f64,
    pub age_sources: usize,
    pub age_targets: usize,
    pub stun: u32,
    pub stun_cooldown: u32,
}

impl Profile {
    pub(crate) fn rank(self, count: usize) -> Option<usize> {
        (0..3).rev().find(|&k| count >= self.counts[k])
    }
    pub(crate) fn armor(self, count: usize) -> f64 {
        self.rank(count)
            .map_or(0.0, |k| self.reduction[k].clamp(0.0, 0.95))
    }
    pub(crate) fn eruption(self, counts: [usize; 4]) -> u32 {
        counts
            .iter()
            .filter_map(|&n| self.rank(n))
            .fold(0u32, |v, k| v.saturating_add(self.stacks[k]))
            .min(self.stack_cap)
    }
}

pub fn add(previous: f64, amount: f64, threshold: f64) -> f64 {
    threshold.min(previous + amount.max(0.0))
}

pub fn inside(dx: f64, dz: f64, x: f64, z: f64, range: f64, width: f64) -> bool {
    let projection = dx * x + dz * z;
    if projection < 0.0 || projection > range {
        return false;
    }
    let perpendicular = (dx * dx + dz * dz - projection * projection).max(0.0);
    let half = width * 0.5;
    perpendicular <= half * half
}

pub fn aura(stacks: u32, cap: u32, per_stack: f64) -> f64 {
    (f64::from(stacks.min(cap)) * per_stack).clamp(0.0, 0.95)
}
pub fn activation(active: bool, already: bool, count: i32, cap: i32) -> bool {
    active && !already && count < cap
}
pub fn thaw(max_health: f64, ratio: f64) -> f64 {
    (max_health * ratio).max(0.0)
}
pub fn incoming(original: f64, reduction: f64) -> f64 {
    original.max(0.0) * (1.0 - reduction)
}
pub fn food(base: f64, flat: f64, ratio: f64) -> f64 {
    (base + flat) * (1.0 + ratio)
}
