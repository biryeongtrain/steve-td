//! LaneRegionLayout.progressAt for every current monster. Compare Euclidean distances
//! (including the final sqrt) to preserve Java's first-segment tie break at crossings.
use crate::spatial::Position;

#[derive(Clone, Copy, Debug, Default)]
#[repr(C)]
pub(crate) struct Location {
    pub pos: Position,
    progress: f64,
    nearest: f64,
}

const _: () = assert!(size_of::<Position>() == 24 && size_of::<Location>() == 40);

fn delta(to: Position, from: Position) -> Position {
    Position {
        x: to.x - from.x,
        y: to.y - from.y,
        z: to.z - from.z,
    }
}

fn dot(a: Position, b: Position) -> f64 {
    a.x * b.x + a.y * b.y + a.z * b.z
}

fn finite(a: Position) -> bool {
    a.x.is_finite() && a.y.is_finite() && a.z.is_finite()
}

pub(crate) fn project(path: &[Position], rows: &mut [Location]) -> bool {
    if path.len() < 2 || !path.iter().copied().all(finite) {
        return false;
    }
    for row in rows.iter_mut() {
        if !finite(row.pos) {
            return false;
        }
        row.nearest = f64::MAX;
        row.progress = 0.0;
    }
    let mut walked = 0.0;
    for pair in path.windows(2) {
        let from = pair[0];
        let segment = delta(pair[1], from);
        let length = dot(segment, segment).sqrt();
        if length == 0.0 {
            continue;
        }
        let denominator = length * length;
        for row in rows.iter_mut() {
            let t = (dot(delta(row.pos, from), segment) / denominator).clamp(0.0, 1.0);
            let closest = Position {
                x: from.x + segment.x * t,
                y: from.y + segment.y * t,
                z: from.z + segment.z * t,
            };
            let distance = closest.distance_sq(row.pos).sqrt();
            if distance < row.nearest {
                row.nearest = distance;
                row.progress = walked + length * t;
            }
        }
        walked += length;
    }
    if !walked.is_finite() {
        return false;
    }
    for row in rows.iter_mut() {
        row.progress = if walked <= 0.0 {
            1.0
        } else {
            (row.progress / walked).clamp(0.0, 1.0)
        };
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn first_segment_wins_and_zero_length_is_finished() {
        let a = Position::default();
        let b = Position { x: 10.0, ..a };
        let mut rows = [Location {
            pos: Position { x: 5.0, ..a },
            ..Location::default()
        }; 2];
        rows[1].pos.x = -1.0;
        assert!(project(&[a, b, b, a], &mut rows));
        assert_eq!(rows[0].progress, 0.25);
        assert_eq!(rows[1].progress, 0.0);
        assert!(project(&[a, a], &mut rows));
        assert_eq!(rows[1].progress, 1.0);
        rows[1].pos.x = f64::NAN;
        assert!(!project(&[a, b], &mut rows));
    }
}
