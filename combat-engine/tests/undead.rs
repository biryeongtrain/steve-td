use semion_combat::battle::{Abilities, Battle, DeathBonus, Event, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
use semion_combat::undead::{Aura, Retaliation, Volley};

fn actor(id: u64, monster: bool, x: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: u128::from(id),
        monster,
        lane: 3,
        position: Position { x, y: 0.0, z: 0.0 },
        stats: Stats {
            health: 100.0,
            damage,
            interval: 1,
            range: 3.0,
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 5,
    }
}

#[test]
fn thorns_boost_before_damage_heal_once_per_victim_and_respect_cooldown() {
    let mut world = Battle::default();
    let mut tank = actor(0, false, 0.0, 8.0);
    tank.abilities.retaliation = Retaliation {
        boost: 3.5,
        boost_ticks: 2,
        radius: 3.0,
        cooldown: 3,
        heal: 2.0,
        last_stand_ticks: 0,
    };
    tank.abilities.lifesteal = 0.25;
    let t = world.spawn(tank);
    world.stun(t, 6);
    let main = world.spawn(actor(1, true, 1.0, 10.0));
    let hidden = world.spawn(actor(2, true, 3.0, 0.0));
    world.set_flags(hidden, true, false);
    let mut alien = actor(3, true, 1.0, 0.0);
    alien.lane = 4;
    let other = world.spawn(alien);
    for (hp, victim) in [(94.0, 88.5), (84.0, 88.5), (74.0, 88.5), (68.0, 77.0)] {
        world.step();
        assert_eq!(world.hp(t), hp);
        assert_eq!(world.hp(main), victim);
        assert_eq!(world.hp(hidden), victim);
        assert_eq!(world.hp(other), 100.0);
    }
}

#[test]
fn stand_expires_on_the_boundary_and_does_not_consume_shields_while_immune() {
    let mut world = Battle::default();
    let t = world.spawn(actor(0, false, 0.0, 0.0));
    world.retaliation(t).last_stand_ticks = 3;
    world.spawn(actor(1, true, 1.0, 101.0));
    world.step();
    assert_eq!(world.hp(t), 1.0);
    world.shield(t, 7.0, 0.0);
    for _ in 0..2 {
        world.step();
        assert_eq!(world.hp(t), 1.0);
        assert_eq!(world.shields(t), [7.0, 0.0]);
    }
    world.step();
    assert_eq!(world.hp(t), 0.0);
    assert_eq!(world.shields(t), [0.0; 2]);
    assert_eq!(
        world
            .events
            .iter()
            .filter(|e| matches!(e, Event::Death { .. }))
            .count(),
        1
    );
}

#[test]
fn retry_empty_scan_once_per_tick_and_expire_effect_before_next_pulse() {
    let mut world = Battle::default();
    let mut caster = actor(0, false, 0.0, 10.0);
    caster.abilities.aura = Aura {
        radius: 3.0,
        duration: 2,
        interval: 3,
        weaken: 0.2,
        vulnerable: 0.1,
    };
    let t = world.spawn(caster);
    world.step();
    let foe = world.spawn(actor(1, true, 1.0, 10.0));
    world.set_forced(t, Some(foe));
    for (hp, enemy) in [
        (92.0, 89.0),
        (84.0, 78.0),
        (74.0, 68.0),
        (64.0, 58.0),
        (56.0, 47.0),
    ] {
        world.step();
        assert_eq!(world.hp(t), hp);
        assert_eq!(world.hp(foe), enemy);
    }
}

#[test]
fn java_seeded_volley_filters_before_shuffle_and_includes_stealth() {
    let mut world = Battle::default();
    let mut archer = actor(0, false, 0.0, 10.0);
    archer.abilities.volley = Volley {
        extra: 2,
        bonus_range: 2.0,
    };
    let t = world.spawn(archer);
    let first = world.spawn(actor(1, true, 1.0, 0.0));
    world.set_forced(t, Some(first));
    for n in 0..10 {
        let slot = world.spawn(actor(n + 2, true, 5.0, 0.0));
        world.set_flags(slot, true, false);
    }
    world.spawn(actor(12, true, 5.001, 0.0));
    let mut distant = actor(13, true, 1.0, 0.0);
    distant.lane = 1;
    world.spawn(distant);
    world.volley_seed(t, 0);
    world.step();
    let hit: Vec<_> = world
        .events
        .iter()
        .filter_map(|e| match e {
            Event::Hit {
                source: 0, victim, ..
            } => Some(*victim),
            _ => None,
        })
        .collect();
    assert_eq!(hit, [1, 6, 10]);
}

#[test]
fn capped_flat_damage_stops_stacking_and_rewards_are_unique() {
    let mut world = Battle::default();
    let mut archer = actor(0, false, 0.0, 150.0);
    archer.abilities.deaths = DeathBonus {
        range: 3.0,
        damage: 0.3,
        cap: u32::MAX,
        health: 0.0,
    };
    archer.abilities.death_damage_limit = 0.5;
    archer.abilities.volley = Volley {
        extra: 3,
        bonus_range: 0.0,
    };
    let t = world.spawn(archer);
    for i in 1..=4 {
        world.spawn(actor(i, true, 1.0, 0.0));
    }
    world.step();
    assert_eq!(world.stacks(t), 2);
    assert_eq!(
        world
            .events
            .iter()
            .filter(|e| matches!(e, Event::Reward(0, 5)))
            .count(),
        4
    );
    let mut target = actor(7, true, 1.0, 0.0);
    target.stats.health = 200.0;
    let m = world.spawn(target);
    world.step();
    assert_eq!(world.hp(m), 49.5);
    assert!(!world.events.iter().any(|e| matches!(e, Event::Reward(..))));
}
