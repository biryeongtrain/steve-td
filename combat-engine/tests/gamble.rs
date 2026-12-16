use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::gamble::{
    self, Account, DICE, Form, Poker, Profile, SLOTS, Seed, Support, TABLE,
};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn actor(id: u64, x: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position { x, y: 0., z: 0. },
        stats: Stats {
            health: 110.,
            range: 6.5,
            damage: 5.,
            interval: 13,
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        reward: 1,
        abilities: Abilities::default(),
    }
}

fn profile(seed: u64) -> Profile {
    Profile {
        magic: 5.,
        splash: 2.5,
        splash_ratio: 0.6,
        seed: Seed::from_bits(seed),
        score_cap: 500.,
        rates: [5., 0.5, 0.05],
        win: 70.,
        loss: 40.,
        compound: 10,
        failure_factor: 1.,
        reverse_chance: -1.,
        insurance_chance: 0.25,
        insurance_fraction: 0.2,
        king_threshold: 400.,
        dark_threshold: 200.,
        king: Form {
            hp: 400.,
            damage: 20.,
            magic: 20.,
            range: 7.5,
            interval: 8,
            splash: 3.,
        },
        dark: Form {
            hp: 440.,
            damage: 22.,
            magic: 22.,
            range: 8.,
            interval: 8,
            splash: 3.25,
        },
        ..Default::default()
    }
}

#[test]
fn poker_counts_cover_every_combination_and_wager_boundary() {
    let mut counts = [0; 6];
    for a in 0..52 {
        for b in a + 1..52 {
            for c in b + 1..52 {
                let (kind, score) = gamble::poker_value(a, b, c);
                assert_eq!((kind, score), gamble::poker_value(c, b, a));
                counts[kind as usize] += 1;
            }
        }
    }
    assert_eq!(counts, [16440, 3744, 1096, 720, 52, 48]);
    assert_eq!(gamble::poker_value(12, 0, 1), (5, 60));
    assert_eq!(
        gamble::poker_health(27., 200., 170. / 3., 620., 1170.),
        124.
    );
}

#[test]
fn insurance_cap_and_both_promotions_retain_fixed_deltas() {
    let base = actor(1, 0., false).stats;
    let mut p = profile(12);
    p.plan = 1 | (2 << 3);
    let (account, _, _) = p.prepare(base);
    assert!(account.insured);
    assert_eq!((account.score, account.bets), (30., 2));
    assert!(account.deltas.iter().any(|d| *d < 0.));
    p.plan = 1;
    p.start = Account {
        score: 330.,
        deltas: [25., 1., 0.5, 2.],
        ..Default::default()
    };
    let (account, form, status) = p.prepare(base);
    assert_eq!(
        (status, account.score, account.deltas, form.hp),
        (1, 400., [25., 1., 0.5, 2.], 400.)
    );
    p.plan = 2;
    p.start.score = -160.;
    let (account, form, status) = p.prepare(base);
    assert_eq!((status, account.score, form.damage), (2, -200., 22.));
    p.start.score = 500.;
    assert_eq!(p.prepare(base).0, p.start);
    assert!(!gamble::valid_plan(5.));
    assert!(!gamble::valid_plan(8.));
    assert!(gamble::valid_plan(1. + 2. * 8. + 3. * 64. + 4. * 512.));
}

#[test]
fn all_in_insurance_reversal_and_retries_leave_shared_rng_in_sequence() {
    let mut p = profile(0);
    p.plan = 2;
    p.failure_factor = 2.;
    p.reverse_chance = 1.;
    p.max_charges = 3;
    p.attempts = 3;
    p.penalty = 3.;
    let base = actor(1, 0., false).stats;
    let failed = (0..1000)
        .find_map(|seed| {
            p.seed = Seed::from_bits(seed);
            let s = p.prepare(base).0;
            (s.bets == 3 && s.charges == 0).then_some(s)
        })
        .unwrap();
    assert_eq!(failed.score, -243.);
    assert!(failed.deltas.iter().all(|d| *d >= 0.));
    let mut s = p.start;
    s.charges = 3;
    p.start = s;
    p.plan = 1;
    p.seed = Seed::from_bits(0);
    let won = p.prepare(base).0;
    assert_eq!((won.score, won.charges, won.bets), (70., 3, 1));
}

#[test]
fn spectator_cap_uses_score_before_range_and_does_not_reassign_after_death() {
    let mut w = Battle::default();
    let low = w.spawn(actor(1, 1., false));
    *w.gamble(low) = profile(1);
    let high = w.spawn(actor(2, 5., false));
    *w.gamble(high) = profile(2);
    w.gamble(high).start.score = 300.;
    let foreign = w.spawn(actor(3, 0., false));
    *w.gamble(foreign) = profile(3);
    w.gamble(foreign).owner = 1;
    let mut sources = Vec::new();
    for n in 0..4 {
        let i = w.spawn(actor(n + 4, n as f64 * 0.1, false));
        *w.gamble(i) = Profile {
            role: SLOTS,
            seed: Seed::from_bits(55),
            support: Support {
                slot_health: 25.,
                links: 3,
                active: true,
                diamond: 30,
                ..Default::default()
            },
            ..Default::default()
        };
        sources.push(i);
    }
    w.step();
    for i in &sources {
        assert_eq!(w.gamble_state(*i).diamonds, 30);
    }
    assert_eq!(w.hp(high), 485.);
    assert_eq!(w.hp(low), 235.);
    assert_eq!(w.hp(foreign), 110.);
    let mut attacker = actor(9, 0., true);
    attacker.stats.damage = 1000.;
    let j = w.spawn(attacker);
    w.set_forced(j, Some(sources[0]));
    w.step();
    assert_eq!(w.gamble_state(high).links, 2);
    assert_eq!(w.hp(high), 360.);
    assert_eq!(w.hp(low), 235.);
}

#[test]
fn simultaneous_chance_sources_insurance_and_replay_reset() {
    let mut w = Battle::default();
    let i = w.spawn(actor(1, 0., false));
    *w.gamble(i) = profile(1);
    let d = w.spawn(actor(2, 1., false));
    *w.gamble(d) = Profile {
        role: DICE,
        seed: Seed::from_bits(0),
        support: Support {
            minimum: 1,
            opposite: 0.5,
            power: 2.,
            positive: [0.25, 2.5, 2.5, 25.],
            negative: [0.25, 1., 2.5, 25.],
            ..Default::default()
        },
        ..Default::default()
    };
    w.step();
    assert_eq!(w.gamble_state(d).face, 1);
    assert_eq!(w.gamble_state(d).links, 1);
    assert_eq!(w.gamble_state(d).range, 0.);
    w.reset();
    let i = w.spawn(actor(1, 0., false));
    *w.gamble(i) = profile(1);
    w.step();
    let s = w.gamble_state(i);
    assert_eq!(
        (s.range, s.physical, s.magic, s.regen, s.charges),
        (6.5, 5., 5., 0., 0)
    );
}

#[test]
fn bust_never_triggers_death_and_paid_debuff_expires_exactly() {
    for (seed, mask) in [(2, 0), (385, 7)] {
        let mut w = Battle::default();
        let i = w.spawn(actor(1, 0., false));
        *w.gamble(i) = Profile {
            role: TABLE,
            seed: Seed::from_bits(seed),
            poker: Poker {
                wager: 1000,
                divisor: 170. / 3.,
                min_bonus: 620.,
                max_bonus: 1170.,
                special_threshold: 50000.,
                death_radius: 2.5,
                upgraded_ratio: 0.1,
                debuff_ticks: 160,
                debuff: 0.2,
                ..Default::default()
            },
            ..Default::default()
        };
        let mut attacker = actor(2, 1., true);
        attacker.stats.damage = 2000.;
        attacker.stats.health = 5000.;
        let j = w.spawn(attacker);
        w.step();
        assert_eq!(w.gamble_state(i).debuffs, mask);
        if seed == 2 {
            assert_eq!(w.hp(j), 5000.);
            assert!(w.events.iter().all(|e| !matches!(e, Event::Death { .. })));
        } else {
            assert_eq!(w.hp(j), 4872.);
            for _ in 0..159 {
                w.step();
            }
            assert_eq!(w.gamble_state(j).armor, 0.2);
            w.step();
            assert_eq!(w.gamble_state(j).armor, 0.);
        }
    }
}
