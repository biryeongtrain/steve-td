//! Water supply and expenditure use the Java tower's double precision and rounding order.
pub const SOURCE: u8 = 1;
pub const TANK: u8 = 2;
pub const SUPPORT: u8 = 3;
pub const HEALER: u8 = 4;
pub const SALMON: u8 = 5;
pub const COD: u8 = 6;
pub const EPS: f64 = 1e-9;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub role: u8,
    pub player: u32,
    pub order: u32,
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub initial: f64,
    pub health: f64,
    pub final_defense: bool,
    pub cap: f64,
    pub scale: f64,
    pub dry_damage: f64,
    pub dry_slow: f64,
    pub dry_loss: f64,
    pub income_scale: f64,
    pub empower: f64,
    pub effect: f64,
    pub cost_scale: f64,
    pub decay: f64,
    pub stop: f64,
    pub coefficient: f64,
    pub attack_cost: f64,
    pub splash: f64,
    pub radius: f64,
    pub splash_cost: f64,
    pub income_cost: f64,
    pub ability_cost: f64,
    pub buff_damage: f64,
    pub buff_speed: f64,
    pub buff_time: u32,
    pub support_radius: f64,
    pub support_interval: u32,
    pub heal: f64,
    pub heal_radius: f64,
    pub heal_interval: u32,
    pub reduction: f64,
    pub transfer_cap: f64,
    pub transfer_radius: f64,
    pub transfer_time: u32,
    pub transfer_cost: f64,
    pub supply_radius: f64,
    pub supply_interval: u32,
    pub supply: f64,
    pub opening: f64,
    pub recycle: bool,
    pub boost: f64,
    pub minimum: f64,
    pub threshold: f64,
    pub current: f64,
    pub current_radius: f64,
    pub current_count: u32,
    pub period: u32,
    pub duration: u32,
    pub copy: bool,
}

#[derive(Default, Clone, Copy, Debug, PartialEq)]
pub struct State {
    pub water: f64,
    pub action: u32,
    pub dry: u32,
    pub transfer: u32,
    pub spent: f64,
    pub charges: u32,
    pub tide: bool,
    pub power: f64,
    pub speed: f64,
    pub supplies: u32,
    pub bursts: u32,
    pub casts: u32,
    pub moves: u32,
}

pub fn root(water: f64, cap: f64, scale: f64) -> f64 {
    let cap = cap.max(EPS);
    (crate::end::scale(water, cap, cap) / scale.max(EPS)).sqrt()
}
pub fn stack(count: u32, decay: f64) -> f64 {
    let decay = decay.clamp(0., 1.);
    if count <= 1 || 1. - decay <= EPS {
        return 1.;
    }
    let n = f64::from(count);
    (1. - decay.powf(n)) / (n * (1. - decay))
}
pub fn supply(amount: f64, stack: f64, water: f64, cap: f64, stop: f64) -> f64 {
    let efficiency = ((stop - water) / (stop - cap).max(EPS)).clamp(0., 1.);
    (stop - water).max(0.).min(amount * stack * efficiency)
}
pub fn cost(amount: f64, empowered: bool, scale: f64) -> f64 {
    if empowered { amount * scale } else { amount }
}
pub fn tide(tick: u64, period: u32, duration: u32) -> bool {
    let period = u64::from(period);
    period > 0 && tick >= period && tick % period < u64::from(duration)
}
pub fn loss(hp: f64, max: f64, ratio: f64) -> f64 {
    hp - max * ratio
}
pub fn period(interval: u32, slow: f64) -> u32 {
    crate::rules::attack_period(f64::from(interval), 1. - slow, 1) as u32
}
pub fn share(amount: f64, cap: f64, n: u32) -> f64 {
    amount.min(cap) / f64::from(n.max(1))
}
pub fn charges(total: f64, threshold: f64) -> u32 {
    if threshold <= 0. {
        0
    } else {
        ((total + EPS) / threshold).floor() as u32
    }
}
pub fn mitigate(base: f64, reduction: f64) -> f64 {
    base * (1. - reduction).max(0.)
}
pub fn multiplier(coefficient: f64, income: f64, root: f64) -> f64 {
    1. + income * coefficient * root
}
impl Profile {
    pub fn soft_cap(&self) -> f64 {
        self.cap * self.boost
    }
    pub fn attack(&self) -> bool {
        matches!(self.role, TANK | SALMON | COD)
    }
    pub fn empowered(&self, water: f64) -> bool {
        water + EPS >= self.empower
    }
}
