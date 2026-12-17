use crate::rules::*;
use std::panic::catch_unwind;

// Exactly 96 input bytes and 32 output bytes per instruction, in host byte order.
// Operation numbers are stable across Rust and Java (CombatRule).
#[repr(C)]
pub(crate) struct Input {
    pub(crate) op: u64,
    pub(crate) args: [f64; 11],
}
type Output = [f64; 4];
const _: () = assert!(size_of::<Input>() == 96 && size_of::<Output>() == 32);

fn single(x: f64) -> Output {
    [x, 0.0, 0.0, 0.0]
}

impl Input {
    fn evaluate(&self) -> Option<Output> {
        let [a, b, c, d, e, f, g, h, i, j, k] = self.args;
        if !self.args.iter().all(|v| v.is_finite()) {
            return None;
        }
        let value = match self.op {
            1 => {
                let kind = match a {
                    0.0 => DamageType::Physical,
                    1.0 => DamageType::Magic,
                    2.0 => DamageType::True,
                    _ => return None,
                };
                let hit = Hit {
                    kind,
                    amount: b,
                    armor: c,
                    resistance: d,
                    reduction: e,
                    shield: f,
                    health: g,
                    max_health: h,
                    cap: i,
                }
                .resolve();
                [hit.attempted, hit.applied, hit.absorbed, hit.remaining]
            }
            2 => single(target_score(a, b, c, d != 0.0, e, f)),
            3 => single(a.max(0.0) * (1.0 + b + c.max(0.0)) * d),
            4 => single(a.max(0.0) * (1.0 - b + c).max(0.0)),
            5 => single(attack_period(a, 1.0 + b + c + d - e, f as i32) as f64),
            6 => single((a + b).min(c)),
            7 if f >= 1.0 => single(dispatch(a as i32, b != 0.0, c, d, e, f as i32)),
            8 => {
                let (value, ticks) = status(a, b, c, d);
                [value, ticks, 0.0, 0.0]
            }
            9 => single((a + b).min(1.0)),
            10 => single(
                if (a - d) * (a - d) + (b - e) * (b - e) + (c - f) * (c - f) <= g {
                    1.0
                } else {
                    0.0
                },
            ),
            11 => single(a * (1.0 + b + c).max(0.0)),
            12 => single(if a != 0.0 && b != 0.0 && c != 0.0 && d >= e {
                // Java Math.round rounds ties towards positive infinity.
                let raw = f * g;
                (raw.floor() + if raw - raw.floor() >= 0.5 { 1.0 } else { 0.0 }).max(1.0)
            } else {
                f
            }),
            13 => single(crate::builders::execute_threshold(a, b, c, d)),
            14 => single(if a > 0.0 && ((b as f32 / a as f32) as f64) <= c {
                (d + e) * (1.0 + (f + g * h + i).max(0.0))
            } else {
                d + e
            }),
            15 => single(crate::advanced::received_hp(a != 0., b, c, d)),
            16 => single(crate::traits::conditional(
                d,
                h,
                a != 0.0,
                b * c,
                (e, f * g),
                (i, j * k),
            )),
            17 => single(((a + b.max(0.0) * c.max(1.0) * d) * e).max(0.0)),
            18 => single(if a != 0.0 || (b != 0.0 && c == 0.0) {
                1.0
            } else {
                0.0
            }),
            21 => single((a * (1.0 + b - c)).max(0.01)),
            22 => {
                let length = (a * a + b * b).sqrt();
                let step = c.min(length);
                if length <= 0.05 {
                    [0.0; 4]
                } else {
                    [a / length * step, b / length * step, 0.0, 0.0]
                }
            }
            23 => single(if c != 0.0 {
                (a * 0.40).max(d * b)
            } else {
                e * b
            }),
            24 => single(((a - b).max(0.0) * c).min(a * d)),
            25 => single(a * (1.0 - b.min(0.60))),
            26 => single(crate::advanced::power(a, b != 0., c != 0.)),
            27 => single(crate::advanced::attack(a, b, c)),
            28 => single(crate::advanced::losses(a, b, c)),
            29 => single((a + b + c) * d),
            30 => single(((a + b + c) * (1.0 + d) * e).max(1.0)),
            31 => single((a / (b / (1.0 + c)).ceil().max(1.0)).clamp(0.0, 1.0)),
            32 => single((a - 1.0).max(0.0)),
            33 => single(a * b),
            34 => single(a.clamp(0.0, 1.0)),
            35 => {
                let active = (a as i32).wrapping_add(1);
                let breach = if i != 0.0 {
                    (b as i32).wrapping_add(1)
                } else {
                    0
                };
                let ready = h != 0.0 && (active as f64) >= e && (d >= e || (breach as f64) >= f);
                let interval = if ready { (c as i32).wrapping_add(1) } else { 0 };
                let grow = ready && (interval as f64) >= g;
                [
                    active as f64,
                    breach as f64,
                    if grow { 0.0 } else { interval as f64 },
                    if grow { 1.0 } else { 0.0 },
                ]
            }
            36 => single(crate::traits::slot_scale(a != 0.0, b != 0.0, c, d)),
            37 => single(a + b * c * d),
            38 => single(crate::traits::payout(a, b, c, d)),
            39 => single(crate::traits::timing(a, b, c as i32) as f64),
            40 => single(crate::traits::sell_rate(a, b, c)),
            41 => single(if a != 0.0 { b * c } else { d * c }),
            42 => single((a * b).max(0.0)),
            // 43 is a complete board, handled outside the per-row loop.
            44 => single(crate::augment::primary(
                a != 0.0,
                b,
                c,
                [d, e, f],
                g as i32,
                h,
            )),
            45 => single(crate::augment::charges(a as i32, b != 0.0, c as i32) as f64),
            46 => single(if crate::augment::qualified(a, b, c, d) {
                1.0
            } else {
                0.0
            }),
            47 => single(if a != 0.0 {
                1.0 + (b - 1.0) * 0.2
            } else {
                b * 0.2
            }),
            48 => single(if (a != 0.0) == (b < c) { 1.0 } else { 0.0 }),
            49 => single(a + b + c),
            50 => single(a + b + c + d * e),
            51 => single(a - b * c + d + e + f + g + h + i + j),
            52 => single(a + b + c + d * e + f + g),
            53 => single(a + b + c + d + e + f + g),
            54 => single(crate::builders::stack_damage(a, b, c, d)),
            55 => single(crate::builders::pack_interval(a as i32, b, c, d as i32) as f64),
            56 => single(crate::builders::pack_mitigation(a, b, c)),
            57 => single(crate::builders::boost_until(a as u64, b as u64, c, d)),
            58 => single(if a != 0.0 {
                (b - c).max(0.0)
            } else {
                (b + d) * (1.0 + e) + f - c
            }),
            59 => single(a * (1.0 + b - c).max(0.01) + d - e),
            60 => single(a.max(0.0) * 0.70 + b.max(0.0) * 0.007),
            61 => crate::builders::lord_hit(a, b, c, d, e),
            62 => crate::builders::barrier(a, b, c, d),
            63 => single(a.min(b + c)),
            64 => single(((a * b).min(c).max(0.0) + d).min(0.9)),
            65 => single((a * b).min(c).max(0.0) + d),
            66 => single((1.0 + a * b) * c),
            67 => single(if a > 0.0 && b >= c { 0.0 } else { a }),
            68 => single(crate::advanced::stat(a, b != 0., c, d)),
            69 => single(f64::from(crate::advanced::eligible(a, b, c))),
            70 => single(crate::advanced::progress(a, b, c, d)),
            71 => crate::undead::stand(a, b, c != 0.0, d != 0.0),
            72 => crate::undead::counter(a as i32, b as i32),
            73 => crate::thunder::Curve {
                base: 0.0,
                floor: c,
                bonus: d,
                ceiling: e,
                penalty: f,
                slowdown: g,
            }
            .factors(a, b > 0.0),
            74 => crate::thunder::charge(a as i32, b as i32, c, d as i32),
            75 => single(f64::from(crate::thunder::interval(a as i32, b))),
            76 => single(a * b * (1.0 + (c - 1.0) * d)),
            77 => single(crate::body::period(a as i32, b as i32, c as i32, d > 0.0, e) as f64),
            78 => crate::body::loss(a, b, c),
            79 => single(f64::from(crate::body::inside(a, b, [c, d], e, f))),
            80 => crate::atlantis::add(a as i32, b as i32, c, d as i32, e as i32, f as i32, g),
            81 => single(crate::atlantis::burst(a, b as i32, c, d, e)),
            82 => single(crate::atlantis::share(a, b, c as i32)),
            83 => single(f64::from(crate::atlantis::chain(
                a as i32,
                b as i32,
                c as i32,
                d as i32,
                e != 0.0,
            ))),
            84 => single((a * b).min(c)),
            85 => single(f64::from((a as i32).wrapping_sub((b as i32).max(1)))),
            86 => single(f64::from(crate::atlantis::gain(a as i32, b, c != 0.0))),
            87 => single(f64::from(crate::atlantis::transfer(a as i32, b))),
            88 => single(crate::demon::segment(a, b, c, d, e, f)),
            89 => single(crate::demon::drain(a, b, c, d)),
            90 => single(crate::demon::chop(a, b, c, d)),
            91 => single(crate::demon::grip(a, b, c, d, e)),
            92 => single(crate::demon::explosion(a, b, c, d)),
            93 => single(crate::demon::pull(a, b, c)),
            94 => single(f64::from(crate::demon::waves(a as i32, b, c))),
            95 => single(f64::from(crate::demon::inside_cone(
                a,
                b,
                c,
                d,
                e,
                f != 0.0,
            ))),
            96 => single(f64::from(
                (a as i32).saturating_sub(1).max(0).min((b as i32).max(0)),
            )),
            97 => single(a * b),
            98 => single(f64::from(crate::mage::credit(a as i32, b as i32, c as i32))),
            99 => single(f64::from(crate::mage::loss(a as i32, b))),
            100 => single(crate::mage::multiplier(a, b, c != 0.0, d, e, f)),
            200 => single(f64::from(crate::mage::ray(
                crate::spatial::Position { x: a, y: b, z: c },
                crate::spatial::Position { x: d, y: e, z: f },
                g,
                h,
            ))),
            201 => single(crate::frost::add(a, b, c)),
            202 => single(f64::from(crate::frost::inside(a, b, c, d, e, f))),
            203 => single(crate::frost::thaw(a, b)),
            204 => single(crate::frost::aura(a as u32, b as u32, c)),
            205 => single(f64::from(crate::frost::activation(
                a != 0.0,
                b != 0.0,
                c as i32,
                d as i32,
            ))),
            206 => single(crate::frost::incoming(a, b)),
            207 => single(crate::frost::food(a, b, c)),
            208 => single(crate::queen::packed([a, b, c, d, e], f)?),
            209 if (0.0..=5.0).contains(&b) && (0.0..=16382.0).contains(&a) => {
                single(f64::from(crate::queen::lowest(a as u16, b as u8, 1)))
            }
            210 if a > 0.0 => single(crate::queen::stat(a, b, c)),
            211 => single(crate::queen::health(a, b, c)),
            212 => single(crate::queen::grow(a, b, c, d, e)),
            213 => single(f64::from(crate::queen::small_enough(a, b))),
            214 => single(f64::from(crate::queen::period(a, b, c, d))),
            215 => single(crate::queen::card_health(a, b, c)),
            216 => single(crate::village::reduced(a, b, c)),
            217 => single(crate::village::cleric(a, b)),
            218 => single(crate::village::bonus(a, b, c, d)),
            219 => single(crate::village::experience(a, b, c, d)),
            220 => single(crate::village::award(a, b, c, d, e)),
            221 => single(crate::village::reputation(a, b, c)),
            222 => single(f64::from(crate::village::allowed(a, b, c != 0.))),
            223 => single(crate::village::inheritance(a, b, c, d)),
            224 => single(crate::village::cat_damage(a, b, c)),
            225 => single(crate::insect::molting(a, b, c, d)),
            226 => single(crate::insect::health(a, b, c)),
            227 => single(crate::insect::taken(a, b, c, d)),
            228 => single(crate::insect::incoming(a, b, c)),
            229 => single(crate::insect::wait(a, b, c, d != 0., e)),
            230 => single(crate::insect::burst(a, b)),
            231 => single(crate::insect::larvae(a, b, c)),
            232 => single(crate::insect::shorten(a, b)),
            233 => single(crate::end::fraction(a, b)),
            234 => single(crate::end::rollback(a, b, c)),
            235 => single(crate::end::scale(a, b, c)),
            236 => single(crate::end::stack(a, b, c, d)),
            237 => single(crate::end::reduction(a, b, c, d, e, f, g)),
            238 => single(crate::end::damage(a, b, c)),
            239 => single(crate::end::mitigate(a, b)),
            240 => single(crate::end::radius(a, b, c)),
            241 => single(f64::from(crate::end::inside(a, b, c, d, e, f))),
            242 => single(crate::end::duration(a, b)),
            243 => single(crate::warlock::scale(a, b, c)),
            244 => single(crate::warlock::passive(a, b, c)),
            245 => single(crate::warlock::max_health(a, b, c)),
            246 => single(crate::warlock::attack(a, b, c, d)),
            247 => single(crate::warlock::melee_speed(a, b, c)),
            248 => single(f64::from(crate::warlock::can_awaken(
                a != 0.,
                b != 0.,
                c,
                d,
            ))),
            249 => single(f64::from(crate::warlock::in_radius(a, b))),
            250 => single(crate::warlock::healing(a, b, c)),
            251 => single(crate::end::stack(a.max(0.), b, c, d)),
            252 => single(crate::end::mitigate(a, b)),
            253 => single(crate::ancient::resonance(a, b, c, d)),
            254 => single(crate::ancient::combined(a, b)),
            255 => single(crate::ancient::income(a, b != 0., c)),
            256 => single(crate::ancient::magic(a, b)),
            257 => single(crate::ancient::hp_damage(a, b, c, d != 0.)),
            258 => single(crate::ancient::sonic(a, b, c != 0., d)),
            259 => single(crate::ancient::ready(a, b, c)),
            260 => single(crate::ancient::damage_taken(a, b)),
            261 => single(crate::gamble::resolved(a, b)),
            262 => single(crate::gamble::clamp_delta(a, b, c)),
            263 => single(crate::gamble::insured(a, b != 0., c)),
            264 => single(crate::gamble::settled(a, b)),
            265 => single(crate::gamble::parity(a != 0., b as u32, c, d)),
            266 => single(crate::gamble::doubles(a as u32, b as u32, c)),
            267 => single(crate::gamble::slot(a as u32, b as u32, c as u32) as f64),
            268 => single(crate::gamble::share(a, b)),
            269 => single(crate::gamble::mixed(a, b, c, d)),
            270 => single(crate::gamble::slot_multiplier(a as u32)),
            271 => single(crate::gamble::die_multiplier(a as u32)),
            272 => single({
                let (kind, score) = crate::gamble::poker_value(a as u32, b as u32, c as u32);
                f64::from(kind * 100 + score)
            }),
            273 => single(crate::gamble::poker_health(a, b, c, d, e)),
            274 if a > 0. && b > 0. => single(a / b),
            275 => single(crate::pet::walk(a, b, c, d as u32)),
            276 => single(crate::pet::gain(a, b, c)),
            277 => single(crate::pet::growth(a, b)),
            278 => single(crate::pet::pack(a as u32, b)),
            279 => single(crate::pet::power(a, b, c, d)),
            280 => single(crate::pet::health(a, b, c)),
            281 => single(crate::pet::rescale(a, b, c)),
            282 => single(crate::pet::mitigate(a, b)),
            283 => single(a * b),
            284 => single(a * b),
            285 => single(crate::neutral::tier(a as u32).into()),
            286 => single(crate::neutral::growth(a as u32, b)),
            287 => single(crate::neutral::cap(a, b)),
            288 => single(crate::neutral::redirected(a, b)),
            289 => single(crate::neutral::rescue(a, b, c)),
            290 => single(crate::neutral::attack(a, b, c)),
            291 => single(u32::from(crate::neutral::range(a, b, c)).into()),
            292 => single(crate::neutral::shells(a as u64, b as u32, c as u32).into()),
            293 => single(
                u32::from(crate::neutral::hatch(
                    a as u32, b as u32, c as u32, d as u32,
                ))
                .into(),
            ),
            294 => single(f64::from(
                crate::neutral::charge(a as u32, b as u32, c != 0., d as u32, e as u32).0,
            )),
            295 => single(a * b),
            296 => single(crate::nether::decay(a, b, c, d, e != 0.)),
            297 => single(crate::nether::low(a, b, c, d)),
            298 => single(crate::nether::speed(a, b, c, d != 0.)),
            299 => single(crate::nether::limit(a, b)),
            300 => single(crate::nether::steal(a, b, c, d)),
            301 => single(crate::nether::boost(a, b)),
            302 => single(crate::nether::remaining(a, b, c != 0.)),
            303 => single(
                crate::resonance::level(a as u32, b as u32, [c as u32, d as u32, e as u32]).into(),
            ),
            304 => single(crate::resonance::damage(a, b, c, d)),
            305 => single(crate::resonance::period(a as u32, b, c).into()),
            306 => single(crate::resonance::mitigate(a, b)),
            307 => single(crate::resonance::charge(a as u32, b as u32).into()),
            308 => single(crate::resonance::power(a, b)),
            309 => single(crate::resonance::rescale(a, b, c)),
            310 => single(crate::resonance::remote(a as u32, b as u32, c)),
            311 => single(crate::resonance::cycle(a as u64, b as u32) as f64),
            312 => single(crate::illager::buff(a as u32, b, c)),
            313 => single(crate::illager::gauge(a as u32, b as u32, c as u32).into()),
            314 => single(
                crate::illager::volley(a as u32, b as u32, c as u32)
                    .0
                    .into(),
            ),
            315 => single(
                crate::illager::volley(a as u32, b as u32, c as u32)
                    .1
                    .into(),
            ),
            316 => single(crate::illager::multiplier(a, b, c, d, e)),
            317 => single(u32::from(crate::illager::forces(a, b, c, d)).into()),
            318 => single(crate::illager::mark(a, b, c)),
            319 => single(u32::from(crate::illager::active(a as u64, b as u64, c != 0.)).into()),
            320 => single(crate::illager::power(a, b)),
            321 => single(crate::ocean::root(a, b, c)),
            322 => single(crate::ocean::stack(a as u32, b)),
            323 => single(crate::ocean::supply(a, b, c, d, e)),
            324 => single(crate::ocean::cost(a, b != 0., c)),
            325 => single(u32::from(crate::ocean::tide(a as u64, b as u32, c as u32)).into()),
            326 => single(crate::ocean::loss(a, b, c)),
            327 => single(crate::ocean::period(a as u32, b).into()),
            328 => single(crate::ocean::share(a, b, c as u32)),
            329 => single(crate::ocean::charges(a, b).into()),
            330 => single(crate::ocean::mitigate(a, b)),
            331 => single(crate::ocean::multiplier(a, b, c)),
            332 => single(crate::army::rank(a as u32, b as u32, c as u32, d as u32).into()),
            333 => single(crate::army::gain(a).into()),
            334 => single(crate::army::service(a as i32, b as i32).into()),
            335 => single(crate::army::damage(a, b, c)),
            336 => single(crate::army::medal(a, b, c)),
            337 => single(crate::army::guard(a, b)),
            338 => single(crate::army::power(a, b)),
            339 => single(crate::army::refund(a, b)),
            340 => single(u32::from(crate::army::within(a, b, c)).into()),
            341 => single(crate::army::advance(a as i32, b as i32).into()),
            342 => single(u32::from(crate::army::ticket(a != 0., b as i32, c as i32)).into()),
            343 => single(crate::dreams::stack(a as u32, b as u32, c as u32).into()),
            344 => single(u32::from(crate::dreams::wake(a, b, c)).into()),
            345 => single(crate::dreams::effect(a as u32, b, c)),
            346 => single(crate::dreams::bonus(a, b)),
            347 => single(crate::dreams::power(a, b)),
            348 => single(crate::dreams::guard(a, b)),
            349 => single(u32::from(crate::dreams::due(a as u32, b as u32)).into()),
            350 => single(crate::dreams::absorb(a, b)),
            351 => single(crate::dreams::attack(a, b)),
            352 => single(crate::dreams::execute(a)),
            353 => single(crate::fox::absorb(a, b, c, d, e)),
            354 => single(crate::fox::resolve(a, b, c, d, e)),
            355 => single(crate::fox::post(a as u32, b, c)),
            356 => single(crate::fox::focus(a as u32, b, c)),
            357 => single(crate::fox::mitigate(a, b, c)),
            358 => single(crate::fox::recoil(a, b, c, d)),
            359 => single(crate::fox::heal(a, b, c, d, e)),
            360 => single(crate::fox::growth(a as i32, b)),
            361 => single(crate::fox::armor(a as i32, b as i32).into()),
            362 => single(crate::fox::echo(a as u32, b as u32, c)),
            363 => single(u32::from(crate::fox::broken(a, b, c)).into()),
            364 => single(crate::fox::scale(a, b)),
            365 => {
                single(crate::developer::milestone(a as u32, b as u32, c as u32, d as u32).into())
            }
            366 => single(crate::developer::patch(a, b, c, d)),
            367 => single(crate::developer::drop_amount(a, b as u32)),
            368 => single(crate::developer::max_hp(a, b, c, d, e)),
            369 => single(crate::developer::range(a, b, c, d, e)),
            370 => single(crate::developer::interval(a, b, c, d, e, f, g as u32).into()),
            371 => single(crate::developer::damage(a, b, c, d, e)),
            372 => single(crate::developer::conditional(a, b)),
            373 => single(crate::developer::variance(a, b)),
            374 => single(crate::developer::overflow(a, b, c, d)),
            375 => single(crate::developer::mitigate(a, b)),
            376 => single(u32::from(crate::developer::collect(a, b, c, d)).into()),
            377 => single(crate::developer::chance(a as u32, b)),
            378 => single(crate::developer::scale(a, b)),
            379 => single(crate::developer::aggro(a, b, c, d, e)),
            380 => single(crate::legion::delay(a as u32, b as u32, c as u32).into()),
            381 => single(crate::legion::scale(a, b)),
            382 => single(crate::legion::health(a, b)),
            383 => single(crate::legion::period(a, b).into()),
            384 => single(crate::legion::priority(a, b)),
            385 => single(crate::legion::power(a as u32, b)),
            386 => single(crate::legion::haste(a, b).into()),
            387 => single(crate::legion::stack(a as u32, b as u32).into()),
            388 => single(crate::legion::rescue(a, b, c)),
            389 => single(crate::legion::proportion(a, b, c)),
            390 => single(crate::legion::outgoing(a, b, c)),
            391 => single(crate::legion::visual(a, b as u32, c)),
            392 => single(u32::from(crate::legion::inside(a, b, c, d)).into()),
            393 => single(crate::legion::factor(a, b)),
            394 => single(crate::pirate::scale(a, b)),
            395 => single(crate::pirate::spend(a, b, c)),
            396 => single(crate::pirate::wound(a, b, c)),
            397 => single(crate::pirate::period(a, b, c, d).into()),
            398 => single(crate::pirate::wealth(a, b, c)),
            399 => single(crate::pirate::reach(a, b)),
            400 => single(crate::pirate::cash(a, b)),
            401 => single(crate::pirate::guard(a, b, c)),
            402 => single(crate::pirate::distance(a, b, c)),
            403 => single(crate::pirate::rounds(a as i32, b as i32, c as i32).into()),
            404 => single(crate::pirate::scale(a, b)),
            405 => single(crate::pirate::left(a as u32, b as u32).into()),
            406 => single(crate::agency::boost(a, b)),
            407 => single(crate::agency::block(a, b, c)),
            408 => single(crate::agency::interval(a, b).into()),
            409 => single(crate::agency::movement(a, b)),
            410 => single(crate::agency::optics(a, b)),
            411 => single(crate::agency::splash(a, b)),
            412 => single(crate::agency::survival(a, b, c, d)),
            413 => single(crate::agency::stack(a, b)),
            414 => single(crate::agency::density(a, b, c)),
            415 => single(crate::agency::carry(a, b, c)),
            416 => single(crate::agency::slow(a, b, c)),
            417 => single(f64::from(crate::agency::cross(a, b, c, d))),
            418 => single(crate::agency::distance(a, b, c)),
            419 => single(crate::agency::extra(a as i32).into()),
            420 => single(crate::engineer::boost(a, b, c)),
            421 => single(crate::engineer::plate(a, b)),
            422 => single(crate::engineer::shot(a, b, c)),
            423 => single(crate::engineer::guard(a, b, c)),
            424 => single(crate::engineer::slime(a, b, c, d)),
            425 => single(crate::engineer::extra(a as u32, b as u32, c as u32).into()),
            426 => single(crate::engineer::mitigate(a, b)),
            427 => single(crate::engineer::step(a, b)),
            428 => single(crate::engineer::distance(a, b)),
            429 => single(crate::engineer::fire(a, b, c, d)),
            430 => single(crate::engineer::scale(a, b)),
            431 => single(crate::engineer::due(a, b, c)),
            432 => single(crate::engineer::square(a)),
            433 => single(crate::hero::gain(a, b)),
            434 => single(crate::hero::focus(a, b, c)),
            435 => single(crate::hero::absorb(a, b, c, d)),
            436 => single(crate::hero::vital(a, b, c)),
            437 => single(crate::hero::fraction(a, b)),
            438 => single(crate::hero::interval(a as i32, b as i32).into()),
            439 => single(crate::hero::edge(a, b, c)),
            440 => single(crate::hero::extra(a, b, c, d)),
            441 => single(crate::hero::scale(a, b)),
            442 => single(crate::hero::pierce(a, b, c, d)),
            443 => single(f64::from(crate::hero::along(a, b, c, d))),
            444 => single(crate::hero::distance(a, b, c)),
            445 => single(crate::hero::share(a, b)),
            446 => single(crate::hero::square(a)),
            447 => single(crate::hero::boost(a, b)),
            448 => single(crate::plant::bounded(a, b, c)),
            449 => single(crate::plant::field(a, b, c)),
            450 => single(crate::plant::outgoing(a, b, c, d)),
            451 => single(crate::plant::thorn(a, b, c)),
            452 => single(crate::plant::lost(a, b)),
            453 => single(crate::plant::haste(a, b, c)),
            454 => single(crate::plant::burn(a, b, c)),
            455 => single(crate::plant::scale(a, b)),
            456 => single(crate::plant::blast(a, b, c, d, e, f)),
            457 => single(crate::plant::step(a, b)),
            458 => single(crate::plant::overlap(a, b)),
            459 => single(crate::plant::square(a)),
            460 => single(crate::plant::boost(a, b)),
            461 => single(crate::plant::crit(a, b, c)),
            462 => single(crate::plant::pool(a, b, c)),
            463 => single(crate::boss::damage(a, b, c, d != 0.0, e)),
            464 => single(crate::blueprint::hit(a, [b, c, d, e], [f, g, h], [i, j, k])),
            465 => single(crate::blueprint::focus(a, b, c)),
            466 => single(crate::blueprint::frenzy(a, b, c).into()),
            467 => single(crate::blueprint::guard(a, b, c)),
            468 => single(crate::blueprint::poison(a, b, c as i32, d as i32)),
            469 => single(crate::blueprint::push(a, b, c)),
            470 => single(a * b),
            471 => single(f64::from(a < b)),
            472 => single((a as i32).wrapping_add(1).min(b as i32).into()),
            473 => single(f64::from(a >= b)),
            474 => single(f64::from(crate::blueprint::prefer(a, b, c, d))),
            475 => crate::monster_ai::decide(&self.args)?,
            476 => crate::monster_ai::travel(&self.args)?,
            _ => return None,
        };
        // Java's forced kill uses Double.MAX_VALUE. Multiplication by 100 may
        // overflow the attempted damage, but applied damage and HP stay bounded.
        if self.op == 1 && value[0] == f64::INFINITY && value[1..].iter().all(|v| v.is_finite()) {
            return Some(value);
        }
        value.iter().all(|x| x.is_finite()).then_some(value)
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn semion_combat_abi() -> i32 {
    40
}

/// # Safety
/// Input, output and positions are distinct aligned arrays of count rows. Path references
/// path_count initialized points. The caller owns all buffers until the return.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn semion_lane_step(
    input: *const Input,
    output: *mut Output,
    count: i32,
    positions: *mut crate::lane::Location,
    path: *const crate::spatial::Position,
    path_count: i32,
) -> i32 {
    if !(1..=4096).contains(&count)
        || !(2..=4096).contains(&path_count)
        || positions.is_null()
        || !positions.is_aligned()
        || path.is_null()
        || !path.is_aligned()
    {
        return -1;
    }
    let result = unsafe { semion_combat_batch(input, output, count) };
    if result != 0 {
        return result;
    }
    catch_unwind(|| {
        let path = unsafe { std::slice::from_raw_parts(path, path_count as usize) };
        let rows = unsafe { std::slice::from_raw_parts_mut(positions, count as usize) };
        if crate::lane::project(path, rows) {
            0
        } else {
            -3
        }
    })
    .unwrap_or(-2)
}

/// # Safety
/// Both pointers must refer to separate, aligned, initialized arrays of at least
/// `count` records. Output must be exclusively owned during the call.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn semion_combat_batch(
    input: *const Input,
    output: *mut Output,
    count: i32,
) -> i32 {
    if !(1..=65536).contains(&count)
        || input.is_null()
        || output.is_null()
        || !input.is_aligned()
        || !output.is_aligned()
    {
        return -1;
    }
    catch_unwind(|| {
        // SAFETY: the Java bridge allocates both segments and bounds the count.
        let commands = unsafe { std::slice::from_raw_parts(input, count as usize) };
        let results = unsafe { std::slice::from_raw_parts_mut(output, count as usize) };
        if (101..200).contains(&commands[0].op) {
            return if crate::lifecycle::evaluate(commands, results) {
                0
            } else {
                -4
            };
        }
        if commands[0].op == 43 {
            if count > 1024 {
                return -1;
            }
            let mut board = Vec::with_capacity(count as usize);
            for (index, command) in commands.iter().enumerate() {
                if command.op != 43 {
                    return index as i32 + 1;
                }
                let Some(tower) = crate::augment::Placement::decode(&command.args) else {
                    return index as i32 + 1;
                };
                board.push(tower);
            }
            crate::augment::formations(&board, results);
            return 0;
        }
        for (idx, (cmd, slot)) in commands.iter().zip(results).enumerate() {
            let Some(value) = cmd.evaluate() else {
                return idx as i32 + 1;
            };
            *slot = value;
        }
        0
    })
    .unwrap_or(-2)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn round_barrier_forced_kill() {
        let hit = Input {
            op: 1,
            args: [
                0.0,
                f64::MAX,
                0.0,
                0.0,
                0.0,
                0.0,
                100.0,
                100.0,
                0.0,
                0.0,
                0.0,
            ],
        };
        assert_eq!(hit.evaluate(), Some([f64::INFINITY, 100.0, 0.0, 0.0]));
    }

    #[test]
    fn rejects_invalid_frames() {
        let bad = Input {
            op: 0,
            args: [0.0; 11],
        };
        let mut out = [0.0; 4];
        unsafe {
            assert_eq!(semion_combat_batch(&bad, &mut out, 0), -1);
            assert_eq!(semion_combat_batch(&bad, &mut out, 1), 1);
            assert_eq!(semion_combat_batch(std::ptr::null(), &mut out, 1), -1);
        }
    }
}
