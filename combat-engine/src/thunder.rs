//! Owner-local power generation, attack scaling, stored attacks and shock rules.
use crate::bridge::Input;

#[derive(Clone, Copy, Default, Debug)]
pub struct Supply {
    pub generation: f64,
    pub consumption: f64,
}

impl Supply {
    pub fn load(self) -> f64 {
        if self.generation <= 0.0 {
            f64::MAX
        } else {
            self.consumption / self.generation
        }
    }

    pub fn add(&mut self, node: Node, health: f64, max: f64, alive: bool) -> f64 {
        let mut amount = 0.0;
        if alive || node.retain_rod {
            amount = (node.min + (node.max - node.min) * node.roll) * node.multiplier;
        }
        if alive {
            if max > 0.0 && node.health_to_power > 0.0 {
                amount += node.health_to_power * (1.0 - health / max).clamp(0.0, 1.0);
            }
            self.consumption += node.draw;
        }
        self.generation += amount;
        amount
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Node {
    pub min: f64,
    pub max: f64,
    pub multiplier: f64,
    pub roll: f64,
    pub retain_rod: bool,
    pub health_to_power: f64,
    pub draw: f64,
}

impl Default for Node {
    fn default() -> Self {
        Self {
            min: 0.0,
            max: 0.0,
            multiplier: 1.0,
            roll: 0.0,
            retain_rod: false,
            health_to_power: 0.0,
            draw: 0.0,
        }
    }
}

#[derive(Clone, Copy, Default, Debug)]
pub struct Curve {
    pub base: f64,
    pub floor: f64,
    pub bonus: f64,
    pub ceiling: f64,
    pub penalty: f64,
    pub slowdown: f64,
}

impl Curve {
    pub fn factors(self, load: f64, has_power: bool) -> [f64; 4] {
        let progress = if load >= self.ceiling {
            1.0
        } else if load <= 1.0 {
            0.0
        } else {
            (load - 1.0) / (self.ceiling - 1.0)
        };
        let damage = if load <= self.floor {
            1.0 + self.bonus
        } else if load < 1.0 {
            1.0 + self.bonus * (1.0 - (load - self.floor) / (1.0 - self.floor))
        } else {
            1.0 - self.penalty * progress
        };
        let speed = 1.0 - self.slowdown * progress;
        let room = if has_power {
            (1.0 - load).clamp(0.0, 1.0)
        } else {
            0.0
        };
        [damage, speed, room, 0.0]
    }
}

pub(crate) fn evaluate(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let mut grid = Supply {
        generation: input[0].args[0],
        consumption: 0.0,
    };
    let roll = input[0].args[1];
    for (cmd, out) in input[1..].iter().zip(&mut output[1..]) {
        let [
            min,
            max,
            multiplier,
            retain,
            health_to_power,
            draw,
            health,
            maximum,
            alive,
            _,
            _,
        ] = cmd.args;
        if (retain != 0.0 && retain != 1.0) || (alive != 0.0 && alive != 1.0) {
            return None;
        }
        let node = Node {
            min,
            max,
            roll,
            multiplier,
            retain_rod: retain == 1.0,
            health_to_power,
            draw,
        };
        let generation = grid.add(node, health, maximum, alive != 0.0);
        *out = [generation, grid.generation, grid.consumption, 0.0];
    }
    output[0] = [grid.generation, grid.consumption, grid.load(), 0.0];
    Some(())
}

pub fn charge(idle: i32, shots: i32, threshold: f64, limit: i32) -> [f64; 4] {
    let next = idle.wrapping_add(1);
    if f64::from(next) >= threshold {
        [0.0, f64::from(shots.wrapping_add(1).min(limit)), 0.0, 0.0]
    } else {
        [f64::from(next), f64::from(shots), 0.0, 0.0]
    }
}

pub fn interval(base: i32, speed: f64) -> i32 {
    if speed >= 1.0 {
        return base;
    }
    let exact = f64::from(base) / speed.max(0.1);
    let rounded = exact.floor() + f64::from(exact - exact.floor() >= 0.5);
    (rounded.max(1.0) as i64) as i32
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Profile {
    pub owner: u32,
    pub curve: Curve,
    pub node: Node,
    pub surge: f64,
    pub absorb: f64,
    pub chain_count: u32,
    pub chain_radius: f64,
    pub chain_ratio: f64,
    pub stun: u32,
    pub cooldown: u32,
    pub immunity: u32,
    pub mark_ticks: u32,
    pub vulnerable: f64,
    pub weaken: f64,
    pub discharge: f64,
    pub radius: f64,
    pub squirrel: bool,
    pub battery_ticks: f64,
    pub battery_limit: i32,
    pub battery_ratio: f64,
    pub relays: u32,
    pub relay_targets: u32,
    pub relay_ratio: f64,
}

#[derive(Default, Debug)]
pub(crate) struct Circuit {
    pub tower: usize,
    pub profile: Profile,
    pub scanned: Option<u64>,
    pub grid: Supply,
    pub idle: i32,
    pub stored: i32,
    pub stun_ready: u64,
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn no_supply_is_not_spare_power_and_production_preserves_the_shared_storm_roll() {
        let mut g = Supply::default();
        assert_eq!(g.load(), f64::MAX);
        let rod = Node {
            min: 18.0,
            max: 135.0,
            multiplier: 2.0,
            roll: 0.25,
            retain_rod: true,
            ..Node::default()
        };
        assert_eq!(g.add(rod, 0.0, 100.0, false), 94.5);
        let tank = Node {
            health_to_power: 120.0,
            ..Node::default()
        };
        assert_eq!(g.add(tank, 25.0, 100.0, true), 90.0);
        assert_eq!(g.add(tank, 0.0, 100.0, false), 0.0);
    }

    #[test]
    fn load_curve_is_continuous_at_floor_balance_and_ceiling() {
        let c = Curve {
            base: 80.0,
            floor: 0.5,
            bonus: 0.22,
            ceiling: 1.3,
            penalty: 0.4,
            slowdown: 0.3,
        };
        assert_eq!(c.factors(0.5, true), [1.22, 1.0, 0.5, 0.0]);
        assert_eq!(c.factors(1.0, true), [1.0, 1.0, 0.0, 0.0]);
        assert_eq!(c.factors(1.3, true), [0.6, 0.7, 0.0, 0.0]);
        assert_eq!(interval(11, 0.7), 16);
        assert_eq!(charge(19, 3, 20.0, 3), [0.0, 3.0, 0.0, 0.0]);
    }
}
