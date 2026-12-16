//! Deterministic, headless comparison tool. The scenario is an isolated lane
//! with fixed placement, no Minecraft navigation, and no player decision model.
use semion_combat::advanced::{self, Legacy, Pack};
use semion_combat::agency;
use semion_combat::ancient::{Profile as CityProfile, Territory};
use semion_combat::army;
use semion_combat::battle::{Abilities, Battle, DeathBonus, Event, Stats, Unit};
use semion_combat::demon::{Effect, Spell};
use semion_combat::developer;
use semion_combat::dreams;
use semion_combat::end::Profile as End;
use semion_combat::engineer;
use semion_combat::fox;
use semion_combat::gamble::Profile as Gamble;
use semion_combat::hero;
use semion_combat::illager;
use semion_combat::insect::Profile as Insect;
use semion_combat::legion;
use semion_combat::nether;
use semion_combat::neutral;
use semion_combat::ocean;
use semion_combat::pet::Profile as Pet;
use semion_combat::pirate;
use semion_combat::plant;
use semion_combat::resonance;
use semion_combat::rules::DamageType;
use semion_combat::spatial::Position;
use semion_combat::thunder::{Curve, Node, Profile};
use semion_combat::warlock::Profile as Warlock;
use serde_json::Value;
use std::{env, fs, path::PathBuf, time::Instant};

fn number(item: &Value, key: &str) -> f64 {
    item[key]
        .as_f64()
        .unwrap_or_else(|| panic!("missing numeric field {key}"))
}

fn unit(id: u64, stats: Stats, monster: bool, x: f64, z: f64) -> Unit {
    Unit {
        id,
        uuid: u128::from(id),
        monster,
        lane: 1,
        position: Position { x, y: 0.0, z },
        stats,
        abilities: Abilities::default(),
        damage_type: DamageType::Physical,
        reward: 0,
    }
}

#[derive(Clone)]
struct Defender {
    actor: Unit,
    power: Option<Profile>,
    body: Option<semion_combat::body::Profile>,
    water: Option<semion_combat::atlantis::Profile>,
    spells: Vec<Spell>,
    mage: Option<semion_combat::mage::Profile>,
    initial_mana: i32,
    frost: Option<semion_combat::frost::Profile>,
    full_operation: bool,
    queen: Option<Royal>,
    village: Option<(String, Resident)>,
    advanced: Option<Advanced>,
    insect: Option<Insect>,
    end: Option<End>,
    warlock: Option<Warlock>,
    city: Option<CityProfile>,
    gamble: Option<Gamble>,
    pet: Option<Pet>,
    plant: Option<Plant>,
    hero: Option<hero::Profile>,
    engineer: Option<Mechanism>,
    agency: Option<agency::Profile>,
    pirate: Option<pirate::Profile>,
    legion: Option<LegionDef>,
    developer: Option<Development>,
    fox: Option<fox::Profile>,
    rival: Option<RivalDef>,
    dark: Option<(f64, f64)>,
    dream: Option<dreams::Profile>,
    army: Option<army::Profile>,
    ocean: Option<ocean::Profile>,
    illager: Option<illager::Profile>,
    resonance: Option<resonance::Profile>,
    nether: Option<nether::Profile>,
    neutral: Option<neutral::Profile>,
    field_type: u32,
    terrain: Option<std::sync::Arc<Territory>>,
}

fn thunder(catalog: &Value, key: &str) -> Profile {
    let global = &catalog["abilities"]["thunder_global"];
    let skill = &catalog["abilities"][key];
    let value = |name: &str| skill[name].as_f64().unwrap_or_default().max(0.0);
    let ticks = |name: &str| (number(global, name) as u32).max(1);
    let tank = key.starts_with("thunder_armadillo");
    let min = if value("stormMaxOutput") > 0.0 {
        value("stormMinOutput")
    } else {
        value("powerOutput")
    };
    Profile {
        curve: Curve {
            base: number(global, "basePower").max(0.0),
            floor: number(global, "surplusFloor").clamp(0.05, 0.95),
            bonus: number(global, "surplusDamageBonus").clamp(0.0, 2.0),
            ceiling: number(global, "shortageCeiling").max(1.01),
            penalty: number(global, "shortageDamagePenalty").clamp(0.0, 0.9),
            slowdown: number(global, "shortageAttackSpeedPenalty").clamp(0.0, 0.9),
        },
        node: Node {
            min,
            max: min.max(value("stormMaxOutput")),
            draw: value("powerDraw"),
            health_to_power: value("healthToPower"),
            ..Node::default()
        },
        surge: value("surgeMaxMultiplier").max(1.0),
        absorb: value("damageAbsorb").min(0.85),
        chain_count: value("chainTargets") as u32,
        chain_radius: value("chainRadius"),
        chain_ratio: value("chainDamageRatio").min(1.0),
        stun: if tank { ticks("stunTicks") } else { 0 },
        cooldown: ticks("stunCooldownTicks"),
        immunity: ticks("stunImmunityTicks"),
        mark_ticks: ticks("markDurationTicks"),
        vulnerable: value("markDamageBonus"),
        weaken: value("markAttackReduction").min(0.9),
        discharge: value("dischargeDamage"),
        radius: value("dischargeRadius"),
        squirrel: key.starts_with("thunder_squirrel") || key.starts_with("thunder_surge"),
        ..Profile::default()
    }
}

fn atlantis(catalog: &Value, key: &str) -> Result<semion_combat::atlantis::Profile, String> {
    use semion_combat::atlantis::{Profile as Water, Role, Turtle};
    let global = &catalog["abilities"]["atlantis_global"];
    let skill = &catalog["abilities"][key];
    let role = match key.split('_').nth(1) {
        Some("turtle") => Role::Turtle,
        Some("dolphin") => Role::Dolphin,
        Some("conduit") => Role::Conduit,
        Some("axolotl") => Role::Axolotl,
        _ => return Err(format!("unsupported Atlantis role {key}")),
    };
    let value = |name: &str| skill[name].as_f64().unwrap_or_default().max(0.0);
    let common = |name: &str| number(global, name).max(0.0);
    Ok(Water {
        role,
        turtle: Turtle {
            progress: 1.0,
            capacity: value("zoneCapacity") as usize,
            radius: value("zoneRadius"),
            reduction: value("zoneAllyDamageReduction"),
        },
        max_zones: common("maxZoneCount").max(1.0) as usize,
        spacing: common("zoneSpacingBlocks").clamp(1.0, 24.0),
        scan: common("zoneScanIntervalTicks").max(1.0) as u32,
        slow: common("slowPerStack"),
        max_slow: common("maxSlow").min(0.95),
        max_armor: common("maxZoneAllyDamageReduction").min(0.9),
        duration: common("stackDurationTicks").max(1.0) as u32,
        limit: common("maxPressureStacks").max(1.0) as i32,
        per_hit: value("stackPerHit").max(1.0) as i32,
        multiplier: common("zoneStackMultiplier").max(1.0),
        ratio: common("waterPressureDamageRatio"),
        ratio_bonus: value("waterPressureRatioBonus"),
        cap: common("waterPressureDamageCap").max(1.0),
        radius: common("waterPressureRadius").max(0.5),
        max_depth: common("maxChainDepth") as i32,
        support_radius: value(if role == Role::Conduit {
            "amplifyRadius"
        } else {
            "supportRadius"
        }),
        support_interval: value("supportIntervalTicks").max(1.0) as u32,
        heal: value("regenAmount"),
        speed: value("attackSpeedBonus"),
        stack_bonus: value("stackBonus"),
        limit_bonus: value("maxStackBonus"),
        ..Water::default()
    })
}

fn lord_spell(item: &Value, key: &str) -> Result<Spell, String> {
    let name = key
        .split_once('_')
        .and_then(|(_, name)| name.strip_suffix("_tower"))
        .unwrap_or("");
    let v = |field: &str| number(item, field);
    let (id, values) = match name {
        "wave_of_malice" => (
            0,
            [
                v("damage"),
                v("range"),
                v("coneDegrees") * 0.5,
                v("knockback"),
                0.0,
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "demon_wings" => (
            1,
            [
                v("damage"),
                v("radius"),
                v("leapPower"),
                v("knockback"),
                0.0,
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "sky_breaker" => (
            2,
            [
                v("damage"),
                v("hitRadius"),
                v("dashDistance"),
                v("stunTicks"),
                v("liftPower"),
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "arcane_bombardment" => (
            3,
            [
                v("damage"),
                v("blastRadius"),
                v("projectileRange"),
                v("castDelayTicks"),
                v("jumpPower"),
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "demon_barrier" => (
            4,
            [
                0.0,
                v("shieldRatio"),
                v("shieldDurationTicks"),
                0.0,
                0.0,
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "hellfire_brand" => (
            5,
            [
                v("damage"),
                v("zoneRadius"),
                v("placementRange"),
                v("zoneDurationTicks"),
                v("tickIntervalTicks"),
                v("damageTakenBonus"),
                0.0,
                0.0,
                0.0,
            ],
        ),
        "soul_drain" => (
            6,
            [
                v("damage"),
                v("range"),
                v("width"),
                v("rootDurationTicks"),
                v("lifeStealRatio"),
                v("lifeStealCap"),
                0.0,
                0.0,
                0.0,
            ],
        ),
        "roar_of_dread" => (
            7,
            [
                v("damage"),
                v("radius"),
                v("dreadDurationTicks"),
                v("moveSpeedReduction"),
                v("knockback"),
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "grip_of_doom" => (
            8,
            [
                v("damage"),
                v("range"),
                v("explosionRadius"),
                v("executeHealthRatio"),
                v("missingHealthRatio"),
                v("explosionHealthRatio"),
                v("areaDamage"),
                v("killRefundTicks"),
                v("pullStrength"),
            ],
        ),
        "hell_guillotine" => (
            9,
            [
                v("damage"),
                v("radius"),
                v("range"),
                v("missingHealthDamageBonus"),
                0.0,
                0.0,
                0.0,
                0.0,
                0.0,
            ],
        ),
        "rift_cleave" => (
            10,
            [
                v("damage"),
                v("radius"),
                v("waveRadius"),
                v("waveSpacing"),
                v("waveCount"),
                v("waveIntervalTicks"),
                v("waveDamage"),
                0.0,
                0.0,
            ],
        ),
        "summon_fiend" => (
            11,
            [
                v("damage"),
                v("range"),
                v("healthRatio"),
                v("durationTicks"),
                v("attackRange"),
                v("attackIntervalTicks"),
                0.0,
                0.0,
                0.0,
            ],
        ),
        "abyss_vortex" => (
            12,
            [
                v("damage"),
                v("radius"),
                v("placementRange"),
                v("durationTicks"),
                v("damageIntervalTicks"),
                v("pullStrength"),
                0.0,
                0.0,
                0.0,
            ],
        ),
        _ => return Err(format!("unsupported demon lord spell {key}")),
    };
    Spell::decode(id, v("cooldownTicks") as u32, values)
        .ok_or_else(|| format!("bad spell config {key}"))
}

fn summon_tag(catalog: &Value, key: &str) -> Result<u32, String> {
    let summons = catalog["summons"].as_array().ok_or("missing summons")?;
    summons
        .iter()
        .position(|row| row["id"] == key)
        .map(|id| id as u32 + 1)
        .ok_or_else(|| format!("unknown income monster {key}"))
}

use semion_combat::queen::{self, Profile as Royal, Slot};
fn royal_card(text: &str) -> Result<u8, String> {
    let mut chars = text.chars();
    let suit = match chars.next() {
        Some('H') => 0,
        Some('D') => 1,
        Some('C') => 2,
        Some('S') => 3,
        _ => return Err(format!("invalid Queen face {text}")),
    };
    let rank = chars
        .as_str()
        .parse::<u8>()
        .ok()
        .filter(|rank| (1..=13).contains(rank))
        .ok_or(format!("invalid Queen rank {text}"))?;
    Ok(suit * 13 + rank)
}

fn queen_actor(key: &str) -> Result<Royal, String> {
    let adv = key.starts_with("adv_");
    let role = match key.strip_prefix("adv_").unwrap_or(key) {
        "queen" => 0,
        "queen_random_card_soldier" => 1,
        "queen_joker" => 5,
        _ => return Err(format!("{key} has no standalone skill model yet")),
    };
    Ok(Royal {
        role,
        adv,
        ..Default::default()
    })
}

/// Draw with replacement using the match seed. A supplied deck fixes the placement results.
fn court_board(
    catalog: &Value,
    board: &[Defender],
    deal: &[u8],
    tags: &[String],
    seed: u64,
    round: usize,
) -> Vec<Defender> {
    let mut prepared = board.to_vec();
    let cfg = &catalog["augmentRules"]["parameters"];
    let regular = &catalog["abilities"]["queen_global"];
    let alternate = &catalog["abilities"]["adv_queen_global"];
    let high = [
        "high_card",
        "one_pair",
        "two_pair",
        "three_of_a_kind",
        "straight",
        "flush",
        "full_house",
        "four_of_a_kind",
        "straight_flush",
        "royal_flush",
        "five_of_a_kind",
    ]
    .map(|s| number(regular, &format!("hand.{s}")));
    let low = std::array::from_fn(|i| number(alternate, &format!("low{}", i + 6)));
    let mut faces = vec![Slot::default(); board.len()];
    let mut next = 0;
    for (i, d) in board.iter().enumerate() {
        if let Some(p) = d.queen
            && !p.crown()
        {
            faces[i].face = deal
                .get(next)
                .copied()
                .unwrap_or_else(|| (mix(seed ^ (i as u64)) % 52) as u8 + 1);
            faces[i].joker = p.role == 5;
            next += 1;
        }
    }

    let mut totals = [0.0f64; 2];
    for adv in [false, true] {
        if !board
            .iter()
            .any(|d| d.queen.is_some_and(|p| p.adv == adv && p.crown()))
        {
            continue;
        }
        let mut start = 0;
        let is_card = |idx: usize| board[idx].queen.is_some_and(|p| p.adv == adv && !p.crown());
        let has_joker = board
            .iter()
            .any(|d| d.queen.is_some_and(|q| q.adv == adv && q.role == 5));
        while start < board.len() {
            if !is_card(start) {
                start += 1;
                continue;
            }
            let mut end = start + 1;
            while end < board.len() && is_card(end) {
                end += 1;
            }
            let score = queen::row(
                &mut faces[start..end],
                adv,
                high,
                low,
                number(alternate, "jokerBonusCap"),
            );
            if adv {
                totals[1] = totals[1].max(score);
            } else {
                totals[0] += score;
                for slot in &mut faces[start..end] {
                    slot.row_joker = has_joker;
                }
            }
            start = end;
        }
    }
    for (i, d) in prepared.iter_mut().enumerate() {
        let Some(p) = d.queen.as_mut() else {
            continue;
        };
        let g = if p.adv { alternate } else { regular };
        let rule = |key| number(g, key);
        let stats = &mut d.actor.stats;
        let has = |tag: &str| !p.adv && tags.iter().any(|v| v == tag);
        let card =
            |tag: &str, key: &str| number(&cfg[format!("semiontd:job_queen_towers_{tag}")], key);
        p.owner = if p.adv { 2 } else { 1 };
        p.shrink = rule("shrinkFactorPerPoint");
        p.stat_min = rule("minimumStatScale");
        p.visual_min = rule("minimumVisualScale");
        p.floor = rule("giantInitialExecutionHealth");
        p.trigger = rule("giantExecutionVisualShrink");
        p.accel_radius = rule("giantAccelerationRadius");
        p.memory = rule("giantAccelerationMemoryTicks") as u32;
        p.cost = rule("giantChargeTicks") as u32;
        p.speed = rule("giantSpeed");
        p.contact = rule("giantContactRadius");
        p.slow = rule("giantSlow");
        p.slow_ticks = rule("giantSlowTicks") as u32;
        p.cap = rule("giantGrowthTargetCapMultiplier");
        p.growth = rule("giantExecutionGrowthRatio");
        p.initial_execution = p.floor;
        p.minimum = 1;
        if p.crown() {
            p.period = stats.interval;
            p.points = rule("queenShrinkPoints");
            p.initial_poker = totals[usize::from(p.adv)].min(rule("queenPokerHealthBonusCap"));
            stats.health = (stats.health
                + round.saturating_sub(1) as f64 * rule("queenMaxHealthPerRound"))
                * (1. + p.initial_poker);
            if has("s") {
                p.transfer = card("s", "transferRatio");
                p.transfer_radius = card("s", "radius");
            }
            p.returning = has("p");
            p.min_x = 9.;
            p.max_x = 11.;
            p.min_z = -3.;
            p.max_z = 3.;
            continue;
        }
        let slot = faces[i];
        let suit = queen::suit(slot.face);
        p.role = suit + 1;
        let prefix = ["heart", "diamond", "club", "spade"][suit as usize];
        let spec = |field: &str| number(g, &format!("card.{prefix}.{field}"));
        stats.priority = spec("aggro");
        if !slot.joker {
            stats.health = spec("maxHealth");
            stats.range = spec("range");
            stats.interval = spec("intervalTicks") as u32;
        }
        p.period = stats.interval;
        p.bonus = slot.bonus;
        stats.health =
            queen::card_health(stats.health, p.bonus, rule("cardPokerFlatHealthBonusCap"));
        p.points = rule("cardShrinkPoints") * (1. + p.bonus);
        p.death = rule("cardDeathShrinkPoints") * (1. + p.bonus);
        p.death_radius = rule("cardDeathRadius");
        p.armor = (p.bonus
            + if suit == queen::CLUB {
                rule("clubDamageReduction")
            } else {
                0.
            })
        .min(rule("pokerDamageReductionCap"));
        p.heal = rule("heartHealAmount") * (1. + p.bonus);
        p.heal_radius = rule("heartHealRadius");
        p.heal_period = rule("heartHealIntervalTicks") as u32;
        let spade = suit == queen::SPADE;
        p.area = if spade {
            rule("spadeRadius")
        } else {
            rule("cardSplashRadius")
        };
        p.targets = if spade {
            rule("spadeExtraTargets")
        } else {
            rule("cardSplashExtraTargets")
        } as usize;
        if has("g1") {
            p.guard = card("g1", "attackSpeedBonus");
            p.guard_radius = card("g1", "radius");
        }
        if slot.row_joker && has("g2") {
            p.joker = card("g2", "attackSpeedBonus");
        }
    }
    prepared
}

use semion_combat::village::{self, Profile as Resident};

fn resident(catalog: &Value, id: &str) -> Result<Resident, String> {
    let adv = id.starts_with("villager_adv_");
    let key = id.strip_prefix("villager_adv_").unwrap_or(id);
    let ability = &catalog["abilities"][id];
    let get = |k: &str| ability[k].as_f64().unwrap_or(0.);
    let (role, family) = match key {
        "villager_splash_t1" => (village::BASIC, village::RANGED),
        "villager_splash_t2" => (village::SPLASH, village::RANGED),
        "villager_splash_t3" => (village::CLERIC, village::RANGED),
        "t1_golem_tower" => (village::BASIC, village::GOLEM),
        "t2_golem_tower" | "t3_golem_tower" => (village::THORN, village::GOLEM),
        "t1_cat_tower" => (village::BASIC, village::CAT),
        "t2_anti_tanker_cat_tower" | "t3_anti_tanker_cat_tower" => (village::HUNTER, village::CAT),
        "t2_lane_clear_cat_tower" | "t3_lane_clear_cat_tower" => (village::CLEAR, village::CAT),
        "t1_allay_tower" | "t2_allay_tower" => (village::HEAL, village::ALLAY),
        "t2_weapon_smith_tower" | "t3_weapon_smith_tower" => (village::SMITH, village::ALLAY),
        "t3_armorer_tower" => (village::ARMORER, village::ALLAY),
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    Ok(Resident {
        owner: u32::from(adv),
        role,
        family,
        advance: u32::from(adv),
        survival_cap: get("maxSurvivalStacks") as u32,
        survival_step: get(if role == village::THORN {
            "healthBonusPerSurvivedRound"
        } else {
            "bonusPerSurvivedRound"
        }) * if adv { 0.5 } else { 1. },
        splash: get("splashRadius") as f32 as f64,
        ratio: get("splashDamageRatio") as f32 as f64,
        every: get("extraAttackEvery") as u32,
        thorns: get("thornDamage"),
        thorn_radius: get("thornRadius") as f32 as f64,
        thorn_cd: get("thornCooldownTicks") as u32,
        heal: get("healAmount"),
        armor: get("damageReduction"),
        smith: get("weaponBuff"),
        radius: get("radius"),
        lockout: get("supportBlockTicks") as u32,
        duration: get("buffDurationTicks") as u32,
        nonwave: get("nonWaveBonus"),
        tank: get("tankBonus"),
        wave: get("waveBonus"),
        gain: get("stackDamage"),
        gain_cap: get("stackDamageCap"),
        burst: get("explosionRadius"),
        ..Default::default()
    })
}

#[derive(Default)]
struct VillageOptions {
    stacks: u32,
    xp: f64,
    reputation: f64,
    base: Vec<String>,
    advanced: Vec<String>,
}
fn village_board(catalog: &Value, board: &mut [Defender], data: &Value, opts: &VillageOptions) {
    let has = |tag: &str| opts.base.iter().any(|v| v == tag);
    let adv = |tag: &str| opts.advanced.iter().any(|v| v == tag);
    let cards = &catalog["augmentRules"]["parameters"];
    let card =
        |tag: &str, key: &str| number(&cards[format!("semiontd:job_villager_towers_{tag}")], key);
    let training = |tag: &str, key: &str| {
        number(
            &cards[format!("semiontd:job_villager_adv_towers_{tag}")],
            key,
        )
    };
    let mut giant = false;
    let mut seniors = Vec::new();
    for (idx, d) in board.iter_mut().enumerate() {
        let Some((id, p)) = &mut d.village else {
            continue;
        };
        let stats = &mut d.actor.stats;
        p.order = idx as u32;
        p.attack_radius = stats.range;
        p.base_period = stats.interval;
        p.support_period = stats.interval;
        p.survived = opts.stacks.min(p.survival_cap);
        if p.advance > 0 {
            let v = |k| number(data, k);
            let tier = if id.contains("t3") {
                3.
            } else if id.contains("t2") {
                2.
            } else {
                1.
            };
            p.experience_max = v("experienceMax");
            p.experience = opts.xp.min(p.experience_max);
            p.reputation = opts.reputation.min(v("reputationMax"));
            p.timed = v("effectDurationTicks") as u32;
            p.base_gain = village::experience(
                v("experiencePerTower"),
                tier,
                v("experiencePerTier"),
                if adv("g1") {
                    training("g1", "tierExperienceMultiplier")
                } else {
                    1.
                },
            );
            if adv("s") {
                p.mentor_ratio = training("s", "experienceRatio");
            }
            if adv("g2") {
                p.contest = training("g2", "intervalTicks") as u32;
                p.required = training("g2", "requiredKinds") as u32;
            }
            if adv("p") {
                p.graduate_count = training("p", "extraTargets") as usize;
                p.graduate_ratio = training("p", "damageRatio");
            }
            seniors.push((idx, *p));
        } else {
            if has("g1") && p.grows() {
                p.survived = p
                    .survived
                    .saturating_add(card("g1", "initialStacks") as u32)
                    .min(p.survival_cap);
                p.extra = p.survived.min(card("g1", "maxExtraAttacks") as u32);
            }
            if has("s") {
                p.inherit = card("s", "inheritRatio");
                p.inherit_cap = card("s", "capMultiplier") as u32;
            }
            if has("g2") {
                p.burst += card("g2", "radiusBonus");
                p.chain_depth = card("g2", "maxChainDepth").ceil() as u32;
            }
            if has("p") && !giant && id == "t3_golem_tower" {
                giant = true;
                p.pulse = card("p", "intervalTicks").ceil() as u32;
                p.pulse_radius = card("p", "radius");
                p.pulse_ratio = card("p", "healthDamageRatio");
                p.pulse_count = card("p", "maxTargets") as usize;
            }
        }
        if p.role == village::THORN {
            stats.health *= 1. + p.survival(0);
            if p.pulse > 0 {
                stats.health *= 1. + card("p", "maxHealthBonus");
            }
        }
    }

    let progress = seniors.iter().map(|&(_, p)| p).collect::<Vec<_>>();
    for ((idx, _), experience) in seniors.into_iter().zip(village::gains(&progress)) {
        let d = &mut board[idx];
        let (name, p) = d.village.as_mut().unwrap();
        let buffs = &data["buffs"][name.as_str()];
        let stats = &mut d.actor.stats;
        p.experience = experience;
        p.graduate_range = 32.;
        let get = |k: &str| buffs[k].as_f64().unwrap_or(0.);
        let bonus = |value, k: &str, kind: &str| {
            village::bonus(
                value,
                buffs[format!("{k}Interval")].as_f64().unwrap_or(1.),
                get(k),
                number(data, kind),
            )
        };
        let xp = |k| bonus(experience, k, "experienceBuffCap");
        let rep = |k| bonus(p.reputation, k, "reputationBuffCap");
        p.power = rep("reputationDamagePerPoint");
        p.attack_speed = rep("reputationAttackSpeedPerPoint");
        p.defense = rep("reputationDamageReductionPerPoint");
        let mut hp = rep("reputationHealthPerPoint");
        match p.family {
            village::RANGED => {
                p.power += xp("rangedDamagePerExperience");
                p.attack_speed += xp("rangedAttackSpeedPerExperience");
            }
            village::GOLEM => {
                hp += xp("golemHealthPerExperience");
                p.defense += xp("golemDamageReductionPerExperience");
            }
            village::CAT => {
                p.power += xp("catDamagePerExperience");
                p.attack_speed += xp("catAttackSpeedPerExperience");
                if p.role == village::HUNTER {
                    p.income_power = xp("catIncomeDamagePerExperience");
                }
                if p.role == village::CLEAR {
                    p.wave_power = xp("catWaveDamagePerExperience");
                }
            }
            village::ALLAY => {
                p.heal *= 1. + xp("allayHealAmountPerExperience");
                let reduction = xp("allayIntervalReductionPerExperience");
                let min = if p.role == village::SMITH { 1. } else { 20. };
                p.support_period = village::reduced(p.support_period.into(), reduction, min) as u32;
                p.lockout = village::reduced(p.lockout.into(), reduction, min) as u32;
            }
            _ => unreachable!("compiled role"),
        }
        stats.health *= 1. + hp;
    }
}

fn frost_config(catalog: &Value, key: &str) -> Result<semion_combat::frost::Profile, String> {
    use semion_combat::frost::{Profile as Cooling, Role};
    let role = match key {
        "frost_ice_vanguard" | "frost_sturdy_ice_vanguard" => Role::Vanguard,
        "frost_dongtae" => Role::Dongtae,
        "frost_frozen_dumpling_t1" | "frost_frozen_dumpling_t2" | "frost_frozen_dumpling_t3" => {
            Role::Dumpling
        }
        "frost_ice_breaker_t1" | "frost_ice_breaker_t2" => Role::Breaker,
        "frost_ice_breaker_t3" => Role::Heater,
        "frost_icebox_t1" | "frost_icebox_t2" | "frost_icebox_t3" => Role::Icebox,
        "frost_emission_cooling_device" | "frost_emission_cooling_device_expanded" => {
            Role::Emission
        }
        "frost_eruption_cooling_device" => Role::Eruption,
        "frost_eruption_cooling_device_expanded" => Role::ExpandedEruption,
        _ => return Err(format!("{key} has no standalone skill model yet")),
    };
    let rules = &catalog["abilities"]["frost_global"];
    let g = |k| number(rules, k);
    let ability = &catalog["abilities"][key];
    let mut p = Cooling {
        role,
        direction: [1., 0.],
        threshold: g("chillThreshold"),
        chill: g("chillPerHit"),
        emission: g("chillPerHit"),
        refrigerant_damage: g("refrigerantDamageReduction"),
        refrigerant_speed: g("refrigerantAttackSpeedReduction"),
        thaw: g("thawMaxHealthDamage"),
        counts: ["firstThreshold", "secondThreshold", "thirdThreshold"].map(|k| g(k) as usize),
        area_bonus: g("frozenFoodSplashRadiusBonusAt6"),
        extras: g("frozenFoodRefrigerantBonusAttacks") as u32,
        fully_frozen: g("fullyFrozenDamageReduction"),
        freeze_duration: g("fullyFrozenDurationTicks") as u32,
        freeze_radius: g("fullyFrozenChillRadius"),
        advance: g("healerCoolingAdvanceTicks") as u32,
        heal_boost: g("healerRefrigerantPulseMultiplier"),
        stack_cap: g("eruptionMaxStacks") as u32,
        stacks: [3, 6, 9].map(|n| number(rules, &format!("eruptionStacksAt{n}")) as u32),
        own_damage: g("eruptionOwnDamageReductionPerStack"),
        own_speed: g("eruptionOwnAttackSpeedReductionPerStack"),
        ally_damage: g("eruptionAllyDamageReductionPerStack"),
        ally_speed: g("eruptionAllyAttackSpeedReductionPerStack"),
        aura_ticks: g("eruptionAuraDurationTicks") as u32,
        aura_period: g("eruptionAuraRefreshTicks") as u32,
        need: g("fullOperationRequiredActivations") as u32,
        family_cap: g("fullOperationMaxActivationsPerFamily") as u32,
        charge: g("fullOperationEruptionChill"),
        duration: g("fullOperationDurationTicks") as u32,
        defense: g("fullOperationDamageReduction"),
        fixed: g("fullOperationFixedAttackDamage"),
        pulse_period: g("fullOperationChillIntervalTicks") as u32,
        pulse_chill: g("fullOperationChillPerPulse"),
        pulse_radius: g("fullOperationAreaRadius"),
        ..Cooling::default()
    };
    match role {
        Role::Emission => {
            p.range = number(ability, "waveRange").max(0.01);
            p.width = number(ability, "waveWidth").max(0.01);
        }
        Role::Dongtae | Role::Vanguard => {
            p.reduction = [3, 6, 9].map(|n| number(ability, &format!("damageReductionAt{n}")));
        }
        Role::Icebox => {
            p.reduction = [3, 6, 9].map(|n| number(rules, &format!("healerDamageReductionAt{n}")));
            p.heal = number(ability, "healAmount");
            p.heal_radius = number(ability, "healRadius");
            p.heal_duration = number(ability, "damageReductionTicks") as u32;
            p.heal_period = number(ability, "healIntervalTicks") as u32;
        }
        Role::Breaker | Role::Heater | Role::Dumpling => {
            p.radius = number(ability, "splashRadius");
            if role == Role::Dumpling {
                p.flat = number(ability, "frozenFoodDamageBonusAt3");
                p.income_bonus = number(ability, "frozenFoodIncomeDamageBonusAt9");
            }
        }
        Role::Eruption | Role::ExpandedEruption => {}
    }
    Ok(p)
}

fn frost_cards(catalog: &Value, board: &mut [Defender], tags: &[String], auto: bool) {
    for slot in board {
        let Some(p) = &mut slot.frost else {
            continue;
        };
        slot.full_operation = auto;
        for tag in tags {
            let card = &catalog["augmentRules"]["parameters"][format!("semiontd:job_frost_{tag}")];
            let value = |k| number(card, k);
            match tag.as_str() {
                "s" => {
                    p.ice_ticks = value("durationTicks") as u32;
                    p.ice_radius = value("radius");
                    p.ice_slow = value("slow");
                }
                "g1" => p.emission *= value("chillMultiplier"),
                "g2" => {
                    p.thaw_cooldown = value("cooldownTicks") as u32;
                    p.thaw_ratio = value("damageRatio");
                    p.thaw_radius = value("radius");
                    p.thaw_targets = value("maxTargets") as usize;
                }
                "p" => {
                    p.age_period = value("intervalTicks") as u32;
                    p.age_chill = value("chill");
                    p.age_radius = value("radius");
                    p.age_sources = value("maxSources") as usize;
                    p.age_targets = value("maxTargets") as usize;
                    p.stun = value("stunTicks") as u32;
                    p.stun_cooldown = value("stunCooldownTicks") as u32;
                }
                _ => unreachable!("validated card"),
            }
        }
    }
}

fn mage_config(catalog: &Value, key: &str) -> Result<semion_combat::mage::Profile, String> {
    use semion_combat::mage::{Profile as Mage, Role};
    let config = &catalog["abilities"]["mage_global"];
    let number_at = |key: &str| number(config, key);
    let mut p = Mage {
        capacity: number_at("manaCapacity") as i32,
        core_loss: number_at("coreBreakManaLossRatio"),
        prophecy: number_at("prophecyReward") as i32,
        retry: number_at("manaRetryTicks") as u32,
        mana_bonus: number_at("manaDamageBonusAtCapacity"),
        maximum: number_at("maxSpellDamageMultiplier"),
        amplification: number_at("amplificationBonus"),
        support_radius: number_at("supportRadius"),
        barrier: number_at("rangedBarrierReduction"),
        ranks: [
            number_at("intermediateCasts") as u32,
            number_at("archmageCasts") as u32,
        ],
        rank_bonus: [
            number_at("intermediateDamageMultiplier"),
            number_at("archmageDamageMultiplier"),
        ],
        natural: number_at("idleWizardMana") as i32,
        ..Mage::default()
    };
    p.role = match key {
        "mage_core" => {
            p.natural = number_at("coreMana") as i32;
            Role::Core
        }
        "mage_wizard" => Role::Wizard,
        "mage_prophet" => {
            p.natural = number_at("prophetMana") as i32;
            Role::Prophet
        }
        _ if key.starts_with("mage_prophecy_") => {
            p.prediction = summon_tag(catalog, &key["mage_prophecy_".len()..])?;
            p.natural = number_at("prophetMana") as i32;
            Role::Prophet
        }
        "mage_spell_mana_missile" => {
            p.damage[0] = number_at("missileDamage");
            p.cap = number_at("missileCount") as usize;
            p.ticks = number_at("missileIntervalTicks") as u32;
            Role::Missile
        }
        "mage_spell_wind_cutter" => {
            p.damage[0] = number_at("windCutterDamage");
            p.radius = number_at("windCutterWidth");
            p.cap = number_at("windCutterMaxTargets") as usize;
            Role::Wind
        }
        "mage_spell_mana_bomb" => {
            p.damage[0] = number_at("manaBombDamage");
            p.radius = number_at("manaBombRadius");
            p.cap = number_at("manaBombMaxTargets") as usize;
            p.ticks = number_at("manaBombDelayTicks") as u32;
            Role::Bomb
        }
        "mage_spell_chain_lightning" => {
            for (i, d) in p.damage.iter_mut().enumerate() {
                *d = number_at(&format!("chainDamage{}", i + 1));
            }
            p.radius = number_at("chainJumpRange");
            Role::Chain
        }
        "mage_spell_frost_wave" => {
            p.damage[0] = number_at("frostWaveDamage");
            p.radius = number_at("frostWaveRadius");
            p.cap = number_at("frostWaveMaxTargets") as usize;
            p.ticks = number_at("frostWaveDurationTicks") as u32;
            p.slow = number_at("frostWaveSlow");
            Role::Frost
        }
        "mage_spell_dimensional_collapse" => {
            p.damage[0] = number_at("collapseDamage");
            p.radius = number_at("collapseRadius");
            p.ticks = number_at("collapseDelayTicks") as u32;
            Role::Collapse
        }
        "mage_spell_magic_amplification" => Role::Amplification,
        "mage_spell_projectile_barrier" => Role::Barrier,
        _ => return Err(format!("unknown mage role {key}")),
    };
    if let Some(name) = key.strip_prefix("mage_spell_") {
        p.range = number_at(&format!("{name}Range"));
        p.cost = number_at(&format!("{name}ManaCost")) as i32;
        p.cooldown = number_at(&format!("{name}CooldownTicks")) as u32;
    }
    Ok(p)
}

fn mage_cards(
    catalog: &Value,
    board: &mut [Defender],
    tags: &[String],
    mana: Option<i32>,
) -> Result<(), String> {
    let cfg = &catalog["augmentRules"]["parameters"];
    for slot in board {
        let Some(p) = &mut slot.mage else {
            continue;
        };
        for tag in tags {
            let card = &cfg[format!("semiontd:job_mage_towers_{tag}")];
            match tag.as_str() {
                "s" => p.refund = number(card, "refundRatio"),
                "g1" => {
                    p.flood = true;
                    p.production = number(card, "productionMultiplier");
                    slot.initial_mana = slot
                        .initial_mana
                        .saturating_add(number(card, "initialMana") as i32);
                }
                "g2" => {
                    p.repeat_every = (number(card, "castInterval") as u32).max(1);
                    p.repeat_ratio = number(card, "damageRatio");
                }
                "p" => {
                    p.wide_cost = number(card, "manaCost") as i32;
                    p.wide_cap = number(card, "maxTargets") as usize;
                }
                _ => return Err(format!("unknown Mage card {tag}")),
            }
        }
        slot.initial_mana = mana.unwrap_or(slot.initial_mana).min(p.capacity);
    }
    Ok(())
}

#[derive(Clone, Copy)]
enum Advanced {
    Animal(Pack),
    Undead(Legacy),
}
#[derive(Debug, Default)]
struct AdvancedOptions {
    fallen: Option<u32>,
    fox_gain: Option<f64>,
    legacy: Option<[f64; 4]>,
}

fn parse_legacy(input: &str) -> Result<[f64; 4], String> {
    let mut parts = input.split(',').map(str::trim);
    let mut values = [0.; 4];
    for slot in &mut values {
        *slot = parts
            .next()
            .and_then(|p| p.parse::<f64>().ok())
            .filter(|n| n.is_finite() && *n >= 0.)
            .ok_or("expected four finite nonnegative legacy values")?;
    }
    if parts.next().is_some() {
        return Err("too many legacy values".into());
    }
    Ok(values)
}

impl AdvancedOptions {
    fn configure(&self, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let (mut animal, mut fox, mut recipient) = (false, false, false);
        for tower in sides.iter_mut().flatten() {
            match &mut tower.advanced {
                Some(Advanced::Animal(p)) => {
                    animal = true;
                    p.initial_losses = self.fallen.unwrap_or_default();
                    if p.kind == advanced::FOX {
                        fox = true;
                        p.initial_gain = self.fox_gain.unwrap_or_default();
                    }
                }
                Some(Advanced::Undead(p)) if p.recipient() => {
                    recipient = true;
                    if let Some([attack, hp, horse, drowned]) = self.legacy {
                        p.previous = match p.kind {
                            advanced::DROWNED => [attack, 0., 0., drowned],
                            advanced::ZOMBIE => [attack, hp, 0., drowned],
                            _ => [0., hp, horse, 0.],
                        };
                    }
                }
                _ => {}
            }
        }
        if self.fallen.is_some_and(|n| !animal || n > u32::MAX - 128) {
            return Err("--fallen-pack requires ADV animals and a valid loss count".into());
        }
        if self
            .fox_gain
            .is_some_and(|n| !fox || !n.is_finite() || n < 0.)
        {
            return Err("--fox-gain requires an ADV fox and finite nonnegative damage".into());
        }
        if self.legacy.is_some() && !recipient {
            return Err("--legacy requires an ADV zombie or horse".into());
        }
        Ok(())
    }
}

#[derive(Clone, Copy)]
struct RivalDef {
    rival: fox::Rival,
    health_rate: f64,
    damage_rate: f64,
    armor_interval: i32,
}

#[derive(Clone, Copy, Default)]
struct Development {
    profile: developer::Profile,
    stall_chance: f64,
    stall_ticks: u32,
    null_chance: f64,
    instability: u32,
    patch_scale: f64,
    hotfix_scale: f64,
}

#[derive(Clone, Copy)]
struct Mechanism {
    profile: engineer::Profile,
    x: i32,
    z: i32,
}

#[derive(Clone)]
struct Plant {
    profile: plant::Profile,
    radius: i32,
    x: i32,
    z: i32,
    tiles: Vec<(i32, i32, u32)>,
}

fn plant_profile(catalog: &Value, key: &str) -> Result<Plant, String> {
    let (role, soil) = if key == "plant_gardener" {
        (plant::GARDENER, 0)
    } else {
        let (tier, kind) = key
            .strip_suffix("_tower")
            .and_then(|s| s.split_once('_'))
            .ok_or("unknown plant")?;
        if !matches!(tier, "t1" | "t2" | "t3" | "t4") || tier == "t4" && kind != "panda" {
            return Err(format!("invalid plant tier {tier}"));
        }
        match kind {
            "oak_seed" => (plant::TERRAFORM, plant::MEADOW),
            "dry_grass_seed" => (plant::TERRAFORM, plant::DESERT),
            "mushroom_spore" => (plant::TERRAFORM, plant::MYCELIUM),
            "spruce_seed" => (plant::TERRAFORM, plant::PODZOL),
            "meadow" | "meadow_nova" => (plant::FLOWER, plant::MEADOW),
            "desert" => (plant::FLOWER, plant::DESERT),
            "podzol" | "podzol_lilac" | "podzol_rose" | "podzol_pitcher" => {
                (plant::FLOWER, plant::PODZOL)
            }
            "panda" => (plant::PANDA, 0),
            "mycelium" => (plant::MINE, plant::MYCELIUM),
            _ => return Err(format!("unknown plant {kind}")),
        }
    };
    let abilities = &catalog["abilities"];
    let a = &abilities[key];
    if !a.is_object() || !abilities["plant_global"].is_object() {
        return Err(format!("missing plant stats {key}"));
    }
    let g = |k: &str| number(&abilities["plant_global"], k);
    let meadow = |k: &str| number(&abilities["plant_soil_meadow"], k);
    let podzol = |k: &str| number(&abilities["plant_soil_podzol"], k);
    let sand = |k: &str| number(&abilities["plant_soil_desert"], k);
    let spores = |k: &str| number(&abilities["plant_soil_mycelium"], k);
    let v = |k: &str| a[k].as_f64().unwrap_or(0.);
    let radius = v("terraformRadius").round() as i32;
    if !(0..=128).contains(&radius) {
        return Err("plant radius out of range".into());
    }
    let profile = plant::Profile {
        role,
        owner: 1,
        soil,
        dash_ticks: 32,
        power: a["soilPower"].as_f64().unwrap_or(1.).max(0.),
        bloom_rate: g("bloomDamagePerTile"),
        bloom_cap: g("bloomDamageCap"),
        hp_per: meadow("maxHealthGrowthPerRound"),
        hp_cap: meadow("maxHealthGrowthCap"),
        hp_share: meadow("growthShareRatio"),
        hp_share_cap: meadow("growthShareCap"),
        damage_per: podzol("damageGrowthPerRound"),
        damage_cap: podzol("damageGrowthCap"),
        damage_share: podzol("growthShareRatio"),
        damage_share_cap: podzol("growthShareCap"),
        speed: podzol("attackSpeedBonus"),
        range_gain: podzol("rangeBonus"),
        heal: meadow("healPercentPerPulse"),
        heal_radius: meadow("supportRadius"),
        window: g("soilPulseIntervalTicks").round().max(1.) as u32,
        overlap: g("meadowHealOverlapReduction"),
        thorn: sand("thornReflectRatio"),
        aura: sand("auraRadius"),
        fatigue: sand("attackSpeedReduction"),
        aura_time: sand("debuffDurationTicks").round() as u32,
        environment: g("environmentTickIntervalTicks").round().max(1.) as u32,
        burn_rate: sand("maxHealthDamagePerSecondPerTile"),
        burn_cap: sand("maxHealthDamagePerSecondCap"),
        frail_rate: spores("damageTakenBonusPerTile"),
        frail_cap: spores("damageTakenBonusCap"),
        weak: spores("environmentWeakness"),
        slow: spores("environmentMoveSpeedReduction"),
        slow_time: spores("environmentDurationTicks").round() as u32,
        desert_speed: sand("environmentAttackSpeedReduction"),
        desert_time: sand("environmentDurationTicks").round() as u32,
        limit: 1,
        meadow_window: meadow("supportDurationTicks").round() as u32,
        podzol_window: podzol("supportDurationTicks").round() as u32,
        crit: v("critChance"),
        multiplier: v("critMultiplier"),
        special: v("superCritChance"),
        super_rate: v("superCritMultiplier"),
        splash: v("splashDamageRatio"),
        splash_radius: v("splashRadius"),
        cone: v("splashConeDegrees"),
        missing: v("splashMissingHealthRatio"),
        snare: v("snareMoveSpeedReduction"),
        snare_time: v("snareDurationTicks").round() as u32,
        nova: v("novaDamageRatio"),
        nova_radius: v("novaRadius"),
        trigger: v("triggerRadius"),
        check: v("triggerIntervalTicks").round() as u32,
        delay: v("fuseTicks").round() as u32,
        blast: v("explosionRadius"),
        blast_rate: v("explosionDamageMultiplier"),
        blast_hp: v("explosionHealthRatio"),
        disable: v("explosionDisableTicks").round() as u32,
        blast_slow: v("explosionMoveSpeedReduction"),
        distance: v("chargeDistance"),
        dash_rate: v("chargeHealthRatio"),
        hit_radius: v("chargeHitRadius"),
        push: v("chargeKnockback"),
        dash_time: v("chargeDebuffTicks").round() as u32,
        dash_speed: v("chargeAttackSpeedReduction"),
        dash_range: v("chargeRangeReduction"),
        dash_delay: v("chargeIntervalTicks").round() as u32,
        skill_range: v("skillRange"),
        width: v("lineWidth"),
        line: v("lineSplashRatio"),
        ..Default::default()
    };
    Ok(Plant {
        profile,
        radius,
        x: 0,
        z: 0,
        tiles: vec![],
    })
}

#[derive(Debug, Default)]
struct PlantOptions {
    cards: Vec<String>,
    growth: Option<u32>,
    tree: Option<usize>,
    skills: Option<[u32; 3]>,
    grid: Vec<(i32, i32)>,
}
impl PlantOptions {
    fn setting(&mut self, flag: &str, value: &str) -> Result<(), String> {
        match flag {
            "--plant-skills" if self.skills.is_none() => {
                let levels = value
                    .split(',')
                    .map(|v| {
                        v.parse::<u32>()
                            .ok()
                            .filter(|n| (1..=3).contains(n))
                            .ok_or("expected gardener levels 1..3")
                    })
                    .collect::<Result<Vec<_>, _>>()?;
                self.skills = Some(
                    levels
                        .try_into()
                        .map_err(|_| "expected heal,dominate,drain levels")?,
                );
            }
            "--plant-growth" if self.growth.is_none() => {
                self.growth = Some(
                    value
                        .parse::<u32>()
                        .ok()
                        .filter(|v| *v <= i32::MAX as u32)
                        .ok_or("invalid plant growth rounds")?,
                );
            }
            "--plant-tree" if self.tree.is_none() => {
                self.tree = Some(
                    value
                        .parse::<usize>()
                        .ok()
                        .filter(|i| *i > 0)
                        .ok_or("plant tree index starts at 1")?
                        - 1,
                );
            }
            "--plant-grid" if self.grid.is_empty() => {
                let mut points = Vec::new();
                for pair in value.split(',') {
                    let (x, z) = pair.split_once(':').ok_or("expected plant x:z")?;
                    let parse = |s: &str| {
                        s.parse::<i32>()
                            .ok()
                            .filter(|n| (-512..=512).contains(n))
                            .ok_or("invalid plant coordinate")
                    };
                    let point = (parse(x)?, parse(z)?);
                    if points.contains(&point) {
                        return Err("overlapping plants".into());
                    }
                    points.push(point);
                }
                self.grid = points;
            }
            _ => return Err(format!("invalid or duplicate {flag}")),
        }
        Ok(())
    }
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let has = |tag: &str| self.cards.iter().any(|v| v == tag);
        if self.tree.is_some() && !has("p") {
            return Err("plant tree requires card p".into());
        }
        let param = |tag: &str, key: &str| {
            catalog["augmentRules"]["parameters"][format!("semiontd:job_plant_towers_{tag}")][key]
                .as_f64()
                .ok_or_else(|| format!("missing plant {tag} parameter {key}"))
        };
        let mut seen = false;
        let mut gardener = false;
        for side in sides {
            let mut board: Vec<_> = side.iter_mut().filter(|d| d.plant.is_some()).collect();
            if board.is_empty() {
                continue;
            }
            seen = true;
            if !self.grid.is_empty() && self.grid.len() != board.len() {
                return Err("plant grid must specify each plant".into());
            }
            let n = board.len();
            // A seed occupies its centre. The first terraformer to claim a column keeps it.
            let mut cells = std::collections::BTreeMap::new();
            let mut tree = None;
            for (i, d) in board.iter_mut().enumerate() {
                let t = d.plant.as_mut().unwrap();
                (t.x, t.z) = self
                    .grid
                    .get(i)
                    .copied()
                    .unwrap_or((0, i as i32 - n as i32 / 2));
                if t.profile.role == plant::TERRAFORM {
                    if has("p") && self.tree.map_or(tree.is_none(), |v| v == i) {
                        tree = Some((t.x, t.z));
                    }
                    for x in t.x - t.radius..=t.x + t.radius {
                        for z in t.z - t.radius..=t.z + t.radius {
                            if let std::collections::btree_map::Entry::Vacant(cell) =
                                cells.entry((x, z))
                            {
                                cell.insert(t.profile.soil);
                                t.tiles.push((x, z, t.profile.soil));
                            }
                        }
                    }
                }
            }
            if has("p") && tree.is_none() {
                return Err("plant tree must name a terraformer".into());
            }
            for d in board {
                let t = d.plant.as_mut().unwrap();
                let p = &mut t.profile;
                if has("s") {
                    p.root_time = param("s", "stunTicks")? as u32;
                }
                if has("g2") && p.role == plant::MINE {
                    p.limit = param("g2", "explosions")? as u32;
                    p.rearm = param("g2", "rearmTicks")? as u32;
                    p.repeat = param("g2", "repeatDamageRatio")?;
                }
                let mut under_tree = false;
                if let Some((x, z)) = tree
                    && p.role != plant::TERRAFORM
                    && plant::square(f64::from(t.x - x)) + plant::square(f64::from(t.z - z))
                        <= plant::square(param("p", "radius")?)
                {
                    under_tree = true;
                    p.tree = param("p", "statBonus")?;
                }
                if matches!(p.role, plant::FLOWER | plant::MINE)
                    && !under_tree
                    && cells.get(&(t.x, t.z)) != Some(&p.soil)
                {
                    // Standalone probes may place a tower on a bare tile; no soil bonus applies.
                    p.soil = 0;
                }
                p.rounds = self.growth.unwrap_or_default();
                if has("g1")
                    && matches!(p.role, plant::FLOWER | plant::MINE)
                    && matches!(p.soil, plant::MEADOW | plant::PODZOL)
                {
                    p.rounds = p.rounds.saturating_add(param("g1", "growthRounds")? as u32);
                }
                if p.role == plant::GARDENER {
                    gardener = true;
                    let [heal, dominate, drain] = self.skills.unwrap_or([1, 1, 1]);
                    let skill = |key: &str, lvl: u32| {
                        number(
                            &catalog["abilities"]["plant_gardener"],
                            &format!("{key}_{lvl}"),
                        )
                    };
                    p.field = skill("healRadius", heal);
                    p.regen = skill("healPerSecond", heal);
                    p.field_time = skill("healDurationTicks", heal) as u32;
                    p.field_delay = skill("healCooldownTicks", heal) as u32;
                    p.charm_radius = skill("dominatePulseRadius", dominate);
                    p.charm = skill("dominatePulseRatio", dominate);
                    p.charm_time = skill("dominateDurationTicks", dominate) as u32;
                    p.charm_delay = skill("dominateCooldownTicks", dominate) as u32;
                    p.drain = skill("drainDamageRatio", drain);
                    p.drain_radius = skill("drainRadius", drain);
                    p.drain_heal = skill("drainHealRatio", drain);
                    p.drain_delay = skill("drainCooldownTicks", drain) as u32;
                    p.skill_range = p.skill_range.max(d.actor.stats.range);
                }
                if p.role == plant::PANDA {
                    d.actor.stats.speed = 0.23;
                }
                p.effect_base = d.actor.stats.health;
                d.actor.stats.health = p.health(p.effect_base);
            }
        }
        if !seen && (!self.cards.is_empty() || self.growth.is_some() || !self.grid.is_empty()) {
            return Err("plant settings require plants".into());
        }
        if !gardener && self.skills.is_some() {
            return Err("plant skills require a gardener".into());
        }
        Ok(())
    }
}

fn hero_profile(catalog: &Value, key: &str) -> Result<hero::Profile, String> {
    let (role, level) = if key == "hero_party_hero" {
        (hero::HERO, 0)
    } else {
        let (name, tier) = key
            .strip_prefix("hero_party_")
            .and_then(|s| s.rsplit_once('_'))
            .ok_or("unknown party member")?;
        let level = tier
            .parse::<u32>()
            .ok()
            .filter(|t| (1..=4).contains(t))
            .ok_or("invalid companion tier")?;
        let role = match name {
            "knight" => hero::KNIGHT,
            "archer" => hero::ARCHER,
            "mage" => hero::MAGE,
            "priest" => hero::PRIEST,
            "rogue" => hero::ROGUE,
            "bard" => hero::BARD,
            _ => return Err(format!("unknown companion {name}")),
        };
        (role, level)
    };
    let a = &catalog["abilities"][key];
    let global = &catalog["abilities"]["hero_party_global"];
    if !a.is_object() || !global.is_object() {
        return Err(format!("missing party stats for {key}"));
    }
    let g = |k: &str| number(global, k);
    let v = |k: &str| a[k].as_f64().unwrap_or_default();
    Ok(hero::Profile {
        role,
        level,
        owner: 1,
        direction_x: 1.,
        magic: matches!(role, hero::MAGE | hero::PRIEST | hero::BARD),
        damage_gain: g("adventureDamagePerPoint"),
        heal_gain: g("adventureHealingPerPoint"),
        hp_gain: g("adventureHealthPerPoint"),
        focus: g("focusFireDamageReductionPerExtraAttacker"),
        focus_cap: g("focusFireDamageReductionCap"),
        guard: v("damageReduction"),
        bash_every: v("shieldBashEvery").round() as u32,
        bash: v("shieldBashSlow"),
        bash_time: v("shieldBashDurationTicks").round() as u32,
        shield_radius: v("guardRadius"),
        shield: v("guardDamageReduction"),
        shield_time: v("guardDurationTicks").round() as u32,
        boss: v("bossDamageBonus"),
        income: v("incomeDamageBonus"),
        pierce_every: v("pierceEvery").round() as u32,
        pierce: v("pierceDamageRatio"),
        mark: v("markDamageBonus"),
        mark_time: v("markDurationTicks").round() as u32,
        splash: v("splashDamageRatio"),
        splash_radius: v("splashRadius"),
        slow: v("splashSlow"),
        slow_time: v("splashSlowDurationTicks").round() as u32,
        empower_every: v("empoweredEvery").round() as u32,
        empower: v("empoweredSplashMultiplier"),
        extend: v("empoweredRadiusBonus"),
        heal: v("healAmount"),
        heal_every: v("healIntervalTicks").round() as u32,
        heal_guard: v("healGuardReduction"),
        heal_time: v("healGuardDurationTicks").round() as u32,
        second: v("secondTargetRatio"),
        threshold: v("executeThreshold"),
        execute: v("executeDamageBonus"),
        combo_every: v("comboEvery").round() as u32,
        combo: v("comboDamageRatio"),
        haste: v("killAttackSpeedBonus"),
        haste_time: v("killAttackSpeedDurationTicks").round() as u32,
        aura: v("auraRadius"),
        speed: v("attackSpeedBonus"),
        song: v("damageBonus"),
        encore_every: v("encoreEveryPulses").round() as u32,
        encore_speed: v("encoreAttackSpeedBonus"),
        encore_damage: v("encoreDamageBonus"),
        encore_time: v("encoreDurationTicks").round() as u32,
        ..Default::default()
    })
}

#[derive(Debug, Default)]
struct HeroOptions {
    cards: Vec<String>,
    weapon: Option<(&'static str, u32, u32)>,
    armor: Option<u32>,
    points: Option<u32>,
}
impl HeroOptions {
    fn setting(&mut self, flag: &str, value: &str) -> Result<(), String> {
        let parse = |s: &str, max: u32| {
            s.parse::<u32>()
                .ok()
                .filter(|n| *n <= max)
                .ok_or_else(|| format!("expected 0..{max} for {flag}"))
        };
        match flag {
            "--hero-weapon" if self.weapon.is_none() => {
                let (name, lvl) = value.split_once(',').ok_or("expected weapon,level")?;
                let (key, id) = match name {
                    "sword" => ("sword", hero::SWORD),
                    "greatsword" => ("greatsword", hero::GREATSWORD),
                    "longbow" => ("longbow", hero::LONGBOW),
                    "staff" => ("staff", hero::STAFF),
                    "tome" => ("tome", hero::TOME),
                    _ => return Err(format!("unknown hero weapon {name}")),
                };
                self.weapon = Some((key, id, parse(lvl, 5)?));
            }
            "--hero-armor" if self.armor.is_none() => self.armor = Some(parse(value, 5)?),
            "--hero-points" if self.points.is_none() => {
                self.points = Some(parse(value, i32::MAX as u32)?)
            }
            _ => return Err(format!("invalid or duplicate {flag}")),
        }
        Ok(())
    }
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let (key, weapon, level) = self.weapon.unwrap_or(("sword", hero::SWORD, 0));
        let armor = self.armor.unwrap_or_default();
        let mut seen = false;
        let mut leader = false;
        for d in sides.iter_mut().flatten() {
            let Some(p) = &mut d.hero else { continue };
            seen = true;
            let global = &catalog["abilities"]["hero_party_global"];
            let g = |k: &str| number(global, k);
            p.points = self.points.unwrap_or_default();
            if armor != 0 {
                p.armor_hp = g(&format!("armorHealth{armor}")).max(0.);
                p.armor_guard = g(&format!("armorReduction{armor}")).clamp(0., 1.);
            }
            if p.role == hero::HERO {
                leader = true;
                let stats = &catalog["abilities"][format!("hero_party_weapon_{key}")];
                if !stats.is_object() {
                    return Err(format!("missing weapon {key}"));
                }
                let w = |k: &str| number(stats, k);
                p.level = level;
                p.weapon = weapon;
                p.magic = matches!(weapon, hero::STAFF | hero::TOME);
                p.weapon_damage = w("damage");
                p.skill = level;
                p.rate = if level == 0 {
                    1.
                } else {
                    g(&format!("weaponMultiplier{level}"))
                };
                p.strength = 1.;
                p.maximum = w("maxHealthMultiplier");
                p.range = w("range");
                p.priority = w("aggroPriority").round();
                p.legend = 1.;
                p.period = hero::interval(
                    w("attackIntervalTicks").round() as i32,
                    level as i32 * g("weaponAttackIntervalReductionPerLevel").round() as i32,
                ) as u32;
                p.income_bonus = stats["incomeDamageBonus"].as_f64().unwrap_or(0.35);
                for tag in &self.cards {
                    let a = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_hero_party_{tag}")];
                    if !a.is_object() {
                        return Err(format!("missing hero card {tag}"));
                    }
                    let v = |k: &str| number(a, k);
                    match tag.as_str() {
                        "s" => p.joint_every = v("everyAttacks") as u32,
                        "g1" => {
                            p.skill = 5;
                            if level == 5 {
                                p.strength = v("effectMultiplier");
                            }
                        }
                        "g2" => {
                            p.allies = v("companions") as u32;
                            p.party_every = v("everyAttacks") as u32;
                            p.party_rate = v("damageRatio");
                            p.party_radius = v("radius");
                            p.party_limit = v("maxTargets") as u32;
                        }
                        "p" => {
                            p.legend = 1. + v("weaponDamageBonus");
                            p.legend_hp = v("healthBonus");
                            p.slash_every = v("everyAttacks") as u32;
                            p.slash_rate = v("damageRatio");
                            p.length = v("length");
                            p.width = v("width");
                            p.slash_limit = v("maxTargets") as u32;
                        }
                        _ => return Err(format!("unknown hero card {tag}")),
                    }
                }
                d.actor.stats.range = p.range;
                d.actor.stats.priority = p.priority;
            }
            d.actor.stats.health = p.health(d.actor.stats.health);
            d.actor.damage_type = if p.magic {
                DamageType::Magic
            } else {
                DamageType::Physical
            };
        }
        if !seen && (self.armor.is_some() || self.points.is_some()) {
            return Err("hero settings require party members".into());
        }
        if !leader && (self.weapon.is_some() || !self.cards.is_empty()) {
            return Err("hero weapon and cards require a hero".into());
        }
        Ok(())
    }
}

fn engineer_profile(catalog: &Value, key: &str) -> Result<Mechanism, String> {
    let role = match key {
        "engineer_redstone_dust" => engineer::DUST,
        "engineer_repeater_north" => engineer::NORTH,
        "engineer_repeater_east" => engineer::EAST,
        "engineer_repeater_south" => engineer::SOUTH,
        "engineer_repeater_west" => engineer::WEST,
        "engineer_plate_wood" => engineer::WOOD,
        "engineer_plate_stone" => engineer::STONE,
        "engineer_plate_iron" => engineer::IRON,
        "engineer_plate_gold" => engineer::GOLD,
        "engineer_copper_golem" => engineer::GOLEM,
        _ => {
            let (name, tier) = key
                .strip_prefix("engineer_")
                .and_then(|s| s.split_once("_t"))
                .ok_or("unknown engineer tower")?;
            if !matches!(tier, "1" | "2" | "3") {
                return Err(format!("unknown engineer tier {tier}"));
            }
            match name {
                "door" => engineer::DOOR,
                "tnt" => engineer::TNT,
                "dispenser" => engineer::DISPENSER,
                "piston" => engineer::PISTON,
                "slime" => engineer::SLIME,
                _ => return Err(format!("unknown engineer trap {name}")),
            }
        }
    };
    let global = &catalog["abilities"]["engineer_global"];
    let a = &catalog["abilities"][key];
    if !global.is_object() || role > engineer::GOLEM && !a.is_object() {
        return Err(format!("missing engineer stats {key}"));
    }
    let g = |k: &str| number(global, k);
    let v = |k: &str| a[k].as_f64().unwrap_or_default();
    let p = engineer::Profile {
        role,
        duration: g(if role == engineer::DOOR {
            "doorActiveTicks"
        } else {
            "activeTicks"
        })
        .round() as u32,
        golem_cooldown: g("plateCooldownTicks").round() as u32,
        golem_speed: g("golemMoveSpeed"),
        immunity: g("pistonImmunityTicks").round() as u32,
        door_time: g("doorRetargetTicks").round() as u32,
        fuse: g("tntFuseTicks").round() as u32,
        tier_bonus: g("plateDamageBonusPerTier"),
        per_block: g("dispenserDamagePerPlateBlock"),
        max_distance: g("dispenserMaxPlateDistance").round() as u32,
        per_press: g("dispenserDamageBonusPerGolemPress"),
        shot_cap: g("dispenserDamageBonusCap"),
        guard_gain: g("doorDamageReductionPerGolemPress"),
        guard_cap: g("doorDamageReductionCap"),
        extra_step: g("golemPressesPerExtraTarget").round() as u32,
        extra_cap: g(if role == engineer::PISTON {
            "pistonExtraTargetCap"
        } else {
            "tntExtraTargetCap"
        })
        .round() as u32,
        slow_gain: g("slimeSlowPerGolemPress"),
        slow_cap: g("slimeSlowCap"),
        radius: v("radius"),
        limit: v("maxTargets").round() as u32,
        power: v("damage"),
        interval: v("intervalTicks").round() as u32,
        range: v("range"),
        slow: v("slow"),
        window: g("activeTicks").round() as u32,
        height: 1.8,
        spawn_x: 10.,
        initial_move: true,
        ..Default::default()
    };
    Ok(Mechanism {
        profile: p,
        x: 0,
        z: 0,
    })
}

#[derive(Debug, Default)]
struct EngineerOptions {
    cards: Vec<String>,
    presses: Option<u32>,
    positions: Vec<(i32, i32)>,
}
impl EngineerOptions {
    fn positions(&mut self, v: &str) -> Result<(), String> {
        if !self.positions.is_empty() {
            return Err("duplicate engineer grid".into());
        }
        let mut coords = vec![];
        for entry in v.split(',') {
            let (x, z) = entry.split_once(':').ok_or("expected x:z coordinates")?;
            let parse = |q: &str| {
                q.trim()
                    .parse::<i32>()
                    .ok()
                    .filter(|v| (-512..=512).contains(v))
                    .ok_or("engineer coordinate out of range")
            };
            let point = (parse(x)?, parse(z)?);
            if coords.contains(&point) {
                return Err("overlapping engineer devices".into());
            }
            coords.push(point);
        }
        self.positions = coords;
        Ok(())
    }
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut seen = false;
        for side in sides {
            let n = side.iter().filter(|d| d.engineer.is_some()).count();
            if n == 0 {
                continue;
            }
            seen = true;
            if !self.positions.is_empty() && self.positions.len() != n {
                return Err("engineer grid must specify each device".into());
            }
            for (i, d) in side
                .iter_mut()
                .filter_map(|d| d.engineer.as_mut())
                .enumerate()
            {
                (d.x, d.z) = self
                    .positions
                    .get(i)
                    .copied()
                    .unwrap_or((i as i32 - n as i32 / 2, 0));
                let p = &mut d.profile;
                p.presses = self.presses.unwrap_or(0);
                for tag in &self.cards {
                    let card = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_engineer_towers_{tag}")];
                    if !card.is_object() {
                        return Err(format!("missing engineer card {tag}"));
                    }
                    match tag.as_str() {
                        "s" => p.pierce = number(card, "extraTargets") as u32,
                        "g1" => {
                            p.multi = true;
                            p.salvo = number(card, "followupRatio");
                            p.spacing = number(card, "shotSpacingTicks") as u32;
                            if p.role == engineer::DISPENSER {
                                p.duration = number(card, "activeTicks") as u32;
                            }
                        }
                        "g2" => {
                            p.again = true;
                            p.delay = number(card, "delayTicks") as u32;
                            p.repeat = number(card, "repeatDamageRatio");
                        }
                        "p" => {
                            p.period = (number(card, "intervalTicks") as u32).max(1);
                            p.bonus = number(card, "damageBonus");
                        }
                        _ => return Err(format!("unknown engineer card {tag}")),
                    }
                }
            }
        }
        if !seen && (!self.cards.is_empty() || self.presses.is_some() || !self.positions.is_empty())
        {
            return Err("engineer settings require devices".into());
        }
        Ok(())
    }
}

fn agency_profile(catalog: &Value, key: &str, actor: &Unit) -> Result<agency::Profile, String> {
    let (role, stage, grade) = match key {
        "future_escapee" => (agency::LEADER, 0, 0),
        "future_rebuilder" => (agency::LEADER, 1, 0),
        "future_commander" => (agency::LEADER, 2, 0),
        _ => {
            let (role, grade) = key
                .strip_prefix("future_agent_")
                .and_then(|s| s.split_once("_g"))
                .ok_or("unknown agent")?;
            let grade = grade
                .parse::<u32>()
                .ok()
                .filter(|n| (1..=5).contains(n))
                .ok_or("invalid grade")?;
            (
                match role {
                    "combat" => agency::COMBAT,
                    "suppression" => agency::SUPPRESSION,
                    "protection" => agency::PROTECTION,
                    _ => return Err(format!("unknown role {role}")),
                },
                0,
                grade,
            )
        }
    };
    let a = &catalog["abilities"][key];
    let v = |k: &str| a[k].as_f64().unwrap_or_default();
    let g = &catalog["abilities"]["future_agency_global"];
    if !g.is_object() || (role >= agency::SUPPRESSION && !a.is_object()) {
        return Err(format!("missing Future Agency profile {key}"));
    }
    Ok(agency::Profile {
        role,
        stage,
        grade,
        priority: actor.stats.priority,
        attack_base: actor.stats.damage,
        protect: v("damageReduction"),
        radius: v("suppressionRadius"),
        limit: v("suppressionMaxTargets").round() as u32,
        ratio: v("suppressionDamageRatio"),
        slow: v("suppressionSlow"),
        dense_radius: number(g, "suppressionDenseRadius"),
        dense_cap: number(g, "suppressionDenseCap"),
        escort_radius: number(g, "escortRadius"),
        guard_cap: number(g, "damageReductionCap"),
        slow_cap: number(g, "slowCap"),
        per_survivor: number(g, "survivorDamagePerCopy"),
        cap: number(g, "survivorDamageCap"),
        survivor_cap: 1,
        ..Default::default()
    })
}

#[derive(Default, Debug)]
struct AgencyOptions {
    cards: Vec<String>,
    policies: Vec<String>,
    copies: Option<u32>,
    stage: Option<u32>,
}
fn policy_limit(name: &str) -> Option<usize> {
    Some(match name {
        "agency_tactics"
        | "composite_armor"
        | "reaction_training"
        | "forward_deployment"
        | "evac_medics"
        | "wave_analysis"
        | "income_interception"
        | "precision_fire"
        | "fast_reload"
        | "area_suppression"
        | "restraint_rounds"
        | "multi_target"
        | "ceramic_plates"
        | "shock_absorption" => 3,
        "ranged_armor" | "melee_training" | "long_range_optics" | "dispersion_warhead"
        | "forced_taunt" => 2,
        "central_battle"
        | "anomaly_department"
        | "tank_department"
        | "siege_department"
        | "swarm_department"
        | "professional_agents"
        | "execution_authority"
        | "high_value_target"
        | "dense_control"
        | "escort_formation"
        | "last_barrier" => 1,
        _ => return None,
    })
}
impl AgencyOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let copies = self.copies.unwrap_or_default();
        if copies
            > if self.cards.iter().any(|t| t == "g2") {
                2
            } else {
                1
            }
        {
            return Err("too many agency survivors".into());
        }
        let mut seen = false;
        let mut had_agent = false;
        for side in sides {
            let Some(board_stage) = side.iter().filter_map(|d| d.agency.map(|p| p.stage)).max()
            else {
                continue;
            };
            let stage = self.stage.unwrap_or(board_stage);
            let g = &catalog["abilities"]["future_agency_global"];
            let mut extra = Vec::new();
            for (i, d) in side.iter_mut().enumerate() {
                let Some(p) = &mut d.agency else { continue };
                seen = true;
                p.stage = stage.min(2);
                p.saved = stage == 3;
                p.link = i as u32;
                p.multiple = number(
                    g,
                    match p.stage {
                        0 => "escapeeSurvivorDamageMultiplier",
                        1 => "rebuilderSurvivorDamageMultiplier",
                        _ => "commanderSurvivorDamageMultiplier",
                    },
                );
                if p.role == agency::LEADER {
                    continue;
                }
                had_agent = true;
                if p.stage > 0 {
                    p.leader_power = number(
                        g,
                        if p.stage == 1 {
                            "rebuilderDamageBonus"
                        } else {
                            "commanderDamageBonus"
                        },
                    );
                    p.leader_hp = number(
                        g,
                        if p.stage == 1 {
                            "rebuilderMaxHealthBonus"
                        } else {
                            "commanderMaxHealthBonus"
                        },
                    );
                    if p.stage == 2 {
                        p.leader_speed = number(g, "commanderAttackSpeedBonus");
                    }
                }
                for (pos, name) in self.policies.iter().enumerate() {
                    if self.policies[..pos].contains(name) {
                        continue;
                    }
                    let limit = policy_limit(name)
                        .ok_or_else(|| format!("unknown agency policy {name}"))?;
                    let count = self.policies.iter().filter(|n| *n == name).count();
                    if count > limit {
                        return Err(format!("agency policy {name} exceeds {limit}"));
                    }
                    let rate = g[format!("policy.{name}")]
                        .as_f64()
                        .ok_or_else(|| format!("missing policy {name}"))?;
                    let amount = agency::stack(count as f64, rate);
                    match name.as_str() {
                        "agency_tactics" => p.tactics = amount,
                        "composite_armor" => p.armor = amount,
                        "reaction_training" => p.reaction = amount,
                        "forward_deployment" => p.motion = amount,
                        "evac_medics" => p.medic = amount,
                        "wave_analysis" => p.wave = amount,
                        "income_interception" => p.income = amount,
                        "ranged_armor" => p.ranged = amount,
                        "melee_training" => p.melee = amount,
                        "central_battle" => p.central = amount,
                        "anomaly_department" => p.warden = amount,
                        "tank_department" => p.tank = amount,
                        "siege_department" => p.siege = amount,
                        "swarm_department" => p.swarm = amount,
                        "professional_agents" => p.professional = amount,
                        "precision_fire" => p.precision = amount,
                        "fast_reload" => p.reload = amount,
                        "long_range_optics" => p.optics = amount,
                        "execution_authority" => p.execution = amount,
                        "high_value_target" => p.high = amount,
                        "area_suppression" => p.wide = amount,
                        "restraint_rounds" => p.restraint = amount,
                        "multi_target" => p.many = amount.round() as u32,
                        "dispersion_warhead" => p.dispersion = amount,
                        "dense_control" => p.dense = amount,
                        "ceramic_plates" => p.ceramic = amount,
                        "shock_absorption" => p.shock = amount,
                        "forced_taunt" => p.taunt = amount,
                        "escort_formation" => p.escort = amount,
                        "last_barrier" => p.last = amount,
                        _ => return Err(format!("unknown agency policy {name}")),
                    }
                }
                for tag in &self.cards {
                    let card = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_future_agency_towers_{tag}")];
                    if !card.is_object() {
                        return Err(format!("missing agency card {tag}"));
                    }
                    match tag.as_str() {
                        "s" => {
                            p.window = number(card, "windowTicks") as u32;
                            p.cooldown = number(card, "cooldownTicks") as u32;
                            p.root = number(card, "durationTicks") as u32;
                        }
                        "g1" => {
                            p.opening = number(card, "damageBonus");
                            p.duration = number(card, "durationTicks") as u32;
                            p.far = (14_f64 * 14. * 2. + 25.).sqrt() + 2.;
                        }
                        "g2" => {
                            p.rescue = number(card, "damageReduction");
                            p.survivor_cap = number(card, "survivorCap") as u32;
                        }
                        "p" => p.rewind = true,
                        _ => return Err(format!("invalid card {tag}")),
                    }
                }
                if copies > p.survivor_cap {
                    return Err("survivor cap exceeded".into());
                }
                d.actor.stats.health = p.health(d.actor.stats.health);
                d.actor.stats.speed = agency::movement(d.actor.stats.speed, p.motion);
                if p.role == agency::PROTECTION {
                    d.actor.stats.priority += p.taunt.round();
                }
                for _ in 0..copies {
                    let mut survivor = d.clone();
                    survivor.agency.as_mut().unwrap().copy = true;
                    extra.push(survivor);
                }
            }
            side.extend(extra);
        }
        if (!seen && self.stage.is_some())
            || (!had_agent && (copies > 0 || !self.policies.is_empty() || !self.cards.is_empty()))
        {
            return Err("agency settings require matching defenders".into());
        }
        Ok(())
    }
}

fn pirate_profile(catalog: &Value, key: &str, cost: f64) -> Result<pirate::Profile, String> {
    let role = match key {
        "pirate_admiral" => 1,
        "pirate_golden_admiral" => 2,
        "pirate_deckhand" => 3,
        "pirate_lookout_deckhand" => 4,
        "pirate_soul_reaver_deckhand" => 5,
        "pirate_ferryman" => 6,
        "pirate_veteran_ferryman" => 7,
        "pirate_legendary_ferryman" => 8,
        "pirate_boat_singer" => 9,
        "pirate_sweet_boat_singer" => 10,
        "pirate_swordsman" => 11,
        "pirate_iron_swordsman" => 12,
        "pirate_parrot" => 13,
        "pirate_one_eyed_parrot" => 14,
        "pirate_capablanca" => 15,
        "pirate_helmsman" => 16,
        "pirate_guide" => 17,
        "pirate_navigator" => 18,
        "pirate_first_navigator" => 19,
        "pirate_shabby_chest" => 20,
        "pirate_empire_chest" => 21,
        "pirate_deep_chest" => 22,
        "pirate_fantasy_chest" => 23,
        "pirate_dropped_anchor" => 24,
        "pirate_deep_anchor" => 25,
        "pirate_ancient_anchor" => 26,
        _ => return Err(format!("unknown Pirate tower {key}")),
    };
    let a = &catalog["abilities"][key];
    if !a.is_object() {
        return Err(format!("missing Pirate stats {key}"));
    }
    let v = |k: &str| a[k].as_f64().unwrap_or(0.);
    Ok(pirate::Profile {
        role,
        eligible: true,
        real: true,
        refund: (cost * 0.5).round(),
        opening: v("openingDamageBonus"),
        opening_time: v("openingDamageTicks").round() as u32,
        splash: v("splashRatio"),
        splash_radius: v("splashRadius"),
        haste: v("deathHaste"),
        haste_time: v("deathHasteTicks").round() as u32,
        haste_radius: v("deathHasteRadius"),
        amp: v("positiveBuffMultiplier"),
        first: v("firstAttackMultiplier"),
        slow: v("firstAttackSlow"),
        slow_time: v("firstAttackSlowTicks").round() as u32,
        starts: v("openingAttackCount").round() as u32,
        power: v("openingDamageMultiplier"),
        reach: v("openingRangeBonus"),
        diamond: v("damagePerHundredDiamond"),
        cap: v("damageBonusCap"),
        speed: v("speedPerHundredEmerald"),
        limit: v("speedBonusCap"),
        step: v("spendStep"),
        per_hp: v("healthPerStep"),
        per_damage: v("damagePerStep"),
        threshold: v("lostHealthThreshold"),
        lost: v("lostHealthRatio"),
        reduction: v("damageReduction"),
        guard_time: v("durationTicks").round() as u32,
        guard_radius: v("radius"),
        guard_limit: v("maxStacks").round() as u32,
        ferry: v("incomeBonus").round() as u32,
        min: v("incomeMin").round() as u32,
        max: v("incomeMax").round() as u32,
        chest_rounds: v("rounds").round() as u32,
        reward: v("cashout"),
        sale_health: v("saleHealthBonus"),
        sale_damage: v("saleDamageBonus"),
        sale_bonus: v("saleBonus"),
        sale_cap: v("saleBonusCap"),
        reduce: v("chestRoundReduction").round() as u32,
        ..Default::default()
    })
}

#[derive(Debug, Default)]
struct PirateOptions {
    cards: Vec<String>,
    wallet: Option<[u32; 4]>,
    chests: Option<[u32; 3]>,
}
fn pirate_values<const N: usize>(arg: &str, into: &mut Option<[u32; N]>) -> Result<(), String> {
    if into.is_some() {
        return Err("duplicate pirate settings".into());
    }
    let nums = arg
        .split(',')
        .map(|n| n.trim().parse::<u32>())
        .collect::<Result<Vec<_>, _>>()
        .map_err(|_| "expected nonnegative Pirate values")?;
    *into = Some(
        nums.try_into()
            .map_err(|_| format!("expected {N} Pirate values"))?,
    );
    Ok(())
}
impl PirateOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        if self.cards.is_empty() && self.wallet.is_none() && self.chests.is_none() {
            return Ok(());
        }
        let mut found = false;
        for d in sides.iter_mut().flatten() {
            let Some(p) = &mut d.pirate else { continue };
            found = true;
            if let Some([coins, gems, spent, emeralds]) = self.wallet {
                p.coins = f64::from(coins);
                p.gems = f64::from(gems);
                p.spent = f64::from(spent);
                p.emeralds = f64::from(emeralds);
                d.actor.stats.health += p.hp_gain();
            }
            for tag in &self.cards {
                let card =
                    &catalog["augmentRules"]["parameters"][format!("semiontd:job_pirate_{tag}")];
                if !card.is_object() {
                    return Err(format!("missing Pirate card {tag}"));
                }
                match tag.as_str() {
                    "s" => p.loot = true,
                    "g1" => {
                        p.reward_bonus = number(card, "rewardBonus");
                        p.skip = number(card, "roundReduction") as u32;
                    }
                    "g2" => {
                        p.fleet = number(card, "openingAttacks") as u32;
                        p.spacing = number(card, "shotSpacingTicks") as u32;
                        p.extra = number(card, "extraShots") as u32;
                        p.shell_radius = number(card, "radius");
                        p.shell_damage = number(card, "damageRatio");
                        p.shell_limit = number(card, "maxTargets") as u32;
                        if p.extra > 1024 {
                            return Err("too many bonus shots".into());
                        }
                    }
                    "p" => {
                        p.shots = number(card, "shots") as u32;
                        p.blast = number(card, "damageRatio");
                        p.radius = number(card, "radius");
                        p.targets = number(card, "maxTargets") as u32;
                        p.period = number(card, "intervalTicks") as u32;
                        p.per_chests = number(card, "chestsPerStack") as u32;
                        p.chest_bonus = number(card, "diamondReward") as u32;
                        p.stock = number(card, "initialStacks") as u32;
                    }
                    _ => return Err(format!("invalid Pirate card {tag}")),
                }
            }
            if let Some([elapsed, opened, stock]) = self.chests {
                if (stock > 0 || opened > 0)
                    && (p.per_chests == 0 || opened >= p.per_chests || stock == u32::MAX)
                {
                    return Err("invalid cannon inventory".into());
                }
                if p.chest() {
                    p.progress = elapsed;
                }
                p.opened = opened;
                p.stock = stock;
            }
            p.active_blast = p.stock > 0 && p.shots > 0;
        }
        if !found {
            return Err("Pirate options require a Pirate tower".into());
        }
        Ok(())
    }
}

#[derive(Clone, Copy)]
struct LegionDef {
    profile: legion::Profile,
    cost: u64,
}

fn legion_profile(catalog: &Value, key: &str, cost: u64) -> Result<LegionDef, String> {
    let role = match key {
        "t1_chicken" => 1,
        "t2_legion_chicken_tower" => 2,
        "t2_dps_chicken_tower" => 3,
        "t1_slime_tower" => 4,
        "t2_slime_tower" => 5,
        "t1_penguin" => 6,
        "t2_penguin_tower" => 7,
        "t1_parrot_tower" => 8,
        "t2_parrot_tower" => 9,
        "t1_goat_tower" => 10,
        "t2_strong_goat_tower" => 11,
        "t3_extreme_goat_tower" => 12,
        "illusion_tower" => 13,
        _ => return Err(format!("unknown Legion tower {key}")),
    };
    let a = &catalog["abilities"][key];
    if !a.is_object() {
        return Err(format!("missing Legion stats {key}"));
    }
    let v = |k: &str| a[k].as_f64().unwrap_or(0.);
    let p = legion::Profile {
        role,
        count: v("cloneCount").round() as u32,
        lifetime: v("cloneDurationTicks").round() as u32,
        hp_ratio: v("cloneHealthRatio"),
        power_ratio: v("cloneDamageRatio"),
        range_ratio: v("cloneRangeRatio"),
        interval_scale: v("cloneAttackIntervalMultiplier"),
        offset: v("cloneSpawnRadius"),
        aggro: v("cloneAggroPriorityBonus").round() as i32,
        regen: v("regenAmount"),
        regen_time: v("regenIntervalTicks").round() as u32,
        splash: v("splashDamageRatio"),
        splash_radius: v("splashRadius"),
        stack_gain: v("attackStackBonus"),
        stack_cap: v("maxAttackStacks").round() as u32,
        aura: v("radius"),
        duration: v("buffDurationTicks").round() as u32,
        limit: v("maxStacks").round() as u32,
        bonus: v("damageBonus"),
        guard: v("damageReduction"),
        clone_bonus: v("cloneDamageBonus"),
        clone_guard: v("cloneDamageReduction"),
        // The web catalog does not include the queue. Use the active balance pack.
        budget: 1,
        spread: 200,
        ..Default::default()
    };
    if p.count > 1024 {
        return Err(format!("invalid clone count {key}"));
    }
    Ok(LegionDef { profile: p, cost })
}

#[derive(Debug, Default)]
struct LegionOptions {
    cards: Vec<String>,
    queue: Option<(u32, u32)>,
}
impl LegionOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        if self.cards.is_empty() && self.queue.is_none() {
            return Ok(());
        }
        let mut found = false;
        for d in sides.iter_mut().flatten() {
            let Some(l) = &mut d.legion else { continue };
            let p = &mut l.profile;
            found = true;
            if let Some((spread, budget)) = self.queue {
                p.spread = spread;
                p.budget = budget;
            }
            for tag in &self.cards {
                let card = &catalog["augmentRules"]["parameters"]
                    [format!("semiontd:job_legion_towers_{tag}")];
                if !card.is_object() {
                    return Err(format!("missing Legion card {tag}"));
                }
                match tag.as_str() {
                    "s" => {
                        p.trick = true;
                        p.heal = number(card, "healRatio");
                    }
                    "g1" => {
                        p.merge = true;
                        p.blast = number(card, "damageRatio");
                        p.radius = number(card, "radius");
                        p.visual = number(card, "scalePerClone");
                    }
                    "g2" => {
                        p.every = number(card, "attacks").ceil() as u32;
                        p.charisma = number(card, "damageRatio");
                    }
                    "p" => {
                        p.extra = number(card, "maxAdditional").ceil() as u32;
                        p.depth = number(card, "maxGeneration").ceil() as u32;
                        p.child = number(card, "childRatio");
                    }
                    _ => return Err(format!("unknown Legion card {tag}")),
                }
            }
        }
        if !found {
            return Err("Legion options require a Legion tower".into());
        }
        Ok(())
    }
}

fn legion_setup(board: &[Defender], seed: u64) -> (usize, Option<usize>) {
    let mut reserve = 0;
    let mut extra = 0;
    let mut chosen = None;
    let mut n = 0usize;
    let mut globals = 0;
    for (i, d) in board.iter().enumerate() {
        let Some(l) = d.legion else { continue };
        n += 1;
        if l.profile.role == legion::GLOBAL {
            globals += l.profile.count as usize;
        } else {
            reserve += l.profile.count as usize;
        }
        if l.profile.depth > 0 {
            extra = l.profile.extra as usize;
            let key = (l.cost, mix(seed ^ (i as u64 + 1)), i);
            chosen = Some(chosen.map_or(key, |prev| key.max(prev)));
        }
    }
    (
        reserve + globals * n.saturating_sub(1) + extra,
        chosen.map(|key| key.2),
    )
}

fn developer_profile(catalog: &Value, key: &str, hp: f64) -> Result<Development, String> {
    let role = match key {
        "developer_alpha" => 1,
        "developer_beta" => 2,
        "developer_test_build" => 3,
        "developer_release" => 4,
        "developer_lts" => 5,
        "developer_workbench" => 6,
        "developer_deploy_server" => 7,
        "developer_ops_center" => 8,
        "developer_tester" => 9,
        "developer_debugger" => 10,
        "developer_dev" => 11,
        "developer_profiler" => 12,
        _ => return Err(format!("unknown developer tower {key}")),
    };
    let global = &catalog["abilities"]["developer_global"];
    let g = |s: &str| number(global, s);
    let stats = &catalog["abilities"][key];
    let p = developer::Profile {
        role,
        base_hp: hp,
        quiet: 60,
        level1: g("patchMilestone1Threshold").round() as u32,
        level2: g("patchMilestone2Threshold").round() as u32,
        level3: g("patchMilestone3Threshold").round() as u32,
        radius1: g("attackSplashRadius1"),
        radius2: g("attackSplashRadius2"),
        radius3: g("attackSplashRadius3"),
        ratio1: g("attackSplashRatio1"),
        ratio2: g("attackSplashRatio2"),
        ratio3: g("attackSplashRatio3"),
        guard1: g("defenseDamageReduction1"),
        guard2: g("defenseDamageReduction2"),
        guard3: g("defenseDamageReduction3"),
        range_cost: g("rangeOptimizationCost"),
        range_gain: g("rangeOptimizationGain"),
        reach: g("judgementOptimizationGain"),
        hp_cost: g("durabilityOptimizationCost"),
        hp_gain: g("durabilityOptimizationGain"),
        slot_gain: g("slotOptimizationGain"),
        rate_cost: g("fire_rateOptimizationCost"),
        rate_gain: g("fire_rateOptimizationGain"),
        miss: g("accuracyOptimizationCost"),
        accuracy: g("accuracyOptimizationGain"),
        damage_cost: g("attackOptimizationCost"),
        damage_gain: g("attackOptimizationGain"),
        far: g("primitiveBugPrimary"),
        weak: g("primitiveBugSecondary"),
        edge: g("boundaryBugPrimary"),
        edge_gain: g("boundaryBugSecondary"),
        spread: g("floating_pointBugPrimary"),
        ceiling: g("integer_overflowBugPrimary"),
        overflow: g("integer_overflowBugSecondary"),
        timeout: g("timeoutBugPrimary"),
        timeout_gain: g("timeoutBugSecondary"),
        crowd: g("buffer_overrunBugPrimary"),
        few: g("buffer_overrunBugSecondary"),
        species: g("hardcodedBugPrimary"),
        wrong: g("hardcodedBugSecondary"),
        overkill: g("overkillBugPrimary").round() as u32,
        share: g("overkillBugSecondary"),
        storm: g("aggro_stormBugPrimary"),
        hidden: g("stealthBugPrimary"),
        stealth: g("stealthBugSecondary"),
        zombie: g("zombie_processBugPrimary").round() as u32,
        exception: g("exception_handlingBugPrimary"),
        penalty: g("exception_handlingBugSecondary"),
        collect: g("garbage_collectionBugPrimary"),
        flipped: g("sign_flipBugPrimary"),
        leak_step: g("memory_leakBugPrimary"),
        leak_cap: g("memory_leakBugSecondary"),
        cache: g("cache_missBugPrimary").round() as u32,
        lazy: g("lazy_loadingBugPrimary"),
        warmed: g("lazy_loadingBugSecondary"),
        ..Default::default()
    };
    Ok(Development {
        profile: p,
        stall_chance: g("instabilityStallChance").clamp(0., 0.5),
        stall_ticks: g("instabilityStallTicks") as u32,
        null_chance: g("null_pointerBugPrimary"),
        instability: 0,
        patch_scale: stats["patchScale"].as_f64().unwrap_or(1.),
        hotfix_scale: stats["hotfixScale"].as_f64().unwrap_or(1.),
    })
}
#[derive(Debug, Default)]
struct DevelopmentOptions {
    cards: Vec<String>,
    bugs: Vec<String>,
    opts: Vec<String>,
    patches: Vec<String>,
    hotfix: Option<String>,
    leak: Option<u32>,
    instability: Option<u32>,
}
impl DevelopmentOptions {
    fn names(&mut self, flag: &str, v: &str) -> Result<(), String> {
        let list = match flag {
            "--developer-bugs" => &mut self.bugs,
            "--developer-opts" => &mut self.opts,
            _ => &mut self.patches,
        };
        if !list.is_empty() {
            return Err(format!("duplicate {flag}"));
        }
        list.extend(v.split(',').map(|s| s.trim().to_owned()));
        Ok(())
    }
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        if self.cards.is_empty()
            && self.bugs.is_empty()
            && self.opts.is_empty()
            && self.patches.is_empty()
            && self.hotfix.is_none()
            && self.leak.is_none()
            && self.instability.is_none()
        {
            return Ok(());
        }
        let global = &catalog["abilities"]["developer_global"];
        let g = |s: &str| number(global, s);
        if self.bugs.len() > g("maxBugsPerTower") as usize
            || self.opts.len() > g("optimizationsPerMatch") as usize
        {
            return Err("developer defect or optimization limit exceeded".into());
        }
        let card = |id: &str| self.cards.iter().any(|x| x == id);
        let param = |id: &str, key: &str| {
            number(
                &catalog["augmentRules"]["parameters"]
                    [format!("semiontd:job_developer_towers_{id}")],
                key,
            )
        };
        let mut mask = 0;
        let mut copied = 0;
        for id in &self.bugs {
            let bit = match id.as_str() {
                "primitive" => developer::PRIMITIVE,
                "boundary" => developer::BOUNDARY,
                "floating_point" => developer::FLOATING_POINT,
                "integer_overflow" => developer::INTEGER_OVERFLOW,
                "timeout" => developer::TIMEOUT,
                "buffer_overrun" => developer::BUFFER_OVERRUN,
                "aggro_inversion" => developer::AGGRO_INVERSION,
                "reverse_sort" => developer::REVERSE_SORT,
                "infinite_loop" => developer::INFINITE_LOOP,
                "hardcoded" => developer::HARDCODED,
                "overkill" => developer::OVERKILL,
                "aggro_storm" => developer::AGGRO_STORM,
                "stealth" => developer::STEALTH,
                "zombie_process" => developer::ZOMBIE_PROCESS,
                "exception_handling" => developer::EXCEPTION_HANDLING,
                "garbage_collection" => developer::GARBAGE_COLLECTION,
                "sign_flip" => developer::SIGN_FLIP,
                "memory_leak" => developer::MEMORY_LEAK,
                "cache_miss" => developer::CACHE_MISS,
                "lazy_loading" => developer::LAZY_LOADING,
                "first_miss" => developer::FIRST_MISS,
                "null_pointer" => developer::NULL_POINTER,
                "price_tag" => developer::PRICE_TAG,
                "rollback_failure" => developer::ROLLBACK_FAILURE,
                "read_only" => developer::READ_ONLY,
                _ => return Err(format!("unknown defect {id}")),
            };
            if mask & bit != 0 {
                return Err(format!("duplicate defect {id}"));
            }
            mask |= bit;
            if card("s")
                && copied == 0
                && bit
                    & (developer::BOUNDARY
                        | developer::BUFFER_OVERRUN
                        | developer::HARDCODED
                        | developer::STEALTH
                        | developer::LAZY_LOADING)
                    != 0
            {
                copied = bit;
            }
        }
        let mut opts = 0;
        for id in &self.opts {
            let bit = match id.as_str() {
                "range" => developer::OPT_RANGE,
                "durability" => developer::OPT_DURABILITY,
                "judgement" => developer::OPT_JUDGEMENT,
                "fire_rate" => developer::OPT_FIRE_RATE,
                "accuracy" => developer::OPT_ACCURACY,
                "attack" => developer::OPT_ATTACK,
                "slot" => developer::OPT_SLOT,
                _ => return Err(format!("unknown optimization {id}")),
            };
            if opts & bit != 0 {
                return Err(format!("duplicate optimization {id}"));
            }
            opts |= bit;
        }
        let mut found = false;
        for side in sides {
            let members: Vec<_> = side
                .iter()
                .enumerate()
                .filter_map(|(i, d)| d.developer.filter(|b| b.profile.role <= 5).map(|_| i))
                .collect();
            let Some(&first) = members.first() else {
                continue;
            };
            found = true;
            let aura: Vec<_> = members
                .iter()
                .copied()
                .filter(|&i| side[i].developer.unwrap().profile.role == 3)
                .collect();
            let mut copy_left = copied;
            for &i in &members {
                let build = side[i].developer.as_mut().unwrap();
                let p = &mut build.profile;
                p.intended = card("g1");
                if i == first {
                    p.bugs = mask;
                    p.opts = opts;
                    p.leak = self.leak.unwrap_or(0);
                    p.no_heal = p.has(developer::SIGN_FLIP);
                    if p.role != 5 {
                        build.instability = self
                            .instability
                            .unwrap_or(0)
                            .min(g("maxInstability") as u32);
                    }
                } else if copy_left != 0 {
                    p.copied = copy_left;
                    p.copy_ratio = param("s", "bonusRatio");
                    copy_left = 0;
                }
                let auras = aura
                    .iter()
                    .filter(|&&j| i != j && (i.abs_diff(j) as f64) <= g("testBuildAuraRadius"))
                    .count();
                let mut efficiency = build.patch_scale;
                if p.has(developer::READ_ONLY) {
                    efficiency *= 1. + g("read_onlyBugPrimary");
                }
                efficiency *= 1. + auras as f64 * g("testBuildAuraBonus");
                // A fixed post-review setup. The defect list already includes the requested hotfix outcome.
                for (n, id) in self.patches.iter().chain(self.hotfix.iter()).enumerate() {
                    let hot = n == self.patches.len();
                    if i != first && (hot || n > 0 || !card("p")) {
                        continue;
                    }
                    if !hot && p.has(developer::ROLLBACK_FAILURE) {
                        continue;
                    }
                    let (count, amount, base) = match id.as_str() {
                        "attack" => (&mut p.count_attack, &mut p.attack, g("patchAttack")),
                        "range" => (&mut p.count_range, &mut p.range, g("patchRange")),
                        "fire_rate" => (&mut p.count_rate, &mut p.rate, g("patchInterval")),
                        "health" => (&mut p.count_health, &mut p.health, g("patchHealth")),
                        "aggro" => (&mut p.count_aggro, &mut p.aggro, g("patchAggro")),
                        _ => return Err(format!("unknown patch {id}")),
                    };
                    let step = if id == "aggro" {
                        base
                    } else {
                        base * g("patchDiminishing").powi(*count as i32)
                    };
                    let bonus = if hot && card("g2") {
                        param("g2", "statMultiplier")
                    } else {
                        1.
                    };
                    *amount += developer::patch(
                        step,
                        efficiency,
                        if hot { build.hotfix_scale } else { 1. },
                        bonus,
                    );
                    *count += 1;
                    if hot && !card("g2") && p.role != 5 {
                        build.instability = (build.instability + 1).min(g("maxInstability") as u32);
                    }
                }
                side[i].actor.stats.health = p.hp();
            }
        }
        if !found {
            return Err("developer setup requires a growth tower".into());
        }
        Ok(())
    }
}

fn fox_profile(catalog: &Value, key: &str, actor: &mut Unit) -> Result<fox::Profile, String> {
    let role = match key {
        "adversary_fox" => fox::BASE,
        "adversary_fox_form_breeze" => fox::BREEZE,
        "adversary_fox_form_golden_fang" => fox::GOLDEN_FANG,
        "adversary_fox_form_shield_bearer" => fox::SHIELD_BEARER,
        "adversary_fox_form_bell_keeper" => fox::BELL_KEEPER,
        "adversary_fox_form_beacon_keeper" => fox::BEACON_KEEPER,
        "adversary_fox_form_ominous_hexer" => fox::OMINOUS_HEXER,
        "adversary_fox_form_tracker" => fox::TRACKER,
        "adversary_fox_form_firework_piercer" => fox::FIREWORK_PIERCER,
        "adversary_fox_form_big_game_tracker" => fox::BIG_GAME_TRACKER,
        "adversary_fox_form_echo_fox" => fox::ECHO_FOX,
        "adversary_fox_form_mace_executioner" => fox::MACE_EXECUTIONER,
        "adversary_fox_form_sculk_core" => fox::SCULK_CORE,
        _ => return Err(format!("unknown Adversary fox {key}")),
    };
    let item = &catalog["abilities"][key];
    if !item.is_object() {
        return Err(format!("missing form stats {key}"));
    }
    let global = &catalog["abilities"]["adversary_global"];
    let g = |name: &str| number(global, name);
    actor.stats.health = number(item, "maxHealth");
    actor.stats.range = number(item, "range");
    actor.stats.damage = number(item, "damage");
    actor.stats.interval = (number(item, "attackIntervalTicks").round() as u32).max(1);
    if role == fox::SCULK_CORE {
        actor.damage_type = DamageType::Magic;
    }
    let mut p = fox::Profile {
        role,
        form: actor.stats.damage,
        reduction: number(item, "damageReduction"),
        base_hp: actor.stats.health,
        opening: actor.stats.damage,
        entity_cap: 1024.,
        team: true,
        score_bonus: g("postEvolutionDamageBonusPerScore"),
        score_cap: g("postEvolutionDamageBonusCap"),
        focus_step: g("focusFireDamageReductionPerExtraAttacker"),
        focus_cap: g("focusFireDamageReductionCap"),
        splash: g("baseSplashDamageRatio"),
        evolved: g("evolvedSplashDamageRatio"),
        radius: g("baseSplashRadius"),
        count: g("baseSplashExtraTargets").round() as u32,
        breeze: g("breezeExtraTargets").round() as u32,
        breeze_ratio: g("breezeExtraTargetDamageRatio"),
        golden: g("goldenExtraAttackEvery").round() as u32,
        golden_ratio: g("goldenExtraDamageRatio"),
        counter: g("shieldCounterDamage"),
        counter_cd: g("shieldCounterCooldownTicks").round() as u32,
        pierce_cap: g("fireworkMaxTargets").round() as u32,
        pierce_income: g("fireworkIncomeDamageMultiplier"),
        pierce_wave: g("fireworkWaveDamageMultiplier"),
        pierce2: g("fireworkSecondary2Ratio"),
        pierce3: g("fireworkSecondary3Ratio"),
        pierce4: g("fireworkSecondary4Ratio"),
        pierce5: g("fireworkSecondary5Ratio"),
        pierce6: g("fireworkSecondary6Ratio"),
        pierce7: g("fireworkSecondary7Ratio"),
        pierce8: g("fireworkSecondary8Ratio"),
        big_income: g("bigGameIncomeDamageMultiplier"),
        big_wave: g("bigGameWaveDamageMultiplier"),
        big2: g("bigGameStreak2"),
        big3: g("bigGameStreak3"),
        echo_max: g("echoMaxBonusStacks").round() as u32,
        echo_step: g("echoBonusPerHit"),
        focus_time: g("maceFocusTicks").round() as u32,
        break_ratio: g("maceBreakHealthRatio"),
        sweep: g("maceSweepDamageRatio"),
        sweep_count: g("maceSweepExtraTargets").round() as u32,
        sweep_radius: g("maceSweepRadius"),
        mace2: g("maceStreak2"),
        mace3: g("maceStreak3"),
        mace4: g("maceStreak4"),
        mace5: g("maceStreak5"),
        delay: g("sculkDelayTicks").round() as u32,
        blast: g("sculkRadius"),
        blast_limit: g("sculkMaxTargets").round() as u32,
        recoil: g("sculkSelfDamageRatio"),
        floor: g("sculkSelfDamageFloorRatio"),
        heal: g("baseRivalKillHealRatio"),
        enhanced: g("enhancedRivalKillHealRatio"),
        heal_cap: g("rivalKillHealCapRatioPerWave"),
        interval: g("teamEffectScanIntervalTicks").round() as u32,
        duration: g("teamEffectDurationTicks").round() as u32,
        weaken: g("ominousMonsterDamageReduction"),
        fatigue: g("ominousMonsterAttackSpeedReduction"),
        vulnerable: g("ominousMonsterTowerDamageTakenBonus"),
        ..Default::default()
    };
    if matches!(
        role,
        fox::BELL_KEEPER | fox::BEACON_KEEPER | fox::OMINOUS_HEXER
    ) {
        let prefix = if role == fox::BEACON_KEEPER {
            "beacon"
        } else {
            "bell"
        };
        p.heal_interval = (g(&format!("{prefix}HealIntervalTicks")).round() as u32).max(1);
        p.heal_radius = g(&format!("{prefix}HealRadius"));
        p.heal_count = g(&format!("{prefix}HealTargetCount")).round() as u32;
        p.heal_ratio = g(&format!("{prefix}HealMaxHealthRatio"));
    }
    Ok(p)
}

fn fox_cards(
    catalog: &Value,
    sides: &mut [Vec<Defender>; 2],
    tags: &[String],
    score: Option<u32>,
) -> Result<(), String> {
    if tags.is_empty() && score.is_none() {
        return Ok(());
    }
    let mut found = false;
    for side in sides {
        if !side.iter().any(|d| d.fox.is_some() || d.rival.is_some()) {
            continue;
        }
        found = true;
        for d in side {
            for tag in tags {
                let card = &catalog["augmentRules"]["parameters"]
                    [format!("semiontd:job_adversary_towers_{tag}")];
                if !card.is_object() {
                    return Err(format!("missing Adversary card {tag}"));
                }
                let Some(p) = &mut d.fox else {
                    if tag == "s" && d.rival.is_none() {
                        d.dark = Some((number(card, "healthRatio"), number(card, "radius")));
                    }
                    continue;
                };
                match tag.as_str() {
                    "s" => {}
                    "g1" => {
                        p.multiple = number(card, "scoreMultiplier") as u32;
                        p.match_bonus = number(card, "damageBonus");
                        p.match_time = number(card, "durationTicks") as u32;
                        p.match_heal = number(card, "healRatio");
                    }
                    "g2" => {
                        p.health_ratio = number(card, "healthRatio");
                        p.health_cap = number(card, "healthCapRatio");
                        p.damage_ratio = number(card, "damageRatio");
                        p.damage_cap = number(card, "damageCapRatio");
                        p.adapt = true;
                    }
                    "p" => {
                        p.finale_duration = number(card, "durationTicks") as u32;
                        p.extra = number(card, "extraTargets") as u32;
                        p.secondary = number(card, "secondaryRatio");
                        p.finale_power = number(card, "damageBonus");
                        p.finale_health = number(card, "healthBonus");
                    }
                    _ => return Err(format!("unknown Adversary card {tag}")),
                }
            }
            if let Some(p) = &mut d.fox {
                p.score = score.unwrap_or_default();
                if p.evolved() {
                    d.actor.stats.health *= 1. + p.finale_health;
                }
                p.base_hp = d.actor.stats.health;
                p.opening = p.amount(
                    p.form,
                    fox::State {
                        score: p.score,
                        ..Default::default()
                    },
                );
            }
        }
    }
    if !found {
        return Err("Adversary setup requires an Adversary tower".into());
    }
    Ok(())
}

fn dream_profile(catalog: &Value, key: &str, base: f64) -> Result<dreams::Profile, String> {
    let role = match key {
        "succubus_dream_dust_t1" | "succubus_dream_dust_t2" | "succubus_dream_dust_t3" => {
            dreams::DUST
        }
        "succubus_sleepwalker_t1" | "succubus_sleepwalker_t2" | "succubus_sleepwalker_t3" => {
            dreams::WALKER
        }
        "succubus_lullaby_t1" | "succubus_lullaby_t2" | "succubus_lullaby_t3" => dreams::LULLABY,
        "succubus_nightmare_t1" | "succubus_nightmare_t2" | "succubus_nightmare_t3" => {
            dreams::NIGHTMARE
        }
        "succubus" => dreams::SUCCUBUS,
        _ => return Err(format!("unknown Succubus tower {key}")),
    };
    let item = &catalog["abilities"][key];
    let global = &catalog["abilities"]["succubus_global"];
    if !global.is_object() {
        return Err("missing dream stats".into());
    }
    let g = |name: &str| number(global, name);
    let v = |name: &str, fallback: f64| item.get(name).and_then(Value::as_f64).unwrap_or(fallback);
    let legacy = v("maxTargets", 2.);
    Ok(dreams::Profile {
        role,
        base,
        maximum: g("maxStacks").round() as u32,
        duration: g("stackDurationTicks").round() as u32,
        sleep: g("sleepDurationTicks").round() as u32,
        rest: g("towerSleepDurationTicks").round() as u32,
        immunity: g("awakenedImmunityTicks").round() as u32,
        spread: g("spreadStacks").round() as u32,
        radius: g("spreadRadius"),
        power: g("allyDamagePerStack").clamp(0., 0.95),
        haste: g("allyAttackSpeedPerStack").clamp(0., 0.95),
        slow: g("enemyMoveSpeedPerStack").clamp(0., 0.95),
        fatigue: g("enemyAttackSpeedPerStack").clamp(0., 0.95),
        amp: g("succubusAmplification").clamp(0., 0.95),
        threshold: g("monsterWakeDamageThreshold").clamp(0., 0.95),
        wake: g("monsterWakeBonusDamage").clamp(0., 0.95),
        self_threshold: g("towerWakeDamageThreshold").clamp(0., 0.95),
        self_wake: g("towerWakeBonusDamage").clamp(0., 0.95),
        executions: g("executionSleepCount").round() as u32,
        steal: g("absorbAttackRatio").clamp(0., 0.95),
        health_gain: g("absorbMaxHealthRatio").clamp(0., 0.95),
        every: v("stackEvery", 3.).round() as u32,
        minimum: v("minimumStacks", 5.).round() as u32,
        nightmare: v("sleepingDamageBonus", 0.),
        guard: v("dreamDamageReduction", 0.),
        counter: v("counterStacks", 1.).round() as u32,
        counter_delay: v("counterCooldownTicks", 60.).round() as u32,
        pulse: v("pulseIntervalTicks", 20.).round() as u32,
        range: v("radius", 4.5),
        friends: v("allyMaxTargets", legacy).round() as u32,
        enemies: v("enemyMaxTargets", legacy).round() as u32,
        ..Default::default()
    })
}

fn dream_cards(
    catalog: &Value,
    sides: &mut [Vec<Defender>; 2],
    cards: &[String],
) -> Result<(), String> {
    if cards.is_empty() {
        return Ok(());
    }
    let mut found = false;
    for d in sides.iter_mut().flatten() {
        let Some(p) = &mut d.dream else {
            continue;
        };
        found = true;
        for tag in cards {
            let card =
                &catalog["augmentRules"]["parameters"][format!("semiontd:job_succubus_{tag}")];
            if !card.is_object() {
                return Err(format!("missing Succubus card {tag}"));
            }
            match tag.as_str() {
                "s" => {
                    p.attack_interval = number(card, "intervalTicks") as u32;
                    p.attack_ratio = number(card, "damageRatio");
                }
                "g1" => {
                    p.lucid = true;
                    p.lucid_bonus = number(card, "dreamBonus");
                }
                "g2" => {
                    p.depth = number(card, "maxDepth") as u32;
                    p.infection_count = number(card, "maxTargets") as u32;
                    p.infection_duration = number(card, "durationTicks") as u32;
                    p.infection_range = number(card, "radius");
                }
                "p" => {
                    p.walk_interval = number(card, "intervalTicks") as u32;
                    p.walk_count = number(card, "maxTargets") as u32;
                    p.walk_ratio = number(card, "damageRatio");
                }
                _ => return Err(format!("unknown Succubus card {tag}")),
            }
        }
    }
    if !found {
        return Err("Succubus cards require a Succubus tower".into());
    }
    Ok(())
}

fn army_profile(catalog: &Value, key: &str) -> Result<army::Profile, String> {
    let kind = match key {
        "army_clerk_t1" => 1,
        "army_drill_sergeant_t2" => 2,
        "army_quartermaster_t2" => 3,
        "army_guard_t1" => 4,
        "army_military_police_t2" => 5,
        "army_mp_commander_t3" => 6,
        "army_gop_sentry_t2" => 7,
        "army_outpost_chief_t3" => 8,
        "army_recruit_t1" => 9,
        "army_specialist_t2" => 10,
        "army_platoon_leader_t3" => 11,
        "army_gunner_t2" => 12,
        "army_battery_chief_t3" => 13,
        _ => return Err(format!("unknown Army tower {key}")),
    };
    let item = &catalog["abilities"][key];
    let global = &catalog["abilities"]["army_global"];
    if !global.is_object() {
        return Err("missing Army stats".into());
    }
    let g = |name: &str| number(global, name);
    let v = |name: &str| item.get(name).and_then(Value::as_f64).unwrap_or(0.);
    Ok(army::Profile {
        kind,
        ranks: kind >= 9,
        command_step: 20,
        next_scan: -1,
        corporal: g("corporalService").round() as u32,
        sergeant: g("sergeantService").round() as u32,
        staff: g("staffSergeantService").round() as u32,
        first: g("corporalAttackMultiplier"),
        second: g("sergeantAttackMultiplier"),
        third: g("staffSergeantAttackMultiplier"),
        corporal_bonus: g("corporalDamageBuff"),
        sergeant_bonus: g("sergeantDamageBuff"),
        staff_bonus: g("staffSergeantDamageBuff"),
        haste: g("staffSergeantAttackSpeedBuff"),
        command_radius: g("commandRadius"),
        command_cap: g("maxCommandBonus"),
        rate: v("serviceRateBonus").max(0.) - v("serviceRatePenalty").max(0.),
        radius: v("serviceRateRadius").max(0.),
        reduction: v("damageReduction").clamp(0., 0.85),
        splash: v("splashDamageRatio").clamp(0., 1.),
        area: v("splashRadius").max(0.),
        discharge: g("dischargeService").round() as u32,
        medal_gain: v("medalValueBonus").max(0.),
        refund_bonus: v("dischargeRefundBonus").max(0.),
        base_refund: g("dischargeRefundRatio"),
        ..Default::default()
    })
}

#[derive(Default, Debug)]
struct ArmyOptions {
    cards: Vec<String>,
    service: Vec<u32>,
    medals: Option<f64>,
    reserves: Vec<String>,
}
impl ArmyOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        if !sides.iter().flatten().any(|d| d.army.is_some()) {
            if self.cards.is_empty()
                && self.service.is_empty()
                && self.medals.is_none()
                && self.reserves.is_empty()
            {
                return Ok(());
            }
            return Err("Army options require an Army tower".into());
        }
        if !self.reserves.is_empty() && !self.cards.iter().any(|v| v == "p") {
            return Err("Army reserves require the reserve card p".into());
        }
        let global = &catalog["abilities"]["army_global"];
        let medal = army::medal(
            self.medals.unwrap_or(0.),
            number(global, "maxMedals"),
            number(global, "medalDamageBonus"),
        );
        let mut ranked = false;
        for side in sides {
            if !side.iter().any(|m| m.army.is_some()) {
                continue;
            }
            let mut idx = 0;
            for (i, d) in side.iter_mut().enumerate() {
                let Some(p) = &mut d.army else {
                    continue;
                };
                p.z = i as i32;
                p.medal = medal;
                if p.ranks {
                    ranked = true;
                    if !self.service.is_empty() {
                        p.service = self.service[idx % self.service.len()];
                        idx += 1;
                    }
                }
                for tag in &self.cards {
                    let card =
                        &catalog["augmentRules"]["parameters"][format!("semiontd:job_army_{tag}")];
                    if !card.is_object() {
                        return Err(format!("missing Army augment {tag}"));
                    }
                    match tag.as_str() {
                        "s" => p.promotion = number(card, "killsRequired") as u32,
                        "g1" => {
                            p.required = number(card, "attacksRequired") as u32;
                            p.veteran = number(card, "damageRatio");
                        }
                        "g2" => p.ticket = true,
                        "p" => {}
                        _ => return Err(format!("unknown Army augment {tag}")),
                    }
                }
            }
            for id in &self.reserves {
                if side.len() >= 128 {
                    return Err("reserve exceeds the 128 tower limit".into());
                }
                let mut reserve = defender(catalog, id, 1)?;
                let p = reserve
                    .army
                    .as_mut()
                    .filter(|p| p.ranks)
                    .ok_or("reserve must be a ranked Army tower")?;
                let card = &catalog["augmentRules"]["parameters"]["semiontd:job_army_p"];
                p.copy = true;
                p.z = side.len() as i32;
                reserve.actor.stats.health *= number(card, "healthRatio");
                reserve.actor.stats.damage *= number(card, "damageRatio");
                side.push(reserve);
            }
        }
        if !ranked && !self.service.is_empty() {
            return Err("Army service requires a ranked Army tower".into());
        }
        Ok(())
    }
}

fn ocean_profile(catalog: &Value, key: &str) -> Result<ocean::Profile, String> {
    let role = match key {
        "ocean_water_t1" | "ocean_water_t2" | "ocean_water_t3" => ocean::SOURCE,
        "ocean_pufferfish_t1" | "ocean_guardian_t2" | "ocean_elder_guardian_t3" => ocean::TANK,
        "ocean_tropical_fish_t1" | "ocean_tropical_fish_t2" | "ocean_tropical_fish_t3" => {
            ocean::SUPPORT
        }
        "ocean_squid_t1" | "ocean_glow_squid_t2" | "ocean_dolphin_t3" => ocean::HEALER,
        "ocean_salmon_t1" | "ocean_salmon_t2" | "ocean_salmon_t3" => ocean::SALMON,
        "ocean_cod_t1" | "ocean_cod_t2" | "ocean_cod_t3" => ocean::COD,
        _ => return Err(format!("unknown Ocean tower {key}")),
    };
    let item = &catalog["abilities"][key];
    let global = &catalog["abilities"]["ocean_global"];
    if !item.is_object() || !global.is_object() {
        return Err(format!("missing Ocean stats {key}"));
    }
    let g = |name: &str| number(global, name);
    let v = |name: &str| item[name].as_f64().unwrap_or(0.);
    Ok(ocean::Profile {
        role,
        initial: if role == ocean::SOURCE {
            0.
        } else {
            g("initialWater")
        },
        boost: 1.,
        cap: g("waterSoftCap"),
        scale: g("waterScale"),
        dry_damage: g("dehydratedDamageMultiplier"),
        dry_slow: g("dehydratedAttackSpeedReduction"),
        dry_loss: g("dehydrationMaxHealthDamagePerSecond"),
        income_scale: g("incomeCoefficientMultiplier"),
        empower: g("empoweredAbilityWaterThreshold"),
        effect: g("empoweredAbilityEffectMultiplier"),
        cost_scale: g("empoweredAbilityWaterCostMultiplier"),
        decay: g("waterSupplyStackDecay"),
        stop: g("waterSupplyStopThreshold"),
        coefficient: v("waterDamageCoefficient"),
        attack_cost: v("attackWaterCost"),
        splash: v("splashDamageRatio"),
        radius: v("splashRadius"),
        splash_cost: v("splashWaterCost"),
        income_cost: v("incomeWaterCost"),
        ability_cost: v("abilityWaterCost"),
        buff_damage: v("damageBonus"),
        buff_speed: v("attackSpeedBonus"),
        buff_time: v("buffDurationTicks").round() as u32,
        support_radius: v("supportRadius"),
        support_interval: v("supportIntervalTicks").round() as u32,
        heal: v("healAmount"),
        heal_radius: v("healRadius"),
        heal_interval: v("healIntervalTicks").round() as u32,
        reduction: v("damageReduction"),
        transfer_cap: v("transferCap"),
        transfer_radius: v("transferRadius"),
        transfer_time: v("transferCooldownTicks").round() as u32,
        transfer_cost: v("transferWaterCost"),
        supply_radius: v("supplyRadius"),
        supply_interval: v("supplyIntervalTicks").round() as u32,
        supply: v("waterPerSupply"),
        opening: v("waveStartWater"),
        ..Default::default()
    })
}

#[derive(Default, Debug)]
struct OceanOptions {
    cards: Vec<String>,
    water: Option<f64>,
}
impl OceanOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        let mut combat = false;
        for side in sides {
            for (i, d) in side.iter_mut().enumerate() {
                let Some(p) = &mut d.ocean else {
                    continue;
                };
                p.z = i as i32;
                found = true;
                if p.role != ocean::SOURCE {
                    combat = true;
                    if let Some(water) = self.water {
                        p.initial = water;
                    }
                }
                for tag in &self.cards {
                    let card =
                        &catalog["augmentRules"]["parameters"][format!("semiontd:job_ocean_{tag}")];
                    if !card.is_object() {
                        return Err(format!("missing Ocean augment {tag}"));
                    }
                    match tag.as_str() {
                        "s" => p.recycle = true,
                        "g1" => {
                            p.boost = number(card, "supplyMultiplier");
                            p.minimum = number(card, "openingWater");
                        }
                        "g2" => {
                            p.threshold = number(card, "waterPerCharge");
                            p.current = number(card, "damageRatio");
                            p.current_radius = number(card, "radius");
                            p.current_count = number(card, "targets") as u32;
                        }
                        "p" => {
                            p.period = number(card, "periodTicks") as u32;
                            p.duration = number(card, "durationTicks") as u32;
                        }
                        _ => return Err(format!("unknown Ocean augment {tag}")),
                    }
                }
            }
        }
        if !found && !self.cards.is_empty() {
            return Err("Ocean cards require an Ocean tower".into());
        }
        if !combat && self.water.is_some() {
            return Err("initial water requires an Ocean combat tower".into());
        }
        Ok(())
    }
}

fn illager_profile(catalog: &Value, key: &str) -> Result<illager::Profile, String> {
    let policy = match key {
        "illager_illusioner_low_t3" | "illager_witch_low_t2" => illager::LOW,
        "illager_illusioner_high_t3" | "illager_witch_high_t2" => illager::HIGH,
        "illager_evoker_single_t3" | "illager_pillager_captain_single_t2" => illager::INCOME,
        "illager_vindicator_t1"
        | "illager_vindicator_captain_t2"
        | "illager_ravager_t3"
        | "illager_pillager_t1"
        | "illager_pillager_captain_splash_t2"
        | "illager_evoker_splash_t3"
        | "illager_vex_t1" => illager::DEFAULT,
        _ => return Err(format!("unknown Illager tower {key}")),
    };
    let item = &catalog["abilities"][key];
    let raid = &catalog["abilities"]["illager_raid"];
    if !item.is_object() || !raid.is_object() {
        return Err(format!("missing Illager stats {key}"));
    }
    let v = |key: &str| item[key].as_f64().unwrap_or(0.);
    let g = |key: &str| number(raid, key);
    Ok(illager::Profile {
        policy,
        origin: true,
        maximum: g("gaugeMax").round() as u32,
        wave: g("waveKillGauge").round() as u32,
        income: g("incomeKillGauge").round() as u32,
        death: g("illagerTowerDeathGauge").round() as u32,
        marked: g("markedKillBonusGauge").round() as u32,
        duration: g("timedEffectDurationTicks").round() as u32,
        power: g("damagePercentPerTower"),
        power_cap: g("damageBonusCap"),
        speed: g("attackSpeedPercentPerTower"),
        speed_cap: g("attackSpeedBonusCap"),
        reduction: v("raidDamageReduction"),
        income_bonus: v("incomeDamageBonus"),
        raid_income: v("raidIncomeDamageBonus"),
        raid_marked: v("raidMarkedDamageBonus"),
        mark: v("markDamageTakenBonus"),
        mark_time: v("markDurationTicks").round() as u32,
        force: v("forceTargetRadius"),
        raid_time: v("raidMarkDurationBonusTicks").round() as u32,
        raid_mark: v("raidMarkDamageTakenBonus"),
        raid_force: v("raidForceTargetRadiusBonus"),
        low: v("raidLowHealthMarkDamageTakenBonus"),
        high: v("raidHighHealthMarkDamageTakenBonus"),
        splash: v("splashDamageRatio"),
        radius: v("splashRadius"),
        raid_splash: v("raidSplashDamageRatioBonus"),
        raid_radius: v("raidSplashRadiusBonus"),
        ..Default::default()
    })
}

#[derive(Default, Debug)]
struct IllagerOptions {
    cards: Vec<String>,
    gauge: Option<u32>,
}

impl IllagerOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        for side in sides {
            for (index, d) in side.iter_mut().enumerate() {
                let Some(p) = &mut d.illager else { continue };
                found = true;
                p.z = index as i32;
                p.initial_gauge = self.gauge.unwrap_or(0);
                if p.initial_gauge > p.maximum {
                    return Err("initial gauge exceeds gaugeMax".into());
                }
                for tag in &self.cards {
                    let card = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_illager_towers_{tag}")];
                    if !card.is_object() {
                        return Err(format!("missing Illager augment {tag}"));
                    }
                    match tag.as_str() {
                        "s" => {
                            p.omen = true;
                            p.omen_time = number(card, "markDurationTicks") as u32;
                            p.omen_bonus = number(card, "markDamageBonus");
                        }
                        "g1" => {
                            p.ambush = true;
                            p.haste = number(card, "attackSpeedBonus");
                            p.haste_ticks = number(card, "durationTicks") as u32;
                        }
                        "g2" => {
                            p.transfer_radius = number(card, "radius");
                            p.transfer_count = number(card, "targetCount") as u32;
                            p.transfer_ratio = number(card, "damageRatio");
                        }
                        "p" => {
                            p.threshold = (number(card, "gaugePerVolley") as u32).max(1);
                            p.volley = number(card, "damageRatio");
                        }
                        _ => return Err(format!("unknown Illager augment {tag}")),
                    }
                }
            }
        }
        if !found && (!self.cards.is_empty() || self.gauge.is_some()) {
            return Err("Illager options require an Illager tower".into());
        }
        Ok(())
    }
}

fn resonance_profile(catalog: &Value, key: &str) -> Result<resonance::Profile, String> {
    let role = match key.split_once('_').map(|pair| pair.1) {
        Some("resonance_focus_moobloom") => resonance::FOCUS,
        Some("resonance_wave_moobloom") => resonance::WAVE,
        Some("resonance_frost_moobloom") => resonance::FROST,
        Some("resonance_amplify_moobloom") => resonance::AMPLIFY,
        _ => return Err(format!("unknown resonance tower {key}")),
    };
    let item = &catalog["abilities"][key];
    if !item.is_object() {
        return Err(format!("missing resonance stats {key}"));
    }
    let v = |key: &str| item[key].as_f64().unwrap_or(0.);
    Ok(resonance::Profile {
        role,
        range: v("linkRange"),
        limit: v("maxLinksPerTower").round() as u32,
        cap: v("maxResonanceLevel").round() as u32,
        first: v("level1RequiredLinks").round() as u32,
        second: v("level2RequiredLinks").round() as u32,
        third: v("level3RequiredLinks").round() as u32,
        focus1: v("focusLevel1AttackSpeedBonus"),
        focus2: v("focusLevel2AttackSpeedBonus"),
        focus3: v("focusLevel3AttackSpeedBonus"),
        damage2: v("focusLevel2DamageBonus"),
        damage3: v("focusLevel3DamageBonus"),
        wave_speed: v("waveLevel1AttackSpeedBonus"),
        strike: v("focusStrikeDamageRatio"),
        strike_every: v("focusStrikeEveryAttacks").round() as u32,
        wave_every: v("wavePulseEveryAttacks").round() as u32,
        splash2: v("waveLevel2SplashDamageRatio"),
        splash3: v("waveLevel3SplashDamageRatio"),
        radius2: v("waveLevel2SplashRadius"),
        radius3: v("waveLevel3SplashRadius"),
        wave_radius: v("wavePulseRadius"),
        wave_damage: v("wavePulseDamageRatio"),
        ice_duration1: v("frostLevel1SlowTicks").round() as u32,
        ice_duration2: v("frostLevel2SlowTicks").round() as u32,
        ice_duration3: v("frostLevel3SlowTicks").round() as u32,
        ice1: v("frostLevel1SlowMagnitude"),
        ice2: v("frostLevel2SlowMagnitude"),
        ice3: v("frostLevel3SlowMagnitude"),
        fatigue1: v("frostLevel1AttackSpeedReductionMagnitude"),
        fatigue2: v("frostLevel2AttackSpeedReductionMagnitude"),
        fatigue3: v("frostLevel3AttackSpeedReductionMagnitude"),
        ice_range: v("frostAuraRange"),
        ice_aura2: v("frostLevel2AuraDamageVsSlowedBonus"),
        ice_aura3: v("frostLevel3AuraDamageVsSlowedBonus"),
        ice_every: v("frostPulseEveryAttacks").round() as u32,
        ice_radius: v("frostPulseRadius"),
        ice_damage: v("frostPulseDamageRatio"),
        pulse_slow: v("frostPulseSlowMagnitude"),
        pulse_fatigue: v("frostPulseAttackSpeedReductionMagnitude"),
        pulse_ticks: v("frostPulseSlowTicks").round() as u32,
        bloom_range: v("bloomAuraRange"),
        bloom_aura2: v("bloomLevel2AuraAttackSpeedBonus"),
        bloom_aura3: v("bloomLevel3AuraAttackSpeedBonus"),
        reduce1: v("bloomLevel1DamageReduction"),
        reduce2: v("bloomLevel2DamageReduction"),
        reduce3: v("bloomLevel3DamageReduction"),
        bloom_every: v("bloomProtectEveryAttacks").round() as u32,
        bloom_radius: v("bloomProtectRadius"),
        heal: v("bloomProtectHealRatio"),
        protect: v("bloomProtectDamageReduction"),
        protect_ticks: v("bloomProtectTicks").round() as u32,
        ..Default::default()
    })
}

fn resonance_cards(
    catalog: &Value,
    sides: &mut [Vec<Defender>; 2],
    cards: &[String],
) -> Result<(), String> {
    let mut found = false;
    for side in sides {
        for (index, d) in side.iter_mut().enumerate() {
            let Some(p) = &mut d.resonance else { continue };
            found = true;
            p.order = index as u32;
            // The first tile is the center of a nine-tile group. Subsequent groups extend along Z.
            let (x, z) = [
                (0, 0),
                (-1, 0),
                (1, 0),
                (0, -1),
                (0, 1),
                (-1, -1),
                (1, -1),
                (-1, 1),
                (1, 1),
            ][index % 9];
            p.x = x;
            p.z = z + 3 * (index / 9) as i32;
            for tag in cards {
                let card = &catalog["augmentRules"]["parameters"]
                    [format!("semiontd:job_resonance_towers_{tag}")];
                if !card.is_object() {
                    return Err(format!("missing resonance augment {tag}"));
                }
                match tag.as_str() {
                    "s" => p.friend = true,
                    "g1" => {
                        p.remote = true;
                        p.required = number(card, "requiredLinks") as u32;
                        p.remote_range = number(card, "linkRange");
                        p.health_bonus = number(card, "maxHealthBonus");
                        p.damage_bonus = number(card, "damageBonus");
                    }
                    "g2" => {
                        p.harmony_every = number(card, "everyAttacks") as u32;
                        p.harmony_ratio = number(card, "damageRatio");
                        p.harmony_radius = number(card, "radius");
                        p.harmony_limit = number(card, "maxTargets") as u32;
                    }
                    "p" => {
                        p.period = (number(card, "intervalTicks") as u32).max(1);
                        p.maximum = number(card, "maxTowers") as u32;
                    }
                    _ => return Err(format!("unknown resonance augment {tag}")),
                }
            }
        }
    }
    if !found && !cards.is_empty() {
        return Err("resonance cards require at least one resonance tower".into());
    }
    Ok(())
}

fn nether_profile(catalog: &Value, key: &str) -> Result<nether::Profile, String> {
    let role = match key {
        "nether_strider_t1" => nether::STRIDER,
        "nether_piglin_t2" => nether::PIGLIN,
        "nether_piglin_brute_t3" => nether::PIGLIN_BRUTE,
        "nether_hoglin_t1" => nether::HOGLIN,
        "nether_zoglin_t2" => nether::ZOGLIN,
        "nether_zombified_piglin_t3" => nether::ZOMBIFIED_PIGLIN,
        "nether_magma_cube_t1" => nether::MAGMA_CUBE,
        "nether_blaze_t2" => nether::BLAZE,
        "nether_ghast_t3" => nether::GHAST,
        "nether_skeleton_t1" => nether::SKELETON,
        "nether_wither_skeleton_t2" => nether::WITHER_SKELETON,
        "nether_wither_t3" => nether::WITHER,
        _ => return Err(format!("unknown nether tower {key}")),
    };
    let globals = &catalog["abilities"]["nether_global"];
    let item = &catalog["abilities"][key];
    if !globals.is_object() || !item.is_object() {
        return Err(format!("missing nether stats {key}"));
    }
    let v = |key: &str| item[key].as_f64().unwrap_or(0.);
    let g = |key: &str| number(globals, key);
    Ok(nether::Profile {
        role,
        low: g("lowHealthThreshold"),
        critical: g("criticalHealthThreshold"),
        damage_cap: g("lowHealthDamageBonusCap"),
        damage_rate: g("damagePerMissingHealth"),
        steal_cap: g("lifeStealBonusCap"),
        steal_rate: g("lifeStealPerMissingHealth"),
        decay: g("netherDecayMaxHealthRatioPerSecond"),
        zombie_decay: g("zombieDecayMaxHealthRatioPerSecond"),
        revive: g("zombieReviveHealthRatio"),
        steal: item["netherLifeStealRatio"]
            .as_f64()
            .unwrap_or_else(|| g("netherLifeStealRatio")),
        zombie_steal: item["zombieLifeStealRatio"]
            .as_f64()
            .unwrap_or_else(|| g("zombieLifeStealRatio")),
        steal_bonus: v("lifeStealBonus"),
        speed: v("missingHealthAttackSpeedBonusCap"),
        zombie_speed: v("zombieMissingHealthAttackSpeedBonusCap"),
        haste: v("zombieAttackSpeedBonus"),
        reduction: v("criticalDamageReduction"),
        income: v("incomeDamageBonus"),
        high: v("highHealthThreshold"),
        tank: v("tankDamageBonus"),
        tank_steal: v("tankLifeStealBonus"),
        slow_decay: v("decayReductionRatio"),
        slow_ticks: v("decayReductionTicks").round() as u32,
        kill: v("killDamageBonus"),
        kill_ticks: v("killDamageBonusTicks").round() as u32,
        boost: v("zombieTransitionDamageBonus"),
        boost_ticks: v("zombieTransitionDamageBonusTicks").round() as u32,
        splash: v("splashDamageRatio"),
        radius: v("splashRadius"),
        zombie_radius: v("zombieSplashRadiusBonus"),
        low_radius: v("lowHealthSplashRadiusBonus"),
        pulse: v("pulseDamageRatio"),
        pulse_radius: v("pulseRadius"),
        interval: v("pulseIntervalTicks").round() as u32,
        burst: v("zombieTransitionPulseDamageRatio"),
        burst_radius: v("zombieTransitionPulseRadius"),
        extra: v("extraAttackDamageRatio"),
        every: v("extraAttackEvery").round() as u32,
        secondary: v("secondaryRange"),
        mark: v("markDamageTakenBonus"),
        zombie_mark: v("zombieMarkDamageTakenBonus"),
        stacks: v("maxMarkStacks").round() as u32,
        critical_mark: v("criticalMarkDamageTakenBonus"),
        duration: v("markDurationTicks").round() as u32,
        cleave: v("criticalSplashDamageRatio"),
        cleave_radius: v("criticalSplashRadius"),
        execute: v("lowTargetHealthThreshold"),
        execute_bonus: v("lowTargetDamageBonus"),
        giant: v("highHealthDamageBonus"),
        zombie_execute: v("zombieExecuteThreshold"),
        zombie_bonus: v("zombieExecuteDamageBonus"),
        kill_steal: v("criticalKillLifeStealRatio"),
        mark1: 1,
        mark2: 2,
        special: 3,
        ..Default::default()
    })
}

#[derive(Default, Debug)]
struct NetherOptions {
    cards: Vec<String>,
    health: Option<f64>,
}

impl NetherOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        for d in sides.iter_mut().flatten() {
            let Some(p) = &mut d.nether else { continue };
            found = true;
            p.initial = d.actor.stats.health * self.health.unwrap_or(1.);
            for tag in &self.cards {
                let card =
                    &catalog["augmentRules"]["parameters"][format!("semiontd:job_nether_{tag}")];
                if !card.is_object() {
                    return Err(format!("missing nether augment {tag}"));
                }
                match tag.as_str() {
                    "s" => p.blood = number(card, "healthRatio"),
                    "g1" => {
                        p.hot = number(card, "decayReduction");
                        p.critical = number(card, "healthThreshold");
                    }
                    "g2" => {
                        p.phase = number(card, "durationTicks") as u32;
                        p.phase_ratio = number(card, "damageRatio");
                        p.phase_radius = number(card, "radius");
                    }
                    "p" => {
                        p.delay = number(card, "reviveDelayTicks") as u32;
                        p.totem_hp = number(card, "reviveHealthRatio");
                        p.totem_bonus = number(card, "damageBonus");
                    }
                    _ => return Err(format!("unknown nether augment {tag}")),
                }
            }
        }
        if !found && (!self.cards.is_empty() || self.health.is_some()) {
            return Err("nether options require at least one nether tower".into());
        }
        Ok(())
    }
}

fn neutral_profile(catalog: &Value, item: &Value, key: &str) -> Result<neutral::Profile, String> {
    use neutral::*;
    let card = item["augmentId"].as_str().ok_or("missing augment ID")?;
    let values = &catalog["augmentRules"]["parameters"][card];
    if !values.is_object() {
        return Err(format!("missing parameters for {card}"));
    }
    let v = |name: &str| number(values, name);
    let n = |name: &str| (v(name) as u32).max(1);
    let mut p = Profile {
        previous_tier: 1,
        growth: [v("healthPerTier"), v("powerPerTier"), v("areaPerTier")],
        check: 20,
        ..Default::default()
    };
    p.kind = match key {
        "augment_folding_barricade" => {
            p.amount = v("damagePerHitCap");
            WALL
        }
        "augment_pulse_relay" => {
            p.hits = n("attacksPerCharge");
            p.ratio = v("chargedDamageRatio");
            RELAY
        }
        "augment_barrier_core" => {
            p.ratio = v("redirectRatio");
            BARRIER
        }
        "augment_giant_hunter" => {
            p.threshold = v("minimumRange");
            p.ratio = v("maxHealthDamageRatio");
            p.amount = v("bossMaxHealthDamageRatio");
            HUNTER
        }
        "augment_emergency_bell" => {
            p.check = n("checkTicks");
            p.limit = v("maxHeals") as u32;
            p.threshold = v("healthThreshold");
            p.amount = v("healCap");
            p.ratio = v("healRatio");
            BELL
        }
        "augment_capacitor_post" => {
            p.limit = n("maxCharges");
            p.interval = n("chargeTicks");
            p.amount = v("chargeDamage");
            POST
        }
        "augment_ambush_workshop" => {
            p.check = n("checkTicks");
            p.limit = n("mineTargets");
            p.amount = v("mineDamage");
            p.radius = v("damageRadius");
            p.threshold = v("triggerRadius");
            p.enabled = 7;
            WORKSHOP
        }
        "augment_starlight_cocoon" => {
            p.hatch_hp = v("hatchedHealth");
            p.amount = v("hatchedDamage");
            p.hatch_range = v("hatchedRange");
            p.needed = n("hatchWaves");
            p.interval = n("hatchedIntervalTicks");
            COCOON
        }
        "augment_ordnance_factory" => {
            p.amount = v("shellDamage");
            p.radius = v("shellRadius");
            p.interval = n("shellIntervalTicks");
            p.hits = n("shellTargets");
            p.limit = n("maxShells");
            p.cost = n("emeraldPerShell");
            FACTORY
        }
        _ => return Err(format!("{key} has no standalone skill model yet")),
    };
    Ok(p)
}

#[derive(Debug, Default)]
struct NeutralOptions {
    paid: Option<u32>,
    waves: Option<u32>,
}
impl NeutralOptions {
    fn apply(&self, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let (mut factory, mut cocoon) = (false, false);
        for d in sides.iter_mut().flatten() {
            let Some(p) = &mut d.neutral else { continue };
            match p.kind {
                neutral::FACTORY => {
                    p.paid = self.paid.unwrap_or_default().into();
                    factory = true;
                }
                neutral::COCOON => {
                    p.successes = self.waves.unwrap_or_default();
                    cocoon = true;
                }
                _ => {}
            }
        }
        if self.paid.is_some() && !factory {
            return Err("augment-paid requires augment_ordnance_factory".into());
        }
        if self.waves.is_some() && !cocoon {
            return Err("cocoon-waves requires augment_starlight_cocoon".into());
        }
        Ok(())
    }
}

fn pet_profile(catalog: &Value, id: &str) -> Result<Pet, String> {
    use semion_combat::pet::{BIRD, CAT, DOG, OWNER};
    let (tier, name) = id.split_once("_pet_").ok_or("invalid pet id")?;
    let role = match name {
        "butler" | "trainer" | "keeper" if matches!(tier, "t1" | "t2") => OWNER,
        "dog" => DOG,
        "cat" => CAT,
        "bird" => BIRD,
        _ => return Err(format!("unknown pet {id}")),
    };
    if !matches!(tier, "t1" | "t2" | "t3") {
        return Err(format!("unknown pet tier {tier}"));
    }
    let a = |key: &str| number(&catalog["abilities"][id], key);
    let g = |key: &str| number(&catalog["abilities"]["pet_global"], key);
    let mut p = Pet {
        role,
        radius: 1,
        rounds: 1,
        cap_scale: 1.,
        ..Default::default()
    };
    if role == OWNER {
        p.grant = a("bondGrantBase");
        p.exponent = a("bondGrantExponent");
        p.cap_scale = a("bondCapMultiplier").max(1.);
        p.walk_base = a("walkBondBase");
        p.per_tile = a("walkBondPerEmptyTile");
        p.flat = a("walkBondFlat");
    } else {
        let dog = &catalog["abilities"][format!("{tier}_pet_dog")];
        p.power = g("bondAttackPerPoint");
        p.growth = g("bondHealthPerPoint");
        p.lost = g("lostPetMultiplier").clamp(0., 1.);
        p.passive = g("bondPerRound");
        p.kills = (g("praiseKillsPerBond") as u32).max(1);
        p.praise_limit = g("praiseCapPerRound");
        p.cap = a("bondCap");
        p.threshold = a("bondToUpgrade");
        p.mate_damage = number(dog, "packDamagePerPackMate");
        p.mate_health = number(dog, "packHealthPerPackMate");
        match role {
            DOG => p.reduction = a("adultDamageReduction").clamp(0., 1.),
            CAT => {
                p.solo = a("soloDamageBonus");
                p.splash = a("adultSplashRadius");
                p.targets = a("adultSplashMaxTargets") as u32;
                p.splash_ratio = a("adultSplashDamageRatio").clamp(0., 1.);
            }
            BIRD => p.heal = a("healRatio").clamp(0., 2.),
            _ => unreachable!(),
        }
    }
    Ok(p)
}

#[derive(Default, Debug)]
struct PetOptions {
    cards: Vec<String>,
    rounds: Option<u32>,
}
impl PetOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        use semion_combat::pet::OWNER;
        let mut found = false;
        let mut eligible = false;
        for side in sides {
            let mut chosen = false;
            for d in side {
                let Some(p) = &mut d.pet else { continue };
                found = true;
                p.rounds = self.rounds.unwrap_or(1);
                for card in &self.cards {
                    let params = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_pet_towers_{card}")];
                    let get = |k: &str| number(params, k);
                    match card.as_str() {
                        "s" => p.radius = (get("yardRadius") as u32).max(1),
                        "g1" => {
                            if p.role != OWNER && !chosen {
                                chosen = true;
                                eligible = true;
                                p.hits = (get("hitsRequired") as u32).max(1);
                                p.allies = get("maxAllies") as u32;
                                p.assist = get("damageRatio");
                            }
                        }
                        "g2" => {
                            p.early = true;
                            p.early_patients = get("healTargets") as u32;
                        }
                        "p" => {
                            p.family = true;
                            p.patients = get("healTargets") as u32;
                        }
                        _ => return Err(format!("unknown pet card {card}")),
                    }
                }
            }
        }
        if !found && (!self.cards.is_empty() || self.rounds.is_some()) {
            return Err("pet options require a Pet tower".into());
        }
        if !eligible && self.cards.iter().any(|s| s == "g1") {
            return Err("pet g1 requires a companion".into());
        }
        Ok(())
    }
}

fn gamble_profile(catalog: &Value, id: &str) -> Result<Gamble, String> {
    use semion_combat::gamble::{BETTOR, DICE, Form, Poker, SLOTS, Support, TABLE};
    let (role, form) = match id {
        "gamble_gambler" => (BETTOR, 0),
        "gamble_king" => (BETTOR, 1),
        "gamble_dark_king" => (BETTOR, 2),
        "gamble_dice_t1" | "gamble_dice_t2" | "gamble_dice_t3" => (DICE, 0),
        "gamble_spectator_t1" | "gamble_spectator_t2" | "gamble_spectator_t3" => (SLOTS, 0),
        "gamble_poker_table" => (TABLE, 0),
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    let g = |key: &str| number(&catalog["abilities"]["gamble_global"], key);
    let cfg = &catalog["abilities"][id];
    let v = |key: &str| cfg[key].as_f64().unwrap_or_default();
    let mut p = Gamble {
        role,
        form,
        ..Default::default()
    };
    match role {
        BETTOR => {
            let royal = |id: &str| -> Result<Form, String> {
                let t = catalog["towers"]
                    .as_array()
                    .unwrap()
                    .iter()
                    .find(|t| t["id"] == id)
                    .ok_or_else(|| format!("missing {id}"))?;
                let ability = &catalog["abilities"][id];
                Ok(Form {
                    hp: number(t, "maxHealth"),
                    damage: number(t, "damage"),
                    magic: number(ability, "baseMagicDamage"),
                    range: number(t, "range"),
                    interval: number(t, "attackIntervalTicks") as u32,
                    splash: g("baseSplashRadius") + number(ability, "splashRadiusBonus").max(0.),
                })
            };
            p.king = royal("gamble_king")?;
            p.dark = royal("gamble_dark_king")?;
            p.magic = v("baseMagicDamage");
            p.splash = g("baseSplashRadius") + v("splashRadiusBonus").max(0.);
            p.splash_ratio = g("splashDamageRatio");
            p.score_cap = g("maxGambleScore");
            p.rates = [
                g("maxHealthPerScore"),
                g("damagePerScore"),
                g("rangePerScore"),
            ];
            p.win = g("oddEvenWinScore");
            p.loss = g("oddEvenLossScore");
            p.compound = g("twoDiceCompoundMinSum").round().clamp(2., 12.) as u32;
            p.insurance_chance = g("abilityRewardChance");
            p.insurance_fraction = g("lossInsuranceReduction");
            p.reverse_chance = -1.;
            p.failure_factor = 1.;
            p.king_threshold = g("kingPromotionScore");
            p.dark_threshold = g("darkKingPromotionScoreMagnitude");
            for (i, entry) in p.odds.iter_mut().enumerate() {
                let sum = i + 2;
                *entry = if sum <= 5 {
                    -g(&format!("twoDiceLoss{sum}"))
                } else {
                    g(&format!("twoDiceGain{sum}"))
                };
            }
            p.different = g("slotDifferentScore");
            for (i, symbol) in ["IronNugget", "Iron", "Copper", "Gold", "Emerald", "Diamond"]
                .iter()
                .enumerate()
            {
                p.pairs[i] = g(&format!("slotPair{symbol}"));
                p.triples[i] = g(&format!("slotTriple{symbol}"));
            }
        }
        DICE | SLOTS => {
            p.support = Support {
                minimum: v("minimumRoll").round().clamp(1., 6.) as u32,
                power: v("supportPowerMultiplier"),
                positive: [
                    g("supportPositiveRangeUnit"),
                    g("supportPositiveRegenUnit"),
                    g("supportPositiveDamageUnit"),
                    g("supportPositiveMaxHealthUnit"),
                ],
                negative: [
                    g("supportNegativeRangeUnit"),
                    g("supportNegativeHealthLossUnit"),
                    g("supportNegativeDamageUnit"),
                    g("supportNegativeMaxHealthUnit"),
                ],
                slot_damage: v("slotBaseDamage"),
                slot_health: v("slotBaseHealth"),
                slot_regen: v("slotBaseRegeneration"),
                links: g("maxSpectatorsPerGambler").round().max(1.) as usize,
                diamond: v("jackpotDiamondReward").round() as u32,
                active: true,
                ..Default::default()
            };
        }
        TABLE => {
            p.poker = Poker {
                divisor: v("healthScoreDivisor"),
                min_bonus: v("normalMinHealthBonus"),
                max_bonus: v("normalMaxHealthBonus"),
                special_threshold: v("specialScoreThreshold"),
                death_radius: v("deathRadius"),
                death_ratio: v("deathDamageRatio"),
                upgraded_ratio: v("upgradedDeathDamageRatio"),
                debuff: v("debuffReduction"),
                debuff_ticks: v("debuffDurationTicks").round() as u32,
                ..Default::default()
            };
        }
        _ => unreachable!(),
    }
    Ok(p)
}

#[derive(Default, Debug)]
struct GambleOptions {
    cards: Vec<String>,
    purchases: u64,
    wager: u32,
}
impl GambleOptions {
    fn bets(&mut self, v: &str) -> Result<(), String> {
        if self.purchases != 0 {
            return Err("duplicate gamble-bets".into());
        }
        for (i, k) in v.split(',').map(str::trim).enumerate() {
            if i >= 17 {
                return Err("expected at most 17 purchases per replay".into());
            }
            let code = match k {
                "odd" => 1,
                "even" => 2,
                "two" => 3,
                "slots" => 4,
                _ => return Err(format!("unknown purchase {k}")),
            };
            self.purchases |= code << (3 * i);
        }
        Ok(())
    }

    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        use semion_combat::gamble::{BETTOR, TABLE};
        let (mut found, mut bettor, mut poker) = (false, false, false);
        for d in sides.iter_mut().flatten() {
            let Some(p) = &mut d.gamble else { continue };
            found = true;
            if p.role == BETTOR {
                bettor = true;
                p.plan = self.purchases;
            }
            if p.role == TABLE {
                poker = true;
                p.poker.wager = self.wager;
            }
            for card in &self.cards {
                let params =
                    &catalog["augmentRules"]["parameters"][format!("semiontd:job_gamble_{card}")];
                let get = |k: &str| number(params, k);
                match card.as_str() {
                    "s" => p.support.opposite = get("oppositeEffectRatio"),
                    "g1" => p.support.twice = true,
                    "g2" => {
                        p.reverse_chance = get("statReversalChance");
                        p.failure_factor = get("failureScoreMultiplier");
                    }
                    "p" => {
                        p.attempts = get("maxAttempts") as u32;
                        p.max_charges = get("maxCharges") as u32;
                        p.penalty = get("allFailedScoreLoss");
                        p.jackpot_ratio = get("jackpotDamageRatio");
                        p.jackpot_radius = get("jackpotRadius");
                        p.jackpot_limit = get("maxTargets") as usize;
                    }
                    _ => return Err(format!("unknown gamble card {card}")),
                }
            }
        }
        if !found && !self.cards.is_empty() {
            return Err("gamble-cards require a Gamble tower".into());
        }
        if !bettor && self.purchases != 0 {
            return Err("gamble-bets require a gambler".into());
        }
        if !poker && self.wager != 0 {
            return Err("poker-bet requires a poker table".into());
        }
        Ok(())
    }
}

fn city_profile(catalog: &Value, id: &str) -> Result<CityProfile, String> {
    use semion_combat::ancient::{CATALYST, SENSOR, SHRIEKER, WARDEN};
    let role = match id {
        "ancient_city_catalyst_t1" | "ancient_city_catalyst_t2" | "ancient_city_catalyst_t3" => {
            CATALYST
        }
        "ancient_city_sensor_t1" | "ancient_city_sensor_t2" | "ancient_city_sensor_t3" => SENSOR,
        "ancient_city_shrieker_t1" | "ancient_city_shrieker_t2" | "ancient_city_shrieker_t3" => {
            SHRIEKER
        }
        "ancient_city_warden_t1"
        | "ancient_city_warden_t2"
        | "ancient_city_warden_t3"
        | "ancient_city_warden_t4" => WARDEN,
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    let global = &catalog["abilities"]["ancient_city_global"];
    let g = |key: &str| number(global, key).max(0.);
    let cfg = &catalog["abilities"][id];
    let v = |key: &str| cfg[key].as_f64().unwrap_or_default().max(0.);
    let catalyst = role == CATALYST;
    Ok(CityProfile {
        role,
        active: true,
        damage: number(cfg, "magicDamage"),
        cooldown: number(
            cfg,
            if catalyst {
                "retaliationCooldownTicks"
            } else {
                "magicCooldownTicks"
            },
        )
        .round()
        .max(1.) as u32,
        radius: v(if catalyst {
            "retaliationRadius"
        } else {
            "magicRadius"
        }),
        reduction: v("sculkDamageReduction"),
        mark: v("markDamageBonus"),
        mark_ticks: v("markDurationTicks").round() as u32,
        health_ratio: v(if role == WARDEN {
            "missingHealthDamageRatio"
        } else {
            "currentHealthDamageRatio"
        }),
        slow: v("slowMagnitude"),
        slow_ticks: v("slowDurationTicks").round() as u32,
        secondary: v("secondaryDamageRatio"),
        targets: v("targetCount").round().max(1.) as usize,
        extra: v("sculkExtraTargets").round() as usize,
        resonance_cap: g("resonanceDamageCap"),
        full: g("resonanceFullAt").round() as u32,
        max: g("maxSculk").round() as u32,
        growth_cap: g("deathSpreadCapPerRound").round() as u32,
        cap: g("maxCombinedDamageBonus"),
        income: g("incomeMagicDamageMultiplier"),
        ..Default::default()
    })
}

#[derive(Debug, Default)]
struct CityOptions {
    cards: Vec<String>,
    sculk: Option<u32>,
}
impl CityOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        for board in sides {
            let Some(first) = board.iter().position(|d| d.city.is_some()) else {
                continue;
            };
            found = true;
            let cfg = &catalog["abilities"]["ancient_city_global"];
            let count = |key: &str| number(cfg, key).round().max(0.) as u32;
            let max = count("maxSculk");
            let initial = self.sculk.unwrap_or_else(|| count("initialSculk"));
            if initial > max {
                return Err("city-sculk exceeds maxSculk".into());
            }
            let z = (first as f64 - (board.len() - 1) as f64 / 2.).floor() as i32;
            let mut domain = Territory::default();
            // The simulator uses a flat open lane. A real match sends a bounded terrain snapshot.
            let span = (f64::from(max).sqrt() * 0.75).ceil() as i32 + 2;
            if span > 127 {
                return Err("synthetic city floor exceeds 65,536 cells".into());
            }
            for x in -span..=span {
                for dz in -span..=span {
                    domain.allow((x, z + dz), -1);
                }
            }
            domain.spread((0, z), initial, false);
            domain.spread(
                (0, z),
                count("waveStartSpread").min(max.saturating_sub(domain.count())),
                false,
            );
            board[first].terrain = Some(std::sync::Arc::new(domain));
            for (order, d) in board.iter_mut().enumerate() {
                let Some(p) = &mut d.city else {
                    continue;
                };
                p.order = order as u32;
                for tag in &self.cards {
                    let params = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_ancient_city_{tag}")];
                    let get = |key: &str| number(params, key).max(0.);
                    match tag.as_str() {
                        "s" => {
                            p.detected = true;
                            p.share_radius = get("radius");
                            p.share_limit = get("targets") as usize;
                        }
                        "g1" => p.unlimited = true,
                        "g2" => {
                            p.sonic = true;
                            p.targets += get("extraTargets") as usize;
                            p.secondary = get("secondaryRatio");
                        }
                        "p" => {
                            p.pulse_centers = get("centers") as usize;
                            p.pulse_limit = get("targets") as usize;
                            p.pulse_cooldown = get("cooldownTicks") as u32;
                            p.pulse_ratio = get("damageRatio");
                            p.pulse_radius = get("radius");
                        }
                        _ => return Err(format!("unknown city card {tag}")),
                    }
                }
            }
        }
        if !found && (!self.cards.is_empty() || self.sculk.is_some()) {
            return Err("City options require Ancient City towers".into());
        }
        Ok(())
    }
}

fn warlock_profile(catalog: &Value, id: &str, base: Stats) -> Result<Warlock, String> {
    use semion_combat::end::Stack;
    use semion_combat::warlock::{BASE, MELEE, RANGED};
    let (path, core) = match id {
        "base_warlock_tower" => (BASE, true),
        "melee_warlock_tower" => (MELEE, true),
        "ranged_warlock_tower" => (RANGED, true),
        "t1_slave" | "t2_slave" | "t3_slave" => (MELEE, false),
        "t1_ranged_slave" | "t2_ranged_slave" | "t3_ranged_slave" => (RANGED, false),
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    let global = &catalog["abilities"]["warlock_global"];
    let g = |key: &str| number(global, key).max(0.);
    let cfg = &catalog["abilities"][id];
    let v = |key: &str| cfg[key].as_f64().unwrap_or_default().max(0.);
    let count = |key: &str| v(key).round().min(i32::MAX as f64) as u32;
    let stack = |key: &str| Stack {
        step: count(&format!("{key}Every")).max(1),
        bonus: v(&format!("{key}Step")),
        cap: v(&format!("{key}Cap")),
    };
    let defense = if path == RANGED {
        let amount = v("defense").min(1.);
        Stack {
            step: (count("defenseThreshold") + 1).min(i32::MAX as u32),
            bonus: amount,
            cap: amount,
        }
    } else {
        Stack {
            bonus: v("defenseStep").min(1.),
            cap: v("defenseCap").min(1.),
            ..stack("defense")
        }
    };
    Ok(Warlock {
        path,
        core,
        priority: base.priority,
        sacrifice_damage: base.damage,
        sacrifice_interval: base.interval,
        center_y: 1.5,
        radius: if path == BASE {
            v("sacrificeRadius")
        } else {
            g("sacrificeRadius")
        },
        trigger: v("threshold").min(1.),
        completion: g("absorptionHeal"),
        hp_keep: v("permanentHealth"),
        damage_keep: v("permanentDamage"),
        round_stat: v("roundStat"),
        hp_threshold: v("healthThreshold"),
        hp_scale: v("healthScale"),
        damage_threshold: v("damageThreshold"),
        damage_scale: v("damageScale"),
        speed_step: v("speedStep"),
        speed_cap: g("speedCap").round() as u32,
        minimum: g("minInterval").round().max(1.) as u32,
        pet_health: v("petHealth"),
        pet_health_cap: v("petHealthCap"),
        pet_damage: v("petDamage"),
        pet_damage_cap: v("petDamageCap"),
        splash_ratio: v("splashDamage"),
        life: stack("life"),
        splash: stack("splash"),
        defense,
        required: g("awakeningKills").round() as u32,
        awaken_threshold: g("awakeningThreshold").min(1.),
        awaken_heal: v("awakeningHeal"),
        awaken_damage: v("awakeningDamage"),
        movement: v("awakeningMoveSpeed"),
        regen: v("awakeningRegeneration"),
        regen_interval: count("awakeningRegenerationTicks").max(1),
        death_radius: v("deathEffectRadius"),
        death_ticks: count("deathEffectDurationTicks").max(1),
        debuff: v(if path == MELEE {
            "towerDamageTakenBonus"
        } else {
            "attackSpeedReduction"
        })
        .min(1.),
        ..Default::default()
    })
}

#[derive(Debug, Default)]
struct WarlockOptions {
    cards: Vec<String>,
    previous: Option<(u32, u32, f64, f64)>,
}
impl WarlockOptions {
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        for side in sides {
            let cores = side
                .iter()
                .filter(|d| d.warlock.is_some_and(|p| p.core))
                .count();
            if cores == 0 {
                continue;
            }
            found = true;
            // Partnership permits a second purchase. Never create a second core automatically.
            let max_cores = if self.cards.iter().any(|tag| tag == "p") {
                2
            } else {
                1
            };
            if cores > max_cores {
                return Err("expected one warlock core or up to two with --warlock-cards p".into());
            }
            let base = side.iter().any(|d| {
                d.warlock
                    .is_some_and(|p| p.core && p.path == semion_combat::warlock::BASE)
            });
            for d in side.iter_mut() {
                if base && d.warlock.is_none() {
                    let stats = d.actor.stats;
                    d.warlock = Some(Warlock {
                        path: semion_combat::warlock::OTHER,
                        priority: stats.priority,
                        sacrifice_damage: stats.damage,
                        sacrifice_interval: stats.interval,
                        center_y: 1.5,
                        excluded: d.end.is_some_and(|p| p.temporary),
                        ..Default::default()
                    });
                }
                let Some(p) = &mut d.warlock else { continue };
                if !p.core {
                    continue;
                }
                if let Some((total, kills, health, damage)) = self.previous {
                    p.total = total;
                    p.kills = kills;
                    p.unlocked = kills > 0 && kills >= p.required;
                    p.permanent_health = health;
                    p.permanent_damage = damage;
                }
                for tag in &self.cards {
                    let params = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_warlock_towers_{tag}")];
                    let param = |key: &str| number(params, key).max(0.);
                    match tag.as_str() {
                        "s" => p.testament = param("damageRatio"),
                        "g1" => {
                            p.growth = param("growthBonus");
                            p.explosion_radius = param("radius");
                            p.explosion_limit = param("maxTargets") as usize;
                            p.explosion_ratio = param("healthRatio");
                        }
                        "g2" => {
                            p.g2 = true;
                            p.g2_damage = param("damageBonus");
                            p.awaken_threshold = param("healthThreshold");
                        }
                        "p" => p.partner = true,
                        _ => return Err(format!("unknown Warlock card {tag}")),
                    }
                }
            }
        }
        if !found && (!self.cards.is_empty() || self.previous.is_some()) {
            return Err("Warlock options require a warlock core".into());
        }
        Ok(())
    }
}

fn parse_history(data: &str, what: &str) -> Result<(u32, u32, f64, f64), String> {
    let parts = data.split(',').map(str::trim).collect::<Vec<_>>();
    if parts.len() != 4 {
        return Err(format!("expected {what}, permanent HP and damage"));
    }
    let count = |s: &str| {
        s.parse::<u32>()
            .ok()
            .filter(|v| *v <= i32::MAX as u32)
            .ok_or("invalid history count")
    };
    let bonus = |s: &str| {
        s.parse::<f64>()
            .ok()
            .filter(|v| v.is_finite() && *v >= 0.)
            .ok_or("invalid permanent contribution")
    };
    Ok((
        count(parts[0])?,
        count(parts[1])?,
        bonus(parts[2])?,
        bonus(parts[3])?,
    ))
}

fn end_profile(catalog: &Value, id: &str) -> Result<End, String> {
    use semion_combat::end::{CORE, CRYSTAL, SHULKER, Stack};
    let (kind, tier) = match id {
        "base_ender_dragon" => (CORE, 0),
        "t1_shulker_tower" => (SHULKER, 1),
        "t2_shulker_tower" => (SHULKER, 2),
        "t3_shulker_tower" => (SHULKER, 3),
        "t1_endermite_tower" => (CRYSTAL, 1),
        "t2_enderman_tower" => (CRYSTAL, 2),
        "t3_end_crystal_tower" => (CRYSTAL, 3),
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    let cfg = &catalog["abilities"]["end_global"];
    let get = |key: &str| number(cfg, key);
    let val = |key: &str| get(key).round().max(0.) as u32;
    let stack = |key: &str| Stack {
        step: val(&format!("{key}Stacks")).max(1),
        bonus: get(&format!("{key}Step")),
        cap: get(&format!("{key}Cap")),
    };
    Ok(End {
        kind,
        tier,
        reduction: if kind == SHULKER {
            number(&catalog["abilities"][id], "damageReduction").clamp(0., 1.)
        } else {
            0.
        },
        duration: val("transferTicks").max(1),
        complete_heal: get("transferHeal"),
        pulse: get("transferHealRatio"),
        hp_round: get("roundHealthRatio"),
        hp_keep: get("permanentHealthRatio"),
        damage_round: get("roundDamageRatio"),
        damage_keep: get("permanentDamageRatio"),
        hp_threshold: get("healthThreshold"),
        hp_scale: get("healthScale"),
        damage_threshold: get("damageThreshold"),
        damage_scale: get("damageScale"),
        evolve: get("dragonEvolution"),
        dragon_damage: get("dragonFinalDamage"),
        dragon_range: get("dragonRangeBonus"),
        splash_ratio: get("splashDamageRatio"),
        steal: stack("lifeSteal"),
        armor: stack("damageReduction"),
        regen: stack("regeneration"),
        reach: stack("attackRange"),
        speed_step: val("attackSpeedStacks").max(1),
        speed_ticks: val("attackSpeedStep"),
        speed_cap: val("attackSpeedCap"),
        speed_min: val("attackSpeedMinimumTicks").max(1),
        round_step: val("transferAttackSpeedStacks").max(1),
        round_ticks: val("transferAttackSpeedStep"),
        splash: [1, 2, 3, 4, 5].map(|i| val(&format!("splash{i}")).max(1)),
        radius_step: get("splashStep"),
        radius_cap: get("splashCap"),
        ..Default::default()
    })
}

#[derive(Debug, Default)]
struct EndOptions {
    cards: Vec<String>,
    previous: Option<(u32, u32, f64, f64)>,
}
impl EndOptions {
    fn history(&mut self, data: &str) -> Result<(), String> {
        if self.previous.is_some() {
            return Err("duplicate End history".into());
        }
        self.previous = Some(parse_history(data, "shulker stacks, crystal stacks")?);
        Ok(())
    }
    fn apply(&self, catalog: &Value, sides: &mut [Vec<Defender>; 2]) -> Result<(), String> {
        let mut found = false;
        for side in sides {
            let mut twin = None;
            for (idx, d) in side.iter_mut().enumerate() {
                let Some(p) = &mut d.end else {
                    continue;
                };
                p.order = idx as u32;
                if p.kind != semion_combat::end::CORE {
                    continue;
                }
                if twin.is_some() {
                    return Err("only one original End core per lane".into());
                }
                found = true;
                if let Some((shulkers, crystals, hp, damage)) = self.previous {
                    p.shulkers = shulkers;
                    p.crystals = crystals;
                    p.permanent_health = hp;
                    p.permanent_damage = damage;
                }
                let mut ratio = None;
                for tag in &self.cards {
                    let c = &catalog["augmentRules"]["parameters"]
                        [format!("semiontd:job_end_towers_{tag}")];
                    let v = |key: &str| number(c, key);
                    match tag.as_str() {
                        "s" => {
                            p.mine_limit = v("maxTargets") as usize;
                            p.mine_radius = v("radius");
                            p.mine_ratio = v("healthRatio");
                        }
                        "g1" => {
                            p.duration = semion_combat::end::duration(
                                p.duration.into(),
                                v("durationMultiplier"),
                            ) as u32;
                            p.per_charge = (v("transfersPerCharge") as u32).max(1);
                            p.growth = v("damageRatio");
                        }
                        "g2" => {
                            p.period = (v("intervalTicks") as u32).max(1);
                            p.shots = v("shots") as u32;
                            p.gap = v("burstIntervalTicks") as u32;
                            p.length = v("length");
                            p.width = v("width");
                            p.targets = v("maxTargets") as usize;
                            p.breath_ratio = v("damageRatio");
                        }
                        "p" => ratio = Some(v("statRatio")),
                        _ => return Err(format!("unknown End card {tag}")),
                    }
                }
                twin = Some((idx, ratio));
            }
            if let Some((idx, Some(ratio))) = twin {
                let mut copy = side[idx].clone();
                let p = copy.end.as_mut().unwrap();
                let mut state = p.starting();
                let hp = p.max_health(state, copy.actor.stats.health);
                // The twin freezes the newly hatched phantom, before the first evolution check.
                p.evolve = f64::MAX;
                p.refresh(&mut state, copy.actor.stats, hp);
                p.frozen = true;
                p.temporary = true;
                p.stored_damage = state.attack * ratio;
                copy.actor.stats.health = hp * ratio;
                copy.actor.stats.range = state.range;
                copy.actor.stats.interval = state.interval;
                side.push(copy);
            }
        }
        if !found && (!self.cards.is_empty() || self.previous.is_some()) {
            return Err("End options require a base_ender_dragon".into());
        }
        Ok(())
    }
}

fn insect_profile(catalog: &Value, id: &str, adv: bool) -> Result<Insect, String> {
    let role = id.strip_prefix("adv_").unwrap_or(id);
    let tier = match role {
        "insect_spawner" => 0,
        "insect_silverfish_t1" | "insect_cave_spider_t1" | "insect_bee_t1" => 1,
        "insect_endermite_t2" | "insect_spider_t2" | "insect_bee_t2" => 2,
        "insect_endermite_t3" | "insect_spider_t3" | "insect_bee_t3" => 3,
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    let bee = role.starts_with("insect_bee_");
    let abilities = &catalog["abilities"];
    let cfg = &abilities[if adv {
        "adv_insect_global"
    } else {
        "insect_global"
    }];
    let get = |key: &str| number(cfg, key);
    let fresh = tier == 1 && !adv;
    Ok(Insect {
        tier,
        advanced: adv,
        contact: if bee {
            get("contactDetonationRange")
        } else {
            0.
        },
        radius: get(if tier == 1 {
            "tier1DeathExplosionRadius"
        } else {
            "deathExplosionRadius"
        }),
        ratio: get(match tier {
            1 => "tier1DeathExplosionHealthRatio",
            2 => "tier2DeathExplosionHealthRatio",
            _ => "deathExplosionHealthRatio",
        }),
        base_ticks: get(if bee {
            "beeReviveBaseTicks"
        } else {
            "reviveBaseTicks"
        }) as u32,
        increment: get(if bee {
            "beeReviveIncrementTicks"
        } else {
            "reviveIncrementTicks"
        }) as u32,
        link: number(
            &abilities[if adv {
                "adv_insect_spawner"
            } else {
                "insect_spawner"
            }],
            "reviveRadius",
        ),
        fresh_hp: if fresh {
            get("freshPowerMultiplier")
        } else {
            1.
        },
        fresh_taken: if fresh {
            get("freshDamageTakenMultiplier")
        } else {
            1.
        },
        loss: if adv {
            0.
        } else {
            get("reviveHealthLossRatio")
        },
        penalty: if adv {
            0.
        } else {
            get("deathDamageTakenPerStack")
        },
        initial: if adv { get("initialHealthRatio") } else { 1. },
        molt: if adv { get("healthPerRevival") } else { 0. },
        reduction: abilities[id]["damageReduction"].as_f64().unwrap_or(0.),
        ..Default::default()
    })
}

fn insect_cards(
    catalog: &Value,
    sides: &mut [Vec<Defender>; 2],
    cards: &[String],
    veteran: bool,
) -> Result<(), String> {
    let mut applied = false;
    for p in sides
        .iter_mut()
        .flatten()
        .filter_map(|d| d.insect.as_mut())
        .filter(|p| !p.advanced)
    {
        applied = true;
        if veteran {
            p.fresh_hp = 1.;
            p.fresh_taken = 1.;
        }
        for tag in cards {
            let c =
                &catalog["augmentRules"]["parameters"][format!("semiontd:job_insect_towers_{tag}")];
            let get = |key: &str| number(c, key);
            match tag.as_str() {
                "s" => p.shell = true,
                "p" => p.colony = true,
                "g1" => {
                    p.hatch_count = get("revivalCount") as u32;
                    p.hatch_discount = get("waitReduction");
                    p.hatch_limit = get("maxNeighbors") as usize;
                    p.hatch_radius = get("radius");
                    p.hatch_ticks = get("neighborReductionTicks") as u32;
                }
                "g2" if p.tier != 0 => {
                    p.brood = get("spawnCount") as usize;
                    p.capacity = get("activeCap") as usize;
                    if p.capacity > 65536 {
                        return Err("larval pool exceeds the match capacity".into());
                    }
                    p.scale = get("statRatio");
                }
                "g2" => {}
                "g3" | "s2" => {
                    p.evolution_hp += get("maxHealthBonus");
                    p.evolution_taken += get("incomingDamageBonus");
                }
                _ => return Err(format!("invalid insect card {tag}")),
            }
        }
    }
    if !applied && (veteran || !cards.is_empty()) {
        return Err("insect options require an ordinary insect board".into());
    }
    Ok(())
}

fn animal_adv(catalog: &Value, id: &str) -> Result<Pack, String> {
    let skill = &catalog["abilities"][id];
    let v = |k: &str| skill[k].as_f64().unwrap_or(0.);
    let (kind, tier) = match id {
        "adv_t1_pig_tower" => (advanced::PIG, 1),
        "adv_t2_pig_tower" => (advanced::PIG, 2),
        "adv_t3_pig_tower" => (advanced::PIG, 3),
        "adv_t4_pig_leader_tower" => (advanced::PIG, 4),
        "adv_t1_wolf_tower" => (advanced::WOLF, 1),
        "adv_t2_wolf_dps_tower" => (advanced::WOLF, 2),
        "adv_t3_wolf_dps_tower" => (advanced::WOLF, 3),
        "adv_t4_wolf_leader_tower" => (advanced::WOLF, 4),
        "adv_t1_rabbit_tower" => (advanced::RABBIT, 1),
        "adv_t2_rabbit_tower" => (advanced::RABBIT, 2),
        "adv_t3_rabbit_tower" => (advanced::RABBIT, 3),
        "adv_t4_rabbit_leader_tower" => (advanced::RABBIT, 4),
        "adv_t1_fox_tower" => (advanced::FOX, 1),
        "adv_t2_fox_tower" => (advanced::FOX, 2),
        "adv_t3_fox_tower" => (advanced::FOX, 3),
        "adv_t4_fox_leader_tower" => (advanced::FOX, 4),
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    Ok(Pack {
        kind,
        tier,
        limit: number(skill, "maxStacks") as u32,
        survivor: number(
            &catalog["abilities"]["adv_animal_global"],
            "fullStackSurvivorMultiplier",
        ),
        per_damage: v("damagePerStack"),
        per_health: v("healthPerStack"),
        per_interval: v("intervalReductionPerStack"),
        full_interval: v("maxStackExtraIntervalReduction") as i32,
        full_damage: v("maxStackDamageBonus"),
        full_defense: v("damageReduction"),
        extra: v("extraAttackDamageRatio"),
        radius: v("splashRadius"),
        splash: v("splashDamageRatio"),
        leader_hp: v("leaderMaxHealthBonus"),
        leader_damage: v("leaderDamageBonus"),
        leader_interval: v("leaderAttackIntervalReductionTicks").round() as i32,
        leader_radius: v("leaderRangeBonus"),
        leader_defense: v("leaderDamageReductionBonus"),
        leader_splash: v("leaderSplashDamageRatioBonus"),
        leader_threshold: v("leaderExecuteThresholdBonus"),
        leader_cap: v("leaderExecuteThresholdCap"),
        leader_execute: v("leaderExecuteDamageBonus"),
        threshold: v("executeHealthThreshold"),
        per_threshold: v("executeThresholdPerStack"),
        threshold_cap: v("maxExecuteHealthThreshold"),
        execute: v("executeDamageBonusRatio"),
        per_execute: v("executeDamageBonusPerStack"),
        kill_gain: v("killBonusDamage"),
        kill_cap: v("killBonusDamageCap"),
        ..Default::default()
    })
}
fn undead_adv(catalog: &Value, id: &str, stats: Stats) -> Result<Legacy, String> {
    let skill = &catalog["abilities"][id];
    let value = |k: &str| skill[k].as_f64().unwrap_or(0.);
    let kind = match id {
        "adv_t1_skeleton_tower" => 0,
        "adv_t2_melee_tower" | "adv_t3_melee_tower" => advanced::MELEE,
        "adv_t2_ranged_skeleton_tower" | "adv_t3_ranged_skeleton_tower" => advanced::RANGED,
        "adv_t1_zombie_tower" | "adv_t2_zombie_tower" => advanced::ZOMBIE,
        "adv_t3_zombie_tower" => advanced::DROWNED,
        "adv_t1_undead_animal_tower" => advanced::HORSE,
        "adv_t2_undead_animal_tower" => advanced::SKELETON_HORSE,
        _ => return Err(format!("{id} has no standalone skill model yet")),
    };
    Ok(Legacy {
        kind,
        base_damage: stats.damage,
        base_health: stats.health,
        caps: [
            "attackCap",
            "healthCap",
            "horseAttackCap",
            "drownedHealthCap",
        ]
        .map(|k| number(&catalog["abilities"]["adv_undead_global"], k)),
        radius: value("legacyRadius"),
        ratio: value("legacyBonus"),
        flat: if kind == advanced::RANGED {
            value("legacyHorseAttack")
        } else {
            value("legacyDrownedHealth")
        },
        splash_radius: value("legacySplashRadius"),
        splash_ratio: value("legacySplashMaxRatio"),
        splash_targets: value("legacySplashTargets") as usize,
        ..Default::default()
    })
}

fn defender(catalog: &Value, name: &str, count: u32) -> Result<Defender, String> {
    let key = match name {
        "animal" => "t1_fox_tower",
        "thunder" => "thunder_squirrel_t3",
        "undead" => "t2_melee_tower",
        "demon_lord" => {
            let lord = &catalog["abilities"]["demon_lord_global"];
            return Ok(Defender {
                power: None,
                body: None,
                water: None,
                spells: Vec::new(),
                mage: None,
                frost: None,
                full_operation: false,
                queen: None,
                village: None,
                advanced: None,
                insect: None,
                end: None,
                warlock: None,
                city: None,
                gamble: None,
                pet: None,
                plant: None,
                hero: None,
                engineer: None,
                agency: None,
                pirate: None,
                legion: None,
                developer: None,
                fox: None,
                rival: None,
                dark: None,
                dream: None,
                army: None,
                ocean: None,
                illager: None,
                resonance: None,
                nether: None,
                neutral: None,
                field_type: 0,
                terrain: None,
                initial_mana: 0,
                actor: unit(
                    0,
                    Stats {
                        health: number(lord, "baseMaxHealth"),
                        damage: number(lord, "bladeDamage"),
                        range: 3.0,
                        interval: number(lord, "bladeAttackIntervalTicks") as u32,
                        ..Stats::default()
                    },
                    false,
                    0.0,
                    0.0,
                ),
            });
        }
        other => other,
    };
    let item = catalog["towers"]
        .as_array()
        .unwrap()
        .iter()
        .find(|t| t["id"] == key)
        .ok_or_else(|| format!("unknown tower id {key}"))?;
    if item["builderId"] == "semion-td:demon_lord_towers" {
        let mut hero = defender(catalog, "demon_lord", 1)?;
        hero.spells
            .push(lord_spell(&catalog["abilities"][key], key)?);
        return Ok(hero);
    }
    let mut actor = unit(
        0,
        Stats {
            health: number(item, "maxHealth"),
            damage: number(item, "damage"),
            range: number(item, "range"),
            priority: number(item, "aggroPriority"),
            speed: 0.1,
            interval: number(item, "attackIntervalTicks") as u32,
            ..Stats::default()
        },
        false,
        0.0,
        0.0,
    );
    if item["builderId"] == "semion-td:villager_towers"
        || item["builderId"] == "semion-td:villager_adv_towers"
    {
        actor.stats.speed = 0.23;
        return Ok(Defender {
            actor,
            power: None,
            body: None,
            water: None,
            spells: Vec::new(),
            mage: None,
            initial_mana: 0,
            frost: None,
            full_operation: false,
            queen: None,
            village: Some((key.to_string(), resident(catalog, key)?)),
            advanced: None,
            insect: None,
            end: None,
            warlock: None,
            city: None,
            gamble: None,
            pet: None,
            plant: None,
            hero: None,
            engineer: None,
            agency: None,
            pirate: None,
            legion: None,
            developer: None,
            fox: None,
            rival: None,
            dark: None,
            dream: None,
            army: None,
            ocean: None,
            illager: None,
            resonance: None,
            nether: None,
            neutral: None,
            field_type: 0,
            terrain: None,
        });
    }
    if item["builderId"] == "semion-td:queen_towers"
        || item["builderId"] == "semion-td:queen_adv_towers"
    {
        actor.stats.speed = 0.23;
        return Ok(Defender {
            actor,
            power: None,
            body: None,
            water: None,
            spells: Vec::new(),
            mage: None,
            initial_mana: 0,
            frost: None,
            full_operation: false,
            queen: Some(queen_actor(key)?),
            village: None,
            advanced: None,
            insect: None,
            end: None,
            warlock: None,
            city: None,
            gamble: None,
            pet: None,
            plant: None,
            hero: None,
            engineer: None,
            agency: None,
            pirate: None,
            legion: None,
            developer: None,
            fox: None,
            rival: None,
            dark: None,
            dream: None,
            army: None,
            ocean: None,
            illager: None,
            resonance: None,
            nether: None,
            neutral: None,
            field_type: 0,
            terrain: None,
        });
    }
    if item["builderId"] == "semion-td:frost" {
        let p = frost_config(catalog, key)?;
        if p.role.device() || p.role == semion_combat::frost::Role::Icebox {
            actor.stats.speed = 0.0;
        }
        return Ok(Defender {
            actor,
            power: None,
            body: None,
            water: None,
            spells: Vec::new(),
            mage: None,
            initial_mana: 0,
            frost: Some(p),
            full_operation: false,
            queen: None,
            village: None,
            advanced: None,
            insect: None,
            end: None,
            warlock: None,
            city: None,
            gamble: None,
            pet: None,
            plant: None,
            hero: None,
            engineer: None,
            agency: None,
            pirate: None,
            legion: None,
            developer: None,
            fox: None,
            rival: None,
            dark: None,
            dream: None,
            army: None,
            ocean: None,
            illager: None,
            resonance: None,
            nether: None,
            neutral: None,
            field_type: 0,
            terrain: None,
        });
    }
    if item["builderId"] == "semion-td:mage_towers" {
        actor.stats.speed = 0.0;
        let profile = mage_config(catalog, key)?;
        return Ok(Defender {
            actor,
            power: None,
            body: None,
            water: None,
            spells: Vec::new(),
            mage: Some(profile),
            frost: None,
            full_operation: false,
            queen: None,
            village: None,
            advanced: None,
            insect: None,
            end: None,
            warlock: None,
            city: None,
            gamble: None,
            pet: None,
            plant: None,
            hero: None,
            engineer: None,
            agency: None,
            pirate: None,
            legion: None,
            developer: None,
            fox: None,
            rival: None,
            dark: None,
            dream: None,
            army: None,
            ocean: None,
            illager: None,
            resonance: None,
            nether: None,
            neutral: None,
            field_type: 0,
            terrain: None,
            initial_mana: number(&catalog["abilities"]["mage_global"], "startingMana") as i32,
        });
    }
    let ability = &catalog["abilities"][key];
    let plant = if item["builderId"] == "semion-td:plant_towers" {
        actor.stats.speed = 0.;
        Some(plant_profile(catalog, key)?)
    } else {
        None
    };
    let hero = if item["builderId"] == "semion-td:hero_party" {
        actor.stats.speed = 0.23;
        Some(hero_profile(catalog, key)?)
    } else {
        None
    };
    let engineer = if item["builderId"] == "semion-td:engineer_towers" {
        Some(engineer_profile(catalog, key)?)
    } else {
        None
    };
    let agency = if item["builderId"] == "semion-td:future_agency_towers" {
        if actor.stats.damage > 0. {
            actor.stats.speed = 0.23;
        }
        Some(agency_profile(catalog, key, &actor)?)
    } else {
        None
    };
    let pirate = if item["builderId"] == "semion-td:pirate" {
        if actor.stats.damage > 0. {
            actor.stats.speed = 0.23;
        }
        Some(pirate_profile(catalog, key, number(item, "mineralCost"))?)
    } else {
        None
    };
    let legion = if item["builderId"] == "semion-td:legion_towers" {
        actor.stats.speed = 0.23;
        Some(legion_profile(
            catalog,
            key,
            number(item, "mineralCost") as u64,
        )?)
    } else {
        None
    };
    let developer = if item["builderId"] == "semion-td:developer" {
        actor.stats.speed = 0.23;
        Some(developer_profile(catalog, key, actor.stats.health)?)
    } else {
        None
    };
    let mut fox = None;
    let mut rival = None;
    if item["builderId"] == "semion-td:adversary_towers" {
        actor.stats.speed = 0.23;
        if key.ends_with("_rival") || key.ends_with("_rival_enhanced") {
            let g = &catalog["abilities"]["adversary_global"];
            let values = &catalog["abilities"][key];
            let points = number(values, "scorePerKill").round() as u32;
            if points == 0 {
                return Err(format!("invalid rival score for {key}"));
            }
            actor.stats.armor = number(values, "baseArmor");
            rival = Some(RivalDef {
                rival: fox::Rival {
                    player: 0,
                    points,
                    enhanced: key.ends_with("_enhanced"),
                },
                health_rate: number(g, "rivalRoundHealthGrowth"),
                damage_rate: number(g, "rivalRoundDamageGrowth"),
                armor_interval: number(g, "rivalArmorRoundInterval").round() as i32,
            });
        } else {
            fox = Some(fox_profile(catalog, key, &mut actor)?);
        }
    }
    let dream = if item["builderId"] == "semion-td:succubus" {
        let p = dream_profile(catalog, key, actor.stats.health)?;
        actor.stats.speed = if p.role == dreams::LULLABY { 0. } else { 0.23 };
        actor.damage_type = DamageType::Magic;
        Some(p)
    } else {
        None
    };
    let army = if item["builderId"] == "semion-td:army" {
        let p = army_profile(catalog, key)?;
        actor.stats.speed = if p.kind <= 3 { 0. } else { 0.23 };
        Some(p)
    } else {
        None
    };
    let ocean = if item["builderId"] == "semion-td:ocean" {
        let p = ocean_profile(catalog, key)?;
        actor.stats.speed = if p.role == ocean::SOURCE { 0. } else { 0.23 };
        Some(p)
    } else {
        None
    };
    let illager = if item["builderId"] == "semion-td:illager_towers" {
        actor.stats.speed = 0.23;
        Some(illager_profile(catalog, key)?)
    } else {
        None
    };
    let resonance = if item["builderId"] == "semion-td:resonance_towers" {
        actor.stats.speed = 0.23;
        Some(resonance_profile(catalog, key)?)
    } else {
        None
    };
    let nether = if item["builderId"] == "semion-td:nether" {
        actor.stats.speed = 0.23;
        Some(nether_profile(catalog, key)?)
    } else {
        None
    };
    let neutral = if item["availability"] == "AUGMENT" && key.starts_with("augment_") {
        let p = neutral_profile(catalog, item, key)?;
        actor.stats.speed = 0.;
        if matches!(
            p.kind,
            neutral::POST | neutral::COCOON | neutral::RELAY | neutral::BELL
        ) {
            actor.damage_type = DamageType::Magic;
        }
        Some(p)
    } else {
        None
    };
    let pet = if item["builderId"] == "semion-td:pet_towers" {
        let p = pet_profile(catalog, key)?;
        actor.stats.speed = if p.role == semion_combat::pet::OWNER {
            0.
        } else {
            0.23
        };
        Some(p)
    } else {
        None
    };
    let gamble = if item["builderId"] == "semion-td:gamble_towers" {
        let p = gamble_profile(catalog, key)?;
        actor.stats.speed = if p.role == semion_combat::gamble::BETTOR {
            0.23
        } else {
            0.
        };
        Some(p)
    } else {
        None
    };
    let city = if item["builderId"] == "semion-td:ancient_city" {
        actor.stats.speed = 0.23;
        actor.damage_type = DamageType::Magic;
        Some(city_profile(catalog, key)?)
    } else {
        None
    };
    let warlock = if item["builderId"] == "semion-td:warlock_towers" {
        actor.stats.speed = 0.23;
        Some(warlock_profile(catalog, key, actor.stats)?)
    } else {
        None
    };
    let end = if item["builderId"] == "semion-td:end_towers" {
        let p = end_profile(catalog, key)?;
        actor.stats.speed = if p.kind == 0 { 0.23 } else { 0. };
        Some(p)
    } else {
        None
    };
    let insect = if matches!(
        item["builderId"].as_str(),
        Some("semion-td:insect_towers" | "semion-td:insect_adv_towers")
    ) {
        let p = insect_profile(
            catalog,
            key,
            item["builderId"] == "semion-td:insect_adv_towers",
        )?;
        actor.stats.speed = if p.tier == 0 { 0. } else { 0.23 };
        Some(p)
    } else {
        None
    };
    let advanced = if item["builderId"] == "semion-td:undead_adv_towers" {
        actor.stats.speed = 0.23;
        Some(Advanced::Undead(undead_adv(catalog, key, actor.stats)?))
    } else if item["builderId"] == "semion-td:animal_adv_towers" {
        actor.stats.speed = 0.23;
        Some(Advanced::Animal(animal_adv(catalog, key)?))
    } else {
        None
    };
    let key = if matches!(advanced, Some(Advanced::Undead(_))) {
        key.strip_prefix("adv_").unwrap()
    } else {
        key
    };
    match key {
        _ if plant.is_some()
            || hero.is_some()
            || engineer.is_some()
            || agency.is_some()
            || pirate.is_some()
            || legion.is_some()
            || developer.is_some()
            || fox.is_some()
            || rival.is_some()
            || dream.is_some()
            || army.is_some()
            || ocean.is_some()
            || illager.is_some()
            || resonance.is_some()
            || nether.is_some()
            || neutral.is_some()
            || pet.is_some()
            || gamble.is_some()
            || city.is_some()
            || warlock.is_some()
            || end.is_some()
            || insect.is_some()
            || matches!(advanced, Some(Advanced::Animal(_))) => {}
        "t1_fox_tower" | "t2_fox_tower" | "t3_fox_tower" | "t4_fox_leader_tower" => {
            let stacks = (count - 1).min(number(ability, "maxStacks") as u32) as f64;
            let gain = number(ability, "killBonusDamage");
            actor.abilities.execute_threshold = semion_combat::builders::execute_threshold(
                number(ability, "executeHealthThreshold"),
                stacks,
                number(ability, "executeThresholdPerStack"),
                number(ability, "maxExecuteHealthThreshold"),
            );
            actor.abilities.monster_deaths_only = true;
            actor.abilities.death_damage_limit = number(ability, "killBonusDamageCap");
            actor.abilities.execute_bonus = number(ability, "executeDamageBonusRatio")
                + stacks * number(ability, "executeDamageBonusPerStack");
            actor.abilities.deaths = DeathBonus {
                range: actor.stats.range,
                damage: gain,
                cap: if gain > 0.0 { u32::MAX } else { 0 },
                health: 0.0,
            };
        }
        "t2_melee_tower" | "t3_melee_tower" => {
            if advanced.is_none() {
                actor.abilities.deaths = DeathBonus {
                    range: number(ability, "deathStackRange"),
                    damage: number(ability, "damagePerStack"),
                    cap: number(ability, "stackCap") as u32,
                    health: number(ability, "healthPerStack"),
                };
            }
            actor.abilities.splash_radius = number(ability, "splashRadius") as f32 as f64;
            actor.abilities.splash_ratio = number(ability, "splashDamageRatio") as f32 as f64;
            actor.abilities.lifesteal = number(ability, "lifeStealRatio");
        }
        "t1_pig_tower"
        | "t2_pig_tower"
        | "t3_pig_tower"
        | "t1_wolf_tower"
        | "t2_wolf_dps_tower"
        | "t3_wolf_dps_tower"
        | "t1_rabbit_tower"
        | "t2_rabbit_tower"
        | "t3_rabbit_tower"
        | "t4_pig_leader_tower"
        | "t4_rabbit_leader_tower"
        | "t4_wolf_leader_tower" => {
            let limit = number(ability, "maxStacks") as u32;
            let stacks = (count - 1).min(limit);
            let max = stacks == limit;
            let bonus = |field: &str| ability[field].as_f64().unwrap_or_default();
            actor.stats.damage = semion_combat::builders::stack_damage(
                actor.stats.damage,
                f64::from(stacks),
                number(ability, "damagePerStack"),
                if max {
                    bonus("maxStackDamageBonus")
                } else {
                    0.0
                },
            );
            actor.stats.interval = semion_combat::builders::pack_interval(
                actor.stats.interval as i32,
                f64::from(stacks),
                bonus("intervalReductionPerStack"),
                if max {
                    bonus("maxStackExtraIntervalReduction") as i32
                } else {
                    0
                },
            )
            .max(1) as u32;
            actor.stats.health += f64::from(stacks) * bonus("healthPerStack");
            if max {
                actor.abilities.extra_hit_ratio = bonus("extraAttackDamageRatio");
                actor.abilities.incoming_reduction = bonus("damageReduction");
            }
            if max || key.contains("wolf") {
                actor.abilities.splash_radius = bonus("splashRadius");
                actor.abilities.splash_ratio = bonus("splashDamageRatio");
            }
        }
        "t1_zombie_tower" => {
            actor.abilities.lifesteal = number(ability, "lifeStealRatio");
            actor.abilities.kill_bonus = number(ability, "killDamageBoost");
            actor.abilities.bonus_ticks = number(ability, "damageBoostTicks") as u32;
        }
        "t2_zombie_tower" | "t3_zombie_tower" => {
            actor.abilities.lifesteal = number(ability, "lifeStealRatio");
            actor.abilities.retaliation = semion_combat::undead::Retaliation {
                boost: number(ability, "damageBoostOnHit"),
                boost_ticks: number(ability, "damageBoostTicks") as u32,
                radius: number(ability, "thornRadius"),
                cooldown: number(ability, "thornCooldownTicks") as u32,
                heal: number(ability, "thornHealPerHit"),
                last_stand_ticks: if key == "t3_zombie_tower" {
                    number(ability, "lastStandTicks") as u32
                } else {
                    0
                },
            };
        }
        "t2_ranged_skeleton_tower" | "t3_ranged_skeleton_tower" => {
            actor.abilities.lifesteal = number(ability, "lifeStealRatio");
            actor.abilities.volley = semion_combat::undead::Volley {
                extra: number(ability, "extraTargets") as u32,
                bonus_range: number(ability, "extraTargetRangeBonus").max(0.0),
            };
            if advanced.is_none() {
                actor.abilities.death_damage_limit = number(ability, "stackDamageCap");
                actor.abilities.deaths = DeathBonus {
                    range: actor.stats.range,
                    damage: number(ability, "stackDamage"),
                    cap: if actor.abilities.death_damage_limit > 0.0 {
                        u32::MAX
                    } else {
                        0
                    },
                    health: 0.0,
                };
            }
        }
        "t1_undead_animal_tower" | "t2_undead_animal_tower" => {
            actor.abilities.aura = semion_combat::undead::Aura {
                radius: number(ability, "radius"),
                duration: number(ability, "debuffDurationTicks") as u32,
                interval: number(ability, "scanIntervalTicks") as u32,
                weaken: number(ability, "attackDamageReduction"),
                vulnerable: if key == "t2_undead_animal_tower" {
                    number(ability, "towerDamageTakenBonus")
                } else {
                    0.0
                },
            };
        }
        "t1_skeleton_tower" => {}
        "thunder_squirrel_t1"
        | "thunder_squirrel_t2"
        | "thunder_squirrel_t3"
        | "thunder_surge_t2"
        | "thunder_surge_t3"
        | "thunder_rod_t1"
        | "thunder_rod_copper"
        | "thunder_rod_storm"
        | "thunder_armadillo_t1"
        | "thunder_armadillo_insulated"
        | "thunder_armadillo_rubber"
        | "thunder_armadillo_grounded"
        | "thunder_armadillo_earth" => {
            return Ok(Defender {
                actor,
                power: Some(thunder(catalog, key)),
                body: None,
                water: None,
                spells: Vec::new(),
                mage: None,
                frost: None,
                full_operation: false,
                queen: None,
                village: None,
                advanced: None,
                insect: None,
                end: None,
                warlock: None,
                city: None,
                gamble: None,
                pet: None,
                plant: None,
                hero: None,
                engineer: None,
                agency: None,
                pirate: None,
                legion: None,
                developer: None,
                fox: None,
                rival: None,
                dark: None,
                dream: None,
                army: None,
                ocean: None,
                illager: None,
                resonance: None,
                nether: None,
                neutral: None,
                field_type: 0,
                terrain: None,
                initial_mana: 0,
            });
        }
        _ if key.starts_with("atlantis_") => {
            return Ok(Defender {
                actor,
                power: None,
                body: None,
                water: Some(atlantis(catalog, key)?),
                spells: Vec::new(),
                mage: None,
                frost: None,
                full_operation: false,
                queen: None,
                village: None,
                advanced: None,
                insect: None,
                end: None,
                warlock: None,
                city: None,
                gamble: None,
                pet: None,
                plant: None,
                hero: None,
                engineer: None,
                agency: None,
                pirate: None,
                legion: None,
                developer: None,
                fox: None,
                rival: None,
                dark: None,
                dream: None,
                army: None,
                ocean: None,
                illager: None,
                resonance: None,
                nether: None,
                neutral: None,
                field_type: 0,
                terrain: None,
                initial_mana: 0,
            });
        }
        _ if key.starts_with("body_") => {
            use semion_combat::body::{Profile as Body, Role};
            let role = match key.split('_').nth(1) {
                Some("heart") => Role::Heart,
                Some("brain") => Role::Brain,
                Some("skin") => Role::Skin,
                Some("eye") => Role::Eye,
                Some("genital") => Role::Paired,
                _ => return Err(format!("unsupported body role {key}")),
            };
            let value = |name: &str| ability[name].as_f64().unwrap_or_default();
            let organ = Body {
                role,
                radius: value("splashRadius") + value("extraTargetRadius"),
                ticks: (value("debuffTicks") + value("damageReductionTicks") + value("slowTicks"))
                    as u32,
                weaken: value("attackReduction"),
                vulnerable: value("damageTaken"),
                reduction: value("damageReductionPerStack"),
                width: value("lineWidth"),
                direction: [1.0, 0.0],
                extra: value("extraTargets") as u32,
                magic: value("magicProcDamage"),
                slow: value("slow"),
                cap: value("maxDeathStacks") as u32,
                per_reduction: value("stacksPerIntervalReduction") as u32,
                ..Body::default()
            };
            actor.stats.speed = 0.0;
            return Ok(Defender {
                actor,
                power: None,
                body: Some(organ),
                water: None,
                spells: Vec::new(),
                mage: None,
                frost: None,
                full_operation: false,
                queen: None,
                village: None,
                advanced: None,
                insect: None,
                end: None,
                warlock: None,
                city: None,
                gamble: None,
                pet: None,
                plant: None,
                hero: None,
                engineer: None,
                agency: None,
                pirate: None,
                legion: None,
                developer: None,
                fox: None,
                rival: None,
                dark: None,
                dream: None,
                army: None,
                ocean: None,
                illager: None,
                resonance: None,
                nether: None,
                neutral: None,
                field_type: 0,
                terrain: None,
                initial_mana: 0,
            });
        }
        _ => return Err(format!("{key} has no standalone skill model yet")),
    }
    Ok(Defender {
        actor,
        power: None,
        body: None,
        water: None,
        spells: Vec::new(),
        mage: None,
        frost: None,
        full_operation: false,
        queen: None,
        village: None,
        advanced,
        end,
        warlock,
        city,
        gamble,
        pet,
        plant,
        hero,
        engineer,
        agency,
        pirate,
        legion,
        developer,
        fox,
        rival,
        dark: None,
        dream,
        army,
        ocean,
        illager,
        resonance,
        nether,
        neutral,
        field_type: 0,
        terrain: None,
        insect,
        initial_mana: 0,
    })
}

fn roster(catalog: &Value, name: &str, count: u32) -> Result<Vec<Defender>, String> {
    let composition = match name {
        "plant" => {
            "t3_oak_seed_tower,t3_meadow_nova_tower,t3_meadow_tower,plant_gardener,t4_panda_tower"
        }
        "hero" => {
            "hero_party_hero,hero_party_knight_4,hero_party_archer_4,hero_party_priest_4,hero_party_bard_4"
        }
        "engineer" => {
            "engineer_copper_golem,engineer_plate_gold,engineer_redstone_dust,engineer_repeater_east,engineer_dispenser_t3"
        }
        "agency" => {
            "future_commander,future_agent_protection_g1,future_agent_combat_g2,future_agent_suppression_g2"
        }
        "pirate" => {
            "pirate_iron_swordsman,pirate_ancient_anchor,pirate_soul_reaver_deckhand,pirate_first_navigator,pirate_capablanca,pirate_legendary_ferryman"
        }
        "legion" => {
            "t2_slime_tower,t2_legion_chicken_tower,t2_penguin_tower,t2_parrot_tower,t3_extreme_goat_tower"
        }
        "developer" => {
            "developer_beta,developer_release,developer_test_build,developer_lts,developer_ops_center,developer_profiler"
        }
        "adversary" => {
            "adversary_fox_form_beacon_keeper,adversary_fox_form_shield_bearer,adversary_fox_form_sculk_core,adversary_breeze_rival,adversary_polar_bear_rival_enhanced"
        }
        "dreams" => {
            "succubus_sleepwalker_t3,succubus_dream_dust_t3,succubus_lullaby_t3,succubus_nightmare_t3,succubus"
        }
        "army" => {
            "army_mp_commander_t3,army_platoon_leader_t3,army_platoon_leader_t3,army_battery_chief_t3,army_drill_sergeant_t2,army_quartermaster_t2"
        }
        "ocean" => {
            "ocean_elder_guardian_t3,ocean_dolphin_t3,ocean_water_t3,ocean_tropical_fish_t3,ocean_salmon_t3,ocean_cod_t3"
        }
        "illager" => {
            "illager_ravager_t3,illager_illusioner_low_t3,illager_evoker_single_t3,illager_evoker_splash_t3,illager_illusioner_high_t3"
        }
        "resonance" => {
            "t3_resonance_focus_moobloom,t3_resonance_wave_moobloom,t3_resonance_frost_moobloom,t3_resonance_amplify_moobloom,t2_resonance_wave_moobloom,t1_resonance_frost_moobloom"
        }
        "nether" => {
            "nether_piglin_brute_t3,nether_zombified_piglin_t3,nether_ghast_t3,nether_wither_t3"
        }
        "augment-attack" => {
            "augment_giant_hunter,augment_ordnance_factory,augment_capacitor_post,augment_starlight_cocoon,augment_ambush_workshop"
        }
        "augment-support" => {
            "augment_folding_barricade,augment_pulse_relay,t1_fox_tower,t1_wolf_tower,augment_barrier_core,augment_emergency_bell"
        }
        "pet" => "t3_pet_dog,t2_pet_keeper,t3_pet_cat,t3_pet_bird",
        "gamble" => "gamble_gambler,gamble_dice_t3,gamble_spectator_t3,gamble_poker_table",
        "ancient-city" | "city" => {
            "ancient_city_catalyst_t3,ancient_city_sensor_t3,ancient_city_shrieker_t3,ancient_city_warden_t4"
        }
        "warlock" | "warlock-melee" => "melee_warlock_tower,t1_slave,t2_slave,t3_slave",
        "warlock-ranged" => "ranged_warlock_tower,t1_ranged_slave,t2_ranged_slave,t3_ranged_slave",
        "warlock-base" => "base_warlock_tower,t1_slave,t1_ranged_slave",
        "end" => {
            "base_ender_dragon,t1_shulker_tower,t2_shulker_tower,t3_shulker_tower,t1_endermite_tower,t2_enderman_tower,t3_end_crystal_tower"
        }
        "insect" => {
            "insect_silverfish_t1,insect_spider_t3,insect_spawner,insect_bee_t2,insect_endermite_t3"
        }
        "insect-adv" => {
            "adv_insect_silverfish_t1,adv_insect_spider_t3,adv_insect_spawner,adv_insect_bee_t2,adv_insect_endermite_t3"
        }
        "animal-adv" => {
            "adv_t1_pig_tower,adv_t2_pig_tower,adv_t4_pig_leader_tower,adv_t1_wolf_tower,adv_t2_wolf_dps_tower,adv_t3_wolf_dps_tower,adv_t4_wolf_leader_tower"
        }
        "undead-adv" => {
            "adv_t2_melee_tower,adv_t3_ranged_skeleton_tower,adv_t2_undead_animal_tower,adv_t2_zombie_tower,adv_t3_zombie_tower"
        }
        "villager" => {
            "villager_splash_t3,t3_golem_tower,t3_armorer_tower,t3_weapon_smith_tower,t3_anti_tanker_cat_tower,t3_lane_clear_cat_tower"
        }
        "villager-adv" => {
            "villager_adv_villager_splash_t3,villager_adv_t3_golem_tower,villager_adv_t3_armorer_tower,villager_adv_t3_weapon_smith_tower,villager_adv_t3_anti_tanker_cat_tower,villager_adv_t3_lane_clear_cat_tower"
        }
        "queen-court" => {
            "queen,queen_random_card_soldier,queen_random_card_soldier,queen_random_card_soldier,queen_random_card_soldier,queen_joker"
        }
        "queen-adv-court" => {
            "adv_queen,adv_queen_random_card_soldier,adv_queen_random_card_soldier,adv_queen_random_card_soldier,adv_queen_random_card_soldier,adv_queen_joker"
        }
        "frost" => {
            "frost_emission_cooling_device_expanded,frost_eruption_cooling_device_expanded,frost_dongtae,frost_frozen_dumpling_t3,frost_icebox_t3,frost_ice_breaker_t3"
        }
        "mage" => "mage_core,mage_spell_mana_missile,mage_spell_wind_cutter",
        "atlantis" => {
            "atlantis_turtle_t3,atlantis_dolphin_t3,atlantis_axolotl_t3,atlantis_conduit_t3"
        }
        "body" => "body_heart_t3,body_brain_t3,body_skin_t3,body_eye_t3,body_genital_t3",
        "animal" => "t1_fox_tower",
        "undead" => "t2_melee_tower",
        "thunder" => "thunder_squirrel_t3",
        other => other,
    };
    let members: Vec<_> = composition.split(',').map(str::trim).collect();
    if members.len() * count as usize > 128 || members.contains(&"") {
        return Err("A formation must contain 1..128 tower IDs including repeats".into());
    }
    let family = |name: &str| {
        if name.contains("_rabbit_") {
            1
        } else if name.contains("_wolf_") {
            2
        } else if name.contains("_pig_") {
            3
        } else if name.contains("_fox_") && !name.starts_with("adversary_") {
            4
        } else {
            0
        }
    };
    let mut board = Vec::with_capacity(members.len() * count as usize);
    for &key in &members {
        let relatives = members
            .iter()
            .filter(|&&other| {
                family(key) == family(other) && other.starts_with("adv_") == key.starts_with("adv_")
            })
            .count() as u32;
        if key.contains('+') {
            let mut hero = defender(catalog, "demon_lord", 1)?;
            for skill in key.split('+').map(str::trim) {
                let part = defender(catalog, skill, 1)?;
                let Some(&spell) = part.spells.first() else {
                    return Err(format!("{skill} is not a spell altar"));
                };
                if hero.spells.len() >= 7 || hero.spells.iter().any(|x| x.index() == spell.index())
                {
                    return Err("Use up to seven distinct demon lord skills per hero".into());
                }
                hero.spells.push(spell);
            }
            board.push(hero);
        } else {
            let mut member = defender(catalog, key, relatives * count)?;
            if member.neutral.is_none()
                && member.warlock.is_none()
                && member.spells.is_empty()
                && member.mage.is_none()
                && key != "demon_lord"
            {
                member.field_type = 1 + members.iter().position(|&t| t == key).unwrap() as u32;
            }
            board.push(member);
        }
    }
    for _ in 1..count {
        board.extend_from_within(..members.len());
    }
    Ok(board)
}

#[derive(Clone, Copy)]
struct Invader {
    agency_flags: u32,
    species: u32,
    hero_boss: bool,
    boss: bool,
    tank: bool,
    unit: Unit,
    income: u32,
    ranged: bool,
}

fn income_unit(catalog: &Value, key: &str, scaling: &Value, seq: usize) -> Result<Invader, String> {
    let tag = summon_tag(catalog, key)?;
    let item = &catalog["summonBalance"]["summons"][key];
    if !item.is_object() {
        return Err(format!("missing income stats for {key}"));
    }
    let ranged = item["attackKind"] == "RANGED";
    let mut foe = unit(
        200_000 + seq as u64,
        Stats {
            health: number(item, "maxHealth") * number(scaling, "health"),
            damage: number(item, "attackDamage") * number(scaling, "damage"),
            interval: number(scaling, "interval") as u32,
            speed: number(scaling, "speed") * 0.1,
            range: number(scaling, if ranged { "ranged" } else { "melee" }),
            armor: number(item, "armor"),
            resistance: number(item, "resistance"),
            ..Stats::default()
        },
        true,
        10.0,
        0.0,
    );
    foe.reward = number(item, "diamondReward") as u64;
    foe.damage_type = match item["damageType"].as_str() {
        Some("MAGIC") => DamageType::Magic,
        Some("TRUE") => DamageType::True,
        _ => DamageType::Physical,
    };
    Ok(Invader {
        agency_flags: agency::INCOME
            | if ranged { agency::RANGED } else { 0 }
            | item["roles"].as_array().map_or(0, |roles| {
                roles.iter().fold(0, |bits, r| {
                    bits | match r.as_str() {
                        Some("TANK") => agency::TANK,
                        Some("SIEGE") => agency::SIEGE,
                        Some("SWARM" | "RUSH") => agency::SWARM,
                        _ => 0,
                    }
                })
            }),
        species: 100_000 + tag,
        hero_boss: key.to_ascii_lowercase().contains("boss"),
        boss: false,
        unit: foe,
        tank: item["roles"]
            .as_array()
            .is_some_and(|list| list.iter().any(|v| v == "TANK")),
        income: tag,
        ranged,
    })
}

struct Wave {
    interval: u32,
    units: Vec<Invader>,
}

fn expand(round: &Value) -> Wave {
    let entries = round["lanes"]["default"]
        .as_array()
        .expect("missing wave data");
    let mut units = Vec::new();
    let mut healer = None;
    let mut combined = Vec::new();
    for (idx, item) in entries.iter().enumerate() {
        let count = number(item, "count") as usize;
        if !item["healing"].is_null() {
            healer = Some((item, count));
            continue;
        }
        for j in 0..count {
            combined.push((j, idx, item));
        }
    }
    if round["spawnMode"] == "ROUND_ROBIN" {
        combined.sort_by_key(|&(j, k, _)| (j, k));
    }
    if let Some((item, count)) = healer {
        let n = combined.len();
        let intervals = count.saturating_sub(1).max(1);
        for j in 0..count {
            combined.insert(
                n * (55 * intervals + 30 * j) / (100 * intervals) + j,
                (j, 0, item),
            );
        }
    }
    let n = combined.len() as u64;
    for (idx, (_, _, item)) in combined.into_iter().enumerate() {
        let i = idx as u64;
        let mut monster = unit(
            100_000 + i,
            Stats {
                health: number(item, "health"),
                damage: number(item, "attackDamage"),
                armor: number(item, "armor"),
                interval: number(item, "attackIntervalTicks") as u32,
                range: number(item, "attackRange"),
                priority: number(item, "targetPriority"),
                speed: number(item, "movementSpeedMultiplier") * 0.1,
                ..Stats::default()
            },
            true,
            10.0,
            0.0,
        );
        monster.reward = if let Some(budget) = round["mineralRewardBudget"].as_u64() {
            budget / n + ((i + 1) * (budget % n) / n) - (i * (budget % n) / n)
        } else {
            number(item, "mineralReward") as u64
        };
        units.push(Invader {
            agency_flags: (if item["id"] == "minecraft:warden" {
                agency::WARDEN
            } else {
                0
            }) | if item["attackKind"] == "RANGED" {
                agency::RANGED
            } else {
                0
            },
            species: 1 + entries
                .iter()
                .position(|entry| entry["id"] == item["id"])
                .unwrap_or(entries.len()) as u32,
            hero_boss: item["id"]
                .as_str()
                .is_some_and(|s| s.to_ascii_lowercase().contains("boss")),
            boss: item["id"] == "warden_boss_15",
            unit: monster,
            tank: false,
            income: 0,
            ranged: item["attackKind"] == "RANGED",
        });
    }
    Wave {
        interval: (number(round, "spawnIntervalTicks") as u32).max(1),
        units,
    }
}

fn mix(id: u64) -> u64 {
    let mut x = id.wrapping_add(0x9e3779b97f4a7c15);
    x = (x ^ (x >> 30)).wrapping_mul(0xbf58476d1ce4e5b9);
    x = (x ^ (x >> 27)).wrapping_mul(0x94d049bb133111eb);
    x ^ (x >> 31)
}

fn lane(
    world: &mut Battle,
    board: &[Defender],
    wave: &Wave,
    seed: u64,
    storm: bool,
    round: u32,
) -> (bool, u64, u64) {
    world.reset();
    let count = board.len();
    let with_hero = board.iter().any(|d| d.hero.is_some());
    let with_engineer = board.iter().any(|d| d.engineer.is_some());
    let with_agency = board.iter().any(|d| d.agency.is_some());
    let pirate_slot = board.iter().position(|d| d.pirate.is_some());
    let (reserve, chosen) = legion_setup(board, seed);
    let with_developer = board.iter().any(|d| d.developer.is_some());
    let with_fox = board.iter().any(|d| d.fox.is_some());
    let with_neutral = board.iter().any(|d| d.neutral.is_some());
    if board.iter().any(|d| d.water.is_some()) {
        world.water_waypoint(
            1,
            Position {
                x: 10.0,
                y: 0.0,
                z: 0.0,
            },
        );
        world.water_waypoint(1, Position::default());
    }
    for (i, defender) in board.iter().enumerate() {
        let mut actor = defender.actor;
        actor.id = i as u64 + 1;
        actor.uuid = u128::from(mix(seed ^ actor.id));
        actor.position.z = i as f64 - (count - 1) as f64 / 2.0;
        if let Some(p) = defender.resonance {
            actor.position.x += f64::from(p.x);
            actor.position.z = f64::from(p.z);
        }
        if let Some(q) = defender.rival {
            actor.monster = true;
            actor.stats.health *= fox::growth(round as i32, q.health_rate);
            actor.stats.damage *= fox::growth(round as i32, q.damage_rate);
            actor.stats.armor += f64::from(fox::armor(round as i32, q.armor_interval));
            actor.stats.priority = 100.;
        }
        if defender.legion.is_some() {
            actor.position = Position {
                x: 0.5,
                y: 0.,
                z: (i as i32 - count as i32 / 2) as f64 + 0.5,
            };
        }
        if let Some(m) = defender.engineer {
            actor.position.x = f64::from(m.x) + 0.5;
            actor.position.z = f64::from(m.z) + 0.5;
            if m.profile.plate() {
                actor.position.y = 0.0625;
            }
        }
        if let Some(t) = &defender.plant {
            actor.position.x = f64::from(t.x) + 0.5;
            actor.position.z = f64::from(t.z) + 0.5;
        }
        let slot = world.spawn(actor);
        if let Some(t) = &defender.plant {
            let mut p = t.profile;
            p.start = actor.stats.health;
            let key = mix(seed ^ actor.id);
            p.seed_hi = (key >> 32) as i32;
            p.seed_lo = key as i32;
            *world.plant(slot) = p;
            for &(x, z, soil) in &t.tiles {
                world.plant_tile(slot, x, z, soil);
            }
        }
        if let Some(mut p) = defender.hero {
            p.start = actor.stats.health;
            *world.hero(slot) = p;
        }
        if let Some(d) = defender.engineer {
            let mut p = d.profile;
            p.start = actor.stats.health;
            *world.engineer(slot) = p;
        }
        if let Some(mut p) = defender.agency {
            p.start = actor.stats.health;
            *world.agency(slot) = p;
        }
        if let Some(mut p) = defender.pirate {
            p.start = actor.stats.health;
            p.seed = (mix(seed) & 0x7fff_ffff) as u32;
            *world.pirate(slot) = p;
        }
        if let Some(d) = defender.legion {
            let mut p = d.profile;
            p.chosen = chosen == Some(i);
            p.order = i as u32;
            p.anchor_x = 0;
            p.anchor_y = -1;
            p.anchor_z = actor.position.z.floor() as i32;
            *world.legion(slot) = p;
        }
        if let Some(d) = defender.developer {
            let mut p = d.profile;
            p.begin_wave(
                mix(seed ^ actor.id),
                d.null_chance,
                d.instability,
                d.stall_chance,
                d.stall_ticks,
            );
            *world.developer(slot) = p;
        }
        if let Some(q) = defender.rival {
            world.fox_rival(slot, q.rival);
            world.frost_enemy(slot, false, true);
            world.fox_enemy(slot, 0., false);
        }
        if let Some((ratio, radius)) = defender.dark {
            world.fox_ally(slot, 0, ratio, radius);
        }
        if let Some(mut p) = defender.fox {
            p.order = board
                .iter()
                .enumerate()
                .filter(|(other, d)| {
                    d.fox.is_some() && (mix(seed ^ (*other as u64 + 1)) as i64) < actor.uuid as i64
                })
                .count() as u32;
            p.heal_offset = actor.id as u32 % p.heal_interval.max(1);
            *world.fox(slot) = p;
        }
        if let Some(p) = defender.dream {
            *world.dream(slot) = p;
        }
        if let Some(p) = defender.army {
            *world.army(slot) = p;
        }
        if let Some(mut p) = defender.ocean {
            p.order = board
                .iter()
                .enumerate()
                .filter(|(other, _)| (mix(seed ^ (*other as u64 + 1)) as i64) < actor.uuid as i64)
                .count() as u32;
            *world.ocean(slot) = p;
        }
        if let Some(p) = defender.illager {
            *world.illager(slot) = p;
        }
        if let Some(p) = defender.resonance {
            *world.resonance(slot) = p;
        }
        if let Some(p) = defender.nether {
            *world.nether(slot) = p;
        }
        if let Some(mut p) = defender.neutral {
            p.round = round;
            if p.kind == neutral::WORKSHOP {
                p.points = [2., 4., 6.].map(|x| Position {
                    x,
                    ..actor.position
                });
            }
            *world.neutral_tower(slot) = p;
        } else if with_neutral && defender.field_type != 0 {
            *world.neutral_ally(slot) = neutral::Ally {
                player: 0,
                kind: defender.field_type,
                attacker: actor.stats.damage > 0.
                    && actor.stats.range > 0.
                    && defender.end.is_none()
                    && defender.queen.is_none(),
                healable: true,
                grid: [0, 0, i as i32],
                order: i as u32,
            };
        }
        if !defender.spells.is_empty() {
            let companion = if defender
                .spells
                .iter()
                .any(|s| matches!(s.effect, Effect::Fiend { .. }))
            {
                let mut fiend = actor;
                fiend.id = (1u64 << 62) + actor.id;
                fiend.uuid = u128::from(mix(seed ^ fiend.id));
                Some(world.spawn(fiend))
            } else {
                None
            };
            world.lord(slot, companion);
            for &spell in &defender.spells {
                world.auto_spell(slot, spell);
            }
        }
        if let Some(mut p) = defender.pet {
            p.grid = [0, 0, i as i32];
            *world.pet(slot) = p;
        }
        if let Some(mut p) = defender.gamble {
            p.seed = semion_combat::gamble::Seed::from_bits(mix(seed ^ actor.id ^ 0x67616d626c65));
            *world.gamble(slot) = p;
        }
        if let Some(p) = defender.city {
            if let Some(terrain) = &defender.terrain {
                world.city_board(p.owner).clone_from(terrain.as_ref());
            }
            *world.city_tower(slot) = p;
        }
        if let Some(mut p) = defender.warlock {
            p.grid = actor.position;
            *world.warlock(slot) = p;
        }
        if let Some(p) = defender.end {
            *world.end_tower(slot) = p;
        }
        if let Some(p) = defender.insect {
            *world.insect(slot) = p;
        }
        match defender.advanced {
            Some(Advanced::Animal(p)) => *world.adv_animal(slot) = p,
            Some(Advanced::Undead(p)) => *world.adv_undead(slot) = p,
            None => {}
        }
        if let Some((_, p)) = &defender.village {
            *world.villager(slot) = *p;
        }
        if let Some(p) = defender.queen {
            *world.queen(slot) = p;
            if p.crown() {
                world.queen_waypoint(slot, Position::default());
                world.queen_waypoint(
                    slot,
                    Position {
                        x: 10.,
                        ..Default::default()
                    },
                );
            }
        }
        if let Some(p) = defender.frost {
            *world.frost(slot) = p;
            if defender.full_operation {
                world.full_operation(slot, true);
            }
        }
        if let Some(p) = defender.mage {
            if p.role == semion_combat::mage::Role::Core {
                world.set_mana(0, defender.initial_mana);
            }
            *world.mage(slot) = p;
        }
        if let Some(water) = defender.water {
            *world.atlantis(slot) = water;
        }
        if let Some(body) = defender.body {
            *world.body(slot) = body;
        }
        if let Some(mut p) = defender.power {
            p.node.roll = if storm {
                1.0
            } else {
                (mix(seed) >> 11) as f64 / (1u64 << 53) as f64
            };
            *world.thunder(slot) = p;
        }
    }
    if let Some(parent) = board
        .iter()
        .find(|d| d.insect.is_some_and(|p| p.capacity > 0))
    {
        let p = parent.insect.unwrap();
        for idx in 0..p.capacity {
            let mut child = parent.actor;
            child.id = (1u64 << 61) + idx as u64;
            child.uuid = u128::from(mix(seed ^ child.id));
            let slot = world.spawn(child);
            *world.insect(slot) = Insect { reserve: true, ..p };
        }
    }
    for idx in 0..reserve {
        let mut slot = unit(
            (1u64 << 60) + idx as u64,
            Stats {
                health: 1.,
                interval: 1,
                ..Default::default()
            },
            false,
            0.,
            0.,
        );
        slot.uuid = u128::from(mix(seed ^ slot.id));
        let i = world.spawn(slot);
        world.legion(i).reserve = true;
    }
    let mage_board = board.iter().any(|actor| actor.mage.is_some());
    let mut marked = Vec::new();
    let mut next = 0;
    let mut reward = 0;
    while world.tick < 2400
        && world.defenders() > 0
        && (next < wave.units.len() || world.invaders() > 0)
    {
        if next < wave.units.len() && world.tick.is_multiple_of(wave.interval as u64) {
            let invader = wave.units[next];
            let mut m = invader.unit;
            m.uuid = u128::from(mix(seed ^ m.id));
            m.position.z = (mix(seed ^ m.id) % 501) as f64 / 100.0 - 2.5;
            let monster = world.spawn(m);
            if with_hero {
                world.hero_enemy(monster, invader.income != 0, invader.hero_boss, next as u32);
            }
            if with_neutral {
                world.neutral_enemy(
                    monster,
                    neutral::Enemy {
                        boss: invader.boss,
                        grounded: true,
                        order: next as u32,
                        ..Default::default()
                    },
                );
            }
            if with_developer {
                world.developer_enemy(monster, invader.species, next as u32);
            }
            world.army_enemy(monster, invader.income == 0);
            if invader.income != 0 {
                world.village_enemy(monster, true, invader.tank);
            }
            if mage_board || with_fox || with_agency || with_engineer || pirate_slot.is_some() {
                marked.push((
                    monster,
                    invader.income,
                    invader.ranged,
                    invader.agency_flags,
                ));
            }
            // Approach the board from beyond the eight-block acquisition radius.
            world.add_waypoint(
                monster,
                Position {
                    x: 0.0,
                    y: 0.0,
                    z: m.position.z,
                },
            );
            next += 1;
        }
        for &(slot, income, ranged, flags) in &marked {
            let progress = (1.0 - world.position(slot).x / 10.0).clamp(0.0, 1.0);
            if mage_board {
                world.wave_target(slot, income, progress, ranged);
            }
            if with_engineer {
                world.engineer_enemy(slot, progress, 0.6, 1.8);
                if progress >= 0.90 {
                    world.final_defense(slot, true);
                }
            }
            if with_agency {
                world.agency_enemy(slot, progress, flags, slot as u32);
            }
            if pirate_slot.is_some() {
                world.pirate_enemy(slot, progress, slot as u32, slot as u32);
            }
            if with_fox {
                world.fox_enemy(slot, progress, income != 0);
            }
        }
        world.step();
        for event in &world.events {
            if let Event::Reward(_, gold) = event {
                reward += gold;
            }
        }
    }
    if with_agency && next == wave.units.len() && world.invaders() == 0 {
        for (i, d) in board.iter().enumerate() {
            if d.agency.is_some() {
                world.agency_carry(i);
            }
        }
    }
    if let Some(i) = pirate_slot {
        if next == wave.units.len() && world.invaders() == 0 {
            world.pirate_close_round(i);
        }
        reward += world.pirate_state(i).earned as u64;
    }
    assert!(!world.legion_overflow(), "Legion reserve exhausted");
    (
        next == wave.units.len() && world.invaders() == 0,
        reward,
        world.tick,
    )
}

fn benchmark(n: usize, ticks: u32) {
    let mut world = Battle::default();
    let stats = Stats {
        health: 1e12,
        damage: 50.0,
        interval: 10,
        range: 7.0,
        speed: 0.05,
        ..Stats::default()
    };
    for i in 0..n {
        let x = (i % 32) as f64 * 2.0;
        let z = (i / 32) as f64 * 2.0;
        world.spawn(unit((i * 2) as u64, stats, false, x, z));
        world.spawn(unit((i * 2 + 1) as u64, stats, true, x + 1.0, z));
    }
    for _ in 0..50 {
        world.step();
    }
    let mut samples = Vec::new();
    let mut hits = 0;
    for _ in 0..ticks {
        let start = Instant::now();
        world.step();
        samples.push(start.elapsed().as_nanos());
        hits += world
            .events
            .iter()
            .filter(|e| matches!(e, Event::Hit { .. }))
            .count();
    }
    samples.sort_unstable();
    let p = |q: usize| samples[(samples.len() * q).div_ceil(100) - 1] as f64 / 1e6;
    println!(
        "rust-only towers={n} monsters={n} ticks={ticks} hits={hits} p50_ms={:.4} p95_ms={:.4} p99_ms={:.4} max_ms={:.4}",
        p(50),
        p(95),
        p(99),
        p(100)
    );
}

#[derive(Clone, Copy, Default)]
struct Results {
    wins: [u64; 2],
    gold: [u64; 2],
    ticks: u64,
}
impl Results {
    fn add(&mut self, other: Self) {
        for i in 0..2 {
            self.wins[i] += other.wins[i];
            self.gold[i] += other.gold[i];
        }
        self.ticks += other.ticks;
    }
}

// Exercise the same roster parser used for a match. This measures configuration support,
// not skill parity. A missing model stays visible instead of silently becoming a basic attacker.
fn catalog_coverage(catalog: &Value) -> Result<Value, String> {
    use serde_json::json;
    use std::collections::{BTreeMap, BTreeSet};
    let mut groups = BTreeMap::<String, (Vec<&str>, Vec<&str>)>::new();
    let mut all = BTreeSet::new();
    let mut loaded = 0;
    for row in catalog["towers"]
        .as_array()
        .ok_or("missing tower catalog")?
    {
        let id = row["id"].as_str().ok_or("tower with no ID")?;
        if !all.insert(id) {
            return Err(format!("duplicate tower ID {id}"));
        }
        let group = row["builderId"].as_str().unwrap_or("unassigned");
        let (supported, missing) = groups.entry(group.to_owned()).or_default();
        match roster(catalog, id, 1) {
            Ok(_) => {
                supported.push(id);
                loaded += 1;
            }
            Err(message) if message.ends_with(" has no standalone skill model yet") => {
                missing.push(id)
            }
            Err(message) => return Err(message),
        }
    }
    let rows: Vec<_> = groups
        .into_iter()
        .map(|(owner, (mut available, mut missing))| {
            available.sort_unstable();
            missing.sort_unstable();
            json!({"builder":owner,"available":available,"missing":missing})
        })
        .collect();
    Ok(
        json!({"catalog":catalog["versionHash"],"total":all.len(),"available":loaded,
        "missing":all.len()-loaded,"groups":rows}),
    )
}

fn main() -> Result<(), String> {
    let mut args = env::args().skip(1);
    let (mut left, mut right) = ("undead".to_string(), "animal".to_string());
    let (mut matches, mut rounds, mut count, mut seed, mut threads) =
        (1u32, 1usize, 1u32, 263u64, 1u32);
    let mut root = PathBuf::from("build/combat-engine/web_catalog");
    let mut coverage = false;
    let mut mana = None;
    let mut cards = Vec::new();
    let mut cooling_cards = Vec::new();
    let mut end_options = EndOptions::default();
    let mut warlock_options = WarlockOptions::default();
    let mut city_options = CityOptions::default();
    let mut plant_options = PlantOptions::default();
    let mut hero_options = HeroOptions::default();
    let mut engineer_options = EngineerOptions::default();
    let mut agency_options = AgencyOptions::default();
    let mut pirate_options = PirateOptions::default();
    let mut legion_options = LegionOptions::default();
    let mut dev = DevelopmentOptions::default();
    let mut fox_tags = Vec::new();
    let mut fox_score = None;
    let mut dream_tags = Vec::new();
    let mut army_options = ArmyOptions::default();
    let mut ocean_options = OceanOptions::default();
    let mut illager_options = IllagerOptions::default();
    let mut resonance_tags = Vec::new();
    let mut nether_options = NetherOptions::default();
    let mut neutral_options = NeutralOptions::default();
    let mut pet_options = PetOptions::default();
    let mut gamble_options = GambleOptions::default();
    let mut insects = Vec::new();
    let mut veteran = false;
    let mut royal_cards = Vec::new();
    let mut residents = VillageOptions::default();
    let mut advanced = AdvancedOptions::default();
    let mut deck = Vec::new();
    let mut full_operation = false;
    let mut income = Vec::new();
    while let Some(flag) = args.next() {
        if flag == "--catalog-coverage" {
            coverage = true;
            continue;
        }
        if flag == "--insect-veterans" {
            veteran = true;
            continue;
        }
        if flag == "--full-operation" {
            full_operation = true;
            continue;
        }
        if flag == "--bench" {
            for n in [64, 256, 512] {
                benchmark(n, 500);
            }
            return Ok(());
        }
        let v = args.next().ok_or(format!("missing {flag} argument"))?;
        match flag.as_str() {
            "--builder" => left = v,
            "--opponent" => right = v,
            "--catalog" => root = v.into(),
            "--mana" => mana = Some(v.parse::<i32>().map_err(|_| "invalid initial mana")?),
            "--income" => income.extend(v.split(',').map(|k| k.trim().to_owned())),
            "--nether-health" => {
                if nether_options.health.is_some() {
                    return Err("duplicate nether-health".into());
                }
                nether_options.health = Some(
                    v.parse::<f64>()
                        .ok()
                        .filter(|&x| x > 0. && x <= 1.)
                        .ok_or("expected nether-health in (0,1]")?,
                );
            }
            "--army-medals" => {
                if army_options.medals.is_some() {
                    return Err("duplicate army-medals".into());
                }
                army_options.medals = Some(
                    v.parse::<f64>()
                        .ok()
                        .filter(|x| x.is_finite() && *x >= 0.)
                        .ok_or("expected nonnegative medals")?,
                );
            }
            "--army-service" => {
                if !army_options.service.is_empty() {
                    return Err("duplicate army-service".into());
                }
                for item in v.split(',') {
                    army_options.service.push(
                        item.trim()
                            .parse::<u32>()
                            .ok()
                            .filter(|x| *x <= i32::MAX as u32)
                            .ok_or("expected nonnegative Army service")?,
                    );
                }
            }
            "--army-reserves" => {
                if !army_options.reserves.is_empty() {
                    return Err("duplicate army-reserves".into());
                }
                army_options.reserves = v.split(',').map(|key| key.trim().to_string()).collect();
                if army_options.reserves.len() > 2 {
                    return Err("at most two reserves".into());
                }
            }
            "--ocean-water" => {
                if ocean_options.water.is_some() {
                    return Err("duplicate ocean-water".into());
                }
                ocean_options.water = Some(
                    v.parse::<f64>()
                        .ok()
                        .filter(|v| v.is_finite() && *v >= 0.)
                        .ok_or("expected finite nonnegative Ocean water")?,
                );
            }
            "--developer-bugs" | "--developer-opts" | "--developer-patches" => {
                dev.names(&flag, &v)?
            }
            "--developer-hotfix" => {
                if dev.hotfix.replace(v.to_string()).is_some() {
                    return Err("duplicate developer hotfix".into());
                }
            }
            "--developer-leak" | "--developer-instability" => {
                let field = if flag == "--developer-leak" {
                    &mut dev.leak
                } else {
                    &mut dev.instability
                };
                if field
                    .replace(
                        v.parse()
                            .map_err(|_| "expected nonnegative developer parameter")?,
                    )
                    .is_some()
                {
                    return Err(format!("duplicate {flag}"));
                }
            }
            "--agency-policies" => {
                for key in v.split(',').map(str::trim) {
                    policy_limit(key).ok_or_else(|| format!("unknown policy {key}"))?;
                    agency_options.policies.push(key.to_owned());
                }
            }
            "--plant-grid" | "--plant-tree" | "--plant-growth" | "--plant-skills" => {
                plant_options.setting(&flag, &v)?
            }
            "--hero-weapon" | "--hero-armor" | "--hero-points" => {
                hero_options.setting(&flag, &v)?
            }
            "--engineer-grid" => engineer_options.positions(&v)?,
            "--engineer-presses" => {
                let value = v
                    .parse::<u32>()
                    .ok()
                    .filter(|n| *n <= i32::MAX as u32)
                    .ok_or("invalid engineer press count")?;
                if engineer_options.presses.replace(value).is_some() {
                    return Err("duplicate engineer press count".into());
                }
            }
            "--agency-stage" => {
                let stage = match v.as_str() {
                    "escapee" => 0,
                    "rebuilder" => 1,
                    "commander" => 2,
                    "saved" => 3,
                    _ => return Err("unknown agency stage".into()),
                };
                if agency_options.stage.replace(stage).is_some() {
                    return Err("duplicate agency stage".into());
                }
            }
            "--agency-survivors" => {
                let count = v.parse::<u32>().map_err(|_| "expected survivor count")?;
                if agency_options.copies.replace(count).is_some() {
                    return Err("duplicate survivor count".into());
                }
            }
            "--pirate-wallet" => pirate_values(&v, &mut pirate_options.wallet)?,
            "--pirate-chests" => pirate_values(&v, &mut pirate_options.chests)?,
            "--legion-queue" => {
                let (s, b) = v.split_once(',').ok_or("expected spread,budget")?;
                let spread = s
                    .parse::<u32>()
                    .map_err(|_| "expected nonnegative spread")?;
                let budget = b.parse::<u32>().map_err(|_| "expected positive budget")?;
                if spread == 0
                    || budget == 0
                    || legion_options.queue.replace((spread, budget)).is_some()
                {
                    return Err("invalid or repeated legion-queue".into());
                }
            }
            "--adversary-score" => {
                if fox_score.is_some() {
                    return Err("duplicate adversary-score".into());
                }
                fox_score = Some(
                    v.parse::<u32>()
                        .map_err(|_| "expected nonnegative Adversary score")?,
                );
            }
            "--illager-gauge" => {
                if illager_options.gauge.is_some() {
                    return Err("duplicate illager-gauge".into());
                }
                illager_options.gauge = Some(
                    v.parse::<u32>()
                        .map_err(|_| "expected nonnegative initial gauge")?,
                );
            }
            "--mage-cards" | "--frost-cards" | "--nether-cards" | "--resonance-cards"
            | "--illager-cards" | "--ocean-cards" | "--army-cards" | "--succubus-cards"
            | "--adversary-cards" | "--developer-cards" | "--legion-cards" | "--pirate-cards"
            | "--agency-cards" | "--engineer-cards" | "--hero-cards" | "--plant-cards" => {
                let cards = if flag == "--plant-cards" {
                    &mut plant_options.cards
                } else if flag == "--hero-cards" {
                    &mut hero_options.cards
                } else if flag == "--engineer-cards" {
                    &mut engineer_options.cards
                } else if flag == "--agency-cards" {
                    &mut agency_options.cards
                } else if flag == "--pirate-cards" {
                    &mut pirate_options.cards
                } else if flag == "--legion-cards" {
                    &mut legion_options.cards
                } else if flag == "--developer-cards" {
                    &mut dev.cards
                } else if flag == "--adversary-cards" {
                    &mut fox_tags
                } else if flag == "--succubus-cards" {
                    &mut dream_tags
                } else if flag == "--army-cards" {
                    &mut army_options.cards
                } else if flag == "--ocean-cards" {
                    &mut ocean_options.cards
                } else if flag == "--illager-cards" {
                    &mut illager_options.cards
                } else if flag == "--resonance-cards" {
                    &mut resonance_tags
                } else if flag == "--nether-cards" {
                    &mut nether_options.cards
                } else if flag == "--mage-cards" {
                    &mut cards
                } else {
                    &mut cooling_cards
                };
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p") || cards.iter().any(|x| x == tag) {
                        return Err(format!("unknown or repeated card {tag} for {flag}"));
                    }
                    cards.push(tag.to_owned());
                }
            }
            "--augment-paid" | "--cocoon-waves" => {
                let slot = if flag == "--augment-paid" {
                    &mut neutral_options.paid
                } else {
                    &mut neutral_options.waves
                };
                if slot.is_some() {
                    return Err(format!("duplicate {flag}"));
                }
                *slot = Some(
                    v.parse::<u32>()
                        .map_err(|_| format!("expected a nonnegative integer for {flag}"))?,
                );
            }
            "--pet-rounds" => {
                if pet_options.rounds.is_some() {
                    return Err("duplicate pet-rounds".into());
                }
                pet_options.rounds = Some(
                    v.parse::<u32>()
                        .ok()
                        .filter(|n| *n <= 1000)
                        .ok_or("expected pet-rounds 0..1000")?,
                );
            }
            "--pet-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || pet_options.cards.iter().any(|x| x == tag)
                    {
                        return Err(format!("unknown or repeated pet card {tag}"));
                    }
                    pet_options.cards.push(tag.to_owned());
                }
            }
            "--gamble-bets" => gamble_options.bets(&v)?,
            "--poker-bet" => {
                if gamble_options.wager != 0 {
                    return Err("duplicate poker-bet".into());
                }
                gamble_options.wager = v
                    .parse::<u32>()
                    .ok()
                    .filter(|x| (200..=1000).contains(x))
                    .ok_or("expected poker-bet between 200 and 1000")?;
            }
            "--gamble-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || gamble_options.cards.iter().any(|x| x == tag)
                    {
                        return Err(format!("unknown or repeated gamble card {tag}"));
                    }
                    gamble_options.cards.push(tag.to_string());
                }
            }
            "--city-sculk" => {
                if city_options.sculk.is_some() {
                    return Err("duplicate city-sculk".into());
                }
                city_options.sculk = Some(
                    v.parse()
                        .map_err(|_| "expected a nonnegative city-sculk count")?,
                );
            }
            "--city-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || city_options.cards.iter().any(|x| x == tag)
                    {
                        return Err(format!("unknown or repeated city card {tag}"));
                    }
                    city_options.cards.push(tag.to_string());
                }
            }
            "--warlock-history" => {
                if warlock_options.previous.is_some() {
                    return Err("duplicate Warlock history".into());
                }
                warlock_options.previous = Some(parse_history(&v, "sacrifices, kills")?);
            }
            "--warlock-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || warlock_options.cards.iter().any(|k| k == tag)
                    {
                        return Err(format!("unknown or repeated Warlock card {tag}"));
                    }
                    warlock_options.cards.push(tag.to_string());
                }
            }
            "--end-history" => end_options.history(&v)?,
            "--end-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || end_options.cards.iter().any(|k| k == tag)
                    {
                        return Err(format!("unknown or repeated End card {tag}"));
                    }
                    end_options.cards.push(tag.to_string());
                }
            }
            "--insect-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "s2" | "g1" | "g2" | "g3" | "p")
                        || insects.iter().any(|v| v == tag)
                    {
                        return Err(format!("unknown or repeated insect card {tag}"));
                    }
                    insects.push(tag.to_string());
                }
            }
            "--villager-cards" | "--villager-adv-cards" => {
                let dest = if flag == "--villager-cards" {
                    &mut residents.base
                } else {
                    &mut residents.advanced
                };
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p") || dest.iter().any(|c| c == tag) {
                        return Err(format!("unknown or duplicate villager card {tag}"));
                    }
                    dest.push(tag.to_string());
                }
            }
            "--legacy" => advanced.legacy = Some(parse_legacy(&v)?),
            "--fox-gain" => advanced.fox_gain = Some(v.parse().map_err(|_| "invalid fox bonus")?),
            "--fallen-pack" => {
                advanced.fallen = Some(v.parse().map_err(|_| "invalid initial pack losses")?)
            }
            "--survival-stacks" => {
                residents.stacks = v.parse().map_err(|_| "invalid stack count")?
            }
            "--villager-xp" => {
                residents.xp = v.parse().map_err(|_| "invalid initial experience")?
            }
            "--reputation" => residents.reputation = v.parse().map_err(|_| "invalid reputation")?,
            "--queen-cards" => {
                for tag in v.split(',').map(str::trim) {
                    if !matches!(tag, "s" | "g1" | "g2" | "p")
                        || royal_cards.iter().any(|v| v == tag)
                    {
                        return Err(format!("unknown or repeated Queen card {tag}"));
                    }
                    royal_cards.push(tag.to_owned());
                }
            }
            "--queen-deck" => {
                for tag in v.split(',').map(str::trim) {
                    deck.push(royal_card(tag)?);
                }
            }
            "--matches" => matches = v.parse().map_err(|_| "invalid matches")?,
            "--rounds" => rounds = v.parse().map_err(|_| "invalid rounds")?,
            "--towers" => count = v.parse().map_err(|_| "invalid tower count")?,
            "--seed" => seed = v.parse().map_err(|_| "invalid seed")?,
            "--threads" => threads = v.parse().map_err(|_| "invalid threads")?,
            _ => return Err(format!("unknown flag {flag}")),
        }
    }
    if matches == 0
        || !(1..=30).contains(&rounds)
        || !(1..=128).contains(&count)
        || !(1..=64).contains(&threads)
    {
        return Err(
            "expected positive matches, 1..30 rounds, 1..128 towers and 1..64 threads".into(),
        );
    }
    let load = |name: &str| -> Result<Value, String> {
        let path = root.join(name);
        let bytes = fs::read(&path).map_err(|e| {
            format!(
                "{}: {e}. Run ./gradlew exportCombatCatalog first",
                path.display()
            )
        })?;
        serde_json::from_slice(&bytes).map_err(|e| e.to_string())
    };
    let catalog = load("current.json")?;
    if coverage {
        println!(
            "{}",
            serde_json::to_string_pretty(&catalog_coverage(&catalog)?).map_err(|e| e.to_string())?
        );
        return Ok(());
    }
    let data = load("waves.json")?;
    let mut sides = [
        roster(&catalog, &left, count)?,
        roster(&catalog, &right, count)?,
    ];
    advanced.configure(&mut sides)?;
    end_options.apply(&catalog, &mut sides)?;
    warlock_options.apply(&catalog, &mut sides)?;
    city_options.apply(&catalog, &mut sides)?;
    gamble_options.apply(&catalog, &mut sides)?;
    pet_options.apply(&catalog, &mut sides)?;
    plant_options.apply(&catalog, &mut sides)?;
    hero_options.apply(&catalog, &mut sides)?;
    engineer_options.apply(&catalog, &mut sides)?;
    agency_options.apply(&catalog, &mut sides)?;
    pirate_options.apply(&catalog, &mut sides)?;
    legion_options.apply(&catalog, &mut sides)?;
    dev.apply(&catalog, &mut sides)?;
    fox_cards(&catalog, &mut sides, &fox_tags, fox_score)?;
    dream_cards(&catalog, &mut sides, &dream_tags)?;
    army_options.apply(&catalog, &mut sides)?;
    ocean_options.apply(&catalog, &mut sides)?;
    illager_options.apply(&catalog, &mut sides)?;
    resonance_cards(&catalog, &mut sides, &resonance_tags)?;
    nether_options.apply(&catalog, &mut sides)?;
    neutral_options.apply(&mut sides)?;
    insect_cards(&catalog, &mut sides, &insects, veteran)?;
    if mana.is_some_and(|x| x < 0) {
        return Err("initial mana must be nonnegative".into());
    }
    if (!cards.is_empty() || mana.is_some()) && !sides.iter().flatten().any(|d| d.mage.is_some()) {
        return Err("mage options require a mage board".into());
    }
    if (full_operation || !cooling_cards.is_empty())
        && !sides.iter().flatten().any(|d| d.frost.is_some())
    {
        return Err("frost options require a frost board".into());
    }
    for board in &mut sides {
        frost_cards(&catalog, board, &cooling_cards, full_operation);
        mage_cards(&catalog, board, &cards, mana)?;
    }
    let has_village = |adv| {
        sides
            .iter()
            .flatten()
            .any(|d| d.village.as_ref().is_some_and(|(_, p)| p.advance == adv))
    };
    if !residents.xp.is_finite()
        || residents.xp < 0.
        || !residents.reputation.is_finite()
        || residents.reputation < 0.
    {
        return Err("villager values must be finite and nonnegative".into());
    }
    if (!residents.advanced.is_empty() || residents.xp != 0. || residents.reputation != 0.)
        && !has_village(1)
        || !residents.base.is_empty() && !has_village(0)
        || residents.stacks > 0 && !has_village(0) && !has_village(1)
    {
        return Err("villager options require the matching builder".into());
    }
    if has_village(0) || has_village(1) {
        let data = load("villager-adv.json")?;
        for side in &mut sides {
            village_board(&catalog, side, &data, &residents);
        }
    }
    let royal_sides = sides
        .each_ref()
        .map(|side| side.iter().any(|d| d.queen.is_some()));
    if !deck.is_empty() && !royal_sides.contains(&true) {
        return Err("Queen deck requires a Queen board".into());
    }
    if !royal_cards.is_empty()
        && !sides
            .iter()
            .flatten()
            .any(|d| d.queen.is_some_and(|p| !p.adv))
    {
        return Err("Queen effects require a normal Queen board".into());
    }
    for side in &sides {
        let queens = side.iter().filter_map(|d| d.queen).collect::<Vec<_>>();
        if queens.is_empty() {
            continue;
        }
        if queens.iter().filter(|p| p.crown()).count() > 1 {
            return Err("only one Queen per board".into());
        }
        if !deck.is_empty() && deck.len() != queens.iter().filter(|p| !p.crown()).count() {
            return Err(
                "Queen deck size must match the soldiers and jokers on each Queen board".into(),
            );
        }
    }
    let storm_interval =
        (number(&catalog["abilities"]["thunder_global"], "stormWaveInterval") as usize).max(1);
    let mut waves: Vec<Vec<_>> = data
        .as_array()
        .ok_or("invalid wave catalog")?
        .iter()
        .take(rounds)
        .map(|round| round.as_array().unwrap().iter().map(expand).collect())
        .collect();
    if waves.len() != rounds || waves.iter().any(Vec::is_empty) {
        return Err("incomplete wave set".into());
    }
    if !income.is_empty() {
        let scales = load("income.json")?;
        for (r, wave_group) in waves.iter_mut().enumerate() {
            let scale = scales.get(r).ok_or("missing income round")?;
            let extra: Vec<_> = income
                .iter()
                .enumerate()
                .map(|(i, key)| income_unit(&catalog, key, scale, i))
                .collect::<Result<_, _>>()?;
            for wave in wave_group {
                wave.units.extend_from_slice(&extra);
            }
        }
    }
    let start = Instant::now();
    let summary = std::thread::scope(|scope| {
        let mut jobs = Vec::new();
        let waves = &waves;
        let sides = &sides;
        let deck = &deck;
        let royal_cards = &royal_cards;
        let catalog = &catalog;
        for worker in 0..threads.min(matches) {
            jobs.push(scope.spawn(move || {
                let mut world = Battle::default();
                let mut results = vec![Results::default(); rounds];
                for m in (worker..matches).step_by(threads as usize) {
                    for (r, choices) in waves.iter().enumerate() {
                        let s = mix(seed ^ ((m as u64) << 32) ^ (r as u64));
                        let wave = &choices[s as usize % choices.len()];
                        for (i, board) in sides.iter().enumerate() {
                            let prepared = royal_sides[i].then(|| {
                                court_board(
                                    catalog,
                                    board,
                                    deck,
                                    royal_cards,
                                    mix(seed ^ ((m as u64) << 32)),
                                    r + 1,
                                )
                            });
                            let board = prepared.as_deref().unwrap_or(board);
                            let (clear, gold, ticks) = lane(
                                &mut world,
                                board,
                                wave,
                                s,
                                (r + 1).is_multiple_of(storm_interval),
                                (r + 1) as u32,
                            );
                            results[r].wins[i] += u64::from(clear);
                            results[r].gold[i] += gold;
                            results[r].ticks += ticks;
                        }
                    }
                }
                results
            }));
        }
        let mut all = vec![Results::default(); rounds];
        for job in jobs {
            for (a, b) in all.iter_mut().zip(job.join().unwrap()) {
                a.add(b);
            }
        }
        all
    });
    eprintln!(
        "isolated lane probes, fixed formation, no navigation or economy AI, catalog={} builder={left} opponent={right} seed={seed} matches={matches} repeats={count} towersPerSide={},{} mana={mana:?} mageCards={cards:?} queenDeck={deck:?} queenCards={royal_cards:?} frostCards={cooling_cards:?} fullOperation={full_operation} advanced={advanced:?} end={end_options:?} warlock={warlock_options:?} city={city_options:?} gamble={gamble_options:?} pet={pet_options:?} neutral={neutral_options:?} nether={nether_options:?} resonance={resonance_tags:?} illager={illager_options:?} ocean={ocean_options:?} army={army_options:?} succubus={dream_tags:?} adversary={fox_tags:?}:{fox_score:?} developer={dev:?} plant={plant_options:?} hero={hero_options:?} engineer={engineer_options:?} agency={agency_options:?} pirate={pirate_options:?} legion={legion_options:?} insectCards={insects:?} veterans={veteran} income={income:?} elapsed={:.3}s",
        catalog["versionHash"],
        sides[0].len(),
        sides[1].len(),
        start.elapsed().as_secs_f64()
    );
    println!(
        "round,probes_per_side,left_cleared,right_cleared,left_total_reward,right_total_reward,total_ticks"
    );
    for (i, r) in summary.iter().enumerate() {
        println!(
            "{},{matches},{},{},{},{},{}",
            i + 1,
            r.wins[0],
            r.wins[1],
            r.gold[0],
            r.gold[1],
            r.ticks
        );
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn plant_options_require_real_cells_skills_and_trees() {
        let mut o = PlantOptions::default();
        for (k, v) in [
            ("--plant-grid", "1:1,1:1"),
            ("--plant-grid", "-513:0"),
            ("--plant-tree", "0"),
            ("--plant-skills", "0,1,1"),
            ("--plant-skills", "3,2,1,1"),
            ("--plant-growth", "-1"),
        ] {
            assert!(o.setting(k, v).is_err());
        }
        o.setting("--plant-skills", "1,3,2").unwrap();
        assert_eq!(o.skills, Some([1, 3, 2]));
        assert!(o.apply(&Value::Null, &mut [vec![], vec![]]).is_err());
        assert!(o.setting("--plant-skills", "1,3,2").is_err());
        assert!(plant_profile(&Value::Null, "t4_desert_tower").is_err());
    }

    #[test]
    fn party_options_are_bounded_and_require_a_hero() {
        let mut opts = HeroOptions::default();
        for weapon in ["staff", "sword,6", "staff,-1", "lance,2", "tome,1,3"] {
            assert!(opts.setting("--hero-weapon", weapon).is_err());
        }
        assert!(opts.setting("--hero-points", "2147483648").is_err());
        assert!(opts.setting("--hero-armor", "6").is_err());
        opts.setting("--hero-weapon", "staff,5").unwrap();
        assert!(opts.setting("--hero-weapon", "staff,0").is_err());
        assert_eq!(opts.weapon, Some(("staff", hero::STAFF, 5)));
        assert!(opts.apply(&Value::Null, &mut [vec![], vec![]]).is_err());
        assert!(hero_profile(&Value::Null, "hero_party_priest_5").is_err());
    }

    #[test]
    fn engineer_grid_validates_cells_and_requires_real_devices() {
        let mut opts = EngineerOptions::default();
        for grid in ["0", "0:2,0:2", "x:0", "0:513", "1.2:0"] {
            assert!(opts.positions(grid).is_err());
        }
        opts.positions("0:1,-1:2").unwrap();
        assert_eq!(opts.positions, [(0, 1), (-1, 2)]);
        assert!(opts.positions("1:1").is_err());
        assert!(opts.apply(&Value::Null, &mut [vec![], vec![]]).is_err());
    }

    #[test]
    fn agency_limits_and_policy_ids_are_explicit() {
        assert_eq!(policy_limit("shock_absorption"), Some(3));
        assert_eq!(policy_limit("last_barrier"), Some(1));
        assert_eq!(policy_limit("long_range_optics"), Some(2));
        assert_eq!(policy_limit("unknown"), None);
        let mut sides = [vec![], vec![]];
        let opts = AgencyOptions {
            copies: Some(2),
            ..Default::default()
        };
        assert!(
            opts.apply(&Value::Null, &mut sides)
                .unwrap_err()
                .contains("too many")
        );
        let opts = AgencyOptions {
            stage: Some(1),
            ..Default::default()
        };
        assert!(opts.apply(&Value::Null, &mut sides).is_err());
    }

    #[test]
    fn pirate_inventory_requires_full_distinct_unsigned_inputs() {
        let mut value: Option<[u32; 3]> = None;
        for a in ["", "0,1", "0,1,2,3", "-1,2,3", "x,2,3", "0,0,9999999999999"] {
            assert!(pirate_values(a, &mut value).is_err());
            assert!(value.is_none());
        }
        pirate_values("5, 1, 2", &mut value).unwrap();
        assert_eq!(value, Some([5, 1, 2]));
        assert!(pirate_values("4,2,1", &mut value).is_err());
        assert!(
            PirateOptions {
                chests: value,
                ..Default::default()
            }
            .apply(&Value::Null, &mut [vec![], vec![]])
            .is_err()
        );
    }

    #[test]
    fn legacy_units_and_board_options_are_validated() {
        for invalid in [
            "",
            "NaN,2,3,4",
            "1,2,3",
            "1,-2,3,4",
            "1,2,3,4,5",
            "1,2,3,inf",
        ] {
            assert!(parse_legacy(invalid).is_err());
        }
        let legacy = parse_legacy("0.08, 0.12,10.5,50").unwrap();
        assert_eq!(legacy, [0.08, 0.12, 10.5, 50.]);
        for options in [
            AdvancedOptions {
                legacy: Some(legacy),
                ..Default::default()
            },
            AdvancedOptions {
                fox_gain: Some(0.),
                ..Default::default()
            },
            AdvancedOptions {
                fallen: Some(1),
                ..Default::default()
            },
        ] {
            assert!(options.configure(&mut [vec![], vec![]]).is_err());
        }
    }

    #[test]
    fn resonance_positions_and_settings_are_applied_to_matching_units_only() {
        let cfg = json!({"towers":[{"id":"t2_resonance_wave_moobloom","builderId":"semion-td:resonance_towers",
            "maxHealth":60,"damage":15,"range":5.5,"attackIntervalTicks":14,"aggroPriority":5}],
            "abilities":{"t2_resonance_wave_moobloom":{"maxResonanceLevel":2,"waveLevel1AttackSpeedBonus":0.3}},
            "augmentRules":{"parameters":{"semiontd:job_resonance_towers_p":{"intervalTicks":120,"maxTowers":5}}}});
        let tags = ["p".to_owned()];
        assert!(resonance_cards(&cfg, &mut [vec![], vec![]], &tags).is_err());
        let mut sides = [
            roster(&cfg, "t2_resonance_wave_moobloom", 2).unwrap(),
            vec![],
        ];
        resonance_cards(&cfg, &mut sides, &tags).unwrap();
        let p = sides[0][1].resonance.unwrap();
        assert_eq!((p.x, p.z, p.period, p.maximum), (-1, 0, 120, 5));
        assert_eq!((p.role, p.cap, p.wave_speed), (resonance::WAVE, 2, 0.3));
    }

    #[test]
    fn illager_options_read_active_caps_and_reject_excess_gauge() {
        let cfg = json!({"towers":[{"id":"illager_evoker_single_t3","builderId":"semion-td:illager_towers",
            "maxHealth":105,"damage":45,"range":12,"attackIntervalTicks":12,"aggroPriority":5}],
            "abilities":{"illager_evoker_single_t3":{"markDamageTakenBonus":0.12,"markDurationTicks":60},
            "illager_raid":{"damagePercentPerTower":0.08,"attackSpeedPercentPerTower":0.04,"damageBonusCap":1,
            "attackSpeedBonusCap":0.4,"illagerTowerDeathGauge":25,"markedKillBonusGauge":10,"waveKillGauge":3,
            "incomeKillGauge":6,"timedEffectDurationTicks":40,"gaugeMax":100}},
            "augmentRules":{"parameters":{"semiontd:job_illager_towers_p":{"gaugePerVolley":50,"damageRatio":3}}}});
        let mut options = IllagerOptions {
            cards: vec!["p".into()],
            gauge: Some(101),
        };
        let mut board = [roster(&cfg, "illager_evoker_single_t3", 1).unwrap(), vec![]];
        assert!(options.apply(&cfg, &mut board).is_err());
        options.gauge = Some(94);
        options.apply(&cfg, &mut board).unwrap();
        let p = board[0][0].illager.unwrap();
        assert_eq!(
            (p.policy, p.mark, p.power, p.speed_cap),
            (illager::INCOME, 0.12, 0.08, 0.4)
        );
        assert_eq!((p.threshold, p.volley, p.initial_gauge), (50, 3., 94));
        assert!(options.apply(&cfg, &mut [vec![], vec![]]).is_err());
    }

    #[test]
    fn nether_cards_require_a_matching_board_and_keep_zero_steal_override() {
        let cfg = json!({"towers":[{"id":"nether_wither_t3","builderId":"semion-td:nether","maxHealth":300,
            "damage":20,"range":8,"attackIntervalTicks":10,"aggroPriority":5}],
            "abilities":{"nether_wither_t3":{"zombieLifeStealRatio":0.0},
                "nether_global":{"lowHealthThreshold":0.7,"criticalHealthThreshold":0.35,"damagePerMissingHealth":0.8,
                    "lowHealthDamageBonusCap":0.75,"lifeStealBonusCap":0.45,"lifeStealPerMissingHealth":0.3,
                    "netherDecayMaxHealthRatioPerSecond":0.0667,"zombieDecayMaxHealthRatioPerSecond":0.2,
                    "zombieReviveHealthRatio":1,"netherLifeStealRatio":0.25,"zombieLifeStealRatio":0.035}},
            "augmentRules":{"parameters":{"semiontd:job_nether_g1":{"healthThreshold":0.6,"decayReduction":0.5}}}});
        let options = NetherOptions {
            cards: vec!["g1".into()],
            health: Some(0.25),
        };
        assert!(options.apply(&cfg, &mut [vec![], vec![]]).is_err());
        let mut sides = [roster(&cfg, "nether_wither_t3", 1).unwrap(), vec![]];
        options.apply(&cfg, &mut sides).unwrap();
        let p = sides[0][0].nether.unwrap();
        assert_eq!((p.initial, p.hot, p.critical), (75., 0.5, 0.6));
        assert_eq!((p.steal, p.zombie_steal), (0.25, 0.));
    }

    #[test]
    fn neutral_options_only_apply_to_the_corresponding_augment_towers() {
        let catalog = json!({"towers":[{"id":"augment_ordnance_factory","builderId":null,"maxHealth":300,
            "availability":"AUGMENT","augmentId":"semiontd:ordnance_factory_call","damage":20,"range":8,
            "attackIntervalTicks":20,"aggroPriority":0}],
            "augmentRules":{"parameters":{"semiontd:ordnance_factory_call":{"healthPerTier":1,"powerPerTier":0.5,
                "areaPerTier":0.15,"shellRadius":3,"shellIntervalTicks":100,"shellTargets":8,"maxShells":4,
                "emeraldPerShell":100,"shellDamage":300}}}});
        let mut board = [
            roster(&catalog, "augment_ordnance_factory", 1).unwrap(),
            vec![],
        ];
        let mut opt = NeutralOptions {
            paid: Some(550),
            waves: None,
        };
        assert!(opt.apply(&mut [vec![], vec![]]).is_err());
        opt.apply(&mut board).unwrap();
        let p = board[0][0].neutral.unwrap();
        assert_eq!((p.paid, p.limit, p.hits, p.amount), (550, 4, 8, 300.));
        opt.waves = Some(1);
        assert!(opt.apply(&mut board).is_err());
    }

    #[test]
    fn pet_replay_requires_a_board_and_a_companion_for_the_leader() {
        let cfg = json!({"abilities":{"t1_pet_keeper":{"bondGrantBase":8,"bondGrantExponent":0.3,"bondCapMultiplier":1,
            "walkBondBase":0,"walkBondPerEmptyTile":0,"walkBondFlat":3}},
            "towers":[{"id":"t1_pet_keeper","builderId":"semion-td:pet_towers","maxHealth":160,"damage":0,
                "range":0,"attackIntervalTicks":20,"aggroPriority":-40}]});
        let mut options = PetOptions {
            rounds: Some(12),
            cards: vec!["g1".into()],
        };
        let mut sides = [roster(&cfg, "t1_pet_keeper", 1).unwrap(), vec![]];
        assert!(options.apply(&cfg, &mut sides).is_err());
        options.cards.clear();
        assert!(options.apply(&cfg, &mut [vec![], vec![]]).is_err());
        options.apply(&cfg, &mut sides).unwrap();
        let p = sides[0][0].pet.unwrap();
        assert_eq!((p.rounds, p.flat, p.exponent), (12, 3., 0.3));
        assert!(pet_profile(&cfg, "t3_pet_keeper").is_err());
    }

    #[test]
    fn gamble_replay_has_bounded_purchases_and_requires_matching_towers() {
        let mut opt = GambleOptions::default();
        opt.bets("odd,even,two,slots").unwrap();
        assert_eq!(opt.purchases, 1 | (2 << 3) | (3 << 6) | (4 << 9));
        assert!(opt.bets("even").is_err());
        assert!(GambleOptions::default().bets("odd,unknown").is_err());
        assert!(
            GambleOptions::default()
                .bets(&["two"; 18].join(","))
                .is_err()
        );
        assert!(opt.apply(&json!({}), &mut [vec![], vec![]]).is_err());
        opt.purchases = 0;
        opt.wager = 1000;
        assert!(opt.apply(&json!({}), &mut [vec![], vec![]]).is_err());
    }

    #[test]
    fn city_config_requires_the_selected_family_and_caps_initial_area() {
        let cfg = json!({"abilities":{"ancient_city_global":{"initialSculk":9,"waveStartSpread":4,
            "maxSculk":256,"resonanceDamageCap":2.25,"resonanceFullAt":224,"deathSpreadCapPerRound":6,
            "maxCombinedDamageBonus":2.55,"incomeMagicDamageMultiplier":1.75},
            "ancient_city_sensor_t1":{"magicDamage":5,"magicCooldownTicks":40,"markDamageBonus":0.1,"markDurationTicks":60}},
            "towers":[{"id":"ancient_city_sensor_t1","builderId":"semion-td:ancient_city","maxHealth":50,
            "damage":2,"range":8,"attackIntervalTicks":20,"aggroPriority":-10}]});
        let mut opt = CityOptions {
            sculk: Some(257),
            ..Default::default()
        };
        let mut sides = [roster(&cfg, "ancient_city_sensor_t1", 1).unwrap(), vec![]];
        assert!(opt.apply(&cfg, &mut sides).is_err());
        opt.sculk = Some(255);
        assert!(opt.apply(&cfg, &mut [vec![], vec![]]).is_err());
        opt.apply(&cfg, &mut sides).unwrap();
        assert_eq!(sides[0][0].terrain.as_ref().unwrap().count(), 256);
        assert_eq!(sides[0][0].city.unwrap().mark_ticks, 60);
        opt.sculk = None;
        opt.apply(&cfg, &mut sides).unwrap();
        assert_eq!(sides[0][0].terrain.as_ref().unwrap().count(), 13);
    }

    #[test]
    fn warlock_history_and_explicit_partner_are_checked() {
        for bad in [
            "1,1,0",
            "1,2,-1,0",
            "2,4,NaN,1",
            "-1,1,1,0",
            "1,2,4,inf",
            "9,2147483648,1,0",
        ] {
            assert!(parse_history(bad, "sacrifices, kills").is_err());
        }
        let history = parse_history("12,1399,0.5,1", "sacrifices, kills").unwrap();
        let catalog = json!({"towers":[{"id":"base_warlock_tower","builderId":"semion-td:warlock_towers",
            "range":4,"maxHealth":80,"attackIntervalTicks":20,"damage":5,"aggroPriority":30}],
            "abilities":{"warlock_global":{"absorptionHeal":30,"speedCap":15,"minInterval":5,
                "awakeningKills":1400,"awakeningThreshold":0.4}}});
        let mut opt = WarlockOptions {
            previous: Some(history),
            ..Default::default()
        };
        assert!(opt.apply(&catalog, &mut [vec![], vec![]]).is_err());
        let mut boards = [roster(&catalog, "base_warlock_tower", 2).unwrap(), vec![]];
        assert!(opt.apply(&catalog, &mut boards).is_err());
        opt.cards.push("p".into());
        opt.apply(&catalog, &mut boards).unwrap();
        let p = boards[0][1].warlock.unwrap();
        assert!(p.partner && !p.unlocked);
        assert_eq!(
            (p.total, p.kills, p.permanent_health, p.permanent_damage),
            history
        );
    }

    #[test]
    fn coverage_marks_unimplemented_towers_and_rejects_duplicate_keys() {
        let other = json!({"id":"unknown_tower","builderId":"test:future","maxHealth":25,"damage":10,
            "range":3,"attackIntervalTicks":20,"aggroPriority":4});
        let known =
            json!({"id":"t1_demon_barrier_tower","builderId":"semion-td:demon_lord_towers"});
        let mut catalog = json!({"towers":[other,known],"versionHash":"test",
            "abilities":{"demon_lord_global":{"baseMaxHealth":450,"bladeDamage":19,"bladeAttackIntervalTicks":12},
            "t1_demon_barrier_tower":{"cooldownTicks":400,"shieldRatio":0.25,"shieldDurationTicks":160}}});
        let audit = catalog_coverage(&catalog).unwrap();
        assert_eq!(audit["available"], 1);
        assert_eq!(audit["missing"], 1);
        assert!(roster(&catalog, "t1_demon_barrier_tower+t1_demon_barrier_tower", 1).is_err());
        catalog["towers"][0] = known;
        assert!(catalog_coverage(&catalog).is_err());
    }
}
