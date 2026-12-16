"""Audit a pre-engine Java build without relaxing the four-mode or per-tick comparisons.

Older JARs iterated an identity set for tower statistics. Report raw differences separately,
and reproduce both sums from individual snapshots in each JVM's observed iteration order.
"""
import argparse
from collections import Counter, defaultdict
import copy
import gzip
import hashlib
import json
import math
from pathlib import Path

from catalog_report import read_catalog
from match_report import MODES, compare_bytewise, connected_peers, first_difference, read_matches, verify_reference
from report import require

FIELDS = ("physicalDamageDealt", "magicDamageDealt", "damageTaken", "healingDone",
          "waveStartMaxHealth", "enemyHpDamage", "augmentSpecialDamageDealt")


def canonical(value):
    return json.dumps(value, sort_keys=True, allow_nan=False, separators=(",", ":"))


def group(result):
    if "results" in result:
        return {str(i): row["metrics"] for i, row in enumerate(result["results"])}
    return {f'{player["teamId"]}/{r["round"]}': r["towerMetrics"]
            for player in result["participants"] for r in player["roundMetrics"]}


def check_operands(result, operands):
    groups = group(result)
    require(groups.keys() == operands.keys(), "Missing round or case in individual metrics")
    for key, totals in groups.items():
        parts = defaultdict(list)
        for row in operands[key]:
            parts[row["towerTypeId"]].append(row)
        require(len(parts) == len(totals) and {row["towerTypeId"] for row in totals} == parts.keys(),
                f"Invalid type coverage {key}")
        for total in totals:
            kind = total["towerTypeId"]
            rows = parts[kind]
            require(sum(r["sampleCount"] for r in rows) == total["sampleCount"], f"Missing samples {key}/{kind}")
            for field in FIELDS:
                # Preserve the exact left-to-right order. Python sum() may compensate float rounding.
                values = [r[field] for r in rows if r.get(field) is not None]
                actual = values[0] if values else None
                for value in values[1:]:
                    actual += value
                require(canonical(actual) == canonical(total.get(field)),
                        f"Unexplained aggregate {key}/{kind}/{field}: {actual} vs {total.get(field)}")
    return groups


def audit_result(current, legacy, current_rows, old_rows):
    candidate = copy.deepcopy(legacy)
    now = check_operands(current, current_rows)
    then = check_operands(candidate, old_rows)
    require(now.keys() == then.keys(), "Different round or case coverage")
    changes = []
    for key, metrics in now.items():
        # Require identical individual rows, including duplicates, before investigating sums.
        require(Counter(map(canonical, current_rows[key])) == Counter(map(canonical, old_rows[key])),
                f"Individual metrics differ at {key}")
        for new, old in zip(metrics, then[key], strict=True):
            kind = new["towerTypeId"]
            require(kind == old["towerTypeId"], f"Changed tower order at {key}")
            for field in FIELDS:
                if new.get(field) == old.get(field):
                    continue
                delta = abs(new[field] - old[field])
                changes.append(dict(group=key, tower=kind, field=field, current=new[field], legacy=old[field],
                                    absoluteDelta=delta, ulps=delta / math.ulp(new[field])))
                old[field] = new[field]
    require(canonical(candidate) == canonical(current), f"Other result difference: {first_difference(current, candidate)}")
    return changes


def audit(root, reference):
    config = json.loads((root / "setup.json").read_bytes())
    baseline = json.loads((reference / "setup.json").read_bytes())
    require(config.get("individual") and baseline.get("individual") and baseline.get("legacy"),
            "Need new and pre-engine artifacts with individual metrics")
    catalog = config["match"] == "catalog"
    report = read_catalog(root) if catalog else read_matches(root, expect_boss=True)
    kind = "catalog" if catalog else "match"
    (root / f"{kind}-report.json").write_text(json.dumps(report, indent=2) + "\n")
    old = verify_reference(root, reference, config)
    if catalog:
        compare_bytewise({"java": (root / "java/cases.json").read_bytes(), "legacy": (old / "cases.json").read_bytes()},
                         "catalog")
    else:
        require((old / "delay.txt").read_text() == "101", "Missing result delay")
        if config["match"] == "invasion":
            connected_peers(old)
    with gzip.open(old / (kind + ".jsonl.gz")) as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    require(digest == report["trace"]["sha256"], "Legacy trace differs. Run the strict report with --reference for the first tick")
    current = compare_bytewise({mode: (root / mode / "individual.json").read_bytes() for mode in MODES}, "individual")
    current_rows = json.loads(current)
    old_rows = json.loads((old / "individual.json").read_bytes())
    summary = dict(scenario=config["match"], frames=report["trace"]["frames"], traceSha256=digest,
                   individualRecords=sum(map(len, current_rows.values())), reference=str(reference),
                   referenceSha256=baseline["sha256"], results={})
    for name in (["match"] if catalog else ["match", "settlement"]):
        a = (root / "java" / (name + ".json")).read_bytes()
        b = (old / (name + ".json")).read_bytes()
        changes = audit_result(json.loads(a), json.loads(b), current_rows, old_rows)
        summary["results"][name] = dict(byteIdentical=a == b, currentSha256=hashlib.sha256(a).hexdigest(),
                                        legacySha256=hashlib.sha256(b).hexdigest(), orderDifferences=changes)
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--reference", type=Path, required=True)
    args = parser.parse_args()
    result = audit(args.root, args.reference)
    (args.root / "legacy-audit.json").write_text(json.dumps(result, indent=2) + "\n")
    print(result["scenario"], "frames", result["frames"], "individual", result["individualRecords"])
    for key, r in result["results"].items():
        print(key, "byte-identical", r["byteIdentical"], "sum order differences", len(r["orderDifferences"]))


if __name__ == "__main__":
    main()
