//! Five-card hands and the two independent shrink floors used by the Queen.
const ROYAL: u16 = (1 << 1) | (15 << 10);
pub const HEART: u8 = 0;
pub const CLUB: u8 = 2;
pub const SPADE: u8 = 3;

/// The low six bits contain a face from 1 to 52. Joker flags are kept separately.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Hand {
    pub score: u8,
    pub faces: [u8; 5],
}

fn rank(face: u8) -> u8 {
    (face - 1) % 13 + 1
}
pub fn suit(face: u8) -> u8 {
    (face - 1) / 13
}

fn score(cards: [u8; 5]) -> u8 {
    let mut counts = [0; 14];
    let mut mask = 0u16;
    let mut flush = true;
    for card in cards {
        let n = rank(card);
        flush &= suit(card) == suit(cards[0]);
        counts[n as usize] += 1;
        mask |= 1 << n;
    }
    let high = counts.iter().copied().max().unwrap();
    let pairs = counts.iter().filter(|&&v| v == 2).count();
    let straight = mask == ROYAL || (mask >> mask.trailing_zeros()) == 31;
    match (high, pairs, flush, straight) {
        (5, ..) => 10,
        (_, _, true, true) if mask == ROYAL => 9,
        (_, _, true, true) => 8,
        (4, ..) => 7,
        (3, 1, ..) => 6,
        (_, _, true, _) => 5,
        (_, _, _, true) => 4,
        (3, ..) => 3,
        (_, 2, ..) => 2,
        (_, 1, ..) => 1,
        _ => 0,
    }
}

fn try_faces(cards: [u8; 5], wild: u8, index: usize, flush: Option<u8>, best: &mut Hand) {
    if best.score == 10 {
        return;
    }
    if index == 5 {
        for make_flush in [false, true] {
            let mut faces = cards;
            if make_flush {
                let Some(s) = flush else { break };
                for (i, card) in faces.iter_mut().enumerate() {
                    if wild & (1 << i) != 0 {
                        *card = s * 13 + rank(*card);
                    }
                }
            }
            let value = score(faces);
            if value > best.score {
                *best = Hand {
                    score: value,
                    faces,
                };
            }
        }
        return;
    }
    // Java visits the original rank first. Equal hands keep the first assignment.
    try_faces(cards, wild, index + 1, flush, best);
    if wild & (1 << index) != 0 {
        for n in 1..=13 {
            if rank(cards[index]) == n {
                continue;
            }
            let mut changed = cards;
            changed[index] = suit(cards[index]) * 13 + n;
            try_faces(changed, wild, index + 1, flush, best);
            if best.score == 10 {
                break;
            }
        }
    }
}

pub fn best(faces: [u8; 5], wild: u8) -> Hand {
    if faces.iter().any(|c| !(1..=52).contains(c)) {
        return Hand::default();
    }
    let mut best = Hand {
        score: score(faces),
        faces,
    };
    if wild != 0 {
        let mut suits = 0u8;
        for (i, &face) in faces.iter().enumerate() {
            if wild & (1 << i) == 0 {
                suits |= 1 << suit(face);
            }
        }
        let flush = (suits.count_ones() == 1).then(|| suits.trailing_zeros() as u8);
        try_faces(faces, wild, 0, flush, &mut best);
    }
    best
}

pub fn packed(args: [f64; 5], wild: f64) -> Option<f64> {
    let faces = args.map(|n| n as u8);
    if !(0.0..=31.0).contains(&wild)
        || wild.fract() != 0.0
        || args
            .iter()
            .any(|n| !(1.0..=52.0).contains(n) || n.fract() != 0.0)
    {
        return None;
    }
    let result = best(faces, wild as u8);
    Some(
        result
            .faces
            .into_iter()
            .fold(u64::from(result.score), |v, n| v * 64 + u64::from(n)) as f64,
    )
}

pub fn lowest(mask: u16, wild: u8, next: u8) -> u8 {
    if wild == 0 {
        if mask.count_ones() != 5 || (mask >> mask.trailing_zeros()) == 31 || mask == ROYAL {
            return 14;
        }
        return (15 - mask.leading_zeros()) as u8;
    }
    let mut answer = 14;
    for n in next..=13 {
        if n >= answer {
            break;
        }
        if mask & (1 << n) == 0 {
            answer = answer.min(lowest(mask | 1 << n, wild - 1, n + 1));
        }
    }
    answer
}

pub fn low(faces: [u8; 5], wild: u8) -> u8 {
    if faces.iter().any(|c| !(1..=52).contains(c))
        || faces.iter().all(|&c| suit(c) == suit(faces[0]))
    {
        return 0;
    }
    let mut mask = 0u16;
    for (i, face) in faces.into_iter().enumerate() {
        if wild & (1 << i) != 0 {
            continue;
        }
        let bit = 1 << rank(face);
        if mask & bit != 0 {
            return 0;
        }
        mask |= bit;
    }
    match lowest(mask, wild.count_ones() as u8, 1) {
        14 => 0,
        n => n,
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Slot {
    pub face: u8,
    pub joker: bool,
    pub bonus: f64,
    pub hand: u8,
    pub row_joker: bool,
}

/// A single contiguous row in perpendicular grid order. Score every window before
/// assigning faces, as a joker may belong to more than one five-card hand.
pub fn row(cards: &mut [Slot], adv: bool, normal: [f64; 11], small: [f64; 8], cap: f64) -> f64 {
    let mut total: f64 = 0.;
    let has_joker = cards.iter().any(|s| s.joker);
    let mut replacements = vec![None; cards.len()];
    for card in cards.iter_mut() {
        card.row_joker = has_joker && !adv;
        card.hand = 0;
        card.bonus = 0.;
    }
    for start in 0..cards.len().saturating_sub(4) {
        let faces = std::array::from_fn(|i| cards[start + i].face);
        let wild = (0..5).fold(0u8, |v, i| v | ((cards[start + i].joker as u8) << i));
        if adv {
            let value = low(faces, wild);
            if value == 0 {
                continue;
            }
            let mut bonus = small[usize::from(value - 6)];
            if wild != 0 {
                bonus = bonus.min(cap);
            }
            total = total.max(bonus);
            for card in &mut cards[start..start + 5] {
                if bonus > card.bonus {
                    card.bonus = bonus;
                    card.hand = value;
                }
            }
        } else {
            let chosen = best(faces, wild);
            total += normal[chosen.score as usize];
            for (k, card) in cards[start..start + 5].iter_mut().enumerate() {
                if chosen.score > card.hand {
                    card.hand = chosen.score;
                    if card.joker {
                        replacements[start + k] = Some(chosen.faces[k]);
                    }
                }
            }
        }
    }
    if !adv {
        for (card, face) in cards.iter_mut().zip(replacements) {
            if let Some(n) = face {
                card.face = n;
            }
            card.bonus = normal[card.hand as usize];
        }
    }
    total
}

pub fn stat(scale: f64, requested: f64, floor: f64) -> f64 {
    ((scale * requested).max(floor) / scale).min(1.)
}
pub fn health(hp: f64, requested: f64, floor: f64) -> f64 {
    (floor / hp.max(0.000001)).min(1.).max(requested)
}
pub fn grow(current: f64, max_hp: f64, cap: f64, initial: f64, ratio: f64) -> f64 {
    current + initial.max(max_hp.min(current * cap)) * ratio
}
pub fn small_enough(scale: f64, fraction: f64) -> bool {
    scale <= 1. - fraction + 1e-9
}
pub fn period(interval: f64, bonus: f64, joker: f64, guard: f64) -> u32 {
    (interval / (1. + bonus + joker + guard)).ceil().max(1.) as u32
}
pub fn card_health(base: f64, bonus: f64, cap: f64) -> f64 {
    base * (1. + bonus) + bonus.clamp(0., 1.) * cap
}

/// Immutable placement and balance values. Role 0 is the queen, 1..4 are suits in Java order.
#[derive(Clone, Copy, Default, Debug)]
pub struct Profile {
    pub owner: u32,
    pub role: u8,
    pub adv: bool,
    pub shrink: f64,
    pub stat_min: f64,
    pub visual_min: f64,
    pub floor: f64,
    pub trigger: f64,
    pub points: f64,
    pub area: f64,
    pub targets: usize,
    pub death: f64,
    pub death_radius: f64,
    pub armor: f64,
    pub heal: f64,
    pub heal_radius: f64,
    pub heal_period: u32,
    pub accel_radius: f64,
    pub memory: u32,
    pub cost: u32,
    pub speed: f64,
    pub contact: f64,
    pub slow: f64,
    pub slow_ticks: u32,
    pub cap: f64,
    pub growth: f64,
    pub transfer: f64,
    pub transfer_radius: f64,
    pub returning: bool,
    pub initial_charge: f64,
    pub initial_execution: f64,
    pub guard: f64,
    pub guard_radius: f64,
    pub period: u32,
    pub bonus: f64,
    pub joker: f64,
    pub min_x: f64,
    pub max_x: f64,
    pub min_z: f64,
    pub max_z: f64,
    pub spawn_y: f64,
    pub initial_poker: f64,
    pub converted: f64,
    pub attack_bonus: f64,
    pub minimum: u32,
}
impl Profile {
    pub fn crown(self) -> bool {
        self.role == 0
    }
    pub fn heart(self) -> bool {
        self.role == 1
    }
}
