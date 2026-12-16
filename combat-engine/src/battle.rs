//! A match owns its components and buffers. No mutable global simulation state.
mod advanced;
mod agency;
mod army;
mod casino;
mod city;
mod colony;
mod cooling;
mod court;
mod coven;
mod developer;
mod dragon;
mod dreams;
mod engineer;
mod fox;
mod gadgets;
mod heartbeat;
mod hero;
mod inferno;
mod legion;
mod lord;
mod magic;
mod ocean;
mod pirate;
mod plant;
mod power;
mod raids;
mod resonance;
mod village;
mod water;
mod yard;
use crate::rules::{DamageType, Hit};
use crate::spatial::{Grid, Position};
use crate::targeting::{Policy, Target, choose};
use crate::undead::{Aura, Effect, Retaliation, Volley};

#[derive(Clone, Copy, Debug, Default)]
pub struct Stats {
    pub health: f64,
    pub damage: f64,
    pub interval: u32,
    pub range: f64,
    pub speed: f64,
    pub armor: f64,
    pub resistance: f64,
    pub priority: f64,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct DeathBonus {
    pub range: f64,
    pub cap: u32,
    pub damage: f64,
    pub health: f64,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Abilities {
    pub execute_threshold: f64,
    pub execute_bonus: f64,
    pub deaths: DeathBonus,
    pub splash_radius: f64,
    pub splash_ratio: f64,
    pub lifesteal: f64,
    pub revive_delay: u32,
    pub revive_ratio: f64,
    pub incoming_reduction: f64,
    pub extra_hit_ratio: f64,
    pub kill_bonus: f64,
    pub bonus_ticks: u32,
    pub monster_deaths_only: bool,
    pub death_damage_limit: f64,
    pub volley: Volley,
    pub retaliation: Retaliation,
    pub aura: Aura,
}

#[derive(Clone, Copy, Debug)]
pub struct Unit {
    pub id: u64,
    pub uuid: u128,
    pub monster: bool,
    pub lane: u32,
    pub position: Position,
    pub stats: Stats,
    pub abilities: Abilities,
    pub damage_type: DamageType,
    pub reward: u64,
}

#[derive(Clone, Debug)]
struct Health {
    hp: f64,
    max: f64,
    shield: [f64; 2],
    cap: f64,
    revival: Option<u64>,
    revived: bool,
}

#[derive(Clone, Default, Debug)]
struct Brain {
    cooldown: u32,
    search: u32,
    target: Option<usize>,
    forced: Option<usize>,
    shared: Option<usize>,
    stun: u32,
    circuit: Option<usize>,
    organ: Option<usize>,
    water: Option<usize>,
    lord: Option<usize>,
    fiend: bool,
    mage: Option<usize>,
    frost: Option<usize>,
    queen: Option<usize>,
    village: Option<usize>,
    pack: Option<usize>,
    legacy: Option<usize>,
    insect: Option<usize>,
    end: Option<usize>,
    warlock: Option<usize>,
    city: Option<usize>,
    gamble: Option<usize>,
    pet: Option<usize>,
    illager: Option<usize>,
    developer: Option<usize>,
    engineer: Option<usize>,
    plant: Option<usize>,
    hero: Option<usize>,
    agency: Option<usize>,
    root_until: u64,
    pirate: Option<usize>,
    legion: Option<usize>,
    fox: Option<usize>,
    dream: bool,
    army: Option<usize>,
    natural_wave: bool,
    ocean: Option<usize>,
    resonance: Option<usize>,
    nether: Option<usize>,
    neutral: Option<usize>,
    armor_loss: Effect,
    tank: bool,
    device: bool,
    sent: bool,
    rival: bool,
    activate_frost: u8,
    wave: crate::mage::Target,
    attack_slow: Effect,
    dread_until: u64,
    owner: u32,
    slow: Effect,
    shock_immunity: Vec<(u32, u64)>,
    hidden: bool,
    dominated: bool,
    vanguard: bool,
    stacks: u32,
    damage_gain: f64,
    boost_expires: u64,
    next_volley_seed: Option<u64>,
    thorns_ready: u64,
    immune_until: u64,
    stand_used: bool,
    scan_ready: u64,
    weaken: Effect,
    vulnerable: Effect,
    team: Option<u32>,
    final_defense: bool,
    hit_delay: u32,
    pending: Option<(u64, usize)>,
    asleep: u32,
    reveal_until: u64,
    path: Vec<Position>,
    waypoint: usize,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Event {
    Target(u64, Option<u64>),
    Moved(u64, Position),
    Impulse(u64, Position),
    Hit {
        source: u64,
        victim: u64,
        amount: f64,
        remaining: f64,
    },
    Death {
        source: u64,
        victim: u64,
    },
    Stack(u64, u32),
    Reward(u64, u64),
    Revive(u64, f64),
}

#[derive(Default)]
pub struct Battle {
    pub tick: u64,
    units: Vec<Unit>,
    health: Vec<Health>,
    brains: Vec<Brain>,
    positions: Vec<Position>,
    grid: Grid,
    candidates: Vec<usize>,
    slots: Vec<usize>,
    casters: Vec<usize>,
    circuits: Vec<crate::thunder::Circuit>,
    organs: Vec<crate::body::Organ>,
    water: water::Water,
    lords: Vec<lord::Lord>,
    school: magic::School,
    cold: cooling::Storage,
    court: court::Court,
    village: village::Village,
    advanced: advanced::Advanced,
    colony: colony::Colony,
    realm: dragon::Realm,
    coven: coven::Coven,
    city: city::City,
    casino: casino::Casino,
    yard: yard::Yard,
    raids: raids::Raids,
    workshop: developer::Workshop,
    circuits_board: engineer::CircuitBoard,
    garden: plant::Garden,
    party: hero::Party,
    agents: agency::UnitGroup,
    fleet: pirate::Fleet,
    legions: legion::Company,
    hunt: fox::Hunt,
    dreams: dreams::Dreams,
    company: army::Company,
    sea: ocean::Sea,
    formation: resonance::Formation,
    inferno: inferno::Inferno,
    neutral: gadgets::Neutral,
    organ_targets: Vec<usize>,
    power_grids: std::collections::HashMap<(u32, u32), crate::thunder::Supply>,
    struck: Vec<usize>,
    relays: Vec<usize>,
    secondary: Vec<usize>,
    reflected: Vec<usize>,
    rows: Vec<Target>,
    deaths: Vec<(usize, usize)>,
    pub events: Vec<Event>,
}

fn offset(left: u128, right: u128) -> i64 {
    ((left >> 64) as u64
        ^ (left as u64).rotate_left(17)
        ^ ((right >> 64) as u64).rotate_left(31)
        ^ (right as u64).rotate_left(47)) as i64
}

impl Battle {
    pub fn reset(&mut self) {
        self.tick = 0;
        self.units.clear();
        self.casters.clear();
        self.circuits.clear();
        self.organs.clear();
        self.water.clear();
        self.lords.clear();
        self.school.clear();
        self.cold.clear();
        self.court.clear();
        self.village.clear();
        self.advanced.clear();
        self.colony.clear();
        self.realm.clear();
        self.coven.clear();
        self.city.clear();
        self.casino.clear();
        self.yard.clear();
        self.inferno.clear();
        self.formation.clear();
        self.raids.clear();
        self.workshop.clear();
        self.circuits_board.clear();
        self.garden.clear();
        self.party.clear();
        self.agents.clear();
        self.fleet.clear();
        self.legions.clear();
        self.hunt.clear();
        self.dreams.clear();
        self.company.clear();
        self.sea.clear();
        self.neutral.clear();
        self.organ_targets.clear();
        self.power_grids.clear();
        self.struck.clear();
        self.relays.clear();
        self.secondary.clear();
        self.reflected.clear();
        self.health.clear();
        self.brains.clear();
        self.positions.clear();
        self.events.clear();
        self.deaths.clear();
        self.candidates.clear();
    }

    pub fn spawn(&mut self, unit: Unit) -> usize {
        let index = self.units.len();
        self.units.push(unit);
        if unit.abilities.aura.duration > 0 && !unit.monster {
            self.casters.push(index);
        }
        self.positions.push(unit.position);
        self.health.push(Health {
            hp: unit.stats.health,
            max: unit.stats.health,
            shield: [0.0; 2],
            cap: 0.0,
            revival: None,
            revived: false,
        });
        self.brains.push(Brain::default());
        index
    }

    pub(crate) fn len(&self) -> usize {
        self.units.len()
    }

    pub(crate) fn target_id(&self, index: usize) -> Option<u64> {
        let brain = &self.brains[index];
        brain
            .target
            .filter(|&j| {
                (brain.pirate.is_none() && brain.agency.is_none() && brain.hero.is_none())
                    || self.valid(index, j)
            })
            .map(|j| self.units[j].id)
    }

    pub fn hp(&self, index: usize) -> f64 {
        self.health[index].hp
    }
    pub fn position(&self, index: usize) -> Position {
        self.positions[index]
    }
    pub fn stacks(&self, index: usize) -> u32 {
        self.brains[index].stacks
    }
    pub fn volley(&mut self, index: usize, extra: u32, bonus_range: f64, limit: f64) {
        self.units[index].abilities.volley = Volley { extra, bonus_range };
        self.units[index].abilities.death_damage_limit = limit;
    }

    pub fn volley_seed(&mut self, index: usize, seed: u64) {
        self.brains[index].next_volley_seed = Some(seed);
    }

    pub fn retaliation(&mut self, index: usize) -> &mut Retaliation {
        &mut self.units[index].abilities.retaliation
    }

    pub fn aura(&mut self, index: usize) -> &mut Aura {
        if !self.units[index].monster && !self.casters.contains(&index) {
            self.casters.push(index);
        }
        &mut self.units[index].abilities.aura
    }

    pub fn kill_boost(&mut self, index: usize, damage: f64, ticks: u32) {
        self.units[index].abilities.kill_bonus = damage;
        self.units[index].abilities.bonus_ticks = ticks;
    }

    pub fn set_forced(&mut self, index: usize, target: Option<usize>) {
        self.brains[index].forced = target;
    }
    pub fn set_shared(&mut self, index: usize, owner: Option<usize>) {
        self.brains[index].shared = owner;
    }
    pub fn set_flags(&mut self, index: usize, hidden: bool, dominated: bool) {
        self.brains[index].hidden = hidden;
        self.brains[index].dominated = dominated;
    }
    pub fn set_vanguard(&mut self, index: usize, preferred: bool) {
        self.brains[index].vanguard = preferred;
    }

    pub fn stun_ticks(&self, index: usize) -> u32 {
        self.brains[index].stun
    }
    pub fn stun(&mut self, index: usize, ticks: u32) {
        self.brains[index].stun = ticks;
    }
    pub fn shield(&mut self, index: usize, physical: f64, magic: f64) {
        self.health[index].shield = [physical, magic];
    }
    pub fn cap(&mut self, index: usize, ratio: f64) {
        self.health[index].cap = ratio;
    }

    /// Team is the defending team, for monsters as well as towers. A plain standalone
    /// simulation keeps separate lanes isolated until the caller groups them.
    pub fn set_team(&mut self, index: usize, team: u32) {
        self.brains[index].team = Some(team);
    }
    pub fn final_defense(&mut self, index: usize, enabled: bool) {
        let previous = self.brains[index].final_defense;
        self.brains[index].final_defense = enabled;
        if previous && !enabled && self.brains[index].pet.is_some() {
            self.refresh_yards();
        }
    }
    pub fn relocate(&mut self, index: usize, position: Position) {
        self.positions[index] = position;
        self.units[index].position = position;
    }
    pub fn set_delay(&mut self, index: usize, ticks: u32) {
        self.brains[index].hit_delay = ticks;
    }
    pub fn sleep(&mut self, index: usize, ticks: u32) {
        self.brains[index].asleep = ticks;
    }
    pub fn add_waypoint(&mut self, index: usize, point: Position) {
        self.brains[index].path.push(point);
    }
    pub fn clear_path(&mut self, index: usize) {
        self.brains[index].path.clear();
        self.brains[index].waypoint = 0;
    }
    pub fn waypoint(&self, index: usize) -> usize {
        self.brains[index].waypoint
    }
    pub fn ready(&mut self, index: usize) {
        self.brains[index].cooldown = 0;
    }
    pub fn cooldown(&self, index: usize) -> u32 {
        self.brains[index].cooldown
    }
    pub fn pending_ticks(&self, index: usize) -> u64 {
        self.brains[index]
            .pending
            .map_or(0, |(at, _)| at.saturating_sub(self.tick))
    }
    pub fn revival_ticks(&self, index: usize) -> u64 {
        self.health[index]
            .revival
            .map_or(0, |at| at.saturating_sub(self.tick))
    }
    pub fn shields(&self, index: usize) -> [f64; 2] {
        self.health[index].shield
    }

    pub fn defenders(&self) -> usize {
        self.units
            .iter()
            .zip(&self.health)
            .zip(&self.brains)
            .filter(|((unit, h), brain)| {
                !unit.monster
                    && !brain.fiend
                    && !brain.device
                    && brain.plant.is_none_or(|k| !self.garden.excluded(k))
                    && brain.legion.is_none_or(|k| self.legions.holds(k))
                    && brain
                        .developer
                        .map_or(h.hp > 0. || h.revival.is_some(), |k| {
                            self.workshop.holds(k, h.hp > 0.)
                        })
            })
            .count()
    }

    pub fn invaders(&self) -> usize {
        self.units
            .iter()
            .zip(&self.health)
            .enumerate()
            .filter(|(i, (unit, h))| unit.monster && h.hp > 0.0 && !self.brains[*i].dominated)
            .count()
    }

    fn allies(&self, i: usize, j: usize) -> bool {
        match (self.brains[i].team, self.brains[j].team) {
            (Some(left), Some(right)) => left == right,
            (None, None) => self.units[i].lane == self.units[j].lane,
            _ => false,
        }
    }
    pub(crate) fn lane_id(&self, i: usize) -> u32 {
        self.units[i].lane
    }
    fn in_lane(&self, i: usize, j: usize) -> bool {
        let defender = if self.units[i].monster { j } else { i };
        self.allies(i, j)
            && (self.units[i].lane == self.units[j].lane || self.brains[defender].final_defense)
            && self.units[i].monster != self.units[j].monster
            && self.health[j].hp > 0.0
    }
    fn valid(&self, i: usize, j: usize) -> bool {
        self.in_lane(i, j)
            && self.brains[j]
                .engineer
                .is_none_or(|k| self.circuits_board.targetable(k))
            && self.brains[j]
                .plant
                .is_none_or(|k| self.garden.targetable(k))
            && !self.brains[j].device
            && (!self.brains[j].hidden || self.tick < self.brains[j].reveal_until)
            && !self.brains[j].dominated
    }
    fn range(&self, i: usize) -> f64 {
        if self.units[i].monster && self.brains[i].final_defense {
            2.0
        } else {
            self.garden.range(i, self.tick, self.units[i].stats.range)
        }
    }

    fn target(&mut self, i: usize) -> Option<usize> {
        if let Some(k) = self.brains[i].neutral {
            return self.neutral_target(i, k);
        }
        let unit = self.units[i];
        let me = self.positions[i];
        let range = self.range(i);
        let deployed = !unit.monster && self.brains[i].final_defense;
        let base_search = if deployed {
            7.0
        } else if unit.monster {
            range.max(8.0)
        } else {
            (range + 4.0).max(24.0)
        };
        let search = self.city_search(i, base_search);
        let usable = |world: &Self, j: usize| {
            world.valid(i, j)
                && (me.distance_sq(world.positions[j]) <= base_search * base_search
                    || world.on_city_sculk(i, j))
        };
        if let Some(forced) = self.brains[i].forced.filter(|&j| usable(self, j)) {
            return Some(forced);
        }
        if let Some(k) = self.brains[i].queen {
            self.grid.query(me, search, &mut self.candidates);
            self.slots.clear();
            for &j in &self.candidates {
                if self.valid(i, j) {
                    self.slots.push(j);
                }
            }
            return self.queen_choose(k, &self.slots);
        }
        if let Some(k) = self.brains[i].fox
            && let Some(j) = self.fox_forced(k, base_search)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].illager
            && let Some(j) = self.raid_forced(k, base_search)
        {
            return Some(j);
        }
        let shared = self.brains[i].shared;
        let candidate = if let Some(owner) = shared {
            self.brains[owner].target.filter(|&j| usable(self, j))
        } else if self.brains[i].search > 0 && self.brains[i].target.is_none_or(|j| usable(self, j))
        {
            if self.brains[i].target.is_none() {
                self.brains[i].search -= 1;
                return None;
            }
            self.brains[i].target
        } else {
            None
        };
        let attackable_only = deployed && (candidate.is_some() || shared.is_some());
        if shared.is_none() && candidate.is_some() {
            self.brains[i].search -= 1;
        }
        if (candidate.is_some() || shared.is_some())
            && (!deployed
                || candidate.is_some_and(|j| {
                    me.distance_sq(self.positions[j]) <= range * range || self.on_city_sculk(i, j)
                }))
        {
            return candidate;
        }
        if !attackable_only {
            self.brains[i].search = if unit.monster { 0 } else { 5 };
        }
        self.grid.query(me, search, &mut self.candidates);
        self.slots.clear();
        self.rows.clear();
        let mut nearest: Option<(usize, f64)> = None;
        for &j in &self.candidates {
            if !self.valid(i, j) {
                continue;
            }
            let dist = me.distance_sq(self.positions[j]);
            let remote = self.on_city_sculk(i, j);
            if dist > base_search * base_search && !remote {
                continue;
            }
            if attackable_only && dist > range * range && !remote {
                continue;
            }
            if nearest.is_none_or(|(_, d)| dist < d) {
                nearest = Some((j, dist));
            }
            if !unit.monster && dist > (range + 1.0) * (range + 1.0) && !remote {
                continue;
            }
            let other = self.units[j];
            let eligible = if unit.monster {
                self.brains[j].vanguard
            } else {
                dist <= range * range
            };
            self.slots.push(j);
            self.rows.push(Target {
                health: self.health[j].hp as f32 as f64,
                max_health: self.health[j].max as f32 as f64,
                priority: other.stats.priority,
                distance_sq: dist,
                feature: if eligible { 1.0 } else { 0.0 },
                uuid_high: offset(unit.uuid, other.uuid),
                ..Target::default()
            });
        }
        if let Some(k) = self.brains[i].hero
            && let Some(j) = self.hero_select(k, &self.slots)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].agency
            && let Some(j) = self.agency_select(k)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].developer
            && let Some(j) = self.developer_select(k)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].fox
            && let Some(j) = self.fox_select(k)
        {
            return Some(j);
        }
        if self.brains[i].dream {
            return self.dream_select(i);
        }
        if let Some(k) = self.brains[i].ocean
            && self.sea.hunter(k)
        {
            return self.slots.iter().copied().reduce(|a, b| {
                if self.health[b].max > self.health[a].max {
                    b
                } else {
                    a
                }
            });
        }
        if let Some(k) = self.brains[i].illager
            && let Some(j) = self.raid_select(k)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].nether
            && let Some((policy, threshold)) = self.inferno.focus(k)
        {
            for (row, &j) in self.rows.iter_mut().zip(&self.slots) {
                row.feature = self.health[j].max;
            }
            if let Some(slot) = choose(&self.rows, policy, threshold) {
                return Some(self.slots[slot]);
            }
        }
        if !unit.monster
            && let Some(j) = self.frost_select(i, &self.slots, false)
        {
            return Some(j);
        }
        if let Some(k) = self.brains[i].village
            && self.village_hunter(k)
            && !self.slots.is_empty()
        {
            return self.slots.iter().copied().reduce(|a, b| {
                if self.health[b].max > self.health[a].max {
                    b
                } else {
                    a
                }
            });
        }
        let selected = if unit.monster {
            choose(&self.rows, Policy::Defense, 0.0)
        } else {
            let threshold = unit.abilities.execute_threshold;
            let execute = if threshold > 0.0 {
                choose(&self.rows, Policy::Fox, threshold)
            } else {
                None
            };
            execute.or_else(|| choose(&self.rows, Policy::Standard, 0.0))
        };
        selected
            .map(|slot| self.slots[slot])
            .or(nearest.map(|v| v.0))
            .or(candidate)
    }

    fn pulse_auras(&mut self) {
        for pos in 0..self.casters.len() {
            let i = self.casters[pos];
            let aura = self.units[i].abilities.aura;
            if self.health[i].hp <= 0.0
                || self.brains[i].scan_ready > self.tick
                || aura.duration == 0
            {
                continue;
            }
            self.grid
                .query(self.positions[i], aura.radius, &mut self.candidates);
            for &j in &self.candidates {
                if self.in_lane(i, j) {
                    self.brains[j]
                        .weaken
                        .apply(self.tick, aura.weaken, aura.duration);
                    self.brains[j]
                        .vulnerable
                        .apply(self.tick, aura.vulnerable, aura.duration);
                    // Tower.tick decrements and returns on the last cooldown tick as well.
                    self.brains[i].scan_ready = self.tick + u64::from(aura.interval) + 1;
                }
            }
        }
    }

    fn attack_amount(&self, i: usize) -> f64 {
        let unit = &self.units[i];
        let boosted = crate::builders::boost_until(
            self.tick,
            self.brains[i].boost_expires,
            self.legacy(i)
                .map_or(unit.stats.damage, |l| l.damage(unit.stats.damage))
                + self.brains[i].damage_gain,
            unit.abilities.kill_bonus + unit.abilities.retaliation.boost,
        );
        let boosted = if unit.monster && self.court.active() {
            boosted * self.queen_scale(i)
        } else {
            boosted
        };
        let amount = boosted
            * (1.0
                - (self.brains[i]
                    .weaken
                    .get(self.tick)
                    .max(self.hunt.weakness(i, self.tick))
                    + self.frost_weakness(i)))
            .max(0.0);
        let amount = if self.dreams.active() && !unit.monster {
            crate::dreams::power(amount, self.dream_state(i).power)
        } else {
            amount
        };
        let amount = self.garden.power(i, self.tick, amount);
        self.brains[i]
            .circuit
            .map_or(amount, |idx| self.scaled_damage(idx, amount))
    }

    fn heal(&mut self, i: usize, amount: f64) {
        if self.brains[i].neutral.is_some()
            || self.brains[i]
                .developer
                .is_some_and(|k| !self.workshop.accepts_heal(k))
        {
            return;
        }
        let hp = &mut self.health[i];
        if hp.hp > 0.0 && amount > 0.0 {
            // The tower owns a double HP value and projects it to a float only on entity sync.
            hp.hp = (hp.hp + amount).min(hp.max);
        }
    }

    fn retaliate(&mut self, i: usize, skill: Retaliation) {
        self.brains[i].boost_expires = self.tick + u64::from(skill.boost_ticks);
        if self.brains[i].thorns_ready > self.tick || skill.radius <= 0.0 {
            return;
        }
        self.grid
            .query(self.positions[i], skill.radius, &mut self.reflected);
        let mut hits = 0;
        for k in 0..self.reflected.len() {
            let other = self.reflected[k];
            if self.in_lane(i, other) {
                let amount = self.attack_amount(i);
                if amount > 0.0 {
                    self.hit(i, other, amount, false);
                    hits += 1;
                }
            }
        }
        if hits > 0 {
            self.heal(i, skill.heal * f64::from(hits));
            self.brains[i].thorns_ready = self.tick + u64::from(skill.cooldown);
        }
    }

    fn fire_volley(&mut self, i: usize, primary: usize, damage: f64, skill: Volley) {
        // World snapshots supply the actual nextLong. A standalone match derives a
        // reproducible seed from the per-match UUID and tick, independent of worker order.
        let seed = self.brains[i].next_volley_seed.take().unwrap_or_else(|| {
            (self.units[i].uuid as u64) ^ self.tick.wrapping_mul(0x9e3779b97f4a7c15)
        });
        self.grid.query(
            self.positions[i],
            self.range(i) + skill.bonus_range.max(0.0),
            &mut self.secondary,
        );
        let mut length = 0;
        for k in 0..self.secondary.len() {
            let other = self.secondary[k];
            // Secondary targets may be stealthed. A primary must never be hit twice.
            if other != primary && self.in_lane(i, other) {
                self.secondary[length] = other;
                length += 1;
            }
        }
        crate::selection::Shuffle::new(seed).permute(&mut self.secondary[..length]);
        for k in 0..length.min(skill.extra as usize) {
            self.hit(i, self.secondary[k], damage, true);
        }
    }

    fn hit(&mut self, i: usize, j: usize, base: f64, lifesteal: bool) {
        self.hit_as(i, j, base, lifesteal, self.units[i].damage_type);
    }

    fn hit_as(&mut self, i: usize, j: usize, base: f64, lifesteal: bool, kind: DamageType) {
        self.resolve_hit(i, j, base, lifesteal, kind);
    }

    // Return the primary kill before wake damage, contagion or a relay can change the target's HP.
    fn resolve_hit(
        &mut self,
        i: usize,
        j: usize,
        base: f64,
        lifesteal: bool,
        kind: DamageType,
    ) -> bool {
        if base <= 0.0 || !self.in_lane(i, j) {
            return false;
        }
        let attacker = self.units[i];
        let defender = self.units[j];
        if self.brains[j].immune_until > self.tick {
            return false;
        }
        let incoming = base
            * (1.0
                + self.inferno.vulnerability(
                    j,
                    self.brains[j]
                        .vulnerable
                        .get(self.tick)
                        .max(self.hunt.vulnerability(j, self.tick)),
                ));
        let external = !defender.monster && self.brains[j].neutral.is_none();
        let field = if self.water.active() && external {
            self.field(j)
        } else {
            0.0
        };
        let incoming = if field > 0.0 {
            f64::from(incoming as f32) * (1.0 - (field + self.skin(j)))
        } else {
            incoming
        };
        let incoming = if let Some(idx) = self.brains[j].circuit {
            incoming * (1.0 - self.circuits[idx].profile.absorb)
        } else {
            incoming
        };
        let incoming = if field == 0.0 && self.brains[j].organ.is_some() {
            f64::from(incoming as f32) * (1.0 - self.skin(j))
        } else {
            incoming
        };
        if incoming <= 0.0 {
            return false;
        }
        let incoming = if self.school.active() && external {
            f64::from(incoming as f32) * self.mage_mitigation(i, j)
        } else {
            incoming
        };
        let incoming = if self.cold.active() && external {
            self.cold_hit(j, base, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].queen {
            self.queen_incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if external && self.village.active() {
            self.village_incoming(j, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].developer {
            self.developer_incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].engineer {
            self.circuits_board.incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].hero {
            self.hero_incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].agency {
            self.agency_incoming(k, i, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].pirate {
            self.fleet.mitigate(k, self.tick, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].legion {
            self.legions.guard(k, self.tick, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].fox {
            self.fox_incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if self.dreams.active() && attacker.monster && !defender.monster {
            self.dreams.guard(i, j, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].army {
            self.company.incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].ocean {
            self.sea.incoming(k, incoming)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].illager {
            self.raids.incoming(k, incoming)
        } else if let Some(k) = self.brains[j].resonance {
            self.formation.incoming(k, incoming, self.tick)
        } else if let Some(k) = self.brains[j].nether {
            self.inferno.incoming(k, incoming)
        } else if let Some(k) = self.brains[j].pet {
            self.pet_incoming(k, incoming)
        } else if let Some(k) = self.brains[j].city {
            self.city_incoming(k, incoming)
        } else if let Some(s) = self.warlock_state(j) {
            crate::end::mitigate(f64::from(incoming as f32), s.reduction)
        } else if let Some(s) = self.end_state(j) {
            crate::end::mitigate(f64::from(incoming as f32), s.reduction)
        } else {
            incoming
        };
        let incoming = if let Some(k) = self.brains[j].insect {
            self.insect_hit(k, incoming)
        } else {
            incoming
        };
        let incoming = if !defender.monster {
            let amount = self.neutral_incoming(i, j, incoming);
            self.brains[j]
                .nether
                .map_or(amount, |k| self.inferno.cap(k, self.hp(j), amount))
        } else {
            incoming
        };
        if incoming <= 0. {
            return false;
        }
        let victim = &mut self.health[j];
        // Tower.damageResolvedTargetResult reads runtime HP before syncing the entity's float HP.
        let previous_hp = victim.hp;
        if defender.monster {
            // SemionMonsterEntity.syncHealth reads the previous float entity HP before each hit.
            victim.hp = victim.hp.min(victim.hp as f32 as f64);
        }
        let shield_slot = match kind {
            DamageType::Physical => Some(0),
            DamageType::Magic => Some(1),
            DamageType::True => None,
        };
        let mut damage = Hit {
            kind,
            amount: crate::builders::pack_mitigation(
                incoming,
                defender.abilities.incoming_reduction,
                0.0,
            ),
            armor: defender.stats.armor,
            resistance: defender.stats.resistance,
            reduction: self.brains[j].armor_loss.get(self.tick),
            shield: shield_slot.map_or(0.0, |idx| victim.shield[idx]),
            health: victim.hp,
            max_health: victim.max,
            cap: victim.cap,
        }
        .resolve();
        if let Some(idx) = shield_slot {
            victim.shield[idx] -= damage.absorbed;
        }
        if let Some(k) = self.brains[j].agency
            && damage.attempted > 0.
            && self.agency_rewind(k, damage.attempted)
        {
            return false;
        }
        if let Some(k) = self.brains[j].legion
            && damage.attempted > 0.
            && self.legion_rescue(k, damage.attempted)
        {
            return false;
        }
        let victim = &mut self.health[j];
        let retaliation = defender.abilities.retaliation;
        if let Some(slot) = self.brains[j].lord {
            // The lord stores double HP and one shared barrier for every damage school.
            let hero = &mut self.lords[slot];
            let [hp, remaining, taken, _] =
                crate::builders::lord_hit(victim.hp, hero.shield, damage.attempted, 0.0, 0.0);
            hero.shield = remaining;
            damage.remaining = hp;
            damage.applied = victim.hp - hp;
            damage.attempted = taken;
        } else if !defender.monster && damage.attempted > 0.0 {
            if retaliation.last_stand_ticks > 0 {
                let stand = crate::undead::stand(
                    damage.attempted,
                    f64::from(victim.hp as f32),
                    self.brains[j].stand_used,
                    false,
                );
                if stand[1] != 0.0 {
                    self.brains[j].stand_used = true;
                    self.brains[j].immune_until =
                        self.tick + u64::from(retaliation.last_stand_ticks);
                    damage.attempted = stand[0];
                }
            }
            // Minecraft LivingEntity stores HP and actuallyHurt's argument as floats.
            // Fox health beyond the entity attribute cap absorbs damage before vanilla float HP.
            damage.remaining = if let Some(k) = self.brains[j].fox {
                let capacity = self.hunt.capacity(k, victim.max);
                let overflow = (victim.hp - capacity).max(0.);
                if overflow >= damage.attempted {
                    victim.hp - damage.attempted
                } else {
                    f64::from(
                        (victim.hp.min(capacity) as f32 - (damage.attempted - overflow) as f32)
                            .max(0.0),
                    )
                }
            } else {
                f64::from((victim.hp as f32 - damage.attempted as f32).max(0.0))
            };
            damage.applied = (victim.hp - damage.remaining).max(0.0);
        }
        if damage.applied > 0.
            && let Some(k) = self.brains[j].queen
        {
            self.court.damaged(k, self.tick);
        }
        victim.hp = damage.remaining;
        self.events.push(Event::Hit {
            source: attacker.id,
            victim: defender.id,
            amount: damage.applied,
            remaining: victim.hp,
        });
        if damage.applied > 0.
            && let Some(k) = self.brains[j].plant
        {
            self.plant_thorns(k, i, damage.applied);
        }
        if damage.attempted > 0.
            && let Some(k) = self.brains[j].warlock
        {
            self.warlock_damaged(k);
        }
        if damage.attempted > 0.
            && self.hp(j) > 0.
            && let Some(k) = self.brains[j].city
        {
            self.city_retaliation(k);
        }
        if damage.applied > 0.
            && self.hp(j) > 0.
            && let Some(k) = self.brains[j].ocean
        {
            self.ocean_damaged(k, damage.applied);
        }
        if self.hp(j) <= 0.
            && let Some(k) = self.brains[j].nether
            && self.nether_transition(k)
        {
            return false;
        }
        let victim = &mut self.health[j];
        if victim.hp <= 0.0 {
            if attacker.abilities.kill_bonus > 0.0 {
                self.brains[i].boost_expires =
                    self.tick + u64::from(attacker.abilities.bonus_ticks);
            }
            self.brains[j].pending = None;
            if defender.monster {
                self.inferno.monster_death(j);
            }
            self.deaths.push((i, j));
            self.events.push(Event::Death {
                source: attacker.id,
                victim: defender.id,
            });
            if !victim.revived && defender.abilities.revive_delay > 0 {
                victim.revival = Some(self.tick + u64::from(defender.abilities.revive_delay));
            }
        }
        if victim.hp <= 0. && self.brains[j].pet.is_some() {
            self.refresh_yards();
        }
        if self.hp(j) <= 0. && self.raids.enabled() {
            self.raid_death(i, j);
        }
        if !defender.monster && self.hp(j) <= 0. {
            self.neutral_death(j);
        }
        if !defender.monster
            && self.hp(j) <= 0.0
            && let Some(idx) = self.brains[j].circuit
        {
            self.discharge(idx);
        }
        if !defender.monster
            && let Some(idx) = self.brains[j].organ
        {
            self.organ_damage(idx, damage.applied);
        }
        if damage.applied > 0.
            && let Some(k) = self.brains[j].village
        {
            self.village_retaliation(k);
        }
        if lifesteal && attacker.abilities.lifesteal > 0.0 {
            self.heal(i, attacker.abilities.lifesteal * base);
        }
        if !defender.monster
            && damage.attempted > 0.0
            && (retaliation.radius > 0.0 || retaliation.boost > 0.0)
        {
            self.retaliate(j, retaliation);
        }
        if let Some(k) = self.brains[j].developer {
            self.workshop.hurt(k, damage.applied, damage.remaining);
        }
        if let Some(k) = self.brains[j].fox {
            self.fox_hurt(k, i, damage.applied);
        }
        if self.hunt.active() && damage.remaining <= 0. && defender.monster {
            self.fox_explosion(i, j);
        }
        if self.dreams.active() && damage.attempted > 0. {
            self.dream_hurt(i, j, (previous_hp - damage.remaining).max(0.));
        }
        damage.remaining <= 0.
    }

    fn settle(&mut self) {
        let mut idx = 0;
        while idx < self.deaths.len() {
            let (source, dead) = self.deaths[idx];
            idx += 1;
            // Summoned fiends never grant nearby-death stacks or hold the defense open.
            if self.brains[dead].fiend || self.brains[dead].neutral.is_some() {
                continue;
            }
            if let Some(k) = self.brains[dead].insect
                && self.insect_death(k)
            {
                continue;
            }
            if let Some(k) = self.brains[dead].end {
                self.end_death(k);
            }
            if let Some(k) = self.brains[dead].gamble {
                self.gamble_death(k);
            }
            if self.coven.active() {
                self.warlock_death(source, dead);
            }
            self.adv_death(dead);
            if self.village.active() {
                self.village_death(dead);
            }
            if let Some(k) = self.brains[dead].queen {
                self.queen_death(k);
            }
            if self.cold.active() && self.units[dead].monster {
                self.frost_death(dead);
            }
            if let Some(k) = self.brains[dead].mage {
                self.core_death(k);
            }
            if self.water.active() {
                self.water_death(dead);
            }
            let victim = self.units[dead];
            if let Some(idx) = self.brains[dead].organ {
                self.body_death(idx);
            }
            if victim.monster && victim.reward > 0 {
                self.events
                    .push(Event::Reward(self.units[source].id, victim.reward));
            }
            for (j, unit) in self.units.iter().enumerate() {
                let bonus = unit.abilities.deaths;
                if unit.monster
                    || !self.allies(dead, j)
                    || self.health[j].hp <= 0.0
                    || self.brains[j].stacks >= bonus.cap
                    || (unit.abilities.death_damage_limit > 0.0
                        && self.brains[j].damage_gain >= unit.abilities.death_damage_limit)
                {
                    continue;
                }
                let source = if victim.monster {
                    crate::lifecycle::DeathSource::Monster
                } else {
                    crate::lifecycle::DeathSource::Tower
                };
                let Some(gain) = crate::lifecycle::nearby_gain(
                    source,
                    self.positions[dead],
                    unit.position,
                    bonus.range,
                    unit.abilities.monster_deaths_only,
                    [
                        self.brains[j].damage_gain,
                        bonus.damage,
                        unit.abilities.death_damage_limit,
                    ],
                ) else {
                    continue;
                };
                self.brains[j].stacks += 1;
                let stacks = f64::from(self.brains[j].stacks);
                self.brains[j].damage_gain = if unit.abilities.death_damage_limit > 0.0 {
                    gain
                } else {
                    stacks * bonus.damage
                };
                self.health[j].max = unit.stats.health + stacks * bonus.health;
                self.health[j].hp = (self.health[j].hp + bonus.health).min(self.health[j].max);
                self.events
                    .push(Event::Stack(unit.id, self.brains[j].stacks));
            }
        }
        if !self.deaths.is_empty() {
            self.settle_city_growth();
            self.cancel_unlinked();
        }
        self.deaths.clear();
    }

    fn advance(&mut self, index: usize, target: Position) {
        let unit = self.units[index];
        if unit.stats.speed <= 0.0 || self.brains[index].root_until > self.tick {
            return;
        }
        let speed = unit.stats.speed * (1.0 - self.slow(index)).max(0.01);
        let next = self.positions[index].approach(target, speed);
        if let Some(k) = self.brains[index].end
            && self.phantom_blocked(k, next)
        {
            return;
        }
        self.positions[index] = next;
        self.grid.relocate(index, next);
        self.events.push(Event::Moved(unit.id, next));
    }

    // Mirrors LaneFollowGoal on a flat unobstructed path. Minecraft is still
    // authoritative for collision, elevation changes and forced teleports.
    fn follow_path(&mut self, index: usize) {
        let brain = &mut self.brains[index];
        let Some(&point) = brain.path.get(brain.waypoint) else {
            return;
        };
        if self.positions[index].distance_sq(point).sqrt() <= 1.2 {
            brain.waypoint += 1;
        }
        if let Some(&next) = brain.path.get(brain.waypoint) {
            self.advance(index, next);
        }
    }

    pub fn step(&mut self) {
        self.tick += 1;
        self.events.clear();
        self.prepare_raids();
        self.legion_open();
        self.tick_insects();
        self.grid.rebuild(self.positions.iter().copied());
        self.tick_dreams();
        self.register_advanced();
        self.tick_gamble();
        self.tick_pets();
        self.tick_raids();
        self.tick_developers();
        self.tick_legion();
        self.tick_foxes();
        self.tick_army();
        self.tick_ocean();
        self.tick_neutral();
        self.tick_nether();
        self.tick_resonance();
        self.tick_city();
        self.tick_warlocks();
        self.tick_end();
        self.refresh_circuits();
        self.tick_frost();
        self.tick_engineer();
        self.tick_plants();
        self.tick_hero();
        self.tick_agency();
        self.tick_pirates();
        self.tick_court();
        self.tick_village();
        self.tick_water();
        self.tick_spells();
        self.tick_school();
        self.pulse_auras();
        self.pulse_hearts();
        self.inferno.cleanup();
        for i in 0..self.units.len() {
            let unit = self.units[i];
            if self.brains[i].insect.is_none() && self.health[i].revival == Some(self.tick) {
                let hp = self.health[i].max * unit.abilities.revive_ratio;
                self.health[i].hp = hp;
                self.health[i].revived = true;
                self.health[i].revival = None;
                self.events.push(Event::Revive(unit.id, hp));
            }
            if self.health[i].hp <= 0.0 {
                continue;
            }
            if let Some((due, j)) = self.brains[i].pending
                && due <= self.tick
            {
                self.brains[i].pending = None;
                if self.brains[i].stun == 0 {
                    self.strike(i, j);
                }
            }
            if self.brains[i].asleep > 0 || (self.dreams.active() && self.dream_state(i).sleep > 0)
            {
                self.brains[i].asleep = self.brains[i].asleep.saturating_sub(1);
                if !unit.monster {
                    self.brains[i].target = None;
                }
                continue;
            }
            if self.brains[i].organ.is_some() {
                continue;
            }
            if !unit.monster
                && (unit.stats.range <= 0.0
                    || self.brains[i]
                        .army
                        .is_some_and(|k| self.company.disabled(k)))
            {
                self.brains[i].target = None;
                self.brains[i].search = 0;
                self.brains[i].cooldown = 0;
                continue;
            }
            let brain = &mut self.brains[i];
            brain.cooldown = brain.cooldown.saturating_sub(1);
            if brain.stun > 0 {
                brain.stun -= 1;
                continue;
            }
            let target = self.target(i);
            if self.brains[i].target != target {
                self.brains[i].target = target;
                self.events
                    .push(Event::Target(unit.id, target.map(|j| self.units[j].id)));
            }
            let Some(j) = target else {
                if unit.monster {
                    self.follow_path(i);
                }
                continue;
            };
            if let Some(k) = self.brains[i].insect
                && self.insect_contact(i, j, k)
            {
                continue;
            }
            let dist = self.positions[i].distance_sq(self.positions[j]);
            let range = self.range(i);
            if dist > range * range && !self.on_city_sculk(i, j) {
                if unit.stats.speed > 0.0
                    && (unit.monster || !self.brains[i].final_defense)
                    && self.brains[i].plant.is_none_or(|k| !self.garden.rolling(k))
                {
                    self.advance(i, self.positions[j]);
                }
                continue;
            }
            if self.brains[i].cooldown > 0 {
                continue;
            }
            self.brains[i].cooldown = self.brains[i].circuit.map_or(unit.stats.interval, |idx| {
                self.scaled_interval(idx, unit.stats.interval)
            });
            if let Some(k) = self.brains[i].queen {
                self.brains[i].cooldown = self.queen_interval(k);
            }
            if self.dreams.active() && !unit.monster {
                let speed = self.dream_state(i).haste;
                if speed > 0. {
                    self.brains[i].cooldown =
                        crate::rules::attack_period(f64::from(unit.stats.interval), 1. + speed, 1)
                            as u32;
                }
            }
            if let Some(k) = self.brains[i].army {
                let speed = self.company.speed(k);
                if speed > 0. {
                    self.brains[i].cooldown =
                        crate::rules::attack_period(f64::from(unit.stats.interval), 1. + speed, 1)
                            as u32;
                }
            }
            if let Some(k) = self.brains[i].illager {
                self.brains[i].cooldown = self.raids.interval(k);
            }
            if let Some(k) = self.brains[i].resonance {
                self.brains[i].cooldown = self.formation.interval(k);
            }
            if let Some(k) = self.brains[i].nether {
                self.brains[i].cooldown = crate::rules::attack_period(
                    f64::from(unit.stats.interval),
                    self.inferno.multiplier(k),
                    1,
                ) as u32;
            }
            if !unit.monster && self.brains[i].neutral.is_none() && self.village.active() {
                self.brains[i].cooldown = self.village_period(i, self.brains[i].cooldown);
            }
            let reduction = self.brains[i]
                .attack_slow
                .get(self.tick)
                .max(self.hunt.fatigue(i, self.tick))
                + if self.dreams.active() {
                    self.dream_state(i).fatigue
                } else {
                    0.
                }
                + self.frost_fatigue(i)
                + self.queen_slow(i);
            if unit.monster && reduction > 0.0 {
                self.brains[i].cooldown = crate::rules::attack_period(
                    f64::from(self.brains[i].cooldown),
                    1.0 - reduction,
                    1,
                ) as u32;
            }
            if unit.monster && self.brains[i].dread_until > self.tick {
                self.brains[i].cooldown =
                    crate::rules::attack_period(f64::from(self.brains[i].cooldown), 0.0, 1) as u32;
            }
            if !unit.monster && self.brains[i].neutral.is_none() && self.water.active() {
                let bonus = self.support_speed(i);
                if bonus > 0.0 {
                    self.brains[i].cooldown = crate::rules::attack_period(
                        f64::from(self.brains[i].cooldown),
                        1.0 + bonus,
                        1,
                    ) as u32;
                }
            }
            if unit.monster && self.brains[i].hit_delay > 0 {
                if let Some((_, earlier)) = self.brains[i].pending.take() {
                    self.strike(i, earlier);
                }
                let due = self.tick + u64::from(self.brains[i].hit_delay);
                self.brains[i].reveal_until = due + 20;
                self.brains[i].pending = Some((due, j));
            } else {
                self.strike(i, j);
            }
        }
        self.gamble_regen();
        self.settle();
    }

    fn strike(&mut self, i: usize, j: usize) {
        if !self.in_lane(i, j) {
            return;
        }
        let unit = self.units[i];
        if let Some(k) = self.brains[i].neutral {
            self.neutral_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].nether {
            self.nether_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].resonance {
            self.resonance_strike(k, j, true);
            return;
        }
        if let Some(k) = self.brains[i].developer {
            self.developer_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].plant {
            self.plant_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].hero {
            self.hero_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].agency {
            self.agency_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].pirate {
            self.pirate_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].legion {
            self.legion_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].fox {
            self.fox_strike(k, j);
            return;
        }
        if self.brains[i].dream {
            self.dream_strike(i, j, 1.);
            return;
        }
        if let Some(k) = self.brains[i].army {
            self.army_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].ocean {
            self.ocean_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].illager {
            self.illager_strike(k, j, true);
            return;
        }
        if let Some(k) = self.brains[i].pet {
            self.pet_strike(k, j, 1., true);
            return;
        }
        if let Some(k) = self.brains[i].gamble {
            self.gamble_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].warlock
            && self.warlock_strike(k, j)
        {
            return;
        }
        if let Some(k) = self.brains[i].end {
            self.end_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].queen {
            self.queen_strike(k, j);
            return;
        }
        if let Some(k) = self.brains[i].village {
            self.village_strike(k, j, 1., true);
            return;
        }
        let mut amount = self.attack_amount(i);
        if !unit.monster && self.village.active() {
            amount *= 1. + self.village_smith(i);
        }
        amount = self.adv_damage(i, amount);
        if (self.health[j].hp as f32 / self.health[j].max as f32) as f64
            <= unit.abilities.execute_threshold
        {
            amount *= 1.0 + unit.abilities.execute_bonus.max(0.0);
        }
        amount = self.adv_scale(i, amount);
        if let Some(k) = self.brains[i].frost {
            amount = self.frost_damage(k, Some(j), amount);
        }
        let previous = self.health[j].hp;
        self.hit(i, j, amount, true);
        if !unit.monster && self.hp(j) < previous {
            self.relay_hit(i, j, amount);
        }
        if self.brains[i].legacy.is_some() && self.health[j].hp < previous {
            self.legacy_splash(i, j, amount);
        }
        if let Some(k) = self.brains[i].frost {
            self.splash_frost(k, j, amount, self.health[j].hp < previous, false);
        }
        if let Some(slot) = self.brains[i].water {
            self.water_attack(slot, j, self.health[j].hp < previous);
        }
        if let Some(idx) = self.brains[i].circuit {
            self.thunder_attack(idx, j, amount, self.health[j].hp < previous);
        }
        if !unit.monster && unit.abilities.volley.extra > 0 {
            self.fire_volley(i, j, amount, unit.abilities.volley);
        }
        if unit.abilities.extra_hit_ratio > 0.0 && self.health[j].hp > 0.0 {
            self.hit(i, j, amount * unit.abilities.extra_hit_ratio, true);
        }
        if unit.abilities.splash_radius > 0.0 {
            self.grid.query(
                self.positions[j],
                unit.abilities.splash_radius,
                &mut self.candidates,
            );
            for k in 0..self.candidates.len() {
                let other = self.candidates[k];
                if j != other {
                    self.hit(i, other, amount * unit.abilities.splash_ratio, true);
                }
            }
        }
    }
}
