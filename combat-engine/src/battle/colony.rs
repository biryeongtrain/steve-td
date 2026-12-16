use super::{Battle, Brain, Event, Health};
use crate::insect::{self, Profile};
use crate::rules::DamageType;
use crate::spatial::Position;

#[derive(Default)]
pub(super) struct Colony {
    members: Vec<Member>,
    initialized: usize,
}

#[derive(Default)]
struct Member {
    actor: usize,
    base: f64,
    profile: Profile,
    state: State,
    links: Vec<usize>,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub deaths: u32,
    pub revivals: u32,
    pub shell: bool,
    pub spawned: u32,
    pub larva: bool,
    pub explosions: u32,
}

impl Colony {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.initialized = 0;
    }
}

fn distance(a: Position, b: Position) -> f64 {
    // The revival network uses tower grid cells, not entity feet.
    let center = |p: Position| Position {
        x: p.x.floor(),
        y: p.y.floor(),
        z: p.z.floor(),
    };
    center(a).distance_sq(center(b))
}

impl Battle {
    pub fn insect(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].insect.get_or_insert_with(|| {
            self.colony.members.push(Member {
                actor: i,
                base: self.units[i].stats.health,
                ..Default::default()
            });
            self.colony.members.len() - 1
        });
        &mut self.colony.members[k].profile
    }
    pub fn insect_state(&self, i: usize) -> Option<State> {
        self.brains[i].insect.map(|k| self.colony.members[k].state)
    }

    pub(super) fn insect_hit(&mut self, k: usize, incoming: f64) -> f64 {
        let member = &mut self.colony.members[k];
        if incoming > 0. && member.state.shell {
            member.state.shell = false;
            return 0.;
        }
        member
            .profile
            .hit(f64::from(incoming as f32), member.state.revivals)
    }

    fn valid_link(&self, k: usize, j: usize, linked: bool) -> bool {
        let m = &self.colony.members[k];
        let n = &self.colony.members[j];
        let p = m.profile;
        let q = n.profile;
        if k == j
            || q.owner != p.owner
            || q.advanced != p.advanced
            || q.larva
            || q.reserve
            || self.units[m.actor].lane != self.units[n.actor].lane
            || self.hp(n.actor) <= 0.
        {
            return false;
        }
        if q.tier == 0 && linked {
            // Remember the original spawner even if the lane moved to final defense.
            return m.links.contains(&n.actor);
        }
        (q.tier == 0 || p.colony)
            && distance(self.units[m.actor].position, self.units[n.actor].position)
                <= p.link * p.link
    }

    fn linked(&self, k: usize) -> bool {
        (0..self.colony.members.len()).any(|j| self.valid_link(k, j, true))
    }

    fn reset_insect_actor(&mut self, k: usize, hp: f64) {
        let i = self.colony.members[k].actor;
        self.health[i] = Health {
            hp,
            max: hp,
            shield: [0.; 2],
            cap: 0.,
            revival: None,
            revived: false,
        };
        let brain = &mut self.brains[i];
        *brain = Brain {
            insect: Some(k),
            owner: brain.owner,
            team: brain.team,
            final_defense: brain.final_defense,
            asleep: brain.asleep,
            forced: brain.forced,
            ..Default::default()
        };
        self.positions[i] = self.units[i].position;
    }

    pub(super) fn tick_insects(&mut self) {
        for k in self.colony.initialized..self.colony.members.len() {
            let m = &mut self.colony.members[k];
            let i = m.actor;
            let p = m.profile;
            m.state.larva = p.larva;
            let h = &mut self.health[i];
            h.max = p.max_hp(m.base, 0);
            h.hp = if p.reserve { 0. } else { h.max };
        }
        self.colony.initialized = self.colony.members.len();
        for k in 0..self.colony.members.len() {
            let m = &self.colony.members[k];
            let i = m.actor;
            let Some(ready) = self.health[i].revival else {
                continue;
            };
            if !self.linked(k) {
                self.health[i].revival = None;
                continue;
            }
            if ready > self.tick {
                continue;
            }
            let p = m.profile;
            let count = m.state.revivals;
            let hp = p.max_hp(m.base, count + 1);
            self.reset_insect_actor(k, hp);
            let m = &mut self.colony.members[k];
            m.links.clear();
            m.state.revivals += 1;
            m.state.shell = p.shell;
            self.events.push(Event::Revive(self.units[i].id, hp));
            if count < p.hatch_count && p.hatch_limit > 0 {
                self.hatch_near(i, p);
            }
        }
    }

    fn hatch_near(&mut self, i: usize, p: Profile) {
        let mut nearby = Vec::new();
        for other in &self.colony.members {
            let j = other.actor;
            if j == i
                || other.profile.owner != p.owner
                || other.profile.larva
                || self.units[i].lane != self.units[j].lane
                || self.health[j].revival.is_none_or(|due| due <= self.tick)
            {
                continue;
            }
            let d = distance(self.units[i].position, self.units[j].position);
            if d <= p.hatch_radius * p.hatch_radius {
                nearby.push((d, j));
            }
        }
        nearby.sort_by(|a, b| a.0.total_cmp(&b.0));
        for (_, j) in nearby.into_iter().take(p.hatch_limit) {
            let due = self.health[j].revival.unwrap();
            self.health[j].revival = Some(
                self.tick + insect::shorten((due - self.tick) as f64, p.hatch_ticks.into()) as u64,
            );
        }
    }

    pub(super) fn insect_contact(&mut self, i: usize, j: usize, k: usize) -> bool {
        let radius = self.colony.members[k].profile.contact;
        if radius <= 0. {
            return false;
        }
        if self.positions[i].distance_sq(self.positions[j]) <= radius * radius {
            self.health[i].hp = 0.;
            self.brains[i].pending = None;
            self.deaths.push((i, i));
            self.events.push(Event::Death {
                source: self.units[i].id,
                victim: self.units[i].id,
            });
        } else if !self.brains[i].final_defense {
            self.advance(i, self.positions[j]);
        }
        true
    }

    // The caller owns the slot pool. Spawning new actors never changes the size of the FFM result.
    fn spawn_larvae(&mut self, k: usize) {
        let m = &self.colony.members[k];
        let i = m.actor;
        let p = m.profile;
        if p.brood == 0 || p.larva {
            return;
        }
        let lane = self.units[i].lane;
        let same =
            |other: &Member| other.profile.owner == p.owner && self.units[other.actor].lane == lane;
        let used = self
            .colony
            .members
            .iter()
            .filter(|n| same(n) && n.state.larva && self.hp(n.actor) > 0.)
            .count();
        let count = insect::larvae(p.brood as f64, p.capacity as f64, used as f64) as usize;
        let slots: Vec<usize> = self
            .colony
            .members
            .iter()
            .enumerate()
            .filter(|(_, n)| same(n) && n.profile.reserve)
            .take(count)
            .map(|(idx, _)| idx)
            .collect();
        let hp = (self.health[i].max * p.scale).max(1.);
        let attack = self.attack_amount(i) * p.scale;
        for idx in slots {
            let larva = &mut self.colony.members[idx];
            let j = larva.actor;
            self.units[j] = super::Unit {
                id: self.units[j].id,
                uuid: self.units[j].uuid,
                ..self.units[i]
            };
            self.units[j].stats.health = hp;
            self.units[j].stats.damage = attack;
            larva.base = hp;
            larva.profile = Profile {
                larva: true,
                reserve: false,
                fresh_hp: 1.,
                fresh_taken: 1.,
                evolution_hp: 0.,
                hatch_count: 0,
                colony: false,
                brood: 0,
                shell: false,
                ..p
            };
            larva.state = State {
                larva: true,
                ..Default::default()
            };
            self.brains[j] = Brain {
                insect: Some(idx),
                owner: self.brains[i].owner,
                team: self.brains[i].team,
                ..Default::default()
            };
            self.reset_insect_actor(idx, hp);
            self.colony.members[k].state.spawned += 1;
        }
    }

    pub(super) fn insect_death(&mut self, k: usize) -> bool {
        let m = &self.colony.members[k];
        let i = m.actor;
        let p = m.profile;
        if p.tier == 0 {
            return false;
        }
        let count = m.state.revivals;
        let mut anchored = false;
        if !p.larva {
            for j in 0..self.colony.members.len() {
                if self.valid_link(k, j, false) {
                    anchored = true;
                    let anchor = &self.colony.members[j];
                    if anchor.profile.tier == 0 {
                        let id = anchor.actor;
                        self.colony.members[k].links.push(id);
                    }
                }
            }
        }
        if anchored {
            self.health[i].revival = Some(self.tick + p.delay(count));
        }
        self.colony.members[k].state.deaths += 1;
        self.spawn_larvae(k);
        let at = self.positions[i];
        let amount = insect::burst(self.health[i].max, p.ratio);
        let mut targets = Vec::new();
        self.grid.query(at, p.radius, &mut targets);
        for j in targets {
            if self.valid(i, j) && at.distance_sq(self.positions[j]) <= p.radius * p.radius {
                self.hit_as(i, j, amount, false, DamageType::Magic);
            }
        }
        self.colony.members[k].state.explosions += 1;
        if p.larva {
            self.colony.members[k].profile.reserve = true;
        }
        anchored || p.larva
    }
    pub(super) fn cancel_unlinked(&mut self) {
        for k in 0..self.colony.members.len() {
            let i = self.colony.members[k].actor;
            if self.health[i].revival.is_some() && !self.linked(k) {
                self.health[i].revival = None;
            }
        }
    }
}
