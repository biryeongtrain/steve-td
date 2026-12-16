//! Stable target selection for one acquisition. Never reorder candidates on an exact tie.
use std::cmp::Ordering;
use std::panic::catch_unwind;

#[derive(Clone, Copy, Debug, Default)]
#[repr(C)]
pub struct Target {
    pub health: f64,
    pub max_health: f64,
    pub priority: f64,
    pub progress: f64,
    pub distance_sq: f64,
    pub feature: f64,
    pub secondary: f64,
    pub uuid_high: i64,
    pub uuid_low: i64,
}

const _: () = assert!(size_of::<Target>() == 72);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum Policy {
    Standard = 1,
    Nearest,
    Farthest,
    Strongest,
    Weakest,
    Front,
    Priority,
    ProgressPriority,
    StrongPriority,
    Ratio,
    Fox,
    Queen,
    Invasion,
    Refrigerated,
    Giant,
    Dream,
    Archer,
    Rogue,
    Cluster,
    Defense,
    Wither,
    HighestHealth,
}

const POLICIES: [Policy; 22] = [
    Policy::Standard,
    Policy::Nearest,
    Policy::Farthest,
    Policy::Strongest,
    Policy::Weakest,
    Policy::Front,
    Policy::Priority,
    Policy::ProgressPriority,
    Policy::StrongPriority,
    Policy::Ratio,
    Policy::Fox,
    Policy::Queen,
    Policy::Invasion,
    Policy::Refrigerated,
    Policy::Giant,
    Policy::Dream,
    Policy::Archer,
    Policy::Rogue,
    Policy::Cluster,
    Policy::Defense,
    Policy::Wither,
    Policy::HighestHealth,
];

impl Target {
    fn ratio(self) -> f64 {
        if self.max_health <= 0.0 {
            1.0
        } else {
            (self.health as f32 / self.max_health as f32) as f64
        }
    }
    fn accepts(self, policy: Policy, threshold: f64) -> bool {
        match policy {
            Policy::Fox => {
                self.feature != 0.0
                    && self.max_health > 0.0
                    && self.health / self.max_health <= threshold
            }
            Policy::Invasion | Policy::Refrigerated => self.feature != 0.0,
            _ => true,
        }
    }
    fn rank(&self, other: &Self, policy: Policy, threshold: f64) -> Ordering {
        use Policy::*;
        let near = || other.distance_sq.total_cmp(&self.distance_sq);
        let strong = || self.max_health.total_cmp(&other.max_health);
        let priority = || self.priority.total_cmp(&other.priority);
        let progress = || self.progress.total_cmp(&other.progress);
        let first = || self.feature.total_cmp(&other.feature);
        match policy {
            Standard => priority()
                .then_with(|| self.uuid_high.cmp(&other.uuid_high))
                .then_with(near),
            Nearest => near(),
            Farthest => near().reverse(),
            Strongest => strong(),
            HighestHealth => self.health.total_cmp(&other.health),
            Weakest => other.health.total_cmp(&self.health),
            Front => progress(),
            Priority => priority(),
            ProgressPriority => progress().then_with(priority),
            StrongPriority => strong().then_with(priority),
            Ratio => other.ratio().total_cmp(&self.ratio()),
            Wither => {
                // Entity health is capped/rounded independently of the logical maximum.
                let big = self.feature >= threshold;
                big.cmp(&(other.feature >= threshold)).then_with(|| {
                    if big {
                        first()
                    } else {
                        other.ratio().total_cmp(&self.ratio())
                    }
                })
            }
            Fox => (other.health / other.max_health)
                .total_cmp(&(self.health / self.max_health))
                .then_with(near),
            Queen => first().then_with(|| {
                if self.feature > 0.0 {
                    other.secondary.total_cmp(&self.secondary)
                } else {
                    strong()
                }
            }),
            Invasion => strong().then_with(priority).then_with(near),
            Refrigerated | Defense => priority().then_with(near),
            Giant => first()
                .then_with(strong)
                .then_with(near)
                .then_with(|| other.uuid_high.cmp(&self.uuid_high))
                .then_with(|| other.uuid_low.cmp(&self.uuid_low)),
            Dream => first()
                .then_with(|| self.secondary.total_cmp(&other.secondary))
                .then_with(near),
            Archer => first().then_with(strong).then_with(near),
            Rogue => (other.health / other.max_health.max(1.0))
                .total_cmp(&(self.health / self.max_health.max(1.0)))
                .then_with(near),
            Cluster => first().then_with(near),
        }
    }
}

pub fn choose(rows: &[Target], policy: Policy, threshold: f64) -> Option<usize> {
    let best = |prefer: Option<f64>| -> Option<usize> {
        let mut result = None;
        for (i, row) in rows.iter().enumerate() {
            if !row.accepts(policy, threshold) {
                continue;
            }
            if let Some(distance) = prefer
                && (row.feature == 0.0 || (row.distance_sq - distance).abs() >= 1.0e-9)
            {
                continue;
            }
            if result.is_none_or(|index| row.rank(&rows[index], policy, threshold).is_gt()) {
                result = Some(i);
            }
        }
        result
    };
    let winner = best(None)?;
    if policy == Policy::Defense {
        best(Some(rows[winner].distance_sq)).or(Some(winner))
    } else {
        Some(winner)
    }
}

/// # Safety
/// The Java arena retains an aligned input buffer with at least count initialized records.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn semion_select_target(
    code: i32,
    threshold: f64,
    input: *const Target,
    count: i32,
) -> i32 {
    if input.is_null()
        || !input.is_aligned()
        || !(1..=65536).contains(&count)
        || !threshold.is_finite()
        || code < 1
    {
        return -2;
    }
    let Some(&policy) = POLICIES.get(code as usize - 1) else {
        return -2;
    };
    catch_unwind(|| {
        let rows = unsafe { std::slice::from_raw_parts(input, count as usize) };
        if rows.iter().any(|t| {
            !t.health.is_finite()
                || !t.max_health.is_finite()
                || !t.priority.is_finite()
                || !t.progress.is_finite()
                || !t.distance_sq.is_finite()
                || !t.feature.is_finite()
                || !t.secondary.is_finite()
        }) {
            return -2;
        }
        choose(rows, policy, threshold).map_or(-1, |i| i as i32)
    })
    .unwrap_or(-3)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stable_ties_and_distance_override() {
        let mut rows = [Target {
            priority: 20.0,
            distance_sq: 4.0,
            ..Target::default()
        }; 3];
        assert_eq!(choose(&rows, Policy::Standard, 0.0), Some(0));
        rows[2].priority = 2.0;
        rows[2].feature = 1.0;
        rows[2].distance_sq += 0.5e-9;
        assert_eq!(choose(&rows, Policy::Defense, 0.0), Some(2));
        rows[2].distance_sq += 1e-9;
        assert_eq!(choose(&rows, Policy::Defense, 0.0), Some(0));
        rows[1].uuid_high = i64::MAX;
        assert_eq!(choose(&rows, Policy::Standard, 0.0), Some(1));
    }
    #[test]
    fn thresholds_do_not_reorder_ties() {
        let mut rows = [Target {
            health: 30.0,
            max_health: 100.0,
            feature: 1.0,
            ..Target::default()
        }; 2];
        rows[1].max_health = 200.0;
        assert_eq!(choose(&rows, Policy::Fox, 0.15), Some(1));
        assert_eq!(choose(&rows, Policy::Fox, 0.14), None);
        assert_eq!(choose(&rows, Policy::Queen, 0.0), Some(0));
        rows[1].feature = 2.0;
        assert_eq!(choose(&rows, Policy::Queen, 0.0), Some(1));
        rows[0].feature = 4000.0;
        rows[1].feature = 2000.0;
        assert_eq!(choose(&rows, Policy::Wither, 100.0), Some(0));
        assert_eq!(choose(&rows, Policy::Wither, 5000.0), Some(1));
    }
}
