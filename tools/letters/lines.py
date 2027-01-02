"""lines.py < SUBTITLES: a corpus of subtitles' sentences (OPUS OpenSubtitles v2018, Arabic; opensubtitles.org), one to a line, with only the characters the
reader knows: $LETTERS/lines.txt to teach with, and one in two hundred, never taught, in held.txt."""
import re,sys,os,zlib
HOME=os.environ.get('LETTERS','.')
OK=set('ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي0123456789٠١٢٣٤٥٦٧٨٩ .,،؛:؟!-"()«»…~*/%\u064b\u064c\u064d\u064e\u064f\u0650\u0651\u0652')
MAP={'?':'؟',';':'؛','“':'"','”':'"','–':'-','—':'-','\u0640':'','ک':'ك','ی':'ي','ہ':'ه','ھ':'ه','\u00a0':' ','`':'','\u200f':'','\u200e':'','،':'،','{':'(','}':')','[':'(',']':')'}
T=str.maketrans(MAP); bad=re.compile('[^'+re.escape(''.join(OK))+']'); ar=re.compile('[\u0621-\u064a]'); n=k=0; seen=set()
o=open(HOME+'/lines.txt','w',encoding='utf-8'); h=open(HOME+'/held.txt','w',encoding='utf-8')
for b in sys.stdin.buffer:
    n+=1
    try: l=b.decode('utf-8').strip()
    except UnicodeDecodeError: continue
    l=re.sub(' +',' ',l.translate(T)).strip()
    if not 2<=len(l)<=90 or bad.search(l) or len(ar.findall(l))<.6*len(l.replace(' ','')): continue
    c=zlib.crc32(l.encode()); 
    if c in seen: continue
    seen.add(c); (h if c%200==0 else o).write(l+'\n'); k+=1
print(n,'lines,',k,'kept')
