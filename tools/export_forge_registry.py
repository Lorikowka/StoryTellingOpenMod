"""Export owned IDs from the first complete Forge startup registry dump."""
import argparse
import csv
import re
import sys
from pathlib import Path

REGISTRIES = ("minecraft:block", "minecraft:item", "minecraft:entity_type", "minecraft:block_entity_type")
HEADER = re.compile(r"\bRegistry Name: ([a-z0-9_.-]+:[a-z0-9_./-]+)\s*$")
ROW = re.compile(r"^\|\s*(\d+)\s*\|\s*([a-z0-9_.-]+:[a-z0-9_./-]+)\s*\|")
RULE = re.compile(r"^\|-+\|\s*$")


def parse_dump(lines, namespace):
    tables = {}
    registry, rows, rules = None, [], 0
    prefix = namespace + ":"
    for line in lines:
        if match := HEADER.search(line):
            name = match[1]
            registry, rows, rules = (name if name in REGISTRIES and name not in tables else None), [], 0
        elif registry and RULE.match(line):
            rules += 1
            if rules == 3:
                tables[registry] = rows
                registry = None
                if len(tables) == len(REGISTRIES):
                    break
        elif registry and rules == 2 and (match := ROW.match(line)):
            if match[2].startswith(prefix):
                rows.append((match[2], int(match[1])))

    missing = [name for name in REGISTRIES if name not in tables]
    if missing:
        raise ValueError("Missing complete Forge registry tables: " + ", ".join(missing))
    return [(name, key, raw_id) for name in REGISTRIES for key, raw_id in sorted(tables[name])]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path, help="Forge debug.log captured at the title screen with -PregistryDump")
    parser.add_argument("--namespace", default="storytelling")
    args = parser.parse_args()
    try:
        with args.log.open(encoding="utf-8", errors="replace") as log:
            rows = parse_dump(log, args.namespace)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(("registry", "resource_id", "runtime_numeric_id"))
    writer.writerows(rows)


if __name__ == "__main__":
    main()
