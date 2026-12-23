"""words3.py OUT HIDDEN MINUTES: which letters follow which in subtitles ($LETTERS/lines.txt, by lines.py): a small recurrent network over letters.
Hamza, ة and ى are left to what is drawn: subtitles write them either way."""
import sys,os,time,math,mmap,random,numpy as np,torch,torch.nn as nn,torch.nn.functional as F,re
LET='ابتثجحخدذرزسشصضطظعغفقكلمنهويءؤئ'; SYM=[' ','0','L','.','،','؟','!','-','"']
CL=['<']+list(LET)+SYM; IX={c:i for i,c in enumerate(CL)}                   # 0: where a line begins and ends
T={**{c:c for c in LET},'أ':'ا','إ':'ا','آ':'ا','ى':'ي','ة':'ه',' ':' ','.':'.','…':'.','،':'،',',':'،','؛':'،','؟':'؟','?':'؟','!':'!','-':'-','"':'"','«':'"','»':'"','(':'"',')':'"',':':'.','*':'.','~':'-','/':'-','%':'0'}
for c in '0123456789٠١٢٣٤٥٦٧٨٩': T[c]='0'
def enc(t):
    o=[]
    for c in t.replace('\n',' '):
        d=T.get(c) or ('L' if c.isascii() and c.isalpha() else None)
        if d is None: continue
        if d in '0L. .-!' and o and CL[o[-1]]==d: continue                      # a run of dots, of figures, of foreign letters is one
        o.append(IX[d])
    return o
class LM(nn.Module):
    def __init__(s,h=384,e=48): super().__init__(); s.e=nn.Embedding(len(CL),e); s.r=nn.GRU(e,h,batch_first=True); s.p=nn.Linear(h,96); s.o=nn.Linear(96,len(CL)); s.h=h
    def forward(s,x): return s.o(F.relu(s.p(s.r(s.e(x))[0])))
def logp(m,texts):
    """natural logarithm of each text's probability"""
    E=[enc(t) for t in texts]; w=max(len(e) for e in E)+1; x=torch.zeros(len(E),w,dtype=torch.long); y=torch.full((len(E),w),-100)
    for i,e in enumerate(E): x[i,1:len(e)+1]=torch.tensor(e); y[i,:len(e)+1]=torch.tensor(e+[0])
    with torch.no_grad(): z=m(x).log_softmax(2)
    return (z.gather(2,y.clamp(min=0)[...,None])[...,0]*(y>=0)).sum(1).tolist()
if __name__=='__main__':
    out,h,minutes=sys.argv[1],int(sys.argv[2]),float(sys.argv[3]); torch.set_num_threads(int(os.environ.get('THREADS','4'))); torch.manual_seed(1)
    f=open(os.environ['LETTERS']+'/lines.txt','rb'); M=mmap.mmap(f.fileno(),0,access=mmap.ACCESS_READ); N=len(M); R=random.Random(1); B=256; W=56
    H=[enc(l) for l in open(os.environ['LETTERS']+'/held.txt',encoding='utf-8').read().split('\n')[:3000]]; H=[e for e in H if 1<len(e)<W]
    m=LM(h); o=torch.optim.AdamW(m.parameters(),2e-3,weight_decay=1e-4,betas=(.9,.99)); t0=time.time(); acc=[]
    def take(n):
        out=[]
        while len(out)<n:
            p=R.randrange(N-300000); q=M[p:p+300000].split(b'\n')[1:-1]
            for l in R.sample(q,min(len(q),400)):
                e=enc(l.decode('utf-8'))
                if 1<len(e)<W: out.append(e)
        return out[:n]
    def ten(E): x=torch.zeros(len(E),W,dtype=torch.long); y=torch.full((len(E),W),-100); [ (x[i].__setitem__(slice(1,len(e)+1),torch.tensor(e)),y[i].__setitem__(slice(0,len(e)+1),torch.tensor(e+[0]))) for i,e in enumerate(E)]; w=max(map(len,E))+1; return x[:,:w],y[:,:w]
    def held():
        m.eval(); s=n=0
        with torch.no_grad():
            for i in range(0,len(H),B): x,y=ten(H[i:i+B]); l=F.cross_entropy(m(x).flatten(0,1),y.flatten(),ignore_index=-100,reduction='sum'); s+=l.item(); n+=(y>=0).sum().item()
        m.train(); return s/n/math.log(2)
    pool=[]; i=0; told=0
    while time.time()-t0<minutes*60:
        i+=1; u=(time.time()-t0)/(minutes*60)
        if len(pool)<B: pool=sorted(take(B*32),key=len); pool=[pool[k:k+B] for k in range(0,len(pool),B)]; R.shuffle(pool); pool=[e for b in pool for e in b]
        E,pool=pool[:B],pool[B:]; x,y=ten(E)
        for g in o.param_groups: g['lr']=2.5e-3*min(1,i/200)*(.02+.98*.5*(1+math.cos(math.pi*u)))
        l=F.cross_entropy(m(x).flatten(0,1),y.flatten(),ignore_index=-100); o.zero_grad(); l.backward(); torch.nn.utils.clip_grad_norm_(m.parameters(),1.); o.step(); acc.append(l.item())
        if time.time()-told>240: told=time.time(); print('%6d %5.0f s  %.3f bits a letter; never seen: %.3f'%(i,time.time()-t0,np.mean(acc[-500:])/math.log(2),held()),flush=True)
    print('%d steps; never seen: %.3f bits a letter'%(i,held()),flush=True); torch.save({'w':m.state_dict(),'h':h},out)
