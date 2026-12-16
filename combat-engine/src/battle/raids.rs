use super::{Battle, DamageType};
use crate::illager::*;

#[derive(Default)]
pub(super) struct Raids {
    members: Vec<Member>,
    teams: Vec<Raid>,
    enemies: Vec<Enemy>,
    kills: Vec<(usize, usize, bool)>,
    fallen: Vec<(usize, usize)>,
    splash: Vec<usize>,
    transfer: Vec<usize>,
    suppressed: bool,
    initialized: usize,
}

#[derive(Default)]
struct Member {
    actor: usize,
    group: usize,
    p: Profile,
    s: State,
}

#[derive(Default)]
struct Raid {
    player: u32,
    leader: usize,
    count: u32,
    active: bool,
    gauge: u32,
    extra: u32,
    pending: u32,
    volleys: u32,
}

#[derive(Default, Clone, Copy)]
struct Mark {
    player: u32,
    bonus: f64,
    center: [i32; 3],
    radius: f64,
    duration: u32,
    expires: u64,
}
#[derive(Default)]
struct Enemy {
    age: u64,
    income: Option<bool>,
    order: Option<u32>,
    mark: Option<Mark>,
    omens: Vec<Mark>,
    transferred: bool,
}

impl Enemy {
    fn mark_for(&self, player: u32) -> Option<Mark> {
        self.mark
            .filter(|m| m.player == player && active(self.age, m.expires, false))
    }
    fn omen_for(&self, player: u32) -> Option<Mark> {
        self.omens
            .iter()
            .find(|m| m.player == player && active(self.age, m.expires, true))
            .copied()
    }
    fn set_omen(&mut self, mut m: Mark) {
        m.expires = self.age + u64::from(m.duration);
        self.omens.retain(|old| old.player != m.player);
        self.omens.push(m);
    }
}

impl Raids {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.teams.clear();
        self.enemies.clear();
        self.kills.clear();
        self.fallen.clear();
        self.initialized = 0;
        self.suppressed = false;
    }
    pub(super) fn enabled(&self) -> bool {
        !self.members.is_empty()
    }
    pub(super) fn incoming(&self, k: usize, amount: f64) -> f64 {
        f64::from(amount as f32) * (1. - self.members[k].s.defense)
    }
    pub(super) fn interval(&self, k: usize) -> u32 {
        self.members[k].s.period
    }
    fn credit(&mut self, g: usize, amount: u32) {
        let team = &mut self.teams[g];
        let p = &self.members[team.leader].p;
        if team.active {
            let (n, rest) = volley(team.extra, amount, p.threshold);
            team.pending += n;
            team.extra = rest;
        } else {
            team.gauge = gauge(team.gauge, amount, p.maximum);
            team.active = team.gauge >= p.maximum.max(1);
        }
    }
}

impl Battle {
    pub fn illager(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].illager.get_or_insert_with(|| {
            self.raids.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.raids.members.len() - 1
        });
        &mut self.raids.members[k].p
    }

    /// Income ownership is independent of sender team for redirected or special monsters.
    pub fn illager_enemy(&mut self, j: usize, income: bool, order: u32) {
        if self.raids.enemies.len() <= j {
            self.raids.enemies.resize_with(j + 1, Enemy::default);
        }
        self.raids.enemies[j].income = Some(income);
        self.raids.enemies[j].order = Some(order);
    }
    fn raid_income(&self, j: usize) -> bool {
        self.raids.enemies[j].income.unwrap_or(self.brains[j].sent)
    }

    pub fn illager_state(&self, i: usize) -> State {
        if let Some(k) = self.brains[i].illager {
            let m = &self.raids.members[k];
            let mut s = m.s;
            if let Some(g) = self.raids.teams.get(m.group) {
                s.count = g.count;
                s.gauge = g.gauge;
                s.extra = g.extra;
                s.active = g.active;
                s.pending = g.pending;
                s.volleys = g.volleys;
            }
            return s;
        }
        let mut s = State::default();
        if let Some(e) = self.raids.enemies.get(i) {
            if let Some(m) = e.mark.filter(|m| active(e.age, m.expires, false)) {
                s.bonus = m.bonus;
                s.force = m.radius;
                s.mark_left = m.expires - e.age + 1;
                s.mark_owner = m.player;
            }
            if let Some(m) = e.omens.iter().find(|m| active(e.age, m.expires, true)) {
                s.omen = m.bonus;
                s.omen_left = m.expires - e.age;
            }
        }
        s
    }

    pub(super) fn prepare_raids(&mut self) {
        if !self.raids.enabled() {
            return;
        }
        let n = self.raids.members.len();
        for k in self.raids.initialized..n {
            let m = &mut self.raids.members[k];
            let p = &m.p;
            if p.initial_health > 0. {
                self.health[m.actor].hp = p.initial_health.min(self.health[m.actor].max);
            }
            let g = self
                .raids
                .teams
                .iter()
                .position(|g| g.player == p.player)
                .unwrap_or_else(|| {
                    let gauge = if p.ambush {
                        p.maximum.max(1)
                    } else {
                        p.initial_gauge.min(p.maximum.max(1))
                    };
                    self.raids.teams.push(Raid {
                        player: p.player,
                        leader: k,
                        gauge,
                        active: gauge >= p.maximum.max(1),
                        count: p.initial_count,
                        extra: p.initial_extra,
                        ..Default::default()
                    });
                    self.raids.teams.len() - 1
                });
            m.group = g;
            if !p.copy && p.initial_count == 0 {
                self.raids.teams[g].count += 1;
            }
        }
        self.raids.initialized = n;
        if self.raids.enemies.len() < self.units.len() {
            self.raids
                .enemies
                .resize_with(self.units.len(), Enemy::default);
        }
    }

    pub(super) fn tick_raids(&mut self) {
        if !self.raids.enabled() {
            return;
        }
        for m in &mut self.raids.members {
            let g = &self.raids.teams[m.group];
            let p = &m.p;
            if self.health[m.actor].hp <= 0. {
                continue;
            }
            let haste = if p.ambush && !p.copy && self.tick <= u64::from(p.haste_ticks) {
                p.haste
            } else {
                0.
            };
            m.s.speed = haste;
            if g.active {
                m.s.speed += buff(g.count, p.speed, p.speed_cap);
                m.s.attack = buff(g.count, p.power, p.power_cap);
                m.s.defense = p.reduction;
            }
            m.s.period = crate::rules::attack_period(
                f64::from(self.units[m.actor].stats.interval),
                1. + m.s.speed,
                1,
            ) as u32;
        }
        // The lane consumes pending volleys before it credits this tick's deaths.
        for g in 0..self.raids.teams.len() {
            let n = std::mem::take(&mut self.raids.teams[g].pending);
            self.raids.teams[g].volleys += n;
            for _ in 0..n {
                for k in 0..self.raids.members.len() {
                    let m = &self.raids.members[k];
                    let i = m.actor;
                    if m.group == g {
                        if m.p.copy || self.hp(i) <= 0. || self.brains[i].asleep > 0 {
                            continue;
                        }
                        if let Some(j) = self.brains[i].target
                            && self.in_lane(i, j)
                            && self.positions[i].distance_sq(self.positions[j])
                                <= self.range(i).powi(2)
                        {
                            self.raids.members[k].s.shots += 1;
                            self.illager_strike(k, j, false);
                        }
                    }
                }
            }
        }
        self.raids.fallen.sort_unstable();
        for idx in 0..self.raids.fallen.len() {
            let (_, k) = self.raids.fallen[idx];
            let m = &self.raids.members[k];
            self.raids.credit(m.group, m.p.death);
        }
        self.raids.fallen.clear();
        self.raids.kills.sort_unstable();
        for idx in 0..self.raids.kills.len() {
            let (j, g, suppressed) = self.raids.kills[idx];
            let team = &self.raids.teams[g];
            let p = &self.raids.members[team.leader].p;
            if !p.origin || (team.active && suppressed) {
                continue;
            }
            let mut gain = if self.raid_income(j) {
                p.income
            } else {
                p.wave
            };
            if self.raids.enemies[j].mark_for(team.player).is_some() {
                gain += p.marked;
            }
            self.raids.credit(g, gain);
        }
        self.raids.kills.clear();
        for (j, e) in self.raids.enemies.iter_mut().enumerate() {
            if self.units[j].monster && self.health[j].hp > 0. {
                e.age += 1;
                if e.mark.is_some_and(|m| !active(e.age, m.expires, false)) {
                    e.mark = None;
                }
                e.omens.retain(|m| active(e.age, m.expires, true));
            }
        }
    }

    pub(super) fn raid_forced(&self, k: usize, range: f64) -> Option<usize> {
        let m = &self.raids.members[k];
        let p = &m.p;
        let i = m.actor;
        self.raids
            .enemies
            .iter()
            .enumerate()
            .filter_map(|(j, e)| {
                let mark = e.mark_for(p.player)?;
                let [x, y, z] = mark.center;
                (forces(
                    f64::from(p.x) - f64::from(x),
                    f64::from(p.y) - f64::from(y),
                    f64::from(p.z) - f64::from(z),
                    mark.radius,
                ) && self.valid(i, j)
                    && self.positions[i].distance_sq(self.positions[j]) <= range * range)
                    .then_some(j)
            })
            .reduce(|a, b| {
                if self.units[b].stats.priority > self.units[a].stats.priority {
                    b
                } else {
                    a
                }
            })
    }
    pub(super) fn raid_select(&self, k: usize) -> Option<usize> {
        let policy = self.raids.members[k].p.policy;
        if policy == DEFAULT {
            return None;
        }
        self.slots
            .iter()
            .copied()
            .filter(|&j| policy != INCOME || self.raid_income(j))
            .reduce(|a, b| {
                let better = match policy {
                    LOW => self.hp(b) < self.hp(a),
                    HIGH => self.health[b].max > self.health[a].max,
                    _ => self.units[b].stats.priority > self.units[a].stats.priority,
                };
                if better { b } else { a }
            })
    }

    fn raid_multiplier(&self, k: usize, j: usize) -> f64 {
        let m = &self.raids.members[k];
        let p = &m.p;
        let raid = self.raids.teams[m.group].active;
        let e = &self.raids.enemies[j];
        let marked = e.mark_for(p.player);
        let sent = self.raid_income(j);
        multiplier(
            marked.map_or(0., |m| m.bonus),
            if marked.is_some() && raid {
                p.raid_marked
            } else {
                0.
            },
            if sent { p.income_bonus } else { 0. },
            if sent && raid { p.raid_income } else { 0. },
            e.omen_for(p.player).map_or(0., |m| m.bonus),
        )
    }

    fn raid_mark(&mut self, k: usize, j: usize) {
        let m = &self.raids.members[k];
        let p = &m.p;
        let raid = self.raids.teams[m.group].active;
        let duration = p.mark_time + if raid { p.raid_time } else { 0 };
        let radius = p.force + if raid { p.raid_force } else { 0. };
        let special = match p.policy {
            LOW => p.low,
            HIGH => p.high,
            _ => 0.,
        };
        let bonus = if raid {
            mark(p.mark, p.raid_mark, special)
        } else {
            p.mark
        };
        if duration == 0 || bonus <= 0. {
            return;
        }
        let e = &mut self.raids.enemies[j];
        e.mark = Some(Mark {
            player: p.player,
            center: [p.x, p.y, p.z],
            radius,
            duration,
            bonus,
            expires: e.age + u64::from(duration),
        });
    }

    fn raid_outgoing(&self, k: usize, j: usize, amount: f64) -> f64 {
        if self.raids.members[k].p.omen {
            amount * self.raid_multiplier(k, j)
        } else {
            amount
        }
    }

    pub(super) fn illager_strike(&mut self, k: usize, j: usize, primary: bool) {
        let m = &self.raids.members[k];
        let (i, p) = (m.actor, m.p);
        let active = self.raids.teams[m.group].active;
        let speedup = if self.village.active() {
            self.village_smith(i)
        } else {
            0.
        };
        let base = self.attack_amount(i) * (1. + (m.s.attack + speedup));
        let raw = if p.omen {
            base
        } else {
            base * self.raid_multiplier(k, j)
        };
        let amount = if primary { raw } else { power(raw, p.volley) };
        let outgoing = self.raid_outgoing(k, j, amount);
        let before = self.hp(j);
        let triggers = primary && !p.copy;
        let previous = std::mem::replace(&mut self.raids.suppressed, !triggers);
        self.hit(i, j, outgoing, false);
        let dealt = self.hp(j) < before;
        if triggers && dealt {
            self.relay_hit(i, j, outgoing);
        }
        self.raid_mark(k, j);
        let radius = p.radius + if active { p.raid_radius } else { 0. };
        let ratio = p.splash + if active { p.raid_splash } else { 0. };
        if radius > 0. && ratio > 0. {
            let mut targets = std::mem::take(&mut self.raids.splash);
            self.grid.query(self.positions[j], radius, &mut targets);
            for &t in &targets {
                if t != j && self.in_lane(i, t) {
                    self.hit(i, t, self.raid_outgoing(k, t, power(amount, ratio)), false);
                }
            }
            self.raids.splash = targets;
        }
        if triggers && dealt && p.omen && !self.raids.members[k].s.used {
            self.raids.members[k].s.used = true;
            if self.hp(j) > 0. && p.omen_time > 0 {
                self.raids.enemies[j].set_omen(Mark {
                    player: p.player,
                    bonus: p.omen_bonus,
                    duration: p.omen_time,
                    ..Default::default()
                });
            }
        }
        self.raids.suppressed = previous;
    }

    pub(super) fn raid_death(&mut self, i: usize, j: usize) {
        if !self.units[j].monster {
            if let Some(k) = self.brains[j].illager
                && !self.raids.members[k].p.copy
            {
                self.raids.fallen.push((j, k));
            }
            return;
        }
        let (g, k) = if let Some(k) = self.brains[i].illager {
            let m = &self.raids.members[k];
            (m.group, Some(k))
        } else if let Some(player) = self.neutral_owner(i)
            && let Some(g) = self
                .raids
                .teams
                .iter()
                .position(|raid| raid.player == player)
        {
            (g, None)
        } else {
            return;
        };
        let suppressed = self.raids.suppressed || k.is_some_and(|k| self.raids.members[k].p.copy);
        self.raids.kills.push((j, g, suppressed));
        if suppressed || self.raids.enemies[j].transferred {
            return;
        }
        let team = &self.raids.teams[g];
        let l = k.unwrap_or(team.leader);
        let p = self.raids.members[l].p;
        if p.transfer_count == 0 {
            return;
        }
        let e = &self.raids.enemies[j];
        let mark = e.mark_for(p.player);
        let omen = e.omen_for(p.player).filter(|m| m.bonus > 0.);
        if mark.is_none() && omen.is_none() {
            return;
        }
        self.raids.enemies[j].transferred = true;
        self.raids.members[l].s.transfers += 1;
        let at = self.positions[j];
        let mut targets = std::mem::take(&mut self.raids.transfer);
        self.grid.query(at, p.transfer_radius, &mut targets);
        targets.retain(|&t| t != j && self.in_lane(i, t));
        if targets.len() > p.transfer_count as usize {
            targets.sort_by(|&a, &b| {
                at.distance_sq(self.positions[a])
                    .total_cmp(&at.distance_sq(self.positions[b]))
                    .then_with(|| {
                        match (self.raids.enemies[a].order, self.raids.enemies[b].order) {
                            (Some(x), Some(y)) => x.cmp(&y),
                            _ => self.compare_nearby(at, a, b),
                        }
                    })
            });
            targets.truncate(p.transfer_count as usize);
        }
        // attackDamageAmount(null) and resolveOutgoingDamage both apply timed damage.
        let bonus = k.map_or(0., |k| self.raids.members[k].s.attack);
        let amount = power(self.attack_amount(i) * (1. + bonus), p.transfer_ratio) * (1. + bonus);
        self.raids.suppressed = true;
        for &t in &targets {
            let e = &mut self.raids.enemies[t];
            if let Some(m) = mark {
                e.mark = Some(Mark {
                    expires: e.age + u64::from(m.duration),
                    ..m
                });
            }
            if let Some(m) = omen {
                e.set_omen(m);
            }
            let hit = k.map_or(amount, |k| self.raid_outgoing(k, t, amount));
            self.hit_as(i, t, hit, false, DamageType::Magic);
        }
        self.raids.suppressed = false;
        self.raids.transfer = targets;
    }
}
