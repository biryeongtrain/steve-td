use semion_combat::battle::{Abilities, Battle, Stats, Unit};
use semion_combat::frost::{self, Profile, Role};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn actor(id: u64, monster: bool, x: f64, z: f64, damage: f64) -> Unit {
    Unit {
        id,
        uuid: id.into(),
        monster,
        lane: 1,
        position: Position { x, y: 0., z },
        stats: Stats {
            health: 500.,
            interval: 1,
            damage,
            range: if damage > 0.0 { 6.0 } else { 0.0 },
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 1,
    }
}

fn add(w: &mut Battle, role: Role, x: f64) -> usize {
    let id = w.defenders() as u64 + 1;
    let i = w.spawn(actor(id, false, x, 0., 0.));
    *w.frost(i) = Profile {
        role,
        owner: 1,
        direction: [1., 0.],
        range: 8.,
        width: 4.,
        counts: [3, 6, 9],
        threshold: 1.,
        chill: 0.15,
        emission: 1.,
        thaw: 0.05,
        refrigerant_damage: 0.15,
        refrigerant_speed: 0.15,
        family_cap: 3,
        need: 9,
        charge: 3.,
        duration: 100,
        defense: 0.95,
        fixed: 5.,
        pulse_period: 20,
        pulse_radius: 128.,
        pulse_chill: 1.,
        ..Default::default()
    };
    i
}

#[test]
fn capped_families_charge_once_per_tick_and_activation_expires_exactly_once() {
    let mut w = Battle::default();
    let emit = add(&mut w, Role::Emission, 0.);
    let vent = add(&mut w, Role::Eruption, 1.);
    for role in [Role::Dongtae, Role::Dumpling, Role::Icebox, Role::Icebox] {
        add(&mut w, role, 2.);
    }
    let enemy = w.spawn(actor(100, true, 2., 3., 0.));
    w.full_operation(emit, false);
    for count in [3, 3, 6, 6, 9] {
        w.step();
        assert_eq!(w.frost_activations(emit), count);
        assert!(!w.frost_active(emit));
    }
    assert_eq!(w.chill(vent), 3.);
    assert!(w.frost_ready(vent));
    assert!(!w.refrigerated(enemy));
    w.full_operation(vent, false);
    for _ in 0..100 {
        w.step();
        assert!(w.frost_active(emit));
        assert!(!w.frost_ready(emit));
        assert_eq!(w.frost_activations(vent), 9);
        assert!(w.refrigerated(enemy));
    }
    w.full_operation(emit, true);
    w.step();
    assert!(!w.frost_active(emit));
    w.reset();
    let fresh = add(&mut w, Role::Emission, 0.);
    w.step();
    assert_eq!(w.frost_activations(fresh), 0);
    assert_eq!(w.defenders(), 0);
}

#[test]
fn wave_checks_axis_edges_and_projected_rear() {
    assert!(frost::inside(8., 2., 1., 0., 8., 4.));
    assert!(!frost::inside(8., 2.0001, 1., 0., 8., 4.));
    assert!(!frost::inside(-0.01, 0., 1., 0., 8., 4.));
    let mut w = Battle::default();
    let emit = add(&mut w, Role::Emission, 0.);
    w.frost(emit).direction = [0., 0.];
    let target = w.spawn(actor(10, true, 4., 0., 0.));
    w.step();
    assert_eq!(w.chill(target), 0.);
    w.frost(emit).direction = [1., 0.];
    w.step();
    assert!(w.refrigerated(target));
}

#[test]
fn propagation_uses_wave_clock_even_before_first_refrigerant() {
    let mut w = Battle::default();
    let emit = add(&mut w, Role::Emission, 0.);
    let p = w.frost(emit);
    p.emission = 0.5;
    p.age_period = 2;
    p.age_chill = 0.25;
    p.age_radius = 3.;
    p.age_sources = 1;
    p.age_targets = 1;
    p.stun = 4;
    p.stun_cooldown = 10;
    let a = w.spawn(actor(20, true, 3., 1., 0.));
    let b = w.spawn(actor(21, true, 3., 2.1, 0.));
    let c = w.spawn(actor(22, true, 3., 2.4, 0.));
    for _ in 0..3 {
        w.step();
    }
    assert!(w.refrigerated(a));
    assert!(w.stun_ticks(a) > 0);
    assert_eq!(w.chill(b), 0.);
    w.step();
    assert_eq!(w.chill(b), 0.25);
    assert_eq!(w.chill(c), 0.);
}

#[test]
fn ice_patch_survives_carrier_and_fades_on_the_configured_tick() {
    let mut w = Battle::default();
    let emit = add(&mut w, Role::Emission, 0.);
    let p = w.frost(emit);
    p.ice_ticks = 3;
    p.ice_radius = 2.;
    p.ice_slow = 0.3;
    let hunter = w.spawn(actor(20, false, 0., 0., 500.));
    let a = w.spawn(actor(21, true, 3., 1., 0.));
    let b = w.spawn(actor(22, true, 3., 2.1, 0.));
    w.set_forced(hunter, Some(a));
    w.step();
    assert_eq!(w.hp(a), 0.);
    assert_eq!(w.slow(b), 0.3);
    w.sleep(hunter, 6);
    w.step();
    w.step();
    assert_eq!(w.slow(b), 0.3);
    w.step();
    assert_eq!(w.slow(b), 0.);
}

#[test]
fn income_priority_flat_bonus_and_splash_use_wave_family_count() {
    let mut w = Battle::default();
    let attacker = w.spawn(actor(20, false, 0., 0., 10.));
    for _ in 0..8 {
        add(&mut w, Role::Dumpling, 0.);
    }
    *w.frost(attacker) = Profile {
        role: Role::Dumpling,
        owner: 1,
        counts: [3, 6, 9],
        flat: 10.,
        income_bonus: 0.3,
        radius: 0.8,
        area_bonus: 1.,
        ..Default::default()
    };
    let nearby = w.spawn(actor(22, true, 1., 0., 0.));
    let sent = w.spawn(actor(23, true, 2.5, 0., 0.));
    w.frost_enemy(sent, true, false);
    w.step();
    assert_eq!(w.hp(sent), 474.);
    assert_eq!(w.hp(nearby), 474.);
}

#[test]
fn icebreaker_clears_only_refrigerant_and_respects_thaw_cooldown() {
    let mut w = Battle::default();
    let emit = add(&mut w, Role::Emission, 0.);
    w.frost(emit).emission = 1.;
    let attack = w.spawn(actor(30, false, 0., 0., 10.));
    *w.frost(attack) = Profile {
        role: Role::Breaker,
        thaw: 0.05,
        thaw_targets: 12,
        thaw_radius: 3.,
        thaw_ratio: 3.,
        thaw_cooldown: 60,
        ..Default::default()
    };
    let carrier = w.spawn(actor(31, true, 1., 0., 0.));
    let neighbour = w.spawn(actor(32, true, 1., 2.1, 0.));
    w.step();
    assert_eq!(w.hp(carrier), 435.);
    assert_eq!(w.hp(neighbour), 470.);
    assert!(!w.refrigerated(carrier));
    assert_eq!(w.chill(carrier), 0.);
    assert_eq!(w.frost_weakness(carrier), 0.);
    assert_eq!(w.frost_fatigue(carrier), 0.);
    w.step();
    w.step();
    assert_eq!(w.hp(carrier), 390.);
    assert_eq!(w.hp(neighbour), 470.);
}
#[test]
fn expanded_eruption_crosses_only_friendly_lanes_and_skips_rivals() {
    let mut w = Battle::default();
    for _ in 0..3 {
        add(&mut w, Role::Vanguard, 0.);
    }
    let vent = add(&mut w, Role::ExpandedEruption, 0.);
    let p = w.frost(vent);
    p.stacks = [1, 2, 4];
    p.stack_cap = 10;
    p.own_damage = 0.2;
    p.ally_damage = 0.1;
    p.aura_ticks = 20;
    p.aura_period = 10;
    w.set_team(vent, 1);
    for (i, (lane, team, rival)) in [(1, 1, false), (2, 1, false), (3, 1, true), (4, 2, false)]
        .into_iter()
        .enumerate()
    {
        let mut target = actor(10 + i as u64, false, 0., 0., 0.);
        target.lane = lane;
        let mut attacker = actor(20 + i as u64, true, 1., 0., 100.);
        attacker.lane = lane;
        let j = w.spawn(target);
        let k = w.spawn(attacker);
        w.set_team(j, team);
        w.set_team(k, team);
        w.set_forced(k, Some(j));
        w.frost_enemy(k, false, rival);
        assert_eq!(j, 4 + 2 * i);
    }
    w.step();
    for (i, expected) in [420., 410., 400., 400.].into_iter().enumerate() {
        assert_eq!(w.hp(4 + 2 * i), expected);
    }
}
