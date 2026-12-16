"""Check full matches from four isolated servers, including the entire per-tick state and settlement."""
import argparse
from collections import Counter
from contextlib import ExitStack
import csv
import gzip
import hashlib
import itertools
import json
import re
from pathlib import Path

from report import require, verify_engines

MODES = ("java", "shadow", "native", "direct")
TEAMS = ("RED", "BLUE")
ROSTERS = {
    "RED": ("animal_towers", "opening_salvo", "fortitude"),
    "BLUE": ("villager_towers", "clean_lane_bonus", "ruthless"),
}


def first_difference(left, right, path=""):
    if type(left) is not type(right):
        return f"{path}: {type(left).__name__} vs {type(right).__name__}"
    if isinstance(left, dict):
        if left.keys() != right.keys():
            return f"{path}: missing or extra keys {left.keys() ^ right.keys()}"
        for key in left:
            diff = first_difference(left[key], right[key], f"{path}.{key}")
            if diff:
                return diff
    elif isinstance(left, list):
        if len(left) != len(right):
            return f"{path}: length {len(left)} vs {len(right)}"
        for i, (a, b) in enumerate(zip(left, right)):
            diff = first_difference(a, b, f"{path}[{i}]")
            if diff:
                return diff
    elif left != right:
        return f"{path}: {left!r} vs {right!r}"
    return None


def compare_bytewise(rows, label):
    control = rows["java"]
    for mode, row in rows.items():
        require(row is not None, f"Truncated {mode} {label}")
        if control != row:
            diff = first_difference(json.loads(control), json.loads(row))
            raise ValueError(f"{mode} {label} differs from Java {diff or 'in serialized bytes'}")
    return control


def validate_result(result, scenario):
    last = result["round"]
    invasion = scenario == "invasion"
    require(scenario in ("standard", "milestones", "invasion") and result["scenario"] == scenario, "Unexpected scenario")
    require(result["mode"] == "NORMAL" and result["seed"] == 263, "Wrong game mode or seed")
    require(last >= (26 if scenario == "milestones" else 15), "Missing late game")
    require(len(result["winners"]) == 1 and result["winners"][0] in TEAMS, "No sole winner")
    winner = result["winners"][0]
    require(sorted(t["teamId"] for t in result["teams"]) == sorted(TEAMS), "Wrong team results")
    require(sorted(p["teamId"] for p in result["participants"]) == sorted(TEAMS), "Wrong participant results")
    for team in result["teams"]:
        won = team["teamId"] == winner
        require(team["placement"] == (1 if won else 2) and team["resultGroup"] == ("WIN_GROUP" if won else "LOSS_GROUP"),
                "Inconsistent rankings")
        require(team["eliminatedRound"] == (-1 if won else last)
                and team["eliminatedTick"] == (-1 if won else result["ticks"]), "Inconsistent elimination")
        if not won:
            require(team["bossDamageTaken"] > 0, "Defeat without boss damage")

    milestones = [r for r in (5, 15, 25) if r <= last]
    gas = [a for a in result["actions"] if a["command"] == "gas"]
    attempts = {"RED": 2} if invasion else {"RED": 2, "BLUE": 2}
    require(Counter(a["team"] for a in gas) == attempts
            and any(a["response"] == "true" for a in gas), "Missing production upgrade")
    for player in result["participants"]:
        side = player["teamId"]
        require(player["winner"] == (side == winner), "Inconsistent winner")
        job, primary, secondary = ROSTERS[side]
        if invasion:
            job = "undead_towers" if side == "RED" else "demon_lord_towers"
        traits = player["traitLoadout"]
        require(player["jobId"] == "semion-td:" + job
                and traits["primaryTraitId"] == "semion-td:" + primary
                and traits["secondaryTraitId"] == "semion-td:" + secondary, "Wrong builder or traits")
        actions = [a for a in result["actions"] if a["team"] == side and a["response"] == "SUCCESS"]
        if invasion and side == "BLUE":
            validate_lord_actions(result)
        else:
            require({a["command"].split()[0] for a in actions} == {"place", "upgrade", "summon"},
                    "Missing player actions")
        stats = player["stats"]
        require(stats["summonedMonsters"] > 0 and stats["monsterKills"] > 0, "Missing combat")
        rounds = player["roundMetrics"]
        require([r["round"] for r in rounds] == list(range(1, last + 1)) == player["attemptedRounds"],
                "Incomplete round results")
        require(all(r["waveDurationTicks"] > 0 and r["towerMetrics"] for r in rounds)
                and sum(r["monsterKills"] for r in rounds) == stats["monsterKills"], "Missing tower or kill metrics")
        selections = player["augmentSelections"]
        require([s["milestoneRound"] for s in selections] == milestones, "Missing augment selection")
        offers = player["augmentOfferEvents"]
        events = player["augmentTelemetry"]["guiEvents"]
        if invasion:
            require([e["eventType"] for e in events] == ["SHOWN", "AUTO_SELECTED"] * len(milestones)
                    and [e["milestoneRound"] for e in events[::2]] == milestones, "Missing dialog events")
            events = events[1::2]
        require(len(offers) == len(events) == len(milestones), "Missing augment offer or event")
        for offer, selection, event in zip(offers, selections, events):
            require(offer["milestoneRound"] == selection["milestoneRound"] == event["milestoneRound"]
                    and event["eventType"] == "AUTO_SELECTED" and event["result"] == "SUCCESS"
                    and selection["outcome"] == "SELECTED" and event["augmentId"] == selection["augmentId"]
                    and selection["augmentId"] in offer["after"], "Invalid automatic choice")


def validate_lord_actions(result):
    purchases = Counter()
    casts = Counter()
    for action in result["actions"]:
        if action["team"] != "BLUE":
            continue
        command = action["command"].split()
        if command[0] == "cast":
            require(action["response"] == "true", "Rejected cast")
            casts[command[1]] += 1
        elif action["response"] == "SUCCESS":
            purchases[command[0]] += 1
    require(purchases["build"] == 1 and purchases["reinforce"] == 4 and purchases["buy"] == 4
            and purchases["rank"] > 0, "Incomplete demon lord purchases")
    require(set(casts) == {"SOUL_DRAIN", "WAVE_OF_MALICE", "DEMON_BARRIER", "ROAR_OF_DREAD"},
            "Missing skill casts")
    return casts


def connected_peers(folder):
    with (folder / "peers.csv").open() as stream:
        peers = list(csv.DictReader(stream))
    require("NETQA_CONNECTED 2" in (folder / "client.log").read_text(errors="replace"), "Peers not ready")
    for name in ("NetQA1", "NetQA2"):
        active = [r for r in peers if r["player"] == name and r["in_game"] == "true"]
        require(len(active) >= 2 and all(r["connected"] == "true" for r in active)
                and int(active[-1]["packets"]) > int(active[0]["packets"]), "No gameplay packets for " + name)


def trace_summary(streams, result):
    players = {p["teamId"]: p for p in result["participants"]}
    teams = {t["teamId"]: t for t in result["teams"]}
    transitions = []
    counters = Counter()
    checksum = hashlib.sha256()
    wave_start = None
    invasion = result.get("scenario") == "invasion"
    lord_metrics = Counter()
    sent = {}
    previous = None
    frames = 0
    for index, rows in enumerate(itertools.zip_longest(*streams.values())):
        line = compare_bytewise(dict(zip(streams, rows)), f"tick {index}")
        checksum.update(line)
        tick, number, phase, elapsed, red, blue = json.loads(line)
        require(tick == index, f"Missing frame {index}")
        changed = (number, phase) != previous
        if changed:
            transitions.append((number, phase))
            previous = number, phase
            if phase != "ENDED":
                require(elapsed == 0, f"Invalid initial phase clock at {tick}")
            if phase == "LANE_WAVE":
                wave_start = tick
            if phase in ("ROUND_PAYOUT", "ENDED"):
                require(wave_start is not None and all(p["roundMetrics"][number - 1]["waveDurationTicks"] == tick - wave_start
                                                        for p in players.values()), f"Wrong wave duration in round {number}")
                wave_start = None
        frames += 1
        if invasion:
            lord = blue.get("lord")
            require(lord or phase == "ENDED", f"Missing player combat state at tick {tick}")
            if lord:
                for field in ("level", "incomeLevel", "shield", "magic"):
                    lord_metrics[field] = max(lord_metrics[field], lord[field])
                lord_metrics["cooldown"] += any(s[3] > 0 for s in lord["slots"])
                lord_metrics["damage"] += lord["fighting"] and lord["hp"] < lord["maxHp"]
                lord_metrics["knockedOut"] += lord["hp"] == 0
                for m in red["monsters"]:
                    if m[0] == "goblin_scout" and number not in sent:
                        sent[number] = [lord["incomeLevel"], m[2], m[6]]
            require(red["archerDraws"] >= lord_metrics["archerDraws"], "Archer seed sequence reset")
            lord_metrics["archerDraws"] = red["archerDraws"]
        for name, side in zip(TEAMS, (red, blue)):
            require(side["team"] == name, "Lane order changed")
            player = players[name]
            if not side["eliminated"]:
                require(side["boss"][:2] == [7_000_001 + TEAMS.index(name), tick], f"Boss AI lost ticks at {tick}")
            if changed and phase == "LANE_WAVE":
                choices = [[s["milestoneRound"], s["rarity"], s["outcome"], s["augmentId"]]
                           for s in player["augmentSelections"] if s["milestoneRound"] <= number]
                require([a[:4] for a in side["augments"]] == choices, f"Missing live choice in round {number}")
            if phase == "ENDED":
                require(side["kills"] == player["stats"]["monsterKills"] and side["eliminated"] != player["winner"],
                        "Final frame disagrees with match results")
                require((side["bossHp"] > 0) == player["winner"] and side["bossHp"] + teams[name]["bossDamageTaken"] == 1000,
                        "Final boss health disagrees with outcome")
            if any(m[4] for m in side["monsters"]):
                counters["enemyFinalDefenseTicks"] += 1
            if any(tower[5] for tower in side["towers"]):
                counters["towerFinalDefenseTicks"] += 1
            if any(tower[7] >= 6_000_000 for tower in side["towers"]):
                counters["targetTicks"] += 1
            if side["broken"]:
                counters["brokenTicks"] += 1
    require(frames == result["ticks"] + 1, "Truncated match")
    expected = [(r, phase) for r in range(1, result["round"] + 1)
                for phase in ("PREPARE_AND_SUMMON", "LANE_WAVE", "ROUND_PAYOUT")]
    expected[-1] = (result["round"], "ENDED")
    require(transitions == expected, "Invalid phase sequence")
    # A demon lord can be knocked out while the income tower survives. Its lane need not lose every tower.
    required = {"targetTicks", "towerFinalDefenseTicks", "enemyFinalDefenseTicks"}
    if not invasion:
        required.add("brokenTicks")
    require(required.issubset(counters), f"Missing final defense or targeting evidence {counters}")
    summary = dict(frames=frames, sha256=checksum.hexdigest(), phases=len(transitions), teamTicks=counters)
    if invasion:
        require(lord_metrics["level"] > 1 and lord_metrics["incomeLevel"] == 5
                and all(lord_metrics[field] > 0 for field in ("archerDraws", "shield", "magic", "cooldown", "damage", "knockedOut")),
                f"Missing active skill or archer evidence {lord_metrics}")
        require(set(sent) == set(range(2, result["round"] + 1))
                and all(level == min(r - 1, 5) and hp > 0 and attack > 0 for r, (level, hp, attack) in sent.items()),
                "Missing dispatched enemy or wrong tower level")
        summary.update(lord=lord_metrics, dispatch=sent, casts=validate_lord_actions(result))
    return summary


def boss_evidence(text, mode):
    reports = [line for line in text.splitlines() if "Combat results batches=" in line]
    require(len(reports) == 1, "Expected one engine report")
    summary = {}
    for name in ("BOSS", "BOSS_DAMAGE"):
        count = re.findall(rf"\b{name}=(\d+)/(\d+)\b", reports[0])
        require(len(count) == 1, f"Missing or ambiguous {name} evidence")
        checked, used = map(int, count[0])
        if mode == "shadow":
            require(checked > 0 and used == 0, f"No shadow check for {name}")
        else:
            require(used > 0, f"No Rust decisions used for {name}")
            if name == "BOSS":
                require((checked == 0) == (mode == "direct"), "Unexpected boss verification mode")
        summary[name] = dict(checked=checked, used=used)
    return summary


def delayed_settlement(folders, victory):
    for mode, folder in folders.items():
        require((folder / "delay.txt").read_text() == "101", f"Missing result delay in {mode}")
    records = {mode: (folder / "settlement.json").read_bytes() for mode, folder in folders.items()}
    data = compare_bytewise(records, "delayed settlement")
    saved = json.loads(data)
    for field in ("scenario", "mode", "seed", "augmentSeed", "round", "ticks", "winners", "actions"):
        require(saved[field] == victory[field], f"Match identity changed during delay: {field}")
    validate_result(saved, victory["scenario"])
    return dict(delayTicks=101, sha256=hashlib.sha256(data).hexdigest(), teams=saved["teams"],
                changedSinceVictory=saved != victory)


def verify_reference(root, reference, config):
    require(root.resolve() != reference.resolve(), "Reference must be a separate run")
    baseline = json.loads((reference / "setup.json").read_text())
    for field in ("match", "seeded", "settlement", "ticks", "lineups"):
        require(config.get(field) == baseline.get(field), f"Incompatible reference {field}")

    def shared_runtime(state):
        return {name: digest for name, digest in state["sha256"].items()
                if not name.startswith("semion-td-") and "semion_combat." not in name and name != "netqa.jar"}

    require(shared_runtime(config) == shared_runtime(baseline), "Changed server or dependencies")
    verify_engines(reference, baseline, allow_legacy=True)
    for key in ("tower", "augment", "trait"):
        file = Path("config/semion-td") / (key + "_balance.json")
        expected = json.loads((reference / "java" / file).read_text())
        for mode in MODES:
            require(json.loads((root / mode / file).read_text()) == expected, f"Different {key} balance in {mode}")
    return reference / "java"


def read_matches(root, reference=None, expect_boss=False):
    config = json.loads((root / "setup.json").read_text())
    require(config["seeded"] and config.get("settlement"), "Need controlled seeds and delayed settlement")
    engines = verify_engines(root, config)
    if expect_boss:
        for mode in MODES[1:]:
            log = (root / mode / "server.log").read_text(errors="replace")
            engines[mode]["boss"] = boss_evidence(log, mode)
    folders = {mode: root / mode for mode in MODES}
    if reference is not None:
        folders["reference"] = verify_reference(root, reference, config)
    if config["match"] == "invasion":
        for folder in folders.values():
            connected_peers(folder)
    result_files = {mode: (folder / "match.json").read_bytes() for mode, folder in folders.items()}
    with ExitStack() as stack:
        streams = {mode: stack.enter_context(gzip.open(folder / "match.jsonl.gz")) for mode, folder in folders.items()}
        result = json.loads(result_files["java"])
        validate_result(result, config["match"])
        trace = trace_summary(streams, result)
    final = compare_bytewise(result_files, "victory")
    settlement = delayed_settlement(folders, result)
    return dict(config=config, engines=engines, scenario=config["match"], trace=trace, settlement=settlement,
                reference=str(reference) if reference is not None else None,
                ticks=result["ticks"], round=result["round"], winners=result["winners"], teams=result["teams"],
                actions=len(result["actions"]), resultSha256=hashlib.sha256(final).hexdigest(),
                players=[dict(team=p["teamId"], job=p["jobId"], kills=p["stats"]["monsterKills"],
                              augments=[s["augmentId"] for s in p["augmentSelections"]]) for p in result["participants"]])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--reference", type=Path, help="Also compare with an earlier build's Java control")
    parser.add_argument("--expect-boss", action="store_true", help="Require boss actions and damage in each Rust mode")
    args = parser.parse_args()
    result = read_matches(args.root, args.reference, args.expect_boss)
    (args.root / "match-report.json").write_text(json.dumps(result, indent=2) + "\n")
    print(result["scenario"], result["round"], result["ticks"], result["winners"], result["trace"])


if __name__ == "__main__":
    main()
