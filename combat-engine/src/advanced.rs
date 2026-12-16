//! ADV families count losses in a frozen wave roster. Undead gifts are per-recipient and persistent.
pub const PIG: u8 = 1;
pub const WOLF: u8 = 2;
pub const RABBIT: u8 = 3;
pub const FOX: u8 = 4;

#[derive(Clone, Copy, Default, Debug)]
pub struct Pack {
    pub owner: u32,
    pub kind: u8,
    pub tier: u32,
    pub limit: u32,
    pub survivor: f64,
    pub per_damage: f64,
    pub per_health: f64,
    pub per_interval: f64,
    pub full_interval: i32,
    pub full_damage: f64,
    pub full_defense: f64,
    pub extra: f64,
    pub radius: f64,
    pub splash: f64,
    pub leader_hp: f64,
    pub leader_damage: f64,
    pub leader_interval: i32,
    pub leader_radius: f64,
    pub leader_defense: f64,
    pub leader_splash: f64,
    pub leader_threshold: f64,
    pub leader_cap: f64,
    pub leader_execute: f64,
    pub threshold: f64,
    pub per_threshold: f64,
    pub threshold_cap: f64,
    pub execute: f64,
    pub per_execute: f64,
    pub kill_gain: f64,
    pub kill_cap: f64,
    pub temporary: bool,
    pub initial_gain: f64,
    pub initial_losses: u32,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct PackStats {
    pub stacks: u32,
    pub power: u32,
    pub last: bool,
    pub leader: bool,
    pub full_damage: f64,
    pub leader_damage: f64,
    pub survivor_multiplier: f64,
    pub health: f64,
    pub range: f64,
    pub interval: u32,
    pub defense: f64,
    pub splash_radius: f64,
    pub splash_ratio: f64,
    pub threshold: f64,
    pub execute: f64,
    pub extra: f64,
}

pub fn power(stacks: f64, last: bool, full: bool) -> f64 {
    if last && !full { stacks * 2. } else { stacks }
}
pub fn attack(damage: f64, bonus: f64, multiplier: f64) -> f64 {
    damage * (1. + bonus) * multiplier
}
pub fn losses(start: f64, remaining: f64, limit: f64) -> f64 {
    (start - 1. - remaining).min(limit)
}

impl Pack {
    pub fn stats(self, base: crate::battle::Stats, starting: u32, living: u32) -> PackStats {
        let limit = self.tier.min(self.limit);
        let stacks = losses(starting.into(), living.into(), limit.into()) as u32;
        let last = starting > 1 && living == 0;
        let max = stacks >= limit;
        let special = last && self.tier >= 3 && max;
        let aura = self.tier == 4 && last && max;
        let power = power(stacks.into(), last, special) as u32;
        let strength = f64::from(power);
        let final_factor = if special { self.survivor } else { 1. };
        let full = |value: f64| if max { value } else { 0. };
        let leader = |value: f64| if aura { value } else { 0. };
        let mut threshold = crate::builders::execute_threshold(
            self.threshold,
            stacks.into(),
            self.per_threshold,
            self.threshold_cap,
        );
        if leader(self.leader_threshold) > 0. {
            threshold = (threshold + self.leader_threshold).min(self.leader_cap);
        }
        let interval = crate::builders::pack_interval(
            base.interval as i32,
            stacks.into(),
            self.per_interval,
            if max { self.full_interval } else { 0 },
        ) - if aura { self.leader_interval } else { 0 };
        let splash =
            (self.kind == WOLF && self.tier >= 2) || (self.kind == PIG && self.tier >= 3 && max);
        PackStats {
            stacks,
            power,
            last,
            leader: aura,
            threshold,
            health: (base.health + strength * self.per_health)
                * ((1. + leader(self.leader_hp)) * final_factor),
            full_damage: full(self.full_damage),
            leader_damage: leader(self.leader_damage),
            survivor_multiplier: final_factor,
            range: base.range + leader(self.leader_radius),
            interval: interval.max(1) as u32,
            defense: (full(self.full_defense) + leader(self.leader_defense)).clamp(0., 0.95),
            splash_radius: if splash { self.radius } else { 0. },
            splash_ratio: self.splash + leader(self.leader_splash),
            execute: self.execute + strength * self.per_execute + leader(self.leader_execute),
            extra: full(self.extra),
        }
    }
}

pub const MELEE: u8 = 1;
pub const RANGED: u8 = 2;
pub const ZOMBIE: u8 = 3;
pub const DROWNED: u8 = 4;
pub const HORSE: u8 = 5;
pub const SKELETON_HORSE: u8 = 6;

#[derive(Default, Clone, Copy, Debug)]
pub struct Legacy {
    pub owner: u32,
    pub kind: u8,
    pub temporary: bool,
    pub radius: f64,
    pub ratio: f64,
    pub flat: f64,
    // Attack %, health %, flat horse attack and flat drowned HP (including converted gifts).
    pub caps: [f64; 4],
    pub previous: [f64; 4],
    pub splash_radius: f64,
    pub splash_ratio: f64,
    pub splash_targets: usize,
    pub received: bool,
    pub given: bool,
    pub base_health: f64,
    pub base_damage: f64,
}
pub fn eligible(amount: f64, previous: f64, cap: f64) -> bool {
    amount > 0. && previous + 1e-9 < cap
}
pub fn stat(base: f64, flat: bool, bonus: f64, original: f64) -> f64 {
    base + if flat { bonus } else { original * bonus }
}
pub fn received_hp(flat: bool, current: f64, old: f64, new: f64) -> f64 {
    if flat {
        current + (new - old)
    } else {
        current / old * new
    }
}
pub fn progress(attack: f64, cap: f64, hp: f64, maximum: f64) -> f64 {
    let share = |value: f64, limit: f64| if limit > 0. { value / limit } else { 0. };
    (share(attack, cap) + share(hp, maximum)).min(1.)
}
impl Legacy {
    pub fn recipient(self) -> bool {
        (ZOMBIE..=SKELETON_HORSE).contains(&self.kind)
    }
    pub fn attack_key(self) -> usize {
        if matches!(self.kind, HORSE | SKELETON_HORSE) {
            2
        } else {
            0
        }
    }
    pub fn health_key(self) -> usize {
        if self.kind == DROWNED { 3 } else { 1 }
    }
    pub fn health(self) -> f64 {
        let k = self.health_key();
        stat(self.base_health, k == 3, self.previous[k], self.base_health)
    }
    pub fn damage(self, base: f64) -> f64 {
        let k = self.attack_key();
        stat(base, k == 2, self.previous[k], self.base_damage)
    }
    pub fn progress(self) -> f64 {
        let a = self.attack_key();
        let h = self.health_key();
        progress(
            self.previous[a],
            self.caps[a],
            self.previous[h],
            self.caps[h],
        )
    }
    pub fn gift(self, donor: Self) -> Option<(usize, f64)> {
        if !self.recipient() || self.received || self.temporary || self.owner != donor.owner {
            return None;
        }
        let key = if donor.kind == RANGED {
            self.attack_key()
        } else {
            self.health_key()
        };
        let amount = if key >= 2 { donor.flat } else { donor.ratio };
        eligible(amount, self.previous[key], self.caps[key]).then_some((key, amount))
    }
    pub fn accept(&mut self, key: usize, amount: f64, flat: f64) {
        self.received = true;
        self.previous[key] = (self.previous[key] + amount).min(self.caps[key]);
        if key == 1 && self.kind == ZOMBIE {
            // A husk stores the corresponding flat gain for a future drowned upgrade.
            self.previous[3] = (self.previous[3] + flat).min(self.caps[3]);
        }
    }
}
