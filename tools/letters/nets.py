"""The three networks: Net3 tells for every pixel of a picture whether it is a letter (the finder and the closer), Rec reads a row of a page."""
import torch, torch.nn as nn, torch.nn.functional as F
class CB(nn.Module):
    """Convolution, normalisation, ReLU."""
    def __init__(s, a, b, k=3, st=1, d=1, act=True):
        super().__init__(); s.c = nn.Conv2d(a, b, k, st, d * (k // 2), dilation=d, bias=False); s.n = nn.BatchNorm2d(b); s.act = act
    def forward(s, x): x = s.n(s.c(x)); return F.relu(x) if s.act else x
class All(nn.Module):
    """What the whole picture has where it looks most like a line of letters, told to every place of it: the line's own look."""
    def __init__(s, c):
        super().__init__(); s.w = nn.Conv2d(c, 1, 1); s.a = nn.Conv2d(c, c, 1); s.b = nn.Conv2d(c, c, 1)
    def forward(s, x):
        w = s.w(x).flatten(2).float().softmax(2).to(x.dtype); g = torch.einsum('bchw,bkhw->bck', x, w.view(x.shape[0], 1, *x.shape[2:]))[..., None]
        return x + s.b(F.relu(s.a(g)))
class Net3(nn.Module):
    """For every pixel: a letter, tashkeel, the outline or the scene. No colour is given to it: it goes by what stands next to what.
    Four pixels are taken together (their twelve values), and given back as four."""
    def __init__(s, c=(16, 48, 80, 96), out=4):
        super().__init__(); a, b, d, e = c
        s.s1 = CB(12, a); s.e1 = CB(a, a)
        s.s2 = CB(a, b, 3, 2); s.e2 = CB(b, b)
        s.s3 = CB(b, d, 3, 2); s.e3 = CB(d, d)
        s.s4 = CB(d, e, 3, 2); s.m1 = CB(e, e); s.m2 = CB(e, e, d=2); s.g = All(e); s.m3 = CB(e, e, d=4); s.m4 = CB(e, e)
        s.l3 = CB(e, d, 1); s.d3 = CB(d, d)
        s.l2 = CB(d, b, 1); s.d2 = CB(b, b)
        s.l1 = CB(b, a, 1); s.d1 = CB(a, a)
        s.h = nn.Conv2d(2 * a, out * 4, 3, 1, 1)
    def forward(s, x):
        z = s.s1(F.pixel_unshuffle(x, 2)); a = s.e1(z); b = s.e2(s.s2(a)); d = s.e3(s.s3(b)); e = s.s4(d); e = e + s.m1(e); e = e + s.m2(e); e = s.g(e); e = e + s.m3(e); e = e + s.m4(e)
        up = lambda t: F.interpolate(t, scale_factor=2, mode='nearest')
        d = s.d3(d + up(s.l3(e))); b = s.d2(b + up(s.l2(d))); a = s.d1(a + up(s.l1(b)))
        return F.pixel_shuffle(s.h(torch.cat([z, a], 1)), 2)
class Along(nn.Module):
    """A look along the line, added to what was seen."""
    def __init__(s, c, d): super().__init__(); s.a = nn.Conv2d(c, c, (1, 5), padding=(0, 2 * d), dilation=(1, d), bias=False); s.n = nn.BatchNorm2d(c)
    def forward(s, x): return x + F.relu(s.n(s.a(x)))
class Rec(nn.Module):
    """A row of the page, 56 high, read from right to left: for every second column of it, the letter that ends there."""
    def __init__(s, n, c=(32, 48, 64), t=160, dil=(1, 2, 4, 1, 2, 4)):
        super().__init__(); a, b, d = c
        s.c1 = CB(4, a); s.c2 = CB(a, a); s.c3 = CB(a, b, 3, (2, 1)); s.c4 = CB(b, b); s.c5 = CB(b, d, 3, (2, 1)); s.c6 = CB(d, d)
        s.f = nn.Conv2d(d, t, (7, 3), padding=(0, 1), bias=False); s.fn = nn.BatchNorm2d(t)
        s.r = nn.Sequential(*[Along(t, x) for x in dil]); s.drop = nn.Dropout(.1); s.h = nn.Conv2d(t, n, 1)
    def feats(s, x):
        x = s.c2(s.c1(F.pixel_unshuffle(x, 2))); x = s.c4(s.c3(x)); x = s.c6(s.c5(x)); return s.r(F.relu(s.fn(s.f(x))))
    def forward(s, x): return s.h(s.drop(s.feats(x))).squeeze(2).flip(2)          # B × classes × T, the right end first
class Res(nn.Module):
    """Two looks around every place, added to what is there."""
    def __init__(s, c): super().__init__(); s.a = CB(c, c); s.b = CB(c, c, act=False)
    def forward(s, x): return F.relu(x + s.b(s.a(x)))
class Beside(nn.Module):
    """A look along the row, no height left."""
    def __init__(s, c, k, act): super().__init__(); s.c = nn.Conv2d(c, c, (1, k), padding=(0, k // 2), bias=False); s.n = nn.BatchNorm2d(c); s.act = act
    def forward(s, x): x = s.n(s.c(x)); return F.relu(x) if s.act else x
class Around(nn.Module):
    """Every place of the row looks at its neighbours, and then at all the others."""
    def __init__(s, d, h, m=2, drop=.05):
        super().__init__(); s.l = Beside(d, 5, True); s.n1 = nn.LayerNorm(d); s.qkv = nn.Linear(d, 3 * d); s.o = nn.Linear(d, d); s.n2 = nn.LayerNorm(d); s.f1 = nn.Linear(d, m * d); s.f2 = nn.Linear(m * d, d); s.h = h; s.drop = nn.Dropout(drop)
    def forward(s, x):                                                          # B × d × 1 × T
        x = x + s.l(x); B, D, _, T = x.shape; y = x.squeeze(2).transpose(1, 2); q, k, v = s.qkv(s.n1(y)).view(B, T, 3, s.h, D // s.h).permute(2, 0, 3, 1, 4)
        y = y + s.drop(s.o(F.scaled_dot_product_attention(q, k, v).transpose(1, 2).reshape(B, T, D))); y = y + s.drop(s.f2(F.silu(s.f1(s.n2(y))))); return y.transpose(1, 2).unsqueeze(2)
class Reader3(nn.Module):
    """A row of a subtitle in three views at once — the picture in its own colours, the closer's page, the closed shapes' page —, 48 high:
    for every fourth column the letter that ends there, from the left."""
    def __init__(s, n, c=(40, 80, 144, 256), depth=3, heads=8, planes=5):
        super().__init__(); a, b, d, t = c; s.cfg = (tuple(c), depth, heads, planes)
        s.s1 = CB(4 * planes, a); s.s2 = CB(a, a); s.s3 = CB(a, b, 3, (2, 1)); s.r1 = Res(b); s.s4 = CB(b, d, 3, 2); s.r2 = Res(d); s.r3 = Res(d)
        s.f = nn.Conv2d(d, t, (6, 3), padding=(0, 1), bias=False); s.fn = nn.BatchNorm2d(t); s.pos = Beside(t, 9, False); s.b = nn.ModuleList([Around(t, heads) for _ in range(depth)]); s.ln = nn.LayerNorm(t); s.head = nn.Linear(t, n)
    def trunk(s, x): x = s.s2(s.s1(F.pixel_unshuffle(x, 2))); x = s.r1(s.s3(x)); return F.relu(s.fn(s.f(s.r3(s.r2(s.s4(x))))))
    def rest(s, x, first=False):
        x = x + s.pos(x); out = lambda x: s.ln(x.squeeze(2).transpose(1, 2)); mid = None
        for i, b in enumerate(s.b):
            x = b(x)
            if first and i == 0: mid = s.head(out(x))
        return (out(x), mid) if first else out(x)
    def feats(s, x): return s.rest(s.trunk(x))
    def forward(s, x, first=False):
        """[first]: with what the first look along the row says by itself, which is asked for too while it learns."""
        if not first: return s.head(s.feats(x))
        y, mid = s.rest(s.trunk(x), True); return s.head(y), mid
def macs(net, h=160, w=640):
    t = [0]
    def hook(m, i, o): t[0] += m.weight.numel() * o.shape[2] * o.shape[3]
    hs = [m.register_forward_hook(hook) for m in net.modules() if isinstance(m, nn.Conv2d)]
    with torch.no_grad(): net(torch.zeros(1, 3, h, w))
    for x in hs: x.remove()
    return t[0] / (h * w), sum(p.numel() for p in net.parameters())
