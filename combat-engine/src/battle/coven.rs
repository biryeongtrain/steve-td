use super::{Battle, Stats};
use crate::rules::DamageType;
use crate::warlock::{self, BASE, Gain, MELEE, Profile, State};

#[derive(Default)]
pub(super) struct Coven {
    members: Vec<Member>,
    cores: Vec<usize>,
    initialized: usize,
}
impl Coven {
    pub(super) fn active(&self) -> bool {
        !self.members.is_empty()
    }
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.cores.clear();
        self.initialized = 0;
    }
}

#[derive(Clone, Copy, Default)]
struct Member {
    actor: usize,
    base: Stats,
    p: Profile,
    s: State,
    consumed: bool,
}

impl Battle {
    pub fn warlock(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].warlock.get_or_insert_with(|| {
            self.coven.members.push(Member {
                actor: i,
                base: self.units[i].stats,
                ..Default::default()
            });
            self.coven.members.len() - 1
        });
        &mut self.coven.members[k].p
    }

    pub fn warlock_state(&self, i: usize) -> Option<State> {
        let m = &self.coven.members[self.brains[i].warlock?];
        m.p.core.then_some(m.s)
    }

    fn same_board(&self, i: usize, j: usize) -> bool {
        self.units[i].lane == self.units[j].lane && self.allies(i, j)
    }

    fn last_warlock(&self, k: usize) -> bool {
        let m = &self.coven.members[k];
        self.hp(m.actor) > 0.
            && !self.units.iter().enumerate().any(|(j, u)| {
                if j == m.actor
                    || u.monster
                    || self.hp(j) <= 0.
                    || !self.same_board(m.actor, j)
                    || self.brains[j].fiend
                {
                    return false;
                }
                !m.p.partner
                    || !self.brains[j].warlock.is_some_and(|n| {
                        let p = &self.coven.members[n].p;
                        p.core && p.owner == m.p.owner
                    })
            })
    }

    fn refresh_warlock(&mut self, k: usize, first: bool) {
        let m = &self.coven.members[k];
        let i = m.actor;
        let p = m.p;
        let pets = if p.path == BASE {
            0
        } else {
            self.coven
                .members
                .iter()
                .filter(|n| {
                    !n.p.core
                        && n.p.path == p.path
                        && n.p.owner == p.owner
                        && self.same_board(i, n.actor)
                        && self.hp(n.actor) > 0.
                })
                .count() as u32
        };
        let last = self.last_warlock(k);
        let m = &mut self.coven.members[k];
        m.s.pets = pets;
        p.refresh(&mut m.s, m.base, last);
        let hp = p.health(m.s, m.base.health);
        self.health[i].max = hp;
        self.health[i].hp = if first && p.initial_hp <= 0. {
            hp
        } else {
            self.health[i].hp.min(hp)
        };
        self.units[i].stats.interval = m.s.interval;
        self.units[i].stats.speed = m.base.speed * if m.s.awakened { 1. + p.movement } else { 1. };
    }

    fn refresh_board(&mut self, source: usize) {
        for idx in 0..self.coven.cores.len() {
            let k = self.coven.cores[idx];
            let actor = self.coven.members[k].actor;
            if self.same_board(actor, source) {
                self.refresh_warlock(k, false);
            }
        }
    }

    pub(super) fn tick_warlocks(&mut self) {
        let first = self.coven.initialized;
        let total = self.coven.members.len();
        for k in first..total {
            let m = &mut self.coven.members[k];
            let p = m.p;
            if p.core {
                self.coven.cores.push(k);
                m.s = State {
                    permanent_health: p.permanent_health,
                    permanent_damage: p.permanent_damage,
                    total: p.total,
                    kills: p.kills,
                    unlocked: p.unlocked,
                    ..Default::default()
                };
            } else if p.source_max > 0. {
                self.health[m.actor].max = p.source_max;
                self.health[m.actor].hp = p.source_max;
            }
            if p.initial_hp > 0. {
                self.health[m.actor].hp = p.initial_hp;
            }
        }
        self.coven.initialized = total;
        for idx in 0..self.coven.cores.len() {
            let k = self.coven.cores[idx];
            let i = self.coven.members[k].actor;
            if self.hp(i) <= 0. {
                continue;
            }
            if total != first {
                self.refresh_warlock(k, k >= first);
            }
            let hp = &self.health[i];
            let m = &mut self.coven.members[k];
            if !m.s.awakened || m.p.regen <= 0. || hp.hp >= hp.max {
                m.s.regen_ticks = 0;
            } else {
                m.s.regen_ticks += 1;
                if m.s.regen_ticks >= m.p.regen_interval {
                    m.s.regen_ticks = 0;
                    let amount = m.p.regen;
                    self.heal(i, amount);
                }
            }
            // PlayerLane.syncTowerStates reads LivingEntity HP after WarlockTower.tick and regeneration.
            let hp = &mut self.health[i];
            hp.hp = f64::from(hp.hp as f32).min(hp.max);
        }
    }

    fn choose_sacrifice(&self, k: usize) -> Option<usize> {
        let m = &self.coven.members[k];
        let p = &m.p;
        let dist = |n: &Member| p.grid.distance_sq(n.p.grid);
        self.coven
            .members
            .iter()
            .enumerate()
            .filter(|(_, n)| {
                !n.p.core
                    && !n.p.excluded
                    && p.owner == n.p.owner
                    && (p.path == BASE || p.path == n.p.path)
                    && self.hp(n.actor) > 0.
                    && self.same_board(m.actor, n.actor)
                    && warlock::in_radius(dist(n), p.radius)
            })
            .min_by(|(_, a), (_, b)| {
                let order = a.p.priority.total_cmp(&b.p.priority);
                (if p.path == MELEE {
                    order.reverse()
                } else {
                    order
                })
                .then_with(|| dist(a).total_cmp(&dist(b)))
                .then_with(|| a.p.grid.x.total_cmp(&b.p.grid.x))
                .then_with(|| a.p.grid.y.total_cmp(&b.p.grid.y))
                .then_with(|| a.p.grid.z.total_cmp(&b.p.grid.z))
            })
            .map(|(idx, _)| idx)
    }

    fn receive_growth(&mut self, k: usize, gain: Gain, shared: bool, completion: f64) {
        let m = &mut self.coven.members[k];
        let i = m.actor;
        let previous = self.health[i].max;
        m.p.apply(&mut m.s, gain, shared);
        let hp = &mut self.health[i];
        hp.max = m.p.health(m.s, m.base.health);
        // An absorption can save a core on the very hit that took it to zero.
        hp.hp = (hp.hp + warlock::healing(previous, hp.max, completion)).min(hp.max);
        // Eligibility for melee life steal depends on being alive after the rescue.
        self.refresh_warlock(k, false);
    }

    fn slave_effect(&mut self, n: usize) {
        let m = &self.coven.members[n];
        let p = m.p;
        let j = m.actor;
        if p.debuff <= 0. || p.death_ticks == 0 {
            return;
        }
        for target in self.nearest_in_lane(j, self.positions[j], p.death_radius) {
            let brain = &mut self.brains[target];
            let effect = if p.path == MELEE {
                &mut brain.vulnerable
            } else {
                &mut brain.attack_slow
            };
            effect.apply(self.tick, p.debuff, p.death_ticks);
        }
    }

    fn sacrifice(&mut self, k: usize, n: usize) {
        let core = self.coven.members[k];
        let donor = self.coven.members[n];
        let p = core.p;
        let i = core.actor;
        let j = donor.actor;
        let hp = self.health[j].max;
        let damage = donor.p.sacrifice_damage;
        let gain = p.gain(core.base.interval, hp, damage, donor.p.sacrifice_interval);
        let mut at = self.positions[j];
        at.y += donor.p.center_y;
        self.health[j].hp = 0.;
        self.brains[j].pending = None;
        self.coven.members[n].consumed = true;
        self.deaths.push((i, j));
        self.slave_effect(n);
        // PlayerLane.killTower removes the pet bonus before measuring the HP increase.
        self.refresh_board(i);
        self.receive_growth(k, gain, false, p.completion);
        if p.partner {
            for idx in 0..self.coven.cores.len() {
                let other = self.coven.cores[idx];
                let m = &self.coven.members[other];
                if k != other
                    && m.p.owner == p.owner
                    && self.same_board(i, m.actor)
                    && self.hp(m.actor) > 0.
                {
                    self.receive_growth(other, gain, true, p.completion);
                }
            }
        }
        let factor = p.final_factor(self.coven.members[k].s);
        if p.testament > 0. {
            let pos = self.positions[i];
            let target = (0..self.units.len())
                .filter(|&x| {
                    if !self.in_lane(i, x) {
                        return false;
                    }
                    let v = self.positions[x];
                    !p.relative_box
                        || ((p.box_min.x..=p.box_max.x).contains(&(v.x - pos.x))
                            && (p.box_min.y..=p.box_max.y).contains(&(v.y - pos.y))
                            && (p.box_min.z..=p.box_max.z).contains(&(v.z - pos.z)))
                })
                .min_by(|&a, &b| {
                    at.distance_sq(self.positions[a])
                        .total_cmp(&at.distance_sq(self.positions[b]))
                });
            if let Some(x) = target {
                self.hit_as(
                    i,
                    x,
                    damage * p.testament * factor,
                    false,
                    self.units[j].damage_type,
                );
            }
        }
        if p.explosion_limit > 0 {
            for x in self
                .nearest_in_lane(i, at, p.explosion_radius)
                .into_iter()
                .take(p.explosion_limit)
            {
                self.hit_as(
                    i,
                    x,
                    hp * p.explosion_ratio * factor,
                    false,
                    DamageType::Magic,
                );
            }
        }
    }

    fn try_awaken(&mut self, k: usize) {
        let m = &self.coven.members[k];
        if m.p.path == BASE || m.s.awakened {
            return;
        }
        let i = m.actor;
        let hp = &mut self.health[i];
        hp.hp = f64::from(hp.hp as f32).min(hp.max);
        let ratio = hp.hp / hp.max;
        if warlock::can_awaken(
            m.s.unlocked || m.p.g2,
            m.p.g2 || self.last_warlock(k),
            ratio,
            m.p.awaken_threshold,
        ) {
            let heal = m.p.awaken_heal;
            self.coven.members[k].s.awakened = true;
            self.heal(i, heal);
            self.refresh_warlock(k, false);
        }
    }

    pub(super) fn warlock_damaged(&mut self, k: usize) {
        let m = &self.coven.members[k];
        if !m.p.core {
            return;
        }
        let hp = &self.health[m.actor];
        if hp.hp / hp.max <= m.p.trigger
            && let Some(n) = self.choose_sacrifice(k)
        {
            self.sacrifice(k, n);
        }
        self.try_awaken(k);
    }

    pub(super) fn warlock_death(&mut self, source: usize, dead: usize) {
        if !self.units[dead].monster {
            if let Some(n) = self.brains[dead].warlock {
                if self.coven.members[n].consumed {
                    return;
                }
                self.slave_effect(n);
            }
            self.refresh_board(dead);
            return;
        }
        let Some(key) = self.brains[source].warlock else {
            return;
        };
        let owner = self.coven.members[key].p.owner;
        for idx in 0..self.coven.cores.len() {
            let k = self.coven.cores[idx];
            let m = &self.coven.members[k];
            if m.p.owner != owner || !self.same_board(source, m.actor) {
                continue;
            }
            let m = &mut self.coven.members[k];
            m.s.kills = m.s.kills.saturating_add(1);
            if !m.s.unlocked && m.s.kills >= m.p.required {
                m.s.unlocked = true;
                if self.hp(self.coven.members[k].actor) > 0. {
                    self.try_awaken(k);
                }
            }
        }
    }

    pub(super) fn warlock_strike(&mut self, k: usize, j: usize) -> bool {
        let m = &self.coven.members[k];
        if !m.p.core {
            return false;
        }
        let i = m.actor;
        let s = m.s;
        let p = m.p;
        let amount = p.attack(s, self.attack_amount(i)) * p.final_factor(s);
        let dealt = self.resolved_hit(i, j, amount);
        let steal = if p.path == MELEE && !self.last_warlock(k) {
            0.
        } else {
            p.life
                .value(if p.path == MELEE { s.round } else { s.total })
        };
        self.coven.members[k].s.steal = steal;
        if s.splash > 0. && amount * p.splash_ratio > 0. {
            let mut hits = Vec::new();
            self.grid.query(self.positions[j], s.splash, &mut hits);
            for x in hits {
                if x != j && self.in_lane(i, x) {
                    let extra = self.resolved_hit(i, x, amount * p.splash_ratio);
                    self.heal(i, extra * steal);
                }
            }
        }
        self.heal(i, dealt * steal);
        true
    }
}
