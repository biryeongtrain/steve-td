use super::Battle;
use crate::thunder::{Circuit, Profile, Supply, charge, interval};

impl Battle {
    /// Profiles are configured with the spawn batch. A later edit forces a fresh scan.
    pub fn thunder(&mut self, i: usize) -> &mut Profile {
        let slot = *self.brains[i].circuit.get_or_insert_with(|| {
            self.circuits.push(Circuit {
                tower: i,
                ..Circuit::default()
            });
            self.circuits.len() - 1
        });
        self.circuits[slot].scanned = None;
        &mut self.circuits[slot].profile
    }

    pub fn power(&self, i: usize) -> Option<Supply> {
        self.brains[i].circuit.map(|slot| self.circuits[slot].grid)
    }
    pub fn stored(&self, i: usize) -> i32 {
        self.brains[i]
            .circuit
            .map_or(0, |slot| self.circuits[slot].stored)
    }

    pub(super) fn refresh_circuits(&mut self) {
        if self.circuits.is_empty() {
            return;
        }
        let rescan = self
            .circuits
            .iter()
            .any(|c| c.scanned.is_none_or(|tick| self.tick - tick >= 10));
        if rescan {
            self.power_grids.clear();
            for c in &self.circuits {
                let i = c.tower;
                if self.units[i].monster {
                    continue;
                }
                let p = c.profile;
                let grid = self
                    .power_grids
                    .entry((p.owner, self.units[i].lane))
                    .or_insert_with(|| Supply {
                        generation: p.curve.base,
                        consumption: 0.0,
                    });
                grid.add(
                    p.node,
                    self.health[i].hp,
                    self.units[i].stats.health,
                    self.health[i].hp > 0.0,
                );
            }
        }
        for c in &mut self.circuits {
            let i = c.tower;
            if self.units[i].monster || self.health[i].hp <= 0.0 {
                continue;
            }
            let p = c.profile;
            if c.scanned.is_none_or(|tick| self.tick - tick >= 10) {
                c.scanned = Some(self.tick);
                c.grid = self.power_grids[&(p.owner, self.units[i].lane)];
            }
            if !p.squirrel || p.battery_limit <= 0 {
                continue;
            }
            let range = self.units[i].stats.range;
            self.grid
                .query(self.positions[i], range, &mut self.candidates);
            let any = self.candidates.iter().any(|&j| {
                let a = self.brains[i].team;
                let b = self.brains[j].team;
                let same_lane = self.units[i].lane == self.units[j].lane;
                self.units[j].monster
                    && self.health[j].hp > 0.0
                    && a == b
                    && (same_lane || (a.is_some() && self.brains[i].final_defense))
            });
            if self.brains[i].asleep > 0 || c.grid.load() > 1.0 || any {
                c.idle = 0;
            } else {
                let next = charge(c.idle, c.stored, p.battery_ticks, p.battery_limit);
                c.idle = next[0] as i32;
                c.stored = next[1] as i32;
            }
        }
    }

    pub(super) fn scaled_damage(&self, idx: usize, base: f64) -> f64 {
        let c = &self.circuits[idx];
        if c.profile.node.draw <= 0.0 {
            return base;
        }
        let [damage, _, room, _] = c
            .profile
            .curve
            .factors(c.grid.load(), c.grid.generation > 0.0);
        base * damage * (1.0 + (c.profile.surge.max(1.0) - 1.0) * room)
    }

    pub(super) fn scaled_interval(&self, idx: usize, base: u32) -> u32 {
        let c = &self.circuits[idx];
        if c.profile.node.draw <= 0.0 {
            return base;
        }
        let speed = c
            .profile
            .curve
            .factors(c.grid.load(), c.grid.generation > 0.0)[1];
        interval(base as i32, speed).max(1) as u32
    }

    pub(super) fn discharge(&mut self, slot: usize) {
        let c = &self.circuits[slot];
        let i = c.tower;
        let profile = c.profile;
        if profile.discharge <= 0.0 || profile.radius <= 0.0 {
            return;
        }
        self.grid
            .query(self.units[i].position, profile.radius, &mut self.reflected);
        for k in 0..self.reflected.len() {
            let other = self.reflected[k];
            self.hit(i, other, profile.discharge, false);
        }
    }

    // The cap is consumed in area iteration order, not by nearest distance.
    fn arc(&mut self, i: usize, center: usize, range: f64, mut count: u32, damage: f64) {
        if range <= 0.0 || count == 0 || damage <= 0.0 {
            return;
        }
        self.grid
            .query(self.positions[center], range, &mut self.secondary);
        for k in 0..self.secondary.len() {
            let other = self.secondary[k];
            if self.in_lane(i, other) && !self.struck.contains(&other) {
                self.struck.push(other);
                self.hit(i, other, damage, false);
                count -= 1;
                if count == 0 {
                    break;
                }
            }
        }
    }

    pub(super) fn thunder_attack(&mut self, idx: usize, j: usize, damage: f64, dealt: bool) {
        let i = self.circuits[idx].tower;
        let p = self.circuits[idx].profile;
        if self.units[i].monster {
            return;
        }
        self.struck.clear();
        self.struck.push(j);
        self.arc(i, j, p.chain_radius, p.chain_count, damage * p.chain_ratio);
        if dealt {
            if p.squirrel && p.relays > 0 {
                self.relays.clear();
                for c in &self.circuits {
                    let t = c.tower;
                    if t != i
                        && !self.units[t].monster
                        && self.units[t].lane == self.units[i].lane
                        && p.owner == c.profile.owner
                        && c.profile.squirrel
                        && self.health[t].hp > 0.0
                        && self.brains[t].asleep == 0
                    {
                        self.relays.push(t);
                    }
                }
                self.relays.sort_by(|&a, &b| {
                    self.positions[i]
                        .distance_sq(self.positions[a])
                        .total_cmp(&self.positions[i].distance_sq(self.positions[b]))
                });
                for n in 0..self.relays.len().min(p.relays as usize) {
                    let t = self.relays[n];
                    self.arc(i, t, self.range(t), p.relay_targets, damage * p.relay_ratio);
                }
            }
            let shots = std::mem::take(&mut self.circuits[idx].stored);
            for _ in 0..shots {
                if !self.valid(i, j)
                    || self.positions[i].distance_sq(self.positions[j]) > self.range(i).powi(2)
                {
                    break;
                }
                self.hit(i, j, damage * p.battery_ratio, false);
            }
        }
        if self.health[j].hp <= 0.0 {
            return;
        }
        if p.stun > 0 && self.tick >= self.circuits[idx].stun_ready {
            let immunity = &mut self.brains[j].shock_immunity;
            immunity.retain(|&(_, end)| end > self.tick);
            if !immunity.iter().any(|&(owner, _)| owner == p.owner) {
                immunity.push((p.owner, self.tick + u64::from(p.immunity)));
                self.circuits[idx].stun_ready = self.tick + u64::from(p.cooldown);
                self.brains[j].stun = self.brains[j].stun.max(p.stun);
            }
        }
        self.brains[j]
            .vulnerable
            .apply(self.tick, p.vulnerable, p.mark_ticks);
        self.brains[j]
            .weaken
            .apply(self.tick, p.weaken, p.mark_ticks);
    }
}
