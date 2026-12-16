use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::demon::{self, Aim, Cast, Spell};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn point(x: f64, z: f64) -> Position {
    Position { x, y: 0.0, z }
}
fn unit(id: u64, monster: bool, x: f64, z: f64) -> Unit {
    Unit {
        id,
        uuid: u128::from(id),
        monster,
        lane: 1,
        position: point(x, z),
        stats: Stats {
            health: 1000.0,
            interval: 10,
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        abilities: Abilities::default(),
        reward: 7,
    }
}
fn game() -> Battle {
    let mut w = Battle::default();
    w.spawn(unit(0, false, 0.0, 0.0));
    w.spawn(unit(1, true, 2.0, 0.0));
    w.lord(0, None);
    w
}
fn command(skill: u32, values: &[f64]) -> Cast {
    let mut fields = [0.0; 9];
    fields[..values.len()].copy_from_slice(values);
    Cast {
        spell: Spell::decode(skill, 12, fields).unwrap(),
        multiplier: 1.0,
        aim: Aim {
            look: point(1.0, 0.0),
            point: point(2.0, 0.0),
            open: 10.0,
        },
    }
}
#[test]
fn grip_refund_only_follows_execution_and_the_nearest_target_in_front_wins() {
    let mut w = game();
    let behind = w.spawn(unit(2, true, -0.1, 0.0));
    let next = w.spawn(unit(3, true, 2.5, 0.0));
    let grip = command(8, &[500.0, 6.0, 3.0, 0.5, 0.1, 0.8, 30.0, 60.0, 0.5]);
    w.cast(0, grip);
    w.cast(0, grip);
    w.step();
    assert_eq!(w.spell_count(0), 1);
    assert_eq!(w.hp(1), 500.0);
    assert_eq!(w.spell_ticks(0), 12);
    for _ in 0..11 {
        w.step();
    }
    w.cast(0, grip);
    w.step();
    assert_eq!(w.hp(1), 0.0);
    assert_eq!(w.hp(behind), 570.0);
    assert_eq!(w.hp(next), 570.0);
    assert_eq!(w.spell_ticks(0), 1);
    assert_eq!(
        w.events
            .iter()
            .filter(|e| matches!(e, Event::Reward(0, 7)))
            .count(),
        1
    );
}
#[test]
fn simultaneous_fire_and_vortex_use_expiry_exclusive_pulses_before_delayed_bomb() {
    let mut w = game();
    let distant = w.spawn(unit(2, true, 7.0, 0.0));
    w.cast(0, command(5, &[20.0, 3.0, 8.0, 4.0, 2.0, 0.25]));
    w.cast(0, command(12, &[8.0, 3.0, 8.0, 4.0, 2.0, 0.6]));
    w.cast(0, command(3, &[40.0, 3.0, 8.0, 2.0, 0.9]));
    for hp in [1000.0, 1000.0, 920.0, 920.0, 920.0] {
        w.step();
        assert_eq!(w.hp(1), hp);
        assert_eq!(w.hp(distant), 1000.0);
    }
    assert_eq!(w.spell_count(0), 3);
    w.reset();
    w.spawn(unit(0, false, 0.0, 0.0));
    w.spawn(unit(1, true, 2.0, 0.0));
    w.step();
    assert_eq!(w.spell_count(0), 0);
}
#[test]
fn rift_clips_half_a_block_beyond_the_wall_and_never_follows_the_caster() {
    assert_eq!(demon::waves(5, 2.0, 5.1), 2);
    assert_eq!(demon::waves(5, 2.0, 5.09), 1);
    let mut w = game();
    let middle = w.spawn(unit(2, true, 3.6, 0.0));
    let far = w.spawn(unit(3, true, 5.6, 0.0));
    let mut order = command(10, &[50.0, 1.0, 0.5, 2.0, 5.0, 2.0, 10.0]);
    order.aim.open = 5.09;
    w.cast(0, order);
    w.step();
    assert_eq!(w.hp(1), 950.0);
    w.relocate(0, point(99.0, 1.0));
    for _ in 0..6 {
        w.step();
    }
    assert_eq!(w.hp(middle), 990.0);
    assert_eq!(w.hp(far), 1000.0);
}
#[test]
fn shared_barrier_expires_before_the_enemy_attack_and_does_not_round_hero_hp() {
    let mut w = game();
    let mut enemy = unit(2, true, 3.0, 0.0);
    enemy.stats.damage = 30.1;
    enemy.stats.range = 5.0;
    enemy.stats.interval = 1;
    w.spawn(enemy);
    w.cast(0, command(4, &[0.0, 0.2, 2.0]));
    w.step();
    assert_eq!(w.barrier(0), 169.9);
    w.step();
    assert_eq!(w.hp(0), 1000.0);
    w.step();
    assert_eq!(w.hp(0), 969.9);
    assert_eq!(w.barrier(0), 0.0);
}
#[test]
fn cones_segments_and_radius_keep_their_own_boundaries() {
    let mut w = game();
    let side = w.spawn(unit(2, true, 2.0, 1.5));
    let behind = w.spawn(unit(3, true, -1.0, 0.0));
    let mut wrong = unit(4, true, 1.0, 0.0);
    wrong.lane = 3;
    let outside = w.spawn(wrong);
    w.cast(0, command(0, &[20.0, 6.0, 30.0, 0.8]));
    w.cast(0, command(6, &[10.0, 6.0, 1.5, 5.0, 0.25, 0.12]));
    w.cast(0, command(1, &[5.0, 1.0, 1.0, 0.7]));
    w.step();
    assert_eq!(w.hp(1), 970.0);
    assert_eq!(w.hp(side), 990.0);
    assert_eq!(w.slow(side), 1.0);
    // Soul Drain includes the semicircular cap behind its origin.
    assert_eq!(w.hp(behind), 985.0);
    assert_eq!(w.hp(outside), 1000.0);
    assert_eq!(w.slow(outside), 0.0);
}
#[test]
fn summoned_companion_reuses_one_slot_and_leaves_without_death_rewards() {
    let mut w = Battle::default();
    w.spawn(unit(0, false, 0.0, 0.0));
    w.spawn(unit(1, true, 2.0, 0.0));
    w.spawn(unit(2, false, 0.0, 0.0));
    w.lord(0, Some(2));
    let summon = command(11, &[14.0, 6.0, 0.5, 3.0, 3.0, 2.0]);
    assert_eq!(w.hp(2), 0.0);
    w.cast(0, summon);
    w.step();
    assert_eq!(w.hp(2), 500.0);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.hp(1), 972.0);
    assert_eq!(w.hp(2), 0.0);
    assert!(
        !w.events
            .iter()
            .any(|e| matches!(e, Event::Reward(..) | Event::Death { .. }))
    );
}
#[test]
fn absolute_coordinates_preserve_java_rounding_at_the_edge_of_the_second_wave() {
    // At z=6,197,192.5 the distance from the second wave to this target rounds above 2.2.
    // At z=0 the same subtraction rounds to exactly 2.2 and the target is hit.
    for z in [0.0, 6_197_192.5, -4_868_650.5] {
        let mut w = game();
        w.relocate(0, point(0.0, z));
        w.relocate(1, point(0.0, z + 3.0));
        let mut rift = command(10, &[120.0, 3.0, 2.2, 1.8, 8.0, 3.0, 55.0]);
        rift.aim.look = point(0.0, 1.0);
        w.cast(0, rift);
        for _ in 0..7 {
            w.step();
        }
        let distance = ((z + (1.6 + 1.8 * 2.0)) - (z + 3.0)).abs();
        assert_eq!(w.hp(1), if distance <= 2.2 { 770.0 } else { 825.0 });
    }
}

#[test]
fn only_the_first_ready_spell_in_the_equipped_order_fires_each_tick() {
    let mut w = game();
    w.auto_spell(0, command(4, &[0.0, 0.2, 5.0]).spell);
    w.auto_spell(0, command(7, &[30.0, 4.0, 3.0, 0.5, 1.0]).spell);
    w.step();
    assert_eq!(w.hp(1), 1000.0);
    assert_eq!(w.barrier(0), 200.0);
    w.step();
    assert_eq!(w.hp(1), 970.0);
    assert_eq!(w.slow(1), 0.5);
    w.step();
    assert_eq!(w.spell_count(0), 2);
}

#[test]
fn fiend_draws_aggro_but_cannot_keep_a_lane_alive_or_feed_death_stacks() {
    let mut w = Battle::default();
    let mut lord = unit(0, false, 0.0, 0.0);
    lord.abilities.deaths = semion_combat::battle::DeathBonus {
        range: 8.0,
        cap: 5,
        damage: 10.0,
        health: 0.0,
    };
    w.spawn(lord);
    let mut foe = unit(1, true, 2.0, 0.0);
    foe.stats.damage = 600.0;
    foe.stats.range = 4.0;
    w.spawn(foe);
    w.spawn(unit(2, false, 0.0, 0.0));
    w.lord(0, Some(2));
    w.cast(0, command(11, &[14.0, 6.0, 0.5, 3.0, 3.0, 2.0]));
    w.stun(1, 1);
    w.step();
    assert_eq!(w.defenders(), 1);
    assert_eq!(w.hp(2), 500.0);
    w.step();
    assert_eq!(w.hp(2), 0.0);
    assert_eq!(w.hp(0), 1000.0);
    assert_eq!(w.stacks(0), 0);
}
