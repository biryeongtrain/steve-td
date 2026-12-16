use super::Battle;
use crate::army::*;

#[derive(Default)]
pub(super) struct Company {
    members: Vec<Member>,
    ready: usize,
    targets: Vec<usize>,
}
#[derive(Default)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
    scan: Option<u64>,
}
impl Company {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.ready = 0;
        self.targets.clear();
    }
    pub(super) fn incoming(&self, k: usize, amount: f64) -> f64 {
        guard(f64::from(amount as f32), self.members[k].p.reduction)
    }
    pub(super) fn disabled(&self, k: usize) -> bool {
        let m = &self.members[k];
        m.p.multiplier(m.s.rank) <= 0.
    }
    pub(super) fn speed(&self, k: usize) -> f64 {
        self.members[k].s.speed
    }
    fn promote(&mut self, k: usize) {
        let m = &mut self.members[k];
        if !m.p.rated() || m.p.promotion == 0 || m.s.promoted {
            return;
        }
        m.s.kills += 1;
        if m.s.kills >= m.p.promotion {
            m.s.promoted = true;
            if m.s.rank < 3 {
                m.s.service = m.p.threshold(m.s.rank + 1);
                m.s.rank = m.p.rank(m.s.service);
            }
        }
    }
}

impl Battle {
    pub fn army(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].army.get_or_insert_with(|| {
            self.company.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.company.members.len() - 1
        });
        &mut self.company.members[k].p
    }
    pub fn army_enemy(&mut self, j: usize, natural: bool) {
        self.brains[j].natural_wave = natural;
    }
    fn army_lane(&self, k: usize, l: usize) -> bool {
        let a = &self.company.members[k];
        let b = &self.company.members[l];
        a.p.player == b.p.player
            && self.units[a.actor].lane == self.units[b.actor].lane
            && self.allies(a.actor, b.actor)
    }
    fn army_near(&self, k: usize, l: usize) -> bool {
        let m = &self.company.members[k];
        let a = self.positions[m.actor];
        let b = self.positions[self.company.members[l].actor];
        within(
            a.x.floor() - b.x.floor(),
            a.z.floor() - b.z.floor(),
            m.p.command_radius,
        )
    }
    pub fn army_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].army else {
            return State::default();
        };
        let m = &self.company.members[k];
        let mut s = m.s;
        s.after = service(s.service as i32, s.gain as i32) as u32;
        if m.p.rated() && s.after >= m.p.discharge {
            s.retire = true;
            // Project retirement in lane placement order. A player can gain one ticket this round.
            s.ticket = m.p.ticket
                && !self.company.members[..k]
                    .iter()
                    .enumerate()
                    .any(|(l, prior)| {
                        prior.p.rated()
                            && prior.p.ticket
                            && self.army_lane(k, l)
                            && service(prior.s.service as i32, prior.s.gain as i32) as u32
                                >= prior.p.discharge
                    });
            let mut medals = 0.;
            let mut bonus = 0.;
            for (l, other) in self.company.members.iter().enumerate() {
                if self.army_lane(k, l) && self.hp(other.actor) > 0. {
                    medals += other.p.medal_gain;
                    bonus += other.p.refund_bonus;
                }
            }
            s.medal = 1. + medals;
            s.refund = refund(m.p.base_refund, bonus);
        }
        s
    }
    pub(super) fn tick_army(&mut self) {
        let n = self.company.members.len();
        for k in self.company.ready..n {
            let p = self.company.members[k].p;
            let mut total = 1.;
            if p.rated() {
                for (l, other) in self.company.members.iter().enumerate() {
                    let q = other.p;
                    if k != l
                        && self.army_lane(k, l)
                        && q.radius > 0.
                        && within(
                            f64::from(p.x) - f64::from(q.x),
                            f64::from(p.z) - f64::from(q.z),
                            q.radius,
                        )
                    {
                        total += q.rate;
                    }
                }
            }
            let m = &mut self.company.members[k];
            m.s.service = p.service;
            m.s.rank = p.rank(p.service);
            if p.initial_hp > 0. {
                self.health[m.actor].hp = p.initial_hp.min(self.health[m.actor].max);
            }
            if p.rated() {
                m.s.gain = gain(total).max(0) as u32;
                // A negative delay preserves Java's signed subtraction from the uninitialized timestamp.
                m.scan = u64::try_from(p.next_scan).ok().map(|wait| self.tick + wait);
            }
        }
        self.company.ready = n;
        for k in 0..n {
            let m = &self.company.members[k];
            if m.scan.is_none_or(|due| due > self.tick) {
                continue;
            }
            let mut power = 0.;
            let mut speed = 0.;
            for (l, other) in self.company.members.iter().enumerate() {
                if other.p.rated()
                    && other.s.rank > m.s.rank
                    && self.army_lane(k, l)
                    && self.army_near(k, l)
                {
                    power += other.p.bonus(other.s.rank);
                    if other.s.rank == 3 {
                        speed += other.p.haste;
                    }
                }
            }
            let m = &mut self.company.members[k];
            m.s.power = power.min(m.p.command_cap);
            m.s.speed = speed.min(m.p.command_cap);
            m.scan = Some(self.tick + u64::from(m.p.command_step.max(1)));
        }
    }
    fn army_damage(&self, k: usize, ignore_rank: bool) -> f64 {
        let m = &self.company.members[k];
        let p = m.p;
        let extra = if self.village.active() {
            self.village_smith(m.actor)
        } else {
            0.
        };
        let base = self.attack_amount(m.actor) * (1. + m.s.power + extra);
        if p.copy {
            return base;
        }
        damage(
            base,
            if ignore_rank {
                1.
            } else {
                p.multiplier(m.s.rank)
            },
            p.medal,
        )
    }
    fn army_veterans(&mut self, k: usize, j: usize) {
        let p = self.company.members[k].p;
        if !p.rated() || p.required == 0 {
            return;
        }
        for l in 0..self.company.members.len() {
            let m = &self.company.members[l];
            if k == l
                || !m.p.rated()
                || m.p.required == 0
                || m.p.kind != p.kind
                || m.s.rank != 3
                || self.company.members[k].s.rank >= 3
                || !self.army_lane(k, l)
                || self.hp(m.actor) <= 0.
                || !self.army_near(l, k)
            {
                continue;
            }
            let m = &mut self.company.members[l];
            m.s.veteran = advance(m.s.veteran as i32, m.p.required as i32) as u32;
            if m.s.veteran == 0 && self.health[j].hp > 0. {
                m.s.shots += 1;
                let i = m.actor;
                let ratio = m.p.veteran;
                let value = power(self.army_damage(l, true), ratio);
                self.hit(i, j, value, false);
            }
        }
    }
    pub(super) fn army_strike(&mut self, k: usize, j: usize) {
        let m = &self.company.members[k];
        let (p, i) = (m.p, m.actor);
        let amount = self.army_damage(k, false);
        let before = self.hp(j);
        self.hit(i, j, amount, false);
        let killed = self.hp(j) <= 0.;
        if self.hp(j) < before && !p.copy {
            self.relay_hit(i, j, amount);
            self.army_veterans(k, j);
        }
        if p.area > 0. && p.splash > 0. && amount > 0. {
            let mut victims = std::mem::take(&mut self.company.targets);
            self.grid.query(self.positions[j], p.area, &mut victims);
            let splash = power(amount, p.splash);
            for &t in &victims {
                if t != j && self.in_lane(i, t) {
                    self.hit(i, t, splash, false);
                    if self.hp(t) <= 0. && self.brains[t].natural_wave {
                        self.company.promote(k);
                    }
                }
            }
            self.company.targets = victims;
        }
        // Java resolves the primary kill after the veteran and area callbacks.
        if killed && self.brains[j].natural_wave {
            self.company.promote(k);
        }
    }
}
