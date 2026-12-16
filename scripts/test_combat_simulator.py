"""Regression tests for saved simulator comparisons. No game or native library is required."""
import hashlib
import json
from pathlib import Path
import runpy
import tempfile
import unittest


simulator = runpy.run_path(str(Path(__file__).with_name("verify-combat-simulator.py")))
compare = simulator["compare_runs"]


class SimulatorComparisonTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.previous = Path(directory.name) / "before"
        self.current = Path(directory.name) / "after"
        self.write_run(self.previous)
        self.write_run(self.current, loaded=("bee", "spider"))

    @staticmethod
    def write_run(root, loaded=("bee",), ticks=94, seed="263", catalog="sample"):
        root.mkdir(exist_ok=True)
        data = ("round,probes_per_side,left_cleared,right_cleared,left_total_reward,right_total_reward,total_ticks\n"
                f"1,2,1,2,13,15,{ticks}\n").encode()
        for threads in (1, 6):
            (root / f"baseline-{threads}.csv").write_bytes(data)
        missing = sorted({"bee", "spider"} - set(loaded))
        audit = {"catalog": catalog, "total": 2, "available": len(loaded), "missing": len(missing),
                 "groups": [{"builder": "test", "available": loaded, "missing": missing}]}
        fixture = {"arguments": ["--rounds", "1", "--matches", "2", "--seed", seed],
                   "threads": [6, 1], "sha256": hashlib.sha256(data).hexdigest()}
        report = {"catalog": catalog, "binarySha256": "test", "probed": loaded, "total": 2,
                  "fixtures": {"baseline": fixture}}
        (root / "coverage.json").write_text(json.dumps(audit), encoding="utf-8")
        (root / "simulator.json").write_text(json.dumps(report), encoding="utf-8")

    def test_added_models_keep_the_old_scenario(self):
        result = compare(self.previous, self.current)
        self.assertEqual(["spider"], result["addedTowers"])
        self.assertEqual(["baseline"], result["unchangedScenarios"])
        self.assertEqual(0, result["remaining"])

    def test_rejects_missing_models_different_catalog_or_scenario(self):
        for change, reason in [({"loaded": ("spider",)}, "Lost tower models"),
                               ({"catalog": "other"}, "Balance catalogs differ"),
                               ({"seed": "264"}, "changed scenario")]:
            with self.subTest(change=change):
                self.write_run(self.current, **change)
                with self.assertRaisesRegex(ValueError, reason):
                    compare(self.previous, self.current)

    def test_reports_first_changed_round_and_measurement(self):
        self.write_run(self.current, ticks=93)
        with self.assertRaisesRegex(ValueError, "baseline round 1 changed total_ticks from 94 to 93"):
            compare(self.previous, self.current)

    def test_per_tower_comparison_rejects_changed_rewards_and_short_runs(self):
        header = "round,probes_per_side,left_cleared,right_cleared,left_total_reward,right_total_reward,total_ticks\n"
        rows = [f"{i},1,0,1,2,3,88\n" for i in range(1, 31)]
        valid = (header + "".join(rows)).encode()
        changed = valid.replace(b"\n19,1,0,1,2,3,88", b"\n19,1,0,1,4,3,88")
        compare_tower = simulator["compare_tower"]
        self.assertEqual(hashlib.sha256(valid).hexdigest(), compare_tower("bee", valid, valid))
        with self.assertRaisesRegex(ValueError, "bee seed 1328 round 19 changed left_total_reward from 2 to 4"):
            compare_tower("bee seed 1328", valid, changed)
        with self.assertRaisesRegex(ValueError, "round sequence"):
            compare_tower("bee", valid, (header + "".join(rows[:-1])).encode())

    def test_inventory_requires_the_same_builder_and_catalog(self):
        validate = simulator["inventory_check"]
        catalog = {"versionHash": "sample", "towers": [{"id": "bee", "builderId": "test"}]}
        audit = {"catalog": "sample", "total": 1, "available": 1, "missing": 0,
                 "groups": [{"builder": "test", "available": ["bee"], "missing": []}]}
        self.assertEqual(({"bee": "test"}, {"bee"}), validate(catalog, audit))
        with self.assertRaisesRegex(ValueError, "Wrong balance catalog"):
            validate(catalog, dict(audit, catalog="other"))
        audit["groups"][0]["builder"] = "other"
        with self.assertRaisesRegex(ValueError, "misclassified ID bee"):
            validate(catalog, audit)

    def test_tower_report_requires_matching_binaries_all_ids_and_both_seeds(self):
        report = self.current / "tower-comparison.json"
        data = {"catalog": "sample", "referenceBinary": "test", "currentBinary": "test",
                "addedTowers": ["spider"], "towers": {"bee": {
                    "arguments": ["--builder", "nest,bee", "--rounds", "30", "--matches", "1"],
                    "sha256BySeed": {"263": "a" * 64, "1328": "b" * 64}}}}
        report.write_text(json.dumps(data))
        self.assertEqual(compare(self.previous, self.current, report)["unchangedTowerRounds"], 60)
        for patch, reason in [({"currentBinary": "stale"}, "different catalog"),
                              ({"towers": {}}, "Incomplete per-tower comparison")]:
            report.write_text(json.dumps(dict(data, **patch)))
            with self.assertRaisesRegex(ValueError, reason):
                compare(self.previous, self.current, report)
        del data["towers"]["bee"]["sha256BySeed"]["263"]
        report.write_text(json.dumps(data))
        with self.assertRaisesRegex(ValueError, "results for bee"):
            compare(self.previous, self.current, report)

    def test_parallel_replays_use_same_inputs_and_detect_divergence(self):
        cases = [("nether", "a", "b", 3, []), ("baseline", "a", "b", 10, [])]
        run = simulator["replay_fixtures"]

        def replay(case, threads):
            return [case[0]], case[1].encode()

        self.assertEqual(run(cases, replay, 6, 0), run(cases, replay, 6, 2))
        with self.assertRaisesRegex(ValueError, "Thread count changed nether"):
            run(cases, lambda c, t: ([c[0]], bytes([t])), 6, 2)

    def test_rejects_modified_parallel_output(self):
        (self.current / "baseline-6.csv").write_bytes(b"truncated")
        with self.assertRaisesRegex(ValueError, "recorded digest"):
            compare(self.previous, self.current)


if __name__ == "__main__":
    unittest.main()
