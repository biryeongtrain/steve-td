use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
use semion_combat::village::{self, Profile};
fn unit(id: u64, monster: bool, x: f64, hp: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        lane: 1,
        monster,
        position: Position { x, y: 0., z: 0. },
        stats: Stats {
            health: hp,
            range: if damage > 0. { 4. } else { 0. },
            damage,
            interval: 1,
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        abilities: Abilities::default(),
        reward: 1,
    }
}
fn role(w: &mut Battle, id: u64, kind: u8, x: f64, damage: f64) -> usize {
    let i = w.spawn(unit(id, false, x, 100., damage));
    *w.villager(i) = Profile {
        role: kind,
        order: id as u32,
        attack_radius: if damage > 0. { 4. } else { 0. },
        base_period: 1,
        ..Default::default()
    };
    i
}
#[test]
fn advance_awards_are_simultaneous_and_ties_keep_first_registered() {
    let first = Profile {
        base_gain: 4.,
        experience_max: 100.,
        mentor_ratio: 0.5,
        ..Default::default()
    };
    let teacher = Profile {
        base_gain: 8.,
        experience: 96.,
        ..first
    };
    assert_eq!(village::gains(&[first, first, teacher]), vec![8., 4., 100.]);
    assert!(village::allowed(14.9999999, 15., false));
    assert!(!village::allowed(14., 15., false));
    assert!(village::allowed(0., 15., true));
    assert_eq!(village::reputation(0.25, -0.5, 100.), 0.);
    assert_eq!(village::bonus(30., 2., 0.25, 2.5), 2.5);
    assert_eq!(village::reduced(100., 0.82, 20.), 20.);
}

#[test]
fn cleric_saves_a_fatal_third_attack_and_converts_it_to_an_extra_splash() {
    let mut w = Battle::default();
    let i = role(&mut w, 1, village::CLERIC, 0., 10.);
    let p = w.villager(i);
    p.every = 3;
    p.splash = 2.;
    p.ratio = 0.75;
    let a = w.spawn(unit(2, true, 1., 30., 0.));
    let b = w.spawn(unit(3, true, 2., 200., 0.));
    let c = w.spawn(unit(4, true, 3., 200., 0.));
    w.set_forced(i, Some(a));
    for _ in 0..3 {
        w.step();
    }
    assert_eq!(w.hp(a), 0.);
    assert_eq!(w.village_attacks(i), 3);
    w.set_forced(i, Some(b));
    w.step();
    assert_eq!(w.village_attacks(i), 1);
    assert_eq!(w.hp(b), 157.5);
    assert_eq!(w.hp(c), 162.5);
}

#[test]
fn hunter_prefers_the_largest_and_bonus_distinguishes_sent_tanks() {
    let mut w = Battle::default();
    let i = role(&mut w, 1, village::HUNTER, 0., 20.);
    let p = w.villager(i);
    p.nonwave = 0.5;
    p.tank = 1.5;
    p.gain = 0.8;
    p.gain_cap = 1.;
    let near = w.spawn(unit(2, true, 1., 25., 0.));
    let tank = w.spawn(unit(3, true, 3., 50., 0.));
    w.village_enemy(tank, true, true);
    w.step();
    assert_eq!(w.hp(tank), 0.);
    assert_eq!(w.hp(near), 25.);
    assert_eq!(w.village_gain(i), 0.8);
    w.village_enemy(near, true, false);
    w.set_forced(i, Some(near));
    w.step();
    assert_eq!(w.hp(near), 0.);
    assert_eq!(w.village_gain(i), 1.);
}

#[test]
fn explosion_follows_only_fatal_hits_up_to_the_limit() {
    let mut w = Battle::default();
    let i = role(&mut w, 1, village::CLEAR, 0., 10.);
    let p = w.villager(i);
    p.burst = 1.1;
    p.chain_depth = 2;
    p.wave = 1.;
    let targets: Vec<_> = (1..=5)
        .map(|n| w.spawn(unit(n + 1, true, n as f64, 20., 0.)))
        .collect();
    w.set_forced(i, Some(targets[0]));
    w.step();
    assert_eq!(
        targets.iter().map(|&j| w.hp(j)).collect::<Vec<_>>(),
        [0., 0., 0., 0., 20.]
    );
}

#[test]
fn only_the_first_death_transfers_stacks_to_the_nearest_relative() {
    let mut w = Battle::default();
    let first = role(&mut w, 1, village::THORN, 0., 0.);
    let next = role(&mut w, 2, village::THORN, 1., 0.);
    let far = role(&mut w, 3, village::THORN, 3., 0.);
    for i in [first, next, far] {
        let p = w.villager(i);
        p.survival_cap = 6;
        p.survival_step = 0.2;
        p.inherit = 0.5;
        p.inherit_cap = 3;
    }
    w.villager(first).survived = 5;
    let j = w.spawn(unit(4, true, 0., 10., 110.));
    w.set_forced(j, Some(first));
    w.step();
    assert_eq!(w.village_inherited(next), 2);
    assert_eq!(w.effective_max_health(next), 140.);
    assert_eq!(w.hp(next), 140.);
    w.set_forced(j, Some(next));
    w.step();
    w.step();
    assert_eq!(w.hp(next), 0.);
    assert_eq!(w.village_inherited(far), 0);
}

#[test]
fn support_lock_is_per_kind_and_an_empty_cast_retries() {
    let mut w = Battle::default();
    let target = role(&mut w, 1, village::BASIC, 0., 0.);
    let a = role(&mut w, 2, village::HEAL, 1., 0.);
    let b = role(&mut w, 3, village::HEAL, 1., 0.);
    let c = role(&mut w, 4, village::ARMORER, 1., 0.);
    for i in [a, b, c] {
        let p = w.villager(i);
        p.radius = 3.;
        p.heal = 5.;
        p.lockout = 3;
        p.support_period = 5;
    }
    w.step();
    let j = w.spawn(unit(5, true, 1., 100., 30.));
    w.set_forced(j, Some(target));
    w.step();
    w.sleep(j, 20);
    w.step();
    assert_eq!(w.hp(target), 80.);
    assert_eq!(w.village_assist(a), 5);
    assert_eq!(w.village_assist(b), 0);
    w.step();
    w.step();
    assert_eq!(w.hp(target), 80.);
    w.step();
    assert_eq!(w.village_assist(b), 5);
    assert_eq!(w.hp(target), 85.);
}

#[test]
fn contest_and_graduate_never_recursively_trigger_each_other() {
    let mut w = Battle::default();
    for (role_id, family) in [(1, village::RANGED), (2, village::GOLEM), (3, village::CAT)] {
        let i = role(&mut w, role_id, village::BASIC, 0., 10.);
        let p = w.villager(i);
        p.contest = 2;
        p.required = 3;
        p.family = family;
        p.experience = role_id as f64;
        p.graduate_count = 2;
        p.graduate_range = 12.;
        p.graduate_ratio = 0.6;
    }
    let first = w.spawn(unit(4, true, 1., 500., 0.));
    let last = w.spawn(unit(5, true, 6., 500., 0.));
    // Fix primary selection to isolate the extra-hit trigger from the UUID tie breaker.
    for actor in 0..3 {
        w.set_forced(actor, Some(first));
    }
    w.step();
    w.step();
    assert_eq!(w.hp(first), 410.);
    assert_eq!(w.hp(last), 488.);
    assert!(w.village_graduate(2));
    assert!(!w.village_graduate(1));
}

#[test]
fn giant_pulse_is_distance_limited_and_thorns_have_a_separate_timer() {
    let mut w = Battle::default();
    let i = role(&mut w, 1, village::THORN, 0., 0.);
    let p = w.villager(i);
    p.pulse = 2;
    p.pulse_radius = 3.;
    p.pulse_ratio = 0.12;
    p.pulse_count = 1;
    p.thorns = 10.;
    p.thorn_radius = 2.;
    p.thorn_cd = 3;
    let j = w.spawn(unit(2, true, 1., 100., 2.));
    let other = w.spawn(unit(3, true, 2., 100., 0.));
    w.step();
    w.step();
    assert_eq!(w.hp(j), 78.);
    assert_eq!(w.hp(other), 90.);
    assert_eq!(w.village_thorns(i), 2);
}
