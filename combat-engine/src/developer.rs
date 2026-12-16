//! Developer build statistics. Active patch buckets are captured after the wave promotion.
//! Combat never consumes the player's patch slots or draws on a shared world RNG.
pub const PRIMITIVE: u32 = 1 << 0;
pub const BOUNDARY: u32 = 1 << 1;
pub const FLOATING_POINT: u32 = 1 << 2;
pub const INTEGER_OVERFLOW: u32 = 1 << 3;
pub const TIMEOUT: u32 = 1 << 4;
pub const BUFFER_OVERRUN: u32 = 1 << 5;
pub const AGGRO_INVERSION: u32 = 1 << 6;
pub const REVERSE_SORT: u32 = 1 << 7;
pub const INFINITE_LOOP: u32 = 1 << 8;
pub const HARDCODED: u32 = 1 << 9;
pub const OVERKILL: u32 = 1 << 10;
pub const AGGRO_STORM: u32 = 1 << 11;
pub const STEALTH: u32 = 1 << 12;
pub const ZOMBIE_PROCESS: u32 = 1 << 13;
pub const EXCEPTION_HANDLING: u32 = 1 << 14;
pub const GARBAGE_COLLECTION: u32 = 1 << 15;
pub const SIGN_FLIP: u32 = 1 << 16;
pub const MEMORY_LEAK: u32 = 1 << 17;
pub const CACHE_MISS: u32 = 1 << 18;
pub const LAZY_LOADING: u32 = 1 << 19;
pub const FIRST_MISS: u32 = 1 << 20;
pub const NULL_POINTER: u32 = 1 << 21;
pub const PRICE_TAG: u32 = 1 << 22;
pub const ROLLBACK_FAILURE: u32 = 1 << 23;
pub const READ_ONLY: u32 = 1 << 24;
pub const OPT_RANGE: u32 = 1 << 0;
pub const OPT_DURABILITY: u32 = 1 << 1;
pub const OPT_JUDGEMENT: u32 = 1 << 2;
pub const OPT_FIRE_RATE: u32 = 1 << 3;
pub const OPT_ACCURACY: u32 = 1 << 4;
pub const OPT_ATTACK: u32 = 1 << 5;
pub const OPT_SLOT: u32 = 1 << 6;
#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub role: u32,
    pub bugs: u32,
    pub opts: u32,
    pub copied: u32,
    pub intended: bool,
    pub copy_ratio: f64,
    pub stall: u32,
    pub offline: bool,
    pub maintenance: f64,
    pub seed_hi: i32,
    pub seed_lo: i32,
    pub latched: u32,
    pub start: f64,
    pub base_hp: f64,
    pub quiet: u32,
    pub attack: f64,
    pub range: f64,
    pub rate: f64,
    pub health: f64,
    pub aggro: f64,
    pub count_attack: u32,
    pub count_range: u32,
    pub count_rate: u32,
    pub count_health: u32,
    pub count_aggro: u32,
    pub leak: u32,
    pub no_heal: bool,
    pub level1: u32,
    pub level2: u32,
    pub level3: u32,
    pub radius1: f64,
    pub radius2: f64,
    pub radius3: f64,
    pub ratio1: f64,
    pub ratio2: f64,
    pub ratio3: f64,
    pub guard1: f64,
    pub guard2: f64,
    pub guard3: f64,
    pub range_cost: f64,
    pub range_gain: f64,
    pub reach: f64,
    pub hp_cost: f64,
    pub hp_gain: f64,
    pub slot_gain: f64,
    pub rate_cost: f64,
    pub rate_gain: f64,
    pub miss: f64,
    pub accuracy: f64,
    pub damage_cost: f64,
    pub damage_gain: f64,
    pub far: f64,
    pub weak: f64,
    pub edge: f64,
    pub edge_gain: f64,
    pub spread: f64,
    pub ceiling: f64,
    pub overflow: f64,
    pub timeout: f64,
    pub timeout_gain: f64,
    pub crowd: f64,
    pub few: f64,
    pub species: f64,
    pub wrong: f64,
    pub overkill: u32,
    pub share: f64,
    pub storm: f64,
    pub hidden: f64,
    pub stealth: f64,
    pub zombie: u32,
    pub exception: f64,
    pub penalty: f64,
    pub collect: f64,
    pub flipped: f64,
    pub leak_step: f64,
    pub leak_cap: f64,
    pub cache: u32,
    pub lazy: f64,
    pub warmed: f64,
    pub ready: u32,
    pub copy: bool,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct State {
    pub ticks: u32,
    pub stall: u32,
    pub offline: u32,
    pub misses: u32,
    pub cache: u32,
    pub quiet: u32,
    pub overkill: u32,
    pub action: u32,
    pub pulses: u32,
    pub candidates: u32,
    pub exception: u32,
    pub collected: u32,
    pub zombie: u32,
    pub latched: u32,
    pub locks: u32,
    pub attack_count: u32,
    pub defense_count: u32,
    pub attack: f64,
    pub health: f64,
    pub range: f64,
    pub priority: f64,
    pub interval: u32,
    pub attempts: u32,
}
pub fn milestone(n: u32, first: u32, second: u32, third: u32) -> u32 {
    if n >= third.max(1) {
        3
    } else if n >= second.max(1) {
        2
    } else {
        u32::from(n >= first.max(1))
    }
}
pub fn patch(step: f64, efficiency: f64, hotfix: f64, super_fix: f64) -> f64 {
    step * efficiency * hotfix * super_fix
}
pub fn drop_amount(amount: f64, count: u32) -> f64 {
    if count <= 1 {
        0.
    } else {
        (amount - amount / f64::from(count)).max(0.)
    }
}
pub fn max_hp(base: f64, hp: f64, cost: f64, gain: f64, slot: f64) -> f64 {
    (base * (1. + hp) * cost * gain * slot).max(1.)
}
pub fn range(base: f64, reach: f64, cost: f64, judgement: f64, primitive: f64) -> f64 {
    (base * (1. + reach) * cost * judgement * primitive).max(0.)
}
pub fn interval(
    base: f64,
    rate: f64,
    reach: f64,
    cost: f64,
    timeout: f64,
    leak: f64,
    cache: u32,
) -> u32 {
    let ticks = base / (1. + rate) / reach * cost * timeout * leak + f64::from(cache);
    (ticks.round() as u32).max(1)
}
pub fn damage(base: f64, attack: f64, optimization: f64, bugs: f64, situational: f64) -> f64 {
    (base * (1. + attack) * optimization * bugs * situational).max(0.)
}
pub fn conditional(bonus: f64, scale: f64) -> f64 {
    1. + bonus.max(0.) * scale
}
pub fn variance(random: f64, spread: f64) -> f64 {
    1. + (random * 2. - 1.) * spread
}
pub fn overflow(damage: f64, base: f64, threshold: f64, ratio: f64) -> f64 {
    if damage <= base * threshold {
        damage
    } else {
        (base * ratio).max(0.)
    }
}
pub fn mitigate(amount: f64, reduction: f64) -> f64 {
    amount * (1. - reduction)
}
pub fn collect(hp: f64, damage: f64, max: f64, ratio: f64) -> bool {
    hp - damage <= max * ratio
}
pub fn chance(instability: u32, per: f64) -> f64 {
    (f64::from(instability) * per).min(1.)
}
pub fn scale(amount: f64, ratio: f64) -> f64 {
    amount * ratio
}
pub fn aggro(base: f64, patch: f64, storm: f64, stealth: f64, bonus: f64) -> f64 {
    (base + patch.round() + storm.round() - stealth.round() + bonus).clamp(-100., 100.)
}
impl Profile {
    /// Resolve wave failures without borrowing a shared RNG. Save the post-roll stream
    /// as an external seed so the first attack consumes the very next Java draw.
    pub fn begin_wave(&mut self, seed: u64, down: f64, instability: u32, rate: f64, ticks: u32) {
        let mut rng = crate::selection::Shuffle::new(seed);
        self.offline = self.has(NULL_POINTER) && rng.double() < down;
        self.stall = if instability > 0 && rng.double() < chance(instability, rate) {
            ticks
        } else {
            0
        };
        let attack_seed = rng.seed();
        self.seed_hi = (attack_seed >> 32) as i32;
        self.seed_lo = attack_seed as i32;
    }
    pub fn has(&self, bug: u32) -> bool {
        self.bugs & bug != 0
    }
    pub fn opt(&self, id: u32) -> bool {
        self.opts & id != 0
    }
    pub fn bonus(&self, bug: u32) -> f64 {
        if self.has(bug) {
            1.
        } else if self.copied & bug != 0 {
            self.copy_ratio
        } else {
            0.
        }
    }
    pub fn hp(&self) -> f64 {
        max_hp(
            self.base_hp,
            self.health,
            if self.opt(OPT_DURABILITY) {
                (1. - self.hp_cost).max(0.)
            } else {
                1.
            },
            if self.opt(OPT_ATTACK) {
                1. + self.damage_gain
            } else {
                1.
            },
            if self.opt(OPT_SLOT) {
                1. + self.slot_gain
            } else {
                1.
            },
        )
    }
    pub fn attack_range(&self, base: f64) -> f64 {
        if self.role > 5 {
            return 0.;
        }
        range(
            base,
            self.range,
            if self.opt(OPT_RANGE) {
                (1. - self.range_cost).max(0.)
            } else {
                1.
            },
            if self.opt(OPT_JUDGEMENT) {
                1. + self.reach
            } else {
                1.
            },
            if self.has(PRIMITIVE) { self.far } else { 1. },
        )
    }
    pub fn period(&self, base: u32, cache: u32) -> u32 {
        interval(
            f64::from(base),
            self.rate,
            if self.opt(OPT_RANGE) {
                1. + self.range_gain
            } else {
                1.
            },
            if self.opt(OPT_FIRE_RATE) {
                1. + self.rate_cost
            } else {
                1.
            },
            if self.has(TIMEOUT) {
                1. + self.timeout
            } else {
                1.
            },
            if self.has(MEMORY_LEAK) {
                1. + (self.leak_step * f64::from(self.leak)).min(self.leak_cap)
            } else {
                1.
            },
            cache,
        )
    }
    pub fn priority(&self, base: f64) -> f64 {
        aggro(
            base,
            self.aggro,
            if self.has(AGGRO_STORM) {
                self.storm
            } else {
                0.
            },
            if self.has(STEALTH) { self.hidden } else { 0. },
            if self.opt(OPT_ATTACK) { 40. } else { 0. },
        )
    }
    pub fn optimization(&self) -> f64 {
        let mut m = 1.;
        if self.opt(OPT_DURABILITY) {
            m *= 1. + self.hp_gain;
        }
        if self.opt(OPT_FIRE_RATE) {
            m *= 1. + self.rate_gain;
        }
        if self.opt(OPT_ACCURACY) {
            m *= 1. + self.accuracy;
        }
        if self.opt(OPT_ATTACK) {
            m *= (1. - self.damage_cost).max(0.);
        }
        if self.opt(OPT_SLOT) {
            m *= 1. + self.slot_gain;
        }
        m
    }
    pub fn attack_count(&self) -> u32 {
        self.count_attack
            .saturating_add(self.count_range)
            .saturating_add(self.count_rate)
    }
    pub fn defense_count(&self) -> u32 {
        self.count_health.saturating_add(self.count_aggro)
    }
    pub fn splash(&self) -> (f64, f64) {
        match milestone(self.attack_count(), self.level1, self.level2, self.level3) {
            3 => (self.radius3, self.ratio3),
            2 => (self.radius2, self.ratio2),
            1 => (self.radius1, self.ratio1),
            _ => (0., 0.),
        }
    }
    pub fn guard(&self) -> f64 {
        match milestone(self.defense_count(), self.level1, self.level2, self.level3) {
            3 => self.guard3,
            2 => self.guard2,
            1 => self.guard1,
            _ => 0.,
        }
    }
    pub fn drop_largest(&mut self) -> bool {
        let mut index = 0;
        let buckets = [
            (&mut self.count_attack, &mut self.attack),
            (&mut self.count_range, &mut self.range),
            (&mut self.count_rate, &mut self.rate),
            (&mut self.count_health, &mut self.health),
            (&mut self.count_aggro, &mut self.aggro),
        ];
        for k in 1..buckets.len() {
            if *buckets[k].0 > *buckets[index].0 {
                index = k;
            }
        }
        let (n, amount) = buckets.into_iter().nth(index).unwrap();
        if *n == 0 {
            return false;
        }
        *amount = drop_amount(*amount, *n);
        *n -= 1;
        true
    }
    pub fn resolve(&self, base: f64, amount: f64) -> f64 {
        if self.has(INTEGER_OVERFLOW) {
            overflow(amount, base, self.ceiling, self.overflow)
        } else {
            amount
        }
    }
    pub fn bugs_multiplier(
        &self,
        s: &State,
        random: f64,
        distance: f64,
        reach: f64,
        species: u32,
    ) -> f64 {
        let mut m = 1.;
        if self.has(PRIMITIVE) {
            m *= self.weak;
        }
        if self.has(TIMEOUT) {
            m *= 1. + self.timeout_gain;
        }
        if self.has(FLOATING_POINT) {
            m *= variance(random, self.spread);
        }
        if self.intended || distance >= reach * self.edge {
            m *= conditional(self.edge_gain - 1., self.bonus(BOUNDARY));
        }
        if self.intended || s.candidates >= 5 {
            m *= conditional(self.crowd, self.bonus(BUFFER_OVERRUN));
        }
        if self.has(BUFFER_OVERRUN) && s.candidates <= 2 {
            m *= 1. - self.few;
        }
        if self.intended || s.latched != 0 && s.latched == species {
            m *= conditional(self.species - 1., self.bonus(HARDCODED));
        }
        if self.has(HARDCODED) && s.latched != 0 && species != 0 && s.latched != species {
            m *= self.wrong;
        }
        if self.intended || s.quiet >= 60 {
            m *= conditional(self.stealth, self.bonus(STEALTH));
        }
        if self.has(EXCEPTION_HANDLING) && s.exception != 0 {
            m *= 1. - self.penalty;
        }
        if self.has(LAZY_LOADING) && s.ticks < 200 {
            m *= self.lazy;
        }
        if self.intended || s.ticks >= 200 {
            m *= conditional(self.warmed - 1., self.bonus(LAZY_LOADING));
        }
        m
    }
}
