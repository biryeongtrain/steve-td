//! Demon lord spells use the aim point, obstacle clip and safe landing supplied by the host.
//! A skill altar is a spell on an existing hero, never a second attacker.
use crate::spatial::Position;

pub fn segment(x: f64, z: f64, ax: f64, az: f64, bx: f64, bz: f64) -> f64 {
    let dx = bx - ax;
    let dz = bz - az;
    let length = dx * dx + dz * dz;
    let t = if length <= 1e-6 {
        0.0
    } else {
        (((x - ax) * dx + (z - az) * dz) / length).clamp(0.0, 1.0)
    };
    let sx = x - (ax + dx * t);
    let sz = z - (az + dz * t);
    (sx * sx + sz * sz).sqrt()
}

pub fn drain(dealt: f64, hp: f64, ratio: f64, cap: f64) -> f64 {
    (dealt.max(0.0) * ratio).min(hp.max(0.0) * cap)
}

pub fn chop(base: f64, multiplier: f64, health_ratio: f64, bonus: f64) -> f64 {
    base * multiplier * (1.0 + (1.0 - health_ratio).clamp(0.0, 1.0) * bonus)
}

pub fn grip(hp: f64, max: f64, base: f64, missing: f64, multiplier: f64) -> f64 {
    (base + (max - hp).max(0.0) * missing) * multiplier
}

pub fn explosion(hp: f64, fraction: f64, area: f64, multiplier: f64) -> f64 {
    hp * fraction + area * multiplier
}

pub fn pull(distance: f64, radius: f64, strength: f64) -> f64 {
    if distance < 0.6 {
        0.0
    } else {
        strength * (0.45 + 0.55 * (distance / radius).min(1.0))
    }
}

pub const SLAM: f64 = 1.6;
pub fn waves(max: i32, spacing: f64, open: f64) -> i32 {
    // Same half-block allowance and expression order as the Java clip test.
    let mut lo = 0;
    let mut hi = max.max(0);
    while lo < hi {
        let middle = hi - (hi - lo) / 2;
        if SLAM + spacing * f64::from(middle) <= open + 0.5 {
            lo = middle;
        } else {
            hi = middle - 1;
        }
    }
    lo
}

pub fn direction(x: f64, z: f64) -> Position {
    let sq = x * x + z * z;
    if sq < 1e-6 {
        Position {
            x: 0.0,
            y: 0.0,
            z: 1.0,
        }
    } else {
        let len = sq.sqrt();
        Position {
            x: x / len,
            y: 0.0,
            z: z / len,
        }
    }
}

pub fn inside_cone(
    look_x: f64,
    look_z: f64,
    x: f64,
    z: f64,
    cos: f64,
    normalize_again: bool,
) -> bool {
    let mut dir = direction(x, z);
    if normalize_again {
        dir = direction(dir.x, dir.z);
    }
    look_x * dir.x + look_z * dir.z >= cos
}

pub fn along(origin: Position, look: Position, distance: f64) -> Position {
    Position {
        x: origin.x + look.x * distance,
        y: origin.y,
        z: origin.z + look.z * distance,
    }
}

#[derive(Clone, Copy, Debug)]
pub enum Effect {
    Wave {
        range: f64,
        cosine: f64,
        knockback: f64,
    },
    Wings {
        radius: f64,
        leap: f64,
        knockback: f64,
    },
    Dash {
        radius: f64,
        distance: f64,
        stun: u32,
        lift: f64,
    },
    Bombard {
        radius: f64,
        distance: f64,
        delay: u32,
        jump: f64,
    },
    Barrier {
        ratio: f64,
        duration: u32,
    },
    Brand {
        radius: f64,
        distance: f64,
        duration: u32,
        interval: u32,
        bonus: f64,
    },
    Drain {
        range: f64,
        width: f64,
        root: u32,
        ratio: f64,
        cap: f64,
    },
    Dread {
        radius: f64,
        duration: u32,
        slow: f64,
        knockback: f64,
    },
    Grip {
        range: f64,
        radius: f64,
        threshold: f64,
        missing: f64,
        fraction: f64,
        area: f64,
        refund: u32,
        pull: f64,
    },
    Guillotine {
        radius: f64,
        distance: f64,
        bonus: f64,
    },
    Rift {
        radius: f64,
        size: f64,
        spacing: f64,
        count: i32,
        interval: u32,
        damage: f64,
    },
    Fiend {
        range: f64,
        health: f64,
        duration: u32,
        reach: f64,
        interval: u32,
    },
    Vortex {
        radius: f64,
        distance: f64,
        duration: u32,
        interval: u32,
        pull: f64,
    },
}

#[derive(Clone, Copy, Debug)]
pub struct Spell {
    pub cooldown: u32,
    pub damage: f64,
    pub effect: Effect,
}

impl Spell {
    // One row of nine resolved fields. Slot 0 is always the base damage, except for barrier.
    pub fn decode(id: u32, cooldown: u32, fields: [f64; 9]) -> Option<Self> {
        use Effect::*;
        if fields.iter().any(|n| !n.is_finite() || *n < 0.0) || cooldown == 0 {
            return None;
        }
        let [damage, a, b, c, d, e, f, g, h] = fields;
        let ticks = |v: f64| (v as u32).max(1);
        let effect = match id {
            0 => Wave {
                range: a,
                cosine: b.to_radians().cos(),
                knockback: c,
            },
            1 => Wings {
                radius: a,
                leap: b,
                knockback: c,
            },
            2 => Dash {
                radius: a,
                distance: b,
                stun: ticks(c),
                lift: d,
            },
            3 => Bombard {
                radius: a,
                distance: b,
                delay: ticks(c),
                jump: d,
            },
            4 => Barrier {
                ratio: a,
                duration: ticks(b),
            },
            5 => Brand {
                radius: a,
                distance: b,
                duration: ticks(c),
                interval: ticks(d),
                bonus: e,
            },
            6 => Drain {
                range: a,
                width: b,
                root: ticks(c),
                ratio: d,
                cap: e,
            },
            7 => Dread {
                radius: a,
                duration: ticks(b),
                slow: c,
                knockback: d,
            },
            8 => Grip {
                range: a,
                radius: b,
                threshold: c,
                missing: d,
                fraction: e,
                area: f,
                refund: g as u32,
                pull: h,
            },
            9 => Guillotine {
                radius: a,
                distance: b,
                bonus: c,
            },
            10 => Rift {
                radius: a,
                size: b,
                spacing: c,
                count: (d as i32).max(1),
                interval: ticks(e),
                damage: f,
            },
            11 => Fiend {
                range: a,
                health: b,
                duration: ticks(c),
                reach: d,
                interval: ticks(e),
            },
            12 => Vortex {
                radius: a,
                distance: b,
                duration: ticks(c),
                interval: ticks(d),
                pull: e,
            },
            _ => return None,
        };
        Some(Self {
            cooldown,
            damage,
            effect,
        })
    }

    pub fn index(self) -> usize {
        use Effect::*;
        match self.effect {
            Wave { .. } => 0,
            Wings { .. } => 1,
            Dash { .. } => 2,
            Bombard { .. } => 3,
            Barrier { .. } => 4,
            Brand { .. } => 5,
            Drain { .. } => 6,
            Dread { .. } => 7,
            Grip { .. } => 8,
            Guillotine { .. } => 9,
            Rift { .. } => 10,
            Fiend { .. } => 11,
            Vortex { .. } => 12,
        }
    }

    pub fn reach(self) -> f64 {
        use Effect::*;
        match self.effect {
            Wave { range, .. } | Drain { range, .. } | Grip { range, .. } | Fiend { range, .. } => {
                range
            }
            Wings { radius, .. } | Dread { radius, .. } => radius,
            Dash { distance, .. }
            | Bombard { distance, .. }
            | Brand { distance, .. }
            | Vortex { distance, .. }
            | Guillotine { distance, .. } => distance,
            Barrier { .. } => 8.0,
            Rift { spacing, count, .. } => SLAM + spacing * f64::from(count),
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Aim {
    pub look: Position,
    /// Host-resolved terrain impact, landing, summon position or dash endpoint.
    pub point: Position,
    /// Distance to the colliding surface along the horizontal rift ray.
    pub open: f64,
}

#[derive(Clone, Copy, Debug)]
pub struct Cast {
    pub spell: Spell,
    pub aim: Aim,
    pub multiplier: f64,
}
