#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum DamageType {
    Physical,
    Magic,
    True,
}

#[derive(Clone, Copy, Debug)]
pub struct Hit {
    pub kind: DamageType,
    pub amount: f64,
    pub armor: f64,
    pub resistance: f64,
    pub reduction: f64,
    pub shield: f64,
    pub health: f64,
    pub max_health: f64,
    pub cap: f64,
}

#[derive(Debug, PartialEq)]
pub struct Damage {
    pub attempted: f64,
    pub applied: f64,
    pub absorbed: f64,
    pub remaining: f64,
}

impl Hit {
    pub fn resolve(self) -> Damage {
        let defense = match self.kind {
            DamageType::Physical => self.armor * (1.0 - self.reduction.clamp(0.0, 1.0)),
            DamageType::Magic => self.resistance,
            DamageType::True => 0.0,
        };
        let (mut amount, absorbed) = if self.kind == DamageType::True {
            (self.amount, 0.0)
        } else {
            let effective = self.amount * 100.0 / (100.0 + defense.max(0.0));
            let absorbed = self.shield.min(effective.max(0.0));
            (effective - absorbed, absorbed)
        };
        // A shield absorbs the entire pre-cap hit, including damage beyond the per-hit limit.
        if self.cap > 0.0 {
            amount = amount.min(self.max_health * self.cap);
        }
        Damage {
            attempted: amount,
            applied: self.health.min(amount),
            absorbed,
            remaining: (self.health - amount).max(0.0),
        }
    }
}

pub fn target_score(
    progress: f64,
    priority: f64,
    role: f64,
    siege: bool,
    threshold: f64,
    bonus: f64,
) -> f64 {
    progress * 100.0
        + priority
        + role
        + if siege && progress >= threshold {
            bonus
        } else {
            0.0
        }
}

pub fn attack_period(interval: f64, speed: f64, minimum: i32) -> i32 {
    minimum.max((interval / speed.max(0.01)).ceil() as i32)
}

pub fn dispatch(level: i32, enemy: bool, base: f64, step: f64, guard_step: f64, max: i32) -> f64 {
    if enemy {
        base + step * ((level.clamp(1, max) - 1) as f64)
    } else {
        1.0 + guard_step * ((level.max(1) - 1) as f64)
    }
}

pub fn status(previous: f64, ticks: f64, added: f64, duration: f64) -> (f64, f64) {
    if added > previous {
        (added, duration)
    } else if added == previous {
        (added, ticks.max(duration))
    } else {
        (previous, ticks)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn actual_damage_excludes_overkill() {
        let first = Hit {
            kind: DamageType::Physical,
            amount: 100.0 * 1.2 * 0.75,
            armor: 20.0,
            resistance: 0.0,
            reduction: 0.0,
            shield: 0.0,
            health: 100.0,
            max_health: 100.0,
            cap: 0.0,
        };
        assert_eq!(first.resolve().remaining, 25.0);
        let next = Hit {
            amount: 40.0 * 1.2 * 0.75,
            health: 25.0,
            ..first
        };
        assert_eq!(
            next.resolve(),
            Damage {
                attempted: 30.0,
                applied: 25.0,
                absorbed: 0.0,
                remaining: 0.0
            }
        );
    }

    #[test]
    fn typed_shields_and_caps() {
        let hit = Hit {
            kind: DamageType::Magic,
            amount: 60.0,
            armor: 100.0,
            resistance: 20.0,
            reduction: 0.0,
            shield: 35.0,
            health: 80.0,
            max_health: 100.0,
            cap: 0.1,
        };
        assert_eq!(
            hit.resolve(),
            Damage {
                attempted: 10.0,
                applied: 10.0,
                absorbed: 35.0,
                remaining: 70.0
            }
        );
        assert_eq!(
            Hit {
                kind: DamageType::Physical,
                ..hit
            }
            .resolve()
            .absorbed,
            30.0
        );
        assert_eq!(
            Hit {
                kind: DamageType::True,
                ..hit
            }
            .resolve()
            .absorbed,
            0.0
        );
    }
}
