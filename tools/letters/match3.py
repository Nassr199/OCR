"""match3.py DIR ROWS.bin OUT.pkl: the rows the app's own code found (rowcli) with what frames3.py wrote there, as rows3.py leaves them."""
import sys, os, json, pickle, re, struct, numpy as np, recgen, rows3
d, b, out = sys.argv[1], open(sys.argv[2], 'rb').read(), sys.argv[3]; T = json.load(open(d + '/lines.json')); at = 0; X = []; used = set(); some = lost = 0
while at < len(b):
    l = struct.unpack_from('<I', b, at)[0]; k = b[at + 4:at + 4 + l].decode(); i, w = struct.unpack_from('<II', b, at + 4 + l); x0, x1, mid = struct.unpack_from('<3f', b, at + 12 + l); at += 24 + l
    if not w: continue
    a = np.frombuffer(b, np.uint8, 5 * 48 * w, at).reshape(5, 48, w).transpose(1, 2, 0); at += 5 * 48 * w; best = min(range(len(T[k])), key=lambda j: abs((T[k][j][2] + T[k][j][4]) / 2 - mid)); t = T[k][best]
    # another text of the picture, or a row that lost a word
    if abs((t[2] + t[4]) / 2 - mid) > .35 * (t[4] - t[2]) or (k, best) in used: continue
    if min(x1, t[3]) - max(x0, t[1]) < .985 * (t[3] - t[1]): lost += 1; continue
    y = recgen.label(re.sub(' +', ' ', t[0]).strip())
    if not y or not all(c in recgen.IDX for c in y) or w > 1100 or len(y) * 1.12 > w / 4: continue
    used.add((k, best)); X.append((*rows3.pack(a), y, w))
pickle.dump(X, open(out + '.tmp', 'wb')); os.replace(out + '.tmp', out); print(len(X), 'rows of', len(T), 'pictures;', lost, 'left out: a part of them was not found', flush=True)
