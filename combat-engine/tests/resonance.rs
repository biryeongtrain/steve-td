use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::resonance::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn spawn(w: &mut Battle, id: u64, x: f64, monster: bool, hp: f64) -> usize {
    w.spawn(Unit {
        id,
        uuid: id.into(),
        monster,
        lane: 1,
        position: Position {
            x,
            ..Default::default()
        },
        stats: Stats {
            health: hp,
            damage: 10.,
            interval: 1,
            range: 8.,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    })
}

fn base(role: u8) -> Profile {
    Profile {
        role,
        range: 1.,
        limit: 6,
        cap: 3,
        first: 1,
        second: 3,
        third: 5,
        strike: 2.5,
        strike_every: 2,
        focus1: 0.2,
        focus2: 0.6,
        focus3: 0.8,
        damage2: 0.4,
        damage3: 0.8,
        bloom_range: 1.,
        bloom_aura2: 0.25,
        bloom_aura3: 0.5,
        reduce3: 0.4,
        bloom_every: 3,
        protect: 0.15,
        protect_ticks: 3,
        bloom_radius: 2.,
        heal: 0.6,
        ice1: 0.15,
        ice2: 0.3,
        ice3: 0.4,
        fatigue3: 0.4,
        ice_range: 1.,
        ice_aura2: 0.5,
        ice_aura3: 1.5,
        ice_duration3: 50,
        ice_every: 2,
        ice_damage: 0.6,
        ice_radius: 1.75,
        pulse_fatigue: 0.75,
        pulse_slow: 0.75,
        pulse_ticks: 60,
        splash2: 0.5,
        splash3: 1.,
        radius2: 1.25,
        radius3: 1.25,
        wave_radius: 1.5,
        wave_damage: 2.,
        wave_every: 2,
        ..Default::default()
    }
}
fn tower(w: &mut Battle, id: u64, role: u8, x: i32) -> usize {
    let i = spawn(w, id, x.into(), false, 100.);
    *w.resonance(i) = Profile {
        order: i as u32,
        x,
        ..base(role)
    };
    i
}
fn core(w: &mut Battle, role: u8) -> usize {
    let i = tower(w, 1, role, 0);
    for n in 0..5 {
        let other = tower(w, n + 2, if role == FOCUS { WAVE } else { FOCUS }, 1);
        w.sleep(other, 500);
    }
    i
}
fn enemy(w: &mut Battle, id: u64, x: f64) -> usize {
    let j = spawn(w, id, x, true, 1000.);
    w.sleep(j, 500);
    j
}

#[test]
fn remote_uses_chebyshev_distance_and_does_not_recalculate_on_death() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, FOCUS, 0);
    *w.resonance(i) = Profile {
        remote: true,
        remote_range: 3.,
        required: 3,
        health_bonus: 0.5,
        damage_bonus: 0.5,
        initial: 80.,
        ..base(FOCUS)
    };
    let j = tower(&mut w, 2, WAVE, 3);
    w.resonance(j).z = -3;
    w.resonance(j).y = 3;
    w.resonance(j).initial = 5.;
    tower(&mut w, 3, FROST, -3);
    tower(&mut w, 4, AMPLIFY, 1);
    tower(&mut w, 5, WAVE, 4);
    let other = tower(&mut w, 6, AMPLIFY, 0);
    w.resonance(other).player = 1;
    let m = spawn(&mut w, 7, 1., true, 10000.);
    w.set_forced(m, Some(j));
    w.step();
    assert_eq!(w.hp(j), 0.);
    assert_eq!(
        (w.resonance_state(i).links, w.resonance_state(i).level),
        (3, 2)
    );
    assert_eq!(w.hp(i), 120.);
    assert_eq!(w.effective_max_health(i), 150.);
    w.sleep(m, 10);
    w.step();
    assert_eq!(w.resonance_state(i).links, 3);
    assert_eq!(w.effective_max_health(i), 150.);
}

#[test]
fn only_least_connected_per_owner_gets_one_new_link() {
    let mut w = Battle::default();
    for (n, (role, x)) in [(FOCUS, 0), (WAVE, 5), (AMPLIFY, 6), (FROST, 7), (FOCUS, -8)]
        .into_iter()
        .enumerate()
    {
        let i = tower(&mut w, n as u64 + 1, role, x);
        w.resonance(i).friend = true;
    }
    w.resonance(4).order = 99;
    w.step();
    assert_eq!(w.resonance_state(0).friend, Some(2));
    assert_eq!(w.resonance_state(0).links, 1);
    assert_eq!(w.resonance_state(4).friend, None);
    w.step();
    assert_eq!(w.resonance_state(0).links, 1);
    w.reset();
    let lone = tower(&mut w, 1, FOCUS, 0);
    w.step();
    assert_eq!(w.resonance_state(lone).links, 0);
}

#[test]
fn never_links_to_same_aspect_or_an_existing_friend() {
    let mut w = Battle::default();
    let a = tower(&mut w, 1, FOCUS, 0);
    w.resonance(a).friend = true;
    tower(&mut w, 2, FOCUS, 1);
    tower(&mut w, 3, WAVE, 1);
    w.step();
    assert_eq!(w.resonance_state(a).friend, None);
    assert_eq!(w.resonance_state(a).links, 1);
}

#[test]
fn cycle_prioritizes_level_then_order_and_does_not_charge_harmony() {
    let mut w = Battle::default();
    let i = core(&mut w, FOCUS);
    for k in 0..6 {
        let p = w.resonance(k);
        p.period = 1;
        p.maximum = 1;
        p.harmony_every = 2;
        p.harmony_radius = 2.;
        p.harmony_ratio = 2.;
        p.harmony_limit = 1;
    }
    let j = enemy(&mut w, 9, 2.);
    w.step();
    let s = w.resonance_state(i);
    assert_eq!((s.pulse, s.harmony, s.cycles), (0, 1, 1));
    assert_eq!(w.resonance_state(1).cycle, 1);
    assert_eq!(w.resonance_state(1).cycles, 0);
    assert_eq!(w.hp(j), 1000. - 18. - 18. - 45.);
    w.step();
    assert_eq!(w.resonance_state(i).bursts, 1);
    assert_eq!(w.hp(j), 802.);
}

#[test]
fn wave_splash_omits_primary_but_pulse_includes_it_and_harmony_limits_nearest() {
    let mut w = Battle::default();
    let i = core(&mut w, WAVE);
    let p = w.resonance(i);
    p.harmony_every = 2;
    p.harmony_radius = 4.;
    p.harmony_ratio = 2.;
    p.harmony_limit = 2;
    let j = enemy(&mut w, 9, 2.);
    let far = enemy(&mut w, 10, 4.);
    let near = enemy(&mut w, 11, 3.);
    w.set_forced(i, Some(j));
    w.step();
    assert_eq!((w.hp(j), w.hp(near), w.hp(far)), (990., 990., 1000.));
    w.step();
    assert_eq!((w.hp(j), w.hp(near), w.hp(far)), (940., 940., 1000.));
}

#[test]
fn frost_aura_only_applies_to_allies_and_stronger_pulse_expires() {
    let mut w = Battle::default();
    let i = core(&mut w, FROST);
    w.sleep(1, 0);
    let j = enemy(&mut w, 9, 2.);
    let near = enemy(&mut w, 10, 3.);
    w.set_forced(i, Some(j));
    w.set_forced(1, Some(j));
    w.step();
    assert_eq!(w.resonance_state(i).aura_damage, 0.);
    assert_eq!(w.resonance_state(1).aura_damage, 1.5);
    assert_eq!(w.hp(j), 965.);
    w.step();
    assert_eq!(w.resonance_state(j).fatigue, 0.75);
    assert_eq!(w.slow(near), 0.75);
    assert_eq!(w.hp(near), 994.);
    w.sleep(i, 100);
    w.sleep(1, 100);
    for _ in 0..60 {
        w.step();
    }
    assert_eq!(w.slow(near), 0.);
    assert_eq!(w.resonance_state(j).fatigue, 0.);
}

#[test]
fn bloom_protection_heals_self_and_same_owner_then_applies_both_reductions() {
    let mut w = Battle::default();
    let i = core(&mut w, AMPLIFY);
    w.resonance(i).initial = 60.;
    w.resonance(i).initial_pulse = 2;
    w.resonance(1).initial = 50.;
    let other = tower(&mut w, 7, FOCUS, 1);
    w.resonance(other).player = 2;
    w.resonance(other).initial = 50.;
    let j = spawn(&mut w, 10, 2., true, 1000.);
    w.set_forced(j, Some(i));
    w.step();
    assert_eq!(w.hp(i), f64::from(66.0_f32 - 5.1_f32));
    assert_eq!(w.hp(1), 56.);
    assert_eq!(w.hp(other), 50.);
    assert_eq!(w.resonance_state(1).protect, 0.15);
    assert_eq!(w.resonance_state(1).aura_speed, 0.5);
    assert_eq!(w.resonance_state(i).aura_speed, 0.);
}
