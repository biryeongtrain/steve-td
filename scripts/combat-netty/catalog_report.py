"""Compare seeded, per-tick lane replays for the entire server catalog."""
import argparse
from collections import Counter
from contextlib import ExitStack
import gzip
import hashlib
import json
from pathlib import Path

from match_report import MODES, compare_bytewise, verify_reference
from report import require, verify_engines

MINIMUM = {"tower": 602, "augment": 182, "trait": 20}


def validate_lineups(cases):
    ids = set()
    for case in cases:
        key, cells, board = (case[k] for k in ("id", "cells", "board"))
        require(case["kind"] == "lineup" and key and key not in ids and case["job"], "Invalid lineup")
        ids.add(key)
        require(2 <= len(board) == len(cells) <= 64 and all(board), f"Invalid board {key}")
        if "designs" in case or case["job"] == "semion-td:blueprint":
            designs = case.get("designs")
            require(case["job"] == "semion-td:blueprint" and isinstance(designs, list)
                    and len(designs) == len(board), f"Invalid designs {key}")
            for index, design in enumerate(designs, 1):
                require(board[index - 1] == f"blueprint_00000000_{index}"
                        and isinstance(design, dict) and design.get("priority") in {"FIRST", "STRONGEST", "WEAKEST", "NEAREST", "SENT_FIRST"}
                        and type(design.get("damage", 50)) in (int, float) and 0 <= design.get("damage", 50) <= 400
                        and type(design.get("interval", 20)) is int and 5 <= design.get("interval", 20) <= 100
                        and isinstance(design.get("modules"), dict)
                        and all(type(level) is int and 1 <= level <= 3 for level in design["modules"].values()),
                        f"Invalid module setup {key}/{index}")
        for pos in cells:
            require(len(pos) == 2 and all(type(x) is int for x in pos)
                    and 0 <= pos[0] < 18 and 0 <= pos[1] < 32, f"Bad position in {key}")
        require(len(set(map(tuple, cells))) == len(cells), f"Overlapping positions in {key}")
    require(ids, "No lineups configured")
    return {"lineup": len(ids)}


def matrix(cases, minimum=MINIMUM):
    ids = {kind: set() for kind in minimum}
    for case in cases:
        kind, key, job, board = (case[name] for name in ("kind", "id", "job", "board"))
        require(kind in ids and key and key not in ids[kind], f"Unknown or duplicate {kind} {key}")
        ids[kind].add(key)
        require(job and (board == [key] if kind == "tower" else len(board) == 3), f"Invalid board {key}")
    for kind, keys in ids.items():
        require(len(keys) >= minimum[kind], f"Incomplete {kind} catalog")
    require(all(set(c["board"]).issubset(ids["tower"]) for c in cases), "Unknown tower on board")
    return {kind: len(keys) for kind, keys in ids.items()}


def compare_frames(streams, cases, duration):
    checksum = hashlib.sha256()
    rows = 0
    observations = []
    for index, case in enumerate(cases):
        label = case["kind"] + " " + case["id"]
        peak = 0
        acquired = False
        details = {}
        queen = case["kind"] == "lineup" and case["job"] in ("semion-td:queen_towers", "semion-td:queen_adv_towers")
        engineer = case["kind"] == "lineup" and case["job"] == "semion-td:engineer_towers"
        blueprint = "designs" in case
        for tick in range(duration + 1):
            line = compare_bytewise({mode: next(stream, None) for mode, stream in streams.items()},
                                    f"{label} tick {tick}")
            checksum.update(line)
            row = json.loads(line)
            require(row[:2] == [index, tick] and len(row) == (12 if queen or engineer or blueprint else 11),
                    f"Broken timeline {label} tick {tick}")
            if queen:
                role, rules, tickets, charge, poker, giant, execution, scales = row[11]
                require(role == "queen" and rules == ("ADV" if "_adv_" in case["job"] else "NORMAL")
                        and len(scales) == len(row[3]), f"Wrong Queen state {label}")
                details["minScale"] = min([details.get("minScale", 1)] + [pair[0] for pair in scales])
                details["giantTicks"] = details.get("giantTicks", 0) + giant
                details["peakCharge"] = max(details.get("peakCharge", 0), charge)
            if engineer:
                role, presses, timers = row[11]
                require(role == "engineer", f"Wrong trap state {label}")
                details["presses"] = max(details.get("presses", 0), presses)
                details["activeTicks"] = details.get("activeTicks", 0) + any(t > 0 for t in timers)
            if blueprint:
                role, states = row[11]
                require(role == "blueprint" and len(states) == len(row[2]), f"Wrong design state {label}")
                for name, prefix in (("copies", "합체"), ("minions", "하수인"), ("repeat", "미니멀리즘"),
                                     ("focus", "집중 사격"), ("frenzy", "광란")):
                    count = sum(any(line.startswith(prefix) and not line.startswith(prefix + " 0")
                                    and (name in {"copies", "minions"} or "/" in line)
                                    for line in lines) for lines in states)
                    details[name] = max(details.get(name, 0), count)
            towers, monsters = row[2:4]
            if tick == 0:
                remaining = Counter(case["board"]) - Counter(t[0] for t in towers)
                # Adversary rivals summon their opponent in the wave-start hook, before the first tick.
                require(not remaining and (not monsters or any(t.startswith("adversary_") for t in case["board"])),
                        f"Invalid initial state {label}")
            if tick:
                peak = max(peak, len(monsters))
            acquired |= any(t[6] > 0 for t in towers)
            rows += 1
        require(peak > 0, f"No enemies spawned for {label}")
        observations.append(dict(peak=peak, acquired=acquired, cleared=row[4], kills=row[8], details=details))
    for mode, stream in streams.items():
        require(next(stream, None) is None, f"Extra frames in {mode}")
    return dict(frames=rows, sha256=checksum.hexdigest()), observations


def summarize(results, cases, observed, duration):
    require(len(cases) == len(results) == len(observed), "Incomplete catalog result")
    damage = Counter()
    acquired = Counter()
    support = Counter()
    no_damage = []
    for case, result, obs in zip(cases, results, observed):
        kind, key = case["kind"], case["id"]
        require(case == result["scenario"], f"Reordered case {key}")
        require(all(result[k] == obs[k] for k in ("peak", "cleared", "kills"))
                and 0 < result["fightingTicks"] <= duration, f"Invalid totals {key}")
        metrics = result["metrics"]
        require(metrics and all(m["sampleCount"] >= 1 for m in metrics), f"Missing combat metrics {key}")
        if obs["acquired"]:
            acquired[kind] += 1
        if any(m["healingDone"] > 0 for m in metrics):
            support[kind] += 1
        # Only credit the listed tower with damage it dealt. An allied summon can have its own row.
        if any((kind != "tower" or m["towerTypeId"] == key)
               and m["physicalDamageDealt"] + m["magicDamageDealt"] > 0 for m in metrics):
            damage[kind] += 1
        elif kind == "tower":
            no_damage.append(key)
    require(damage["tower"] + damage["lineup"] > 0, "No tower dealt damage")
    return dict(boardTargetObserved=acquired, boardHealingObserved=support, damageObserved=damage,
                towersWithoutOwnDamage=no_damage, lineupEffects={case["id"]: row["details"]
                    for case, row in zip(cases, observed) if row["details"]})


def read_catalog(root, reference=None):
    config = json.loads((root / "setup.json").read_text())
    require(config.get("match") == "catalog" and config["seeded"], "Expected seeded catalog replay")
    duration = config["ticks"]
    require(60 <= duration <= 1800, "Invalid duration")
    engines = verify_engines(root, config)
    folders = {mode: root / mode for mode in MODES}
    if reference is not None:
        folders["reference"] = verify_reference(root, reference, config)
    manifest = compare_bytewise({m: (d / "cases.json").read_bytes() for m, d in folders.items()}, "catalog")
    cases = json.loads(manifest)
    if "lineups" in config:
        lineups = (root / "lineups.json").read_bytes()
        require(hashlib.sha256(lineups).hexdigest() == config["lineups"]
                and json.loads(lineups) == cases, "Lineup manifest changed")
        counts = validate_lineups(cases)
    else:
        counts = matrix(cases)
    with ExitStack() as stack:
        streams = {m: stack.enter_context(gzip.open(d / "catalog.jsonl.gz")) for m, d in folders.items()}
        frames, observed = compare_frames(streams, cases, duration)
    final = compare_bytewise({m: (d / "match.json").read_bytes() for m, d in folders.items()}, "metrics")
    result = json.loads(final)
    require(result["ticks"] == duration and result["round"] == 25 and result["wave"] == 6, "Wrong test conditions")
    stats = summarize(result["results"], cases, observed, duration)
    return dict(config=config, engines=engines, reference=str(reference) if reference else None,
                counts=counts, trace=frames, stats=stats, resultSha256=hashlib.sha256(final).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--reference", type=Path, help="Separate four-mode run or --legacy Java reference")
    args = parser.parse_args()
    report = read_catalog(args.root, args.reference)
    (args.root / "catalog-report.json").write_text(json.dumps(report, indent=2) + "\n")
    print(report["counts"], report["trace"], report["stats"]["damageObserved"])


if __name__ == "__main__":
    main()
