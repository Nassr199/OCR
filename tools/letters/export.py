"""export.py NAME OUT: a trained network as the app reads it (native/rust/src/net.rs): its steps, the normalisation folded into the weights, half precision."""
import sys, os, struct, torch, numpy as np
class W:
    def __init__(s): s.o = []; s.n = 0
    def step(s, kind, a, b=0, *convs):
        s.o.append(struct.pack('<HHH', kind, a, b) + b''.join(convs)); s.n += 1; return s.n
    def bytes(s, also=()): return b'HSN1' + struct.pack('<HH', s.n, len(also)) + struct.pack('<%dH' % len(also), *also) + b''.join(s.o)
def conv(c, n=None, relu=False):
    w = c.weight.detach().double(); b = c.bias.detach().double() if c.bias is not None else torch.zeros(w.shape[0], dtype=torch.double)
    if n is not None: g = n.weight.detach().double() / (n.running_var.double() + n.eps).sqrt(); w = w * g[:, None, None, None]; b = b * g + n.bias.detach().double() - n.running_mean.double() * g
    apart = c.groups > 1; assert not apart or c.groups == c.in_channels == c.out_channels
    return struct.pack('<12H', c.in_channels, c.out_channels, *c.kernel_size, *c.stride, *c.padding, *c.dilation, int(apart), int(relu)) + w.numpy().astype(np.float16).tobytes() + b.numpy().astype(np.float16).tobytes()
def cb(m): return conv(m.c, m.n, m.act)
def letters(n):
    w = W(); C = lambda m, a: w.step(1, a, 0, cb(m))
    z = C(n.s1, w.step(5, 0)); a = C(n.e1, z); b = C(n.e2, C(n.s2, a)); d = C(n.e3, C(n.s3, b)); e = C(n.s4, d)
    e = w.step(2, e, C(n.m1, e)); e = w.step(2, e, C(n.m2, e)); e = w.step(7, e, 0, conv(n.g.w), conv(n.g.a, relu=True), conv(n.g.b)); e = w.step(2, e, C(n.m3, e)); e = w.step(2, e, C(n.m4, e))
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
if __name__ == '__main__':
    c = torch.load(f"{os.environ.get('LETTERS', '.')}/{sys.argv[1]}.pt")
    if 't' in c:
        import recgen; from nets import Rec; n = Rec(len(recgen.CH) + 1, c['c'], c['t']); n.load_state_dict(c['w']); n.eval(); b = reader(n, recgen.CH)
    else:
        from nets import Net3; n = Net3(c['c']); n.load_state_dict(c['w']); n.eval(); b = letters(n)
    open(sys.argv[2], 'wb').write(b); print(sys.argv[2], len(b), 'bytes')
