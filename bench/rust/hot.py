# Where a JFR recording's CPU samples fall: `jfr print --json --events jdk.ExecutionSample rec.jfr | python3 hot.py`
# The top frame (self time) by method and line, and the methods of the tracker counted anywhere on the stack.
import json, sys, collections
data = json.load(sys.stdin)
events = data["recording"]["events"]
top = collections.Counter(); incl = collections.Counter(); n = 0
for e in events:
    frames = e["values"]["stackTrace"]["frames"]
    if not frames:
        continue
    n += 1
    def name(f):
        m = f["method"]; t = m["type"]["name"].split(".")[-1]
        return f"{t}.{m['name']}"
    top[f"{name(frames[0])}:{frames[0].get('lineNumber')}"] += 1
    for k in set(name(f) for f in frames):
        incl[k] += 1
print(f"{n} samples")
print("self (top frame):")
for k, c in top.most_common(25):
    print(f"  {100 * c / n:5.1f}%  {k}")
print("inclusive (LetterTrack, ClassicViews):")
for k, c in incl.most_common(60):
    if k.startswith("LetterTrack") or k.startswith("ClassicViews"):
        print(f"  {100 * c / n:5.1f}%  {k}")
