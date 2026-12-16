use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::body::{Profile, Role};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn unit(id: u64, x: f64, monster: bool, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id as u128,
        monster,
        lane: 1,
        position: Position { x, y: 0.0, z: 0.0 },
        stats: Stats {
            damage,
            interval: 1,
            range: 6.0,
            health: 100.0,
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 3,
    }
}

fn heart(w: &mut Battle, interval: u32) -> usize {
    let mut tower = unit(1, 0.0, false, 0.0);
    tower.stats.interval = interval;
    let slot = w.spawn(tower);
    *w.body(slot) = Profile {
        role: Role::Heart,
        per_reduction: 1,
        cap: 2,
        ..Profile::default()
    };
    slot
}

#[test]
fn organs_are_idle_without_a_heart_and_sleep_freezes_cooldowns() {
    let mut w = Battle::default();
    let eye = w.spawn(unit(2, 0.0, false, 5.0));
    *w.body(eye) = Profile {
        role: Role::Eye,
        width: 1.0,
        direction: [1.0, 0.0],
        ..Profile::default()
    };
    let m = w.spawn(unit(3, 2.0, true, 0.0));
    for _ in 0..30 {
        w.step();
    }
    assert_eq!(w.hp(m), 100.0);
    let h = heart(&mut w, 2);
    w.body(h).double_every = 2.0;
    w.step();
    w.sleep(h, 2);
    for _ in 0..2 {
        w.step();
        assert_eq!(w.cooldown(h), 2);
    }
    for _ in 0..2 {
        w.step();
        assert_eq!(w.hp(m), 95.0);
    }
    w.step();
    assert_eq!(w.hp(m), 85.0);
    assert_eq!(w.pulses(h), 3);
    w.sleep(eye, 3);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.hp(m), 85.0);
    w.reset();
    let i = w.spawn(unit(4, 0.0, false, 5.0));
    assert_eq!(w.pulses(i), 0);
}

#[test]
fn dead_primary_still_chains_and_the_second_hit_checks_magic_shields() {
    let mut w = Battle::default();
    heart(&mut w, 1);
    let organ = w.spawn(unit(2, 0.0, false, 10.0));
    *w.body(organ) = Profile {
        role: Role::Paired,
        radius: 4.0,
        extra: 1,
        magic: 14.0,
        slow: 0.35,
        ticks: 2,
        ..Profile::default()
    };
    let mut first = unit(3, 1.0, true, 0.0);
    first.stats.health = 1.0;
    first.stats.priority = 20.0;
    w.spawn(first);
    let m = w.spawn(unit(4, 1.5, true, 0.0));
    w.shield(m, 0.0, 4.0);
    let rear = w.spawn(unit(5, 2.5, true, 0.0));
    w.step();
    assert_eq!(w.hp(m), 90.0);
    assert_eq!(w.hp(rear), 100.0);
    assert!(w.events.contains(&Event::Reward(2, 3)));
    w.step();
    w.step();
    assert_eq!(w.hp(m), 70.0);
    assert_eq!(w.shields(m), [0.0; 2]);
    assert_eq!(w.hp(rear), 90.0);
    assert_eq!(w.slow(m), 0.35);
    w.step();
    w.step();
    assert_eq!(w.slow(m), 0.0);
}

#[test]
fn skin_reduction_caps_at_three_and_one_large_hit_cannot_create_multiple_beats() {
    let mut w = Battle::default();
    let h = heart(&mut w, 20);
    w.body(h).trigger_cooldown = 3.0;
    let skin = w.spawn(unit(2, 0.0, false, 1.0));
    *w.body(skin) = Profile {
        role: Role::Skin,
        ticks: 5,
        reduction: 0.1,
        loss_ratio: 0.05,
        ..Profile::default()
    };
    let m = w.spawn(unit(3, 1.0, true, 15.0));
    w.set_forced(m, Some(skin));
    w.step();
    assert_eq!(w.hp(skin), 86.5);
    assert_eq!(w.pulses(h), 2);
    assert_eq!(w.cooldown(h), 20);
    for _ in 0..2 {
        w.step();
        assert_eq!(w.pulses(h), 2);
    }
    w.step();
    assert_eq!(w.pulses(h), 3);
    assert_eq!(w.skin(skin), 0.1 + 0.1 + 0.1);
    w.stun(m, 10);
    for _ in 0..5 {
        w.step();
    }
    assert_eq!(w.skin(skin), 0.0);
}

#[test]
fn adrenaline_shortens_pending_interval_only_once_and_real_deaths_reduce_later_periods() {
    let mut w = Battle::default();
    let h = heart(&mut w, 10);
    let p = w.body(h);
    p.threshold = 0.5;
    p.heal = 0.3;
    p.fast_beats = 2;
    p.fast_ratio = 0.5;
    let skin = w.spawn(unit(2, 1.0, false, 0.0));
    w.body(skin).role = Role::Skin;
    let m = w.spawn(unit(3, 0.0, true, 55.0));
    w.set_forced(m, Some(h));
    w.step();
    assert_eq!(w.hp(h), 75.0);
    assert_eq!(w.cooldown(h), 5);
    w.step();
    assert_eq!(w.hp(h), 20.0);
    w.set_forced(m, Some(skin));
    w.step();
    w.step();
    assert_eq!(w.stacks(h), 1);
    w.stun(m, 24);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.cooldown(h), 5);
    for _ in 0..6 {
        w.step();
    }
    assert_eq!(w.cooldown(h), 9);
}

#[test]
fn primary_choice_prefers_priority_and_brain_precedes_eye() {
    let mut w = Battle::default();
    heart(&mut w, 20);
    let brain = w.spawn(unit(2, 0.0, false, 10.0));
    *w.body(brain) = Profile {
        role: Role::Brain,
        radius: 0.5,
        vulnerable: 0.2,
        weaken: 0.3,
        ticks: 100,
        ..Profile::default()
    };
    let eye = w.spawn(unit(3, 0.0, false, 10.0));
    *w.body(eye) = Profile {
        role: Role::Eye,
        width: 0.1,
        direction: [1.0, 0.0],
        ..Profile::default()
    };
    let near = w.spawn(unit(4, -1.0, true, 0.0));
    let mut enemy = unit(5, 2.0, true, 10.0);
    enemy.stats.priority = 10.0;
    let far = w.spawn(enemy);
    w.set_forced(far, Some(brain));
    w.step();
    assert_eq!(w.hp(far), 78.0);
    assert_eq!(w.hp(near), 100.0);
    assert_eq!(w.hp(brain), 93.0);
    w.body(eye).align_nearest = true;
    w.ready(0);
    w.step();
    assert_eq!(w.hp(near), 90.0);
}
