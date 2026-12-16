//! java.util.Random and the indexed Collections.shuffle path. The host supplies a seed,
//! never a borrowed or cloned Minecraft world RNG.
const MULTIPLIER: u64 = 0x5deece66d;
const MASK: u64 = (1 << 48) - 1;

pub(crate) struct Shuffle(u64);

impl Shuffle {
    pub(crate) fn new(seed: u64) -> Self {
        Self((seed ^ MULTIPLIER) & MASK)
    }

    pub(crate) fn seed(&self) -> u64 {
        self.0 ^ MULTIPLIER
    }

    fn bits(&mut self, n: u32) -> u32 {
        self.0 = self.0.wrapping_mul(MULTIPLIER).wrapping_add(11) & MASK;
        (self.0 >> (48 - n)) as u32
    }

    pub(crate) fn double(&mut self) -> f64 {
        let hi = u64::from(self.bits(26));
        let lo = u64::from(self.bits(27));
        ((hi << 27) + lo) as f64 / (1u64 << 53) as f64
    }

    pub(crate) fn below(&mut self, bound: u32) -> u32 {
        debug_assert!(bound > 0 && bound <= i32::MAX as u32);
        loop {
            let bits = self.bits(31);
            if bound.is_power_of_two() {
                return ((u64::from(bound) * u64::from(bits)) >> 31) as u32;
            }
            let value = bits % bound;
            // Random.nextInt retries when Java's signed 32-bit sum overflows.
            if bits - value + (bound - 1) <= i32::MAX as u32 {
                return value;
            }
        }
    }

    pub(crate) fn permute<T>(&mut self, items: &mut [T]) {
        for size in (2..=items.len()).rev() {
            items.swap(size - 1, self.below(size as u32) as usize);
        }
    }
}

pub(crate) fn seed(hi: f64, lo: f64) -> Option<u64> {
    let word = |n: f64| (n as i32 as f64 == n).then_some(u64::from(n as i32 as u32));
    Some((word(hi)? << 32) | word(lo)?)
}

pub(crate) fn ordered(args: &[f64; 11], output: &mut [[f64; 4]]) -> Option<()> {
    let split = args[2] as usize;
    if split > output.len() || split as f64 != args[2] {
        return None;
    }
    let mut rng = Shuffle::new(seed(args[0], args[1])?);
    let (first, second) = output.split_at_mut(split);
    for group in [first, second] {
        for (idx, row) in group.iter_mut().enumerate() {
            row[0] = idx as f64;
        }
        rng.permute(group);
    }
    Some(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn java_seed_zero_and_empty_second_group() {
        let mut rng = Shuffle::new(0);
        let mut items = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9];
        rng.permute(&mut items);
        assert_eq!(items, [4, 8, 9, 6, 3, 5, 2, 1, 7, 0]);
        assert_eq!(seed(-1.0, -1.0), Some(u64::MAX));
        assert_eq!(seed(0.0, 1.5), None);
        let mut args = [0.0; 11];
        args[2] = 11.0;
        assert!(ordered(&args, &mut [[0.0; 4]; 10]).is_none());
    }
}
