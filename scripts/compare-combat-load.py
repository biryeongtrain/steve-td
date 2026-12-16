#!/usr/bin/env python3
"""Compare the same 16 isolated Fabric load scenarios. Mob AI is not seeded."""
import argparse
import json
from pathlib import Path
import statistics

STAGES = ("BASE", "HEALER_ONLY", "COUNT_ONLY", "COUNT_AND_HEALER")
KEYS = [(r, stage) for r in (16, 19, 20, 25) for stage in STAGES]
MODES = ("java", "shadow", "native")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def read(path, mode):
    series = {}
    stages = {}
    passed = finished = False
    combat = None
    for line in path.open(encoding="utf-8", errors="replace"):
        if "SEMION_COMBAT_PERF {" in line:
            data = json.loads(line.split("SEMION_COMBAT_PERF ", 1)[1])
            key = data["round"], data["stage"]
            require(data["mode"] == mode and key not in series, f"{path} unexpected or duplicate {key}")
            series[key] = data
        elif "SEASON3_WAVE_COMPARISON_REPORT {" in line:
            data = json.loads(line.split("SEASON3_WAVE_COMPARISON_REPORT ", 1)[1])
            key = data["round"], data["stage"]
            require(key not in stages, f"{path} duplicate report {key}")
            stages[key] = data
        elif "Combat results batches=" in line:
            combat = line.strip().split("Combat results ", 1)[1]
        elif "All 1 required tests passed" in line:
            passed = True
        elif "BUILD SUCCESSFUL" in line:
            finished = True
        require("Combat divergence" not in line, f"{path} divergence")
    require(passed and finished, f"{path} incomplete Gradle or GameTest run")
    require(list(series) == list(stages) == KEYS, f"{path} missing or reordered stage")
    if mode != "java":
        require(combat and "failure=null" in combat, f"{path} missing native validation")

    signature = []
    for key in KEYS:
        stage, sample = stages[key], series[key]
        require(stage["status"] == "INTERNAL_OBSERVATION_ONLY" and stage["endpointTick"] == sample["ticks"]
                and stage["serverTickMilliseconds"]["samples"] == sample["ticks"] - 1
                and len(stage["lanes"]) == 8 and stage["initialRealTowers"] == 48, f"{path} invalid {key}")
        require((sample["ffiCalls"] > 0) == (mode != "java"), f"{path} missing or unexpected calls {key}")
        lanes = []
        for lane in stage["lanes"]:
            require(lane["expectedSpawns"] == lane["observedSpawns"] > 0, f"{path} missing spawns {key}")
            lanes.append((lane["board"], lane["group"], lane["templateId"], lane["expectedSpawns"],
                          tuple(s["augmentId"] for s in lane["selections"])))
        signature.append((key, stage["towerBalanceSha256"], stage["augmentConfigSha256"],
                          stage["waveDefinitionSha256"], lanes))
    def total(field):
        return sum(s[field] for s in series.values())

    ticks = total("ticks")
    percentiles = [s["serverTickMilliseconds"]["p95"] for s in stages.values()]
    return signature, {
        "ticks": ticks, "logicalLanesPerStage": 8, "stages": len(stages),
        "spawns": sum(lane["observedSpawns"] for s in stages.values() for lane in s["lanes"]),
        "meanWallMsPerTick": total("wallNanos") / 1e6 / ticks,
        "medianOfStageServerP95Ms": statistics.median(percentiles),
        "worstStageServerP95Ms": max(percentiles),
        "meanLaneLoopMsPerTick": total("laneTickNanos") / 1e6 / ticks,
        "meanProcessCpuMsPerTick": (total("processCpuNanos") / 1e6 / ticks
                                    if all(s["processCpuNanos"] is not None for s in series.values()) else None),
        "sampledHeapHighMiB": max(s["sampledHeapHighBytes"] for s in series.values()) / 2**20,
        "ffiCalls": total("ffiCalls"), "meanFfiMicrosPerTick": total("ffiNanos") / 1e3 / ticks,
        "combat": combat,
    }


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    for mode in MODES:
        cli.add_argument(mode, type=Path)
    cli.add_argument("--direct", type=Path, help="optional native run without direct-path cross-checks")
    args = cli.parse_args()
    reports = {}
    baseline = None
    inputs = [(mode, getattr(args, mode)) for mode in MODES]
    if args.direct:
        inputs.append(("native-direct", args.direct))
    for mode, path in inputs:
        signature, reports[mode] = read(path, mode)
        if baseline is None:
            baseline = signature
        require(signature == baseline, f"Fixture or balance differs in {mode}")
    print(json.dumps(reports, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
