//! Adversary fox forms, rival scaling and the order of combat arithmetic in the server.
pub const BASE: u8 = 1;
pub const BREEZE: u8 = 2;
pub const GOLDEN_FANG: u8 = 3;
pub const SHIELD_BEARER: u8 = 4;
pub const BELL_KEEPER: u8 = 5;
pub const BEACON_KEEPER: u8 = 6;
pub const OMINOUS_HEXER: u8 = 7;
pub const TRACKER: u8 = 8;
pub const FIREWORK_PIERCER: u8 = 9;
pub const BIG_GAME_TRACKER: u8 = 10;
pub const ECHO_FOX: u8 = 11;
pub const MACE_EXECUTIONER: u8 = 12;
pub const SCULK_CORE: u8 = 13;

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u8,
    pub player: u32,
    pub copy: bool,
    pub start: f64,
    pub form: f64,
    pub reduction: f64,
    pub opening: f64,
    pub base_hp: f64,
    pub entity_cap: f64,
    pub score: u32,
    pub order: u32,
    pub team: bool,
    pub score_bonus: f64,
    pub score_cap: f64,
    pub focus_step: f64,
    pub focus_cap: f64,
    pub splash: f64,
    pub evolved: f64,
    pub radius: f64,
    pub count: u32,
    pub breeze: u32,
    pub breeze_ratio: f64,
    pub golden: u32,
    pub golden_ratio: f64,
    pub counter: f64,
    pub counter_cd: u32,
    pub pierce_cap: u32,
    pub pierce_income: f64,
    pub pierce_wave: f64,
    pub pierce2: f64,
    pub pierce3: f64,
    pub pierce4: f64,
    pub pierce5: f64,
    pub pierce6: f64,
    pub pierce7: f64,
    pub pierce8: f64,
    pub big_income: f64,
    pub big_wave: f64,
    pub big2: f64,
    pub big3: f64,
    pub echo_max: u32,
    pub echo_step: f64,
    pub focus_time: u32,
    pub break_ratio: f64,
    pub sweep: f64,
    pub sweep_count: u32,
    pub sweep_radius: f64,
    pub mace2: f64,
    pub mace3: f64,
    pub mace4: f64,
    pub mace5: f64,
    pub delay: u32,
    pub blast: f64,
    pub blast_limit: u32,
    pub recoil: f64,
    pub floor: f64,
    pub heal: f64,
    pub enhanced: f64,
    pub heal_cap: f64,
    pub interval: u32,
    pub duration: u32,
    pub weaken: f64,
    pub fatigue: f64,
    pub vulnerable: f64,
    pub heal_interval: u32,
    pub heal_radius: f64,
    pub heal_ratio: f64,
    pub heal_count: u32,
    pub heal_offset: u32,
    pub scan_offset: u32,
    pub multiple: u32,
    pub match_bonus: f64,
    pub match_time: u32,
    pub match_heal: f64,
    pub health_ratio: f64,
    pub health_cap: f64,
    pub damage_ratio: f64,
    pub damage_cap: f64,
    pub finale_duration: u32,
    pub extra: u32,
    pub secondary: f64,
    pub finale_power: f64,
    pub finale_health: f64,
    pub adapt: bool,
}

#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct State {
    pub score: u32,
    pub earned: u32,
    pub credited: u32,
    pub bonus: f64,
    pub absorbed_hp: f64,
    pub absorbed_power: f64,
    pub healed: f64,
    pub buff: f64,
    pub finale: u32,
    pub golden: u32,
    pub echo: u32,
    pub spyglass: u32,
    pub shield: u32,
    pub channel: u32,
    pub streak: u32,
    pub received: f64,
    pub pending: u32,
    pub strikes: u32,
    pub blasts: u32,
    pub weakness: f64,
    pub fatigue: f64,
    pub taken: f64,
    pub restores: u32,
    pub explosions: u32,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Rival {
    pub player: u32,
    pub points: u32,
    pub enhanced: bool,
}

pub fn absorb(current: f64, start: f64, limit: f64, rival: f64, ratio: f64) -> f64 {
    (start * limit)
        .max(0.)
        .min(current + (rival * ratio).max(0.))
}
pub fn resolve(amount: f64, form: f64, bonus: f64, finale: f64, absorbed: f64) -> f64 {
    let base = form * (1. + bonus) * finale;
    let factor = if base > 0. { 1. + absorbed / base } else { 1. };
    amount * (1. + bonus) * finale * factor
}
pub fn post(score: u32, per: f64, cap: f64) -> f64 {
    (f64::from(score) * per).min(cap)
}
pub fn focus(n: u32, per: f64, cap: f64) -> f64 {
    (f64::from(n.saturating_sub(1)) * per).min(cap)
}
pub fn mitigate(damage: f64, reduction: f64, focus: f64) -> f64 {
    damage * (1. - reduction).max(0.) * (1. - focus).max(0.)
}
pub fn recoil(hp: f64, max: f64, ratio: f64, floor: f64) -> f64 {
    let max = max.max(0.);
    (max * ratio).min(hp - max * floor).max(0.)
}
pub fn heal(hp: f64, max: f64, used: f64, ratio: f64, cap: f64) -> f64 {
    let max = max.max(0.);
    (max * ratio)
        .min((max - hp.max(0.)).min(max * cap - used.max(0.)))
        .max(0.)
}
pub fn growth(round: i32, rate: f64) -> f64 {
    1. + rate * f64::from(round.max(1) - 1)
}
pub fn armor(round: i32, step: i32) -> i32 {
    (round.max(1) - 1) / step.max(1)
}
pub fn echo(n: u32, max: u32, step: f64) -> f64 {
    1. + f64::from(n.min(max)) * step
}
pub fn broken(lost: f64, max: f64, ratio: f64) -> bool {
    lost + 1e-9 >= max * ratio
}
pub fn scale(value: f64, ratio: f64) -> f64 {
    value * ratio
}
impl Profile {
    pub fn evolved(&self) -> bool {
        matches!(
            self.role,
            GOLDEN_FANG
                | SHIELD_BEARER
                | BEACON_KEEPER
                | OMINOUS_HEXER
                | FIREWORK_PIERCER
                | BIG_GAME_TRACKER
                | MACE_EXECUTIONER
                | SCULK_CORE
        )
    }
    pub fn splash_role(&self) -> bool {
        matches!(
            self.role,
            BASE | GOLDEN_FANG
                | SHIELD_BEARER
                | BELL_KEEPER
                | BEACON_KEEPER
                | OMINOUS_HEXER
                | TRACKER
                | BIG_GAME_TRACKER
                | ECHO_FOX
        )
    }
    pub fn bonus(&self, score: u32) -> f64 {
        if self.evolved() {
            post(score, self.score_bonus, self.score_cap)
        } else {
            0.
        }
    }
    pub fn amount(&self, base: f64, s: State) -> f64 {
        resolve(
            base,
            self.form,
            self.bonus(s.score),
            if self.evolved() {
                1. + self.finale_power
            } else {
                1.
            },
            s.absorbed_power,
        )
    }
    pub fn line(&self) -> [f64; 7] {
        [
            self.pierce2,
            self.pierce3,
            self.pierce4,
            self.pierce5,
            self.pierce6,
            self.pierce7,
            self.pierce8,
        ]
    }
    pub fn streak(&self, hits: u32) -> f64 {
        [1., self.mace2, self.mace3, self.mace4, self.mace5][hits.min(4) as usize]
    }
}
