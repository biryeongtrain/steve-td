use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::end::{self, CORE, CRYSTAL, Profile, SHULKER, Stack};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
fn at(x: f64, z: f64) -> Position {
    Position { x, y: 0., z }
}
fn actor(id: u64, monster: bool, x: f64, hp: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        position: at(x, 0.),
        monster,
        damage_type: DamageType::Physical,
        reward: 1,
        stats: Stats {
            health: hp,
            range: if damage > 0. { 8. } else { 0. },
            damage,
            interval: 1,
            ..Default::default()
        },
        abilities: Abilities::default(),
    }
}
fn profile() -> Profile {
    Profile {
        duration: 4,
        hp_round: 0.5,
        hp_keep: 0.04,
        damage_round: 0.66,
        damage_keep: 0.04,
        complete_heal: 30.,
        pulse: 0.05,
        hp_threshold: 3000.,
        damage_threshold: 150.,
        hp_scale: 500.,
        damage_scale: 25.,
        evolve: 250.,
        dragon_damage: 0.1,
        dragon_range: 2.,
        speed_min: 1,
        speed_step: 30,
        speed_ticks: 1,
        speed_cap: 10,
        round_step: 1,
        round_ticks: 1,
        splash: [3, 35, 75, 150, 300],
        radius_step: 1.,
        radius_cap: 5.,
        splash_ratio: 0.5,
        ..Default::default()
    }
}
fn place(w: &mut Battle, id: u64, x: f64, p: Profile) -> usize {
    let (hp, dmg) = match p.kind {
        CORE => (200., 10.),
        SHULKER => (100., 5.),
        _ => (50., 20.),
    };
    let mut unit = actor(id, false, x, hp, dmg);
    if p.kind != CORE {
        unit.stats.range = 0.;
    }
    let i = w.spawn(unit);
    *w.end_tower(i) = p;
    i
}
#[test]
fn cap_preserves_java_rounding_and_partial_rollback_does_not_go_negative() {
    assert_eq!(end::scale(4831.91, 3000., 20.), 3090.5648108871796);
    assert_eq!(end::scale(200., 140., 0.), 140.);
    assert_eq!(end::scale(200., 0., 20.), 0.);
    assert_eq!(end::scale(120., 140., 20.), 120.);
    assert_eq!(end::rollback(2., 5., 0.5), 0.);
    assert_eq!(end::duration(101., 0.5), 51.);
    assert_eq!(end::reduction(90., 30., 2., 5., 3., 2., 1.), 6.);
}
#[test]
fn transfers_merge_raw_totals_do_not_heal_growth_and_only_kill_the_original_owner_donors() {
    let mut w = Battle::default();
    let core = place(&mut w, 1, 0., profile());
    let shell = Profile {
        kind: SHULKER,
        tier: 2,
        ..profile()
    };
    let a = place(&mut w, 2, 1., shell);
    let b = place(
        &mut w,
        3,
        2.,
        Profile {
            kind: CRYSTAL,
            tier: 3,
            ..profile()
        },
    );
    let foreign = place(&mut w, 4, 1., Profile { owner: 7, ..shell });
    let copy = place(
        &mut w,
        5,
        1.,
        Profile {
            temporary: true,
            ..shell
        },
    );
    for tick in 1..=3 {
        w.step();
        assert_eq!(w.end_state(a).unwrap().progress, f64::from(tick) / 4.);
        assert_eq!(w.hp(core), 200.);
        assert_eq!(w.effective_max_health(core), 200. + 13.5 * f64::from(tick));
    }
    w.step();
    let s = w.end_state(core).unwrap();
    assert_eq!((s.shulkers, s.crystals, s.completed), (2, 3, 2));
    assert!(s.dragon);
    assert_eq!(s.permanent_health, 4.);
    assert_eq!(s.permanent_damage, 0.8);
    assert_eq!(s.range, 10.);
    assert_eq!(s.splash, 1.);
    assert_eq!(w.hp(core), 254.);
    assert_eq!(
        [w.hp(a), w.hp(b), w.hp(copy), w.hp(foreign)],
        [0., 0., 100., 100.]
    );
    assert_eq!(w.end_state(a).unwrap().progress, 0.);
    w.reset();
    let next = place(
        &mut w,
        1,
        0.,
        Profile {
            shulkers: s.shulkers,
            crystals: s.crystals,
            permanent_health: s.permanent_health,
            permanent_damage: s.permanent_damage,
            ..profile()
        },
    );
    w.step();
    assert_eq!(w.hp(next), 204.);
    let future = w.end_state(next).unwrap();
    assert_eq!(
        (future.completed, future.shulkers, future.crystals),
        (0, 2, 3)
    );
    assert!(!future.dragon);
}
#[test]
fn interrupted_transfer_can_reverse_evolution_without_removing_another_sources_contribution() {
    let mut w = Battle::default();
    let core = place(
        &mut w,
        1,
        0.,
        Profile {
            evolve: 246.,
            ..profile()
        },
    );
    let shell = Profile {
        kind: SHULKER,
        tier: 3,
        ..profile()
    };
    let a = place(&mut w, 2, 1., shell);
    let b = place(&mut w, 3, 2., shell);
    let foe = w.spawn(actor(4, true, 1., 5000., 500.));
    w.sleep(foe, 1);
    w.set_forced(foe, Some(a));
    w.step();
    w.step();
    assert!(w.end_state(core).unwrap().dragon);
    assert_eq!(w.hp(a), 0.);
    w.sleep(foe, 4);
    w.step();
    assert!(!w.end_state(core).unwrap().dragon);
    assert_eq!(w.effective_max_health(core), 240.5);
    w.step();
    assert!(w.end_state(core).unwrap().dragon);
    assert_eq!(w.end_state(core).unwrap().completed, 1);
    assert_eq!(w.hp(b), 0.);
    assert_eq!(w.hp(core), 230.);
}
#[test]
fn charged_extra_magic_reuses_splash_targets_and_is_consumed_once() {
    let mut w = Battle::default();
    let i = place(
        &mut w,
        1,
        0.,
        Profile {
            per_charge: 1,
            growth: 1.5,
            duration: 1,
            ..profile()
        },
    );
    place(
        &mut w,
        2,
        3.,
        Profile {
            kind: CRYSTAL,
            tier: 3,
            ..profile()
        },
    );
    let a = w.spawn(actor(3, true, 1., 5000., 0.));
    let b = w.spawn(actor(4, true, 2., 5000., 0.));
    let outside = w.spawn(actor(5, true, 2.01, 5000., 0.));
    w.set_forced(i, Some(a));
    w.step();
    assert_eq!([w.hp(a), w.hp(b), w.hp(outside)], [4940., 4952., 5000.]);
    assert!(!w.end_state(i).unwrap().charged);
    w.step();
    assert_eq!([w.hp(a), w.hp(b), w.hp(outside)], [4916., 4940., 5000.]);
}
#[test]
fn mine_survives_core_death_and_hits_nearest_targets_after_transfer_only() {
    let mut w = Battle::default();
    let i = place(
        &mut w,
        1,
        0.,
        Profile {
            duration: 1,
            mine_radius: 3.,
            mine_ratio: 1.,
            mine_limit: 2,
            ..profile()
        },
    );
    place(
        &mut w,
        2,
        0.,
        Profile {
            kind: SHULKER,
            tier: 1,
            ..profile()
        },
    );
    let a = w.spawn(actor(3, true, 1., 5000., 1000.));
    let b = w.spawn(actor(4, true, 2., 5000., 0.));
    let c = w.spawn(actor(5, true, 2.5, 5000., 0.));
    w.set_forced(a, Some(i));
    w.sleep(i, 3);
    w.step();
    assert_eq!(w.hp(i), 0.);
    assert_eq!(w.end_state(i).unwrap().mines, 1);
    w.step();
    assert_eq!([w.hp(a), w.hp(b), w.hp(c)], [4890., 4890., 5000.]);
    assert_eq!(w.end_state(i).unwrap().mines, 0);
}
#[test]
fn breath_retargets_after_four_ticks_and_clips_the_rectangle() {
    let mut w = Battle::default();
    let i = place(
        &mut w,
        1,
        0.,
        Profile {
            evolve: 160.,
            period: 10,
            shots: 2,
            gap: 4,
            length: 12.,
            width: 3.,
            targets: 12,
            breath_ratio: 0.75,
            ..profile()
        },
    );
    let a = w.spawn(actor(2, true, 2., 5000., 0.));
    let b = w.spawn(actor(3, true, 0., 5000., 0.));
    let edge = w.spawn(actor(4, true, 0., 5000., 0.));
    let outside = w.spawn(actor(5, true, 0., 5000., 0.));
    w.relocate(b, at(-2., 0.));
    w.relocate(edge, at(12., 1.5));
    w.relocate(outside, at(12., 1.501));
    w.set_forced(i, Some(a));
    for _ in 0..10 {
        w.step();
    }
    assert_eq!(w.hp(edge), 4991.75);
    assert_eq!(w.hp(outside), 5000.);
    w.relocate(a, at(100., 0.));
    w.set_forced(i, Some(b));
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.end_state(i).unwrap().breaths, 1);
    let before = w.hp(b);
    w.step();
    assert_eq!(w.end_state(i).unwrap().breaths, 2);
    assert_eq!(before - w.hp(b), 19.25);
}
#[test]
fn frozen_twin_inherits_stacks_but_never_consumes_or_evolves() {
    let mut w = Battle::default();
    let p = Profile {
        frozen: true,
        temporary: true,
        evolve: 1.,
        stored_damage: 15.,
        crystals: 3,
        shulkers: 30,
        steal: Stack {
            step: 30,
            bonus: 0.01,
            cap: 0.1,
        },
        ..profile()
    };
    let copy = place(&mut w, 1, 0., p);
    let gift = place(
        &mut w,
        2,
        1.,
        Profile {
            kind: SHULKER,
            tier: 2,
            ..profile()
        },
    );
    for _ in 0..5 {
        w.step();
    }
    let state = w.end_state(copy).unwrap();
    assert_eq!((state.attack, state.steal, state.splash), (15., 0.01, 1.));
    assert!(!state.dragon);
    assert_eq!(w.hp(gift), 100.);
}
