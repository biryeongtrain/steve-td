use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::end::Stack;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
use semion_combat::warlock::{self, BASE, MELEE, OTHER, Profile, RANGED, State};

fn point(x: f64) -> Position {
    Position {
        x,
        ..Default::default()
    }
}

fn actor(id: u64, monster: bool, hp: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        monster,
        lane: 1,
        position: point(1.),
        reward: 1,
        stats: Stats {
            health: hp,
            damage,
            interval: 20,
            range: if damage > 0. { 10. } else { 0. },
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        abilities: Abilities::default(),
    }
}

fn core(w: &mut Battle, id: u64, path: u8) -> usize {
    let i = w.spawn(actor(id, false, 100., 10.));
    *w.warlock(i) = Profile {
        core: true,
        path,
        trigger: if path == BASE { 0. } else { 0.65 },
        radius: 6.,
        completion: 30.,
        round_stat: 0.5,
        hp_keep: 0.025,
        damage_keep: 0.05,
        speed_cap: 15,
        minimum: 5,
        required: 1400,
        awaken_threshold: 0.4,
        awaken_heal: 800.,
        ..Default::default()
    };
    w.sleep(i, 100);
    i
}
fn pet(w: &mut Battle, id: u64, path: u8, grid: f64, priority: f64) -> usize {
    let i = w.spawn(actor(id, false, 70., 0.));
    *w.warlock(i) = Profile {
        path,
        grid: point(grid),
        priority,
        sacrifice_damage: 5.,
        sacrifice_interval: 17,
        ..Default::default()
    };
    i
}

fn hit(w: &mut Battle, i: usize, amount: f64) -> usize {
    let enemy = w.spawn(actor(900, true, 1000., amount));
    w.set_forced(enemy, Some(i));
    w.step();
    enemy
}

#[test]
fn fatal_absorption_uses_grid_order_and_no_kill_credit() {
    let mut w = Battle::default();
    let c = core(&mut w, 1, BASE);
    w.warlock(c).round_stat = 0.;
    let right = pet(&mut w, 2, OTHER, 6., 2.);
    let left = pet(&mut w, 3, MELEE, -6., 2.);
    let foreign = pet(&mut w, 4, RANGED, 0., 0.);
    w.warlock(foreign).owner = 1;
    let excluded = pet(&mut w, 5, OTHER, 0., 0.);
    w.warlock(excluded).excluded = true;
    let outside = pet(&mut w, 6, RANGED, 7., 0.);
    hit(&mut w, c, 150.);
    assert_eq!(w.hp(c), 31.75);
    assert_eq!(w.hp(left), 0.);
    for i in [right, foreign, excluded, outside] {
        assert_eq!(w.hp(i), 70.);
    }
    assert!(
        w.events
            .iter()
            .all(|e| !matches!(e, Event::Death { .. } | Event::Reward(..)))
    );
    assert_eq!(w.warlock_state(c).unwrap().round, 1);
    w.reset();
    let c = core(&mut w, 1, BASE);
    hit(&mut w, c, 150.);
    assert_eq!(w.hp(c), 0.);
    assert!(w.events.contains(&Event::Death {
        source: 900,
        victim: 1
    }));
}

#[test]
fn partnership_shares_stats_once_without_interval_or_counters() {
    let mut w = Battle::default();
    let c = core(&mut w, 1, RANGED);
    w.warlock(c).partner = true;
    w.warlock(c).growth = 0.25;
    let peer = core(&mut w, 2, MELEE);
    let stranger = core(&mut w, 3, RANGED);
    w.warlock(stranger).owner = 2;
    let chosen = pet(&mut w, 4, RANGED, 4., 1.);
    pet(&mut w, 5, RANGED, 2., 2.);
    pet(&mut w, 6, MELEE, 1., 0.);
    hit(&mut w, c, 80.);
    let a = w.warlock_state(c).unwrap();
    let b = w.warlock_state(peer).unwrap();
    assert_eq!(w.hp(chosen), 0.);
    assert_eq!((a.pets, a.round, a.total, a.interval), (1, 1, 1, 17));
    assert_eq!((b.pets, b.round, b.total, b.interval), (1, 0, 0, 20));
    assert_eq!((b.permanent_damage, b.permanent_health), (0.3125, 2.1875));
    assert_eq!((b.round_health, b.round_damage), (35., 2.5));
    assert_eq!(w.warlock_state(stranger).unwrap().permanent_health, 0.);
    assert_eq!(w.hp(peer), 137.1875);
}

#[test]
fn normal_death_applies_the_right_effect_and_loses_the_pet_aura() {
    for path in [MELEE, RANGED] {
        let mut w = Battle::default();
        let c = core(&mut w, 1, path);
        w.warlock(c).pet_damage = 0.1;
        w.warlock(c).pet_damage_cap = 0.2;
        let donor = pet(&mut w, 2, path, 1., 1.);
        let p = w.warlock(donor);
        p.death_radius = 20.;
        p.death_ticks = 5;
        p.debuff = 0.2;
        let enemy = hit(&mut w, donor, 80.);
        let s = w.warlock_state(c).unwrap();
        assert_eq!((s.pets, s.round, s.attack), (0, 0, 10.));
        w.sleep(c, 0);
        w.set_forced(enemy, Some(c));
        w.ready(enemy);
        w.step();
        if path == MELEE {
            assert_eq!((w.hp(enemy), w.cooldown(enemy)), (988., 20));
        } else {
            assert_eq!((w.hp(enemy), w.cooldown(enemy)), (990., 25));
        }
    }
}

#[test]
fn last_survivor_and_awakening_must_be_checked_after_healing() {
    let mut w = Battle::default();
    let c = core(&mut w, 1, MELEE);
    w.warlock(c).unlocked = true;
    pet(&mut w, 2, MELEE, 1., 20.);
    let enemy = hit(&mut w, c, 95.);
    assert!(!w.warlock_state(c).unwrap().awakened);
    assert_eq!(w.hp(c), 71.75);
    w.sleep(enemy, 100);
    hit(&mut w, c, 30.);
    assert!(w.warlock_state(c).unwrap().awakened);
    assert_eq!(w.hp(c), 136.75);
    assert!(!warlock::can_awaken(true, true, 0., 0.6));
    assert!(!warlock::can_awaken(true, false, 0.1, 0.6));
    assert!(!warlock::can_awaken(false, true, 0.1, 0.6));
    assert!(warlock::can_awaken(true, true, 0.6, 0.6));
}

#[test]
fn round_and_permanent_counters_use_opposite_paths_and_local_caps() {
    let mut p = Profile {
        path: MELEE,
        life: Stack {
            step: 1,
            bonus: 0.01,
            cap: 0.14,
        },
        defense: Stack {
            step: 10,
            bonus: 0.025,
            cap: 0.3,
        },
        splash: Stack {
            step: 1,
            bonus: 0.25,
            cap: 2.,
        },
        minimum: 5,
        speed_step: 0.5,
        speed_cap: 15,
        ..Default::default()
    };
    let stats = Stats {
        interval: 20,
        ..Default::default()
    };
    let mut s = State {
        round: 3,
        total: 37,
        ..Default::default()
    };
    p.refresh(&mut s, stats, false);
    assert_eq!(
        (s.interval, s.steal, s.splash, s.reduction),
        (19, 0., 0.75, 0.025 * 3.)
    );
    s.round = 32;
    p.refresh(&mut s, stats, true);
    assert_eq!((s.interval, s.steal), (5, 0.14));
    p.path = RANGED;
    p.life.cap = 0.08;
    p.defense = Stack {
        step: 4,
        bonus: 0.15,
        cap: 0.15,
    };
    s.round = 3;
    p.refresh(&mut s, stats, false);
    assert_eq!((s.steal, s.splash, s.reduction), (0.08, 2., 0.));
    s.round = 4;
    p.refresh(&mut s, stats, false);
    assert_eq!(s.reduction, 0.15);
    assert_eq!(warlock::scale(300., 100., 0.), 300.);
    assert_eq!(warlock::scale(300., 0., 5.), 300.);
}
