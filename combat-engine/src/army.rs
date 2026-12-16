//! Army rank and end-of-wave arithmetic. Keep rounding in Java's order.

#[derive(Clone, Copy, Default, Debug)]
pub struct Profile {
    pub player: u32,
    pub kind: u32,
    pub ranks: bool,
    pub service: u32,
    pub initial_hp: f64,
    pub copy: bool,
    pub corporal: u32,
    pub sergeant: u32,
    pub staff: u32,
    pub first: f64,
    pub second: f64,
    pub third: f64,
    pub corporal_bonus: f64,
    pub sergeant_bonus: f64,
    pub staff_bonus: f64,
    pub haste: f64,
    pub command_radius: f64,
    pub command_cap: f64,
    pub command_step: u32,
    pub next_scan: i32,
    pub medal: f64,
    pub rate: f64,
    pub radius: f64,
    pub reduction: f64,
    pub splash: f64,
    pub area: f64,
    pub discharge: u32,
    pub medal_gain: f64,
    pub refund_bonus: f64,
    pub base_refund: f64,
    pub promotion: u32,
    pub required: u32,
    pub veteran: f64,
    pub ticket: bool,
    pub x: i32,
    pub z: i32,
}
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct State {
    pub service: u32,
    pub rank: u32,
    pub gain: u32,
    pub after: u32,
    pub retire: bool,
    pub kills: u32,
    pub promoted: bool,
    pub veteran: u32,
    pub shots: u32,
    pub power: f64,
    pub speed: f64,
    pub medal: f64,
    pub refund: f64,
    pub ticket: bool,
}
pub fn rank(service: u32, a: u32, b: u32, c: u32) -> u32 {
    if service >= c {
        3
    } else if service >= b {
        2
    } else {
        u32::from(service >= a)
    }
}
pub fn service(value: i32, gain: i32) -> i32 {
    value.wrapping_add(gain).max(0)
}
pub fn gain(value: f64) -> i32 {
    (value.max(0.).round() as i64) as i32
}
pub fn damage(base: f64, rank: f64, medals: f64) -> f64 {
    base * rank * (1. + medals)
}
pub fn medal(raw: f64, cap: f64, bonus: f64) -> f64 {
    raw.min(cap) * bonus
}
pub fn guard(amount: f64, reduction: f64) -> f64 {
    amount * (1. - reduction)
}
pub fn power(amount: f64, scale: f64) -> f64 {
    amount * scale
}
pub fn refund(ratio: f64, bonus: f64) -> f64 {
    let base = ratio.clamp(0., 1.);
    base + (1. - base) * bonus.clamp(0., 1.)
}
pub fn within(dx: f64, dz: f64, radius: f64) -> bool {
    dx * dx + dz * dz <= radius * radius
}
pub fn advance(old: i32, required: i32) -> i32 {
    let next = old.wrapping_add(1);
    if next >= required { 0 } else { next }
}
pub fn ticket(held: bool, previous: i32, round: i32) -> bool {
    !held && previous != round
}

impl Profile {
    pub fn rated(&self) -> bool {
        self.ranks && !self.copy
    }
    pub fn rank(&self, service: u32) -> u32 {
        rank(service, self.corporal, self.sergeant, self.staff)
    }
    pub fn threshold(&self, rank: u32) -> u32 {
        match rank {
            1 => self.corporal,
            2 => self.sergeant,
            3 => self.staff,
            _ => 0,
        }
    }
    pub fn multiplier(&self, rank: u32) -> f64 {
        if !self.rated() {
            return 1.;
        }
        match rank {
            1 => self.first,
            2 => self.second,
            3 => self.third,
            _ => 1.,
        }
    }
    pub fn bonus(&self, rank: u32) -> f64 {
        match rank {
            1 => self.corporal_bonus,
            2 => self.sergeant_bonus,
            3 => self.staff_bonus,
            _ => 0.,
        }
    }
}
