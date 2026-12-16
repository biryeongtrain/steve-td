use super::{Battle, DamageType};
use crate::agency::*;
use std::collections::HashMap;

#[derive(Default)]
pub(super) struct UnitGroup {
    members: Vec<Agent>,
    foes: Vec<Enemy>,
    pairs: HashMap<(usize, usize), Crossfire>,
    area: Vec<usize>,
    ready: usize,
}
#[derive(Default)]
struct Agent {
    i: usize,
    p: Profile,
    s: State,
    base_range: f64,
    base_period: u32,
    time: Option<u64>,
    closed: bool,
}
struct Crossfire {
    original: i64,
    copy: i64,
    root: i64,
}
impl Default for Crossfire {
    fn default() -> Self {
        Self {
            original: -1_000_000,
            copy: -1_000_000,
            root: -1_000_000,
        }
    }
}
impl UnitGroup {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.foes.clear();
        self.pairs.clear();
        self.area.clear();
        self.ready = 0;
    }
    fn foe(&self, i: usize) -> Enemy {
        self.foes.get(i).copied().unwrap_or(Enemy {
            order: i as u32,
            ..Default::default()
        })
    }
}
impl Battle {
    pub fn agency(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].agency.get_or_insert_with(|| {
            self.agents.members.push(Agent {
                i,
                base_range: self.units[i].stats.range,
                base_period: self.units[i].stats.interval,
                ..Default::default()
            });
            self.agents.members.len() - 1
        });
        &mut self.agents.members[k].p
    }
    pub fn agency_enemy(&mut self, i: usize, progress: f64, flags: u32, order: u32) {
        if i >= self.agents.foes.len() {
            let start = self.agents.foes.len();
            self.agents
                .foes
                .extend((start..self.units.len()).map(|j| Enemy {
                    order: j as u32,
                    ..Default::default()
                }));
        }
        self.agents.foes[i] = Enemy {
            progress,
            flags,
            order,
        };
    }
    pub fn agency_clock(&mut self, i: usize, now: u32) {
        if let Some(k) = self.brains[i].agency {
            self.agents.members[k].time = Some(now.into());
        }
    }
    pub(super) fn tick_agency(&mut self) {
        for (k, m) in self.agents.members.iter_mut().enumerate() {
            let i = m.i;
            let p = m.p;
            if k >= self.agents.ready {
                self.health[i].hp = p.start.min(self.health[i].max);
                m.s.save_hp = self.health[i].hp;
                // Counting live copies in Java syncs the entity float HP back to its tower.
                if p.copy {
                    self.health[i].hp = f64::from(self.health[i].hp as f32).min(self.health[i].max);
                }
                self.units[i].stats.interval = p.attack_interval(m.base_period);
                if p.finale {
                    self.brains[i].final_defense = true;
                }
            }
            self.units[i].stats.range = p.range(m.base_range, self.tick);
        }
        self.agents.ready = self.agents.members.len();
    }
    fn agency_counts(&self, k: usize) -> (u32, u32) {
        let m = &self.agents.members[k];
        let mut all = 0;
        let mut linked = 0;
        for b in &self.agents.members {
            if b.p.copy
                && b.p.owner == m.p.owner
                && self.units[b.i].lane == self.units[m.i].lane
                && self.hp(b.i) > 0.
            {
                all += 1;
                if b.p.link == m.p.link {
                    linked += 1;
                }
            }
        }
        (all, linked)
    }
    pub fn agency_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].agency else {
            return State {
                rooted: u32::from(self.brains[i].root_until > self.tick),
                slow: self.brains[i].slow.get(self.tick),
                fatigue: self.brains[i].attack_slow.get(self.tick),
                ..Default::default()
            };
        };
        let m = &self.agents.members[k];
        let p = m.p;
        let mut s = m.s;
        (s.survivors, s.linked) = self.agency_counts(k);
        s.bonus = p.bonus(s.survivors, self.brains[i].final_defense);
        s.opening = u32::from(p.opening(self.tick));
        s.power = boost(self.attack_amount(i), s.bonus);
        if s.opening != 0 {
            s.power = boost(s.power, p.opening);
        }
        s.interval = self.units[i].stats.interval;
        s.range = self.units[i].stats.range;
        s.priority = self.units[i].stats.priority;
        s.movement = self.units[i].stats.speed;
        s.haste = if p.role == LEADER {
            0.
        } else {
            p.leader_speed + p.reaction + if p.role == COMBAT { p.reload } else { 0. }
        };
        s.can_deploy = u32::from(p.saved || p.role == LEADER);
        s.ticks = self.tick as u32;
        s.active = u32::from(self.hp(i) > 0.);
        s
    }
    pub(super) fn agency_select(&self, k: usize) -> Option<usize> {
        if self.agents.members[k].p.role != COMBAT {
            return None;
        }
        self.slots.iter().copied().max_by(|&x, &y| {
            let a = self.agents.foe(x);
            let b = self.agents.foe(y);
            a.progress
                .total_cmp(&b.progress)
                .then(b.order.cmp(&a.order))
        })
    }
    pub(super) fn agency_incoming(&mut self, k: usize, j: usize, amount: f64) -> f64 {
        let m = &self.agents.members[k];
        let i = m.i;
        let p = m.p;
        if p.role == LEADER {
            return amount;
        }
        let escorted = p.escort > 0.
            && self.agents.members.iter().any(|b| {
                b.i != i
                    && b.p.owner == p.owner
                    && b.p.role == PROTECTION
                    && self.units[i].lane == self.units[b.i].lane
                    && self.hp(b.i) > 0.
                    && self.positions[i].distance_sq(self.positions[b.i])
                        <= p.escort_radius * p.escort_radius
            });
        let guard = p.reduction(
            self.agents.foe(j),
            escorted,
            self.hp(i) <= self.health[i].max * 0.35,
        );
        let mut damage = f64::from(amount as f32) * (1. - guard);
        if !p.copy && p.rescue > 0. && self.agency_counts(k).1 > 0 {
            damage *= 1. - p.rescue;
        }
        self.agents.members[k].s.guard = guard;
        damage
    }
    pub(super) fn agency_rewind(&mut self, k: usize, damage: f64) -> bool {
        let m = &self.agents.members[k];
        let i = m.i;
        let p = m.p;
        if p.copy
            || p.role == LEADER
            || !p.rewind
            || m.s.loop_used > 0
            || m.s.save_hp <= 0.
            || damage < f64::from(self.hp(i) as f32)
        {
            return false;
        }
        self.agents.members[k].s.loop_used = 1;
        for b in &self.agents.members {
            if b.s.save_hp > 0.
                && (b.i == i
                    || b.p.copy
                        && b.p.link == p.link
                        && b.p.owner == p.owner
                        && self.units[i].lane == self.units[b.i].lane)
            {
                if self.health[b.i].hp <= 0. {
                    self.brains[b.i].target = None;
                    self.brains[b.i].cooldown = 0;
                    self.brains[b.i].search = 0;
                }
                let restored = if b.p.copy {
                    f64::from(b.s.save_hp as f32)
                } else {
                    b.s.save_hp
                };
                self.health[b.i].hp = restored.min(self.health[b.i].max);
            }
        }
        true
    }
    fn agency_cross(&mut self, k: usize, j: usize) {
        let m = &self.agents.members[k];
        let p = m.p;
        if p.root == 0 {
            return;
        }
        let id = if p.copy {
            let Some(original) = self.agents.members.iter().position(|b| {
                !b.p.copy
                    && b.p.role != LEADER
                    && b.p.link == p.link
                    && b.p.owner == p.owner
                    && self.units[m.i].lane == self.units[b.i].lane
            }) else {
                return;
            };
            original
        } else {
            k
        };
        let now = m.time.unwrap_or(self.tick) as i64;
        let pair = self.agents.pairs.entry((id, j)).or_default();
        if p.copy {
            pair.copy = now
        } else {
            pair.original = now
        }
        if cross(
            (pair.original - pair.copy) as f64,
            (now - pair.root) as f64,
            p.window.into(),
            p.cooldown.into(),
        ) {
            self.brains[j].root_until =
                self.brains[j].root_until.max(self.tick + u64::from(p.root));
            pair.root = now;
            self.agents.members[id].s.roots += 1;
        }
    }
    fn agency_slow(&mut self, j: usize, speed: f64) {
        self.brains[j].slow.apply(self.tick, speed, 40);
        self.brains[j].attack_slow.apply(self.tick, speed, 40);
    }
    pub(super) fn agency_strike(&mut self, k: usize, j: usize) {
        let m = &self.agents.members[k];
        let p = m.p;
        let i = m.i;
        let mut area = std::mem::take(&mut self.agents.area);
        let mut nearby = 0;
        let center = self.positions[j];
        if p.role == SUPPRESSION {
            let radius = p.radius + p.wide;
            self.grid
                .query(center, radius.max(p.dense_radius), &mut area);
            area.retain(|&t| {
                if t == j || !self.in_lane(i, t) || self.units[i].lane != self.units[t].lane {
                    return false;
                }
                let d = center.distance_sq(self.positions[t]);
                if d <= p.dense_radius * p.dense_radius {
                    nearby += 1;
                }
                d <= radius * radius
            });
        }
        let bonus = p.bonus(self.agency_counts(k).0, self.brains[i].final_defense);
        let bonus = p.versus(
            bonus,
            self.agents.foe(j),
            self.hp(j),
            self.health[j].max,
            nearby,
        );
        let mut amount = boost(self.attack_amount(i), bonus);
        if p.opening(self.tick) {
            amount = boost(amount, p.opening);
        }
        let hp = self.hp(j);
        self.resolve_hit(i, j, amount, false, DamageType::Physical);
        if hp > self.hp(j) {
            self.relay_hit(i, j, amount);
            self.agents.members[k].s.hits += 1;
            self.agents.members[k].s.last_damage = amount;
            self.agency_cross(k, j);
            if p.role == SUPPRESSION {
                let speed = slow(p.slow, p.restraint, p.slow_cap);
                self.agency_slow(j, speed);
                area.sort_by(|&a, &b| {
                    self.agents
                        .foe(b)
                        .progress
                        .total_cmp(&self.agents.foe(a).progress)
                        .then(self.units[a].uuid.cmp(&self.units[b].uuid))
                });
                area.truncate(p.limit.saturating_add(p.many).saturating_sub(1) as usize);
                area.sort_by_key(|&t| self.agents.foe(t).order);
                for &t in &area {
                    self.resolve_hit(
                        i,
                        t,
                        splash(amount, p.ratio + p.dispersion),
                        false,
                        DamageType::Physical,
                    );
                    self.agency_slow(t, speed);
                }
            }
        }
        self.agents.area = area;
    }
    pub fn agency_carry(&mut self, i: usize) {
        let Some(k) = self.brains[i].agency else {
            return;
        };
        let m = &self.agents.members[k];
        let p = m.p;
        if m.closed || p.role == LEADER || self.hp(i) <= 0. {
            return;
        }
        let linked = self.agency_counts(k).1;
        let t = &mut self.agents.members[k];
        t.closed = true;
        t.s.carry_hp = carry(self.health[i].hp, self.health[i].max, p.medic);
        t.s.carry_count = if p.copy {
            1
        } else {
            linked.saturating_add(1).min(p.survivor_cap)
        };
    }
}
