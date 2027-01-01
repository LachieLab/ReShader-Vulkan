#!/usr/bin/env python3
"""Holds the screenshots of the scenes in tools/looks against numbers written down earlier.

Of every shot it takes the 5th, 50th and 95th percentile of brightness and the mean red, green and blue
(0 to 255). A look that was reached once (dark caves, warm light, clear water, a blue night) shows in those
numbers, and a change elsewhere that undoes it moves them.

    python3 tools/lookcheck.py record <shots folder> <numbers file>   writes the numbers down
    python3 tools/lookcheck.py check <shots folder> <numbers file>    compares; exit code 1 when a shot is off
    python3 tools/lookcheck.py commands <level.dat>                   lets the player of that world give commands

Two runs of one build were at most 1 level apart (lavapipe, 2027-01-01).
A number is off when it differs by more than TOLERANCE per cent of what was written down, and by more than
FLOOR levels (so that dark pictures, where a level is many per cent, do not fail on noise). When a change
is meant to alter the look, record again and commit the numbers with the change; the DEVLOG entry says why.
Only finished pictures count, the views called "final"; the others show one step of the pack and only let time pass.
Shots are named <scene>_<NN>_<view>.png by tools/lookcheck.sh. Needs Pillow.
"""
import json
import os
import sys

TOLERANCE = 8.0
FLOOR = 2.0
NAMES = ["p5", "p50", "p95", "red", "green", "blue"]


def allow_commands(level_dat):
    """Switches on "allow commands" in a world the development server made, which leaves it off: the
    scenes are built with commands the player gives. level.dat is gzipped NBT; the entry is one byte."""
    import gzip

    with gzip.open(level_dat) as f:
        data = f.read()
    key = b"\x01\x00\x0dallowCommands"
    at = data.find(key)
    if at < 0:
        raise SystemExit(f"no allowCommands in {level_dat}")
    at += len(key)
    with gzip.open(level_dat, "wb") as f:
        f.write(data[:at] + b"\x01" + data[at + 1:])


def measure(path):
    from PIL import Image, ImageStat

    image = Image.open(path).convert("RGB")
    hist = image.convert("L").histogram()
    total = sum(hist)
    marks, seen, at = [], 0, 0
    for share in (0.05, 0.50, 0.95):
        while seen + hist[at] < share * total:
            seen += hist[at]
            at += 1
        marks.append(float(at))
    return marks + [round(v, 1) for v in ImageStat.Stat(image).mean]


def measure_all(folder):
    return {name[:-4]: measure(os.path.join(folder, name)) for name in sorted(os.listdir(folder)) if name.endswith("_final.png")}


def check(folder, numbers, scenes):
    with open(numbers) as f:
        wanted = json.load(f)
    if scenes:
        wanted = {shot: want for shot, want in wanted.items() if shot.split("_")[0] in scenes}
    found = measure_all(folder)
    failed = []
    for shot, want in wanted.items():
        have = found.get(shot)
        if have is None:
            failed.append(f"{shot}: no picture")
            continue
        off = [f"{n} {h:.0f}, written down {w:.0f}" for n, h, w in zip(NAMES, have, want)
               if abs(h - w) > FLOOR and abs(h - w) > TOLERANCE / 100.0 * w]
        if off:
            failed.append(f"{shot}: " + "; ".join(off))
    for shot in found:
        if shot not in wanted:
            failed.append(f"{shot}: nothing written down for it (record it)")
    print(f"lookcheck {os.path.basename(numbers)}: {'PASS' if not failed else 'FAIL'}, {len(wanted)} shots")
    for line in failed:
        print("  " + line)
    return not failed


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "record":
        with open(sys.argv[3], "w") as f:
            f.write("{\n" + ",\n".join(f'  "{k}": {json.dumps(v)}' for k, v in measure_all(sys.argv[2]).items()) + "\n}\n")
        print(f"written: {sys.argv[3]}")
    elif len(sys.argv) == 3 and sys.argv[1] == "commands":
        allow_commands(sys.argv[2])
    elif len(sys.argv) == 4 and sys.argv[1] == "check":
        sys.exit(0 if check(sys.argv[2], sys.argv[3], os.environ.get("LOOKCHECK_SCENES", "").split()) else 1)
    else:
        print(__doc__)
        sys.exit(2)
