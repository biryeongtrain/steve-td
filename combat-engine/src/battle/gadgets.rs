use super::{Battle, Event};
use crate::neutral::{
    self, Ally, BARRIER, BELL, COCOON, Enemy, FACTORY, HUNTER, POST, Profile, RELAY, State, WALL,
    WORKSHOP,
};
use crate::rules::DamageType;
use crate::spatial::Position;
use crate::targeting::{Policy, Target, choose};

#[derive(Default)]
pub(super) struct Neutral {
    members: Vec<Member>,
    allies: Vec<Option<Ally>>,
    foes: Vec<Enemy>,
    started: usize,
    relays: Vec<usize>,
    barriers: Vec<usize>,
}
#[derive(Default)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
    links: Vec<usize>,
    range: f64,
    healed: Vec<usize>,
    spent: u8,
    attempted: std::collections::HashSet<u128>,
    next_shell: u64,
}

impl Neutral {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.foes.clear();
        self.allies.clear();
        self.relays.clear();
        self.barriers.clear();
        self.started = 0;
    }
    fn enemy(&self, i: usize) -> Enemy {
        self.foes.get(i).copied().unwrap_or_default()
    }
    fn ally(&self, i: usize) -> Option<Ally> {
        self.allies.get(i).copied().flatten()
    }
}
impl Battle {
    pub(super) fn neutral_owner(&self, i: usize) -> Option<u32> {
        self.brains[i]
            .neutral
            .map(|k| self.neutral.members[k].p.player)
    }

    pub fn neutral_tower(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].neutral.get_or_insert_with(|| {
            self.neutral.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.neutral.members.len() - 1
        });
        &mut self.neutral.members[k].p
    }
    pub fn neutral_ally(&mut self, i: usize) -> &mut Ally {
        if self.neutral.allies.len() <= i {
            self.neutral.allies.resize(i + 1, None);
        }
        self.neutral.allies[i].get_or_insert_with(Ally::default)
    }
    pub fn neutral_enemy(&mut self, i: usize, foe: Enemy) {
        if self.neutral.foes.len() <= i {
            self.neutral.foes.resize(i + 1, Enemy::default());
        }
        self.neutral.foes[i] = foe;
    }
    pub(crate) fn set_neutral_health(&mut self, i: usize, hp: f64) {
        if self.health[i].hp > 0. {
            self.health[i].hp = hp.min(self.health[i].max);
        }
    }

    pub fn set_ground_mask(&mut self, i: usize, mask: u8) {
        if let Some(k) = self.brains[i].neutral {
            let m = &mut self.neutral.members[k];
            m.p.enabled = mask & 7;
            m.spent |= !mask & 7;
        }
    }
    pub fn set_ground_point(&mut self, i: usize, point: usize, at: Position) {
        if let Some(k) = self.brains[i].neutral
            && point < 3
        {
            self.neutral.members[k].p.points[point] = at;
        }
    }
    pub fn neutral_state(&self, i: usize) -> State {
        self.brains[i]
            .neutral
            .map_or(State::default(), |k| self.neutral.members[k].s)
    }

    fn neutral_recipients(&self, k: usize) -> Vec<usize> {
        let m = &self.neutral.members[k];
        let i = m.actor;
        let at = self.positions[i];
        let radius = m.range;
        let mut entries: Vec<_> = self
            .neutral
            .allies
            .iter()
            .enumerate()
            .filter_map(|(t, meta)| {
                let a = (*meta)?;
                (a.player == m.p.player
                    && self.brains[t].neutral.is_none()
                    && !self.units[t].monster
                    && self.units[i].lane == self.units[t].lane
                    && self.allies(i, t)
                    && self.hp(t) > 0.
                    && at.distance_sq(self.positions[t]) <= radius * radius
                    && (m.p.kind != RELAY || a.attacker))
                    .then_some((t, a))
            })
            .collect();
        entries.sort_by(|(a, x), (b, y)| {
            let tie = if m.p.kind == BARRIER {
                x.grid.cmp(&y.grid)
            } else {
                x.order.cmp(&y.order)
            };
            at.distance_sq(self.positions[*a])
                .total_cmp(&at.distance_sq(self.positions[*b]))
                .then(tie)
        });
        entries.into_iter().map(|(t, _)| t).collect()
    }

    fn bind_neutral(&mut self, k: usize) {
        let kind = self.neutral.members[k].p.kind;
        let mut links = self.neutral_recipients(k);
        if kind == RELAY {
            self.neutral.relays.push(k);
            if let Some(&a) = links.first()
                && let Some(&b) = links.iter().find(|&&b| {
                    self.neutral.ally(a).unwrap().kind != self.neutral.ally(b).unwrap().kind
                })
            {
                links = vec![a, b];
            } else {
                links.clear();
            }
        } else {
            self.neutral.barriers.push(k);
            links.truncate(3);
        }
        self.neutral.members[k].s.linked = links.len() as u32;
        self.neutral.members[k].links = links;
    }

    fn prepare_neutral(&mut self, k: usize) {
        let m = &mut self.neutral.members[k];
        let i = m.actor;
        let p = &mut m.p;
        let s = &mut m.s;
        s.tier = neutral::tier(p.round).max(p.previous_tier);
        let [hp, power, area] = p.growth.map(|v| neutral::growth(s.tier, v));
        let stats = &mut self.units[i].stats;
        let old = (if p.kind == COCOON && p.hatched {
            p.hatch_hp
        } else {
            stats.health
        }) * neutral::growth(p.previous_tier.max(1), p.growth[0]);
        let mut maximum = stats.health * hp;
        stats.speed = 0.;
        stats.damage *= power;
        match p.kind {
            WALL => {
                self.brains[i].vanguard = true;
                stats.range = 0.;
            }
            RELAY | BARRIER | BELL | WORKSHOP => {
                m.range = stats.range.max(0.01);
                stats.range = 0.;
                if p.kind == BELL || p.kind == WORKSHOP {
                    p.amount *= power;
                }
                if p.kind == WORKSHOP {
                    m.spent |= !p.enabled & 7;
                    p.radius *= area;
                }
            }
            COCOON => {
                s.successes = p.successes;
                s.hatched = p.hatched
                    || neutral::hatch(
                        p.round,
                        p.round.saturating_sub(1),
                        p.successes,
                        p.needed.max(1),
                    );
                if s.hatched {
                    maximum = p.hatch_hp * hp;
                    stats.damage = p.amount * power;
                    stats.range = p.hatch_range;
                    stats.interval = p.interval.max(1);
                } else {
                    stats.range = 0.;
                    stats.damage = 0.;
                }
            }
            FACTORY => {
                s.shells = neutral::shells(p.paid, p.cost, p.limit);
                p.amount *= power;
                p.radius *= area;
            }
            POST => p.amount *= power,
            _ => {}
        }
        self.health[i].max = maximum;
        self.health[i].hp = if p.initial_hp <= 0. || (s.hatched && !p.hatched) {
            maximum
        } else if s.tier > p.previous_tier {
            ((p.initial_hp + maximum) - old).clamp(0., maximum)
        } else {
            p.initial_hp.min(maximum)
        };
    }

    pub(super) fn tick_neutral(&mut self) {
        let start = self.neutral.started;
        let end = self.neutral.members.len();
        if end == 0 {
            return;
        }
        for k in start..end {
            self.prepare_neutral(k);
        }
        for k in start..end {
            if matches!(self.neutral.members[k].p.kind, RELAY | BARRIER) {
                self.bind_neutral(k);
            }
        }
        self.neutral.started = end;
        for k in 0..end {
            let m = &self.neutral.members[k];
            let (i, p) = (m.actor, m.p);
            if self.hp(i) <= 0. {
                continue;
            }
            if p.kind == POST {
                let at = self.positions[i];
                let range = self.range(i);
                self.grid.query(at, range, &mut self.candidates);
                let present = self
                    .candidates
                    .iter()
                    .any(|&j| self.in_lane(i, j) && !self.neutral.enemy(j).proxy);
                let state = &mut self.neutral.members[k].s;
                (state.charges, state.idle) =
                    neutral::charge(state.charges, state.idle, present, p.interval, p.limit);
            }
            if self.brains[i].asleep > 0 {
                continue;
            }
            let s = &mut self.neutral.members[k].s;
            if s.cooldown > 0 {
                s.cooldown -= 1;
                continue;
            }
            s.cooldown = p.check.saturating_sub(1);
            match p.kind {
                WORKSHOP => self.trigger_points(k),
                BELL => self.ring(k),
                _ => {}
            }
        }
    }

    fn ring(&mut self, k: usize) {
        let m = &self.neutral.members[k];
        if m.s.healed >= m.p.limit {
            return;
        }
        let ratio = |i: usize| self.hp(i) / self.health[i].max;
        let patient = self
            .neutral_recipients(k)
            .into_iter()
            .filter(|&t| !m.healed.contains(&t) && ratio(t) <= m.p.threshold)
            .min_by(|&a, &b| {
                ratio(a).total_cmp(&ratio(b)).then_with(|| {
                    self.neutral
                        .ally(a)
                        .unwrap()
                        .order
                        .cmp(&self.neutral.ally(b).unwrap().order)
                })
            });
        let Some(t) = patient else { return };
        if !self.neutral.ally(t).unwrap().healable {
            return;
        }
        let amount = neutral::rescue(m.p.amount, self.health[t].max, m.p.ratio);
        let before = self.hp(t);
        self.heal(t, amount);
        if self.hp(t) > before {
            let m = &mut self.neutral.members[k];
            m.healed.push(t);
            m.s.healed += 1;
        }
    }

    fn neutral_valid(&self, i: usize, j: usize) -> bool {
        self.valid(i, j) && !self.neutral.enemy(j).proxy
    }

    fn points_in_range(&self, i: usize, at: Position, r: f64) -> Vec<usize> {
        let mut targets = Vec::new();
        self.grid.query(at, r, &mut targets);
        targets.retain(|&t| self.in_lane(i, t));
        targets
    }

    fn trigger_points(&mut self, k: usize) {
        for index in 0..3 {
            let m = &self.neutral.members[k];
            let (i, p) = (m.actor, m.p);
            let bit = 1 << index;
            if p.enabled & bit == 0 || m.spent & bit != 0 {
                continue;
            }
            let at = p.points[index];
            let eligible = |t: usize| {
                self.neutral.enemy(t).grounded && !m.attempted.contains(&self.units[t].uuid)
            };
            if !self
                .points_in_range(i, at, p.threshold)
                .into_iter()
                .any(|t| eligible(t) && !self.neutral.enemy(t).low)
            {
                continue;
            }
            let mut targets = self.points_in_range(i, at, p.radius);
            targets.retain(|&t| eligible(t));
            if targets.len() > p.limit as usize {
                self.order_neutral(&mut targets, at, None);
                targets.truncate(p.limit as usize);
                targets.sort_unstable();
            }
            if targets.is_empty() {
                continue;
            }
            let m = &mut self.neutral.members[k];
            m.spent |= bit;
            m.s.explosions += 1;
            for &t in &targets {
                m.attempted.insert(self.units[t].uuid);
            }
            m.s.attempts = m.attempted.len() as u32;
            for t in targets {
                self.hit_as(i, t, p.amount, false, DamageType::Physical);
            }
        }
    }
    fn order_neutral(&self, targets: &mut [usize], center: Position, first: Option<usize>) {
        targets.sort_by(|&a, &b| {
            (Some(b) == first)
                .cmp(&(Some(a) == first))
                .then_with(|| {
                    center
                        .distance_sq(self.positions[a])
                        .total_cmp(&center.distance_sq(self.positions[b]))
                })
                .then_with(|| {
                    self.neutral
                        .enemy(a)
                        .order
                        .cmp(&self.neutral.enemy(b).order)
                })
        });
    }

    pub(super) fn neutral_target(&mut self, i: usize, k: usize) -> Option<usize> {
        let p = self.neutral.members[k].p;
        let at = self.positions[i];
        let range = if self.brains[i].final_defense {
            self.range(i).min(7.)
        } else {
            self.range(i)
        };
        let minimum = if p.kind == HUNTER { p.threshold } else { 0. };
        let usable = |j: usize| {
            self.neutral_valid(i, j)
                && neutral::range(at.distance_sq(self.positions[j]), minimum, range)
        };
        if let Some(j) = self.brains[i].forced.filter(|&j| usable(j)) {
            return Some(j);
        }
        let cached = self.brains[i].target;
        let valid = cached.is_none_or(usable);
        if self.brains[i].search > 0 && valid {
            self.brains[i].search -= 1;
            return cached;
        }
        self.brains[i].search = 5;
        self.grid.query(at, range, &mut self.candidates);
        self.rows.clear();
        self.slots.clear();
        let giant = p.kind == HUNTER;
        for &j in &self.candidates {
            let d = at.distance_sq(self.positions[j]);
            if !self.neutral_valid(i, j) || !neutral::range(d, minimum, range) {
                continue;
            }
            self.slots.push(j);
            self.rows.push(Target {
                max_health: self.health[j].max,
                priority: self.units[j].stats.priority,
                distance_sq: d,
                feature: if Some(j) == cached { 1. } else { 0. },
                uuid_high: if giant {
                    self.neutral.enemy(j).order as i64
                } else {
                    super::offset(self.units[i].uuid, self.units[j].uuid)
                },
                ..Default::default()
            });
        }
        choose(
            &self.rows,
            if giant {
                Policy::Giant
            } else {
                Policy::Standard
            },
            0.,
        )
        .map(|l| self.slots[l])
    }
    pub(super) fn neutral_strike(&mut self, k: usize, j: usize) {
        let m = &self.neutral.members[k];
        let (p, i) = (m.p, m.actor);
        let base = self.units[i].stats.damage;
        let foe = self.neutral.enemy(j);
        let amount = match p.kind {
            HUNTER => neutral::attack(
                base,
                self.health[j].max,
                if foe.boss { p.amount } else { p.ratio },
            ),
            POST => neutral::attack(base, m.s.charges.into(), p.amount),
            FACTORY | COCOON => base,
            _ => return,
        };
        let at = self.positions[j];
        let hp = self.hp(j);
        self.hit(i, j, amount, false);
        if hp <= self.hp(j) {
            return;
        }
        let m = &mut self.neutral.members[k];
        if p.kind == POST && m.s.charges > 0 {
            m.s.discharged += 1;
            m.s.charges = 0;
            m.s.idle = 0;
        } else if p.kind == FACTORY && !foe.low && m.s.shells > 0 && self.tick >= m.next_shell {
            m.s.shells -= 1;
            m.s.fired += 1;
            m.next_shell = self.tick + u64::from(p.interval);
            let mut targets = self.points_in_range(i, at, p.radius);
            targets.retain(|&t| !self.neutral.enemy(t).proxy);
            self.order_neutral(&mut targets, at, Some(j));
            targets.truncate(p.hits as usize);
            // The Java effect selects by priority and then applies damage in encounter order.
            targets.sort_unstable();
            for t in targets {
                let before = self.hp(t);
                self.hit_as(i, t, p.amount, false, DamageType::Physical);
                self.neutral.members[k].s.special += before - self.hp(t);
            }
        }
    }

    pub(super) fn relay_hit(&mut self, i: usize, j: usize, amount: f64) {
        if self.neutral.relays.is_empty() || self.neutral.enemy(j).low {
            return;
        }
        for idx in 0..self.neutral.relays.len() {
            let k = self.neutral.relays[idx];
            let m = &mut self.neutral.members[k];
            let Some(side) = m.links.iter().position(|&t| t == i) else {
                continue;
            };
            if !m.s.relay(side, m.p.hits) || self.health[j].hp <= 0. {
                continue;
            }
            m.s.triggered += 1;
            let extra = amount * m.p.ratio;
            self.hit(i, j, extra, false);
            if self.hp(j) <= 0.
                && let Some(l) = self.brains[i].pet
            {
                self.praise(l);
            }
        }
    }

    pub(super) fn neutral_death(&mut self, dead: usize) {
        for &k in &self.neutral.relays {
            let m = &mut self.neutral.members[k];
            if dead == m.actor || m.links.contains(&dead) {
                m.links.clear();
                m.s.disconnect();
            }
        }
        if let Some(k) = self.brains[dead].neutral {
            let m = &mut self.neutral.members[k];
            m.links.clear();
            m.s.disconnect();
        }
    }

    pub(super) fn neutral_incoming(&mut self, attacker: usize, j: usize, amount: f64) -> f64 {
        if let Some(k) = self.brains[j].neutral {
            let p = self.neutral.members[k].p;
            let damage = f64::from(amount as f32);
            return if p.kind == WALL {
                neutral::cap(damage, p.amount)
            } else {
                damage
            };
        }
        let mut rest = amount;
        for idx in 0..self.neutral.barriers.len() {
            let k = self.neutral.barriers[idx];
            let m = &mut self.neutral.members[k];
            if !m.links.contains(&j) || rest <= 0. {
                continue;
            }
            let i = m.actor;
            let hp = &mut self.health[i];
            if hp.hp <= 0. {
                continue;
            }
            let part = neutral::redirected(rest, m.p.ratio);
            let before = hp.hp as f32;
            m.s.absorbed += part.min(f64::from(before));
            rest -= part;
            hp.hp = f64::from((before - part as f32).max(0.));
            if hp.hp <= 0. {
                m.links.clear();
                m.s.disconnect();
                self.events.push(Event::Death {
                    source: self.units[attacker].id,
                    victim: self.units[i].id,
                });
            }
        }
        rest
    }
}
