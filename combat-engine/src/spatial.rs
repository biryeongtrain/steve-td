//! Stable, three-dimensional radius queries with a sparse horizontal grid.
//! Test candidates in insertion order. Changing the order changes tie breaks and death hooks.
use std::collections::HashMap;

const CELL: f64 = 8.0;

#[derive(Clone, Copy, Debug, Default, PartialEq)]
#[repr(C)]
pub struct Position {
    pub x: f64,
    pub y: f64,
    pub z: f64,
}

impl Position {
    pub fn distance_sq(self, other: Self) -> f64 {
        let x = self.x - other.x;
        let y = self.y - other.y;
        let z = self.z - other.z;
        x * x + y * y + z * z
    }

    pub fn approach(self, target: Self, speed: f64) -> Self {
        let x = target.x - self.x;
        let z = target.z - self.z;
        let length = (x * x + z * z).sqrt();
        if length <= 0.05 {
            return self;
        }
        let step = speed.min(length);
        Self {
            x: self.x + x / length * step,
            y: self.y,
            z: self.z + z / length * step,
        }
    }
}

#[derive(Default)]
pub struct Grid {
    cells: HashMap<(i32, i32), Vec<usize>>,
    keys: Vec<(i32, i32)>,
    points: Vec<Position>,
}

fn cell(x: f64) -> i32 {
    (x / CELL).floor() as i32
}

impl Grid {
    pub fn rebuild(&mut self, positions: impl IntoIterator<Item = Position>) {
        if self.cells.len() > 4 * self.keys.len() + 128 {
            self.cells.clear();
        } else {
            for key in &self.keys {
                self.cells.get_mut(key).unwrap().clear();
            }
        }
        self.keys.clear();
        self.points.clear();
        for p in positions {
            let key = (cell(p.x), cell(p.z));
            let bucket = self.cells.entry(key).or_default();
            if bucket.is_empty() {
                self.keys.push(key);
            }
            bucket.push(self.points.len());
            self.points.push(p);
        }
    }

    pub fn relocate(&mut self, index: usize, to: Position) {
        let previous = self.points[index];
        let old = (cell(previous.x), cell(previous.z));
        let next = (cell(to.x), cell(to.z));
        if old != next {
            let bucket = self.cells.get_mut(&old).unwrap();
            let slot = bucket.iter().position(|&i| i == index).unwrap();
            bucket.swap_remove(slot);
            let target = self.cells.entry(next).or_default();
            if target.is_empty() {
                self.keys.push(next);
            }
            target.push(index);
        }
        self.points[index] = to;
    }

    pub fn query(&self, center: Position, radius: f64, out: &mut Vec<usize>) {
        out.clear();
        if radius < 0.0 || radius.is_nan() {
            return;
        }
        let (min_x, max_x) = (cell(center.x - radius), cell(center.x + radius));
        let (min_z, max_z) = (cell(center.z - radius), cell(center.z + radius));
        let size = |lo: i32, hi: i32| i64::from(hi) - i64::from(lo) + 1;
        let sq = radius * radius;
        let matches = |i: &usize| self.points[*i].distance_sq(center) <= sq;
        if size(min_x, max_x).saturating_mul(size(min_z, max_z)) > self.points.len() as i64 {
            out.extend((0..self.points.len()).filter(matches));
            return;
        }
        for x in min_x..=max_x {
            for z in min_z..=max_z {
                if let Some(bucket) = self.cells.get(&(x, z)) {
                    out.extend(bucket.iter().copied().filter(matches));
                }
            }
        }
        out.sort_unstable();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn grid_matches_linear_order_across_cells_and_rebuilds() {
        let mut grid = Grid::default();
        let mut result = Vec::new();
        for shift in -7..=8 {
            let points: Vec<_> = (0..512)
                .map(|i| Position {
                    x: ((i * 17) % 127 - 64 + shift) as f64,
                    y: (i % 3) as f64,
                    z: ((i * 11) % 43 - 20) as f64,
                })
                .collect();
            grid.rebuild(points.iter().copied());
            for radius in [0.0, 1.0, 4.5, 8.0, 16.0, 1e12] {
                let center = Position {
                    x: -8.0,
                    y: 1.0,
                    z: 8.0,
                };
                grid.query(center, radius, &mut result);
                let expected: Vec<_> = (0..points.len())
                    .filter(|i| points[*i].distance_sq(center) <= radius * radius)
                    .collect();
                assert_eq!(result, expected);
            }
        }
    }
}
