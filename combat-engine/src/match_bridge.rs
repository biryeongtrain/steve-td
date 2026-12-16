//! Thread-confined handles. Passing a released handle or using it from another
//! server thread returns an error instead of dereferencing a foreign pointer.
use crate::battle::{Abilities, Battle, DeathBonus, Event, Stats, Unit};
use crate::demon::{self, Aim, Cast, Spell};
use crate::rules::DamageType;
use crate::spatial::Position;
use std::cell::RefCell;
use std::collections::HashMap;
use std::panic::catch_unwind;
use std::sync::atomic::{AtomicI64, Ordering};

static NEXT_ID: AtomicI64 = AtomicI64::new(1);
thread_local! {
    static WORLDS: RefCell<HashMap<i64,Battle>>=RefCell::new(HashMap::new());
}

#[repr(C)]
pub(crate) struct Spawn {
    uuid_high: u64,
    uuid_low: u64,
    monster: i32,
    lane: u32,
    kind: i32,
    interval: u32,
    reward: u64,
    values: [f64; 23],
}
const _: () = assert!(size_of::<Spawn>() == 224);

impl Spawn {
    fn decode(&self, index: usize) -> Option<Unit> {
        let n = &self.values;
        if !n.iter().all(|x| x.is_finite())
            || n[3] <= 0.0
            || n[5] < 0.0
            || n[6] < 0.0
            || self.interval == 0
        {
            return None;
        }
        Some(Unit {
            id: index as u64,
            uuid: ((self.uuid_high as u128) << 64) | self.uuid_low as u128,
            monster: self.monster != 0,
            lane: self.lane,
            position: Position {
                x: n[0],
                y: n[1],
                z: n[2],
            },
            stats: Stats {
                health: n[3],
                damage: n[4],
                interval: self.interval,
                range: n[5],
                speed: n[6],
                armor: n[7],
                resistance: n[8],
                priority: n[9],
            },
            abilities: Abilities {
                execute_threshold: n[10],
                execute_bonus: n[11],
                deaths: DeathBonus {
                    range: n[12],
                    cap: n[13] as u32,
                    damage: n[14],
                    health: n[15],
                },
                splash_radius: n[16],
                splash_ratio: n[17],
                lifesteal: n[18],
                revive_delay: n[19] as u32,
                revive_ratio: n[20],
                ..Abilities::default()
            },
            damage_type: match self.kind {
                0 => DamageType::Physical,
                1 => DamageType::Magic,
                2 => DamageType::True,
                _ => return None,
            },
            reward: self.reward,
        })
    }
}

/// A tick can contain an ordered list of changes for both old and newly spawned slots.
/// Negative one clears a target. Validate the entire list before mutating the match.
#[repr(C)]
pub(crate) struct Control {
    slot: u32,
    op: u32,
    a: f64,
    b: f64,
    c: f64,
}

const _: () = assert!(size_of::<Control>() == 32);
impl Control {
    fn valid(&self, total: usize) -> bool {
        let Self { slot, op, a, b, c } = *self;
        if slot as usize >= total || !a.is_finite() || !b.is_finite() || !c.is_finite() {
            return false;
        }
        let flag = |n: f64| n == 0.0 || n == 1.0;
        let count = |n: f64| n >= 0.0 && n <= i32::MAX as f64 && n.fract() == 0.0;
        match op {
            1 | 2 => a.fract() == 0.0 && a >= -1.0 && a < (total as f64) && a != f64::from(slot),
            3 => flag(a) && flag(b),
            4..=7 => a >= 0.0 && a <= i32::MAX as f64 && a.fract() == 0.0,
            8 | 9 => flag(a),
            10 => true,
            11 => a >= 0.0 && b >= 0.0,
            12 => (0.0..=1.0).contains(&a),
            13..=15 => true,
            16 => crate::selection::seed(a, b).is_some(),
            17 => count(a) && b >= 0.0 && c >= 0.0,
            18 | 20 => a >= 0.0 && count(b) && count(c),
            19 => a >= 0.0 && count(b) && c >= 0.0,
            21 => a >= 0.0 && b >= 0.0,
            22 => a >= 0.0 && count(b),
            23 => count(a) && flag(b) && flag(c),
            24 => a >= 0.0 && (0.0..1.0).contains(&b) && c >= 0.0,
            25 => a > 1.0 && (0.0..=0.9).contains(&b) && (0.0..=0.9).contains(&c),
            26 => a >= 0.0 && b >= a && (0.0..=1.0).contains(&c),
            27 => a >= 0.0 && b >= 0.0,
            28 => a >= 1.0 && (0.0..=0.85).contains(&b) && c >= 0.0,
            29 => count(a) && b >= 0.0 && c >= 0.0,
            30 => count(a) && count(b) && count(c),
            31 => count(a) && b >= 0.0 && c >= 0.0,
            32 => a >= 0.0 && count(b) && c >= 0.0,
            33 => count(a) && count(b) && c >= 0.0,
            34 => a >= 0.0,
            35 => count(a) && count(b) && b <= 4.0 && c >= 0.0,
            36 => count(a) && b >= 0.0 && c >= 0.0,
            37 => a >= 0.0 && b >= 0.0 && flag(c),
            38 => count(c),
            39 => a >= 0.0 && b >= 0.0 && count(c),
            40 => count(a) && b >= 0.0 && c >= 0.0,
            41 => a >= 0.0 && count(b) && c >= 0.0,
            42 => a >= 0.0 && b >= 0.0,
            43 => count(a) && count(b) && b <= 3.0 && (-1.0..=1.0).contains(&c),
            44 => count(a) && b >= 0.0 && c >= 0.0,
            45 => (-1.0..=1.0).contains(&a) && count(b) && b <= 4096.0 && c > 0.0,
            46 => count(a) && a > 0.0 && b >= 0.0 && c >= 0.0,
            47 => a >= 0.0 && count(b) && b > 0.0 && count(c) && c > 0.0,
            48 => count(a) && b >= 1.0 && c >= 0.0,
            49 | 51 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            50 | 53 => count(a) && b >= 0.0 && count(c),
            52 => a >= 0.0 && b >= 0.0 && count(c),
            54 => a >= 0.0 && count(b) && count(c),
            55 => count(a) && b >= 0.0,
            56 => count(a),
            57 | 58 | 64 => true,
            59 => a.fract() == 0.0 && a >= -1.0 && a < (total as f64) && a != f64::from(slot),
            60 => count(a) && a <= 12.0 && count(b) && b > 0.0 && c >= 0.0,
            61..=63 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            65 => c >= 0.0,
            66 => count(a) && count(b) && b <= 10.0 && count(c),
            67 => count(a) && b >= 0.0 && count(c),
            68 => count(a) && count(b) && count(c),
            69 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            70 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            71 => count(a) && count(b) && count(c),
            72 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            73 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            74 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            75 => count(a) && count(b) && c >= 0.0,
            76 => a >= 0.0 && count(b) && c >= 0.0,
            77 => count(a) && count(b) && count(c),
            78 => a >= 0.0 && flag(b) && c >= 0.0,
            79 => count(a) && count(b),
            80 => count(a) && flag(c),
            81 => count(a) && count(b) && b <= 8.0,
            82 => b >= 0.0 && c >= 0.0,
            83 | 84 | 86 | 87 | 93 => a >= 0.0 && b >= 0.0 && c >= 0.0,
            85 | 92 => count(a) && count(b) && count(c),
            88 => a >= 0.0 && count(b) && b <= 4096.0 && c >= 0.0,
            89 | 91 => count(a) && b >= 0.0 && count(c),
            90 => a >= 0.0 && b >= 0.0 && count(c),
            94 | 101 => a >= 0.0 && count(b) && count(c),
            95 | 100 | 102 => count(a) && count(b) && c >= 0.0,
            96..=99 => count(a) && b >= 0.0 && c >= 0.0,
            103 => flag(a),
            104 | 140 => flag(a) && flag(b),
            121 => count(a) && count(b) && b <= 8. && count(c) && c <= 3.,
            122 | 139 => count(a) && b >= 0. && count(c),
            123 | 124 | 131 | 132 => a >= 0. && b >= 0. && count(c),
            125 | 128 | 134 | 135 | 138 => a >= 0. && b >= 0. && c >= 0.,
            126 | 130 => a >= 0. && count(b) && count(c),
            127 => count(a) && b >= 0. && c >= 0.,
            129 => a >= 0. && count(b) && count(c) && c <= 4096.,
            133 => count(a) && count(b) && count(c),
            136 => count(a) && a <= 65536. && count(b) && count(c),
            137 => a >= 0. && count(b) && c >= 0.,
            105 => count(a) && count(b) && b <= 4. && flag(c),
            106 => a > 0. && a < 1. && b > 0. && b <= 1. && c > 0. && c <= 1.,
            107 | 108 | 109 | 113 | 116 => {
                a >= 0. && b >= 0. && c >= 0. && (op != 108 || count(b)) && (op != 116 || count(a))
            }
            110 => a >= 0. && count(b) && c >= 0.,
            111 => count(a) && count(b) && b >= 1. && c >= 0.,
            112 => a >= 0. && b >= 0. && count(c),
            114 => a >= 0. && flag(b) && c >= 0.,
            115 => a >= 0. && b >= 0. && c >= 0.,
            117 | 120 => true,
            118 => c >= 0.,
            119 => a >= 0. && count(c),
            141 => {
                count(a)
                    && count(b)
                    && (1.0..=4.0).contains(&b)
                    && count(c)
                    && (1.0..=4.0).contains(&c)
            }
            142 => count(a) && a >= 1. && b >= 1. && c >= 0.,
            143 => a >= 0. && b >= 0. && count(c),
            144 | 145 | 147..=150 | 153..=156 => a >= 0. && b >= 0. && c >= 0.,
            146 => a >= 0. && count(b) && c >= 0.,
            151 => flag(a) && b >= 0. && count(c),
            152 => count(a) && count(b) && b <= 6. && flag(c),
            157 => a >= 0. && count(b) && flag(c),
            158 => a > 0. && b >= 0. && flag(c),
            169 => count(a) && count(b) && b <= 2. && count(c) && c <= 3.,
            170 => flag(a) && flag(b) && (0.0..=1.0).contains(&c),
            171 => count(a) && a > 0. && b >= 0. && c >= 0.,
            172 => a >= 0. && b >= 0. && c >= 0.,
            173 => a >= 0. && b >= 0. && c >= 0.,
            174 => a >= 0. && b >= 0. && c >= 0.,
            175 => a >= 0. && b >= 0. && c >= 0.,
            176 => count(a) && b >= 0. && c >= 0.,
            177 => count(a) && b >= 0. && c >= 0.,
            178 => count(a) && b >= 0. && c >= 0.,
            179 => count(a) && b >= 0. && c >= 0.,
            180 => count(a) && a > 0. && count(b) && count(c),
            181 => count(a) && a > 0. && count(b) && b > 0. && count(c),
            182 => count(a) && count(b) && count(c),
            183 => count(a) && count(b) && c >= 0.,
            184 => a >= 0. && b >= 0. && c >= 0.,
            185 => count(a) && count(b) && c >= 0.,
            186 => count(a) && count(b) && count(c),
            187 => a >= 0. && b >= 0. && c >= 0.,
            188 => count(a) && count(b) && count(c),
            189 => count(a) && b >= 0. && c >= 0.,
            190 => a >= 0. && b >= 0. && c >= 0.,
            191 => a >= 0. && b >= 0. && c >= 0.,
            192 => count(a) && b >= 0. && flag(c),
            193 => {
                count(a)
                    && count(b)
                    && b <= 3.
                    && flag(c)
                    && ((c == 0. && b != 0.) || (c == 1. && b != 3.))
            }
            194 => flag(a) && flag(b) && flag(c),
            195 => true,
            196 => b >= 0. && c >= 0.,
            197 => a >= 0. && b >= 0. && c >= 0.,
            198 => a >= 0. && b >= 0. && c >= 0.,
            199 => a >= 0. && b >= 0. && c >= 0.,
            200 => a >= 0. && b >= 0. && count(c),
            201 => count(a) && a > 0. && b >= 0. && c >= 0.,
            202 => a >= 0. && b >= 0. && c >= 0.,
            203 => count(a) && a > 0. && b >= 0. && c >= 0.,
            204 => count(a) && a > 0. && b >= 0. && c >= 0.,
            205 => count(a) && a > 0. && b >= 0. && c >= 0.,
            206 => count(a) && b >= 0. && c >= 0.,
            207 => a >= 0. && b >= 0. && c >= 0.,
            208 => count(a) && a > 0. && b >= 0. && count(c),
            209 => a >= 0. && b >= 0. && c >= 0.,
            210 => a >= 0. && count(b) && c >= 0.,
            211 => a >= 0. && count(b) && c >= 0.,
            212 => a >= 0. && count(b) && flag(c),
            213 => a >= 0. && b >= 0. && c >= 0.,
            214 => flag(a) && count(b) && c >= 0.,
            215 => true,
            216 => true,
            217 => count(a) && count(b) && b <= 3. && c >= 0.,
            218 => count(a) && a > 0. && b >= 0. && c >= 0.,
            219 => a >= 0. && count(b) && c >= 0.,
            220 => a >= 0. && count(b) && c >= 0.,
            221 => count(a) && count(b) && c >= 0.,
            222 => count(a) && count(b) && count(c),
            223 => a >= 0. && b >= 0. && flag(c),
            224 => a >= 0. && count(b) && flag(c),
            225 => flag(a) && count(b) && count(c),
            226 => a >= 0. && b >= 0. && count(c),
            227 => count(a) && count(b) && count(c),
            228 => flag(a) && count(b) && count(c),
            229..=231 => [a, b, c]
                .into_iter()
                .all(|value| value.fract() == 0. && value.abs() <= 30_000_000.),
            232 => flag(a) && count(b) && flag(c),
            233 => count(a) && count(b) && b <= 3. && count(c) && c <= 2.,
            234 => crate::selection::seed(a, b).is_some() && crate::gamble::valid_plan(c),
            235 => count(b) && flag(c),
            236 => true,
            237 => count(b) && c >= 0.,
            238 => a >= 0. && b >= 0. && c >= 0.,
            239 => a >= 0. && b >= 0. && c >= 0.,
            240 => a >= 0. && b >= 0. && count(c),
            241 => a >= 0. && b >= 0.,
            242 => a >= 0. && count(b) && b <= 1024. && count(c),
            243 => a >= 0. && b >= 0. && c >= 0.,
            244 => count(a) && b >= 0. && c >= 0.,
            245 => true,
            246 => true,
            247 => true,
            248 => c >= 0.,
            249 => a >= 0. && b >= 0. && c >= 0.,
            250 => a >= 0. && b >= 0. && c >= 0.,
            251 => a >= 0. && b >= 0. && c >= 0.,
            252 => a >= 0. && b >= 0. && c >= 0.,
            253 => a >= 0. && b >= 0. && c >= 0.,
            254 => a >= 0. && count(b) && c >= 0.,
            255 => a >= 0. && b >= 0. && c >= 0.,
            256 => a >= 0. && count(b) && c >= 0.,
            257 => a >= 0. && b >= 0. && c >= 0.,
            258 => a >= 0. && b >= 0. && c >= 0.,
            259 => count(a) && flag(b) && c >= 0.,
            260 => a >= 0. && b >= 0. && c >= 0.,
            261 => a >= 0. && b >= 0. && c >= 0.,
            262 => a >= 0. && b >= 0. && c >= 0.,
            263 => a >= 0. && b >= 0. && c >= 0.,
            264 => count(a) && count(b) && flag(c),
            265 => count(a) && (a == 0. || (200.0..=1000.).contains(&a)) && b > 0. && c >= 0.,
            266 => a >= 0. && b >= 0. && c >= 0.,
            267 => a >= 0. && b >= 0. && c >= 0.,
            268 => count(a) && count(b) && b <= 7. && c >= 0.,
            269 => flag(a) && b >= 0. && c >= 0.,
            270 => count(a) && count(b) && b <= 3. && count(c),
            271 => [a, b, c].into_iter().all(|n| count(n.abs())),
            272 => [a, b, c].into_iter().all(|n| count(n.abs())),
            273 => flag(a) && b >= 0. && count(c),
            274 => a >= 0. && b >= 0. && c >= 1.,
            275 => a >= 0. && b >= 0. && c >= 0.,
            276 => a >= 0. && count(b) && b > 0. && c >= 0.,
            277 => a >= 0. && b >= 0. && (0.0..=1.).contains(&c),
            278 => a >= 0. && b >= 0. && (0.0..=1.).contains(&c),
            279 => a >= 0. && b >= 0. && c >= 0.,
            280 => a >= 0. && count(b) && (0.0..=1.).contains(&c),
            281 => (0.0..=2.).contains(&a) && flag(b) && count(c),
            282 => flag(a) && count(b) && count(c),
            283 => count(a) && b >= 0. && c >= 0.,
            284 => count(a) && a <= 1000. && count(b) && c >= 0.,
            285 => count(a) && (1.0..=9.).contains(&a) && count(b) && count(c) && c > 0.,
            286 => a >= 0. && b >= 0. && c >= 0.,
            287 => count(a) && a > 0. && count(b) && count(c),
            288 => a >= 0. && b >= 0. && c >= 0.,
            289 => a >= 0. && count(b) && count(c),
            290 => count(a) && flag(b) && c >= 0.,
            291 => a >= 0. && count(b) && count(c),
            292 => count(a) && a <= 7. && count(b) && (1.0..=3.).contains(&b) && c >= 0.,
            293 => true,
            294 => true,
            295 => true,
            296 => count(a) && count(b) && count(c) && c <= 3.,
            297 => [a, b, c].into_iter().all(|n| count(n.abs())),
            298 => count(a) && b >= 0. && c == 0.,
            299 => count(a) && a <= 15. && count(b) && c == 0.,
            300 => count(a) && a <= 7. && b == 0. && c == 0.,
            301..=303 => true,
            589 => count(a) && (1.0..=5.).contains(&a) && count(b) && count(c) && c <= 4.,
            590 => a > 0. && count(b) && flag(c),
            591 => count(a) && b >= 0. && c >= 0.,
            592 => crate::selection::seed(a, b).is_some() && b.is_finite() && count(c) && c >= 1.,
            593 => a >= 0. && b >= 0. && c >= 0.,
            594 => a >= 0. && b >= 0. && c >= 0.,
            595 => a >= 0. && b >= 0. && c >= 0.,
            596 => a >= 0. && b >= 0. && c >= 0.,
            597 => a >= 0. && b >= 0. && c >= 0.,
            598 => count(a) && a >= 1. && b >= 0. && c > 0.,
            599 => a >= 0. && b >= 0. && c >= 0.,
            600 => count(a) && count(b) && b >= 1. && count(c),
            601 => a >= 0. && b >= 0. && c >= 0.,
            602 => a >= 0. && b >= 0. && c >= 0.,
            603 => count(a) && b >= 0. && count(c),
            604 => a >= 0. && b >= 0. && c >= 0.,
            605 => a >= 0. && b >= 0. && c >= 0.,
            606 => a >= 0. && b >= 0. && c >= 0.,
            607 => count(a) && b >= 0. && c >= 0.,
            608 => a >= 0. && count(b) && count(c),
            609 => a >= 0. && b >= 0. && c >= 0.,
            610 => count(a) && b >= 0. && count(c),
            611 => count(a) && b >= 0. && c >= 0.,
            612 => a >= 0. && b >= 0. && c >= 0.,
            613 => count(a) && b >= 0. && c >= 0.,
            614 => count(a) && b >= 0. && c >= 0.,
            615 => a >= 0. && b >= 0. && c >= 0.,
            616 => count(a) && count(b) && c >= 0.,
            617 => a >= 0. && count(b) && count(c),
            618 => a >= 0. && b >= 0. && c >= 0.,
            619 => count(a) && count(b) && count(c),
            620 => {
                [a, b]
                    .into_iter()
                    .all(|v| v.fract() == 0. && v.abs() <= 30_000_000.)
                    && count(c)
                    && (1.0..=4.).contains(&c)
            }
            621 => count(a) && b == 0. && c == 0.,
            622 => (0.0..1.).contains(&a) && (0.0..1.).contains(&b) && c == 0.,
            623 => [a, b, c].into_iter().all(|v| v.abs() <= 30_000_000.),
            561 => count(a) && a <= 6. && count(b) && count(c) && c <= 5.,
            562 => a > 0. && count(b) && c >= 0.,
            563 => a >= 0. && b >= 0. && c >= 0.,
            564 => a >= 0. && b >= 0. && c >= 0.,
            565 => a >= 0. && count(b) && b <= 5. && count(c) && c <= 5.,
            566 => a >= 0. && b >= 0. && c > 0.,
            567 => a >= 0. && b >= 0. && count(c),
            568 => a.is_finite() && b >= 0. && c >= 0.,
            569 => a >= 0. && count(b) && count(c),
            570 => a >= 0. && b >= 0. && count(c),
            571 => count(a) && b >= 0. && c >= 0.,
            572 => a >= 0. && count(b) && count(c),
            573 => a >= 0. && count(b) && c >= 0.,
            574 => count(a) && b >= 0. && c >= 0.,
            575 => count(a) && b >= 0. && c >= 0.,
            576 => count(a) && b >= 0. && c >= 0.,
            577 => count(a) && b >= 0. && c >= 0.,
            578 => a >= 0. && count(b) && count(c),
            579 => a >= 0. && b >= 0. && c >= 0.,
            580 => count(a) && b >= 0. && count(c),
            581 => a >= 0. && b >= 0. && c >= 0.,
            582 => count(a) && b >= 0. && c >= 0.,
            583 => count(a) && b >= 0. && c >= 0.,
            584 => a >= 0. && count(b) && c >= 0.,
            585 => a >= 0. && count(b) && count(c),
            586 => flag(a) && b.is_finite() && c.is_finite(),
            587 => flag(a) && flag(b) && count(c),
            588 => (a == -1. || count(a)) && b == 0. && c == 0.,
            543 => count(a) && (1.0..=15.).contains(&a) && count(b) && count(c),
            544 => count(a) && count(b) && c >= 0.,
            545 => count(a) && count(b) && count(c),
            546 => a >= 0. && b >= 0. && count(c),
            547 => a >= 0. && b >= 0. && c >= 0.,
            548 => a >= 0. && count(b) && count(c),
            549 => a >= 0. && b >= 0. && c >= 0.,
            550 => count(a) && b >= 0. && count(c),
            551 => a >= 0. && b >= 0. && count(c),
            552 => count(a) && b >= 0. && flag(c),
            553 => count(a) && b >= 0. && flag(c),
            554 => count(a) && b >= 0. && count(c),
            555 => a.is_finite() && b.is_finite() && c.is_finite(),
            556 => a >= 0. && flag(b) && c > 0.,
            557 => a >= 0. && b >= 0. && c >= 0.,
            558 => count(a) && b == 0. && c == 0.,
            559 => flag(a) && b == 0. && c == 0.,
            560 => count(a) && count(b) && c == 0.,
            518 => count(a) && a <= 3. && count(b) && count(c),
            519 => flag(a) && b > 0. && count(c) && c <= 2.,
            520 => flag(a) && flag(b) && c >= 0.,
            521 => a >= 0. && b >= 0. && c >= 0.,
            522 => a >= 0. && b >= 0. && c >= 0.,
            523 => a >= 0. && b >= 0. && c >= 0.,
            524 => a >= 0. && b >= 0. && c >= 0.,
            525 => a >= 0. && b >= 0. && c >= 0.,
            526 => a >= 0. && b >= 0. && c >= 0.,
            527 => a >= 0. && b >= 0. && c >= 0.,
            528 => a >= 0. && b >= 0. && c >= 0.,
            529 => a >= 0. && b >= 0. && c >= 0.,
            530 => count(a) && b >= 0. && c >= 0.,
            531 => a >= 0. && b >= 0. && c >= 0.,
            532 => a >= 0. && b >= 0. && c >= 0.,
            533 => a >= 0. && count(b) && c >= 0.,
            534 => a >= 0. && b >= 0. && c >= 0.,
            535 => a >= 0. && b >= 0. && c >= 0.,
            536 => count(a) && count(b) && count(c),
            537 => count(a) && b >= 0. && c >= 0.,
            538 => a >= 0. && count(b) && b <= 1024. && flag(c),
            539 => count(a) && a <= 5. && b >= 0. && c.is_finite(),
            540 => a >= 0. && count(b) && b <= 63. && count(c),
            541 => count(a) && b == 0. && c == 0.,
            542 => a == 0. && b == 0. && c == 0.,
            490 => count(a) && (1.0..=26.).contains(&a) && count(b) && flag(c),
            491 => a > 0. && b >= 0. && count(c),
            492 => a >= 0. && b >= 0. && c >= 0.,
            493 => a >= 0. && b >= 0. && flag(c),
            494 => a >= 0. && count(b) && c >= 0.,
            495 => a >= 0. && b >= 0. && count(c),
            496 => a >= 0. && b >= 0. && c >= 0.,
            497 => a >= 0. && count(b) && count(c),
            498 => a >= 0. && b >= 0. && c >= 0.,
            499 => a >= 0. && b >= 0. && c >= 0.,
            500 => a >= 0. && b >= 0. && c >= 0.,
            501 => a >= 0. && b >= 0. && c >= 0.,
            502 => count(a) && b >= 0. && count(c) && c <= 1024.,
            503 => count(a) && count(b) && count(c),
            504 => count(a) && count(b) && count(c) && c <= 1024.,
            505 => a >= 0. && b >= 0. && count(c),
            506 => count(a) && b >= 0. && c >= 0.,
            507 => count(a) && count(b) && count(c),
            508 => count(a) && count(b) && c >= 0.,
            509 => flag(a) && b >= 0. && count(c),
            510 => count(a) && count(b) && count(c),
            511 => a >= 0. && b >= 0. && c >= 0.,
            512 => a >= 0. && count(b) && flag(c),
            513 => a >= 0. && flag(b) && flag(c),
            514 => a >= 0. && count(b) && count(c),
            515 => count(a) && b == 0. && c == 0.,
            516 => count(a) && b >= 0. && c >= 0.,
            517 => a == 0. && b == 0. && c == 0.,
            474 => count(a) && a <= 13. && count(b) && flag(c),
            475 => a >= 0. && count(b) && flag(c),
            476 => count(a) && a <= 1024. && count(b) && c >= 0.,
            477 => a >= 0. && b >= 0. && c >= 0.,
            478 => a >= 0. && count(b.abs()) && c >= 0.,
            479 => count(a) && b >= 0. && c >= 0.,
            480 => a >= 0. && count(b) && c >= 0.,
            481 => count(a) && count(b) && b <= 3. && c >= 0.,
            482 => a >= 0. && b >= 0. && c >= 0.,
            483 => count(a) && count(b) && b >= 1. && flag(c),
            484 => a >= 0. && flag(b) && c >= 0.,
            485 => a >= 0. && b >= 0. && count(c),
            486 => a >= 0. && count(b) && b <= 65536. && count(c) && c <= 1024.,
            487 => a >= 0. && count(b) && count(c),
            488 => count(a.abs()) && count(b.abs()) && count(c.abs()),
            489 => a == 0. && b == 0. && c == 0.,
            446 => {
                count(a)
                    && (1.0..=12.).contains(&a)
                    && count(b)
                    && b < 33554432.
                    && count(c)
                    && c < 128.
            }
            447 => count(a) && a < 33554432. && flag(b) && c >= 0.,
            448 => count(a) && flag(b) && c >= 0.,
            449 => {
                i32::MIN as f64 <= a
                    && a <= i32::MAX as f64
                    && a.fract() == 0.
                    && i32::MIN as f64 <= b
                    && b <= i32::MAX as f64
                    && b.fract() == 0.
                    && count(c)
            }
            450 => a > 0. && b > 0. && count(c),
            451 => a >= 0. && b >= 0. && c >= 0.,
            452 => a >= 0. && b >= 0. && count(c),
            453 => count(a) && count(b) && count(c),
            454 => count(a) && count(b) && flag(c),
            455 => count(a) && count(b) && count(c),
            456 => a >= 0. && b >= 0. && c >= 0.,
            457 => a >= 0. && b >= 0. && c >= 0.,
            458 => a >= 0. && b >= 0. && c >= 0.,
            459 => a >= 0. && b >= 0. && c >= 0.,
            460 => a >= 0. && b >= 0. && c >= 0.,
            461 => a >= 0. && b >= 0. && c >= 0.,
            462 => a >= 0. && b >= 0. && c >= 0.,
            463 => a >= 0. && b >= 0. && c >= 0.,
            464 => a >= 0. && b >= 0. && c >= 0.,
            465 => a >= 0. && b >= 0. && c >= 0.,
            466 => a >= 0. && b >= 0. && c >= 0.,
            467 => a >= 0. && count(b) && c >= 0.,
            468 => a >= 0. && b >= 0. && c >= 0.,
            469 => count(a) && b >= 0. && c >= 0.,
            470 => a >= 0. && b >= 0. && c >= 0.,
            471 => a >= 0. && count(b) && c >= 0.,
            472 => a >= 0. && count(b) && flag(c),
            473 => count(a) && count(b) && c == 0.,
            415 => count(a) && (1.0..=13.).contains(&a) && count(b) && flag(c),
            416 => a >= 0. && b > 0. && (0.0..=1.).contains(&c),
            417 => a >= 0. && b > 0. && c > 0.,
            418 => count(a) && count(b) && flag(c),
            419 => a >= 0. && b >= 0. && c >= 0.,
            420 => a >= 0. && b >= 0. && c >= 0.,
            421 => a >= 0. && count(b) && count(c),
            422 => a >= 0. && count(b) && c >= 0.,
            423 => a >= 0. && count(b) && count(c),
            424 => a >= 0. && b >= 0. && c >= 0.,
            425 => a >= 0. && b >= 0. && c >= 0.,
            426 => a >= 0. && b >= 0. && c >= 0.,
            427 => a >= 0. && b >= 0. && c >= 0.,
            428 => a >= 0. && count(b) && c >= 0.,
            429 => count(a) && b >= 0. && c >= 0.,
            430 => count(a) && b >= 0. && c >= 0.,
            431 => a >= 0. && b >= 0. && c >= 0.,
            432 => count(a) && b >= 0. && count(c),
            433 => a >= 0. && b >= 0. && c >= 0.,
            434 => a >= 0. && b >= 0. && count(c),
            435 => count(a) && b >= 0. && c >= 0.,
            436 => a >= 0. && count(b) && c >= 0.,
            437 => a >= 0. && count(b) && count(c),
            438 => count(a) && count(b) && c >= 0.,
            439 => count(a) && b >= 0. && c >= 0.,
            440 => a >= 0. && b >= 0. && c >= 0.,
            441 => count(a) && count(b) && c >= 0.,
            442 => a >= 0. && b >= 0. && flag(c),
            443 => count(a) && count(b) && b > 0. && flag(c),
            444 => a >= 0. && flag(b) && count(c),
            445 => count(a) && b >= 0. && c >= 0.,
            398 => count(a) && (1.0..=5.).contains(&a) && count(b) && flag(c),
            399 => a >= 0. && b >= 0. && count(c) && c >= 1.,
            400 => count(a) && a >= 1. && count(b) && b >= 1. && count(c) && c >= 1.,
            401 => count(a) && count(b) && c >= 0.,
            402 => a >= 0. && b >= 0. && c >= 0.,
            403 => a >= 0. && b >= 0. && c >= 0.,
            404 => a >= 0. && b >= 0. && c >= 0.,
            405 => count(a) && a >= 1. && b >= 0. && c >= 0.,
            406 => count(a) && count(b) && c >= 0.,
            407 => a >= 0. && count(b) && count(c),
            408 => count(a) && b >= 0. && count(c),
            409 => count(a) && count(b) && c >= 0.,
            410 => flag(a) && b >= 0. && count(c),
            411 => count(a) && count(b) && c >= 0.,
            412 => count(a) && count(b) && c >= 0.,
            413 => count(a) && b >= 0. && c >= 0.,
            414 => count(a) && a < total as f64 && count(b) && b >= 1. && c == 0.,
            385 => count(a) && count(b) && (1.0..=13.).contains(&b) && flag(c),
            386 => count(a) && b >= 0. && flag(c),
            387 => count(a) && count(b) && count(c),
            388 => a >= 0. && b >= 0. && c >= 0.,
            389 => a >= 0. && b >= 0. && c >= 0.,
            390 => a >= 0. && b >= 0. && c >= 0.,
            391 => count(a) && b >= -1. && count(b.abs()) && c >= 0.,
            392 => b >= 0. && (0.0..=0.85).contains(&c),
            393 => a >= 0. && b >= 0. && count(c),
            394 => a >= 0. && b >= 0. && c >= 0.,
            395 => count(a) && count(b) && c >= 0.,
            396 => flag(a) && count(b.abs()) && count(c.abs()),
            397 => flag(a) && b == 0. && c == 0.,
            367 => count(a) && (1.0..=6.).contains(&a) && count(b) && count(c),
            368 => count(a.abs()) && count(b.abs()) && count(c.abs()),
            369 => a >= 0. && b >= 0. && flag(c),
            370 => a >= 0. && b >= 0. && c >= 0.,
            371 => a >= 0. && b >= 0. && c >= 0.,
            372 => a >= 0. && b >= 0. && c >= 0.,
            373 => a >= 0. && b >= 0. && c >= 0.,
            374 => a >= 0. && b >= 0. && c >= 0.,
            375 => a >= 0. && b >= 0. && c >= 0.,
            376 => a >= 0. && b >= 0. && count(c),
            377 => a >= 0. && count(b) && c >= 0.,
            378 => a >= 0. && count(b) && c >= 0.,
            379 => a >= 0. && b >= 0. && count(c),
            380 => a >= 0. && b >= 0. && count(c),
            381 => a >= 0. && b >= 0. && flag(c),
            382 => a >= 0. && b >= 0. && c >= 0.,
            383 => a >= 0. && b >= 0. && count(c),
            384 => count(a) && count(b) && flag(c),
            350 => count(a) && count(b) && b <= 3. && flag(c),
            351 => count(a.abs()) && count(b.abs()) && count(c.abs()),
            352 => count(a) && a > 0. && count(b) && count(c),
            353 => count(a) && count(b) && count(c),
            354 => a >= 0. && b >= 0. && c >= 0.,
            355 => a >= 0. && b >= 0. && c >= 0.,
            356 => a >= 0. && b >= 0. && c >= 0.,
            357 => count(a) && b >= 0. && count(c),
            358 => a >= 0. && b >= 0. && c >= 0.,
            359 => a >= 0. && b >= 0. && c >= 0.,
            360 => a >= 0. && b >= 0. && flag(c),
            361 => count(a) && b >= 0. && flag(c),
            362 => a >= 0. && count(b) && c >= 0.,
            363 => count(a) && b >= 0. && count(c),
            364 => a >= 0. && count(b) && count(c),
            365 => count(a) && b >= 0. && flag(c),
            366 => flag(a) && count(b) && c == 0.,
            326 => count(a) && (1.0..=4.).contains(&a) && count(b) && count(c),
            327 => count(a.abs()) && count(b.abs()) && count(c.abs()),
            328 => a > 0. && b > 0. && c > 0.,
            329 => a >= 0. && count(b) && count(c) && c <= 3.,
            330 => count(a) && count(b) && count(c),
            331 => a >= 0. && b >= 0. && c >= 0.,
            332 => a >= 0. && b >= 0. && c >= 0.,
            333 => a >= 0. && count(b) && count(c),
            334 => a >= 0. && b >= 0. && c >= 0.,
            335 => a >= 0. && b >= 0. && c >= 0.,
            336 => count(a) && count(b) && count(c),
            337 => a >= 0. && b >= 0. && c >= 0.,
            338 => a >= 0. && b >= 0. && c >= 0.,
            339 => a >= 0. && b >= 0. && c >= 0.,
            340 => count(a) && b >= 0. && c >= 0.,
            341 => a >= 0. && b >= 0. && count(c),
            342 => a >= 0. && b >= 0. && c >= 0.,
            343 => a >= 0. && b >= 0. && c >= 0.,
            344 => count(a) && b >= 0. && c >= 0.,
            345 => a >= 0. && count(b) && count(c),
            346 => flag(a) && flag(b) && count(c),
            347 => a >= 0. && b >= 0. && c >= 0.,
            348 => count(a) && b >= 0. && c >= 0.,
            349 => count(a) && count(b) && count(c),
            304 => count(a) && (1.0..=12.).contains(&a) && b >= 0. && c >= 0.,
            305 => a >= 0. && b >= 0. && c >= 0.,
            306 => a >= 0. && b >= 0. && c >= 0.,
            307 => a >= 0. && b >= 0. && c >= 0.,
            308 => a >= 0. && b >= 0. && c >= 0.,
            309 => a >= 0. && b >= 0. && c >= 0.,
            310 => a >= 0. && b >= 0. && c >= 0.,
            311 => a >= 0. && count(b) && c >= 0.,
            312 => count(a) && b >= 0. && count(c),
            313 => a >= 0. && b >= 0. && c >= 0.,
            314 => a >= 0. && b >= 0. && c >= 0.,
            315 => count(a) && b >= 0. && c >= 0.,
            316 => a >= 0. && count(b) && c >= 0.,
            317 => a >= 0. && b >= 0. && count(c),
            318 => a >= 0. && count(b) && c >= 0.,
            319 => a >= 0. && b >= 0. && c >= 0.,
            320 => a >= 0. && b >= 0. && c >= 0.,
            321 => a >= 0. && (b == 0. || b >= 0.0001) && (0.0..=1.).contains(&c),
            322 => count(a) && b >= 0. && c >= 0.,
            323 => count(a) && b >= 0. && c >= 0.,
            324 => {
                a > 0.
                    && b >= 0.
                    && b <= u32::MAX as f64
                    && b.fract() == 0.
                    && c >= 0.
                    && c <= u32::MAX as f64
                    && c.fract() == 0.
            }
            325 => {
                a >= 0.
                    && a <= u32::MAX as f64
                    && a.fract() == 0.
                    && b >= 0.
                    && b <= u32::MAX as f64
                    && b.fract() == 0.
                    && flag(c)
            }
            159 => count(a) && count(b) && b <= 3. && flag(c),
            160 | 164 => a >= 0. && b >= 0. && c >= 0.,
            161 => count(a) && count(b) && c >= 0.,
            162 => a > 0. && b > 0. && (0.0..=1.0).contains(&c),
            163 => (0.0..=1.0).contains(&a) && b >= 0. && c >= 0.,
            165 => flag(a) && flag(b) && count(c),
            166 => (0.0..=1.0).contains(&a) && b >= 0. && count(c),
            167 => count(a) && count(b) && count(c),
            168 => a >= 0. && flag(b) && flag(c),
            _ => false,
        }
    }

    fn apply(&self, world: &mut Battle) {
        let Self { slot, op, a, b, c } = *self;
        let index = slot as usize;
        let other = (a >= 0.0).then_some(a as usize);
        match op {
            1 => world.set_forced(index, other),
            2 => world.set_shared(index, other),
            3 => world.set_flags(index, a != 0.0, b != 0.0),
            4 => world.set_team(index, a as u32),
            5 => world.stun(index, a as u32),
            6 => world.sleep(index, a as u32),
            7 => world.set_delay(index, a as u32),
            8 => world.set_vanguard(index, a != 0.0),
            9 => world.final_defense(index, a != 0.0),
            10 => world.relocate(index, Position { x: a, y: b, z: c }),
            11 => world.shield(index, a, b),
            12 => world.cap(index, a),
            13 => world.ready(index),
            14 => world.add_waypoint(index, Position { x: a, y: b, z: c }),
            15 => world.clear_path(index),
            16 => world.volley_seed(index, crate::selection::seed(a, b).expect("validated seed")),
            17 => world.volley(index, a as u32, b, c),
            18 => {
                let r = world.retaliation(index);
                r.boost = a;
                r.boost_ticks = b as u32;
                r.last_stand_ticks = c as u32;
            }
            19 => {
                let r = world.retaliation(index);
                r.radius = a;
                r.cooldown = b as u32;
                r.heal = c;
            }
            20 => {
                let r = world.aura(index);
                r.radius = a;
                r.duration = b as u32;
                r.interval = c as u32;
            }
            21 => {
                let r = world.aura(index);
                r.weaken = a;
                r.vulnerable = b;
            }
            22 => world.kill_boost(index, a, b as u32),
            34 => world.thunder(index).radius = a,
            35..=42 => {
                use crate::body::Role;
                if op == 35 {
                    world.owner(index, a as u32);
                }
                let p = world.body(index);
                match op {
                    35 => {
                        p.owner = a as u32;
                        p.role = match b as u32 {
                            0 => Role::Heart,
                            1 => Role::Brain,
                            2 => Role::Skin,
                            3 => Role::Eye,
                            _ => Role::Paired,
                        };
                        p.radius = c;
                    }
                    36 => {
                        p.ticks = a as u32;
                        p.weaken = b;
                        p.vulnerable = c;
                    }
                    37 => {
                        p.reduction = a;
                        p.width = b;
                        p.align_nearest = c != 0.0;
                    }
                    38 => {
                        p.direction = [a, b];
                        p.extra = c as u32;
                    }
                    39 => {
                        p.magic = a;
                        p.slow = b;
                        p.cap = c as u32;
                    }
                    40 => {
                        p.per_reduction = a as u32;
                        p.double_every = b;
                        p.heal = c;
                    }
                    41 => {
                        p.threshold = a;
                        p.fast_beats = b as u32;
                        p.fast_ratio = c;
                    }
                    42 => {
                        p.loss_ratio = a;
                        p.trigger_cooldown = b;
                    }
                    _ => unreachable!(),
                }
            }
            23..=33 => {
                if op == 23 {
                    world.owner(index, a as u32);
                }
                let p = world.thunder(index);
                match op {
                    23 => {
                        p.owner = a as u32;
                        p.squirrel = b != 0.0;
                        p.node.retain_rod = c != 0.0;
                    }
                    24 => {
                        p.curve.base = a;
                        p.curve.floor = b;
                        p.curve.bonus = c;
                    }
                    25 => {
                        p.curve.ceiling = a;
                        p.curve.penalty = b;
                        p.curve.slowdown = c;
                    }
                    26 => {
                        p.node.min = a;
                        p.node.max = b;
                        p.node.roll = c;
                    }
                    27 => {
                        p.node.draw = a;
                        p.node.health_to_power = b;
                        p.node.multiplier = c;
                    }
                    28 => {
                        p.surge = a;
                        p.absorb = b;
                        p.discharge = c;
                    }
                    29 => {
                        p.chain_count = a as u32;
                        p.chain_radius = b;
                        p.chain_ratio = c;
                    }
                    30 => {
                        p.stun = a as u32;
                        p.cooldown = b as u32;
                        p.immunity = c as u32;
                    }
                    31 => {
                        p.mark_ticks = a as u32;
                        p.vulnerable = b;
                        p.weaken = c;
                    }
                    32 => {
                        p.battery_ticks = a;
                        p.battery_limit = b as i32;
                        p.battery_ratio = c;
                    }
                    33 => {
                        p.relays = a as u32;
                        p.relay_targets = b as u32;
                        p.relay_ratio = c;
                    }
                    _ => unreachable!(),
                }
            }
            43..=55 => {
                use crate::atlantis::Role;
                if op == 43 {
                    world.owner(index, a as u32);
                }
                let p = world.atlantis(index);
                match op {
                    43 => {
                        p.role = match b as u32 {
                            0 => Role::Turtle,
                            1 => Role::Dolphin,
                            2 => Role::Axolotl,
                            _ => Role::Conduit,
                        };
                        p.turtle.progress = c;
                    }
                    44 => {
                        p.turtle.capacity = a as usize;
                        p.turtle.radius = b;
                        p.turtle.reduction = c;
                    }
                    45 => {
                        p.final_anchor = (a >= 0.0).then_some(a);
                        p.max_zones = b as usize;
                        p.spacing = c;
                    }
                    46 => {
                        p.scan = a as u32;
                        p.slow = b;
                        p.max_slow = c;
                    }
                    47 => {
                        p.max_armor = a;
                        p.duration = b as u32;
                        p.limit = c as i32;
                    }
                    48 => {
                        p.per_hit = a as i32;
                        p.multiplier = b;
                        p.ratio = c;
                    }
                    49 => {
                        p.ratio_bonus = a;
                        p.cap = b;
                        p.radius = c;
                    }
                    50 => {
                        p.max_depth = a as i32;
                        p.support_radius = b;
                        p.support_interval = c as u32;
                    }
                    51 => {
                        p.heal = a;
                        p.speed = b;
                        p.stack_bonus = c;
                    }
                    52 => {
                        p.limit_bonus = a;
                        p.spread_radius = b;
                        p.spread_count = c as usize;
                    }
                    53 => {
                        p.spread_stacks = a as i32;
                        p.transfer = b;
                        p.transfer_count = c as usize;
                    }
                    54 => {
                        p.transfer_radius = a;
                        p.max_unique = b as i32;
                        p.death_targets = c as usize;
                    }
                    55 => {
                        p.pull_interval = a as u32;
                        p.pull_distance = b;
                    }
                    _ => unreachable!(),
                }
            }
            56 => world.owner(index, a as u32),
            57 => world.clear_water_path(world.lane_id(index)),
            58 => world.water_waypoint(world.lane_id(index), Position { x: a, y: b, z: c }),
            59 => world.lord(index, other),
            66..=78 => {
                if op == 66 {
                    world.owner(index, a as u32);
                }
                let p = world.mage(index);
                match op {
                    66 => {
                        p.role = crate::mage::Role::decode(b as u32).expect("validated role");
                        p.prediction = c as u32;
                    }
                    67 => {
                        p.capacity = a as i32;
                        p.core_loss = b;
                        p.prophecy = c as i32;
                    }
                    68 => {
                        p.cost = a as i32;
                        p.cooldown = b as u32;
                        p.retry = c as u32;
                    }
                    69 => {
                        p.range = a;
                        p.mana_bonus = b;
                        p.maximum = c;
                    }
                    70 => {
                        p.amplification = a;
                        p.support_radius = b;
                        p.barrier = c;
                    }
                    71 => {
                        p.ranks[0] = a as u32;
                        p.ranks[1] = b as u32;
                        p.prior_casts = c as u32;
                    }
                    72 => {
                        p.rank_bonus[0] = a;
                        p.rank_bonus[1] = b;
                        p.radius = c;
                    }
                    73 => {
                        p.damage[0] = a;
                        p.damage[1] = b;
                        p.damage[2] = c;
                    }
                    74 => {
                        p.damage[3] = a;
                        p.damage[4] = b;
                        p.damage[5] = c;
                    }
                    75 => {
                        p.cap = a as usize;
                        p.ticks = b as u32;
                        p.slow = c;
                    }
                    76 => {
                        p.refund = a;
                        p.repeat_every = b as u32;
                        p.repeat_ratio = c;
                    }
                    77 => {
                        p.wide_cost = a as i32;
                        p.wide_cap = b as usize;
                        p.natural = c as i32;
                    }
                    78 => {
                        p.production = a;
                        p.flood = b != 0.0;
                    }
                    _ => unreachable!(),
                }
            }
            79 => world.set_mana(a as u32, b as i32),
            80 => world.wave_target(index, a as u32, b, c != 0.0),
            81..=102 => {
                let p = world.frost(index);
                match op {
                    81 => {
                        p.owner = a as u32;
                        p.role = crate::frost::Role::decode(b as u32).expect("validated role");
                        p.direction[0] = c;
                    }
                    82 => {
                        p.direction[1] = a;
                        p.threshold = b;
                        p.chill = c;
                    }
                    83 => {
                        p.refrigerant_damage = a;
                        p.refrigerant_speed = b;
                        p.thaw = c;
                    }
                    84 => {
                        p.range = a;
                        p.width = b;
                        p.emission = c;
                    }
                    85 => {
                        p.counts[0] = a as usize;
                        p.counts[1] = b as usize;
                        p.counts[2] = c as usize;
                    }
                    86 => {
                        p.reduction[0] = a;
                        p.reduction[1] = b;
                        p.reduction[2] = c;
                    }
                    87 => {
                        p.radius = a;
                        p.flat = b;
                        p.area_bonus = c;
                    }
                    88 => {
                        p.income_bonus = a;
                        p.extras = b as u32;
                        p.fully_frozen = c;
                    }
                    89 => {
                        p.freeze_duration = a as u32;
                        p.freeze_radius = b;
                        p.advance = c as u32;
                    }
                    90 => {
                        p.heal = a;
                        p.heal_radius = b;
                        p.heal_period = c as u32;
                    }
                    91 => {
                        p.heal_duration = a as u32;
                        p.heal_boost = b;
                        p.stack_cap = c as u32;
                    }
                    92 => {
                        p.stacks[0] = a as u32;
                        p.stacks[1] = b as u32;
                        p.stacks[2] = c as u32;
                    }
                    93 => {
                        p.own_damage = a;
                        p.own_speed = b;
                        p.ally_damage = c;
                    }
                    94 => {
                        p.ally_speed = a;
                        p.aura_ticks = b as u32;
                        p.aura_period = c as u32;
                    }
                    95 => {
                        p.need = a as u32;
                        p.family_cap = b as u32;
                        p.charge = c;
                    }
                    96 => {
                        p.duration = a as u32;
                        p.defense = b;
                        p.fixed = c;
                    }
                    97 => {
                        p.pulse_period = a as u32;
                        p.pulse_chill = b;
                        p.pulse_radius = c;
                    }
                    98 => {
                        p.ice_ticks = a as u32;
                        p.ice_radius = b;
                        p.ice_slow = c;
                    }
                    99 => {
                        p.thaw_cooldown = a as u32;
                        p.thaw_ratio = b;
                        p.thaw_radius = c;
                    }
                    100 => {
                        p.thaw_targets = a as usize;
                        p.age_period = b as u32;
                        p.age_chill = c;
                    }
                    101 => {
                        p.age_radius = a;
                        p.age_sources = b as usize;
                        p.age_targets = c as usize;
                    }
                    102 => {
                        p.stun = a as u32;
                        p.stun_cooldown = b as u32;
                    }
                    _ => unreachable!(),
                }
            }
            103 => world.full_operation(index, a != 0.0),
            104 => world.frost_enemy(index, a != 0.0, b != 0.0),
            105..=119 => {
                let p = world.queen(index);
                match op {
                    105 => {
                        p.owner = a as u32;
                        p.role = b as u8;
                        p.adv = c != 0.;
                    }
                    106 => {
                        p.shrink = a;
                        p.stat_min = b;
                        p.visual_min = c;
                    }
                    107 => {
                        p.floor = a;
                        p.trigger = b;
                        p.points = c;
                    }
                    108 => {
                        p.area = a;
                        p.targets = b as usize;
                        p.death = c;
                    }
                    109 => {
                        p.death_radius = a;
                        p.armor = b;
                        p.heal = c;
                    }
                    110 => {
                        p.heal_radius = a;
                        p.heal_period = b as u32;
                        p.accel_radius = c;
                    }
                    111 => {
                        p.memory = a as u32;
                        p.cost = b as u32;
                        p.speed = c;
                    }
                    112 => {
                        p.contact = a;
                        p.slow = b;
                        p.slow_ticks = c as u32;
                    }
                    113 => {
                        p.cap = a;
                        p.growth = b;
                        p.transfer = c;
                    }
                    114 => {
                        p.transfer_radius = a;
                        p.returning = b != 0.;
                        p.initial_charge = c;
                    }
                    115 => {
                        p.initial_execution = a;
                        p.guard = b;
                        p.guard_radius = c;
                    }
                    116 => {
                        p.period = a as u32;
                        p.bonus = b;
                        p.joker = c;
                    }
                    117 => {
                        p.min_x = a;
                        p.max_x = b;
                        p.min_z = c;
                    }
                    118 => {
                        p.max_z = a;
                        p.spawn_y = b;
                        p.initial_poker = c;
                    }
                    119 => {
                        p.converted = a;
                        p.attack_bonus = b;
                        p.minimum = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            120 => world.queen_waypoint(index, Position { x: a, y: b, z: c }),
            121..=139 => {
                let p = world.villager(index);
                match op {
                    121 => {
                        p.owner = a as u32;
                        p.role = b as u8;
                        p.family = c as u8;
                    }
                    122 => {
                        p.survived = a as u32;
                        p.survival_step = b;
                        p.survival_cap = c as u32;
                    }
                    123 => {
                        p.splash = a;
                        p.ratio = b;
                        p.every = c as u32;
                    }
                    124 => {
                        p.thorns = a;
                        p.thorn_radius = b;
                        p.thorn_cd = c as u32;
                    }
                    125 => {
                        p.heal = a;
                        p.smith = b;
                        p.armor = c;
                    }
                    126 => {
                        p.radius = a;
                        p.lockout = b as u32;
                        p.duration = c as u32;
                    }
                    127 => {
                        p.support_period = a as u32;
                        p.nonwave = b;
                        p.tank = c;
                    }
                    128 => {
                        p.wave = a;
                        p.gain = b;
                        p.gain_cap = c;
                    }
                    129 => {
                        p.burst = a;
                        p.chain_depth = b as u32;
                        p.extra = c as u32;
                    }
                    130 => {
                        p.inherit = a;
                        p.inherit_cap = b as u32;
                        p.pulse = c as u32;
                    }
                    131 => {
                        p.pulse_radius = a;
                        p.pulse_ratio = b;
                        p.pulse_count = c as usize;
                    }
                    132 => {
                        p.experience = a;
                        p.graduate_ratio = b;
                        p.graduate_count = c as usize;
                    }
                    133 => {
                        p.contest = a as u32;
                        p.required = b as u32;
                        p.order = c as u32;
                    }
                    134 => {
                        p.power = a;
                        p.attack_speed = b;
                        p.defense = c;
                    }
                    135 => {
                        p.wave_power = a;
                        p.income_power = b;
                        p.initial_gain = c;
                    }
                    136 => {
                        p.attempts = a as u32;
                        p.thorn_remaining = b as u32;
                        p.support_remaining = c as u32;
                    }
                    137 => {
                        p.attack_radius = a;
                        p.timed = b as u32;
                        p.mentor_ratio = c;
                    }
                    138 => {
                        p.base_gain = a;
                        p.experience_max = b;
                        p.reputation = c;
                    }
                    139 => {
                        p.advance = a as u32;
                        p.graduate_range = b;
                        p.base_period = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            140 => world.village_enemy(index, a != 0., b != 0.),
            141..=151 => {
                let p = world.adv_animal(index);
                match op {
                    141 => {
                        p.owner = a as u32;
                        p.kind = b as u8;
                        p.tier = c as u32;
                    }
                    142 => {
                        p.limit = a as u32;
                        p.survivor = b;
                        p.per_damage = c;
                    }
                    143 => {
                        p.per_health = a;
                        p.per_interval = b;
                        p.full_interval = c as i32;
                    }
                    144 => {
                        p.full_damage = a;
                        p.full_defense = b;
                        p.extra = c;
                    }
                    145 => {
                        p.radius = a;
                        p.splash = b;
                        p.leader_hp = c;
                    }
                    146 => {
                        p.leader_damage = a;
                        p.leader_interval = b as i32;
                        p.leader_radius = c;
                    }
                    147 => {
                        p.leader_defense = a;
                        p.leader_splash = b;
                        p.leader_threshold = c;
                    }
                    148 => {
                        p.leader_cap = a;
                        p.leader_execute = b;
                        p.threshold = c;
                    }
                    149 => {
                        p.per_threshold = a;
                        p.threshold_cap = b;
                        p.execute = c;
                    }
                    150 => {
                        p.per_execute = a;
                        p.kill_gain = b;
                        p.kill_cap = c;
                    }
                    151 => {
                        p.temporary = a != 0.;
                        p.initial_gain = b;
                        p.initial_losses = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            285..=295 => {
                let p = world.neutral_tower(index);
                match op {
                    285 => {
                        p.kind = a as u8;
                        p.player = b as u32;
                        p.round = c as u32;
                    }
                    286 => {
                        p.growth = [a, b, c];
                    }
                    287 => {
                        p.check = a as u32;
                        p.limit = b as u32;
                        p.interval = c as u32;
                    }
                    288 => {
                        p.amount = a;
                        p.ratio = b;
                        p.radius = c;
                    }
                    289 => {
                        p.threshold = a;
                        p.hits = b as u32;
                        p.needed = c as u32;
                    }
                    290 => {
                        p.successes = a as u32;
                        p.hatched = b != 0.;
                        p.hatch_hp = c;
                    }
                    291 => {
                        p.hatch_range = a;
                        p.cost = b as u32;
                        p.paid = (c as u64) << 32;
                    }
                    292 => {
                        p.enabled = a as u8;
                        p.previous_tier = b as u32;
                        p.initial_hp = c;
                    }
                    293 if p.kind == crate::neutral::FACTORY => p.paid |= a as u32 as u64,
                    293 => {
                        p.points[0] = Position { x: a, y: b, z: c };
                    }
                    294 => {
                        p.points[1] = Position { x: a, y: b, z: c };
                    }
                    295 => {
                        p.points[2] = Position { x: a, y: b, z: c };
                    }
                    _ => unreachable!(),
                }
            }
            296 => {
                let p = world.neutral_ally(index);
                p.player = a as u32;
                p.kind = b as u32;
                p.attacker = c as u32 & 1 != 0;
                p.healable = c as u32 & 2 != 0;
            }
            297 => world.neutral_ally(index).grid = [a as i32, b as i32, c as i32],
            298 => {
                world.neutral_ally(index).order = a as u32;
                if b > 0. {
                    world.set_neutral_health(index, b);
                }
            }
            299 => {
                let flags = a as u32;
                world.neutral_enemy(
                    index,
                    crate::neutral::Enemy {
                        grounded: flags & 1 != 0,
                        low: flags & 2 != 0,
                        proxy: flags & 4 != 0,
                        boss: flags & 8 != 0,
                        order: b as u32,
                    },
                );
            }
            300 => world.set_ground_mask(index, a as u8),
            301..=303 => {
                world.set_ground_point(index, (op - 301) as usize, Position { x: a, y: b, z: c })
            }
            397 => world.army_enemy(index, a != 0.),
            414 => {
                world.dream_add(a as usize, index, b as u32);
            }
            443 => world.fox_rival(
                index,
                crate::fox::Rival {
                    player: a as u32,
                    points: b as u32,
                    enhanced: c != 0.,
                },
            ),
            444 => {
                world.fox_enemy(index, a, b != 0.);
                world.fox_encounter(index, c as u32);
            }
            445 => world.fox_ally(index, a as u32, b, c),
            473 => world.developer_enemy(index, a as u32, b as u32),
            489 => world.legion_remove(index),
            514 => world.pirate_enemy(index, a, b as u32, c as u32),
            515 => world.pirate_clock(index, a as u32),
            516 => world.pirate_wallet(index, a as u32, b, c),
            517 => world.pirate_close_round(index),
            540 => world.agency_enemy(index, a, b as u32, c as u32),
            541 => world.agency_clock(index, a as u32),
            542 => world.agency_carry(index),
            557 => world.engineer_enemy(index, a, b, c),
            558 => world.engineer_time(a as u32),
            559 => world.engineer_signal(index, a != 0.),
            560 => world.engineer_press(index, a as u32, b as u32),
            587 => world.hero_enemy(index, a != 0., b != 0., c as u32),
            588 => world.hero_focus(index, (a >= 0.).then_some(a as u32)),
            620 => world.plant_tile(index, a as i32, b as i32, c as u32),
            621 => world.plant_time(a as u64),
            622 => world.plant_roll(index, a, b),
            623 => world.plant_collision(index, Position { x: a, y: b, z: c }),
            589..=619 => {
                let p = world.plant(index);
                match op {
                    589 => {
                        p.role = a as u32;
                        p.owner = b as u32;
                        p.soil = c as u32;
                    }
                    590 => {
                        p.start = a;
                        p.cooldown = b as u32;
                        p.magic = c != 0.;
                    }
                    591 => {
                        p.rounds = a as u32;
                        p.tree = b;
                        p.flat = c;
                    }
                    592 => {
                        p.seed_hi = a as i32;
                        p.seed_lo = b as i32;
                        p.dash_ticks = c as u32;
                    }
                    593 => {
                        p.power = a;
                        p.bloom_rate = b;
                        p.bloom_cap = c;
                    }
                    594 => {
                        p.hp_per = a;
                        p.hp_cap = b;
                        p.hp_share = c;
                    }
                    595 => {
                        p.hp_share_cap = a;
                        p.damage_per = b;
                        p.damage_cap = c;
                    }
                    596 => {
                        p.damage_share = a;
                        p.damage_share_cap = b;
                        p.speed = c;
                    }
                    597 => {
                        p.range_gain = a;
                        p.heal = b;
                        p.heal_radius = c;
                    }
                    598 => {
                        p.window = a as u32;
                        p.overlap = b;
                        p.effect_base = c;
                    }
                    599 => {
                        p.thorn = a;
                        p.aura = b;
                        p.fatigue = c;
                    }
                    600 => {
                        p.aura_time = a as u32;
                        p.environment = b as u32;
                        p.root_time = c as u32;
                    }
                    601 => {
                        p.burn_rate = a;
                        p.burn_cap = b;
                        p.frail_rate = c;
                    }
                    602 => {
                        p.frail_cap = a;
                        p.weak = b;
                        p.slow = c;
                    }
                    603 => {
                        p.slow_time = a as u32;
                        p.desert_speed = b;
                        p.desert_time = c as u32;
                    }
                    604 => {
                        p.crit = a;
                        p.multiplier = b;
                        p.special = c;
                    }
                    605 => {
                        p.super_rate = a;
                        p.splash = b;
                        p.splash_radius = c;
                    }
                    606 => {
                        p.cone = a;
                        p.missing = b;
                        p.snare = c;
                    }
                    607 => {
                        p.snare_time = a as u32;
                        p.nova = b;
                        p.nova_radius = c;
                    }
                    608 => {
                        p.trigger = a;
                        p.check = b as u32;
                        p.delay = c as u32;
                    }
                    609 => {
                        p.blast = a;
                        p.blast_rate = b;
                        p.blast_hp = c;
                    }
                    610 => {
                        p.disable = a as u32;
                        p.blast_slow = b;
                        p.limit = c as u32;
                    }
                    611 => {
                        p.rearm = a as u32;
                        p.repeat = b;
                        p.distance = c;
                    }
                    612 => {
                        p.dash_rate = a;
                        p.hit_radius = b;
                        p.push = c;
                    }
                    613 => {
                        p.dash_time = a as u32;
                        p.dash_speed = b;
                        p.dash_range = c;
                    }
                    614 => {
                        p.dash_delay = a as u32;
                        p.skill_range = b;
                        p.width = c;
                    }
                    615 => {
                        p.line = a;
                        p.field = b;
                        p.regen = c;
                    }
                    616 => {
                        p.field_time = a as u32;
                        p.field_delay = b as u32;
                        p.charm_radius = c;
                    }
                    617 => {
                        p.charm = a;
                        p.charm_time = b as u32;
                        p.charm_delay = c as u32;
                    }
                    618 => {
                        p.drain = a;
                        p.drain_radius = b;
                        p.drain_heal = c;
                    }
                    619 => {
                        p.drain_delay = a as u32;
                        p.meadow_window = b as u32;
                        p.podzol_window = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            561..=586 => {
                let p = world.hero(index);
                match op {
                    561 => {
                        p.role = a as u32;
                        p.owner = b as u32;
                        p.level = c as u32;
                    }
                    562 => {
                        p.start = a;
                        p.points = b as u32;
                        p.flat = c;
                    }
                    563 => {
                        p.damage_gain = a;
                        p.heal_gain = b;
                        p.hp_gain = c;
                    }
                    564 => {
                        p.armor_hp = a;
                        p.armor_guard = b;
                        p.focus = c;
                    }
                    565 => {
                        p.focus_cap = a;
                        p.weapon = b as u32;
                        p.skill = c as u32;
                    }
                    566 => {
                        p.weapon_damage = a;
                        p.rate = b;
                        p.strength = c;
                    }
                    567 => {
                        p.maximum = a;
                        p.range = b;
                        p.period = c as u32;
                    }
                    568 => {
                        p.priority = a;
                        p.income_bonus = b;
                        p.legend = c;
                    }
                    569 => {
                        p.legend_hp = a;
                        p.allies = b as u32;
                        p.party_every = c as u32;
                    }
                    570 => {
                        p.party_rate = a;
                        p.party_radius = b;
                        p.party_limit = c as u32;
                    }
                    571 => {
                        p.slash_every = a as u32;
                        p.slash_rate = b;
                        p.length = c;
                    }
                    572 => {
                        p.width = a;
                        p.slash_limit = b as u32;
                        p.joint_every = c as u32;
                    }
                    573 => {
                        p.guard = a;
                        p.bash_every = b as u32;
                        p.bash = c;
                    }
                    574 => {
                        p.bash_time = a as u32;
                        p.shield_radius = b;
                        p.shield = c;
                    }
                    575 => {
                        p.shield_time = a as u32;
                        p.boss = b;
                        p.income = c;
                    }
                    576 => {
                        p.pierce_every = a as u32;
                        p.pierce = b;
                        p.mark = c;
                    }
                    577 => {
                        p.mark_time = a as u32;
                        p.splash = b;
                        p.splash_radius = c;
                    }
                    578 => {
                        p.slow = a;
                        p.slow_time = b as u32;
                        p.empower_every = c as u32;
                    }
                    579 => {
                        p.empower = a;
                        p.extend = b;
                        p.heal = c;
                    }
                    580 => {
                        p.heal_every = a as u32;
                        p.heal_guard = b;
                        p.heal_time = c as u32;
                    }
                    581 => {
                        p.second = a;
                        p.threshold = b;
                        p.execute = c;
                    }
                    582 => {
                        p.combo_every = a as u32;
                        p.combo = b;
                        p.haste = c;
                    }
                    583 => {
                        p.haste_time = a as u32;
                        p.aura = b;
                        p.speed = c;
                    }
                    584 => {
                        p.song = a;
                        p.encore_every = b as u32;
                        p.encore_speed = c;
                    }
                    585 => {
                        p.encore_damage = a;
                        p.encore_time = b as u32;
                        p.support = c as u32;
                    }
                    586 => {
                        p.magic = a != 0.;
                        p.direction_x = b;
                        p.direction_z = c;
                    }
                    _ => unreachable!(),
                }
            }
            543..=556 => {
                let p = world.engineer(index);
                match op {
                    543 => {
                        p.role = a as u32;
                        p.owner = b as u32;
                        p.presses = c as u32;
                    }
                    544 => {
                        p.duration = a as u32;
                        p.golem_cooldown = b as u32;
                        p.golem_speed = c;
                    }
                    545 => {
                        p.immunity = a as u32;
                        p.door_time = b as u32;
                        p.fuse = c as u32;
                    }
                    546 => {
                        p.tier_bonus = a;
                        p.per_block = b;
                        p.max_distance = c as u32;
                    }
                    547 => {
                        p.per_press = a;
                        p.shot_cap = b;
                        p.guard_gain = c;
                    }
                    548 => {
                        p.guard_cap = a;
                        p.extra_step = b as u32;
                        p.extra_cap = c as u32;
                    }
                    549 => {
                        p.slow_gain = a;
                        p.slow_cap = b;
                        p.radius = c;
                    }
                    550 => {
                        p.limit = a as u32;
                        p.power = b;
                        p.interval = c as u32;
                    }
                    551 => {
                        p.range = a;
                        p.slow = b;
                        p.pierce = c as u32;
                    }
                    552 => {
                        p.spacing = a as u32;
                        p.salvo = b;
                        p.multi = c != 0.;
                    }
                    553 => {
                        p.delay = a as u32;
                        p.repeat = b;
                        p.again = c != 0.;
                    }
                    554 => {
                        p.period = a as u32;
                        p.bonus = b;
                        p.window = c as u32;
                    }
                    555 => {
                        p.spawn_x = a;
                        p.spawn_y = b;
                        p.spawn_z = c;
                    }
                    556 => {
                        p.height = a;
                        p.initial_move = b != 0.;
                        p.start = c;
                    }
                    _ => unreachable!(),
                }
            }
            518..=539 => {
                let p = world.agency(index);
                match op {
                    518 => {
                        p.role = a as u32;
                        p.owner = b as u32;
                        p.link = c as u32;
                    }
                    519 => {
                        p.copy = a != 0.;
                        p.start = b;
                        p.stage = c as u32;
                    }
                    520 => {
                        p.saved = a != 0.;
                        p.finale = b != 0.;
                        p.leader_power = c;
                    }
                    521 => {
                        p.leader_hp = a;
                        p.leader_speed = b;
                        p.per_survivor = c;
                    }
                    522 => {
                        p.multiple = a;
                        p.cap = b;
                        p.tactics = c;
                    }
                    523 => {
                        p.armor = a;
                        p.reaction = b;
                        p.motion = c;
                    }
                    524 => {
                        p.medic = a;
                        p.wave = b;
                        p.income = c;
                    }
                    525 => {
                        p.ranged = a;
                        p.melee = b;
                        p.central = c;
                    }
                    526 => {
                        p.warden = a;
                        p.tank = b;
                        p.siege = c;
                    }
                    527 => {
                        p.swarm = a;
                        p.professional = b;
                        p.precision = c;
                    }
                    528 => {
                        p.reload = a;
                        p.optics = b;
                        p.execution = c;
                    }
                    529 => {
                        p.high = a;
                        p.wide = b;
                        p.restraint = c;
                    }
                    530 => {
                        p.many = a as u32;
                        p.dispersion = b;
                        p.dense = c;
                    }
                    531 => {
                        p.ceramic = a;
                        p.shock = b;
                        p.taunt = c;
                    }
                    532 => {
                        p.escort = a;
                        p.last = b;
                        p.protect = c;
                    }
                    533 => {
                        p.radius = a;
                        p.limit = b as u32;
                        p.ratio = c;
                    }
                    534 => {
                        p.slow = a;
                        p.dense_radius = b;
                        p.dense_cap = c;
                    }
                    535 => {
                        p.escort_radius = a;
                        p.guard_cap = b;
                        p.slow_cap = c;
                    }
                    536 => {
                        p.window = a as u32;
                        p.cooldown = b as u32;
                        p.root = c as u32;
                    }
                    537 => {
                        p.duration = a as u32;
                        p.opening = b;
                        p.far = c;
                    }
                    538 => {
                        p.rescue = a;
                        p.survivor_cap = b as u32;
                        p.rewind = c != 0.;
                    }
                    539 => {
                        p.grade = a as u32;
                        p.attack_base = b;
                        p.priority = c;
                    }
                    _ => unreachable!(),
                }
            }
            490..=513 => {
                let p = world.pirate(index);
                match op {
                    490 => {
                        p.role = a as u32;
                        p.player = b as u32;
                        p.copy = c != 0.;
                    }
                    491 => {
                        p.start = a;
                        p.flat = b;
                        p.seed = c as u32;
                    }
                    492 => {
                        p.coins = a;
                        p.gems = b;
                        p.spent = c;
                    }
                    493 => {
                        p.emeralds = a;
                        p.anchor_bonus = b;
                        p.eligible = c != 0.;
                    }
                    494 => {
                        p.opening = a;
                        p.opening_time = b as u32;
                        p.splash = c;
                    }
                    495 => {
                        p.splash_radius = a;
                        p.haste = b;
                        p.haste_time = c as u32;
                    }
                    496 => {
                        p.haste_radius = a;
                        p.amp = b;
                        p.first = c;
                    }
                    497 => {
                        p.slow = a;
                        p.slow_time = b as u32;
                        p.starts = c as u32;
                    }
                    498 => {
                        p.power = a;
                        p.reach = b;
                        p.diamond = c;
                    }
                    499 => {
                        p.cap = a;
                        p.speed = b;
                        p.limit = c;
                    }
                    500 => {
                        p.step = a;
                        p.per_hp = b;
                        p.per_damage = c;
                    }
                    501 => {
                        p.threshold = a;
                        p.lost = b;
                        p.reduction = c;
                    }
                    502 => {
                        p.guard_time = a as u32;
                        p.guard_radius = b;
                        p.guard_limit = c as u32;
                    }
                    503 => {
                        p.ferry = a as u32;
                        p.min = b as u32;
                        p.max = c as u32;
                    }
                    504 => {
                        p.fleet = a as u32;
                        p.spacing = b as u32;
                        p.extra = c as u32;
                    }
                    505 => {
                        p.shell_radius = a;
                        p.shell_damage = b;
                        p.shell_limit = c as u32;
                    }
                    506 => {
                        p.shots = a as u32;
                        p.blast = b;
                        p.radius = c;
                    }
                    507 => {
                        p.targets = a as u32;
                        p.period = b as u32;
                        p.stock = c as u32;
                    }
                    508 => {
                        p.progress = a as u32;
                        p.chest_rounds = b as u32;
                        p.reward = c;
                    }
                    509 => {
                        p.loot = a != 0.;
                        p.reward_bonus = b;
                        p.skip = c as u32;
                    }
                    510 => {
                        p.per_chests = a as u32;
                        p.chest_bonus = b as u32;
                        p.opened = c as u32;
                    }
                    511 => {
                        p.sale_health = a;
                        p.sale_damage = b;
                        p.sale_bonus = c;
                    }
                    512 => {
                        p.sale_cap = a;
                        p.reduce = b as u32;
                        p.real = c != 0.;
                    }
                    513 => {
                        p.refund = a;
                        p.active_blast = b != 0.;
                        p.settle = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            474..=488 => {
                let p = world.legion(index);
                match op {
                    474 => {
                        p.role = a as u32;
                        p.player = b as u32;
                        p.reserve = c != 0.;
                    }
                    475 => {
                        p.start = a;
                        p.order = b as u32;
                        p.chosen = c != 0.;
                    }
                    476 => {
                        p.count = a as u32;
                        p.lifetime = b as u32;
                        p.hp_ratio = c;
                    }
                    477 => {
                        p.power_ratio = a;
                        p.range_ratio = b;
                        p.interval_scale = c;
                    }
                    478 => {
                        p.offset = a;
                        p.aggro = b as i32;
                        p.regen = c;
                    }
                    479 => {
                        p.regen_time = a as u32;
                        p.splash = b;
                        p.splash_radius = c;
                    }
                    480 => {
                        p.stack_gain = a;
                        p.stack_cap = b as u32;
                        p.aura = c;
                    }
                    481 => {
                        p.duration = a as u32;
                        p.limit = b as u32;
                        p.bonus = c;
                    }
                    482 => {
                        p.guard = a;
                        p.clone_bonus = b;
                        p.clone_guard = c;
                    }
                    483 => {
                        p.spread = a as u32;
                        p.budget = b as u32;
                        p.trick = c != 0.;
                    }
                    484 => {
                        p.heal = a;
                        p.merge = b != 0.;
                        p.blast = c;
                    }
                    485 => {
                        p.radius = a;
                        p.visual = b;
                        p.every = c as u32;
                    }
                    486 => {
                        p.charisma = a;
                        p.extra = b as u32;
                        p.depth = c as u32;
                    }
                    487 => {
                        p.child = a;
                        p.action = b as u32;
                        p.regen_ticks = c as u32;
                    }
                    488 => {
                        p.anchor_x = a as i32;
                        p.anchor_y = b as i32;
                        p.anchor_z = c as i32;
                    }
                    _ => unreachable!(),
                }
            }
            446..=472 => {
                let p = world.developer(index);
                match op {
                    446 => {
                        p.role = a as u32;
                        p.bugs = b as u32;
                        p.opts = c as u32;
                    }
                    447 => {
                        p.copied = a as u32;
                        p.intended = b != 0.;
                        p.copy_ratio = c;
                    }
                    448 => {
                        p.stall = a as u32;
                        p.offline = b != 0.;
                        p.maintenance = c;
                    }
                    449 => {
                        p.seed_hi = a as i32;
                        p.seed_lo = b as i32;
                        p.latched = c as u32;
                    }
                    450 => {
                        p.start = a;
                        p.base_hp = b;
                        p.quiet = c as u32;
                    }
                    451 => {
                        p.attack = a;
                        p.range = b;
                        p.rate = c;
                    }
                    452 => {
                        p.health = a;
                        p.aggro = b;
                        p.count_attack = c as u32;
                    }
                    453 => {
                        p.count_range = a as u32;
                        p.count_rate = b as u32;
                        p.count_health = c as u32;
                    }
                    454 => {
                        p.count_aggro = a as u32;
                        p.leak = b as u32;
                        p.no_heal = c != 0.;
                    }
                    455 => {
                        p.level1 = a as u32;
                        p.level2 = b as u32;
                        p.level3 = c as u32;
                    }
                    456 => {
                        p.radius1 = a;
                        p.radius2 = b;
                        p.radius3 = c;
                    }
                    457 => {
                        p.ratio1 = a;
                        p.ratio2 = b;
                        p.ratio3 = c;
                    }
                    458 => {
                        p.guard1 = a;
                        p.guard2 = b;
                        p.guard3 = c;
                    }
                    459 => {
                        p.range_cost = a;
                        p.range_gain = b;
                        p.reach = c;
                    }
                    460 => {
                        p.hp_cost = a;
                        p.hp_gain = b;
                        p.slot_gain = c;
                    }
                    461 => {
                        p.rate_cost = a;
                        p.rate_gain = b;
                        p.miss = c;
                    }
                    462 => {
                        p.accuracy = a;
                        p.damage_cost = b;
                        p.damage_gain = c;
                    }
                    463 => {
                        p.far = a;
                        p.weak = b;
                        p.edge = c;
                    }
                    464 => {
                        p.edge_gain = a;
                        p.spread = b;
                        p.ceiling = c;
                    }
                    465 => {
                        p.overflow = a;
                        p.timeout = b;
                        p.timeout_gain = c;
                    }
                    466 => {
                        p.crowd = a;
                        p.few = b;
                        p.species = c;
                    }
                    467 => {
                        p.wrong = a;
                        p.overkill = b as u32;
                        p.share = c;
                    }
                    468 => {
                        p.storm = a;
                        p.hidden = b;
                        p.stealth = c;
                    }
                    469 => {
                        p.zombie = a as u32;
                        p.exception = b;
                        p.penalty = c;
                    }
                    470 => {
                        p.collect = a;
                        p.flipped = b;
                        p.leak_step = c;
                    }
                    471 => {
                        p.leak_cap = a;
                        p.cache = b as u32;
                        p.lazy = c;
                    }
                    472 => {
                        p.warmed = a;
                        p.ready = b as u32;
                        p.copy = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            415..=442 => {
                let p = world.fox(index);
                match op {
                    415 => {
                        p.role = a as u8;
                        p.player = b as u32;
                        p.copy = c != 0.;
                    }
                    416 => {
                        p.start = a;
                        p.form = b;
                        p.reduction = c;
                    }
                    417 => {
                        p.opening = a;
                        p.base_hp = b;
                        p.entity_cap = c;
                    }
                    418 => {
                        p.score = a as u32;
                        p.order = b as u32;
                        p.team = c != 0.;
                    }
                    419 => {
                        p.score_bonus = a;
                        p.score_cap = b;
                        p.focus_step = c;
                    }
                    420 => {
                        p.focus_cap = a;
                        p.splash = b;
                        p.evolved = c;
                    }
                    421 => {
                        p.radius = a;
                        p.count = b as u32;
                        p.breeze = c as u32;
                    }
                    422 => {
                        p.breeze_ratio = a;
                        p.golden = b as u32;
                        p.golden_ratio = c;
                    }
                    423 => {
                        p.counter = a;
                        p.counter_cd = b as u32;
                        p.pierce_cap = c as u32;
                    }
                    424 => {
                        p.pierce_income = a;
                        p.pierce_wave = b;
                        p.pierce2 = c;
                    }
                    425 => {
                        p.pierce3 = a;
                        p.pierce4 = b;
                        p.pierce5 = c;
                    }
                    426 => {
                        p.pierce6 = a;
                        p.pierce7 = b;
                        p.pierce8 = c;
                    }
                    427 => {
                        p.big_income = a;
                        p.big_wave = b;
                        p.big2 = c;
                    }
                    428 => {
                        p.big3 = a;
                        p.echo_max = b as u32;
                        p.echo_step = c;
                    }
                    429 => {
                        p.focus_time = a as u32;
                        p.break_ratio = b;
                        p.sweep = c;
                    }
                    430 => {
                        p.sweep_count = a as u32;
                        p.sweep_radius = b;
                        p.mace2 = c;
                    }
                    431 => {
                        p.mace3 = a;
                        p.mace4 = b;
                        p.mace5 = c;
                    }
                    432 => {
                        p.delay = a as u32;
                        p.blast = b;
                        p.blast_limit = c as u32;
                    }
                    433 => {
                        p.recoil = a;
                        p.floor = b;
                        p.heal = c;
                    }
                    434 => {
                        p.enhanced = a;
                        p.heal_cap = b;
                        p.interval = c as u32;
                    }
                    435 => {
                        p.duration = a as u32;
                        p.weaken = b;
                        p.fatigue = c;
                    }
                    436 => {
                        p.vulnerable = a;
                        p.heal_interval = b as u32;
                        p.heal_radius = c;
                    }
                    437 => {
                        p.heal_ratio = a;
                        p.heal_count = b as u32;
                        p.heal_offset = c as u32;
                    }
                    438 => {
                        p.scan_offset = a as u32;
                        p.multiple = b as u32;
                        p.match_bonus = c;
                    }
                    439 => {
                        p.match_time = a as u32;
                        p.match_heal = b;
                        p.health_ratio = c;
                    }
                    440 => {
                        p.health_cap = a;
                        p.damage_ratio = b;
                        p.damage_cap = c;
                    }
                    441 => {
                        p.finale_duration = a as u32;
                        p.extra = b as u32;
                        p.secondary = c;
                    }
                    442 => {
                        p.finale_power = a;
                        p.finale_health = b;
                        p.adapt = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            398..=413 => {
                let p = world.dream(index);
                match op {
                    398 => {
                        p.role = a as u8;
                        p.player = b as u32;
                        p.copy = c != 0.;
                    }
                    399 => {
                        p.initial = a;
                        p.base = b;
                        p.maximum = c as u32;
                    }
                    400 => {
                        p.duration = a as u32;
                        p.sleep = b as u32;
                        p.rest = c as u32;
                    }
                    401 => {
                        p.immunity = a as u32;
                        p.spread = b as u32;
                        p.radius = c;
                    }
                    402 => {
                        p.power = a;
                        p.haste = b;
                        p.slow = c;
                    }
                    403 => {
                        p.fatigue = a;
                        p.amp = b;
                        p.threshold = c;
                    }
                    404 => {
                        p.wake = a;
                        p.self_threshold = b;
                        p.self_wake = c;
                    }
                    405 => {
                        p.executions = a as u32;
                        p.steal = b;
                        p.health_gain = c;
                    }
                    406 => {
                        p.every = a as u32;
                        p.minimum = b as u32;
                        p.nightmare = c;
                    }
                    407 => {
                        p.guard = a;
                        p.counter = b as u32;
                        p.counter_delay = c as u32;
                    }
                    408 => {
                        p.pulse = a as u32;
                        p.range = b;
                        p.friends = c as u32;
                    }
                    409 => {
                        p.enemies = a as u32;
                        p.attack_interval = b as u32;
                        p.attack_ratio = c;
                    }
                    410 => {
                        p.lucid = a != 0.;
                        p.lucid_bonus = b;
                        p.depth = c as u32;
                    }
                    411 => {
                        p.infection_count = a as u32;
                        p.infection_duration = b as u32;
                        p.infection_range = c;
                    }
                    412 => {
                        p.walk_interval = a as u32;
                        p.walk_count = b as u32;
                        p.walk_ratio = c;
                    }
                    413 => {
                        p.absorbed = a as u32;
                        p.stored_damage = b;
                        p.stored_health = c;
                    }
                    _ => unreachable!(),
                }
            }
            385..=396 => {
                let p = world.army(index);
                match op {
                    385 => {
                        p.player = a as u32;
                        p.kind = b as u32;
                        p.ranks = c != 0.;
                    }
                    386 => {
                        p.service = a as u32;
                        p.initial_hp = b;
                        p.copy = c != 0.;
                    }
                    387 => {
                        p.corporal = a as u32;
                        p.sergeant = b as u32;
                        p.staff = c as u32;
                    }
                    388 => {
                        p.first = a;
                        p.second = b;
                        p.third = c;
                    }
                    389 => {
                        p.corporal_bonus = a;
                        p.sergeant_bonus = b;
                        p.staff_bonus = c;
                    }
                    390 => {
                        p.haste = a;
                        p.command_radius = b;
                        p.command_cap = c;
                    }
                    391 => {
                        p.command_step = a as u32;
                        p.next_scan = b as i32;
                        p.medal = c;
                    }
                    392 => {
                        p.rate = a;
                        p.radius = b;
                        p.reduction = c;
                    }
                    393 => {
                        p.splash = a;
                        p.area = b;
                        p.discharge = c as u32;
                    }
                    394 => {
                        p.medal_gain = a;
                        p.refund_bonus = b;
                        p.base_refund = c;
                    }
                    395 => {
                        p.promotion = a as u32;
                        p.required = b as u32;
                        p.veteran = c;
                    }
                    396 => {
                        p.ticket = a != 0.;
                        p.x = b as i32;
                        p.z = c as i32;
                    }
                    _ => unreachable!(),
                }
            }
            367..=384 => {
                let p = world.ocean(index);
                match op {
                    367 => {
                        p.role = a as u8;
                        p.player = b as u32;
                        p.order = c as u32;
                    }
                    368 => {
                        p.x = a as i32;
                        p.y = b as i32;
                        p.z = c as i32;
                    }
                    369 => {
                        p.initial = a;
                        p.health = b;
                        p.final_defense = c != 0.;
                    }
                    370 => {
                        p.cap = a;
                        p.scale = b;
                        p.dry_damage = c;
                    }
                    371 => {
                        p.dry_slow = a;
                        p.dry_loss = b;
                        p.income_scale = c;
                    }
                    372 => {
                        p.empower = a;
                        p.effect = b;
                        p.cost_scale = c;
                    }
                    373 => {
                        p.decay = a;
                        p.stop = b;
                        p.coefficient = c;
                    }
                    374 => {
                        p.attack_cost = a;
                        p.splash = b;
                        p.radius = c;
                    }
                    375 => {
                        p.splash_cost = a;
                        p.income_cost = b;
                        p.ability_cost = c;
                    }
                    376 => {
                        p.buff_damage = a;
                        p.buff_speed = b;
                        p.buff_time = c as u32;
                    }
                    377 => {
                        p.support_radius = a;
                        p.support_interval = b as u32;
                        p.heal = c;
                    }
                    378 => {
                        p.heal_radius = a;
                        p.heal_interval = b as u32;
                        p.reduction = c;
                    }
                    379 => {
                        p.transfer_cap = a;
                        p.transfer_radius = b;
                        p.transfer_time = c as u32;
                    }
                    380 => {
                        p.transfer_cost = a;
                        p.supply_radius = b;
                        p.supply_interval = c as u32;
                    }
                    381 => {
                        p.supply = a;
                        p.opening = b;
                        p.recycle = c != 0.;
                    }
                    382 => {
                        p.boost = a;
                        p.minimum = b;
                        p.threshold = c;
                    }
                    383 => {
                        p.current = a;
                        p.current_radius = b;
                        p.current_count = c as u32;
                    }
                    384 => {
                        p.period = a as u32;
                        p.duration = b as u32;
                        p.copy = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            366 => world.illager_enemy(index, a != 0., b as u32),
            350..=365 => {
                let p = world.illager(index);
                match op {
                    350 => {
                        p.player = a as u32;
                        p.policy = b as u8;
                        p.copy = c != 0.;
                    }
                    351 => {
                        p.x = a as i32;
                        p.y = b as i32;
                        p.z = c as i32;
                    }
                    352 => {
                        p.maximum = a as u32;
                        p.wave = b as u32;
                        p.income = c as u32;
                    }
                    353 => {
                        p.death = a as u32;
                        p.marked = b as u32;
                        p.duration = c as u32;
                    }
                    354 => {
                        p.power = a;
                        p.power_cap = b;
                        p.speed = c;
                    }
                    355 => {
                        p.speed_cap = a;
                        p.reduction = b;
                        p.income_bonus = c;
                    }
                    356 => {
                        p.raid_income = a;
                        p.raid_marked = b;
                        p.mark = c;
                    }
                    357 => {
                        p.mark_time = a as u32;
                        p.force = b;
                        p.raid_time = c as u32;
                    }
                    358 => {
                        p.raid_mark = a;
                        p.raid_force = b;
                        p.low = c;
                    }
                    359 => {
                        p.high = a;
                        p.splash = b;
                        p.radius = c;
                    }
                    360 => {
                        p.raid_splash = a;
                        p.raid_radius = b;
                        p.omen = c != 0.;
                    }
                    361 => {
                        p.omen_time = a as u32;
                        p.omen_bonus = b;
                        p.ambush = c != 0.;
                    }
                    362 => {
                        p.haste = a;
                        p.haste_ticks = b as u32;
                        p.transfer_radius = c;
                    }
                    363 => {
                        p.transfer_count = a as u32;
                        p.transfer_ratio = b;
                        p.threshold = c as u32;
                    }
                    364 => {
                        p.volley = a;
                        p.initial_gauge = b as u32;
                        p.initial_extra = c as u32;
                    }
                    365 => {
                        p.initial_count = a as u32;
                        p.initial_health = b;
                        p.origin = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            326..=349 => {
                let p = world.resonance(index);
                match op {
                    326 => {
                        p.role = a as u8;
                        p.player = b as u32;
                        p.order = c as u32;
                    }
                    327 => {
                        p.x = a as i32;
                        p.y = b as i32;
                        p.z = c as i32;
                    }
                    328 => {
                        p.initial = a;
                        p.base = b;
                        p.previous = c;
                    }
                    329 => {
                        p.range = a;
                        p.limit = b as u32;
                        p.cap = c as u32;
                    }
                    330 => {
                        p.first = a as u32;
                        p.second = b as u32;
                        p.third = c as u32;
                    }
                    331 => {
                        p.focus1 = a;
                        p.focus2 = b;
                        p.focus3 = c;
                    }
                    332 => {
                        p.damage2 = a;
                        p.damage3 = b;
                        p.wave_speed = c;
                    }
                    333 => {
                        p.strike = a;
                        p.strike_every = b as u32;
                        p.wave_every = c as u32;
                    }
                    334 => {
                        p.splash2 = a;
                        p.splash3 = b;
                        p.radius2 = c;
                    }
                    335 => {
                        p.radius3 = a;
                        p.wave_radius = b;
                        p.wave_damage = c;
                    }
                    336 => {
                        p.ice_duration1 = a as u32;
                        p.ice_duration2 = b as u32;
                        p.ice_duration3 = c as u32;
                    }
                    337 => {
                        p.ice1 = a;
                        p.ice2 = b;
                        p.ice3 = c;
                    }
                    338 => {
                        p.fatigue1 = a;
                        p.fatigue2 = b;
                        p.fatigue3 = c;
                    }
                    339 => {
                        p.ice_range = a;
                        p.ice_aura2 = b;
                        p.ice_aura3 = c;
                    }
                    340 => {
                        p.ice_every = a as u32;
                        p.ice_radius = b;
                        p.ice_damage = c;
                    }
                    341 => {
                        p.pulse_slow = a;
                        p.pulse_fatigue = b;
                        p.pulse_ticks = c as u32;
                    }
                    342 => {
                        p.bloom_range = a;
                        p.bloom_aura2 = b;
                        p.bloom_aura3 = c;
                    }
                    343 => {
                        p.reduce1 = a;
                        p.reduce2 = b;
                        p.reduce3 = c;
                    }
                    344 => {
                        p.bloom_every = a as u32;
                        p.bloom_radius = b;
                        p.heal = c;
                    }
                    345 => {
                        p.protect = a;
                        p.protect_ticks = b as u32;
                        p.initial_pulse = c as u32;
                    }
                    346 => {
                        p.friend = a != 0.;
                        p.remote = b != 0.;
                        p.required = c as u32;
                    }
                    347 => {
                        p.remote_range = a;
                        p.health_bonus = b;
                        p.damage_bonus = c;
                    }
                    348 => {
                        p.harmony_every = a as u32;
                        p.harmony_radius = b;
                        p.harmony_ratio = c;
                    }
                    349 => {
                        p.harmony_limit = a as u32;
                        p.period = b as u32;
                        p.maximum = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            304..=325 => {
                let p = world.nether(index);
                match op {
                    304 => {
                        p.role = a as u8;
                        p.low = b;
                        p.critical = c;
                    }
                    305 => {
                        p.damage_cap = a;
                        p.damage_rate = b;
                        p.steal_cap = c;
                    }
                    306 => {
                        p.steal_rate = a;
                        p.decay = b;
                        p.zombie_decay = c;
                    }
                    307 => {
                        p.revive = a;
                        p.steal = b;
                        p.zombie_steal = c;
                    }
                    308 => {
                        p.steal_bonus = a;
                        p.speed = b;
                        p.zombie_speed = c;
                    }
                    309 => {
                        p.haste = a;
                        p.reduction = b;
                        p.income = c;
                    }
                    310 => {
                        p.high = a;
                        p.tank = b;
                        p.tank_steal = c;
                    }
                    311 => {
                        p.slow_decay = a;
                        p.slow_ticks = b as u32;
                        p.kill = c;
                    }
                    312 => {
                        p.kill_ticks = a as u32;
                        p.boost = b;
                        p.boost_ticks = c as u32;
                    }
                    313 => {
                        p.splash = a;
                        p.radius = b;
                        p.zombie_radius = c;
                    }
                    314 => {
                        p.low_radius = a;
                        p.pulse = b;
                        p.pulse_radius = c;
                    }
                    315 => {
                        p.interval = a as u32;
                        p.burst = b;
                        p.burst_radius = c;
                    }
                    316 => {
                        p.extra = a;
                        p.every = b as u32;
                        p.secondary = c;
                    }
                    317 => {
                        p.mark = a;
                        p.zombie_mark = b;
                        p.stacks = c as u32;
                    }
                    318 => {
                        p.critical_mark = a;
                        p.duration = b as u32;
                        p.cleave = c;
                    }
                    319 => {
                        p.cleave_radius = a;
                        p.execute = b;
                        p.execute_bonus = c;
                    }
                    320 => {
                        p.giant = a;
                        p.zombie_execute = b;
                        p.zombie_bonus = c;
                    }
                    321 => {
                        p.kill_steal = a;
                        p.blood = b;
                        p.hot = c;
                    }
                    322 => {
                        p.phase = a as u32;
                        p.phase_radius = b;
                        p.phase_ratio = c;
                    }
                    323 => {
                        p.delay = a as u32;
                        p.totem_hp = b;
                        p.totem_bonus = c;
                    }
                    324 => {
                        p.initial = a;
                        p.mark0 = b as u32;
                        p.mark1 = c as u32;
                    }
                    325 => {
                        p.mark2 = a as u32;
                        p.special = b as u32;
                        p.final_defense = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            270..=284 => {
                let p = world.pet(index);
                match op {
                    270 => {
                        p.player = a as u32;
                        p.role = b as u8;
                        p.radius = c as u32;
                    }
                    271 => {
                        p.grid = [a as i32, b as i32, c as i32];
                    }
                    272 => {
                        p.loyalty = Some([a as i32, b as i32, c as i32]);
                    }
                    273 => {
                        if a == 0. {
                            p.loyalty = None;
                        }
                        p.initial_bond = b;
                        p.partial = c as u32;
                    }
                    274 => {
                        p.grant = a;
                        p.exponent = b;
                        p.cap_scale = c;
                    }
                    275 => {
                        p.walk_base = a;
                        p.per_tile = b;
                        p.flat = c;
                    }
                    276 => {
                        p.passive = a;
                        p.kills = b as u32;
                        p.praise_limit = c;
                    }
                    277 => {
                        p.power = a;
                        p.growth = b;
                        p.lost = c;
                    }
                    278 => {
                        p.cap = a;
                        p.threshold = b;
                        p.reduction = c;
                    }
                    279 => {
                        p.mate_damage = a;
                        p.mate_health = b;
                        p.solo = c;
                    }
                    280 => {
                        p.splash = a;
                        p.targets = b as u32;
                        p.splash_ratio = c;
                    }
                    281 => {
                        p.heal = a;
                        p.early = b != 0.;
                        p.early_patients = c as u32;
                    }
                    282 => {
                        p.family = a != 0.;
                        p.patients = b as u32;
                        p.hits = c as u32;
                    }
                    283 => {
                        p.allies = a as u32;
                        p.assist = b;
                        p.initial_hp = c;
                    }
                    284 => {
                        p.rounds = a as u32;
                        p.count = b as u32;
                        p.divisor = c;
                    }
                    _ => unreachable!(),
                }
            }
            233..=269 => {
                let p = world.gamble(index);
                match op {
                    233 => {
                        p.owner = a as u32;
                        p.role = b as u8;
                        p.form = c as u8;
                    }
                    234 => {
                        p.seed.high = a as i32;
                        p.seed.low = b as i32;
                        p.plan = c as u64;
                    }
                    235 => {
                        p.start.score = a;
                        p.start.bets = b as u32;
                        p.start.insured = c != 0.;
                    }
                    236 => {
                        p.start.deltas[0] = a;
                        p.start.deltas[1] = b;
                        p.start.deltas[2] = c;
                    }
                    237 => {
                        p.start.deltas[3] = a;
                        p.start.charges = b as u32;
                        p.magic = c;
                    }
                    238 => {
                        p.splash = a;
                        p.splash_ratio = b;
                        p.score_cap = c;
                    }
                    239 => {
                        p.rates[0] = a;
                        p.rates[1] = b;
                        p.rates[2] = c;
                    }
                    240 => {
                        p.win = a;
                        p.loss = b;
                        p.compound = c as u32;
                    }
                    241 => {
                        p.insurance_chance = a;
                        p.insurance_fraction = b;
                        p.reverse_chance = c;
                    }
                    242 => {
                        p.failure_factor = a;
                        p.attempts = b as u32;
                        p.max_charges = c as u32;
                    }
                    243 => {
                        p.penalty = a;
                        p.jackpot_ratio = b;
                        p.jackpot_radius = c;
                    }
                    244 => {
                        p.jackpot_limit = a as usize;
                        p.king_threshold = b;
                        p.dark_threshold = c;
                    }
                    245 => {
                        p.odds[0] = a;
                        p.odds[1] = b;
                        p.odds[2] = c;
                    }
                    246 => {
                        p.odds[3] = a;
                        p.odds[4] = b;
                        p.odds[5] = c;
                    }
                    247 => {
                        p.odds[6] = a;
                        p.odds[7] = b;
                        p.odds[8] = c;
                    }
                    248 => {
                        p.odds[9] = a;
                        p.odds[10] = b;
                        p.different = c;
                    }
                    249 => {
                        p.pairs[0] = a;
                        p.pairs[1] = b;
                        p.pairs[2] = c;
                    }
                    250 => {
                        p.pairs[3] = a;
                        p.pairs[4] = b;
                        p.pairs[5] = c;
                    }
                    251 => {
                        p.triples[0] = a;
                        p.triples[1] = b;
                        p.triples[2] = c;
                    }
                    252 => {
                        p.triples[3] = a;
                        p.triples[4] = b;
                        p.triples[5] = c;
                    }
                    253 => {
                        p.king.hp = a;
                        p.king.damage = b;
                        p.king.magic = c;
                    }
                    254 => {
                        p.king.range = a;
                        p.king.interval = b as u32;
                        p.king.splash = c;
                    }
                    255 => {
                        p.dark.hp = a;
                        p.dark.damage = b;
                        p.dark.magic = c;
                    }
                    256 => {
                        p.dark.range = a;
                        p.dark.interval = b as u32;
                        p.dark.splash = c;
                    }
                    257 => {
                        p.bonus_health = a;
                        p.bonus_damage = b;
                        p.bonus_range = c;
                    }
                    258 => {
                        p.base_magic_bonus = a;
                        p.added_damage = b;
                        p.initial_hp = c;
                    }
                    259 => {
                        p.support.minimum = a as u32;
                        p.support.twice = b != 0.;
                        p.support.opposite = c;
                    }
                    260 => {
                        p.support.power = a;
                        p.support.positive[0] = b;
                        p.support.positive[1] = c;
                    }
                    261 => {
                        p.support.positive[2] = a;
                        p.support.positive[3] = b;
                        p.support.negative[0] = c;
                    }
                    262 => {
                        p.support.negative[1] = a;
                        p.support.negative[2] = b;
                        p.support.negative[3] = c;
                    }
                    263 => {
                        p.support.slot_damage = a;
                        p.support.slot_health = b;
                        p.support.slot_regen = c;
                    }
                    264 => {
                        p.support.diamond = a as u32;
                        p.support.links = b as usize;
                        p.support.active = c != 0.;
                    }
                    265 => {
                        p.poker.wager = a as u32;
                        p.poker.divisor = b;
                        p.poker.min_bonus = c;
                    }
                    266 => {
                        p.poker.max_bonus = a;
                        p.poker.special_threshold = b;
                        p.poker.death_radius = c;
                    }
                    267 => {
                        p.poker.death_ratio = a;
                        p.poker.upgraded_ratio = b;
                        p.poker.debuff = c;
                    }
                    268 => {
                        p.poker.debuff_ticks = a as u32;
                        p.poker.saved_mask = b as u32;
                        p.poker.saved_health = c;
                    }
                    269 => {
                        p.poker.saved_bet = a != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            217..=228 => {
                let p = world.city_tower(index);
                match op {
                    217 => {
                        p.owner = a as u32;
                        p.role = b as u8;
                        p.damage = c;
                    }
                    218 => {
                        p.cooldown = a as u32;
                        p.radius = b;
                        p.reduction = c;
                    }
                    219 => {
                        p.mark = a;
                        p.mark_ticks = b as u32;
                        p.health_ratio = c;
                    }
                    220 => {
                        p.slow = a;
                        p.slow_ticks = b as u32;
                        p.secondary = c;
                    }
                    221 => {
                        p.targets = a as usize;
                        p.extra = b as usize;
                        p.resonance_cap = c;
                    }
                    222 => {
                        p.full = a as u32;
                        p.max = b as u32;
                        p.growth_cap = c as u32;
                    }
                    223 => {
                        p.cap = a;
                        p.income = b;
                        p.detected = c != 0.;
                    }
                    224 => {
                        p.share_radius = a;
                        p.share_limit = b as usize;
                        p.unlimited = c != 0.;
                    }
                    225 => {
                        p.sonic = a != 0.;
                        p.pulse_centers = b as usize;
                        p.pulse_limit = c as usize;
                    }
                    226 => {
                        p.pulse_radius = a;
                        p.pulse_ratio = b;
                        p.pulse_cooldown = c as u32;
                    }
                    227 => {
                        p.retaliation = a as u32;
                        p.order = b as u32;
                        p.starting_cooldown = c as u32;
                    }
                    228 => {
                        p.active = a != 0.;
                        p.start_pulse = b as u32;
                        p.prior_growth = c as u32;
                    }
                    _ => unreachable!(),
                }
            }
            229..=231 => {
                let owner = world.city_tower(index).owner;
                let cells = world.city_board(owner);
                if op == 229 {
                    cells.allow((a as i32, c as i32), b as i32);
                } else {
                    cells.seed((a as i32, c as i32), b as i32, op == 231);
                }
            }
            232 => world.city_enemy(index, a != 0., b as u32, c != 0.),
            193..=216 => {
                let p = world.warlock(index);
                match op {
                    193 => {
                        p.owner = a as u32;
                        p.path = b as u8;
                        p.core = c != 0.;
                    }
                    194 => {
                        p.excluded = a != 0.;
                        p.partner = b != 0.;
                        p.g2 = c != 0.;
                    }
                    195 => {
                        p.grid.x = a;
                        p.grid.y = b;
                        p.grid.z = c;
                    }
                    196 => {
                        p.priority = a;
                        p.center_y = b;
                        p.sacrifice_damage = c;
                    }
                    197 => {
                        p.radius = a;
                        p.trigger = b;
                        p.completion = c;
                    }
                    198 => {
                        p.hp_keep = a;
                        p.damage_keep = b;
                        p.round_stat = c;
                    }
                    199 => {
                        p.hp_threshold = a;
                        p.hp_scale = b;
                        p.damage_threshold = c;
                    }
                    200 => {
                        p.damage_scale = a;
                        p.speed_step = b;
                        p.speed_cap = c as u32;
                    }
                    201 => {
                        p.minimum = a as u32;
                        p.pet_health = b;
                        p.pet_health_cap = c;
                    }
                    202 => {
                        p.pet_damage = a;
                        p.pet_damage_cap = b;
                        p.splash_ratio = c;
                    }
                    203 => {
                        p.life.step = a as u32;
                        p.life.bonus = b;
                        p.life.cap = c;
                    }
                    204 => {
                        p.splash.step = a as u32;
                        p.splash.bonus = b;
                        p.splash.cap = c;
                    }
                    205 => {
                        p.defense.step = a as u32;
                        p.defense.bonus = b;
                        p.defense.cap = c;
                    }
                    206 => {
                        p.required = a as u32;
                        p.awaken_threshold = b;
                        p.awaken_heal = c;
                    }
                    207 => {
                        p.awaken_damage = a;
                        p.movement = b;
                        p.regen = c;
                    }
                    208 => {
                        p.regen_interval = a as u32;
                        p.death_radius = b;
                        p.death_ticks = c as u32;
                    }
                    209 => {
                        p.debuff = a;
                        p.testament = b;
                        p.growth = c;
                    }
                    210 => {
                        p.explosion_radius = a;
                        p.explosion_limit = b as usize;
                        p.explosion_ratio = c;
                    }
                    211 => {
                        p.g2_damage = a;
                        p.total = b as u32;
                        p.permanent_health = c;
                    }
                    212 => {
                        p.permanent_damage = a;
                        p.kills = b as u32;
                        p.unlocked = c != 0.;
                    }
                    213 => {
                        p.initial_hp = a;
                        p.trait_factor = b;
                        p.augment_factor = c;
                    }
                    214 => {
                        p.relative_box = a != 0.;
                        p.sacrifice_interval = b as u32;
                        p.source_max = c;
                    }
                    215 => {
                        p.box_min.x = a;
                        p.box_min.y = b;
                        p.box_min.z = c;
                    }
                    216 => {
                        p.box_max.x = a;
                        p.box_max.y = b;
                        p.box_max.z = c;
                    }
                    _ => unreachable!(),
                }
            }
            169..=192 => {
                let p = world.end_tower(index);
                match op {
                    169 => {
                        p.owner = a as u32;
                        p.kind = b as u8;
                        p.tier = c as u32;
                    }
                    170 => {
                        p.temporary = a != 0.;
                        p.frozen = b != 0.;
                        p.reduction = c;
                    }
                    171 => {
                        p.duration = a as u32;
                        p.complete_heal = b;
                        p.pulse = c;
                    }
                    172 => {
                        p.hp_round = a;
                        p.hp_keep = b;
                        p.damage_round = c;
                    }
                    173 => {
                        p.damage_keep = a;
                        p.hp_threshold = b;
                        p.hp_scale = c;
                    }
                    174 => {
                        p.damage_threshold = a;
                        p.damage_scale = b;
                        p.evolve = c;
                    }
                    175 => {
                        p.dragon_damage = a;
                        p.dragon_range = b;
                        p.splash_ratio = c;
                    }
                    176 => {
                        p.steal.step = a as u32;
                        p.steal.bonus = b;
                        p.steal.cap = c;
                    }
                    177 => {
                        p.armor.step = a as u32;
                        p.armor.bonus = b;
                        p.armor.cap = c;
                    }
                    178 => {
                        p.regen.step = a as u32;
                        p.regen.bonus = b;
                        p.regen.cap = c;
                    }
                    179 => {
                        p.reach.step = a as u32;
                        p.reach.bonus = b;
                        p.reach.cap = c;
                    }
                    180 => {
                        p.speed_step = a as u32;
                        p.speed_ticks = b as u32;
                        p.speed_cap = c as u32;
                    }
                    181 => {
                        p.speed_min = a as u32;
                        p.round_step = b as u32;
                        p.round_ticks = c as u32;
                    }
                    182 => {
                        p.splash[0] = a as u32;
                        p.splash[1] = b as u32;
                        p.splash[2] = c as u32;
                    }
                    183 => {
                        p.splash[3] = a as u32;
                        p.splash[4] = b as u32;
                        p.radius_step = c;
                    }
                    184 => {
                        p.radius_cap = a;
                        p.mine_radius = b;
                        p.mine_ratio = c;
                    }
                    185 => {
                        p.mine_limit = a as usize;
                        p.per_charge = b as u32;
                        p.growth = c;
                    }
                    186 => {
                        p.period = a as u32;
                        p.shots = b as u32;
                        p.gap = c as u32;
                    }
                    187 => {
                        p.length = a;
                        p.width = b;
                        p.breath_ratio = c;
                    }
                    188 => {
                        p.targets = a as usize;
                        p.shulkers = b as u32;
                        p.crystals = c as u32;
                    }
                    189 => {
                        p.completed = a as u32;
                        p.permanent_health = b;
                        p.permanent_damage = c;
                    }
                    190 => {
                        p.round_health = a;
                        p.round_damage = b;
                        p.stored_damage = c;
                    }
                    191 => {
                        p.box_x = a;
                        p.box_y = b;
                        p.box_z = c;
                    }
                    192 => {
                        p.order = a as u32;
                        p.source_max = b;
                        p.initial_dragon = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            159..=168 => {
                let p = world.insect(index);
                match op {
                    159 => {
                        p.owner = a as u32;
                        p.tier = b as u32;
                        p.advanced = c != 0.;
                    }
                    160 => {
                        p.contact = a;
                        p.radius = b;
                        p.ratio = c;
                    }
                    161 => {
                        p.base_ticks = a as u32;
                        p.increment = b as u32;
                        p.link = c;
                    }
                    162 => {
                        p.fresh_hp = a;
                        p.fresh_taken = b;
                        p.loss = c;
                    }
                    163 => {
                        p.penalty = a;
                        p.initial = b;
                        p.molt = c;
                    }
                    164 => {
                        p.reduction = a;
                        p.evolution_hp = b;
                        p.evolution_taken = c;
                    }
                    165 => {
                        p.shell = a != 0.;
                        p.colony = b != 0.;
                        p.hatch_count = c as u32;
                    }
                    166 => {
                        p.hatch_discount = a;
                        p.hatch_radius = b;
                        p.hatch_limit = c as usize;
                    }
                    167 => {
                        p.hatch_ticks = a as u32;
                        p.brood = b as usize;
                        p.capacity = c as usize;
                    }
                    168 => {
                        p.scale = a;
                        p.larva = b != 0.;
                        p.reserve = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            152..=158 => {
                let p = world.adv_undead(index);
                match op {
                    152 => {
                        p.owner = a as u32;
                        p.kind = b as u8;
                        p.temporary = c != 0.;
                    }
                    153 => {
                        p.radius = a;
                        p.ratio = b;
                        p.flat = c;
                    }
                    154 => {
                        p.caps[0] = a;
                        p.caps[1] = b;
                        p.caps[2] = c;
                    }
                    155 => {
                        p.caps[3] = a;
                        p.previous[0] = b;
                        p.previous[1] = c;
                    }
                    156 => {
                        p.previous[2] = a;
                        p.previous[3] = b;
                        p.splash_radius = c;
                    }
                    157 => {
                        p.splash_ratio = a;
                        p.splash_targets = b as usize;
                        p.received = c != 0.;
                    }
                    158 => {
                        p.base_health = a;
                        p.base_damage = b;
                        p.given = c != 0.;
                    }
                    _ => unreachable!(),
                }
            }
            _ => unreachable!(),
        }
    }
}

// Casts and tower profiles are atomic. Reject partial groups before any mutation.
fn valid_commands(mut commands: &[Control], total: usize) -> bool {
    let mut floor_slot = None;
    let mut floor_count = 0;
    while let Some(first) = commands.first() {
        match first.op {
            217 | 589 => floor_slot = Some((first.slot, first.op)),
            229..=231 | 620 => {
                floor_count += 1;
                if floor_slot != Some((first.slot, if first.op == 620 { 589 } else { 217 }))
                    || floor_count > 65536
                {
                    return false;
                }
            }
            _ => floor_slot = None,
        }
        let n = match first.op {
            60 => 6,
            81 => 22,
            105 => 15,
            121 => 19,
            141 => 11,
            152 => 7,
            233 => match first.b as u32 {
                0 => 26,
                1 | 2 => 12,
                3 => 11,
                _ => return false,
            },
            234..=269 => return false,
            270 => 15,
            271..=284 => return false,
            285 => 11,
            589 => 31,
            590..=619 => return false,
            561 => 26,
            562..=586 => return false,
            543 => 14,
            544..=556 => return false,
            518 => 22,
            519..=539 => return false,
            490 => 24,
            491..=513 => return false,
            474 => 15,
            475..=488 => return false,
            446 => 27,
            447..=472 => return false,
            415 => 28,
            416..=442 => return false,
            398 => 16,
            399..=413 => return false,
            385 => 12,
            386..=396 => return false,
            367 => 18,
            368..=384 => return false,
            350 => 16,
            351..=365 => return false,
            326 => 24,
            327..=349 => return false,
            304 => 22,
            305..=325 => return false,
            300 => 4,
            301..=303 => return false,
            296 => 3,
            286..=295 | 297..=298 => return false,
            217 => 12,
            218..=228 => return false,
            193 => 24,
            194..=216 => return false,
            169 => 24,
            170..=192 => return false,
            159 => 10,
            160..=168 => return false,
            61..=65 | 82..=102 | 106..=119 | 122..=139 | 142..=151 | 153..=158 => return false,
            _ => 1,
        };
        if commands.len() < n
            || !commands[..n].iter().enumerate().all(|(offset, cmd)| {
                let extra = if first.op == 233 && offset >= 6 {
                    match first.b as u32 {
                        1 | 2 => 20,
                        3 => 26,
                        _ => 0,
                    }
                } else {
                    0
                };
                if first.op == 285
                    && first.a == f64::from(crate::neutral::FACTORY)
                    && offset == 8
                    && (!(0.0..=f64::from(u32::MAX)).contains(&cmd.a) || cmd.a.fract() != 0.)
                {
                    return false;
                }
                cmd.slot == first.slot
                    && cmd.op == first.op + offset as u32 + extra
                    && cmd.valid(total)
            })
        {
            return false;
        }
        commands = &commands[n..];
    }
    true
}

fn apply_commands(world: &mut Battle, mut commands: &[Control]) {
    while let Some(cmd) = commands.first() {
        if !(60..=65).contains(&cmd.op) {
            cmd.apply(world);
            commands = &commands[1..];
            continue;
        }
        let i = cmd.slot as usize;
        let mut fields = [0.0; 9];
        for (chunk, row) in fields.chunks_mut(3).zip(&commands[1..4]) {
            chunk.copy_from_slice(&[row.a, row.b, row.c]);
        }
        let point = &commands[4];
        let ray = &commands[5];
        let spell =
            Spell::decode(cmd.a as u32, cmd.b as u32, fields).expect("validated skill fields");
        world.lord(i, None);
        world.cast(
            i,
            Cast {
                spell,
                multiplier: cmd.c,
                aim: Aim {
                    look: demon::direction(ray.a, ray.b),
                    point: Position {
                        x: point.a,
                        y: point.b,
                        z: point.c,
                    },
                    open: ray.c,
                },
            },
        );
        commands = &commands[6..];
    }
}

#[repr(C)]
#[derive(Default)]
pub(crate) struct State {
    target: i64,
    health: f64,
    x: f64,
    y: f64,
    z: f64,
    stacks: u64,
    damage: f64,
    kills: u64,
    reward: u64,
    cooldown: u64,
    windup: u64,
    revival: u64,
    physical_shield: f64,
    magic_shield: f64,
    waypoint: u64,
    generation: f64,
    consumption: f64,
    stun: u64,
    stored: u64,
    pulses: u64,
    skin: f64,
    slow: f64,
    pressure: u64,
    field: f64,
    speed: f64,
    support_ticks: u64,
    barrier: f64,
    spell_ticks: u64,
    casts: u64,
    impulse: Position,
    mana: u64,
    mage_casts: u64,
    mage_used: u64,
    round_mana: u64,
    chill: f64,
    refrigerated: u64,
    frost_timer: u64,
    frost_activations: u64,
    frost_ready: u64,
    frost_active: u64,
    frost_armor: f64,
    frost_weakness: f64,
    frost_fatigue: f64,
    queen_scale: f64,
    queen_visual: f64,
    queen_points: f64,
    effective_max_health: f64,
    queen_slow: f64,
    queen_charge: f64,
    queen_threshold: f64,
    queen_executions: u64,
    queen_recovery: u64,
    runner_active: u64,
    runner_x: f64,
    runner_y: f64,
    runner_z: f64,
    village_attacks: u64,
    village_thorns: u64,
    village_assist: u64,
    village_gain: f64,
    village_armor: f64,
    village_smith: f64,
    village_inherited: u64,
    village_extra: u64,
    village_actions: u64,
    village_graduate: u64,
    village_xp: f64,
    village_next_xp: f64,
    pack_stacks: u64,
    pack_power: u64,
    pack_last: u64,
    pack_leader: u64,
    pack_remaining: u64,
    fox_bonus: f64,
    legacy_attack: f64,
    legacy_hp: f64,
    legacy_horse: f64,
    legacy_drowned: f64,
    legacy_received: u64,
    legacy_given: u64,
    legacy_progress: f64,
    active_range: f64,
    active_period: u64,
    active_reduction: f64,
    insect_deaths: u64,
    insect_revivals: u64,
    insect_shell: u64,
    insect_spawned: u64,
    insect_larva: u64,
    insect_explosions: u64,
    end_shulkers: u64,
    end_crystals: u64,
    end_completed: u64,
    end_permanent_health: f64,
    end_round_health: f64,
    end_permanent_damage: f64,
    end_round_damage: f64,
    end_progress: f64,
    end_dragon: u64,
    end_attack: f64,
    end_range: f64,
    end_interval: u64,
    end_splash: f64,
    end_mines: u64,
    end_charged: u64,
    end_breaths: u64,
    end_reduction: f64,
    end_steal: f64,
    end_regen: f64,
    warlock_total: u64,
    warlock_round: u64,
    warlock_permanent_health: f64,
    warlock_permanent_damage: f64,
    warlock_round_health: f64,
    warlock_round_damage: f64,
    warlock_reduction: f64,
    warlock_interval: u64,
    warlock_attack: f64,
    warlock_splash: f64,
    warlock_steal: f64,
    warlock_awakened: u64,
    warlock_kills: u64,
    warlock_unlocked: u64,
    warlock_pets: u64,
    warlock_regen_ticks: u64,
    city_casts: u64,
    city_cooldown: u64,
    city_retaliation: u64,
    city_pulses: u64,
    city_pulse_ticks: u64,
    city_territory: u64,
    city_growth: u64,
    city_resonance: f64,
    city_active: u64,
    city_mark: f64,
    city_hits: u64,
    city_sites: u64,
    gamble_score: f64,
    gamble_bets: u64,
    gamble_insured: u64,
    gamble_health_delta: f64,
    gamble_damage_delta: f64,
    gamble_range_delta: f64,
    gamble_magic_delta: f64,
    gamble_charges: u64,
    gamble_hp: f64,
    gamble_range: f64,
    gamble_physical: f64,
    gamble_magic: f64,
    gamble_regen: f64,
    gamble_form: u64,
    gamble_links: u64,
    gamble_face: u64,
    gamble_reels: u64,
    gamble_diamonds: u64,
    gamble_hand: u64,
    gamble_debuffs: u64,
    gamble_discharged: u64,
    gamble_armor: f64,
    gamble_slow: f64,
    gamble_weaken: f64,
    pet_bond: f64,
    pet_partial: u64,
    pet_praise: f64,
    pet_adult: u64,
    pet_owner: i64,
    pet_active: u64,
    pet_neighbors: u64,
    pet_size: u64,
    pet_family: u64,
    pet_solo: u64,
    pet_multiplier: f64,
    pet_leader_hits: u64,
    pet_assists: u64,
    neutral_tier: u64,
    neutral_hatched: u64,
    neutral_successes: u64,
    neutral_charges: u64,
    neutral_idle: u64,
    neutral_discharged: u64,
    neutral_shells: u64,
    neutral_fired: u64,
    neutral_special: f64,
    neutral_explosions: u64,
    neutral_attempts: u64,
    neutral_healed: u64,
    neutral_absorbed: f64,
    neutral_linked: u64,
    neutral_generated: u64,
    neutral_triggered: u64,
    neutral_first: u64,
    neutral_second: u64,
    neutral_first_ready: u64,
    neutral_second_ready: u64,
    neutral_cooldown: u64,
    nether_zombie: u64,
    nether_attacks: u64,
    nether_reduced: u64,
    nether_pulse: u64,
    nether_marks: u64,
    nether_critical: u64,
    nether_loss: f64,
    nether_charges: u64,
    nether_phase: u64,
    nether_used: u64,
    nether_revived: u64,
    nether_kill: u64,
    nether_boost: u64,
    nether_damage: f64,
    nether_speed: f64,
    nether_reduction: f64,
    resonance_links: u64,
    resonance_level: u64,
    resonance_friend: i64,
    resonance_aura_speed: f64,
    resonance_aura_damage: f64,
    resonance_pulse: u64,
    resonance_harmony: u64,
    resonance_cycle: u64,
    resonance_protect: f64,
    resonance_fatigue: f64,
    resonance_period: u64,
    resonance_cycles: u64,
    resonance_bursts: u64,
    illager_active: u64,
    illager_count: u64,
    illager_gauge: u64,
    illager_extra: u64,
    illager_pending: u64,
    illager_volleys: u64,
    illager_shots: u64,
    illager_used: u64,
    illager_attack: f64,
    illager_speed: f64,
    illager_defense: f64,
    illager_bonus: f64,
    illager_force: f64,
    illager_mark_left: u64,
    illager_omen: f64,
    illager_omen_left: u64,
    illager_transfers: u64,
    illager_mark_owner: u64,
    illager_period: u64,
    ocean_water: f64,
    ocean_action: u64,
    ocean_dry: u64,
    ocean_transfer: u64,
    ocean_spent: f64,
    ocean_charges: u64,
    ocean_tide: u64,
    ocean_power: f64,
    ocean_speed: f64,
    ocean_supplies: u64,
    ocean_bursts: u64,
    ocean_casts: u64,
    ocean_moves: u64,
    army_service: u64,
    army_rank: u64,
    army_gain: u64,
    army_after: u64,
    army_retire: u64,
    army_kills: u64,
    army_promoted: u64,
    army_veteran: u64,
    army_shots: u64,
    army_power: f64,
    army_speed: f64,
    army_medal: f64,
    army_refund: f64,
    army_ticket: u64,
    dream_stacks: u64,
    dream_left: u64,
    dream_sleep: u64,
    dream_immunity: u64,
    dream_times: u64,
    dream_lost: f64,
    dream_depth: u64,
    dream_progress: u64,
    dream_power: f64,
    dream_haste: f64,
    dream_slow: f64,
    dream_fatigue: f64,
    dream_action: u64,
    dream_attacks: u64,
    dream_self_damage: f64,
    dream_absorbed: u64,
    dream_stored_damage: f64,
    dream_stored_health: f64,
    dream_wakes: u64,
    dream_executions: u64,
    dream_spreads: u64,
    dream_walks: u64,
    dream_pulses: u64,
    fox_score: u64,
    fox_earned: u64,
    fox_credited: u64,
    adversary_bonus: f64,
    fox_absorbed_hp: f64,
    fox_absorbed_power: f64,
    fox_healed: f64,
    fox_buff: f64,
    fox_finale: u64,
    fox_golden: u64,
    fox_echo: u64,
    fox_spyglass: u64,
    fox_shield: u64,
    fox_channel: u64,
    fox_streak: u64,
    fox_received: f64,
    fox_pending: u64,
    fox_strikes: u64,
    fox_blasts: u64,
    fox_weakness: f64,
    fox_fatigue: f64,
    fox_taken: f64,
    fox_restores: u64,
    fox_explosions: u64,
    developer_ticks: u64,
    developer_stall: u64,
    developer_offline: u64,
    developer_misses: u64,
    developer_cache: u64,
    developer_quiet: u64,
    developer_overkill: u64,
    developer_action: u64,
    developer_pulses: u64,
    developer_candidates: u64,
    developer_exception: u64,
    developer_collected: u64,
    developer_zombie: u64,
    developer_latched: u64,
    developer_locks: u64,
    developer_attack_count: u64,
    developer_defense_count: u64,
    developer_attack: f64,
    developer_health: f64,
    developer_range: f64,
    developer_priority: f64,
    developer_interval: u64,
    developer_attempts: u64,
    legion_role: u64,
    legion_active: u64,
    legion_original: u64,
    legion_copies: u64,
    legion_generation: u64,
    legion_materials: u64,
    legion_total: u64,
    legion_additional: u64,
    legion_saved: u64,
    legion_empowered: u64,
    legion_attacks: u64,
    legion_stacks: u64,
    legion_regen: u64,
    legion_cooldown: u64,
    legion_bonus: f64,
    legion_guard: f64,
    legion_scale: f64,
    legion_base: f64,
    legion_amount: f64,
    legion_interval: u64,
    legion_expiry: u64,
    legion_spawned: u64,
    legion_queue: u64,
    pirate_opening: f64,
    pirate_opening_left: u64,
    pirate_first: u64,
    pirate_power: f64,
    pirate_interval: u64,
    pirate_range: f64,
    pirate_guard: f64,
    pirate_haste: f64,
    pirate_fleet: u64,
    pirate_shells: u64,
    pirate_fired: u64,
    pirate_shots: u64,
    pirate_cannon: f64,
    pirate_stock: u64,
    pirate_earned: f64,
    pirate_diamonds: f64,
    pirate_gems: f64,
    pirate_blast_hits: u64,
    pirate_slow: f64,
    pirate_matured: u64,
    pirate_free: u64,
    pirate_opened: u64,
    pirate_progress: u64,
    pirate_bounty: f64,
    agency_power: f64,
    agency_range: f64,
    agency_interval: u64,
    agency_survivors: u64,
    agency_linked: u64,
    agency_haste: f64,
    agency_opening: u64,
    agency_guard: f64,
    agency_loop_used: u64,
    agency_roots: u64,
    agency_rooted: u64,
    agency_movement: f64,
    agency_fatigue: f64,
    agency_save_hp: f64,
    agency_carry_hp: f64,
    agency_carry_count: u64,
    agency_can_deploy: u64,
    agency_priority: f64,
    agency_last_damage: f64,
    agency_hits: u64,
    agency_slow: f64,
    agency_bonus: f64,
    agency_active: u64,
    agency_ticks: u64,
    engineer_active: u64,
    engineer_cooldown: u64,
    engineer_fuse: u64,
    engineer_armed: u64,
    engineer_used: u64,
    engineer_delay: u64,
    engineer_queue: u64,
    engineer_plate: u64,
    engineer_distance: u64,
    engineer_powered: u64,
    engineer_presses: u64,
    engineer_total: u64,
    engineer_chosen: u64,
    engineer_shot: u64,
    engineer_bursts: u64,
    engineer_blast: u64,
    engineer_pushed: u64,
    engineer_forced: u64,
    engineer_slow: f64,
    engineer_immunity: u64,
    engineer_guard: f64,
    engineer_pressed: u64,
    engineer_actions: u64,
    engineer_hits: u64,
    hero_attacks: u64,
    hero_augment: u64,
    hero_pulses: u64,
    hero_cooldown: u64,
    hero_power: f64,
    hero_interval: u64,
    hero_speed: f64,
    hero_bonus: f64,
    hero_guard: f64,
    hero_focus: f64,
    hero_healed: f64,
    hero_heals: u64,
    hero_shots: u64,
    hero_secondary: u64,
    hero_party: u64,
    hero_slashes: u64,
    hero_previous: u64,
    hero_defended: f64,
    hero_slow: f64,
    hero_fatigue: f64,
    hero_mark: f64,
    hero_damage: f64,
    hero_deaths: u64,
    hero_hits: u64,
    plant_attacks: u64,
    plant_hits: u64,
    plant_secondary: u64,
    plant_damage: f64,
    plant_critical: u64,
    plant_cooldown: u64,
    plant_explosions: u64,
    plant_fuse: u64,
    plant_first: f64,
    plant_dashing: u64,
    plant_dash_hits: u64,
    plant_dx: f64,
    plant_dz: f64,
    plant_knock_x: f64,
    plant_knock_z: f64,
    plant_healed: f64,
    plant_field: f64,
    plant_controlled: u64,
    plant_drain_casts: u64,
    plant_rooted: u64,
    plant_speed: f64,
    plant_weak: f64,
    plant_reduction: f64,
    plant_range_loss: f64,
    plant_regen: f64,
    plant_bloom: f64,
    plant_growth: f64,
    plant_hp_share: f64,
    plant_damage_share: f64,
    plant_power: f64,
    plant_reach: f64,
    plant_period: u64,
}
const _: () = assert!(size_of::<State>() == 3944);

#[unsafe(no_mangle)]
pub extern "C" fn semion_match_new() -> i64 {
    catch_unwind(|| {
        WORLDS.with_borrow_mut(|worlds| {
            let id = NEXT_ID.fetch_add(1, Ordering::Relaxed);
            worlds.insert(id, Battle::default());
            id
        })
    })
    .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "C" fn semion_match_close(id: i64) -> i32 {
    catch_unwind(|| {
        WORLDS.with_borrow_mut(|worlds| if worlds.remove(&id).is_some() { 0 } else { -1 })
    })
    .unwrap_or(-2)
}

/// # Safety
/// Commands and state point to disjoint arrays of the specified lengths.
/// The caller owns both for the duration of the call. No pointers are retained.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn semion_match_step(
    id: i64,
    tick: i64,
    commands: *const Spawn,
    count: i32,
    states: *mut State,
    capacity: i32,
    controls: *const Control,
    control_count: i32,
) -> i32 {
    if !(0..=65536).contains(&count)
        || !(1..=65536).contains(&capacity)
        || count > capacity
        || !(0..=32 * capacity + 65536).contains(&control_count)
        || (control_count > 0 && (controls.is_null() || !controls.is_aligned()))
        || commands.is_null()
        || !commands.is_aligned()
        || states.is_null()
        || !states.is_aligned()
    {
        return -1;
    }
    catch_unwind(|| {
        WORLDS.with_borrow_mut(|worlds| {
            let Some(world) = worlds.get_mut(&id) else {
                return -3;
            };
            let start = world.len();
            let total = start + count as usize;
            if total > capacity as usize || tick < 1 || tick as u64 != world.tick + 1 {
                return -4;
            }
            let updates = if control_count > 0 {
                unsafe { std::slice::from_raw_parts(controls, control_count as usize) }
            } else {
                &[]
            };
            if !valid_commands(updates, total) {
                return -6;
            }
            // Validate the entire spawn list before mutating live state.
            let spawns = unsafe { std::slice::from_raw_parts(commands, count as usize) };
            let Some(pending) = spawns
                .iter()
                .enumerate()
                .map(|(i, s)| s.decode(start + i))
                .collect::<Option<Vec<_>>>()
            else {
                return -5;
            };
            for (unit, spawn) in pending.into_iter().zip(spawns) {
                let index = world.spawn(unit);
                world.shield(index, spawn.values[21], spawn.values[22]);
            }
            apply_commands(world, updates);
            world.step();
            if world.legion_overflow() {
                return -7;
            }
            let out = unsafe { std::slice::from_raw_parts_mut(states, total) };
            for (i, state) in out.iter_mut().enumerate() {
                let p = world.position(i);
                let runner = world.queen_runner(i);
                let giant = runner.unwrap_or_default();
                let pack = world.pack_stats(i);
                let legacy = world.legacy(i);
                let dragon = world.end_state(i).unwrap_or_default();
                let warlock = world.warlock_state(i).unwrap_or_default();
                let city = world.city_state(i);
                let gamble = world.gamble_state(i);
                let pet = world.pet_state(i);
                let neutral = world.neutral_state(i);
                let nether = world.nether_state(i);
                let resonance = world.resonance_state(i);
                let plant = world.plant_state(i);
                let hero = world.hero_state(i);
                let engineer = world.engineer_state(i);
                let agency = world.agency_state(i);
                let pirate = world.pirate_state(i);
                let legion = world.legion_state(i);
                let developer = world.developer_state(i);
                let fox = world.fox_state(i);
                let dream = world.dream_state(i);
                let army = world.army_state(i);
                let ocean = world.ocean_state(i);
                let illager = world.illager_state(i);
                let bug = world.insect_state(i).unwrap_or_default();
                *state = State {
                    target: world.target_id(i).map_or(-1, |v| v as i64),
                    health: world.hp(i),
                    x: p.x,
                    y: p.y,
                    z: p.z,
                    stacks: world.stacks(i) as u64,
                    cooldown: world.cooldown(i) as u64,
                    windup: world.pending_ticks(i),
                    revival: world.revival_ticks(i),
                    physical_shield: world.shields(i)[0],
                    magic_shield: world.shields(i)[1],
                    waypoint: world.waypoint(i) as u64,
                    generation: world.power(i).unwrap_or_default().generation,
                    consumption: world.power(i).unwrap_or_default().consumption,
                    stun: u64::from(world.stun_ticks(i)),
                    stored: world.stored(i) as u64,
                    pulses: world.pulses(i),
                    skin: world.skin(i),
                    slow: world.slow(i),
                    pressure: world.water_stacks(i),
                    field: world.field(i),
                    speed: world.support_speed(i),
                    support_ticks: u64::from(world.support_delay(i)),
                    barrier: world.barrier(i),
                    spell_ticks: world.spell_ticks(i),
                    casts: world.spell_count(i),
                    mana: world.mana(i) as u64,
                    mage_casts: u64::from(world.mage_casts(i)),
                    mage_used: u64::from(world.mage_used(i)),
                    round_mana: world.round_mana(i) as u64,
                    chill: world.chill(i),
                    refrigerated: world.refrigerated(i) as u64,
                    frost_timer: world.frost_timer(i) as u64,
                    frost_activations: world.frost_activations(i) as u64,
                    frost_ready: world.frost_ready(i) as u64,
                    frost_active: world.frost_active(i) as u64,
                    frost_armor: world.frost_armor(i),
                    frost_weakness: world.frost_weakness(i),
                    frost_fatigue: world.frost_fatigue(i),
                    queen_scale: world.queen_scale(i),
                    queen_visual: world.queen_visual(i),
                    queen_points: world.queen_points(i),
                    effective_max_health: world.effective_max_health(i),
                    queen_slow: world.queen_slow(i),
                    queen_charge: world.queen_charge(i),
                    queen_threshold: world.queen_threshold(i),
                    queen_executions: world.queen_executions(i) as u64,
                    queen_recovery: world.queen_recovery(i) as u64,
                    runner_active: u64::from(runner.is_some()),
                    runner_x: giant.x,
                    runner_y: giant.y,
                    runner_z: giant.z,
                    village_attacks: world.village_attacks(i) as u64,
                    village_thorns: world.village_thorns(i) as u64,
                    village_assist: world.village_assist(i) as u64,
                    village_gain: world.village_gain(i),
                    village_armor: world.village_defense(i),
                    village_smith: world.village_power(i),
                    village_inherited: world.village_inherited(i) as u64,
                    village_extra: world.village_extra(i) as u64,
                    village_actions: world.village_actions(i) as u64,
                    village_graduate: world.village_graduate(i) as u64,
                    village_xp: world.village_xp(i),
                    village_next_xp: world.village_next_xp(i),
                    pack_stacks: pack.map_or(0, |p| p.stacks as u64),
                    pack_power: pack.map_or(0, |p| p.power as u64),
                    pack_last: u64::from(pack.is_some_and(|p| p.last)),
                    pack_leader: u64::from(pack.is_some_and(|p| p.leader)),
                    pack_remaining: world.pack_remaining(i) as u64,
                    fox_bonus: world.fox_bonus(i),
                    legacy_attack: legacy.map_or(0., |s| s.previous[0]),
                    legacy_hp: legacy.map_or(0., |s| s.previous[1]),
                    legacy_horse: legacy.map_or(0., |s| s.previous[2]),
                    legacy_drowned: legacy.map_or(0., |s| s.previous[3]),
                    legacy_received: u64::from(legacy.is_some_and(|s| s.received)),
                    legacy_given: u64::from(legacy.is_some_and(|s| s.given)),
                    legacy_progress: legacy.map_or(0., |s| s.progress()),
                    active_range: pack.map_or(0., |p| p.range),
                    active_period: pack.map_or(0, |p| p.interval as u64),
                    active_reduction: pack.map_or(0., |p| p.defense),
                    insect_deaths: bug.deaths.into(),
                    insect_revivals: bug.revivals.into(),
                    insect_shell: bug.shell.into(),
                    insect_spawned: bug.spawned.into(),
                    insect_larva: bug.larva.into(),
                    insect_explosions: bug.explosions.into(),
                    end_shulkers: dragon.shulkers.into(),
                    end_crystals: dragon.crystals.into(),
                    end_completed: dragon.completed.into(),
                    end_permanent_health: dragon.permanent_health,
                    end_round_health: dragon.round_health,
                    end_permanent_damage: dragon.permanent_damage,
                    end_round_damage: dragon.round_damage,
                    end_progress: dragon.progress,
                    end_dragon: dragon.dragon.into(),
                    end_attack: dragon.attack,
                    end_range: dragon.range,
                    end_interval: dragon.interval.into(),
                    end_splash: dragon.splash,
                    end_mines: dragon.mines as u64,
                    end_charged: dragon.charged.into(),
                    end_breaths: dragon.breaths.into(),
                    end_reduction: dragon.reduction,
                    end_steal: dragon.steal,
                    end_regen: dragon.regen,
                    warlock_total: warlock.total.into(),
                    warlock_round: warlock.round.into(),
                    warlock_permanent_health: warlock.permanent_health,
                    warlock_permanent_damage: warlock.permanent_damage,
                    warlock_round_health: warlock.round_health,
                    warlock_round_damage: warlock.round_damage,
                    warlock_reduction: warlock.reduction,
                    warlock_interval: warlock.interval.into(),
                    warlock_attack: warlock.attack,
                    warlock_splash: warlock.splash,
                    warlock_steal: warlock.steal,
                    warlock_awakened: warlock.awakened.into(),
                    warlock_kills: warlock.kills.into(),
                    warlock_unlocked: warlock.unlocked.into(),
                    warlock_pets: warlock.pets.into(),
                    warlock_regen_ticks: warlock.regen_ticks.into(),
                    city_casts: city.casts.into(),
                    city_cooldown: city.cooldown.into(),
                    city_retaliation: city.retaliation.into(),
                    city_pulses: city.pulses.into(),
                    city_pulse_ticks: city.pulse_ticks.into(),
                    city_territory: city.territory.into(),
                    city_growth: city.growth.into(),
                    city_resonance: city.resonance,
                    city_active: city.active.into(),
                    city_mark: city.mark,
                    city_hits: city.hits.into(),
                    city_sites: city.sites.into(),
                    gamble_score: gamble.score,
                    gamble_bets: gamble.bets.into(),
                    gamble_insured: gamble.insured.into(),
                    gamble_health_delta: gamble.health_delta,
                    gamble_damage_delta: gamble.damage_delta,
                    gamble_range_delta: gamble.range_delta,
                    gamble_magic_delta: gamble.magic_delta,
                    gamble_charges: gamble.charges.into(),
                    gamble_hp: gamble.hp,
                    gamble_range: gamble.range,
                    gamble_physical: gamble.physical,
                    gamble_magic: gamble.magic,
                    gamble_regen: gamble.regen,
                    gamble_form: gamble.form.into(),
                    gamble_links: gamble.links.into(),
                    gamble_face: gamble.face.into(),
                    gamble_reels: gamble.reels.into(),
                    gamble_diamonds: gamble.diamonds.into(),
                    gamble_hand: gamble.hand.into(),
                    gamble_debuffs: gamble.debuffs.into(),
                    gamble_discharged: gamble.discharged.into(),
                    gamble_armor: gamble.armor,
                    gamble_slow: gamble.slow,
                    gamble_weaken: gamble.weaken,
                    pet_bond: pet.bond,
                    pet_partial: pet.partial.into(),
                    pet_praise: pet.praise,
                    pet_adult: pet.adult.into(),
                    pet_owner: pet.owner.map_or(-1, |i| i as i64),
                    pet_active: pet.active.into(),
                    pet_neighbors: pet.neighbors.into(),
                    pet_size: pet.size.into(),
                    pet_family: pet.family.into(),
                    pet_solo: pet.solo.into(),
                    pet_multiplier: pet.multiplier,
                    pet_leader_hits: pet.leader_hits.into(),
                    pet_assists: pet.assists.into(),
                    neutral_tier: neutral.tier.into(),
                    neutral_hatched: neutral.hatched.into(),
                    neutral_successes: neutral.successes.into(),
                    neutral_charges: neutral.charges.into(),
                    neutral_idle: neutral.idle.into(),
                    neutral_discharged: neutral.discharged.into(),
                    neutral_shells: neutral.shells.into(),
                    neutral_fired: neutral.fired.into(),
                    neutral_special: neutral.special,
                    neutral_explosions: neutral.explosions.into(),
                    neutral_attempts: neutral.attempts.into(),
                    neutral_healed: neutral.healed.into(),
                    neutral_absorbed: neutral.absorbed,
                    neutral_linked: neutral.linked.into(),
                    neutral_generated: neutral.generated.into(),
                    neutral_triggered: neutral.triggered.into(),
                    neutral_first: neutral.attacks[0].into(),
                    neutral_second: neutral.attacks[1].into(),
                    neutral_first_ready: neutral.ready[0].into(),
                    neutral_second_ready: neutral.ready[1].into(),
                    neutral_cooldown: neutral.cooldown.into(),
                    nether_zombie: nether.zombie.into(),
                    nether_attacks: nether.attacks.into(),
                    nether_reduced: nether.reduced.into(),
                    nether_pulse: nether.pulse.into(),
                    nether_marks: nether.marks.into(),
                    nether_critical: nether.critical.into(),
                    nether_loss: nether.loss,
                    nether_charges: nether.charges,
                    nether_phase: nether.phase.into(),
                    nether_used: nether.used.into(),
                    nether_revived: nether.revived.into(),
                    nether_kill: nether.kill.into(),
                    nether_boost: nether.boost.into(),
                    nether_damage: nether.damage,
                    nether_speed: nether.speed,
                    nether_reduction: nether.reduction,
                    resonance_links: resonance.links.into(),
                    resonance_level: resonance.level.into(),
                    resonance_friend: resonance.friend.map_or(-1, |slot| slot as i64),
                    resonance_aura_speed: resonance.aura_speed,
                    resonance_aura_damage: resonance.aura_damage,
                    resonance_pulse: resonance.pulse.into(),
                    resonance_harmony: resonance.harmony.into(),
                    resonance_cycle: resonance.cycle,
                    resonance_protect: resonance.protect,
                    resonance_fatigue: resonance.fatigue,
                    resonance_period: resonance.period.into(),
                    resonance_cycles: resonance.cycles.into(),
                    resonance_bursts: resonance.bursts.into(),
                    illager_active: illager.active.into(),
                    illager_count: illager.count.into(),
                    illager_gauge: illager.gauge.into(),
                    illager_extra: illager.extra.into(),
                    illager_pending: illager.pending.into(),
                    illager_volleys: illager.volleys.into(),
                    illager_shots: illager.shots.into(),
                    illager_used: illager.used.into(),
                    illager_attack: illager.attack,
                    illager_speed: illager.speed,
                    illager_defense: illager.defense,
                    illager_bonus: illager.bonus,
                    illager_force: illager.force,
                    illager_mark_left: illager.mark_left,
                    illager_omen: illager.omen,
                    illager_omen_left: illager.omen_left,
                    illager_transfers: illager.transfers.into(),
                    illager_mark_owner: illager.mark_owner.into(),
                    illager_period: illager.period.into(),
                    ocean_water: ocean.water,
                    ocean_action: ocean.action.into(),
                    ocean_dry: ocean.dry.into(),
                    ocean_transfer: ocean.transfer.into(),
                    ocean_spent: ocean.spent,
                    ocean_charges: ocean.charges.into(),
                    ocean_tide: ocean.tide.into(),
                    ocean_power: ocean.power,
                    ocean_speed: ocean.speed,
                    ocean_supplies: ocean.supplies.into(),
                    ocean_bursts: ocean.bursts.into(),
                    ocean_casts: ocean.casts.into(),
                    ocean_moves: ocean.moves.into(),
                    army_service: army.service.into(),
                    army_rank: army.rank.into(),
                    army_gain: army.gain.into(),
                    army_after: army.after.into(),
                    army_retire: army.retire.into(),
                    army_kills: army.kills.into(),
                    army_promoted: army.promoted.into(),
                    army_veteran: army.veteran.into(),
                    army_shots: army.shots.into(),
                    army_power: army.power,
                    army_speed: army.speed,
                    army_medal: army.medal,
                    army_refund: army.refund,
                    army_ticket: army.ticket.into(),
                    dream_stacks: dream.stacks.into(),
                    dream_left: dream.left.into(),
                    dream_sleep: dream.sleep.into(),
                    dream_immunity: dream.immunity.into(),
                    dream_times: dream.times.into(),
                    dream_lost: dream.lost,
                    dream_depth: dream.depth.into(),
                    dream_progress: dream.progress.into(),
                    dream_power: dream.power,
                    dream_haste: dream.haste,
                    dream_slow: dream.slow,
                    dream_fatigue: dream.fatigue,
                    dream_action: dream.action.into(),
                    dream_attacks: dream.attacks.into(),
                    dream_self_damage: dream.self_damage,
                    dream_absorbed: dream.absorbed.into(),
                    dream_stored_damage: dream.stored_damage,
                    dream_stored_health: dream.stored_health,
                    dream_wakes: dream.wakes.into(),
                    dream_executions: dream.executions.into(),
                    dream_spreads: dream.spreads.into(),
                    dream_walks: dream.walks.into(),
                    dream_pulses: dream.pulses.into(),
                    fox_score: fox.score.into(),
                    fox_earned: fox.earned.into(),
                    fox_credited: fox.credited.into(),
                    adversary_bonus: fox.bonus,
                    fox_absorbed_hp: fox.absorbed_hp,
                    fox_absorbed_power: fox.absorbed_power,
                    fox_healed: fox.healed,
                    fox_buff: fox.buff,
                    fox_finale: fox.finale.into(),
                    fox_golden: fox.golden.into(),
                    fox_echo: fox.echo.into(),
                    fox_spyglass: fox.spyglass.into(),
                    fox_shield: fox.shield.into(),
                    fox_channel: fox.channel.into(),
                    fox_streak: fox.streak.into(),
                    fox_received: fox.received,
                    fox_pending: fox.pending.into(),
                    fox_strikes: fox.strikes.into(),
                    fox_blasts: fox.blasts.into(),
                    fox_weakness: fox.weakness,
                    fox_fatigue: fox.fatigue,
                    fox_taken: fox.taken,
                    fox_restores: fox.restores.into(),
                    fox_explosions: fox.explosions.into(),
                    developer_ticks: developer.ticks.into(),
                    developer_stall: developer.stall.into(),
                    developer_offline: developer.offline.into(),
                    developer_misses: developer.misses.into(),
                    developer_cache: developer.cache.into(),
                    developer_quiet: developer.quiet.into(),
                    developer_overkill: developer.overkill.into(),
                    developer_action: developer.action.into(),
                    developer_pulses: developer.pulses.into(),
                    developer_candidates: developer.candidates.into(),
                    developer_exception: developer.exception.into(),
                    developer_collected: developer.collected.into(),
                    developer_zombie: developer.zombie.into(),
                    developer_latched: developer.latched.into(),
                    developer_locks: developer.locks.into(),
                    developer_attack_count: developer.attack_count.into(),
                    developer_defense_count: developer.defense_count.into(),
                    developer_attack: developer.attack,
                    developer_health: developer.health,
                    developer_range: developer.range,
                    developer_priority: developer.priority,
                    developer_interval: developer.interval.into(),
                    developer_attempts: developer.attempts.into(),
                    legion_role: legion.role.into(),
                    legion_active: legion.active.into(),
                    legion_original: legion.original.into(),
                    legion_copies: legion.copies.into(),
                    legion_generation: legion.generation.into(),
                    legion_materials: legion.materials.into(),
                    legion_total: legion.total.into(),
                    legion_additional: legion.additional.into(),
                    legion_saved: legion.saved.into(),
                    legion_empowered: legion.empowered.into(),
                    legion_attacks: legion.attacks.into(),
                    legion_stacks: legion.stacks.into(),
                    legion_regen: legion.regen.into(),
                    legion_cooldown: legion.cooldown.into(),
                    legion_bonus: legion.bonus,
                    legion_guard: legion.guard,
                    legion_scale: legion.scale,
                    legion_base: legion.base,
                    legion_amount: legion.amount,
                    legion_interval: legion.interval.into(),
                    legion_expiry: legion.expiry.into(),
                    legion_spawned: legion.spawned.into(),
                    legion_queue: legion.queue.into(),
                    pirate_opening: pirate.opening,
                    pirate_opening_left: pirate.opening_left.into(),
                    pirate_first: pirate.first.into(),
                    pirate_power: pirate.power,
                    pirate_interval: pirate.interval.into(),
                    pirate_range: pirate.range,
                    pirate_guard: pirate.guard,
                    pirate_haste: pirate.haste,
                    pirate_fleet: pirate.fleet.into(),
                    pirate_shells: pirate.shells.into(),
                    pirate_fired: pirate.fired.into(),
                    pirate_shots: pirate.shots.into(),
                    pirate_cannon: pirate.cannon,
                    pirate_stock: pirate.stock.into(),
                    pirate_earned: pirate.earned,
                    pirate_diamonds: pirate.diamonds,
                    pirate_gems: pirate.gems,
                    pirate_blast_hits: pirate.blast_hits.into(),
                    pirate_slow: pirate.slow,
                    pirate_matured: pirate.matured.into(),
                    pirate_free: pirate.free.into(),
                    pirate_opened: pirate.opened.into(),
                    pirate_progress: pirate.progress.into(),
                    pirate_bounty: pirate.bounty,
                    agency_power: agency.power,
                    agency_range: agency.range,
                    agency_interval: agency.interval.into(),
                    agency_survivors: agency.survivors.into(),
                    agency_linked: agency.linked.into(),
                    agency_haste: agency.haste,
                    agency_opening: agency.opening.into(),
                    agency_guard: agency.guard,
                    agency_loop_used: agency.loop_used.into(),
                    agency_roots: agency.roots.into(),
                    agency_rooted: agency.rooted.into(),
                    agency_movement: agency.movement,
                    agency_fatigue: agency.fatigue,
                    agency_save_hp: agency.save_hp,
                    agency_carry_hp: agency.carry_hp,
                    agency_carry_count: agency.carry_count.into(),
                    agency_can_deploy: agency.can_deploy.into(),
                    agency_priority: agency.priority,
                    agency_last_damage: agency.last_damage,
                    agency_hits: agency.hits.into(),
                    agency_slow: agency.slow,
                    agency_bonus: agency.bonus,
                    agency_active: agency.active.into(),
                    agency_ticks: agency.ticks.into(),
                    engineer_active: engineer.active.into(),
                    engineer_cooldown: engineer.cooldown.into(),
                    engineer_fuse: engineer.fuse.into(),
                    engineer_armed: engineer.armed.into(),
                    engineer_used: engineer.used.into(),
                    engineer_delay: engineer.delay.into(),
                    engineer_queue: engineer.queue.into(),
                    engineer_plate: engineer.plate.into(),
                    engineer_distance: engineer.distance.into(),
                    engineer_powered: engineer.powered.into(),
                    engineer_presses: engineer.presses.into(),
                    engineer_total: engineer.total.into(),
                    engineer_chosen: engineer.chosen.into(),
                    engineer_shot: engineer.shot.into(),
                    engineer_bursts: engineer.bursts.into(),
                    engineer_blast: engineer.blast.into(),
                    engineer_pushed: engineer.pushed.into(),
                    engineer_forced: engineer.forced.into(),
                    engineer_slow: engineer.slow,
                    engineer_immunity: engineer.immunity.into(),
                    engineer_guard: engineer.guard,
                    engineer_pressed: engineer.pressed.into(),
                    engineer_actions: engineer.actions.into(),
                    engineer_hits: engineer.hits.into(),
                    hero_attacks: hero.attacks.into(),
                    hero_augment: hero.augment.into(),
                    hero_pulses: hero.pulses.into(),
                    hero_cooldown: hero.cooldown.into(),
                    hero_power: hero.power,
                    hero_interval: hero.interval.into(),
                    hero_speed: hero.speed,
                    hero_bonus: hero.bonus,
                    hero_guard: hero.guard,
                    hero_focus: hero.focus,
                    hero_healed: hero.healed,
                    hero_heals: hero.heals.into(),
                    hero_shots: hero.shots.into(),
                    hero_secondary: hero.secondary.into(),
                    hero_party: hero.party.into(),
                    hero_slashes: hero.slashes.into(),
                    hero_previous: hero.previous.into(),
                    hero_defended: hero.defended,
                    hero_slow: hero.slow,
                    hero_fatigue: hero.fatigue,
                    hero_mark: hero.mark,
                    hero_damage: hero.damage,
                    hero_deaths: hero.deaths.into(),
                    hero_hits: hero.hits.into(),
                    plant_attacks: plant.attacks.into(),
                    plant_hits: plant.hits.into(),
                    plant_secondary: plant.secondary.into(),
                    plant_damage: plant.damage,
                    plant_critical: plant.critical.into(),
                    plant_cooldown: plant.cooldown.into(),
                    plant_explosions: plant.explosions.into(),
                    plant_fuse: plant.fuse.into(),
                    plant_first: plant.first,
                    plant_dashing: plant.dashing.into(),
                    plant_dash_hits: plant.dash_hits.into(),
                    plant_dx: plant.dx,
                    plant_dz: plant.dz,
                    plant_knock_x: plant.knock_x,
                    plant_knock_z: plant.knock_z,
                    plant_healed: plant.healed,
                    plant_field: plant.field,
                    plant_controlled: plant.controlled.into(),
                    plant_drain_casts: plant.drain_casts.into(),
                    plant_rooted: plant.rooted.into(),
                    plant_speed: plant.speed,
                    plant_weak: plant.weak,
                    plant_reduction: plant.reduction,
                    plant_range_loss: plant.range_loss,
                    plant_regen: plant.regen,
                    plant_bloom: plant.bloom,
                    plant_growth: plant.growth,
                    plant_hp_share: plant.hp_share,
                    plant_damage_share: plant.damage_share,
                    plant_power: plant.power,
                    plant_reach: plant.reach,
                    plant_period: plant.period.into(),
                    ..State::default()
                };
            }
            for event in &world.events {
                match *event {
                    Event::Impulse(id, impulse) => out[id as usize].impulse = impulse,
                    Event::Hit { source, amount, .. } => out[source as usize].damage += amount,
                    Event::Death { source, .. } => out[source as usize].kills += 1,
                    Event::Reward(source, amount) => {
                        out[source as usize].reward =
                            out[source as usize].reward.saturating_add(amount)
                    }
                    _ => {}
                }
            }
            total as i32
        })
    })
    .unwrap_or(-2)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn plant_floor_cannot_cross_owner_or_profile_boundaries() {
        let mut rows: Vec<_> = (589..=620)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for n in 1..31 {
            assert!(!valid_commands(&rows[..n], 2));
            assert!(!valid_commands(&rows[n..], 2));
        }
        rows[31].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[31].slot = 0;
        rows[31].c = 5.;
        assert!(!valid_commands(&rows, 2));
        rows[31].c = 2.;
        rows[31].a = 0.1;
        assert!(!valid_commands(&rows, 2));
        rows[31].a = -26.;
        assert!(valid_commands(&rows, 2));
        rows[0].a = 6.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn hero_rejects_incomplete_profiles_and_unknown_roles() {
        let mut rows: Vec<_> = (561..=586)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 7.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 1.;
        rows[5].c = 0.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn engineer_rejects_partial_and_unknown_profiles() {
        let mut rows: Vec<_> = (543..=556)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 16.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 1.;
        rows[13].c = 0.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn agency_rejects_partial_and_unknown_profiles() {
        let mut rows: Vec<_> = (518..=539)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 4.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 0.;
        rows[1].b = 0.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn pirate_rejects_incomplete_profiles_and_unbounded_shot_fanout() {
        let mut rows: Vec<_> = (490..=513)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[14].c = 1e9;
        assert!(!valid_commands(&rows, 2));
        rows[14].c = 1.;
        rows[0].a = 27.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn legion_validates_quota_and_reservation_profiles() {
        let mut rows: Vec<_> = (474..=488)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[9].b = 0.;
        assert!(!valid_commands(&rows, 2));
        rows[9].b = 8.;
        rows[2].a = 1e9;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn developer_uses_complete_profiles_bounded_masks_and_exact_seed_words() {
        let mut rows: Vec<_> = (446..=472)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        rows[3].a = i32::MIN as f64;
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[3].a = 0.5;
        assert!(!valid_commands(&rows, 2));
        rows[3].a = 0.;
        rows[0].c = 128.;
        assert!(!valid_commands(&rows, 2));
        rows[0].c = 1.;
        rows[0].a = 13.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn fox_requires_whole_profiles_valid_logical_health_and_rival_score() {
        let mut rows: Vec<_> = (415..=442)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[2].c = 0.;
        assert!(!valid_commands(&rows, 2));
        rows[2].c = 1024.;
        rows[0].a = 14.;
        assert!(!valid_commands(&rows, 2));
        let mut rival = Control {
            slot: 1,
            op: 443,
            a: 0.,
            b: 3.,
            c: 1.,
        };
        assert!(rival.valid(2));
        rival.b = 2.5;
        assert!(!rival.valid(2));
    }

    #[test]
    fn dream_rejects_invalid_role_duration_and_stack_source() {
        let mut rows: Vec<_> = (398..=413)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[1].c = 0.;
        assert!(!valid_commands(&rows, 2));
        rows[1].c = 10.;
        rows[0].a = 6.;
        assert!(!valid_commands(&rows, 2));
        let mut add = Control {
            slot: 1,
            op: 414,
            a: 0.,
            b: 10.,
            c: 0.,
        };
        assert!(add.valid(2));
        add.a = 2.;
        assert!(!add.valid(2));
    }

    #[test]
    fn army_checks_complete_profiles_and_origin_flag() {
        let mut rows: Vec<_> = (385..=396)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        rows[7].a = -2.;
        rows[7].c = 0.25;
        rows[6].b = -1.;
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[7].c = 1.;
        assert!(!valid_commands(&rows, 2));
        let mut origin = Control {
            slot: 1,
            op: 397,
            a: 1.,
            b: 0.,
            c: 0.,
        };
        assert!(origin.valid(2));
        origin.a = 0.5;
        assert!(!origin.valid(2));
    }

    #[test]
    fn ocean_requires_all_water_rows_one_valid_role_and_whole_intervals() {
        let mut rows: Vec<_> = (367..=384)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        rows[1].a = -42.;
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 7.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 6.;
        rows[13].c = 0.5;
        assert!(!valid_commands(&rows, 2));
        rows[13].c = 20.;
        rows[17].slot = 1;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn illager_validates_each_profile_and_enemy_order() {
        let mut rows: Vec<_> = (350..=365)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].b = 4.;
        assert!(!valid_commands(&rows, 2));
        rows[0].b = 0.;
        rows[11].c = 0.5;
        assert!(!valid_commands(&rows, 2));
        let mut enemy = Control {
            slot: 1,
            op: 366,
            a: 1.,
            b: 0.,
            c: 0.,
        };
        assert!(enemy.valid(2));
        enemy.b = -1.;
        assert!(!enemy.valid(2));
    }

    #[test]
    fn resonance_rejects_invalid_aspects_broken_rows_and_bad_caps() {
        let mut rows: Vec<_> = (326..=349)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        rows[1].a = -12.;
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 5.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 4.;
        rows[3].c = 4.;
        assert!(!valid_commands(&rows, 2));
        rows[3].c = 3.;
        rows[20].slot = 1;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn nether_requires_complete_ordered_profile_and_valid_form() {
        let mut rows: Vec<_> = (304..=325)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[0].a = 13.;
        assert!(!valid_commands(&rows, 2));
        rows[0].a = 12.;
        rows[20].b = u32::MAX as f64;
        assert!(valid_commands(&rows, 2));
        rows[21].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[21].slot = 0;
        rows[19].a = 0.5;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn neutral_profiles_validate_piece_count_and_finite_world_positions() {
        let mut cmds: Vec<_> = (285..=295)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&cmds, 2));
        for i in 1..cmds.len() {
            assert!(!valid_commands(&cmds[..i], 2));
            assert!(!valid_commands(&cmds[i..], 2));
        }
        cmds[10].slot = 1;
        assert!(!valid_commands(&cmds, 2));
        cmds[10].slot = 0;
        cmds[10].c = f64::NAN;
        assert!(!valid_commands(&cmds, 2));
        let mut ally: Vec<_> = (296..=298)
            .map(|op| Control {
                slot: 1,
                op,
                a: 1.,
                b: 1.,
                c: 0.,
            })
            .collect();
        assert!(valid_commands(&ally, 2));
        ally[0].c = 4.;
        assert!(!valid_commands(&ally, 2));
    }

    #[test]
    fn pet_profile_requires_full_rows_and_bounded_waves() {
        let mut rows: Vec<_> = (270..=284)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for i in 1..rows.len() {
            assert!(!valid_commands(&rows[..i], 2));
            assert!(!valid_commands(&rows[i..], 2));
        }
        rows[6].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[6].slot = 0;
        rows[14].a = 1001.;
        assert!(!valid_commands(&rows, 2));
        rows[14].a = 1.;
        rows[0].b = 4.;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn gamble_profiles_require_the_matching_role_and_a_complete_plan() {
        for (role, tail) in [
            (0, 239..=258),
            (1, 259..=264),
            (2, 259..=264),
            (3, 265..=269),
        ] {
            let mut rows: Vec<_> = (233..=238)
                .chain(tail)
                .map(|op| Control {
                    op,
                    slot: 0,
                    a: 1.,
                    b: 1.,
                    c: 1.,
                })
                .collect();
            rows[0].b = f64::from(role);
            if role == 3 {
                rows[6].a = 1000.;
            }
            assert!(valid_commands(&rows, 1));
            for i in 1..rows.len() {
                assert!(!valid_commands(&rows[..i], 1));
            }
            rows[1].c = 8.;
            assert!(!valid_commands(&rows, 1));
            rows[1].c = 1.;
            rows[6].op += 1;
            assert!(!valid_commands(&rows, 1));
        }
    }

    #[test]
    fn floor_requires_its_own_city_profile_and_integer_coordinates() {
        let mut rows: Vec<_> = (217..=229)
            .map(|op| Control {
                op,
                slot: 0,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        assert!(!valid_commands(&rows[12..], 2));
        rows[12].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[12].slot = 0;
        rows[12].a = 0.25;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn advanced_wave_profiles_reject_partial_mixed_and_invalid_rows() {
        for ops in [
            141..=151,
            152..=158,
            159..=168,
            169..=192,
            193..=216,
            217..=228,
        ] {
            let mut rows: Vec<_> = ops
                .map(|op| Control {
                    slot: 0,
                    op,
                    a: 1.,
                    b: 1.,
                    c: 1.,
                })
                .collect();
            assert!(valid_commands(&rows, 2));
            for split in 1..rows.len() {
                assert!(!valid_commands(&rows[..split], 2));
                assert!(!valid_commands(&rows[split..], 2));
            }
            rows[2].slot = 1;
            assert!(!valid_commands(&rows, 2));
            rows[2].slot = 0;
            rows[0].b = 7.;
            assert!(!valid_commands(&rows, 2));
            rows[0].b = 1.;
            rows[1].a = -1.;
            assert!(!valid_commands(&rows, 2));
        }
    }

    #[test]
    fn incomplete_or_corrupt_villager_profiles_are_rejected() {
        let mut rows: Vec<_> = (121..=139)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for len in 1..rows.len() {
            assert!(!valid_commands(&rows[..len], 2));
            assert!(!valid_commands(&rows[len..], 2));
        }
        rows[0].b = 9.;
        assert!(!valid_commands(&rows, 2));
        rows[0].b = 2.;
        rows[10].slot = 1;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn queen_profile_cannot_commit_partial_cards_or_invalid_roles() {
        let mut rows: Vec<_> = (105..=119)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        rows[1].a = 0.98;
        assert!(valid_commands(&rows, 2));
        for len in 1..rows.len() {
            assert!(!valid_commands(&rows[..len], 2));
            assert!(!valid_commands(&rows[len..], 2));
        }
        rows[0].b = 5.;
        assert!(!valid_commands(&rows, 2));
        rows[0].b = 2.;
        rows[11].slot = 1;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn frost_profiles_are_validated_as_a_whole() {
        let mut rows: Vec<_> = (81..=102)
            .map(|op| Control {
                slot: 0,
                op,
                a: 1.,
                b: 1.,
                c: 1.,
            })
            .collect();
        assert!(valid_commands(&rows, 2));
        for len in 1..rows.len() {
            assert!(!valid_commands(&rows[..len], 2));
            assert!(!valid_commands(&rows[len..], 2));
        }
        rows[20].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[20].slot = 0;
        rows[0].b = 9.;
        assert!(!valid_commands(&rows, 2));
        rows[0].b = 1.;
        rows[15].a = 1.25;
        assert!(!valid_commands(&rows, 2));
    }

    #[test]
    fn incomplete_misaligned_and_mixed_actor_casts_are_rejected_before_mutation() {
        let mut rows: Vec<_> = (60..=65)
            .map(|op| Control {
                slot: 0,
                op,
                a: 0.0,
                b: 1.0,
                c: 1.0,
            })
            .collect();
        for len in 1..rows.len() {
            assert!(!valid_commands(&rows[..len], 2));
        }
        assert!(valid_commands(&rows, 2));
        assert!(!valid_commands(&rows[1..], 2));
        rows[4].slot = 1;
        assert!(!valid_commands(&rows, 2));
        rows[4].slot = 0;
        rows[3].a = f64::INFINITY;
        assert!(!valid_commands(&rows, 2));
        rows[3].a = 0.0;
        rows[0].a = 13.0;
        assert!(!valid_commands(&rows, 2));
    }
}
