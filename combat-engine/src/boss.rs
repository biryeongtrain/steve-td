//! Final defense. Damage commits and a fresh splash query after the primary hit belong to the host.
use crate::spatial::Position;

pub fn damage(base: f64, round: f64, scale: f64, summoned: bool, multiplier: f64) -> f64 {
    let amount = base * (1.0 + (round - 1.0).max(0.0) * scale);
    if summoned {
        amount * multiplier
    } else {
        amount
    }
}

const WAIT: f64 = 0.0;
const STRIKE: f64 = 1.0;
const PULL: f64 = 2.0;

fn point(row: &[f64; 11]) -> Position {
    Position {
        x: row[0],
        y: row[1],
        z: row[2],
    }
}

/// Return [candidate index, action, pull X, pull Z]. Entity IDs break exact distance ties.
/// The host supplies Math.hypot for ranged targets to preserve its rounding on both platforms.
pub(crate) fn plan<'a>(
    header: &[f64; 11],
    rows: impl Iterator<Item = &'a [f64; 11]>,
) -> Option<[f64; 4]> {
    let origin = point(header);
    let [_, _, _, reach_sq, cooldown, step, ..] = *header;
    if reach_sq < 0.0 || step < 0.0 || cooldown < 0.0 || cooldown != f64::from(cooldown as i32) {
        return None;
    }
    let mut best = None;
    for (i, row) in rows.enumerate() {
        let [_, _, _, id, ranged, horizontal, ..] = *row;
        if id != f64::from(id as i32) || !matches!(ranged, 0.0 | 1.0) || horizontal < 0.0 {
            return None;
        }
        let distance = origin.distance_sq(point(row));
        if !distance.is_finite() {
            return None;
        }
        if distance > reach_sq && ranged == 0.0 {
            continue;
        }
        let rank = (distance, id as i32);
        if best.is_none_or(|(previous, _, _)| rank < previous) {
            best = Some((rank, i, row));
        }
    }
    let Some(((distance, _), i, target)) = best else {
        return Some([-1.0, WAIT, 0.0, 0.0]);
    };
    if distance <= reach_sq {
        let action = if cooldown == 0.0 { STRIKE } else { WAIT };
        return Some([i as f64, action, 0.0, 0.0]);
    }
    let horizontal = target[5];
    if horizontal <= 0.001 {
        return Some([i as f64, WAIT, 0.0, 0.0]);
    }
    let p = point(target);
    let movement = step.min(horizontal);
    let x = p.x + (origin.x - p.x) / horizontal * movement;
    let z = p.z + (origin.z - p.z) / horizontal * movement;
    Some([i as f64, PULL, x, z])
}

#[cfg(test)]
mod tests {
    use super::*;

    fn row(x: f64, y: f64, id: i32, ranged: bool) -> [f64; 11] {
        let mut data = [0.0; 11];
        data[..6].copy_from_slice(&[x, y, 0., id.into(), ranged.into(), x.abs()]);
        data
    }

    fn header(cooldown: f64) -> [f64; 11] {
        [0., 0., 0., 9., cooldown, 0.45, 0., 0., 0., 0., 0.]
    }

    #[test]
    fn ties_range_and_cooldown() {
        let rows = [
            row(3.0, 0., 12, false),
            row(-3.0, 0., -1, true),
            row(0., 4.0, 1, false),
        ];
        assert_eq!(plan(&header(0.), rows.iter()), Some([1., STRIKE, 0., 0.]));
        assert_eq!(plan(&header(1.), rows.iter()), Some([1., WAIT, 0., 0.]));
        assert_eq!(
            plan(&header(0.), rows[2..].iter()),
            Some([-1., WAIT, 0., 0.])
        );
    }

    #[test]
    fn pull_on_cooldown_without_overshoot_or_vertical_motion() {
        for (x, action, new_x) in [
            (4., PULL, 3.55),
            (0.12, PULL, 0.),
            (0.001, WAIT, 0.),
            (0., WAIT, 0.),
        ] {
            assert_eq!(
                plan(&header(5.), [row(x, 5., 1, true)].iter()),
                Some([0., action, new_x, 0.])
            );
        }
    }

    #[test]
    fn reject_bad_inputs_even_after_matching() {
        let mut rows = [row(1., 0., 2, false), row(3., 0., 3, false)];
        for (index, value) in [(3, 2.5), (4, 2.), (5, -1.)] {
            rows[1] = row(3., 0., 3, false);
            rows[1][index] = value;
            assert!(plan(&header(0.), rows.iter()).is_none());
        }
        assert!(plan(&header(-1.), rows.iter()).is_none());
    }

    #[test]
    fn round_scaling_then_summon_bonus() {
        assert_eq!(damage(18., 1., 0.1, false, 3.), 18.);
        assert_eq!(damage(18., 6., 0.1, true, 3.), 81.);
    }
}
