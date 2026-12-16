use super::{Battle, DamageType, Effect};
use crate::pirate::*;
use crate::selection::Shuffle;
#[derive(Default)]
pub(super) struct Fleet {
    members: Vec<Sailor>,
    accounts: Vec<Account>,
    enemies: Vec<Enemy>,
    queue: Vec<Shell>,
    ready: usize,
    area: Vec<usize>,
}
#[derive(Clone, Copy, Default)]
struct Enemy {
    progress: f64,
    logical: u32,
    order: u32,
}
struct Sailor {
    i: usize,
    p: Profile,
    s: State,
    account: usize,
    range: f64,
    dead: bool,
    guards: Vec<(f64, u32)>,
    haste: Effect,
}
struct Account {
    player: u32,
    lane: u32,
    wallet: f64,
    emeralds: f64,
    source: Option<usize>,
    snapshot: f64,
    shots: u32,
    stock: u32,
    next: u64,
    time: u64,
    external: bool,
    earned: f64,
    ferry: u32,
    free: bool,
    opened: u32,
    locksmith: bool,
    settled: bool,
    rng: Shuffle,
}
#[derive(Clone, Copy)]
struct Shell {
    source: usize,
    target: usize,
    due: u64,
}
impl Fleet {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.enemies.clear();
        self.queue.clear();
        self.accounts.clear();
        self.ready = 0;
        self.area.clear();
    }
    pub(super) fn mitigate(&self, k: usize, now: u64, amount: f64) -> f64 {
        f64::from(amount as f32) * (1. - self.members[k].guard(now))
    }
    fn enemy(&self, j: usize) -> Enemy {
        self.enemies.get(j).copied().unwrap_or(Enemy {
            logical: j as u32,
            order: j as u32,
            progress: 0.,
        })
    }
}
impl Sailor {
    fn guard(&self, now: u64) -> f64 {
        self.guards
            .iter()
            .filter(|(_, end)| now <= u64::from(*end))
            .map(|(v, _)| *v)
            .fold(0., |acc, v| acc + v)
    }
}
impl Battle {
    pub fn pirate(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].pirate.get_or_insert_with(|| {
            self.fleet.members.push(Sailor {
                i,
                p: Profile::default(),
                s: State::default(),
                account: usize::MAX,
                range: self.units[i].stats.range,
                dead: false,
                guards: Vec::new(),
                haste: Effect::default(),
            });
            self.fleet.members.len() - 1
        });
        &mut self.fleet.members[k].p
    }
    pub fn pirate_enemy(&mut self, j: usize, progress: f64, logical: u32, order: u32) {
        if self.fleet.enemies.len() <= j {
            let n = self.fleet.enemies.len();
            self.fleet
                .enemies
                .extend((n..self.units.len()).map(|slot| Enemy {
                    progress: 0.,
                    order: slot as u32,
                    logical: slot as u32,
                }));
        }
        self.fleet.enemies[j] = Enemy {
            progress,
            logical,
            order,
        };
    }
    fn pirate_account(&mut self, k: usize) -> usize {
        let m = &self.fleet.members[k];
        if m.account != usize::MAX {
            return m.account;
        }
        let p = m.p;
        let lane = self.units[m.i].lane;
        let a = self
            .fleet
            .accounts
            .iter()
            .position(|a| a.player == p.player && a.lane == lane)
            .unwrap_or_else(|| {
                self.fleet.accounts.push(Account {
                    player: p.player,
                    lane,
                    wallet: p.coins,
                    emeralds: p.gems,
                    source: None,
                    snapshot: 0.,
                    shots: if p.active_blast { p.shots } else { 0 },
                    stock: p.stock.saturating_sub(u32::from(p.active_blast)),
                    next: u64::from(p.period),
                    time: 0,
                    external: false,
                    earned: 0.,
                    ferry: 0,
                    free: false,
                    opened: p.opened,
                    locksmith: false,
                    settled: false,
                    rng: Shuffle::new(u64::from(p.seed)),
                });
                self.fleet.accounts.len() - 1
            });
        self.fleet.members[k].account = a;
        a
    }
    pub fn pirate_clock(&mut self, i: usize, elapsed: u32) {
        if let Some(k) = self.brains[i].pirate {
            let a = self.pirate_account(k);
            let s = &mut self.fleet.accounts[a];
            s.time = u64::from(elapsed);
            s.external = true;
        }
    }
    pub fn pirate_wallet(&mut self, i: usize, seed: u32, diamonds: f64, emeralds: f64) {
        if let Some(k) = self.brains[i].pirate {
            let a = self.pirate_account(k);
            let s = &mut self.fleet.accounts[a];
            s.wallet = diamonds;
            s.emeralds = emeralds;
            s.rng = Shuffle::new(u64::from(seed));
        }
    }
    fn pirate_values(&self, k: usize) -> State {
        let m = &self.fleet.members[k];
        let p = m.p;
        let Some(a) = self.fleet.accounts.get(m.account) else {
            return m.s;
        };
        let mut s = m.s;
        s.diamonds = a.wallet;
        s.gems = a.emeralds;
        s.opening = if p.deckhand() && self.tick <= u64::from(p.opening_time) {
            p.opening
        } else {
            0.
        };
        s.guard = m.guard(self.tick);
        s.haste = m.haste.get(self.tick);
        s.interval = p.interval(s, self.units[m.i].stats.interval);
        s.range = self.range(m.i);
        s
    }
    fn pirate_attack(&self, k: usize, target: Option<usize>) -> f64 {
        let m = &self.fleet.members[k];
        let missing = target.map_or(0., |j| self.health[j].max - self.hp(j));
        m.p.attack(
            self.pirate_values(k),
            self.attack_amount(m.i),
            self.health[m.i].max,
            missing,
        )
    }
    pub fn pirate_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].pirate else {
            return State {
                slow: self.brains[i].slow.get(self.tick),
                ..Default::default()
            };
        };
        let mut s = self.pirate_values(k);
        let m = &self.fleet.members[k];
        let Some(a) = self.fleet.accounts.get(m.account) else {
            return s;
        };
        s.earned = a.earned;
        s.stock = a.stock;
        s.shots = a.shots;
        s.cannon = a.snapshot;
        s.opened = a.opened;
        s.free = u32::from(a.free);
        s.shells = self.fleet.queue.iter().filter(|q| q.source == k).count() as u32;
        s.power = self.pirate_attack(k, None);
        s
    }
    fn pirate_reward(&mut self, k: usize) {
        let m = &self.fleet.members[k];
        if !m.p.real || !m.p.deckhand() {
            return;
        }
        let a = &mut self.fleet.accounts[m.account];
        let bound = m.p.max.max(m.p.min) - m.p.min + 1;
        let amount = f64::from(m.p.min)
            + f64::from(a.rng.below(bound.min(i32::MAX as u32)))
            + f64::from(a.ferry);
        a.wallet += amount;
        a.earned += amount;
    }
    fn pirate_hit(&mut self, k: usize, j: usize, amount: f64) -> bool {
        let i = self.fleet.members[k].i;
        let killed = self.resolve_hit(i, j, amount, false, DamageType::Physical);
        if killed {
            self.pirate_reward(k);
        }
        killed
    }
    fn pirate_area(
        &mut self,
        k: usize,
        primary: usize,
        radius: f64,
        amount: f64,
        limit: u32,
        include: bool,
    ) {
        if amount <= 0. || limit == 0 {
            return;
        }
        let i = self.fleet.members[k].i;
        let center = self.positions[primary];
        let mut targets = std::mem::take(&mut self.fleet.area);
        self.grid.query(center, radius, &mut targets);
        targets.retain(|&j| (include || j != primary) && self.in_lane(i, j));
        if targets.len() > limit as usize {
            targets.sort_by(|&a, &b| {
                center
                    .distance_sq(self.positions[a])
                    .total_cmp(&center.distance_sq(self.positions[b]))
                    .then_with(|| {
                        self.fleet
                            .enemy(a)
                            .logical
                            .cmp(&self.fleet.enemy(b).logical)
                    })
            });
            targets.truncate(limit as usize);
        } else {
            targets.sort_by_key(|&j| self.fleet.enemy(j).order);
        }
        for &t in &targets {
            self.pirate_hit(k, t, amount);
            if include {
                self.fleet.members[k].s.blast_hits += 1;
            }
        }
        self.fleet.area = targets;
    }
    pub(super) fn pirate_strike(&mut self, k: usize, j: usize) {
        self.pirate_basic(k, j, 1., true);
        let m = &self.fleet.members[k];
        self.brains[m.i].cooldown = self.pirate_values(k).interval;
    }
    fn pirate_basic(&mut self, k: usize, j: usize, ratio: f64, native: bool) {
        let m = &self.fleet.members[k];
        let (i, p) = (m.i, m.p);
        let amount = scale(self.pirate_attack(k, Some(j)), ratio);
        let before = self.hp(j);
        let kill = self.resolve_hit(i, j, amount, false, DamageType::Physical);
        let hit = before > self.hp(j);
        if hit && native && !p.copy {
            self.relay_hit(i, j, amount);
        }
        let m = &mut self.fleet.members[k];
        if hit && native && !p.copy && p.naval() && m.s.fleet > 0 {
            m.s.fleet -= 1;
            let now = self.fleet.accounts[m.account].time;
            for r in 1..=p.extra {
                self.fleet.queue.push(Shell {
                    source: k,
                    target: j,
                    due: now + u64::from(p.spacing) * u64::from(r),
                });
            }
        }
        if p.parrot() && m.s.opening_left > 0 {
            m.s.opening_left -= 1;
            if m.s.opening_left == 0 {
                self.units[i].stats.range = m.range;
            }
        }
        if p.role == IRON && m.s.first != 0 {
            m.s.first = 0;
            self.brains[j].slow.apply(self.tick, p.slow, p.slow_time);
        }
        if p.splash > 0. {
            self.pirate_area(
                k,
                j,
                p.splash_radius,
                scale(amount, p.splash),
                u32::MAX,
                false,
            );
        }
        if kill {
            self.pirate_reward(k);
        }
    }
    fn pirate_fire(&mut self, q: Shell) {
        let k = q.source;
        let m = &self.fleet.members[k];
        let (i, p) = (m.i, m.p);
        if self.hp(i) <= 0.
            || self.range(i) <= 0.
            || self.brains[i].asleep > 0
            || self.dreams.active() && self.dream_state(i).sleep > 0
        {
            return;
        }
        let in_range = |j: usize| {
            self.in_lane(i, j)
                && self.positions[i].distance_sq(self.positions[j]) <= self.range(i) * self.range(i)
        };
        let target = if in_range(q.target) {
            Some(q.target)
        } else {
            (0..self.units.len())
                .filter(|&j| in_range(j))
                .min_by(|&a, &b| {
                    self.units[b]
                        .stats
                        .priority
                        .total_cmp(&self.units[a].stats.priority)
                        .then_with(|| {
                            self.positions[i]
                                .distance_sq(self.positions[a])
                                .total_cmp(&self.positions[i].distance_sq(self.positions[b]))
                        })
                        .then_with(|| self.fleet.enemy(a).order.cmp(&self.fleet.enemy(b).order))
                })
        };
        let Some(j) = target else { return };
        let amount = scale(self.pirate_attack(k, Some(j)), p.shell_damage);
        self.fleet.members[k].s.fired += 1;
        self.pirate_basic(k, j, p.shell_damage, false);
        if p.shell_limit > 1 {
            self.pirate_area(k, j, p.shell_radius, amount, left(p.shell_limit, 1), false);
        }
    }
    fn pirate_initialize(&mut self) {
        let n = self.fleet.members.len();
        if self.fleet.ready == n {
            return;
        }
        let first = self.fleet.ready;
        for k in first..n {
            let account = self.pirate_account(k);
            let m = &mut self.fleet.members[k];
            let (p, i) = (m.p, m.i);
            self.health[i].hp = p.start.min(self.health[i].max);
            m.s.first = u32::from(p.role == IRON);
            m.s.opening_left = p.starts;
            m.s.fleet = p.fleet;
            m.s.progress = p.progress;
            m.s.matured = u32::from(p.settle);
            if p.parrot() && p.starts > 0 {
                self.units[i].stats.range = reach(m.range, p.reach);
            }
            self.fleet.accounts[account].ferry += p.ferry;
        }
        for k in first..n {
            let m = &self.fleet.members[k];
            let (i, p, a) = (m.i, m.p, m.account);
            let center = self.positions[i];
            let mut providers: Vec<_> = self
                .fleet
                .members
                .iter()
                .filter(|b| {
                    b.p.anchor()
                        && self.allies(i, b.i)
                        && self.units[i].lane == self.units[b.i].lane
                        && center.distance_sq(self.positions[b.i])
                            <= b.p.guard_radius * b.p.guard_radius
                })
                .map(|b| {
                    (
                        b.p.reduction + b.p.anchor_bonus,
                        b.p.guard_time,
                        b.p.guard_limit,
                        b.i,
                    )
                })
                .collect();
            providers.sort_by(|l, r| r.0.total_cmp(&l.0));
            self.fleet.members[k].guards = providers
                .iter()
                .enumerate()
                // Registered effects exclude the source after strongest-anchor selection.
                .filter(|(index, b)| *index < b.2 as usize && i != b.3)
                .map(|(_, b)| (scale(b.0, p.multiplier()), b.1))
                .collect();
            if p.eligible
                && !p.copy
                && p.active_blast
                && self.range(i) > 0.
                && self.units[i].stats.damage > 0.
            {
                let attack = self.pirate_attack(k, None);
                let owner = &mut self.fleet.accounts[a];
                if owner.source.is_none() || attack > owner.snapshot {
                    owner.source = Some(k);
                    owner.snapshot = attack;
                    owner.shots = p.shots;
                    owner.next = u64::from(p.period);
                }
            }
        }
        self.fleet.ready = n;
    }
    fn pirate_bombard(&mut self, a: usize) {
        let owner = &mut self.fleet.accounts[a];
        if owner.shots == 0 || owner.time < owner.next {
            return;
        }
        owner.shots -= 1;
        let Some(k) = owner.source else {
            return;
        };
        let m = &self.fleet.members[k];
        let (p, i) = (m.p, m.i);
        owner.next += u64::from(p.period);
        let amount = scale(owner.snapshot, p.blast);
        let target = (0..self.units.len())
            .filter(|&j| self.in_lane(i, j))
            .max_by(|&x, &y| {
                self.fleet
                    .enemy(x)
                    .progress
                    .total_cmp(&self.fleet.enemy(y).progress)
                    .then(y.cmp(&x))
            });
        if let Some(j) = target {
            self.pirate_area(k, j, p.radius, amount, p.targets, true);
        }
    }
    fn pirate_haste(&mut self, k: usize) {
        let m = &mut self.fleet.members[k];
        m.dead = true;
        let (i, p) = (m.i, m.p);
        if p.haste_time == 0 {
            return;
        }
        let center = self.positions[i];
        for l in 0..self.fleet.members.len() {
            let b = &self.fleet.members[l];
            if self.hp(b.i) > 0.
                && self.units[i].lane == self.units[b.i].lane
                && self.allies(i, b.i)
                && center.distance_sq(self.positions[b.i]) <= p.haste_radius * p.haste_radius
                && b.haste.get(self.tick) == 0.
            {
                let speed = scale(p.haste, b.p.multiplier());
                self.fleet.members[l]
                    .haste
                    .apply(self.tick, speed, p.haste_time);
            }
        }
    }
    pub(super) fn tick_pirates(&mut self) {
        if self.fleet.members.is_empty() {
            return;
        }
        self.pirate_initialize();
        for k in 0..self.fleet.members.len() {
            let m = &self.fleet.members[k];
            if self.hp(m.i) <= 0. && !m.dead {
                self.pirate_haste(k);
            }
        }
        for a in &mut self.fleet.accounts {
            if !a.external {
                a.time = self.tick - 1;
            }
        }
        let mut queue = std::mem::take(&mut self.fleet.queue);
        queue.retain(|&q| {
            let m = &self.fleet.members[q.source];
            if q.due > self.fleet.accounts[m.account].time {
                return true;
            }
            self.pirate_fire(q);
            false
        });
        self.fleet.queue = queue;
        for account in 0..self.fleet.accounts.len() {
            self.pirate_bombard(account);
        }
    }
    /// Resolve the round boundary explicitly. A cleared chest is not also sold a second time.
    pub fn pirate_close_round(&mut self, slot: usize) {
        let Some(k) = self.brains.get(slot).and_then(|b| b.pirate) else {
            return;
        };
        let a = self.fleet.members[k].account;
        if a == usize::MAX || self.fleet.accounts[a].settled {
            return;
        }
        self.fleet.accounts[a].settled = true;
        let n = self.fleet.members.len();
        // currentRound is unchanged at payout. Progress already includes this wave.
        for k in 0..n {
            if self.fleet.members[k].account == a {
                self.pirate_mature(k);
            }
        }
    }
    fn pirate_mature(&mut self, k: usize) {
        let m = &mut self.fleet.members[k];
        let (p, a, i) = (m.p, m.account, m.i);
        if !p.real || !p.chest() || m.s.matured > 0 || m.s.progress < p.chest_rounds {
            return;
        }
        m.s.matured = 1;
        self.health[i].hp = 0.;
        let owner = &mut self.fleet.accounts[a];
        let mut payout = cash(p.reward, p.reward_bonus) + f64::from(owner.ferry) + p.refund;
        if p.loot {
            owner.free = true;
        }
        if p.per_chests > 0 {
            owner.opened += 1;
            if owner.opened >= p.per_chests {
                owner.opened -= p.per_chests;
                owner.stock += 1;
                payout += f64::from(p.chest_bonus);
            }
        }
        owner.wallet += payout;
        owner.earned += payout;
        m.s.bounty = payout;
        let cascade = p.skip > 0 && !owner.locksmith;
        owner.locksmith |= cascade;
        let candidates: Vec<_> = self
            .fleet
            .members
            .iter()
            .enumerate()
            .filter(|(_, v)| v.account == a && v.s.matured == 0)
            .map(|(l, _)| l)
            .collect();
        let recipient = if candidates.is_empty() || p.role == FANTASY {
            None
        } else {
            Some(candidates[owner.rng.below(candidates.len() as u32) as usize])
        };
        for &l in &candidates {
            let t = &mut self.fleet.members[l];
            if p.role == FANTASY || recipient == Some(l) {
                let health = p.sale_health * t.p.multiplier();
                self.health[t.i].max += health;
                self.health[t.i].hp += health;
                t.p.flat += p.sale_damage * t.p.multiplier();
            }
            if t.p.anchor()
                && self.positions[i].distance_sq(self.positions[t.i])
                    <= t.p.guard_radius * t.p.guard_radius
            {
                t.p.anchor_bonus = guard(t.p.anchor_bonus, t.p.sale_bonus, t.p.sale_cap);
            }
        }
        if cascade {
            for l in candidates {
                let t = &mut self.fleet.members[l];
                if t.p.chest() && t.s.matured == 0 {
                    t.s.progress = t.s.progress.saturating_add(p.skip);
                    self.pirate_mature(l);
                }
            }
        }
    }
}
