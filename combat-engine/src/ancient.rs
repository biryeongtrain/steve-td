//! Ancient City uses horizontal floor cells. The host determines which blocks are eligible.
use crate::spatial::Position;
use std::cmp::Reverse;
use std::collections::{BinaryHeap, HashMap, HashSet};

pub const CATALYST: u8 = 0;
pub const SENSOR: u8 = 1;
pub const SHRIEKER: u8 = 2;
pub const WARDEN: u8 = 3;

#[derive(Default, Clone, Copy, Debug)]
pub struct Profile {
    pub owner: u32,
    pub role: u8,
    pub damage: f64,
    pub cooldown: u32,
    pub radius: f64,
    pub reduction: f64,
    pub mark: f64,
    pub mark_ticks: u32,
    pub health_ratio: f64,
    pub slow: f64,
    pub slow_ticks: u32,
    pub secondary: f64,
    pub targets: usize,
    pub extra: usize,
    pub resonance_cap: f64,
    pub full: u32,
    pub max: u32,
    pub growth_cap: u32,
    pub cap: f64,
    pub income: f64,
    pub detected: bool,
    pub share_radius: f64,
    pub share_limit: usize,
    pub unlimited: bool,
    pub sonic: bool,
    pub pulse_centers: usize,
    pub pulse_limit: usize,
    pub pulse_radius: f64,
    pub pulse_ratio: f64,
    pub pulse_cooldown: u32,
    pub retaliation: u32,
    pub order: u32,
    pub starting_cooldown: u32,
    pub active: bool,
    pub start_pulse: u32,
    pub prior_growth: u32,
}
#[derive(Default, Clone, Copy, Debug, PartialEq)]
pub struct State {
    pub casts: u32,
    pub cooldown: u32,
    pub retaliation: u32,
    pub pulses: u32,
    pub pulse_ticks: u32,
    pub territory: u32,
    pub growth: u32,
    pub resonance: f64,
    pub active: bool,
    pub mark: f64,
    pub hits: u32,
    pub sites: u32,
}

pub fn resonance(count: f64, full: f64, max: f64, cap: f64) -> f64 {
    let threshold = full.max(1.).min(max.max(1.));
    (count.max(0.) / threshold * cap.max(0.)).min(cap.max(0.))
}
pub fn combined(bonus: f64, cap: f64) -> f64 {
    bonus.max(0.).min(cap.max(0.))
}
pub fn income(damage: f64, sent: bool, multiplier: f64) -> f64 {
    if sent {
        damage * multiplier.max(0.)
    } else {
        damage
    }
}
pub fn magic(base: f64, bonus: f64) -> f64 {
    base.max(0.) * (1. + bonus)
}
pub fn hp_damage(hp: f64, max: f64, ratio: f64, missing: bool) -> f64 {
    let value = hp.max(0.);
    if missing {
        (max - value).max(0.) * ratio
    } else {
        value * ratio
    }
}
pub fn sonic(base: f64, extra: f64, resonating: bool, card: f64) -> f64 {
    base.max(1.) + if resonating { extra.max(0.) } else { 0. } + card
}
pub fn ready(now: f64, next: f64, cooldown: f64) -> f64 {
    if now < next { -1. } else { now + cooldown }
}
pub fn damage_taken(base: f64, reduction: f64) -> f64 {
    base * (1. - reduction).max(0.)
}

pub type Cell = (i32, i32);
pub fn cell(position: Position) -> Cell {
    (position.x.floor() as i32, position.z.floor() as i32)
}

#[derive(Clone, Default)]
pub struct Territory {
    floor: HashMap<Cell, i32>,
    main: HashMap<Cell, i32>,
    last: HashMap<Cell, i32>,
    pub(crate) next_pulse: u64,
    pub(crate) growth: u32,
}
impl Territory {
    pub fn allow(&mut self, at: Cell, y: i32) {
        self.floor.insert(at, y);
    }
    pub fn seed(&mut self, at: Cell, y: i32, final_defense: bool) {
        self.allow(at, y);
        if final_defense {
            self.last.insert(at, y);
        } else {
            self.main.insert(at, y);
        }
    }
    pub fn count(&self) -> u32 {
        self.main.len() as u32
    }
    pub fn resonates(&self, at: Cell) -> bool {
        self.main.contains_key(&at) || self.last.contains_key(&at)
    }
    fn blocks(&self, final_defense: bool) -> &HashMap<Cell, i32> {
        if final_defense {
            &self.last
        } else {
            &self.main
        }
    }
    pub fn center(&self, at: Cell, final_defense: bool) -> Option<Position> {
        self.blocks(final_defense).get(&at).map(|&y| Position {
            x: f64::from(at.0) + 0.5,
            y: f64::from(y) + 1.,
            z: f64::from(at.1) + 0.5,
        })
    }
    pub fn range(&self, source: Position, base: f64, final_defense: bool) -> f64 {
        self.blocks(final_defense)
            .iter()
            .fold(base, |r, (&(x, z), &y)| {
                let pos = Position {
                    x: f64::from(x) + 0.5,
                    y: f64::from(y) + 1.,
                    z: f64::from(z) + 0.5,
                };
                r.max(source.distance_sq(pos).sqrt() + 2.)
            })
    }
    /// Mirrors AncientCityStates.frontierOrder even when several disjoint islands exist.
    pub fn spread(&mut self, origin: Cell, amount: u32, final_defense: bool) -> u32 {
        if amount == 0 {
            return 0;
        }
        let blocks = if final_defense {
            &mut self.last
        } else {
            &mut self.main
        };
        let mut added = 0;
        if blocks.is_empty()
            && let Some(&y) = self.floor.get(&origin)
        {
            blocks.insert(origin, y);
            added += 1;
        }
        let mut frontier = BinaryHeap::new();
        let mut queued = HashSet::new();
        let mut enqueue =
            |(x, z): Cell, blocks: &HashMap<Cell, i32>, frontier: &mut BinaryHeap<_>| {
                for at in [(x, z - 1), (x, z + 1), (x - 1, z), (x + 1, z)] {
                    if !blocks.contains_key(&at)
                        && queued.insert(at)
                        && let Some(&y) = self.floor.get(&at)
                    {
                        let distance = at.0.abs_diff(origin.0) + at.1.abs_diff(origin.1);
                        frontier.push(Reverse((distance, at, y)));
                    }
                }
            };
        for &at in blocks.keys() {
            enqueue(at, blocks, &mut frontier);
        }
        while added < amount
            && let Some(Reverse((_, at, y))) = frontier.pop()
        {
            blocks.insert(at, y);
            added += 1;
            enqueue(at, blocks, &mut frontier);
        }
        added
    }

    pub fn kill(&mut self, at: Cell, cap: u32, max: u32) -> bool {
        if self.growth >= cap || self.count() >= max {
            return false;
        }
        let Some(&y) = self.floor.get(&at) else {
            return false;
        };
        if let std::collections::hash_map::Entry::Vacant(entry) = self.main.entry(at) {
            entry.insert(y);
        } else if self.spread(at, 1, false) == 0 {
            return false;
        }
        self.growth += 1;
        true
    }
}

impl Profile {
    pub fn bonus(&self, s: State, mark: f64) -> f64 {
        combined(s.resonance + mark, self.cap)
    }
    pub fn spell(&self, s: State, base: f64, mark: f64, sent: bool) -> f64 {
        income(magic(base, self.bonus(s, mark)), sent, self.income)
    }
}
