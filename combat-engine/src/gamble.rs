//! Only deterministic inputs cross the boundary. Committing resources and purchases stays in Java.
use crate::{battle::Stats, selection::Shuffle};

pub const BETTOR: u8 = 0;
pub const DICE: u8 = 1;
pub const SLOTS: u8 = 2;
pub const TABLE: u8 = 3;
pub const ODD: u32 = 1;
pub const EVEN: u32 = 2;
pub const TWO: u32 = 3;
pub const SPIN: u32 = 4;

#[derive(Clone, Copy, Default, Debug)]
pub struct Seed {
    pub high: i32,
    pub low: i32,
}
impl Seed {
    pub fn from_bits(value: u64) -> Self {
        Self {
            high: (value >> 32) as i32,
            low: value as i32,
        }
    }
    pub(crate) fn rng(self) -> Shuffle {
        Shuffle::new(((self.high as u64) << 32) | u64::from(self.low as u32))
    }
}

#[derive(Clone, Copy, Default, Debug)]
pub struct Form {
    pub hp: f64,
    pub damage: f64,
    pub magic: f64,
    pub range: f64,
    pub interval: u32,
    pub splash: f64,
}

#[derive(Clone, Copy, Default, Debug, PartialEq)]
pub struct Account {
    pub score: f64,
    pub bets: u32,
    pub insured: bool,
    pub charges: u32,
    // Same order as GambleRewards.ROLLABLE_STATS.
    pub deltas: [f64; 4],
}
#[derive(Clone, Copy, Default, Debug)]
pub struct Support {
    pub minimum: u32,
    pub twice: bool,
    pub opposite: f64,
    pub power: f64,
    pub slot_damage: f64,
    pub slot_health: f64,
    pub slot_regen: f64,
    pub diamond: u32,
    pub links: usize,
    pub active: bool,
    pub positive: [f64; 4],
    pub negative: [f64; 4],
}
#[derive(Clone, Copy, Default, Debug)]
pub struct Poker {
    pub wager: u32,
    pub divisor: f64,
    pub min_bonus: f64,
    pub max_bonus: f64,
    pub special_threshold: f64,
    pub death_radius: f64,
    pub death_ratio: f64,
    pub upgraded_ratio: f64,
    pub debuff: f64,
    pub debuff_ticks: u32,
    pub saved_mask: u32,
    pub saved_health: f64,
    pub saved_bet: bool,
}
#[derive(Clone, Copy, Default, Debug)]
pub struct Profile {
    pub owner: u32,
    pub role: u8,
    pub form: u8,
    pub plan: u64,
    pub magic: f64,
    pub splash: f64,
    pub splash_ratio: f64,
    pub score_cap: f64,
    pub win: f64,
    pub loss: f64,
    pub compound: u32,
    pub insurance_chance: f64,
    pub insurance_fraction: f64,
    pub reverse_chance: f64,
    pub failure_factor: f64,
    pub attempts: u32,
    pub max_charges: u32,
    pub penalty: f64,
    pub jackpot_ratio: f64,
    pub jackpot_radius: f64,
    pub jackpot_limit: usize,
    pub king_threshold: f64,
    pub dark_threshold: f64,
    pub different: f64,
    pub bonus_health: f64,
    pub bonus_damage: f64,
    pub bonus_range: f64,
    pub base_magic_bonus: f64,
    pub added_damage: f64,
    pub initial_hp: f64,
    pub seed: Seed,
    pub start: Account,
    pub rates: [f64; 3],
    pub odds: [f64; 11],
    pub pairs: [f64; 6],
    pub triples: [f64; 6],
    pub king: Form,
    pub dark: Form,
    pub support: Support,
    pub poker: Poker,
}
#[derive(Clone, Copy, Default, Debug, PartialEq)]
pub struct State {
    pub score: f64,
    pub bets: u32,
    pub insured: bool,
    pub health_delta: f64,
    pub damage_delta: f64,
    pub range_delta: f64,
    pub magic_delta: f64,
    pub charges: u32,
    pub hp: f64,
    pub range: f64,
    pub physical: f64,
    pub magic: f64,
    pub regen: f64,
    pub form: u32,
    pub links: u32,
    pub face: u32,
    pub reels: u32,
    pub diamonds: u32,
    pub hand: u32,
    pub debuffs: u32,
    pub discharged: u32,
    pub armor: f64,
    pub slow: f64,
    pub weaken: f64,
}
#[derive(Clone, Copy, Default, Debug)]
pub struct Effects {
    // Range, regeneration, physical, health, magic. Opposite effects use distinct sources.
    pub positive: [f64; 5],
    pub negative: [f64; 4],
}

pub fn valid_plan(value: f64) -> bool {
    if !(0.0..(1u64 << 51) as f64).contains(&value) || value.fract() != 0. {
        return false;
    }
    let mut plan = value as u64;
    while plan > 0 {
        if !(1..=4).contains(&(plan & 7)) {
            return false;
        }
        plan >>= 3;
    }
    true
}

pub fn resolved(base: f64, delta: f64) -> f64 {
    let b = base.max(0.);
    (b * 0.20).max(b + delta)
}
pub fn clamp_delta(value: f64, min: f64, max: f64) -> f64 {
    max.min(min.max(if value.is_finite() { value } else { 0. }))
}
pub fn insured(delta: f64, has: bool, reduction: f64) -> f64 {
    if delta < 0. && has {
        delta * (1. - reduction).max(0.)
    } else {
        delta
    }
}
pub fn settled(score: f64, factor: f64) -> f64 {
    if score < 0. { score * factor } else { score }
}
pub fn parity(odd: bool, die: u32, win: f64, loss: f64) -> f64 {
    if odd == (die % 2 == 1) { win } else { -loss }
}
pub fn doubles(a: u32, b: u32, score: f64) -> f64 {
    if a == b { score * 2. } else { score }
}
pub fn slot(a: u32, b: u32, c: u32) -> u32 {
    if a == b && b == c {
        7 + a
    } else if a == b || a == c {
        1 + a
    } else if b == c {
        1 + b
    } else {
        0
    }
}

pub fn share(physical: f64, magic: f64) -> f64 {
    let total = physical.max(0.) + magic;
    if total > 0. { magic / total } else { 0. }
}
pub fn mixed(base: f64, bonus: f64, flat: f64, delta: f64) -> f64 {
    (base * (1. + bonus) + flat + delta).max(0.)
}
pub fn slot_multiplier(count: u32) -> f64 {
    match count {
        3 => 5.,
        2 => 2.5,
        _ => 1.,
    }
}
pub fn die_multiplier(face: u32) -> f64 {
    match face {
        1 => 2.,
        2 | 3 => 1.,
        4 => 1.5,
        5 => 1.75,
        6 => 2.25,
        _ => 0.,
    }
}
pub fn poker_value(a: u32, b: u32, c: u32) -> (u32, u32) {
    let mut ranks = [a % 13 + 2, b % 13 + 2, c % 13 + 2];
    ranks.sort_unstable();
    let [x, y, z] = ranks;
    let flush = a / 13 == b / 13 && b / 13 == c / 13;
    let straight = (x + 1 == y && y + 1 == z) || ranks == [2, 3, 14];
    if flush && straight {
        (5, 60)
    } else if x == z {
        (4, 60)
    } else if straight {
        (3, 55)
    } else if flush {
        (2, 50)
    } else if x == y || y == z {
        (1, 37 + y - 2)
    } else {
        (
            0,
            match z {
                9 => 2,
                10 => 4,
                11 => 6,
                12 => 27,
                13 => 31,
                14 => 35,
                _ => 0,
            },
        )
    }
}
pub fn poker_health(score: f64, wager: f64, divisor: f64, low: f64, high: f64) -> f64 {
    if score == 0. {
        0.
    } else if score <= 6. {
        wager * score / divisor
    } else {
        let progress = (score - 27.) / (60. - 27.);
        (low + progress * (high - low)) * wager / 1000.
    }
}

impl Profile {
    pub fn prepare(&self, stats: Stats) -> (Account, Form, u8) {
        let mut rng = self.seed.rng();
        let mut form = Form {
            hp: stats.health,
            damage: stats.damage,
            range: stats.range,
            interval: stats.interval,
            magic: self.magic,
            splash: self.splash,
        };
        let mut status = self.form;
        let mut account = self.start;
        let mut plan = self.plan;
        while plan > 0 && account.score < self.score_cap {
            let bet = (plan & 7) as u32;
            plan >>= 3;
            if !(ODD..=SPIN).contains(&bet) {
                break;
            }
            self.buy(&mut rng, &mut account, &form, bet);
            if status == 0 {
                if account.score <= -self.dark_threshold && self.dark.hp > 0. {
                    status = 2;
                    form = self.dark;
                } else if account.score >= self.king_threshold && self.king.hp > 0. {
                    status = 1;
                    form = self.king;
                }
            }
        }
        (account, form, status)
    }

    fn buy(&self, rng: &mut Shuffle, acc: &mut Account, form: &Form, bet: u32) {
        let all_in = bet != SPIN && self.attempts > 0;
        let count = if all_in { self.attempts } else { 1 };
        for _ in 0..count {
            let (score, rewards) = match bet {
                SPIN => {
                    let value = slot(rng.below(6), rng.below(6), rng.below(6));
                    match value {
                        0 => (self.different, 1),
                        1..=6 => (self.pairs[value as usize - 1], 1),
                        _ => (self.triples[value as usize - 7], 2),
                    }
                }
                TWO => {
                    let a = 1 + rng.below(6);
                    let b = 1 + rng.below(6);
                    (
                        doubles(a, b, self.odds[(a + b - 2) as usize]),
                        if a + b >= self.compound { 2 } else { 1 },
                    )
                }
                _ => (parity(bet == ODD, 1 + rng.below(6), self.win, self.loss), 1),
            };
            let reverse = bet != SPIN
                && self.reverse_chance >= 0.
                && score < 0.
                && rng.double() < self.reverse_chance;
            let ability =
                bet != SPIN && rng.double() < self.insurance_chance && score > 0. && !acc.insured;
            let remainder = if ability {
                rng.below(1);
                (score - self.win).max(0.)
            } else {
                score
            };
            if remainder != 0. {
                let first = rng.below(4) as usize;
                let second = if rewards == 2 {
                    (first + 1 + rng.below(3) as usize) % 4
                } else {
                    first
                };
                let bases = [form.hp, form.damage, form.range, form.magic];
                for &ix in [first, second].iter().take(rewards) {
                    let rate = self.rates[if ix == 3 { 1 } else { ix }];
                    let mut amount = insured(
                        remainder / rewards as f64 * rate,
                        acc.insured,
                        self.insurance_fraction,
                    );
                    if reverse && amount < 0. {
                        amount = -amount;
                    }
                    acc.deltas[ix] = clamp_delta(
                        acc.deltas[ix] + amount,
                        -bases[ix].max(0.) * 0.8,
                        (self.score_cap * rate).max(0.),
                    );
                }
            }
            acc.score = (acc.score
                + settled(score, if bet == SPIN { 1. } else { self.failure_factor }))
            .min(self.score_cap);
            acc.insured |= ability;
            acc.bets += 1;
            if score > 0. {
                if all_in {
                    acc.charges = (acc.charges + 1).min(self.max_charges);
                }
                return;
            }
        }
        if all_in {
            acc.score -= self.penalty;
        }
    }

    pub fn roll(&self, s: &mut State) -> Effects {
        let mut rng = self.seed.rng();
        let mut effects = Effects::default();
        let p = self.support;
        if self.role == DICE {
            let min = p.minimum.clamp(1, 6);
            let mut face = min + rng.below(7 - min);
            if p.twice {
                face = face.max(min + rng.below(7 - min));
            }
            s.face = face;
            let mut order = [0usize, 1, 2, 3];
            rng.permute(&mut order);
            for result in [face, 7 - face] {
                let opposite = result != face;
                if opposite && (face > 2 || p.opposite <= 0.) {
                    continue;
                }
                for &ix in order.iter().take(if result >= 5 { 2 } else { 1 }) {
                    if result > 2 {
                        effects.positive[ix] = p.positive[ix]
                            * die_multiplier(result)
                            * p.power
                            * if opposite { p.opposite } else { 1. };
                    } else {
                        effects.negative[ix] = p.negative[ix] * die_multiplier(result);
                    }
                }
            }
        } else if self.role == SLOTS {
            let mut counts = [0u32; 6];
            for _ in 0..3 {
                let symbol = rng.below(6);
                s.reels = s.reels * 6 + symbol;
                counts[symbol as usize] += 1;
            }
            for (i, count) in counts.into_iter().enumerate() {
                if count == 0 {
                    continue;
                }
                if count == 3 && p.active {
                    s.diamonds = p.diamond;
                }
                let mul = slot_multiplier(count);
                match i {
                    1 => effects.positive[3] += p.slot_health * mul,
                    2 => effects.positive[1] += p.slot_regen * mul,
                    3 => effects.positive[2] += p.slot_damage * mul,
                    4 => effects.positive[4] += p.slot_damage * mul,
                    5 => {
                        effects.positive[2] += p.slot_damage * mul / 2.;
                        effects.positive[4] += p.slot_damage * mul / 2.;
                    }
                    _ => {}
                }
            }
        }
        effects
    }
    pub fn table(&self, s: &mut State) -> Option<f64> {
        let p = self.poker;
        if p.saved_bet {
            s.debuffs = p.saved_mask;
            return Some(p.saved_health);
        }
        if p.wager == 0 {
            return Some(0.);
        }
        let mut rng = self.seed.rng();
        let mut deck = std::array::from_fn::<_, 52, _>(|i| i as u32);
        for i in 0..3 {
            let pick = i + rng.below((52 - i) as u32) as usize;
            deck.swap(i, pick);
        }
        let (kind, score) = poker_value(deck[0], deck[1], deck[2]);
        s.hand = score;
        if score == 0 {
            return None;
        }
        if kind >= 2 && f64::from(score * p.wager) >= p.special_threshold {
            let mut remaining = vec![1, 2, 4];
            for _ in 0..(kind - 1).min(3) {
                s.debuffs |= remaining.remove(rng.below(remaining.len() as u32) as usize);
            }
        }
        Some(poker_health(
            score.into(),
            p.wager.into(),
            p.divisor,
            p.min_bonus,
            p.max_bonus,
        ))
    }
}
