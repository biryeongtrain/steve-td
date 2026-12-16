use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::hero::*;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn spawn(w: &mut Battle, id: u64, monster: bool, x: f64, hp: f64) -> usize {
    w.spawn(Unit {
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
            range: 8.,
            interval: 1,
            priority: 1.,
            ..Default::default()
        },
        damage_type: DamageType::Physical,
        abilities: Abilities::default(),
        reward: 0,
    })
}
fn member(w: &mut Battle, id: u64, role: u32, owner: u32, hp: f64) -> usize {
    let i = spawn(w, id, false, 0., 100.);
    *w.hero(i) = Profile {
        role,
        owner,
        start: hp,
        level: 1,
        range: 8.,
        period: 1,
        weapon: SWORD,
        weapon_damage: 10.,
        strength: 1.,
        legend: 1.,
        maximum: 1.,
        rate: 1.,
        ..Default::default()
    };
    i
}
fn monster(w: &mut Battle, id: u64, x: f64, boss: bool, income: bool) -> usize {
    let i = spawn(w, id, true, x, 2000.);
    w.hero_enemy(i, income, boss, id as u32);
    w.sleep(i, 500);
    i
}

#[test]
fn archer_prioritizes_boss_and_recomputes_secondary_multiplier() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, ARCHER, 1, 100.);
    let p = w.hero(i);
    p.boss = 0.5;
    p.income = 0.25;
    p.pierce_every = 1;
    p.pierce = 0.5;
    p.mark = 0.15;
    p.mark_time = 10;
    let first = monster(&mut w, 2, 1., false, true);
    let boss = monster(&mut w, 3, 3., true, false);
    w.step();
    assert_eq!((w.hp(first), w.hp(boss)), (1993.75, 1985.));
    assert_eq!(
        (w.hero_state(first).mark, w.hero_state(boss).mark),
        (0., 0.15)
    );
    w.reset();
    let _ = member(&mut w, 1, ARCHER, 1, 100.);
    let _ = monster(&mut w, 2, 1., false, false);
    let reused = monster(&mut w, 3, 3., false, false);
    w.step();
    assert_eq!((w.hp(reused), w.hero_state(reused).mark), (2000., 0.));
}
#[test]
fn priest_and_bard_share_effects_only_with_owner_and_respect_support_delay() {
    let mut w = Battle::default();
    let captain = member(&mut w, 1, HERO, 1, 10.);
    let knight = member(&mut w, 2, KNIGHT, 1, 15.);
    let stranger = member(&mut w, 3, HERO, 2, 1.);
    let bard = member(&mut w, 4, BARD, 1, 100.);
    let b = w.hero(bard);
    b.aura = 4.;
    b.speed = 0.25;
    b.song = 0.2;
    let priest = member(&mut w, 5, PRIEST, 1, 100.);
    let p = w.hero(priest);
    p.support = 1;
    p.heal = 20.;
    p.second = 0.5;
    p.heal_every = 10;
    p.heal_guard = 0.25;
    p.heal_time = 12;
    w.step();
    assert_eq!(w.hp(captain), 10.);
    w.step();
    assert_eq!(
        (w.hp(captain), w.hp(knight), w.hp(stranger)),
        (30., 25., 1.)
    );
    assert_eq!(
        (w.hero_state(captain).guard, w.hero_state(knight).speed),
        (0.25, 0.25)
    );
    assert_eq!(
        (w.hero_state(stranger).speed, w.hero_state(priest).healed),
        (0., 30.)
    );
    assert_eq!(w.hero_state(priest).cooldown, 10);
}
#[test]
fn rotating_joint_attack_does_not_recurse_and_party_size_excludes_strangers() {
    let mut w = Battle::default();
    let h = member(&mut w, 1, HERO, 1, 100.);
    let p = w.hero(h);
    p.joint_every = 1;
    p.party_every = 1;
    p.allies = 3;
    p.party_radius = 4.;
    p.party_rate = 3.;
    p.party_limit = 4;
    let a = member(&mut w, 2, KNIGHT, 1, 100.);
    let b = member(&mut w, 3, ROGUE, 1, 100.);
    let c = member(&mut w, 4, ARCHER, 2, 100.);
    let t = monster(&mut w, 5, 2., false, false);
    for _ in 0..3 {
        w.step();
    }
    assert_eq!((w.hero_state(h).party, w.hero_state(h).shots), (0, 3));
    assert_eq!(
        (
            w.hero_state(a).attacks,
            w.hero_state(b).attacks,
            w.hero_state(c).attacks
        ),
        (5, 4, 3)
    );
    assert_eq!(w.hp(t), 1850.);
}
#[test]
fn weapon_thresholds_caps_and_formation_geometry() {
    let mut p = Profile {
        role: HERO,
        weapon: GREATSWORD,
        weapon_damage: 20.,
        skill: 3,
        rate: 1.5,
        strength: 1.,
        legend: 1.,
        ..Default::default()
    };
    let hit = |hp| p.strike(10., 10., 1, Some((Enemy::default(), hp, 100.)));
    assert_eq!((hit(25.), hit(25.001)), (40.5, 30.));
    p.weapon = LONGBOW;
    p.skill = 5;
    p.income_bonus = 0.25;
    assert_eq!(
        p.strike(
            10.,
            10.,
            1,
            Some((
                Enemy {
                    income: true,
                    ..Default::default()
                },
                9999.,
                10000.
            ))
        ),
        112.5
    );
    assert!(along(12., -1.5, 12., 3.));
    assert!(!along(-0.1, 0., 12., 3.));
    assert!(!along(12., 1.51, 12., 3.));
    assert_eq!(focus(20., 0.08, 0.4), 0.4);
    assert_eq!(absorb(100., 0.4, 0.2, 0.5), 54.);
}
