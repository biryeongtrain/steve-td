use semion_combat::advanced::{self, Legacy, Pack};
use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn unit(id: u64, monster: bool, x: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position { x, y: 0., z: 0. },
        stats: Stats {
            health: 100.,
            range: if damage > 0. { 8. } else { 0. },
            damage,
            interval: 1,
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        abilities: Abilities::default(),
        reward: 0,
    }
}

fn pig(w: &mut Battle, id: u64, tier: u32) -> usize {
    let slot = w.spawn(unit(id, false, 0., 0.));
    *w.adv_animal(slot) = Pack {
        kind: advanced::PIG,
        tier,
        limit: 2,
        per_health: 10.,
        survivor: 2.,
        leader_hp: 0.15,
        full_defense: 0.3,
        leader_defense: 0.05,
        ..Default::default()
    };
    slot
}

fn kill(w: &mut Battle, source: usize, victim: usize) {
    w.set_forced(source, Some(victim));
    w.step();
    assert_eq!(w.hp(victim), 0.);
}

#[test]
fn wave_roster_ignores_copies_other_owners_lanes_species_and_midwave_spawns() {
    let mut w = Battle::default();
    let lead = pig(&mut w, 1, 4);
    let first = pig(&mut w, 2, 2);
    let second = pig(&mut w, 3, 1);
    let last = pig(&mut w, 4, 1);
    let copy = pig(&mut w, 5, 2);
    w.adv_animal(copy).temporary = true;
    let outsider = pig(&mut w, 6, 3);
    w.adv_animal(outsider).owner = 2;
    let wolf = pig(&mut w, 7, 1);
    w.adv_animal(wolf).kind = advanced::WOLF;
    let lane = w.spawn(Unit {
        lane: 2,
        ..unit(8, false, 0., 0.)
    });
    *w.adv_animal(lane) = *w.adv_animal(lead);
    let killer = w.spawn(unit(9, true, 0., 1000.));
    kill(&mut w, killer, copy);
    assert_eq!(w.pack_remaining(lead), 3);
    let late = pig(&mut w, 10, 1);
    kill(&mut w, killer, first);
    assert_eq!(w.hp(lead), 110.);
    kill(&mut w, killer, second);
    assert_eq!(w.hp(lead), 120.);
    assert!(!w.pack_stats(lead).unwrap().leader);
    kill(&mut w, killer, last);
    let p = w.pack_stats(lead).unwrap();
    assert_eq!((p.stacks, p.power, p.last, p.leader), (2, 2, true, true));
    assert_eq!(w.hp(lead), 120. * (1.15 * 2.));
    assert_eq!(p.defense, 0.35);
    for i in [late, lane, wolf, outsider] {
        assert_eq!(w.pack_stats(i).unwrap().stacks, 0);
        assert!(!w.pack_stats(i).unwrap().last);
    }
    w.reset();
    let single = pig(&mut w, 1, 4);
    w.step();
    assert_eq!(w.hp(single), 100.);
    assert!(!w.pack_stats(single).unwrap().last);
}

#[test]
fn low_tier_and_incomplete_survivors_double_power_only() {
    for tier in 1..=4 {
        let mut w = Battle::default();
        let survivor = pig(&mut w, 1, tier);
        let friend = pig(&mut w, 2, 1);
        let killer = w.spawn(unit(3, true, 1., 1000.));
        kill(&mut w, killer, friend);
        let p = w.pack_stats(survivor).unwrap();
        assert_eq!((p.stacks, p.power, p.last, p.leader), (1, 2, true, false));
        assert_eq!(w.hp(survivor), 120.);
    }
}

#[test]
fn fox_bonus_uses_origin_and_caps_while_its_owner_moves() {
    let mut w = Battle::default();
    let mut fox_unit = unit(1, false, 0., 500.);
    fox_unit.stats.speed = 1.;
    let fox = w.spawn(fox_unit);
    *w.adv_animal(fox) = Pack {
        kind: advanced::FOX,
        tier: 1,
        limit: 4,
        kill_gain: 0.4,
        kill_cap: 1.,
        initial_gain: 0.4,
        ..Default::default()
    };
    for (id, x, expected) in [(2, 1., 0.8), (3, 9., 0.8), (4, 8., 1.)] {
        let victim = w.spawn(unit(id, true, x, 0.));
        if id == 3 {
            w.set_forced(fox, Some(victim));
            w.step();
            assert_eq!(w.position(fox).x, 1.);
        }
        kill(&mut w, fox, victim);
        assert_eq!(w.fox_bonus(fox), expected);
    }
}

fn undead(w: &mut Battle, id: u64, kind: u8, x: f64) -> usize {
    let i = w.spawn(unit(id, false, x, 0.));
    *w.adv_undead(i) = Legacy {
        kind,
        base_health: 100.,
        radius: 5.,
        ratio: 0.12,
        flat: 50.,
        caps: [0.64, 0.96, 84., 400.],
        ..Default::default()
    };
    i
}

#[test]
fn legacy_chooses_two_nearest_in_order_and_carries_husk_conversion_to_next_wave() {
    let mut w = Battle::default();
    let melee = undead(&mut w, 1, advanced::MELEE, 0.);
    let ranged = undead(&mut w, 2, advanced::RANGED, 0.);
    w.adv_undead(ranged).flat = 10.5;
    let husk = undead(&mut w, 3, advanced::ZOMBIE, 2.);
    let drowned = undead(&mut w, 4, advanced::DROWNED, 1.);
    let horse = undead(&mut w, 5, advanced::HORSE, -2.);
    let zombie = undead(&mut w, 6, advanced::ZOMBIE, 4.);
    let capped = undead(&mut w, 7, advanced::ZOMBIE, 0.);
    w.adv_undead(capped).previous = [0.64, 0.96, 0., 400.];
    let copy = undead(&mut w, 8, advanced::DROWNED, 0.);
    w.adv_undead(copy).temporary = true;
    let other = undead(&mut w, 9, advanced::ZOMBIE, 0.);
    w.adv_undead(other).owner = 3;
    let far = undead(&mut w, 10, advanced::ZOMBIE, 5.001);
    let killer = w.spawn(unit(11, true, 0., 1000.));
    let scratch = w.spawn(unit(12, true, 0., 25.));
    for i in [husk, drowned] {
        w.sleep(killer, 1);
        w.set_forced(scratch, Some(i));
        w.step();
    }
    w.sleep(scratch, 10);
    kill(&mut w, killer, melee);
    assert!(w.legacy(melee).unwrap().given);
    assert_eq!(w.hp(husk), 75. / 100. * 112.);
    assert_eq!(w.hp(drowned), 125.);
    assert_eq!(w.legacy(husk).unwrap().previous, [0., 0.12, 0., 50.]);
    assert_eq!(w.legacy(drowned).unwrap().previous, [0., 0., 0., 50.]);
    kill(&mut w, killer, ranged);
    assert_eq!(w.legacy(horse).unwrap().previous, [0., 0., 10.5, 0.]);
    assert_eq!(w.legacy(zombie).unwrap().previous, [0.12, 0., 0., 0.]);
    for i in [capped, far, copy, other] {
        assert!(!w.legacy(i).unwrap().received);
    }
    let prior = w.legacy(husk).unwrap().previous;
    w.reset();
    let upgraded = undead(&mut w, 1, advanced::DROWNED, 0.);
    w.adv_undead(upgraded).previous = prior;
    w.step();
    assert_eq!(w.hp(upgraded), 150.);
    assert!(!w.legacy(upgraded).unwrap().received);
}

#[test]
fn skeleton_horse_hits_nearest_two_by_legacy_progress_and_never_the_primary_twice() {
    let mut w = Battle::default();
    let horse = w.spawn(unit(1, false, 0., 10.));
    *w.adv_undead(horse) = Legacy {
        kind: advanced::SKELETON_HORSE,
        base_damage: 10.,
        base_health: 100.,
        caps: [1., 1., 20., 400.],
        previous: [0., 0., 10., 0.],
        splash_radius: 3.,
        splash_ratio: 0.8,
        splash_targets: 2,
        ..Default::default()
    };
    let a = w.spawn(unit(2, true, 1., 0.));
    let b = w.spawn(unit(3, true, 3., 0.));
    let c = w.spawn(unit(4, true, 0., 0.));
    let d = w.spawn(unit(5, true, 2., 0.));
    w.set_forced(horse, Some(a));
    w.step();
    assert_eq!([w.hp(a), w.hp(b), w.hp(c), w.hp(d)], [80., 100., 92., 92.]);
}
