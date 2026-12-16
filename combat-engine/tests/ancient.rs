use semion_combat::ancient::{self, CATALYST, Profile, SENSOR, SHRIEKER, Territory, WARDEN};
use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn at(x: f64, z: f64) -> Position {
    Position { x, y: 0., z }
}
fn actor(id: u64, monster: bool, p: Position) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: p,
        damage_type: DamageType::Magic,
        reward: 1,
        stats: Stats {
            health: 1000.,
            interval: 1000,
            range: 8.,
            ..Default::default()
        },
        abilities: Abilities::default(),
    }
}
fn add(world: &mut Battle, id: u64, role: u8, damage: f64) -> usize {
    let i = world.spawn(actor(id, false, at(0.5, 0.5)));
    *world.city_tower(i) = Profile {
        role,
        damage,
        cooldown: 1000,
        targets: 1,
        secondary: 0.5,
        active: true,
        owner: 1,
        max: 256,
        full: 224,
        growth_cap: 6,
        cap: 2.55,
        income: 1.75,
        ..Default::default()
    };
    i
}

#[test]
fn spread_uses_manhattan_then_x_z_skipping_holes_and_independent_final_floor() {
    let mut map = Territory::default();
    for x in -3..=3 {
        for z in -3..=3 {
            if (x, z) != (-1, 0) {
                map.allow((x, z), x + z);
            }
        }
    }
    assert_eq!(map.spread((0, 0), 4, false), 4);
    for p in [(0, 0), (0, -1), (0, 1), (1, 0)] {
        assert!(map.resonates(p));
    }
    assert_eq!(map.spread((0, 0), 1, false), 1);
    assert_eq!(
        map.center((-1, -1), false),
        Some(Position {
            x: -0.5,
            y: -1.,
            z: -0.5
        })
    );
    assert!(!map.kill((-1, 0), 1, 6));
    assert!(map.kill((3, 3), 1, 6));
    assert!(!map.kill((2, 2), 1, 256));
    assert!(!map.kill((2, 2), 6, 6));
    assert_eq!(map.spread((-3, -3), 3, true), 3);
    assert!(map.resonates((-3, -3)));
    assert!(map.center((-3, -3), false).is_none());
    assert_eq!(map.count(), 6);
    assert_eq!(ancient::resonance(260., 224., 256., 2.25), 2.25);
    assert_eq!(ancient::resonance(25., 224., 50., 2.25), 1.125);
}

#[test]
fn strongest_live_mark_expires_by_source_and_owner_before_the_next_spell() {
    let mut w = Battle::default();
    for (id, mark, duration, owner) in [(1, 0.3, 2, 1), (2, 0.2, 5, 1), (3, 0.4, 7, 2)] {
        let s = add(&mut w, id, SENSOR, 10.);
        let p = w.city_tower(s);
        p.mark = mark;
        p.mark_ticks = duration;
        p.owner = owner;
    }
    let j = w.spawn(actor(4, true, at(1., 0.)));
    w.step();
    assert_eq!(w.hp(j), 967.);
    assert_eq!(w.city_state(j).mark, 0.4);
    w.step();
    add(&mut w, 5, WARDEN, 100.);
    w.step();
    assert_eq!(w.hp(j), 847.);
    for _ in 0..2 {
        w.step();
    }
    add(&mut w, 6, WARDEN, 100.);
    w.step();
    assert_eq!(w.hp(j), 747.);
    assert_eq!(w.city_state(j).mark, 0.4);
    w.step();
    w.step();
    assert_eq!(w.city_state(j).mark, 0.);
}

#[test]
fn shared_pulse_deduplicates_cells_and_limits_each_site_by_logical_order() {
    let mut w = Battle::default();
    w.city_board(1).seed((1, 0), -1, false);
    let sensor = add(&mut w, 1, SENSOR, 10.);
    let p = w.city_tower(sensor);
    p.mark = 0.25;
    p.mark_ticks = 100;
    p.detected = true;
    p.share_limit = 8;
    p.share_radius = 3.;
    let weak = add(&mut w, 2, WARDEN, 10.);
    let strong = add(&mut w, 3, WARDEN, 20.);
    for i in [weak, strong] {
        let p = w.city_tower(i);
        p.pulse_centers = 6;
        p.pulse_limit = 1;
        p.pulse_radius = 2.;
        p.pulse_cooldown = 3;
        p.pulse_ratio = 2.;
    }
    let a = w.spawn(actor(4, true, at(1.5, 0.5)));
    let b = w.spawn(actor(5, true, at(1.5, 0.5)));
    w.city_enemy(a, false, 1, true);
    w.city_enemy(b, false, 0, true);
    w.step();
    assert_eq!(w.city_state(weak).pulses, 0);
    assert_eq!(w.city_state(strong).sites, 1);
    assert_eq!(w.hp(b), 950.);
    for _ in 0..2 {
        w.step();
    }
    assert_eq!(w.city_state(weak).pulse_ticks, 1);
    assert_eq!(w.hp(b), 950.);
    w.step();
    assert_eq!(w.hp(b), 900.);
    assert_eq!(w.city_state(strong).pulses, 2);
    assert_eq!(w.city_state(weak).pulse_ticks, 3);
    assert_eq!(ancient::ready(12., 13., 160.), -1.);
}

#[test]
fn final_defense_never_uses_main_sculk_for_remote_casts_or_extends_it_from_kills() {
    let mut w = Battle::default();
    let caster = add(&mut w, 1, WARDEN, 2000.);
    let p = w.city_tower(caster);
    p.unlimited = true;
    p.resonance_cap = 2.25;
    w.final_defense(caster, true);
    let map = w.city_board(1);
    map.seed((0, 0), -1, true);
    map.seed((25, 0), -1, true);
    map.seed((24, 0), -1, false);
    map.allow((25, 1), -1);
    let a = w.spawn(actor(2, true, at(24.5, 0.5)));
    let b = w.spawn(actor(3, true, at(25.5, 0.5)));
    w.step();
    assert_eq!(w.hp(a), 1000.);
    assert_eq!(w.hp(b), 0.);
    let s = w.city_state(caster);
    assert_eq!(s.territory, 1);
    assert_eq!(s.growth, 0);
    assert_eq!(s.resonance, (1. / 224.) * 2.25);
}

#[test]
fn catalyst_never_retaliates_after_lethal_damage_and_shrieker_slow_expires() {
    let mut w = Battle::default();
    let catalyst = add(&mut w, 1, CATALYST, 90.);
    w.city_tower(catalyst).radius = 2.;
    let shriek = add(&mut w, 2, SHRIEKER, 10.);
    let p = w.city_tower(shriek);
    p.slow = 0.1;
    p.slow_ticks = 2;
    p.radius = 2.;
    p.health_ratio = 0.025;
    let mut enemy = actor(3, true, at(1.5, 0.5));
    enemy.stats.damage = 1000.;
    let j = w.spawn(enemy);
    w.set_forced(j, Some(catalyst));
    w.step();
    assert_eq!(w.hp(catalyst), 0.);
    assert_eq!(w.city_state(catalyst).casts, 0);
    assert_eq!(w.hp(j), 965.);
    assert_eq!(w.slow(j), 0.1);
    w.step();
    w.step();
    assert_eq!(w.slow(j), 0.);
}

#[test]
fn blocked_sensor_does_not_mark_and_reset_drops_floor_and_owner_timers() {
    let mut w = Battle::default();
    let i = add(&mut w, 1, SENSOR, 10.);
    w.city_tower(i).mark = 0.3;
    w.city_tower(i).mark_ticks = 10;
    w.city_board(1).seed((0, 0), -1, false);
    let j = w.spawn(actor(2, true, at(1., 0.)));
    w.shield(j, 0., 20.);
    w.step();
    assert_eq!(w.city_state(j).mark, 0.);
    assert!(w.city_state(i).active);
    w.reset();
    let i = add(&mut w, 1, SENSOR, 10.);
    w.step();
    assert!(!w.city_state(i).active);
    assert_eq!(w.city_state(i).territory, 0);
}
