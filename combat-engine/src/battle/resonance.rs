use super::{Battle, DamageType, Effect};
use crate::resonance::*;

#[derive(Default)]
pub(super) struct Formation {
    members: Vec<Member>,
    captured: usize,
    due: Vec<usize>,
    targets: Vec<usize>,
}

#[derive(Default)]
struct Member {
    actor: usize,
    p: Profile,
    s: State,
    protection: Effect,
}

impl Formation {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.due.clear();
        self.targets.clear();
        self.captured = 0;
    }
    pub(super) fn interval(&self, k: usize) -> u32 {
        self.members[k].s.period
    }
    pub(super) fn incoming(&self, k: usize, amount: f64, tick: u64) -> f64 {
        let m = &self.members[k];
        let hit = f64::from(amount as f32) * (1. - m.protection.get(tick));
        mitigate(hit, m.p.reduction(m.s.level))
    }
}

impl Battle {
    pub fn resonance(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].resonance.get_or_insert_with(|| {
            self.formation.members.push(Member {
                actor: i,
                ..Default::default()
            });
            self.formation.members.len() - 1
        });
        &mut self.formation.members[k].p
    }

    pub fn resonance_state(&self, i: usize) -> State {
        let mut out = State::default();
        if let Some(k) = self.brains[i].resonance {
            let m = &self.formation.members[k];
            out = m.s;
            out.protect = m.protection.get(self.tick);
        }
        out.fatigue = self.brains[i].attack_slow.get(self.tick);
        out
    }

    fn resonance_group(&self, k: usize, l: usize) -> bool {
        let a = &self.formation.members[k];
        let b = &self.formation.members[l];
        a.p.player == b.p.player
            && self.units[a.actor].lane == self.units[b.actor].lane
            && self.allies(a.actor, b.actor)
    }

    fn apply_links(&mut self, k: usize, count: u32) {
        let m = &mut self.formation.members[k];
        m.s.links = count;
        m.s.level = m.p.tier(count);
        let h = &mut self.health[m.actor];
        let max = m.p.base * (1. + m.p.bonus(count, m.p.health_bonus));
        if h.max != max {
            h.hp = rescale(h.hp, h.max, max).clamp(0., max);
            h.max = max;
        }
    }

    // Link order is placement order. A death or move after capture leaves the wave snapshot intact.
    fn capture_resonance(&mut self) {
        let end = self.formation.members.len();
        let start = self.formation.captured;
        if start == end {
            return;
        }
        for m in &mut self.formation.members[start..] {
            let h = &mut self.health[m.actor];
            if m.p.base <= 0. {
                m.p.base = h.max;
            }
            if m.p.previous > 0. {
                h.max = m.p.previous;
            }
            if m.p.initial > 0. {
                h.hp = m.p.initial.min(h.max);
            }
            m.s.pulse = m.p.initial_pulse;
        }
        let mut links = vec![Vec::new(); end];
        for (k, linked) in links.iter_mut().enumerate().skip(start) {
            let p = &self.formation.members[k].p;
            linked.extend(
                (0..end)
                    .filter(|&l| {
                        let m = &self.formation.members[l];
                        self.hp(m.actor) > 0.
                            && self.resonance_group(k, l)
                            && p.role != m.p.role
                            && f64::from(p.distance(&m.p)) <= p.link_range()
                    })
                    .take(p.limit as usize),
            );
            self.apply_links(k, linked.len() as u32);
        }

        // Select one receiver per owner from the unmodified link counts.
        let mut receivers = std::collections::BTreeMap::new();
        for (k, m) in self.formation.members.iter().enumerate().skip(start) {
            if m.p.friend {
                let key = (m.s.links, m.p.order, k);
                let best = receivers.entry(m.p.player).or_insert(key);
                *best = (*best).min(key);
            }
        }
        for &(_, _, k) in receivers.values() {
            let linked = &links[k];
            let m = &self.formation.members[k];
            let p = &m.p;
            let best = (0..end)
                .filter(|&l| {
                    let other = &self.formation.members[l];
                    self.hp(other.actor) > 0.
                        && self.resonance_group(k, l)
                        && other.p.role != p.role
                        && !linked.contains(&l)
                })
                .min_by_key(|&l| {
                    let other = &self.formation.members[l];
                    (
                        std::cmp::Reverse(other.s.links),
                        p.distance(&other.p),
                        other.p.order,
                    )
                });
            if let Some(l) = best {
                self.apply_links(k, (m.s.links + 1).min(p.limit));
                self.formation.members[k].s.friend = Some(self.formation.members[l].actor);
            }
        }

        for k in start..end {
            let m = &self.formation.members[k];
            let (mut speed, mut damage) = (0.0_f64, 0.0_f64);
            for (l, other) in self.formation.members.iter().enumerate() {
                if k == l
                    || other.s.level < 2
                    || !self.resonance_group(k, l)
                    || self.hp(other.actor) <= 0.
                {
                    continue;
                }
                let p = &other.p;
                let distance = f64::from(m.p.distance(p));
                let core = other.s.level >= 3;
                if p.role == AMPLIFY && distance <= p.bloom_range {
                    speed = speed.max(if core { p.bloom_aura3 } else { p.bloom_aura2 });
                } else if p.role == FROST && distance <= p.ice_range {
                    damage = damage.max(if core { p.ice_aura3 } else { p.ice_aura2 });
                }
            }
            let m = &mut self.formation.members[k];
            m.s.aura_damage = damage;
            m.s.aura_speed = speed;
            m.s.period = period(
                self.units[m.actor].stats.interval,
                speed,
                m.p.personal_speed(m.s.level),
            );
        }
        self.formation.captured = end;
    }

    pub(super) fn tick_resonance(&mut self) {
        self.capture_resonance();
        let mut due = std::mem::take(&mut self.formation.due);
        due.clear();
        for (k, m) in self.formation.members.iter_mut().enumerate() {
            if self.health[m.actor].hp <= 0. || m.p.period == 0 {
                continue;
            }
            let n = cycle(self.tick, m.p.period);
            if n > m.s.cycle {
                m.s.cycle = n;
                due.push(k);
            }
        }
        due.sort_by_key(|&k| {
            let m = &self.formation.members[k];
            (
                m.p.player,
                self.units[m.actor].lane,
                std::cmp::Reverse(m.s.level),
                m.p.order,
            )
        });
        let mut group = None;
        let mut count = 0;
        for &k in &due {
            let m = &self.formation.members[k];
            let i = m.actor;
            let key = Some((m.p.player, self.units[i].lane));
            if key != group {
                group = key;
                count = 0;
            }
            count += 1;
            if count > m.p.maximum || self.brains[i].asleep > 0 {
                continue;
            }
            let at = self.positions[i];
            self.grid
                .query(at, self.units[i].stats.range, &mut self.formation.targets);
            let best = self
                .formation
                .targets
                .iter()
                .copied()
                .filter(|&j| self.in_lane(i, j))
                .min_by(|&a, &b| self.compare_nearby(at, a, b));
            if let Some(j) = best {
                self.formation.members[k].s.cycles += 1;
                self.resonance_strike(k, j, false);
            }
        }
        self.formation.due = due;
        // PlayerLane.syncTowerStates reads float entity HP after cycle attacks.
        for m in &self.formation.members {
            let h = &mut self.health[m.actor];
            h.hp = f64::from(h.hp as f32).min(h.max);
        }
    }

    pub(super) fn compare_nearby(
        &self,
        center: super::Position,
        a: usize,
        b: usize,
    ) -> std::cmp::Ordering {
        let key = |i: usize| {
            let id = self.units[i].uuid;
            ((id >> 64) as i64, id as i64)
        };
        center
            .distance_sq(self.positions[a])
            .total_cmp(&center.distance_sq(self.positions[b]))
            .then_with(|| key(a).cmp(&key(b)))
    }

    fn resonance_slow(&mut self, j: usize, slow: f64, fatigue: f64, duration: u32) {
        self.brains[j].slow.apply(self.tick, slow, duration);
        self.brains[j]
            .attack_slow
            .apply(self.tick, fatigue, duration);
    }

    fn resonance_area(&mut self, k: usize, j: usize, area: Area, amount: f64) {
        let m = &self.formation.members[k];
        let (i, p) = (m.actor, m.p);
        let (radius, ratio) = match area {
            Area::Splash if m.s.level == 2 => (p.radius2, p.splash2),
            Area::Splash => (p.radius3, p.splash3),
            Area::Wave => (p.wave_radius, p.wave_damage),
            Area::Ice => (p.ice_radius, p.ice_damage),
            Area::Harmony => (p.harmony_radius, p.harmony_ratio),
        };
        if radius <= 0. {
            return;
        }
        let at = self.positions[j];
        let mut targets = std::mem::take(&mut self.formation.targets);
        self.grid.query(at, radius, &mut targets);
        targets.retain(|&t| self.in_lane(i, t) && (!matches!(area, Area::Splash) || t != j));
        if matches!(area, Area::Harmony) && targets.len() > p.harmony_limit as usize {
            targets.sort_by(|&a, &b| self.compare_nearby(at, a, b));
            targets.truncate(p.harmony_limit as usize);
        }
        for &t in &targets {
            self.hit_as(i, t, power(amount, ratio), false, DamageType::Magic);
            if matches!(area, Area::Ice) {
                self.resonance_slow(t, p.pulse_slow, p.pulse_fatigue, p.pulse_ticks);
            }
        }
        self.formation.targets = targets;
    }

    fn bloom_protect(&mut self, k: usize) {
        let m = &self.formation.members[k];
        let (i, p) = (m.actor, m.p);
        let at = self.positions[i];
        let heal = power(self.units[i].stats.damage, p.heal);
        for l in 0..self.formation.members.len() {
            let j = self.formation.members[l].actor;
            if self.hp(j) > 0.
                && self.resonance_group(k, l)
                && at.distance_sq(self.positions[j]) <= p.bloom_radius * p.bloom_radius
            {
                self.heal(j, heal);
                self.formation.members[l]
                    .protection
                    .apply(self.tick, p.protect, p.protect_ticks);
            }
        }
    }

    pub(super) fn resonance_strike(&mut self, k: usize, j: usize, triggers: bool) {
        let m = &self.formation.members[k];
        let (i, p, s) = (m.actor, m.p, m.s);
        let focus = match (p.role, s.level) {
            (FOCUS, 2) => p.damage2,
            (FOCUS, 3) => p.damage3,
            _ => 0.,
        };
        let slowed = self.slow(j) > 0. || self.brains[j].attack_slow.get(self.tick) > 0.;
        let base = self.attack_amount(i)
            * if self.village.active() {
                1. + self.village_smith(i)
            } else {
                1.
            };
        let amount = damage(
            base,
            focus,
            if slowed { s.aura_damage } else { 0. },
            p.bonus(s.links, p.damage_bonus),
        );
        let before = self.hp(j);
        self.hit(i, j, amount, false);
        let dealt = self.hp(j) < before;
        if triggers && dealt {
            self.relay_hit(i, j, amount);
        }
        if s.level == 0 {
            return;
        }
        match p.role {
            WAVE if s.level >= 2 => self.resonance_area(k, j, Area::Splash, amount),
            FROST => {
                let (slow, fatigue, ticks) = match s.level {
                    1 => (p.ice1, p.fatigue1, p.ice_duration1),
                    2 => (p.ice2, p.fatigue2, p.ice_duration2),
                    _ => (p.ice3, p.fatigue3, p.ice_duration3),
                };
                self.resonance_slow(j, slow, fatigue, ticks);
            }
            _ => {}
        }
        if s.level >= 3 {
            let counter = charge(s.pulse, p.pulse_period());
            self.formation.members[k].s.pulse = counter;
            if counter == 0 {
                match p.role {
                    FOCUS => self.hit_as(i, j, power(amount, p.strike), false, DamageType::Magic),
                    WAVE => self.resonance_area(k, j, Area::Wave, amount),
                    FROST => self.resonance_area(k, j, Area::Ice, amount),
                    AMPLIFY => self.bloom_protect(k),
                    _ => {}
                }
            }
        }
        if triggers && dealt && p.harmony_every > 0 && s.level >= p.cap {
            let m = &mut self.formation.members[k];
            m.s.harmony = charge(m.s.harmony, p.harmony_every);
            if m.s.harmony == 0 {
                m.s.bursts += 1;
                self.resonance_area(k, j, Area::Harmony, amount);
            }
        }
    }
}

#[derive(Clone, Copy)]
enum Area {
    Splash,
    Wave,
    Ice,
    Harmony,
}
