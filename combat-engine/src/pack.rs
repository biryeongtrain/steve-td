//! Simultaneous membership for each owner's four ordinary animal families.
//! Dead towers still count towards stacks. Only living, full leaders broadcast an aura.
use crate::{bridge::Input, spatial::Position};

#[derive(Default)]
struct Owner {
    members: [usize; 4],
    leaders: [usize; 4],
    total: usize,
    union: u32,
    active: [Vec<Position>; 4],
}

#[derive(Clone, Copy)]
struct Member {
    owner: usize,
    family: usize,
    cap: usize,
    leader: bool,
    alive: bool,
    friend: bool,
    union: bool,
    required: i32,
    point: Position,
    radius: f64,
}

fn integer(n: f64) -> Option<i32> {
    (n as i32 as f64 == n).then_some(n as i32)
}

impl Member {
    fn read(row: &Input, size: usize) -> Option<Self> {
        let [owner, family, cap, flags, required, radius, x, y, z, _, _] = row.args;
        let owner = usize::try_from(integer(owner)?).ok()?;
        let family = usize::try_from(integer(family)?).ok()?;
        let flags = integer(flags)?;
        if owner >= size || family >= 4 || !(0..16).contains(&flags) || radius < 0.0 {
            return None;
        }
        Some(Self {
            owner,
            family,
            cap: usize::try_from(integer(cap)?).ok()?,
            leader: flags & 1 != 0,
            alive: flags & 2 != 0,
            friend: flags & 4 != 0,
            union: flags & 8 != 0,
            required: integer(required)?,
            point: Position { x, y, z },
            radius,
        })
    }
}

pub(crate) fn evaluate(input: &[Input], output: &mut [[f64; 4]]) -> Option<()> {
    let mut owners = Vec::new();
    let mut members = Vec::with_capacity(input.len());
    for row in input {
        let m = Member::read(row, input.len())?;
        if owners.len() <= m.owner {
            owners.resize_with(m.owner + 1, Owner::default);
        }
        let owner = &mut owners[m.owner];
        owner.total += 1;
        owner.members[m.family] += 1;
        if m.leader && m.alive {
            owner.leaders[m.family] += 1;
            owner.union |= 1 << m.family;
        }
        members.push(m);
    }
    for (member, row) in members.iter().zip(output.iter_mut()) {
        let owner = &mut owners[member.owner];
        let count = owner.members[member.family];
        let real = (count - 1).min(member.cap);
        let stacks = (real + usize::from(member.friend && owner.total > count)).min(member.cap);
        if member.leader && member.alive && stacks >= member.cap {
            owner.active[member.family].push(member.point);
        }
        row[0] = real as f64;
        row[1] = stacks as f64;
        if member.union && owner.union.count_ones() as i32 >= member.required {
            row[3] = f64::from(owner.union);
        }
    }
    for (member, row) in members.iter().zip(output.iter_mut()) {
        let owner = &owners[member.owner];
        let other = owner.leaders[member.family] > usize::from(member.leader && member.alive);
        let aura = member.alive
            && !member.leader
            && owner.active[member.family]
                .iter()
                .any(|p| member.point.distance_sq(*p) <= member.radius * member.radius);
        row[2] = f64::from(u8::from(other) | (u8::from(aura) << 1));
    }
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;
    fn row(owner: f64, family: f64, flags: f64, x: f64) -> Input {
        Input {
            op: 107,
            args: [owner, family, 2.0, flags, 3.0, 4.0, x, 0.0, 0.0, 0.0, 0.0],
        }
    }

    #[test]
    fn friendship_counts_once_union_uses_distinct_kinds_and_aura_is_inclusive() {
        let rows = [
            row(0.0, 0.0, 7.0, 0.0),
            row(0.0, 0.0, 10.0, 4.0),
            row(0.0, 1.0, 3.0, 0.0),
            row(0.0, 2.0, 3.0, 0.0),
            row(0.0, 2.0, 3.0, 0.0),
            row(1.0, 0.0, 14.0, 0.0),
        ];
        let mut out = [[0.0; 4]; 6];
        evaluate(&rows, &mut out).unwrap();
        assert_eq!(out[0], [1.0, 2.0, 0.0, 0.0]);
        assert_eq!(out[1], [1.0, 1.0, 3.0, 7.0]);
        assert_eq!(out[4], [1.0, 1.0, 1.0, 0.0]);
        assert_eq!(out[5], [0.0; 4]);
    }

    #[test]
    fn dead_and_out_of_range_leaders_do_not_grant_an_aura() {
        let rows = [
            row(0.0, 0.0, 1.0, 0.0),
            row(0.0, 0.0, 2.0, 4.001),
            row(0.0, 0.0, 3.0, 0.0),
        ];
        let mut out = [[0.0; 4]; 3];
        evaluate(&rows, &mut out).unwrap();
        assert_eq!(out[1], [2.0, 2.0, 1.0, 0.0]);
        assert_eq!(out[2], [2.0, 2.0, 0.0, 0.0]);
    }
}
