//! Pirate wave snapshots. The server retains the player's wallet, shop and persistent rewards.
pub const SOUL: u32 = 5;
pub const IRON: u32 = 12;
pub const CAPABLANCA: u32 = 15;
pub const GUIDE: u32 = 17;
pub const FIRST_NAVIGATOR: u32 = 19;
pub const FANTASY: u32 = 23;
#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u32,
    pub player: u32,
    pub copy: bool,
    pub start: f64,
    pub flat: f64,
    pub refund: f64,
    pub active_blast: bool,
    pub settle: bool,
    pub seed: u32,
    pub coins: f64,
    pub gems: f64,
    pub spent: f64,
    pub emeralds: f64,
    pub anchor_bonus: f64,
    pub eligible: bool,
    pub opening: f64,
    pub opening_time: u32,
    pub splash: f64,
    pub splash_radius: f64,
    pub haste: f64,
    pub haste_time: u32,
    pub haste_radius: f64,
    pub amp: f64,
    pub first: f64,
    pub slow: f64,
    pub slow_time: u32,
    pub starts: u32,
    pub power: f64,
    pub reach: f64,
    pub diamond: f64,
    pub cap: f64,
    pub speed: f64,
    pub limit: f64,
    pub step: f64,
    pub per_hp: f64,
    pub per_damage: f64,
    pub threshold: f64,
    pub lost: f64,
    pub reduction: f64,
    pub guard_time: u32,
    pub guard_radius: f64,
    pub guard_limit: u32,
    pub ferry: u32,
    pub min: u32,
    pub max: u32,
    pub fleet: u32,
    pub spacing: u32,
    pub extra: u32,
    pub shell_radius: f64,
    pub shell_damage: f64,
    pub shell_limit: u32,
    pub shots: u32,
    pub blast: f64,
    pub radius: f64,
    pub targets: u32,
    pub period: u32,
    pub stock: u32,
    pub progress: u32,
    pub chest_rounds: u32,
    pub reward: f64,
    pub loot: bool,
    pub reward_bonus: f64,
    pub skip: u32,
    pub per_chests: u32,
    pub chest_bonus: u32,
    pub opened: u32,
    pub sale_health: f64,
    pub sale_damage: f64,
    pub sale_bonus: f64,
    pub sale_cap: f64,
    pub reduce: u32,
    pub real: bool,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct State {
    pub opening: f64,
    pub opening_left: u32,
    pub first: u32,
    pub power: f64,
    pub interval: u32,
    pub range: f64,
    pub guard: f64,
    pub haste: f64,
    pub fleet: u32,
    pub shells: u32,
    pub fired: u32,
    pub shots: u32,
    pub cannon: f64,
    pub stock: u32,
    pub earned: f64,
    pub diamonds: f64,
    pub gems: f64,
    pub blast_hits: u32,
    pub slow: f64,
    pub matured: u32,
    pub free: u32,
    pub opened: u32,
    pub progress: u32,
    pub bounty: f64,
}
pub fn scale(v: f64, m: f64) -> f64 {
    v * m
}
pub fn spend(total: f64, step: f64, per: f64) -> f64 {
    if step > 0. {
        (total / step).floor() * per
    } else {
        0.
    }
}
pub fn wound(max: f64, hp: f64, ratio: f64) -> f64 {
    (max - hp).max(0.) * ratio
}
pub fn wealth(balance: f64, rate: f64, cap: f64) -> f64 {
    ((balance / 100.).floor() * rate).min(cap)
}
pub fn period(base: f64, balance: f64, rate: f64, cap: f64) -> u32 {
    ((base / (1. + wealth(balance, rate, cap))).round() as u32).max(1)
}
pub fn reach(base: f64, bonus: f64) -> f64 {
    base + bonus
}
pub fn cash(reward: f64, bonus: f64) -> f64 {
    (reward * (1. + bonus)).floor()
}
pub fn guard(old: f64, step: f64, cap: f64) -> f64 {
    (old + step).min(cap)
}
pub fn distance(x: f64, y: f64, z: f64) -> f64 {
    x * x + y * y + z * z
}
pub fn rounds(current: i32, placed: i32, skip: i32) -> i32 {
    (current - placed).max(0) + skip
}
pub fn left(cap: u32, primary: u32) -> u32 {
    cap.saturating_sub(primary).max(1)
}
impl Profile {
    pub fn deckhand(&self) -> bool {
        (3..=5).contains(&self.role)
    }
    pub fn parrot(&self) -> bool {
        (13..=15).contains(&self.role)
    }
    pub fn anchor(&self) -> bool {
        (24..=26).contains(&self.role)
    }
    pub fn chest(&self) -> bool {
        (20..=23).contains(&self.role)
    }
    pub fn naval(&self) -> bool {
        matches!(self.role, 1 | 2 | 18 | 19)
    }
    pub fn multiplier(&self) -> f64 {
        if matches!(self.role, 11 | 12) {
            self.amp
        } else {
            1.
        }
    }
    pub fn hp_gain(&self) -> f64 {
        spend(
            if self.role == GUIDE {
                self.emeralds
            } else {
                self.spent
            },
            self.step,
            self.per_hp,
        )
    }
    pub fn attack(&self, s: State, base: f64, max: f64, missing: f64) -> f64 {
        let mut result =
            (base + self.flat) * (1. + s.opening) + spend(self.spent, self.step, self.per_damage);
        if self.parrot() {
            result *= 1. + wealth(s.diamonds, self.diamond, self.cap);
            if s.opening_left > 0 {
                result *= self.power;
            }
        }
        if self.role == IRON && s.first > 0 {
            result *= self.first;
        }
        if self.role == GUIDE && max >= self.threshold {
            result += missing.max(0.) * self.lost;
        }
        result
    }
    pub fn interval(&self, s: State, base: u32) -> u32 {
        let base = if self.role == CAPABLANCA {
            period(f64::from(base), s.gems, self.speed, self.limit)
        } else {
            base
        };
        ((f64::from(base) / (1. + s.haste)).ceil() as u32).max(1)
    }
}
