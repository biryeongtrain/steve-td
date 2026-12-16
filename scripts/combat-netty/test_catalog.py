import json
import unittest

from catalog_report import compare_frames, matrix, summarize, validate_lineups


class CatalogTests(unittest.TestCase):
    def setUp(self):
        self.case = dict(kind="tower", id="fox", job="animal", board=["fox"])
        tower = ["fox", 100, 100, 3, {}, [], 6_000_001]
        self.frames = [[0, tick, [tower.copy()], [] if tick == 0 else [["enemy", 10]],
                        False, False, 0, 0, 0, 0, 0] for tick in range(3)]

    def trace(self):
        return (json.dumps(row).encode() for row in self.frames)

    def test_deduplicates_nothing_and_checks_references(self):
        self.assertEqual({"tower": 1}, matrix([self.case], {"tower": 1}))
        with self.assertRaisesRegex(ValueError, "duplicate"):
            matrix([self.case, self.case], {"tower": 1})
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            matrix([self.case])
        card = dict(kind="augment", id="trial", job="animal", board=["fox", "wolf", "fox"])
        with self.assertRaisesRegex(ValueError, "Unknown tower"):
            matrix([self.case, card], {"tower": 1, "augment": 1})

    def test_lineups_use_distinct_in_bounds_cells(self):
        record = dict(kind="lineup", id="care", job="pet", board=["keeper", "cat"], cells=[[2, 5], [3, 5]])
        self.assertEqual({"lineup": 1}, validate_lineups([record]))
        with self.assertRaisesRegex(ValueError, "Invalid lineup"):
            validate_lineups([record, record])
        record["cells"][1] = [2, 5]
        with self.assertRaisesRegex(ValueError, "Overlapping"):
            validate_lineups([record])
        record["cells"][1] = [18, 5]
        with self.assertRaisesRegex(ValueError, "position"):
            validate_lineups([record])
        record["cells"].pop()
        with self.assertRaisesRegex(ValueError, "board"):
            validate_lineups([record])

    def test_designs_are_bound_to_the_right_slot_and_builder(self):
        design = dict(priority="FIRST", modules={"FOCUS": 1})
        board = ["blueprint_00000000_1", "blueprint_00000000_2"]
        case = dict(kind="lineup", id="designs", job="semion-td:blueprint", board=board,
                    cells=[[1, 1], [2, 2]], designs=[design, design])
        self.assertEqual({"lineup": 1}, validate_lineups([case]))
        for change in (dict(job="animal"), dict(board=board[::-1]), dict(designs=[design]),
                       dict(designs=[design, {**design, "damage": -1}]),
                       dict(designs=[design, {**design, "interval": 0}]),
                       dict(designs=[design, dict(priority="FIRST", modules={"FOCUS": 4})])):
            with self.assertRaisesRegex(ValueError, "Invalid"):
                validate_lineups([{**case, **change}])

    def test_blueprint_counters_are_independent_of_module_descriptions(self):
        case = dict(kind="lineup", id="designs", job="semion-td:blueprint", board=["fox"], designs=[{}])
        for row in self.frames:
            row.append(["blueprint", [["집중 사격 3단계", "집중 사격 0/6", "하수인 1기"]]])
        _, stats = compare_frames(dict(java=self.trace()), [case], 2)
        self.assertEqual(0, stats[0]["details"]["focus"])
        self.assertEqual(1, stats[0]["details"]["minions"])
        original = iter(list(self.trace()))
        self.frames[1][11][1][0][1] = "집중 사격 1/6"
        with self.assertRaisesRegex(ValueError, "native lineup designs tick 1"):
            compare_frames(dict(java=original, native=self.trace()), [case], 2)

    def test_non_damage_effects_are_part_of_the_frame(self):
        queen = dict(kind="lineup", id="cards", job="semion-td:queen_adv_towers", board=["fox"])
        for row in self.frames:
            row.append(["queen", "ADV", 2, 5, 0.4, row[1] == 2, 5, [[0.75, 0.8] for _ in row[3]]])
        _, stats = compare_frames(dict(java=self.trace()), [queen], 2)
        self.assertEqual(0.75, stats[0]["details"]["minScale"])
        self.assertEqual(1, stats[0]["details"]["giantTicks"])
        original = iter(list(self.trace()))
        self.frames[1][11][-1][0][0] = 1
        with self.assertRaisesRegex(ValueError, "native lineup cards tick 1"):
            compare_frames(dict(java=original, native=self.trace()), [queen], 2)
        self.frames[1][11][1] = "NORMAL"
        with self.assertRaisesRegex(ValueError, "Wrong Queen"):
            compare_frames(dict(java=self.trace()), [queen], 2)

    def test_no_damage_does_not_mean_a_trap_was_idle(self):
        engineer = dict(kind="lineup", id="trap", job="semion-td:engineer_towers", board=["fox"])
        for row in self.frames:
            row.append(["engineer", row[1], [row[1]]])
        _, stats = compare_frames(dict(java=self.trace()), [engineer], 2)
        self.assertEqual({"presses": 2, "activeTicks": 2}, stats[0]["details"])

    def test_one_health_change_can_diverge_before_equal_totals(self):
        original = iter(list(self.trace()))
        self.frames[1][2][0][1] -= 1
        with self.assertRaisesRegex(ValueError, "direct tower fox tick 1"):
            compare_frames(dict(java=original, direct=self.trace()), [self.case], 2)

    def test_missing_tick_extra_tick_and_idle_lane_are_invalid(self):
        with self.assertRaisesRegex(ValueError, "Extra frames"):
            compare_frames(dict(java=self.trace()), [self.case], 1)
        with self.assertRaisesRegex(ValueError, "Truncated"):
            compare_frames(dict(java=self.trace()), [self.case], 3)
        for frame in self.frames:
            frame[3] = []
        with self.assertRaisesRegex(ValueError, "No enemies"):
            compare_frames(dict(java=self.trace()), [self.case], 2)

    def test_companion_damage_does_not_count_as_main_tower_damage(self):
        frames, obs = compare_frames(dict(java=self.trace(), shadow=self.trace()), [self.case], 2)
        self.assertEqual(3, frames["frames"])
        metric = dict(sampleCount=1, healingDone=0, physicalDamageDealt=10, magicDamageDealt=0, towerTypeId="wolf")
        result = dict(scenario=self.case, peak=1, fightingTicks=2, cleared=False, kills=0, metrics=[metric])
        with self.assertRaisesRegex(ValueError, "No tower dealt damage"):
            summarize([result], [self.case], obs, 2)
        metric["towerTypeId"] = "fox"
        stats = summarize([result], [self.case], obs, 2)
        self.assertEqual({"tower": 1}, stats["damageObserved"])


if __name__ == "__main__":
    unittest.main()
