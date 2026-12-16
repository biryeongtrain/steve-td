use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
use semion_combat::thunder::{Curve, Node, Profile};

fn unit(id: u64, monster: bool, x: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: u128::from(id),
        monster,
        lane: 1,
        position: Position { x, y: 0.0, z: 0.0 },
        stats: Stats {
            health: 1000.0,
            damage,
            interval: 1,
            range: 4.0,
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 5,
    }
}

fn grid(owner: u32) -> Profile {
    Profile {
        owner,
        curve: Curve {
            base: 80.0,
            floor: 0.5,
            bonus: 0.22,
            ceiling: 1.3,
            penalty: 0.4,
            slowdown: 0.3,
        },
        ..Profile::default()
    }
}

#[test]
fn grid_scan_observes_lost_hp_at_ten_ticks_and_never_borrows_other_players_power() {
    let mut w = Battle::default();
    let gun = w.spawn(unit(0, false, 0.0, 10.0));
    *w.thunder(gun) = Profile {
        node: Node {
            draw: 120.0,
            ..Default::default()
        },
        ..grid(0)
    };
    let tank = w.spawn(unit(1, false, 1.0, 0.0));
    *w.thunder(tank) = Profile {
        node: Node {
            health_to_power: 120.0,
            ..Default::default()
        },
        ..grid(0)
    };
    let rod = w.spawn(unit(2, false, 1.0, 0.0));
    *w.thunder(rod) = Profile {
        node: Node {
            min: 80.0,
            max: 80.0,
            ..Default::default()
        },
        ..grid(1)
    };
    let enemy = w.spawn(unit(3, true, 2.0, 60.0));
    w.set_forced(enemy, Some(tank));
    for _ in 0..10 {
        w.step();
        assert_eq!(w.power(gun).unwrap().generation, 80.0);
        assert_eq!(w.power(rod).unwrap().generation, 160.0);
    }
    assert_eq!(w.hp(enemy), 940.0);
    w.step();
    assert_eq!(w.power(gun).unwrap().generation, 152.0);
    assert!(w.hp(enemy) < 930.0);
}

#[test]
fn retained_rod_counts_when_destroyed_but_not_after_reset() {
    let mut w = Battle::default();
    let r = w.spawn(unit(0, false, 0.0, 0.0));
    *w.thunder(r) = Profile {
        node: Node {
            min: 26.0,
            max: 26.0,
            multiplier: 2.0,
            retain_rod: true,
            ..Default::default()
        },
        ..grid(0)
    };
    let s = w.spawn(unit(1, false, 1.0, 1.0));
    *w.thunder(s) = grid(0);
    let m = w.spawn(unit(2, true, 2.0, 1100.0));
    w.set_forced(m, Some(r));
    w.step();
    w.stun(m, 20);
    for _ in 0..10 {
        w.step();
    }
    assert_eq!(w.power(s).unwrap().generation, 132.0);
    w.reset();
    let s = w.spawn(unit(1, false, 1.0, 1.0));
    *w.thunder(s) = grid(0);
    w.step();
    assert_eq!(w.power(s).unwrap().generation, 80.0);
}

#[test]
fn chain_after_lethal_hit_and_nearest_relay_exclude_visited_targets() {
    let mut w = Battle::default();
    let s = w.spawn(unit(0, false, 0.0, 100.0));
    *w.thunder(s) = Profile {
        squirrel: true,
        chain_count: 1,
        chain_radius: 2.0,
        chain_ratio: 0.5,
        relays: 1,
        relay_targets: 2,
        relay_ratio: 0.75,
        ..grid(0)
    };
    for (id, x) in [(1, 15.0), (2, 4.0)] {
        let i = w.spawn(unit(id, false, x, 0.0));
        *w.thunder(i) = Profile {
            squirrel: true,
            ..grid(0)
        };
    }
    let mut enemy = unit(3, true, 1.0, 0.0);
    enemy.stats.health = 1.0;
    let primary = w.spawn(enemy);
    w.set_forced(s, Some(primary));
    for (id, x) in [(4, 2.0), (5, 2.5), (6, 7.0), (7, 15.0)] {
        w.spawn(unit(id, true, x, 0.0));
    }
    w.step();
    assert_eq!(
        (w.hp(3), w.hp(4), w.hp(5), w.hp(6), w.hp(7)),
        (0.0, 950.0, 925.0, 925.0, 1000.0)
    );
    assert_eq!(
        w.events
            .iter()
            .filter(|e| matches!(e, Event::Reward(0, 5)))
            .count(),
        1
    );
}

#[test]
fn battery_charges_in_peace_and_releases_once_after_a_real_hit() {
    let mut w = Battle::default();
    let s = w.spawn(unit(0, false, 0.0, 10.0));
    *w.thunder(s) = Profile {
        squirrel: true,
        battery_limit: 3,
        battery_ticks: 2.0,
        battery_ratio: 1.0,
        ..grid(0)
    };
    for _ in 0..10 {
        w.step();
    }
    assert_eq!(w.stored(s), 3);
    let m = w.spawn(unit(1, true, 2.0, 0.0));
    w.set_forced(s, Some(m));
    w.shield(m, 10.0, 0.0);
    w.step();
    assert_eq!(w.stored(s), 3);
    w.step();
    assert_eq!((w.stored(s), w.hp(m)), (0, 960.0));
    w.step();
    assert_eq!(w.hp(m), 950.0);
}

#[test]
fn stun_immunity_is_per_owner_and_grounding_affects_both_sides() {
    let mut w = Battle::default();
    for id in 0..3 {
        let i = w.spawn(unit(id, false, 0.0, 10.0));
        *w.thunder(i) = Profile {
            stun: 2,
            cooldown: 4,
            immunity: 8,
            mark_ticks: 5,
            vulnerable: 0.5,
            weaken: 0.2,
            ..grid((id == 2) as u32)
        };
    }
    let m = w.spawn(unit(3, true, 1.0, 10.0));
    w.set_forced(m, Some(0));
    w.stun(1, 1);
    w.stun(2, 3);
    w.step();
    assert_eq!(w.stun_ticks(m), 1);
    w.step();
    assert_eq!(w.stun_ticks(m), 0);
    assert_eq!(w.hp(m), 960.0);
    w.step();
    assert_eq!(w.hp(0), 992.0);
    w.step();
    assert_eq!(w.stun_ticks(m), 1);
}

#[test]
fn death_discharge_is_applied_once_and_stays_in_the_defended_lane() {
    let mut w = Battle::default();
    let tank = w.spawn(unit(0, false, 0.0, 0.0));
    *w.thunder(tank) = Profile {
        absorb: 0.35,
        discharge: 210.0,
        radius: 4.0,
        ..grid(0)
    };
    w.spawn(unit(1, true, 1.0, 1000.0));
    let mut away = unit(2, true, 1.0, 0.0);
    away.lane = 2;
    w.spawn(away);
    w.step();
    assert_eq!(w.hp(tank), 350.0);
    w.step();
    w.step();
    assert_eq!((w.hp(tank), w.hp(1), w.hp(2)), (0.0, 790.0, 1000.0));
}
