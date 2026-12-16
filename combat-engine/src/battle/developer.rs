use super::{Battle, DamageType, Position};
use crate::developer::*;
use crate::selection::Shuffle;

#[derive(Default)]
pub(super) struct Workshop {
    towers: Vec<Build>,
    enemies: Vec<(u32, u32)>,
    ready: usize,
    targets: Vec<usize>,
}
struct Build {
    i: usize,
    p: Profile,
    s: State,
    range: f64,
    priority: f64,
    rng: Shuffle,
    locked: Option<usize>,
    last: Option<usize>,
    residue: Option<Position>,
    first: bool,
    dead: bool,
}
impl Workshop {
    pub(super) fn clear(&mut self) {
        self.towers.clear();
        self.enemies.clear();
        self.targets.clear();
        self.ready = 0;
    }
    pub(super) fn holds(&self, k: usize, alive: bool) -> bool {
        let b = &self.towers[k];
        b.p.role <= 5 && (alive || b.s.zombie > 0)
    }
    pub(super) fn accepts_heal(&self, k: usize) -> bool {
        !self.towers[k].p.no_heal
    }
    pub(super) fn hurt(&mut self, k: usize, lost: f64, remaining: f64) {
        let b = &mut self.towers[k];
        if lost > 0. {
            b.s.quiet = 0;
        }
        if remaining <= 0. && !b.dead {
            b.dead = true;
            if b.p.has(ZOMBIE_PROCESS) {
                b.s.zombie = b.p.zombie;
            }
        }
    }
    fn enemy(&self, j: usize) -> (u32, u32) {
        self.enemies.get(j).copied().unwrap_or((0, j as u32))
    }
}
impl Battle {
    pub fn developer(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].developer.get_or_insert_with(|| {
            let stats = self.units[i].stats;
            self.workshop.towers.push(Build {
                i,
                p: Profile::default(),
                s: State::default(),
                range: stats.range,
                priority: stats.priority,
                rng: Shuffle::new(0),
                locked: None,
                last: None,
                residue: None,
                first: false,
                dead: false,
            });
            self.workshop.towers.len() - 1
        });
        &mut self.workshop.towers[k].p
    }
    pub fn developer_enemy(&mut self, j: usize, species: u32, order: u32) {
        if j >= self.workshop.enemies.len() {
            let n = self.workshop.enemies.len();
            self.workshop
                .enemies
                .extend((n..self.units.len()).map(|s| (0, s as u32)));
        }
        self.workshop.enemies[j] = (species, order);
    }
    pub fn developer_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].developer else {
            return State::default();
        };
        let b = &self.workshop.towers[k];
        let mut s = b.s;
        s.attack_count = b.p.attack_count();
        s.defense_count = b.p.defense_count();
        s.attack = b.p.attack;
        s.health = b.p.health;
        s.range = self.units[i].stats.range;
        s.priority = self.units[i].stats.priority;
        s.interval = b.p.period(self.units[i].stats.interval, s.cache);
        s.locks = u32::from(b.locked.is_some());
        s
    }
    fn dev_refresh(&mut self, k: usize) {
        let b = &mut self.workshop.towers[k];
        b.s.offline = u32::from(b.p.offline || b.s.stall > 0);
        let stats = &mut self.units[b.i].stats;
        stats.range = if b.s.offline != 0 {
            0.
        } else {
            b.p.attack_range(b.range)
        };
        stats.priority = b.p.priority(b.priority);
    }
    pub(super) fn developer_incoming(&mut self, k: usize, base: f64) -> f64 {
        let b = &mut self.workshop.towers[k];
        let mut amount = f64::from(base as f32);
        if b.p.has(SIGN_FLIP) {
            amount = mitigate(amount, b.p.flipped);
        }
        let h = &mut self.health[b.i];
        let threshold = h.max * b.p.exception;
        if b.p.has(EXCEPTION_HANDLING)
            && b.s.exception == 0
            && threshold > 0.
            && amount >= threshold
        {
            b.s.exception = 1;
            amount = 1.;
        }
        if b.p.has(GARBAGE_COLLECTION)
            && b.s.collected == 0
            && collect(h.hp, amount, h.max, b.p.collect)
            && b.p.drop_largest()
        {
            b.s.collected = 1;
            h.max = b.p.hp();
            h.hp = h.max;
            self.dev_refresh(k);
            return 0.;
        }
        mitigate(amount, b.p.guard())
    }
    pub(super) fn developer_select(&mut self, k: usize) -> Option<usize> {
        let i = self.workshop.towers[k].i;
        if self.slots.is_empty() {
            return None;
        }
        let b = &mut self.workshop.towers[k];
        b.s.candidates = self.slots.len() as u32;
        if let Some(j) = b.locked {
            if self.slots.contains(&j) {
                return Some(j);
            }
            b.locked = None;
        }
        let p = b.p;
        let first = p.has(INFINITE_LOOP);
        if !first && !p.has(AGGRO_INVERSION) && !p.has(REVERSE_SORT) && !p.opt(OPT_JUDGEMENT) {
            return None;
        }
        let key = |j: usize| {
            if p.has(AGGRO_INVERSION) {
                -f64::from(self.health[j].hp as f32)
            } else if p.has(REVERSE_SORT) {
                -self.positions[i].distance_sq(self.positions[j])
            } else if first {
                0.
            } else {
                self.positions[i].distance_sq(self.positions[j])
            }
        };
        let order = |j: usize| self.workshop.enemies.get(j).map_or(j as u32, |t| t.1);
        let chosen = self.slots.iter().copied().min_by(|&a, &c| {
            key(a)
                .total_cmp(&key(c))
                .then_with(|| order(a).cmp(&order(c)))
        });
        if first {
            b.locked = chosen;
        }
        chosen
    }
    fn developer_pulse(
        &mut self,
        i: usize,
        center: Position,
        radius: f64,
        amount: f64,
        skip: Option<usize>,
    ) {
        if radius <= 0. || amount <= 0. {
            return;
        }
        let mut targets = std::mem::take(&mut self.workshop.targets);
        self.grid.query(center, radius, &mut targets);
        targets.sort_by_key(|&j| self.workshop.enemy(j).1);
        for &j in &targets {
            if Some(j) != skip && self.in_lane(i, j) {
                self.hit_as(i, j, amount, false, DamageType::Physical);
            }
        }
        self.workshop.targets = targets;
    }
    pub(super) fn developer_strike(&mut self, k: usize, j: usize) {
        let i = self.workshop.towers[k].i;
        let species = self.workshop.enemy(j).0;
        let base = self.attack_amount(i);
        let b = &mut self.workshop.towers[k];
        let p = b.p;
        b.s.attempts += 1;
        let miss = std::mem::take(&mut b.first) || p.opt(OPT_ACCURACY) && b.rng.double() < p.miss;
        let amount = if miss {
            b.s.misses += 1;
            0.
        } else {
            let random = if p.has(FLOATING_POINT) {
                b.rng.double()
            } else {
                0.
            };
            let dist = f64::from((self.positions[i].distance_sq(self.positions[j]) as f32).sqrt());
            let bugs = p.bugs_multiplier(&b.s, random, dist, p.attack_range(b.range), species);
            let raw = damage(base, p.attack, p.optimization(), bugs, 1. + p.maintenance);
            p.resolve(self.units[i].stats.damage, raw)
        };
        let hp = self.hp(j);
        let killed = self.resolve_hit(i, j, amount, false, DamageType::Physical);
        if hp > self.hp(j) && !p.copy {
            self.relay_hit(i, j, amount);
        }
        let (radius, ratio) = p.splash();
        self.developer_pulse(i, self.positions[j], radius, scale(amount, ratio), Some(j));
        let b = &mut self.workshop.towers[k];
        if p.bonus(HARDCODED) > 0. && b.s.latched == 0 {
            b.s.latched = species;
        }
        if p.has(CACHE_MISS) {
            b.s.cache = if b.last == Some(j) { 0 } else { p.cache };
            b.last = Some(j);
        }
        if killed {
            b.locked = None;
            if p.has(OVERKILL) {
                b.residue = Some(self.positions[j]);
                b.s.overkill = p.overkill;
            }
        }
        // Java reads the interval after onAttackResolved has updated cache-miss ticks.
        self.brains[i].cooldown = p.period(self.units[i].stats.interval, b.s.cache);
    }
    pub(super) fn tick_developers(&mut self) {
        let n = self.workshop.towers.len();
        for k in self.workshop.ready..n {
            let b = &mut self.workshop.towers[k];
            let p = b.p;
            b.s.stall = p.stall;
            b.s.quiet = p.quiet;
            b.s.latched = p.latched;
            b.first = p.has(FIRST_MISS);
            b.s.action = p.ready;
            b.rng = Shuffle::new((u64::from(p.seed_hi as u32) << 32) | u64::from(p.seed_lo as u32));
            if p.start > 0. {
                self.health[b.i].hp = p.start.min(self.health[b.i].max);
            }
            self.dev_refresh(k);
        }
        self.workshop.ready = n;
        for k in 0..n {
            if self.workshop.towers[k].s.stall == 1 {
                self.workshop.towers[k].s.stall = 0;
                self.dev_refresh(k);
            }
            let b = &mut self.workshop.towers[k];
            let (i, p) = (b.i, b.p);
            b.s.ticks += 1;
            b.s.quiet = b.s.quiet.saturating_add(1).min(60);
            b.s.cache = b.s.cache.saturating_sub(1);
            b.s.stall = b.s.stall.saturating_sub(1);
            b.s.overkill = b.s.overkill.saturating_sub(1);
            b.s.zombie = b.s.zombie.saturating_sub(1);
            if self.health[i].hp <= 0. || self.brains[i].asleep > 0 {
                continue;
            }
            if b.s.action > 0 {
                b.s.action -= 1;
                continue;
            }
            if b.s.overkill > 0
                && let Some(center) = b.residue
            {
                b.s.action = 5;
                b.s.pulses += 1;
                let amount = self.units[i].stats.damage * p.share;
                self.developer_pulse(i, center, (p.share * 2.).max(0.5), amount, None);
            }
        }
    }
}
