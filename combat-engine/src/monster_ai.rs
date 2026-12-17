//! Decisions are evaluated as a batch. Only the host can commit world effects.
//! Action codes are shared with MonsterOrders.Action (explicit wire values).

const IDLE: f64 = 0.;
const STOP: f64 = 1.;
const FOLLOW: f64 = 2.;
const BOSS: f64 = 3.;
const CHASE: f64 = 4.;
const STRIKE: f64 = 5.;
const WAIT: f64 = 6.;
const RELEASE: f64 = 7.;
const REACHED: f64 = 8.;

pub(crate) fn decide(row: &[f64; 11]) -> Option<[f64; 4]> {
    let &[
        kind,
        distance_sq,
        range,
        cd,
        period,
        waypoint,
        count,
        speed,
        base,
        stun,
        sleep,
    ] = row;
    if distance_sq < 0.
        || cd < 0.
        || period < 1.
        || waypoint < 0.
        || count < 0.
        || !matches!(kind, 0. | 1. | 2. | 3.)
    {
        return None;
    }
    // A sleeping attacker pauses recovery. Stun consumes recovery but blocks the swing.
    let attacking = kind != 0.;
    let mut next = waypoint;
    let mut remaining = cd;
    if attacking && sleep == 0. {
        remaining = (cd - 1.).max(0.);
    }
    let action = if stun != 0. || (attacking && sleep != 0.) {
        STOP
    } else if !attacking {
        if count == 0. {
            IDLE
        } else if next >= count {
            BOSS
        } else {
            if distance_sq.sqrt() <= 1.2 {
                next += 1.;
            }
            if next >= count { REACHED } else { FOLLOW }
        }
    } else if kind == 3. {
        IDLE
    } else if kind == 2. {
        RELEASE
    } else if distance_sq > range * range {
        CHASE
    } else if remaining != 0. {
        WAIT
    } else {
        remaining = period;
        STRIKE
    };
    let step = if action == FOLLOW || action == CHASE {
        base * speed
    } else {
        0.
    };
    Some([action, remaining, next, step])
}

/// Steering input to a world-space displacement. Preserve Minecraft's f32 traction
/// and yaw table, and f64 vector operations, including their order of evaluation.
/// A negative traction denotes airborne movement with the supplied flying speed.
pub(crate) fn travel(row: &[f64; 11]) -> Option<[f64; 4]> {
    let &[vx, vy, vz, x, y, z, sin, cos, speed, traction, drag] = row;
    if !(-1.0..=1.).contains(&traction) || !(0.0..=1.).contains(&drag) {
        return None;
    }
    let friction = if traction < 0. {
        1.0_f32
    } else {
        traction as f32
    };
    let scale = if traction > 0.6 {
        (speed as f32 * (0.21600002_f32 / (friction * friction * friction))) as f64
    } else {
        speed
    };
    let damping = (friction * drag as f32) as f64;
    let sq = x * x + y * y + z * z;
    if sq < 1.0e-7 {
        return Some([vx + 0., vy + 0., vz + 0., damping]);
    }
    let norm = if sq > 1. { sq.sqrt() } else { 1. };
    let (x, y, z) = (x / norm * scale, y / norm * scale, z / norm * scale);
    Some([
        vx + (x * cos - z * sin),
        vy + y,
        vz + (z * cos + x * sin),
        damping,
    ])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn follow_and_transition_at_exact_waypoint() {
        let mut row = [0., 1.44, 0., 0., 1., 0., 2., 0.5, 1., 0., 0.];
        assert_eq!(decide(&row), Some([FOLLOW, 0., 1., 0.5]));
        row[5] = 1.;
        assert_eq!(decide(&row), Some([REACHED, 0., 2., 0.]));
        row[5] = 2.;
        assert_eq!(decide(&row), Some([BOSS, 0., 2., 0.]));
    }

    #[test]
    fn attack_cadence_and_cancellation() {
        let mut row = [1., 4., 2., 2., 9., 0., 0., 0.5, 1.1, 0., 1.];
        assert_eq!(decide(&row), Some([STOP, 2., 0., 0.]));
        row[10] = 0.;
        row[9] = 1.;
        assert_eq!(decide(&row), Some([STOP, 1., 0., 0.]));
        row[9] = 0.;
        assert_eq!(decide(&row), Some([WAIT, 1., 0., 0.]));
        row[3] = 1.;
        assert_eq!(decide(&row), Some([STRIKE, 9., 0., 0.]));
        row[1] = 4.01;
        assert_eq!(decide(&row), Some([CHASE, 0., 0., 0.55]));
        row[0] = 2.;
        assert_eq!(decide(&row), Some([RELEASE, 0., 0., 0.]));
    }

    #[test]
    fn impulse_rotation_and_airborne_momentum() {
        let mut row = [0.25, 0.3, -0.25, 0., 0., 2., 1., 0., 0.5, -1., 0.75];
        assert_eq!(travel(&row), Some([-0.25, 0.3, -0.25, 0.75]));
        row[5] = 0.;
        row[9] = 0.5;
        assert_eq!(travel(&row), Some([0.25, 0.3, -0.25, 0.375]));
    }
}
