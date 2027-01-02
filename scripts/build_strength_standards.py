#!/usr/bin/env python3
"""Build app/src/main/assets/strength_standards.json from Barbellistics SQL.

Adapted from marceauboul/barbellistics (MIT, v0.2.18):
  - supabase/migrations/008_strength_standards.sql
  - supabase/migrations/012_adjust_strength_standards.sql

Usage:
    python3 scripts/build_strength_standards.py \
        --source /tmp/barbellistics \
        --output app/src/main/assets/strength_standards.json
"""

from __future__ import annotations

import argparse
import json
import re
from collections import OrderedDict
from pathlib import Path

MIGRATION_008 = "supabase/migrations/008_strength_standards.sql"
MIGRATION_012 = "supabase/migrations/012_adjust_strength_standards.sql"

ROW_RE = re.compile(
    r"\('([^']+)','(male|female)',(\d+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)"
)
UPDATE_RE = re.compile(
    r"UPDATE\s+strength_standards\s+SET\s+(.+?)\s+WHERE\s+exercise='([^']+)'"
    r"\s+AND\s+sex='(male|female)'\s+AND\s+weight_class=(\d+);"
)
AGE_RE = re.compile(r"\('(male|female)',\s*'([^']+)',\s*([0-9.]+)\)")


def build(source: Path) -> OrderedDict:
    sql_008 = (source / MIGRATION_008).read_text(encoding="utf-8")
    sql_012 = (source / MIGRATION_012).read_text(encoding="utf-8")

    age: OrderedDict[str, OrderedDict[str, float]] = OrderedDict(
        (sex, OrderedDict()) for sex in ("male", "female")
    )
    for match in AGE_RE.finditer(sql_008):
        sex, band, multiplier = match.group(1), match.group(2), float(match.group(3))
        age[sex][band] = multiplier

    standards: OrderedDict[str, OrderedDict] = OrderedDict()
    for match in ROW_RE.finditer(sql_008):
        exercise, sex = match.group(1), match.group(2)
        weight_class = int(match.group(3))
        values = [int(match.group(i)) for i in range(4, 8)]
        standards.setdefault(exercise, OrderedDict()).setdefault(sex, OrderedDict())[
            weight_class
        ] = values

    field_index = {"p25": 0, "p50": 1, "p75": 2, "p100": 3}
    for match in UPDATE_RE.finditer(sql_012):
        assignments, exercise, sex, weight_class = (
            match.group(1),
            match.group(2),
            match.group(3),
            int(match.group(4)),
        )
        cell = standards[exercise][sex][weight_class]
        for assignment in assignments.split(","):
            key, raw_value = assignment.strip().split("=", 1)
            cell[field_index[key.strip()]] = int(raw_value.strip())

    for exercise, sexes in standards.items():
        for sex, classes in sexes.items():
            expected = [59, 66, 74, 83, 93, 105, 120, 121] if sex == "male" else [47, 52, 57, 63, 69, 76, 84, 85]
            if list(classes.keys()) != expected:
                raise ValueError(f"Unexpected weight classes for {exercise}/{sex}: {list(classes.keys())}")
            for weight_class, values in classes.items():
                if values != sorted(values) or any(value is None for value in values):
                    raise ValueError(f"Invalid values for {exercise}/{sex}/{weight_class}: {values}")

    output: OrderedDict = OrderedDict()
    output["meta"] = OrderedDict(
        [
            ("name", "FatigueLab Strength Standards"),
            ("source", "marceauboul/barbellistics"),
            ("source_url", "https://github.com/marceauboul/barbellistics"),
            ("source_version", "v0.2.18"),
            ("source_files", [MIGRATION_008, MIGRATION_012]),
            ("license", "MIT"),
            ("copyright", "Copyright (c) 2026 Barbellistics contributors"),
            (
                "notice",
                "Strength standards (P25/P50/P75/P100 in kg) and age multipliers adapted "
                "from marceauboul/barbellistics v0.2.18. Migration 012 adjustments are "
                "already merged into the values below.",
            ),
            ("unit", "kg"),
            (
                "weight_classes",
                OrderedDict(
                    [
                        ("male", [59, 66, 74, 83, 93, 105, 120, 121]),
                        ("female", [47, 52, 57, 63, 69, 76, 84, 85]),
                    ]
                ),
            ),
            ("p100_age_adjusted", False),
            ("generated_by", "scripts/build_strength_standards.py"),
        ]
    )
    output["age_multipliers"] = age
    output["strength_standards"] = standards
    return output


def format_json(value: object, indent: int = 0) -> str:
    spacing = "  " * indent
    if isinstance(value, dict):
        if not value:
            return "{}"
        lines = [
            f"{spacing}  {json.dumps(str(key), ensure_ascii=False)}: {format_json(item, indent + 1)}"
            for key, item in value.items()
        ]
        return "{\n" + ",\n".join(lines) + "\n" + spacing + "}"
    if isinstance(value, list):
        if all(not isinstance(item, (dict, list)) for item in value):
            return "[" + ", ".join(json.dumps(item, ensure_ascii=False) for item in value) + "]"
        lines = [f"{spacing}  {format_json(item, indent + 1)}" for item in value]
        return "[\n" + ",\n".join(lines) + "\n" + spacing + "]"
    return json.dumps(value, ensure_ascii=False)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True, type=Path, help="Barbellistics repository root")
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("app/src/main/assets/strength_standards.json"),
    )
    args = parser.parse_args()
    data = build(args.source)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(format_json(data) + "\n", encoding="utf-8")
    rows = sum(len(cls) for sexes in data["strength_standards"].values() for cls in sexes.values())
    print(
        f"Wrote {args.output} ({len(data['strength_standards'])} lifts, {rows} rows, "
        f"{len(data['age_multipliers'])} sex age tables)"
    )


if __name__ == "__main__":
    main()
