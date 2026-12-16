use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::developer::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn actor(id: u64, x: f64, hp: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position {
            x,
            ..Default::default()
        },
        stats: Stats {
            health: hp,
            damage: 10.,
            interval: 1,
            range: 8.,
            priority: id as f64,
            ..Default::default()
        },
        abilities: Abilities::default(),
        reward: 0,
        damage_type: DamageType::Physical,
    }
}

fn build(w: &mut Battle, role: u32, bugs: u32) -> usize {
    let i = w.spawn(actor(1, 0., 100., false));
    *w.developer(i) = Profile {
        role,
        bugs,
        quiet: 60,
        base_hp: 100.,
        start: 100.,
        level1: 3,
        level2: 5,
        level3: 7,
        ..Default::default()
    };
    i
}
fn foe(w: &mut Battle, id: u64, x: f64, hp: f64, kind: u32) -> usize {
    let j = w.spawn(actor(id, x, hp, true));
    w.developer_enemy(j, kind, j as u32);
    w.sleep(j, 500);
    j
}
#[test]
fn first_miss_still_commits_cache_and_species() {
    let mut w = Battle::default();
    let i = build(&mut w, 1, FIRST_MISS | CACHE_MISS | HARDCODED);
    let p = w.developer(i);
    p.cache = 10;
    p.species = 2.;
    p.wrong = 0.6;
    let a = foe(&mut w, 2, 1., 100., 3);
    let b = foe(&mut w, 3, 2., 100., 1);
    w.set_forced(i, Some(a));
    w.step();
    assert_eq!(
        (w.hp(a), w.cooldown(i), w.developer_state(i).latched),
        (100., 11, 3)
    );
    w.ready(i);
    w.step();
    assert_eq!((w.hp(a), w.cooldown(i)), (80., 1));
    w.set_forced(i, Some(b));
    w.step();
    assert_eq!((w.hp(b), w.cooldown(i)), (94., 11));
}
#[test]
fn ability_building_is_not_a_defender_and_zombie_keeps_the_lane_only() {
    let mut w = Battle::default();
    let _ability = build(&mut w, 8, 0);
    w.step();
    assert_eq!(w.defenders(), 0);
    w.reset();
    let i = build(&mut w, 2, ZOMBIE_PROCESS);
    w.developer(i).zombie = 3;
    let mut mob = actor(2, 1., 200., true);
    mob.stats.damage = 140.;
    let j = w.spawn(mob);
    w.step();
    assert_eq!((w.hp(i), w.hp(j), w.defenders()), (0., 190., 1));
    w.step();
    w.step();
    assert_eq!((w.hp(j), w.defenders()), (190., 1));
    w.step();
    assert_eq!(w.defenders(), 0);
}
#[test]
fn collection_sacrifices_the_first_largest_patch_bucket_once() {
    let mut w = Battle::default();
    let i = build(&mut w, 2, GARBAGE_COLLECTION);
    let p = w.developer(i);
    p.count_attack = 2;
    p.count_health = 2;
    p.attack = 0.5;
    p.health = 0.25;
    p.collect = 0.25;
    let mut x = actor(10, 1., 1000., true);
    x.stats.damage = 140.;
    w.spawn(x);
    w.step();
    let s = w.developer_state(i);
    assert_eq!(
        (
            s.attack_count,
            s.defense_count,
            s.attack,
            s.collected,
            w.hp(i)
        ),
        (1, 2, 0.25, 1, 125.)
    );
    w.step();
    assert_eq!(w.hp(i), 0.);
}
#[test]
fn overkill_ticks_every_six_ticks_after_a_kill_and_does_not_follow_its_victim() {
    let mut w = Battle::default();
    let i = build(&mut w, 4, OVERKILL);
    let p = w.developer(i);
    p.share = 0.5;
    p.overkill = 8;
    let a = foe(&mut w, 2, 1., 5., 1);
    let b = foe(&mut w, 3, 1.5, 150., 1);
    w.set_forced(i, Some(a));
    w.step();
    w.set_delay(i, 100);
    w.relocate(
        a,
        Position {
            x: 20.,
            ..Default::default()
        },
    );
    for _ in 0..8 {
        w.step();
    }
    assert_eq!(
        (w.developer_state(i).pulses, w.developer_state(i).overkill),
        (2, 0)
    );
    assert!(w.hp(b) <= 140.);
}
#[test]
fn intended_waives_bonus_conditions_but_not_owned_disadvantages() {
    let mut p = Profile {
        intended: true,
        bugs: BUFFER_OVERRUN | LAZY_LOADING | HARDCODED,
        copied: BOUNDARY,
        edge_gain: 2.,
        copy_ratio: 0.5,
        crowd: 0.6,
        few: 0.4,
        lazy: 0.5,
        warmed: 1.3,
        species: 2.,
        wrong: 0.6,
        ..Default::default()
    };
    let s = State {
        latched: 4,
        ticks: 199,
        candidates: 1,
        ..Default::default()
    };
    assert_eq!(
        p.bugs_multiplier(&s, 0., 1., 8., 9),
        1.5 * 1.6 * 0.6 * 2. * 0.6 * 0.5 * 1.3
    );
    p.bugs = 0;
    p.copied = HARDCODED;
    assert_eq!(p.bugs_multiplier(&s, 0., 1., 8., 9), 1.5);
}
#[test]
fn stall_and_null_pointer_draw_once_before_the_attack_stream() {
    let mut p = Profile {
        bugs: NULL_POINTER,
        ..Default::default()
    };
    p.begin_wave(0, 0.74, 1, 0.25, 60);
    assert!(p.offline);
    assert_eq!(p.stall, 60);
    let mut w = Battle::default();
    let i = build(&mut w, 3, 0);
    w.developer(i).stall = 3;
    let a = foe(&mut w, 2, 1., 100., 1);
    w.step();
    w.step();
    assert_eq!(w.hp(a), 100.);
    w.step();
    assert_eq!(w.hp(a), 90.);
}
#[test]
fn cap_and_warmup_at_exact_thresholds() {
    let p = Profile {
        bugs: LAZY_LOADING | MEMORY_LEAK | INTEGER_OVERFLOW,
        leak: 20,
        leak_step: 0.06,
        leak_cap: 0.6,
        lazy: 0.5,
        warmed: 1.3,
        ceiling: 3.,
        overflow: 0.1,
        ..Default::default()
    };
    assert_eq!(p.period(20, 10), 42);
    assert_eq!(p.resolve(10., 30.), 30.);
    assert_eq!(p.resolve(10., 30.1), 1.);
    assert_eq!(
        p.bugs_multiplier(
            &State {
                ticks: 199,
                ..Default::default()
            },
            0.,
            1.,
            8.,
            0
        ),
        0.5
    );
    assert_eq!(
        p.bugs_multiplier(
            &State {
                ticks: 200,
                ..Default::default()
            },
            0.,
            1.,
            8.,
            0
        ),
        1.3
    );
}
