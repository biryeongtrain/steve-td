//! Wave-local court. Only the queen carries charge and an execution threshold between rounds.
use super::Battle;
use crate::queen::{self, Profile};
use crate::rules::DamageType;
use crate::spatial::Position;

#[derive(Default)]
pub(super) struct Court {
    pieces: Vec<Piece>,
    victims: Vec<Shrunk>,
}
impl Court {
    pub(super) fn clear(&mut self) {
        self.pieces.clear();
        self.victims.clear();
    }
    pub(super) fn damaged(&mut self, k: usize, tick: u64) {
        self.pieces[k].last_engaged = Some(tick);
    }
    pub(super) fn active(&self) -> bool {
        !self.pieces.is_empty()
    }
}

#[derive(Default)]
struct Piece {
    actor: usize,
    profile: Profile,
    placement: Position,
    started: bool,
    charge: f64,
    threshold: f64,
    executions: u32,
    last_engaged: Option<u64>,
    recover: u32,
    path: Vec<Position>,
    runner: Option<Runner>,
}

struct Runner {
    segment: usize,
    at: Position,
    returning: bool,
    seen: Vec<bool>,
}
impl Runner {
    fn advance(&mut self, path: &[Position], mut remaining: f64) {
        while remaining > 0. && self.segment < path.len() {
            let goal = path[if self.returning {
                path.len() - 1 - self.segment
            } else {
                self.segment
            }];
            let distance = self.at.distance_sq(goal).sqrt();
            if distance <= remaining + 0.0001 {
                self.at = goal;
                remaining -= distance;
                self.segment += 1;
            } else {
                let delta = |a: f64, b: f64| a + (b - a) / distance * remaining;
                self.at = Position {
                    x: delta(self.at.x, goal.x),
                    y: delta(self.at.y, goal.y),
                    z: delta(self.at.z, goal.z),
                };
                break;
            }
        }
    }
}
#[derive(Clone, Copy)]
struct Shrunk {
    scale: f64,
    min_visual: f64,
    points: f64,
    slow: f64,
    until: u64,
}
impl Default for Shrunk {
    fn default() -> Self {
        Self {
            scale: 1.,
            min_visual: 0.,
            points: 0.,
            slow: 0.,
            until: 0,
        }
    }
}
impl Battle {
    pub fn queen(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].queen.get_or_insert_with(|| {
            self.court.pieces.push(Piece {
                actor: i,
                placement: self.positions[i],
                ..Default::default()
            });
            self.court.pieces.len() - 1
        });
        &mut self.court.pieces[k].profile
    }
    pub fn queen_waypoint(&mut self, i: usize, point: Position) {
        self.queen(i);
        self.court.pieces[self.brains[i].queen.unwrap()]
            .path
            .push(point);
    }
    fn queen_piece(&self, i: usize) -> Option<&Piece> {
        self.brains[i].queen.map(|k| &self.court.pieces[k])
    }
    pub fn queen_charge(&self, i: usize) -> f64 {
        self.queen_piece(i).map_or(0., |s| s.charge)
    }
    pub fn queen_threshold(&self, i: usize) -> f64 {
        self.queen_piece(i).map_or(0., |s| s.threshold)
    }
    pub fn queen_executions(&self, i: usize) -> u32 {
        self.queen_piece(i).map_or(0, |s| s.executions)
    }
    pub fn queen_runner(&self, i: usize) -> Option<Position> {
        self.queen_piece(i)?.runner.as_ref().map(|r| r.at)
    }
    pub fn queen_recovery(&self, i: usize) -> u32 {
        self.queen_piece(i).map_or(0, |s| s.recover)
    }
    pub fn queen_scale(&self, i: usize) -> f64 {
        self.court.victims.get(i).map_or(1., |v| v.scale)
    }
    pub fn queen_visual(&self, i: usize) -> f64 {
        self.court
            .victims
            .get(i)
            .map_or(1., |v| v.scale.max(v.min_visual))
    }
    pub fn queen_points(&self, i: usize) -> f64 {
        self.court.victims.get(i).map_or(0., |v| v.points)
    }
    pub fn effective_max_health(&self, i: usize) -> f64 {
        self.health[i].max
    }
    pub fn queen_slow(&self, i: usize) -> f64 {
        self.court.victims.get(i).map_or(0., |v| {
            (1. - v.scale).min(0.70) + if self.tick < v.until { v.slow } else { 0. }
        })
    }
    fn shrink(&mut self, j: usize, points: f64, p: Profile) -> bool {
        if self.hp(j) <= 0. || points <= 0. || p.shrink <= 0. || p.shrink >= 1. {
            return false;
        }
        let target = &mut self.court.victims[j];
        let hp = &mut self.health[j];
        let current = hp.hp.min(f64::from(hp.hp as f32));
        let requested = libm::pow(p.shrink, points);
        let factor = queen::stat(target.scale, requested, p.stat_min);
        let health_factor = queen::health(current, requested, p.floor);
        if factor >= 1. && health_factor >= 1. {
            return false;
        }
        let ratio = (current / hp.max.max(1e-6)).clamp(0., 1.);
        hp.max = (hp.max * health_factor).max(1e-6);
        hp.hp = (hp.max * ratio).max(1e-6);
        target.scale = (target.scale * factor).max(f64::MIN_POSITIVE);
        target.min_visual = p.visual_min;
        target.points += points.min(libm::log(factor.min(health_factor)) / libm::log(p.shrink));
        true
    }
    pub(super) fn queen_choose(&self, k: usize, slots: &[usize]) -> Option<usize> {
        let s = &self.court.pieces[k];
        let p = s.profile;
        let mut next = None;
        let mut shrunk = None;
        for &j in slots {
            if queen::small_enough(self.queen_visual(j), p.trigger) {
                if shrunk
                    .is_none_or(|old| self.effective_max_health(old) < self.effective_max_health(j))
                {
                    shrunk = Some(j);
                }
            } else {
                if !p.crown() && self.brains[s.actor].target == Some(j) {
                    return Some(j);
                }
                if next.is_none_or(|old| self.queen_scale(old) > self.queen_scale(j)) {
                    next = Some(j);
                }
            }
        }
        next.or(shrunk)
    }
    pub(super) fn queen_interval(&self, k: usize) -> u32 {
        let s = &self.court.pieces[k];
        let p = s.profile;
        let guard = p.guard > 0.
            && self.court.pieces.iter().any(|other| {
                let dx = other.placement.x - s.placement.x;
                let dz = other.placement.z - s.placement.z;
                other.profile.crown()
                    && p.owner == other.profile.owner
                    && self.units[s.actor].lane == self.units[other.actor].lane
                    && self.hp(other.actor) > 0.
                    && dx * dx + dz * dz <= p.guard_radius * p.guard_radius
            });
        let base = if p.crown() {
            p.period
        } else {
            queen::period(
                p.period.into(),
                p.bonus,
                p.joker,
                if guard { p.guard } else { 0. },
            )
        };
        crate::rules::attack_period(
            base.into(),
            1. + p.converted + p.attack_bonus,
            p.minimum.max(1) as i32,
        ) as u32
    }
    pub(super) fn queen_incoming(&self, k: usize, amount: f64) -> f64 {
        f64::from(amount as f32) * (1. - self.court.pieces[k].profile.armor)
    }

    fn court_targets(&self, i: usize, at: Position, radius: f64) -> Vec<usize> {
        let mut list = Vec::new();
        self.grid.query(at, radius, &mut list);
        list.retain(|&j| self.in_lane(i, j));
        list
    }
    pub(super) fn queen_strike(&mut self, k: usize, j: usize) {
        let s = &mut self.court.pieces[k];
        let p = s.profile;
        let i = s.actor;
        s.last_engaged = Some(self.tick);
        self.shrink(j, p.points, p);
        if p.crown() || p.targets == 0 {
            return;
        }
        let at = self.positions[j];
        let mut list = self.court_targets(i, at, p.area);
        list.retain(|&other| other != j);
        list.sort_by(|&a, &b| {
            at.distance_sq(self.positions[a])
                .total_cmp(&at.distance_sq(self.positions[b]))
        });
        for other in list.into_iter().take(p.targets) {
            self.shrink(other, p.points, p);
        }
    }
    pub(super) fn queen_death(&mut self, k: usize) {
        let s = &self.court.pieces[k];
        let p = s.profile;
        let i = s.actor;
        if p.crown() {
            return;
        }
        for j in self.court_targets(i, self.positions[i], p.death_radius) {
            self.shrink(j, p.death, p);
        }
    }

    fn court_heal(&mut self, k: usize) {
        let s = &mut self.court.pieces[k];
        if s.recover > 0 {
            s.recover -= 1;
            return;
        }
        let p = s.profile;
        let i = s.actor;
        let mut list = Vec::new();
        self.grid.query(self.positions[i], p.heal_radius, &mut list);
        let mut healed = false;
        for j in list {
            if self.units[i].lane != self.units[j].lane
                || self.hp(j) <= 0.
                || self
                    .queen_piece(j)
                    .is_none_or(|other| other.profile.adv != p.adv)
            {
                continue;
            }
            let before = self.hp(j);
            if before < self.health[j].max {
                self.heal(j, p.heal);
                self.health[j].hp = f64::from(self.health[j].hp as f32);
                healed |= self.hp(j) > before;
            }
        }
        if healed {
            self.court.pieces[k].recover = p.heal_period;
        }
    }

    fn charge_giant(&mut self, k: usize) {
        let s = &self.court.pieces[k];
        let i = s.actor;
        let p = s.profile;
        if !(0..self.units.len()).any(|j| self.units[j].monster && self.in_lane(i, j)) {
            return;
        }
        let accelerated=self.court.pieces.iter().any(|c|{
            !c.profile.crown() && c.profile.owner==p.owner && self.units[i].lane==self.units[c.actor].lane
                && s.placement.distance_sq(c.placement)<=p.accel_radius*p.accel_radius
                // The Java sentinel Long.MIN_VALUE wraps on subtraction before the first hit.
                && c.last_engaged.is_none_or(|last|self.tick-last<=u64::from(p.memory))
        });
        let s = &mut self.court.pieces[k];
        s.charge += if accelerated { 2. } else { 1. };
        if s.charge >= f64::from(p.cost) && s.runner.is_none() && s.path.len() >= 2 {
            s.charge -= f64::from(p.cost);
            s.runner = Some(Runner {
                segment: 1,
                at: s.path[0],
                returning: false,
                seen: Vec::new(),
            });
        }
    }

    fn giant_contact(&mut self, k: usize, runner: &mut Runner, arrival: bool) {
        let s = &self.court.pieces[k];
        let p = s.profile;
        let i = s.actor;
        let at = runner.at;
        let radius = p.contact;
        let footprint = arrival && !runner.returning && p.max_x > p.min_x && p.max_z > p.min_z;
        let query_radius = if footprint {
            let dx = (at.x - p.min_x).max(p.max_x - at.x);
            let dz = (at.z - p.min_z).max(p.max_z - at.z);
            (dx * dx + dz * dz + radius * radius).sqrt()
        } else {
            radius
        };
        runner.seen.resize(self.units.len(), false);
        let mut candidates = self.court_targets(i, at, query_radius);
        // Area request filters are evaluated as a snapshot, before any kill grows the threshold.
        if footprint {
            candidates.retain(|&j| {
                let v = self.positions[j];
                at.distance_sq(v) <= radius * radius
                    || (v.x >= p.min_x
                        && v.x < p.max_x
                        && v.z >= p.min_z
                        && v.z < p.max_z
                        && v.y >= p.spawn_y - radius
                        && v.y < p.spawn_y + radius
                        && self.hp(j) <= s.threshold
                        && queen::small_enough(self.queen_visual(j), p.trigger))
            });
        }
        for j in candidates {
            if runner.seen[j] {
                continue;
            }
            runner.seen[j] = true;
            if self.hp(j) <= self.court.pieces[k].threshold
                && queen::small_enough(self.queen_visual(j), p.trigger)
            {
                let points = self.queen_points(j);
                let maximum = self.effective_max_health(j);
                self.hit_as(
                    i,
                    j,
                    (maximum * 1_000_000.).max(1.),
                    false,
                    DamageType::True,
                );
                if self.hp(j) <= 0. {
                    let s = &mut self.court.pieces[k];
                    s.executions += 1;
                    s.threshold = queen::grow(s.threshold, maximum, p.cap, p.floor, p.growth);
                    if p.transfer > 0. {
                        for other in self.court_targets(i, self.positions[j], p.transfer_radius) {
                            if self.shrink(other, points * p.transfer, p) {
                                break;
                            }
                        }
                    }
                    continue;
                }
            }
            let target = &mut self.court.victims[j];
            target.slow = p.slow;
            target.until = self.tick + u64::from(p.slow_ticks);
        }
    }

    fn advance_giant(&mut self, k: usize, mut runner: Runner) {
        let s = &self.court.pieces[k];
        let p = s.profile;
        runner.advance(&s.path, p.speed);
        let arrived = runner.segment >= s.path.len();
        self.giant_contact(k, &mut runner, arrived);
        if arrived {
            if runner.returning || !p.returning {
                return;
            }
            runner.returning = true;
            runner.segment = 1;
            runner.seen.clear();
        }
        self.court.pieces[k].runner = Some(runner);
    }

    pub(super) fn tick_court(&mut self) {
        if !self.court.active() {
            return;
        }
        self.court
            .victims
            .resize(self.units.len(), Shrunk::default());
        for k in 0..self.court.pieces.len() {
            let s = &mut self.court.pieces[k];
            let p = s.profile;
            let i = s.actor;
            if !s.started {
                s.started = true;
                s.charge = p.initial_charge;
                s.threshold = if p.initial_execution > 0. {
                    p.initial_execution
                } else {
                    p.floor
                };
                if p.heart() {
                    s.recover = p.heal_period;
                }
            }
            if let Some(runner) = s.runner.take() {
                self.advance_giant(k, runner);
            }
            if self.hp(i) <= 0. || self.brains[i].asleep > 0 {
                continue;
            }
            if p.crown() {
                self.charge_giant(k);
            }
            if p.heart() {
                self.court_heal(k);
            }
        }
    }
}
