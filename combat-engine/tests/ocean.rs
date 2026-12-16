use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::ocean::*;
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
fn tower(w: &mut Battle, id: u64, role: u8, water: f64) -> usize {
    let mut unit = actor(id, 0., 100., false);
    if matches!(role, SOURCE | HEALER | SUPPORT) {
        unit.stats.range = 0.;
        unit.stats.damage = 0.;
    }
    let i = w.spawn(unit);
    *w.ocean(i) = Profile {
        role,
        initial: water,
        order: id as u32,
        cap: 1000.,
        scale: 250.,
        boost: 1.,
        stop: 2500.,
        decay: 0.6,
        supply_radius: 3.,
        supply_interval: 1,
        attack_cost: 2.,
        dry_damage: 0.3,
        dry_slow: 0.6,
        dry_loss: 0.2,
        empower: 100.,
        effect: 1.5,
        cost_scale: 3.,
        ..Default::default()
    };
    i
}
fn enemy(w: &mut Battle, id: u64, x: f64, hp: f64) -> usize {
    let i = w.spawn(actor(id, x, hp, true));
    w.sleep(i, 500);
    i
}

#[test]
fn opening_is_ordered_and_the_source_counts_all_connected_towers() {
    let mut w = Battle::default();
    let a = tower(&mut w, 1, COD, 20.);
    let src = tower(&mut w, 2, SOURCE, 0.);
    let b = tower(&mut w, 3, COD, 20.);
    let src2 = tower(&mut w, 4, SOURCE, 0.);
    for i in [a, b] {
        w.ocean(i).minimum = 150.;
    }
    for i in [src, src2] {
        w.ocean(i).opening = 10.;
    }
    w.step();
    assert_eq!(w.ocean_state(a).water, 166.);
    assert_eq!(w.ocean_state(b).water, 158.);
    assert_eq!(w.ocean_state(src).supplies, 1);
    w.reset();
    let j = tower(&mut w, 5, COD, 11.);
    w.step();
    assert_eq!(w.ocean_state(j).water, 11.);
}

#[test]
fn recycling_uses_water_then_uuid_and_allocates_before_distribution() {
    let mut w = Battle::default();
    let src = tower(&mut w, 1, SOURCE, 0.);
    w.ocean(src).recycle = true;
    w.ocean(src).supply = 10.;
    let capped = tower(&mut w, 2, TANK, 1000.);
    let other = tower(&mut w, 10, COD, 50.);
    let first = tower(&mut w, 3, COD, 50.);
    let remote = tower(&mut w, 4, COD, 1.);
    w.ocean(remote).x = 4;
    w.step();
    assert_eq!(w.ocean_state(capped).water, 1000.);
    assert_eq!(w.ocean_state(first).water, 70.);
    assert_eq!(w.ocean_state(other).water, 60.);
    assert_eq!(w.ocean_state(remote).water, 1.);
}

#[test]
fn fixed_supply_links_survive_movement_but_healer_checks_current_cells() {
    let mut w = Battle::default();
    let src = tower(&mut w, 1, SOURCE, 0.);
    w.ocean(src).supply = 10.;
    let ally = tower(&mut w, 2, COD, 0.);
    w.ocean(ally).health = 40.;
    let healer = tower(&mut w, 3, HEALER, 100.);
    let p = w.ocean(healer);
    p.heal_radius = 2.;
    p.heal = 20.;
    p.ability_cost = 10.;
    p.x = 9;
    w.relocate(
        ally,
        Position {
            x: 8.,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!((w.hp(ally), w.ocean_state(ally).water), (40., 10.));
    w.relocate(
        ally,
        Position {
            x: 2.2,
            ..Default::default()
        },
    );
    w.step();
    assert_eq!((w.hp(ally), w.ocean_state(healer).water), (70., 70.));
    w.step();
    assert_eq!(w.ocean_state(ally).water, 20.);
}

#[test]
fn deployed_source_stops_both_supply_and_stack_attenuation() {
    let mut w = Battle::default();
    let first = tower(&mut w, 1, SOURCE, 0.);
    let other = tower(&mut w, 2, SOURCE, 0.);
    for i in [first, other] {
        w.ocean(i).supply = 10.;
    }
    let ally = tower(&mut w, 3, COD, 0.);
    let outsider = tower(&mut w, 4, COD, 0.);
    w.ocean(outsider).player = 42;
    w.step();
    // Two Java double allocations at 0.6 decay fall one ULP below sixteen.
    assert_eq!(w.ocean_state(ally).water, 15.999_999_999_999_998);
    w.final_defense(first, true);
    w.step();
    w.step();
    assert_eq!(w.ocean_state(ally).water, 26.);
    assert_eq!(w.ocean_state(outsider).water, 0.);
}

#[test]
fn current_uses_the_previous_charge_only_after_a_damaging_hit() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, COD, 20.);
    let p = w.ocean(i);
    p.threshold = 2.;
    p.current = 2.;
    p.current_radius = 3.;
    p.current_count = 2;
    let main = enemy(&mut w, 2, 1., 300.);
    let near = enemy(&mut w, 3, 1.5, 100.);
    let far = enemy(&mut w, 4, 2., 100.);
    w.step();
    assert_eq!((w.ocean_state(i).charges, w.hp(near)), (1, 100.));
    w.shield(main, 10., 0.);
    w.step();
    assert_eq!((w.ocean_state(i).charges, w.hp(near)), (2, 100.));
    w.step();
    assert_eq!((w.hp(main), w.hp(near), w.hp(far)), (260., 80., 100.));
    assert_eq!((w.ocean_state(i).charges, w.ocean_state(i).bursts), (2, 1));
}

#[test]
fn dry_period_counts_from_last_paid_attack_and_death_is_emitted_once() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, COD, 2.);
    let target = enemy(&mut w, 2, 1., 1000.);
    w.step();
    assert_eq!(
        (w.ocean_state(i).water, w.cooldown(i), w.hp(target)),
        (0., 3, 990.)
    );
    for _ in 0..19 {
        w.step();
    }
    assert_eq!((w.hp(i), w.ocean_state(i).dry), (100., 19));
    w.step();
    assert_eq!(w.hp(i), 80.);
    for _ in 0..80 {
        w.step();
    }
    assert_eq!(w.hp(i), 0.);
    assert!(w.events.contains(&Event::Death {
        source: 1,
        victim: 1
    }));
    w.step();
    assert!(w.events.is_empty());
}

#[test]
fn tide_restores_the_floor_after_each_payment_without_erasing_charge_progress() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, SALMON, 10.);
    let p = w.ocean(i);
    p.period = 3;
    p.duration = 2;
    p.threshold = 10.;
    p.splash_cost = 1.;
    enemy(&mut w, 2, 1., 1000.);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(
        (w.ocean_state(i).water, w.ocean_state(i).spent),
        (1000., 9.)
    );
    w.step();
    let s = w.ocean_state(i);
    assert_eq!((s.water, s.spent, s.charges), (1000., 2., 1));
    w.step();
    assert_eq!(w.ocean_state(i).water, 997.);
}

#[test]
fn transfer_respects_actual_damage_cooldown_and_lethal_hits() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1, TANK, 100.);
    let p = w.ocean(i);
    p.reduction = 0.25;
    p.transfer_cap = 7.;
    p.transfer_radius = 3.;
    p.transfer_cost = 1.;
    p.transfer_time = 3;
    let a = tower(&mut w, 2, SUPPORT, 10.);
    let b = tower(&mut w, 3, HEALER, 10.);
    let other = tower(&mut w, 4, TANK, 1.);
    let j = w.spawn(actor(5, 1., 1000., true));
    w.set_forced(j, Some(i));
    w.step();
    assert_eq!((w.hp(i), w.ocean_state(i).water), (92.5, 97.));
    assert_eq!(
        (w.ocean_state(a).water, w.ocean_state(b).water),
        (13.5, 13.5)
    );
    assert_eq!(w.ocean_state(other).water, 0.);
    w.step();
    w.step();
    assert_eq!(w.ocean_state(i).moves, 1);
    w.step();
    assert_eq!(w.ocean_state(i).moves, 2);
    let mut killer = actor(6, 1., 1000., true);
    killer.stats.damage = 1000.;
    let hitter = w.spawn(killer);
    w.set_forced(hitter, Some(i));
    w.sleep(hitter, 2);
    w.sleep(j, 3);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.hp(i), 0.);
    assert_eq!(w.ocean_state(i).moves, 2);
}
