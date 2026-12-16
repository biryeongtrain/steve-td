//! End tower transfers keep raw contributions until scaling and preserve Java's floating-point order.
pub const CORE: u8 = 0;
pub const SHULKER: u8 = 1;
pub const CRYSTAL: u8 = 2;

#[derive(Clone, Copy, Default, Debug)]
pub struct Stack {
    pub step: u32,
    pub bonus: f64,
    pub cap: f64,
}
impl Stack {
    pub fn value(self, count: u32) -> f64 {
        stack(count.into(), self.step.into(), self.bonus, self.cap)
    }
}
#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub owner: u32,
    pub kind: u8,
    pub tier: u32,
    pub temporary: bool,
    pub frozen: bool,
    pub reduction: f64,
    pub duration: u32,
    pub complete_heal: f64,
    pub pulse: f64,
    pub hp_round: f64,
    pub hp_keep: f64,
    pub damage_round: f64,
    pub damage_keep: f64,
    pub hp_threshold: f64,
    pub hp_scale: f64,
    pub damage_threshold: f64,
    pub damage_scale: f64,
    pub evolve: f64,
    pub dragon_damage: f64,
    pub dragon_range: f64,
    pub splash_ratio: f64,
    pub speed_step: u32,
    pub speed_ticks: u32,
    pub speed_cap: u32,
    pub speed_min: u32,
    pub round_step: u32,
    pub round_ticks: u32,
    pub radius_step: f64,
    pub radius_cap: f64,
    pub mine_radius: f64,
    pub mine_ratio: f64,
    pub mine_limit: usize,
    pub per_charge: u32,
    pub growth: f64,
    pub period: u32,
    pub shots: u32,
    pub gap: u32,
    pub length: f64,
    pub width: f64,
    pub breath_ratio: f64,
    pub targets: usize,
    pub shulkers: u32,
    pub crystals: u32,
    pub completed: u32,
    pub permanent_health: f64,
    pub permanent_damage: f64,
    pub round_health: f64,
    pub round_damage: f64,
    pub stored_damage: f64,
    pub box_x: f64,
    pub box_y: f64,
    pub box_z: f64,
    pub order: u32,
    pub source_max: f64,
    pub initial_dragon: bool,
    pub splash: [u32; 5],
    pub steal: Stack,
    pub armor: Stack,
    pub regen: Stack,
    pub reach: Stack,
}

// Positive-domain fdlibm log1p. Java's Horner evaluation and split log(2) summation
// matter for bitwise parity. libm 0.2.16 groups the terms differently.
// Coefficients and method from fdlibm s_log1p.c (also distributed with libm):
// Copyright (C) 1993 by Sun Microsystems, Inc. All rights reserved.
// Developed at SunPro, a Sun Microsystems, Inc. business.
// Permission to use, copy, modify, and distribute this
// software is freely granted, provided that this notice
// is preserved.
fn positive_log1p(x: f64) -> f64 {
    const HI: f64 = f64::from_bits(0x3fe62e42fee00000);
    const LO: f64 = f64::from_bits(0x3dea39ef35793c76);
    const COEFF: [u64; 7] = [
        0x3fe5555555555593,
        0x3fd999999997fa04,
        0x3fd2492494229359,
        0x3fcc71c51d8e78af,
        0x3fc7466496cb03de,
        0x3fc39a09d078c69f,
        0x3fc2f112df3e5244,
    ];
    let high = x.to_bits() >> 32;
    if !x.is_finite() || high < 0x3c90_0000 {
        return x;
    }
    if high < 0x3e20_0000 {
        return x - x * x * 0.5;
    }
    let (f, k, correction, tiny) = if high < 0x3fda_827a {
        (x, 0., 0., false)
    } else {
        let large = high >= 0x4340_0000;
        let sum = if large { x } else { 1. + x };
        let exponent = (sum.to_bits() >> 52) as i32 - 1023;
        let c = if large {
            0.
        } else if exponent > 0 {
            1. - (sum - x)
        } else {
            x - (sum - 1.)
        };
        let mantissa = sum.to_bits() & ((1u64 << 52) - 1);
        let leading = mantissa >> 32;
        let halve = leading >= 0x6a09e;
        let normalized = f64::from_bits(mantissa | ((1023 - u64::from(halve)) << 52));
        (
            normalized - 1.,
            f64::from(exponent + i32::from(halve)),
            c / sum,
            leading == 0 || leading > 0xffffc,
        )
    };
    let half = 0.5 * f * f;
    let tail = k * LO + correction;
    if tiny {
        if f == 0. {
            return k * HI + tail;
        }
        let remainder = half * (1. - (2. / 3.) * f);
        return if k == 0. {
            f - remainder
        } else {
            k * HI - ((remainder - tail) - f)
        };
    }
    let s = f / (2. + f);
    let z = s * s;
    let r = COEFF
        .into_iter()
        .rev()
        .fold(0., |rest, bits| z * (f64::from_bits(bits) + rest));
    let low = s * (half + r);
    if k == 0. {
        f - (half - low)
    } else {
        k * HI - ((half - (low + tail)) - f)
    }
}

pub fn scale(raw: f64, threshold: f64, scale: f64) -> f64 {
    if raw <= 0. || threshold <= 0. || scale < 0. || !raw.is_finite() {
        0.
    } else if raw <= threshold {
        raw
    } else if scale == 0. {
        threshold
    } else {
        threshold + scale * positive_log1p((raw - threshold) / scale)
    }
}

pub fn fraction(elapsed: f64, duration: f64) -> f64 {
    (elapsed / duration.max(1.)).min(1.)
}
pub fn rollback(total: f64, gain: f64, ratio: f64) -> f64 {
    (total - gain * ratio).max(0.)
}
pub fn stack(count: f64, step: f64, bonus: f64, cap: f64) -> f64 {
    ((count / step.max(1.)).floor() * bonus).min(cap)
}
pub fn reduction(
    stacks: f64,
    step: f64,
    ticks: f64,
    cap: f64,
    completed: f64,
    round_step: f64,
    round_ticks: f64,
) -> f64 {
    stack(stacks, step, ticks, cap) + stack(completed, round_step, round_ticks, i32::MAX.into())
}
pub fn damage(base: f64, bonus: f64, current: f64) -> f64 {
    if base > 0. {
        current * (1. + bonus / base)
    } else {
        current
    }
}
pub fn mitigate(hit: f64, reduction: f64) -> f64 {
    hit * (1. - reduction).max(0.)
}
pub fn radius(steps: f64, per: f64, cap: f64) -> f64 {
    (steps * per).min(cap)
}
pub fn inside(x: f64, z: f64, dx: f64, dz: f64, length: f64, width: f64) -> bool {
    let forward = x * dx + z * dz;
    let side = x * dz - z * dx;
    dx * dx + dz * dz > 0. && forward >= 0. && forward <= length && side.abs() <= width / 2.
}
pub fn duration(ticks: f64, multiplier: f64) -> f64 {
    (ticks * multiplier).ceil().clamp(1., i32::MAX.into())
}

#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub shulkers: u32,
    pub crystals: u32,
    pub completed: u32,
    pub permanent_health: f64,
    pub round_health: f64,
    pub permanent_damage: f64,
    pub round_damage: f64,
    pub progress: f64,
    pub dragon: bool,
    pub attack: f64,
    pub range: f64,
    pub interval: u32,
    pub splash: f64,
    pub mines: usize,
    pub charged: bool,
    pub breaths: u32,
    pub reduction: f64,
    pub steal: f64,
    pub regen: f64,
}
impl Profile {
    pub fn starting(self) -> State {
        State {
            shulkers: self.shulkers,
            crystals: self.crystals,
            completed: self.completed,
            permanent_health: self.permanent_health,
            round_health: self.round_health,
            permanent_damage: self.permanent_damage,
            round_damage: self.round_damage,
            dragon: self.initial_dragon,
            reduction: self.reduction,
            ..Default::default()
        }
    }
    pub fn max_health(self, s: State, base: f64) -> f64 {
        if self.frozen || self.kind != CORE {
            base
        } else {
            base + scale(
                s.permanent_health + s.round_health,
                self.hp_threshold,
                self.hp_scale,
            )
        }
    }
    pub fn effective_attack(self, s: State, base: f64, current: f64) -> f64 {
        if self.frozen {
            return if base <= 0. {
                self.stored_damage
            } else {
                current * self.stored_damage / base
            };
        }
        let permanent = scale(s.permanent_damage, self.damage_threshold, self.damage_scale);
        let total = scale(
            s.permanent_damage + s.round_damage,
            self.damage_threshold,
            self.damage_scale,
        );
        damage(base, permanent + (total - permanent).max(0.), current)
    }
    pub fn refresh(self, s: &mut State, base: crate::battle::Stats, maximum: f64) {
        if !self.frozen {
            s.dragon = maximum >= self.evolve;
        }
        let bonus = if s.dragon { self.dragon_range } else { 0. };
        s.range = if self.frozen {
            base.range
        } else {
            base.range + self.reach.value(s.crystals) + bonus
        };
        let ticks = reduction(
            s.crystals.into(),
            self.speed_step.into(),
            self.speed_ticks.into(),
            self.speed_cap.into(),
            s.completed.into(),
            self.round_step.into(),
            self.round_ticks.into(),
        );
        s.interval = if self.frozen {
            base.interval
        } else {
            base.interval
                .saturating_sub(ticks as u32)
                .max(self.speed_min)
                .max(1)
        };
        s.attack = self.effective_attack(*s, base.damage, base.damage);
        s.steal = self.steal.value(s.shulkers);
        s.regen = self.regen.value(s.shulkers);
        s.reduction = self.armor.value(s.shulkers);
        let unlocked = self
            .splash
            .iter()
            .filter(|t| **t > 0 && s.crystals >= **t)
            .count();
        s.splash = radius(unlocked as f64, self.radius_step, self.radius_cap);
    }
}
