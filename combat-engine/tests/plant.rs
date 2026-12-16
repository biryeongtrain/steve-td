use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::plant::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn place(w: &mut Battle, id: u64, x: f64, hp: f64, monster: bool) -> usize {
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
            range: 0.,
            interval: 1,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    })
}
fn tower(w: &mut Battle, id: u64, role: u32, soil: u32) -> usize {
    let i = place(w, id, 0., 100., false);
    *w.plant(i) = Profile {
        role,
        owner: 1,
        soil,
        start: 100.,
        power: 1.,
        effect_base: 100.,
        window: 20,
        environment: 20,
        ..Default::default()
    };
    i
}
#[test]
fn blast_reuses_first_snapshot_after_rearming_and_requires_contact() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, MINE, MYCELIUM);
    let p = w.plant(i);
    p.limit = 3;
    p.repeat = 0.8;
    p.rearm = 60;
    p.check = 1;
    p.delay = 2;
    p.trigger = 2.;
    p.blast = 3.;
    p.blast_rate = 2.;
    p.blast_hp = 0.25;
    p.disable = 30;
    p.blast_slow = 0.5;
    let t = place(&mut w, 2, 2., 1000., true);
    for time in [1, 2, 3] {
        w.plant_time(time);
        w.step()
    }
    assert_eq!(w.hp(t), 1000.);
    assert!(w.plant_state(i).fuse);
    w.plant_time(4);
    w.step();
    assert_eq!((w.hp(t), w.plant_state(t).weak, w.slow(t)), (955., 1., 0.5));
    for _ in 0..8 {
        w.plant_time(63);
        w.step()
    }
    assert!(!w.plant_state(i).fuse);
    w.relocate(
        t,
        Position {
            x: 4.,
            ..Default::default()
        },
    );
    for _ in 0..5 {
        w.plant_time(64);
        w.step()
    }
    assert!(!w.plant_state(i).fuse);
    w.relocate(
        t,
        Position {
            x: 1.,
            ..Default::default()
        },
    );
    // Growth after the first detonation must not change subsequent explosion damage.
    w.plant(i).tree = 1.;
    for tick in [65, 125, 185] {
        for _ in 0..8 {
            w.plant_time(tick);
            w.step();
        }
    }
    assert_eq!(
        (w.hp(t), w.plant_state(i).first, w.plant_state(i).explosions),
        (883., 45., 3)
    );
}
#[test]
fn first_soil_claim_wins_and_roots_fire_once_per_round() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, TERRAFORM, DESERT);
    let p = w.plant(i);
    p.burn_rate = 0.1;
    p.burn_cap = 0.05;
    p.root_time = 4;
    p.desert_time = 20;
    p.desert_speed = 0.25;
    w.plant_tile(i, 2, 0, DESERT);
    w.plant_tile(i, 2, 0, MYCELIUM);
    let t = place(&mut w, 2, 2., 1000., true);
    w.step();
    assert_eq!(
        (w.hp(t), w.stun_ticks(t), w.plant_state(t).speed),
        (950., 3, 0.25)
    );
    w.relocate(t, Position::default());
    for _ in 0..4 {
        w.step()
    }
    w.relocate(
        t,
        Position {
            x: 2.,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!(w.stun_ticks(t), 0);
    assert_eq!(w.defenders(), 0);
    w.reset();
    let _ = tower(&mut w, 1, TERRAFORM, DESERT);
    let t = place(&mut w, 2, 2., 1000., true);
    w.step();
    assert!(!w.plant_state(t).rooted);
    assert_eq!(w.hp(t), 1000.);
}
#[test]
fn panda_sweeps_once_even_at_a_blocked_endpoint() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, PANDA, 0);
    let p = w.plant(i);
    p.dash_ticks = 4;
    p.distance = 8.;
    p.hit_radius = 2.;
    p.dash_delay = 100;
    p.dash_rate = 0.25;
    p.push = 1.5;
    p.dash_range = 0.3;
    p.dash_speed = 0.25;
    p.dash_time = 15;
    let t = place(&mut w, 2, 1., 1000., true);
    for n in 0..4 {
        w.plant_collision(
            i,
            Position {
                x: 0.5,
                ..Default::default()
            },
        );
        w.step();
        assert_eq!(w.plant_state(t).knock_x, if n == 0 { 1.5 } else { 0. });
    }
    let s = w.plant_state(i);
    assert_eq!(
        (w.position(i).x, w.hp(t), s.dash_hits, s.dashing, s.cooldown),
        (0.5, 975., 1, 0, 100)
    );
    assert_eq!(w.plant_state(t).range_loss, 0.3);
}
#[test]
fn gardener_drains_only_enemies_and_releases_after_pulsing() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, GARDENER, 0);
    let p = w.plant(i);
    p.skill_range = 10.;
    p.charm_radius = 3.;
    p.charm = 2.;
    p.charm_time = 40;
    p.charm_delay = 400;
    p.drain = 1.5;
    p.drain_radius = 5.;
    p.drain_heal = 0.5;
    p.drain_delay = 200;
    p.field = 3.;
    p.regen = 0.02;
    p.field_time = 100;
    let hurt = tower(&mut w, 2, FLOWER, MEADOW);
    w.plant(hurt).start = 10.;
    let t = place(&mut w, 3, 1., 1000., true);
    let strong = place(&mut w, 4, 2., 1500., true);
    w.step();
    assert_eq!(
        (w.invaders(), w.hp(t), w.hp(strong), w.hp(hurt)),
        (1, 985., 1500., 17.5)
    );
    assert_eq!(w.plant_state(hurt).regen, 2.);
    for _ in 0..21 {
        w.step();
    }
    assert_eq!(
        (w.hp(t), w.plant_state(i).controlled),
        (965., strong as u32 + 1)
    );
    for _ in 0..21 {
        w.step();
    }
    assert_eq!((w.invaders(), w.plant_state(i).controlled), (2, 0));
    assert!(w.hp(hurt) > 21.);
}
#[test]
fn garden_growth_and_critical_boundaries() {
    let p = Profile {
        role: FLOWER,
        soil: PODZOL,
        rounds: 100,
        damage_cap: 0.6,
        damage_per: 0.015,
        power: 1.4,
        range_gain: 4.,
        speed: 0.25,
        ..Default::default()
    };
    assert_eq!(p.growth(), 0.84);
    assert_eq!((p.reach(20.), p.period(16)), (25.6, 12));
    assert_eq!((crit(0.35, 0.35, 2.), crit(0.349, 0.35, 2.)), (1., 2.));
    assert_eq!(blast(50., 0.8, 2., 100., 0.25, 0.), 205.);
    assert_eq!(
        (field(40., 0.006, 0.), field(50., 0.006, 0.25)),
        (0.24, 0.25)
    );
}
