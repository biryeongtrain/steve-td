use super::{Battle, DamageType};
use crate::dreams::*;

#[derive(Default)]
pub(super) struct Dreams {
    actors: Vec<usize>,
    slots: Vec<Slot>,
    affected: Vec<usize>,
    walkers: Vec<(usize, u32)>,
    spreading: bool,
    auxiliary: bool,
}
#[derive(Default)]
struct Slot {
    p: Profile,
    s: State,
    origin: Option<usize>,
    last: Option<usize>,
    next: u64,
    counters: Vec<(usize, u64)>,
}
impl Dreams {
    pub(super) fn active(&self) -> bool {
        !self.actors.is_empty()
    }
    pub(super) fn clear(&mut self) {
        self.actors.clear();
        self.slots.clear();
        self.affected.clear();
        self.walkers.clear();
        self.spreading = false;
        self.auxiliary = false;
    }
    pub(super) fn state(&self, i: usize) -> State {
        self.slots.get(i).map(|slot| slot.s).unwrap_or_default()
    }
    fn ensure(&mut self, len: usize) {
        if self.slots.len() < len {
            self.slots.resize_with(len, Slot::default);
        }
    }
    pub(super) fn guard(&self, i: usize, j: usize, amount: f64) -> f64 {
        let Some(m) = self.slots.get(j) else {
            return amount;
        };
        if m.p.role == WALKER && self.state(i).stacks > 0 {
            guard(f64::from(amount as f32), m.p.guard)
        } else {
            amount
        }
    }
}

impl Battle {
    pub fn dream(&mut self, i: usize) -> &mut Profile {
        self.dreams.ensure(self.units.len());
        if !self.brains[i].dream {
            self.brains[i].dream = true;
            self.dreams.actors.push(i);
        }
        &mut self.dreams.slots[i].p
    }
    pub fn dream_state(&self, i: usize) -> State {
        self.dreams.state(i)
    }
    fn dream_lane(&self, i: usize, j: usize) -> bool {
        self.units[i].lane == self.units[j].lane && self.allies(i, j)
    }
    fn dream_hero(&self, source: usize) -> Option<usize> {
        let player = self.dreams.slots[source].p.player;
        self.dreams.actors.iter().copied().find(|&h| {
            let p = self.dreams.slots[h].p;
            p.role == SUCCUBUS
                && p.player == player
                && self.hp(h) > 0.
                && self.dream_lane(h, source)
        })
    }
    fn dream_source(&self, j: usize) -> Option<usize> {
        let m = &self.dreams.slots[j];
        if let Some(i) = m.last
            && self.hp(i) > 0.
        {
            return Some(i);
        }
        let source = m.origin?;
        let player = self.dreams.slots[source].p.player;
        self.dreams.actors.iter().copied().find(|&i| {
            self.hp(i) > 0. && self.dreams.slots[i].p.player == player && self.dream_lane(source, i)
        })
    }
    fn dream_sync(&mut self, j: usize) {
        let Some(source) = self.dreams.slots[j].origin else {
            return;
        };
        let p = self.dreams.slots[source].p;
        let mut factor = if self.dream_hero(source).is_some() {
            1. + p.amp
        } else {
            1.
        };
        let s = &mut self.dreams.slots[j].s;
        if self.units[j].monster {
            s.slow = effect(s.stacks, p.slow, factor);
            s.fatigue = effect(s.stacks, p.fatigue, factor);
        } else {
            if p.lucid {
                factor *= 1. + p.lucid_bonus;
            }
            s.power = effect(s.stacks, p.power, factor);
            s.haste = effect(s.stacks, p.haste, factor);
        }
    }
    pub fn dream_add(&mut self, i: usize, j: usize, amount: u32) -> bool {
        if !self.brains[i].dream || amount == 0 || self.hp(j) <= 0. || !self.dream_lane(i, j) {
            return false;
        }
        self.dreams.ensure(self.units.len());
        let p = self.dreams.slots[i].p;
        let monster = self.units[j].monster;
        let m = &mut self.dreams.slots[j];
        if m.p.role == SUCCUBUS {
            return false;
        }
        if m.s.sleep == 0 && m.s.immunity == 0 {
            if m.s.stacks == 0 {
                m.origin = Some(i);
            }
            m.last = Some(i);
        }
        let changed = m.s.add(p, amount, monster);
        let source = m.origin.unwrap_or(i);
        let execute_now = monster && m.s.sleep > 0 && m.s.times >= p.executions;
        self.dream_sync(j);
        if execute_now && let Some(hero) = self.dream_hero(source) {
            self.dreams.slots[hero].s.executions += 1;
            self.hit_as(
                hero,
                j,
                execute(self.health[j].max),
                false,
                DamageType::True,
            );
            if self.hp(j) <= 0. {
                self.dream_absorb(hero, j);
            }
            self.dreams.slots[j] = Slot::default();
        }
        changed
    }
    fn dream_absorb(&mut self, i: usize, j: usize) {
        if self.hp(i) <= 0. {
            return;
        }
        let p = self.dreams.slots[i].p;
        let attack = absorb(self.units[j].stats.damage, p.steal);
        let health = absorb(self.health[j].max, p.health_gain);
        for n in 0..self.dreams.actors.len() {
            let l = self.dreams.actors[n];
            let q = self.dreams.slots[l].p;
            if q.role != SUCCUBUS || q.player != p.player || !self.dream_lane(i, l) {
                continue;
            }
            let s = &mut self.dreams.slots[l].s;
            s.absorbed += 1;
            s.stored_damage += attack;
            s.stored_health += health;
            self.health[l].max = q.base + s.stored_health;
        }
        self.heal(i, health);
    }
    pub(super) fn dream_select(&self, i: usize) -> Option<usize> {
        let hero = self.dreams.slots[i].p.role == SUCCUBUS;
        self.slots.iter().copied().min_by(|&a, &b| {
            let x = self.dream_state(a);
            let y = self.dream_state(b);
            (if hero {
                y.times.cmp(&x.times)
            } else {
                std::cmp::Ordering::Equal
            })
            .then_with(|| y.stacks.cmp(&x.stacks))
            .then_with(|| {
                self.positions[i]
                    .distance_sq(self.positions[a])
                    .total_cmp(&self.positions[i].distance_sq(self.positions[b]))
            })
        })
    }
    fn dream_pulse(&mut self, i: usize) {
        let p = self.dreams.slots[i].p;
        let origin = self.positions[i];
        let mut group = std::mem::take(&mut self.dreams.affected);
        self.grid.query(origin, p.range, &mut group);
        group.retain(|&j| self.units[j].monster && self.hp(j) > 0. && self.dream_lane(i, j));
        group.sort_by_key(|&j| std::cmp::Reverse(self.dream_state(j).stacks));
        for &t in group.iter().take(p.enemies as usize) {
            self.dream_add(i, t, 1);
        }
        self.grid.query(origin, p.range, &mut group);
        group.retain(|&j| {
            !self.units[j].monster
                && self.hp(j) > 0.
                && self.dream_lane(i, j)
                && self.dreams.slots[j].p.role != SUCCUBUS
        });
        group.sort_by_key(|&j| self.dream_state(j).stacks);
        for &t in group.iter().take(p.friends as usize) {
            if self.tick >= self.dreams.slots[t].next && self.dream_add(i, t, 1) {
                self.dreams.slots[t].next = self.tick + 80;
            }
        }
        self.dreams.affected = group;
        let s = &mut self.dreams.slots[i].s;
        s.action = p.pulse;
        s.pulses += 1;
    }
    fn dream_wake(&mut self, j: usize) {
        let Some(owner) = self.dreams.slots[j].origin else {
            return;
        };
        let p = self.dreams.slots[owner].p;
        let monster = self.units[j].monster;
        let s = &mut self.dreams.slots[j].s;
        let amount = bonus(s.lost, if monster { p.wake } else { p.self_wake });
        s.clear();
        s.immunity = p.immunity;
        s.wakes += 1;
        let actor = self.dream_source(j);
        if amount > 0. {
            if monster {
                if let Some(i) = actor {
                    self.hit_as(i, j, amount, false, DamageType::Magic);
                }
            } else {
                self.hit_as(j, j, f64::from(amount as f32), false, DamageType::Magic);
            }
        }
        let Some(i) = actor else {
            return;
        };
        if self.hp(j) <= 0. || self.dreams.spreading {
            return;
        }
        self.dreams.spreading = true;
        let point = self.positions[j];
        let mut nearby = std::mem::take(&mut self.dreams.affected);
        self.grid.query(point, p.radius, &mut nearby);
        for &k in &nearby {
            if k != j && self.units[k].monster && self.in_lane(i, k) {
                self.dream_add(i, k, p.spread);
            }
        }
        for &k in &nearby {
            if k != j && !self.units[k].monster && self.dream_lane(i, k) {
                self.dream_add(i, k, p.spread);
            }
        }
        if amount > 0. {
            for &k in &nearby {
                if k != j && self.in_lane(i, k) {
                    self.hit_as(i, k, amount, false, DamageType::Magic);
                }
            }
        }
        self.dreams.affected = nearby;
        self.dreams.spreading = false;
    }
    fn dream_infect(&mut self, j: usize) {
        let Some(origin) = self.dreams.slots[j].origin else {
            return;
        };
        let p = self.dreams.slots[origin].p;
        let depth = self.dreams.slots[j].s.depth;
        if depth >= p.depth || p.infection_count == 0 || self.dreams.auxiliary && depth == 0 {
            return;
        }
        let Some(i) = self.dream_source(j) else {
            return;
        };
        let mut group = std::mem::take(&mut self.dreams.affected);
        self.grid
            .query(self.positions[j], p.infection_range, &mut group);
        let mut remaining = p.infection_count;
        for &k in &group {
            if remaining == 0 {
                break;
            }
            if k == j || !self.in_lane(i, k) {
                continue;
            }
            let m = &mut self.dreams.slots[k];
            if m.s.sleep > 0 || m.s.immunity > 0 {
                continue;
            }
            m.origin = Some(origin);
            m.last = Some(i);
            m.s.begin(p.infection_duration, depth + 1);
            remaining -= 1;
            self.dreams.slots[origin].s.spreads += 1;
        }
        self.dreams.affected = group;
    }
    pub(super) fn dream_hurt(&mut self, i: usize, j: usize, amount: f64) {
        self.dreams.ensure(self.units.len());
        let monster = self.units[j].monster;
        if !monster && !self.units[i].monster {
            return;
        }
        let asleep = self.dreams.slots[j].s.sleep > 0;
        if !monster && !asleep && self.dreams.slots[j].p.role == WALKER {
            let p = self.dreams.slots[j].p;
            let pairs = &mut self.dreams.slots[j].counters;
            let ready = if let Some((_, t)) = pairs.iter_mut().find(|(k, _)| *k == i) {
                if self.tick >= *t {
                    *t = self.tick + u64::from(p.counter_delay);
                    true
                } else {
                    false
                }
            } else {
                pairs.push((i, self.tick + u64::from(p.counter_delay)));
                true
            };
            if ready {
                self.dream_add(j, i, p.counter);
            }
            let limit = (self.health[j].max * 0.10).max(1.);
            self.dreams.slots[j].s.self_damage += amount;
            while self.dreams.slots[j].s.self_damage + 1e-9 >= limit {
                self.dreams.slots[j].s.self_damage -= limit;
                if !self.dream_add(j, j, 1) {
                    break;
                }
            }
        }
        let m = &mut self.dreams.slots[j];
        if m.s.sleep == 0 || amount <= 0. {
            return;
        }
        if monster {
            m.last = Some(i);
        }
        m.s.lost += amount;
        let lost = m.s.lost;
        let origin = m.origin.unwrap();
        let p = self.dreams.slots[origin].p;
        if self.hp(j) <= 0. {
            if monster {
                self.dream_infect(j);
                self.dreams.slots[j] = Slot::default();
            } else {
                self.dreams.slots[j].s.clear();
            }
        } else if wake(
            lost,
            self.health[j].max,
            if monster {
                p.threshold
            } else {
                p.self_threshold
            },
        ) {
            self.dream_wake(j);
        }
    }
    fn dream_nearest(&self, source: usize, point: usize, range: f64) -> Option<usize> {
        let distance = |j: usize| self.positions[j].distance_sq(self.positions[point]);
        (0..self.units.len())
            .filter(|&j| j != point && self.in_lane(source, j) && distance(j) <= range * range)
            .min_by(|&a, &b| distance(a).total_cmp(&distance(b)))
    }
    fn dream_tick_slot(&mut self, j: usize) {
        let Some(origin) = self.dreams.slots[j].origin else {
            return;
        };
        let p = self.dreams.slots[origin].p;
        let monster = self.units[j].monster;
        if self.hp(j) <= 0. {
            if monster {
                self.dreams.slots[j] = Slot::default();
            } else {
                self.dreams.slots[j].s.clear();
                self.dream_sync(j);
            }
            return;
        }
        if self.dreams.slots[j].s.sleep > 0 {
            let mut interval = p.attack_interval;
            if monster {
                interval = 0;
                if p.walk_interval > 0 {
                    let position = self
                        .dreams
                        .walkers
                        .iter()
                        .position(|&(other, _)| self.dream_lane(origin, other));
                    let count = if let Some(idx) = position {
                        self.dreams.walkers[idx].1 += 1;
                        self.dreams.walkers[idx].1
                    } else {
                        self.dreams.walkers.push((origin, 1));
                        1
                    };
                    if count <= p.walk_count {
                        interval = p.walk_interval;
                    }
                }
            }
            let s = &mut self.dreams.slots[j].s;
            s.progress = if interval == 0 { 0 } else { s.progress + 1 };
            if interval > 0 && s.progress >= interval {
                s.progress = 0;
                if monster {
                    if self.brains[j].stun == 0
                        && let Some(i) = self.dream_source(j)
                        && let Some(t) = self.dream_nearest(i, j, f64::INFINITY)
                    {
                        self.dreams.slots[j].s.walks += 1;
                        let amount = self.attack_amount(j) * p.walk_ratio;
                        self.dreams.auxiliary = true;
                        self.hit_as(i, t, amount, false, DamageType::Magic);
                        self.dreams.auxiliary = false;
                    }
                } else if self.units[j].stats.damage > 0.
                    && let Some(t) = self.dream_nearest(j, j, self.range(j))
                {
                    self.dreams.auxiliary = true;
                    if self.brains[j].dream {
                        self.dream_strike(j, t, p.attack_ratio);
                    } else {
                        self.hit(j, t, self.attack_amount(j) * p.attack_ratio, false);
                    }
                    self.dreams.auxiliary = false;
                }
            }
        }
        let s = &mut self.dreams.slots[j].s;
        s.immunity = s.immunity.saturating_sub(1);
        if s.sleep > 0 {
            s.sleep -= 1;
            if s.sleep == 0 {
                self.dream_wake(j);
            }
        } else if s.stacks > 0 {
            s.left = s.left.saturating_sub(1);
            if s.left == 0 {
                s.clear();
            }
        }
        self.dream_sync(j);
    }
    pub(super) fn tick_dreams(&mut self) {
        if !self.dreams.active() {
            return;
        }
        self.dreams.ensure(self.units.len());
        self.dreams.walkers.clear();
        let mut order = std::mem::take(&mut self.dreams.affected);
        order.clear();
        for i in 0..self.units.len() {
            if self.units[i].monster {
                continue;
            }
            if self.brains[i].dream && self.tick == 1 {
                let m = &mut self.dreams.slots[i];
                if m.p.initial > 0. {
                    self.health[i].hp = m.p.initial.min(self.health[i].max);
                }
                m.s.absorbed = m.p.absorbed;
                m.s.stored_damage = m.p.stored_damage;
                m.s.stored_health = m.p.stored_health;
            }
            self.dream_tick_slot(i);
        }
        for j in 0..self.units.len() {
            if self.units[j].monster && self.dreams.slots[j].origin.is_some() {
                order.push(j);
            }
        }
        order.sort_unstable_by_key(|&j| {
            let uuid = self.units[j].uuid;
            ((uuid >> 64) as i64, uuid as i64, j)
        });
        for &j in &order {
            self.dream_tick_slot(j);
        }
        self.dreams.affected = order;
        for k in 0..self.dreams.actors.len() {
            let i = self.dreams.actors[k];
            let m = &mut self.dreams.slots[i];
            let h = &mut self.health[i];
            h.hp = f64::from(h.hp as f32).min(h.max);
            if h.hp <= 0. || m.p.role != LULLABY || m.s.sleep > 0 || self.brains[i].asleep > 0 {
                continue;
            }
            if m.s.action > 0 {
                m.s.action -= 1;
            } else {
                self.dream_pulse(i);
            }
        }
    }
    pub(super) fn dream_strike(&mut self, i: usize, j: usize, scale: f64) {
        let p = self.dreams.slots[i].p;
        let mut amount = self.attack_amount(i);
        if p.role == SUCCUBUS {
            amount = attack(amount, self.dream_state(i).stored_damage);
        }
        if p.role == NIGHTMARE && self.dream_state(j).sleep > 0 {
            amount = power(amount, p.nightmare);
        }
        let amount = amount * scale;
        let hp = self.hp(j);
        let killed = self.resolve_hit(i, j, amount, false, DamageType::Magic);
        if self.hp(j) >= hp {
            return;
        }
        if !p.copy && !self.dreams.auxiliary {
            self.relay_hit(i, j, amount);
        }
        if self.hp(j) <= 0. {
            if p.role == SUCCUBUS && killed {
                self.dream_absorb(i, j);
            }
            return;
        }
        let add = match p.role {
            DUST => {
                let s = &mut self.dreams.slots[i].s;
                s.attacks += 1;
                due(s.attacks, p.every)
            }
            NIGHTMARE => self.dream_state(j).stacks >= p.minimum,
            SUCCUBUS => true,
            _ => false,
        };
        if add {
            self.dream_add(i, j, 1);
        }
    }
}
