"""The published APK itself (R8-optimised, signed for release), used by touch as a person uses it.

Installs releases/latest on the emulator, walks through a first extraction — a clip with a second character's lines at the
top (bench/rust/regions.ass), two regions, Google Lens — and compares the SRT it saves with the subtitles burnt in.
Writes shots/release.txt and a picture of every step. Nothing here is released; run by mpv-check.yml on "[released]".
"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = 'com.abdulrahman.hardsubocr'
CLIP, FOLDER = 'clip_regions.mp4', '/sdcard/Documents/HS'
os.makedirs('shots', exist_ok=True)
log = open('shots/release.txt', 'w', encoding='utf-8')
count = 0


def adb(*a, t=90):
    try:
        return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout
    except subprocess.TimeoutExpired:
        return b''


def note(s):
    print(s, flush=True)
    log.write(s + '\n')
    log.flush()


def shot(name):
    global count
    count += 1
    with open('shots/rel_%02d_%s.png' % (count, name), 'wb') as f:
        f.write(adb('exec-out', 'screencap', '-p'))


def nodes():
    """(text, description, x, y) of everything on the screen that has a name."""
    for _ in range(5):
        if b'dumped to' in adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml'):
            try:
                root = ET.fromstring(adb('exec-out', 'cat', '/sdcard/u.xml').decode('utf-8', 'replace'))
            except ET.ParseError:
                time.sleep(1)
                continue
            out = []
            for e in root.iter('node'):
                b = [int(v) for v in re.findall(r'-?\d+', e.get('bounds') or '')]
                if len(b) == 4 and (e.get('text') or e.get('content-desc')):
                    out.append((e.get('text') or '', e.get('content-desc') or '', (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
            return out
        time.sleep(1.5)
    return []


def at(names, all_nodes):
    for whole in (True, False):
        for name in names:
            for t, d, x, y in all_nodes:
                if (t == name or d == name) if whole else (name in t or name in d):
                    return x, y, t or d
    return None


def tap(*names, scroll=True, wait=3.0, tries=6, bottom=2060):
    for k in range(tries):
        seen = nodes()
        p = at(names, seen)
        if p and 90 < p[1] < bottom:
            adb('shell', 'input', 'tap', str(p[0]), str(p[1]))
            note('tapped «%s» at %d,%d' % (p[2].replace('\n', ' ')[:60], p[0], p[1]))
            time.sleep(wait)
            return True
        if not scroll:
            time.sleep(1.5)
            continue
        down = p is not None and p[1] <= 90
        adb('shell', 'input', 'swipe', '540', '900' if down else '1500', '540', '1500' if down else '900', '400')
        time.sleep(1.2)
    note('NOT FOUND: %s; on the screen: %s' % (' / '.join(names), ' | '.join((t or d).replace('\n', ' ')[:30] for t, d, _, _ in nodes())[:900]))
    shot('not_found')
    return False


def files():
    return [f for f in adb('shell', 'find', FOLDER, '-type', 'f').decode('utf-8', 'replace').split('\n') if f.strip()]


def ms(s):
    h, m, x = s.replace(',', '.').split(':')
    return round(((int(h) * 60 + int(m)) * 60 + float(x)) * 1000)


def letters(s):
    return re.sub(r'[^\u0621-\u063a\u0641-\u064a]', '', s)


def version():
    return ' '.join(re.findall(r'version(?:Name|Code)=\S+', adb('shell', 'dumpsys', 'package', PKG).decode()))


def start(label, most=150):
    """Starts the app from nothing; how long until its first window is drawn, and until its first screen can be read."""
    adb('shell', 'am', 'force-stop', PKG)
    time.sleep(2)
    adb('shell', 'log', '-t', 'RELCHECK', 'start ' + label.replace(' ', '_'))
    began = time.time()
    said = adb('shell', 'am', 'start', '-W', '-n', PKG + '/.ui.MainActivity', t=180).decode()
    drawn = time.time() - began
    shot('start')
    names = []
    while time.time() - began < most:
        names = nodes()
        if at(['لاحقًا', 'إعداد الاستخراج', 'اختيار مجلد', 'اختيار فيديو'], names):
            break
        time.sleep(1)
    ready = time.time() - began
    alive = adb('shell', 'pidof', PKG).decode().strip()
    note('%s [%s]: %s; window after %.1f s, screen after %.1f s, process %s' % (label, version(), ' '.join(re.findall(r'(?:Status|LaunchState|TotalTime): \S+', said)), drawn, ready, alive or 'GONE'))
    note('  on the screen: ' + ' | '.join((t or d).replace('\n', ' ')[:36] for t, d, _, _ in names)[:500])
    shot('screen')


adb('shell', 'mkdir', '-p', FOLDER)
adb('push', CLIP, '/sdcard/Download/' + CLIP, t=300)
adb('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file:///sdcard/Download/' + CLIP)
time.sleep(45)    # a device just booted is busy with its own apps
if os.path.exists('previous.apk'):
    note('previous: ' + adb('install', 'previous.apk', t=300).decode().strip().replace('\n', ' '))
    start('the version before, installed fresh')
    start('the version before, again')
    note('update: ' + adb('install', '-r', 'released.apk', t=300).decode().strip().replace('\n', ' '))
    start('updated')
    adb('uninstall', PKG)
note('released: ' + adb('install', 'released.apk', t=300).decode().strip().replace('\n', ' '))
start('installed fresh')
adb('shell', 'pm', 'grant', PKG, 'android.permission.POST_NOTIFICATIONS')
tap('لاحقًا', scroll=False, tries=4)
time.sleep(6)
shot('home')
note('home: ' + ' | '.join((t or d).replace('\n', ' ')[:40] for t, d, _, _ in nodes())[:700])
if at(['ضبط الآن'], nodes()):
    tap('لاحقًا', scroll=False, tries=2)
if not at(['اختيار فيديو'], nodes()):
    tap('مصدر آخر')
    tap('فيديو', 'اكتشاف تلقائي للترجمة')
    shot('source')
    for _ in range(3):
        adb('shell', 'input', 'swipe', '540', '700', '540', '1700', '300')
    time.sleep(2)
tap('اختيار فيديو')
time.sleep(3)
shot('picker')
tap(CLIP, 'clip_regions', wait=8)
shot('video')
if tap('▭ منطقة الترجمة', 'منطقة الترجمة', wait=6):
    tap('إضافة منطقة', wait=4)
    shot('regions')
    tap('تم', scroll=False, wait=4)
for _ in range(4):
    adb('shell', 'input', 'swipe', '540', '700', '540', '1700', '300')
time.sleep(2)
shot('before_folder')
tap('اختيار مجلد', wait=5)
shot('folder')
if not at(['HS'], nodes()):
    if not at(['Documents'], nodes()):
        tap('Show roots', scroll=False, tries=2)
        tap('sdk_gphone', 'Android SDK', 'Internal', scroll=False, tries=2)
    tap('Documents', wait=4)
tap('HS', wait=4)
tap('USE THIS FOLDER', 'Use this folder', scroll=False, wait=4)
tap('ALLOW', 'Allow', scroll=False, wait=5)
shot('ready')
if not tap('استخراج', scroll=False, tries=3, bottom=2400):
    adb('shell', 'input', 'tap', '149', '2220')
began = time.time()
time.sleep(12)
shot('working')
srt = ''
while time.time() - began < 420 and not srt:
    srt = next((f.strip() for f in files() if f.strip().endswith('.srt')), '')
    time.sleep(5)
time.sleep(6)
shot('done')
note('%d files in the folder after %d s; %s' % (len(files()), time.time() - began, srt or 'NO SRT'))
if srt:
    text = adb('exec-out', 'cat', srt).decode('utf-8-sig')
    note(text)
    got = []
    for b in text.replace('\r', '').strip().split('\n\n'):
        l = b.split('\n')
        a, c = l[1].split(' --> ')
        got.append((ms(a), ms(c), '\n'.join(l[2:])))
    want = []
    for l in open('bench/rust/regions.ass', encoding='utf-8'):
        p = l.split(',', 9)
        if l.startswith('Dialogue:') and p[3] != 'Logo':
            want.append((ms(p[1]), ms(p[2]), p[9].strip().replace('\\N', '\n'), p[3] == 'Top'))
    right = 0
    for a, c, t, top in want:
        g = min(got, key=lambda q: abs(q[0] - a) + (0 if letters(q[2]) == letters(t) else 500))
        ok = abs(g[0] - a) <= 19 and abs(g[1] - c) <= 19 and letters(g[2]) == letters(t) and g[2].startswith('{\\an8}') == top
        right += ok
        note('%s start %+d ms, end %+d ms' % ('ok ' if ok else 'BAD', g[0] - a, g[1] - c))
    note('%d of %d lines right (%d in the file)' % (right, len(want), len(got)))
crash = [l for l in adb('logcat', '-d').decode('utf-8', 'replace').split('\n') if 'FATAL EXCEPTION' in l or 'ANR in ' + PKG in l or 'Fatal signal' in l]
note('crashes: %d %s' % (len(crash), crash[:3]))
