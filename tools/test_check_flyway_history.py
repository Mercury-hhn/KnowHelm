"""Regression tests for the CI Flyway history verifier."""
import csv
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("check-flyway-history.py")


class HistoryCheckTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.migrations = self.root / "migrations"
        self.migrations.mkdir()
        for version in (0, 1, 2, 10):
            (self.migrations / f"V{version}__migration.sql").touch()
        self.fresh = [(str(v), "SQL", "t") for v in (0, 1, 2, 10)]
        self.snapshot = [("0", "BASELINE", "t"), *self.fresh[1:]]

    def run_check(self, rows, mode="fresh"):
        history = self.root / "history.csv"
        with history.open("w", newline="", encoding="utf-8") as file:
            csv.writer(file).writerows(rows)
        return subprocess.run(
            [sys.executable, str(SCRIPT), "--mode", mode, "--history",
             str(history), "--migrations", str(self.migrations)],
            capture_output=True, text=True, check=False,
        )

    def test_accepts_correct_fresh_and_snapshot(self):
        for mode, rows in (("fresh", self.fresh), ("snapshot", self.snapshot)):
            with self.subTest(mode=mode):
                self.assertEqual(self.run_check(rows, mode).returncode, 0)

    def test_rejects_missing_duplicate_unexpected_failed_wrong_type_or_order(self):
        cases = [
            self.fresh[:-1], self.fresh + [self.fresh[-1]],
            self.fresh + [("11", "SQL", "t")],
            [*self.fresh[:-1], ("10", "SQL", "f")],
            self.snapshot, [self.fresh[1], self.fresh[0], *self.fresh[2:]],
            [*self.fresh, ("", "SQL", "t")],
            [*self.fresh, ("bad", "row")],
        ]
        for rows in cases:
            with self.subTest(rows=rows):
                self.assertNotEqual(self.run_check(rows).returncode, 0)

    def test_snapshot_requires_exact_baseline_zero(self):
        for rows in (self.fresh, [("7", "BASELINE", "t"), *self.fresh[1:]],
                     [("0", "BASELINE", "f"), *self.fresh[1:]]):
            with self.subTest(rows=rows):
                self.assertNotEqual(self.run_check(rows, "snapshot").returncode, 0)

    def test_detects_new_migration_and_duplicate_version(self):
        (self.migrations / "V11__new.sql").touch()
        self.assertNotEqual(self.run_check(self.fresh).returncode, 0)
        new_history = [*self.fresh, ("11", "SQL", "t")]
        self.assertEqual(self.run_check(new_history).returncode, 0)
        (self.migrations / "V11__duplicate.sql").touch()
        self.assertNotEqual(self.run_check(new_history).returncode, 0)


if __name__ == "__main__":
    unittest.main()
