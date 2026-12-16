use semion_combat::atlantis::{Profile, Role, Turtle};
use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn at(x: f64) -> Position {
    Position {
        x,
        ..Position::default()
    }
}

fn unit(id: u64, monster: bool, x: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: u128::from(id),
        monster,
        lane: 1,
        position: at(x),
        stats: Stats {
            health: 1000.0,
            damage,
            interval: 1,
            range: 6.0,
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 5,
    }
}

fn tide(w: &mut Battle, id: u64, role: Role, owner: u32, damage: f64) -> usize {
    let i = w.spawn(unit(id, false, 0.0, damage));
    w.owner(i, owner);
    *w.atlantis(i) = Profile {
        role,
        turtle: Turtle {
            capacity: 1,
            progress: 1.0,
            radius: 3.0,
            reduction: 0.25,
        },
        max_zones: 6,
        spacing: 4.0,
        scan: 1,
        slow: 0.05,
        max_slow: 0.45,
        max_armor: 0.35,
        duration: 3,
        limit: 10,
        per_hit: 1,
        multiplier: 2.0,
        ratio: 0.25,
        cap: 2.0,
        radius: 3.0,
        max_depth: 3,
        ..Profile::default()
    };
    i
}

fn board() -> Battle {
    let mut w = Battle::default();
    w.water_waypoint(1, at(12.0));
    w.water_waypoint(1, at(0.0));
    w
}

#[test]
fn strongest_source_retains_credit_and_distinct_owners_expire_independently() {
    let mut w = board();
    let strong = tide(&mut w, 0, Role::Dolphin, 1, 40.0);
    let weak = tide(&mut w, 1, Role::Dolphin, 1, 4.0);
    let rival = tide(&mut w, 2, Role::Dolphin, 2, 8.0);
    w.atlantis(rival).duration = 2;
    let enemy = w.spawn(unit(3, true, 1.0, 0.0));
    w.step();
    assert_eq!((w.pressure(1, enemy), w.pressure(2, enemy)), (2, 1));
    assert_eq!(w.hp(enemy), 948.0);
    for i in [strong, weak, rival] {
        w.stun(i, 10);
    }
    w.step();
    w.step();
    assert_eq!(w.hp(enemy), 946.0);
    assert_eq!(w.water_stacks(enemy), 2);
    w.step();
    assert_eq!(w.hp(enemy), 926.0);
    assert_eq!(w.water_stacks(enemy), 0);
    assert!(w.events.iter().any(|e| matches!(
        e,
        Event::Hit {
            source: 0,
            amount: 20.0,
            ..
        }
    )));
}

#[test]
fn overlap_caps_effects_and_leaving_a_zone_bursts_only_the_carrier() {
    let mut w = board();
    let turtle = tide(&mut w, 0, Role::Turtle, 1, 0.0);
    w.atlantis(turtle).turtle = Turtle {
        progress: 1.0,
        capacity: 2,
        radius: 4.0,
        reduction: 0.25,
    };
    let dolphin = tide(&mut w, 1, Role::Dolphin, 1, 20.0);
    w.atlantis(dolphin).limit = 14;
    w.atlantis(dolphin).per_hit = 5;
    let enemy = w.spawn(unit(2, true, 1.0, 0.0));
    w.step();
    assert_eq!(w.field(dolphin), 0.35);
    assert_eq!(w.pressure(1, enemy), 10);
    w.stun(dolphin, 20);
    w.step();
    assert_eq!(w.slow(enemy), 0.45);
    w.shield(enemy, 10.0, 25.0);
    w.relocate(enemy, at(-5.0));
    w.step();
    assert_eq!(w.hp(enemy), 965.0);
    assert_eq!(w.shields(enemy), [10.0, 0.0]);
    assert_eq!(w.pressure(1, enemy), 0);
    w.step();
    w.step();
    assert_eq!(w.slow(enemy), 0.0);
    assert_eq!(w.field(enemy).to_bits(), 0.0f64.to_bits());
    w.reset();
    assert_eq!(w.water_count(1), 0);
}

#[test]
fn healing_and_attack_period_do_not_cross_owner_boundaries() {
    let mut w = board();
    let mut u = unit(0, false, 0.0, 1.0);
    u.stats.interval = 10;
    let ally = w.spawn(u);
    w.owner(ally, 1);
    let other = w.spawn(unit(1, false, 0.0, 1.0));
    w.owner(other, 2);
    let support = tide(&mut w, 2, Role::Axolotl, 1, 0.0);
    let p = w.atlantis(support);
    p.support_radius = 3.0;
    p.support_interval = 2;
    p.heal = 5.0;
    p.speed = 0.25;
    let foe = w.spawn(unit(3, true, 1.0, 30.0));
    w.set_forced(foe, Some(ally));
    w.step();
    assert_eq!(w.cooldown(ally), 8);
    assert_eq!(w.support_speed(other), 0.0);
    assert_eq!(w.field(other).to_bits(), 0.0f64.to_bits());
    w.stun(foe, 8);
    for ticks in [1, 0] {
        w.step();
        assert_eq!(w.support_delay(support), ticks);
        assert_eq!(w.hp(ally), 970.0);
    }
    w.step();
    assert_eq!(w.hp(ally), 975.0);
    assert_eq!(w.support_delay(support), 2);
}

#[test]
fn tsunami_pulls_at_interval_and_turtle_death_releases_the_last_wall_once() {
    let mut w = board();
    let turtle = tide(&mut w, 0, Role::Turtle, 1, 0.0);
    let p = w.atlantis(turtle);
    p.pull_interval = 2;
    p.pull_distance = 2.0;
    p.death_targets = 1;
    let dolphin = tide(&mut w, 1, Role::Dolphin, 1, 40.0);
    w.stun(dolphin, 10);
    let enemy = w.spawn(unit(2, true, 2.5, 2000.0));
    w.set_forced(enemy, Some(turtle));
    w.stun(enemy, 1);
    w.step();
    assert_eq!(w.position(enemy), at(2.5));
    w.step();
    assert_eq!(w.position(enemy), at(0.5));
    assert_eq!(w.hp(enemy), 920.0);
    assert_eq!(w.water_count(1), 0);
    w.step();
    assert_eq!(w.hp(enemy), 920.0);
}

#[test]
fn capped_transfers_skip_already_burst_siblings_and_cannot_jump_lanes() {
    let mut w = board();
    tide(&mut w, 0, Role::Turtle, 1, 0.0);
    let dolphin = tide(&mut w, 1, Role::Dolphin, 1, 10.0);
    let p = w.atlantis(dolphin);
    p.limit = 2;
    p.max_unique = 3;
    p.transfer = 1.0;
    p.transfer_count = 2;
    p.transfer_radius = 3.0;
    let targets: Vec<_> = (2..=5)
        .map(|i| w.spawn(unit(i, true, i as f64 * 0.5, 0.0)))
        .collect();
    let mut separate = unit(6, true, 1.1, 0.0);
    separate.lane = 2;
    let outside = w.spawn(separate);
    w.set_forced(dolphin, Some(targets[0]));
    w.step();
    assert_eq!(w.hp(outside), 1000.0);
    for (k, &j) in targets.iter().enumerate() {
        assert_eq!(w.hp(j), if k == 0 { 975.0 } else { 985.0 });
        assert_eq!(w.pressure(1, j), if k == 3 { 2 } else { 0 });
    }
}

#[test]
fn another_killer_consumes_charges_once_and_rewards_follow_the_two_sources() {
    let mut w = board();
    let dolphin = tide(&mut w, 0, Role::Dolphin, 1, 40.0);
    let other = w.spawn(unit(1, false, 0.0, 1100.0));
    let first = w.spawn(unit(2, true, 1.0, 0.0));
    let mut nearby = unit(3, true, 2.0, 0.0);
    nearby.stats.health = 7.0;
    let second = w.spawn(nearby);
    w.set_forced(dolphin, Some(first));
    w.set_forced(other, Some(first));
    w.step();
    assert_eq!((w.hp(first), w.hp(second)), (0.0, 0.0));
    let rewards: Vec<_> = w
        .events
        .iter()
        .filter_map(|e| match e {
            Event::Reward(id, amount) => Some((*id, *amount)),
            _ => None,
        })
        .collect();
    assert_eq!(rewards, [(1, 5), (0, 5)]);
    w.step();
    assert!(!w.events.iter().any(|e| matches!(e, Event::Reward(..))));
}
