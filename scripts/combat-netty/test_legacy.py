import copy
import unittest

from audit_legacy import audit_result


def metric(values):
    total = 0.0
    for value in values:
        total += value
    return dict(towerTypeId="a", sampleCount=len(values), physicalDamageDealt=total)


def evidence(values):
    return {"0": [metric([v]) for v in values]}


def result(values):
    return {"results": [{"metrics": [metric(values)], "kills": 4}]}


class LegacyTests(unittest.TestCase):
    def setUp(self):
        self.a = [1.0, 2.0 ** -53, 2.0 ** -53]
        self.b = self.a[::-1]

    def test_one_ulp_is_reported_only_when_both_exact_sums_can_be_reproduced(self):
        changes = audit_result(result(self.a), result(self.b), evidence(self.a), evidence(self.b))
        self.assertEqual(1, len(changes))
        self.assertEqual(1.0, changes[0]["ulps"])
        with self.assertRaisesRegex(ValueError, "Unexplained aggregate"):
            audit_result(result(self.a), result(self.b), evidence(self.a), evidence(self.a))

    def test_equal_totals_do_not_hide_different_inputs(self):
        a, b = [4.0, 5.0, 5.0], [4.0, 4.0, 6.0]
        with self.assertRaisesRegex(ValueError, "Individual metrics differ"):
            audit_result(result(a), result(b), evidence(a), evidence(b))

    def test_unrelated_result_differences_are_rejected(self):
        other = result(self.b)
        other["results"][0]["kills"] += 1
        with self.assertRaisesRegex(ValueError, "Other result difference"):
            audit_result(result(self.a), other, evidence(self.a), evidence(self.b))

    def test_missing_samples_fail_and_results_are_not_mutated(self):
        other = result(self.b)
        saved = copy.deepcopy(other)
        audit_result(result(self.a), other, evidence(self.a), evidence(self.b))
        self.assertEqual(saved, other)
        with self.assertRaisesRegex(ValueError, "Missing samples"):
            audit_result(result(self.a), other, evidence(self.a), evidence(self.b[:2]))


if __name__ == "__main__":
    unittest.main()
