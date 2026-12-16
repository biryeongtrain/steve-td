"""Recheck complete replays and network evidence, then aggregate operation coverage for one build."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re

from audit_legacy import audit
from report import read_run, require


def counters(text):
    rows = [line for line in text.splitlines() if "Combat results batches=" in line]
    require(len(rows) == 1 and "failure=null " in rows[0], "Missing clean engine report")
    scalar, tail = rows[0].split(" lane ")
    lane, target = tail.split(" targets ")
    result = {}
    for name, group in (("rules", scalar), ("lanes", lane), ("targets", target)):
        for key, checked, used in re.findall(r"\b([A-Z_0-9]+)=(\d+)/(\d+)", group):
            op = name + "." + key
            require(op not in result, "Repeated operation " + op)
            result[op] = int(checked), int(used)
    return result


def combined(games, roots, mode):
    values = {group + "." + k: row for group in ("rules", "lanes", "targets")
              for k, row in games[mode][group]["operations"].items()}
    column = 0 if mode == "shadow" else 1
    counts = Counter({op: row[column] for op, row in values.items()})
    for root in roots:
        trace = counters((root / mode / "server.log").read_text(errors="replace"))
        # TargetBatch only prints policies that participated in this particular match.
        absent = values.keys() - trace.keys()
        require(trace.keys() <= values.keys() and all(k.startswith("targets.") for k in absent),
                "Different operation sets in " + str(root))
        counts.update({op: row[column] for op, row in trace.items()})
    return dict(total=sum(counts.values()), operations=len(counts), exercised=sum(v > 0 for v in counts.values()),
                missing=sorted(k for k, v in counts.items() if v == 0), counts=counts)


def blueprint_coverage(boards, effects, shadow, direct):
    designs = [design for board in boards for design in board.get("designs", [])]
    modules = {module for design in designs for module in design["modules"]}
    priorities = {design["priority"] for design in designs}
    require(len(modules) >= 26 and len(priorities) == 5, "Incomplete design module or target coverage")
    active = {key: max((effects.get(board["id"], {}).get(key, 0) for board in boards if board.get("designs")),
                       default=0) for key in ("focus", "frenzy", "repeat", "copies", "minions")}
    require(all(active.values()), "Dormant blueprint mechanics on server")
    checked, applied = {}, {}
    for name in ("HIT", "FOCUS", "FRENZY", "GUARD", "POISON", "PUSH", "SCALE", "ROLL", "STACK", "REPEAT", "FUSION"):
        key = "rules.BLUEPRINT_" + name
        checked[name] = shadow.get(key, (0, 0))[0]
        applied[name] = direct.get(key, (0, 0))[1]
        # New random draws are not reusable verified inputs.
        require(checked[name] > 0 and (name == "ROLL" or applied[name] > 0), "Missing blueprint decision " + name)
    return dict(designs=len(designs), modules=sorted(modules), priorities=sorted(priorities),
                peakActiveTowers=active, comparisons=checked, applied=applied)


def product(config):
    return {k: v for k, v in config["sha256"].items() if k.startswith("semion-td-") or "semion_combat." in k}


def suite(games, net, pairs):
    modes = ("java", "shadow", "native", "direct")
    sizes = {games[m]["requiredGameTests"] for m in modes}
    require(len(sizes) == 1 and min(sizes) > 0, "Inconsistent GameTest runs")
    network = read_run(net)
    for stage in network["stages"]:
        require(not any(stage[key] for key in ("mismatchedTicks", "healthMismatches", "damageDelta",
                    "killsDelta", "changedTowers", "groupedDamageDelta")), "Network fixture diverged")
    expected = product(network["config"])
    cases = {}
    old = None
    for root, ref in pairs:
        config = json.loads((root / "setup.json").read_bytes())
        require(product(config) == expected, "Not the measured JAR and native library")
        baseline = product(json.loads((ref / "setup.json").read_bytes()))
        if old is None:
            old = baseline
        require(old == baseline, "Different legacy JARs")
        name = "lineups" if config.get("lineups") else config["match"]
        require(name not in cases, f"Duplicate scenario {name}")
        result = audit(root, ref)
        (root / "legacy-audit.json").write_text(json.dumps(result, indent=2) + "\n")
        cases[name] = dict(frames=result["frames"], individual=result["individualRecords"],
                           sha256=result["traceSha256"], results=result["results"])
        if name == "lineups":
            boards = json.loads((root / "lineups.json").read_bytes())
            effects = json.loads((root / "catalog-report.json").read_bytes())["stats"]["lineupEffects"]
            cases[name]["blueprints"] = blueprint_coverage(
                boards, effects, counters((root / "shadow/server.log").read_text(errors="replace")),
                counters((root / "direct/server.log").read_text(errors="replace")))
    require(set(cases) == {"standard", "invasion", "milestones", "catalog", "lineups"}, "Incomplete replay set")
    roots = [net, *(root for root, _ in pairs)]
    shadow = combined(games, roots, "shadow")
    direct = combined(games, roots, "direct")
    require(not set(shadow["missing"]) - {"rules.IN_RADIUS"}, "Uncompared server operations")
    require(direct["counts"]["rules.POWER_INTERVAL"] and direct["counts"]["lanes.BOSS"], "Missing direct decisions")
    return dict(product=expected, legacy=old, gameTestsPerMode=min(sizes), cases=cases,
                frames=sum(c["frames"] for c in cases.values()),
                individualRecords=sum(c["individual"] for c in cases.values()),
                networkTicks=sum(s["ticks"] for s in network["stages"] if s["mode"] != "java"),
                shadow=shadow, direct=direct)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--games", required=True, type=Path, help="Output of scripts/verify-combat-runs.py")
    parser.add_argument("--net", required=True, type=Path)
    parser.add_argument("--pair", required=True, action="append", nargs=2, type=Path, metavar=("CURRENT", "LEGACY"))
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    result = suite(json.loads(args.games.read_bytes()), args.net, args.pair)
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    print("Frames", result["frames"], "individual", result["individualRecords"], "network", result["networkTicks"])
    for mode in ("shadow", "direct"):
        report = result[mode]
        print(mode, report["total"], report["exercised"], "/", report["operations"])


if __name__ == "__main__":
    main()
