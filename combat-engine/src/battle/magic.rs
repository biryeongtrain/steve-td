//! Spell reservations follow the lane's placement order. A Mage action with no mana records
//! the retry timer. A delayed hit keeps the original reservation and reads current mana at impact.
use super::Battle;
use crate::mage::{self, Caster, Delay, Profile, Role};
use crate::rules::DamageType;
use crate::spatial::Position;
use std::collections::BTreeMap;

#[derive(Default)]
pub(super) struct School {
    members: Vec<Caster>,
    mana: BTreeMap<u32, i32>,
}

impl School {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.mana.clear();
    }
    pub(super) fn active(&self) -> bool {
        !self.members.is_empty()
    }
}

impl Battle {
    pub fn mage(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].mage.get_or_insert_with(|| {
            self.school.members.push(Caster {
                actor: i,
                ..Default::default()
            });
            self.school.members.len() - 1
        });
        &mut self.school.members[k].profile
    }

    pub fn set_mana(&mut self, owner: u32, amount: i32) {
        self.school.mana.insert(owner, amount.max(0));
    }

    pub fn mana(&self, i: usize) -> i32 {
        if self.brains[i].mage.is_none() {
            return 0;
        }
        self.school
            .mana
            .get(&self.brains[i].owner)
            .copied()
            .unwrap_or(0)
    }

    pub fn mage_casts(&self, i: usize) -> u32 {
        self.brains[i].mage.map_or(0, |k| {
            let c = &self.school.members[k];
            c.casts.saturating_add(c.profile.prior_casts)
        })
    }

    pub fn mage_used(&self, i: usize) -> bool {
        self.brains[i]
            .mage
            .is_some_and(|s| self.school.members[s].used)
    }

    pub fn wave_target(&mut self, i: usize, income: u32, progress: f64, ranged: bool) {
        self.brains[i].wave = mage::Target {
            income,
            progress,
            ranged,
        };
    }

    fn schoolmates(&self, i: usize) -> impl Iterator<Item = &Caster> {
        self.school.members.iter().filter(move |c| {
            self.units[c.actor].lane == self.units[i].lane
                && self.brains[c.actor].owner == self.brains[i].owner
                && self.hp(c.actor) > 0.0
        })
    }

    fn core_alive(&self, i: usize) -> bool {
        self.schoolmates(i).any(|c| c.profile.role == Role::Core)
    }

    fn support_active(&self, i: usize, role: Role, radius: f64) -> bool {
        self.schoolmates(i).any(|c| {
            c.profile.role == role
                && c.used
                && self.units[i]
                    .position
                    .distance_sq(self.units[c.actor].position)
                    <= radius * radius
        })
    }

    pub(super) fn mage_mitigation(&self, attacker: usize, defender: usize) -> f64 {
        if !self.brains[attacker].wave.ranged {
            return 1.0;
        }
        let Some(k) = self.brains[defender].mage else {
            return 1.0;
        };
        let p = self.school.members[k].profile;
        if p.role.wizard() && self.support_active(defender, Role::Barrier, p.support_radius) {
            (1.0 - p.barrier).max(0.0)
        } else {
            1.0
        }
    }

    pub(super) fn core_death(&mut self, k: usize) {
        let c = self.school.members[k];
        if c.profile.role == Role::Core {
            self.set_mana(
                self.brains[c.actor].owner,
                mage::loss(
                    self.mana(c.actor).min(c.profile.capacity),
                    c.profile.core_loss,
                ),
            );
        }
    }

    pub fn round_mana(&self, i: usize) -> i32 {
        let Some(k) = self.brains[i].mage else {
            return 0;
        };
        if !self.core_alive(i) {
            return self.mana(i);
        }
        let p = self.school.members[k].profile;
        let mut has_core = false;
        let mut amount = 0_i32;
        for c in self.schoolmates(i) {
            let cfg = c.profile;
            match cfg.role {
                Role::Core if has_core => continue,
                Role::Core => has_core = true,
                Role::Prophet if cfg.prediction != 0 && !c.used => continue,
                Role::Prophet => {}
                _ if c.used && !cfg.flood => continue,
                _ => {}
            }
            amount = amount.saturating_add(cfg.natural);
        }
        if p.flood {
            amount = (f64::from(amount) * p.production).floor() as i32;
        }
        mage::credit(self.mana(i), amount, p.capacity)
    }

    fn live_in_school(&self, i: usize, j: usize) -> bool {
        self.units[j].monster && self.units[i].lane == self.units[j].lane && self.hp(j) > 0.0
    }

    fn ranked(&self, c: Caster, range: Option<f64>, limit: usize) -> Vec<usize> {
        let mut targets: Vec<_> = (0..self.units.len())
            .filter(|&j| {
                self.live_in_school(c.actor, j)
                    && self.valid(c.actor, j)
                    && range.is_none_or(|r| {
                        self.positions[c.actor].distance_sq(self.positions[j]) <= r * r
                    })
            })
            .collect();
        targets.sort_by(|&a, &b| {
            let left = self.brains[a].wave;
            let right = self.brains[b].wave;
            (left.income != 0)
                .cmp(&(right.income != 0))
                .then_with(|| right.progress.total_cmp(&left.progress))
        });
        targets.truncate(limit);
        targets
    }

    fn cast_targets(&self, c: Caster, wide: bool) -> Vec<usize> {
        if wide {
            self.ranked(c, None, c.profile.wide_cap)
        } else {
            self.ranked(c, Some(c.profile.range), usize::MAX)
        }
    }

    fn reserve(&mut self, k: usize, wide: bool) -> bool {
        let c = &mut self.school.members[k];
        let p = c.profile;
        let cost = if wide { p.wide_cost } else { p.cost };
        let amount = self
            .school
            .mana
            .entry(self.brains[c.actor].owner)
            .or_default();
        *amount = (*amount).min(p.capacity);
        if cost < 0 || *amount < cost {
            c.pending = Delay::Cooldown(p.retry);
            return false;
        }
        *amount -= cost;
        c.used = true;
        c.casts += 1;
        c.wide = wide;
        if !p.role.support() {
            c.attacks += 1;
            c.repeat = p.repeat_every > 0 && c.attacks.is_multiple_of(p.repeat_every);
            c.refund = (f64::from(cost) * p.refund).floor() as i32;
        }
        true
    }

    fn power_for_cast(&self, k: usize, base: f64) -> f64 {
        let c = self.school.members[k];
        let p = c.profile;
        let ratio = if p.capacity > 0 {
            f64::from(self.mana(c.actor)) / f64::from(p.capacity)
        } else {
            0.0
        };
        let times = self.mage_casts(c.actor);
        let rank = if times >= p.ranks[1] {
            p.rank_bonus[1]
        } else if times >= p.ranks[0] {
            p.rank_bonus[0]
        } else {
            1.0
        };
        let boost = self.support_active(c.actor, Role::Amplification, p.support_radius);
        (base * mage::multiplier(ratio, p.mana_bonus, boost, p.amplification, rank, p.maximum))
            .max(0.0)
    }

    fn magic_hit(&mut self, k: usize, j: usize, damage: f64, repeat: bool) {
        let c = self.school.members[k];
        if self.hp(j) <= 0.0 {
            return;
        }
        self.hit_as(c.actor, j, damage, false, DamageType::Magic);
        if self.hp(j) <= 0.0 && !repeat && c.refund > 0 {
            self.school.members[k].refund = 0;
            let next = mage::credit(self.mana(c.actor), c.refund, c.profile.capacity);
            self.set_mana(self.brains[c.actor].owner, next);
        }
        if c.profile.role == Role::Frost {
            self.brains[j]
                .slow
                .apply(self.tick, c.profile.slow, c.profile.ticks);
            self.brains[j]
                .attack_slow
                .apply(self.tick, c.profile.slow, c.profile.ticks);
        }
    }

    fn magic_single(&mut self, k: usize, j: usize, base: f64) {
        let c = self.school.members[k];
        let dmg = self.power_for_cast(k, base);
        self.magic_hit(k, j, dmg, false);
        if c.repeat {
            self.magic_hit(k, j, dmg * c.profile.repeat_ratio, true);
        }
    }

    fn magic_area(&mut self, k: usize, targets: &[usize]) {
        let c = self.school.members[k];
        let dmg = self.power_for_cast(k, c.profile.damage[0]);
        for &j in targets {
            self.magic_hit(k, j, dmg, false);
        }
        if c.repeat {
            for &j in targets {
                self.magic_hit(k, j, dmg * c.profile.repeat_ratio, true);
            }
        }
    }

    fn clean_up_cast(&mut self, k: usize) {
        let c = &mut self.school.members[k];
        c.pending = Delay::Cooldown(c.profile.cooldown.max(1));
    }

    fn cast_missiles(&mut self, k: usize, left: usize, wait: u32) {
        let c = self.school.members[k];
        let mut delay = wait;
        if wait == 0 {
            let targets = self.cast_targets(c, c.wide);
            if targets.is_empty() {
                return;
            }
            for &j in targets.iter().take(if c.wide { usize::MAX } else { 1 }) {
                self.magic_single(k, j, c.profile.damage[0]);
            }
            if left <= 1 {
                self.clean_up_cast(k);
                return;
            }
            delay = c.profile.ticks.max(1);
        }
        self.school.members[k].pending =
            Delay::Missiles(if wait > 0 { left } else { left - 1 }, delay - 1);
    }

    fn cast_disk(&mut self, k: usize, center: Position) {
        let c = self.school.members[k];
        let p = c.profile;
        if c.wide {
            for j in self.cast_targets(c, true) {
                self.magic_single(k, j, p.damage[0]);
            }
        } else {
            let mut targets = Vec::new();
            self.grid.query(center, p.radius, &mut targets);
            targets.retain(|&j| self.live_in_school(c.actor, j));
            if p.role != Role::Collapse {
                targets.sort_by(|&a, &b| {
                    center
                        .distance_sq(self.positions[a])
                        .total_cmp(&center.distance_sq(self.positions[b]))
                });
                targets.truncate(p.cap);
            }
            self.magic_area(k, &targets);
        }
        self.clean_up_cast(k);
    }

    fn cast_wind(&mut self, k: usize, primary: usize) {
        let c = self.school.members[k];
        let p = c.profile;
        let start = self.positions[c.actor];
        let delta = |at: Position| Position {
            x: at.x - start.x,
            y: at.y - start.y,
            z: at.z - start.z,
        };
        let mut dir = delta(self.positions[primary]);
        let scale = 1.0 / dir.distance_sq(Position::default()).sqrt().max(0.001);
        dir.x *= scale;
        dir.y *= scale;
        dir.z *= scale;
        // Only the primary must be within spherical acquisition range. Other targets
        // are tested against the full rectangular projection of the ray.
        let affected: Vec<_> = self
            .ranked(c, None, usize::MAX)
            .into_iter()
            .filter(|&j| mage::ray(delta(self.positions[j]), dir, p.range, p.radius))
            .take(p.cap)
            .collect();
        self.magic_area(k, &affected);
        self.clean_up_cast(k);
    }

    fn cast_chain(&mut self, k: usize, mut current: usize) {
        let c = self.school.members[k];
        let mut available: Vec<usize> = (0..self.units.len())
            .filter(|&j| self.live_in_school(c.actor, j))
            .collect();
        for damage in c.profile.damage {
            self.magic_single(k, current, damage);
            available.retain(|j| *j != current);
            let distance = |j: usize| self.positions[current].distance_sq(self.positions[j]);
            let Some(next) = available
                .iter()
                .copied()
                .filter(|&j| distance(j) <= c.profile.radius * c.profile.radius)
                .min_by(|&a, &b| distance(a).total_cmp(&distance(b)))
            else {
                break;
            };
            current = next;
        }
        self.clean_up_cast(k);
    }

    pub(super) fn tick_school(&mut self) {
        for k in 0..self.school.members.len() {
            let c = self.school.members[k];
            let i = c.actor;
            let p = c.profile;
            if self.hp(i) <= 0.0
                || matches!(p.role, Role::Core | Role::Wizard)
                || !self.core_alive(i)
            {
                continue;
            }
            if p.role == Role::Prophet {
                if !c.used
                    && p.prediction != 0
                    && let Some(j) = (0..self.units.len()).find(|&j| {
                        self.live_in_school(i, j) && self.brains[j].wave.income == p.prediction
                    })
                {
                    self.hit_as(
                        i,
                        j,
                        (self.health[j].max * 1_000_000.0).max(1.0),
                        false,
                        DamageType::True,
                    );
                    if self.hp(j) <= 0.0 {
                        self.school.members[k].used = true;
                        self.set_mana(
                            self.brains[i].owner,
                            mage::credit(self.mana(i), p.prophecy, p.capacity),
                        );
                    }
                }
                continue;
            }
            match c.pending {
                Delay::Missiles(left, delay) => {
                    self.cast_missiles(k, left, delay);
                    continue;
                }
                Delay::Bomb(center, ticks) => {
                    if ticks <= 1 {
                        self.cast_disk(k, center);
                    } else {
                        self.school.members[k].pending = Delay::Bomb(center, ticks - 1);
                    }
                    continue;
                }
                Delay::Collapse(ticks) => {
                    if ticks <= 1 {
                        self.cast_disk(k, self.positions[i]);
                    } else {
                        self.school.members[k].pending = Delay::Collapse(ticks - 1);
                    }
                    continue;
                }
                Delay::Cooldown(ticks) if ticks > 0 => {
                    self.school.members[k].pending = Delay::Cooldown(ticks - 1);
                    continue;
                }
                _ => {}
            }
            if p.role.support() {
                if !c.used {
                    self.reserve(k, false);
                }
                continue;
            }
            if p.role == Role::Collapse {
                if (0..self.units.len()).any(|j| self.live_in_school(i, j))
                    && self.reserve(k, false)
                {
                    self.school.members[k].pending = Delay::Collapse(p.ticks);
                }
                continue;
            }
            let wide = p.wide_cap > 0 && self.mana(i) >= p.wide_cost;
            let targets = self.cast_targets(c, wide);
            if targets.is_empty() || !self.reserve(k, wide) {
                continue;
            }
            let primary = targets[0];
            match p.role {
                Role::Missile => {
                    // The wave resets this timer. Finishing a salvo leaves its last
                    // inter-missile wait intact throughout the spell cooldown.
                    let wait = if c.casts == 0 {
                        0
                    } else {
                        p.ticks.saturating_sub(1)
                    };
                    self.school.members[k].pending = Delay::Missiles(p.cap, wait);
                    self.cast_missiles(k, p.cap, wait);
                }
                Role::Bomb => {
                    self.school.members[k].pending = Delay::Bomb(self.positions[primary], p.ticks)
                }
                _ if wide => {
                    for j in targets {
                        self.magic_single(k, j, p.damage[0]);
                    }
                    self.clean_up_cast(k);
                }
                Role::Wind => self.cast_wind(k, primary),
                Role::Chain => self.cast_chain(k, primary),
                Role::Frost => self.cast_disk(k, self.positions[primary]),
                _ => unreachable!(),
            }
        }
    }
}
