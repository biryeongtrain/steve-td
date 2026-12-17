import runpy
import unittest
from pathlib import Path

report = runpy.run_path(str(Path(__file__).with_name("report.py")))


def channel(name, thread, ms):
    return dict(peer=name, nanos=ms * 1_000_000, delayNs=4000, thread=thread, cpuNs=ms * 100_000,
                tasks=0, pending=0, peakBytes=64000, rx=ms, tx=ms * 20, writes=ms, flushes=ms // 50,
                blocked=1, blockedNs=10, failedWrites=0)


class NetworkReportTests(unittest.TestCase):
    def setUp(self):
        self.peers = ["NetQA1", "NetQA2"]
        self.clients = [dict(player=name, ms=t, connected="true", in_game="true", packets=t)
                        for name in self.peers for t in (0, 500, 1000)]
        self.data = dict(observers=2, start=0, end=1_000_000_000, startMs=0, endMs=1000,
                         wire=[channel(name, 7, t) for name in self.peers for t in range(0, 1001, 25)])

    def test_shared_loop_is_counted_once(self):
        net = report["network"](self.data, self.clients)
        self.assertEqual(net["eventLoops"], 1)
        self.assertAlmostEqual(net["eventLoopCores"], .1)
        self.assertAlmostEqual(net["txMiBps"], 40000 / 2 ** 20)
        for row in self.data["wire"]:
            if row["peer"] == "NetQA2":
                row["thread"] = 8
        self.assertAlmostEqual(report["network"](self.data, self.clients)["eventLoopCores"], .2)

    def test_missing_peer_rejected(self):
        with self.assertRaisesRegex(ValueError, "Wrong set"):
            report["network"](self.data, self.clients[:3])

    def test_failed_write_rejected(self):
        self.data["wire"][-1]["failedWrites"] = 1
        with self.assertRaisesRegex(ValueError, "write promise"):
            report["network"](self.data, self.clients)

    def test_counter_reset_rejected(self):
        self.data["wire"][-1]["tx"] = 0
        with self.assertRaisesRegex(ValueError, "Counter reset"):
            report["network"](self.data, self.clients)

    def test_incomplete_window_rejected(self):
        self.data["wire"] = self.data["wire"][:-6]
        with self.assertRaisesRegex(ValueError, "incomplete"):
            report["network"](self.data, self.clients)

    def test_disconnect_not_silently_dropped(self):
        self.clients[2]["connected"] = "false"
        with self.assertRaisesRegex(ValueError, "not connected"):
            report["network"](self.data, self.clients)

    def test_same_kills_and_damage_cannot_hide_mid_battle_drift(self):
        def battle(second):
            return dict(spawned=3, damage=40, groupedDamage=40, kills=1, towerResults=[{}] * 48, ticks=[
                dict(tick=i, state=value, healthHash="same") for i, value in enumerate(["a", second, "z"], 1)])
        diff = report["compare"](battle("x"), battle("y"))
        self.assertEqual(diff["mismatchedTicks"], 1)
        self.assertEqual(diff["firstDifference"], 2)
        self.assertEqual(diff["healthMismatches"], 0)
        self.assertEqual(diff["killsDelta"], 0)

    def test_motion_detects_same_progress_but_different_positions_and_missing_frames(self):
        def battle(value):
            return dict(spawned=1, damage=2, groupedDamage=2, kills=0, towerResults=[{}] * 48,
                        ticks=[dict(tick=1, state="same", healthHash="same", motionHash=value)])
        diff = report["compare"](battle("a" * 64), battle("b" * 64))
        self.assertEqual(diff["firstMotionDifference"], 1)
        self.assertEqual(diff["mismatchedTicks"], 0)
        first, second = battle("a" * 64), battle("a" * 64)
        del second["ticks"][0]["motionHash"]
        with self.assertRaisesRegex(ValueError, "motion"):
            report["compare"](first, second)

    def test_per_tower_and_grouped_drift_are_separate(self):
        baseline = dict(spawned=1, damage=7, groupedDamage=7, kills=0, ticks=[], towerResults=[{"hp": 5}] * 48)
        current = dict(baseline, groupedDamage=7.000000000000001)
        result = report["compare"](baseline, current)
        self.assertNotEqual(result["groupedDamageDelta"], 0)
        self.assertEqual(result["changedTowers"], 0)
        current = dict(baseline, towerResults=baseline["towerResults"][:-1] + [{"hp": 4}])
        result = report["compare"](baseline, current)
        self.assertEqual(result["firstTower"], 47)
        self.assertEqual(result["changedTowers"], 1)

    def test_movement_requires_actual_batched_walk_chase_and_swing_decisions(self):
        log = ("failure=null MONSTER_AI=0/55 MONSTER_TRAVEL=0/103 aiBatches=5 planned=52 refreshed=3 "
               "walks=20 chases=5 swings=3 plannedStrikes=2")
        self.assertEqual(report["movement_evidence"](log)["plannedStrikes"], 2)
        for invalid in ("MONSTER_AI=0/55", "MONSTER_TRAVEL=0/103", "plannedStrikes=2", "chases=5", "planned=52"):
            with self.assertRaises(ValueError):
                report["movement_evidence"](log.replace(invalid, invalid.split("=")[0] + "=0"))

    def test_direct_mode_requires_applied_native_decisions(self):
        log = ("Starting Minecraft server on 127.0.0.1:12345\n"
               "Combat results batches=3 compared=1 applied=2 failure=null HIT=1/2 lane AREA=0/2 targets STANDARD=0/3")
        self.assertEqual(report["engine_summary"](log, "direct")["targets"]["used"], 3)
        for label, text in [("shadow", log), ("native", log), ("direct", log.replace("AREA=0/2", "AREA=0/0")),
                            ("direct", log.replace("failure=null", "failure=HIT"))]:
            with self.assertRaises(ValueError):
                report["engine_summary"](text, label)


if __name__ == "__main__":
    unittest.main()
