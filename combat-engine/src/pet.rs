//! Companion growth and round rules shared by the Fabric bridge and isolated matches.
pub const OWNER: u8 = 0;
pub const DOG: u8 = 1;
pub const CAT: u8 = 2;
pub const BIRD: u8 = 3;

#[derive(Default, Clone, Copy)]
pub struct Profile {
    pub player: u32,
    pub role: u8,
    pub radius: u32,
    pub grid: [i32; 3],
    pub loyalty: Option<[i32; 3]>,
    pub grant: f64,
    pub exponent: f64,
    pub cap_scale: f64,
    pub walk_base: f64,
    pub per_tile: f64,
    pub flat: f64,
    pub passive: f64,
    pub kills: u32,
    pub praise_limit: f64,
    pub power: f64,
    pub growth: f64,
    pub lost: f64,
    pub cap: f64,
    pub threshold: f64,
    pub reduction: f64,
    pub mate_damage: f64,
    pub mate_health: f64,
    pub solo: f64,
    pub splash: f64,
    pub targets: u32,
    pub splash_ratio: f64,
    pub heal: f64,
    pub early: bool,
    pub early_patients: u32,
    pub family: bool,
    pub patients: u32,
    pub hits: u32,
    pub allies: u32,
    pub assist: f64,
    pub initial_bond: f64,
    pub partial: u32,
    pub initial_hp: f64,
    pub rounds: u32,
    // Java supplies the result of Math.pow for its current layout, never the award itself.
    pub count: u32,
    pub divisor: f64,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct State {
    pub bond: f64,
    pub partial: u32,
    pub praise: f64,
    pub adult: bool,
    pub owner: Option<usize>,
    pub active: bool,
    pub neighbors: u32,
    pub size: u32,
    pub family: bool,
    pub solo: bool,
    pub multiplier: f64,
    pub leader_hits: u32,
    pub assists: u32,
}

pub fn walk(base: f64, per_tile: f64, flat: f64, count: u32) -> f64 {
    if flat > 0. {
        flat
    } else {
        base + per_tile * f64::from(8u32.saturating_sub(count))
    }
}

pub fn gain(bond: f64, increase: f64, cap: f64) -> f64 {
    let total = bond + increase;
    if cap > 0. { total.min(cap) } else { total }
}

pub fn growth(bond: f64, per_point: f64) -> f64 {
    1. + bond.max(0.) * per_point
}

pub fn pack(size: u32, bonus: f64) -> f64 {
    f64::from(size.saturating_sub(1)) * bonus.max(0.)
}

pub fn power(growth: f64, solo: f64, mates: f64, modifier: f64) -> f64 {
    growth * (1. + solo) * (1. + mates) * modifier
}

pub fn health(base: f64, growth: f64, mates: f64) -> f64 {
    base * (growth * (1. + mates))
}

pub fn rescale(hp: f64, old: f64, new: f64) -> f64 {
    if old <= 0. { 0. } else { new * (hp / old) }
}

pub fn mitigate(amount: f64, reduction: f64) -> f64 {
    amount * (1. - reduction)
}

pub fn distance(a: [i32; 3], b: [i32; 3]) -> u32 {
    a.into_iter()
        .zip(b)
        .map(|(x, y)| x.abs_diff(y))
        .max()
        .unwrap_or_default()
}

impl Profile {
    pub fn adult(&self, bond: f64) -> bool {
        self.role != OWNER && (self.threshold <= 0. || bond >= self.threshold)
    }
    pub fn grant_to(&self, count: u32, companion: &Self) -> f64 {
        if count == 0 {
            return 0.;
        }
        let divisor = if companion.count == count && companion.divisor > 0. {
            companion.divisor
        } else {
            f64::from(count).powf(self.exponent)
        };
        self.grant / divisor
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn flat_walk_overrides_open_tiles_and_frozen_divisor_is_scoped_to_one_occupancy() {
        let p = Profile {
            grant: 20.,
            exponent: 1.,
            count: 3,
            divisor: 6.,
            ..Default::default()
        };
        assert_eq!(p.grant_to(0, &p), 0.);
        assert_eq!(p.grant_to(3, &p), 20. / 6.);
        assert_eq!(p.grant_to(2, &p), 10.);
        assert_eq!(walk(1., 0.5, 0., 2), 4.);
        assert_eq!(walk(1., 0.5, 0., 12), 1.);
        assert_eq!(walk(1., 0.5, 3., 1), 3.);
        assert_eq!(gain(90., 20., 100.), 100.);
        assert_eq!(gain(90., 20., 0.), 110.);
        assert_eq!(rescale(37., 74., 200.), 100.);
        assert_eq!(pack(0, 0.08), 0.);
        assert_eq!(distance([4, 3, 2], [3, 4, 3]), 1);
    }
}
