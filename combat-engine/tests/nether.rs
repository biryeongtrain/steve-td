use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::nether::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn spawn(w: &mut Battle, id: u64, monster: bool, hp: f64) -> usize {
    w.spawn(Unit {
        id,
        uuid: id.into(),
        monster,
        lane: 1,
        position: Position {
            x: id as f64,
            ..Default::default()
        },
        stats: Stats {
            health: hp,
            damage: 10.,
            interval: 1,
            range: 8.,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    })
}
fn wave(p: Profile) -> (Battle, usize, usize) {
    let mut w = Battle::default();
    let i = spawn(&mut w, 1, false, 100.);
    *w.nether(i) = p;
    let j = spawn(&mut w, 2, true, 1000.);
    w.sleep(j, 100);
    (w, i, j)
}

#[test]
fn no_decay_outside_lane_or_at_final_defense() {
    let mut w = Battle::default();
    let i = spawn(&mut w, 1, false, 100.);
    *w.nether(i) = Profile {
        role: STRIDER,
        decay: 0.2,
        ..Default::default()
    };
    w.step();
    assert_eq!(w.hp(i), 100.);
    let j = spawn(&mut w, 2, true, 1000.);
    w.sleep(j, 10);
    w.final_defense(i, true);
    w.step();
    assert_eq!(w.hp(i), 100.);
    w.final_defense(i, false);
    w.step();
    assert_eq!(w.hp(i), 99.);
}

#[test]
fn banked_natural_loss_is_spent_once_per_attack() {
    let (mut w, i, j) = wave(Profile {
        role: STRIDER,
        decay: 1.,
        blood: 0.1,
        ..Default::default()
    });
    w.sleep(i, 4);
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(w.nether_state(i).charges, 2);
    w.step();
    assert_eq!(w.nether_state(i).charges, 1);
    assert_eq!(w.nether_state(i).loss, 5.);
    assert_eq!(w.hp(j), 980.);
    w.step();
    assert_eq!(w.nether_state(i).charges, 1);
    assert_eq!(w.hp(j), 960.);
}

#[test]
fn first_lethal_hit_is_a_transition_then_phase_limits_damage_then_one_totem() {
    let (mut w, i, j) = wave(Profile {
        role: HOGLIN,
        initial: 5.,
        revive: 0.1,
        phase: 2,
        delay: 2,
        totem_hp: 0.5,
        totem_bonus: 1.,
        blood: 0.01,
        ..Default::default()
    });
    w.sleep(j, 0);
    w.step();
    assert_eq!(w.hp(i), 10.);
    assert!(w.nether_state(i).zombie);
    assert_eq!(w.nether_state(i).phase, 2);
    assert!(!w.events.iter().any(|e| matches!(e, Event::Death { .. })));
    w.step();
    assert_eq!(w.hp(i), 1.);
    assert_eq!(w.nether_state(i).charges, 0);
    w.step();
    assert_eq!(w.hp(i), 0.);
    assert_eq!(w.revival_ticks(i), 2);
    assert_eq!(w.defenders(), 1);
    w.sleep(j, 5);
    w.step();
    assert_eq!(w.hp(i), 0.);
    let before = w.hp(j);
    w.step();
    assert_eq!(w.hp(i), 50.);
    assert_eq!(before - w.hp(j), 20.);
    for _ in 0..10 {
        w.step();
    }
    assert!(w.nether_state(i).revived);
    assert_eq!(w.defenders(), 0);
}

#[test]
fn immutable_mark_slot_expires_before_being_reapplied() {
    let (mut w, i, j) = wave(Profile {
        role: WITHER_SKELETON,
        mark: 0.5,
        stacks: 1,
        duration: 2,
        ..Default::default()
    });
    for remaining in [990., 975., 965., 950.] {
        w.step();
        assert_eq!(w.hp(j), remaining);
    }
    assert_eq!(w.nether_state(i).marks, 4);
}

#[test]
fn splash_steals_actual_damage_and_primary_steals_attempted_damage() {
    let (mut w, i, j) = wave(Profile {
        role: HOGLIN,
        initial: 40.,
        steal: 0.5,
        splash: 1.,
        radius: 3.,
        ..Default::default()
    });
    let tiny = spawn(&mut w, 3, true, 2.);
    w.set_forced(i, Some(j));
    w.step();
    assert_eq!(w.hp(i), 46.);
    assert_eq!(w.hp(tiny), 0.);
    assert_eq!(w.hp(j), 990.);
}

#[test]
fn pulse_and_extra_follow_critical_before_healing() {
    let (mut w, i, j) = wave(Profile {
        role: GHAST,
        initial: 40.,
        critical: 0.4,
        steal: 1.,
        extra: 1.,
        every: 1,
        secondary: 10.,
        pulse: 2.,
        pulse_radius: 3.,
        interval: 40,
        ..Default::default()
    });
    let other = spawn(&mut w, 3, true, 100.);
    w.sleep(other, 100);
    w.set_forced(i, Some(j));
    w.step();
    assert_eq!(w.hp(i), 100.);
    assert_eq!(w.hp(j), 970.);
    assert_eq!(w.hp(other), 70.);
    assert_eq!(w.nether_state(i).pulse, 40);
    w.step();
    assert_eq!(w.hp(j), 960.);
    assert_eq!(w.hp(other), 70.);
}

#[test]
fn wither_prefers_highest_logical_max_then_executes_in_zombie_form() {
    let (mut w, i, j) = wave(Profile {
        role: WITHER,
        initial: 1.,
        decay: 1.,
        revive: 1.,
        high: 500.,
        giant: 0.5,
        zombie_execute: 1.,
        zombie_bonus: 1.,
        ..Default::default()
    });
    let other = spawn(&mut w, 3, true, 1500.);
    w.sleep(other, 100);
    w.step();
    assert!(w.nether_state(i).zombie);
    assert_eq!(w.hp(j), 1000.);
    assert_eq!(w.hp(other), 1470.);
}

#[test]
fn timed_damage_bonus_scales_pulse_and_blood_but_never_doubles_the_bonus_on_extra_attacks() {
    let (mut w, i, j) = wave(Profile {
        role: BLAZE,
        initial: 50.,
        low: 0.7,
        damage_rate: 1.,
        damage_cap: 1.,
        critical: 0.6,
        decay: 1.,
        blood: 0.05,
        pulse: 2.,
        pulse_radius: 3.,
        interval: 40,
        every: 1,
        extra: 1.,
        secondary: 3.,
        ..Default::default()
    });
    w.step();
    assert_eq!(w.hp(j), 1000. - 15. - 30. - 15. - 7.5);
    assert_eq!(w.nether_state(i).charges, 0);
}

#[test]
fn last_goal_kill_allows_exactly_one_decay_tick_before_lane_cleanup() {
    let mut w = Battle::default();
    let i = spawn(&mut w, 1, false, 100.);
    *w.nether(i) = Profile {
        role: SKELETON,
        decay: 0.2,
        ..Default::default()
    };
    let j = spawn(&mut w, 2, true, 1.);
    w.step();
    assert_eq!(w.hp(j), 0.);
    assert_eq!(w.hp(i), 99.);
    w.step();
    assert_eq!(w.hp(i), 98.);
    w.step();
    assert_eq!(w.hp(i), 98.);
}
