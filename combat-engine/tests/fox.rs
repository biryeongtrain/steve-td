use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::fox::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn actor(id: u64, x: f64, hp: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position {
            x,
            ..Default::default()
        },
        stats: Stats {
            health: hp,
            damage: 10.,
            interval: 1,
            range: 8.,
            priority: id as f64,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    }
}

fn tower(w: &mut Battle, role: u8, player: u32) -> usize {
    let id = w.tick + 10 + u64::from(player) * 20 + u64::from(role);
    let mut a = actor(id, 0., 100., false);
    a.stats.interval = 10;
    let i = w.spawn(a);
    *w.fox(i) = Profile {
        role,
        player,
        form: 10.,
        opening: 10.,
        base_hp: 100.,
        entity_cap: 1024.,
        heal: 0.2,
        enhanced: 0.3,
        heal_cap: 2.,
        score_bonus: 0.005,
        score_cap: 2.,
        ..Default::default()
    };
    i
}
fn enemy(w: &mut Battle, id: u64, x: f64, hp: f64) -> usize {
    let j = w.spawn(actor(id, x, hp, true));
    w.sleep(j, 500);
    j
}
fn rival(w: &mut Battle, j: usize, owner: u32) {
    w.fox_rival(
        j,
        Rival {
            player: owner,
            points: 4,
            enhanced: true,
        },
    );
}
#[test]
fn owned_rival_preempts_income_and_shares_only_unspent_score() {
    let mut w = Battle::default();
    let i = tower(&mut w, BIG_GAME_TRACKER, 0);
    let p = w.fox(i);
    p.big_income = 1.;
    p.big_wave = 1.;
    p.start = 30.;
    p.multiple = 2;
    p.match_bonus = 1.;
    p.match_time = 3;
    p.match_heal = 0.3;
    p.adapt = true;
    p.damage_ratio = 0.5;
    p.damage_cap = 1.5;
    p.health_ratio = 0.2;
    p.health_cap = 1.;
    let ally = tower(&mut w, BEACON_KEEPER, 0);
    let other = tower(&mut w, BASE, 1);
    w.sleep(ally, 100);
    w.sleep(other, 100);
    let j = enemy(&mut w, 1, 1., 100.);
    w.fox_enemy(j, 1., true);
    let wrong = enemy(&mut w, 2, 2., 10.);
    rival(&mut w, wrong, 1);
    w.step();
    assert_eq!(w.hp(j), 90.);
    let r = enemy(&mut w, 3, 4., 10.);
    rival(&mut w, r, 0);
    w.ready(i);
    w.step();
    assert_eq!((w.hp(j), w.hp(wrong), w.hp(r)), (90., 10., 0.));
    let s = w.fox_state(i);
    assert_eq!((s.score, s.earned, w.fox_state(r).credited), (8, 8, 8));
    assert_eq!((s.absorbed_hp, s.absorbed_power, s.buff), (2., 5., 1.));
    assert!((w.hp(i) - 91.2).abs() < 1e-9);
    assert_eq!(
        (
            w.fox_state(ally).score,
            w.fox_state(ally).bonus,
            w.fox_state(other).score
        ),
        (8, 0.04, 0)
    );
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.fox_state(i).buff, 0.);
}
#[test]
fn dark_hero_has_no_recursive_explosion_or_credit() {
    let mut w = Battle::default();
    let i = w.spawn(actor(30, 0., 100., false));
    w.fox_ally(i, 0, 0.5, 2.);
    let a = enemy(&mut w, 1, 1., 10.);
    let b = enemy(&mut w, 2, 1.2, 4.);
    let c = enemy(&mut w, 3, 1.5, 40.);
    rival(&mut w, a, 0);
    rival(&mut w, b, 0);
    w.set_forced(i, Some(a));
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.hp(c)), (0., 0., 35.));
    assert_eq!(w.fox_state(i).explosions, 1);
    assert_eq!(w.fox_state(b).credited, 0);
}
#[test]
fn suppressed_finale_hit_credits_points_without_new_absorption() {
    let mut w = Battle::default();
    let i = tower(&mut w, BASE, 0);
    let p = w.fox(i);
    p.extra = 1;
    p.secondary = 1.;
    p.finale_duration = 20;
    p.multiple = 2;
    p.adapt = true;
    p.damage_ratio = 0.5;
    p.damage_cap = 1.5;
    let j = enemy(&mut w, 1, 1., 10.);
    rival(&mut w, j, 0);
    w.step();
    let next = enemy(&mut w, 2, 2., 100.);
    let r = enemy(&mut w, 3, 3., 10.);
    rival(&mut w, r, 0);
    w.set_forced(i, Some(next));
    w.ready(i);
    w.step();
    let s = w.fox_state(i);
    assert_eq!(
        (w.hp(next), w.hp(r), s.score, s.finale, s.absorbed_power),
        (85., 0., 12, 19, 5.)
    );
    assert_eq!(w.fox_state(r).credited, 4);
}
#[test]
fn mace_focus_cancels_on_damage_threshold_and_range_exit() {
    for hit in [false, true] {
        let mut w = Battle::default();
        let i = tower(&mut w, MACE_EXECUTIONER, 0);
        let p = w.fox(i);
        p.focus_time = 3;
        p.break_ratio = 0.2;
        let j = w.spawn(actor(1, 1., 100., true));
        w.step();
        assert_eq!((w.fox_state(i).received, w.fox_state(i).channel), (10., 3));
        if !hit {
            w.relocate(
                j,
                Position {
                    x: 12.,
                    ..Default::default()
                },
            );
        }
        w.step();
        assert_eq!((w.fox_state(i).channel, w.fox_state(i).received), (0, 0.));
        for _ in 0..3 {
            w.step();
        }
        assert_eq!((w.hp(j), w.fox_state(i).strikes), (100., 0));
    }
}
#[test]
fn sculk_selects_nearest_then_resolves_in_host_order() {
    for early in [false, true] {
        let mut w = Battle::default();
        let i = tower(&mut w, SCULK_CORE, 0);
        let p = w.fox(i);
        p.delay = 1;
        p.blast = 5.;
        p.blast_limit = 2;
        p.multiple = 2;
        p.match_time = 3;
        p.match_bonus = 1.;
        p.score_bonus = 0.;
        let a = enemy(&mut w, 1, 1., 100.);
        let r = enemy(&mut w, 2, 2., 5.);
        let far = enemy(&mut w, 3, 6., 100.);
        rival(&mut w, r, 0);
        w.fox_encounter(far, 0);
        w.fox_encounter(a, if early { 2 } else { 1 });
        w.fox_encounter(r, if early { 1 } else { 2 });
        w.step();
        w.step();
        assert_eq!(
            (w.hp(a), w.hp(r), w.hp(far)),
            (if early { 80. } else { 90. }, 0., 100.)
        );
        assert_eq!(w.fox_state(i).earned, 8);
    }
}

#[test]
fn sculk_miss_recoils_to_floor_and_never_tracks_a_moving_target() {
    let mut w = Battle::default();
    let i = tower(&mut w, SCULK_CORE, 0);
    let p = w.fox(i);
    p.delay = 2;
    p.blast = 1.;
    p.blast_limit = 3;
    p.recoil = 0.15;
    p.floor = 0.4;
    p.start = 45.;
    let j = enemy(&mut w, 1, 1., 100.);
    w.step();
    w.relocate(
        j,
        Position {
            x: 6.,
            ..Default::default()
        },
    );
    w.step();
    w.step();
    assert_eq!((w.hp(j), w.hp(i), w.fox_state(i).blasts), (100., 40., 1));
    w.ready(i);
    w.step();
    w.step();
    w.step();
    assert_eq!((w.hp(j), w.hp(i), w.fox_state(i).blasts), (90., 40., 2));
}
#[test]
fn offset_heal_tie_order_and_team_scan_expiry() {
    let mut w = Battle::default();
    let i = tower(&mut w, OMINOUS_HEXER, 0);
    let p = w.fox(i);
    p.team = true;
    p.heal_count = 1;
    p.heal_interval = 3;
    p.heal_offset = 2;
    p.heal_radius = 8.;
    p.heal_ratio = 0.1;
    p.interval = 6;
    p.scan_offset = 5;
    p.duration = 2;
    p.weaken = 0.08;
    p.fatigue = 0.3;
    p.vulnerable = 0.04;
    let a = tower(&mut w, BASE, 0);
    let b = tower(&mut w, TRACKER, 0);
    let c = tower(&mut w, BASE, 1);
    for j in [a, b, c] {
        w.fox(j).start = 40.;
    }
    w.fox(a).order = 3;
    w.fox(b).order = 1;
    let e = enemy(&mut w, 1, 2., 500.);
    w.step();
    assert_eq!(w.fox_state(i).restores, 0);
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.hp(c)), (40., 50., 40.));
    let s = w.fox_state(e);
    assert_eq!((s.weakness, s.fatigue, s.taken), (0.08, 0.3, 0.04));
    w.step();
    w.step();
    assert_eq!(w.fox_state(e).taken, 0.);
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.fox_state(i).restores), (50., 50., 2));
}
#[test]
fn crossing_virtual_health_consumes_only_the_remainder_in_float() {
    let mut w = Battle::default();
    let i = tower(&mut w, SHIELD_BEARER, 0);
    w.fox(i).entity_cap = 85.;
    w.fox(i).counter = 5.;
    w.fox(i).counter_cd = 3;
    let j = w.spawn(actor(1, 1., 100., true));
    w.step();
    assert_eq!((w.hp(i), w.hp(j)), (90., 85.));
    w.step();
    assert_eq!((w.hp(i), w.hp(j)), (80., 85.));
    assert_eq!(w.fox_state(i).shield, 2);
    w.reset();
    let slot = w.spawn(actor(3, 1., 100., false));
    assert_eq!(w.fox_state(slot).shield, 0);
}
