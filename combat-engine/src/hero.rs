//! Party combat profiles. Equipment ownership, quest offers and inventory are kept in Fabric.
pub const HERO: u32 = 0;
pub const KNIGHT: u32 = 1;
pub const ARCHER: u32 = 2;
pub const MAGE: u32 = 3;
pub const PRIEST: u32 = 4;
pub const ROGUE: u32 = 5;
pub const BARD: u32 = 6;
pub const SWORD: u32 = 1;
pub const GREATSWORD: u32 = 2;
pub const LONGBOW: u32 = 3;
pub const STAFF: u32 = 4;
pub const TOME: u32 = 5;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub role: u32,
    pub owner: u32,
    pub level: u32,
    pub start: f64,
    pub points: u32,
    pub flat: f64,
    pub damage_gain: f64,
    pub heal_gain: f64,
    pub hp_gain: f64,
    pub armor_hp: f64,
    pub armor_guard: f64,
    pub focus: f64,
    pub focus_cap: f64,
    pub weapon: u32,
    pub skill: u32,
    pub weapon_damage: f64,
    pub rate: f64,
    pub strength: f64,
    pub maximum: f64,
    pub range: f64,
    pub period: u32,
    pub priority: f64,
    pub income_bonus: f64,
    pub legend: f64,
    pub legend_hp: f64,
    pub allies: u32,
    pub party_every: u32,
    pub party_rate: f64,
    pub party_radius: f64,
    pub party_limit: u32,
    pub slash_every: u32,
    pub slash_rate: f64,
    pub length: f64,
    pub width: f64,
    pub slash_limit: u32,
    pub joint_every: u32,
    pub guard: f64,
    pub bash_every: u32,
    pub bash: f64,
    pub bash_time: u32,
    pub shield_radius: f64,
    pub shield: f64,
    pub shield_time: u32,
    pub boss: f64,
    pub income: f64,
    pub pierce_every: u32,
    pub pierce: f64,
    pub mark: f64,
    pub mark_time: u32,
    pub splash: f64,
    pub splash_radius: f64,
    pub slow: f64,
    pub slow_time: u32,
    pub empower_every: u32,
    pub empower: f64,
    pub extend: f64,
    pub heal: f64,
    pub heal_every: u32,
    pub heal_guard: f64,
    pub heal_time: u32,
    pub second: f64,
    pub threshold: f64,
    pub execute: f64,
    pub combo_every: u32,
    pub combo: f64,
    pub haste: f64,
    pub haste_time: u32,
    pub aura: f64,
    pub speed: f64,
    pub song: f64,
    pub encore_every: u32,
    pub encore_speed: f64,
    pub encore_damage: f64,
    pub encore_time: u32,
    pub support: u32,
    pub magic: bool,
    pub direction_x: f64,
    pub direction_z: f64,
}
#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub attacks: u32,
    pub augment: u32,
    pub pulses: u32,
    pub cooldown: u32,
    pub power: f64,
    pub interval: u32,
    pub speed: f64,
    pub bonus: f64,
    pub guard: f64,
    pub focus: f64,
    pub healed: f64,
    pub heals: u32,
    pub shots: u32,
    pub secondary: u32,
    pub party: u32,
    pub slashes: u32,
    pub previous: u32,
    pub defended: f64,
    pub slow: f64,
    pub fatigue: f64,
    pub mark: f64,
    pub damage: f64,
    pub deaths: u32,
    pub hits: u32,
}
#[derive(Default, Clone, Copy, Debug)]
pub struct Enemy {
    pub income: bool,
    pub boss: bool,
    pub order: u32,
}

pub fn gain(points: f64, per: f64) -> f64 {
    1. + points.max(0.) * per
}
pub fn focus(count: f64, ratio: f64, cap: f64) -> f64 {
    ((count - 1.).max(0.) * ratio).min(cap)
}
pub fn absorb(damage: f64, focus: f64, guard: f64, portion: f64) -> f64 {
    damage * (1. - focus) * (1. - guard * portion)
}
pub fn vital(base: f64, bonus: f64, multiplier: f64) -> f64 {
    (base + bonus.max(0.)) * multiplier
}
pub fn fraction(hp: f64, max: f64) -> f64 {
    hp / max.max(1.)
}
pub fn interval(base: i32, reduction: i32) -> i32 {
    (base - reduction).max(1)
}
pub fn edge(base: f64, rate: f64, legend: f64) -> f64 {
    base * rate * legend
}
pub fn extra(max: f64, weapon: f64, rate: f64, legend: f64) -> f64 {
    (max * 0.01).min(weapon * rate * legend * 2.)
}
pub fn scale(base: f64, multiplier: f64) -> f64 {
    base * multiplier
}
pub fn pierce(base: f64, primary: f64, ratio: f64, secondary: f64) -> f64 {
    base / primary.max(0.01) * ratio * secondary
}
pub fn along(forward: f64, lateral: f64, length: f64, width: f64) -> bool {
    forward >= 0. && forward <= length && lateral.abs() <= width / 2.
}
pub fn distance(x: f64, y: f64, z: f64) -> f64 {
    x * x + y * y + z * z
}
pub fn share(base: f64, portion: f64) -> f64 {
    base * portion
}
pub fn square(radius: f64) -> f64 {
    radius * radius
}
pub fn boost(base: f64, ratio: f64) -> f64 {
    base * (1. + ratio)
}
pub fn every(n: u32, cycle: u32) -> bool {
    cycle > 0 && n.is_multiple_of(cycle)
}

impl Profile {
    pub fn armor_share(&self) -> f64 {
        if self.role == HERO { 1. } else { 0.5 }
    }
    pub fn health(&self, base: f64) -> f64 {
        let hp = vital(
            base,
            self.armor_hp * self.armor_share(),
            gain(self.points.into(), self.hp_gain),
        );
        if self.role == HERO {
            hp * self.maximum * (1. + self.legend_hp)
        } else {
            hp
        }
    }
    pub fn outgoing(&self, amount: f64) -> f64 {
        amount * gain(self.points.into(), self.damage_gain)
    }
    pub fn archer(&self, target: Enemy) -> f64 {
        let mut b = if target.boss { self.boss } else { 0. };
        if target.income {
            b += self.income;
        }
        1. + b
    }
    pub fn strike(&self, base: f64, raw: f64, n: u32, target: Option<(Enemy, f64, f64)>) -> f64 {
        let mut damage = base;
        if self.role == HERO {
            damage = edge(
                base * (self.weapon_damage / raw.max(0.01)),
                self.rate,
                self.legend,
            );
            if self.weapon == SWORD && self.skill >= 5 && every(n, 5) {
                damage *= 2.2 * self.strength;
            }
        }
        if let Some((e, hp, max)) = target {
            let f = fraction(hp, max);
            match self.role {
                HERO => {
                    if self.weapon == GREATSWORD && self.skill >= 3 && f <= 0.25 {
                        damage = boost(damage, 0.35 * self.strength);
                    }
                    if self.weapon == LONGBOW && self.skill >= 5 {
                        damage +=
                            extra(max, self.weapon_damage, self.rate, self.legend) * self.strength;
                    }
                    if e.income && matches!(self.weapon, SWORD | LONGBOW) {
                        damage = boost(damage, self.income_bonus);
                    }
                }
                ARCHER => damage *= self.archer(e),
                ROGUE if f <= self.threshold => damage = boost(damage, self.execute),
                _ => {}
            }
        }
        damage.max(0.)
    }
}
