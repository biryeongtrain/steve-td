#!/usr/bin/env python3
"""Replay every supported combat roster and compare seeded one/many-thread output."""
import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
import hashlib
import io
import json
from pathlib import Path
import subprocess


def read_output(data, rounds, matches):
    rows = list(csv.DictReader(io.StringIO(data.decode("utf-8"))))
    if [int(row["round"]) for row in rows] != list(range(1, rounds + 1)):
        raise ValueError("Unexpected round sequence")
    for row in rows:
        if int(row["probes_per_side"]) != matches or int(row["total_ticks"]) < matches:
            raise ValueError("Incomplete battle probes")
        for side in ("left", "right"):
            if not 0 <= int(row[side + "_cleared"]) <= matches or int(row[side + "_total_reward"]) < 0:
                raise ValueError("Invalid clear count or reward")
    return rows


def load_report(directory):
    """Read only complete, internally consistent simulator runs."""
    report = json.loads((directory / "simulator.json").read_text(encoding="utf-8"))
    audit = json.loads((directory / "coverage.json").read_text(encoding="utf-8"))
    loaded = [name for group in audit["groups"] for name in group["available"]]
    missing = [name for group in audit["groups"] for name in group["missing"]]
    if (audit["catalog"] != report["catalog"] or audit["total"] != report["total"]
            or audit["available"] != len(loaded) or audit["missing"] != len(missing)
            or len(set(loaded + missing)) != len(loaded) + len(missing)
            or report["total"] != len(loaded) + len(missing) or sorted(loaded) != sorted(report["probed"])):
        raise ValueError(f"{directory} inconsistent coverage or incomplete tower probes")
    if "baseline" not in report["fixtures"]:
        raise ValueError(f"{directory} missing baseline")
    for tag, fixture in report["fixtures"].items():
        options = fixture["arguments"]
        threads = fixture["threads"]
        if (not tag.replace("-", "").isalnum() or 1 not in threads or len(set(threads)) < 2
                or not all(type(t) is int and 1 <= t <= 64 for t in threads)):
            raise ValueError(f"{directory} invalid fixture {tag}")
        rounds = int(options[options.index("--rounds") + 1])
        matches = int(options[options.index("--matches") + 1])
        if rounds <= 0 or matches <= 0:
            raise ValueError(f"{directory} invalid probe count for {tag}")
        for t in threads:
            path = directory / f"{tag}-{t}.csv"
            data = path.read_bytes()
            if hashlib.sha256(data).hexdigest() != fixture["sha256"]:
                raise ValueError(f"{path} does not match the recorded digest")
            read_output(data, rounds, matches)
    return report


def compare_runs(previous, current, tower_report=None):
    old, new = load_report(previous), load_report(current)
    if old["catalog"] != new["catalog"] or old["total"] != new["total"]:
        raise ValueError("Balance catalogs differ. Replay both binaries with the same catalog.")
    removed = sorted(set(old["probed"]) - set(new["probed"]))
    if removed:
        raise ValueError(f"Lost tower models {removed}")
    for key, expected in old["fixtures"].items():
        actual = new["fixtures"].get(key)
        if not actual or expected["arguments"] != actual["arguments"]:
            raise ValueError(f"Missing or changed scenario {key}")
        if expected["sha256"] == actual["sha256"]:
            continue

        def rows(root):
            with (root / f"{key}-1.csv").open(newline="", encoding="utf-8") as source:
                return list(csv.DictReader(source))

        report_difference(key, rows(previous), rows(current))
    result = {"catalog": new["catalog"], "referenceBinary": old["binarySha256"],
              "currentBinary": new["binarySha256"], "unchangedScenarios": sorted(old["fixtures"]),
              "addedScenarios": sorted(new["fixtures"].keys() - old["fixtures"].keys()),
              "addedTowers": sorted(set(new["probed"]) - set(old["probed"])),
              "probed": len(new["probed"]), "remaining": new["total"] - len(new["probed"])}
    if tower_report:
        data = json.loads(tower_report.read_text(encoding="utf-8"))
        if any(data.get(key) != result[key] for key in ("catalog", "referenceBinary", "currentBinary", "addedTowers")):
            raise ValueError("Per-tower comparison has a different catalog, executable or added towers")
        if sorted(data["towers"]) != sorted(old["probed"]):
            raise ValueError("Incomplete per-tower comparison")
        for name, entry in data["towers"].items():
            args = entry["arguments"]
            roster = args[args.index("--builder") + 1].split(",")
            hashes = entry["sha256BySeed"]
            if (name not in roster or args[args.index("--rounds") + 1] != "30"
                    or args[args.index("--matches") + 1] != "1" or set(hashes) != {"263", "1328"}
                    or not all(len(value) == 64 and len(bytes.fromhex(value)) == 32 for value in hashes.values())):
                raise ValueError(f"Incomplete per-tower results for {name}")
        result["unchangedTowers"] = len(data["towers"])
        result["unchangedTowerRounds"] = 60 * len(data["towers"])
    return result


def report_difference(key, previous, current):
    for left, right in zip(previous, current, strict=True):
        for field in sorted(left.keys() | right.keys()):
            if left.get(field) != right.get(field):
                raise ValueError(f"{key} round {left['round']} changed {field} from {left.get(field)} to {right.get(field)}")
    raise ValueError(f"{key} CSV bytes changed")


def inventory_check(catalog, audit):
    if audit["catalog"] != catalog["versionHash"]:
        raise ValueError("Wrong balance catalog")
    inventory = {row["id"]: row["builderId"] or "unassigned" for row in catalog["towers"]}
    available = set()
    seen = set()
    for group in audit["groups"]:
        for name in group["available"] + group["missing"]:
            if name in seen or inventory.get(name) != group["builder"]:
                raise ValueError(f"Duplicate or misclassified ID {name}")
            seen.add(name)
        available.update(group["available"])
    if (seen != set(inventory) or len(inventory) != audit["total"] or len(available) != audit["available"]
            or len(inventory) - len(available) != audit["missing"]):
        raise ValueError("Catalog audit does not cover every ID exactly once")
    return inventory, available


def compare_tower(name, before, after):
    old = read_output(before, 30, 1)
    new = read_output(after, 30, 1)
    if before != after:
        report_difference(name, old, new)
    return hashlib.sha256(after).hexdigest()


def replay_fixtures(fixtures, replay, threads, workers):
    results = {}
    # Submit the long baseline first. Each case/thread pair writes its own files.
    with ThreadPoolExecutor(max_workers=workers or 1) as pool:
        singles = {case[0]: pool.submit(replay, case, 1)
                   for case in sorted(fixtures, key=lambda c: -c[3])} if workers else {}
        for case in fixtures:
            tag = case[0]
            args, data = replay(case, threads)
            other = singles[tag].result() if workers else replay(case, 1)
            if (args, data) != other:
                raise ValueError(f"Thread count changed {tag} results")
            digest = hashlib.sha256(data).hexdigest()
            print(tag, digest, flush=True)
            results[tag] = {"arguments": args, "threads": [threads, 1], "sha256": digest}
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("simulator", type=Path, nargs="?")
    parser.add_argument("--compare-towers", type=Path, metavar="OLD_BINARY",
                        help="Replay each previously supported tower for 30 rounds on both binaries, then exit.")
    parser.add_argument("--tower-report", type=Path, help="Audit a completed --compare-towers report with --reference.")
    parser.add_argument("--reference", type=Path,
                        help="Compare with an earlier run. Omit simulator to audit two saved runs.")
    parser.add_argument("--catalog", type=Path, default=Path("build/combat-engine/web_catalog"))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--threads", type=int, default=6)
    parser.add_argument("--single-workers", type=int, default=0,
                        help="Run this many single-thread replays alongside the multi-thread pass.")
    args = parser.parse_args()
    if args.tower_report and (args.simulator or not args.reference):
        parser.error("--tower-report requires two saved runs with --reference and --output")
    if args.reference and args.reference.resolve() == args.output.resolve():
        parser.error("reference and output must be separate runs")
    if args.compare_towers and (not args.simulator or args.reference):
        parser.error("--compare-towers needs a new simulator and an old binary, without --reference")
    if not args.simulator:
        if not args.reference:
            parser.error("provide a simulator or --reference")
        print(json.dumps(compare_runs(args.reference, args.output, args.tower_report), indent=2))
        return
    if not 2 <= args.threads <= 64:
        parser.error("--threads must be in 2..64")
    if not 0 <= args.single_workers <= 16:
        parser.error("--single-workers must be in 0..16")
    dest = args.output
    dest.mkdir(parents=True, exist_ok=True)
    binary = args.simulator.resolve()

    def run(*extra, executable=binary):
        cmd = [str(executable), "--catalog", str(args.catalog.resolve())]
        proc = subprocess.run(cmd + list(extra), capture_output=True, check=False)
        if proc.returncode:
            raise RuntimeError(f"{proc.args!r} failed with {proc.returncode}\n{proc.stderr.decode(errors='replace')}")
        return proc.stdout, proc.stderr

    catalog = json.loads((args.catalog / "current.json").read_text(encoding="utf-8"))
    audit = json.loads(run("--catalog-coverage")[0])
    inventory, available = inventory_check(catalog, audit)
    if args.compare_towers:
        previous = args.compare_towers.resolve()
        previous_digest = hashlib.sha256(previous.read_bytes()).hexdigest()
        old = json.loads(run("--catalog-coverage", executable=previous)[0])
        _, shared = inventory_check(catalog, old)
        if not shared or shared - available:
            raise ValueError(f"Empty reference or lost tower models {sorted(shared - available)}")
        comparison = {"catalog": audit["catalog"], "referenceBinary": previous_digest,
                      "currentBinary": hashlib.sha256(binary.read_bytes()).hexdigest(),
                      "addedTowers": sorted(available - shared), "towers": {}}
        available = shared
    report = {"binarySha256": hashlib.sha256(binary.read_bytes()).hexdigest(),
              "catalog": audit["catalog"], "total": len(inventory), "probed": [], "fixtures": {}}
    for name in sorted(available):
        roster, setup = name, []
        if inventory[name] == "semion-td:end_towers" and name != "base_ender_dragon":
            roster = "base_ender_dragon," + name
        if name in ("augment_pulse_relay", "augment_barrier_core", "augment_emergency_bell"):
            roster = name + ",t1_fox_tower,t1_wolf_tower"
        if name == "augment_ordnance_factory":
            setup.extend(["--augment-paid", "550"])
        if name == "augment_starlight_cocoon":
            setup.extend(["--cocoon-waves", "2"])
        if inventory[name] == "semion-td:resonance_towers":
            aspects = ["focus", "wave", "frost", "amplify"]
            other = [a for a in aspects if f"_{a}_" not in name]
            roster = ",".join([name] + [f"t1_resonance_{other[i % 3]}_moobloom" for i in range(5)])
            setup.extend(["--resonance-cards", "s,g1,g2,p"])
        if inventory[name] == "semion-td:pet_towers":
            owner = name.endswith(("_keeper", "_butler", "_trainer"))
            roster = name + ",t1_pet_dog" if owner else "t1_pet_keeper," + name
        if name.startswith(("gamble_dice_", "gamble_spectator_")):
            roster = "gamble_gambler," + name
        if inventory[name] == "semion-td:warlock_towers" and name.endswith("_slave"):
            core = "ranged_warlock_tower" if "_ranged_" in name else "melee_warlock_tower"
            roster = core + "," + name
        if name in ("queen_joker", "queen_random_card_soldier"):
            roster = "queen," + name
        if name in ("adv_queen_joker", "adv_queen_random_card_soldier"):
            roster = "adv_queen," + name
        if inventory[name] == "semion-td:plant_towers":
            if "_seed_" in name or "_spore_" in name:
                ally = ("t3_desert_tower" if "_dry_grass_" in name else "t2_mycelium_tower" if "_mushroom_" in name
                        else "t3_podzol_lilac_tower" if "_spruce_" in name else "t3_meadow_tower")
                roster = f"{name},{ally},t1_panda_tower"
            else:
                prefix = ("dry_grass_seed" if "_desert_" in name else "mushroom_spore" if "_mycelium_" in name
                          else "spruce_seed" if "_podzol_" in name else "oak_seed")
                roster = f"t3_{prefix}_tower,{name},t1_panda_tower"
            setup.extend(["--plant-cards", "s,g1,g2,p", "--plant-growth", "9",
                          "--plant-grid", "0:0,1:0,0:1", "--plant-tree", "1"])
            if name == "plant_gardener":
                setup.extend(["--plant-skills", "3,2,3"])
        if inventory[name] == "semion-td:hero_party":
            roster = "hero_party_hero," + (name if name != "hero_party_hero" else "hero_party_rogue_4")
            roles = [role for role in ("knight", "archer", "mage", "bard") if f"_{role}_" not in roster]
            roster += "".join(f",hero_party_{role}_4" for role in roles[:3])
            setup.extend(["--hero-cards", "s,g1,g2,p", "--hero-weapon", "tome,5",
                          "--hero-armor", "4", "--hero-points", "21"])
        if inventory[name] == "semion-td:engineer_towers":
            roster = f"engineer_copper_golem,engineer_plate_iron,{name},engineer_dispenser_t2"
            setup.extend(["--engineer-cards", "s,g1,g2,p", "--engineer-presses", "37",
                          "--engineer-grid", "-1:0,0:0,1:0,0:1"])
        if inventory[name] == "semion-td:future_agency_towers":
            roster = f"{name},future_agent_combat_g5,future_agent_suppression_g3"
            setup.extend(["--agency-cards", "s,g1,g2,p", "--agency-survivors", "2",
                          "--agency-policies", "multi_target,restraint_rounds,precision_fire,escort_formation"])
        if inventory[name] == "semion-td:pirate":
            roster = f"{name},pirate_first_navigator,pirate_ferryman,pirate_iron_swordsman"
            setup.extend(["--pirate-cards", "s,g1,g2,p", "--pirate-wallet", "1099,599,333,50000",
                          "--pirate-chests", "5,2,1"])
        if inventory[name] == "semion-td:legion_towers":
            roster = f"{name},t1_chicken,t2_penguin_tower,t1_goat_tower"
            setup.extend(["--legion-cards", "s,g1,g2,p", "--legion-queue", "200,1"])
        if inventory[name] == "semion-td:developer":
            roster = f"{name},developer_alpha,developer_test_build"
            setup.extend(["--developer-cards", "s,g1,g2,p", "--developer-bugs", "boundary,first_miss,cache_miss",
                          "--developer-patches", "attack,attack,range,health", "--developer-hotfix", "fire_rate"])
        if inventory[name] == "semion-td:adversary_towers":
            pair = "adversary_fox_form_firework_piercer" if "_rival" in name else "adversary_breeze_rival"
            roster = f"{name},{pair},adversary_fox_form_bell_keeper"
            setup.extend(["--adversary-cards", "g1,g2,p", "--adversary-score", "19", "--income", "husk,bee"])
        if inventory[name] == "semion-td:succubus":
            roster = name + ",succubus_dream_dust_t3,succubus_lullaby_t2,succubus_nightmare_t3"
            setup.extend(["--succubus-cards", "s,g2,p", "--income", "bee,husk"])
        if inventory[name] == "semion-td:army":
            roster = name + ",army_recruit_t1,army_recruit_t1,army_quartermaster_t2"
            setup.extend(["--army-cards", "s,g1,g2,p", "--army-medals", "1.5", "--army-service", "0,9,0"])
        if name.startswith("ocean_"):
            roster = name + ",ocean_water_t2,ocean_pufferfish_t1,ocean_salmon_t2"
            setup.extend(["--ocean-cards", "s,g1,g2,p", "--income", "bee,husk"])
        if name.startswith("frost_"):
            roster = name + ",frost_dongtae,frost_emission_cooling_device_expanded"
            setup.extend(["--frost-cards", "s,g1,g2,p", "--full-operation"])
        if name.startswith("mage_") and name != "mage_core":
            roster = "mage_core," + name
            setup.extend(["--mana", "800"])
            if name.startswith("mage_prophecy_"):
                setup.extend(["--income", name.removeprefix("mage_prophecy_")])
        if args.compare_towers:
            options = ["--builder", roster, "--opponent", "animal", "--matches", "1",
                       "--rounds", "30", "--threads", "1", *setup]
            results = {}
            for seed in ("263", "1328"):
                before, _ = run(*options, "--seed", seed, executable=previous)
                after, _ = run(*options, "--seed", seed)
                results[seed] = compare_tower(f"{name} seed {seed}", before, after)
            comparison["towers"][name] = {"arguments": options, "sha256BySeed": results}
            continue
        output, _ = run("--builder", roster, "--opponent", "animal", "--matches", "2", "--rounds", "2",
                        "--threads", "1", "--seed", "263", *setup)
        read_output(output, 2, 2)
        report["probed"].append(name)
    if args.compare_towers:
        if (hashlib.sha256(previous.read_bytes()).hexdigest() != previous_digest
                or hashlib.sha256(binary.read_bytes()).hexdigest() != comparison["currentBinary"]):
            raise ValueError("A simulator binary changed during the comparison")
        (dest / "tower-comparison.json").write_text(json.dumps(comparison, indent=2) + "\n", encoding="utf-8")
        print(f"Identical CSV for {len(available)} tower IDs with two seeds and 30 rounds per seed")
        return
    print(f"Loaded and ran {len(available)} of {len(inventory)} tower IDs", flush=True)
    (dest / "coverage.json").write_text(json.dumps(audit, indent=2) + "\n", encoding="utf-8")
    fixtures = [
        ("plant", "plant", "hero", 128,
         ["--plant-growth", "9", "--plant-cards", "s,g1,p", "--plant-tree", "1",
          "--plant-skills", "3,2,3", "--hero-weapon", "staff,3", "--income", "bee,husk"]),
        ("soil", "t2_spruce_seed_tower,t3_podzol_rose_tower,t3_podzol_pitcher_tower,t2_mushroom_spore_tower,t3_mycelium_tower,t3_dry_grass_seed_tower,t3_desert_tower",
         "engineer", 128, ["--plant-grid", "-2:0,-1:0,-1:1,3:0,4:0,6:0,7:0", "--plant-cards", "s,g1,g2", "--plant-growth", "21"]),
        ("hero", "hero", "engineer", 128,
         ["--hero-weapon", "longbow,5", "--hero-armor", "5", "--hero-points", "42",
          "--hero-cards", "s,g1,g2,p", "--income", "bee,husk"]),
        ("companions", "hero_party_hero,hero_party_mage_4,hero_party_rogue_4,hero_party_bard_3,hero_party_priest_2",
         "agency", 128, ["--hero-weapon", "greatsword,1", "--hero-armor", "3", "--hero-cards", "s,g1,g2"]),
        ("engineer", "engineer", "pirate", 128,
         ["--engineer-cards", "s,g1,g2,p", "--engineer-presses", "37", "--income", "bee,husk"]),
        ("circuits", "engineer_copper_golem,engineer_plate_stone,engineer_redstone_dust,engineer_door_t2,engineer_tnt_t3,engineer_slime_t2,engineer_piston_t1,engineer_dispenser_t3",
         "agency", 128, ["--engineer-cards", "s,g1,g2,p", "--engineer-grid", "-1:0,0:0,1:0,1:-1,2:0,1:1,0:1,0:-1",
                         "--engineer-presses", "403", "--agency-policies", "precision_fire,restraint_rounds"]),
        ("agency", "agency", "pirate", 128,
         ["--agency-cards", "s,g1,g2,p", "--agency-survivors", "2", "--income", "bee,husk",
          "--agency-policies", "fast_reload,agency_tactics,multi_target,dense_control,escort_formation,professional_agents"]),
        ("evacuate", "future_rebuilder,future_agent_protection_g3,future_agent_suppression_g4,future_agent_combat_g2",
         "agency", 128, ["--agency-cards", "s,p", "--agency-survivors", "1",
                         "--agency-policies", "reaction_training,ceramic_plates,forward_deployment,precision_fire,restraint_rounds"]),
        ("pirate", "pirate", "legion", 128,
         ["--pirate-cards", "g2,p", "--pirate-wallet", "1099,599,333,50000", "--legion-cards", "s,g2", "--income", "bee,husk"]),
        ("treasure", "pirate_shabby_chest,pirate_empire_chest,pirate_deep_chest,pirate_guide,pirate_legendary_ferryman",
         "pirate", 128, ["--pirate-cards", "s,g1,p", "--pirate-chests", "5,1,2", "--pirate-wallet", "500,100,750,51000"]),
        ("legion", "legion", "developer", 128,
         ["--legion-cards", "s,g1,g2,p", "--legion-queue", "40,8", "--developer-patches", "range,attack,attack", "--income", "husk,bee"]),
        ("clones", "illusion_tower,t1_penguin,t2_slime_tower,t2_dps_chicken_tower,t2_strong_goat_tower",
         "legion", 128, ["--legion-cards", "s,g2,p", "--legion-queue", "200,1", "--income", "skeleton"]),
        ("developer", "developer", "adversary", 128,
         ["--developer-cards", "s,g1,g2,p", "--developer-bugs", "buffer_overrun,cache_miss,overkill,floating_point",
          "--developer-opts", "range,accuracy", "--developer-patches", "attack,attack,range,health",
          "--developer-hotfix", "fire_rate", "--income", "bee,husk"]),
        ("maintenance", "developer_alpha,developer_test_build,developer_debugger",
         "developer_release,developer_lts,developer_profiler", 128,
         ["--developer-bugs", "memory_leak,garbage_collection,exception_handling,null_pointer",
          "--developer-opts", "slot,judgement", "--developer-patches", "health,health,aggro,attack",
          "--developer-hotfix", "attack", "--developer-instability", "4", "--developer-leak", "6"]),
        ("adversary", "adversary", "dreams", 128,
         ["--adversary-cards", "s,g1,g2,p", "--adversary-score", "39", "--succubus-cards", "s,g1,p",
          "--income", "husk,bee"]),
        ("rivals", "adversary_fox_form_mace_executioner,adversary_fox_form_ominous_hexer,adversary_creeper_rival",
         "t1_fox_tower,adversary_fox_form_big_game_tracker,adversary_phantom_rival_enhanced",
         128, ["--adversary-cards", "s,g1,p", "--income", "skeleton"]),
        ("dreams", "dreams", "army", 128,
         ["--succubus-cards", "s,g2,p", "--army-cards", "s,g1", "--army-service", "9,0,2", "--income", "husk,bee"]),
        ("lucid", "succubus_dream_dust_t2,succubus_lullaby_t3,succubus_lullaby_t1,succubus",
         "succubus_nightmare_t3,succubus_sleepwalker_t3,succubus_dream_dust_t3",
         128, ["--succubus-cards", "s,g1,g2,p", "--income", "skeleton"]),
        ("army", "army", "ocean", 128,
         ["--army-cards", "s,g1,g2,p", "--army-service", "9,0,2", "--army-medals", "5.5",
          "--army-reserves", "army_gunner_t2,army_recruit_t1", "--ocean-cards", "s,g1,g2,p", "--income", "husk,bee"]),
        ("army-promotion", "army_recruit_t1,army_recruit_t1,army_gop_sentry_t2,army_clerk_t1",
         "army_gunner_t2,army_gunner_t2,army_guard_t1,army_drill_sergeant_t2",
         128, ["--army-service", "9,0", "--army-cards", "s,g1,g2", "--income", "skeleton"]),
        ("ocean", "ocean", "illager", 128,
         ["--ocean-cards", "s,g1,g2,p", "--illager-cards", "s,g1,g2,p", "--income", "husk,bee,skeleton"]),
        ("ocean-dry", "ocean_guardian_t2,ocean_cod_t1,ocean_salmon_t2,ocean_squid_t1",
         "ocean_salmon_t3,ocean_water_t1,ocean_water_t2,ocean_cod_t2,ocean_tropical_fish_t1",
         128, ["--ocean-water", "5", "--ocean-cards", "s,g2", "--income", "husk"]),
        ("illager", "illager", "resonance", 128,
         ["--illager-cards", "s,g1,g2,p", "--resonance-cards", "s,g1,g2,p", "--income", "bee,husk,skeleton"]),
        ("illager-raid", "illager_vindicator_t1,illager_witch_low_t2,illager_pillager_t1,illager_evoker_single_t3",
         "illager_vex_t1,illager_vindicator_captain_t2,illager_witch_high_t2,illager_pillager_captain_splash_t2",
         128, ["--illager-gauge", "94", "--illager-cards", "s,g2,p", "--income", "husk"]),
        ("resonance", "resonance", "nether", 128,
         ["--resonance-cards", "s,g1,g2,p", "--nether-cards", "s,g2", "--income", "husk,bee"]),
        ("resonance-local", "t3_resonance_frost_moobloom,t3_resonance_wave_moobloom,t1_resonance_focus_moobloom,"
         "t2_resonance_wave_moobloom,t2_resonance_amplify_moobloom,t2_resonance_focus_moobloom",
         "t3_resonance_amplify_moobloom,t3_resonance_frost_moobloom,t3_resonance_focus_moobloom,"
         "t1_resonance_focus_moobloom,t1_resonance_wave_moobloom,t1_resonance_frost_moobloom",
         128, ["--resonance-cards", "s,g2"]),

        ("nether", "nether", "augment-attack", 128,
         ["--nether-cards", "s,g1,g2,p", "--nether-health", "0.31", "--income", "husk,bee"]),
        ("nether-transition", "nether_strider_t1,nether_hoglin_t1,nether_magma_cube_t1,nether_skeleton_t1",
         "nether_piglin_t2,nether_zoglin_t2,nether_blaze_t2,nether_wither_skeleton_t2", 128,
         ["--nether-cards", "s,g2,p", "--nether-health", "0.001"]),
        ("augment", "augment-attack", "augment-support", 128,
         ["--augment-paid", "550", "--cocoon-waves", "2", "--income", "bee,husk"]),
        ("augment-early", "augment_starlight_cocoon,augment_barrier_core,t1_pet_dog,t1_pet_keeper",
         "augment_ordnance_factory,augment_giant_hunter,augment_emergency_bell,t1_wolf_tower", 128,
         ["--augment-paid", "99", "--cocoon-waves", "0"]),
        ("pet", "pet", "gamble", 128, ["--pet-rounds", "8", "--pet-cards", "s,g1,g2,p", "--income", "husk"]),
        ("pet-growth", "t1_pet_dog,t2_pet_trainer,t1_pet_cat,t1_pet_bird,t2_pet_dog",
         "ancient-city", 128, ["--pet-rounds", "12", "--pet-cards", "s,p"]),
        ("gamble", "gamble", "ancient-city", 128, ["--gamble-bets", "two,odd,even,slots,two,slots",
         "--gamble-cards", "s,g1,g2,p", "--poker-bet", "1000", "--income", "bee,husk"]),
        ("gamble-support", "gamble_dark_king,gamble_king,gamble_spectator_t2,gamble_spectator_t3,gamble_dice_t1,gamble_poker_table",
         "warlock-melee", 128, ["--gamble-cards", "s", "--poker-bet", "800"]),
        ("ancient-city", "ancient-city", "warlock-melee", 128,
         ["--city-cards", "s,g1,g2,p", "--city-sculk", "217", "--income", "bee,husk"]),
        ("city-growth", "ancient_city_warden_t1,ancient_city_sensor_t1,ancient_city_warden_t4,ancient_city_catalyst_t2",
         "insect", 128, ["--city-cards", "s,p"]),
        ("warlocks", "warlock-melee", "warlock-ranged", 128,
         ["--warlock-history", "19,1399,420,58", "--income", "bee,husk"]),
        ("warlock-share", "melee_warlock_tower,ranged_warlock_tower,t2_slave,t2_ranged_slave,t3_slave,t3_ranged_slave",
         "warlock-base", 128, ["--warlock-cards", "s,g1,g2,p", "--warlock-history", "38,1400,3200,195"]),
        ("end", "end", "insect-adv", 128, ["--end-cards", "s,g1,g2,p",
                                              "--end-history", "35,28,1850,165", "--income", "bee,husk"]),
        ("insects", "insect", "insect-adv", 128, ["--insect-cards", "s,g1,g2,p,s2,g3", "--income", "skeleton,bee"]),
        ("insect-veterans", "insect", "insect-adv", 128, ["--insect-veterans"]),
        ("advanced", "animal-adv", "undead-adv", 256, ["--income", "husk,skeleton,bee"]),
        ("survivors", "adv_t4_pig_leader_tower,adv_t4_fox_leader_tower,adv_t4_wolf_leader_tower,adv_t4_rabbit_leader_tower",
         "undead-adv", 128, ["--fallen-pack", "4", "--fox-gain", "8", "--legacy", "0.08,0.12,10.5,50"]),
        ("village", "villager", "villager-adv", 256,
         ["--villager-cards", "s,g1,g2,p", "--villager-adv-cards", "s,g1,g2,p", "--survival-stacks", "2",
          "--villager-xp", "22", "--reputation", "15", "--income", "husk,bee,skeleton"]),
        ("queen", "queen-court", "queen-adv-court", 96,
         ["--queen-cards", "s,g1,g2,p", "--queen-deck", "H1,D2,C3,S6,H13", "--income", "bee,skeleton"]),
        ("frost", "frost", "atlantis", 256, ["--frost-cards", "s,g1,g2,p", "--income", "bee,skeleton", "--full-operation"]),
        ("mage", "mage_core,mage_spell_mana_missile,mage_spell_wind_cutter,mage_prophecy_bee",
         "mage_core,mage_spell_chain_lightning,mage_spell_frost_wave,mage_prophecy_skeleton", 256,
         ["--income", "bee,skeleton,bee", "--mage-cards", "s,g1,g2,p"]),
        ("lord", "t4_demon_barrier_tower+t4_hellfire_brand_tower+t4_grip_of_doom_tower+"
         "t4_summon_fiend_tower+t4_abyss_vortex_tower+t4_rift_cleave_tower+t4_soul_drain_tower",
         "atlantis", 256, []),
        ("baseline", "undead", "animal", 10000, []),
    ]
    def replay(case, threads):
        tag, left, right, matches, options = case
        fixture = ["--builder", left, "--opponent", right, "--matches", str(matches), "--rounds", "30",
                   "--seed", "263", *options]
        data, stats = run(*fixture, "--threads", str(threads))
        read_output(data, 30, matches)
        (dest / f"{tag}-{threads}.csv").write_bytes(data)
        (dest / f"{tag}-{threads}.stats").write_bytes(stats)
        return fixture, data

    report["fixtures"] = replay_fixtures(fixtures, replay, args.threads, args.single_workers)
    if hashlib.sha256(binary.read_bytes()).hexdigest() != report["binarySha256"]:
        raise ValueError("Simulator binary changed during the run")
    (dest / "simulator.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    if args.reference:
        print(json.dumps(compare_runs(args.reference, dest), indent=2))


if __name__ == "__main__":
    main()
