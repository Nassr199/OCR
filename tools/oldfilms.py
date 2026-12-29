"""For tools/oldfilms.sh.
oldfilms.py draw N list.txt > yuv      N frames of 640x360 whose picture stays for one to four of them, as drawn films do; each picture
                                       has its number written along its top, sixteen squares, bright for one; list: whose each frame is
oldfilms.py avi in out W H RATE SCALE [null|held]
                                       chunks (tools/xvid_chunks.c) into an AVI as VirtualDub wrote them: one for each frame, those the
                                       encoder did not give left out; null: a frame that says «the same again» as a chunk of nothing;
                                       held: the pictures stay for one, two, three and four frames in turn, chunks of nothing after each
"""
import struct
import sys

W, H = 640, 360


def draw(n, name):
    import numpy as np
    big = (np.random.default_rng(3).random((H // 8 + 60, W // 8 + 80)) * 120 + 60).astype(np.uint8).repeat(8, 0).repeat(8, 1)
    turn = np.random.default_rng(5)
    of, p = [], 0
    while len(of) < n:
        of += [p] * int(turn.integers(1, 5))
        p += 1
    of = of[:n]
    open(name, 'w').write(' '.join(map(str, of)))
    side, out = W // 16, sys.stdout.buffer
    for k in of:
        y = big[k * 3 % 200:k * 3 % 200 + H, k * 5 % 300:k * 5 % 300 + W].copy()
        y[:side] = 40
        for i in range(16):
            if k >> (15 - i) & 1:
                y[2:side - 2, i * side + 2:(i + 1) * side - 2] = 220
        out.write(y.tobytes())
        out.write(bytes([110 + k % 20]) * (W * H // 4))
        out.write(bytes([140 - k % 20]) * (W * H // 4))


def avi(src, name, w, h, rate, scale, how):
    d, k, chunks = open(src, 'rb').read(), 0, []
    while k < len(d):
        size, key = struct.unpack_from('<ii', d, k)
        k += 8
        if size < 0:
            continue
        b = d[k:k + size]
        k += size
        n = len(chunks)
        chunks.append((b'' if how == 'null' and size < 20 else b, key))
        if how == 'held':
            chunks += [(b'', 0)] * [0, 1, None, 2, None, None, 3][n % 10]

    def box(t, b):
        return t + struct.pack('<I', len(b)) + b + b'\0' * (len(b) & 1)
    parts, index, at = [b'movi'], [], 4
    for b, key in chunks:
        index.append(struct.pack('<4sIII', b'00dc', 0x10 if key else 0, at, len(b)))
        parts.append(box(b'00dc', b))
        at += len(parts[-1])
    four = b'XVID'
    avih = struct.pack('<14I', 1000000 * scale // rate, 0, 0, 0x10, len(chunks), 0, 1, 0, w, h, 0, 0, 0, 0)
    strh = struct.pack('<4s4sIHHIIIIIIII4H', b'vids', four, 0, 0, 0, 0, scale, rate, 0, len(chunks), 0, 0xffffffff, 0, 0, 0, w, h)
    strf = struct.pack('<IiiHH4sIiiII', 40, w, h, 1, 24, four, w * h * 3, 0, 0, 0, 0)
    head = b'hdrl' + box(b'avih', avih) + box(b'LIST', b'strl' + box(b'strh', strh) + box(b'strf', strf))
    body = b'AVI ' + box(b'LIST', head) + box(b'LIST', b''.join(parts)) + box(b'idx1', b''.join(index))
    open(name, 'wb').write(b'RIFF' + struct.pack('<I', len(body)) + body)


if sys.argv[1] == 'draw':
    draw(int(sys.argv[2]), sys.argv[3])
else:
    avi(sys.argv[2], sys.argv[3], *map(int, sys.argv[4:8]), sys.argv[8] if len(sys.argv) > 8 else '')
