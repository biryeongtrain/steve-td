//! Owner-local pressure records and timed field effects. Source ids are combat slots,
//! not entity ids. Never hold a borrowed hit list while running a nested burst.
use super::{Battle, Event};
use crate::atlantis::{self, Profile, Role, Turtle};
use crate::rules::DamageType;
use crate::spatial::Position;
use crate::undead::Effect;
use std::collections::{BTreeMap, HashSet};

#[derive(Default)]
struct Station {
    actor: usize,
    profile: Profile,
    next_scan: u64,
    next_pull: u64,
    support_cooldown: u32,
}

#[derive(Clone, Copy, Debug)]
struct Zone {
    station: usize,
    index: usize,
    center: Position,
    radius: f64,
    armor: f64,
}

struct Charge {
    station: usize,
    stacks: i32,
    remaining: i32,
    damage: f64,
    inside: bool,
}

#[derive(Default)]
struct Buffs {
    // TimedEffectSet.apply(type, source, ...) does not extend an existing source.
    sources: Vec<(usize, usize, u64, f64)>,
    speed: Effect,
}

impl Buffs {
    fn put(&mut self, z: Zone, value: f64, tick: u64, duration: u32) {
        self.sources.retain(|item| item.2 > tick);
        if value > 0.0
            && !self
                .sources
                .iter()
                .any(|item| item.0 == z.station && item.1 == z.index)
        {
            self.sources
                .push((z.station, z.index, tick + u64::from(duration), value));
        }
    }

    fn magnitude(&self, now: u64) -> f64 {
        // Java starts at +0.0, while Iterator::sum of an empty f64 sequence is -0.0.
        self.sources
            .iter()
            .filter(|s| s.2 > now)
            .fold(0.0, |sum, s| sum + s.3)
    }
}

#[derive(Default)]
pub(super) struct Water {
    stations: Vec<Station>,
    zones: Vec<Zone>,
    paths: BTreeMap<u32, Vec<Position>>,
    charges: BTreeMap<(usize, u32), Charge>,
    buffs: Vec<Buffs>,
    dirty: bool,
}

#[derive(Default)]
struct Chain {
    seen: HashSet<usize>,
}

enum Action {
    Load {
        slot: usize,
        victim: usize,
        amount: i32,
        require_zone: bool,
        depth: i32,
    },
    Burst {
        owner: u32,
        victim: usize,
        depth: i32,
    },
    Splash {
        slot: usize,
        center: Position,
        damage: f64,
        depth: i32,
    },
    Hit {
        slot: usize,
        victim: usize,
        damage: f64,
        depth: i32,
    },
}

fn length(path: &[Position]) -> f64 {
    path.windows(2)
        .map(|pair| pair[0].distance_sq(pair[1]).sqrt())
        .sum()
}

fn position(path: &[Position], total: f64, progress: f64) -> Position {
    let distance = total * progress.clamp(0.0, 1.0);
    let mut walked = 0.0;
    for pair in path.windows(2) {
        let a = pair[0];
        let b = pair[1];
        let len = a.distance_sq(b).sqrt();
        if len == 0.0 {
            continue;
        }
        if walked + len >= distance {
            let t = (distance - walked) / len;
            return Position {
                x: a.x + (b.x - a.x) * t,
                y: a.y + (b.y - a.y) * t,
                z: a.z + (b.z - a.z) * t,
            };
        }
        walked += len;
    }
    path[path.len() - 1]
}

impl Battle {
    pub fn atlantis(&mut self, i: usize) -> &mut Profile {
        let slot = *self.brains[i].water.get_or_insert_with(|| {
            self.water.stations.push(Station {
                actor: i,
                ..Station::default()
            });
            self.water.stations.len() - 1
        });
        self.water.dirty = true;
        &mut self.water.stations[slot].profile
    }

    pub fn clear_water_path(&mut self, lane: u32) {
        self.water.paths.remove(&lane);
        self.water.dirty = true;
    }

    pub fn water_waypoint(&mut self, lane: u32, p: Position) {
        self.water.paths.entry(lane).or_default().push(p);
        self.water.dirty = true;
    }

    pub fn owner(&mut self, i: usize, owner: u32) {
        self.brains[i].owner = owner;
        self.water.dirty = true;
    }

    pub fn pressure(&self, owner: u32, victim: usize) -> i32 {
        self.water
            .charges
            .get(&(victim, owner))
            .map_or(0, |entry| entry.stacks)
    }

    pub fn water_count(&self, owner: u32) -> usize {
        self.water
            .zones
            .iter()
            .filter(|z| self.station_owner(z.station) == owner)
            .count()
    }

    pub fn field(&self, i: usize) -> f64 {
        self.water
            .buffs
            .get(i)
            .map_or(0.0, |b| b.magnitude(self.tick))
    }

    pub fn support_speed(&self, i: usize) -> f64 {
        self.water
            .buffs
            .get(i)
            .map_or(0.0, |b| b.speed.get(self.tick))
    }

    pub fn support_delay(&self, i: usize) -> u32 {
        self.brains[i]
            .water
            .map_or(0, |s| self.water.stations[s].support_cooldown)
    }

    fn station_owner(&self, slot: usize) -> u32 {
        self.brains[self.water.stations[slot].actor].owner
    }

    fn rebuild_wall(&mut self) {
        self.water.zones.clear();
        let mut groups: BTreeMap<(u32, u32), Vec<(usize, Turtle)>> = BTreeMap::new();
        for (idx, s) in self.water.stations.iter().enumerate() {
            if s.profile.role != Role::Turtle || self.hp(s.actor) <= 0.0 {
                continue;
            }
            groups
                .entry((self.station_owner(idx), self.units[s.actor].lane))
                .or_default()
                .push((idx, s.profile.turtle));
        }
        for ((_, lane), group) in groups {
            let Some(path) = self.water.paths.get(&lane) else {
                continue;
            };
            if path.len() < 2 {
                continue;
            }
            let total = length(path);
            let cfg = self.water.stations[group[0].0].profile;
            let step = if total > 0.0 {
                (cfg.spacing / total).min(0.5)
            } else {
                0.05
            };
            let anchor = group
                .iter()
                .find_map(|(idx, _)| self.water.stations[*idx].profile.final_anchor);
            let rows: Vec<_> = group.iter().map(|x| x.1).collect();
            let mut ordinal = vec![0usize; rows.len()];
            for p in atlantis::wall(&rows, cfg.max_zones, step, anchor) {
                self.water.zones.push(Zone {
                    station: group[p.owner].0,
                    index: ordinal[p.owner],
                    center: position(path, total, p.progress),
                    radius: p.radius,
                    armor: p.reduction,
                });
                ordinal[p.owner] += 1;
            }
        }
        self.water.dirty = false;
    }

    fn overlap(&self, slot: usize, point: Position) -> i32 {
        let owner = self.station_owner(slot);
        let lane = self.units[self.water.stations[slot].actor].lane;
        self.water
            .zones
            .iter()
            .filter(|z| {
                self.station_owner(z.station) == owner
                    && self.units[self.water.stations[z.station].actor].lane == lane
                    && point.distance_sq(z.center) <= z.radius * z.radius
            })
            .count() as i32
    }

    fn support(&self, slot: usize) -> (i32, i32, f64) {
        let actor = self.water.stations[slot].actor;
        let p = self.water.stations[slot].profile;
        let mut stacks = 0.0;
        let mut limit = 0.0;
        let mut ratio = 0.0;
        for s in &self.water.stations {
            let other = s.actor;
            if self.units[other].lane != self.units[actor].lane
                || self.brains[other].owner != self.brains[actor].owner
                || other == actor
                || !matches!(s.profile.role, Role::Conduit | Role::Axolotl)
            {
                continue;
            }
            let r = s.profile.support_radius;
            if r > 0.0 && self.grid_distance(actor, other) <= r * r {
                stacks += s.profile.stack_bonus;
                limit += s.profile.limit_bonus;
                ratio += s.profile.ratio_bonus;
            }
        }
        (
            p.per_hit.saturating_add(stacks.round() as i32).max(1),
            p.limit.saturating_add(limit.round() as i32),
            p.ratio_bonus + ratio,
        )
    }

    fn grid_distance(&self, i: usize, j: usize) -> f64 {
        let a = self.units[i].position;
        let b = self.units[j].position;
        let dx = a.x - b.x;
        let dz = a.z - b.z;
        dx * dx + dz * dz
    }

    fn support_pulse(&mut self, slot: usize) {
        let actor = self.water.stations[slot].actor;
        let p = self.water.stations[slot].profile;
        if self.brains[actor].asleep > 0 {
            return;
        }
        if self.water.stations[slot].support_cooldown > 0 {
            self.water.stations[slot].support_cooldown -= 1;
            return;
        }
        if p.support_radius <= 0.0 {
            return;
        }
        let mut acted = false;
        for i in 0..self.units.len() {
            if self.units[i].monster
                || i == actor
                || self.units[i].lane != self.units[actor].lane
                || self.brains[i].owner != self.brains[actor].owner
                || self.hp(i) <= 0.0
                || self.grid_distance(i, actor) > p.support_radius * p.support_radius
            {
                continue;
            }
            let before = self.hp(i);
            self.heal(i, p.heal);
            if p.speed > 0.0 {
                self.water.buffs[i]
                    .speed
                    .apply(self.tick, p.speed, p.duration);
            }
            acted |= self.hp(i) > before || p.speed > 0.0;
        }
        if acted {
            self.water.stations[slot].support_cooldown = p.support_interval.max(1);
        }
    }

    fn refresh_zone(&mut self, slot: usize) {
        let s = &self.water.stations[slot];
        if self.tick < s.next_scan {
            return;
        }
        let p = s.profile;
        let source = s.actor;
        let owner = self.station_owner(slot);
        self.water.stations[slot].next_scan = self.tick + u64::from(p.scan);
        for k in 0..self.water.zones.len() {
            let z = self.water.zones[k];
            if z.station != slot {
                continue;
            }
            self.grid.query(z.center, z.radius, &mut self.candidates);
            for &j in &self.candidates {
                if self.hp(j) <= 0.0 {
                    continue;
                }
                let n = self.overlap(slot, self.positions[j]);
                let value = if self.units[j].monster {
                    if !self.in_lane(source, j) {
                        continue;
                    }
                    let Some(entry) = self.water.charges.get_mut(&(j, owner)) else {
                        continue;
                    };
                    entry.inside = true;
                    atlantis::share(
                        (f64::from(entry.stacks) * p.slow).min(p.max_slow),
                        p.max_slow,
                        n,
                    )
                } else {
                    if self.units[source].lane != self.units[j].lane
                        || self.brains[j].owner != owner
                    {
                        continue;
                    }
                    atlantis::share(z.armor, p.max_armor, n)
                };
                self.water.buffs[j].put(z, value, self.tick, p.duration);
            }
        }
    }

    pub(super) fn tick_water(&mut self) {
        if self.water.stations.is_empty() {
            return;
        }
        if self.water.dirty {
            self.rebuild_wall();
        }
        self.water
            .buffs
            .resize_with(self.units.len(), Buffs::default);
        for slot in 0..self.water.stations.len() {
            if self.hp(self.water.stations[slot].actor) <= 0.0 {
                continue;
            }
            let p = self.water.stations[slot].profile;
            match p.role {
                Role::Axolotl => self.support_pulse(slot),
                Role::Turtle => {
                    if p.death_targets > 0 {
                        self.release(slot);
                    }
                    if p.pull_interval > 0 {
                        let interval = u64::from(p.pull_interval);
                        if self.water.stations[slot].next_pull == 0 {
                            self.water.stations[slot].next_pull = self.tick - 1 + interval;
                        }
                        if self.tick >= self.water.stations[slot].next_pull {
                            self.pull(slot);
                            self.water.stations[slot].next_pull = self.tick + interval;
                        }
                    }
                    self.refresh_zone(slot);
                }
                Role::Dolphin => self.release(slot),
                Role::Conduit => {}
            }
        }
    }
}
impl Water {
    pub(super) fn active(&self) -> bool {
        !self.stations.is_empty()
    }

    pub(super) fn clear(&mut self) {
        self.stations.clear();
        self.zones.clear();
        self.paths.clear();
        self.charges.clear();
        self.buffs.clear();
        self.dirty = false;
    }
}

impl Battle {
    pub fn water_stacks(&self, victim: usize) -> u64 {
        if !self.water.active() || !self.units[victim].monster {
            return 0;
        }
        self.water
            .charges
            .range((victim, 0)..=(victim, u32::MAX))
            .map(|(_, e)| e.stacks as u64)
            .sum()
    }

    fn nearby_water(
        &self,
        slot: usize,
        center: Position,
        radius: f64,
        skip: &HashSet<usize>,
        limit: usize,
    ) -> Vec<usize> {
        let source = self.water.stations[slot].actor;
        let mut list = Vec::new();
        if limit == 0 || radius <= 0.0 {
            return list;
        }
        self.grid.query(center, radius, &mut list);
        list.retain(|j| !skip.contains(j) && self.in_lane(source, *j));
        list.sort_by(|&a, &b| {
            center
                .distance_sq(self.positions[a])
                .total_cmp(&center.distance_sq(self.positions[b]))
        });
        list.truncate(limit);
        list
    }

    fn pull(&mut self, slot: usize) {
        let mut choice = None;
        let mut best = -1.0;
        for z in self.water.zones.iter().filter(|z| z.station == slot) {
            for i in self.nearby_water(slot, z.center, z.radius, &HashSet::new(), usize::MAX) {
                let d = z.center.distance_sq(self.positions[i]);
                if d > best {
                    best = d;
                    choice = Some((i, z.center));
                }
            }
        }
        let Some((i, center)) = choice else {
            return;
        };
        let length = best.sqrt();
        if length < 1.0e-4 {
            return;
        }
        let p = self.positions[i];
        let stride = length.min(self.water.stations[slot].profile.pull_distance);
        let next = Position {
            x: p.x + (center.x - p.x) / length * stride,
            y: p.y + (center.y - p.y) / length * stride,
            z: p.z + (center.z - p.z) / length * stride,
        };
        self.positions[i] = next;
        self.grid.relocate(i, next);
        self.events.push(Event::Moved(self.units[i].id, next));
    }

    fn release(&mut self, slot: usize) {
        let owner = self.station_owner(slot);
        let targets: Vec<_> = self
            .water
            .charges
            .iter()
            .filter_map(|(&key, e)| (e.station == slot).then_some(key))
            .collect();
        for key in targets {
            let j = key.0;
            if self.hp(j) <= 0.0 {
                continue;
            }
            let inside = self.overlap(slot, self.positions[j]) > 0;
            let Some(e) = self.water.charges.get_mut(&key) else {
                continue;
            };
            if e.station != slot {
                continue;
            }
            let left = e.inside && !inside;
            e.inside = inside;
            e.remaining -= 1;
            if left || e.remaining <= 0 {
                self.resolve_tide(
                    Action::Burst {
                        owner,
                        victim: j,
                        depth: 0,
                    },
                    &mut Chain::default(),
                );
            }
        }
    }

    pub(super) fn water_attack(&mut self, slot: usize, j: usize, dealt: bool) {
        let p = self.water.stations[slot].profile;
        if p.role != Role::Dolphin {
            return;
        }
        let owner = self.station_owner(slot);
        let killed = self.hp(j) <= 0.0;
        if dealt && p.spread_count > 0 {
            let list = self.nearby_water(
                slot,
                self.positions[j],
                p.spread_radius,
                &HashSet::from([j]),
                p.spread_count,
            );
            for victim in list {
                self.resolve_tide(
                    Action::Load {
                        slot,
                        victim,
                        amount: p.spread_stacks,
                        require_zone: false,
                        depth: 0,
                    },
                    &mut Chain::default(),
                );
            }
        }
        if killed {
            self.resolve_tide(
                Action::Burst {
                    owner,
                    victim: j,
                    depth: 0,
                },
                &mut Chain::default(),
            );
        } else if dealt && self.hp(j) > 0.0 {
            let base = self.support(slot).0;
            let amount = atlantis::gain(
                base,
                p.multiplier,
                self.overlap(slot, self.positions[j]) > 0,
            );
            self.resolve_tide(
                Action::Load {
                    slot,
                    victim: j,
                    amount,
                    require_zone: false,
                    depth: 0,
                },
                &mut Chain::default(),
            );
        }
    }

    // Iterative depth-first traversal: nested transfers precede the original splash.
    // Remove the charge before applying damage so a kill notification cannot consume it twice.
    fn resolve_tide(&mut self, initial: Action, chain: &mut Chain) {
        let mut todo = vec![initial];
        while let Some(action) = todo.pop() {
            match action {
                Action::Load {
                    slot,
                    victim,
                    amount,
                    require_zone,
                    depth,
                } => {
                    if amount <= 0
                        || self.hp(victim) <= 0.0
                        || (require_zone && chain.seen.contains(&victim))
                    {
                        continue;
                    }
                    let s = &self.water.stations[slot];
                    let owner = self.station_owner(slot);
                    let source = self.units[s.actor].stats.damage;
                    let limit = self.support(slot).1;
                    let inside = self.overlap(slot, self.positions[victim]) > 0;
                    let duration = s.profile.duration as i32;
                    let entry = self.water.charges.entry((victim, owner)).or_insert(Charge {
                        station: slot,
                        stacks: 0,
                        damage: 0.0,
                        remaining: 0,
                        inside,
                    });
                    let [stacks, remaining, damage, stronger] = atlantis::add(
                        entry.stacks,
                        entry.remaining,
                        entry.damage,
                        amount,
                        limit,
                        duration,
                        source,
                    );
                    entry.stacks = stacks as i32;
                    entry.remaining = remaining as i32;
                    entry.damage = damage;
                    entry.inside = inside;
                    if stronger != 0.0 {
                        entry.station = slot;
                    }
                    if entry.stacks >= limit && (!require_zone || inside) {
                        todo.push(Action::Burst {
                            owner,
                            victim,
                            depth,
                        });
                    }
                }
                Action::Burst {
                    owner,
                    victim,
                    depth,
                } => {
                    let Some(entry) = self.water.charges.get(&(victim, owner)) else {
                        continue;
                    };
                    let slot = entry.station;
                    let p = self.water.stations[slot].profile;
                    let (levels, limit) = if p.max_unique > 0 {
                        (p.max_unique, p.max_unique)
                    } else {
                        (p.max_depth, i32::MAX)
                    };
                    if !atlantis::chain(
                        depth,
                        levels,
                        chain.seen.len() as i32,
                        limit,
                        chain.seen.contains(&victim),
                    ) {
                        continue;
                    }
                    chain.seen.insert(victim);
                    let entry = self
                        .water
                        .charges
                        .remove(&(victim, owner))
                        .expect("existing pressure");
                    let damage = atlantis::burst(
                        entry.damage,
                        entry.stacks,
                        p.ratio,
                        self.support(slot).2,
                        p.cap,
                    );
                    if damage <= 0.0 {
                        continue;
                    }
                    let center = self.positions[victim];
                    todo.push(Action::Splash {
                        slot,
                        center,
                        damage,
                        depth: depth + 1,
                    });
                    let amount = atlantis::transfer(entry.stacks, p.transfer);
                    if amount > 0 {
                        let list = self.nearby_water(
                            slot,
                            center,
                            p.transfer_radius,
                            &chain.seen,
                            p.transfer_count,
                        );
                        for other in list.into_iter().rev() {
                            todo.push(Action::Load {
                                slot,
                                victim: other,
                                amount,
                                require_zone: true,
                                depth: depth + 1,
                            });
                        }
                    }
                }
                Action::Splash {
                    slot,
                    center,
                    damage,
                    depth,
                } => {
                    let s = &self.water.stations[slot];
                    let mut targets = Vec::new();
                    self.grid.query(center, s.profile.radius, &mut targets);
                    for victim in targets.into_iter().rev() {
                        if self.in_lane(s.actor, victim) {
                            todo.push(Action::Hit {
                                slot,
                                victim,
                                damage,
                                depth,
                            });
                        }
                    }
                }
                Action::Hit {
                    slot,
                    victim,
                    damage,
                    depth,
                } => {
                    if self.hp(victim) <= 0.0 {
                        continue;
                    }
                    let i = self.water.stations[slot].actor;
                    self.hit_as(i, victim, damage, false, DamageType::Magic);
                    if self.hp(victim) <= 0.0 {
                        todo.push(Action::Burst {
                            owner: self.station_owner(slot),
                            victim,
                            depth,
                        });
                    }
                }
            }
        }
    }

    pub(super) fn water_death(&mut self, dead: usize) {
        if self.units[dead].monster {
            let owners: Vec<_> = self
                .water
                .charges
                .range((dead, 0)..=(dead, u32::MAX))
                .map(|(&(_, owner), _)| owner)
                .collect();
            for owner in owners {
                self.resolve_tide(
                    Action::Burst {
                        owner,
                        victim: dead,
                        depth: 0,
                    },
                    &mut Chain::default(),
                );
                self.water.charges.remove(&(dead, owner));
            }
            return;
        }
        let Some(slot) = self.brains[dead].water else {
            return;
        };
        let s = &self.water.stations[slot];
        let p = s.profile;
        if p.role != Role::Turtle {
            return;
        }
        let owner = self.station_owner(slot);
        if p.death_targets > 0 {
            let mut affected = HashSet::new();
            let mut chain = Chain::default();
            let mut best = slot;
            for (k, station) in self.water.stations.iter().enumerate() {
                if station.profile.role == Role::Dolphin
                    && self.station_owner(k) == owner
                    && self.hp(station.actor) > 0.0
                    && self.units[dead].lane == self.units[station.actor].lane
                    && (best == slot
                        || self.units[station.actor].stats.damage
                            > self.units[self.water.stations[best].actor].stats.damage)
                {
                    best = k;
                }
            }
            for idx in 0..self.water.zones.len() {
                let z = self.water.zones[idx];
                if z.station != slot {
                    continue;
                }
                let list = self.nearby_water(
                    slot,
                    z.center,
                    z.radius,
                    &affected,
                    p.death_targets.saturating_sub(affected.len()),
                );
                for victim in list {
                    affected.insert(victim);
                    let amount = self.support(best).1;
                    self.resolve_tide(
                        Action::Load {
                            slot: best,
                            victim,
                            amount,
                            require_zone: false,
                            depth: 0,
                        },
                        &mut chain,
                    );
                }
            }
        }
        self.rebuild_wall();
    }
}
