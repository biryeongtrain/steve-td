use super::{Battle, Stats};
use crate::end::{self, CORE, Profile, SHULKER, State};
use crate::rules::DamageType;
use crate::spatial::Position;

#[derive(Default)]
pub(super) struct Realm {
    members: Vec<Member>,
    cores: Vec<usize>,
    initialized: usize,
}
impl Realm {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.cores.clear();
        self.initialized = 0;
    }
}
#[derive(Default)]
struct Member {
    actor: usize,
    base: Stats,
    p: Profile,
    s: State,
    transfers: Vec<Transfer>,
    mines: Vec<Mine>,
    regen_ticks: u32,
    active: u64,
    left: u32,
    next: u64,
    focus: Option<usize>,
    charges: u32,
}
#[derive(Clone, Copy)]
struct Mine {
    at: Position,
    hp: f64,
}
struct Transfer {
    source: usize,
    elapsed: u32,
    ratio: f64,
    gains: [f64; 4],
    heal: f64,
    hp: f64,
}

impl Transfer {
    fn advance(&mut self, s: &mut State, ticks: u32) {
        self.elapsed += 1;
        let next = end::fraction(self.elapsed.into(), ticks.into());
        let delta = (next - self.ratio).max(0.);
        self.ratio = next;
        s.round_health += self.gains[0] * delta;
        s.permanent_health += self.gains[1] * delta;
        s.round_damage += self.gains[2] * delta;
        s.permanent_damage += self.gains[3] * delta;
    }
    fn rollback(&self, s: &mut State) {
        s.round_health = end::rollback(s.round_health, self.gains[0], self.ratio);
        s.permanent_health = end::rollback(s.permanent_health, self.gains[1], self.ratio);
        s.round_damage = end::rollback(s.round_damage, self.gains[2], self.ratio);
        s.permanent_damage = end::rollback(s.permanent_damage, self.gains[3], self.ratio);
    }
}
impl Battle {
    pub fn end_tower(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].end.get_or_insert_with(|| {
            self.realm.members.push(Member {
                actor: i,
                base: self.units[i].stats,
                ..Default::default()
            });
            self.realm.members.len() - 1
        });
        &mut self.realm.members[k].p
    }
    pub fn end_state(&self, i: usize) -> Option<State> {
        self.brains[i].end.map(|k| self.realm.members[k].s)
    }

    pub(super) fn tick_end(&mut self) {
        let first = self.realm.initialized;
        let total = self.realm.members.len();
        for k in first..total {
            let m = &mut self.realm.members[k];
            m.s = m.p.starting();
            if m.p.kind == CORE {
                self.realm.cores.push(k);
                let hp = m.p.max_health(m.s, m.base.health);
                self.health[m.actor].hp = hp;
                self.health[m.actor].max = hp;
            }
        }
        self.realm.initialized = total;
        for index in 0..self.realm.cores.len() {
            let k = self.realm.cores[index];
            let m = &self.realm.members[k];
            let i = m.actor;
            let p = m.p;
            if !m.mines.is_empty() {
                self.end_mines(k);
            }
            if self.hp(i) <= 0. {
                continue;
            }
            // EntityBackedTower.isDestroyed reads LivingEntity's float HP before each End tick.
            self.health[i].hp = f64::from(self.health[i].hp as f32).min(self.health[i].max);
            let (complete, pulse) = if p.frozen {
                (0., 0.)
            } else {
                // Only new sources need capturing. A new core scans the entire current board.
                let from = if k >= first { 0 } else { first };
                if from < total {
                    self.capture_transfers(k, from);
                }
                self.progress_end(k)
            };
            let m = &mut self.realm.members[k];
            let hp = p.max_health(m.s, m.base.health);
            self.health[i].max = hp;
            self.health[i].hp = self.health[i].hp.min(hp);
            p.refresh(&mut m.s, m.base, hp);
            self.units[i].stats.range = m.s.range;
            self.units[i].stats.interval = m.s.interval;
            self.heal(i, complete);
            self.heal(i, pulse);
            if !p.frozen && self.brains[i].asleep == 0 {
                self.end_breath(k);
            }
            let m = &mut self.realm.members[k];
            if m.s.regen <= 0. {
                m.regen_ticks = 0;
            } else {
                m.regen_ticks += 1;
                if m.regen_ticks >= 20 {
                    m.regen_ticks = 0;
                    let heal = m.s.regen;
                    self.heal(i, heal);
                }
            }
        }
    }

    fn capture_transfers(&mut self, k: usize, from: usize) {
        let p = self.realm.members[k].p;
        let i = self.realm.members[k].actor;
        for n in from..self.realm.members.len() {
            let donor = &self.realm.members[n];
            let j = donor.actor;
            if donor.p.kind == CORE
                || donor.p.owner != p.owner
                || donor.p.temporary
                || self.units[j].lane != self.units[i].lane
                || self.hp(j) <= 0.
            {
                continue;
            }
            let hp = if donor.p.kind == SHULKER {
                donor.base.health
            } else {
                0.
            };
            let damage = if donor.p.kind == SHULKER {
                0.
            } else {
                donor.base.damage
            };
            let transfer = Transfer {
                source: n,
                elapsed: 0,
                ratio: 0.,
                gains: [
                    hp * p.hp_round,
                    hp * p.hp_keep,
                    damage * p.damage_round,
                    damage * p.damage_keep,
                ],
                heal: hp * p.pulse,
                hp: if donor.p.source_max > 0. {
                    donor.p.source_max
                } else {
                    donor.base.health
                },
            };
            self.realm.members[k].transfers.push(transfer);
        }
        let mut entries = std::mem::take(&mut self.realm.members[k].transfers);
        entries.sort_by_key(|t| self.realm.members[t.source].p.order);
        self.realm.members[k].transfers = entries;
    }

    fn progress_end(&mut self, k: usize) -> (f64, f64) {
        let mut list = std::mem::take(&mut self.realm.members[k].transfers);
        let i = self.realm.members[k].actor;
        let p = self.realm.members[k].p;
        let (mut complete, mut pulse) = (0., 0.);
        list.retain_mut(|t| {
            let n = t.source;
            let j = self.realm.members[n].actor;
            if self.hp(j) <= 0. {
                t.rollback(&mut self.realm.members[k].s);
                self.realm.members[n].s.progress = 0.;
                return false;
            }
            t.advance(&mut self.realm.members[k].s, p.duration);
            if t.elapsed < p.duration {
                self.realm.members[n].s.progress = t.ratio;
                if t.elapsed.is_multiple_of(20) {
                    pulse += t.heal;
                }
                return true;
            }
            self.realm.members[n].s.progress = 0.;
            self.health[j].hp = 0.;
            self.brains[j].pending = None;
            self.deaths.push((i, j));
            // A lane sacrifice triggers nearby deaths but is never credited as an attack kill.
            let q = self.realm.members[n].p;
            let core = &mut self.realm.members[k];
            let stat = if q.kind == SHULKER {
                &mut core.s.shulkers
            } else {
                &mut core.s.crystals
            };
            *stat = stat.saturating_add(q.tier).min(i32::MAX as u32);
            core.s.completed = core.s.completed.saturating_add(1).min(i32::MAX as u32);
            complete += p.complete_heal;
            if p.mine_limit > 0 {
                core.mines.push(Mine {
                    at: self.units[j].position,
                    hp: t.hp,
                });
                core.s.mines = core.mines.len();
            }
            if p.per_charge > 0 {
                core.charges += 1;
                if core.charges.is_multiple_of(p.per_charge) {
                    core.s.charged = true;
                }
            }
            false
        });
        self.realm.members[k].transfers = list;
        (complete, pulse)
    }

    pub(super) fn end_death(&mut self, k: usize) {
        let m = &mut self.realm.members[k];
        m.left = 0;
        m.focus = None;
        m.s.progress = 0.;
        let active = std::mem::take(&mut m.transfers);
        for tr in active {
            tr.rollback(&mut self.realm.members[k].s);
            self.realm.members[tr.source].s.progress = 0.;
        }
    }

    pub(super) fn nearest_in_lane(&self, i: usize, at: Position, radius: f64) -> Vec<usize> {
        let mut hits = Vec::new();
        self.grid.query(at, radius, &mut hits);
        hits.retain(|&j| self.in_lane(i, j));
        hits.sort_by(|&a, &b| {
            at.distance_sq(self.positions[a])
                .total_cmp(&at.distance_sq(self.positions[b]))
        });
        hits
    }

    fn end_mines(&mut self, k: usize) {
        let mut mines = std::mem::take(&mut self.realm.members[k].mines);
        let m = &self.realm.members[k];
        let p = m.p;
        let i = m.actor;
        let extra = if m.s.dragon { p.dragon_damage } else { 0. };
        mines.retain(|mine| {
            let hits = self.nearest_in_lane(i, mine.at, p.mine_radius);
            if hits.is_empty() {
                return true;
            }
            for j in hits.into_iter().take(p.mine_limit) {
                self.hit_as(
                    i,
                    j,
                    (mine.hp * p.mine_ratio) * (1. + extra),
                    false,
                    DamageType::Magic,
                );
            }
            false
        });
        self.realm.members[k].s.mines = mines.len();
        self.realm.members[k].mines = mines;
    }

    fn end_breath(&mut self, k: usize) {
        let m = &mut self.realm.members[k];
        let p = m.p;
        m.active += 1;
        if !m.s.dragon || p.period == 0 {
            m.left = 0;
            m.focus = None;
            return;
        }
        let i = m.actor;
        if m.active.is_multiple_of(p.period.into()) {
            m.left = p.shots;
            m.next = m.active;
            m.focus = self.brains[i].target;
        }
        if m.left == 0 || m.active < m.next {
            return;
        }
        m.left -= 1;
        m.next = m.active + u64::from(p.gap);
        let at = self.positions[i];
        let range = m.s.range;
        let j = m
            .focus
            .filter(|&j| self.in_lane(i, j) && at.distance_sq(self.positions[j]) <= range * range)
            .or_else(|| self.nearest_in_lane(i, at, range).first().copied());
        self.realm.members[k].focus = j;
        let Some(j) = j else { return };
        self.realm.members[k].s.breaths += 1;
        let dx = self.positions[j].x - at.x;
        let dz = self.positions[j].z - at.z;
        let norm = (dx * dx + dz * dz).sqrt();
        if norm < 1e-5 {
            return;
        }
        let damage = p.effective_attack(
            self.realm.members[k].s,
            self.units[i].stats.damage,
            self.attack_amount(i),
        );
        let hits = self.nearest_in_lane(i, at, p.length.hypot(p.width));
        for j in hits
            .into_iter()
            .filter(|&j| {
                let v = self.positions[j];
                end::inside(
                    v.x - at.x,
                    v.z - at.z,
                    dx / norm,
                    dz / norm,
                    p.length,
                    p.width,
                )
            })
            .take(p.targets)
            .collect::<Vec<_>>()
        {
            self.hit_as(
                i,
                j,
                damage * p.breath_ratio * (1. + p.dragon_damage),
                false,
                DamageType::Magic,
            );
        }
    }

    pub(super) fn end_strike(&mut self, k: usize, j: usize) {
        let m = &self.realm.members[k];
        let i = m.actor;
        let p = m.p;
        let s = m.s;
        let raw = p.effective_attack(s, m.base.damage, self.attack_amount(i));
        let final_factor = if s.dragon { 1. + p.dragon_damage } else { 1. };
        let amount = raw * final_factor;
        let dealt = self.resolved_hit(i, j, amount);
        let mut secondaries = Vec::new();
        if s.splash > 0. && amount * p.splash_ratio > 0. {
            self.grid
                .query(self.positions[j], s.splash, &mut secondaries);
            secondaries.retain(|&other| other != j && self.in_lane(i, other));
            for &other in &secondaries {
                let part = self.resolved_hit(i, other, amount * p.splash_ratio);
                self.heal(i, part * s.steal);
            }
        }
        self.heal(i, dealt * s.steal);
        if !p.frozen && dealt > 0. && s.charged {
            self.realm.members[k].s.charged = false;
            for other in std::iter::once(j).chain(secondaries) {
                self.hit_as(
                    i,
                    other,
                    raw * p.growth * final_factor,
                    false,
                    DamageType::Magic,
                );
            }
        }
    }

    pub(super) fn resolved_hit(&mut self, i: usize, j: usize, amount: f64) -> f64 {
        // Tower.damageResolvedTargetResult captures logical HP before the monster syncs its float HP.
        let before = self.hp(j);
        self.hit(i, j, amount, false);
        (before - self.hp(j)).max(0.)
    }

    pub(super) fn phantom_blocked(&self, k: usize, to: Position) -> bool {
        let m = &self.realm.members[k];
        let p = m.p;
        if p.kind != CORE || m.s.dragon || p.box_x <= 0. {
            return false;
        }
        self.realm.members.iter().any(|n| {
            let j = n.actor;
            let at = self.positions[j];
            let h = n.p;
            j != m.actor
                && self.hp(j) > 0.
                && self.allies(m.actor, j)
                && (at.x - to.x).abs() < (p.box_x + h.box_x) * 0.5
                && (at.z - to.z).abs() < (p.box_z + h.box_z) * 0.5
                && at.y < to.y - 1. + p.box_y
                && at.y + h.box_y > to.y - 1.
        })
    }
}
