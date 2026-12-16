//! Dream stacks, persistent effects and owner-specific absorption.
pub const DUST: u8 = 1;
pub const WALKER: u8 = 2;
pub const LULLABY: u8 = 3;
pub const NIGHTMARE: u8 = 4;
pub const SUCCUBUS: u8 = 5;

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u8,
    pub player: u32,
    pub copy: bool,
    pub initial: f64,
    pub base: f64,
    pub maximum: u32,
    pub duration: u32,
    pub sleep: u32,
    pub rest: u32,
    pub immunity: u32,
    pub spread: u32,
    pub radius: f64,
    pub power: f64,
    pub haste: f64,
    pub slow: f64,
    pub fatigue: f64,
    pub amp: f64,
    pub threshold: f64,
    pub wake: f64,
    pub self_threshold: f64,
    pub self_wake: f64,
    pub executions: u32,
    pub steal: f64,
    pub health_gain: f64,
    pub every: u32,
    pub minimum: u32,
    pub nightmare: f64,
    pub guard: f64,
    pub counter: u32,
    pub counter_delay: u32,
    pub pulse: u32,
    pub range: f64,
    pub friends: u32,
    pub enemies: u32,
    pub attack_interval: u32,
    pub attack_ratio: f64,
    pub lucid: bool,
    pub lucid_bonus: f64,
    pub depth: u32,
    pub infection_count: u32,
    pub infection_duration: u32,
    pub infection_range: f64,
    pub walk_interval: u32,
    pub walk_count: u32,
    pub walk_ratio: f64,
    pub absorbed: u32,
    pub stored_damage: f64,
    pub stored_health: f64,
}
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct State {
    pub stacks: u32,
    pub left: u32,
    pub sleep: u32,
    pub immunity: u32,
    pub times: u32,
    pub lost: f64,
    pub depth: u32,
    pub progress: u32,
    pub power: f64,
    pub haste: f64,
    pub slow: f64,
    pub fatigue: f64,
    pub action: u32,
    pub attacks: u32,
    pub self_damage: f64,
    pub absorbed: u32,
    pub stored_damage: f64,
    pub stored_health: f64,
    pub wakes: u32,
    pub executions: u32,
    pub spreads: u32,
    pub walks: u32,
    pub pulses: u32,
}
pub fn stack(old: u32, amount: u32, max: u32) -> u32 {
    old.saturating_add(amount).min(max)
}
pub fn wake(lost: f64, hp: f64, threshold: f64) -> bool {
    lost + 1e-9 >= hp * threshold
}
pub fn effect(n: u32, per: f64, factor: f64) -> f64 {
    f64::from(n) * per * factor
}
pub fn bonus(lost: f64, scale: f64) -> f64 {
    lost * scale
}
pub fn power(damage: f64, bonus: f64) -> f64 {
    damage * (1. + bonus)
}
pub fn guard(damage: f64, reduction: f64) -> f64 {
    damage * (1. - reduction.clamp(0., 0.95))
}
pub fn due(n: u32, every: u32) -> bool {
    n.is_multiple_of(every.max(1))
}
pub fn absorb(value: f64, ratio: f64) -> f64 {
    value.max(0.) * ratio
}
pub fn attack(base: f64, extra: f64) -> f64 {
    base + extra
}
pub fn execute(hp: f64) -> f64 {
    hp * 1000.
}
impl State {
    pub fn clear(&mut self) {
        self.stacks = 0;
        self.left = 0;
        self.sleep = 0;
        self.lost = 0.;
        self.progress = 0;
        self.depth = 0;
    }
    pub fn begin(&mut self, ticks: u32, depth: u32) {
        self.sleep = ticks;
        self.times += 1;
        self.lost = 0.;
        self.progress = 0;
        self.depth = depth;
    }
    pub fn add(&mut self, p: Profile, amount: u32, monster: bool) -> bool {
        if self.sleep > 0 || self.immunity > 0 || amount == 0 {
            return false;
        }
        let old = self.stacks;
        self.stacks = stack(old, amount, p.maximum);
        self.left = p.duration;
        if self.stacks >= p.maximum && (monster || !p.lucid) {
            self.begin(if monster { p.sleep } else { p.rest }, 0);
        }
        self.stacks != old || self.sleep > 0
    }
}
