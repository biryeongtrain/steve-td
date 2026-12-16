//! Stateful effects which use the world's tick clock and never advance a shared RNG.
#[derive(Default, Clone, Copy, Debug)]
pub struct Volley {
    pub extra: u32,
    pub bonus_range: f64,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct Retaliation {
    pub boost: f64,
    pub boost_ticks: u32,
    pub radius: f64,
    pub cooldown: u32,
    pub heal: f64,
    pub last_stand_ticks: u32,
}

#[derive(Default, Clone, Copy, Debug)]
pub struct Aura {
    pub radius: f64,
    pub duration: u32,
    pub interval: u32,
    pub weaken: f64,
    pub vulnerable: f64,
}

#[derive(Default, Clone, Copy, Debug)]
pub(crate) struct Effect {
    magnitude: f64,
    expires: u64,
}

impl Effect {
    pub(crate) fn get(self, now: u64) -> f64 {
        if self.expires > now {
            self.magnitude
        } else {
            0.0
        }
    }

    pub(crate) fn apply(&mut self, now: u64, amount: f64, duration: u32) {
        if amount <= 0.0 || duration == 0 {
            return;
        }
        let expires = now + u64::from(duration);
        let old = self.get(now);
        if amount > old || (amount == old && expires > self.expires) {
            self.magnitude = amount;
            self.expires = expires;
        }
    }
}

pub(crate) fn stand(damage: f64, health: f64, used: bool, immune: bool) -> [f64; 4] {
    let mut result = [damage, 0.0, 0.0, 0.0];
    if damage > 0.0 {
        if immune {
            result[0] = 0.0;
        } else if !used && damage as f32 >= health as f32 {
            result[0] = (health - 1.0).max(0.0);
            result[1] = 1.0;
        }
    }
    result
}

pub(crate) fn counter(current: i32, interval: i32) -> [f64; 4] {
    let kills = current.wrapping_add(1);
    let interval = interval.max(1);
    [
        (kills % interval) as f64,
        (kills / interval) as f64,
        0.0,
        0.0,
    ]
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stand_compares_float_before_subtracting_one_and_triggers_at_one_hp() {
        assert_eq!(
            stand(99.99999999, 100.0, false, false),
            [99.0, 1.0, 0.0, 0.0]
        );
        assert_eq!(stand(1.0, 1.0, false, false), [0.0, 1.0, 0.0, 0.0]);
        assert_eq!(stand(10.0, 1.0, true, true), [0.0; 4]);
        assert_eq!(stand(10.0, 1.0, true, false)[0], 10.0);
    }

    #[test]
    fn overlapping_auras_replace_weaker_effects_and_only_refresh_equal_strength() {
        let mut effect = Effect::default();
        effect.apply(1, 0.1, 40);
        effect.apply(2, 0.2, 3);
        effect.apply(3, 0.1, 50);
        effect.apply(4, 0.2, 3);
        assert_eq!(effect.get(6), 0.2);
        assert_eq!(effect.get(7), 0.0);
    }
}
