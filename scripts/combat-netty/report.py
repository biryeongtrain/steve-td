"""Check completed loopback battles and compare every measured frame against Java."""
import argparse
import csv
import hashlib
import json
import math
from collections import defaultdict
from pathlib import Path
import re
import statistics
from zipfile import ZipFile


def require(ok, what):
    if not ok:
        raise ValueError(what)


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[math.ceil(len(ordered) * fraction) - 1]


def delta(rows, field):
    require(all(0 <= a[field] <= b[field] for a, b in zip(rows, rows[1:])), f"Counter reset in {field}")
    return rows[-1][field] - rows[0][field]


def engine_summary(text, mode):
    require("NETQA_FAILURE" not in text and "Combat divergence" not in text and "Failed to mark a promise" not in text,
            f"Runtime or write failure in {mode}")
    require("Starting Minecraft server on 127.0.0.1:" in text, "Expected loopback server")
    reports = [line for line in text.splitlines() if "Combat results batches=" in line]
    if mode == "java":
        require(not reports and "Combat mode=" not in text, "Java control loaded an engine")
        return {}
    require(len(reports) == 1 and "failure=null " in reports[0], "Missing clean engine shutdown")
    rules, rest = reports[0].split(" lane ")
    lanes, targets = rest.split(" targets ")
    totals = {}
    for group, section in (("rules", rules), ("lanes", lanes), ("targets", targets)):
        pairs = [(int(c), int(u)) for c, u in re.findall(r"\b[A-Z_0-9]+=(\d+)/(\d+)", section)]
        require(pairs, f"No {group} evidence")
        checked = sum(a for a, _ in pairs)
        used = sum(b for _, b in pairs)
        if mode == "shadow":
            require(checked > 0 and used == 0, f"Shadow modified {group}")
        else:
            require(used > 0, f"Missing native {group}")
            if group != "rules":
                require((checked == 0) == (mode == "direct"), f"Invalid comparison mode for {group}")
        if group == "rules":
            require(f"compared={checked} applied={used} " in rules, "Scalar totals mismatch")
        totals[group] = dict(checked=checked, used=used)
    return totals


def network(data, clients):
    count = data["observers"]
    duration = data["end"] - data["start"]
    expected = {f"NetQA{i}" for i in range(1, count + 1)}
    channels = defaultdict(list)
    loops = defaultdict(list)
    for sample in data["wire"]:
        require(data["start"] <= sample["nanos"] <= data["end"], "Out-of-window network sample")
        require(sample["delayNs"] >= 0 and sample["tasks"] >= 0 and sample["cpuNs"] >= 0,
                "Missing event-loop counters")
        channels[sample["peer"]].append(sample)
        loops[sample["thread"]].append(sample)

    observed = defaultdict(list)
    for row in clients:
        if data["startMs"] <= int(row["ms"]) <= data["endMs"]:
            require(row["connected"] == row["in_game"] == "true", "Client was not connected throughout")
            observed[row["player"]].append(int(row["packets"]))
    require(set(observed) == set(channels) == expected, "Wrong set of receivers")
    traffic = []
    for name in sorted(expected):
        rows = sorted(channels[name], key=lambda row: row["nanos"])
        span = rows[-1]["nanos"] - rows[0]["nanos"]
        require(span >= duration * .9 and len(rows) >= duration / 100_000_000, f"Samples incomplete for {name}")
        require(len({s["thread"] for s in rows}) == 1, "Channel switched event loops")
        require(rows[-1]["failedWrites"] == 0, "A write promise failed")
        packets = observed[name]
        require(len(packets) >= 3 and packets[-1] - packets[0] > 100, f"No client playback for {name}")
        tx = delta(rows, "tx")
        require(tx > 0 and delta(rows, "rx") > 0 and delta(rows, "writes") > 0, f"Missing traffic for {name}")
        traffic.append(dict(name=name, samples=len(rows), spanMs=span / 1e6, txBytes=tx,
                            txMiBps=tx / (1024 * 1024) / (span / 1e9), rxBytes=delta(rows, "rx"),
                            writes=delta(rows, "writes"), flushes=delta(rows, "flushes"),
                            packetsReceived=packets[-1] - packets[0], blocks=delta(rows, "blocked"),
                            blockedMs=delta(rows, "blockedNs") / 1e6))
    # Thread CPU is cumulative. A shared thread is counted once even if it handles multiple channels.
    cores = 0.
    for rows in loops.values():
        rows.sort(key=lambda row: row["nanos"])
        cores += delta(rows, "cpuNs") / delta(rows, "nanos")
    wire = data["wire"]
    delays = [s["delayNs"] / 1e6 for s in wire]
    return dict(peers=traffic, eventLoops=len(loops), eventLoopCores=cores,
                txMiBps=sum(t["txMiBps"] for t in traffic),
                delayP95Ms=percentile(delays, .95), delayP99Ms=percentile(delays, .99),
                delayMaxMs=max(delays), tasksMax=max(s["tasks"] for s in wire),
                pendingMaxBytes=max(max(s["peakBytes"], s["pending"]) for s in wire),
                blockedTransitions=sum(t["blocks"] for t in traffic),
                blockedChannelMs=sum(t["blockedMs"] for t in traffic))


def stage(data, mode, count, ticks, clients):
    require(data["mode"] == ("native" if mode == "direct" else mode)
            and data["rechecked"] == (mode != "direct"), "Wrong engine or verification mode")
    require(data["observers"] == count and (data["round"], data["lanes"], data["towers"]) == (25, 8, 48),
            "Unexpected scenario")
    require(data["spawned"] > 0 and data["damage"] > 0 and data["peakAlive"] > 0, "Empty battle")
    require((data["calls"] > 0 and data["nativeNs"] > 0) if mode != "java" else
            (data["calls"] == data["nativeNs"] == 0), "Wrong native usage")
    rows = data["ticks"]
    require([s["tick"] for s in rows] == list(range(1, ticks + 1)), "Missing tick")
    require(all(s["wallNs"] >= s["laneNs"] > 0 and re.fullmatch("[0-9a-f]{64}", s["state"]) for s in rows),
            "Invalid tick sample or digest")
    require(max(s["minTracked"] for s in rows) >= 48, "Viewers were not tracking the battle")
    require(data["end"] > data["start"] and data["endMs"] > data["startMs"], "Invalid duration")
    times = [s["wallNs"] / 1e6 for s in rows]
    return dict(mode=mode, observers=count, ticks=ticks, spawned=data["spawned"], kills=data["kills"],
                damage=data["damage"], peakAlive=data["peakAlive"], minViewerPeak=max(s["minTracked"] for s in rows),
                setupMs=data["setupNs"] / 1e6, processCpuMs=data["cpuNs"] / 1e6, calls=data["calls"],
                ffiMs=data["nativeNs"] / 1e6, frameMeanMs=statistics.mean(times), frameP95Ms=percentile(times, .95),
                frameP99Ms=percentile(times, .99), overBudget=sum(t > 50 for t in times),
                laneMeanMs=statistics.mean(s["laneNs"] for s in rows) / 1e6,
                phaseSeconds=(data["end"] - data["start"]) / 1e9, **network(data, clients))

def compare(reference, current):
    require(reference["spawned"] == current["spawned"], "Spawn count mismatch")
    baseline, actual = reference["ticks"], current["ticks"]
    require(len(baseline) == len(actual), "Different replay lengths")
    diff = [a["tick"] for a, b in zip(baseline, actual) if a["state"] != b["state"]]
    health = [a["tick"] for a, b in zip(baseline, actual) if a["healthHash"] != b["healthHash"]]
    motion = []
    if any("motionHash" in row for rows in (baseline, actual) for row in rows):
        require(all(re.fullmatch("[0-9a-f]{64}", row.get("motionHash", "")) for rows in (baseline, actual) for row in rows),
                "Incomplete monster motion evidence")
        motion = [a["tick"] for a, b in zip(baseline, actual) if a["motionHash"] != b["motionHash"]]
    expected, observed = reference["towerResults"], current["towerResults"]
    require(len(expected) == len(observed) == 48, "Missing tower snapshots")
    changed = [i for i, pair in enumerate(zip(expected, observed)) if pair[0] != pair[1]]
    return dict(mismatchedTicks=len(diff), firstDifference=diff[0] if diff else None,
                motionMismatches=len(motion), firstMotionDifference=motion[0] if motion else None,
                changedTowers=len(changed), firstTower=changed[0] if changed else None,
                groupedDamageDelta=current["groupedDamage"] - reference["groupedDamage"],
                healthMismatches=len(health), firstHealthDifference=health[0] if health else None,
                damageDelta=current["damage"] - reference["damage"], killsDelta=current["kills"] - reference["kills"])


def verify_engines(root, config, *, allow_legacy=False, paired_baseline=False):
    legacy = allow_legacy and config.get("legacy")
    modes = ["java"] if legacy else ["java", "shadow", "native", "direct"]
    if paired_baseline:
        require(not legacy and config.get("seeded") and config.get("fromConfig"), "Expected a seeded config baseline")
        modes = ["java", "direct"]
    require(sorted(config["modes"]) == sorted(modes), f"Required modes: {modes}")
    files = config["sha256"]
    require({"netqa.jar", "server.jar", "fabric.jar"}.issubset(files)
            and len([n for n in files if n.startswith("semion-td-") and n.endswith(".jar")]) == 1,
            "Missing fixture or product identity")
    native = [name for name in config["sha256"] if "semion_combat." in name]
    if legacy:
        require(not native, "Native library in legacy control")
        product = next(n for n in files if n.startswith("semion-td-") and n.endswith(".jar"))
        with ZipFile(root / "java" / "mods" / product) as archive:
            require("kim/biryeong/semiontd/combat/CombatRuntime.class" not in archive.namelist(),
                    "Legacy product already has a combat engine")
    else:
        require(len(native) == 1, "Missing native library identity")
        library = root / native[0]
        require(hashlib.sha256(library.read_bytes()).hexdigest() == config["sha256"][native[0]],
                "Changed native library")
    evidence = {}
    for mode in modes:
        folder = root / mode
        require((folder / "complete").exists(), f"Unfinished process for {mode}")
        for name, digest in config["sha256"].items():
            if "semion_combat." in name:
                continue
            path = folder / name if name in ("server.jar", "fabric.jar") else folder / "mods" / name
            require(hashlib.sha256(path.read_bytes()).hexdigest() == digest, f"Changed runtime {name}")
        for name, digest in config.get("balance", {}).items():
            initial = root / "balance" / name
            installed = folder / "config" / "semion-td" / name
            require(hashlib.sha256(initial.read_bytes()).hexdigest() == digest
                    and json.loads(initial.read_text()) == json.loads(installed.read_text()), f"Changed input {name}")
        text = (folder / "server.log").read_text(errors="replace")
        if config.get("fromConfig"):
            settings = json.loads((folder / "config/semion-td/combat_engine.json").read_text())
            require(settings == {"mode": "native" if mode == "direct" else mode}, "Incorrect mode in combat_engine.json")
        if mode != "java":
            path = folder / "combat" / library.name if config.get("fromConfig") else library
            require(hashlib.sha256(path.read_bytes()).hexdigest() == config["sha256"][library.name],
                    "Wrong combat library contents")
            require(" library=" + str(path.resolve()) in text, "Loaded a different library")
        if config["seeded"] and "match" not in config:
            require(re.search(r"SemionTowerEntity\[.*?/5[0-9]{6},", text), "Seeded entity IDs missing")
        evidence[mode] = engine_summary(text, mode)
    return evidence


def read_run(root, *, paired_baseline=False):
    config = json.loads((root / "setup.json").read_text())
    counts = config["counts"]
    ticks = config["ticks"]
    require(counts == [1, 4, 8] and ticks >= 240, "Need 1, 4 and 8 viewers for at least 240 ticks")
    evidence = verify_engines(root, config, paired_baseline=paired_baseline)
    stages = []
    reference = {}
    for mode in evidence:
        folder = root / mode
        with (folder / "peers.csv").open() as stream:
            clients = list(csv.DictReader(stream))
        for count in counts:
            data = json.loads((folder / f"netqa-{count}.json").read_text())
            row = stage(data, mode, count, ticks, clients)
            require(all(re.fullmatch("[0-9a-f]{64}", tick["healthHash"]) for tick in data["ticks"]),
                    "Missing health snapshots")
            required = {"towerTypeId", "sampleCount", "startCount", "survivalTicks", "deathCount",
                        "physicalDamageDealt", "magicDamageDealt", "damageTaken", "healingDone", "killCount"}
            require(all(required <= set(t) for t in data["towerResults"]), "Incomplete individual tower record")
            if mode == "java":
                reference[count] = data
            row.update(compare(reference[count], data))
            stages.append(row)
    return dict(config=config, engines=evidence, stages=stages)


def movement_evidence(log):
    require("Combat divergence" not in log and "failure=null" in log, "Unreliable native movement run")
    columns = {}
    for op in ("MONSTER_AI", "MONSTER_TRAVEL"):
        entries = re.findall(rf"\b{op}=(\d+)/(\d+)", log)
        require(len(entries) == 1 and int(entries[0][1]) > 0, f"No applied {op}")
        columns[op] = int(entries[0][1])
    for key in ("aiBatches", "planned", "refreshed", "walks", "chases", "swings", "plannedStrikes"):
        entries = re.findall(rf"\b{key}=(\d+)", log)
        require(len(entries) == 1, f"Missing or repeated {key}")
        columns[key] = int(entries[0])
    require(columns["planned"] + columns["refreshed"] == columns["MONSTER_AI"]
            and 0 < columns["aiBatches"] < columns["planned"]
            and 0 < columns["plannedStrikes"] <= columns["swings"]
            and columns["walks"] and columns["chases"], "Missing batched movement or attack decisions")
    return columns


def compare_builds(previous, current, result):
    base = read_run(previous, paired_baseline=True)
    a, b = base["config"], result["config"]
    for key in ("counts", "ticks", "seeded", "fromConfig", "balance", "profile"):
        require(a.get(key) == b.get(key), f"Different benchmark input: {key}")

    def fixture(root, config):
        inputs = {name: digest for name, digest in config["sha256"].items()
                  if not name.startswith("semion-td-") and "semion_combat." not in name}
        # The jar command embeds timestamps. Compare uncompressed class files and resources.
        with ZipFile(root / "java/mods/netqa.jar") as qa:
            inputs["netqa.jar"] = {n: hashlib.sha256(qa.read(n)).hexdigest() for n in qa.namelist()}
        return inputs

    require(fixture(previous, a) == fixture(current, b), "Changed test fixture or server dependencies")
    for n in a["counts"]:
        reference = json.loads((previous / "java" / f"netqa-{n}.json").read_text())
        require(all("motionHash" in row for row in reference["ticks"]), "Baseline needs movement traces")
        for root, modes in ((previous, a["modes"]), (current, b["modes"])):
            for mode in modes:
                data = json.loads((root / mode / f"netqa-{n}.json").read_text())
                diff = compare(reference, data)
                require(not any(diff.values()), f"Cross-build drift in {root}/{mode} with {n} observers: {diff}")
                require(data["peakAlive"] == reference["peakAlive"], "Different simultaneous mob count")
    result["motion"] = movement_evidence((current / "direct/server.log").read_text(errors="replace"))
    result["baseline"] = base


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--baseline", type=Path, help="Compare to an earlier seeded --from-config --modes java direct run")
    args = parser.parse_args()
    result = read_run(args.root)
    if args.baseline:
        compare_builds(args.baseline, args.root, result)
    rows = result["stages"]
    out = args.root / "report.json"
    out.write_text(json.dumps(result, indent=2) + "\n")
    with (args.root / "load.csv").open("w", newline="") as stream:
        writer = csv.DictWriter(stream, [k for k in rows[0] if k != "peers"], extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
    print("mode peers p95-ms netty-cores tx-MiB/s p99-delay-ms peak-bytes blocked-ms drift-ticks first-diff towers grouped-delta")
    for r in rows:
        print(r["mode"], r["observers"], *(round(r[k], 4) for k in
              ("frameP95Ms", "eventLoopCores", "txMiBps", "delayP99Ms", "pendingMaxBytes", "blockedChannelMs")),
              r["mismatchedTicks"], r["firstDifference"], r["changedTowers"], r["groupedDamageDelta"])
    if any(r["mismatchedTicks"] or r["healthMismatches"] or r["motionMismatches"] or r["damageDelta"] or r["killsDelta"]
           or r["changedTowers"] or r["groupedDamageDelta"] for r in rows):
        raise SystemExit("Independent server runs differ. This run does not establish match parity.")


if __name__ == "__main__":
    main()
