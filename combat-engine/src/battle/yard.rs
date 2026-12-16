use super::Battle;
use crate::pet::{self, BIRD, CAT, DOG, OWNER, Profile, State};

#[derive(Default)]
pub(super) struct Yard {
    members: Vec<Member>,
    initialized: usize,
}

impl Yard {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.initialized = 0;
    }
}

#[derive(Default)]
struct Member {
    actor: usize,
    base: f64,
    p: Profile,
    s: State,
}

impl Battle {
    pub fn pet(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].pet.get_or_insert_with(|| {
            self.yard.members.push(Member {
                actor: i,
                base: self.units[i].stats.health,
                ..Default::default()
            });
            self.yard.members.len() - 1
        });
        &mut self.yard.members[k].p
    }

    pub fn pet_state(&self, i: usize) -> State {
        self.brains[i]
            .pet
            .map_or(State::default(), |k| self.yard.members[k].s)
    }

    fn same_player(&self, k: usize, l: usize) -> bool {
        let a = &self.yard.members[k];
        let b = &self.yard.members[l];
        a.p.player == b.p.player
            && self.units[a.actor].lane == self.units[b.actor].lane
            && self.allies(a.actor, b.actor)
    }

    fn shares_yard(&self, k: usize, l: usize) -> bool {
        let owner = self.yard.members[k].s.owner;
        owner.is_some() && owner == self.yard.members[l].s.owner && self.same_player(k, l)
    }

    // Keep a binding to a dead owner. Only removing its tile releases that loyalty.
    fn pet_owner(&self, k: usize) -> Option<usize> {
        let p = self.yard.members[k].p;
        let owners = self
            .yard
            .members
            .iter()
            .enumerate()
            .filter(|(l, m)| m.p.role == OWNER && self.same_player(k, *l));
        if let Some(tile) = p.loyalty
            && let Some((l, _)) = owners.clone().find(|(_, m)| m.p.grid == tile)
        {
            return Some(l);
        }
        owners
            .filter_map(|(l, m)| {
                let d = pet::distance(p.grid, m.p.grid);
                (d > 0 && d <= m.p.radius).then_some((d, l))
            })
            .min()
            .map(|(_, l)| l)
    }

    fn pet_stats(&mut self, k: usize, grant: bool) {
        let m = &mut self.yard.members[k];
        let p = m.p;
        let s = &mut m.s;
        if p.role == OWNER {
            return;
        }
        s.adult = p.adult(s.bond);
        s.multiplier = pet::power(
            pet::growth(s.bond, p.power),
            if s.solo { p.solo } else { 0. },
            pet::pack(s.size, p.mate_damage),
            if s.active { 1. } else { p.lost },
        );
        let hp = &mut self.health[m.actor];
        let old = hp.max;
        hp.max = pet::health(
            m.base,
            pet::growth(s.bond, p.growth),
            pet::pack(s.size, p.mate_health),
        );
        if hp.hp > 0. {
            if grant && hp.max > old {
                hp.hp = (hp.hp + (hp.max - old)).min(hp.max);
            } else if !grant && (hp.max - old).abs() > 1e-9 {
                hp.hp = pet::rescale(hp.hp, old, hp.max).min(hp.max);
            }
        }
    }

    pub(super) fn refresh_yards(&mut self) {
        let n = self.yard.members.len();
        // The first board is captured on the home grid, even if combat starts at final defense.
        // Thereafter only the deployed lane keeps its cached loyalties and pack sizes.
        let frozen: Vec<_> = self
            .yard
            .members
            .iter()
            .filter(|m| self.yard.initialized != 0 && self.brains[m.actor].final_defense)
            .map(|m| (self.brains[m.actor].team, self.units[m.actor].lane))
            .collect();
        for k in 0..n {
            let actor = self.yard.members[k].actor;
            if self.yard.members[k].p.role == OWNER
                || frozen.contains(&(self.brains[actor].team, self.units[actor].lane))
            {
                continue;
            }
            let owner = self
                .pet_owner(k)
                .map(|l| (self.yard.members[l].actor, self.yard.members[l].p.grid));
            let m = &mut self.yard.members[k];
            m.p.loyalty = owner.map(|(_, pos)| pos);
            m.s.owner = owner.map(|(i, _)| i);
            m.s.active = m.s.owner.is_some_and(|i| self.health[i].hp > 0.);
        }
        let mut pack = Vec::new();
        for k in 0..n {
            let actor = self.yard.members[k].actor;
            if self.yard.members[k].p.role == OWNER
                || frozen.contains(&(self.brains[actor].team, self.units[actor].lane))
            {
                continue;
            }
            let (mut count, mut species, mut another_cat) = (0, 0u8, false);
            for (l, other) in self.yard.members.iter().enumerate() {
                if self.hp(other.actor) <= 0. || !self.shares_yard(k, l) {
                    continue;
                }
                count += 1;
                if other.s.adult {
                    species |= 1 << other.p.role;
                }
                another_cat |= l != k && other.p.role == CAT;
            }
            let m = &mut self.yard.members[k];
            m.s.neighbors = count;
            m.s.family = m.p.family && species.count_ones() == 3;
            m.s.solo = m.p.role == CAT && (m.s.family || !another_cat);
            m.s.size = 0;
            if self.health[m.actor].hp > 0. && (m.p.role == DOG || m.s.family) {
                pack.push(k);
            }
        }
        // Packs are connected components. Adjacent companions can bridge different yards.
        let mut component = Vec::new();
        while let Some(root) = pack.pop() {
            component.clear();
            component.push(root);
            let mut index = 0;
            while index < component.len() {
                let k = component[index];
                index += 1;
                pack.retain(|&l| {
                    let a = self.yard.members[k].p.grid;
                    let b = self.yard.members[l].p.grid;
                    if self.same_player(k, l) && pet::distance(a, b) == 1 {
                        component.push(l);
                        false
                    } else {
                        true
                    }
                });
            }
            for &k in &component {
                self.yard.members[k].s.size = component.len() as u32;
            }
        }
        for k in 0..n {
            self.pet_stats(k, false);
        }
    }

    fn grow_pet(&mut self, k: usize, amount: f64) {
        if amount <= 0. || !amount.is_finite() {
            return;
        }
        let m = &self.yard.members[k];
        let scale =
            m.s.owner
                .and_then(|i| self.brains[i].pet)
                .map_or(1., |l| self.yard.members[l].p.cap_scale.max(1.));
        let m = &mut self.yard.members[k];
        let old = m.s.bond;
        let adult = m.s.adult;
        m.s.bond = pet::gain(old, amount, m.p.cap * scale);
        if m.s.bond <= old {
            return;
        }
        self.pet_stats(k, true);
        if !adult && self.yard.members[k].s.adult {
            self.refresh_yards();
        }
    }

    pub(super) fn tick_pets(&mut self) {
        let start = self.yard.initialized;
        let end = self.yard.members.len();
        if start == end {
            return;
        }
        for m in &mut self.yard.members[start..] {
            m.s.bond = m.p.initial_bond;
            m.s.adult = m.p.adult(m.s.bond);
            m.s.partial = m.p.partial;
            if m.p.role == OWNER {
                self.units[m.actor].stats.range = 0.;
                self.units[m.actor].stats.speed = 0.;
            }
        }
        self.refresh_yards();
        self.yard.initialized = end;
        for m in &self.yard.members[start..] {
            if m.p.initial_hp > 0. {
                self.health[m.actor].hp = m.p.initial_hp.min(self.health[m.actor].max);
            }
        }
        let rounds = self.yard.members[start..]
            .iter()
            .map(|m| m.p.rounds)
            .max()
            .unwrap_or(0);
        for round in 0..rounds {
            for k in start..end {
                let m = &self.yard.members[k];
                if round >= m.p.rounds || !m.s.active {
                    continue;
                }
                let Some(l) = m.s.owner.and_then(|i| self.brains[i].pet) else {
                    continue;
                };
                let owner = self.yard.members[l].p;
                let count = m.s.neighbors;
                let grant = owner.grant_to(count, &m.p);
                self.grow_pet(
                    k,
                    m.p.passive
                        + grant
                        + pet::walk(owner.walk_base, owner.per_tile, owner.flat, count),
                );
            }
        }
    }

    pub(super) fn pet_incoming(&self, k: usize, amount: f64) -> f64 {
        let m = &self.yard.members[k];
        let reduction = if m.p.role == DOG && (m.s.adult || m.p.early) {
            m.p.reduction
        } else {
            0.
        };
        pet::mitigate(f64::from(amount as f32), reduction)
    }

    pub(super) fn praise(&mut self, k: usize) {
        let m = &mut self.yard.members[k];
        m.s.partial += 1;
        let cost = m.p.kills.max(1);
        if m.s.partial < cost {
            return;
        }
        m.s.partial -= cost;
        if m.s.praise < m.p.praise_limit {
            m.s.praise += 1.;
            self.grow_pet(k, 1.);
        }
    }

    fn cat_splash(&mut self, k: usize, j: usize, amount: f64) {
        let m = &self.yard.members[k];
        let i = m.actor;
        let p = m.p;
        if p.splash <= 0. || p.targets == 0 || p.splash_ratio <= 0. {
            return;
        }
        let center = self.positions[j];
        let mut targets = Vec::new();
        self.grid.query(center, p.splash, &mut targets);
        targets.retain(|&t| t != j && self.in_lane(i, t));
        let limit = p.targets as usize;
        if targets.len() > limit {
            targets.sort_by(|&a, &b| self.compare_nearby(center, a, b));
            targets.truncate(limit);
        }
        for t in targets {
            self.hit(i, t, amount * p.splash_ratio, false);
            if self.hp(t) <= 0. {
                self.praise(k);
            }
        }
    }

    fn nurse(&mut self, k: usize, amount: f64) {
        let m = &self.yard.members[k];
        let limit = if m.s.family {
            m.p.patients
        } else if m.p.early {
            m.p.early_patients
        } else {
            1
        };
        let mut patients: Vec<_> = self
            .yard
            .members
            .iter()
            .enumerate()
            .filter_map(|(l, other)| {
                let t = other.actor;
                (self.shares_yard(k, l)
                    && (!m.p.early || k != l)
                    && self.hp(t) > 0.
                    && self.hp(t) < self.health[t].max)
                    .then_some(t)
            })
            .collect();
        let ratio = |i: usize| self.hp(i) / self.health[i].max;
        patients.sort_by(|&a, &b| ratio(a).total_cmp(&ratio(b)));
        if m.p.early {
            self.heal(m.actor, amount);
        }
        for patient in patients.into_iter().take(limit.max(1) as usize) {
            self.heal(patient, amount);
        }
    }

    fn rally(&mut self, k: usize, j: usize) {
        let m = &mut self.yard.members[k];
        if m.p.hits == 0 {
            return;
        }
        m.s.leader_hits += 1;
        if m.s.leader_hits < m.p.hits {
            return;
        }
        m.s.leader_hits = 0;
        let p = m.p;
        let mut species = 1u8 << p.role;
        let mut left = p.allies;
        for l in 0..self.yard.members.len() {
            if left == 0 || self.hp(j) <= 0. {
                break;
            }
            let other = &self.yard.members[l];
            let i = other.actor;
            let bit = 1u8 << other.p.role;
            if species & bit != 0
                || !self.shares_yard(k, l)
                || self.hp(i) <= 0.
                || !self.valid(i, j)
                || self.brains[i].asleep > 0
                || self.positions[i].distance_sq(self.positions[j]) > self.range(i) * self.range(i)
            {
                continue;
            }
            species |= bit;
            left -= 1;
            self.yard.members[k].s.assists += 1;
            self.pet_strike(l, j, p.assist, false);
        }
    }

    pub(super) fn pet_strike(&mut self, k: usize, j: usize, ratio: f64, triggers: bool) {
        let m = &self.yard.members[k];
        let (i, p, s) = (m.actor, m.p, m.s);
        if p.role == OWNER {
            return;
        }
        let mut amount = self.attack_amount(i) * s.multiplier * ratio;
        if self.village.active() {
            amount *= 1. + self.village_smith(i);
        }
        let before = self.hp(j);
        self.hit(i, j, amount, true);
        let dealt = before - self.hp(j);
        let killed = self.hp(j) <= 0.;
        if dealt <= 0. {
            return;
        }
        if triggers {
            self.relay_hit(i, j, amount);
        }
        match p.role {
            CAT if s.adult || p.early => self.cat_splash(k, j, amount),
            BIRD if p.heal > 0. => self.nurse(k, dealt * p.heal),
            _ => {}
        }
        if triggers {
            self.rally(k, j);
        }
        if killed {
            self.praise(k);
        }
    }
}
