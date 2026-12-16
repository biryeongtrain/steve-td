//! Ordered spell input. The server supplies world-dependent positions; the headless driver
//! uses the nearest visible enemy and an unobstructed ray in a flat lane.
use super::{Battle, Event};
use crate::demon::{self, Aim, Cast, Effect, Spell};
use crate::rules::DamageType;
use crate::spatial::Position;

#[derive(Clone, Copy)]
struct Pending {
    cast: Cast,
    origin: Position,
    next: u64,
    end: u64,
    index: i32,
    count: i32,
}

pub(super) struct Lord {
    pub(super) actor: usize,
    ready: [u64; 13],
    casts: Vec<Cast>,
    pending: [Option<Pending>; 4],
    companion: Option<usize>,
    dismiss: u64,
    auto: Vec<Spell>,
    pub(super) shield: f64,
    expires: u64,
    last: usize,
    cast_count: u64,
}

impl Battle {
    pub fn lord(&mut self, actor: usize, companion: Option<usize>) {
        if self.brains[actor].lord.is_some() {
            return;
        }
        let slot = self.lords.len();
        self.brains[actor].lord = Some(slot);
        if let Some(j) = companion {
            self.health[j].hp = 0.0;
            self.health[j].revival = None;
        }
        self.lords.push(Lord {
            actor,
            companion,
            ready: [0; 13],
            casts: Vec::new(),
            pending: [None; 4],
            auto: Vec::new(),
            dismiss: 0,
            shield: 0.0,
            expires: 0,
            last: 0,
            cast_count: 0,
        });
    }

    pub fn auto_spell(&mut self, actor: usize, spell: Spell) {
        let slot = self.brains[actor]
            .lord
            .expect("register hero before assigning a spell");
        self.lords[slot].auto.push(spell);
    }

    pub fn cast(&mut self, actor: usize, cast: Cast) {
        let slot = self.brains[actor]
            .lord
            .expect("register hero before casting");
        self.lords[slot].casts.push(cast);
    }

    pub fn barrier(&self, i: usize) -> f64 {
        self.brains[i]
            .lord
            .map_or(0.0, |idx| self.lords[idx].shield)
    }
    pub fn spell_ticks(&self, i: usize) -> u64 {
        self.brains[i].lord.map_or(0, |idx| {
            let hero = &self.lords[idx];
            hero.ready[hero.last].saturating_sub(self.tick)
        })
    }
    pub fn spell_count(&self, i: usize) -> u64 {
        self.brains[i]
            .lord
            .map_or(0, |idx| self.lords[idx].cast_count)
    }

    fn nearby_enemies(&self, i: usize, center: Position, radius: f64) -> Vec<usize> {
        let mut targets = Vec::new();
        self.grid.query(center, radius, &mut targets);
        targets.retain(|&j| self.in_lane(i, j));
        targets
    }

    fn automatic(&self, slot: usize, spell: Spell) -> Option<Cast> {
        let actor = self.lords[slot].actor;
        if self.lords[slot].ready[spell.index()] > self.tick {
            return None;
        }
        let origin = self.positions[actor];
        let reach = spell.reach();
        let target = self
            .nearby_enemies(actor, origin, reach)
            .into_iter()
            .filter(|&j| self.valid(actor, j))
            .min_by(|&a, &b| {
                origin
                    .distance_sq(self.positions[a])
                    .total_cmp(&origin.distance_sq(self.positions[b]))
            })?;
        let at = self.positions[target];
        let look = demon::direction(at.x - origin.x, at.z - origin.z);
        let point = if matches!(spell.effect, Effect::Dash { .. }) {
            demon::along(origin, look, reach)
        } else {
            at
        };
        Some(Cast {
            spell,
            aim: Aim {
                look,
                point,
                open: reach,
            },
            multiplier: 1.0,
        })
    }

    pub(super) fn tick_spells(&mut self) {
        for slot in 0..self.lords.len() {
            let i = self.lords[slot].actor;
            if self.tick >= self.lords[slot].expires {
                self.lords[slot].shield = 0.0;
            }
            if self.hp(i) <= 0.0 {
                self.lords[slot].casts.clear();
                self.lords[slot].pending.fill(None);
                self.dismiss_companion(slot);
                continue;
            }
            // Brand and rift precede fiend expiry, vortex and the delayed projectile.
            self.pulse_spell(slot, 0);
            self.pulse_spell(slot, 1);
            if self.lords[slot].dismiss > 0 && self.tick >= self.lords[slot].dismiss {
                self.dismiss_companion(slot);
            }
            self.pulse_spell(slot, 2);
            self.pulse_spell(slot, 3);
            let mut casts = std::mem::take(&mut self.lords[slot].casts);
            if let Some(order) = self.lords[slot]
                .auto
                .iter()
                .find_map(|&skill| self.automatic(slot, skill))
            {
                casts.push(order);
            }
            for order in casts.drain(..) {
                let index = order.spell.index();
                if self.lords[slot].ready[index] > self.tick || self.hp(i) <= 0.0 {
                    continue;
                }
                let refund = self.fire(slot, order);
                let hero = &mut self.lords[slot];
                hero.cast_count += 1;
                hero.last = index;
                hero.ready[index] =
                    self.tick + u64::from(order.spell.cooldown.saturating_sub(refund).max(1));
            }
            self.lords[slot].casts = casts;
        }
    }

    fn set_location(&mut self, i: usize, point: Position) {
        self.positions[i] = point;
        self.grid.relocate(i, point);
        self.events.push(Event::Moved(self.units[i].id, point));
    }

    fn impulse(&mut self, j: usize, look: Position, power: f64, lift: f64) {
        self.events.push(Event::Impulse(
            self.units[j].id,
            Position {
                x: look.x * power,
                y: lift,
                z: look.z * power,
            },
        ));
    }

    fn push_away(&mut self, j: usize, from: Position, power: f64, lift: f64) {
        let p = self.positions[j];
        self.impulse(j, demon::direction(p.x - from.x, p.z - from.z), power, lift);
    }

    fn dismiss_companion(&mut self, slot: usize) {
        if let Some(j) = self.lords[slot].companion {
            self.health[j].hp = 0.0;
            self.brains[j].pending = None;
            self.brains[j].target = None;
        }
        self.lords[slot].dismiss = 0;
    }

    fn fire(&mut self, slot: usize, cast: Cast) -> u32 {
        use Effect::*;
        let i = self.lords[slot].actor;
        let origin = self.positions[i];
        let Aim { look, point, open } = cast.aim;
        let spell = cast.spell;
        let dmg = spell.damage * cast.multiplier;
        let magic = DamageType::Magic;
        let pending = Pending {
            cast,
            origin,
            next: self.tick,
            end: u64::MAX,
            index: 1,
            count: 1,
        };
        match spell.effect {
            Wave {
                range,
                cosine,
                knockback,
            } => {
                for j in self.nearby_enemies(i, origin, range) {
                    let p = self.positions[j];
                    if demon::inside_cone(
                        look.x,
                        look.z,
                        p.x - origin.x,
                        p.z - origin.z,
                        cosine,
                        true,
                    ) {
                        self.hit_as(i, j, dmg, false, magic);
                        self.push_away(j, origin, knockback, 0.35);
                    }
                }
            }
            Wings {
                radius,
                leap,
                knockback,
            } => {
                for j in self.nearby_enemies(i, origin, radius) {
                    self.hit_as(i, j, dmg, false, magic);
                    self.push_away(j, origin, knockback, 0.4);
                }
                self.impulse(i, look, leap, 0.62);
            }
            Dash {
                radius, stun, lift, ..
            } => {
                let middle = midpoint(origin, point);
                for j in
                    self.nearby_enemies(i, middle, origin.distance_sq(point).sqrt() / 2.0 + radius)
                {
                    if line_distance(self.positions[j], origin, point) <= radius {
                        self.hit_as(i, j, dmg, false, DamageType::Physical);
                        self.brains[j].stun = self.brains[j].stun.max(stun);
                        self.impulse(j, look, 0.0, lift);
                    }
                }
                self.set_location(i, point);
            }
            Bombard { delay, jump, .. } => {
                self.impulse(i, look, 0.0, jump);
                self.lords[slot].pending[3] = Some(Pending {
                    next: self.tick + u64::from(delay),
                    ..pending
                });
            }
            Barrier { ratio, duration } => {
                let amount = self.health[i].max * ratio;
                let hero = &mut self.lords[slot];
                if amount >= hero.shield {
                    hero.shield = amount;
                    hero.expires = self.tick + u64::from(duration);
                }
            }
            Brand {
                duration, interval, ..
            }
            | Vortex {
                duration, interval, ..
            } => {
                let kind = if matches!(spell.effect, Brand { .. }) {
                    0
                } else {
                    2
                };
                self.lords[slot].pending[kind] = Some(Pending {
                    next: self.tick + u64::from(interval),
                    end: self.tick + u64::from(duration),
                    ..pending
                });
            }
            Drain {
                range,
                width,
                root,
                ratio,
                cap,
            } => {
                let end = demon::along(origin, look, range);
                let mut dealt = 0.0;
                for j in self.nearby_enemies(i, midpoint(origin, end), range) {
                    if line_distance(self.positions[j], origin, end) <= width {
                        let before = self.hp(j);
                        self.hit_as(i, j, dmg, false, magic);
                        dealt += (before - self.hp(j)).max(0.0);
                        self.brains[j].slow.apply(self.tick, 1.0, root);
                    }
                }
                if dealt > 0.0 {
                    self.heal(i, demon::drain(dealt, self.health[i].max, ratio, cap));
                }
            }
            Dread {
                radius,
                duration,
                slow,
                knockback,
            } => {
                for j in self.nearby_enemies(i, origin, radius) {
                    self.hit_as(i, j, dmg, false, magic);
                    self.push_away(j, origin, knockback, 0.4);
                    self.brains[j].slow.apply(self.tick, slow, duration);
                    self.brains[j].dread_until = self.tick + u64::from(duration);
                }
            }
            Grip {
                range,
                radius,
                threshold,
                missing,
                fraction,
                area,
                refund,
                pull,
            } => {
                let victim = self
                    .nearby_enemies(i, origin, range)
                    .into_iter()
                    .filter(|&j| {
                        let p = self.positions[j];
                        demon::inside_cone(
                            look.x,
                            look.z,
                            p.x - origin.x,
                            p.z - origin.z,
                            std::f64::consts::FRAC_1_SQRT_2,
                            false,
                        )
                    })
                    .min_by(|&a, &b| {
                        origin
                            .distance_sq(self.positions[a])
                            .sqrt()
                            .total_cmp(&origin.distance_sq(self.positions[b]).sqrt())
                    });
                if let Some(j) = victim {
                    let center = self.positions[j];
                    let hp = self.hp(j);
                    let max = self.health[j].max;
                    if hp > max * threshold {
                        let amount = demon::grip(hp, max, spell.damage, missing, cast.multiplier);
                        self.hit_as(i, j, amount, false, magic);
                        self.impulse(
                            j,
                            demon::direction(origin.x - center.x, origin.z - center.z),
                            pull,
                            0.2,
                        );
                    } else {
                        self.hit_as(i, j, hp, false, DamageType::True);
                        let amount = demon::explosion(hp, fraction, area, cast.multiplier);
                        for k in self.nearby_enemies(i, center, radius) {
                            if k != j {
                                self.hit_as(i, k, amount, false, magic);
                            }
                        }
                        return refund;
                    }
                }
            }
            Guillotine { radius, bonus, .. } => {
                let amount = demon::chop(
                    spell.damage,
                    cast.multiplier,
                    self.hp(i) / self.health[i].max,
                    bonus,
                );
                self.set_location(i, point);
                for j in self.nearby_enemies(i, point, radius) {
                    self.hit_as(i, j, amount, false, magic);
                    self.push_away(j, point, 0.5, 0.3);
                }
            }
            Rift {
                radius,
                spacing,
                count,
                interval,
                ..
            } => {
                let center = demon::along(origin, look, demon::SLAM);
                for j in self.nearby_enemies(i, center, radius) {
                    self.hit_as(i, j, dmg, false, magic);
                    self.impulse(j, look, 0.0, 0.3);
                }
                let waves = demon::waves(count, spacing, open);
                if waves > 0 {
                    self.lords[slot].pending[1] = Some(Pending {
                        next: self.tick + u64::from(interval),
                        count: waves,
                        ..pending
                    });
                }
            }
            Fiend {
                health,
                duration,
                reach,
                interval,
                ..
            } => {
                if let Some(j) = self.lords[slot].companion {
                    let hp = (self.health[i].max * health).max(1.0);
                    self.health[j] = super::Health {
                        hp,
                        max: hp,
                        shield: [0.0; 2],
                        cap: 0.0,
                        revival: None,
                        revived: false,
                    };
                    self.brains[j] = super::Brain {
                        owner: self.brains[i].owner,
                        team: self.brains[i].team,
                        fiend: true,
                        ..Default::default()
                    };
                    self.units[j].stats = super::Stats {
                        health: hp,
                        damage: dmg,
                        range: reach,
                        priority: 100.0,
                        interval,
                        ..Default::default()
                    };
                    self.units[j].position = point;
                    self.set_location(j, point);
                    self.lords[slot].dismiss = self.tick + u64::from(duration);
                }
            }
        }
        0
    }
    fn pulse_spell(&mut self, slot: usize, kind: usize) {
        use Effect::*;
        let Some(mut job) = self.lords[slot].pending[kind].take() else {
            return;
        };
        if self.tick >= job.end {
            return;
        }
        let i = self.lords[slot].actor;
        let cast = job.cast;
        let point = cast.aim.point;
        let amount = cast.spell.damage * cast.multiplier;
        if let Vortex { radius, pull, .. } = cast.spell.effect {
            for j in self.nearby_enemies(i, point, radius) {
                let p = self.positions[j];
                let x = point.x - p.x;
                let z = point.z - p.z;
                let force = demon::pull((x * x + z * z).sqrt(), radius, pull);
                self.impulse(j, demon::direction(x, z), force, 0.0);
            }
        }
        if self.tick < job.next {
            self.lords[slot].pending[kind] = Some(job);
            return;
        }
        match cast.spell.effect {
            Brand {
                radius,
                interval,
                bonus,
                ..
            } => {
                for j in self.nearby_enemies(i, point, radius) {
                    self.hit_as(i, j, amount, false, DamageType::Magic);
                    self.brains[j]
                        .vulnerable
                        .apply(self.tick, bonus, interval.saturating_mul(2));
                }
                job.next = self.tick + u64::from(interval);
            }
            Rift {
                spacing,
                size,
                interval,
                damage,
                ..
            } => {
                let center = demon::along(
                    job.origin,
                    cast.aim.look,
                    demon::SLAM + spacing * f64::from(job.index),
                );
                for j in self.nearby_enemies(i, center, size) {
                    self.hit_as(i, j, damage * cast.multiplier, false, DamageType::Magic);
                    self.impulse(j, cast.aim.look, 0.0, 0.25);
                }
                if job.index >= job.count {
                    return;
                }
                job.index += 1;
                job.next += u64::from(interval);
            }
            Vortex {
                radius, interval, ..
            } => {
                for j in self.nearby_enemies(i, point, radius) {
                    self.hit_as(i, j, amount, false, DamageType::Magic);
                }
                job.next += u64::from(interval);
            }
            Bombard { radius, .. } => {
                for j in self.nearby_enemies(i, point, radius) {
                    self.hit_as(i, j, amount, false, DamageType::Magic);
                }
                return;
            }
            _ => unreachable!(),
        }
        self.lords[slot].pending[kind] = Some(job);
    }
}

fn midpoint(a: Position, b: Position) -> Position {
    Position {
        x: a.x + 0.5 * (b.x - a.x),
        y: a.y + 0.5 * (b.y - a.y),
        z: a.z + 0.5 * (b.z - a.z),
    }
}
fn line_distance(point: Position, a: Position, b: Position) -> f64 {
    demon::segment(point.x, point.z, a.x, a.z, b.x, b.z)
}
