use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::mage::{Profile, Role};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn unit(id: u64, monster: bool, x: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        monster,
        lane: 1,
        position: Position { x, y: 0.0, z: 0.0 },
        stats: Stats {
            health: 500.0,
            interval: 1,
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 1,
    }
}

fn add(w: &mut Battle, id: u64, owner: u32, role: Role) -> usize {
    let i = w.spawn(unit(id, false, 0.0));
    w.owner(i, owner);
    *w.mage(i) = Profile {
        role,
        capacity: 1000,
        core_loss: 0.05,
        prophecy: 120,
        range: 8.0,
        cost: 10,
        cooldown: 2,
        retry: 3,
        maximum: 3.0,
        support_radius: 1.5,
        barrier: 0.65,
        ranks: [5, 15],
        rank_bonus: [1.2, 1.45],
        damage: [10.0; 6],
        cap: 2,
        ticks: 2,
        radius: 2.5,
        natural: if role == Role::Core { 75 } else { 12 },
        ..Profile::default()
    };
    i
}

#[test]
fn retained_inter_missile_wait_survives_cooldown_but_not_a_wave_reset() {
    let mut w = Battle::default();
    for _ in 0..2 {
        w.reset();
        add(&mut w, 0, 1, Role::Core);
        let m = add(&mut w, 1, 1, Role::Missile);
        let j = w.spawn(unit(2, true, 3.0));
        w.set_mana(1, 45);
        for hp in [
            490.0, 490.0, 480.0, 480.0, 480.0, 480.0, 470.0, 470.0, 460.0,
        ] {
            w.step();
            assert_eq!(w.hp(j), hp, "tick {}", w.tick);
        }
        assert_eq!(w.mana(m), 25);
        assert_eq!(w.mage_casts(m), 2);
        assert_eq!(w.round_mana(m), 100);
    }
}

#[test]
fn starving_caster_waits_for_retry_and_cannot_borrow_another_players_core() {
    let mut w = Battle::default();
    let first = add(&mut w, 0, 1, Role::Barrier);
    let second = add(&mut w, 1, 1, Role::Amplification);
    let other = add(&mut w, 2, 2, Role::Barrier);
    add(&mut w, 3, 1, Role::Core);
    w.set_mana(1, 10);
    w.set_mana(2, 1000);
    w.step();
    assert!(w.mage_used(first));
    assert!(!w.mage_used(second));
    assert_eq!(w.round_mana(first), 87);
    assert_eq!(w.mana(other), 1000);
    assert!(!w.mage_used(other));
    w.set_mana(1, 100);
    for _ in 0..3 {
        w.step();
        assert!(!w.mage_used(second));
    }
    w.step();
    assert!(w.mage_used(second));
    assert_eq!(w.mana(second), 90);
}

#[test]
fn losing_the_core_debits_mana_and_stops_an_armed_bomb() {
    let mut w = Battle::default();
    let core = add(&mut w, 0, 1, Role::Core);
    let mage = add(&mut w, 1, 1, Role::Bomb);
    w.set_mana(1, 151);
    let mut foe = unit(2, true, 1.0);
    foe.stats.damage = 600.0;
    foe.stats.range = 5.0;
    let enemy = w.spawn(foe);
    w.set_forced(enemy, Some(core));
    w.step();
    assert!(w.mage_used(mage));
    assert_eq!(w.hp(core), 0.0);
    assert_eq!(w.mana(mage), 133);
    w.stun(enemy, 8);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.hp(enemy), 500.0);
    assert_eq!(w.round_mana(mage), 133);
}

#[test]
fn projectile_barrier_protects_nearby_wizards_only_from_ranged_attacks() {
    let mut w = Battle::default();
    add(&mut w, 0, 1, Role::Core);
    add(&mut w, 1, 1, Role::Barrier);
    let caster = add(&mut w, 2, 1, Role::Wizard);
    w.set_mana(1, 100);
    let mut archer = unit(3, true, 2.0);
    archer.stats.damage = 100.0;
    archer.stats.range = 6.0;
    let enemy = w.spawn(archer);
    w.wave_target(enemy, 0, 0.0, true);
    w.set_forced(enemy, Some(caster));
    w.step();
    assert_eq!(w.hp(caster), 465.0);
    w.wave_target(enemy, 0, 0.0, false);
    w.step();
    assert_eq!(w.hp(caster), 365.0);
}

#[test]
fn wind_uses_projection_after_acquisition_and_a_single_refund_per_cast() {
    let mut w = Battle::default();
    add(&mut w, 0, 1, Role::Core);
    let caster = add(&mut w, 1, 1, Role::Wind);
    let p = w.mage(caster);
    p.refund = 0.2;
    p.damage[0] = 501.0;
    p.radius = 0.75;
    p.cap = 10;
    w.set_mana(1, 30);
    let a = w.spawn(unit(2, true, 1.0));
    let mut edge = unit(3, true, 8.0);
    edge.position.z = 0.75;
    let b = w.spawn(edge);
    let mut off = unit(4, true, 8.0);
    off.position.z = 0.751;
    let c = w.spawn(off);
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.hp(c)), (0.0, 0.0, 500.0));
    assert_eq!(w.mana(caster), 22);
    assert_eq!(
        w.events
            .iter()
            .filter(|e| matches!(e, Event::Reward(1, 1)))
            .count(),
        2
    );
}

#[test]
fn a_prophecy_only_uses_the_first_matching_income_and_leaves_natural_enemies_alone() {
    let mut w = Battle::default();
    add(&mut w, 0, 1, Role::Core);
    let prophet = add(&mut w, 1, 1, Role::Prophet);
    w.mage(prophet).prediction = 44;
    let a = w.spawn(unit(2, true, 1.0));
    let b = w.spawn(unit(3, true, 1.0));
    let c = w.spawn(unit(4, true, 1.0));
    let d = w.spawn(unit(5, true, 1.0));
    w.wave_target(b, 43, 0.8, false);
    w.wave_target(c, 44, 0.2, false);
    w.wave_target(d, 44, 0.9, false);
    assert_eq!(w.round_mana(prophet), 75);
    w.step();
    w.step();
    assert_eq!(
        (w.hp(a), w.hp(b), w.hp(c), w.hp(d)),
        (500.0, 500.0, 0.0, 500.0)
    );
    assert_eq!(w.mana(prophet), 120);
    assert_eq!(w.round_mana(prophet), 207);
}

#[test]
fn frozen_slow_expires_and_chain_seeks_the_nearest_next_enemy_even_in_stealth() {
    let mut w = Battle::default();
    add(&mut w, 0, 1, Role::Core);
    let mage = add(&mut w, 1, 1, Role::Frost);
    w.mage(mage).slow = 0.5;
    w.mage(mage).cap = 1;
    let chain = add(&mut w, 2, 1, Role::Chain);
    w.mage(chain).damage = [30.0, 20.0, 10.0, 0.0, 0.0, 0.0];
    w.set_mana(1, 20);
    let a = w.spawn(unit(3, true, 1.0));
    let b = w.spawn(unit(4, true, 3.0));
    let c = w.spawn(unit(5, true, 5.0));
    w.wave_target(a, 1, 0.95, false);
    w.set_flags(b, true, false);
    w.wave_target(c, 0, 0.1, false);
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.hp(c)), (490.0, 480.0, 460.0));
    assert_eq!(w.slow(c), 0.5);
    w.step();
    w.step();
    assert_eq!(w.slow(c), 0.0);
}
