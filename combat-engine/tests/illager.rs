use semion_combat::battle::{Abilities, Battle, Event, Stats, Unit};
use semion_combat::illager::*;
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
fn tower(w: &mut Battle, id: u64) -> usize {
    let i = w.spawn(actor(id, 0., 100., false));
    *w.illager(i) = Profile {
        player: 1,
        origin: true,
        maximum: 100,
        wave: 3,
        income: 6,
        marked: 10,
        death: 25,
        volley: 3.,
        threshold: 50,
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
fn mark_expires_one_tick_later_than_omen() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let p = w.illager(i);
    p.mark = 0.25;
    p.mark_time = 2;
    p.omen = true;
    p.omen_time = 2;
    p.omen_bonus = 0.5;
    let j = enemy(&mut w, 2, 1., 200.);
    w.step();
    w.sleep(i, 100);
    assert_eq!(
        (w.illager_state(j).mark_left, w.illager_state(j).omen_left),
        (3, 2)
    );
    w.step();
    w.step();
    assert_eq!(
        (w.illager_state(j).bonus, w.illager_state(j).omen),
        (0.25, 0.)
    );
    w.step();
    assert_eq!(w.illager_state(j).bonus, 0.);
}

#[test]
fn forced_target_precedes_cached_target_within_mark_radius() {
    let mut w = Battle::default();
    let a = tower(&mut w, 1);
    let b = tower(&mut w, 2);
    let weak = enemy(&mut w, 3, 1., 100.);
    let high = enemy(&mut w, 4, 2., 300.);
    let p = w.illager(a);
    p.policy = LOW;
    p.mark = 0.5;
    p.mark_time = 20;
    p.force = 1.;
    w.illager(b).policy = HIGH;
    w.illager(b).x = 1;
    w.sleep(a, 1);
    w.step();
    assert_eq!(w.hp(high), 290.);
    w.step();
    assert_eq!(w.hp(weak), 75.);
    assert_eq!(w.hp(high), 290.);
}

#[test]
fn gauge_credits_in_order_then_buffs_next_tick_and_consumes_volley_once() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let p = w.illager(i);
    p.initial_gauge = 99;
    p.power = 0.5;
    p.power_cap = 1.;
    p.splash = 1.;
    p.radius = 4.;
    p.threshold = 5;
    let a = enemy(&mut w, 2, 1., 5.);
    let b = enemy(&mut w, 3, 2., 5.);
    w.illager_enemy(b, true, 1);
    let c = enemy(&mut w, 4, 3., 500.);
    w.set_forced(i, Some(a));
    w.step();
    assert_eq!(w.illager_state(i).gauge, 99);
    w.step();
    let s = w.illager_state(i);
    assert_eq!((s.gauge, s.extra, s.pending, s.attack), (100, 1, 1, 0.));
    w.step();
    let s = w.illager_state(i);
    assert_eq!((s.volleys, s.shots, s.pending, s.attack), (1, 1, 0, 0.5));
    assert_eq!(w.hp(c), 420.);
    w.step();
    assert_eq!(w.illager_state(i).shots, 1);
}

#[test]
fn killing_blow_mark_scores_but_does_not_trigger_transfer_retroactively() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let p = w.illager(i);
    p.mark = 0.25;
    p.mark_time = 3;
    p.transfer_count = 3;
    p.transfer_radius = 3.;
    p.transfer_ratio = 1.5;
    let a = enemy(&mut w, 2, 1., 1.);
    let b = enemy(&mut w, 3, 1.5, 100.);
    w.set_forced(i, Some(a));
    w.step();
    w.sleep(i, 2);
    w.step();
    assert_eq!(w.illager_state(i).gauge, 13);
    assert_eq!(w.hp(b), 100.);
    assert_eq!(w.illager_state(i).transfers, 0);
}

#[test]
fn transfer_is_nearest_per_victim_and_does_not_recurse_or_feed_extra_gauge() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let p = w.illager(i);
    p.mark = 0.5;
    p.mark_time = 4;
    p.omen = true;
    p.omen_time = 6;
    p.omen_bonus = 0.25;
    p.transfer_count = 2;
    p.transfer_radius = 3.;
    p.transfer_ratio = 1.5;
    p.ambush = true;
    let a = enemy(&mut w, 2, 1., 20.);
    let far = enemy(&mut w, 3, 3., 100.);
    let near = enemy(&mut w, 4, 1.5, 2.);
    let other = enemy(&mut w, 5, 2., 100.);
    w.set_forced(i, Some(a));
    w.step();
    w.step();
    assert_eq!(w.hp(far), 100.);
    assert_eq!(w.hp(near), 0.);
    assert_eq!(w.hp(other), 73.75);
    assert_eq!(w.illager_state(i).transfers, 1);
    assert_eq!(w.illager_state(other).omen_left, 6);
    w.sleep(i, 10);
    w.step();
    assert_eq!(w.illager_state(i).extra, 13);
}

#[test]
fn ambush_skips_copies_and_uses_initial_count_even_after_casualties() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let b = tower(&mut w, 2);
    let c = tower(&mut w, 3);
    for t in [i, b, c] {
        let p = w.illager(t);
        p.ambush = true;
        p.haste = 0.3;
        p.haste_ticks = 2;
        p.speed = 0.125;
        p.speed_cap = 0.5;
    }
    w.illager(c).copy = true;
    w.illager(b).initial_health = 5.;
    let j = w.spawn(actor(4, 1., 1000., true));
    w.set_forced(j, Some(b));
    w.step();
    assert!(
        w.events
            .iter()
            .any(|e| matches!(e, Event::Death { victim: 2, .. }))
    );
    assert_eq!(w.illager_state(i).speed, 0.55);
    assert_eq!(w.illager_state(c).speed, 0.25);
    w.step();
    assert_eq!(w.illager_state(i).extra, 25);
    w.step();
    assert_eq!(w.illager_state(i).speed, 0.25);
}

#[test]
fn common_augment_killer_uses_its_own_attack_and_the_illager_owners_marks() {
    use semion_combat::neutral::{POST, Profile as Neutral};
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let p = w.illager(i);
    p.mark = 0.25;
    p.mark_time = 30;
    p.transfer_count = 3;
    p.transfer_radius = 3.;
    p.transfer_ratio = 1.5;
    let mut augment = actor(2, 0., 100., false);
    augment.stats.damage = 20.;
    let a = w.spawn(augment);
    *w.neutral_tower(a) = Neutral {
        kind: POST,
        player: 1,
        round: 1,
        previous_tier: 1,
        check: 1,
        ..Default::default()
    };
    let near = enemy(&mut w, 3, 2., 100.);
    let corpse = enemy(&mut w, 4, 1., 15.);
    w.set_forced(i, Some(corpse));
    w.step();
    assert_eq!(w.hp(corpse), 0.);
    assert_eq!(w.hp(near), 70.);
    assert_eq!(w.illager_state(near).bonus, 0.25);
    assert_eq!(w.illager_state(i).transfers, 1);
}

#[test]
fn owner_field_is_distinct_from_sender_team_and_never_consumes_another_owners_omen() {
    let mut w = Battle::default();
    let i = tower(&mut w, 1);
    let b = tower(&mut w, 2);
    let p = w.illager(i);
    p.policy = INCOME;
    p.omen = true;
    p.omen_time = 10;
    p.omen_bonus = 1.;
    w.illager(b).player = 2;
    let owned = enemy(&mut w, 3, 1., 100.);
    let sent = enemy(&mut w, 4, 1., 100.);
    w.illager_enemy(owned, true, 0);
    w.illager_enemy(sent, false, 1);
    w.village_enemy(sent, true, false);
    w.set_forced(b, Some(owned));
    w.step();
    assert_eq!((w.hp(owned), w.hp(sent)), (80., 100.));
    w.step();
    assert_eq!((w.hp(owned), w.hp(sent)), (50., 100.));
}
