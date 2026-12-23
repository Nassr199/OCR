"""rows3.py OUT N SEED: rows of subtitles as the reader (nets.Reader3) is shown them: the picture's own colours, the closer's page and the closed shapes'
page beside one another (48 high, letters 24 high, a quarter wider than they are), and what each row says. Open fonts, open pictures (sources.py);
the sentences are subtitles' own ($LETTERS/lines.txt, by lines.py), made-up words and cries. CLOSER: the app's closer.bin."""
import sys, os, json, time, re, mmap, struct, pickle, inspect, numpy as np, cv2, torch
import gen, gen2, recgen; from gen import R; from recreal import groups; from nets import Net3
torch.set_num_threads(1); cv2.setNumThreads(1); HALF = 'avx512_bf16' in open('/proc/cpuinfo').read()       # half precision where the processor has it
IDX = recgen.IDX; HT, TALL, SX, D2T = 48, 24, 1.25, 31
def closer(path):
    """The closer as the app has it (native/rust/src/net.rs): its steps in the order export.py wrote them."""
    b = open(path, 'rb').read(); at = 4; n, also = struct.unpack_from('<HH', b, at); at += 4 + 2 * also; got = []
    def conv():
        nonlocal at; v = struct.unpack_from('<12H', b, at); at += 24; ci, co, kh, kw = v[:4]; m = co * kh * kw * (1 if v[10] else ci)
        w = np.frombuffer(b, np.float16, m, at).astype(np.float32).reshape(co, -1, kh, kw); at += 2 * m; c = np.frombuffer(b, np.float16, co, at).astype(np.float32); at += 2 * co; got.append((torch.from_numpy(w.copy()), torch.from_numpy(c.copy())))
    for _ in range(n):
        k = struct.unpack_from('<HHH', b, at)[0]; at += 6
        for _ in range({1: 1, 7: 3}.get(k, 0)): conv()
    w = [g[0].shape[0] for g in got]; m = Net3((w[0], w[2], w[4], w[6])); order = [m.s1, m.e1, m.s2, m.e2, m.s3, m.e3, m.s4, m.m1, m.m2, m.g.w, m.g.a, m.g.b, m.m3, m.m4, m.l3, m.d3, m.l2, m.d2, m.l1, m.d1, m.h]; assert len(order) == len(got)
    with torch.no_grad():
        for q, (w, c) in zip(order, got):
            if hasattr(q, 'n'): q.c.weight.copy_(w); q.n.weight.fill_(1); q.n.bias.copy_(c); q.n.running_mean.zero_(); q.n.running_var.fill_(1 - q.n.eps)
            else: q.weight.copy_(w); q.bias.copy_(c)
    return m.eval().to(memory_format=torch.channels_last)
_f = open(gen.HOME + '/lines.txt', 'rb'); _m = mmap.mmap(_f.fileno(), 0, access=mmap.ACCESS_READ); _n = len(_m)
def sentence():
    """a line of a subtitle, or a part of one"""
    p=R.randrange(_n-400); a=_m.find(b'\n',p)+1; b=_m.find(b'\n',a); w=_m[a:b].decode('utf-8').split()
    n=R.choices([2,3,4,5,6,7,8,9],[8,12,16,18,16,12,10,8])[0]
    if len(w)>n: i=R.choice([0,0,0,len(w)-n,R.randrange(len(w)-n+1)]); w=w[i:i+n]
    return ' '.join(w)
KANA=['ا','ي','و','ي','و','كا','كي','كو','كي','كو','سا','شي','سو','سي','سو','تا','تشي','تسو','تي','تو','نا','ني','نو','ني','نو','ها','هي','فو','هي','هو','ما','مي','مو','مي','مو','يا','يو','يو','را','ري','رو','ري','رو','وا','ن','غا','غي','غو','غي','غو','زا','جي','زو','زي','زو','دا','دي','دو','با','بي','بو','بي','بو','جا','جو','جو','شا','شو','شو','كيو','ريو','ميو']
def foreign():
    """a Japanese name or cry in Arabic letters"""
    w=''.join(R.choice(KANA) for _ in range(R.choice([2,2,3,3,4,4,5]))); 
    if w[0] in 'اوي' and R.random()<.5: w=R.choice('أآإ')+w[1:]
    if R.random()<.35: i=R.randrange(len(w)); w=w[:i]+R.choice(['آ','آآ','اا','أ','ّ','وو','يي','آن'])+w[i:]
    if R.random()<.35: w+=R.choice(['-سان','-كن','-تشان','-ساما','-سينسي','-سنباي','-تشان',' سان',' تشان','-دون','-سما'])
    return w
def cry():
    w=R.choice(['ااه','اااه','آه','آآه','أوه','واو','هيي','هيه','لاا','نعم','ياا','غيا','كيا','يآي','هاه','أها','ههه','آي','إيه','هممم','اه','أأ','وآآ','غيآآ','هاي','يو','آسي','سي','يب','إي'])
    i=R.randrange(len(w)); return w[:i]+w[i]*R.choice([1,1,2,3,5])+w[i+1:]
def short():
    w=R.choice(gen.WORDS[:3000]); return w[0]+'-'+w if R.random()<.5 else w[0]+'-'+w[0]+'-'+w
STEM='لهذا لهذه لها لهم له لهن لهما لهنا لهذين لهؤلاء لهجة لهو لهفة لهيب لهما لهدف لهناك لهواء لهاتف'.split(); BARE='هذا هذه ها هم هو هن هما هنا هناك هؤلاء هيا هي هل هكذا هدف هواء هاتف'.split()     # told apart by a stem alone (lamheh.py)
def text(_=0):
    k=R.random()
    if k<.55: t=sentence()
    elif k<.88: t=recgen.text(); w=t.split(' '); t=' '.join(w[:R.choice([2,3,4,5,6,7,8])])
    else: t=' '.join(R.choice([foreign,foreign,cry,short,lambda:R.choice(gen.WORDS[:5000]),lambda:R.choice(gen.WORDS[:5000])])() for _ in range(R.choice([1,1,2,3,3,4,5])))
    if R.random()<.12: t=t.rstrip('.!؟،, ')+R.choice(['!','!!','...','..','؟','؟!',',','،','!؟','.'])
    if R.random()<.12: w=t.split(' '); i=R.randrange(len(w)+1); w.insert(i,R.choice(STEM if R.random()<.65 else BARE)); t=' '.join(w)
    if R.random()<.12:                                                          # a few words between quotation marks: leaning, they look like an «ا» or two
        w=t.split(' '); i=R.randrange(len(w)); j=min(len(w)-1,i+R.choice([0,0,1,2])); q=R.choice(['""','""','“”','”“','«»']); w[i]=q[0]+w[i]; w[j]+=q[1]; t=' '.join(w)
    if R.random()<.05:                                                          # one word put in marks, or with a letter for one that looks like it
        w=t.split(' '); i=R.randrange(len(w)); w[i]=recgen.twin(); t=' '.join(w)
    return t
gen.words=text; gen.H,gen.W=190,960
def over(f, *by):
    """A function of gen.py with some of its text changed."""
    s = inspect.getsource(f)
    for a, b in by: assert a in s, a; s = s.replace(a, b)
    exec(s, gen.__dict__)
over(gen.sample, ('[6, 66, 24, 4]', '[0, 34, 50, 16]'), ('np.log(24), np.log(62)', 'np.log(22), np.log(54)'))    # more rows in a picture
over(gen.line_masks, ("t = ''.join(c for c in words(", "ft = ['dlig'] if R.random() < .6 else None; t = ''.join(c for c in words("), ("direction='rtl', language='ar'", "direction='rtl', language='ar', features=ft"),
    ('if R.random() < 0.12:', 'if R.random() < (0.5 if HANDS.search(p) else 0.27):'), ('q = R.uniform(0.08, 0.25); M = np.float32([[1, q, 0], [0, 1, 0]]); nw = w + int(q * h) + 1',
    'q = R.uniform(0.06, 0.34) * (1 if R.random() < LEFT else -1); q = q * 1.5 if q > 0 else q; M = np.float32([[1, q, 0 if q > 0 else -q * h], [0, 1, 0]]); nw = w + int(abs(q) * h) + 1'), ('return m, s, st, k, t', 'm, s, k = otherhand(m, s, k, 2 * tall); return m, s, st, k, t'))    # leaning letters, to either side
# letters written one over another («تحـ», «مخـ», «لحـ», «نجـ»), as many a subtitle has them: few open fonts do, and some of them only when they are asked to (dlig);
# and letters as a hand writes them, which songs are often set in
STACKS=re.compile(r'amiri|mirza|rakkas|katibeh|fustat|arefruqaa|marhey|playpen',re.I); HANDS=re.compile(os.environ.get('HANDS') or 'marhey|playpen|lemonada|beiruti|gandom|tanha|nahid|mikhak|vibes',re.I); HAND=float(os.environ.get('HAND','.0')); _fonts=gen.fonts
def fonts():
    o=_fonts(); o+=[f for f in o if STACKS.search(f[0]) for _ in range(3)]; h=[f for f in o if HANDS.search(f[0])]
    return o+[f for f in h for _ in range(max(0,round(HAND*len(o)/max(1,len(h)))))]
gen.fonts=fonts
def otherhand(m,s,k,tall):
    """the same letters narrower or wider, and as another hand would draw them: bent a little here and there"""
    h,w=m.shape
    if R.random()<.3:
        w2=max(4,int(w*np.exp(R.uniform(np.log(.74),np.log(1.35))))); m,s,k=(cv2.resize(a,(w2,h),interpolation=cv2.INTER_AREA if w2<w else cv2.INTER_LINEAR) for a in (m,s,k)); w=w2
    if R.random()<.35:
        a=tall*R.uniform(.02,.075); g=R.uniform(.28,.8)*tall; n=(int(h/g)+3,int(w/g)+3); y,x=np.mgrid[0:h,0:w].astype(np.float32)
        d=[cv2.resize(np.random.normal(0,a,n).astype(np.float32),(w,h),interpolation=cv2.INTER_CUBIC) for _ in (0,1)]; m,s,k=(cv2.remap(q,x+d[0],y+d[1],cv2.INTER_LINEAR,borderValue=0) for q in (m,s,k))
    return m,s,k
gen.otherhand=otherhand
gen.HANDS=HANDS; gen.LEFT=float(os.environ.get('LEFT','.33'))    # how many of the rows that lean, lean to the left
_alike=gen.alike; SPOTS=float(os.environ.get('SPOTS','.25'))
def alike(img,base,edge,tall,at):
    """...and spots of the scene where a letter's dots could be: as large and as bright, with an edge of their own or none"""
    _alike(img,base,edge,tall,at); h,w=at.shape; ys,xs=np.where(at>.5)
    if not len(ys) or R.random()>=SPOTS: return
    near=lambda c,d:[int(np.clip(v+R.gauss(0,d),0,255)) for v in c]
    for _ in range(R.choice([1,1,2,3,4])):
        i=R.randrange(len(ys)); x,y=xs[i],ys[i]; up=R.random()<.62; k=y
        while 0<=k<h and at[k,x]>.5: k+=-1 if up else 1
        r=tall*R.uniform(.045,.13); q=(int((x+R.gauss(0,.1)*tall)*16),int((k+(-1 if up else 1)*(r+tall*R.uniform(.0,.3)))*16)); s=(max(8,int(r*16)),max(8,int(r*R.uniform(.55,1.2)*16))); g=R.randint(0,180); m=R.random()
        if m<.6: e=max(1,tall*R.uniform(.03,.1)); cv2.ellipse(img,q,(s[0]+int(e*16),s[1]+int(e*16)),g,0,360,near(edge,30) if m<.42 else gen.colour(R.choice(['dark','black','bright'])),-1,cv2.LINE_AA,4)
        cv2.ellipse(img,q,s,g,0,360,near(base,22),-1,cv2.LINE_AA,4)
gen.alike=alike
_pool=[]
def bgcrop(h,w):
    """a part of an open picture; the pictures are held a while (reading one costs more than all the rest)"""
    if len(_pool)<60 or R.random()<.06:
        a=cv2.imread(R.choice(gen.BG)); 
        if max(a.shape[:2])>1700: f=1700/max(a.shape[:2]); a=cv2.resize(a,None,fx=f,fy=f,interpolation=cv2.INTER_AREA)
        if len(_pool)<60: _pool.append(a)
        else: _pool[R.randrange(60)]=a
    a=R.choice(_pool); z=np.exp(R.uniform(np.log(.5),np.log(3.2))); ch,cw=min(a.shape[0],max(8,int(h*z))),min(a.shape[1],max(8,int(w*z))); y,x=R.randint(0,a.shape[0]-ch),R.randint(0,a.shape[1]-cw)
    c=cv2.resize(a[y:y+ch,x:x+cw],(w,h),interpolation=cv2.INTER_AREA if z>1 else cv2.INTER_LINEAR)
    if R.random()<.5: c=c[:,::-1].copy()
    if R.random()<.1: c=c[::-1].copy()
    if R.random()<.25: c=np.clip(c.astype(np.float32)*R.uniform(.4,1.5)+R.uniform(-40,40),0,255).astype(np.uint8)
    if R.random()<.12: c=c[...,R.sample([0,1,2],3)].copy()
    return c
gen.bgcrop=bgcrop
def view(img,F,O,spin=None):
    u,v,w=gen2.turn(F,O,spin); O=np.float32(O); return cv2.transform(img,np.float32([[*(u*85),85-85*float(u@O)],[*v,128-float(v@O)],[*w,128-float(w@O)]]))
E3=np.ones((3,3),np.uint8)
def closed(img,G,Y,tall):
    """what closed shapes in the line's colours leave of it: letters whose outline is broken run into the scene and are lost, spots of the scene stay"""
    out=np.zeros(Y.shape,np.float32); lo=R.uniform(.38,.62); off=R.uniform(26,60)
    for F,E in G:
        v=view(img,F,E).astype(np.int16); p=(v[...,0]-85)/85.; on=(p>lo)&(np.abs(v[...,1]-128)<off)&(np.abs(v[...,2]-128)<off)&(p<1.9)
        n,lab,st,ce=cv2.connectedComponentsWithStats(on.astype(np.uint8),connectivity=4); x,y,w,h,a=st.T; H_,W_=on.shape
        keep=(a>=max(3,tall*tall/260))&(h<=2.3*tall)&(w<=7*tall)&~((h>1.6*tall)&(a>.6*w*h))&(x>0)&(y>0)&(x+w<W_)&(y+h<H_); keep[0]=False
        L=np.where(keep&(a*20>=tall*tall))[0]
        if len(L)==0: continue
        near=np.zeros(on.shape,np.uint8); g=tall*.6
        for i in L[:400]: near[int(max(0,y[i]-g)):int(y[i]+h[i]+g)+1,int(max(0,x[i]-g)):int(x[i]+w[i]+g)+1]=1
        m=keep&(near[np.clip(ce[:,1],0,H_-1).astype(int),np.clip(ce[:,0],0,W_-1).astype(int)]>0)
        q=m[lab]; s=np.clip((p-lo)*R.uniform(2,4)+.5,0,1); out=np.maximum(out,np.where(cv2.dilate(q.astype(np.uint8),E3)>0,s,0))
    return out
def rowsof(t,tall):
    """rows of a page by its letters, as the app finds them: (y0, y1, x0, x1, tallest)"""
    n,lab,st,_=cv2.connectedComponentsWithStats((t>.55).astype(np.uint8),connectivity=4); L=[st[i] for i in range(1,n) if st[i][4]*20>=tall*tall and st[i][3]<=2.4*tall]
    if not L: return []
    L.sort(key=lambda b:b[1]); o=[]
    for x,y,w,h,a in L:
        if o and y<=o[-1][1]: r=o[-1]; r[1]=max(r[1],y+h); r[2]=min(r[2],x); r[3]=max(r[3],x+w); r[4].append((h,a))
        else: o.append([y,y+h,x,x+w,[(h,a)]])
    for r in o:
        q=sorted(r[4],reverse=True); k=sum(a for _,a in q)/4
        for h,a in q:
            r[4]=h; k-=a
            if k<=0: break
    return o
def warp(a,z,x0,cy,w,edge):
    M=np.float32([[z*SX,0,-x0*z*SX],[0,z,HT/2-cy*z]]); a=cv2.GaussianBlur(a,(0,0),.42/z) if z<.8 else a
    return cv2.warpAffine(a,M,(w,HT),flags=cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE if edge is None else cv2.BORDER_CONSTANT,borderValue=0 if edge is None else edge)
def one(net):
    img,Y,O,K,C,kind,style,tall,L=gen.sample(True)
    L=[l for l in L if l[5]]                                                    # (a row the edge cuts is a part of the scene)
    if not L: return []
    ys=sorted(L,key=lambda l:l[2])
    if any(a[4]-b[2]>.25*tall for a,b in zip(ys,ys[1:])): ys=ys[:1] if R.random()<.5 else ys[-1:]
    if R.random()<.10:                                                          # a line drawn at an angle
        M=cv2.getRotationMatrix2D((gen.W/2,gen.H/2),R.uniform(-3.2,3.2),1); f=lambda a,b:cv2.warpAffine(a,M,(gen.W,gen.H),flags=cv2.INTER_LINEAR,borderMode=b)
        img=f(img,cv2.BORDER_REFLECT); Y=f(Y,cv2.BORDER_CONSTANT); O=f(O,cv2.BORDER_CONSTANT); C=cv2.warpAffine(C,M,(gen.W,gen.H),flags=cv2.INTER_NEAREST,borderMode=cv2.BORDER_REPLICATE)
    G=groups(img,Y,O,C,kind)
    if not G: return []
    z=D2T*R.uniform(.85,1.2)/tall; sm=lambda a:cv2.resize(a,None,fx=z,fy=z,interpolation=cv2.INTER_AREA if z<1 else cv2.INTER_CUBIC); im=sm(img); h,w=im.shape[:2]
    x=np.stack([view(im,F,E,R.uniform(0,6.283)) for F,E in G]); x=np.pad(x,((0,0),(16,16+(-h)%16),(16,16+(-w)%16),(0,0)),mode='edge'); x=((torch.from_numpy(x).permute(0,3,1,2).float()/255-.5)*4).to(memory_format=torch.channels_last)
    with torch.no_grad(),torch.autocast('cpu',dtype=torch.bfloat16,enabled=HALF): q=net(x).float().softmax(1)
    t=(q[:,0]+q[:,1]).max(0)[0].numpy()[16:16+h,16:16+w]; T=tall*z; yy=sm(Y); got=t[yy>200].mean() if (yy>200).any() else 0
    if got<.42: return []                                                       # hardly anyone could read this
    P=np.clip((t*255-90)/125,0,1).astype(np.float32); S=closed(im,G,yy,T); rs=[r for r in rowsof(P,T) if (r[3]-r[2])>.3*T]; out=[]
    for l in ys:
        y=recgen.label(re.sub(' +',' ',l[0]).strip())
        if not y or not all(c in IDX for c in y): continue
        my=(l[2]+l[4])/2*z; r=min(rs,key=lambda r:abs((r[0]+r[1])/2-my),default=None)
        # where the app would find the row: by its letters; else (it saw little of it) by where it was drawn
        a=np.where((yy[int(max(0,l[2]*z)):int(l[4]*z)+1,int(max(0,l[1]*z)):int(l[3]*z)+1]>128).any(1))[0]; b=np.where((yy[int(max(0,l[2]*z)):int(l[4]*z)+1,int(max(0,l[1]*z)):int(l[3]*z)+1]>128).any(0))[0]
        if len(a)==0: continue
        y0,y1=int(max(0,l[2]*z))+a[0],int(max(0,l[2]*z))+a[-1]+1; x0,x1=int(max(0,l[1]*z))+b[0],int(max(0,l[1]*z))+b[-1]+1; th=T
        if r is not None and min(r[1],y1)-max(r[0],y0)>.6*(y1-y0) and r[1]-r[0]<1.5*(y1-y0): y0,y1=(y0+r[0])/2,(y1+r[1])/2; th=float(np.clip(r[4],.7*T,1.35*T)); x0=min(x0,r[2]) if r[2]>x0-3*T else x0; x1=max(x1,r[3]) if r[3]<x1+3*T else x1
        k=TALL/th*R.uniform(.86,1.14); m0=R.uniform(.15,.9)*th; m1=R.uniform(.15,.9)*th; x0-=m0; W=int(round((x1+m1-x0)*k*SX)); cy=(y0+y1)/2+R.uniform(-.09,.09)*th
        if W<16 or W>1100 or len(y)*1.12>W/4: continue
        o=warp(im[...,::-1],k,x0,cy,W,None); n=255-(warp(P,k,x0,cy,W,0)*255).round().astype(np.uint8); c=255-(warp(S,k,x0,cy,W,0)*255).round().astype(np.uint8)
        out.append((np.dstack([o,n,c]),y,round(float(got),2),style))
    return out
def pack(a): return cv2.imencode('.jpg',a[...,:3],[cv2.IMWRITE_JPEG_QUALITY,96])[1].tobytes(),cv2.imencode('.png',np.vstack([a[...,3],a[...,4]]),[cv2.IMWRITE_PNG_COMPRESSION,3])[1].tobytes()
def unpack(j,p): o=cv2.imdecode(np.frombuffer(j,np.uint8),1); q=cv2.imdecode(np.frombuffer(p,np.uint8),0); return np.dstack([o,q[:HT],q[HT:]])
if __name__=='__main__':
    out,n,seed=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); gen.init(seed); net=closer(os.environ['CLOSER']); X=[];t=time.time();bad=tried=0
    while len(X)<n:
        tried+=1
        try: X+=one(net) if out=='show' else [(*pack(a),y,a.shape[1]) for a,y,_,_ in one(net)]
        except Exception as e:
            bad+=1
            if bad<4: import traceback; traceback.print_exc()
    print(f'{len(X)} rows of {tried} pictures, {bad} failed, {time.time()-t:.0f} s',flush=True)
    if out=='show':
        o=[]
        for a,y,g,s in X[:30]:
            v=np.vstack([a[...,:3],np.repeat(a[...,3:4],3,2),np.repeat(a[...,4:5],3,2)])[:,:640]; o.append(cv2.copyMakeBorder(v,0,3,0,643-v.shape[1],cv2.BORDER_CONSTANT,value=(80,80,80))); print(y,g,s)
        cv2.imwrite('/tmp/g5.png',np.hstack([np.vstack(o[:10]),np.vstack(o[10:20]),np.vstack(o[20:30])]))
    else:
        pickle.dump(X,open(out+'.tmp','wb')); os.replace(out+'.tmp',out)
