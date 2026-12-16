use super::{Battle, DamageType};
use crate::engineer::*;
use crate::spatial::Position;
use std::collections::{HashMap, VecDeque};

#[derive(Default)]
pub(super) struct CircuitBoard {
    members: Vec<Device>,
    enemies: Vec<Enemy>,
    totals: HashMap<(u32, u32), u32>,
    ready: usize,
    time: Option<u64>,
    scratch: Vec<usize>,
}
#[derive(Default, Clone, Copy)]
struct Enemy {
    progress: f64,
    order: u32,
    width: f64,
    height: f64,
    immunity: u64,
    forced: Option<usize>,
}
#[derive(Clone, Copy)]
struct Shot {
    target: usize,
    amount: f64,
    due: u64,
}
#[derive(Clone, Copy)]
struct Repeat {
    center: Position,
    amount: f64,
    limit: u32,
    due: u64,
}
#[derive(Default)]
struct Device {
    i: usize,
    p: Profile,
    s: State,
    lane: u32,
    home: Position,
    links: Vec<(usize, u32)>,
    signal: Option<bool>,
    clock: Option<u64>,
    pressed_until: u64,
    target: Option<usize>,
    previous: Option<usize>,
    expires: HashMap<usize, u64>,
    shots: Vec<Shot>,
    repeat: Option<Repeat>,
    tnt_tier: u32,
}
impl Device {
    fn account(&self) -> (u32, u32) {
        (self.lane, self.p.owner)
    }
    fn cell(&self) -> (i32, i32, i32) {
        (
            self.home.x.floor() as i32,
            self.home.y.floor() as i32,
            self.home.z.floor() as i32,
        )
    }
}
impl CircuitBoard {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.enemies.clear();
        self.totals.clear();
        self.scratch.clear();
        self.ready = 0;
        self.time = None;
    }
    fn enemy(&self, i: usize) -> Enemy {
        self.enemies.get(i).copied().unwrap_or(Enemy {
            width: 0.6,
            height: 1.8,
            order: i as u32,
            ..Default::default()
        })
    }
    pub(super) fn targetable(&self, k: usize) -> bool {
        let m = &self.members[k];
        m.p.role == DOOR && m.s.active > 0
    }
    pub(super) fn incoming(&self, k: usize, value: f64) -> f64 {
        if !self.targetable(k) {
            return value;
        }
        let m = &self.members[k];
        mitigate(f64::from(value as f32), m.p.guard(self.total(k)))
    }
    fn total(&self, k: usize) -> u32 {
        let m = &self.members[k];
        self.totals
            .get(&m.account())
            .copied()
            .unwrap_or(m.p.presses)
    }
    fn link(&mut self) {
        let mut adj = HashMap::new();
        for (k, m) in self.members.iter_mut().enumerate() {
            m.links.clear();
            if m.p.role != GOLEM {
                adj.insert((m.account(), m.cell()), k);
            }
        }
        let mut seen = vec![false; self.members.len()];
        let mut q = VecDeque::new();
        for start in 0..self.members.len() {
            if !self.members[start].p.plate() {
                continue;
            }
            seen.fill(false);
            seen[start] = true;
            q.push_back((start, 1u32));
            while let Some((i, n)) = q.pop_front() {
                let (x, y, z) = self.members[i].cell();
                let owner = self.members[i].account();
                for (dx, dz, dir) in [(0, -1, NORTH), (1, 0, EAST), (0, 1, SOUTH), (-1, 0, WEST)] {
                    if !self.members[i].p.allows(dir) {
                        continue;
                    }
                    let pos = (x.saturating_add(dx), y, z.saturating_add(dz));
                    let Some(&j) = adj.get(&(owner, pos)) else {
                        continue;
                    };
                    if seen[j] || !self.members[j].p.allows(dir) {
                        continue;
                    }
                    seen[j] = true;
                    if self.members[j].p.circuit() {
                        q.push_back((j, n + 1));
                    } else {
                        self.members[j].links.push((start, n));
                    }
                }
            }
        }
    }
    fn plate_for(&self, k: usize, now: u64, recent: bool) -> Option<(usize, u32)> {
        let trap = &self.members[k];
        trap.links
            .iter()
            .copied()
            .filter(|&(j, _)| {
                !recent
                    || self.members[j]
                        .clock
                        .is_some_and(|t| t <= now && now - t <= trap.p.window.into())
            })
            .min_by_key(|&(j, n)| {
                let m = &self.members[j];
                (std::cmp::Reverse(m.clock), n, m.cell())
            })
    }
    fn golem_target(&self, k: usize, at: Position, tick: u64) -> Option<usize> {
        let m = &self.members[k];
        self.members
            .iter()
            .enumerate()
            .filter(|(j, b)| {
                b.account() == m.account()
                    && b.p.plate()
                    && m.previous != Some(*j)
                    && m.expires.get(j).is_none_or(|expiry| *expiry <= tick)
            })
            .min_by(|(_, a), (_, b)| {
                b.p.role
                    .cmp(&a.p.role)
                    .then_with(|| a.home.distance_sq(at).total_cmp(&b.home.distance_sq(at)))
                    .then_with(|| a.cell().cmp(&b.cell()))
            })
            .map(|(j, _)| j)
    }
}
impl Battle {
    pub fn engineer(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].engineer.get_or_insert_with(|| {
            self.circuits_board.members.push(Device {
                i,
                lane: self.units[i].lane,
                home: self.positions[i],
                ..Default::default()
            });
            self.circuits_board.members.len() - 1
        });
        &mut self.circuits_board.members[k].p
    }
    pub fn engineer_time(&mut self, now: u32) {
        self.circuits_board.time = Some(now.into());
    }
    pub fn engineer_enemy(&mut self, i: usize, progress: f64, width: f64, height: f64) {
        let n = self.circuits_board.enemies.len();
        if i >= n {
            self.circuits_board
                .enemies
                .extend((n..self.units.len()).map(|j| Enemy {
                    order: j as u32,
                    width: 0.6,
                    height: 1.8,
                    ..Default::default()
                }));
        }
        let e = &mut self.circuits_board.enemies[i];
        e.progress = progress;
        e.width = width;
        e.height = height;
    }
    /// Actual neighbor power takes precedence over flat simulator connectivity.
    pub fn engineer_signal(&mut self, i: usize, high: bool) {
        if let Some(k) = self.brains[i].engineer {
            self.circuits_board.members[k].signal = Some(high);
        }
    }
    pub fn engineer_press(&mut self, i: usize, timestamp: u32, hold: u32) {
        if let Some(k) = self.brains[i].engineer {
            let m = &mut self.circuits_board.members[k];
            if m.p.plate() {
                m.clock = Some(timestamp.into());
                m.pressed_until = u64::from(timestamp) + u64::from(hold);
            }
        }
    }
    pub fn engineer_state(&self, i: usize) -> State {
        let now = self.circuits_board.time.unwrap_or(self.tick);
        let Some(k) = self.brains[i].engineer else {
            let b = self.circuits_board.enemy(i);
            return State {
                forced: b.forced.map_or(0, |j| j as u32 + 1),
                slow: self.brains[i].slow.get(self.tick),
                immunity: b.immunity.saturating_sub(now).min(u32::MAX.into()) as u32,
                ..Default::default()
            };
        };
        let m = &self.circuits_board.members[k];
        let mut s = m.s;
        s.total = self.circuits_board.total(k);
        s.chosen = m
            .target
            .map_or(0, |j| self.circuits_board.members[j].i as u32 + 1);
        s.queue = m.shots.len() as u32;
        s.delay = m
            .repeat
            .map_or(0, |r| r.due.saturating_sub(now).min(u32::MAX.into()) as u32);
        s.pressed = u32::from(now < m.pressed_until);
        if self.circuits_board.targetable(k) {
            s.guard = m.p.guard(s.total);
        }
        s
    }
    fn engineer_walk(&mut self, k: usize, now: u64) {
        let m = &self.circuits_board.members[k];
        let (i, p, account) = (m.i, m.p, m.account());
        let at = self.positions[i];
        if let Some(j) = m.previous
            && self.circuits_board.members[j].pressed_until <= now
        {
            self.circuits_board.members[k].previous = None;
        }
        let choice = self.circuits_board.members[k]
            .target
            .or_else(|| self.circuits_board.golem_target(k, at, self.tick));
        self.circuits_board.members[k].target = choice;
        let Some(j) = choice else { return };
        let plate = &mut self.circuits_board.members[j];
        let dx = plate.home.x - at.x;
        let dz = plate.home.z - at.z;
        let d = distance(dx, dz);
        if d <= 0.01 {
            if plate.pressed_until <= now {
                plate.clock = Some(now);
                plate.pressed_until = now + 10;
            }
            let m = &mut self.circuits_board.members[k];
            m.previous = Some(j);
            m.target = None;
            m.expires.insert(j, self.tick + u64::from(p.golem_cooldown));
            m.s.presses += 1;
            let count = self.circuits_board.totals.entry(account).or_default();
            *count = count.saturating_add(1);
            return;
        }
        let dist = d.sqrt();
        let scale = step(dist, p.golem_speed) / dist;
        let next = Position {
            x: at.x + dx * scale,
            y: at.y,
            z: at.z + dz * scale,
        };
        self.relocate(i, next);
        self.grid.relocate(i, next);
    }
    pub(super) fn tick_engineer(&mut self) {
        let count = self.circuits_board.members.len();
        if count == 0 {
            return;
        }
        let now = self.circuits_board.time.unwrap_or(self.tick);
        if self.circuits_board.ready != count {
            for m in &mut self.circuits_board.members[self.circuits_board.ready..] {
                self.brains[m.i].device = m.p.role <= GOLEM;
                m.s.armed = u32::from(m.p.role > GOLEM);
                self.health[m.i].hp = m.p.start.min(self.health[m.i].max);
                self.circuits_board
                    .totals
                    .entry(m.account())
                    .or_insert(m.p.presses);
            }
            self.circuits_board.link();
            for k in self.circuits_board.ready..count {
                let p = self.circuits_board.members[k].p;
                if p.role == GOLEM && p.initial_move {
                    self.engineer_walk(k, now.saturating_sub(1));
                }
            }
            self.circuits_board.ready = count;
        }
        if self.circuits_board.enemies.len() < self.units.len() {
            let len = self.circuits_board.enemies.len();
            self.circuits_board
                .enemies
                .extend((len..self.units.len()).map(|j| Enemy {
                    order: j as u32,
                    width: 0.6,
                    height: 1.8,
                    ..Default::default()
                }));
        }
        for k in 0..count {
            let m = &self.circuits_board.members[k];
            if self.hp(m.i) <= 0. {
                continue;
            }
            if m.p.role == GOLEM {
                self.engineer_walk(k, now);
            } else if m.p.role > GOLEM {
                self.engineer_trap(k, now);
            }
        }
    }
    fn engineer_trap(&mut self, k: usize, now: u64) {
        let m = &mut self.circuits_board.members[k];
        let p = m.p;
        let mut shots = std::mem::take(&mut m.shots);
        shots.retain(|q| {
            if q.due > self.tick {
                return true;
            }
            if let Some(target) = self.engineer_target(k, Some(q.target)) {
                self.engineer_damage(k, target, q.amount);
                self.circuits_board.members[k].s.bursts += 1;
            }
            false
        });
        self.circuits_board.members[k].shots = shots;
        if p.period > 0
            && self.tick.is_multiple_of(u64::from(p.period))
            && let Some(plate) = self.circuits_board.plate_for(k, now, false)
        {
            let m = &mut self.circuits_board.members[k];
            if m.s.active == 0 {
                m.s.armed = 1;
            }
            self.engineer_activate(k, plate, now);
        }
        if let Some(r) = self.circuits_board.members[k].repeat
            && now >= r.due
        {
            self.circuits_board.members[k].repeat = None;
            self.engineer_blast(k, r);
        }
        let m = &self.circuits_board.members[k];
        let high = m.signal.unwrap_or_else(|| {
            m.links
                .iter()
                .any(|&(a, _)| self.circuits_board.members[a].pressed_until > now)
        });
        let plate = high
            .then(|| self.circuits_board.plate_for(k, now, true))
            .flatten();
        if let Some(active) = plate {
            if m.s.powered == 0 {
                self.engineer_activate(k, active, now);
            }
        } else {
            self.circuits_board.members[k].s.armed = 1;
        }
        let m = &mut self.circuits_board.members[k];
        m.s.powered = u32::from(plate.is_some());
        if m.s.fuse > 0 {
            m.s.fuse -= 1;
            if m.s.fuse == 0 {
                let total = self.circuits_board.total(k);
                let m = &mut self.circuits_board.members[k];
                let amount = scale(
                    p.power,
                    crate::engineer::plate(m.tnt_tier.into(), p.tier_bonus),
                ) * (1. + p.bonus);
                let r = Repeat {
                    center: self.positions[m.i],
                    amount,
                    limit: p.targets(total),
                    due: now,
                };
                if p.again {
                    m.repeat = Some(Repeat {
                        amount: scale(amount, p.repeat),
                        due: now + u64::from(p.delay),
                        ..r
                    });
                }
                self.engineer_blast(k, r);
            }
        }
        let m = &mut self.circuits_board.members[k];
        if m.s.active == 0 {
            return;
        }
        m.s.active -= 1;
        self.engineer_action(k, now, false);
        let m = &self.circuits_board.members[k];
        if m.s.active == 0 && p.role == DOOR {
            for (i, e) in self.circuits_board.enemies.iter_mut().enumerate() {
                if e.forced == Some(m.i) {
                    e.forced = None;
                    if self.brains[i].forced == Some(m.i) {
                        self.brains[i].forced = None;
                    }
                    if self.brains[i].target == Some(m.i) {
                        self.brains[i].target = None;
                    }
                }
            }
        }
    }
    fn engineer_activate(&mut self, k: usize, (j, d): (usize, u32), now: u64) {
        let tier = self.circuits_board.members[j].p.role - WOOD;
        let m = &mut self.circuits_board.members[k];
        m.s.plate = tier + 1;
        m.s.distance = d;
        let refresh = m.s.active > 0;
        if !refresh && m.s.armed == 0 {
            return;
        }
        m.s.active = m.p.duration;
        m.s.armed = 0;
        if refresh {
            return;
        }
        m.s.cooldown = 0;
        m.s.actions += 1;
        if m.p.role == TNT && m.s.used == 0 {
            m.s.used = 1;
            m.tnt_tier = tier;
            m.s.fuse = m.p.fuse.max(1);
        }
        self.engineer_action(k, now, true);
    }
    fn engineer_action(&mut self, k: usize, now: u64, rising: bool) {
        let total = self.circuits_board.total(k);
        let m = &mut self.circuits_board.members[k];
        let (i, p) = (m.i, m.p);
        if p.role == TNT || p.role == PISTON && !rising {
            return;
        }
        if matches!(p.role, DOOR | DISPENSER) {
            if m.s.cooldown > 0 {
                m.s.cooldown -= 1;
                return;
            }
            m.s.cooldown = if p.role == DOOR {
                p.door_time
            } else {
                p.interval
            }
            .saturating_sub(1);
        }
        if p.role == DISPENSER {
            let damage = p.attack(m.s.distance, m.s.plate.saturating_sub(1), total);
            let Some(j) = self.engineer_target(k, None) else {
                return;
            };
            self.engineer_damage(k, j, damage);
            self.circuits_board.members[k].s.shot += 1;
            if p.pierce > 0 {
                self.engineer_pierce(k, j, damage);
            }
            if p.multi {
                for seq in 1..=2 {
                    self.circuits_board.members[k].shots.push(Shot {
                        target: j,
                        amount: scale(damage, p.salvo),
                        due: self.tick + u64::from(p.spacing) * seq,
                    });
                }
            }
            return;
        }
        let center = self.positions[i];
        let mut area = std::mem::take(&mut self.circuits_board.scratch);
        self.grid.query(center, p.radius, &mut area);
        area.retain(|&j| self.in_lane(i, j));
        if p.role == PISTON {
            area.retain(|&j| {
                !self.brains[j].final_defense && self.circuits_board.enemies[j].immunity <= now
            });
            area.sort_by(|&a, &b| {
                center
                    .distance_sq(self.positions[a])
                    .total_cmp(&center.distance_sq(self.positions[b]))
                    .then(a.cmp(&b))
            });
            area.truncate(p.targets(total) as usize);
        }
        for &j in &area {
            match p.role {
                DOOR => {
                    self.circuits_board.enemies[j].forced = Some(i);
                    self.brains[j].forced = Some(i);
                }
                SLIME => {
                    self.brains[j].slow.apply(
                        self.tick,
                        slime(p.slow, total.into(), p.slow_gain, p.slow_cap),
                        3,
                    );
                }
                PISTON => {
                    let e = &mut self.circuits_board.enemies[j];
                    e.immunity = now + u64::from(p.immunity);
                    e.progress = 0.;
                    let start = Position {
                        x: p.spawn_x,
                        y: p.spawn_y,
                        z: p.spawn_z,
                    };
                    self.relocate(j, start);
                    self.grid.relocate(j, start);
                    self.brains[j].waypoint = 0;
                    self.circuits_board.members[k].s.pushed += 1;
                }
                _ => {}
            }
        }
        self.circuits_board.scratch = area;
    }
    fn engineer_target(&self, k: usize, preferred: Option<usize>) -> Option<usize> {
        let m = &self.circuits_board.members[k];
        let i = m.i;
        (0..self.units.len())
            .filter(|&j| {
                self.valid(i, j)
                    && self.positions[i].distance_sq(self.positions[j]) <= square(m.p.range)
            })
            .max_by(|&a, &b| {
                let x = self.circuits_board.enemy(a);
                let y = self.circuits_board.enemy(b);
                (Some(a) == preferred)
                    .cmp(&(Some(b) == preferred))
                    .then(x.progress.total_cmp(&y.progress))
                    .then(y.order.cmp(&x.order))
            })
    }
    fn engineer_damage(&mut self, k: usize, j: usize, amount: f64) {
        let m = &mut self.circuits_board.members[k];
        let i = m.i;
        m.s.hits += 1;
        let outgoing = amount * (1. + m.p.bonus);
        self.resolve_hit(i, j, outgoing, false, DamageType::Physical);
    }
    fn engineer_blast(&mut self, k: usize, r: Repeat) {
        let m = &mut self.circuits_board.members[k];
        m.s.blast += 1;
        let i = m.i;
        let mut area = std::mem::take(&mut self.circuits_board.scratch);
        self.grid.query(r.center, m.p.radius, &mut area);
        area.retain(|&j| self.in_lane(i, j));
        area.sort_by(|&a, &b| {
            r.center
                .distance_sq(self.positions[a])
                .total_cmp(&r.center.distance_sq(self.positions[b]))
                .then(a.cmp(&b))
        });
        for &j in area.iter().take(r.limit as usize) {
            self.resolve_hit(i, j, r.amount, false, DamageType::Physical);
            self.circuits_board.members[k].s.hits += 1;
        }
        self.circuits_board.scratch = area;
    }
    fn engineer_pierce(&mut self, k: usize, j: usize, amount: f64) {
        let m = &self.circuits_board.members[k];
        let (i, p) = (m.i, m.p);
        let center = self.positions[i];
        let primary = self.positions[j];
        let origin = Position {
            y: center.y + 0.5 * p.height,
            ..center
        };
        let hit = Position {
            y: primary.y + self.circuits_board.enemies[j].height * 0.5,
            ..primary
        };
        let length = hit.distance_sq(origin).sqrt();
        if length <= 1e-4 || length >= p.range {
            return;
        }
        let delta = [
            (hit.x - origin.x) / length,
            (hit.y - origin.y) / length,
            (hit.z - origin.z) / length,
        ];
        let mut area = std::mem::take(&mut self.circuits_board.scratch);
        self.grid.query(center, p.range, &mut area);
        area.retain(|&t| {
            if !self.in_lane(i, t) || t == j {
                return false;
            }
            let u = self.positions[t];
            let e = self.circuits_board.enemies[t];
            let w = e.width * 0.5;
            let dot = (u.x - primary.x) * delta[0]
                + (u.y - primary.y) * delta[1]
                + (u.z - primary.z) * delta[2];
            if dot <= 0. {
                return false;
            }
            let mut from = 0_f64;
            let mut to = p.range - length;
            for (n, dir, low, high) in [
                (hit.x, delta[0], u.x - w, u.x + w),
                (hit.y, delta[1], u.y, u.y + e.height),
                (hit.z, delta[2], u.z - w, u.z + w),
            ] {
                if dir.abs() < 1e-12 {
                    if n < low || n > high {
                        return false;
                    }
                    continue;
                }
                let x = (low - n) / dir;
                let y = (high - n) / dir;
                from = from.max(x.min(y));
                to = to.min(x.max(y));
            }
            from > 0. && from < to
        });
        area.sort_by(|&a, &b| {
            center
                .distance_sq(self.positions[a])
                .total_cmp(&center.distance_sq(self.positions[b]))
                .then(a.cmp(&b))
        });
        for &t in area.iter().take(p.pierce as usize) {
            self.engineer_damage(k, t, amount);
        }
        self.circuits_board.scratch = area;
    }
}
