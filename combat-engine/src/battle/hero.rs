use super::{Battle, DamageType, Effect};
use crate::hero::*;
use crate::spatial::Position;

#[derive(Default)]
pub(super) struct Party {
    members: Vec<Member>,
    enemies: Vec<Enemy>,
    ready: usize,
}
#[derive(Default)]
struct Member {
    i: usize,
    p: Profile,
    s: State,
    previous: Option<usize>,
    focus_count: Option<u32>,
    protection: Effect,
    formation: Effect,
    haste: Effect,
    song: Effect,
    speed: Effect,
    extra: Effect,
    encore: Effect,
}
impl Party {
    pub(super) fn clear(&mut self) {
        self.members.clear();
        self.enemies.clear();
        self.ready = 0;
    }
    fn enemy(&self, i: usize) -> Enemy {
        self.enemies.get(i).copied().unwrap_or(Enemy {
            order: i as u32,
            ..Default::default()
        })
    }
}
impl Member {
    fn speed(&self, tick: u64) -> f64 {
        self.speed.get(tick) + self.encore.get(tick) + self.haste.get(tick)
    }
    fn boost(&self, tick: u64) -> f64 {
        self.song.get(tick) + self.extra.get(tick)
    }
    fn guard(&self, tick: u64) -> f64 {
        self.protection.get(tick) + self.formation.get(tick)
    }
}
impl Battle {
    pub fn hero(&mut self, i: usize) -> &mut Profile {
        let k = *self.brains[i].hero.get_or_insert_with(|| {
            self.party.members.push(Member {
                i,
                ..Default::default()
            });
            self.party.members.len() - 1
        });
        &mut self.party.members[k].p
    }
    pub fn hero_enemy(&mut self, j: usize, income: bool, boss: bool, order: u32) {
        let n = self.party.enemies.len();
        if n <= j {
            self.party
                .enemies
                .extend((n..self.units.len()).map(|slot| Enemy {
                    order: slot as u32,
                    ..Default::default()
                }));
        }
        self.party.enemies[j] = Enemy {
            income,
            boss,
            order,
        };
    }
    pub fn hero_focus(&mut self, i: usize, attackers: Option<u32>) {
        if let Some(k) = self.brains[i].hero {
            self.party.members[k].focus_count = attackers;
        }
    }
    fn hero_group(&self, k: usize, b: &Member) -> bool {
        let m = &self.party.members[k];
        b.p.owner == m.p.owner && self.units[b.i].lane == self.units[m.i].lane
    }
    fn hero_base(&self, k: usize) -> f64 {
        let m = &self.party.members[k];
        boost(self.attack_amount(m.i) + m.p.flat, m.boost(self.tick))
    }
    fn hero_attack(&self, k: usize, target: Option<usize>) -> f64 {
        let m = &self.party.members[k];
        m.p.strike(
            self.hero_base(k),
            self.units[m.i].stats.damage,
            m.s.attacks + 1,
            target.map(|j| (self.party.enemy(j), self.hp(j), self.health[j].max)),
        )
    }
    fn hero_period(&self, k: usize) -> u32 {
        let m = &self.party.members[k];
        let base = if m.p.role == HERO {
            m.p.period
        } else {
            self.units[m.i].stats.interval
        };
        crate::rules::attack_period(base.into(), 1. + m.speed(self.tick), 1) as u32
    }
    pub fn hero_state(&self, i: usize) -> State {
        let Some(k) = self.brains[i].hero else {
            return State {
                slow: self.brains[i].slow.get(self.tick),
                fatigue: self.brains[i].attack_slow.get(self.tick),
                mark: self.brains[i].vulnerable.get(self.tick),
                ..Default::default()
            };
        };
        let m = &self.party.members[k];
        let mut s = m.s;
        s.bonus = m.boost(self.tick);
        s.speed = m.speed(self.tick);
        s.guard = m.guard(self.tick);
        s.power = self.hero_attack(k, None);
        s.interval = self.hero_period(k);
        s.previous = m.previous.map_or(0, |q| self.party.members[q].i as u32 + 1);
        s
    }
    pub(super) fn hero_incoming(&mut self, k: usize, amount: f64) -> f64 {
        let m = &self.party.members[k];
        let (i, p) = (m.i, m.p);
        let count = m.focus_count.unwrap_or_else(|| {
            self.brains
                .iter()
                .enumerate()
                .filter(|(j, b)| self.in_lane(i, *j) && b.target == Some(i))
                .count() as u32
        });
        let f = focus(count.into(), p.focus, p.focus_cap);
        let base = f64::from(amount as f32);
        let after = base * (1. - m.guard(self.tick));
        let mut damage = absorb(after, f, p.armor_guard, p.armor_share());
        if p.role == KNIGHT {
            damage *= 1. - p.guard;
        }
        let s = &mut self.party.members[k].s;
        s.focus = f;
        s.defended += (base - damage).max(0.);
        damage
    }
    pub(super) fn hero_select(&self, k: usize, slots: &[usize]) -> Option<usize> {
        let m = &self.party.members[k];
        if m.p.role == HERO {
            return None;
        }
        let center = self.positions[m.i];
        let crowd = |j: usize| {
            slots
                .iter()
                .filter(|&&a| self.positions[a].distance_sq(self.positions[j]) <= 9.)
                .count()
        };
        slots.iter().copied().min_by(|&a, &b| {
            let (x, y) = (self.party.enemy(a), self.party.enemy(b));
            let role = match m.p.role {
                ARCHER => y
                    .boss
                    .cmp(&x.boss)
                    .then(self.health[b].max.total_cmp(&self.health[a].max)),
                ROGUE => fraction(self.hp(a), self.health[a].max)
                    .total_cmp(&fraction(self.hp(b), self.health[b].max)),
                MAGE => crowd(b).cmp(&crowd(a)),
                _ => std::cmp::Ordering::Equal,
            };
            role.then_with(|| {
                center
                    .distance_sq(self.positions[a])
                    .total_cmp(&center.distance_sq(self.positions[b]))
            })
            .then(x.order.cmp(&y.order))
        })
    }
    fn hero_provider(&self, k: usize, q: usize) -> bool {
        let m = &self.party.members[k];
        let b = &self.party.members[q];
        self.party
            .members
            .iter()
            .enumerate()
            .filter(|(a, t)| {
                t.p.role == m.p.role && self.hero_group(k, t) && (*a != q || m.p.role != KNIGHT)
            })
            .filter(|(_, t)| {
                let radius = if m.p.role == KNIGHT {
                    t.p.shield_radius
                } else {
                    t.p.aura
                };
                let x = self.positions[t.i];
                let y = self.positions[b.i];
                radius > 0.
                    && distance(
                        x.x.floor() - y.x.floor(),
                        x.y.floor() - y.y.floor(),
                        x.z.floor() - y.z.floor(),
                    ) <= square(radius)
            })
            .min_by_key(|(a, t)| (std::cmp::Reverse(t.p.level), *a))
            .is_some_and(|(a, _)| a == k)
    }
    fn hero_support(&mut self, k: usize) {
        let m = &mut self.party.members[k];
        let (p, i) = (m.p, m.i);
        if m.s.cooldown > 0 {
            m.s.cooldown -= 1;
            return;
        }
        m.s.cooldown = 20;
        if p.role == PRIEST {
            m.s.cooldown = p.heal_every.max(1);
            self.hero_heal(k, p.heal, p.heal_guard, p.heal_time, false, 2);
            return;
        }
        if p.role == BARD {
            m.s.pulses += 1;
        }
        let encore = every(m.s.pulses, p.encore_every);
        let r = if p.role == KNIGHT {
            p.shield_radius
        } else {
            p.aura
        };
        if r <= 0. {
            return;
        }
        for q in 0..self.party.members.len() {
            let b = &self.party.members[q];
            if !self.hero_group(k, b)
                || self.hp(b.i) <= 0.
                || self.positions[b.i].distance_sq(self.positions[i]) > square(r)
                || !self.hero_provider(k, q)
            {
                continue;
            }
            let b = &mut self.party.members[q];
            if p.role == KNIGHT {
                b.formation.apply(self.tick, p.shield, p.shield_time);
            } else {
                b.speed.apply(self.tick, p.speed, 40);
                b.song.apply(self.tick, p.song, 40);
                if encore {
                    b.encore.apply(self.tick, p.encore_speed, p.encore_time);
                    b.extra.apply(self.tick, p.encore_damage, p.encore_time);
                }
            }
        }
    }
    fn hero_heal(
        &mut self,
        k: usize,
        amount: f64,
        reduction: f64,
        ticks: u32,
        book: bool,
        cap: usize,
    ) {
        let caster = &self.party.members[k];
        let p = caster.p;
        let center = self.positions[caster.i];
        let mut targets: Vec<_> = self
            .party
            .members
            .iter()
            .enumerate()
            .filter(|(_, m)| {
                let h = &self.health[m.i];
                self.hero_group(k, m)
                    && h.hp > 0.
                    && if book {
                        (h.hp as f32) < (h.max as f32)
                            && center.distance_sq(self.positions[m.i]) <= 96. * 96.
                    } else {
                        h.hp < h.max
                    }
            })
            .map(|(q, m)| {
                let h = &self.health[m.i];
                let ratio = if book {
                    fraction((h.hp as f32).into(), (h.max as f32).into())
                } else {
                    fraction(h.hp, h.max)
                };
                (
                    q,
                    ratio,
                    if book {
                        center.distance_sq(self.positions[m.i])
                    } else {
                        0.
                    },
                )
            })
            .collect();
        targets.sort_by(|a, b| a.1.total_cmp(&b.1).then(a.2.total_cmp(&b.2)));
        for (index, &(q, _, _)) in targets.iter().take(cap).enumerate() {
            let i = self.party.members[q].i;
            let base = if book || index == 0 {
                amount
            } else {
                amount * p.second
            };
            let before = self.hp(i) as f32;
            self.heal(i, base * gain(p.points.into(), p.heal_gain));
            let delta = f64::from(self.hp(i) as f32) - f64::from(before);
            if delta <= 0. {
                continue;
            }
            self.party.members[q]
                .protection
                .apply(self.tick, reduction, ticks);
            self.party.members[k].s.healed += delta;
            self.party.members[k].s.heals += 1;
        }
    }
    pub(super) fn tick_hero(&mut self) {
        let n = self.party.members.len();
        for m in &mut self.party.members[self.party.ready..] {
            let i = m.i;
            self.health[i].hp = m.p.start.min(self.health[i].max);
            m.s.cooldown = m.p.support;
            if m.p.role == HERO {
                self.units[i].stats.range = m.p.range;
                self.units[i].stats.priority = m.p.priority;
            }
        }
        self.party.ready = n;
        for k in 0..n {
            let m = &self.party.members[k];
            if self.hp(m.i) > 0. && matches!(m.p.role, KNIGHT | BARD | PRIEST) {
                self.hero_support(k);
            }
        }
    }
    fn hero_hit(&mut self, k: usize, j: usize, amount: f64, kind: DamageType) -> (bool, bool) {
        let i = self.party.members[k].i;
        let hp = self.hp(j);
        if hp <= 0. {
            return (false, false);
        }
        let kill = self.resolve_hit(i, j, amount, false, kind);
        let dealt = hp - self.hp(j);
        let m = &mut self.party.members[k];
        if dealt > 0. {
            m.s.hits += 1;
            m.s.damage += dealt;
        }
        if kill {
            m.s.deaths += 1;
            if m.p.role == ROGUE {
                m.haste.apply(self.tick, m.p.haste, m.p.haste_time);
            }
        }
        (dealt > 0., kill)
    }
    fn hero_near(&self, k: usize, j: usize) -> Vec<usize> {
        let i = self.party.members[k].i;
        let origin = self.positions[i];
        let mut foes: Vec<_> = (0..self.units.len())
            .filter(|&b| {
                b != j
                    && self.in_lane(i, b)
                    && origin.distance_sq(self.positions[b]) <= square(self.range(i))
            })
            .collect();
        self.hero_sort(&mut foes, origin);
        foes
    }
    fn hero_sort(&self, foes: &mut [usize], origin: Position) {
        foes.sort_by(|&a, &b| {
            origin
                .distance_sq(self.positions[a])
                .total_cmp(&origin.distance_sq(self.positions[b]))
                .then(self.party.enemy(a).order.cmp(&self.party.enemy(b).order))
        });
    }
    fn hero_extras(&mut self, k: usize, j: usize, amount: f64, ratios: &[f64], kind: DamageType) {
        let p = self.party.members[k].p;
        let targets = self.hero_near(k, j);
        for (&t, &r) in targets.iter().zip(ratios) {
            let damage = if p.role == ARCHER {
                pierce(
                    amount,
                    p.archer(self.party.enemy(j)),
                    r,
                    p.archer(self.party.enemy(t)),
                )
            } else {
                amount * r
            };
            self.hero_hit(k, t, p.outgoing(damage), kind);
            self.party.members[k].s.secondary += 1;
        }
    }
    fn hero_splash(&mut self, k: usize, j: usize, radius: f64, amount: f64, kind: DamageType) {
        let m = &self.party.members[k];
        let (p, i) = (m.p, m.i);
        let mut targets = Vec::new();
        self.grid.query(self.positions[j], radius, &mut targets);
        targets.retain(|&t| t != j && self.in_lane(i, t));
        targets.sort_by_key(|&t| self.party.enemy(t).order);
        for t in targets {
            self.hero_hit(k, t, p.outgoing(amount), kind);
            self.party.members[k].s.secondary += 1;
            if p.role == MAGE && self.hp(t) > 0. {
                self.brains[t].slow.apply(self.tick, p.slow, p.slow_time);
            }
        }
    }
    fn hero_weapon(&mut self, k: usize, j: usize, damage: f64, n: u32, kind: DamageType) {
        let p = self.party.members[k].p;
        let (level, s) = (p.skill, p.strength);
        if level == 0 {
            return;
        }
        match p.weapon {
            SWORD => {
                let base = if level >= 5 && every(n, 5) {
                    damage / (2.2 * s)
                } else {
                    damage
                };
                self.hero_extras(k, j, base * s, &[0.5], kind);
                if level >= 3 && every(n, 5) {
                    self.party.members[k]
                        .protection
                        .apply(self.tick, 0.2 * s, 60);
                }
                if level >= 5 && every(n, 5) {
                    self.hero_splash(k, j, 3., base * 0.8 * s, kind);
                }
            }
            GREATSWORD => {
                self.hero_splash(k, j, 2.5, damage * 0.4 * s, kind);
                if level >= 5 && every(n, 4) {
                    self.hero_splash(k, j, 3.5, damage * 1.5 * s, kind);
                }
            }
            LONGBOW => {
                self.hero_extras(k, j, damage * s, &[0.65, 0.4], kind);
                if level >= 3 && every(n, 4) && self.hp(j) > 0. {
                    self.brains[j].vulnerable.apply(self.tick, 0.15 * s, 80);
                }
            }
            STAFF => {
                self.hero_extras(k, j, damage * s, &[0.6, 0.35], kind);
                if level >= 3 && self.hp(j) > 0. {
                    self.brains[j].slow.apply(self.tick, 0.2 * s, 50);
                }
                if level >= 5 && every(n, 6) {
                    self.hero_splash(k, j, 3., damage * 1.8 * s, kind);
                }
            }
            TOME => {
                if every(n, 3) {
                    self.hero_heal(
                        k,
                        20. * p.rate * s,
                        if level >= 3 { 0.1 * s } else { 0. },
                        60,
                        true,
                        1,
                    );
                }
                if level >= 5 && every(n, 6) {
                    self.hero_heal(k, 12. * p.rate * s, 0., 0, true, usize::MAX);
                    self.hero_splash(k, j, 3., damage * 1.2 * s, kind);
                }
            }
            _ => {}
        }
    }
    fn hero_companion(&mut self, k: usize, j: usize, damage: f64, n: u32, kind: DamageType) {
        let p = self.party.members[k].p;
        match p.role {
            KNIGHT if every(n, p.bash_every) && self.hp(j) > 0. => {
                self.brains[j].slow.apply(self.tick, p.bash, p.bash_time);
                self.brains[j]
                    .attack_slow
                    .apply(self.tick, p.bash, p.bash_time);
            }
            ARCHER if every(n, p.pierce_every) => {
                if p.pierce > 0. {
                    self.hero_extras(k, j, damage, &[p.pierce], kind);
                }
                if self.hp(j) > 0. {
                    self.brains[j]
                        .vulnerable
                        .apply(self.tick, p.mark, p.mark_time);
                }
            }
            MAGE => {
                if self.hp(j) > 0. {
                    self.brains[j].slow.apply(self.tick, p.slow, p.slow_time);
                }
                let mut ratio = p.splash;
                let mut radius = p.splash_radius;
                if every(n, p.empower_every) {
                    ratio *= p.empower;
                    radius += p.extend;
                }
                self.hero_splash(k, j, radius, damage * ratio, DamageType::Magic);
            }
            ROGUE if every(n, p.combo_every) && self.hp(j) > 0. && p.combo > 0. => {
                self.hero_hit(k, j, p.outgoing(damage * p.combo), kind);
                self.party.members[k].s.secondary += 1;
            }
            _ => {}
        }
    }
    pub(super) fn hero_strike(&mut self, k: usize, j: usize) {
        let i = self.party.members[k].i;
        self.hero_basic(k, j, true);
        self.brains[i].cooldown = self.hero_period(k);
    }
    fn hero_basic(&mut self, k: usize, j: usize, native: bool) {
        let m = &self.party.members[k];
        let (p, i) = (m.p, m.i);
        let kind = if p.magic {
            DamageType::Magic
        } else {
            DamageType::Physical
        };
        let damage = self.hero_attack(k, Some(j));
        let (hit, _) = self.hero_hit(k, j, p.outgoing(damage), kind);
        if hit && native {
            self.relay_hit(i, j, p.outgoing(damage));
        }
        if !hit && p.role != HERO {
            return;
        }
        self.party.members[k].s.attacks += 1;
        let n = self.party.members[k].s.attacks;
        if p.role == HERO {
            self.hero_weapon(k, j, damage, n, kind);
            if hit && native {
                self.hero_augments(k, j);
            }
        } else {
            self.hero_companion(k, j, damage, n, kind);
        }
    }
    fn hero_augments(&mut self, k: usize, j: usize) {
        self.party.members[k].s.augment += 1;
        let m = &self.party.members[k];
        let (p, i, hit) = (m.p, m.i, m.s.augment);
        if !every(hit, p.joint_every) && !every(hit, p.party_every) && !every(hit, p.slash_every) {
            return;
        }
        let living: Vec<_> = self
            .party
            .members
            .iter()
            .enumerate()
            .filter(|(_, b)| b.p.role != HERO && self.hero_group(k, b) && self.hp(b.i) > 0.)
            .map(|(q, _)| q)
            .collect();
        if every(hit, p.joint_every) && !living.is_empty() {
            let q = m
                .previous
                .and_then(|old| living.iter().copied().find(|&next| next > old))
                .unwrap_or(living[0]);
            self.party.members[k].previous = Some(q);
            let a = self.party.members[q].i;
            let mut candidates = self.hero_near(q, usize::MAX);
            candidates.retain(|&t| self.valid(a, t));
            candidates.sort_by_key(|&t| self.party.enemy(t).order);
            if let Some(t) = self.hero_select(q, &candidates)
                && self.brains[a].asleep == 0
                && (!self.dreams.active() || self.dream_state(a).sleep == 0)
            {
                self.hero_basic(q, t, false);
                self.party.members[k].s.shots += 1;
            }
        }
        let damage = p.outgoing(
            self.hero_base(k) * p.weapon_damage / self.units[i].stats.damage.max(0.01)
                * p.rate
                * p.legend,
        );
        if every(hit, p.party_every) && living.len() >= p.allies as usize {
            // Match DoubleStream.sum's compensated accumulation before adding the hero.
            let (mut sum, mut error) = (0., 0.);
            for &q in &living {
                let term = self.party.members[q].p.outgoing(self.hero_attack(q, None)) - error;
                let total = sum + term;
                error = (total - sum) - term;
                sum = total;
            }
            self.party.members[k].s.party += 1;
            self.hero_augment_area(k, j, (damage + (sum - error)) * p.party_rate, false);
        }
        if every(hit, p.slash_every) {
            self.party.members[k].s.slashes += 1;
            self.hero_augment_area(k, j, damage * p.slash_rate, true);
        }
    }
    fn hero_augment_area(&mut self, k: usize, j: usize, damage: f64, slash: bool) {
        let m = &self.party.members[k];
        let (p, i) = (m.p, m.i);
        let from = self.positions[i];
        let to = self.positions[j];
        let (origin, radius, limit, kind) = if slash {
            (
                from,
                p.length.hypot(p.width / 2.),
                p.slash_limit,
                DamageType::Physical,
            )
        } else {
            (to, p.party_radius, p.party_limit, DamageType::Magic)
        };
        let mut targets = Vec::new();
        self.grid.query(origin, radius, &mut targets);
        let (dx, dz) = (to.x - from.x, to.z - from.z);
        let len = (dx * dx + dz * dz).sqrt();
        let (x, z) = if len < 1e-4 {
            (p.direction_x, p.direction_z)
        } else {
            (dx / len, dz / len)
        };
        targets.retain(|&t| {
            if !self.in_lane(i, t) {
                return false;
            }
            let offset = self.positions[t];
            let (a, b) = (offset.x - from.x, offset.z - from.z);
            !slash || along(a * x + b * z, a * z - b * x, p.length, p.width)
        });
        if targets.len() > limit as usize {
            self.hero_sort(&mut targets, origin);
            targets.truncate(limit as usize);
        } else {
            targets.sort_by_key(|&t| self.party.enemy(t).order);
        }
        for t in targets {
            self.hero_hit(k, t, damage, kind);
        }
    }
}
