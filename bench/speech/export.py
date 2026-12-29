#!/usr/bin/env python3
"""The app's speech detector (app/src/main/assets/net/speech.bin) from Silero VAD's published weights.

Silero VAD (https://github.com/snakers4/silero-vad, MIT, (c) 2020-present Silero Team), 16 kHz model of version 6.3:
    pip download --no-deps silero-vad==6.3 && unzip silero_vad-6.3-py3-none-any.whl
    python3 export.py silero_vad/data/silero_vad_16k.safetensors speech.bin
Its first layer is a plain Fourier transform with a Hann window (checked here), so it is computed (native/rust:
speech.rs) and not stored; the rest is written as half-precision numbers, in the order the detector uses them.
"""
import json, struct, sys
import numpy as np

src, out = sys.argv[1:3]
f = open(src, "rb")
n = struct.unpack("<Q", f.read(8))[0]
head, data = json.loads(f.read(n)), f.read()
W = {k: np.frombuffer(data[v["data_offsets"][0]:v["data_offsets"][1]], np.float32).reshape(v["shape"]) for k, v in head.items() if k != "__metadata__"}
t, k = np.arange(256), np.arange(129)[:, None]
hann = 0.5 - 0.5 * np.cos(2 * np.pi * t / 256)
stft = np.concatenate([hann * np.cos(2 * np.pi * k * t / 256), -hann * np.sin(2 * np.pi * k * t / 256)])
assert abs(W["stft_conv.weight"][:, 0] - stft).max() < 1e-6
parts = [b"HSV1"]
for name in ("conv1", "conv2", "conv3", "conv4"):
    w = W[name + ".weight"]                       # out, in, tap -> for every plane that comes out: tap by tap, plane by plane
    parts += [w.transpose(0, 2, 1).astype("<f2").tobytes(), W[name + ".bias"].astype("<f2").tobytes()]
# the four gates (what comes in, what is forgotten, what is new, what goes out) of 128 each, by the 128 traits and the 128 remembered
gates = np.concatenate([W["lstm_cell.weight_ih"], W["lstm_cell.weight_hh"]], 1)
parts += [gates.astype("<f2").tobytes(), (W["lstm_cell.bias_ih"] + W["lstm_cell.bias_hh"]).astype("<f2").tobytes()]
parts += [W["final_conv.weight"].reshape(-1).astype("<f2").tobytes(), W["final_conv.bias"].astype("<f2").tobytes()]
open(out, "wb").write(b"".join(parts))
print(out, sum(map(len, parts)), "bytes")
