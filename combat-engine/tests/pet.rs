use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::pet::{BIRD, CAT, DOG, OWNER, Profile};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn unit(id: u64, x: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position { x, y: 0., z: 0. },
        stats: Stats {
            health: 100.,
            range: 8.,
            damage: 10.,
            interval: 20,
            ..Default::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 1,
    }
}
fn member(world: &mut Battle, role: u8, tile: i32, player: u32) -> usize {
    let id = 1000 + (tile + 20) as u64 + player as u64 * 1000;
    let i = world.spawn(unit(id, tile.into(), false));
    *world.pet(i) = Profile {
        player,
        role,
        grid: [tile, 0, 0],
        radius: 1,
        grant: 10.,
        exponent: 1.,
        cap_scale: 1.,
        lost: 0.4,
        power: 0.008,
        growth: 0.004,
        threshold: 10.,
        cap: 100.,
        mate_damage: 0.08,
        mate_health: 0.08,
        kills: 10,
        praise_limit: 5.,
        ..Default::default()
    };
    i
}

#[test]
fn pack_crosses_yards_but_not_players_and_dead_owner_keeps_loyalty() {
    let mut w = Battle::default();
    let a = member(&mut w, OWNER, 0, 1);
    let b = member(&mut w, OWNER, 3, 1);
    let first = member(&mut w, DOG, 1, 1);
    let second = member(&mut w, DOG, 2, 1);
    let foreign = member(&mut w, DOG, 2, 2);
    let mut attacker = unit(1, 0., true);
    attacker.stats.damage = 500.;
    let hit = w.spawn(attacker);
    w.set_forced(hit, Some(a));
    w.step();
    let f = w.pet_state(first);
    assert_eq!(f.owner, Some(a));
    assert!(!f.active);
    assert_eq!(f.multiplier, 1.08 * 0.4);
    assert_eq!(w.pet_state(second).owner, Some(b));
    assert_eq!(
        (f.size, w.pet_state(second).size, w.pet_state(foreign).size),
        (2, 2, 1)
    );
    assert_eq!(w.pet_state(foreign).owner, None);
    w.ready(hit);
    w.set_forced(hit, Some(first));
    w.step();
    assert_eq!(w.pet_state(second).size, 1);
    assert_eq!(w.hp(second), 100.);
}

#[test]
fn first_imprint_survives_a_closer_owner_and_freezes_for_final_defense() {
    let mut w = Battle::default();
    let owner = member(&mut w, OWNER, 0, 1);
    w.pet(owner).radius = 2;
    let cat = member(&mut w, CAT, 2, 1);
    w.step();
    member(&mut w, OWNER, 1, 1);
    w.step();
    assert_eq!(w.pet_state(cat).owner, Some(owner));
    w.final_defense(cat, true);
    w.relocate(
        cat,
        Position {
            x: 100.,
            ..Default::default()
        },
    );
    let extra = member(&mut w, CAT, -1, 1);
    w.step();
    assert!(w.pet_state(cat).solo);
    assert_eq!(w.pet_state(extra).owner, None);
    w.final_defense(cat, false);
    assert_eq!(w.pet_state(extra).owner, Some(owner));
    assert!(!w.pet_state(cat).solo);
    w.reset();
    let lost = member(&mut w, CAT, 2, 1);
    w.step();
    assert_eq!(w.pet_state(lost).owner, None);
    assert!(w.pet_state(lost).solo);
}

#[test]
fn a_frozen_yard_does_not_suppress_death_updates_in_the_next_lane() {
    let mut w = Battle::default();
    let owner = member(&mut w, OWNER, 0, 1);
    let dog = member(&mut w, DOG, 1, 1);
    w.final_defense(dog, true);
    let mut second = unit(5, 0., false);
    second.lane = 2;
    let tile = w.spawn(second);
    *w.pet(tile) = Profile {
        role: OWNER,
        radius: 1,
        ..Default::default()
    };
    let mut other = unit(6, 1., false);
    other.lane = 2;
    let pet = w.spawn(other);
    *w.pet(pet) = Profile {
        role: DOG,
        grid: [1, 0, 0],
        lost: 0.4,
        ..Default::default()
    };
    let mut enemy = unit(7, 2., true);
    enemy.lane = 2;
    enemy.stats.damage = 500.;
    let attack = w.spawn(enemy);
    w.set_forced(attack, Some(tile));
    w.sleep(attack, 1);
    w.step();
    assert_eq!(w.pet_state(dog).owner, Some(owner));
    assert!(w.pet_state(pet).active);
    w.step();
    assert!(!w.pet_state(pet).active);
    assert_eq!(w.pet_state(pet).multiplier, 0.4);
    assert!(w.pet_state(dog).active);
}

#[test]
fn early_dog_reduction_does_not_trigger_growth_and_cap_applies_after_grants() {
    let mut w = Battle::default();
    let owner = member(&mut w, OWNER, 0, 1);
    w.pet(owner).cap_scale = 2.;
    let dog = member(&mut w, DOG, 1, 1);
    w.pet(dog).early = true;
    w.pet(dog).reduction = 0.2;
    let hit = w.spawn(unit(9, 1., true));
    w.set_forced(hit, Some(dog));
    w.step();
    assert_eq!(w.hp(dog), 92.);
    assert!(!w.pet_state(dog).adult);
    let cat = member(&mut w, CAT, -1, 1);
    w.pet(cat).rounds = 100;
    w.step();
    assert_eq!(w.pet_state(cat).bond, 200.);
    assert!(w.pet_state(cat).adult);
}

#[test]
fn splash_orders_both_signed_uuid_halves_and_triggers_growth_only_after_ten_kills() {
    let mut w = Battle::default();
    member(&mut w, OWNER, 0, 1);
    let cat = member(&mut w, CAT, 1, 1);
    let p = w.pet(cat);
    p.splash = 2.;
    p.targets = 2;
    p.splash_ratio = 0.3;
    p.initial_bond = 9.;
    p.partial = 9;
    p.early = true;
    let target = w.spawn(unit(1, 2., true));
    w.set_forced(cat, Some(target));
    w.sleep(target, 4);
    let mut extras = Vec::new();
    for uuid in [0, 1u128 << 63, 1u128 << 127] {
        let mut other = unit(20 + extras.len() as u64, 3., true);
        other.uuid = uuid;
        other.stats.health = 1.;
        let slot = w.spawn(other);
        w.sleep(slot, 4);
        extras.push(slot);
    }
    w.step();
    assert_eq!(
        extras.iter().map(|&i| w.hp(i)).collect::<Vec<_>>(),
        vec![1., 0., 0.]
    );
    let s = w.pet_state(cat);
    assert_eq!((s.bond, s.praise, s.partial), (10., 1., 1));
    assert!(s.adult);
    assert_eq!(w.effective_max_health(cat), 104.);
}

#[test]
fn bird_heals_in_ratio_order_excludes_foreign_players_and_keeps_stable_ties() {
    let mut w = Battle::default();
    let owner = member(&mut w, OWNER, 0, 1);
    w.pet(owner).radius = 3;
    let bird = member(&mut w, BIRD, 1, 1);
    w.pet(bird).heal = 0.5;
    w.pet(bird).early = true;
    w.pet(bird).initial_hp = 60.;
    let first = member(&mut w, CAT, 2, 1);
    let second = member(&mut w, CAT, 3, 1);
    let foreign = member(&mut w, CAT, 2, 2);
    w.pet(first).initial_hp = 40.;
    w.pet(second).initial_hp = 40.;
    w.pet(foreign).initial_hp = 20.;
    let t = w.spawn(unit(6, 4., true));
    w.sleep(t, 2);
    w.step();
    assert_eq!(
        (w.hp(bird), w.hp(first), w.hp(second), w.hp(foreign)),
        (65., 45., 40., 20.)
    );
}
