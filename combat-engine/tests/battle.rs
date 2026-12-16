use semion_combat::battle::{Abilities, Battle, DeathBonus, Event, Stats, Unit};
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;

fn fighter(id: u64, x: f64, monster: bool) -> Unit {
    Unit {
        id,
        uuid: id as u128,
        monster,
        lane: 1,
        position: Position { x, y: 0.0, z: 0.0 },
        stats: Stats {
            health: 100.0,
            damage: if monster { 0.0 } else { 90.0 },
            interval: 2,
            range: 3.0,
            speed: 0.5,
            armor: if monster { 20.0 } else { 0.0 },
            ..Stats::default()
        },
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 3,
    }
}

#[test]
fn cooldown_shields_and_kill_credit() {
    let mut world = Battle::default();
    world.spawn(fighter(1, 0.0, false));
    let victim = world.spawn(fighter(2, 1.0, true));
    world.shield(victim, 10.0, 15.0);
    world.step();
    assert_eq!(world.hp(victim), 35.0);
    world.step();
    assert_eq!(world.hp(victim), 35.0);
    world.step();
    let damage: Vec<_> = world
        .events
        .iter()
        .filter_map(|e| match e {
            Event::Hit { amount, .. } => Some(*amount),
            _ => None,
        })
        .collect();
    assert_eq!(damage, [35.0]);
    assert_eq!(
        world
            .events
            .iter()
            .filter(|e| matches!(e, Event::Reward(1, 3)))
            .count(),
        1
    );
    world.step();
    assert!(world.events.iter().all(|e| !matches!(e, Event::Reward(..))));
}

#[test]
fn stealth_blocks_acquisition_but_splash_still_hits_within_lane() {
    let mut world = Battle::default();
    let mut source = fighter(1, 0.0, false);
    source.abilities.splash_radius = 1.0;
    source.abilities.splash_ratio = 0.5;
    let owner = world.spawn(source);
    let clone = world.spawn(fighter(2, 0.0, false));
    world.set_shared(clone, Some(owner));
    let victim = world.spawn(fighter(3, 2.0, true));
    let other = world.spawn(fighter(4, 1.0, true));
    let hidden = world.spawn(fighter(5, 1.5, true));
    world.set_flags(hidden, true, false);
    let away = world.spawn(Unit {
        lane: 2,
        ..fighter(6, 2.0, true)
    });
    world.set_forced(owner, Some(victim));
    world.step();
    assert_eq!(world.hp(away), 100.0);
    assert_eq!(world.hp(hidden), 62.5);
    assert_eq!(world.hp(other), 62.5);
    assert_eq!(world.hp(victim), 0.0);
    assert!(world.events.contains(&Event::Target(2, Some(3))));
}

#[test]
fn pending_revive_delays_break_and_only_occurs_once() {
    let mut world = Battle::default();
    let mut defender = fighter(1, 0.0, false);
    defender.abilities.revive_delay = 20;
    defender.abilities.revive_ratio = 0.6;
    let id = world.spawn(defender);
    let mut enemy = fighter(2, 1.0, true);
    enemy.stats.health = 10000.0;
    enemy.stats.damage = 120.0;
    enemy.stats.interval = 22;
    world.spawn(enemy);
    world.step();
    assert_eq!(world.hp(id), 0.0);
    for _ in 0..19 {
        world.step();
        assert_eq!(world.defenders(), 1);
        assert_eq!(world.hp(id), 0.0);
    }
    world.step();
    assert_eq!(world.hp(id), 60.0);
    world.step();
    world.step();
    assert_eq!(world.defenders(), 0);
}

#[test]
fn fox_executes_low_hp_and_gains_one_nearby_stack() {
    let mut world = Battle::default();
    let mut fox = fighter(1, 0.0, false);
    fox.stats.damage = 30.0;
    fox.abilities = Abilities {
        execute_threshold: 0.3,
        execute_bonus: 0.5,
        deaths: DeathBonus {
            range: 5.0,
            cap: 3,
            damage: 0.1,
            health: 2.0,
        },
        ..Abilities::default()
    };
    let i = world.spawn(fox);
    let mut helper = fighter(2, 0.0, false);
    helper.stats.interval = 20;
    let ally = world.spawn(helper);
    let mut priority = fighter(3, 1.0, true);
    priority.stats.priority = 100.0;
    let normal = world.spawn(priority);
    let low = world.spawn(fighter(4, 2.0, true));
    world.set_forced(ally, Some(low));
    world.stun(i, 1);
    world.step();
    world.step();
    assert_eq!(world.hp(normal), 100.0);
    assert_eq!(world.hp(low), 0.0);
    assert_eq!(world.stacks(i), 1);
    assert_eq!(world.hp(i), 102.0);
    world.reset();
    assert_eq!(world.defenders(), 0);
    assert!(world.events.is_empty());
}

#[test]
fn monster_prefers_distance_over_uuid_and_respects_vanguard_ties() {
    let mut world = Battle::default();
    let mut monster = fighter(1, 0.0, true);
    monster.stats.damage = 1.0;
    monster.stats.health = 1000.0;
    world.spawn(monster);
    world.spawn(fighter(9, 2.0, false));
    let near = world.spawn(fighter(2, 1.0, false));
    let preferred = world.spawn(fighter(3, -1.0, false));
    world.step();
    assert_eq!(world.hp(near), 99.0);
    world.set_vanguard(preferred, true);
    world.step();
    assert!(world.events.contains(&Event::Target(1, Some(3))));
}

#[test]
fn entity_health_rounds_down_only_before_the_next_hit() {
    let mut world = Battle::default();
    let mut tower = fighter(1, 0.0, false);
    tower.stats.damage = 0.24;
    tower.stats.interval = 1;
    world.spawn(tower);
    let victim = world.spawn(fighter(2, 1.0, true));
    world.step();
    let hp = world.hp(victim);
    assert_eq!(hp, 99.8);
    world.step();
    assert_eq!(world.hp(victim), hp.min(hp as f32 as f64) - 0.2);
    world.step();
    assert_eq!(world.hp(victim), 99.6_f32 as f64 - 0.2);
}

#[test]
fn rabbit_followup_pig_mitigation_and_zombie_boost_only_on_kill() {
    let mut world = Battle::default();
    let mut rabbit = fighter(1, 0.0, false);
    rabbit.stats.damage = 15.0;
    rabbit.abilities.extra_hit_ratio = 2.0;
    world.spawn(rabbit);
    let mut pig = fighter(2, 1.0, true);
    pig.abilities.incoming_reduction = 0.20;
    let victim = world.spawn(pig);
    world.step();
    assert_eq!(world.hp(victim), 70.0);
    world.reset();
    let mut zombie = fighter(3, 0.0, false);
    zombie.abilities.kill_bonus = 6.0;
    zombie.abilities.bonus_ticks = 3;
    let owner = world.spawn(zombie);
    let mut weak = fighter(4, 1.0, true);
    weak.stats.health = 5.0;
    let first = world.spawn(weak);
    let mut strong = fighter(5, 1.0, true);
    strong.stats.health = 300.0;
    let second = world.spawn(strong);
    world.set_forced(owner, Some(first));
    world.step();
    world.step();
    world.step();
    assert_eq!(world.hp(second), 220.0);
    world.step();
    world.step();
    assert_eq!(world.hp(second), 145.0);
}

#[test]
fn nearby_death_credit_keeps_the_anchor_and_excludes_other_lanes() {
    let mut world = Battle::default();
    let mut fox = fighter(1, 0.0, false);
    fox.abilities.monster_deaths_only = true;
    fox.abilities.deaths = DeathBonus {
        range: 1.0,
        cap: 12,
        damage: 0.25,
        health: 0.0,
    };
    fox.abilities.death_damage_limit = 0.3;
    fox.stats.damage = 0.0;
    let id = world.spawn(fox);
    let mut enemy = fighter(2, 0.5, true);
    enemy.stats.damage = 150.0;
    enemy.stats.interval = 1;
    let killer = world.spawn(enemy);
    let prey = world.spawn(fighter(3, 0.3, false));
    world.set_forced(killer, Some(prey));
    let mut remote = fighter(4, 0.0, false);
    remote.lane = 2;
    remote.stats.damage = 150.0;
    world.spawn(remote);
    let mut remote_enemy = fighter(5, 0.5, true);
    remote_enemy.lane = 2;
    world.spawn(remote_enemy);
    world.step();
    assert_eq!(world.stacks(id), 0);
}

#[test]
fn team_members_share_deaths_but_only_deployed_towers_see_other_lanes() {
    let mut world = Battle::default();
    let mut observer = fighter(1, 0.0, false);
    observer.abilities.deaths = DeathBonus {
        range: 4.0,
        cap: 3,
        damage: 1.0,
        health: 0.0,
    };
    let support = world.spawn(observer);
    let away = world.spawn(Unit {
        lane: 2,
        ..fighter(2, 1.0, true)
    });
    let nearby_enemy = world.spawn(fighter(3, -1.0, true));
    for slot in [support, away] {
        world.set_team(slot, 1);
    }
    world.set_team(nearby_enemy, 2);
    world.step();
    assert_eq!(world.hp(away), 100.0);
    assert_eq!(world.hp(nearby_enemy), 100.0);
    world.final_defense(support, true);
    world.set_forced(support, Some(away));
    world.step();
    assert_eq!(world.hp(away), 25.0);
    world.step();
    world.step();
    assert_eq!(world.stacks(support), 1);
    assert_eq!(world.hp(nearby_enemy), 100.0);
}

#[test]
fn hit_delay_is_interrupted_by_stun_and_overlaps_flush_in_order() {
    let mut world = Battle::default();
    let mut tower = fighter(1, 0.0, false);
    tower.stats.damage = 0.0;
    let victim = world.spawn(tower);
    let mut m = fighter(2, 1.0, true);
    m.stats.damage = 15.0;
    m.stats.interval = 2;
    let attacker = world.spawn(m);
    world.set_delay(attacker, 4);
    world.step();
    world.step();
    assert_eq!(world.hp(victim), 100.0);
    world.step();
    assert_eq!(world.hp(victim), 85.0);
    assert_eq!(world.pending_ticks(attacker), 4);
    world.stun(attacker, 4);
    for _ in 0..4 {
        world.step();
    }
    assert_eq!(world.hp(victim), 85.0);
    assert_eq!(world.pending_ticks(attacker), 0);
}

#[test]
fn invader_walks_into_range_and_pauses_on_stun_or_acquisition() {
    let mut world = Battle::default();
    let mut tower = fighter(1, 0.0, false);
    tower.stats.speed = 0.0;
    world.spawn(tower);
    let mut invader = fighter(2, 10.0, true);
    invader.stats.range = 10.0;
    let index = world.spawn(invader);
    world.final_defense(index, true);
    world.add_waypoint(
        index,
        Position {
            x: 10.0,
            y: 0.0,
            z: 0.0,
        },
    );
    world.add_waypoint(
        index,
        Position {
            x: 0.0,
            y: 0.0,
            z: 0.0,
        },
    );
    world.stun(index, 1);
    world.step();
    assert_eq!(world.position(index).x, 10.0);
    world.step();
    assert_eq!(world.position(index).x, 9.5);
    assert_eq!(world.waypoint(index), 1);
    for _ in 0..3 {
        world.step();
    }
    assert_eq!(world.position(index).x, 8.0);
    world.step();
    assert!(world.events.contains(&Event::Target(2, Some(1))));
    for _ in 0..14 {
        world.step();
    }
    assert_eq!(world.position(index).x, 2.0);
}

#[test]
fn approach_and_reacquire_after_removal() {
    let mut world = Battle::default();
    let tower = world.spawn(fighter(1, -8.5, false));
    let first = world.spawn(fighter(2, -5.0, true));
    world.spawn(fighter(3, -4.0, true));
    world.step();
    assert_eq!(world.position(tower).x, -8.0);
    world.set_flags(first, false, true);
    world.step();
    assert!(world.events.contains(&Event::Target(1, Some(3))));
}
