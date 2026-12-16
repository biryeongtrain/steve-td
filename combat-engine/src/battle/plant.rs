use super::{Battle, DamageType, Effect};
use crate::plant::*;
use crate::selection::Shuffle;
use crate::spatial::Position;
use std::collections::HashMap;

#[derive(Default)]
pub(super) struct Garden {
    members: Vec<Member>,
    beds: Vec<Bed>,
    buffs: Vec<Buff>,
    ready: usize,
    clock: Option<u64>,
}
#[derive(Default)]
struct Bed {
    lane: u32,
    owner: u32,
    first: usize,
    tiles: HashMap<(i32, i32), u32>,
    counts: [u32; 5],
}
#[derive(Default, Clone, Copy)]
struct Buff {
    base: f64,
    hp: Effect,
    damage: Effect,
    last: Option<u64>,
    regen: Effect,
    rooted: bool,
    range_loss: Effect,
    knock: (f64, f64),
}
struct Member {
    i: usize,
    bed: usize,
    p: Profile,
    s: State,
    rng: Shuffle,
    roll: Option<(f64, f64)>,
    rearm: u64,
    hits: Vec<usize>,
    step: Option<Position>,
    pulse: u64,
    heal_at: u64,
    charm_at: u64,
    drain_at: u64,
    center: Position,
    field_end: u64,
    charm_end: u64,
    controlled: Option<usize>,
}
impl Garden {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.beds.clear();
        self.buffs.clear();
        self.ready = 0;
        self.clock = None;
    }
    pub(super) fn targetable(&self, k: usize) -> bool {
        !matches!(self.members[k].p.role, TERRAFORM | MINE)
    }
    pub(super) fn excluded(&self, k: usize) -> bool {
        self.members[k].p.role == TERRAFORM
    }
    pub(super) fn rolling(&self, k: usize) -> bool {
        self.members[k].s.dashing != 0
    }
    pub(super) fn range(&self, i: usize, tick: u64, base: f64) -> f64 {
        self.buffs
            .get(i)
            .map_or(base, |b| base * (1. - b.range_loss.get(tick)).max(0.01))
    }
    pub(super) fn power(&self, i: usize, tick: u64, amount: f64) -> f64 {
        self.buffs
            .get(i)
            .map_or(amount, |b| boost(amount, b.damage.get(tick)))
    }
}
impl Battle {
    pub fn plant(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].plant.get_or_insert_with(|| {
            self.garden.members.push(Member {
                i,
                bed: 0,
                p: Profile::default(),
                s: State::default(),
                rng: Shuffle::new(0),
                roll: None,
                rearm: 0,
                hits: Vec::new(),
                step: None,
                pulse: 0,
                heal_at: 0,
                charm_at: 0,
                drain_at: 0,
                center: Position::default(),
                field_end: 0,
                charm_end: 0,
                controlled: None,
            });
            self.garden.members.len() - 1
        });
        &mut self.garden.members[k].p
    }
    fn plant_bed(&mut self, k: usize) -> usize {
        let m = &self.garden.members[k];
        let (lane, owner) = (self.units[m.i].lane, m.p.owner);
        if let Some(n) = self
            .garden
            .beds
            .iter()
            .position(|b| b.lane == lane && b.owner == owner)
        {
            return n;
        }
        self.garden.beds.push(Bed {
            lane,
            owner,
            first: k,
            ..Default::default()
        });
        self.garden.beds.len() - 1
    }
    pub fn plant_tile(&mut self, i: usize, x: i32, z: i32, soil: u32) {
        if let Some(k) = self.brains[i].plant
            && (1..=4).contains(&soil)
        {
            let n = self.plant_bed(k);
            let b = &mut self.garden.beds[n];
            if let std::collections::hash_map::Entry::Vacant(cell) = b.tiles.entry((x, z)) {
                cell.insert(soil);
                b.counts[soil as usize] += 1;
            }
        }
    }
    pub fn plant_time(&mut self, time: u64) {
        self.garden.clock = Some(time)
    }
    pub fn plant_roll(&mut self, i: usize, special: f64, regular: f64) {
        if let Some(k) = self.brains[i].plant {
            self.garden.members[k].roll = Some((special, regular))
        }
    }
    pub fn plant_collision(&mut self, i: usize, pos: Position) {
        if let Some(k) = self.brains[i].plant {
            self.garden.members[k].step = Some(pos)
        }
    }
    pub fn plant_state(&self, i: usize) -> State {
        if self.garden.members.is_empty() {
            return State::default();
        }
        let mut s = State::default();
        if let Some(k) = self.brains[i].plant {
            let m = &self.garden.members[k];
            s = m.s;
            s.controlled = m.controlled.map_or(0, |j| j as u32 + 1);
            s.power = self.flower_power(k);
            s.period = self.units[i].stats.interval;
            s.reach = self.units[i].stats.range;
        }
        if let Some(b) = self.garden.buffs.get(i) {
            s.rooted = b.rooted;
            s.range_loss = b.range_loss.get(self.tick);
            (s.knock_x, s.knock_z) = b.knock;
            s.regen = b.regen.get(self.tick);
            s.hp_share = b.hp.get(self.tick);
            s.damage_share = b.damage.get(self.tick);
            s.speed = self.brains[i].attack_slow.get(self.tick);
            s.weak = self.brains[i].weaken.get(self.tick);
            s.reduction = self.brains[i].vulnerable.get(self.tick);
        }
        s
    }
    fn flower_power(&self, k: usize) -> f64 {
        let m = &self.garden.members[k];
        let amount = self.attack_amount(m.i) + self.garden.power(m.i, self.tick, m.p.flat);
        boost(amount, m.p.tree)
    }
    fn plant_init(&mut self) {
        while self.garden.buffs.len() < self.units.len() {
            self.garden.buffs.push(Buff {
                base: self.health[self.garden.buffs.len()].max,
                ..Default::default()
            });
        }
        for k in self.garden.ready..self.garden.members.len() {
            let bed = self.plant_bed(k);
            let m = &mut self.garden.members[k];
            m.bed = bed;
            let (i, p) = (m.i, m.p);
            m.rng = Shuffle::new((u64::from(p.seed_hi as u32) << 32) | u64::from(p.seed_lo as u32));
            m.s.bloom = p.bloom(&self.garden.beds[bed].counts);
            m.s.growth = p.growth();
            m.s.cooldown = p.cooldown;
            self.health[i].hp = p.start.min(self.health[i].max);
            let stats = &mut self.units[i].stats;
            stats.range = p.reach(stats.range);
            stats.interval = p.period(stats.interval);
            if p.role != PANDA {
                stats.speed = 0.;
            }
            if matches!(p.role, MINE | TERRAFORM) {
                stats.range = 0.;
            }
        }
        self.garden.ready = self.garden.members.len();
    }
    pub(super) fn tick_plants(&mut self) {
        if self.garden.members.is_empty() {
            return;
        }
        self.plant_init();
        let now = self.garden.clock.take().unwrap_or(self.tick - 1);
        for i in 0..self.units.len() {
            let b = &mut self.garden.buffs[i];
            b.knock = (0., 0.);
            if b.hp.get(self.tick) == 0. && b.hp.get(self.tick - 1) > 0. {
                self.health[i].max = b.base;
                self.health[i].hp = self.health[i].hp.min(b.base);
            }
            let amount = b.regen.get(self.tick) / 20.;
            if amount > 0. {
                self.heal(i, amount)
            }
        }
        for k in 0..self.garden.members.len() {
            let m = &mut self.garden.members[k];
            let (i, p) = (m.i, m.p);
            if self.health[i].hp <= 0. {
                m.s.dashing = 0;
                if let Some(t) = m.controlled.take() {
                    self.brains[t].dominated = false;
                }
                continue;
            }
            if self.dreams.active() && self.dream_state(i).sleep > 0 {
                continue;
            }
            let m = &mut self.garden.members[k];
            if m.s.cooldown > 0 {
                m.s.cooldown -= 1;
                continue;
            }
            match p.role {
                MINE => self.mine_tick(k, now),
                PANDA => self.panda_tick(k),
                GARDENER => self.gardener_tick(k, now),
                FLOWER => {
                    m.s.cooldown = p.window.max(1);
                    if p.meadow() {
                        self.meadow_tick(k, now)
                    } else if p.desert() && p.fatigue > 0. {
                        let bed = self.garden.members[k].bed;
                        for j in self.plant_area(i, self.positions[i], p.aura, false) {
                            if self.soil_at(bed, j) == DESERT {
                                self.brains[j].attack_slow.apply(
                                    self.tick,
                                    p.fatigue * p.power,
                                    p.aura_time,
                                );
                            }
                        }
                    }
                }
                _ => {}
            }
        }
        for bed in 0..self.garden.beds.len() {
            self.environment_tick(bed, now)
        }
    }
    fn soil_at(&self, bed: usize, i: usize) -> u32 {
        let at = self.positions[i];
        self.garden.beds[bed]
            .tiles
            .get(&(at.x.floor() as i32, at.z.floor() as i32))
            .copied()
            .unwrap_or_default()
    }
    fn plant_area(&self, i: usize, center: Position, radius: f64, visible: bool) -> Vec<usize> {
        self.units
            .iter()
            .enumerate()
            .filter(|(j, _)| {
                self.in_lane(i, *j)
                    && self.positions[*j].distance_sq(center) <= square(radius)
                    && (!visible || (!self.brains[*j].hidden && !self.brains[*j].dominated))
            })
            .map(|(j, _)| j)
            .collect()
    }
    fn plant_ally(&self, i: usize, j: usize) -> bool {
        !self.units[j].monster
            && self.units[i].lane == self.units[j].lane
            && self.allies(i, j)
            && self.hp(j) > 0.
    }
    fn meadow_tick(&mut self, k: usize, now: u64) {
        let m = &self.garden.members[k];
        let (i, p) = (m.i, m.p);
        let radius = p.heal_radius * p.power;
        if radius <= 0. || p.heal <= 0. {
            return;
        }
        for j in 0..self.units.len() {
            if i == j
                || !self.plant_ally(i, j)
                || self.positions[i].distance_sq(self.positions[j]) > square(radius)
            {
                continue;
            }
            let reduced = self.garden.buffs[j]
                .last
                .is_some_and(|last| now < last + u64::from(p.window.max(1)));
            let amount = self.health[j].max * (p.heal * p.power);
            let before = self.hp(j);
            self.heal(
                j,
                if reduced {
                    overlap(amount, p.overlap)
                } else {
                    amount
                },
            );
            if self.hp(j) > before {
                if !reduced {
                    self.garden.buffs[j].last = Some(now);
                }
                self.garden.members[k].s.healed += self.hp(j) - before;
            }
        }
    }
    fn environment_tick(&mut self, bed: usize, now: u64) {
        let b = &self.garden.beds[bed];
        if b.tiles.is_empty() {
            return;
        }
        let lane = b.lane;
        let p = self.garden.members[b.first].p;
        let period = p.environment.max(1);
        let pulse = now.is_multiple_of(period.into());
        if !pulse && p.root_time == 0 {
            return;
        }
        let mut desert = None;
        let mut hp = 0.;
        let mut damage = 0.;
        for (k, m) in self.garden.members.iter().enumerate() {
            if m.bed != bed || self.hp(m.i) <= 0. {
                continue;
            }
            if m.p.role == TERRAFORM && m.p.soil == DESERT && desert.is_none() {
                desert = Some(k);
            }
            hp += m.p.hp_growth() * m.p.hp_share;
            damage += m.s.growth * m.p.damage_share;
        }
        let hp = field(1., hp, p.hp_share_cap);
        let damage = field(1., damage, p.damage_share_cap);
        let fire = field(b.counts[DESERT as usize].into(), p.burn_rate, p.burn_cap);
        let frail = field(
            b.counts[MYCELIUM as usize].into(),
            p.frail_rate,
            p.frail_cap,
        );
        let min_duration = period.saturating_mul(2);
        for j in 0..self.units.len() {
            if self.units[j].lane != lane || self.hp(j) <= 0. {
                continue;
            }
            if !self.units[j].monster {
                if pulse {
                    let b = &mut self.garden.buffs[j];
                    b.damage
                        .apply(self.tick, damage, p.podzol_window.max(min_duration));
                    if hp > 0. {
                        b.hp.apply(self.tick, hp, p.meadow_window.max(min_duration));
                        // Minecraft updates the underlying max-health attribute before builder growth.
                        let max = self.brains[j]
                            .plant
                            .map(|k| self.garden.members[k].p)
                            .filter(|p| p.effect_base > 0. && p.health(p.effect_base) == b.base)
                            .map_or_else(
                                || boost(b.base, b.hp.get(self.tick)),
                                |p| p.health(boost(p.effect_base, b.hp.get(self.tick))),
                            );
                        let h = &mut self.health[j];
                        h.hp = (h.hp + (max - h.max).max(0.)).min(max);
                        h.max = max;
                    }
                }
                continue;
            }
            let duration = p.slow_time.max(min_duration);
            if pulse {
                self.brains[j].vulnerable.apply(self.tick, frail, duration);
                if let Some(k) = desert
                    && fire > 0.
                {
                    self.plant_hit(
                        k,
                        j,
                        burn(self.health[j].max, fire, period.into()),
                        DamageType::Magic,
                    );
                }
            }
            let soil = self.soil_at(bed, j);
            if soil == 0 {
                continue;
            }
            if p.root_time > 0 && !self.garden.buffs[j].rooted {
                self.garden.buffs[j].rooted = true;
                self.stun(j, p.root_time);
            }
            if pulse {
                if soil == MYCELIUM {
                    self.brains[j].weaken.apply(self.tick, p.weak, duration);
                    self.brains[j].slow.apply(self.tick, p.slow, duration);
                } else if soil == DESERT {
                    self.brains[j].attack_slow.apply(
                        self.tick,
                        p.desert_speed,
                        p.desert_time.max(min_duration),
                    );
                }
            }
        }
    }
    fn plant_hit(&mut self, k: usize, j: usize, amount: f64, kind: DamageType) -> f64 {
        let i = self.garden.members[k].i;
        let hp = self.hp(j);
        self.resolve_hit(i, j, amount, false, kind);
        let loss = (hp - self.hp(j)).max(0.);
        if loss > 0. {
            let m = &mut self.garden.members[k];
            m.s.hits += 1;
            m.s.damage += loss;
        }
        loss
    }
    fn mine_tick(&mut self, k: usize, now: u64) {
        let m = &mut self.garden.members[k];
        let (i, p) = (m.i, m.p);
        m.s.cooldown = p.check.max(1);
        if m.s.explosions >= p.limit || now < m.rearm {
            return;
        }
        let center = self.positions[i];
        if !m.s.fuse {
            if p.trigger <= 0. {
                return;
            }
            if self.units.iter().enumerate().any(|(j, _)| {
                self.in_lane(i, j)
                    && square(self.positions[j].x - center.x)
                        + square(self.positions[j].z - center.z)
                        <= square(p.trigger)
            }) {
                let m = &mut self.garden.members[k];
                m.s.fuse = true;
                m.s.cooldown = p.delay.max(1);
            }
            return;
        }
        if m.s.explosions == 0 {
            m.s.first = blast(
                self.units[i].stats.damage,
                p.tree,
                p.blast_rate,
                self.health[i].hp,
                p.blast_hp,
                m.s.bloom,
            );
        }
        let damage = if m.s.explosions == 0 {
            m.s.first
        } else {
            m.s.first * p.repeat
        };
        m.s.explosions += 1;
        m.s.fuse = false;
        m.rearm = now + u64::from(p.rearm);
        for j in self.plant_area(i, center, p.blast.max(1.), false) {
            self.plant_hit(k, j, damage, DamageType::Magic);
            self.brains[j]
                .slow
                .apply(self.tick, p.blast_slow, p.disable);
            self.brains[j].weaken.apply(self.tick, 1., p.disable);
            self.brains[j].attack_slow.apply(self.tick, 1., p.disable);
        }
    }
    fn plant_direction(a: Position, b: Position) -> (f64, f64) {
        let (x, z) = (b.x - a.x, b.z - a.z);
        let len = square(x) + square(z);
        if len < 1e-6 {
            (0., 1.)
        } else {
            let d = len.sqrt();
            (x / d, z / d)
        }
    }
    fn panda_tick(&mut self, k: usize) {
        let m = &self.garden.members[k];
        let (i, p) = (m.i, m.p);
        let at = self.positions[i];
        if m.s.dashing == 0 {
            if p.distance <= 0. || p.hit_radius <= 0. {
                return;
            }
            let Some(t) = self
                .plant_area(i, at, p.distance, false)
                .into_iter()
                .min_by(|&a, &b| {
                    at.distance_sq(self.positions[a])
                        .total_cmp(&at.distance_sq(self.positions[b]))
                })
            else {
                return;
            };
            let m = &mut self.garden.members[k];
            (m.s.dx, m.s.dz) = Self::plant_direction(at, self.positions[t]);
            m.s.dashing = p.dash_ticks.max(1);
            m.hits.clear();
        }
        let m = &mut self.garden.members[k];
        let step = step(p.distance, p.dash_ticks.into());
        let here = m.step.take().unwrap_or(Position {
            x: at.x + m.s.dx * step,
            y: at.y,
            z: at.z + m.s.dz * step,
        });
        self.positions[i] = here;
        self.grid.relocate(i, here);
        let damage = self.health[i].max * p.dash_rate;
        for j in self.plant_area(i, here, p.hit_radius, false) {
            let m = &mut self.garden.members[k];
            if m.hits.contains(&j) {
                continue;
            }
            m.hits.push(j);
            m.s.dash_hits += 1;
            self.plant_hit(k, j, damage, DamageType::Physical);
            if self.hp(j) > 0. {
                let (x, z) = Self::plant_direction(here, self.positions[j]);
                self.garden.buffs[j].knock = (x * p.push, z * p.push);
                self.garden.buffs[j]
                    .range_loss
                    .apply(self.tick, p.dash_range, p.dash_time);
                self.brains[j]
                    .attack_slow
                    .apply(self.tick, p.dash_speed, p.dash_time);
                self.brains[j].target = None;
            }
        }
        let m = &mut self.garden.members[k];
        m.s.dashing -= 1;
        if m.s.dashing == 0 {
            m.s.cooldown = p.dash_delay.max(1);
            m.s.dx = 0.;
            m.s.dz = 0.;
            m.hits.clear();
        }
    }
    fn gardener_tick(&mut self, k: usize, now: u64) {
        let m = &mut self.garden.members[k];
        m.s.cooldown = 2;
        let (i, p) = (m.i, m.p);
        let at = self.positions[i];
        if now >= m.pulse {
            m.pulse = now + 20;
            self.plant_field(k, now);
            self.plant_charm(k, now);
        }
        if now >= self.garden.members[k].heal_at {
            let mut best = 0.999;
            let mut chosen = None;
            for j in 0..self.units.len() {
                if self.plant_ally(i, j)
                    && at.distance_sq(self.positions[j]) <= square(p.skill_range)
                {
                    let ratio = self.hp(j) / self.health[j].max.max(1.);
                    if ratio < best {
                        best = ratio;
                        chosen = Some(j);
                    }
                }
            }
            if let Some(j) = chosen {
                let m = &mut self.garden.members[k];
                m.center = self.positions[j];
                m.field_end = now + u64::from(p.field_time.max(20));
                m.heal_at = now + u64::from(p.field_delay.max(40));
                self.plant_field(k, now);
            }
        }
        let m = &self.garden.members[k];
        if now >= m.charm_at && (m.controlled.is_none() || now >= m.charm_end) {
            let mut best = 0.;
            let mut chosen = None;
            for j in self.plant_area(i, at, p.skill_range, true) {
                if self.hp(j) > best {
                    chosen = Some(j);
                    best = self.hp(j);
                }
            }
            if let Some(j) = chosen {
                let m = &mut self.garden.members[k];
                m.controlled = Some(j);
                m.charm_end = now + u64::from(p.charm_time.max(20));
                m.charm_at = now + u64::from(p.charm_delay.max(40));
                self.brains[j].dominated = true;
                self.brains[j].target = None;
                self.stun(j, p.charm_time.max(20));
            }
        }
        if now < self.garden.members[k].drain_at {
            return;
        }
        let victims = self.plant_area(i, at, p.drain_radius, true);
        if victims.is_empty() {
            return;
        }
        let mut total = 0.;
        for j in victims {
            let amount = self.plant_skill(k, p.drain);
            total += self.plant_hit(k, j, amount, DamageType::Magic);
        }
        let hurt: Vec<_> = (0..self.units.len())
            .filter(|&j| {
                self.plant_ally(i, j)
                    && self.hp(j) < self.health[j].max
                    && self.positions[j].distance_sq(at) <= square(p.skill_range)
            })
            .collect();
        let each = pool(total, p.drain_heal, hurt.len() as f64);
        for j in hurt {
            let before = self.hp(j);
            self.heal(j, each);
            self.garden.members[k].s.healed += self.hp(j) - before;
        }
        self.garden.members[k].drain_at = now + u64::from(p.drain_delay.max(40));
        self.garden.members[k].s.drain_casts += 1;
    }
    fn plant_skill(&self, k: usize, ratio: f64) -> f64 {
        let s = &self.garden.members[k].s;
        outgoing(self.flower_power(k) * ratio, s.bloom, s.growth, 1.)
    }
    fn plant_field(&mut self, k: usize, now: u64) {
        let m = &self.garden.members[k];
        let (p, at, i) = (m.p, m.center, m.i);
        let remaining = m.field_end.saturating_sub(now);
        self.garden.members[k].s.field = remaining as f64;
        if remaining > 0 {
            for j in 0..self.units.len() {
                if self.plant_ally(i, j) && self.positions[j].distance_sq(at) <= square(p.field) {
                    self.garden.buffs[j]
                        .regen
                        .apply(self.tick, self.health[j].max * p.regen, 40);
                }
            }
        }
    }
    fn plant_charm(&mut self, k: usize, now: u64) {
        let m = &self.garden.members[k];
        let (p, i) = (m.p, m.i);
        let Some(t) = m.controlled else { return };
        if now >= m.charm_end || self.hp(t) <= 0. {
            self.garden.members[k].controlled = None;
            self.brains[t].dominated = false;
            if self.brains[i].final_defense {
                self.health[t].hp = 0.;
            }
            return;
        }
        let from = self.positions[i];
        if from.distance_sq(self.positions[t])
            > if self.brains[i].final_defense {
                16.
            } else {
                144.
            }
        {
            self.positions[t] = Position {
                x: from.x + 1.5,
                ..from
            };
            self.grid.relocate(t, self.positions[t]);
        }
        for j in self.plant_area(i, self.positions[t], p.charm_radius, true) {
            self.plant_hit(k, j, self.plant_skill(k, p.charm), DamageType::Magic);
        }
    }
    pub(super) fn plant_thorns(&mut self, k: usize, j: usize, loss: f64) {
        let m = &self.garden.members[k];
        if m.p.desert() && self.units[j].monster {
            let raw = thorn(loss, m.p.thorn * m.p.power, self.units[m.i].stats.damage);
            self.plant_hit(
                k,
                j,
                outgoing(raw, m.s.bloom, m.s.growth, 1.),
                DamageType::Magic,
            );
        }
    }
    pub(super) fn plant_strike(&mut self, k: usize, j: usize) {
        let m = &mut self.garden.members[k];
        let (i, p) = (m.i, m.p);
        if matches!(p.role, MINE | TERRAFORM) {
            return;
        }
        let rolls = m.roll.take();
        let special = p.special > 0. && rolls.map_or_else(|| m.rng.double(), |v| v.0) < p.special;
        let rate = if special {
            p.super_rate.max(1.)
        } else if p.crit > 0. {
            crit(
                rolls.map_or_else(|| m.rng.double(), |v| v.1),
                p.crit,
                p.multiplier,
            )
        } else {
            1.
        };
        m.s.attacks += 1;
        if rate > 1. {
            m.s.critical += 1;
        }
        let damage = self.plant_skill(k, rate);
        let kind = if p.magic {
            DamageType::Magic
        } else {
            DamageType::Physical
        };
        if self.plant_hit(k, j, damage, kind) > 0. {
            self.relay_hit(i, j, damage);
        }
        if damage <= 0. {
            return;
        }
        let from = self.positions[i];
        let at = self.positions[j];
        if p.splash_radius > 0. {
            if self.hp(j) > 0. {
                self.brains[j].slow.apply(self.tick, p.snare, p.snare_time);
            }
            for t in self.plant_area(i, at, p.splash_radius, false) {
                if t == j || !inside(from, at, self.positions[t], p.cone) {
                    continue;
                }
                let amount = damage * p.splash + lost(self.health[t].max - self.hp(t), p.missing);
                self.plant_hit(k, t, amount, DamageType::Magic);
                if self.hp(t) > 0. {
                    self.brains[t].slow.apply(self.tick, p.snare, p.snare_time);
                }
                self.garden.members[k].s.secondary += 1;
            }
        }
        if p.nova_radius > 0. && p.nova > 0. {
            for t in self.plant_area(i, from, p.nova_radius, false) {
                if t != j {
                    self.plant_hit(k, t, damage * p.nova, DamageType::Magic);
                    self.garden.members[k].s.secondary += 1;
                }
            }
        }
        if p.role == GARDENER && p.line > 0. {
            let (x, z) = Self::plant_direction(from, at);
            let len = (square(at.x - from.x) + square(at.z - from.z))
                .sqrt()
                .max(self.range(i));
            let width = p.width / 2. + 0.4;
            let end = Position {
                x: from.x + x * len,
                z: from.z + z * len,
                ..from
            };
            let center = Position {
                x: from.x + (end.x - from.x) * 0.5,
                z: from.z + (end.z - from.z) * 0.5,
                ..from
            };
            for t in self.plant_area(i, center, len / 2. + width, true) {
                let pos = self.positions[t];
                if t != j
                    && crate::demon::segment(pos.x, pos.z, from.x, from.z, end.x, end.z) <= width
                {
                    self.plant_hit(k, t, damage * p.line, DamageType::Magic);
                    self.garden.members[k].s.secondary += 1;
                }
            }
        }
    }
}

fn inside(from: Position, to: Position, other: Position, degrees: f64) -> bool {
    if degrees <= 0. || degrees >= 360. {
        return true;
    }
    let (x, z) = (to.x - from.x, to.z - from.z);
    let (a, b) = (other.x - to.x, other.z - to.z);
    let u = square(x) + square(z);
    let v = square(a) + square(b);
    if u < 1e-6 || v < 1e-6 {
        return true;
    }
    (x / u.sqrt()) * (a / v.sqrt()) + (z / u.sqrt()) * (b / v.sqrt())
        >= (degrees / 2.).to_radians().cos()
}
