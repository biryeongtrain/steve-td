use super::{Battle, DamageType, Effect, Position};
use crate::fox::*;

#[derive(Default)]
pub(super) struct Hunt {
    members: Vec<Fox>,
    slots: Vec<Slot>,
    ready: usize,
    targets: Vec<usize>,
    exploding: bool,
}
#[derive(Default)]
struct Fox {
    actor: usize,
    p: Profile,
    s: State,
    previous: Option<usize>,
    focus: Option<usize>,
    center: Option<Position>,
    buff: Effect,
    native: Vec<usize>,
}
impl Fox {
    fn reset_channel(&mut self) {
        self.focus = None;
        self.s.streak = 0;
        self.s.channel = 0;
        self.s.received = 0.;
    }
}
#[derive(Default)]
struct Slot {
    progress: Option<f64>,
    encounter: Option<u32>,
    income: bool,
    rival: Option<Rival>,
    credit: u32,
    ally: Option<(u32, f64, f64)>,
    explosions: u32,
    vulnerability: Effect,
    fatigue: Effect,
    weakness: Effect,
}

impl Hunt {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.slots.clear();
        self.targets.clear();
        self.ready = 0;
        self.exploding = false;
    }
    fn ensure(&mut self, n: usize) {
        if self.slots.len() < n {
            self.slots.resize_with(n, Slot::default);
        }
    }
    pub(super) fn active(&self) -> bool {
        !self.members.is_empty() || !self.slots.is_empty()
    }
    pub(super) fn capacity(&self, k: usize, max: f64) -> f64 {
        f64::from(max.min(self.members[k].p.entity_cap) as f32).max(1.)
    }
    pub(super) fn weakness(&self, j: usize, now: u64) -> f64 {
        self.slots.get(j).map_or(0., |t| t.weakness.get(now))
    }
    pub(super) fn vulnerability(&self, j: usize, now: u64) -> f64 {
        self.slots.get(j).map_or(0., |t| t.vulnerability.get(now))
    }
    pub(super) fn fatigue(&self, j: usize, now: u64) -> f64 {
        self.slots.get(j).map_or(0., |t| t.fatigue.get(now))
    }
}
impl Battle {
    pub fn fox(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].fox.get_or_insert_with(|| {
            self.hunt.members.push(Fox {
                actor: i,
                ..Default::default()
            });
            self.hunt.members.len() - 1
        });
        &mut self.hunt.members[k].p
    }
    pub fn fox_rival(&mut self, j: usize, p: Rival) {
        self.hunt.ensure(self.units.len());
        self.hunt.slots[j].rival = Some(p);
    }
    pub fn fox_enemy(&mut self, j: usize, progress: f64, income: bool) {
        self.hunt.ensure(self.units.len());
        let slot = &mut self.hunt.slots[j];
        slot.progress = Some(progress);
        slot.income = income;
    }
    /// Minecraft entity sections determine AoE iteration order independently of spawn order.
    pub fn fox_encounter(&mut self, j: usize, order: u32) {
        self.hunt.ensure(self.units.len());
        self.hunt.slots[j].encounter = Some(order);
    }
    fn fox_order(&self, j: usize) -> u32 {
        self.hunt
            .slots
            .get(j)
            .and_then(|t| t.encounter)
            .unwrap_or(j as u32)
    }
    pub fn fox_ally(&mut self, i: usize, owner: u32, ratio: f64, radius: f64) {
        self.hunt.ensure(self.units.len());
        self.hunt.slots[i].ally = Some((owner, ratio, radius));
    }
    pub fn fox_state(&self, i: usize) -> State {
        let mut s = State::default();
        if let Some(k) = self.brains[i].fox {
            let m = &self.hunt.members[k];
            s = m.s;
            s.buff = m.buff.get(self.tick);
            s.bonus = m.p.bonus(s.score);
        }
        if let Some(t) = self.hunt.slots.get(i) {
            s.credited = t.credit;
            s.explosions = t.explosions;
            s.weakness = t.weakness.get(self.tick);
            s.fatigue = t.fatigue.get(self.tick);
            s.taken = t.vulnerability.get(self.tick);
        }
        s
    }
    fn fox_income(&self, j: usize) -> bool {
        self.brains[j].sent || self.hunt.slots.get(j).is_some_and(|t| t.income)
    }
    fn fox_progress(&self, j: usize) -> f64 {
        self.hunt
            .slots
            .get(j)
            .and_then(|t| t.progress)
            .unwrap_or(self.units[j].stats.priority)
    }
    fn fox_owned(&self, k: usize, j: usize) -> bool {
        self.hunt
            .slots
            .get(j)
            .and_then(|t| t.rival)
            .is_some_and(|r| r.player == self.hunt.members[k].p.player)
    }
    fn fox_priority(&self, a: usize, b: usize, strongest: bool) -> usize {
        let key = |j: usize| {
            if strongest {
                self.health[j].max
            } else {
                self.fox_progress(j)
            }
        };
        if key(b)
            .total_cmp(&key(a))
            .then_with(|| {
                self.units[b]
                    .stats
                    .priority
                    .total_cmp(&self.units[a].stats.priority)
            })
            .then_with(|| self.fox_order(a).cmp(&self.fox_order(b)))
            .is_gt()
        {
            b
        } else {
            a
        }
    }
    pub(super) fn fox_forced(&mut self, k: usize, range: f64) -> Option<usize> {
        let m = &self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        let limit = if self.brains[i].final_defense {
            range.min(self.range(i))
        } else {
            range
        };
        self.grid
            .query(self.positions[i], limit, &mut self.candidates);
        let mut rival = None;
        let mut income = None;
        for &j in &self.candidates {
            if !self.valid(i, j) {
                continue;
            }
            if self.fox_owned(k, j) {
                rival = Some(rival.map_or(j, |a| self.fox_priority(a, j, false)));
            } else if p.role == BIG_GAME_TRACKER && self.fox_income(j) {
                income = Some(income.map_or(j, |a| self.fox_priority(a, j, true)));
            }
        }
        rival.or(income)
    }
    pub(super) fn fox_select(&self, k: usize) -> Option<usize> {
        let m = &self.hunt.members[k];
        let i = m.actor;
        if !matches!(m.p.role, TRACKER | BIG_GAME_TRACKER | FIREWORK_PIERCER) {
            return None;
        }
        self.slots
            .iter()
            .copied()
            .filter(|&j| {
                !self.brains[i].final_defense
                    || self.positions[i].distance_sq(self.positions[j])
                        <= self.range(i) * self.range(i)
            })
            .reduce(|a, b| self.fox_priority(a, b, false))
    }
    pub(super) fn fox_incoming(&self, k: usize, amount: f64) -> f64 {
        let m = &self.hunt.members[k];
        let p = m.p;
        let j = m.actor;
        let n = self
            .units
            .iter()
            .enumerate()
            .filter(|(i, unit)| {
                unit.monster
                    && self.hp(*i) > 0.
                    && self.units[j].lane == unit.lane
                    && self.allies(*i, j)
                    && self.brains[*i].target == Some(j)
            })
            .count();
        mitigate(
            f64::from(amount as f32),
            p.reduction,
            focus(n as u32, p.focus_step, p.focus_cap),
        )
    }
    pub(super) fn fox_hurt(&mut self, k: usize, attacker: usize, amount: f64) {
        if amount <= 0. {
            return;
        }
        let m = &mut self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        if p.role == ECHO_FOX {
            m.previous = None;
            m.s.echo = 0;
        }
        if m.s.channel > 0 {
            m.s.received += amount;
            if broken(m.s.received, self.health[i].max, p.break_ratio) {
                m.reset_channel();
            }
        }
        if p.role == SHIELD_BEARER && m.s.shield == 0 && self.in_lane(i, attacker) {
            self.hunt.members[k].s.shield = p.counter_cd;
            let hit = self.fox_special(k, p.counter);
            self.fox_hit(k, attacker, hit, DamageType::Physical, true);
        }
    }
    pub(super) fn fox_explosion(&mut self, i: usize, j: usize) {
        if self.hunt.exploding || self.brains[i].fox.is_some() {
            return;
        }
        let Some((owner, ratio, radius)) = self.hunt.slots.get(i).and_then(|s| s.ally) else {
            return;
        };
        if !self
            .hunt
            .slots
            .get(j)
            .is_some_and(|s| s.rival.is_some_and(|r| r.player == owner))
        {
            return;
        }
        self.hunt.slots[i].explosions += 1;
        self.hunt.exploding = true;
        let mut targets = std::mem::take(&mut self.hunt.targets);
        self.grid.query(self.positions[j], radius, &mut targets);
        for &t in &targets {
            if t != j && self.in_lane(i, t) {
                self.hit_as(
                    i,
                    t,
                    scale(self.health[j].max, ratio),
                    false,
                    DamageType::Magic,
                );
            }
        }
        self.hunt.targets = targets;
        self.hunt.exploding = false;
    }
    fn fox_credit(&mut self, k: usize, j: usize, triggers: bool) {
        if !self.fox_owned(k, j) || self.hunt.slots[j].credit > 0 {
            return;
        }
        let r = self.hunt.slots[j].rival.unwrap();
        let p = self.hunt.members[k].p;
        let i = self.hunt.members[k].actor;
        let triggers = triggers && !p.copy;
        let contest = triggers && p.multiple > 0;
        let points = r
            .points
            .saturating_mul(if contest { p.multiple } else { 1 });
        self.hunt.slots[j].credit = points;
        for other in &mut self.hunt.members {
            if other.p.player == p.player {
                other.s.score = other.s.score.saturating_add(points);
            }
        }
        let m = &mut self.hunt.members[k];
        m.s.earned = m.s.earned.saturating_add(points);
        if triggers {
            if p.adapt {
                m.s.absorbed_hp = absorb(
                    m.s.absorbed_hp,
                    p.base_hp,
                    p.health_cap,
                    self.health[j].max,
                    p.health_ratio,
                );
                m.s.absorbed_power = absorb(
                    m.s.absorbed_power,
                    p.opening,
                    p.damage_cap,
                    self.units[j].stats.damage,
                    p.damage_ratio,
                );
                self.health[i].max = p.base_hp + m.s.absorbed_hp;
            }
            m.s.finale = p.finale_duration;
        }
        let before = self.hp(i);
        let amount = heal(
            before,
            self.health[i].max,
            self.hunt.members[k].s.healed,
            if r.enhanced { p.enhanced } else { p.heal },
            p.heal_cap,
        );
        self.heal(i, amount);
        self.hunt.members[k].s.healed += (self.hp(i) - before).max(0.);
        if contest && self.hp(i) > 0. {
            self.heal(i, self.health[i].max * p.match_heal);
            self.hunt.members[k]
                .buff
                .apply(self.tick, p.match_bonus, p.match_time);
        }
    }
    fn fox_hit(
        &mut self,
        k: usize,
        j: usize,
        amount: f64,
        kind: DamageType,
        triggers: bool,
    ) -> bool {
        let i = self.hunt.members[k].actor;
        let killed = self.resolve_hit(i, j, amount, false, kind);
        if killed {
            self.fox_credit(k, j, triggers);
        }
        killed
    }
    fn fox_special(&self, k: usize, base: f64) -> f64 {
        let m = &self.hunt.members[k];
        m.p.amount(base, m.s) * (1. + m.buff.get(self.tick))
    }
    // Select by distance, breaking ties in the order of the host's entity query.
    // AreaEffectService then visits the selected set in world order. A rival killed
    // mid-pulse changes the score, absorption and buffs of subsequent hits.
    fn fox_area(&mut self, k: usize, center: Position, radius: f64, count: u32) -> Vec<usize> {
        let mut targets = self.fox_near(k, center, radius, count);
        targets.sort_by_key(|&j| self.fox_order(j));
        targets
    }
    fn fox_near(&mut self, k: usize, center: Position, radius: f64, count: u32) -> Vec<usize> {
        let m = &self.hunt.members[k];
        let i = m.actor;
        let mut targets = std::mem::take(&mut self.hunt.targets);
        self.grid.query(center, radius, &mut targets);
        targets.retain(|&j| self.valid(i, j) && !m.native.contains(&j));
        targets.sort_by(|&a, &b| {
            center
                .distance_sq(self.positions[a])
                .total_cmp(&center.distance_sq(self.positions[b]))
                .then_with(|| self.fox_order(a).cmp(&self.fox_order(b)))
        });
        targets.truncate(count as usize);
        targets
    }
    fn fox_finale(&mut self, k: usize, amount: f64) {
        let m = &self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        if p.copy || m.s.finale == 0 || amount <= 0. {
            return;
        }
        let targets = self.fox_near(k, self.positions[i], self.range(i), p.extra);
        let kind = if p.role == SCULK_CORE {
            DamageType::Magic
        } else {
            DamageType::Physical
        };
        for &j in &targets {
            self.fox_hit(k, j, scale(amount, p.secondary), kind, false);
        }
        self.hunt.targets = targets;
    }
    fn fox_line(&mut self, k: usize, j: usize, amount: f64) {
        if self.fox_income(j) {
            return;
        }
        let m = &self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        let start = self.positions[i];
        let end = self.positions[j];
        let range = self.range(i);
        let sq = start.distance_sq(end);
        if sq <= 1e-9 || range <= 0. {
            return;
        }
        let len = sq.sqrt();
        let direction = [
            (end.x - start.x) / len,
            (end.y - start.y) / len,
            (end.z - start.z) / len,
        ];
        let projection = |v: Position| {
            (v.x - start.x) * direction[0]
                + (v.y - start.y) * direction[1]
                + (v.z - start.z) * direction[2]
        };
        let mut targets = std::mem::take(&mut self.hunt.targets);
        self.grid.query(start, range + 0.75, &mut targets);
        targets.retain(|&t| {
            let v = self.positions[t];
            let d = projection(v);
            t != j
                && self.in_lane(i, t)
                && self.units[i].lane == self.units[t].lane
                && !self.fox_income(t)
                && d >= 0.
                && d <= range
                && start.distance_sq(v) - d * d <= 0.5625
        });
        targets.sort_by(|&a, &b| {
            projection(self.positions[a])
                .total_cmp(&projection(self.positions[b]))
                .then_with(|| self.fox_order(a).cmp(&self.fox_order(b)))
        });
        targets.truncate(p.pierce_cap.saturating_sub(1).min(7) as usize);
        for (&t, ratio) in targets.iter().zip(p.line()) {
            self.hunt.members[k].native.push(t);
            self.fox_hit(k, t, scale(amount, ratio), DamageType::Physical, true);
        }
        self.hunt.targets = targets;
    }
    pub(super) fn fox_strike(&mut self, k: usize, j: usize) {
        let m = &mut self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        if p.role == MACE_EXECUTIONER {
            if m.focus != Some(j) {
                m.reset_channel();
                m.focus = Some(j);
            }
            if m.s.channel == 0 {
                m.s.channel = p.focus_time.max(1);
            }
            return;
        }
        if p.role == SCULK_CORE {
            if m.s.pending == 0 {
                m.s.pending = p.delay.max(1);
                m.center = Some(self.positions[j]);
            }
            return;
        }
        let same = m.previous == Some(j);
        let s = m.s;
        let buff = m.buff.get(self.tick);
        let income = self.fox_income(j);
        let base = self.attack_amount(i);
        let mut damage = base * (1. + buff) * p.form / self.units[i].stats.damage.max(0.000_001);
        match p.role {
            FIREWORK_PIERCER => {
                damage *= if income {
                    p.pierce_income
                } else {
                    p.pierce_wave
                };
            }
            BIG_GAME_TRACKER => {
                damage *= if income { p.big_income } else { p.big_wave };
                if income && same {
                    damage *= [1., p.big2, p.big3][s.spyglass.min(2) as usize];
                }
            }
            ECHO_FOX if same => damage *= echo(s.echo, p.echo_max, p.echo_step),
            _ => {}
        }
        let amount = p.amount(damage, s);
        let before = self.hp(j);
        let killed = self.resolve_hit(i, j, amount, false, DamageType::Physical);
        if self.hp(j) >= before {
            return;
        }
        if !p.copy {
            self.relay_hit(i, j, amount);
        }
        self.hunt.members[k].native.clear();
        self.hunt.members[k].native.push(j);
        if p.splash_role() || p.role == BREEZE {
            let (center, radius, count, ratio, kind) = if p.role == BREEZE {
                (
                    self.positions[i],
                    self.range(i),
                    p.breeze,
                    p.breeze_ratio * (1. + buff),
                    DamageType::Magic,
                )
            } else {
                (
                    self.positions[j],
                    p.radius,
                    p.count,
                    if p.role == BASE { p.splash } else { p.evolved },
                    DamageType::Physical,
                )
            };
            let targets = if p.role == BREEZE {
                self.fox_near(k, center, radius, count)
            } else {
                self.fox_area(k, center, radius, count)
            };
            self.hunt.members[k].native.extend_from_slice(&targets);
            for &t in &targets {
                let amount = if p.role == BREEZE {
                    scale(amount, p.breeze_ratio) * (1. + self.hunt.members[k].buff.get(self.tick))
                } else {
                    scale(amount, ratio)
                };
                self.fox_hit(k, t, amount, kind, true);
            }
            self.hunt.targets = targets;
        }
        let m = &mut self.hunt.members[k];
        m.previous = (!killed).then_some(j);
        match p.role {
            GOLDEN_FANG => {
                m.s.golden = if killed {
                    0
                } else if !same {
                    1
                } else {
                    s.golden + 1
                };
                if m.s.golden >= p.golden.max(1) {
                    m.s.golden = 0;
                    self.fox_hit(
                        k,
                        j,
                        scale(amount, p.golden_ratio),
                        DamageType::Physical,
                        true,
                    );
                }
            }
            FIREWORK_PIERCER => self.fox_line(k, j, amount),
            BIG_GAME_TRACKER => {
                m.s.spyglass = if killed || !income {
                    0
                } else if same {
                    (s.spyglass + 1).min(2)
                } else {
                    1
                }
            }
            ECHO_FOX => {
                m.s.echo = if killed {
                    0
                } else {
                    (if same { s.echo + 1 } else { 1 }).min(p.echo_max)
                }
            }
            _ => {}
        }
        self.fox_finale(k, amount);
        if killed {
            self.fox_credit(k, j, true);
        }
    }
    fn fox_mace(&mut self, k: usize) {
        let m = &self.hunt.members[k];
        let Some(j) = m.focus else {
            return;
        };
        let (i, p) = (m.actor, m.p);
        if !self.in_lane(i, j)
            || self.positions[i].distance_sq(self.positions[j]) > self.range(i) * self.range(i)
            || self.brains[i]
                .target
                .is_some_and(|target| target != j && self.hp(target) > 0.)
        {
            self.hunt.members[k].reset_channel();
            return;
        }
        let m = &mut self.hunt.members[k];
        if m.s.channel == 0 {
            return;
        }
        m.s.channel -= 1;
        if m.s.channel > 0 {
            return;
        }
        m.native.clear();
        m.native.push(j);
        let base = p.form * p.streak(m.s.streak);
        let amount = self.fox_special(k, base);
        let hp = self.hp(j);
        let killed = self.fox_hit(k, j, amount, DamageType::Physical, true);
        if hp > self.hp(j) {
            self.hunt.members[k].s.strikes += 1;
            let targets = self.fox_area(k, self.positions[j], p.sweep_radius, p.sweep_count);
            self.hunt.members[k].native.extend_from_slice(&targets);
            for &t in &targets {
                self.fox_hit(
                    k,
                    t,
                    self.fox_special(k, scale(base, p.sweep)),
                    DamageType::Physical,
                    true,
                );
            }
            self.hunt.targets = targets;
            self.fox_finale(k, amount);
        }
        if killed || hp <= self.hp(j) {
            self.hunt.members[k].reset_channel();
        } else {
            let m = &mut self.hunt.members[k];
            m.s.streak = (m.s.streak + 1).min(4);
            m.s.received = 0.;
        }
    }
    fn fox_blast(&mut self, k: usize) {
        let m = &mut self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        if m.s.pending == 0 {
            return;
        }
        m.s.pending -= 1;
        if m.s.pending > 0 {
            return;
        }
        let Some(center) = m.center.take() else {
            return;
        };
        m.s.blasts += 1;
        m.native.clear();
        let targets = self.fox_area(k, center, p.blast, p.blast_limit);
        self.hunt.members[k].native.extend_from_slice(&targets);
        for &j in &targets {
            self.fox_hit(k, j, self.fox_special(k, p.form), DamageType::Magic, true);
        }
        if !targets.is_empty() {
            self.fox_finale(k, self.fox_special(k, p.form));
        }
        self.hunt.targets = targets;
        // A fractional max can round down in LivingEntity.getMaxHealth even below the attribute cap.
        let capacity = self.hunt.capacity(k, self.health[i].max);
        let h = &mut self.health[i];
        let amount = recoil(h.hp, h.max, p.recoil, p.floor);
        if amount > 0. {
            h.hp = if h.hp > capacity + 1e-9 {
                (h.hp - amount).max(0.)
            } else {
                f64::from((h.hp as f32 - amount as f32).max(0.))
            };
            if h.hp == 0. {
                self.deaths.push((i, i));
                let id = self.units[i].id;
                self.events.push(super::Event::Death {
                    source: id,
                    victim: id,
                });
            }
        }
    }
    fn fox_support(&mut self, k: usize) {
        let m = &self.hunt.members[k];
        let (i, p) = (m.actor, m.p);
        if !p.team {
            return;
        }
        let now = self.tick - 1;
        let due = |offset: u32, period: u32| {
            period > 0 && (now + u64::from(offset)).is_multiple_of(u64::from(period))
        };
        if p.heal_count > 0 && due(p.heal_offset, p.heal_interval) {
            let mut targets = std::mem::take(&mut self.hunt.targets);
            targets.clear();
            for (l, other) in self.hunt.members.iter().enumerate() {
                let j = other.actor;
                if l != k
                    && self.allies(i, j)
                    && other.p.player == p.player
                    && self.hp(j) > 0.
                    && self.hp(j) < self.health[j].max
                    && self.positions[i].distance_sq(self.positions[j])
                        <= p.heal_radius * p.heal_radius
                {
                    targets.push(l);
                }
            }
            let ratio = |l: usize| {
                let j = self.hunt.members[l].actor;
                self.hp(j) / self.health[j].max.max(1.)
            };
            targets.sort_by(|&a, &b| {
                ratio(a).total_cmp(&ratio(b)).then_with(|| {
                    self.hunt.members[a]
                        .p
                        .order
                        .cmp(&self.hunt.members[b].p.order)
                })
            });
            for &l in targets.iter().take(p.heal_count as usize) {
                let j = self.hunt.members[l].actor;
                self.heal(j, self.health[j].max * p.heal_ratio);
                self.hunt.members[k].s.restores += 1;
            }
            self.hunt.targets = targets;
        }
        if p.role == OMINOUS_HEXER && due(p.scan_offset, p.interval) {
            for j in 0..self.units.len() {
                if self.units[j].monster && self.hp(j) > 0. && self.allies(i, j) {
                    let slot = &mut self.hunt.slots[j];
                    slot.weakness.apply(self.tick, p.weaken, p.duration);
                    slot.fatigue.apply(self.tick, p.fatigue, p.duration);
                    slot.vulnerability
                        .apply(self.tick, p.vulnerable, p.duration);
                }
            }
        }
    }
    pub(super) fn tick_foxes(&mut self) {
        if self.hunt.members.is_empty() {
            return;
        }
        self.hunt.ensure(self.units.len());
        let n = self.hunt.members.len();
        for m in &mut self.hunt.members[self.hunt.ready..] {
            let p = m.p;
            let h = &mut self.health[m.actor];
            if p.start > 0. {
                h.hp = p.start.min(h.max);
            }
            m.s.score = p.score;
        }
        self.hunt.ready = n;
        for k in 0..n {
            let m = &mut self.hunt.members[k];
            m.s.shield = m.s.shield.saturating_sub(1);
            m.s.finale = m.s.finale.saturating_sub(1);
            if self.health[m.actor].hp <= 0. {
                continue;
            }
            match m.p.role {
                MACE_EXECUTIONER => self.fox_mace(k),
                SCULK_CORE => self.fox_blast(k),
                _ => {}
            }
            self.fox_support(k);
        }
    }
}
