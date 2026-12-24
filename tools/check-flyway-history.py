#!/usr/bin/env python3
"""Compare CI's ordered Flyway history export against checked-in SQL migrations.

The CSV has no header and contains version,type,success (psql -At -F ',').
A fresh schema executes V0 onward. A snapshot is baselined at V0 and
executes subsequent SQL migrations. This checks history shape, not checksums.
"""
import argparse
import csv
import re
import sys
from pathlib import Path

DEFAULT_MIGRATIONS = (
    Path(__file__).resolve().parents[1]
    / "learning-backend/src/main/resources/db/migration"
)
VERSIONED_SQL = re.compile(r"V(0|[1-9][0-9]*)__.+\.sql")


def expected_history(migrations, mode):
    if not migrations.is_dir():
        raise ValueError(f"Migration directory is missing: {migrations}")
    versions = set()
    for path in migrations.glob("V*.sql"):
        match = VERSIONED_SQL.fullmatch(path.name)
        if not match:
            raise ValueError(f"Unexpected versioned SQL filename: {path.name}")
        version = int(match.group(1))
        if version in versions:
            raise ValueError(f"Duplicate migration version: V{version}")
        versions.add(version)
    if 0 not in versions:
        raise ValueError("V0 bootstrap migration is missing")
    return [
        (str(version), "BASELINE" if mode == "snapshot" and version == 0 else "SQL")
        for version in sorted(versions)
    ]


def read_history(history):
    result = []
    with history.open(newline="", encoding="utf-8") as file:
        for line, row in enumerate(csv.reader(file, strict=True), 1):
            if len(row) != 3:
                raise ValueError(f"History row {line}: expected version,type,success")
            version, kind, success = row
            if success != "t":
                raise ValueError(f"History row {line}: V{version} not successful ({success!r})")
            result.append((version, kind))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=("fresh", "snapshot"), required=True)
    parser.add_argument("--history", type=Path, required=True)
    parser.add_argument("--migrations", type=Path, default=DEFAULT_MIGRATIONS)
    args = parser.parse_args()
    try:
        expected = expected_history(args.migrations, args.mode)
        actual = read_history(args.history)
        if actual != expected:
            for i in range(max(len(expected), len(actual))):
                want = expected[i] if i < len(expected) else None
                got = actual[i] if i < len(actual) else None
                if want != got:
                    raise ValueError(
                        f"History row {i + 1}: expected {want}, got {got}; "
                        f"expected {len(expected)} rows, got {len(actual)}"
                    )
    except (OSError, ValueError, csv.Error) as error:
        print(f"Flyway history verification failed: {error}", file=sys.stderr)
        return 1
    print(f"Flyway history OK ({args.mode}): {len(actual)} successful rows")
    return 0


if __name__ == "__main__":
    sys.exit(main())
