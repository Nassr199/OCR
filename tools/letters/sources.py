"""sources.py: the open fonts, pictures and words the networks are taught with, fetched into $LETTERS (fonts/, bg/, bgm/, ar_50k.txt).

Fonts: the Arabic families of Google Fonts (OFL); Saber Rastikerdar's (OFL, or public domain); Mikhak by Amin Abedi (OFL). Those of KACST, Arabeyes, FarsiWeb and DejaVu come with Debian's packages
fonts-kacst, fonts-kacst-one, fonts-arabeyes, fonts-farsiweb, fonts-dejavu, and are taken from /usr/share/fonts.
Pictures: GPT_Storybook_Anime_Style_Images and GPT_Watercolor_Anime_Style_Images (Apache-2.0), Pepper&Carrot by David Revoy
(CC BY 4.0). Frames of the Blender Foundation's films (CC BY; Elephants Dream, Sintel, Tears of Steel, Caminandes) go into
bgm/ by hand: ffmpeg -i FILM -vf fps=1/3,scale=-2:'min(1080,ih)' bgm/NAME_%04d.jpg
Words: FrequencyWords' Arabic list (CC BY-SA 4.0)."""
import urllib.request, json, os, random, re, concurrent.futures as cf, numpy as np, cv2
HOME = os.environ.get('LETTERS', '.'); HF = 'https://huggingface.co/datasets/'
for d in ('fonts', 'bg', 'bgm'): os.makedirs(f'{HOME}/{d}', exist_ok=True)
def get(u, t=180):
    for _ in range(3):
        try: return urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0'}), timeout=t).read()
        except Exception: pass
    return None
def keep(b, name):
    a = cv2.imdecode(np.frombuffer(b, np.uint8), cv2.IMREAD_COLOR) if b else None
    if a is None: return 0
    k = min(1, 1440 / max(a.shape[:2]))
    if k < 1: a = cv2.resize(a, None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
    cv2.imwrite(f'{HOME}/bg/{name}.jpg', a, [cv2.IMWRITE_JPEG_QUALITY, 95]); return 1
def hugging(repo, tag, n, first=0):
    t = json.loads(get(f'https://huggingface.co/api/datasets/{repo}/tree/main?recursive=true')); f = sorted(x['path'] for x in t if x['path'].endswith('.png')); random.Random(1).shuffle(f)
    with cf.ThreadPoolExecutor(8) as ex: print(repo, sum(ex.map(lambda q: keep(get(HF + repo + '/resolve/main/' + urllib.request.quote(q[1])), f'{tag}_{first + q[0]:04d}'), enumerate(f[first:first + n]))), flush=True)
def carrot(n):
    B = 'https://www.peppercarrot.com/0_sources/'; P = []
    for e in (x for x in re.findall(r'href="([^"]+)"', get(B).decode(errors='replace')) if re.match(r'(new-)?ep\d+', x)):
        h = get(B + e + 'low-res/gfx-only/')
        if h: P += [B + e + 'low-res/gfx-only/' + x for x in re.findall(r'href="([^"]+\.(?:jpg|png))"', h.decode(errors='replace'))]
    P = [p for p in P if not re.search(r'P00|_cover', p)]
    with cf.ThreadPoolExecutor(6) as ex: print('Pepper&Carrot', sum(ex.map(lambda q: keep(get(q[1]), f'pc_{q[0]:04d}'), enumerate(P[:n]))), flush=True)
FAMILIES = '''amiri amiriquran scheherazadenew notonaskharabic notosansarabic notokufiarabic cairo tajawal almarai changa elmessiri lateef harmattan reemkufi reemkufifun mada markazitext lemonada arefruqaa katibeh rakkas mirza jomhuria lalezar baloobhaijaan2 vazirmatn ibmplexsansarabic readexpro alexandria gulzar marhey qahiri kufam rubik handjet notonastaliqurdu alkalami ruwudu vibes playpensansarabic beiruti zain badeendisplay fustat notonaskharabicui changaone lexendgiga mirza tajawal awaminastaliq kanun cairoplay oi sahel solway estedad alansans alyamama cascadiacode firjar googlesans parastoo'''.split()
MORE = '''samim-font/master/dist/Samim samim-font/master/dist/Samim-Bold shabnam-font/master/dist/Shabnam-Bold gandom-font/master/dist/Gandom tanha-font/master/dist/Tanha nahid-font/master/dist/Nahid parastoo-font/master/dist/Parastoo parastoo-font/master/dist/Parastoo-Bold sahel-font/master/dist/Sahel sahel-font/master/dist/Sahel-Bold'''.split()
def more():
    for u in MORE:
        d = get(f'https://raw.githubusercontent.com/rastikerdar/{u}.ttf')
        if d: open(f'{HOME}/fonts/{u.rsplit("/", 1)[1]}.ttf', 'wb').write(d)
    # (as the package registry has it, @fontsource-variable/mikhak: a woff2, which fontTools reads with brotli at hand)
    d = get('https://cdn.jsdelivr.net/npm/@fontsource-variable/mikhak@5.2.1/files/mikhak-arabic-wght-normal.woff2')
    if d: import io; from fontTools.ttLib import TTFont; f = TTFont(io.BytesIO(d)); f.flavor = None; f.save(f'{HOME}/fonts/Mikhak[wght].ttf')
def family(n):
    B = 'https://raw.githubusercontent.com/google/fonts/main/ofl/'; m = get(f'{B}{n}/METADATA.pb')
    for f in [f for f in re.findall(r'filename: "([^"]+)"', m.decode()) if not re.search(r'(Thin|ExtraLight|Italic)', f)][:4] if m else []:
        d = get(B + f'{n}/' + urllib.request.quote(f))
        if d: open(f'{HOME}/fonts/{n}__{f.replace("/", "_")}', 'wb').write(d)
if __name__ == '__main__':
    with cf.ThreadPoolExecutor(8) as ex: list(ex.map(family, FAMILIES))
    more()
    hugging('neonforestmist/GPT_Storybook_Anime_Style_Images', 'sb', 960); hugging('neonforestmist/GPT_Watercolor_Anime_Style_Images', 'wc', 150); carrot(420)
    for n in ('50k', 'full'): open(f'{HOME}/ar_{n}.txt', 'wb').write(get(f'https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/ar/ar_{n}.txt', 900))
