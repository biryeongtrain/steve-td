use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::engineer::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn unit(id: u64, x: f64, z: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position { x, y: 0., z },
        stats: Stats {
            health: 1000.,
            interval: 20,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    }
}
fn place(w: &mut Battle, id: u64, x: f64, z: f64, role: u32) -> usize {
    let i = w.spawn(unit(id, x, z, false));
    *w.engineer(i) = Profile {
        owner: 1,
        role,
        start: 1000.,
        duration: 5,
        golem_cooldown: 20,
        golem_speed: 1.,
        immunity: 10,
        door_time: 10,
        fuse: 3,
        tier_bonus: 0.1,
        per_block: 0.1,
        max_distance: 10,
        per_press: 0.01,
        shot_cap: 3.5,
        extra_step: 10,
        extra_cap: 2,
        guard_cap: 0.4,
        guard_gain: 0.001,
        slow_gain: 0.001,
        slow_cap: 0.8,
        radius: 3.,
        limit: 1,
        power: 100.,
        interval: 8,
        range: 10.,
        slow: 0.3,
        window: 60,
        spawn_x: 15.,
        height: 1.8,
        ..Default::default()
    };
    i
}
fn foe(w: &mut Battle, id: u64, x: f64, progress: f64) -> usize {
    let i = w.spawn(unit(id, x, 0., true));
    w.engineer_enemy(i, progress, 0.6, 1.8);
    w.sleep(i, 500);
    i
}
#[test]
fn directed_graph_rejects_reverse_edges_and_foreign_sources() {
    for (role, owner, expected) in [(WEST, 1, 0), (EAST, 2, 0), (EAST, 1, 3)] {
        let mut w = Battle::default();
        let plate = place(&mut w, 1, -3., 0., GOLD);
        w.engineer(plate).owner = owner;
        place(&mut w, 2, -2., 0., role);
        place(&mut w, 3, -1., 0., DUST);
        let trap = place(&mut w, 4, 0., 0., SLIME);
        w.engineer_press(plate, 1, 2);
        w.engineer_signal(trap, true);
        w.step();
        assert_eq!(w.engineer_state(trap).distance, expected);
        assert_eq!(w.defenders(), 1);
    }
}
#[test]
fn refresh_does_not_cancel_fuse_or_replace_first_plate_tier() {
    let mut w = Battle::default();
    let gold = place(&mut w, 1, -1., 0., GOLD);
    let wood = place(&mut w, 2, 0., -1., WOOD);
    let t = place(&mut w, 3, 0., 0., TNT);
    let p = w.engineer(t);
    p.again = true;
    p.delay = 3;
    p.repeat = 0.8;
    let j = foe(&mut w, 4, 1., 0.);
    w.engineer_press(gold, 1, 1);
    w.step();
    w.step();
    w.engineer_press(wood, 3, 1);
    w.step();
    assert_eq!(
        (
            w.hp(j),
            w.engineer_state(t).plate,
            w.engineer_state(t).delay
        ),
        (870., 1, 3)
    );
    for _ in 0..3 {
        w.step();
    }
    assert_eq!((w.hp(j), w.engineer_state(t).blast), (766., 2));
    for _ in 0..8 {
        w.step();
    }
    w.engineer_press(wood, 15, 1);
    for _ in 0..5 {
        w.step();
    }
    assert_eq!(w.engineer_state(t).blast, 2);
}
#[test]
fn golem_follows_priority_then_distance_and_counts_real_presses() {
    let mut w = Battle::default();
    let golem = place(&mut w, 1, 0., 0., GOLEM);
    place(&mut w, 2, 1., 0., WOOD);
    let gold = place(&mut w, 3, 2., 0., GOLD);
    w.step();
    assert_eq!(w.engineer_state(golem).chosen, gold as u32 + 1);
    for _ in 0..8 {
        w.step();
    }
    let s = w.engineer_state(golem);
    assert_eq!((s.presses, s.total, w.defenders()), (2, 2, 0));
    w.reset();
    let plate = place(&mut w, 4, 0., 0., WOOD);
    w.step();
    assert_eq!(w.engineer_state(plate).total, 0);
}
#[test]
fn autonomous_dispenser_reacquires_without_a_second_pierce() {
    let mut w = Battle::default();
    place(&mut w, 1, -1., 0., WOOD);
    let trap = place(&mut w, 2, 0., 0., DISPENSER);
    let p = w.engineer(trap);
    p.pierce = 1;
    p.period = 3;
    p.multi = true;
    p.salvo = 0.5;
    p.spacing = 2;
    let j = foe(&mut w, 3, 1., 0.9);
    let b = foe(&mut w, 4, 2., 0.7);
    let c = foe(&mut w, 5, 3., 0.5);
    w.step();
    w.step();
    assert_eq!(w.hp(j), 1000.);
    w.step();
    assert_eq!((w.hp(j), w.hp(b), w.hp(c)), (890., 890., 1000.));
    w.relocate(
        j,
        Position {
            x: 20.,
            ..Default::default()
        },
    );
    for _ in 0..4 {
        w.step();
    }
    let s = w.engineer_state(trap);
    assert_eq!(
        (s.shot, s.bursts, s.total, w.hp(b), w.hp(c)),
        (1, 2, 0, 780., 1000.)
    );
}
#[test]
fn piston_immunity_is_shared_and_central_targets_are_excluded() {
    let mut w = Battle::default();
    let plate = place(&mut w, 1, -1., 0., WOOD);
    let t = place(&mut w, 2, 0., 0., PISTON);
    w.engineer(t).duration = 1;
    let a = foe(&mut w, 3, 0.5, 0.9);
    w.final_defense(a, true);
    let b = foe(&mut w, 4, 1., 0.1);
    w.engineer_press(plate, 1, 1);
    w.step();
    assert_eq!(
        (
            w.position(a).x,
            w.position(b).x,
            w.engineer_state(b).immunity
        ),
        (0.5, 15., 10)
    );
    w.relocate(
        b,
        Position {
            x: 1.,
            ..Default::default()
        },
    );
    w.step();
    w.engineer_press(plate, 3, 1);
    w.step();
    assert_eq!(w.position(b).x, 1.);
    for _ in 0..7 {
        w.step();
    }
    w.engineer_press(plate, 11, 1);
    w.step();
    assert_eq!(w.position(b).x, 15.);
}
#[test]
fn active_door_and_slime_release_independently() {
    let mut w = Battle::default();
    let plate = place(&mut w, 1, -1., 0., WOOD);
    w.engineer(plate).presses = 100;
    place(&mut w, 2, 0., 0., DOOR);
    place(&mut w, 3, -1., 1., SLIME);
    let j = foe(&mut w, 4, 1., 0.);
    w.engineer_press(plate, 1, 1);
    w.step();
    assert_eq!((w.engineer_state(j).forced, w.slow(j)), (2, 0.4));
    for _ in 0..4 {
        w.step();
    }
    assert_eq!((w.engineer_state(j).forced, w.slow(j)), (0, 0.4));
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.slow(j), 0.);
}
