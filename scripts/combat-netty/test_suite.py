import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from suite import blueprint_coverage, combined, counters


class SuiteTests(unittest.TestCase):
    LOG = "Combat results batches=2 failure=null HIT=8/0 lane POWER=1/0 targets NEAREST=3/0"

    def test_target_without_queries_is_omitted_by_the_server(self):
        games = {"shadow": {
            "rules": {"operations": {"HIT": [1, 0]}},
            "lanes": {"operations": {"POWER": [1, 0]}},
            "targets": {"operations": {"NEAREST": [1, 0], "FOX": [1, 0]}}
        }}
        with TemporaryDirectory() as folder:
            path = Path(folder) / "shadow/server.log"
            path.parent.mkdir()
            path.write_text(self.LOG)
            summary = combined(games, [Path(folder)], "shadow")
            self.assertEqual(16, summary["total"])
            self.assertEqual(4, summary["exercised"])
            self.assertEqual(1, summary["counts"]["targets.FOX"])
            for change in (self.LOG.replace("POWER=1/0", ""), self.LOG.replace("NEAREST", "BAD")):
                path.write_text(change)
                with self.assertRaisesRegex(ValueError, "Different operation"):
                    combined(games, [Path(folder)], "shadow")

    def test_blueprints_require_both_state_changes_and_real_decisions(self):
        boards = [dict(id="test", designs=[dict(priority=str(i), modules={"m" + str(j): 1 for j in range(26)})
                                          for i in range(5)])]
        effects = {"test": dict(focus=1, frenzy=1, repeat=1, copies=1, minions=1)}
        checks = {"rules.BLUEPRINT_" + name: (1, 1) for name in
                  "HIT FOCUS FRENZY GUARD POISON PUSH SCALE ROLL STACK REPEAT FUSION".split()}
        checks["rules.BLUEPRINT_ROLL"] = (1, 0)
        self.assertEqual(5, blueprint_coverage(boards, effects, checks, checks)["designs"])
        for rule in ("POISON", "FOCUS", "PUSH"):
            key = "rules.BLUEPRINT_" + rule
            with self.assertRaisesRegex(ValueError, rule):
                blueprint_coverage(boards, effects, {**checks, key: (0, 1)}, checks)
            with self.assertRaisesRegex(ValueError, rule):
                blueprint_coverage(boards, effects, checks, {**checks, key: (1, 0)})
        effects["test"]["focus"] = 0
        with self.assertRaisesRegex(ValueError, "Dormant"):
            blueprint_coverage(boards, effects, checks, checks)

    def test_duplicate_counters_and_failed_server_are_invalid(self):
        with self.assertRaisesRegex(ValueError, "Repeated operation"):
            counters(self.LOG + " NEAREST=2/0")
        with self.assertRaisesRegex(ValueError, "Missing clean"):
            counters(self.LOG.replace("null", "error"))
