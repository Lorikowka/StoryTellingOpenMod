"""Check four labeled Minecraft Pos samples for the 900285 route-cancellation fixture."""
import argparse
import math
from pathlib import Path
import re

LABELS = ("route_early", "route_before_goto", "route_after_goto", "route_settled")
_NUMBER = r"([-+\d.eE]+)d"
POSITION = re.compile(r"\[\s*" + r"\s*,\s*".join([_NUMBER] * 3) + r"\s*\]")
MARKER = re.compile(r"\[Server\]\s+NPC_CANCEL\s+(\w+)\b")


def samples(lines):
    found = {}
    label = None
    for line in lines:
        if marker := MARKER.search(line):
            label = marker.group(1)
            if label not in LABELS or label in found or label != LABELS[len(found)]:
                raise ValueError(f"Unexpected or repeated sample: {label}")
        elif label and "Route Guide has the following entity data:" in line and (pos := POSITION.search(line)):
            found[label] = tuple(float(value) for value in pos.groups())
            label = None
    if tuple(found) != LABELS:
        raise ValueError(f"Expected ordered samples {LABELS}, got {tuple(found)}")
    if not all(math.isfinite(value) for point in found.values() for value in point):
        raise ValueError("Non-finite NPC position")
    return [found[key] for key in LABELS]


def verify(points):
    early, before, after, settled = points
    if before[2] - early[2] < 0.5 or math.dist(before, (4.5, -60, 26.5)) < 3.0:
        raise ValueError("NPC was not clearly in motion short of the target")
    if math.dist(before, after) > 2.0:
        raise ValueError("NPC moved too far during the jump")
    if math.dist(after, settled) > 0.1:
        raise ValueError("NPC kept moving after the jump")
    if math.dist(settled, (4.5, -60, 26.5)) < 3.0:
        raise ValueError("NPC reached the destination instead of stopping mid-route")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path, help="Local Forge server log containing the four /data get Pos samples")
    args = parser.parse_args()
    points = samples(args.log.read_text(encoding="utf-8").splitlines())
    verify(points)
    print("NPC moved before the jump, then stayed put:", dict(zip(LABELS, points)))
