//! Future Agency policy snapshots. Stacks and leader stage belong to the Java match.
pub const LEADER: u32 = 0;
pub const COMBAT: u32 = 1;
pub const SUPPRESSION: u32 = 2;
pub const PROTECTION: u32 = 3;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub role: u32,
    pub owner: u32,
    pub link: u32,
    pub copy: bool,
    pub start: f64,
    pub stage: u32,
    pub saved: bool,
    pub finale: bool,
    pub leader_power: f64,
    pub leader_hp: f64,
    pub leader_speed: f64,
    pub per_survivor: f64,
    pub multiple: f64,
    pub cap: f64,
    pub tactics: f64,
    pub armor: f64,
    pub reaction: f64,
    pub motion: f64,
    pub medic: f64,
    pub wave: f64,
    pub income: f64,
    pub ranged: f64,
    pub melee: f64,
    pub central: f64,
    pub warden: f64,
    pub tank: f64,
    pub siege: f64,
    pub swarm: f64,
    pub professional: f64,
    pub precision: f64,
    pub reload: f64,
    pub optics: f64,
    pub execution: f64,
    pub high: f64,
    pub wide: f64,
    pub restraint: f64,
    pub many: u32,
    pub dispersion: f64,
    pub dense: f64,
    pub ceramic: f64,
    pub shock: f64,
    pub taunt: f64,
    pub escort: f64,
    pub last: f64,
    pub protect: f64,
    pub radius: f64,
    pub limit: u32,
    pub ratio: f64,
    pub slow: f64,
    pub dense_radius: f64,
    pub dense_cap: f64,
    pub escort_radius: f64,
    pub guard_cap: f64,
    pub slow_cap: f64,
    pub window: u32,
    pub cooldown: u32,
    pub root: u32,
    pub duration: u32,
    pub opening: f64,
    pub far: f64,
    pub rescue: f64,
    pub survivor_cap: u32,
    pub rewind: bool,
    pub grade: u32,
    pub attack_base: f64,
    pub priority: f64,
}
#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub power: f64,
    pub range: f64,
    pub interval: u32,
    pub survivors: u32,
    pub linked: u32,
    pub haste: f64,
    pub opening: u32,
    pub guard: f64,
    pub loop_used: u32,
    pub roots: u32,
    pub rooted: u32,
    pub movement: f64,
    pub fatigue: f64,
    pub save_hp: f64,
    pub carry_hp: f64,
    pub carry_count: u32,
    pub can_deploy: u32,
    pub priority: f64,
    pub last_damage: f64,
    pub hits: u32,
    pub slow: f64,
    pub bonus: f64,
    pub active: u32,
    pub ticks: u32,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct Enemy {
    pub progress: f64,
    pub flags: u32,
    pub order: u32,
}
pub const INCOME: u32 = 1;
pub const RANGED: u32 = 2;
pub const WARDEN: u32 = 4;
pub const TANK: u32 = 8;
pub const SIEGE: u32 = 16;
pub const SWARM: u32 = 32;

pub fn boost(base: f64, bonus: f64) -> f64 {
    base * (1. + bonus)
}
pub fn block(base: f64, guard: f64, cap: f64) -> f64 {
    base * (1. - cap.min(guard))
}
pub fn movement(base: f64, bonus: f64) -> f64 {
    boost(base.max(0.30), bonus)
}
pub fn interval(base: f64, bonus: f64) -> u32 {
    ((base / (1. + bonus)).ceil() as u32).max(1)
}
pub fn optics(range: f64, extra: f64) -> f64 {
    range + extra
}
pub fn splash(amount: f64, ratio: f64) -> f64 {
    amount * ratio.min(1.)
}
pub fn survival(n: f64, rate: f64, multiple: f64, cap: f64) -> f64 {
    (n.max(0.) * rate * multiple).min(cap)
}
pub fn stack(n: f64, per: f64) -> f64 {
    n * per
}
pub fn density(n: f64, per: f64, cap: f64) -> f64 {
    stack(n, per).min(cap)
}
pub fn carry(now: f64, max: f64, medic: f64) -> f64 {
    (now + max * medic).min(max)
}
pub fn slow(base: f64, inc: f64, cap: f64) -> f64 {
    (base + inc).min(cap)
}
pub fn cross(diff: f64, elapsed: f64, window: f64, cooldown: f64) -> bool {
    diff.abs() <= window && elapsed >= cooldown
}
pub fn distance(x: f64, y: f64, z: f64) -> f64 {
    x * x + y * y + z * z
}
pub fn extra(cap: i32) -> i32 {
    (cap - 1).max(0)
}

impl Profile {
    pub fn health(&self, base: f64) -> f64 {
        if self.role == LEADER {
            return base;
        }
        let mut b = self.leader_hp + self.armor;
        if self.role == PROTECTION {
            b += self.ceramic;
        }
        boost(base, b)
    }
    pub fn attack_interval(&self, base: u32) -> u32 {
        if self.role == LEADER {
            return base;
        }
        let mut b = self.leader_speed + self.reaction;
        if self.role == COMBAT {
            b += self.reload;
        }
        interval(base.into(), b)
    }
    pub fn opening(&self, tick: u64) -> bool {
        self.copy && tick < u64::from(self.duration)
    }
    pub fn range(&self, base: f64, tick: u64) -> f64 {
        if self.opening(tick) {
            base.max(self.far)
        } else if self.role == COMBAT {
            optics(base, self.optics)
        } else {
            base
        }
    }
    pub fn bonus(&self, count: u32, central: bool) -> f64 {
        let family = survival(count.into(), self.per_survivor, self.multiple, self.cap);
        if self.role == LEADER {
            return family;
        }
        let mut bonus = self.leader_power + self.tactics + family;
        if self.role == COMBAT {
            bonus += self.precision;
        }
        if self.saved && central {
            bonus += self.central;
        }
        bonus
    }
    pub fn versus(&self, base: f64, enemy: Enemy, hp: f64, max: f64, nearby: u32) -> f64 {
        if self.role == LEADER {
            return base;
        }
        let mut b = base;
        b += if enemy.flags & INCOME != 0 {
            self.income
        } else {
            self.wave
        };
        if enemy.flags & TANK != 0 {
            b += self.tank;
        }
        if enemy.flags & SIEGE != 0 {
            b += self.siege;
        }
        if enemy.flags & SWARM != 0 {
            b += self.swarm;
        }
        if hp <= max * 0.30 {
            b += self.execution;
        }
        if max >= 500. {
            b += self.high;
        }
        if self.role == SUPPRESSION {
            b += density(nearby.into(), self.dense, self.dense_cap);
        }
        b
    }
    pub fn reduction(&self, enemy: Enemy, escort: bool, low: bool) -> f64 {
        if self.role == LEADER {
            return 0.;
        }
        let mut b = self.professional;
        b += if enemy.flags & RANGED != 0 {
            self.ranged
        } else {
            self.melee
        };
        if enemy.flags & WARDEN != 0 {
            b += self.warden;
        }
        if self.role == PROTECTION {
            b += self.protect;
            b += self.shock;
            if low {
                b += self.last;
            }
        } else if escort {
            b += self.escort;
        }
        self.guard_cap.min(b)
    }
}
