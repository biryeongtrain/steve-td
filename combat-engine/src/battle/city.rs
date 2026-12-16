use super::Battle;
use crate::ancient::{self, CATALYST, Profile, SENSOR, SHRIEKER, State, Territory, WARDEN, cell};
use crate::rules::DamageType;
use crate::spatial::Position;
use std::collections::HashMap;

#[derive(Default)]
pub(super) struct City {
    towers: Vec<Member>,
    domains: HashMap<u32, Territory>,
    marks: HashMap<usize, Vec<Mark>>,
    enemies: HashMap<usize, (u32, bool)>,
    initialized: usize,
}

#[derive(Default, Clone, Copy)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
}
struct Mark {
    owner: u32,
    source: usize,
    shared: bool,
    expires: u64,
    magnitude: f64,
}

impl City {
    pub(super) fn clear(&mut self) {
        self.towers.clear();
        self.domains.clear();
        self.marks.clear();
        self.enemies.clear();
        self.initialized = 0;
    }
    fn mark(&self, j: usize, owner: Option<u32>, tick: u64) -> f64 {
        self.marks
            .get(&j)
            .into_iter()
            .flatten()
            .filter(|m| m.expires > tick && owner.is_none_or(|id| id == m.owner))
            .map(|m| m.magnitude)
            .fold(0., f64::max)
    }
    fn apply(
        &mut self,
        j: usize,
        source: usize,
        shared: bool,
        amount: f64,
        duration: u32,
        now: u64,
    ) {
        if amount <= 0. || duration == 0 {
            return;
        }
        let owner = self.towers[source].p.owner;
        let entries = self.marks.entry(j).or_default();
        entries.retain(|m| m.expires > now && (source != m.source || shared != m.shared));
        entries.push(Mark {
            owner,
            source,
            shared,
            magnitude: amount,
            expires: now + u64::from(duration),
        });
    }
}

impl Battle {
    pub fn city_tower(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].city.get_or_insert_with(|| {
            self.city.towers.push(Member {
                actor: i,
                ..Default::default()
            });
            self.city.towers.len() - 1
        });
        &mut self.city.towers[k].p
    }
    pub fn city_board(&mut self, owner: u32) -> &mut Territory {
        self.city.domains.entry(owner).or_default()
    }
    pub fn city_enemy(&mut self, j: usize, sent: bool, order: u32, rewarded: bool) {
        self.brains[j].sent = sent;
        self.city.enemies.insert(j, (order, rewarded));
    }
    pub fn city_state(&self, i: usize) -> State {
        if let Some(k) = self.brains[i].city {
            let m = self.city.towers[k];
            let Some(d) = self.city.domains.get(&m.p.owner) else {
                return m.s;
            };
            State {
                territory: d.count(),
                growth: d.growth,
                pulse_ticks: d.next_pulse.saturating_sub(self.tick) as u32,
                ..m.s
            }
        } else if !self.city.marks.is_empty() {
            State {
                mark: self.city.mark(i, None, self.tick),
                ..Default::default()
            }
        } else {
            State::default()
        }
    }

    fn city_floor(&self, k: usize, j: usize) -> Option<Position> {
        let m = &self.city.towers[k];
        self.city
            .domains
            .get(&m.p.owner)?
            .center(cell(self.positions[j]), self.brains[m.actor].final_defense)
    }

    pub(super) fn on_city_sculk(&self, i: usize, j: usize) -> bool {
        let Some(k) = self.brains[i].city else {
            return false;
        };
        let m = &self.city.towers[k];
        m.p.unlimited && m.s.active && self.city_floor(k, j).is_some()
    }

    pub(super) fn city_search(&self, i: usize, base: f64) -> f64 {
        let Some(k) = self.brains[i].city else {
            return base;
        };
        let m = &self.city.towers[k];
        if m.p.unlimited && m.s.active {
            self.city_range(k, base)
        } else {
            base
        }
    }

    fn city_range(&self, k: usize, base: f64) -> f64 {
        let m = &self.city.towers[k];
        self.city.domains[&m.p.owner].range(
            self.positions[m.actor],
            base,
            self.brains[m.actor].final_defense,
        )
    }

    fn city_refresh(&mut self, k: usize) {
        let m = &mut self.city.towers[k];
        let p = m.p;
        let d = &self.city.domains[&p.owner];
        m.s.active = d.resonates(cell(self.positions[m.actor]));
        m.s.resonance = if m.s.active {
            ancient::resonance(
                d.count().into(),
                p.full.into(),
                p.max.into(),
                p.resonance_cap,
            )
        } else {
            0.
        };
    }

    pub(super) fn tick_city(&mut self) {
        let first = self.city.initialized;
        let total = self.city.towers.len();
        for k in first..total {
            let m = &mut self.city.towers[k];
            let p = m.p;
            m.s.retaliation = p.retaliation;
            m.s.cooldown = p.starting_cooldown;
            let domain = self.city.domains.entry(p.owner).or_default();
            domain.next_pulse = domain.next_pulse.max(self.tick + u64::from(p.start_pulse));
            domain.growth = domain.growth.max(p.prior_growth);
        }
        self.city.initialized = total;
        // Every tower sees the same board before the strongest Warden is selected.
        for k in 0..total {
            self.city_refresh(k);
        }
        for k in 0..total {
            let m = &mut self.city.towers[k];
            let i = m.actor;
            m.s.retaliation = m.s.retaliation.saturating_sub(1);
            if self.health[i].hp <= 0. || self.brains[i].asleep > 0 {
                continue;
            }
            if m.s.cooldown > 0 {
                m.s.cooldown -= 1;
            } else if m.p.role != CATALYST {
                self.city_cast(k);
            }
            self.city_pulse(k);
        }
    }

    fn city_targets(&self, k: usize, center: Position, radius: f64) -> Vec<usize> {
        let i = self.city.towers[k].actor;
        let mut targets = Vec::new();
        self.grid.query(center, radius, &mut targets);
        targets.retain(|&j| self.in_lane(i, j));
        targets
    }

    fn city_nearest(&self, targets: &mut Vec<usize>, center: Position, limit: usize) {
        // AreaEffectService retains encounter order unless a cap actually trims the list.
        if targets.len() <= limit {
            return;
        }
        targets.sort_by(|&a, &b| {
            let order = |j| self.city.enemies.get(&j).map_or(j as u32, |p| p.0);
            center
                .distance_sq(self.positions[a])
                .total_cmp(&center.distance_sq(self.positions[b]))
                .then_with(|| order(a).cmp(&order(b)))
        });
        targets.truncate(limit);
    }

    fn city_hit(&mut self, k: usize, j: usize, base: f64, marked: bool, ratio: f64) -> bool {
        let m = &self.city.towers[k];
        let mark = if marked {
            self.city.mark(j, Some(m.p.owner), self.tick)
        } else {
            0.
        };
        let damage = m.p.spell(m.s, base, mark, self.brains[j].sent) * ratio;
        let i = m.actor;
        let hp = self.hp(j);
        self.hit_as(i, j, damage, false, DamageType::Magic);
        if self.hp(j) < hp {
            self.city.towers[k].s.hits += 1;
            return true;
        }
        false
    }

    fn city_cast(&mut self, k: usize) {
        let m = self.city.towers[k];
        let p = m.p;
        let i = m.actor;
        let pos = self.positions[i];
        let range = self.units[i].stats.range;
        let mut targets = self.city_targets(k, pos, self.city_search(i, range));
        targets.retain(|&j| {
            pos.distance_sq(self.positions[j]) <= range * range || self.on_city_sculk(i, j)
        });
        if targets.is_empty() {
            return;
        }
        self.city.towers[k].s.casts += 1;
        self.city.towers[k].s.cooldown = p.cooldown.max(1);
        if p.role == WARDEN {
            targets.sort_by(|&a, &b| {
                self.health[b]
                    .max
                    .total_cmp(&self.health[a].max)
                    .then_with(|| {
                        pos.distance_sq(self.positions[a])
                            .total_cmp(&pos.distance_sq(self.positions[b]))
                    })
                    .then_with(|| self.units[a].uuid.cmp(&self.units[b].uuid))
            });
            let limit = ancient::sonic(p.targets as f64, p.extra as f64, m.s.active, 0.) as usize;
            for (n, j) in targets.into_iter().take(limit).enumerate() {
                let hp = ancient::hp_damage(self.hp(j), self.health[j].max, p.health_ratio, true);
                let base = (p.damage + hp) * if n == 0 { 1. } else { p.secondary };
                self.city_hit(k, j, base, n == 0 || p.sonic, 1.);
            }
            return;
        }
        let primary = self.brains[i]
            .target
            .filter(|j| targets.contains(j))
            .unwrap_or_else(|| {
                targets
                    .into_iter()
                    .min_by(|&a, &b| {
                        pos.distance_sq(self.positions[a])
                            .total_cmp(&pos.distance_sq(self.positions[b]))
                    })
                    .unwrap()
            });
        if p.role == SENSOR {
            if self.city_hit(k, primary, p.damage, true, 1.) && self.hp(primary) > 0. {
                self.city
                    .apply(primary, k, false, p.mark, p.mark_ticks, self.tick);
                if p.detected && self.city_floor(k, primary).is_some() {
                    let center = self.positions[primary];
                    let mut hits = self.city_targets(k, center, p.share_radius);
                    hits.retain(|&j| j != primary && self.city.mark(j, None, self.tick) <= 0.);
                    self.city_nearest(&mut hits, center, p.share_limit);
                    for j in hits {
                        self.city.apply(j, k, true, p.mark, p.mark_ticks, self.tick);
                    }
                }
            }
        } else if p.role == SHRIEKER {
            for j in self.city_targets(k, self.positions[primary], p.radius) {
                let hp = ancient::hp_damage(self.hp(j), self.health[j].max, p.health_ratio, false);
                self.city_hit(k, j, p.damage + hp, true, 1.);
                if self.hp(j) > 0. {
                    self.brains[j].slow.apply(self.tick, p.slow, p.slow_ticks);
                }
            }
        }
    }

    fn city_pulse(&mut self, k: usize) {
        let m = self.city.towers[k];
        let p = m.p;
        if p.role != WARDEN
            || p.pulse_centers == 0
            || !p.active
            || self.tick < self.city.domains[&p.owner].next_pulse
        {
            return;
        }
        let i = m.actor;
        let strongest = self
            .city
            .towers
            .iter()
            .enumerate()
            .filter(|(_, t)| {
                t.p.owner == p.owner
                    && t.p.role == WARDEN
                    && self.hp(t.actor) > 0.
                    && self.brains[t.actor].final_defense == self.brains[i].final_defense
                    && self.units[t.actor].lane == self.units[i].lane
            })
            .max_by(|(_, a), (_, b)| {
                let power = |t: &Member| t.p.spell(t.s, t.p.damage, 0., false);
                power(a)
                    .total_cmp(&power(b))
                    .then_with(|| a.p.order.cmp(&b.p.order))
            });
        if strongest.is_none_or(|(idx, _)| idx != k) {
            return;
        }
        let mut centers = Vec::new();
        for j in self.city_targets(
            k,
            self.positions[i],
            self.city_range(k, self.units[i].stats.range),
        ) {
            if self.city.mark(j, Some(p.owner), self.tick) > 0.
                && let Some(at) = self.city_floor(k, j)
                && !centers.contains(&at)
            {
                centers.push(at);
                if centers.len() == p.pulse_centers {
                    break;
                }
            }
        }
        if centers.is_empty() {
            return;
        }
        self.city.domains.get_mut(&p.owner).unwrap().next_pulse =
            self.tick + u64::from(p.pulse_cooldown);
        self.city.towers[k].s.pulses += 1;
        self.city.towers[k].s.sites += centers.len() as u32;
        for at in centers {
            let mut hits = self.city_targets(k, at, p.pulse_radius);
            self.city_nearest(&mut hits, at, p.pulse_limit);
            for j in hits {
                self.city_hit(k, j, p.damage, true, p.pulse_ratio);
            }
        }
    }

    pub(super) fn city_incoming(&self, k: usize, amount: f64) -> f64 {
        let m = &self.city.towers[k];
        let amount = f64::from(amount as f32);
        if m.p.role == CATALYST && m.s.active {
            ancient::damage_taken(amount, m.p.reduction)
        } else {
            amount
        }
    }
    pub(super) fn city_retaliation(&mut self, k: usize) {
        let m = &mut self.city.towers[k];
        let p = m.p;
        if p.role != CATALYST || m.s.retaliation > 0 {
            return;
        }
        m.s.retaliation = p.cooldown.max(1);
        if p.radius <= 0. || p.damage <= 0. {
            return;
        }
        m.s.casts += 1;
        let pos = self.positions[m.actor];
        for j in self.city_targets(k, pos, p.radius) {
            self.city_hit(k, j, p.damage, true, 1.);
        }
    }
    pub(super) fn settle_city_growth(&mut self) {
        if self.city.towers.is_empty() {
            return;
        }
        // PlayerLane pays rewards by active-monster order, even when sonic hits use another order.
        let mut kills = self
            .deaths
            .iter()
            .filter_map(|&(source, dead)| {
                if self.units[dead].monster {
                    self.brains[source].city.map(|k| (dead, k))
                } else {
                    None
                }
            })
            .collect::<Vec<_>>();
        kills.sort_unstable();
        for (dead, k) in kills {
            self.city_kill(k, dead);
        }
    }

    fn city_kill(&mut self, k: usize, dead: usize) {
        let p = self.city.towers[k].p;
        if self.city.enemies.get(&dead).is_some_and(|e| !e.1)
            || !self.city.towers.iter().any(|t| {
                t.p.owner == p.owner && !self.brains[t.actor].final_defense && self.hp(t.actor) > 0.
            })
        {
            return;
        }
        if self
            .city
            .domains
            .get_mut(&p.owner)
            .is_some_and(|d| d.kill(cell(self.positions[dead]), p.growth_cap, p.max))
        {
            for n in 0..self.city.towers.len() {
                if self.city.towers[n].p.owner == p.owner {
                    self.city_refresh(n);
                }
            }
        }
    }
}
