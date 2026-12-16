//! Ordered combat events. Each batch describes one immutable snapshot. Minecraft callbacks
//! stay on the server thread, which rechecks mutable inputs before committing the next row.
use crate::bridge::Input;
use crate::spatial::Position;
use std::cmp::Ordering;

const SLOTS: u64 = 101;
const FORM_UP: u64 = 102;
const DEATH: u64 = 103;
const REVIVAL: u64 = 104;
const AREA: u64 = 105;
const SHUFFLE: u64 = 106;
const PACK: u64 = 107;
const ACTIONS: u64 = 108;
const POWER: u64 = 109;
const ORDERED_TARGETS: u64 = 110;
const PRESSURE_WALL: u64 = 111;
const BOSS: u64 = 112;

fn integer(n: f64) -> Option<i32> {
    let value = n as i32;
    (value as f64 == n).then_some(value)
}

fn point(row: &[f64]) -> Position {
    Position {
        x: row[0],
        y: row[1],
        z: row[2],
    }
}

#[derive(Debug)]
struct Slot {
    occupied: i32,
    distance: f64,
    x: i32,
    z: i32,
}

impl Slot {
    fn order(&self, other: &Self, ranged: bool) -> Ordering {
        let distance = self.distance.total_cmp(&other.distance);
        self.occupied
            .cmp(&other.occupied)
            .then(if ranged { distance } else { distance.reverse() })
            .then(self.x.cmp(&other.x))
            .then(self.z.cmp(&other.z))
    }
}

// Header: slot count, boss XYZ, ranged threshold. Slots: XYZ + occupancy.
// Remainder: each tower's range and participation, in Java insertion order.
fn assign(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let h = &input[0].args;
    let count = usize::try_from(integer(h[0])?).ok()?;
    if count == 0 || count + 1 >= input.len() {
        return None;
    }
    let boss = point(&h[1..]);
    let mut slots = Vec::with_capacity(count);
    for row in &input[1..=count] {
        let [x, y, z, n, ..] = row.args;
        let position = Position {
            x: x + 0.5,
            y,
            z: z + 0.5,
        };
        let occupied = integer(n)?;
        if occupied < 0 {
            return None;
        }
        slots.push(Slot {
            occupied,
            distance: boss.distance_sq(position).sqrt(),
            x: integer(x)?,
            z: integer(z)?,
        });
    }
    for i in count + 1..input.len() {
        let [range, participates, ..] = input[i].args;
        if participates == 0.0 {
            output[i][0] = -1.0;
            continue;
        }
        let ranged = range > h[4];
        let best = slots
            .iter()
            .enumerate()
            .min_by(|a, b| a.1.order(b.1, ranged))?
            .0;
        let selected = &mut slots[best];
        output[i] = [best as f64, selected.occupied as f64, 0.0, 0.0];
        selected.occupied = selected.occupied.checked_add(1)?;
    }
    Some(())
}

// Two header rows followed by one output row per active monster.
// Input direction comes from two positions along the actual lane path.
fn form_up(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    if input.len() < 3 {
        return None;
    }
    let h = &input[0].args;
    let [
        min_x,
        max_x,
        min_z,
        max_z,
        columns,
        rows,
        lateral_spacing,
        row_spacing,
        ..,
    ] = input[1].args;
    let columns = usize::try_from(integer(columns)?).ok()?;
    let rows = usize::try_from(integer(rows)?).ok()?;
    if columns == 0 || rows == 0 || min_x > max_x || min_z > max_z {
        return None;
    }
    let dx = h[0] - h[3];
    let dz = h[2] - h[5];
    let square = dx * dx + dz * dz;
    let (fx, fz, lx, lz) = if square <= 1.0e-6 {
        (0.0, 1.0, 1.0, 0.0)
    } else {
        let length = square.sqrt();
        (dx / length, dz / length, -dz / length, dx / length)
    };
    for (index, out) in output[2..].iter_mut().enumerate() {
        let back = (index / columns % rows) as f64 * row_spacing;
        let side = ((index % columns) as f64 - (columns - 1) as f64 / 2.0) * lateral_spacing;
        *out = [
            (h[0] - fx * back + lx * side).clamp(min_x, max_x),
            h[1],
            (h[2] - fz * back + lz * side).clamp(min_z, max_z),
            0.0,
        ];
    }
    Some(())
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum DeathSource {
    Monster,
    Tower,
}

/// A full stack still receives the kill notification (e.g. reserve bone charges).
pub fn nearby_gain(
    source: DeathSource,
    death: Position,
    origin: Position,
    radius: f64,
    only_monsters: bool,
    growth: [f64; 3],
) -> Option<f64> {
    let r = radius.max(0.0);
    if (only_monsters && source == DeathSource::Tower) || death.distance_sq(origin) > r * r {
        return None;
    }
    Some((growth[0] + growth[1]).min(growth[2]))
}

fn gains(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    if input.len() < 2 {
        return None;
    }
    let position = point(&input[0].args);
    let source = match input[0].args[3] {
        0.0 => DeathSource::Monster,
        1.0 => DeathSource::Tower,
        _ => return None,
    };
    for (t, out) in input[1..].iter().zip(&mut output[1..]) {
        let [_, _, _, radius, only_monsters, previous, delta, limit, ..] = t.args;
        if let Some(value) = nearby_gain(
            source,
            position,
            point(&t.args),
            radius,
            only_monsters != 0.0,
            [previous, delta, limit],
        ) {
            *out = [1.0, value, 0.0, 0.0];
        }
    }
    Some(())
}

// Each row keeps its original slot. For capped attacks the second column is a
// permutation by distance then Java UUID order. Predicate callbacks run once on the host.
fn area(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let center = point(&input[0].args);
    let radius_sq = input[0].args[3];
    if radius_sq < 0.0 {
        return None;
    }
    let limit = integer(input[0].args[4])?;
    if limit < 1 {
        return None;
    }
    let mut inside = 0;
    for (cmd, row) in input[1..].iter().zip(&mut output[1..]) {
        let d = point(&cmd.args).distance_sq(center);
        row[0] = if d <= radius_sq {
            inside += 1;
            1.0
        } else {
            0.0
        };
        row[2] = d;
    }
    if inside > limit {
        let mut order: Vec<usize> = (1..input.len())
            .filter(|&idx| output[idx][0] == 1.0)
            .collect();
        order.sort_by(|&a, &b| {
            let left = &input[a].args;
            let right = &input[b].args;
            // Four 32-bit pieces: signed MSW followed by unsigned LSW for each signed Java long.
            output[a][2]
                .total_cmp(&output[b][2])
                .then_with(|| left[3..7].partial_cmp(&right[3..7]).unwrap())
        });
        for (i, index) in order.iter().enumerate() {
            output[i + 1][1] = (*index - 1) as f64;
        }
    }
    output[0][0] = f64::from(inside);
    Some(())
}

pub fn revival(remaining: i32) -> (i32, bool) {
    if remaining <= 0 {
        (remaining, false)
    } else {
        (remaining - 1, remaining == 1)
    }
}

fn actions(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    for (cmd, out) in input.iter().zip(output) {
        let cooldown = integer(cmd.args[0])?;
        let state = integer(cmd.args[1])?;
        // Dead and sleeping towers freeze both positive and zero cooldowns.
        let (kind, remaining) = match state {
            0 | 1 => (0, cooldown),
            2 if cooldown > 0 => (1, cooldown - 1),
            2 => (2, cooldown),
            _ => return None,
        };
        out[0] = f64::from(kind);
        out[1] = f64::from(remaining);
    }
    Some(())
}

pub(crate) fn evaluate(input: &[Input], output: &mut [[f64; 4]]) -> bool {
    if input.is_empty() || input.len() != output.len() || input.len() > 4096 {
        return false;
    }
    let op = input[0].op;
    if input
        .iter()
        .any(|r| r.op != op || !r.args.iter().all(|v| v.is_finite()))
    {
        return false;
    }
    output.fill([0.0; 4]);
    let ok = match op {
        SLOTS => assign(input, output),
        FORM_UP => form_up(input, output),
        PACK => crate::pack::evaluate(input, output),
        ACTIONS => actions(input, output),
        POWER => crate::thunder::evaluate(input, output),
        ORDERED_TARGETS => crate::body::targets(input, output),
        PRESSURE_WALL => crate::atlantis::evaluate(input, output),
        BOSS => crate::boss::plan(&input[0].args, input[1..].iter().map(|i| &i.args))
            .map(|decision| output[0] = decision),
        DEATH => gains(input, output),
        AREA => area(input, output),
        SHUFFLE => crate::selection::ordered(&input[0].args, output),
        REVIVAL => {
            for (cmd, out) in input.iter().zip(output.iter_mut()) {
                let Some(ticks) = integer(cmd.args[0]) else {
                    return false;
                };
                let (remaining, revive) = revival(ticks);
                *out = [remaining as f64, if revive { 1.0 } else { 0.0 }, 0.0, 0.0];
            }
            Some(())
        }
        _ => None,
    };
    ok.is_some() && output.iter().flatten().all(|v| v.is_finite())
}

#[cfg(test)]
mod tests {
    use super::*;
    fn row(op: u64, values: &[f64]) -> Input {
        let mut args = [0.0; 11];
        args[..values.len()].copy_from_slice(values);
        Input { op, args }
    }
    #[test]
    fn limited_area_orders_by_distance_then_signed_java_uuid() {
        let input = [
            row(AREA, &[0.0, 0.0, 0.0, 4.0, 2.0]),
            row(AREA, &[0.0, 0.0, 2.0, 0.0, 1.0]),
            row(AREA, &[0.0, 2.0, 0.0, -1.0, 4_294_967_295.0]),
            row(AREA, &[1.0, 0.0, 0.0]),
            row(AREA, &[1.0, 2.0, 0.0]),
        ];
        let mut out = [[0.0; 4]; 5];
        assert!(evaluate(&input, &mut out));
        assert_eq!(out[0][0], 3.0);
        assert_eq!(out.map(|r| r[1]), [0.0, 2.0, 1.0, 0.0, 0.0]);
        assert_eq!(out[4][0], 0.0);
    }

    #[test]
    fn weighted_occupancy_is_committed_in_request_order() {
        let data = [
            row(SLOTS, &[3.0, 0.5, 65.0, 10.5, 3.0]),
            row(SLOTS, &[0.0, 64.0, 8.0]),
            row(SLOTS, &[0.0, 64.0, 2.0]),
            row(SLOTS, &[0.0, 64.0, 5.0]),
            row(SLOTS, &[3.0, 1.0]),
            row(SLOTS, &[8.0, 1.0]),
            row(SLOTS, &[1.0, 0.0]),
            row(SLOTS, &[2.0, 1.0]),
            row(SLOTS, &[8.0, 1.0]),
        ];
        let mut out = [[0.0; 4]; 9];
        assert!(evaluate(&data, &mut out));
        assert_eq!(
            out.map(|v| v[0]),
            [0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, 2.0, 0.0]
        );
        assert_eq!(out[8][1], 1.0);
    }
    #[test]
    fn formation_wraps_and_clamps_degenerate_direction() {
        let mut data = vec![
            row(FORM_UP, &[5.0, 9.0, 6.0, 5.0, 8.0, 6.0]),
            row(FORM_UP, &[4.0, 6.0, 1.0, 10.0, 5.0, 20.0, 0.9, 0.9]),
        ];
        data.extend((0..101).map(|_| row(FORM_UP, &[])));
        let mut out = vec![[0.0; 4]; data.len()];
        assert!(evaluate(&data, &mut out));
        assert_eq!(out[2], [4.0, 9.0, 6.0, 0.0]);
        assert_eq!(out[2], out[102]);
        assert_eq!(out[101], [6.0, 9.0, 1.0, 0.0]);
        data[1].args[4] = 0.0;
        assert!(!evaluate(&data, &mut out));
    }
    #[test]
    fn deaths_use_three_dimensional_radius_and_independent_caps() {
        let mut data = [
            row(DEATH, &[0.0, 4.0, 0.0, 1.0]),
            row(DEATH, &[0.0, 0.0, 0.0, 4.0, 1.0, 0.0, 2.0, 4.0]),
            row(DEATH, &[0.0, 0.0, 0.0, 4.0, 0.0, 3.0, 2.0, 4.0]),
            row(DEATH, &[0.0, 0.0, 0.0, 3.9, 0.0, 3.0, 2.0, 4.0]),
        ];
        let mut out = [[0.0; 4]; 4];
        assert!(evaluate(&data, &mut out));
        assert_eq!(out[1], [0.0; 4]);
        assert_eq!(out[2], [1.0, 4.0, 0.0, 0.0]);
        assert_eq!(out[3], [0.0; 4]);
        data[0].args[3] = 0.0;
        assert!(evaluate(&data, &mut out));
        assert_eq!(out[1], [1.0, 2.0, 0.0, 0.0]);
        assert_eq!(revival(0), (0, false));
        assert_eq!(revival(1), (0, true));
        assert_eq!(revival(2), (1, false));
    }
}
