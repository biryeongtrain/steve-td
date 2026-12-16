use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::pirate::*;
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

fn ship(w: &mut Battle, id: u64, role: u32) -> usize {
    let mut u = actor(id, 0., 100., false);
    u.stats.interval = 15;
    if role >= 20 {
        u.stats.damage = 0.;
        u.stats.range = 0.;
    }
    let i = w.spawn(u);
    *w.pirate(i) = Profile {
        role,
        player: 1,
        real: true,
        start: 100.,
        eligible: true,
        amp: 1.,
        coins: 500.,
        gems: 300.,
        ..Default::default()
    };
    i
}
fn foe(w: &mut Battle, id: u64, x: f64, hp: f64) -> usize {
    let i = w.spawn(actor(id, x, hp, true));
    w.sleep(i, 1000);
    w.pirate_enemy(i, 1., i as u32, i as u32);
    i
}
#[test]
fn salvo_retargets_and_stops_when_no_candidate_remains() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, 1);
    let p = w.pirate(i);
    p.fleet = 5;
    p.extra = 2;
    p.spacing = 4;
    p.shell_damage = 0.8;
    p.shell_limit = 12;
    p.shell_radius = 2.5;
    let j = foe(&mut w, 2, 1., 5.);
    let b = foe(&mut w, 3, 2., 100.);
    w.set_forced(i, Some(j));
    w.step();
    assert_eq!((w.hp(j), w.pirate_state(i).shells), (0., 2));
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(
        (w.hp(b), w.pirate_state(i).fired, w.pirate_state(i).fleet),
        (92., 1, 4)
    );
    w.relocate(
        b,
        Position {
            x: 20.,
            ..Default::default()
        },
    );
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(
        (w.hp(b), w.pirate_state(i).fired, w.pirate_state(i).shells),
        (92., 1, 0)
    );
}
#[test]
fn cannon_snapshots_opening_attack_and_selects_most_advanced() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, CAPABLANCA);
    let p = w.pirate(i);
    p.starts = 1;
    p.reach = 10.;
    p.power = 2.5;
    p.diamond = 0.1;
    p.cap = 5.;
    p.stock = 2;
    p.active_blast = true;
    p.shots = 5;
    p.period = 4;
    p.radius = 1.;
    p.targets = 2;
    p.blast = 2.;
    let j = foe(&mut w, 2, 1., 1000.);
    let other = foe(&mut w, 3, 12., 1000.);
    w.pirate_enemy(j, 0.5, 0, 1);
    w.set_forced(i, Some(j));
    w.step();
    let s = w.pirate_state(i);
    assert_eq!((s.power, s.cannon, s.range, s.stock), (15., 37.5, 8., 1));
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(
        (w.hp(j), w.hp(other), w.pirate_state(i).shots),
        (962.5, 925., 4)
    );
}
#[test]
fn iron_slow_and_boost_expire_independently() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, IRON);
    let p = w.pirate(i);
    p.first = 2.;
    p.slow = 0.8;
    p.slow_time = 40;
    let j = foe(&mut w, 2, 1., 1000.);
    w.step();
    assert_eq!(
        (w.hp(j), w.pirate_state(i).power, w.slow(j)),
        (980., 10., 0.8)
    );
    for _ in 0..40 {
        w.step();
    }
    assert_eq!(w.slow(j), 0.);
}
#[test]
fn anchors_choose_two_strongest_and_do_not_backfill_on_expiry() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, 11);
    w.pirate(i).amp = 1.5;
    for (id, rate, time) in [(2, 0.01, 100), (3, 0.02, 4), (4, 0.05, 6)] {
        let a = ship(&mut w, id, 24);
        let p = w.pirate(a);
        p.guard_radius = 2.;
        p.guard_limit = 2;
        p.reduction = rate;
        p.guard_time = time;
    }
    w.step();
    assert_eq!(w.pirate_state(i).guard, 0.05 * 1.5 + 0.02 * 1.5);
    for _ in 0..4 {
        w.step();
    }
    assert_eq!(w.pirate_state(i).guard, 0.05 * 1.5);
    for _ in 0..2 {
        w.step();
    }
    assert_eq!(w.pirate_state(i).guard, 0.);
}
#[test]
fn locksmith_cascades_once_and_three_chests_award_one_reserve() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, 1);
    for id in 2..=4 {
        let a = ship(&mut w, id, FANTASY);
        let p = w.pirate(a);
        p.chest_rounds = 5;
        p.progress = if id == 2 { 5 } else { 4 };
        p.skip = 1;
        p.loot = true;
        p.per_chests = 3;
        p.chest_bonus = 100;
        p.reward = 90.;
        p.reward_bonus = 0.5;
        p.refund = 25.;
        p.sale_health = 10.;
    }
    w.step();
    w.pirate_close_round(i);
    w.pirate_close_round(i);
    let s = w.pirate_state(i);
    assert_eq!(
        (s.free, s.opened, s.stock, s.diamonds, s.earned),
        (1, 0, 1, 1080., 580.)
    );
    assert_eq!(w.defenders(), 1);
}
#[test]
fn settlement_uses_current_round_and_does_not_consume_unarmed_stock() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, FANTASY);
    let p = w.pirate(i);
    p.stock = 2;
    p.chest_rounds = 5;
    p.progress = 4;
    p.reward = 300.;
    w.step();
    w.pirate_close_round(i);
    w.pirate_close_round(i);
    let state = w.pirate_state(i);
    assert_eq!(
        (state.progress, state.stock, state.earned, w.hp(i)),
        (4, 2, 0., 100.)
    );
}

#[test]
fn cannon_with_no_shooter_expires_and_never_pays() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, 24);
    let p = w.pirate(i);
    p.stock = 1;
    p.shots = 2;
    p.active_blast = true;
    p.period = 3;
    let j = foe(&mut w, 2, 1., 40.);
    w.step();
    assert_eq!(w.pirate_state(i).shots, 2);
    w.pirate_clock(i, 3);
    w.step();
    assert_eq!(w.pirate_state(i).shots, 1);
    w.pirate_clock(i, 6);
    w.step();
    let state = w.pirate_state(i);
    assert_eq!(
        (state.shots, state.stock, state.earned, w.hp(j)),
        (0, 0, 0., 40.)
    );
}

#[test]
fn deckhand_kills_pay_ferryman_once_each() {
    let mut w = Battle::default();
    let i = ship(&mut w, 1, 4);
    let p = w.pirate(i);
    p.min = 3;
    p.max = 3;
    p.splash = 0.5;
    p.splash_radius = 2.;
    let a = ship(&mut w, 2, 6);
    w.pirate(a).ferry = 4;
    w.sleep(a, 10);
    foe(&mut w, 3, 1., 4.);
    foe(&mut w, 4, 1.5, 4.);
    w.step();
    assert_eq!((w.invaders(), w.pirate_state(i).diamonds), (0, 514.));
}
