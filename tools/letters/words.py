#!/usr/bin/env python3
"""The word filter of the app (assets/nets/words.bin, core/Lexicon.kt) from a list of words with their counts.

    words.py ar_full.txt words.bin

The list is FrequencyWords' of Arabic (github.com/hermitdave/FrequencyWords, content CC BY-SA 4.0, counted in OpenSubtitles
2018): "word count" a line. Two Bloom filters are written, one after the other: the words counted 20 times or more, and
those counted 500 times or more. A filter says of a word that it is in the list, or that it is not; one word in a hundred
that is not in the list is taken for one that is. No word can be read out of it.
"""
import struct, sys

BITS, HASHES, LEVELS = 10, 7, (20, 500)

def arabic(c):
    x = ord(c)
    if x == 0x0640: return False
    return 0x0621 <= x <= 0x064A or x == 0x0671 or 0x066E <= x <= 0x06D3 or 0x06FA <= x <= 0x06FF or 0x0750 <= x <= 0x077F

def hash64(w):
    h = 0xCBF29CE484222325
    for c in w: h = ((h ^ ord(c)) * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    h ^= h >> 32; h = (h * 0xD6E8FEB86659FD93) & 0xFFFFFFFFFFFFFFFF; h ^= h >> 32
    return h

def main(src, out):
    count = {}
    for line in open(src, encoding='utf-8'):
        p = line.split(' ')
        if len(p) != 2: continue
        w = ''.join(c for c in p[0] if arabic(c))
        if w: count[w] = max(count.get(w, 0), int(p[1]))
    data = bytearray(b'HSWL') + struct.pack('>BB', 1, len(LEVELS))
    for least in LEVELS:
        words = [w for w, n in count.items() if n >= least]
        m = len(words) * BITS // 32 * 32 + 32; bits = bytearray(m // 8)
        for w in words:
            h = hash64(w); a, b = h & 0xFFFFFFFF, (h >> 32) | 1
            for i in range(HASHES):
                k = (a + i * b) % m; bits[k >> 3] |= 1 << (k & 7)
        data += struct.pack('>IB', m, HASHES) + bits
        print(least, len(words), 'words', len(bits), 'bytes', 'full', sum(bin(x).count('1') for x in bits) / m)
    open(out, 'wb').write(data)

if __name__ == '__main__': main(*sys.argv[1:3])
