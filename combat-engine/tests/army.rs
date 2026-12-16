use semion_combat::army::*;
use semion_combat::battle::{Abilities, Battle, Stats, Unit};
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
fn member(w: &mut Battle, id: u64, service: u32) -> usize {
    let i = w.spawn(actor(id, 0., 100., false));
    *w.army(i) = Profile {
        kind: 9,
        ranks: true,
        service,
        corporal: 2,
        sergeant: 5,
        staff: 9,
        first: 0.75,
        second: 0.6,
        third: 0.4,
        corporal_bonus: 0.12,
        sergeant_bonus: 0.28,
        staff_bonus: 0.5,
        haste: 0.15,
        command_radius: 5.5,
        command_cap: 1.2,
        command_step: 20,
        next_scan: -1,
        discharge: 13,
        base_refund: 0.9,
        promotion: 3,
        required: 3,
        veteran: 1.5,
        ..Default::default()
    };
    i
}
fn enemy(w: &mut Battle, id: u64, hp: f64, wave: bool) -> usize {
    let i = w.spawn(actor(id, 1., hp, true));
    w.sleep(i, 500);
    w.army_enemy(i, wave);
    i
}
#[test]
fn service_is_fixed_at_wave_start_while_refund_requires_living_support() {
    let mut w = Battle::default();
    let t = member(&mut w, 1, 11);
    let a = member(&mut w, 2, 0);
    let p = w.army(a);
    p.ranks = false;
    p.rate = 1.;
    p.radius = 3.;
    p.medal_gain = 0.5;
    p.refund_bonus = 0.4;
    let b = member(&mut w, 3, 0);
    w.army(b).player = 9;
    w.army(b).rate = 2.;
    w.army(b).radius = 7.;
    w.step();
    let s = w.army_state(t);
    assert_eq!(
        (s.gain, s.after, s.retire, s.medal, s.refund),
        (2, 13, true, 1.5, refund(0.9, 0.4))
    );
    let mut unit = actor(4, 1., 500., true);
    unit.stats.damage = 200.;
    let j = w.spawn(unit);
    w.set_forced(j, Some(a));
    w.step();
    let s = w.army_state(t);
    assert_eq!(
        (s.gain, s.after, s.retire, s.medal, s.refund),
        (2, 13, true, 1., 0.9)
    );
    assert_eq!(w.army_state(a).gain, 0);
}
#[test]
fn service_rate_cannot_reverse_service_and_clock_does_not_immediately_refresh() {
    let mut w = Battle::default();
    let t = member(&mut w, 1, 5);
    let p = member(&mut w, 2, 9);
    w.army(p).rate = -2.;
    w.army(p).radius = 5.;
    for _ in 0..61 {
        w.step();
    }
    let s = w.army_state(t);
    assert_eq!((s.power, s.speed, s.gain, s.after), (0., 0., 0, 5));
}
#[test]
fn scheduled_commands_use_strict_rank_cap_and_rescan_after_movement() {
    let mut w = Battle::default();
    let t = member(&mut w, 1, 2);
    w.army(t).next_scan = 1;
    for id in 2..=4 {
        member(&mut w, id, 9);
    }
    member(&mut w, 5, 2);
    w.step();
    assert_eq!(w.army_state(t).power, 0.);
    w.step();
    assert_eq!(w.army_state(t).power, 1.2);
    w.relocate(
        t,
        Position {
            x: 9.,
            ..Default::default()
        },
    );
    for _ in 0..19 {
        w.step();
    }
    assert_eq!(w.army_state(t).power, 1.2);
    w.step();
    assert_eq!((w.army_state(t).power, w.army_state(t).speed), (0., 0.));
}
#[test]
fn aggregate_only_live_same_type_juniors_and_ignore_rank_penalty_on_follow_up() {
    let mut w = Battle::default();
    let senior = member(&mut w, 1, 9);
    member(&mut w, 2, 0);
    member(&mut w, 3, 0);
    let other = member(&mut w, 4, 0);
    w.army(other).kind = 10;
    let enemy = enemy(&mut w, 5, 300., true);
    w.step();
    assert_eq!((w.army_state(senior).veteran, w.hp(enemy)), (2, 266.));
    w.step();
    let s = w.army_state(senior);
    assert_eq!((s.veteran, s.shots, w.hp(enemy)), (1, 1, 217.));
}
#[test]
fn promotion_excludes_nonwave_and_cannot_repeat_across_area_kills() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, 0);
    let p = w.army(i);
    p.splash = 0.5;
    p.area = 3.;
    enemy(&mut w, 2, 2., false);
    enemy(&mut w, 3, 2., true);
    enemy(&mut w, 4, 2., true);
    w.step();
    let s = w.army_state(i);
    assert_eq!((s.kills, s.service), (2, 0));
    for id in 5..=10 {
        enemy(&mut w, id, 1., true);
    }
    for _ in 0..6 {
        w.step();
    }
    let s = w.army_state(i);
    assert_eq!((s.kills, s.promoted, s.service, s.after), (3, true, 2, 3));
}
#[test]
fn only_one_ticket_per_owner_and_no_attack_when_rank_multiplier_is_zero() {
    let mut w = Battle::default();
    let a = member(&mut w, 1, 12);
    let b = member(&mut w, 2, 12);
    let c = member(&mut w, 3, 12);
    w.army(c).player = 99;
    for i in [a, b, c] {
        w.army(i).ticket = true;
        w.army(i).third = 0.;
    }
    let target = enemy(&mut w, 4, 100., true);
    w.step();
    assert_eq!(w.hp(target), 100.);
    assert!(w.army_state(a).ticket);
    assert!(!w.army_state(b).ticket);
    assert!(w.army_state(c).ticket);
    w.reset();
    let new = member(&mut w, 1, 0);
    w.step();
    assert_eq!(w.army_state(new).after, 1);
}

#[test]
fn reserve_splash_still_applies_but_rank_and_medal_do_not() {
    let mut w = Battle::default();
    let i = member(&mut w, 1, 0);
    let p = w.army(i);
    p.copy = true;
    p.medal = 0.7;
    p.splash = 0.5;
    p.area = 3.;
    let a = enemy(&mut w, 2, 200., true);
    let b = enemy(&mut w, 3, 200., true);
    w.set_forced(i, Some(a));
    w.step();
    assert_eq!((w.hp(a), w.hp(b), w.army_state(i).gain), (190., 195., 0));
}
#[test]
fn no_trigger_chains_from_a_veteran_kill_or_from_a_lethal_junior_hit() {
    let mut w = Battle::default();
    let senior = member(&mut w, 1, 9);
    w.army(senior).required = 1;
    let junior = member(&mut w, 2, 0);
    let j = enemy(&mut w, 3, 20., true);
    w.step();
    assert_eq!(
        (
            w.hp(j),
            w.army_state(senior).shots,
            w.army_state(senior).kills
        ),
        (0., 1, 0)
    );
    w.sleep(senior, 10);
    enemy(&mut w, 4, 1., true);
    for _ in 0..6 {
        w.step();
    }
    assert_eq!(
        (w.army_state(senior).shots, w.army_state(junior).kills),
        (1, 1)
    );
}
