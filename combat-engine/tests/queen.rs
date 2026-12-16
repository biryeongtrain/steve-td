use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::queen::{self, Profile, Slot};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

const POKER: [f64; 11] = [0., 0.1, 0.15, 0.2, 0.25, 0.3, 0.4, 0.5, 0.65, 0.8, 1.];
const LOW: [f64; 8] = [1., 0.65, 0.4, 0.25, 0.15, 0.1, 0.05, 0.05];

#[test]
fn all_high_hands_and_wild_flush_assignment() {
    for (score, cards) in [
        [1, 2, 3, 4, 19],
        [1, 2, 3, 4, 14],
        [1, 2, 3, 15, 14],
        [1, 2, 3, 14, 27],
        [1, 2, 3, 4, 18],
        [1, 2, 3, 4, 6],
        [1, 2, 15, 14, 27],
        [1, 2, 40, 14, 27],
        [1, 2, 3, 4, 5],
        [10, 11, 12, 13, 1],
        [1, 1, 14, 27, 40],
    ]
    .into_iter()
    .enumerate()
    {
        assert_eq!(queen::best(cards, 0).score, score as u8);
    }
    let hand = queen::best([10, 11, 12, 13, 26], 16);
    assert_eq!(hand.score, 9);
    assert_eq!(hand.faces, [10, 11, 12, 13, 1]);
    assert_eq!(queen::best([1, 14, 27, 40, 12], 16).faces[4], 1);
    assert!(queen::packed([0., 1., 2., 3., 4.], 0.).is_none());
}

#[test]
fn overlapping_rows_keep_each_best_hand_and_low_bonus_applies_once() {
    let mut cards = [2, 2, 2, 2, 2, 3].map(|face| Slot {
        face,
        ..Default::default()
    });
    assert_eq!(queen::row(&mut cards, false, POKER, LOW, 0.4), 1.5);
    assert_eq!(cards[4].hand, 10);
    assert_eq!(cards[5].hand, 7);
    assert_eq!(queen::low([1, 15, 3, 4, 5], 0), 0);
    assert_eq!(queen::low([1, 23, 11, 12, 13], 0), 0);
    assert_eq!(queen::low([1, 2, 3, 4, 6], 0), 0);
    assert_eq!(queen::low([1, 2, 3, 4, 14], 0), 0);
    let mut low = [1, 15, 29, 45, 13, 9].map(|face| Slot {
        face,
        ..Default::default()
    });
    low[4].joker = true;
    assert_eq!(queen::row(&mut low, true, POKER, LOW, 0.4), 0.4);
    assert_eq!(low[4].face, 13);
    assert_eq!(low[4].hand, 6);
    assert_eq!(low[5].hand, 9);
    assert!(!low[4].row_joker);
}

fn actor(id: u64, monster: bool, x: f64, health: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        stats: Stats {
            health,
            range: if monster { 0. } else { 9. },
            interval: 1,
            ..Default::default()
        },
        position: Position {
            x,
            ..Default::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 3,
    }
}

fn ruler(world: &mut Battle) -> usize {
    let i = world.spawn(actor(1, false, 0., 100.));
    *world.queen(i) = Profile {
        shrink: 0.98,
        stat_min: 0.2,
        visual_min: 0.5,
        floor: 5.,
        trigger: 0.2,
        points: 7.,
        cost: 400,
        contact: 1.,
        speed: 1.,
        cap: 2.,
        growth: 0.05,
        period: 1,
        slow: 0.55,
        slow_ticks: 2,
        ..Default::default()
    };
    world.queen_waypoint(i, Position::default());
    world.queen_waypoint(
        i,
        Position {
            x: 4.,
            ..Default::default()
        },
    );
    i
}

#[test]
fn repeated_shrink_respects_independent_stat_and_health_limits() {
    let mut w = Battle::default();
    ruler(&mut w);
    let j = w.spawn(actor(2, true, 2., 1500.));
    for _ in 0..100 {
        w.step();
    }
    assert_eq!(w.queen_scale(j), 0.2);
    assert_eq!(w.queen_visual(j), 0.5);
    assert_eq!(w.queen_slow(j), 0.7);
    // Each scale reads min(entity float HP, logical double HP) and keeps the current health ratio.
    assert_eq!(w.effective_max_health(j), 5.000001951162902);
    assert_eq!(w.hp(j), 5.000000000000001);
    assert_eq!(w.queen_points(j), 282.32761059095617);
}

#[test]
fn return_pass_resets_contacts_and_only_kills_once() {
    let mut w = Battle::default();
    let i = ruler(&mut w);
    let p = w.queen(i);
    p.initial_charge = 399.;
    p.returning = true;
    let j = w.spawn(actor(2, true, 1., 5.));
    w.step();
    assert_eq!(w.queen_charge(i), 0.);
    w.step();
    assert!(w.hp(j) > 0.);
    assert!(w.queen_slow(j) > 0.55);
    for _ in 0..7 {
        w.step();
    }
    assert_eq!(w.queen_executions(i), 1);
    assert_eq!(w.queen_threshold(i), 5.25);
    assert_eq!(w.hp(j), 0.);
    assert!(w.queen_runner(i).is_none());
    assert_eq!(queen::grow(5., 500., 2., 5., 0.05), 5.5);
    w.reset();
    let fresh = ruler(&mut w);
    w.step();
    assert_eq!(w.queen_threshold(fresh), 5.);
    assert_eq!(w.queen_executions(fresh), 0);
}

#[test]
fn single_contact_spares_large_enemy_and_spawn_bounds_extend_last_tick() {
    let mut w = Battle::default();
    let i = ruler(&mut w);
    let p = w.queen(i);
    p.initial_charge = 399.;
    p.min_x = 3.;
    p.max_x = 6.;
    p.min_z = -3.;
    p.max_z = 3.;
    let j = w.spawn(actor(2, true, 1., 5.));
    let mut far = actor(3, true, 4., 5.);
    far.position.z = 2.;
    let k = w.spawn(far);
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(w.hp(k), 5.);
    w.step();
    assert_eq!(w.hp(j), 5.);
    assert_eq!(w.hp(k), 0.);
    assert_eq!(w.queen_executions(i), 1);
}

#[test]
fn heart_retries_without_a_wound_and_reduces_incoming_damage() {
    let mut w = Battle::default();
    let i = w.spawn(actor(1, false, 0., 100.));
    *w.queen(i) = Profile {
        role: 1,
        period: 20,
        heal: 9.,
        heal_radius: 4.,
        heal_period: 1,
        armor: 0.25,
        ..Default::default()
    };
    w.step();
    w.step();
    assert_eq!(w.queen_recovery(i), 0);
    let mut enemy = actor(2, true, 1., 100.);
    enemy.stats.damage = 20.;
    enemy.stats.range = 2.;
    enemy.stats.interval = 20;
    w.spawn(enemy);
    w.step();
    assert_eq!(w.hp(i), 85.);
    w.step();
    assert_eq!(w.hp(i), 94.);
    assert_eq!(w.queen_recovery(i), 1);
}

#[test]
fn card_death_shrinks_nearby_targets_once() {
    let mut w = Battle::default();
    let i = w.spawn(actor(1, false, 0., 20.));
    *w.queen(i) = Profile {
        role: 3,
        period: 20,
        shrink: 0.98,
        stat_min: 0.2,
        visual_min: 0.5,
        floor: 5.,
        death: 1.5,
        death_radius: 3.,
        ..Default::default()
    };
    let mut attacker = actor(2, true, 1., 100.);
    attacker.stats.damage = 25.;
    attacker.stats.range = 2.;
    let j = w.spawn(attacker);
    let k = w.spawn(actor(3, true, 3.1, 100.));
    w.step();
    w.step();
    assert_eq!(w.hp(i), 0.);
    assert_eq!(w.queen_scale(j), 0.9701505037879432);
    assert_eq!(w.queen_scale(k), 1.);
}
