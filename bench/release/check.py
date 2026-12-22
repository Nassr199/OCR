"""The published APK itself (R8-optimised, signed for release), used by touch as a person uses it.

Installs releases/latest on the emulator, walks through a first extraction — a clip with a second character's lines at the
top (bench/rust/regions.ass), two regions, Google Lens — and compares the SRT it saves with the subtitles burnt in.
Writes shots/release.txt and a picture of every step. Nothing here is released; run by mpv-check.yml on "[released]",
and with "[starts]" the version before it is started on the same device first, for its times.
"""
import os, re, subprocess, time
import xml.etree.ElementTree as ET

PKG = 'com.abdulrahman.hardsubocr'
CLIP, FOLDER = 'clip_regions.mp4', '/sdcard/Documents/HS'
# half the pixels each way at half the density: the same layout, a quarter of the work for an emulator without a GPU
W, H = 540, 1200
os.makedirs('shots', exist_ok=True)
log = open('shots/release.txt', 'w', encoding='utf-8')
DEAD = time.time() + 24 * 60
# apps of the device's own that keep an emulator without a GPU busy: the walk needs none of them
IDLE = '''com.google.android.apps.nexuslauncher com.google.android.googlequicksearchbox com.google.android.apps.messaging
com.google.android.youtube com.google.android.apps.youtube.music com.google.android.apps.photos com.google.android.gm
com.google.android.gms com.android.vending com.android.chrome com.google.android.apps.maps com.google.android.calendar
com.google.android.apps.docs com.google.android.apps.wellbeing com.google.android.as com.google.android.dialer'''.split()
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


def look():
    """(text, description, x, y, package) of everything on the screen that has a name."""
    if b'dumped to' not in adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml'):
        return None
    try:
        root = ET.fromstring(adb('exec-out', 'cat', '/sdcard/u.xml').decode('utf-8', 'replace'))
    except ET.ParseError:
        return None
    out = []
    for e in root.iter('node'):
        b = [int(v) for v in re.findall(r'-?\d+', e.get('bounds') or '')]
        if len(b) == 4 and (e.get('text') or e.get('content-desc')):
            out.append((e.get('text') or '', e.get('content-desc') or '', (b[0] + b[2]) // 2, (b[1] + b[3]) // 2, e.get('package') or ''))
    return out


def nodes(tries=10):
    """The screen once it stands still: two looks that agree. The app is opened again if the device has closed it."""
    before = None
    for _ in range(tries):
        if time.time() > DEAD:
            note('out of time')
            shot('out_of_time')
            raise SystemExit
        now = look()
        if now and now == before:
            return now
        if not now and not adb('shell', 'pidof', PKG).strip():
            note('the device closed the app: opened again')
            adb('shell', 'am', 'start', '-W', '-n', PKG + '/.ui.MainActivity', t=120)
            time.sleep(6)
        before = now
        time.sleep(0.7)
    return before or []


def at(names, seen):
    for whole in (True, False):
        for name in names:
            for t, d, x, y, _ in seen:
                if (t == name or d == name) if whole else (name in t or name in d):
                    return x, y, t or d
    return None


def picker():
    return any('documentsui' in n[4] for n in nodes())


def tap(*names, scroll=True, wait=2.5, tries=7, bottom=H - 200):
    for _ in range(tries):
        seen = nodes()
        p = at(names, seen)
        if p and 45 < p[1] < bottom:
            adb('shell', 'input', 'tap', str(p[0]), str(p[1]))
            note('tapped «%s» at %d,%d' % (p[2].replace('\n', ' ')[:60], p[0], p[1]))
            time.sleep(wait)
            return True
        if not scroll:
            time.sleep(1.5)
            continue
        # by the edge, where nothing is to be pressed
        down = p is not None and p[1] <= 45
        adb('shell', 'input', 'swipe', '8', str(400 if down else 800), '8', str(800 if down else 400), '700')
        time.sleep(1.5)
    note('NOT FOUND: %s; on the screen: %s' % (' / '.join(names), ' | '.join((n[0] or n[1]).replace('\n', ' ')[:30] for n in nodes())[:900]))
    shot('not_found')
    return False


def files():
    return [f.strip() for f in adb('shell', 'find', FOLDER, '-type', 'f').decode('utf-8', 'replace').split('\n') if f.strip()]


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
    adb('shell', 'log', '-t', 'RELCHECK', 'start_' + label.replace(' ', '_'))
    began = time.time()
    said = adb('shell', 'am', 'start', '-W', '-n', PKG + '/.ui.MainActivity', t=180).decode()
    drawn = time.time() - began
    seen = []
    while time.time() - began < most:
        seen = look() or []
        if at(['لاحقًا', 'إعداد الاستخراج', 'اختيار مجلد', 'اختيار فيديو'], seen):
            break
        time.sleep(0.5)
    ready = time.time() - began
    alive = adb('shell', 'pidof', PKG).decode().strip()
    note('%s [%s]: %s; window after %.1f s, screen after %.1f s, process %s' % (
        label, version(), ' '.join(re.findall(r'(?:Status|LaunchState|TotalTime): \S+', said)), drawn, ready, alive or 'GONE'))
    shot('start')


# an app that does not answer in time is closed by the device, without a dialog over everything else
adb('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
note('put to rest: %d of %d' % (sum(b'disabled' in adb('shell', 'pm', 'disable-user', '--user', '0', p) for p in IDLE), len(IDLE)))
adb('shell', 'wm', 'size', '%dx%d' % (W, H))
adb('shell', 'wm', 'density', '210')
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

# the first screens
tap('لاحقًا', scroll=False, tries=4)
if at(['ضبط الآن'], nodes()):
    tap('لاحقًا', scroll=False, tries=2)
shot('home')
# the video
if not at(['اختيار فيديو'], nodes()):
    tap('مصدر آخر')
    tap('فيديو')
    shot('source')
# the system's own file screens are slow here too: opened once before, so that they are warm
for _ in range(3):
    tap('اختيار فيديو', wait=8)
    if picker():
        if not at([CLIP], nodes()):
            tap('Show roots', scroll=False, tries=3)
            tap('Downloads', 'Download', scroll=False, tries=3, wait=4, bottom=H)
        shot('picker')
        tap(CLIP, 'clip_regions', scroll=False, tries=4, wait=8, bottom=H)
    if not picker():
        break
    note('the file screen is still there: closed')
    adb('shell', 'am', 'force-stop', 'com.google.android.documentsui')
    time.sleep(4)
shot('video')
# a second region
if tap('▭ منطقة الترجمة', 'منطقة الترجمة', wait=6):
    tap('إضافة منطقة', wait=4)
    shot('regions')
    tap('تم', scroll=False, wait=4)
# the folder
for _ in range(3):
    adb('shell', 'input', 'swipe', '8', '350', '8', '950', '500')
    time.sleep(1)
shot('before_folder')
tap('اختيار مجلد', wait=5)
if picker():
    if not at(['HS'], nodes()):
        tap('Show roots', scroll=False, tries=3)
        tap('sdk_gphone', 'Android SDK', 'Internal', scroll=False, tries=3, bottom=H)
        tap('Documents', scroll=False, tries=4, wait=4, bottom=H)
    tap('HS', scroll=False, tries=4, wait=4, bottom=H)
    shot('folder')
    tap('USE THIS FOLDER', 'Use this folder', scroll=False, wait=4, bottom=H)
    tap('ALLOW', 'Allow', scroll=False, wait=5, bottom=H)
shot('ready')
note('ready: ' + ' | '.join((n[0] or n[1]).replace('\n', ' ')[:44] for n in nodes())[:900])
if not tap('استخراج', scroll=False, tries=3, bottom=H):
    adb('shell', 'input', 'tap', '75', '1110')
began = time.time()
time.sleep(15)
shot('working')
srt = ''
while time.time() - began < 420 and not srt:
    srt = next((f for f in files() if f.endswith('.srt')), '')
    time.sleep(4)
time.sleep(8)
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
