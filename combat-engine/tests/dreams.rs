use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::dreams::*;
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

fn member(w: &mut Battle, id: u64, role: u8) -> usize {
    let mut unit = actor(id, 0., 100., false);
    unit.damage_type = DamageType::Magic;
    if role == LULLABY {
        unit.stats.damage = 0.;
        unit.stats.range = 0.;
    }
    let i = w.spawn(unit);
    *w.dream(i) = Profile {
        role,
        player: 1,
        base: 100.,
        maximum: 10,
        duration: 240,
        sleep: 100,
        rest: 40,
        immunity: 60,
        spread: 2,
        radius: 2.5,
        power: 0.07,
        haste: 0.035,
        slow: 0.05,
        fatigue: 0.05,
        amp: 0.5,
        threshold: 0.4,
        wake: 0.2,
        self_threshold: 0.1,
        self_wake: 0.1,
        executions: 3,
        steal: 0.03,
        health_gain: 0.01,
        every: 3,
        minimum: 5,
        nightmare: 0.5,
        guard: 0.2,
        counter: 3,
        counter_delay: 30,
        pulse: 80,
        range: 5.,
        friends: 4,
        enemies: 7,
        ..Default::default()
    };
    i
}
fn enemy(w: &mut Battle, id: u64, x: f64, hp: f64) -> usize {
    let j = w.spawn(actor(id, x, hp, true));
    w.sleep(j, 1000);
    j
}
#[test]
fn stack_expiration_and_lucid_cap_preserve_fraction_order() {
    let mut w = Battle::default();
    let caster = member(&mut w, 1, DUST);
    let ally = member(&mut w, 2, WALKER);
    let hero = member(&mut w, 3, SUCCUBUS);
    w.dream(caster).lucid = true;
    w.dream(caster).lucid_bonus = 0.5;
    assert!(!w.dream_add(caster, hero, 1));
    assert!(w.dream_add(caster, ally, 10));
    let s = w.dream_state(ally);
    assert_eq!((s.sleep, s.power), (0, 10. * 0.07 * 2.25));
    for _ in 0..239 {
        w.step();
    }
    assert_eq!(w.dream_state(ally).left, 1);
    w.step();
    assert_eq!(w.dream_state(ally).power, 0.);
    w.reset();
    let i = member(&mut w, 1, DUST);
    w.step();
    assert_eq!(w.dream_state(i), State::default());
}
#[test]
fn slow_and_wake_stay_in_lane_and_limit_recursion() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, NIGHTMARE);
    let j = enemy(&mut w, 2, 1., 30.);
    let close = enemy(&mut w, 3, 2., 100.);
    let far = enemy(&mut w, 4, 3.75, 100.);
    let mut foreign = actor(5, 2., 100., true);
    foreign.lane = 2;
    let away = w.spawn(foreign);
    w.sleep(away, 100);
    w.dream_add(i, j, 10);
    w.step();
    assert_eq!((w.hp(j), w.dream_state(j).immunity), (12., 60));
    assert_eq!((w.hp(close), w.dream_state(close).stacks), (97., 2));
    assert_eq!((w.hp(far), w.hp(away)), (100., 100.));
    assert!(!w.dream_add(i, j, 1));
}
#[test]
fn hero_absorbs_only_last_required_sleep_and_stores_bonuses() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, SUCCUBUS);
    w.sleep(i, 500);
    let j = enemy(&mut w, 2, 1., 1000.);
    for _ in 0..2 {
        assert!(w.dream_add(i, j, 10));
        for _ in 0..160 {
            w.step();
        }
    }
    assert!(w.dream_add(i, j, 10));
    let s = w.dream_state(i);
    assert_eq!((w.hp(j), s.absorbed, s.executions), (0., 1, 1));
    assert_eq!(
        (s.stored_health, s.stored_damage, w.hp(i)),
        (10., 0.3, 110.)
    );
}
#[test]
fn charge_on_every_third_attack_and_sleep_attack_before_wake() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, DUST);
    w.dream(i).attack_interval = 40;
    w.dream(i).attack_ratio = 0.6;
    let j = enemy(&mut w, 2, 1., 1000.);
    w.step();
    w.step();
    w.dream_add(i, i, 10);
    for _ in 0..39 {
        w.step();
    }
    assert_eq!((w.dream_state(i).attacks, w.dream_state(i).sleep), (2, 1));
    w.step();
    assert_eq!(
        (w.dream_state(i).attacks, w.dream_state(i).immunity),
        (3, 60)
    );
    // The sleeping attack fires before wake. The ordinary target recheck clock is still frozen.
    assert_eq!(w.dream_state(j).stacks, 3);
    for _ in 0..5 {
        w.step();
    }
    assert!(w.dream_state(i).attacks >= 4);
}
#[test]
fn lost_health_includes_float_sync_before_the_hit() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, DUST);
    let hp = 50000.001;
    let j = enemy(&mut w, 2, 1., hp);
    w.dream_add(i, j, 10);
    w.step();
    assert_eq!(w.dream_state(j).lost, hp - w.hp(j));
    assert!(w.dream_state(j).lost > 10.);
}
#[test]
fn death_contagion_stays_within_two_generations() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, NIGHTMARE);
    let p = w.dream(i);
    p.depth = 2;
    p.infection_count = 2;
    p.infection_range = 3.;
    p.infection_duration = 40;
    let mut foes = Vec::new();
    for id in 2..=8 {
        foes.push(enemy(&mut w, id, id as f64 / 10., 1.));
    }
    w.dream_add(i, foes[0], 10);
    w.step();
    assert_eq!(w.dream_state(i).spreads, 2);
    assert_eq!(w.dream_state(foes[1]).depth, 1);
    assert_eq!(w.dream_state(foes[2]).depth, 1);
    w.set_forced(i, Some(foes[1]));
    w.step();
    assert_eq!(w.dream_state(i).spreads, 4);
    assert_eq!(w.dream_state(foes[3]).depth, 2);
    w.set_forced(i, Some(foes[3]));
    w.step();
    assert_eq!(w.dream_state(i).spreads, 4);
}
#[test]
fn sleepwalk_uses_per_lane_uuid_limit_and_skips_stunned_monsters() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, DUST);
    w.sleep(i, 100);
    let p = w.dream(i);
    p.walk_count = 2;
    p.walk_interval = 1;
    p.walk_ratio = 1.5;
    let last = enemy(&mut w, 6, 1., 100.);
    let middle = enemy(&mut w, 5, 2., 100.);
    let first = enemy(&mut w, 4, 3., 100.);
    for j in [last, middle, first] {
        w.dream_add(i, j, 10);
    }
    w.stun(first, 1);
    w.step();
    assert_eq!(
        (
            w.dream_state(first).walks,
            w.dream_state(middle).walks,
            w.dream_state(last).walks
        ),
        (0, 1, 0)
    );
    assert_eq!(w.hp(last), 85.);
}
#[test]
fn lullaby_selects_fewest_allied_and_most_enemy_stacks_first() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, LULLABY);
    let p = w.dream(i);
    p.friends = 1;
    p.enemies = 1;
    let ally = member(&mut w, 2, DUST);
    w.sleep(ally, 100);
    let hero = member(&mut w, 3, SUCCUBUS);
    w.sleep(hero, 100);
    let a = enemy(&mut w, 4, 1., 100.);
    let b = enemy(&mut w, 5, 2., 100.);
    w.dream_add(i, i, 1);
    w.dream_add(i, b, 2);
    w.step();
    assert_eq!(
        (
            w.dream_state(i).stacks,
            w.dream_state(ally).stacks,
            w.dream_state(hero).stacks
        ),
        (1, 1, 0)
    );
    assert_eq!((w.dream_state(a).stacks, w.dream_state(b).stacks), (0, 3));
}
