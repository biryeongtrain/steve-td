import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from match_report import boss_evidence, compare_bytewise, delayed_settlement, trace_summary, validate_lord_actions


def encoded(frame):
    return json.dumps(frame).encode() + b"\n"


def lane(team, tick):
    red = team == "RED"
    dead = not red and tick == 3
    return dict(team=team, eliminated=dead, bossHp=0 if dead else 1000,
                boss=[] if dead else [7_000_001 if red else 7_000_002, tick],
                augments=[], kills=1, broken=not red,
                monsters=[["m", 10, 10, 1, True]], towers=[["t", {}, 1, 1, 0, True, [], 6_000_001]])


class MatchReportTests(unittest.TestCase):
    def setUp(self):
        self.result = dict(round=1, ticks=3, participants=[
            dict(teamId=t, winner=t == "RED", roundMetrics=[dict(waveDurationTicks=2)],
                 stats=dict(monsterKills=1), augmentSelections=[]) for t in ("RED", "BLUE")
        ], teams=[dict(teamId="RED", bossDamageTaken=0), dict(teamId="BLUE", bossDamageTaken=1000)])
        self.frames = [[i, 1, phase, max(0, i - 1), lane("RED", i), lane("BLUE", i)]
                       for i, phase in enumerate(("PREPARE_AND_SUMMON", "LANE_WAVE", "LANE_WAVE", "ENDED"))]

    def trace(self):
        return list(map(encoded, self.frames))

    def test_boss_damage_and_action_must_actually_run(self):
        direct = "Combat results batches=10 BOSS_DAMAGE=1/5 lane BOSS=0/4 targets"
        self.assertEqual(4, boss_evidence(direct, "direct")["BOSS"]["used"])
        with self.assertRaisesRegex(ValueError, "No Rust decisions"):
            boss_evidence(direct.replace("1/5", "1/0"), "direct")
        with self.assertRaisesRegex(ValueError, "verification mode"):
            boss_evidence(direct.replace("0/4", "4/4"), "direct")
        with self.assertRaisesRegex(ValueError, "Missing"):
            boss_evidence(direct.replace("BOSS_DAMAGE", "TEST_BOSS_DAMAGE"), "direct")

    def test_delay_is_required_and_never_masks_a_settlement_difference(self):
        with TemporaryDirectory() as temp:
            folders = {mode: Path(temp) / mode for mode in ("java", "native")}
            for folder in folders.values():
                folder.mkdir()
                (folder / "delay.txt").write_text("101")
                (folder / "settlement.json").write_bytes(encoded(self.result))
            (folders["native"] / "delay.txt").write_text("100")
            with self.assertRaisesRegex(ValueError, "Missing result delay"):
                delayed_settlement(folders, self.result)
            (folders["native"] / "delay.txt").write_text("101")
            self.result["teams"][0]["bossDamageTaken"] = 8.25
            (folders["native"] / "settlement.json").write_bytes(encoded(self.result))
            with self.assertRaisesRegex(ValueError, "delayed settlement.*bossDamageTaken"):
                delayed_settlement(folders, self.result)

    def test_only_successful_purchases_and_all_four_skills_count(self):
        commands = ["build", "rank"] + ["reinforce"] * 4 + ["buy"] * 4
        skills = ["SOUL_DRAIN", "WAVE_OF_MALICE", "DEMON_BARRIER", "ROAR_OF_DREAD"]
        actions = [dict(team="BLUE", command=cmd, response="SUCCESS") for cmd in commands]
        actions.extend(dict(team="BLUE", command="cast " + key, response="true") for key in skills)
        self.assertEqual(4, len(validate_lord_actions(dict(actions=actions))))
        with self.assertRaisesRegex(ValueError, "Missing skill casts"):
            validate_lord_actions(dict(actions=actions[:-1]))
        actions[3]["response"] = "FAILURE"
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            validate_lord_actions(dict(actions=actions))
        actions[-1]["response"] = "false"
        with self.assertRaisesRegex(ValueError, "Rejected cast"):
            validate_lord_actions(dict(actions=actions))

    def test_includes_initial_and_terminal_frames(self):
        summary = trace_summary(dict(java=self.trace(), direct=self.trace()), self.result)
        self.assertEqual(4, summary["frames"])
        self.assertEqual(3, summary["phases"])

    def test_one_target_on_one_tick_is_not_hidden_by_same_final_result(self):
        original = self.trace()
        self.frames[2][4]["towers"][0][7] += 1
        with self.assertRaisesRegex(ValueError, r"direct tick 2.*towers\[0\]\[7\]"):
            trace_summary(dict(java=original, direct=self.trace()), self.result)

    def test_settlement_delta_and_negative_zero_are_visible(self):
        original = encoded(self.result)
        self.result["participants"][1]["stats"]["monsterKills"] = 0
        with self.assertRaisesRegex(ValueError, "settlement.*monsterKills"):
            compare_bytewise(dict(java=original, native=encoded(self.result)), "settlement")
        with self.assertRaisesRegex(ValueError, "serialized bytes"):
            compare_bytewise(dict(java=b"[0.0]", shadow=b"[-0.0]"), "tick")

    def test_clock_drift_and_truncation_even_on_both_sides(self):
        self.frames[1][5]["boss"][1] = 0
        with self.assertRaisesRegex(ValueError, "Boss AI lost ticks"):
            trace_summary(dict(java=self.trace(), direct=self.trace()), self.result)
        self.frames[1][5]["boss"][1] = 1
        with self.assertRaisesRegex(ValueError, "Truncated native"):
            trace_summary(dict(java=self.trace(), native=self.trace()[:-1]), self.result)
        with self.assertRaisesRegex(ValueError, "Truncated match"):
            trace_summary(dict(java=self.trace()[:-1], shadow=self.trace()[:-1]), self.result)

    def test_missing_phase_or_live_selection_is_rejected(self):
        self.frames[0][2] = "WAITING"
        with self.assertRaisesRegex(ValueError, "Invalid phase sequence"):
            trace_summary(dict(java=self.trace()), self.result)
        self.frames[0][2] = "PREPARE_AND_SUMMON"
        self.result["participants"][0]["augmentSelections"] = [
            dict(milestoneRound=1, rarity="GOLD", outcome="SELECTED", augmentId="test")
        ]
        with self.assertRaisesRegex(ValueError, "Missing live choice"):
            trace_summary(dict(java=self.trace()), self.result)


if __name__ == "__main__":
    unittest.main()
