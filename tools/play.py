"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The flights and bumps are read back from the app's own save, so a touch that only looks right does not pass.
What sits where is read from what the game tells a screen reader, and which birds can fly is worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.hwolhwol.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="yard" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "하나 날려 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="yard" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.hwolhwol.ui.MainActivity"); began = time.time()
    while "번째 뜰" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()



WAYS = {"위쪽": 0, "오른쪽": 1, "아래쪽": 2, "왼쪽": 3}
def yard(xml=None):
    """The yard as the screen tells it: cells across and down, birds left, what is on each cell (the way a bird faces, or 4 for a stump), and the middle of each such cell."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 뜰, 가로 (\d+)칸 세로 (\d+)칸, 새 (\d+)마리 남음"', xml)
    if not m: return None
    on, at = {}, {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 (그루터기|새, (위쪽|오른쪽|아래쪽|왼쪽)을 봄)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cell = (int(k[1]) - 1) * int(m[1]) + int(k[2]) - 1
        on[cell] = 4 if k[3] == "그루터기" else WAYS[k[4]]; at[cell] = ((int(k[5]) + int(k[7])) / 2, (int(k[6]) + int(k[8])) / 2)
    return int(m[1]), int(m[2]), int(m[3]), on, at
def ahead(wide, tall, on, cell):
    """What is in front of the bird on `cell`, worked out here without the game's help: the first cell with something on it, or -1."""
    dx, dy = ((0, -1), (1, 0), (0, 1), (-1, 0))[on[cell]]; x, y = cell % wide + dx, cell // wide + dy
    while 0 <= x < wide and 0 <= y < tall:
        if y * wide + x in on: return y * wide + x
        x += dx; y += dy
    return -1
def full(seconds=10):
    """The yard once the screen tells of as many birds as it says are left: the count and the birds come in the same reading, but not always at once."""
    end = time.time() + seconds
    while True:
        y = yard()
        if y and sum(1 for c in y[3] if y[3][c] < 4) == y[2] > 0: return y
        if time.time() > end: check(False, "the yard tells a screen reader of every bird in it")
        time.sleep(.5)
def settled(gone, seconds=10):
    """The yard once the screen no longer tells of the bird that flew from `gone`; None when the last one has flown."""
    end = time.time() + seconds
    while True:
        xml = screen(); y = yard(xml)
        if "다음 뜰로" in xml or (y and y[2] == 0): return None
        if y and gone not in y[3] and sum(1 for c in y[3] if y[3][c] < 4) == y[2]: return y
        if time.time() > end: check(False, f"the yard tells that the bird from cell {gone} has gone")
        time.sleep(.4)

shot("1-start")
wide, tall, left, on, at = full()
birds = sorted(c for c in on if on[c] < 4); free = [c for c in birds if ahead(wide, tall, on, c) < 0]; stuck = [c for c in birds if c not in free]
check((wide, tall) == (4, 4) and left == len(birds) >= 8 and len(on) == left, f"the first yard is 4 by 4 with {left} birds and no stump")
check(1 <= len(free) and len(free) * 2 <= left, f"worked out here, {len(free)} of them can fly at once and {len(stuck)} wait")
# The boxes lie on a grid: one cell apart across is as far as one cell apart down, for every bird.
x0, y0 = at[birds[0]]; span = [abs(at[c][0] - x0) / abs(c % wide - birds[0] % wide) for c in birds if c % wide != birds[0] % wide]
cw = sum(span) / len(span)
check(cw > 100 and all(abs(at[c][0] - x0 - (c % wide - birds[0] % wide) * cw) < 3 and abs(at[c][1] - y0 - (c // wide - birds[0] // wide) * cw) < 3 for c in birds), f"every bird has its place on a grid of cells {cw:.0f} wide")
# A bird with another in front of it goes up to it, bumps and stays.
bumper = stuck[0]
press(at[bumper], lambda: steps() == [f"x{bumper}"], f"the bird on cell {bumper}, with one in front of it, bumped")
check(lambda: (lambda y: y and y[2] == left and y[3] == on)(yard()), "and every bird sits as it did")
# A bird with a clear way flies off.
first = free[0]
press(at[first], lambda: steps() == [f"x{bumper}", str(first)], f"the bird on cell {first}, with a clear way, flew off")
now = settled(first); check(now is not None and now[2] == left - 1, "and the yard tells of one bird fewer")
press(again, lambda: steps() == [f"x{bumper}"], "the button brought it back, and the bump stays counted")
check(lambda: (lambda y: y and y[2] == left and y[3] == on)(yard()), "and it sits where it sat, facing as it did")
press(at[first], lambda: steps() == [f"x{bumper}", str(first)], "it flew off again")
start(); check(lambda: steps() == [f"x{bumper}", str(first)] and (lambda y: y and y[2] == left - 1 and first not in y[3])(yard()), "the yard is as it was after a restart")
# The rest fly by touch, each chosen here from what the yard tells.
flown = [first]
while True:
    y = settled(flown[-1])
    if y is None: break
    _, _, n, lying, where = y
    can = [c for c in sorted(lying) if lying[c] < 4 and ahead(wide, tall, lying, c) < 0]
    check(bool(can), f"with {n} birds left, one of them can fly")
    c = can[len(flown) % len(can)]; k = len(steps())
    press(where[c], lambda: steps()[k:] == [str(c)], f"bird {len(flown) + 1} flew from cell {c}"); flown.append(c)
    if len(flown) == 4: shot("2-flying")
check(sorted(flown) == birds and [s for s in steps() if not s.startswith("x")] == [str(c) for c in flown], "every bird flew once, in the order they were touched")
check(lambda: "다음 뜰로" in screen() and f"{left}마리가 모두" in screen() and "1번 부딪혔어요" in screen(), "the yard is empty, and the one bump is told")
time.sleep(2); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next yard came")

def helped(times, what):
    """Presses help so many times, each press waiting for its bird to be written down."""
    for k in range(times):
        n = len(steps()); press(bulb, lambda: len(steps()) > n or "다음 뜰로" in screen(), f"{what}: help sent bird {k + 1} off", 10)
for n in (2, 7, 12, 16, 24, 40):
    start(n); helped(5, f"yard {n}"); time.sleep(.8); shot(f"yard-{n:02d}")
# Help alone empties a yard of the largest kind, and nobody bumps on the way.
start(36); total = full()[2]; helped(total, "yard 36")
check(lambda: "다음 뜰로" in screen() and f"{total}마리가 모두" in screen() and "한 번도 부딪히지 않았어요" in screen(), f"help alone emptied yard 36 of its {total} birds without a bump")
shot("yard-36-done")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Hwolhwol:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.hwolhwol/.ui.MainActivity")
check(lambda: "com.jeiel85.hwolhwol/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
