//! Legion originals and their reserved illusion slots.
pub const GLOBAL: u32 = 13;
pub const SLIME: u32 = 5;
pub fn goat(role: u32) -> bool {
    (10..=12).contains(&role)
}
pub fn parrot(role: u32) -> bool {
    matches!(role, 8 | 9)
}
pub fn splash_role(role: u32) -> bool {
    matches!(role, 1 | 2 | 3 | 6 | 7)
}
#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u32,
    pub player: u32,
    pub reserve: bool,
    pub start: f64,
    pub order: u32,
    pub chosen: bool,
    pub count: u32,
    pub lifetime: u32,
    pub hp_ratio: f64,
    pub power_ratio: f64,
    pub range_ratio: f64,
    pub interval_scale: f64,
    pub offset: f64,
    pub aggro: i32,
    pub regen: f64,
    pub regen_time: u32,
    pub splash: f64,
    pub splash_radius: f64,
    pub stack_gain: f64,
    pub stack_cap: u32,
    pub aura: f64,
    pub duration: u32,
    pub limit: u32,
    pub bonus: f64,
    pub guard: f64,
    pub clone_bonus: f64,
    pub clone_guard: f64,
    pub spread: u32,
    pub budget: u32,
    pub trick: bool,
    pub heal: f64,
    pub merge: bool,
    pub blast: f64,
    pub radius: f64,
    pub visual: f64,
    pub every: u32,
    pub charisma: f64,
    pub extra: u32,
    pub depth: u32,
    pub child: f64,
    pub action: u32,
    pub regen_ticks: u32,
    pub anchor_x: i32,
    pub anchor_y: i32,
    pub anchor_z: i32,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct State {
    pub role: u32,
    pub active: u32,
    pub original: u32,
    pub copies: u32,
    pub generation: u32,
    pub materials: u32,
    pub total: u32,
    pub additional: u32,
    pub saved: u32,
    pub empowered: u32,
    pub attacks: u32,
    pub stacks: u32,
    pub regen: u32,
    pub cooldown: u32,
    pub bonus: f64,
    pub guard: f64,
    pub scale: f64,
    pub base: f64,
    pub amount: f64,
    pub interval: u32,
    pub expiry: u32,
    pub spawned: u32,
    pub queue: u32,
}
pub fn delay(index: u32, spread: u32, count: u32) -> u32 {
    let ticks = (f64::from(index) * f64::from(spread) / f64::from(count.max(1))).floor() as u32;
    ticks.saturating_add(u32::from(ticks > 0))
}
pub fn scale(value: f64, ratio: f64) -> f64 {
    value * ratio
}
pub fn health(value: f64, ratio: f64) -> f64 {
    (value * ratio).max(0.01)
}
pub fn period(value: f64, ratio: f64) -> u32 {
    ((value * ratio).ceil() as u32).max(1)
}
pub fn priority(value: f64, bonus: f64) -> f64 {
    value + bonus
}
pub fn power(stacks: u32, bonus: f64) -> f64 {
    1. + f64::from(stacks) * bonus
}
pub fn haste(base: f64, multiplier: f64) -> u32 {
    ((base / multiplier).ceil() as u32).max(1)
}
pub fn stack(stacks: u32, max: u32) -> u32 {
    stacks.saturating_add(1).min(max)
}
pub fn rescue(current: f64, max: f64, ratio: f64) -> f64 {
    (current + max * ratio).min(max)
}
pub fn proportion(current: f64, remaining: f64, total: f64) -> f64 {
    current * remaining / total
}
pub fn outgoing(base: f64, scale: f64, empowered: f64) -> f64 {
    base * scale * empowered
}
pub fn visual(base: f64, count: u32, per: f64) -> f64 {
    base * (1. + f64::from(count) * per)
}
pub fn inside(x: f64, y: f64, z: f64, r: f64) -> bool {
    x * x + y * y + z * z <= r * r
}
pub fn factor(wanted: f64, current: f64) -> f64 {
    if current > 0. { wanted / current } else { 1. }
}
// Java DoubleStream.sum uses a compensated sum, including correction on the last addition.
pub fn sum(values: impl Iterator<Item = f64>) -> f64 {
    let (mut total, mut err) = (0., 0.);
    for value in values {
        let adjusted = value - err;
        let next = total + adjusted;
        err = (next - total) - adjusted;
        total = next;
    }
    total - err
}
