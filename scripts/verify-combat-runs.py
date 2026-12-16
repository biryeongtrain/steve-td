#!/usr/bin/env python3
"""Check the four full Fabric GameTest logs and the two seeded simulator outputs.

The server's in-process comparisons are authoritative for numeric equality. Separate
GameTest JVMs use different random entity UUIDs and need not have identical event counts.
"""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import re


def require(condition, message):
    if not condition:
        raise ValueError(message)


def report(path, mode):
    data = path.read_text(encoding="utf-8", errors="replace")
    passed = re.findall(r"All (\d+) required tests passed", data)
    require(len(passed) == 1 and int(passed[0]) > 0 and data.count("BUILD SUCCESSFUL") == 1,
            f"{path} missing or ambiguous test result")
    require("BUILD FAILED" not in data and "Combat divergence" not in data, f"{path} failed")
    modes = re.findall(r"\(SemionCombat\) Combat mode=(\S+)", data)
    entries = re.findall(r"\(SemionCombat\) Combat results (.*)", data)
    stats = {"requiredGameTests": int(passed[0])}
    if mode == "java":
        require(not modes and not entries and "Combat library unavailable" not in data,
                f"{path} expected the default Java mode")
        return stats
    expected = "shadow" if mode == "shadow" else "native"
    require(modes == [expected] and len(entries) == 1, f"{path} expected one {expected} process")
    result = entries[0]
    require("failure=null " in result and " lane " in result and " targets " in result,
            f"{path} missing successful comparison summary")
    scalar, rest = result.split(" lane ", 1)
    lanes, targets = rest.split(" targets ", 1)

    def section(fields):
        return {op: [int(checked), int(used)] for op, checked, used in
                re.findall(r"([A-Z_]+)=(\d+)/(\d+)", fields)}

    for name, text in [("rules", scalar), ("lanes", lanes), ("targets", targets)]:
        operations = section(text)
        require(operations, f"{path} empty {name}")
        totals = [sum(column) for column in zip(*operations.values())]
        stats[name] = {"compared": totals[0], "used": totals[1], "operations": operations}
        if name == "rules":
            require(f"compared={totals[0]} applied={totals[1]} " in result and totals[0] > 0,
                    f"{path} invalid rule counters")
        if mode == "shadow":
            require(totals[0] > 0 and totals[1] == 0, f"{path} shadow modified {name}")
        else:
            require(totals[1] > 0, f"{path} no native decisions for {name}")
            if name != "rules":
                require((totals[0] == 0) == (mode == "direct"), f"{path} wrong comparison mode")
    for op in ("SLOTS", "FORM_UP", "DEATH", "REVIVAL", "AREA", "SHUFFLE", "PACK", "ACTIONS", "POWER", "ORDERED_TARGETS", "PRESSURE_WALL", "BOSS"):
        checked, used = stats["lanes"]["operations"][op]
        require((mode == "direct" or checked > 0) and (mode == "shadow" or used > 0),
                f"{path} missing coverage of {op}")
    for op in ("BLUEPRINT_HIT", "BLUEPRINT_FOCUS", "BLUEPRINT_FRENZY", "BLUEPRINT_GUARD",
               "BLUEPRINT_POISON", "BLUEPRINT_PUSH", "BLUEPRINT_SCALE", "BLUEPRINT_ROLL",
               "BLUEPRINT_STACK", "BLUEPRINT_REPEAT", "BLUEPRINT_FUSION",
               "BOSS_DAMAGE", "PACK_POWER", "PACK_LOSS", "PACK_INTERVAL", "PACK_MITIGATION", "ANIMAL_ATTACK",
               "LEGACY_ELIGIBLE", "LEGACY_PROGRESS", "LEGACY_STAT", "LEGACY_HEALTH",
               "END_RATIO", "END_ROLLBACK", "END_SCALE", "END_STACK", "END_SPEED", "END_DAMAGE", "END_ARMOR",
               "END_SPLASH", "END_BREATH", "END_DURATION",
               "WARLOCK_SCALE", "WARLOCK_PASSIVE", "WARLOCK_HEALTH", "WARLOCK_ATTACK", "WARLOCK_SPEED",
               "WARLOCK_AWAKEN", "WARLOCK_RADIUS", "WARLOCK_HEAL", "WARLOCK_STACK", "WARLOCK_ARMOR",
               "CITY_RESONANCE", "CITY_COMBINED", "CITY_INCOME", "CITY_MAGIC",
               "CITY_HEALTH", "CITY_SONIC", "CITY_PULSE", "CITY_ARMOR",
               "GAMBLE_VALUE", "GAMBLE_CLAMP", "GAMBLE_INSURANCE", "GAMBLE_SCORE",
               "GAMBLE_PARITY", "GAMBLE_DOUBLE", "GAMBLE_SLOT", "GAMBLE_SHARE",
               "GAMBLE_MAGIC", "GAMBLE_SYMBOL", "GAMBLE_DIE", "GAMBLE_HAND",
               "GAMBLE_HEALTH",
               "NEUTRAL_TIER", "NEUTRAL_GROWTH", "NEUTRAL_LIMIT",
               "NEUTRAL_REDIRECT", "NEUTRAL_RESCUE", "NEUTRAL_ATTACK",
               "NEUTRAL_RANGE", "NEUTRAL_STOCK", "NEUTRAL_HATCH",
               "NEUTRAL_CHARGE", "NEUTRAL_RELAY",
               "NETHER_DECAY", "NETHER_LOW", "NETHER_SPEED",
               "NETHER_LIMIT", "NETHER_STEAL", "NETHER_BOOST",
               "NETHER_PHASE",
               "RESONANCE_LEVEL", "RESONANCE_DAMAGE", "RESONANCE_INTERVAL",
               "RESONANCE_REDUCTION", "RESONANCE_CHARGE", "RESONANCE_POWER",
               "RESONANCE_HEALTH", "RESONANCE_REMOTE", "RESONANCE_CYCLE",
               "ILLAGER_BUFF", "ILLAGER_GAUGE", "ILLAGER_VOLLEY",
               "ILLAGER_REMAINDER", "ILLAGER_MULTIPLIER", "ILLAGER_FORCE",
               "ILLAGER_MARK", "ILLAGER_ACTIVE", "ILLAGER_POWER",
               "OCEAN_ROOT", "OCEAN_STACK", "OCEAN_SUPPLY", "OCEAN_COST",
               "OCEAN_TIDE", "OCEAN_LOSS", "OCEAN_PERIOD", "OCEAN_TRANSFER",
               "OCEAN_CHARGE", "OCEAN_REDUCTION", "OCEAN_DAMAGE",
               "ARMY_RANK", "ARMY_GAIN", "ARMY_SERVICE", "ARMY_DAMAGE",
               "ARMY_MEDAL", "ARMY_GUARD", "ARMY_POWER", "ARMY_REFUND",
               "ARMY_WITHIN", "ARMY_CYCLE", "ARMY_TICKET",
               "DREAM_STACK", "DREAM_WAKE", "DREAM_EFFECT", "DREAM_BONUS",
               "DREAM_POWER", "DREAM_GUARD", "DREAM_COUNT", "DREAM_ABSORB",
               "DREAM_ATTACK", "DREAM_EXECUTE",
               "FOX_ABSORB", "FOX_RESOLVE", "FOX_POST", "FOX_REDUCTION",
               "FOX_INCOMING", "FOX_RECOIL", "FOX_HEAL", "FOX_GROWTH",
               "FOX_ARMOR", "FOX_ECHO", "FOX_BREAK", "FOX_SCALE",
               "DEV_MILESTONE", "DEV_PATCH", "DEV_DROP", "DEV_HP",
               "DEV_RANGE", "DEV_INTERVAL", "DEV_DAMAGE", "DEV_EDGE",
               "DEV_SPREAD", "DEV_OVERFLOW", "DEV_MITIGATE", "DEV_RECOVER",
               "DEV_CHANCE", "DEV_SPLASH", "DEV_PRIORITY",
               "LEGION_DUE", "LEGION_SCALE", "LEGION_DURABILITY", "LEGION_PERIOD",
               "LEGION_AGGRO", "LEGION_POWER", "LEGION_HASTE", "LEGION_STACK",
               "LEGION_SAVE", "LEGION_MERGE", "LEGION_OUTGOING", "LEGION_VISUAL",
               "LEGION_RADIUS", "LEGION_NORM",
               "PIRATE_SCALE", "PIRATE_STEP", "PIRATE_LOST", "PIRATE_PERIOD",
               "PIRATE_RICH", "PIRATE_REACH", "PIRATE_REWARD", "PIRATE_GUARD",
               "PIRATE_DIST", "PIRATE_ROUNDS", "PIRATE_DELAY", "PIRATE_LEFT",
               "AGENCY_POWER", "AGENCY_BLOCK", "AGENCY_PERIOD", "AGENCY_WALK",
               "AGENCY_RANGE", "AGENCY_AREA", "AGENCY_COPIES", "AGENCY_POLICY",
               "AGENCY_DENSE", "AGENCY_CARRY", "AGENCY_SLOW", "AGENCY_LINK",
               "AGENCY_WARD", "AGENCY_EXTRA",
               "ENGINEER_BOOST", "ENGINEER_TIER", "ENGINEER_SHOT", "ENGINEER_DOOR",
               "ENGINEER_SLOW", "ENGINEER_EXTRA", "ENGINEER_REDUCE", "ENGINEER_STEP",
               "ENGINEER_DIST", "ENGINEER_FIRE", "ENGINEER_SCALE", "ENGINEER_GAP",
               "ENGINEER_RAD",
               "HERO_GAIN", "HERO_FOCUS", "HERO_ARMOR", "HERO_HEALTH",
               "HERO_RATIO", "HERO_CYCLE", "HERO_EDGE", "HERO_BOW",
               "HERO_SCALE", "HERO_PIERCE", "HERO_ALIGN", "HERO_COVER",
               "HERO_SHARE", "HERO_REACH", "HERO_BONUS",
               "PLANT_GROW", "PLANT_FIELD", "PLANT_POWER", "PLANT_THORN",
               "PLANT_HURT", "PLANT_CAST", "PLANT_BURN", "PLANT_SHARE",
               "PLANT_BLAST", "PLANT_STEP", "PLANT_OVERLAP", "PLANT_RADIUS",
               "PLANT_HEIGHT", "PLANT_CYCLE", "PLANT_POOL",
               "PET_GRANT", "PET_WALK", "PET_GAIN", "PET_GROWTH",
               "PET_PACK", "PET_POWER", "PET_HEALTH", "PET_RESCALE",
               "PET_TAKEN", "PET_SPLASH", "PET_HEAL",
               "INSECT_MOLT", "INSECT_HP", "INSECT_TAKEN", "INSECT_HIT", "INSECT_WAIT", "INSECT_BURST",
               "INSECT_LARVAE", "INSECT_HATCH",
               "VILLAGE_DELAY", "VILLAGE_CLERIC", "VILLAGE_BONUS", "VILLAGE_XP", "VILLAGE_AWARD",
               "VILLAGE_REPUTATION", "VILLAGE_UPGRADE", "VILLAGE_INHERIT", "VILLAGE_CAT",
               "QUEEN_HAND", "QUEEN_LOW", "QUEEN_STAT", "QUEEN_HP", "QUEEN_GROW", "QUEEN_VISUAL",
               "QUEEN_PERIOD", "QUEEN_CARD_HEALTH", "CHILL", "COLD_WAVE", "THAW", "FROST_AURA", "FROST_TRIGGER", "FROST_DEFENSE", "FROZEN_FOOD",
               "MANA_ADD", "MANA_LOSS", "MANA_POWER", "MAGE_RAY",
               "PRESSURE_GAIN", "PRESSURE_TRANSFER", "LORD_SEGMENT", "LORD_DRAIN", "LORD_CHOP",
               "LORD_GRIP", "LORD_BLAST", "LORD_PULL", "LORD_WAVES", "LORD_CONE", "LORD_REFUND", "LORD_SCALE"):
        checked, used = stats["rules"]["operations"][op]
        require(checked + used > 0, f"{path} missing coverage of {op}")
    return stats


def simulation(one, many):
    content = one.read_bytes()
    require(content == many.read_bytes(), "seeded simulator outputs differ")
    rows = list(csv.DictReader(content.decode("utf-8").splitlines()))
    require([int(row["round"]) for row in rows] == list(range(1, 31)), "expected 30 rounds")
    for row in rows:
        require(int(row["probes_per_side"]) == 10000 and int(row["total_ticks"]) > 0, "incomplete probe")
        for key in ("left_cleared", "right_cleared"):
            require(0 <= int(row[key]) <= 10000, "invalid clear count")
    return {"rounds": len(rows), "probesPerRoundPerSide": 10000, "sha256": hashlib.sha256(content).hexdigest()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = ("java", "shadow", "native", "direct")
    for mode in modes:
        parser.add_argument("--" + mode, required=True, type=Path)
    parser.add_argument("--simulation", nargs=2, type=Path, metavar=("ONE_THREAD", "MANY_THREADS"))
    args = parser.parse_args()
    runs = {mode: report(getattr(args, mode), mode) for mode in modes}
    require(len({r["requiredGameTests"] for r in runs.values()}) == 1, "different GameTest counts")
    if args.simulation:
        runs["simulator"] = simulation(*args.simulation)
    print(json.dumps(runs, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
