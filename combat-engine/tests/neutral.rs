use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::neutral::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn actor(id: u64, x: f64, monster: bool, hp: f64) -> Unit {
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
            range: 8.,
            interval: 1,
            ..Default::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 0,
    }
}
fn setup(w: &mut Battle, kind: u8) -> usize {
    let i = w.spawn(actor(1, 0., false, 100.));
    *w.neutral_tower(i) = Profile {
        kind,
        round: 5,
        previous_tier: 1,
        check: 1,
        interval: 2,
        limit: 3,
        growth: [1., 0.5, 0.15],
        ..Default::default()
    };
    i
}
fn ally(w: &mut Battle, id: u64, x: f64, kind: u32, hp: f64) -> usize {
    let i = w.spawn(actor(id, x, false, hp));
    *w.neutral_ally(i) = Ally {
        kind,
        attacker: true,
        healable: true,
        grid: [x as i32, 0, 0],
        order: i as u32,
        ..Default::default()
    };
    i
}
fn victim(w: &mut Battle, id: u64, x: f64, hp: f64) -> usize {
    let i = w.spawn(actor(id, x, true, hp));
    w.sleep(i, 500);
    w.neutral_enemy(
        i,
        Enemy {
            grounded: true,
            order: id as u32,
            ..Default::default()
        },
    );
    i
}

#[test]
fn transfer_overflow_is_lost_and_ineligible_friends_never_link() {
    let mut w = Battle::default();
    let core = setup(&mut w, BARRIER);
    w.neutral_tower(core).ratio = 0.35;
    let near = ally(&mut w, 2, 1., 1, 5000.);
    let other = ally(&mut w, 3, 1., 1, 5000.);
    w.neutral_ally(other).player = 1;
    let enemy = w.spawn(Unit {
        stats: Stats {
            health: 500.,
            damage: 1000.,
            interval: 1,
            range: 8.,
            ..Default::default()
        },
        ..actor(4, 2., true, 500.)
    });
    w.set_forced(enemy, Some(near));
    w.step();
    assert_eq!(w.hp(near), 4350.);
    assert_eq!(w.hp(core), 0.);
    assert_eq!(w.neutral_state(core).absorbed, 100.);
    assert_eq!(w.neutral_state(core).linked, 0);
    w.step();
    assert_eq!(w.hp(near), 3350.);
    assert_eq!(w.hp(other), 5000.);
}

#[test]
fn emergency_bell_breaks_ties_by_identity_and_only_heals_once() {
    let mut w = Battle::default();
    let bell = setup(&mut w, BELL);
    let p = w.neutral_tower(bell);
    p.limit = 2;
    p.ratio = 0.4;
    p.threshold = 0.4;
    p.amount = 30.;
    let first = ally(&mut w, 2, 1., 1, 100.);
    let second = ally(&mut w, 3, 2., 1, 100.);
    w.neutral_ally(second).order = 0;
    for (id, t) in [(4, first), (5, second)] {
        let mut e = actor(id, 2., true, 1000.);
        e.stats.damage = 70.;
        e.stats.interval = 100;
        let enemy = w.spawn(e);
        w.set_forced(enemy, Some(t));
    }
    w.step();
    w.step();
    assert_eq!((w.hp(first), w.hp(second)), (30., 60.));
    w.step();
    assert_eq!((w.hp(first), w.hp(second)), (60., 60.));
    for _ in 0..10 {
        w.step()
    }
    assert_eq!(w.neutral_state(bell).healed, 2);
}

#[test]
fn relay_needs_distinct_attacker_types_and_low_pressure_never_charges() {
    let mut w = Battle::default();
    let relay = setup(&mut w, RELAY);
    let p = w.neutral_tower(relay);
    p.hits = 1;
    p.ratio = 2.;
    let a = ally(&mut w, 2, 1., 5, 100.);
    let duplicate = ally(&mut w, 3, 2., 5, 100.);
    let b = ally(&mut w, 4, 3., 7, 100.);
    let target = victim(&mut w, 5, 4., 500.);
    w.neutral_enemy(
        target,
        Enemy {
            low: true,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.neutral_state(relay).generated, 0);
    assert_eq!(w.hp(target), 470.);
    w.neutral_enemy(target, Enemy::default());
    w.step();
    assert_eq!(w.hp(target), 420.);
    let s = w.neutral_state(relay);
    assert_eq!((s.linked, s.triggered, s.generated), (2, 1, 2));
    let enemy = w.spawn(Unit {
        stats: Stats {
            health: 100.,
            damage: 500.,
            range: 8.,
            interval: 1,
            ..Default::default()
        },
        ..actor(6, 1., true, 100.)
    });
    w.set_forced(enemy, Some(b));
    w.step();
    assert_eq!(w.neutral_state(relay).linked, 0);
    assert_eq!(w.hp(a), 100.);
    assert_eq!(w.hp(duplicate), 100.);
}

#[test]
fn counter_advances_when_empty_pauses_on_stealth_and_waits_for_real_damage() {
    let mut w = Battle::default();
    let post = setup(&mut w, POST);
    w.neutral_tower(post).amount = 20.;
    w.step();
    let foe = victim(&mut w, 2, 2., 100.);
    w.set_flags(foe, true, false);
    w.step();
    assert_eq!(w.neutral_state(post).idle, 0);
    w.neutral_enemy(
        foe,
        Enemy {
            proxy: true,
            ..Default::default()
        },
    );
    for _ in 0..5 {
        w.step();
    }
    assert_eq!(w.neutral_state(post).charges, 2);
    w.neutral_enemy(foe, Enemy::default());
    w.set_flags(foe, false, false);
    w.shield(foe, 50., 0.);
    for _ in 0..6 {
        w.step();
        if w.shields(foe)[0] == 0. {
            break;
        }
    }
    assert_eq!(w.neutral_state(post).charges, 2);
    assert_eq!(w.hp(foe), 100.);
    w.step();
    assert_eq!(w.hp(foe), 50.);
    assert_eq!(w.neutral_state(post).discharged, 1);
}

#[test]
fn giant_uses_signed_logical_order_keeps_lock_and_releases_in_dead_zone() {
    let mut w = Battle::default();
    let tower = setup(&mut w, HUNTER);
    let p = w.neutral_tower(tower);
    p.threshold = 3.;
    p.ratio = 0.12;
    p.amount = 0.03;
    let other = victim(&mut w, 9, 4., 1000.);
    let first = victim(&mut w, 3, 4., 1000.);
    w.neutral_enemy(
        first,
        Enemy {
            boss: true,
            order: 3,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.hp(first), 960.);
    let newcomer = victim(&mut w, 1, 5., 2000.);
    for _ in 0..6 {
        w.step();
    }
    assert_eq!(w.hp(first), 720.);
    assert_eq!(w.hp(other), 1000.);
    w.relocate(
        first,
        Position {
            x: 2.999,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.hp(newcomer), 1750.);
}

#[test]
fn factory_cooldown_and_weak_primary_do_not_spend_stock() {
    let mut w = Battle::default();
    let i = setup(&mut w, FACTORY);
    let p = w.neutral_tower(i);
    p.paid = 499;
    p.limit = 2;
    p.cost = 100;
    p.hits = 2;
    p.amount = 50.;
    p.radius = 3.;
    p.interval = 3;
    let first = victim(&mut w, 2, 1., 1000.);
    let second = victim(&mut w, 3, 2., 1000.);
    let extra = victim(&mut w, 4, 3., 1000.);
    w.set_forced(i, Some(first));
    w.neutral_enemy(
        first,
        Enemy {
            low: true,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.neutral_state(i).shells, 2);
    w.set_forced(i, Some(second));
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.neutral_state(i).shells, 1);
    w.step();
    assert_eq!(w.neutral_state(i).shells, 0);
    assert_eq!(w.hp(first), 890.);
    assert_eq!(w.hp(extra), 1000.);
    assert_eq!(w.neutral_state(i).special, 200.);
}

#[test]
fn cocoon_requires_survival_and_has_full_stats_after_growth() {
    let mut w = Battle::default();
    let i = setup(&mut w, COCOON);
    let p = w.neutral_tower(i);
    p.successes = 2;
    p.needed = 2;
    p.hatch_range = 6.;
    p.hatch_hp = 600.;
    p.round = 25;
    p.amount = 110.;
    let t = victim(&mut w, 2, 3., 1000.);
    w.step();
    assert_eq!(w.hp(i), 1800.);
    assert!(w.neutral_state(i).hatched);
    assert_eq!(w.hp(t), 780.);
    assert!(!hatch(4, 4, 2, 2));
    assert!(!hatch(5, 4, 1, 2));
}

#[test]
fn grounded_hit_credit_is_spent_before_shields_and_a_second_trigger() {
    let mut w = Battle::default();
    let i = setup(&mut w, WORKSHOP);
    let p = w.neutral_tower(i);
    p.enabled = 3;
    p.threshold = 1.;
    p.radius = 2.;
    p.amount = 75.;
    p.points[0].x = 1.;
    p.points[1].x = 4.;
    let target = victim(&mut w, 2, 1., 1000.);
    w.shield(target, 80., 0.);
    w.step();
    w.set_ground_mask(i, 3);
    w.set_ground_point(
        i,
        0,
        Position {
            x: 4.,
            ..Default::default()
        },
    );
    w.relocate(
        target,
        Position {
            x: 4.,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.shields(target)[0], 5.);
    assert_eq!(w.neutral_state(i).explosions, 1);
    let other = victim(&mut w, 3, 4., 1000.);
    w.step();
    assert_eq!(w.hp(target), 1000.);
    assert_eq!(w.hp(other), 925.);
    assert_eq!(w.neutral_state(i).attempts, 2);
}
