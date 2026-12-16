//! Frost devices execute in installed order, followed by manual full operation and ice patches.
use super::Battle;
use crate::frost::{self, Profile, Role};
use crate::rules::DamageType;
use crate::spatial::Position;
use crate::undead::Effect;

#[derive(Default, Clone, Copy)]
struct Station {
    actor: usize,
    profile: Profile,
    group: usize,
    count: usize,
    stacks: u32,
    delay: u32,
}
#[derive(Default)]
struct Group {
    owner: u32,
    lane: u32,
    counts: [usize; 4],
    activations: [u32; 3],
    last: [u64; 3],
    ready: bool,
    requested: bool,
    automatic: bool,
    used: bool,
    until: u64,
    pulse: u64,
    propagate: u64,
    period: u32,
    emitters: Vec<(usize, usize)>,
}
impl Group {
    fn total(&self) -> u32 {
        self.activations.iter().sum()
    }
}
#[derive(Default, Clone, Copy)]
struct Cold {
    chill: f64,
    source: Option<usize>,
    damage: f64,
    speed: f64,
    defense: Effect,
    next_thaw: u64,
    next_stun: u64,
}
#[derive(Clone, Copy)]
struct Patch {
    slot: usize,
    point: Position,
    until: u64,
}
#[derive(Default)]
pub(super) struct Storage {
    stations: Vec<Station>,
    groups: Vec<Group>,
    units: Vec<Cold>,
    ice: Vec<Patch>,
    dirty: bool,
}

impl Storage {
    pub(super) fn clear(&mut self) {
        self.stations.clear();
        self.groups.clear();
        self.units.clear();
        self.ice.clear();
        self.dirty = false;
    }
    pub(super) fn active(&self) -> bool {
        !self.stations.is_empty()
    }
}

impl Battle {
    pub fn frost(&mut self, i: usize) -> &mut Profile {
        let slot = *self.brains[i].frost.get_or_insert_with(|| {
            self.cold.stations.push(Station {
                actor: i,
                ..Default::default()
            });
            self.cold.stations.len() - 1
        });
        self.cold.dirty = true;
        &mut self.cold.stations[slot].profile
    }

    pub fn full_operation(&mut self, i: usize, auto: bool) {
        self.brains[i].activate_frost = if auto { 2 } else { 1 };
    }

    fn frost_board(&mut self) {
        for g in &mut self.cold.groups {
            g.counts = [0; 4];
        }
        for s in &mut self.cold.stations {
            let p = s.profile;
            let i = s.actor;
            let lane = self.units[i].lane;
            self.brains[i].owner = p.owner;
            self.brains[i].device = p.role.device();
            self.brains[i].vanguard = matches!(p.role, Role::Dongtae | Role::Vanguard);
            let group = self
                .cold
                .groups
                .iter()
                .position(|g| g.owner == p.owner && g.lane == lane)
                .unwrap_or_else(|| {
                    self.cold.groups.push(Group {
                        owner: p.owner,
                        lane,
                        propagate: self.tick - 1 + u64::from(p.age_period),
                        period: p.age_period,
                        ..Default::default()
                    });
                    self.cold.groups.len() - 1
                });
            s.group = group;
            if let Some(kind) = p.role.family() {
                self.cold.groups[group].counts[kind] += 1;
            }
        }
        for s in &mut self.cold.stations {
            let counts = self.cold.groups[s.group].counts;
            s.count = s.profile.role.family().map_or(0, |idx| counts[idx]);
            s.stacks = s.profile.eruption(counts);
        }
        self.cold.dirty = false;
    }

    fn frost_group(&self, i: usize) -> Option<&Group> {
        self.brains[i]
            .frost
            .and_then(|k| self.cold.groups.get(self.cold.stations[k].group))
    }
    pub fn chill(&self, i: usize) -> f64 {
        self.cold.units.get(i).map_or(0.0, |v| v.chill)
    }
    pub fn refrigerated(&self, i: usize) -> bool {
        self.cold.units.get(i).is_some_and(|v| v.source.is_some())
    }
    pub fn frost_timer(&self, i: usize) -> u32 {
        self.brains[i]
            .frost
            .map_or(0, |k| self.cold.stations[k].delay)
    }
    pub fn frost_activations(&self, i: usize) -> u32 {
        self.frost_group(i).map_or(0, Group::total)
    }
    pub fn frost_ready(&self, i: usize) -> bool {
        self.frost_group(i).is_some_and(|g| g.ready)
    }
    pub fn frost_active(&self, i: usize) -> bool {
        self.frost_group(i).is_some_and(|g| self.tick < g.until)
    }
    pub fn frost_armor(&self, i: usize) -> f64 {
        self.cold
            .units
            .get(i)
            .map_or(0.0, |u| u.defense.get(self.tick))
    }
    pub fn frost_weakness(&self, i: usize) -> f64 {
        self.cold.units.get(i).map_or(0.0, |u| u.damage)
    }
    pub fn frost_fatigue(&self, i: usize) -> f64 {
        self.cold.units.get(i).map_or(0.0, |u| u.speed)
    }

    fn has_devices(&self, group: usize) -> bool {
        let mut emission = false;
        let mut eruption = false;
        for s in &self.cold.stations {
            if s.group != group || self.hp(s.actor) <= 0.0 {
                continue;
            }
            match s.profile.role {
                Role::Emission => emission = true,
                Role::Eruption | Role::ExpandedEruption
                    if self.chill(s.actor) + 1e-9 >= s.profile.charge =>
                {
                    eruption = true
                }
                _ => {}
            }
        }
        emission && eruption
    }

    fn count_frost(&mut self, s: Station, kind: Option<usize>) {
        let group = &mut self.cold.groups[s.group];
        if let Some(k) = kind {
            if !frost::activation(
                true,
                group.last[k] == self.tick,
                group.activations[k] as i32,
                s.profile.family_cap as i32,
            ) {
                return;
            }
            group.last[k] = self.tick;
            group.activations[k] += 1;
        }
        if !group.ready
            && !group.used
            && group.total() >= s.profile.need
            && self.has_devices(s.group)
        {
            self.cold.groups[s.group].ready = true;
        }
    }

    fn award_chill(&mut self, slot: usize, j: usize, amount: f64) {
        if self.hp(j) <= 0.0 || self.refrigerated(j) {
            return;
        }
        let s = self.cold.stations[slot];
        let p = s.profile;
        let target = &mut self.cold.units[j];
        target.chill = frost::add(target.chill, amount, p.threshold.max(1e-6));
        if target.chill < p.threshold.max(1e-6) {
            return;
        }
        target.source = Some(slot);
        target.damage = p.refrigerant_damage;
        target.speed = p.refrigerant_speed;
        if p.age_period > 0 {
            self.cold.groups[s.group].emitters.push((slot, j));
            if self.tick >= target.next_stun {
                target.next_stun = self.tick + u64::from(p.stun_cooldown);
                self.brains[j].stun = self.brains[j].stun.max(p.stun);
            }
        }
    }

    fn frost_targets(
        &self,
        s: Station,
        center: Position,
        radius: f64,
        skip: Option<usize>,
        cap: usize,
    ) -> Vec<usize> {
        let mut list = Vec::new();
        self.grid.query(center, radius, &mut list);
        list.retain(|&j| Some(j) != skip && self.in_lane(s.actor, j));
        if cap != usize::MAX {
            list.sort_by(|&a, &b| {
                center
                    .distance_sq(self.positions[a])
                    .total_cmp(&center.distance_sq(self.positions[b]))
            });
            list.truncate(cap);
        }
        list
    }

    fn defrost(&mut self, slot: usize, j: usize) {
        if self.hp(j) <= 0.0 || !self.refrigerated(j) {
            return;
        }
        let s = self.cold.stations[slot];
        let p = s.profile;
        let old = &mut self.cold.units[j];
        let source = old.source.take().expect("refrigerated");
        old.damage = 0.0;
        old.speed = 0.0;
        old.chill = 0.0;
        let group = self.cold.stations[source].group;
        self.cold.groups[group]
            .emitters
            .retain(|&(_, victim)| victim != j);
        let damage = frost::thaw(self.health[j].max, p.thaw);
        if damage <= 0.0 {
            return;
        }
        self.hit_as(s.actor, j, damage, false, DamageType::True);
        if p.thaw_targets > 0 && self.tick >= self.cold.units[j].next_thaw {
            self.cold.units[j].next_thaw = self.tick + u64::from(p.thaw_cooldown);
            let damage = self.frost_damage(slot, None, self.attack_amount(s.actor) * p.thaw_ratio);
            for k in self.frost_targets(s, self.positions[j], p.thaw_radius, None, p.thaw_targets) {
                self.hit_as(s.actor, k, damage, false, DamageType::Magic);
            }
        }
    }

    pub(super) fn frost_damage(&self, slot: usize, j: Option<usize>, base: f64) -> f64 {
        let s = self.cold.stations[slot];
        let p = s.profile;
        if self.frost_active(s.actor) {
            return p.fixed;
        }
        if p.role != Role::Dumpling {
            return base;
        }
        let flat = if s.count >= p.counts[0] { p.flat } else { 0.0 };
        let bonus = if s.count >= p.counts[2] && j.is_some_and(|k| self.brains[k].sent) {
            p.income_bonus
        } else {
            0.0
        };
        frost::food(base, flat, bonus)
    }

    pub(super) fn cold_hit(&self, j: usize, original: f64, incoming: f64) -> f64 {
        let defense = self.frost_armor(j);
        let amount = if defense > 0.0 {
            f64::from(incoming as f32) * (1.0 - defense)
        } else {
            incoming
        };
        let Some(k) = self.brains[j].frost else {
            return amount;
        };
        let s = self.cold.stations[k];
        if self.frost_active(j) {
            return frost::incoming(f64::from(original as f32), s.profile.defense);
        }
        if matches!(s.profile.role, Role::Vanguard | Role::Dongtae) {
            return amount * (1.0 - s.profile.armor(s.count));
        }
        amount
    }

    pub(super) fn frost_select(&self, i: usize, list: &[usize], normal: bool) -> Option<usize> {
        let s = self.cold.stations[self.brains[i].frost?];
        let invasion = s.profile.role == Role::Dumpling && s.count >= s.profile.counts[2];
        let thaw = matches!(s.profile.role, Role::Breaker | Role::Heater);
        if !normal && !invasion && !thaw {
            return None;
        }
        let mut best = None;
        for &j in list {
            if !normal && !(invasion && self.brains[j].sent || thaw && self.refrigerated(j)) {
                continue;
            }
            let better = |old: usize| {
                let mut order = std::cmp::Ordering::Equal;
                if invasion && !normal {
                    order = self.health[j].max.total_cmp(&self.health[old].max);
                }
                order
                    .then_with(|| {
                        self.units[j]
                            .stats
                            .priority
                            .total_cmp(&self.units[old].stats.priority)
                    })
                    .then_with(|| {
                        self.positions[i]
                            .distance_sq(self.positions[old])
                            .total_cmp(&self.positions[i].distance_sq(self.positions[j]))
                    })
                    .is_gt()
            };
            if best.is_none_or(better) {
                best = Some(j);
            }
        }
        best
    }

    fn immediate_frost(&mut self, slot: usize, count: u32) {
        let i = self.cold.stations[slot].actor;
        for _ in 0..count {
            let mut list = Vec::new();
            self.grid.query(self.positions[i], self.range(i), &mut list);
            list.retain(|&j| self.valid(i, j));
            let Some(j) = self
                .frost_select(i, &list, false)
                .or_else(|| self.frost_select(i, &list, true))
            else {
                break;
            };
            self.brains[i].target = Some(j);
            let amount = self.frost_damage(slot, Some(j), self.attack_amount(i));
            let hp = self.hp(j);
            self.hit(i, j, amount, true);
            self.splash_frost(slot, j, amount, self.hp(j) < hp, true);
        }
    }

    pub(super) fn splash_frost(
        &mut self,
        slot: usize,
        j: usize,
        amount: f64,
        dealt: bool,
        extra: bool,
    ) {
        let s = self.cold.stations[slot];
        let p = s.profile;
        if amount <= 0.0 || !matches!(p.role, Role::Dumpling | Role::Breaker | Role::Heater) {
            return;
        }
        let breaker = p.role != Role::Dumpling;
        let mut radius = p.radius;
        if !breaker && s.count >= p.counts[1] {
            radius += p.area_bonus;
        }
        if radius > 0.0 {
            for k in self.frost_targets(s, self.positions[j], radius, Some(j), usize::MAX) {
                let before = self.hp(k);
                self.hit(s.actor, k, amount, false);
                if breaker && self.hp(k) < before {
                    self.defrost(slot, k);
                }
            }
        }
        if breaker && dealt {
            self.defrost(slot, j);
            if !extra && p.role == Role::Heater {
                self.immediate_frost(slot, 1);
            }
        }
    }

    fn frost_heal(&mut self, s: Station, multiplier: f64) {
        let p = s.profile;
        let amount = p.heal * multiplier;
        if p.heal_radius <= 0.0 || amount <= 0.0 {
            return;
        }
        let mut list = Vec::new();
        self.grid
            .query(self.positions[s.actor], p.heal_radius, &mut list);
        for i in list {
            if self.units[i].monster
                || self.units[i].lane != self.units[s.actor].lane
                || self.hp(i) <= 0.0
                || self.hp(i) >= self.health[i].max
            {
                continue;
            }
            self.heal(i, amount);
            self.cold.units[i]
                .defense
                .apply(self.tick, p.armor(s.count), p.heal_duration);
        }
    }

    fn cool_ally(&mut self, slot: usize, amount: f64) {
        let s = self.cold.stations[slot];
        let p = s.profile;
        let i = s.actor;
        let old = self.cold.units[i].chill;
        if matches!(p.role, Role::Eruption | Role::ExpandedEruption) {
            self.cold.units[i].chill = frost::add(old, amount, p.charge);
            self.count_frost(s, None);
            return;
        }
        let kind = match p.role {
            Role::Dongtae => 0,
            Role::Dumpling => 1,
            Role::Icebox => {
                self.cold.stations[slot].delay = s.delay.saturating_sub(p.advance);
                2
            }
            _ => return,
        };
        let next = frost::add(old, amount, p.threshold);
        self.cold.units[i].chill = next;
        if next + 1e-9 < p.threshold {
            return;
        }
        self.cold.units[i].chill = 0.0;
        match p.role {
            Role::Dongtae => {
                self.cold.units[i]
                    .defense
                    .apply(self.tick, p.fully_frozen, p.freeze_duration);
                for j in self.frost_targets(s, self.positions[i], p.freeze_radius, None, usize::MAX)
                {
                    self.award_chill(slot, j, p.chill);
                }
            }
            Role::Dumpling => self.immediate_frost(slot, p.extras),
            Role::Icebox => self.frost_heal(s, p.heal_boost),
            _ => unreachable!(),
        }
        self.count_frost(s, Some(kind));
    }

    fn emit(&mut self, slot: usize) -> bool {
        let s = self.cold.stations[slot];
        let p = s.profile;
        let origin = self.positions[s.actor];
        let [x, z] = p.direction;
        let len = (x * x + z * z).sqrt();
        if len <= 0.001 {
            return false;
        }
        let mut list = Vec::new();
        self.grid
            .query(origin, p.range.hypot(p.width * 0.5) + 0.25, &mut list);
        list.retain(|&j| {
            let at = self.positions[j];
            self.hp(j) > 0.0
                && frost::inside(
                    at.x - origin.x,
                    at.z - origin.z,
                    x / len,
                    z / len,
                    p.range,
                    p.width,
                )
        });
        let damage = self.frost_damage(slot, None, self.units[s.actor].stats.damage);
        for &j in &list {
            if self.in_lane(s.actor, j) {
                self.hit_as(s.actor, j, damage, false, DamageType::Physical);
                self.award_chill(slot, j, p.emission);
            }
        }
        for &j in &list {
            if !self.units[j].monster
                && self.units[s.actor].lane == self.units[j].lane
                && let Some(other) = self.brains[j].frost
            {
                self.cool_ally(other, p.emission);
            }
        }
        true
    }

    fn eruption(&mut self, s: Station) {
        if s.stacks == 0 {
            return;
        }
        let p = s.profile;
        for j in 0..self.units.len() {
            if !self.units[j].monster
                || self.hp(j) <= 0.0
                || self.brains[j].rival
                || !self.allies(s.actor, j)
            {
                continue;
            }
            let own = self.units[s.actor].lane == self.units[j].lane;
            if !own && p.role != Role::ExpandedEruption {
                continue;
            }
            let dmg = if own { p.own_damage } else { p.ally_damage };
            let speed = if own { p.own_speed } else { p.ally_speed };
            self.brains[j].weaken.apply(
                self.tick,
                frost::aura(s.stacks, p.stack_cap, dmg),
                p.aura_ticks,
            );
            self.brains[j].attack_slow.apply(
                self.tick,
                frost::aura(s.stacks, p.stack_cap, speed),
                p.aura_ticks,
            );
        }
    }

    fn apply_patch(&mut self, patch: Patch) {
        let s = self.cold.stations[patch.slot];
        let p = s.profile;
        for j in self.frost_targets(s, patch.point, p.ice_radius, None, usize::MAX) {
            self.brains[j].slow.apply(
                self.tick,
                p.ice_slow,
                (patch.until - self.tick).min(2) as u32,
            );
        }
    }

    pub(super) fn frost_death(&mut self, j: usize) {
        if let Some(slot) = self.cold.units[j].source {
            let p = self.cold.stations[slot].profile;
            if p.ice_ticks > 0 {
                let patch = Patch {
                    slot,
                    point: self.positions[j],
                    until: self.tick + u64::from(p.ice_ticks),
                };
                self.cold.ice.push(patch);
                self.apply_patch(patch);
            }
        }
    }

    fn frost_pulse(&mut self, g: usize) {
        let start = self.cold.groups[g].requested || self.cold.groups[g].automatic;
        self.cold.groups[g].requested = false;
        let Some((slot, &s)) = self
            .cold
            .stations
            .iter()
            .enumerate()
            .find(|(_, s)| s.group == g && s.profile.role.device() && self.hp(s.actor) > 0.0)
        else {
            return;
        };
        let p = s.profile;
        if start && self.cold.groups[g].ready && self.has_devices(g) {
            let group = &mut self.cold.groups[g];
            group.used = true;
            group.ready = false;
            group.until = self.tick + u64::from(p.duration.max(1));
            group.pulse = self.tick;
        }
        if self.tick < self.cold.groups[g].until && self.tick >= self.cold.groups[g].pulse {
            self.cold.groups[g].pulse = self.tick + u64::from(p.pulse_period.max(1));
            for j in
                self.frost_targets(s, self.positions[s.actor], p.pulse_radius, None, usize::MAX)
            {
                self.award_chill(slot, j, p.pulse_chill);
            }
        }
    }

    fn ice_age(&mut self, g: usize) {
        let group = &mut self.cold.groups[g];
        if group.period == 0 || self.tick < group.propagate {
            return;
        }
        group.propagate = self.tick + u64::from(group.period);
        let Some(&(slot, _)) = group.emitters.first() else {
            return;
        };
        let p = self.cold.stations[slot].profile;
        group.emitters.retain(|&(slot, j)| {
            self.health[j].hp > 0.0 && self.cold.units[j].source == Some(slot)
        });
        let sources: Vec<_> = group.emitters.iter().take(p.age_sources).copied().collect();
        for (slot, carrier) in sources {
            let s = self.cold.stations[slot];
            for j in self.frost_targets(
                s,
                self.positions[carrier],
                p.age_radius,
                Some(carrier),
                p.age_targets,
            ) {
                self.award_chill(slot, j, p.age_chill);
            }
        }
    }

    pub(super) fn tick_frost(&mut self) {
        if !self.cold.active() {
            return;
        }
        self.cold.units.resize(self.units.len(), Cold::default());
        if self.cold.dirty {
            self.frost_board();
        }
        for slot in 0..self.cold.stations.len() {
            let s = self.cold.stations[slot];
            let i = s.actor;
            match std::mem::take(&mut self.brains[i].activate_frost) {
                1 => self.cold.groups[s.group].requested = true,
                2 => self.cold.groups[s.group].automatic = true,
                _ => {}
            }
            if self.hp(i) <= 0.0 || self.brains[i].asleep > 0 {
                continue;
            }
            if s.delay > 0 {
                self.cold.stations[slot].delay -= 1;
                continue;
            }
            self.cold.stations[slot].delay = match s.profile.role {
                Role::Emission if self.emit(slot) => self.units[i].stats.interval,
                Role::Eruption | Role::ExpandedEruption => {
                    self.eruption(s);
                    s.profile.aura_period.max(1)
                }
                Role::Icebox => {
                    self.frost_heal(s, 1.0);
                    s.profile.heal_period.max(1)
                }
                _ => 0,
            }
        }
        for g in 0..self.cold.groups.len() {
            self.frost_pulse(g);
        }
        self.cold.ice.retain(|e| e.until > self.tick);
        for k in 0..self.cold.ice.len() {
            self.apply_patch(self.cold.ice[k]);
        }
        for g in 0..self.cold.groups.len() {
            self.ice_age(g);
        }
    }

    pub fn frost_enemy(&mut self, i: usize, sent: bool, rival: bool) {
        self.brains[i].sent = sent;
        self.brains[i].rival = rival;
    }
}
