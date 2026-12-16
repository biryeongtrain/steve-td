use super::{Battle, DamageType, Effect, Position};
use crate::ocean::*;

#[derive(Default)]
pub(super) struct Sea {
    members: Vec<Member>,
    initialized: usize,
    targets: Vec<usize>,
    allocation: Vec<f64>,
}
#[derive(Default)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
    damage: Effect,
    speed: Effect,
    links: Vec<usize>,
    sources: Vec<usize>,
}
impl Member {
    fn original(&self) -> Position {
        Position {
            x: self.p.x.into(),
            y: self.p.y.into(),
            z: self.p.z.into(),
        }
    }
    fn open(&self) -> bool {
        self.s.water + EPS < self.p.soft_cap()
    }
    fn drain(&mut self, amount: f64, trigger: bool) {
        if amount <= 0. {
            return;
        }
        let spent = amount.min(self.s.water);
        self.s.water = (self.s.water - amount).max(0.);
        if trigger && self.p.threshold > 0. && self.p.attack() {
            self.s.spent += spent;
            let n = charges(self.s.spent, self.p.threshold);
            self.s.charges = self.s.charges.saturating_add(n);
            self.s.spent = (self.s.spent - f64::from(n) * self.p.threshold).max(0.);
        }
        if self.s.tide {
            self.s.water = self.s.water.max(self.p.soft_cap());
        }
    }
}
impl Sea {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.initialized = 0;
        self.targets.clear();
        self.allocation.clear();
    }
    pub(super) fn hunter(&self, k: usize) -> bool {
        let m = &self.members[k];
        m.p.role == COD && m.s.water > 0.
    }
    pub(super) fn incoming(&self, k: usize, amount: f64) -> f64 {
        let m = &self.members[k];
        let base = f64::from(amount as f32);
        if m.p.role == TANK && m.s.water > 0. {
            mitigate(base, m.p.reduction)
        } else {
            base
        }
    }
}

impl Battle {
    pub fn ocean(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].ocean.get_or_insert_with(|| {
            self.sea.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.sea.members.len() - 1
        });
        &mut self.sea.members[k].p
    }
    pub fn ocean_state(&self, i: usize) -> State {
        self.brains[i].ocean.map_or(State::default(), |k| {
            let m = &self.sea.members[k];
            let mut s = m.s;
            s.power = m.damage.get(self.tick);
            s.speed = m.speed.get(self.tick);
            s
        })
    }
    fn ocean_lane(&self, k: usize, l: usize) -> bool {
        let a = &self.sea.members[k];
        let b = &self.sea.members[l];
        a.p.player == b.p.player
            && self.units[a.actor].lane == self.units[b.actor].lane
            && self.allies(a.actor, b.actor)
    }
    fn ocean_distance(&self, k: usize, l: usize) -> f64 {
        let cell = |n: usize| {
            let p = self.positions[self.sea.members[n].actor];
            Position {
                x: p.x.floor(),
                y: p.y.floor(),
                z: p.z.floor(),
            }
        };
        cell(k).distance_sq(cell(l))
    }
    fn prepare_ocean(&mut self) {
        let start = self.sea.initialized;
        let end = self.sea.members.len();
        if start == end {
            return;
        }
        for m in &mut self.sea.members[start..] {
            let i = m.actor;
            if m.p.health > 0. {
                self.health[i].hp = m.p.health.min(self.health[i].max);
            }
            if m.p.final_defense {
                self.brains[i].final_defense = true;
            }
            m.s.water = m.p.initial;
        }
        // Source links persist across movement. Supply counts still exclude dead and deployed sources.
        for k in start..end {
            let m = &self.sea.members[k];
            if m.p.role != SOURCE {
                continue;
            }
            let src = m.original();
            let range = m.p.supply_radius;
            let links: Vec<_> = (0..end)
                .filter(|&l| {
                    let target = &self.sea.members[l];
                    target.p.role != SOURCE
                        && self.hp(target.actor) > 0.
                        && self.ocean_lane(k, l)
                        && src.distance_sq(target.original()) <= range * range
                })
                .collect();
            for &l in &links {
                self.sea.members[l].sources.push(k);
            }
            self.sea.members[k].links = links;
        }
        // Java calls onWaveStarted in placement order, including the opening floor.
        for k in start..end {
            let m = &mut self.sea.members[k];
            if m.p.role == SOURCE {
                let amount = m.p.opening;
                self.ocean_supply(k, amount);
            } else {
                m.s.water = m.s.water.max(m.p.minimum);
            }
        }
        self.sea.initialized = end;
    }
    fn ocean_supply(&mut self, k: usize, amount: f64) -> bool {
        let m = &self.sea.members[k];
        if self.hp(m.actor) <= 0.
            || self.brains[m.actor].final_defense
            || amount <= 0.
            || m.links.is_empty()
        {
            return false;
        }
        let p = m.p;
        let amount = amount * p.boost;
        let mut allocated = std::mem::take(&mut self.sea.allocation);
        allocated.clear();
        allocated.resize(self.sea.members.len(), 0.);
        let lowest = if p.recycle {
            m.links
                .iter()
                .copied()
                .filter(|&l| {
                    let other = &self.sea.members[l];
                    self.hp(other.actor) > 0. && other.open()
                })
                .min_by(|&a, &b| {
                    let first = &self.sea.members[a];
                    let second = &self.sea.members[b];
                    first
                        .s
                        .water
                        .total_cmp(&second.s.water)
                        .then_with(|| first.p.order.cmp(&second.p.order))
                })
        } else {
            None
        };
        for &l in &m.links {
            let target = &self.sea.members[l];
            if self.hp(target.actor) <= 0. {
                continue;
            }
            if !p.recycle || target.open() {
                allocated[l] += amount;
            } else if let Some(other) = lowest {
                allocated[other] += amount;
            }
        }
        let mut changed = false;
        for (l, &allocation) in allocated.iter().enumerate() {
            if allocation <= 0. {
                continue;
            }
            let n = self.sea.members[l]
                .sources
                .iter()
                .filter(|&&s| {
                    let i = self.sea.members[s].actor;
                    self.hp(i) > 0. && !self.brains[i].final_defense
                })
                .count() as u32;
            let target = &mut self.sea.members[l];
            let value = supply(
                allocation,
                stack(n, p.decay),
                target.s.water,
                target.p.soft_cap(),
                p.stop,
            );
            if value > EPS {
                target.s.water += value;
                changed = true;
            }
        }
        self.sea.allocation = allocated;
        if changed {
            self.sea.members[k].s.supplies += 1;
        }
        changed
    }
    fn ocean_targets(&self, k: usize, role: u8, radius: f64, out: &mut Vec<usize>) {
        out.clear();
        if radius <= 0. {
            return;
        }
        for (l, m) in self.sea.members.iter().enumerate() {
            if l == k
                || m.p.role == SOURCE
                || self.hp(m.actor) <= 0.
                || !self.ocean_lane(k, l)
                || self.ocean_distance(k, l) > radius * radius
            {
                continue;
            }
            if match role {
                TANK => m.p.role != TANK,
                SUPPORT => self.units[m.actor].stats.damage > 0.,
                HEALER => self.hp(m.actor) < self.health[m.actor].max,
                _ => false,
            } {
                out.push(l);
            }
        }
    }
    fn ocean_support(&mut self, k: usize) -> bool {
        let m = &self.sea.members[k];
        let p = m.p;
        let empowered = p.empowered(m.s.water);
        let required = cost(p.ability_cost, empowered, p.cost_scale);
        if m.s.water + EPS < required {
            return false;
        }
        let radius = if p.role == HEALER {
            p.heal_radius
        } else {
            p.support_radius
        };
        let mut targets = std::mem::take(&mut self.sea.targets);
        self.ocean_targets(k, p.role, radius, &mut targets);
        let cast = !targets.is_empty();
        if cast {
            let factor = if empowered { p.effect } else { 1. };
            let m = &mut self.sea.members[k];
            m.drain(required, true);
            m.s.casts += 1;
            for &l in &targets {
                let m = &mut self.sea.members[l];
                if p.role == HEALER {
                    let j = m.actor;
                    self.heal(j, p.heal * factor);
                } else {
                    m.damage
                        .apply(self.tick, p.buff_damage * factor, p.buff_time);
                    m.speed.apply(self.tick, p.buff_speed * factor, p.buff_time);
                }
            }
        }
        self.sea.targets = targets;
        cast
    }
    pub(super) fn ocean_damaged(&mut self, k: usize, applied: f64) {
        let m = &self.sea.members[k];
        let p = m.p;
        if p.role != TANK
            || self.brains[m.actor].final_defense
            || m.s.transfer > 0
            || m.s.water <= 0.
            || m.s.water + EPS < p.transfer_cost
            || p.transfer_cap <= 0.
            || applied <= 0.
        {
            return;
        }
        let mut targets = std::mem::take(&mut self.sea.targets);
        self.ocean_targets(k, TANK, p.transfer_radius, &mut targets);
        if !targets.is_empty() {
            let m = &mut self.sea.members[k];
            m.drain(p.transfer_cost, true);
            m.s.transfer = p.transfer_time.max(1);
            m.s.moves += 1;
            let added = share(applied, p.transfer_cap, targets.len() as u32);
            for &l in &targets {
                self.sea.members[l].s.water += added;
            }
        }
        self.sea.targets = targets;
    }
    pub(super) fn tick_ocean(&mut self) {
        self.prepare_ocean();
        for k in 0..self.sea.members.len() {
            let m = &mut self.sea.members[k];
            let (p, i) = (m.p, m.actor);
            m.s.tide = p.role != SOURCE && tide(self.tick, p.period, p.duration);
            if self.health[i].hp <= 0. {
                continue;
            }
            if m.s.tide {
                m.s.water = m.s.water.max(p.soft_cap());
            }
            if self.brains[i].asleep == 0 {
                if m.s.action > 0 {
                    m.s.action -= 1;
                } else {
                    let interval = match p.role {
                        SOURCE if self.ocean_supply(k, p.supply) => Some(p.supply_interval),
                        SUPPORT if self.ocean_support(k) => Some(p.support_interval),
                        HEALER if self.ocean_support(k) => Some(p.heal_interval),
                        _ => None,
                    };
                    if let Some(n) = interval {
                        self.sea.members[k].s.action = n.max(1);
                    }
                }
            }
            let m = &mut self.sea.members[k];
            m.s.transfer = m.s.transfer.saturating_sub(1);
            if p.role != SOURCE && m.s.water <= 0. {
                m.s.dry += 1;
                if m.s.dry == 20 {
                    m.s.dry = 0;
                    let h = &mut self.health[i];
                    h.hp = loss(h.hp, h.max, p.dry_loss).max(0.);
                    if h.hp <= 0. {
                        self.deaths.push((i, i));
                        let id = self.units[i].id;
                        self.events.push(super::Event::Death {
                            source: id,
                            victim: id,
                        });
                        self.neutral_death(i);
                    }
                }
            } else {
                m.s.dry = 0;
            }
        }
        for m in &self.sea.members {
            let h = &mut self.health[m.actor];
            h.hp = f64::from(h.hp as f32).min(h.max);
        }
    }
    fn ocean_area(&mut self, k: usize, j: usize, amount: f64, current: bool) {
        let m = &self.sea.members[k];
        let (i, p) = (m.actor, m.p);
        let center = self.positions[j];
        let mut targets = std::mem::take(&mut self.sea.targets);
        self.grid.query(
            center,
            if current { p.current_radius } else { p.radius },
            &mut targets,
        );
        targets.retain(|&t| (current || t != j) && self.in_lane(i, t));
        if current && targets.len() > p.current_count as usize {
            targets.sort_by(|&a, &b| self.compare_nearby(center, a, b));
            targets.truncate(p.current_count as usize);
        }
        for &t in &targets {
            if current {
                self.hit_as(i, t, amount * p.current, false, DamageType::Magic);
            } else {
                self.hit(i, t, amount * p.splash, false);
            }
        }
        self.sea.targets = targets;
    }
    pub(super) fn ocean_strike(&mut self, k: usize, j: usize) {
        let m = &self.sea.members[k];
        let (i, p, s) = (m.actor, m.p, m.s);
        let income =
            p.role == COD && self.brains[j].sent && s.water + EPS >= p.attack_cost + p.income_cost;
        let splash = p.role == SALMON && s.water + EPS >= p.attack_cost + p.splash_cost;
        let factor = if s.water <= 0. {
            p.dry_damage
        } else {
            multiplier(
                p.coefficient,
                if income { p.income_scale } else { 1. },
                root(s.water, p.soft_cap(), p.scale),
            )
        };
        let bonus = m.damage.get(self.tick)
            + if self.village.active() {
                self.village_smith(i)
            } else {
                0.
            };
        let amount = self.attack_amount(i) * (1. + bonus) * factor;
        let hp = self.hp(j);
        self.hit(i, j, amount, false);
        if hp > self.hp(j) && !p.copy {
            self.relay_hit(i, j, amount);
            if s.charges > 0 {
                self.sea.members[k].s.charges -= 1;
                self.sea.members[k].s.bursts += 1;
                self.ocean_area(k, j, amount, true);
            }
        }
        if splash {
            self.ocean_area(k, j, amount, false);
        }
        let extra = if income {
            p.income_cost
        } else if splash {
            p.splash_cost
        } else {
            0.
        };
        let m = &mut self.sea.members[k];
        m.drain(p.attack_cost + extra, !p.copy);
        // TowerAttackMonsterGoal asks for the new interval after attack water has been spent.
        let base = self.units[i].stats.interval;
        let adjusted = if m.s.water <= 0. && p.attack() {
            period(base, p.dry_slow)
        } else {
            base
        };
        let speed = m.speed.get(self.tick);
        self.brains[i].cooldown =
            crate::rules::attack_period(f64::from(adjusted), 1. + speed, 1) as u32;
        if self.village.active() {
            self.brains[i].cooldown = self.village_period(i, self.brains[i].cooldown);
        }
    }
}
