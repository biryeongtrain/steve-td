use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::legion::*;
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

fn original(w: &mut Battle, id: u64, role: u32, count: u32) -> usize {
    let i = w.spawn(actor(id, 0., 100., false));
    *w.legion(i) = Profile {
        role,
        count,
        start: 100.,
        hp_ratio: 0.5,
        power_ratio: 0.5,
        range_ratio: 1.,
        interval_scale: 1.,
        player: 1,
        budget: 8,
        spread: 40,
        offset: 1.5,
        ..Default::default()
    };
    i
}
fn reserve(w: &mut Battle, n: usize) {
    for id in 0..n {
        let i = w.spawn(actor(100 + id as u64, 0., 1., false));
        w.legion(i).reserve = true;
    }
}
fn enemy(w: &mut Battle) -> usize {
    let j = w.spawn(actor(50, 1., 10000., true));
    w.sleep(j, 1000);
    j
}
#[test]
fn spread_and_budget_apply_to_the_whole_queue() {
    for (spread, budget, due) in [(40, 8, 22), (200, 1, 102)] {
        let mut w = Battle::default();
        let a = original(&mut w, 1, 7, 2);
        let b = original(&mut w, 2, 1, 1);
        for i in [a, b] {
            let p = w.legion(i);
            p.spread = spread;
            p.budget = budget;
        }
        reserve(&mut w, 3);
        w.step();
        assert_eq!(w.legion_state(a).total, budget.min(2));
        for _ in 1..due - 1 {
            w.step();
        }
        assert_eq!(w.legion_state(a).total, 2);
        w.step();
        assert_eq!(w.legion_state(a).total, 3);
        assert_eq!(w.defenders(), 2);
        assert!(!w.legion_overflow());
    }
}
#[test]
fn factory_respects_generation_limit_and_shared_budget() {
    for (count, expected) in [(4, 8), (8, 12)] {
        let mut w = Battle::default();
        let a = original(&mut w, 1, 1, count);
        let p = w.legion(a);
        p.chosen = true;
        p.extra = 12;
        p.depth = 3;
        p.child = 0.8;
        p.spread = 0;
        reserve(&mut w, 20);
        enemy(&mut w);
        for _ in 0..16 {
            w.step();
        }
        assert_eq!(w.legion_state(a).additional, expected);
        assert_eq!(w.legion_state(a).total, expected + count);
        assert!(!w.legion_overflow());
    }
}
#[test]
fn merged_materials_are_removed_per_original_and_expire_separately() {
    let mut w = Battle::default();
    let a = original(&mut w, 1, 1, 1);
    let b = original(&mut w, 2, 1, 1);
    w.legion(a).merge = true;
    w.legion(a).lifetime = 4;
    w.legion(b).merge = true;
    reserve(&mut w, 2);
    w.step();
    assert_eq!(w.legion_state(2).materials, 2);
    assert_eq!(w.hp(2), 100.);
    assert_eq!(w.legion_state(2).amount, 10.);
    w.legion_remove(b);
    assert_eq!(w.hp(2), 50.);
    assert_eq!(w.legion_state(2).amount, 5.);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.legion_state(a).total, 0);
}
#[test]
fn trick_discards_only_one_clone_and_does_not_repeat() {
    let mut w = Battle::default();
    let i = original(&mut w, 1, 7, 2);
    let p = w.legion(i);
    p.spread = 0;
    p.start = 40.;
    p.trick = true;
    p.heal = 0.3;
    reserve(&mut w, 2);
    let mut m = actor(20, 1., 500., true);
    m.stats.damage = 100.;
    let j = w.spawn(m);
    w.set_forced(j, Some(i));
    w.step();
    assert_eq!(
        (w.hp(i), w.legion_state(i).saved, w.legion_state(i).copies),
        (70., 1, 1)
    );
    w.step();
    assert_eq!(
        (w.hp(i), w.legion_state(i).copies, w.defenders()),
        (0., 1, 0)
    );
}
#[test]
fn global_clone_uses_the_dead_summoners_ratios_and_surviving_original() {
    let mut w = Battle::default();
    let i = original(&mut w, 1, GLOBAL, 1);
    let t = original(&mut w, 2, 8, 0);
    w.legion(i).hp_ratio = 0.85;
    reserve(&mut w, 1);
    let mut m = actor(20, 1., 500., true);
    m.stats.damage = 100.;
    m.stats.interval = 100;
    let j = w.spawn(m);
    w.set_forced(j, Some(i));
    w.step();
    w.step();
    assert_eq!(w.legion_state(t).queue, 1);
    w.step();
    assert_eq!((w.legion_state(t).copies, w.hp(2)), (1, 85.));
}
#[test]
fn parrot_uses_new_stack_for_period_and_existing_stack_for_damage() {
    let mut w = Battle::default();
    let mut u = actor(1, 0., 100., false);
    u.stats.interval = 20;
    let i = w.spawn(u);
    *w.legion(i) = Profile {
        role: 8,
        stack_gain: 0.2,
        stack_cap: 6,
        ..Default::default()
    };
    let j = enemy(&mut w);
    w.step();
    assert_eq!((w.hp(j), w.cooldown(i)), (9990., 17));
    for _ in 0..17 {
        w.step();
    }
    assert_eq!((w.hp(j), w.cooldown(i)), (9978., 15));
}
#[test]
fn no_slot_reports_overflow_instead_of_silent_loss() {
    let mut w = Battle::default();
    original(&mut w, 1, 1, 1);
    w.step();
    assert!(w.legion_overflow());
    w.reset();
    assert!(!w.legion_overflow());
}
