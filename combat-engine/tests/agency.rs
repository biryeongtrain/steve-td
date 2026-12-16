use semion_combat::agency::*;
use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
fn add(w: &mut Battle, id: u64, x: f64, hp: f64, damage: f64, monster: bool) -> usize {
    w.spawn(Unit {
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
            damage,
            interval: 1,
            range: 8.,
            priority: 1.,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    })
}
fn agent(w: &mut Battle, id: u64, role: u32, link: u32, copy: bool) -> usize {
    let i = add(w, id, 0., 100., 10., false);
    *w.agency(i) = Profile {
        role,
        owner: 1,
        link,
        copy,
        start: 100.,
        guard_cap: 0.65,
        slow_cap: 0.6,
        survivor_cap: 1,
        ..Default::default()
    };
    i
}
fn foe(w: &mut Battle, id: u64, x: f64, progress: f64) -> usize {
    let j = add(w, id, x, 1000., 0., true);
    w.agency_enemy(j, progress, 0, j as u32);
    w.sleep(j, 1000);
    j
}
#[test]
fn combat_uses_progress_and_only_copies_refresh_return() {
    let mut w = Battle::default();
    let i = agent(&mut w, 1, COMBAT, 1, true);
    let p = w.agency(i);
    p.optics = 1.;
    p.opening = 0.6;
    p.duration = 2;
    p.far = 20.;
    let j = foe(&mut w, 2, 1., 0.1);
    let l = foe(&mut w, 3, 3., 0.9);
    w.step();
    assert_eq!(
        (w.hp(j), w.hp(l), w.agency_state(i).range),
        (1000., 984., 20.)
    );
    w.step();
    assert_eq!((w.hp(l), w.agency_state(i).range), (974., 9.));
}
#[test]
fn suppression_ranks_by_progress_then_uuid_and_counts_primary() {
    let mut w = Battle::default();
    let i = agent(&mut w, 1, SUPPRESSION, 1, false);
    let p = w.agency(i);
    p.radius = 2.;
    p.limit = 2;
    p.slow = 0.2;
    p.ratio = 0.5;
    p.dense_radius = 1.;
    p.dense = 0.1;
    p.dense_cap = 0.3;
    let j = foe(&mut w, 2, 1., 0.2);
    let l = foe(&mut w, 5, 1.2, 0.6);
    let t = foe(&mut w, 4, 1.3, 0.6);
    w.set_forced(i, Some(j));
    w.step();
    assert_eq!((w.hp(j), w.hp(l), w.hp(t)), (988., 1000., 994.));
    assert_eq!(
        (w.agency_state(t).fatigue, w.slow(t), w.slow(l)),
        (0.2, 0.2, 0.)
    );
    w.sleep(i, 80);
    for _ in 0..40 {
        w.step()
    }
    assert_eq!(w.agency_state(t).fatigue, 0.);
}
#[test]
fn linked_hits_respect_clock_window_and_root_cooldown() {
    let mut w = Battle::default();
    let a = agent(&mut w, 1, COMBAT, 1, false);
    let b = agent(&mut w, 2, COMBAT, 1, true);
    for i in [a, b] {
        let p = w.agency(i);
        p.root = 2;
        p.window = 1;
        p.cooldown = 4;
    }
    let j = foe(&mut w, 9, 1., 0.1);
    for (time, roots, rooted) in [(0, 1, 1), (1, 1, 1), (2, 1, 0), (4, 2, 1)] {
        w.agency_clock(a, time);
        w.agency_clock(b, time);
        w.step();
        assert_eq!(
            (w.agency_state(a).roots, w.agency_state(j).rooted),
            (roots, rooted)
        );
    }
}
#[test]
fn lethal_rewind_revives_only_the_snapshot_group_once() {
    let mut w = Battle::default();
    let i = agent(&mut w, 1, COMBAT, 1, false);
    w.agency(i).rewind = true;
    let b = agent(&mut w, 2, COMBAT, 1, true);
    w.agency(b).start = 63.;
    let c = agent(&mut w, 3, COMBAT, 2, true);
    for (id, target) in [(4, b), (5, c), (6, i)] {
        let j = add(&mut w, id, 1., 2000., 400., true);
        w.set_forced(j, Some(target));
    }
    w.step();
    assert_eq!(
        (w.hp(i), w.hp(b), w.hp(c), w.agency_state(i).loop_used),
        (100., 63., 0., 1)
    );
    w.step();
    assert_eq!((w.hp(i), w.hp(b)), (0., 0.));
}
#[test]
fn rescue_is_multiplicative_after_guard_and_carry_is_capped() {
    let mut w = Battle::default();
    let i = agent(&mut w, 1, PROTECTION, 1, false);
    let p = w.agency(i);
    p.protect = 0.25;
    p.melee = 0.25;
    p.rescue = 0.25;
    p.medic = 0.08;
    agent(&mut w, 2, PROTECTION, 1, true);
    let j = add(&mut w, 3, 1., 1000., 40., true);
    w.set_forced(j, Some(i));
    w.step();
    w.agency_carry(i);
    w.agency_carry(i);
    let s = w.agency_state(i);
    assert_eq!((w.hp(i), s.carry_hp, s.carry_count), (85., 93., 1));
}
#[test]
fn policies_distinguish_primary_attributes_and_saved_final_defense() {
    let p = Profile {
        role: COMBAT,
        saved: true,
        central: 0.15,
        wave: 0.08,
        income: 0.12,
        tank: 0.2,
        swarm: 0.3,
        siege: 0.4,
        high: 0.15,
        execution: 0.20,
        leader_hp: 0.05,
        armor: 0.1,
        leader_speed: 0.08,
        reload: 0.12,
        ..Default::default()
    };
    let enemy = Enemy {
        flags: INCOME | TANK | SWARM | SIEGE,
        ..Default::default()
    };
    assert_eq!(
        p.versus(p.bonus(0, true), enemy, 150., 500., 0),
        0.15 + 0.12 + 0.2 + 0.4 + 0.3 + 0.20 + 0.15
    );
    assert_eq!(
        p.versus(p.bonus(0, false), Enemy::default(), 151., 499., 1),
        0.08
    );
    assert_eq!(p.attack_interval(12), 10);
    assert_eq!(p.health(100.), 100. * 1.15);
}
