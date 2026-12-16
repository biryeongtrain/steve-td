use super::{Battle, Event, Stats};
use crate::advanced::{self, Legacy, Pack, PackStats};

#[derive(Default, Clone, Copy)]
struct Member {
    actor: usize,
    base: Stats,
    profile: Pack,
    stats: PackStats,
    starting: u32,
    remaining: u32,
    counted: bool,
    wave_member: bool,
    bonus: f64,
}
#[derive(Default, Clone, Copy)]
struct Entry {
    actor: usize,
    profile: Legacy,
    armed: bool,
}
#[derive(Default)]
pub(super) struct Advanced {
    animals: Vec<Member>,
    legacy: Vec<Entry>,
    configured: usize,
    initialized: usize,
}
impl Advanced {
    pub(super) fn clear(&mut self) {
        self.animals.clear();
        self.legacy.clear();
        self.configured = 0;
        self.initialized = 0;
    }
}

impl Battle {
    pub fn adv_animal(&mut self, i: usize) -> &mut Pack {
        let slot = *self.brains[i].pack.get_or_insert_with(|| {
            self.advanced.animals.push(Member {
                actor: i,
                base: self.units[i].stats,
                ..Default::default()
            });
            self.advanced.animals.len() - 1
        });
        &mut self.advanced.animals[slot].profile
    }
    pub fn adv_undead(&mut self, i: usize) -> &mut Legacy {
        let slot = *self.brains[i].legacy.get_or_insert_with(|| {
            self.advanced.legacy.push(Entry {
                actor: i,
                ..Default::default()
            });
            self.advanced.legacy.len() - 1
        });
        &mut self.advanced.legacy[slot].profile
    }
    pub fn legacy(&self, i: usize) -> Option<&Legacy> {
        self.brains[i]
            .legacy
            .map(|k| &self.advanced.legacy[k].profile)
    }
    pub fn pack_stats(&self, i: usize) -> Option<&PackStats> {
        self.brains[i].pack.map(|k| &self.advanced.animals[k].stats)
    }
    pub fn fox_bonus(&self, i: usize) -> f64 {
        self.brains[i]
            .pack
            .map_or(0., |k| self.advanced.animals[k].bonus)
    }
    pub fn pack_remaining(&self, i: usize) -> u32 {
        self.brains[i]
            .pack
            .map_or(0, |k| self.advanced.animals[k].remaining)
    }

    pub(super) fn register_advanced(&mut self) {
        // Capture once. Later spawns cannot grow or replenish a pre-existing roster.
        for k in self.advanced.configured..self.advanced.animals.len() {
            let member = self.advanced.animals[k];
            let p = member.profile;
            let lane = self.units[member.actor].lane;
            let wave_member = self.tick == 1 && !p.temporary;
            let count = if !wave_member {
                1
            } else {
                self.advanced
                    .animals
                    .iter()
                    .filter(|s| {
                        self.units[s.actor].lane == lane
                            && p.owner == s.profile.owner
                            && p.kind == s.profile.kind
                            && !s.profile.temporary
                    })
                    .count() as u32
            };
            let m = &mut self.advanced.animals[k];
            m.wave_member = wave_member;
            m.starting = if wave_member {
                count.saturating_add(p.initial_losses)
            } else {
                1
            };
            m.remaining = count - 1;
            m.bonus = p.initial_gain.min(p.kill_cap);
            self.refresh_pack(k);
        }
        self.advanced.configured = self.advanced.animals.len();
        for slot in self.advanced.initialized..self.advanced.legacy.len() {
            let e = &mut self.advanced.legacy[slot];
            e.armed = self.tick == 1 && !e.profile.temporary;
            for (v, cap) in e.profile.previous.iter_mut().zip(e.profile.caps) {
                *v = v.min(cap);
            }
            if e.profile.recipient() {
                let health = &mut self.health[e.actor];
                let new = e.profile.health();
                health.hp = (health.hp + (new - health.max)).min(new);
                health.max = new;
            }
        }
        self.advanced.initialized = self.advanced.legacy.len();
    }

    fn refresh_pack(&mut self, k: usize) {
        let s = &mut self.advanced.animals[k];
        let i = s.actor;
        let stats = s.profile.stats(s.base, s.starting, s.remaining);
        let hp = &mut self.health[i];
        hp.hp = (hp.hp + (stats.health - hp.max).max(0.)).min(stats.health);
        hp.max = stats.health;
        let unit = &mut self.units[i];
        unit.stats.interval = stats.interval;
        unit.stats.range = stats.range;
        unit.abilities.incoming_reduction = stats.defense;
        unit.abilities.extra_hit_ratio = stats.extra;
        unit.abilities.execute_threshold = stats.threshold;
        unit.abilities.execute_bonus = stats.execute;
        unit.abilities.splash_radius = stats.splash_radius;
        unit.abilities.splash_ratio = stats.splash_ratio;
        s.stats = stats;
    }
    pub(super) fn adv_damage(&self, i: usize, raw: f64) -> f64 {
        let Some(k) = self.brains[i].pack else {
            return raw;
        };
        let member = self.advanced.animals[k];
        let p = member.profile;
        let s = member.stats;
        if p.kind == advanced::FOX {
            return raw + member.bonus;
        }
        crate::builders::stack_damage(raw, f64::from(s.power), p.per_damage, s.full_damage)
    }
    pub(super) fn adv_scale(&self, i: usize, raw: f64) -> f64 {
        if let Some(k) = self.brains[i].pack {
            let s = self.advanced.animals[k].stats;
            return advanced::attack(raw, s.leader_damage, s.survivor_multiplier);
        }
        raw
    }

    pub(super) fn adv_death(&mut self, dead: usize) {
        let lane = self.units[dead].lane;
        if self.units[dead].monster {
            for s in &mut self.advanced.animals {
                let i = s.actor;
                if self.health[i].hp <= 0.
                    || s.profile.kind != advanced::FOX
                    || self.units[i].lane != lane
                {
                    continue;
                }
                if self.positions[dead].distance_sq(self.units[i].position)
                    <= s.base.range * s.base.range
                {
                    let next = (s.bonus + s.profile.kill_gain).min(s.profile.kill_cap);
                    if next > s.bonus {
                        s.bonus = next;
                        self.brains[i].stacks += 1;
                        self.events
                            .push(Event::Stack(self.units[i].id, self.brains[i].stacks));
                    }
                }
            }
        } else if let Some(k) = self.brains[dead].pack {
            let lost = self.advanced.animals[k];
            if lost.counted || !lost.wave_member {
                return;
            }
            self.advanced.animals[k].counted = true;
            for other in 0..self.advanced.animals.len() {
                let member = self.advanced.animals[other];
                let i = member.actor;
                if !member.wave_member
                    || i == dead
                    || self.hp(i) <= 0.
                    || self.units[i].lane != lane
                    || lost.profile.owner != member.profile.owner
                    || lost.profile.kind != member.profile.kind
                    || member.remaining == 0
                {
                    continue;
                }
                self.advanced.animals[other].remaining -= 1;
                self.refresh_pack(other);
            }
        } else if let Some(k) = self.brains[dead].legacy {
            self.legacy_gift(k);
        }
    }

    fn legacy_gift(&mut self, k: usize) {
        let donor = self.advanced.legacy[k];
        let p = donor.profile;
        if !matches!(p.kind, advanced::MELEE | advanced::RANGED) || !donor.armed || p.given {
            return;
        }
        self.advanced.legacy[k].profile.given = true;
        let origin = self.positions[donor.actor];
        let mut choices = Vec::new();
        for (idx, candidate) in self.advanced.legacy.iter().enumerate() {
            let i = candidate.actor;
            if self.hp(i) <= 0. || self.units[i].lane != self.units[donor.actor].lane {
                continue;
            }
            let d = origin.distance_sq(self.positions[i]);
            if d <= p.radius * p.radius
                && let Some((key, amount)) = candidate.profile.gift(p)
            {
                choices.push((d, idx, key, amount));
            }
        }
        choices.sort_by(|a, b| a.0.total_cmp(&b.0));
        for (_, idx, key, amount) in choices.into_iter().take(2) {
            let e = &mut self.advanced.legacy[idx];
            e.profile.accept(key, amount, p.flat);
            if p.kind == advanced::MELEE {
                let hp = &mut self.health[e.actor];
                let new = e.profile.health();
                hp.hp = advanced::received_hp(key == 3, hp.hp, hp.max, new).min(new);
                hp.max = new;
            }
        }
    }

    pub(super) fn legacy_splash(&mut self, i: usize, j: usize, attempted: f64) {
        let Some(p) = self.legacy(i).copied() else {
            return;
        };
        if p.kind != advanced::SKELETON_HORSE || p.temporary || p.splash_targets == 0 {
            return;
        }
        let ratio = p.progress() * p.splash_ratio;
        if ratio <= 0. {
            return;
        }
        let at = self.positions[j];
        let mut targets = Vec::new();
        self.grid.query(at, p.splash_radius, &mut targets);
        targets.retain(|&other| other != j && self.in_lane(i, other));
        targets.sort_by(|&a, &b| {
            at.distance_sq(self.positions[a])
                .total_cmp(&at.distance_sq(self.positions[b]))
        });
        for other in targets.into_iter().take(p.splash_targets) {
            self.hit(i, other, attempted * ratio, false);
        }
    }
}
