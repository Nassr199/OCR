#!/usr/bin/env python3
"""The app's baseline profile (app/src/main/baseline-prof.txt) from what ran on the emulator.

tools/frames.sh leaves frames/profile.txt: the methods the system wrote down while the app went through its movements
(FramesOnDeviceTest), as profman tells them. This keeps the app's own and its libraries', without the test's:

    python3 tools/profile.py frames/profile.txt > app/src/main/baseline-prof.txt
"""
import re
import sys

OUT = re.compile(r"^[HSP]*L(androidx/test/|org/junit|org/hamcrest|junit/|androidx/compose/ui/test/|androidx/tracing/|"
                 r"com/abdulrahman/hardsubocr/\w*(OnDeviceTest|SmokeTest|RegionOpens|HeldWatch|test)\b)")
seen, lines = set(), []
for path in sys.argv[1:]:
    for line in open(path, encoding="utf-8", errors="replace"):
        line = line.strip()
        if not re.match(r"^[HSP]*L[\w/$\-]+;", line) or OUT.match(line) or line in seen:
            continue
        seen.add(line)
        lines.append(line)
# one line a method, the ways it ran put together; a class named by its methods needs no line of its own
flags, classes = {}, set()
for line in lines:
    m = re.match(r"^([HSP]*)(L[^;]+;)(->.*)?$", line)
    if m.group(3):
        k = m.group(2) + m.group(3)
        flags[k] = flags.get(k, set()) | set(m.group(1))
    else:
        classes.add(m.group(2))
for k in sorted(flags):
    print("".join(f for f in "HSP" if f in flags[k]) + k)
for c in sorted(classes):
    print(c)
