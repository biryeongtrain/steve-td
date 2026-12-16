//! Redstone layout and trap logic. The host can supply observed block power for each tick.
pub const DUST: u32 = 1;
pub const NORTH: u32 = 2;
pub const EAST: u32 = 3;
pub const SOUTH: u32 = 4;
pub const WEST: u32 = 5;
pub const WOOD: u32 = 6;
pub const STONE: u32 = 7;
pub const IRON: u32 = 8;
pub const GOLD: u32 = 9;
pub const GOLEM: u32 = 10;
pub const DOOR: u32 = 11;
pub const TNT: u32 = 12;
pub const DISPENSER: u32 = 13;
pub const PISTON: u32 = 14;
pub const SLIME: u32 = 15;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub role: u32,
    pub owner: u32,
    pub presses: u32,
    pub duration: u32,
    pub golem_cooldown: u32,
    pub golem_speed: f64,
    pub immunity: u32,
    pub door_time: u32,
    pub fuse: u32,
    pub tier_bonus: f64,
    pub per_block: f64,
    pub max_distance: u32,
    pub per_press: f64,
    pub shot_cap: f64,
    pub guard_gain: f64,
    pub guard_cap: f64,
    pub extra_step: u32,
    pub extra_cap: u32,
    pub slow_gain: f64,
    pub slow_cap: f64,
    pub radius: f64,
    pub limit: u32,
    pub power: f64,
    pub interval: u32,
    pub range: f64,
    pub slow: f64,
    pub pierce: u32,
    pub spacing: u32,
    pub salvo: f64,
    pub multi: bool,
    pub delay: u32,
    pub repeat: f64,
    pub again: bool,
    pub period: u32,
    pub bonus: f64,
    pub window: u32,
    pub spawn_x: f64,
    pub spawn_y: f64,
    pub spawn_z: f64,
    pub height: f64,
    pub initial_move: bool,
    pub start: f64,
}
#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub active: u32,
    pub cooldown: u32,
    pub fuse: u32,
    pub armed: u32,
    pub used: u32,
    pub delay: u32,
    pub queue: u32,
    pub plate: u32,
    pub distance: u32,
    pub powered: u32,
    pub presses: u32,
    pub total: u32,
    pub chosen: u32,
    pub shot: u32,
    pub bursts: u32,
    pub blast: u32,
    pub pushed: u32,
    pub forced: u32,
    pub slow: f64,
    pub immunity: u32,
    pub guard: f64,
    pub pressed: u32,
    pub actions: u32,
    pub hits: u32,
}
pub fn boost(n: f64, cap: f64, per: f64) -> f64 {
    1. + n.max(0.).min(cap) * per
}
pub fn plate(level: f64, bonus: f64) -> f64 {
    1. + level * bonus
}
pub fn shot(count: f64, per: f64, cap: f64) -> f64 {
    1. + guard(count, per, cap)
}
pub fn guard(count: f64, per: f64, cap: f64) -> f64 {
    (count.max(0.) * per).min(cap)
}
pub fn slime(base: f64, count: f64, per: f64, cap: f64) -> f64 {
    (base.max(0.) + count.max(0.) * per).min(cap)
}
pub fn extra(count: u32, per: u32, cap: u32) -> u32 {
    (count / per.max(1)).min(cap)
}
pub fn mitigate(amount: f64, guard: f64) -> f64 {
    amount * (1. - guard)
}
pub fn step(distance: f64, speed: f64) -> f64 {
    distance.min(speed.max(0.01))
}
pub fn square(v: f64) -> f64 {
    v * v
}
pub fn distance(x: f64, z: f64) -> f64 {
    x * x + z * z
}
pub fn fire(power: f64, boost: f64, tier: f64, rate: f64) -> f64 {
    power * boost * tier * rate
}
pub fn scale(value: f64, ratio: f64) -> f64 {
    value * ratio
}
pub fn due(now: f64, gap: f64, index: f64) -> f64 {
    now + gap * index
}

impl Profile {
    pub fn circuit(&self) -> bool {
        (DUST..=GOLD).contains(&self.role)
    }
    pub fn plate(&self) -> bool {
        (WOOD..=GOLD).contains(&self.role)
    }
    pub fn allows(&self, direction: u32) -> bool {
        !(NORTH..=WEST).contains(&self.role) || self.role == direction
    }
    pub fn guard(&self, count: u32) -> f64 {
        guard(count.into(), self.guard_gain, self.guard_cap)
    }
    pub fn targets(&self, count: u32) -> u32 {
        self.limit
            .saturating_add(extra(count, self.extra_step, self.extra_cap))
    }
    pub fn attack(&self, dist: u32, tier: u32, count: u32) -> f64 {
        fire(
            self.power,
            boost(dist.into(), self.max_distance.into(), self.per_block),
            plate(tier.into(), self.tier_bonus),
            shot(count.into(), self.per_press, self.shot_cap),
        )
    }
}
