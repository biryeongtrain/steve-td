use super::Battle;
use crate::body::{Organ, Profile, Role, inside, loss, period};
use crate::rules::DamageType;

impl Battle {
    pub fn body(&mut self, i: usize) -> &mut Profile {
        let slot = *self.brains[i].organ.get_or_insert_with(|| {
            self.organs.push(Organ {
                tower: i,
                ..Organ::default()
            });
            self.organs.len() - 1
        });
        &mut self.organs[slot].profile
    }

    pub fn pulses(&self, i: usize) -> u64 {
        self.brains[i]
            .organ
            .map_or(0, |slot| self.organs[slot].pulses)
    }

    pub fn skin(&self, i: usize) -> f64 {
        let Some(slot) = self.brains[i].organ else {
            return 0.0;
        };
        let organ = &self.organs[slot];
        if self.tick >= organ.skin_until {
            return 0.0;
        }
        (0..organ.layers).fold(0.0, |sum, _| sum + organ.profile.reduction)
    }

    pub fn slow(&self, i: usize) -> f64 {
        self.brains[i].slow.get(self.tick)
            + if self.dreams.active() {
                self.dream_state(i).slow
            } else {
                0.
            }
            + if self.water.active() && self.units[i].monster {
                self.field(i)
            } else {
                0.0
            }
    }

    pub(super) fn pulse_hearts(&mut self) {
        for slot in 0..self.organs.len() {
            let organ = &self.organs[slot];
            let i = organ.tower;
            let p = organ.profile;
            if p.role != Role::Heart
                || self.units[i].monster
                || self.health[i].hp <= 0.0
                || self.brains[i].asleep > 0
            {
                continue;
            }
            if self.brains[i].cooldown > 0 {
                self.brains[i].cooldown -= 1;
                continue;
            }
            self.pulse(slot);
            if p.double_every > 0.0 {
                self.organs[slot].normal += 1;
                if f64::from(self.organs[slot].normal) >= p.double_every {
                    self.organs[slot].normal = 0;
                    self.pulse(slot);
                }
            }
            self.brains[i].cooldown = period(
                self.units[i].stats.interval as i32,
                self.brains[i].stacks as i32,
                p.per_reduction as i32,
                self.organs[slot].fast > 0,
                p.fast_ratio,
            ) as u32;
            self.organs[slot].fast = self.organs[slot].fast.saturating_sub(1);
        }
    }

    fn pulse(&mut self, heart: usize) {
        self.organs[heart].pulses += 1;
        let lane = self.units[self.organs[heart].tower].lane;
        for idx in 0..self.organs.len() {
            let i = self.organs[idx].tower;
            let p = self.organs[idx].profile;
            if p.role == Role::Heart
                || self.units[i].monster
                || self.units[i].lane != lane
                || self.health[i].hp <= 0.0
                || self.brains[i].asleep > 0
            {
                continue;
            }
            self.organs[idx].pulses += 1;
            self.brains[i].target = None;
            self.scan_body(i, i, self.units[i].stats.range, None);
            match p.role {
                Role::Heart => unreachable!(),
                Role::Skin => {
                    self.burst(i, None);
                    let layer = &mut self.organs[idx];
                    if p.reduction > 0.0 && p.ticks > 0 {
                        if layer.skin_until <= self.tick {
                            layer.layers = 0;
                        }
                        layer.layers = (layer.layers + 1).min(3);
                        layer.skin_until = self.tick + u64::from(p.ticks);
                    }
                }
                Role::Eye => self.eye(i, p),
                Role::Brain | Role::Paired => {
                    let mut primary = None;
                    for &j in &self.organ_targets {
                        if primary.is_none_or(|prior: usize| {
                            self.units[j]
                                .stats
                                .priority
                                .total_cmp(&self.units[prior].stats.priority)
                                .is_gt()
                        }) {
                            primary = Some(j);
                        }
                    }
                    let Some(j) = primary else {
                        continue;
                    };
                    self.brains[i].target = Some(j);
                    if p.role == Role::Brain {
                        self.scan_body(i, j, p.radius, None);
                        self.burst(i, Some(p));
                    } else {
                        self.paired(idx, j, p);
                        if p.extra > 0 {
                            self.scan_body(i, j, p.radius, Some(j));
                            let center = self.positions[j];
                            self.organ_targets.sort_by(|&a, &b| {
                                center
                                    .distance_sq(self.positions[a])
                                    .total_cmp(&center.distance_sq(self.positions[b]))
                            });
                            for k in 0..self.organ_targets.len().min(p.extra as usize) {
                                self.paired(idx, self.organ_targets[k], p);
                            }
                        }
                    }
                }
            }
        }
    }

    // The Java area API includes stealth and preserves its registration order.
    fn scan_body(&mut self, i: usize, center: usize, radius: f64, excluded: Option<usize>) {
        self.grid.query(
            self.positions[center],
            radius.max(0.1),
            &mut self.organ_targets,
        );
        let mut len = 0;
        for idx in 0..self.organ_targets.len() {
            let target = self.organ_targets[idx];
            if Some(target) != excluded && self.in_lane(i, target) {
                self.organ_targets[len] = target;
                len += 1;
            }
        }
        self.organ_targets.truncate(len);
    }

    fn burst(&mut self, i: usize, brain: Option<Profile>) {
        let amount = self.attack_amount(i);
        if amount <= 0.0 {
            return;
        }
        for idx in 0..self.organ_targets.len() {
            let j = self.organ_targets[idx];
            self.hit(i, j, amount, false);
            if self.hp(j) > 0.0
                && let Some(p) = brain
            {
                self.brains[j]
                    .vulnerable
                    .apply(self.tick, p.vulnerable, p.ticks);
                self.brains[j].weaken.apply(self.tick, p.weaken, p.ticks);
            }
        }
    }

    fn eye(&mut self, i: usize, p: Profile) {
        let origin = self.positions[i];
        let mut direction = p.direction;
        if p.align_nearest {
            let Some(&near) = self.organ_targets.iter().min_by(|&&a, &&b| {
                origin
                    .distance_sq(self.positions[a])
                    .total_cmp(&origin.distance_sq(self.positions[b]))
            }) else {
                return;
            };
            self.brains[i].target = Some(near);
            let dx = self.positions[near].x - origin.x;
            let dz = self.positions[near].z - origin.z;
            let length = (dx * dx + dz * dz).sqrt();
            if length < 1.0e-4 {
                return;
            }
            direction = [dx / length, dz / length];
        }
        if direction == [0.0, 0.0] {
            return;
        }
        for k in 0..self.organ_targets.len() {
            let j = self.organ_targets[k];
            let point = self.positions[j];
            if inside(
                point.x - origin.x,
                point.z - origin.z,
                direction,
                self.units[i].stats.range,
                p.width,
            ) {
                self.hit(i, j, self.attack_amount(i), false);
            }
        }
    }

    fn paired(&mut self, slot: usize, target: usize, p: Profile) {
        let i = self.organs[slot].tower;
        self.hit(i, target, self.attack_amount(i), false);
        if self.hp(target) <= 0.0 {
            self.organs[slot].paired.remove(&target);
        } else if !self.organs[slot].paired.insert(target) {
            self.organs[slot].paired.remove(&target);
            self.hit_as(i, target, p.magic, false, DamageType::Magic);
            self.brains[target].slow.apply(self.tick, p.slow, p.ticks);
        }
    }

    pub(super) fn organ_damage(&mut self, slot: usize, amount: f64) {
        if amount <= 0.0 {
            return;
        }
        let i = self.organs[slot].tower;
        let p = self.organs[slot].profile;
        if p.role == Role::Heart
            && !self.organs[slot].adrenaline
            && self.hp(i) > 0.0
            && self.hp(i) <= self.health[i].max * p.threshold
        {
            self.organs[slot].adrenaline = true;
            self.heal(i, self.health[i].max * p.heal);
            self.organs[slot].fast = p.fast_beats;
            if self.brains[i].cooldown > 0 && p.fast_beats > 0 {
                let ticks = self.brains[i].cooldown;
                self.brains[i].cooldown =
                    ticks.saturating_sub((f64::from(ticks) * (1.0 - p.fast_ratio)).floor() as u32);
                self.organs[slot].fast -= 1;
            }
        }
        if p.role != Role::Skin || p.loss_ratio <= 0.0 {
            return;
        }
        let [next, pulse, _, _] = loss(
            self.organs[slot].accumulated,
            amount,
            self.health[i].max * p.loss_ratio,
        );
        self.organs[slot].accumulated = next;
        if pulse == 0.0 {
            return;
        }
        for idx in 0..self.organs.len() {
            let heart = &self.organs[idx];
            let other = heart.tower;
            if heart.profile.role != Role::Heart
                || self.units[i].lane != self.units[other].lane
                || heart.profile.owner != p.owner
                || self.hp(other) <= 0.0
                || self.brains[other].asleep > 0
                || heart.last_skin.is_some_and(|prev| {
                    ((self.tick - prev) as f64) < heart.profile.trigger_cooldown
                })
            {
                continue;
            }
            self.organs[idx].last_skin = Some(self.tick);
            self.pulse(idx);
        }
    }

    pub(super) fn body_death(&mut self, slot: usize) {
        let owner = self.organs[slot].profile.owner;
        let dead = self.organs[slot].tower;
        for organ in &self.organs {
            let i = organ.tower;
            if organ.profile.role != Role::Heart
                || organ.profile.owner != owner
                || self.health[i].hp <= 0.0
                || !self.allies(dead, i)
                || self.brains[i].stacks >= organ.profile.cap
            {
                continue;
            }
            self.brains[i].stacks += 1;
            self.events
                .push(super::Event::Stack(self.units[i].id, self.brains[i].stacks));
        }
    }
}
