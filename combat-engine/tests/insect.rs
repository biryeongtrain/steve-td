use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::insect::Profile;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn at(x: f64) -> Position {
    Position { x, y: 0., z: 0. }
}
fn unit(id: u64, x: f64, damage: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id as u128,
        lane: 1,
        monster,
        position: at(x),
        stats: Stats {
            health: if monster { 5000. } else { 100. },
            damage,
            range: if monster { 12. } else { 2.5 },
            interval: 1,
            ..Default::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 0,
    }
}
fn base() -> Profile {
    Profile {
        tier: 1,
        link: 6.,
        radius: 2.,
        ratio: 0.25,
        base_ticks: 4,
        increment: 2,
        fresh_hp: 2.,
        fresh_taken: 3.,
        loss: 0.05,
        penalty: 0.2,
        initial: 0.8,
        molt: 0.3,
        ..Default::default()
    }
}
fn spawn(w: &mut Battle, id: u64, x: f64, p: Profile) -> usize {
    let i = w.spawn(unit(id, x, 0., false));
    *w.insect(i) = p;
    i
}
fn anchor(w: &mut Battle, id: u64, x: f64) -> usize {
    spawn(w, id, x, Profile { tier: 0, ..base() })
}
#[test]
fn fresh_death_magic_explosion_exact_radius_and_two_lives_of_vulnerability() {
    let mut w = Battle::default();
    let unit_slot = spawn(&mut w, 1, 0., base());
    let spawner = anchor(&mut w, 2, 6.);
    let attacker = w.spawn(unit(3, 0., 100., true));
    let mut edge = unit(4, 2., 0., true);
    edge.stats.resistance = 100.;
    let edge = w.spawn(edge);
    let outside = w.spawn(unit(5, 2.001, 0., true));
    w.set_forced(attacker, Some(unit_slot));
    w.step();
    assert_eq!(w.hp(unit_slot), 0.);
    assert_eq!(w.revival_ticks(unit_slot), 4);
    assert_eq!(w.hp(attacker), 4950.);
    assert_eq!(w.hp(edge), 4975.);
    assert_eq!(w.hp(outside), 5000.);
    w.sleep(attacker, 4);
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(w.hp(unit_slot), 190.);
    let light = w.spawn(unit(6, 0., 10., true));
    w.set_forced(light, Some(unit_slot));
    w.sleep(attacker, 1);
    w.step();
    assert_eq!(w.hp(unit_slot), 154.);
    w.step();
    assert_eq!(w.revival_ticks(unit_slot), 6);
    w.set_forced(attacker, Some(spawner));
    w.step();
    assert_eq!(w.hp(spawner), 0.);
    assert_eq!(w.revival_ticks(unit_slot), 0);
    assert_eq!(w.defenders(), 0);
}

#[test]
fn final_defense_keeps_link_and_sibling_spawners_cannot_replace_a_lost_link() {
    let mut w = Battle::default();
    let i = spawn(&mut w, 1, 0., base());
    let spawner = anchor(&mut w, 2, 5.);
    let distant = anchor(&mut w, 3, 10.);
    let a = w.spawn(unit(4, 0., 200., true));
    w.set_forced(a, Some(i));
    w.step();
    w.sleep(a, 4);
    w.relocate(i, at(7.));
    w.relocate(spawner, at(-4.));
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(w.hp(i), 190.);
    assert_eq!(w.position(i), at(7.));
    w.step();
    assert_eq!(w.revival_ticks(i), 6);
    w.relocate(spawner, at(8.));
    w.set_forced(a, Some(distant));
    w.step();
    assert_eq!(w.revival_ticks(i), 0);
}

#[test]
fn adv_molting_is_capped_and_anchor_must_match_owner_lane_and_variant() {
    let mut w = Battle::default();
    let profile = Profile {
        tier: 2,
        advanced: true,
        fresh_hp: 1.,
        fresh_taken: 1.,
        ..base()
    };
    let i = spawn(&mut w, 1, 0., profile);
    anchor(&mut w, 2, 0.);
    spawn(
        &mut w,
        3,
        1.,
        Profile {
            tier: 0,
            owner: 99,
            ..profile
        },
    );
    let killer = w.spawn(unit(4, 0., 1000., true));
    w.set_forced(killer, Some(i));
    w.step();
    assert_eq!(w.effective_max_health(i), 80.);
    assert_eq!(w.revival_ticks(i), 0);
    w.reset();
    let i = spawn(&mut w, 1, 0., profile);
    spawn(&mut w, 2, 0., Profile { tier: 0, ..profile });
    let killer = w.spawn(unit(4, 0., 1000., true));
    w.set_forced(killer, Some(i));
    for n in 0..4 {
        w.step();
        let delay = 4 + 2 * n;
        assert_eq!(w.revival_ticks(i), delay);
        w.sleep(killer, delay as u32);
        for _ in 0..delay {
            w.step();
        }
        assert_eq!(w.hp(i), 100. * (0.8 + ((n + 1).min(2) as f64) * 0.3));
    }
}

#[test]
fn accelerated_hatch_is_limited_to_two_nearest_and_shell_blocks_one_hit() {
    let mut w = Battle::default();
    let p = Profile {
        hatch_count: 1,
        hatch_discount: 0.5,
        hatch_ticks: 2,
        hatch_radius: 6.,
        hatch_limit: 2,
        shell: true,
        ..base()
    };
    let adult = spawn(&mut w, 1, 0., p);
    let far = spawn(
        &mut w,
        2,
        3.,
        Profile {
            base_ticks: 10,
            ..p
        },
    );
    let near = spawn(
        &mut w,
        3,
        1.,
        Profile {
            base_ticks: 10,
            ..p
        },
    );
    let other = spawn(
        &mut w,
        4,
        -1.,
        Profile {
            base_ticks: 10,
            ..p
        },
    );
    anchor(&mut w, 5, 0.);
    for (idx, target) in [adult, far, near, other].into_iter().enumerate() {
        let a = w.spawn(unit(6 + idx as u64, 0., 1000., true));
        w.set_forced(a, Some(target));
    }
    w.step();
    for a in 5..9 {
        w.sleep(a, 10);
    }
    assert_eq!(w.revival_ticks(adult), 2);
    w.step();
    w.step();
    assert!(w.insect_state(adult).unwrap().shell);
    assert_eq!(w.revival_ticks(near), 1);
    assert_eq!(w.revival_ticks(other), 1);
    assert_eq!(w.revival_ticks(far), 3);
    let a = w.spawn(unit(11, 0., 400., true));
    w.set_forced(a, Some(adult));
    w.step();
    assert_eq!(w.hp(adult), 190.);
    assert!(!w.insect_state(adult).unwrap().shell);
    w.step();
    assert_eq!(w.revival_ticks(adult), 6);
}

#[test]
fn bee_ignores_shell_on_contact_but_cannot_chase_in_final_defense() {
    let mut w = Battle::default();
    let bee = spawn(
        &mut w,
        1,
        0.,
        Profile {
            contact: 1.5,
            base_ticks: 1,
            shell: true,
            ..base()
        },
    );
    anchor(&mut w, 2, 1.);
    w.final_defense(bee, true);
    let m = w.spawn(unit(3, 1.51, 0., true));
    w.step();
    assert_eq!(w.hp(bee), 200.);
    w.relocate(m, at(1.5));
    w.step();
    assert_eq!(w.hp(bee), 0.);
    assert_eq!(w.hp(m), 4950.);
    w.step();
    assert_eq!(w.insect_state(bee).unwrap().deaths, 2);
    assert_eq!(w.hp(m), 4902.5);
}

#[test]
fn larvae_reuse_reserved_slots_without_revival_or_recursive_spawning() {
    let mut w = Battle::default();
    let p = Profile {
        colony: true,
        brood: 2,
        capacity: 2,
        scale: 0.4,
        base_ticks: 2,
        ..base()
    };
    let adult = spawn(&mut w, 1, 0., p);
    let anchor = spawn(&mut w, 2, 1., p);
    let a = spawn(&mut w, 3, 0., Profile { reserve: true, ..p });
    let b = spawn(&mut w, 4, 0., Profile { reserve: true, ..p });
    let kill = w.spawn(unit(5, 0., 500., true));
    w.set_forced(kill, Some(adult));
    w.step();
    assert_eq!(w.insect_state(adult).unwrap().spawned, 2);
    assert_eq!(w.hp(a), 80.);
    assert_eq!(w.hp(b), 80.);
    w.set_forced(kill, Some(a));
    w.step();
    assert_eq!(w.revival_ticks(a), 0);
    assert_eq!(w.insect_state(a).unwrap().spawned, 0);
    w.set_forced(kill, Some(adult));
    w.step();
    assert_eq!(w.insect_state(adult).unwrap().spawned, 3);
    assert_eq!(w.hp(a), 76.);
    assert_eq!(w.hp(b), 80.);
    w.set_forced(kill, Some(anchor));
    w.step();
    assert_eq!(w.revival_ticks(adult), 0);
    assert_eq!(w.revival_ticks(anchor), 0);
}
