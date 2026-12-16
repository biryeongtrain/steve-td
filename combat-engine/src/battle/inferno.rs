use super::{Battle, DamageType, Event, Policy};
use crate::nether::*;

#[derive(Default)]
pub(super) struct Inferno {
    members: Vec<Member>,
    marks: Vec<Mark>,
    // PlayerLane removes fallen monsters after the next tower tick, before entity goals.
    awaiting_cleanup: Vec<usize>,
    targets: Vec<usize>,
}

#[derive(Default)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
    initialized: bool,
    charge: f64,
}

struct Mark {
    source: usize,
    target: usize,
    slot: u32,
    bucket: u32,
    expires: u64,
    amount: f64,
}

#[derive(Clone, Copy)]
enum Area {
    Splash(f64),
    Pulse(f64),
    Phase,
}

impl Inferno {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.marks.clear();
        self.awaiting_cleanup.clear();
        self.targets.clear();
    }

    pub(super) fn monster_death(&mut self, j: usize) {
        if !self.members.is_empty() {
            self.awaiting_cleanup.push(j);
        }
    }

    pub(super) fn cleanup(&mut self) {
        self.awaiting_cleanup.clear();
    }

    pub(super) fn focus(&self, k: usize) -> Option<(Policy, f64)> {
        let p = &self.members[k].p;
        match p.role {
            WITHER => Some((Policy::Wither, p.high)),
            SKELETON | WITHER_SKELETON => Some((Policy::Ratio, 0.)),
            _ => None,
        }
    }

    pub(super) fn multiplier(&self, k: usize) -> f64 {
        1. + self.members[k].s.speed
    }
    pub(super) fn incoming(&self, k: usize, damage: f64) -> f64 {
        f64::from(damage as f32) * (1. - self.members[k].s.reduction)
    }
    pub(super) fn cap(&self, k: usize, hp: f64, damage: f64) -> f64 {
        if self.members[k].s.phase > 0 {
            limit(f64::from(hp as f32), damage)
        } else {
            damage
        }
    }

    pub(super) fn vulnerability(&self, j: usize, base: f64) -> f64 {
        self.marks
            .iter()
            .filter(|m| m.target == j)
            .fold(base, |sum, m| sum + m.amount)
    }
}

impl Battle {
    pub fn nether(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].nether.get_or_insert_with(|| {
            self.inferno.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.inferno.members.len() - 1
        });
        &mut self.inferno.members[k].p
    }

    pub fn nether_state(&self, i: usize) -> State {
        self.brains[i]
            .nether
            .map_or(State::default(), |k| self.inferno.members[k].s)
    }

    pub(super) fn tick_nether(&mut self) {
        self.inferno.marks.retain(|m| m.expires > self.tick);
        for k in 0..self.inferno.members.len() {
            let m = &mut self.inferno.members[k];
            let (i, p) = (m.actor, m.p);
            let max = self.health[i].max;
            if !m.initialized {
                m.initialized = true;
                if p.initial > 0. {
                    self.health[i].hp = p.initial.min(max);
                }
                if p.final_defense {
                    self.brains[i].final_defense = true;
                }
            }
            if self.health[i].revival == Some(self.tick) {
                m.s.revived = true;
                m.s.damage = 0.;
                m.s.speed = 0.;
                m.s.reduction = 0.;
                m.s.boost = 0;
                m.s.kill = 0;
                let hp = (max * p.totem_hp).min(max);
                self.health[i].hp = hp;
                self.health[i].revival = None;
                self.health[i].revived = true;
                self.brains[i].target = None;
                self.brains[i].search = 0;
                self.brains[i].cooldown = 0;
                self.events.push(Event::Revive(self.units[i].id, hp));
                continue;
            }
            if self.hp(i) <= 0. {
                continue;
            }
            let hp = self.hp(i);
            let ratio = hp / max;
            let s = &mut self.inferno.members[k].s;
            // Effects are refreshed before natural loss. Attack hooks read live HP afterwards.
            s.damage = low(ratio, p.low, p.damage_rate, p.damage_cap);
            s.reduction = if ratio <= p.critical { p.reduction } else { 0. };
            s.speed = speed(ratio, p.speed, p.zombie_speed, s.zombie)
                + if s.zombie { p.haste } else { 0. };
            s.reduced = s.reduced.saturating_sub(1);
            s.pulse = s.pulse.saturating_sub(1);
            s.kill = s.kill.saturating_sub(1);
            s.boost = s.boost.saturating_sub(1);
            if !self.brains[i].final_defense
                && ((0..self.units.len()).any(|j| self.in_lane(i, j))
                    || self
                        .inferno
                        .awaiting_cleanup
                        .iter()
                        .any(|&j| self.units[i].lane == self.units[j].lane && self.allies(i, j)))
            {
                let m = &mut self.inferno.members[k];
                let s = &mut m.s;
                let rate = if s.zombie { p.zombie_decay } else { p.decay };
                let loss = decay(max, rate, p.hot, p.slow_decay, s.reduced > 0);
                let next = remaining(hp, loss, s.phase > 0).clamp(0., max);
                // Only natural loss feeds Bloodletting. A prepared wave has a fixed threshold.
                if p.blood > 0. && hp > next {
                    s.loss += hp - next;
                    let threshold = max * p.blood;
                    if threshold > 1e-9 {
                        while s.loss + 1e-9 >= threshold {
                            s.loss = (s.loss - threshold).max(0.);
                            m.charge = threshold;
                            s.charges += 1;
                        }
                    }
                }
                self.health[i].hp = next;
                if next <= 0. && !self.nether_transition(k) {
                    self.deaths.push((i, i));
                    self.neutral_death(i);
                }
            }
            let s = &mut self.inferno.members[k].s;
            s.phase = s.phase.saturating_sub(1);
            // EntityBackedTower.isDestroyed synchronizes the entity before the next goal.
            self.health[i].hp = f64::from(self.hp(i) as f32).min(max);
        }
    }

    /// The first lethal hit replaces the form without a death notification.
    pub(super) fn nether_transition(&mut self, k: usize) -> bool {
        let m = &mut self.inferno.members[k];
        let (i, p) = (m.actor, m.p);
        if m.s.zombie {
            if !m.s.used && p.delay > 0 {
                m.s.used = true;
                self.health[i].revival = Some(self.tick + u64::from(p.delay));
            }
            return false;
        }
        m.s.zombie = true;
        m.s.phase = p.phase;
        let hp = self.health[i].max * p.revive.clamp(0.01, 1.);
        self.health[i].hp = hp;
        self.events.push(Event::Revive(self.units[i].id, hp));
        match p.role {
            ZOMBIFIED_PIGLIN => self.ready(i),
            PIGLIN_BRUTE => m.s.boost = p.boost_ticks,
            MAGMA_CUBE..=GHAST => self.nether_area(
                k,
                i,
                p.burst_radius,
                Area::Pulse(self.units[i].stats.damage * p.burst),
            ),
            _ => {}
        }
        true
    }

    fn nether_ratio(&self, i: usize) -> f64 {
        self.hp(i) / self.health[i].max
    }
    fn nether_tank(&self, j: usize, high: f64) -> bool {
        self.brains[j].tank || self.health[j].max >= high
    }

    fn nether_bonus(&self, k: usize) -> f64 {
        let m = &self.inferno.members[k];
        let (i, p, s) = (m.actor, &m.p, m.s);
        let mut bonus = s.damage;
        if s.kill > 0 {
            bonus += p.kill;
        }
        if s.boost > 0 {
            bonus += p.boost;
        }
        if self.village.active() {
            bonus += self.village_smith(i);
        }
        bonus
    }

    fn nether_attack(&self, k: usize, j: usize) -> f64 {
        let m = &self.inferno.members[k];
        let (i, p, s) = (m.actor, &m.p, m.s);
        let mut amount = boost(self.attack_amount(i), self.nether_bonus(k));
        if p.role <= PIGLIN_BRUTE && self.brains[j].sent {
            amount = boost(amount, p.income);
        }
        if p.role == PIGLIN_BRUTE
            && self.nether_ratio(i) <= p.critical
            && self.nether_tank(j, p.high)
        {
            amount = boost(amount, p.tank);
        }
        let ratio = f64::from(self.hp(j) as f32 / self.health[j].max as f32);
        if p.role >= SKELETON && ratio <= p.execute {
            amount = boost(amount, p.execute_bonus);
        }
        if p.role == WITHER {
            if self.health[j].max >= p.high {
                amount = boost(amount, p.giant);
            }
            if s.zombie && ratio <= p.zombie_execute {
                amount = boost(amount, p.zombie_bonus);
            }
        }
        amount
    }

    fn nether_heal(&mut self, k: usize, j: usize, amount: f64) {
        let m = &self.inferno.members[k];
        let (i, p) = (m.actor, &m.p);
        let ratio = self.nether_ratio(i);
        let base = if m.s.zombie { p.zombie_steal } else { p.steal };
        let tank = if p.role == PIGLIN_BRUTE && ratio <= p.critical && self.nether_tank(j, p.high) {
            p.tank_steal
        } else {
            0.
        };
        let rate = steal(
            base,
            low(ratio, p.low, p.steal_rate, p.steal_cap),
            p.steal_bonus,
            tank,
        );
        self.heal(i, amount * rate);
    }

    fn nether_kill(&mut self, k: usize, attempted: f64) {
        let m = &mut self.inferno.members[k];
        if m.p.role <= PIGLIN_BRUTE && m.p.kill > 0. && m.s.kill == 0 {
            m.s.kill = m.p.kill_ticks;
        }
        if m.p.role >= SKELETON && m.s.critical {
            let (i, amount) = (m.actor, attempted * m.p.kill_steal);
            self.heal(i, amount);
        }
    }

    fn nether_deal(&mut self, k: usize, j: usize, amount: f64, kind: DamageType) -> f64 {
        let m = &self.inferno.members[k];
        let outgoing = if m.s.revived {
            boost(amount, m.p.totem_bonus)
        } else {
            amount
        };
        let before = self.hp(j);
        self.hit_as(m.actor, j, outgoing, false, kind);
        (before - self.hp(j)).max(0.)
    }

    fn nether_area(&mut self, k: usize, center: usize, radius: f64, area: Area) {
        if radius <= 0. {
            return;
        }
        let i = self.inferno.members[k].actor;
        let mut targets = std::mem::take(&mut self.inferno.targets);
        self.grid
            .query(self.positions[center], radius, &mut targets);
        for &j in &targets {
            if !self.in_lane(i, j) {
                continue;
            }
            let (amount, kind) = match area {
                Area::Splash(_) if j == center => continue,
                Area::Splash(x) => (x, self.units[i].damage_type),
                Area::Pulse(x) => (boost(x, self.nether_bonus(k)), DamageType::Magic),
                Area::Phase => (
                    self.nether_attack(k, j) * self.inferno.members[k].p.phase_ratio,
                    self.units[i].damage_type,
                ),
            };
            let dealt = self.nether_deal(k, j, amount, kind);
            if !matches!(area, Area::Phase) {
                self.nether_heal(k, j, dealt);
            }
            if self.hp(j) <= 0. {
                self.nether_kill(k, amount);
            }
        }
        self.inferno.targets = targets;
    }

    fn nether_extra(&mut self, k: usize, primary: usize, amount: f64) {
        let m = &self.inferno.members[k];
        let i = m.actor;
        let center = self.positions[i];
        self.grid
            .query(center, m.p.secondary, &mut self.inferno.targets);
        let j = self
            .inferno
            .targets
            .iter()
            .copied()
            .filter(|&j| j != primary && self.in_lane(i, j))
            .min_by(|&a, &b| {
                center
                    .distance_sq(self.positions[a])
                    .total_cmp(&center.distance_sq(self.positions[b]))
            })
            .unwrap_or(primary);
        if self.hp(j) > 0. {
            self.nether_deal(k, j, amount, DamageType::Magic);
            self.nether_heal(k, j, amount);
            if self.hp(j) <= 0. {
                self.nether_kill(k, amount);
            }
        }
    }

    fn nether_mark(&mut self, k: usize, j: usize, slot: u32, amount: f64) {
        let p = &self.inferno.members[k].p;
        if p.duration == 0
            || amount <= 0.
            || self
                .inferno
                .marks
                .iter()
                .any(|m| m.target == j && m.source == k && m.slot == slot)
        {
            return;
        }
        // TimedEffectSet sums sourced effects in Java HashMap iteration order.
        let hash = match slot {
            0 => p.mark0,
            1 => p.mark1,
            2 => p.mark2,
            u32::MAX => p.special,
            _ => slot,
        };
        let bucket = (hash ^ (hash >> 16)) & 15;
        let index = self.inferno.marks.partition_point(|m| m.bucket <= bucket);
        self.inferno.marks.insert(
            index,
            Mark {
                source: k,
                target: j,
                slot,
                bucket,
                expires: self.tick + u64::from(p.duration),
                amount,
            },
        );
    }

    pub(super) fn nether_strike(&mut self, k: usize, j: usize) {
        let m = &self.inferno.members[k];
        let (i, p) = (m.actor, m.p);
        let amount = self.nether_attack(k, j);
        let dealt = self.nether_deal(k, j, amount, self.units[i].damage_type);
        let killed = self.hp(j) <= 0.;
        if dealt > 0. {
            self.relay_hit(i, j, amount);
        }
        let critical = self.nether_ratio(i) <= p.critical;
        self.nether_heal(k, j, amount);
        let s = &mut self.inferno.members[k].s;
        s.attacks += 1;
        s.critical = critical;
        let (zombie, attacks) = (s.zombie, s.attacks);
        if p.role <= PIGLIN_BRUTE && critical {
            s.reduced = s.reduced.max(p.slow_ticks);
        }
        if (HOGLIN..=GHAST).contains(&p.role) {
            let mut radius = p.radius;
            if zombie && p.role <= ZOMBIFIED_PIGLIN {
                radius += p.zombie_radius;
            }
            if p.role == GHAST && self.nether_ratio(i) <= p.low {
                radius += p.low_radius;
            }
            self.nether_area(k, j, radius, Area::Splash(amount * p.splash));
        }
        if (MAGMA_CUBE..=GHAST).contains(&p.role) && critical {
            if self.inferno.members[k].s.pulse == 0 {
                self.nether_area(
                    k,
                    j,
                    p.pulse_radius,
                    Area::Pulse(self.units[i].stats.damage * p.pulse),
                );
                self.inferno.members[k].s.pulse = p.interval;
            }
            if p.every > 0 && attacks.is_multiple_of(p.every) {
                self.nether_extra(k, j, amount * p.extra);
            }
            if p.role == GHAST {
                self.nether_mark(k, j, u32::MAX, p.critical_mark);
            }
        }
        if p.role >= WITHER_SKELETON {
            let s = &mut self.inferno.members[k].s;
            let slot = s.marks % p.stacks.max(1);
            s.marks += 1;
            self.nether_mark(k, j, slot, p.mark + if zombie { p.zombie_mark } else { 0. });
            if p.role == WITHER && critical {
                self.nether_area(k, j, p.cleave_radius, Area::Splash(amount * p.cleave));
                self.nether_mark(k, j, u32::MAX, p.critical_mark);
            }
        }
        if dealt > 0. {
            let m = &mut self.inferno.members[k];
            if m.s.charges > 0 {
                m.s.charges -= 1;
                // Non-basic pulses and blood use resolveOutgoingDamage, including timed bonuses.
                let amount = boost(m.charge, self.nether_bonus(k));
                self.nether_deal(k, j, amount, DamageType::Magic);
            }
            if self.inferno.members[k].s.phase > 0 {
                self.nether_area(k, j, p.phase_radius, Area::Phase);
            }
        }
        if killed {
            self.nether_kill(k, amount);
        }
    }
}
