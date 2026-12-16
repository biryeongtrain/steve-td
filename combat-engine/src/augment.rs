//! Board-wide combat augments. Input order and slot weights are those of PlayerLane.towers().
use std::collections::HashSet;

const FIELD: u32 = 1;
const ATTACKER: u32 = 2;
const BLOCKS_SOLO: u32 = 4;
const ROLE: u32 = 8;
const TRIANGLE: u32 = 16;
const TWINS: u32 = 32;
const SOLO: u32 = 64;
const HEAT_TARGET: u32 = 128;
const HEAT_TYPE: u32 = 256;

#[derive(Clone, Copy, Debug)]
pub struct Placement {
    pub flags: u32,
    pub kind: u32,
    pub position: [f64; 3],
    pub triangle_radius: f64,
    pub solo_radius: f64,
    pub required_neighbors: i32,
    pub heat: i32,
    pub heat_limit: i32,
    pub weight: i32,
}

impl Placement {
    pub fn decode(row: &[f64; 11]) -> Option<Self> {
        let &[
            flags,
            kind,
            x,
            y,
            z,
            triangle_radius,
            solo_radius,
            required,
            heat,
            cap,
            weight,
        ] = row;
        if !row.iter().all(|v| v.is_finite()) || !(0.0..512.0).contains(&flags) || kind < 0.0 {
            return None;
        }
        Some(Self {
            flags: flags as u32,
            kind: kind as u32,
            position: [x, y, z],
            triangle_radius,
            solo_radius,
            required_neighbors: required as i32,
            heat: heat as i32,
            heat_limit: cap as i32,
            weight: weight as i32,
        })
    }

    fn has(self, flags: u32) -> bool {
        self.flags & flags == flags
    }

    fn distance_sq(&self, other: &Self) -> f64 {
        let dx = self.position[0] - other.position[0];
        let dy = self.position[1] - other.position[1];
        let dz = self.position[2] - other.position[2];
        dx * dx + dy * dy + dz * dz
    }
}

pub fn formations(board: &[Placement], out: &mut [[f64; 4]]) {
    let mut groups = HashSet::new();
    let mut slots = 0i32;
    let mut twin_slots = 0i32;
    for (index, t) in board.iter().enumerate() {
        let triangle = t.has(TRIANGLE | FIELD) && !t.has(ROLE);
        let solo = t.has(SOLO | ATTACKER);
        let twins = t.has(TWINS | ATTACKER);
        let mut neighbors = 0;
        let mut blocked = false;
        let mut same = 1;
        if triangle || solo || twins {
            for (j, other) in board.iter().enumerate() {
                if index == j {
                    continue;
                }
                if twins && other.has(ATTACKER) && t.kind == other.kind {
                    same += 1;
                }
                if triangle || solo {
                    let dist = t.distance_sq(other);
                    if triangle && other.has(FIELD) && dist <= t.triangle_radius * t.triangle_radius
                    {
                        neighbors += 1;
                    }
                    if solo && other.has(BLOCKS_SOLO) && dist <= t.solo_radius * t.solo_radius {
                        blocked = true;
                    }
                }
            }
        }
        let paired = twins && same == 2;
        slots = slots.wrapping_add(t.weight);
        if paired {
            groups.insert(t.kind);
            twin_slots = twin_slots.wrapping_add(t.weight);
        }
        let hot = t.has(HEAT_TARGET | HEAT_TYPE) && t.heat < t.heat_limit;
        let bits = u8::from(triangle && neighbors >= t.required_neighbors)
            | u8::from(paired) << 1
            | u8::from(solo && !blocked) << 2
            | u8::from(hot) << 3;
        out[index] = [bits as f64, 0.0, 0.0, 0.0];
    }
    let ratio = if slots == 0 {
        0.0
    } else {
        twin_slots as f64 / slots as f64
    };
    for row in out {
        row[1] = groups.len() as f64;
        row[2] = ratio;
    }
}

pub fn qualified(hp: f64, opening: f64, taken: f64, threshold: f64) -> bool {
    hp > 0.0 && opening > 0.0 && taken + 1.0e-9 >= opening * threshold
}

pub fn primary(
    eligible: bool,
    hp: f64,
    max_hp: f64,
    tiers: [f64; 3],
    charges: i32,
    barrage: f64,
) -> f64 {
    let mut bonus = 0.0;
    if eligible && hp <= max_hp * 0.5 {
        for tier in tiers {
            bonus += tier;
        }
    }
    if charges > 0 {
        bonus += barrage;
    }
    bonus
}

pub fn charges(previous: i32, kill: bool, reload: i32) -> i32 {
    if kill {
        reload
    } else {
        previous.wrapping_sub(1).max(0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn board_uses_3d_boundaries_distinct_groups_and_weighted_slots() {
        let mut board = [Placement {
            flags: FIELD
                | ATTACKER
                | BLOCKS_SOLO
                | TRIANGLE
                | TWINS
                | SOLO
                | HEAT_TARGET
                | HEAT_TYPE,
            kind: 0,
            position: [0.0; 3],
            triangle_radius: 4.0,
            solo_radius: 4.0,
            required_neighbors: 1,
            heat: 4,
            heat_limit: 5,
            weight: 1,
        }; 4];
        board[1].position[1] = 4.0;
        board[1].flags |= ROLE;
        board[1].weight = 2;
        board[2].position[1] = -4.01;
        board[2].kind = 1;
        board[2].heat = 5;
        board[3].position[2] = 10.0;
        board[3].kind = 2;
        board[3].flags = 0;
        let mut out = [[0.0; 4]; 4];
        formations(&board, &mut out);
        assert_eq!(out[0], [11.0, 1.0, 0.6, 0.0]);
        assert_eq!(out[1], [10.0, 1.0, 0.6, 0.0]);
        assert_eq!(out[2], [4.0, 1.0, 0.6, 0.0]);
        board[2].kind = 0;
        formations(&board, &mut out);
        assert_eq!(out[0], [9.0, 0.0, 0.0, 0.0]);
    }
    #[test]
    fn kill_recharges_after_bonus_and_mastery_requires_survival() {
        assert_eq!(
            primary(true, 50.0, 100.0, [0.2, 0.35, 0.0], 1, 0.3),
            0.2 + 0.35 + 0.3
        );
        assert_eq!(primary(false, 30.0, 100.0, [0.2, 0.35, 0.0], 0, 0.3), 0.0);
        assert_eq!(charges(1, true, 3), 3);
        assert_eq!(charges(1, false, 3), 0);
        assert!(qualified(0.01, 100.0, 40.0 - 0.9e-9, 0.4));
        assert!(!qualified(0.0, 100.0, 40.0, 0.4));
    }
}
