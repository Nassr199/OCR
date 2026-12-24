"""export.py NAME OUT: a trained network as the app reads it (native/rust/src/net.rs): its steps, the normalisation folded into the weights, half precision."""
import sys, os, struct, torch, numpy as np
class W:
    def __init__(s): s.o = []; s.n = 0
    def step(s, kind, a, b=0, *convs):
        s.o.append(struct.pack('<HHH', kind, a, b) + b''.join(convs)); s.n += 1; return s.n
    def bytes(s, also=()): return b'HSN1' + struct.pack('<HH', s.n, len(also)) + struct.pack('<%dH' % len(also), *also) + b''.join(s.o)
SMALL = False
def weights(w, act):
    """The activation's number, and the weights: in half precision; or in a byte each (the reader's: it is the largest), by what each plane that comes out has its own multiplied by."""
    w = np.asarray(w, np.float64)
    if not SMALL: return act, w.astype(np.float16).tobytes()
    q = w.reshape(w.shape[0], -1); f = np.maximum(np.abs(q).max(1), 1e-9) / 127; return act | 16, f.astype(np.float32).tobytes() + np.clip(np.rint(q / f[:, None]), -127, 127).astype(np.int8).tobytes()
def conv(c, n=None, act=0):
    w = c.weight.detach().double(); b = c.bias.detach().double() if c.bias is not None else torch.zeros(w.shape[0], dtype=torch.double)
    if n is not None: g = n.weight.detach().double() / (n.running_var.double() + n.eps).sqrt(); w = w * g[:, None, None, None]; b = b * g + n.bias.detach().double() - n.running_mean.double() * g
    apart = c.groups > 1; assert not apart or c.groups == c.in_channels == c.out_channels
    act, w = weights(w.numpy(), int(act)); return struct.pack('<12H', c.in_channels, c.out_channels, *c.kernel_size, *c.stride, *c.padding, *c.dilation, int(apart), act) + w + b.numpy().astype(np.float16).tobytes()
def cb(m): return conv(m.c, m.n, m.act)
def letters(n):
    w = W(); C = lambda m, a: w.step(1, a, 0, cb(m))
    z = C(n.s1, w.step(5, 0)); a = C(n.e1, z); b = C(n.e2, C(n.s2, a)); d = C(n.e3, C(n.s3, b)); e = C(n.s4, d)
    e = w.step(2, e, C(n.m1, e)); e = w.step(2, e, C(n.m2, e)); e = w.step(7, e, 0, conv(n.g.w), conv(n.g.a, act=1), conv(n.g.b)); e = w.step(2, e, C(n.m3, e)); e = w.step(2, e, C(n.m4, e))
    d = C(n.d3, w.step(3, d, C(n.l3, e))); b = C(n.d2, w.step(3, b, C(n.l2, d))); a = C(n.d1, w.step(3, a, C(n.l1, b)))
    w.step(6, w.step(1, w.step(4, z, a), 0, conv(n.h))); return w.bytes()
def reader(n, letters):
    """The reader's file: its letters, the network up to its last step, and the last step by itself (it is learned again on the phone)."""
    w = W(); x = w.step(5, 0)
    for m in (n.c1, n.c2, n.c3, n.c4, n.c5, n.c6): x = w.step(1, x, 0, cb(m))
    x = w.step(1, x, 0, conv(n.f, n.fn, True))
    for r in n.r: x = w.step(2, x, w.step(1, x, 0, conv(r.a, r.n, True)))
    net = w.bytes(); a = letters.encode(); t = n.h.weight.shape[1]
    return b'HSR1' + struct.pack('<III', len(a), len(net), t) + a + net + n.h.weight.detach().numpy()[:, :, 0, 0].astype(np.float16).tobytes() + n.h.bias.detach().numpy().astype(np.float16).tobytes()
def flat(l, act=0):
    """A linear step: a convolution that looks at one place."""
    act, w = weights(l.weight.detach().numpy(), act); return struct.pack('<12H', l.in_features, l.out_features, 1, 1, 1, 1, 0, 0, 1, 1, 0, act) + w + l.bias.detach().numpy().astype(np.float16).tobytes()
def even(l): a = lambda t: t.detach().numpy().astype(np.float16).tobytes(); return struct.pack('<H', l.weight.numel()) + a(l.weight) + a(l.bias)
def reader3(n, letters):
    """The reader of three views (nets.Reader3): its letters, the network up to its last step, and the last step by itself."""
    global SMALL; SMALL = os.environ.get('HALF') != '1'
    w = W(); x = w.step(5, 0); C = lambda m, a: w.step(1, a, 0, cb(m)); beside = lambda m, a: w.step(1, a, 0, conv(m.c, m.n, m.act))
    def res(m, a): return w.step(8, w.step(2, a, C(m.b, C(m.a, a))))
    x = res(n.r1, C(n.s3, C(n.s2, C(n.s1, x)))); x = res(n.r3, res(n.r2, C(n.s4, x))); x = w.step(1, x, 0, conv(n.f, n.fn, 1)); x = w.step(2, x, beside(n.pos, x))
    for b in n.b:
        x = w.step(2, x, beside(b.l, x)); x = w.step(2, x, w.step(10, w.step(9, x, 0, even(b.n1)), 0, struct.pack('<H', b.h), flat(b.qkv), flat(b.o)))
        x = w.step(2, x, w.step(1, w.step(1, w.step(9, x, 0, even(b.n2)), 0, flat(b.f1, 2)), 0, flat(b.f2)))
    w.step(9, x, 0, even(n.ln)); net = w.bytes(); a = letters.encode(); t = n.head.weight.shape[1]
    return b'HSR3' + struct.pack('<III', len(a), len(net), t) + a + net + n.head.weight.detach().numpy().astype(np.float16).tobytes() + n.head.bias.detach().numpy().astype(np.float16).tobytes()
def language(c):
    """The network of subtitles' language (words3.LM): native/rust/src/language.rs."""
    w = c['w']; a = lambda k: w[k].float().numpy().astype(np.float16).tobytes(); n, e = w['e.weight'].shape
    return b'HSL1' + struct.pack('<4I', n, e, c['h'], w['p.weight'].shape[0]) + b''.join(a(k) for k in ('e.weight', 'r.weight_ih_l0', 'r.weight_hh_l0', 'r.bias_ih_l0', 'r.bias_hh_l0', 'p.weight', 'p.bias', 'o.weight', 'o.bias'))
if __name__ == '__main__':
    c = torch.load(f"{os.environ.get('LETTERS', '.')}/{sys.argv[1]}.pt")
    if 'h' in c: b = language(c)
    elif 'cfg' in c:
        import recgen; from train3 import load; b = reader3(load(f"{os.environ.get('LETTERS', '.')}/{sys.argv[1]}.pt").eval(), recgen.CH)
    elif 't' in c:
        import recgen; from nets import Rec; n = Rec(len(recgen.CH) + 1, c['c'], c['t']); n.load_state_dict(c['w']); n.eval(); b = reader(n, recgen.CH)
    else:
        from nets import Net3; n = Net3(c['c']); n.load_state_dict(c['w']); n.eval(); b = letters(n)
    open(sys.argv[2], 'wb').write(b); print(sys.argv[2], len(b), 'bytes')
