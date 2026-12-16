use super::{Battle, Stats};
use crate::gamble::{self, BETTOR, DICE, Effects, Form, Profile, SLOTS, State, TABLE};
use crate::rules::DamageType;
use crate::spatial::Position;

#[derive(Default)]
pub(super) struct Casino {
    members: Vec<Member>,
    initialized: usize,
}
impl Casino {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.initialized = 0;
    }
}

#[derive(Default)]
struct Member {
    actor: usize,
    base: Stats,
    at: Position,
    p: Profile,
    s: State,
    form: Form,
    raw: f64,
    share: f64,
    effects: Effects,
    linked: Vec<usize>,
}

impl Battle {
    pub fn gamble(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].gamble.get_or_insert_with(|| {
            self.casino.members.push(Member {
                actor: i,
                base: self.units[i].stats,
                at: self.positions[i],
                ..Default::default()
            });
            self.casino.members.len() - 1
        });
        &mut self.casino.members[k].p
    }

    pub fn gamble_state(&self, i: usize) -> State {
        if let Some(k) = self.brains[i].gamble {
            self.casino.members[k].s
        } else if !self.casino.members.is_empty() {
            let b = &self.brains[i];
            State {
                armor: b.armor_loss.get(self.tick),
                slow: b.attack_slow.get(self.tick),
                weaken: b.weaken.get(self.tick),
                ..Default::default()
            }
        } else {
            State::default()
        }
    }

    fn prepare_bet(&mut self, k: usize) {
        let m = &mut self.casino.members[k];
        let i = m.actor;
        let p = m.p;
        let mut s = State::default();
        let mut hp = m.base.health;
        if p.role == BETTOR {
            let (account, form, rank) = p.prepare(m.base);
            m.form = form;
            s.form = rank.into();
            s.score = account.score;
            s.bets = account.bets;
            s.charges = account.charges;
            s.insured = account.insured;
            [s.health_delta, s.damage_delta, s.range_delta, s.magic_delta] = account.deltas;
            self.units[i].stats.interval = form.interval;
            hp = gamble::resolved(form.hp, s.health_delta);
        } else {
            self.units[i].stats.range = 0.;
            self.units[i].stats.speed = 0.;
            m.form.hp = m.base.health;
            if p.role == TABLE {
                let Some(bonus) = p.table(&mut s) else {
                    // Losing a preparation bet removes the table before combat, without triggering onDeath.
                    self.health[i].hp = 0.;
                    self.health[i].max = 0.;
                    m.s = s;
                    return;
                };
                hp += bonus;
                m.form.hp = hp;
            } else {
                m.effects = p.roll(&mut s);
            }
        }
        s.hp = hp;
        m.s = s;
        self.health[i].max = hp;
        self.health[i].hp = if p.initial_hp > 0. {
            p.initial_hp.min(hp)
        } else {
            hp
        };
    }

    fn link_gamble(&mut self, k: usize) {
        let m = &self.casino.members[k];
        let p = m.p;
        if !matches!(p.role, DICE | SLOTS) {
            return;
        }
        let spectator = p.role == SLOTS;
        let at = m.at;
        let mut candidates = self
            .casino
            .members
            .iter()
            .enumerate()
            .filter(|(_, t)| {
                t.p.owner == p.owner
                    && self.hp(t.actor) > 0.
                    && self.allies(m.actor, t.actor)
                    && self.units[m.actor].lane == self.units[t.actor].lane
                    && (t.p.role == BETTOR || !spectator && t.p.role == TABLE)
                    && (!spectator || (t.s.links as usize) < p.support.links)
                    && t.at.distance_sq(at) <= m.base.range * m.base.range
            })
            .map(|(n, _)| n)
            .collect::<Vec<_>>();
        if spectator {
            candidates.sort_by(|&a, &b| {
                let a = &self.casino.members[a];
                let b = &self.casino.members[b];
                b.s.score
                    .total_cmp(&a.s.score)
                    .then_with(|| at.distance_sq(a.at).total_cmp(&at.distance_sq(b.at)))
                    .then_with(|| a.at.x.total_cmp(&b.at.x))
                    .then_with(|| a.at.y.total_cmp(&b.at.y))
                    .then_with(|| a.at.z.total_cmp(&b.at.z))
            });
            candidates.truncate(1);
            for &n in &candidates {
                self.casino.members[n].s.links += 1;
            }
        }
        self.casino.members[k].s.links = candidates.len() as u32;
        for &n in &candidates {
            self.casino.members[n].linked.push(k);
        }
    }

    fn refresh_bettor(&mut self, k: usize) {
        let m = &self.casino.members[k];
        if !matches!(m.p.role, BETTOR | TABLE) || self.hp(m.actor) <= 0. {
            return;
        }
        let mut totals = Effects::default();
        for &n in &m.linked {
            let donor = &self.casino.members[n];
            if self.hp(donor.actor) <= 0. {
                continue;
            }
            for (sum, value) in totals.positive.iter_mut().zip(donor.effects.positive) {
                *sum += value;
            }
            for (sum, value) in totals.negative.iter_mut().zip(donor.effects.negative) {
                *sum += value;
            }
        }
        let m = &mut self.casino.members[k];
        let s = &mut m.s;
        let p = m.p;
        let i = m.actor;
        let a = totals.positive;
        let b = totals.negative;
        let health = &mut self.health[i];
        s.hp = (gamble::resolved(m.form.hp, s.health_delta) * (1. + p.bonus_health) + a[3] - b[3])
            .max(1.);
        health.hp = (health.hp + (s.hp - health.max).max(0.)).min(s.hp);
        health.max = s.hp;
        s.regen = a[1] - b[1];
        if p.role == BETTOR {
            let base = (m.form.damage + p.added_damage) * (1. + p.bonus_damage) + a[2] - b[2];
            let magic = gamble::mixed(
                m.form.magic,
                p.bonus_damage,
                a[4] + p.base_magic_bonus,
                s.magic_delta,
            );
            let total = (base.max(0.) + s.damage_delta).max(0.) + magic;
            let share = gamble::share(base + s.damage_delta, magic);
            s.physical = total * (1. - share);
            s.magic = total * share;
            m.raw = total;
            m.share = share;
            s.range = (gamble::resolved(m.form.range, s.range_delta)
                * (1. + p.bonus_range).max(0.01)
                + a[0]
                - b[0])
                .max(0.);
            self.units[i].stats.range = s.range;
        }
    }

    pub(super) fn tick_gamble(&mut self) {
        let first = self.casino.initialized;
        let count = self.casino.members.len();
        for k in first..count {
            self.prepare_bet(k);
        }
        for k in first..count {
            self.link_gamble(k);
        }
        if count != first {
            for k in 0..count {
                self.refresh_bettor(k);
            }
            self.casino.initialized = count;
        }
        for m in &self.casino.members {
            let hp = &mut self.health[m.actor];
            hp.hp = f64::from(hp.hp as f32).min(hp.max);
        }
    }
    pub(super) fn gamble_regen(&mut self) {
        for m in &self.casino.members {
            let hp = &mut self.health[m.actor];
            if hp.hp > 0. && (m.s.regen > 0. || (m.s.regen < 0. && hp.hp > 1.)) {
                hp.hp = (hp.hp + m.s.regen / 20.).max(1.).min(hp.max);
            }
        }
    }

    fn gamble_hit(&mut self, i: usize, j: usize, damage: f64, share: f64) -> bool {
        let hp = self.hp(j);
        self.hit_as(i, j, damage * (1. - share), false, DamageType::Physical);
        if self.hp(j) > 0. {
            self.hit_as(i, j, damage * share, false, DamageType::Magic);
        }
        self.hp(j) < hp
    }
    pub(super) fn gamble_strike(&mut self, k: usize, j: usize) {
        let m = &self.casino.members[k];
        let p = m.p;
        if p.role != BETTOR {
            return;
        }
        let (i, raw, share, radius) = (m.actor, m.raw, m.share, m.form.splash);
        let at = self.positions[j];
        let dealt = self.gamble_hit(i, j, raw, share);
        if dealt {
            self.relay_hit(i, j, raw);
        }
        if radius > 0. && p.splash_ratio > 0. {
            let mut targets = Vec::new();
            self.grid.query(at, radius, &mut targets);
            for x in targets {
                if x != j && self.in_lane(i, x) {
                    self.gamble_hit(i, x, raw * p.splash_ratio, share);
                }
            }
        }
        let m = &mut self.casino.members[k];
        if dealt && m.s.charges > 0 && p.jackpot_limit > 0 {
            m.s.charges -= 1;
            m.s.discharged += 1;
            for x in self
                .nearest_in_lane(i, at, p.jackpot_radius)
                .into_iter()
                .take(p.jackpot_limit)
            {
                self.gamble_hit(i, x, raw * p.jackpot_ratio, share);
            }
        }
    }
    pub(super) fn gamble_death(&mut self, k: usize) {
        let m = &self.casino.members[k];
        if matches!(m.p.role, DICE | SLOTS) {
            for n in 0..self.casino.members.len() {
                if !self.casino.members[n].linked.contains(&k) {
                    continue;
                }
                if self.casino.members[k].p.role == SLOTS {
                    let s = &mut self.casino.members[n].s;
                    s.links = s.links.saturating_sub(1);
                }
                self.refresh_bettor(n);
            }
            self.casino.members[k].s.links = 0;
            return;
        }
        if m.p.role != TABLE {
            return;
        }
        let p = m.p.poker;
        let i = m.actor;
        let damage = self.health[i].max
            * if p.saved_bet || p.wager > 0 {
                p.upgraded_ratio
            } else {
                p.death_ratio
            };
        let mask = m.s.debuffs;
        let targets = self.nearest_in_lane(i, self.positions[i], p.death_radius);
        for &j in &targets {
            let b = &mut self.brains[j];
            for (bit, effect) in [
                (1, &mut b.weaken),
                (2, &mut b.attack_slow),
                (4, &mut b.armor_loss),
            ] {
                if mask & bit != 0 {
                    effect.apply(self.tick, p.debuff, p.debuff_ticks);
                }
            }
        }
        for j in targets {
            self.hit_as(i, j, damage, false, DamageType::Magic);
        }
    }
}
