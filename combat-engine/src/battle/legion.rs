use super::{Battle, Brain, Position};
use crate::legion::*;

#[derive(Default)]
pub(super) struct Company {
    members: Vec<Member>,
    queued: Vec<Request>,
    clock: u64,
    ready: usize,
    targets: Vec<usize>,
    overflow: bool,
}
#[derive(Clone, Copy)]
struct Material {
    original: usize,
    generation: u32,
    hp: f64,
    damage: f64,
    expiry: u64,
    reproduced: bool,
}
#[derive(Clone, Copy)]
struct Request {
    due: u64,
    source: usize,
    original: usize,
    position: Position,
    child: Option<Material>,
}
#[derive(Clone, Copy, Default)]
struct Aura {
    bonus: f64,
    guard: f64,
    expires: u64,
}
struct Member {
    i: usize,
    p: Profile,
    s: State,
    source: Option<usize>,
    plain: bool,
    dead: bool,
    removed: bool,
    materials: Vec<Material>,
    aura: [Aura; 3],
    scale: f64,
}
impl Member {
    fn new(i: usize) -> Self {
        Self {
            i,
            p: Profile::default(),
            s: State::default(),
            source: None,
            plain: false,
            dead: false,
            removed: false,
            materials: Vec::new(),
            aura: [Aura::default(); 3],
            scale: 1.,
        }
    }
    fn is_clone(&self) -> bool {
        self.source.is_some()
    }
    fn belongs(&self, k: usize) -> bool {
        self.materials.iter().any(|m| m.original == k)
    }
    fn buff(&self, now: u64) -> (f64, f64) {
        // HashMap iteration for the three semion-td:tower_support/goat_* source IDs.
        // Keep the same addition order as TimedEffectSet, including for clone bonuses.
        let [a, b, c] = self
            .aura
            .map(|x| if x.expires > now { x } else { Aura::default() });
        if self.is_clone() {
            (c.bonus + b.bonus + a.bonus, a.guard + b.guard + c.guard)
        } else {
            (a.bonus + c.bonus + b.bonus, a.guard + c.guard + b.guard)
        }
    }
    fn power(&self, now: u64, base: f64, empowered: bool) -> f64 {
        let normal = base * (1. + self.buff(now).0);
        let scaled = if !self.plain && parrot(self.p.role) {
            normal * power(self.s.stacks, self.p.stack_gain)
        } else {
            normal
        };
        outgoing(
            scaled,
            self.scale,
            if empowered && self.s.empowered > 0 {
                self.p.charisma
            } else {
                1.
            },
        )
    }
    fn snapshot(&mut self, now: u64, max: f64, base: f64) {
        let hp = sum(self.materials.iter().map(|m| m.hp));
        let attack = sum(self.materials.iter().map(|m| m.damage));
        let hp_scale = factor(max, hp);
        let attack_scale = factor(self.power(now, base, false), attack);
        for part in &mut self.materials {
            part.hp *= hp_scale;
            part.damage *= attack_scale;
        }
    }
}
impl Company {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.queued.clear();
        self.clock = 0;
        self.ready = 0;
        self.targets.clear();
        self.overflow = false;
    }
    pub(super) fn holds(&self, k: usize) -> bool {
        let m = &self.members[k];
        !m.is_clone() && !m.p.reserve && !m.removed
    }
    pub(super) fn guard(&self, k: usize, now: u64, amount: f64) -> f64 {
        f64::from(amount as f32) * (1. - self.members[k].buff(now).1)
    }
}
impl Battle {
    pub fn legion(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].legion.get_or_insert_with(|| {
            self.legions.members.push(Member::new(i));
            self.legions.members.len() - 1
        });
        &mut self.legions.members[k].p
    }
    pub fn legion_overflow(&self) -> bool {
        self.legions.overflow
    }
    pub fn legion_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].legion else {
            return State::default();
        };
        let m = &self.legions.members[k];
        let mut s = m.s;
        s.role = m.p.role;
        s.active = u32::from(!m.p.reserve && self.hp(i) > 0.);
        s.materials = m.materials.len() as u32;
        s.original = m
            .materials
            .first()
            .map_or(0, |v| self.legions.members[v.original].i as u32 + 1);
        s.generation = m.materials.iter().map(|v| v.generation).max().unwrap_or(0);
        s.expiry = m
            .materials
            .iter()
            .map(|v| v.expiry)
            .filter(|&t| t != u64::MAX)
            .min()
            .map_or(0, |t| t.saturating_sub(self.tick) as u32);
        s.copies = self
            .legions
            .members
            .iter()
            .filter(|b| self.hp(b.i) > 0. && b.belongs(k))
            .count() as u32;
        s.total = self
            .legions
            .members
            .iter()
            .filter(|b| {
                self.hp(b.i) > 0. && b.is_clone() && self.units[b.i].lane == self.units[i].lane
            })
            .count() as u32;
        s.queue = self
            .legions
            .queued
            .iter()
            .filter(|q| q.original == k)
            .count() as u32;
        (s.bonus, s.guard) = m.buff(self.tick);
        s.scale = if m.is_clone() && m.p.merge {
            visual(1., s.materials, m.p.visual)
        } else {
            1.
        };
        s.base = self.units[i].stats.damage;
        s.amount = m.power(self.tick, s.base, true);
        s.interval = self.legion_interval(k);
        s
    }
    fn legion_interval(&self, k: usize) -> u32 {
        let m = &self.legions.members[k];
        let base = self.units[m.i].stats.interval;
        if !m.plain && parrot(m.p.role) {
            haste(f64::from(base), power(m.s.stacks, m.p.stack_gain))
        } else {
            base
        }
    }
    fn legion_cancel(&mut self, k: usize) {
        let m = &mut self.legions.members[k];
        m.materials.clear();
        m.s.empowered = 0;
        self.health[m.i].hp = 0.;
        self.brains[m.i].target = None;
    }
    fn legion_rebuild(&mut self, k: usize, current: f64) {
        let m = &mut self.legions.members[k];
        let hp = sum(m.materials.iter().map(|v| v.hp)).max(0.01);
        let damage = sum(m.materials.iter().map(|v| v.damage));
        self.units[m.i].stats.damage = damage;
        self.units[m.i].stats.health = hp;
        self.health[m.i].max = hp;
        self.health[m.i].hp = current.min(hp);
        m.scale = 1.;
        m.scale = factor(damage, m.power(self.tick, damage, false));
        if m.p.merge {
            self.brains[m.i].shared = None;
        }
    }
    fn legion_expire(&mut self, k: usize, sold: Option<usize>) {
        let m = &mut self.legions.members[k];
        if !m.is_clone() || m.materials.is_empty() {
            return;
        }
        let n = m.materials.len();
        let previous = sum(m.materials.iter().map(|x| x.hp));
        m.materials
            .retain(|v| v.expiry > self.tick && Some(v.original) != sold);
        if m.materials.is_empty() {
            self.legion_cancel(k);
        } else if n != m.materials.len() {
            let remaining = sum(m.materials.iter().map(|x| x.hp));
            let hp = proportion(f64::from(self.health[m.i].hp as f32), remaining, previous);
            self.legion_rebuild(k, hp);
        }
    }
    pub fn legion_remove(&mut self, i: usize) {
        let Some(k) = self.brains[i].legion else {
            return;
        };
        self.legions.members[k].removed = true;
        self.health[i].hp = 0.;
        self.legions
            .queued
            .retain(|q| q.original != k && (q.source != k || q.child.is_some()));
        for l in 0..self.legions.members.len() {
            self.legion_expire(l, Some(k));
        }
    }
    pub(super) fn legion_rescue(&mut self, k: usize, damage: f64) -> bool {
        let m = &self.legions.members[k];
        let (p, i) = (m.p, m.i);
        let previous = f64::from(self.hp(i) as f32);
        if !p.trick || m.is_clone() || m.s.saved > 0 || damage < previous {
            return false;
        }
        let Some(l) = self
            .legions
            .members
            .iter()
            .position(|b| b.belongs(k) && self.hp(b.i) > 0.)
        else {
            return false;
        };
        self.legion_cancel(l);
        self.legions.members[k].s.saved = 1;
        self.health[i].hp = rescue(previous, self.health[i].max, p.heal);
        true
    }
    fn legion_queue(&mut self, source: usize, original: usize) {
        let p = self.legions.members[source].p;
        let anchor = self.legions.members[original].p;
        // Slots are bounded by the host, including requests that will merge on spawn.
        if p.count as usize > self.legions.members.len() {
            self.legions.overflow = true;
            return;
        }
        for h in 0..p.count {
            let angle = std::f64::consts::TAU * f64::from(h) / f64::from(p.count);
            let position = Position {
                x: f64::from(anchor.anchor_x) + 0.5 + angle.cos() * p.offset,
                y: f64::from(anchor.anchor_y) + 1.,
                z: f64::from(anchor.anchor_z) + 0.5 + angle.sin() * p.offset,
            };
            let due = self.legions.clock + u64::from(delay(h, p.spread, p.count));
            self.legions.queued.push(Request {
                due,
                source,
                original,
                position,
                child: None,
            });
        }
    }
    fn legion_spawn(&mut self, q: Request) {
        let origin = &self.legions.members[q.original];
        let basis = &self.legions.members[q.source];
        let mut p = origin.p;
        let j = origin.i;
        let mut stats = self.units[j].stats;
        let source = basis.p;
        let material = if let Some(child) = q.child {
            stats.health = child.hp;
            stats.damage = child.damage;
            child
        } else {
            stats.health = health(self.health[j].max, source.hp_ratio);
            stats.damage = scale(stats.damage, source.power_ratio);
            stats.range = scale(stats.range, source.range_ratio);
            stats.interval = period(f64::from(stats.interval), source.interval_scale);
            stats.priority = priority(stats.priority, f64::from(source.aggro));
            let expiry = if source.lifetime > 0 {
                self.tick + u64::from(source.lifetime) - 1
            } else {
                u64::MAX
            };
            Material {
                original: q.original,
                hp: stats.health,
                damage: stats.damage,
                generation: 1,
                expiry,
                reproduced: false,
            }
        };
        self.legions.members[q.original].s.spawned += 1;
        if p.merge
            && let Some(l) = self.legions.members.iter().position(|v| {
                v.is_clone()
                    && v.p.role == p.role
                    && v.p.player == p.player
                    && self.units[v.i].lane == self.units[j].lane
                    && self.hp(v.i) > 0.
            })
        {
            let m = &mut self.legions.members[l];
            m.snapshot(
                self.tick,
                self.health[m.i].max,
                self.units[m.i].stats.damage,
            );
            let hp = f64::from(self.health[m.i].hp as f32 + stats.health as f32);
            m.materials.push(material);
            self.legion_rebuild(l, hp);
            return;
        }
        let Some(k) = self
            .legions
            .members
            .iter()
            .position(|v| v.p.reserve && self.units[v.i].lane == self.units[j].lane)
        else {
            self.legions.overflow = true;
            return;
        };
        let m = &mut self.legions.members[k];
        let i = m.i;
        p.reserve = false;
        p.chosen = false;
        m.p = p;
        m.source = Some(q.source);
        m.plain = q.child.is_some();
        m.materials.push(material);
        self.units[i].stats = stats;
        self.units[i].damage_type = self.units[j].damage_type;
        self.health[i].max = stats.health;
        self.health[i].hp = stats.health;
        self.brains[i] = Brain {
            legion: Some(k),
            shared: if p.merge || q.child.is_some() {
                None
            } else {
                Some(j)
            },
            team: self.brains[j].team,
            owner: self.brains[j].owner,
            ..Default::default()
        };
        self.relocate(i, q.position);
        if p.merge {
            self.legion_rebuild(k, f64::from(stats.health as f32));
        }
    }
    fn legion_drain(&mut self) {
        if self.legions.queued.is_empty() {
            return;
        }
        self.legions.queued.sort_by_key(|q| q.due);
        let limit = self
            .legions
            .members
            .iter()
            .find(|b| !b.p.reserve)
            .map_or(1, |b| b.p.budget.max(1));
        let mut drained = 0;
        let mut made = 0;
        while let Some(&q) = self.legions.queued.get(drained) {
            if made >= limit || q.due > self.legions.clock {
                break;
            }
            drained += 1;
            let original = &self.legions.members[q.original];
            if original.removed {
                continue;
            }
            if let Some(m) = q.child {
                if m.expiry < self.tick {
                    continue;
                }
            } else if self.hp(original.i) <= 0. || self.legions.members[q.source].removed {
                continue;
            }
            self.legion_spawn(q);
            made += 1;
        }
        self.legions.queued.drain(..drained);
        self.legions.clock += 1;
    }
    pub(super) fn legion_open(&mut self) {
        let n = self.legions.members.len();
        if n == 0 {
            return;
        }
        for k in self.legions.ready..n {
            let m = &mut self.legions.members[k];
            if m.p.reserve {
                self.health[m.i].hp = 0.;
                continue;
            }
            if m.p.start > 0. {
                self.health[m.i].hp = m.p.start;
            }
            m.s.cooldown = m.p.action;
            m.s.regen = m.p.regen_ticks;
            if m.p.role != GLOBAL {
                self.legion_queue(k, k);
            }
        }
        self.legions.ready = n;
        self.legion_drain();
        for k in 0..n {
            let m = &self.legions.members[k];
            if m.is_clone()
                || m.p.reserve
                || m.dead
                || m.removed
                || m.p.role != GLOBAL
                || self.hp(m.i) > 0.
            {
                continue;
            }
            let owner = m.p.player;
            let lane = self.units[m.i].lane;
            self.legions.members[k].dead = true;
            for l in 0..n {
                let t = &self.legions.members[l];
                if l != k
                    && !t.is_clone()
                    && !t.p.reserve
                    && t.p.player == owner
                    && self.units[t.i].lane == lane
                    && self.hp(t.i) > 0.
                {
                    self.legion_queue(k, l);
                }
            }
        }
    }
    fn goat_eligible(&self, g: usize, k: usize) -> bool {
        let a = &self.legions.members[g];
        let b = &self.legions.members[k];
        if !goat(a.p.role)
            || a.is_clone()
            || a.p.reserve
            || a.p.player != b.p.player
            || self.units[a.i].lane != self.units[b.i].lane
            || self.hp(a.i) <= 0.
        {
            return false;
        }
        let target = if b.is_clone() {
            let v = self.positions[b.i];
            [v.x.floor(), (v.y - 1.).floor(), v.z.floor()]
        } else {
            [
                f64::from(b.p.anchor_x),
                f64::from(b.p.anchor_y),
                f64::from(b.p.anchor_z),
            ]
        };
        inside(
            target[0] - f64::from(a.p.anchor_x),
            target[1] - f64::from(a.p.anchor_y),
            target[2] - f64::from(a.p.anchor_z),
            a.p.aura,
        )
    }
    fn legion_goat(&mut self, g: usize) {
        let source = &self.legions.members[g];
        let (i, p) = (source.i, source.p);
        if source.is_clone() || p.duration == 0 {
            return;
        }
        let mut changed = false;
        for k in 0..self.legions.members.len() {
            let t = &self.legions.members[k];
            if t.p.reserve
                || goat(t.p.role)
                || self.hp(t.i) <= 0.
                || !self.goat_eligible(g, k)
                || self.positions[t.i].distance_sq(self.positions[i]) > p.aura * p.aura
            {
                continue;
            }
            let rank = self
                .legions
                .members
                .iter()
                .enumerate()
                .filter(|(l, m)| m.p.order < p.order && self.goat_eligible(*l, k))
                .count();
            if rank >= p.limit.clamp(1, 3) as usize {
                continue;
            }
            let (bonus, guard) = if t.is_clone() {
                (p.clone_bonus, p.clone_guard)
            } else {
                (p.bonus, p.guard)
            };
            let expires = self.tick + u64::from(p.duration);
            let old = &mut self.legions.members[k].aura[rank];
            if (bonus > 0. || guard > 0.)
                && (old.bonus != bonus || old.guard != guard || old.expires < expires)
            {
                *old = Aura {
                    bonus,
                    guard,
                    expires,
                };
                changed = true;
            }
        }
        if changed {
            self.legions.members[g].s.cooldown = self.units[i].stats.interval;
        }
    }
    pub(super) fn tick_legion(&mut self) {
        for k in 0..self.legions.members.len() {
            let m = &self.legions.members[k];
            let (p, i) = (m.p, m.i);
            if p.reserve || self.hp(i) <= 0. {
                continue;
            }
            if m.is_clone() {
                self.legion_expire(k, None);
                if self.hp(i) <= 0. {
                    continue;
                }
                self.health[i].hp = f64::from(self.hp(i) as f32).min(self.health[i].max);
            }
            let m = &mut self.legions.members[k];
            if m.plain {
                continue;
            }
            if p.role == SLIME
                && p.regen_time > 0
                && p.regen > 0.
                && self.health[i].hp < self.health[i].max
            {
                m.s.regen += 1;
                if m.s.regen >= p.regen_time {
                    m.s.regen = 0;
                    self.heal(i, p.regen);
                }
            } else if m.s.cooldown > 0 {
                m.s.cooldown -= 1;
            } else if goat(p.role) && self.brains[i].asleep == 0 {
                self.legion_goat(k);
            }
        }
    }
    fn legion_area(&mut self, i: usize, j: usize, radius: f64, amount: f64, include: bool) {
        if radius <= 0. || amount <= 0. {
            return;
        }
        let mut targets = std::mem::take(&mut self.legions.targets);
        self.grid.query(self.positions[j], radius, &mut targets);
        for &t in &targets {
            if (include || t != j) && self.in_lane(i, t) {
                self.hit_as(i, t, amount, false, self.units[i].damage_type);
            }
        }
        self.legions.targets = targets;
    }
    fn legion_factory(&mut self, k: usize) {
        let m = &mut self.legions.members[k];
        let Some(source) = m.source else { return };
        let (p, i) = (m.p, m.i);
        if !p.merge && p.depth == 0 {
            return;
        }
        m.snapshot(self.tick, self.health[i].max, self.units[i].stats.damage);
        for index in 0..self.legions.members[k].materials.len() {
            let part = self.legions.members[k].materials[index];
            let original = part.original;
            if part.reproduced
                || part.generation >= p.depth
                || !self.legions.members[original].p.chosen
            {
                continue;
            }
            self.legions.members[k].materials[index].reproduced = true;
            let origin = &mut self.legions.members[original];
            if origin.s.additional >= p.extra {
                continue;
            }
            origin.s.additional += 1;
            let child = Material {
                original,
                generation: part.generation + 1,
                hp: scale(part.hp, p.child),
                damage: scale(part.damage, p.child),
                expiry: part.expiry,
                reproduced: false,
            };
            self.legions.queued.push(Request {
                due: self.legions.clock + 1,
                source,
                original,
                position: self.positions[i],
                child: Some(child),
            });
        }
    }
    pub(super) fn legion_strike(&mut self, k: usize, j: usize) {
        let m = &self.legions.members[k];
        let (p, i, plain, clone) = (m.p, m.i, m.plain, m.is_clone());
        let amount = m.power(self.tick, self.attack_amount(i), true);
        let hp = self.hp(j);
        self.resolve_hit(i, j, amount, false, self.units[i].damage_type);
        let hit = self.hp(j) < hp;
        if hit && !clone {
            self.relay_hit(i, j, amount);
        }
        if !plain && splash_role(p.role) {
            self.legion_area(i, j, p.splash_radius, scale(amount, p.splash), false);
        }
        if !plain && parrot(p.role) {
            let s = &mut self.legions.members[k].s;
            s.stacks = stack(s.stacks, p.stack_cap);
            self.brains[i].cooldown = self.legion_interval(k);
        }
        if !hit {
            return;
        }
        if clone {
            self.legion_factory(k);
            self.legions.members[k].s.empowered = 0;
            if p.merge {
                self.legion_area(i, j, p.radius, scale(amount, p.blast), true);
            }
        } else if p.every > 0 {
            let s = &mut self.legions.members[k].s;
            s.attacks += 1;
            if s.attacks >= p.every {
                s.attacks = 0;
                for v in &mut self.legions.members {
                    if v.belongs(k) && self.health[v.i].hp > 0. {
                        v.s.empowered = 1;
                    }
                }
            }
        }
    }
}
