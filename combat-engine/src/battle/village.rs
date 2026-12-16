//! Villager support effects share per-recipient exclusions. Combat counters live on each actor.
use super::{Battle, Event};
use crate::rules::DamageType;
use crate::spatial::Position;
use crate::undead::Effect;
use crate::village::{self, Profile};

#[derive(Clone, Copy, Default)]
struct Resident {
    actor: usize,
    p: Profile,
    started: bool,
    inherited: u32,
    bequest: bool,
    attacks: u32,
    charge: u32,
    thorns: u32,
    cooldown: u32,
    reserve: u32,
    next_contest: u64,
    buffs_until: u64,
    graduate: bool,
    next_xp: f64,
    gain: f64,
    pulses: u32,
}
#[derive(Default, Clone, Copy)]
struct Aid {
    until: [u64; 3],
    smith: Effect,
    armor: Effect,
}
#[derive(Default)]
pub(super) struct Village {
    members: Vec<Resident>,
    effects: Vec<Aid>,
    dirty: bool,
    next_contest: u64,
}
impl Village {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.effects.clear();
        self.dirty = false;
        self.next_contest = 0;
    }
    pub(super) fn active(&self) -> bool {
        !self.members.is_empty()
    }
}

impl Battle {
    pub fn villager(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].village.get_or_insert_with(|| {
            self.village.members.push(Resident {
                actor: i,
                ..Default::default()
            });
            self.village.members.len() - 1
        });
        self.village.dirty = true;
        &mut self.village.members[k].p
    }
    pub fn village_enemy(&mut self, i: usize, sent: bool, tank: bool) {
        self.brains[i].sent = sent;
        self.brains[i].tank = tank;
    }
    fn resident(&self, i: usize) -> Option<&Resident> {
        self.brains[i].village.map(|k| &self.village.members[k])
    }
    pub fn village_attacks(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.attacks)
    }
    pub fn village_thorns(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.thorns)
    }
    pub fn village_assist(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.cooldown)
    }
    pub fn village_gain(&self, i: usize) -> f64 {
        self.resident(i).map_or(0., |s| s.gain)
    }
    pub fn village_armor(&self, i: usize) -> f64 {
        self.village
            .effects
            .get(i)
            .map_or(0., |a| a.armor.get(self.tick))
    }
    pub fn village_smith(&self, i: usize) -> f64 {
        self.village
            .effects
            .get(i)
            .map_or(0., |a| a.smith.get(self.tick))
    }
    pub fn village_inherited(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.inherited)
    }
    pub fn village_extra(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.reserve)
    }
    pub fn village_actions(&self, i: usize) -> u32 {
        self.resident(i).map_or(0, |s| s.pulses)
    }
    pub fn village_graduate(&self, i: usize) -> bool {
        self.resident(i).is_some_and(|s| s.graduate)
    }
    pub fn village_xp(&self, i: usize) -> f64 {
        self.resident(i).map_or(0., |s| s.p.experience)
    }
    pub fn village_next_xp(&self, i: usize) -> f64 {
        self.resident(i).map_or(0., |s| s.next_xp)
    }

    // Preserve registration order when several towers have the same experience.
    fn prepare_awards(&mut self) {
        let mut groups = std::collections::BTreeMap::<(u32, u32), Vec<usize>>::new();
        for (idx, unit) in self.village.members.iter_mut().enumerate() {
            unit.next_xp = unit.p.experience;
            if unit.p.experience_max > 0. {
                groups
                    .entry((unit.p.owner, self.units[unit.actor].lane))
                    .or_default()
                    .push(idx);
            }
        }
        for ids in groups.values() {
            let values: Vec<_> = ids.iter().map(|&idx| self.village.members[idx].p).collect();
            for (&idx, next) in ids.iter().zip(village::gains(&values)) {
                self.village.members[idx].next_xp = next;
            }
        }
    }

    fn prepare_village(&mut self) {
        self.prepare_awards();
        self.village.next_contest = u64::MAX;
        for k in 0..self.village.members.len() {
            let s = self.village.members[k];
            let i = s.actor;
            let p = s.p;
            let graduate = p.graduate_count > 0
                && p.family != village::ALLAY
                && self.units[i].stats.damage > 0.
                && self.hp(i) > 0.
                && !self.village.members.iter().any(|t| {
                    t.p.owner == p.owner
                        && t.p.graduate_count > 0
                        && t.p.family != village::ALLAY
                        && self.units[t.actor].lane == self.units[i].lane
                        && self.units[t.actor].stats.damage > 0.
                        && self.hp(t.actor) > 0.
                        && t.p.compare(p).is_lt()
                });
            self.units[i].stats.range = if graduate {
                p.attack_radius.max(p.graduate_range)
            } else {
                p.attack_radius
            };
            let unit = &mut self.village.members[k];
            unit.graduate = graduate;
            if !s.started {
                unit.started = true;
                unit.cooldown = p.support_remaining;
                unit.thorns = p.thorn_remaining;
                unit.attacks = p.attempts;
                unit.reserve = p.extra;
                unit.gain = p.initial_gain;
                unit.next_contest = if p.contest > 0 {
                    self.tick - 1 + u64::from(p.contest)
                } else {
                    u64::MAX
                };
            }
            unit.buffs_until = if p.timed > 0 {
                self.tick + u64::from(p.timed)
            } else {
                u64::MAX
            };
            self.village.next_contest = self.village.next_contest.min(unit.next_contest);
        }
        self.village.dirty = false;
    }

    pub fn village_power(&self, i: usize) -> f64 {
        self.village_smith(i)
            + self
                .resident(i)
                .filter(|s| self.tick < s.buffs_until)
                .map_or(0., |s| s.p.power)
    }
    pub fn village_defense(&self, i: usize) -> f64 {
        self.village_armor(i)
            + self
                .resident(i)
                .filter(|s| self.tick < s.buffs_until)
                .map_or(0., |s| s.p.defense)
    }
    pub(super) fn village_incoming(&self, j: usize, base: f64) -> f64 {
        let reduction = self.village_defense(j);
        if reduction <= 0. {
            base
        } else {
            f64::from(base as f32) * (1. - reduction.min(0.95))
        }
    }
    pub(super) fn village_hunter(&self, k: usize) -> bool {
        self.village.members[k].p.role == village::HUNTER
    }
    pub(super) fn village_period(&self, i: usize, interval: u32) -> u32 {
        let mut base = f64::from(interval);
        let mut speed = self.village_smith(i);
        if let Some(s) = self.resident(i) {
            let p = s.p;
            if p.role == village::CLERIC {
                base = village::cleric(p.base_period.into(), p.survival(s.inherited));
            }
            if self.tick < s.buffs_until {
                speed += p.attack_speed;
            }
        }
        crate::rules::attack_period(base, 1. + speed, 1) as u32
    }

    fn village_targets(
        &self,
        i: usize,
        at: Position,
        radius: f64,
        except: Option<usize>,
        limit: usize,
        attackable: bool,
    ) -> Vec<usize> {
        let mut list = Vec::new();
        self.grid.query(at, radius, &mut list);
        list.retain(|&j| {
            Some(j) != except
                && if attackable {
                    self.valid(i, j)
                } else {
                    self.in_lane(i, j)
                }
        });
        if limit != usize::MAX {
            list.sort_by(|&a, &b| {
                at.distance_sq(self.positions[a])
                    .total_cmp(&at.distance_sq(self.positions[b]))
            });
            list.truncate(limit);
        }
        list
    }
    fn assist(&mut self, k: usize) -> bool {
        let s = self.village.members[k];
        let p = s.p;
        let i = s.actor;
        if !p.support() {
            return false;
        }
        let key = usize::from(p.role - village::HEAL);
        let mut list = Vec::new();
        self.grid.query(self.positions[i], p.radius, &mut list);
        let mut any = false;
        for j in list {
            if j == i
                || self.units[j].monster
                || self.units[j].lane != self.units[i].lane
                || self.hp(j) <= 0.
                || self.tick < self.village.effects[j].until[key]
            {
                continue;
            }
            let before = self.hp(j);
            if p.heal > 0. && before < self.health[j].max {
                self.heal(j, p.heal);
                self.health[j].hp = f64::from(self.health[j].hp as f32);
            }
            let mut changed = self.hp(j) > before;
            let effect = &mut self.village.effects[j];
            if p.smith > 0. || p.armor > 0. {
                let (buff, strength) = if p.role == village::SMITH {
                    (&mut effect.smith, p.smith)
                } else {
                    (&mut effect.armor, p.armor)
                };
                if strength > 0. && strength >= buff.get(self.tick) {
                    buff.apply(self.tick, strength, p.duration);
                    changed = true;
                }
            }
            if changed {
                effect.until[key] = self.tick + u64::from(p.lockout);
                any = true;
            }
        }
        if any {
            self.village.members[k].pulses += 1;
        }
        any
    }

    fn village_burst(&mut self, k: usize, center: usize, amount: f64) {
        let s = self.village.members[k];
        let i = s.actor;
        let p = s.p;
        let mut stack = vec![(center, 0)];
        // Keep the depth-first order of immediate explosion callbacks.
        while let Some((dead, depth)) = stack.pop() {
            if depth > 0 {
                if self.hp(dead) <= 0. {
                    continue;
                }
                self.hit(i, dead, amount, false);
                if self.hp(dead) > 0. || depth > p.chain_depth {
                    continue;
                }
            }
            let around = self.village_targets(
                i,
                self.positions[dead],
                p.burst,
                Some(dead),
                usize::MAX,
                false,
            );
            for victim in around.into_iter().rev() {
                stack.push((victim, depth + 1));
            }
        }
    }

    pub(super) fn village_strike(&mut self, k: usize, j: usize, multiplier: f64, primary: bool) {
        let s = self.village.members[k];
        let p = s.p;
        let i = s.actor;
        if self.hp(j) <= 0. || self.hp(i) <= 0. {
            return;
        }
        let timed = self.tick < s.buffs_until;
        let mut amount = self.attack_amount(i) * (1. + self.village_power(i));
        let sent = self.brains[j].sent;
        match p.role {
            village::SPLASH | village::CLERIC => amount *= 1. + p.survival(s.inherited),
            village::HUNTER | village::CLEAR => {
                let bonus = if !sent {
                    p.wave
                } else if self.brains[j].tank {
                    p.tank
                } else {
                    p.nonwave
                };
                amount = village::cat_damage(amount, s.gain, bonus);
            }
            _ => {}
        }
        if timed {
            amount *= 1. + if sent { p.income_power } else { p.wave_power };
        }
        amount *= multiplier;
        let before = self.hp(j);
        self.hit(i, j, amount, true);
        let dealt = self.hp(j) < before;
        let killed = self.hp(j) <= 0.;
        if primary && dealt {
            self.relay_hit(i, j, amount);
        }
        if primary && dealt && s.graduate {
            for other in self.village_targets(
                i,
                self.positions[i],
                self.range(i),
                Some(j),
                p.graduate_count,
                true,
            ) {
                self.village_strike(k, other, p.graduate_ratio, false);
            }
        }
        if p.role == village::CLEAR && killed {
            self.village_burst(k, j, amount);
        }
        if matches!(p.role, village::SPLASH | village::CLERIC) {
            if p.role == village::CLERIC {
                self.village.members[k].attacks = self.village.members[k].attacks.saturating_add(1);
            }
            loop {
                for other in
                    self.village_targets(i, self.positions[j], p.splash, Some(j), usize::MAX, false)
                {
                    self.hit(i, other, amount * p.ratio, false);
                }
                let every = p.every.max(1);
                if p.role != village::CLERIC
                    || self.village.members[k].attacks < every
                    || self.hp(j) <= 0.
                {
                    break;
                }
                // Java subtracts every+1, then increments once inside the recursive hit.
                self.village.members[k].attacks -= every;
                self.hit(i, j, amount, false);
            }
        }
        if primary && dealt && self.hp(j) > 0. && s.reserve > 0 {
            self.village.members[k].reserve -= 1;
            self.village_strike(k, j, 1., false);
        }
    }
    pub(super) fn village_retaliation(&mut self, k: usize) {
        let s = self.village.members[k];
        let p = s.p;
        let i = s.actor;
        if p.role != village::THORN || s.thorns > 0 {
            return;
        }
        self.village.members[k].thorns = p.thorn_cd;
        for j in self.village_targets(
            i,
            self.positions[i],
            p.thorn_radius,
            None,
            usize::MAX,
            false,
        ) {
            self.hit_as(i, j, p.thorns, false, DamageType::Physical);
        }
    }

    pub(super) fn village_death(&mut self, dead: usize) {
        let lane = self.units[dead].lane;
        let pos = if self.units[dead].monster {
            self.positions[dead]
        } else {
            self.units[dead].position
        };
        for s in &mut self.village.members {
            let j = s.actor;
            if self.units[j].lane == lane
                && self.health[j].hp > 0.
                && s.gain < s.p.gain_cap
                && s.p.gain > 0.
                && pos.distance_sq(self.units[j].position) <= s.p.attack_radius * s.p.attack_radius
            {
                s.gain = (s.gain + s.p.gain).min(s.p.gain_cap);
                self.brains[j].stacks += 1;
                self.events
                    .push(Event::Stack(self.units[j].id, self.brains[j].stacks));
            }
        }
        let Some(s) = self.resident(dead).copied() else {
            return;
        };
        if s.bequest || !s.p.grows() || s.p.inherit <= 0. {
            return;
        }
        let mut next = None;
        let mut best = (f64::INFINITY, u32::MAX);
        for (idx, target) in self.village.members.iter_mut().enumerate() {
            let j = target.actor;
            if self.units[j].lane != lane || !target.p.grows() {
                continue;
            }
            target.bequest = true;
            if self.health[j].hp <= 0. || target.p.family != s.p.family {
                continue;
            }
            let score = (
                self.units[dead]
                    .position
                    .distance_sq(self.units[j].position),
                target.p.order,
            );
            if score < best {
                best = score;
                next = Some(idx);
            }
        }
        if let Some(n) = next {
            let u = &mut self.village.members[n];
            let cap = u.p.survival_cap.saturating_mul(s.p.inherit_cap);
            u.inherited = village::inheritance(
                s.p.survived.into(),
                s.p.inherit,
                cap.into(),
                u.p.survived.into(),
            ) as u32;
            if u.p.role == village::THORN && u.inherited > 0 {
                let hp = &mut self.health[u.actor];
                let ratio = hp.hp / hp.max.max(1.);
                hp.max = hp.max / (1. + u.p.survival(0)) * (1. + u.p.survival(u.inherited));
                hp.hp = hp.max * ratio;
            }
        }
    }
    fn contest(&mut self) {
        let mut order = (0..self.village.members.len())
            .filter(|&k| {
                let s = self.village.members[k];
                s.p.contest > 0 && self.hp(s.actor) > 0.
            })
            .collect::<Vec<_>>();
        order.sort_by(|&a, &b| self.village.members[a].p.compare(self.village.members[b].p));
        self.village.next_contest = u64::MAX;
        for (idx, &k) in order.iter().enumerate() {
            let s = self.village.members[k];
            let i = s.actor;
            let p = s.p;
            if self.tick < s.next_contest {
                self.village.next_contest = self.village.next_contest.min(s.next_contest);
                continue;
            }
            let next = self.tick + u64::from(p.contest);
            self.village.members[k].next_contest = next;
            self.village.next_contest = self.village.next_contest.min(next);
            let mut kinds = 0u8;
            let mut representative = true;
            for (rank, &other) in order.iter().enumerate() {
                let t = self.village.members[other];
                if t.p.owner != p.owner || self.units[t.actor].lane != self.units[i].lane {
                    continue;
                }
                kinds |= 1 << t.p.family;
                if rank < idx && p.family == t.p.family {
                    representative = false;
                    break;
                }
            }
            if !representative || kinds.count_ones() < p.required || self.brains[i].asleep > 0 {
                continue;
            }
            if p.support() {
                self.assist(k);
            } else if let Some(&j) = self
                .village_targets(i, self.positions[i], self.range(i), None, 1, true)
                .first()
            {
                self.village_strike(k, j, 1., false);
            }
        }
    }

    pub(super) fn tick_village(&mut self) {
        if !self.village.active() {
            return;
        }
        self.village
            .effects
            .resize(self.units.len(), Aid::default());
        if self.village.dirty {
            self.prepare_village();
        }
        for k in 0..self.village.members.len() {
            let s = self.village.members[k];
            let i = s.actor;
            let p = s.p;
            if self.hp(i) <= 0. {
                continue;
            }
            self.village.members[k].thorns = s.thorns.saturating_sub(1);
            if p.pulse > 0 {
                self.village.members[k].charge += 1;
                if s.charge + 1 >= p.pulse {
                    self.village.members[k].charge = 0;
                    if self.brains[i].asleep == 0 {
                        for j in self.village_targets(
                            i,
                            self.positions[i],
                            p.pulse_radius,
                            None,
                            p.pulse_count,
                            false,
                        ) {
                            self.hit_as(
                                i,
                                j,
                                self.health[i].max * p.pulse_ratio,
                                false,
                                DamageType::Physical,
                            );
                        }
                    }
                }
            }
            if !p.support() || self.brains[i].asleep > 0 {
                continue;
            }
            if s.cooldown > 0 {
                self.village.members[k].cooldown -= 1;
            } else if self.assist(k) {
                self.village.members[k].cooldown = p.support_period;
            }
        }
        if self.tick >= self.village.next_contest {
            self.contest();
        }
    }
}
