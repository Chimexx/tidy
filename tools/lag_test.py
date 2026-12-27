"""Times how Tidy opens, comes back and changes screens on an emulated phone holding thousands of files. Give it one or more APKs to compare."""
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET

APP = "com.chimezie.tidy"

def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=600).stdout
def sh(c): return adb("shell", c)

def find(pat, wait=40):
    end = time.time() + wait
    while time.time() < end:
        sh("uiautomator dump /sdcard/ui.xml"); x = sh("cat /sdcard/ui.xml")
        if x.startswith("<?xml"):
            for e in ET.fromstring(x).iter("node"):
                if any(re.fullmatch(pat, s or "") for s in (e.get("text"), e.get("content-desc"))):
                    l, t, r, b = map(int, re.findall(r"-?\d+", e.get("bounds"))); return (l + r) // 2, (t + b) // 2
        time.sleep(.5)
    raise SystemExit(f"never saw “{pat}”: {re.findall('text=.([^ ].*?). ', x)[:30]}")
def tap(pat): x, y = find(pat); sh(f"input tap {x} {y}")

def seed():
    """About 6,000 files in 240 folders, with big look-alikes, as on a phone that has been used for a while."""
    d = "/tmp/seed"; os.makedirs(d, exist_ok=True)
    for i in range(240):
        p = f"{d}/Folder {i // 12:02d}/Part {i % 12:02d}"; os.makedirs(p, exist_ok=True)
        for j in range(25): open(f"{p}/file {i} {j}.{['pdf', 'mp3', 'txt', 'mp4', 'zip'][j % 5]}", "wb").write(f"{i}-{j}".encode() * 40)
    os.makedirs(f"{d}/Films", exist_ok=True); film = os.urandom(40_000_000)
    for n in "abcd": open(f"{d}/Films/{n}.mp4", "wb").write(film)
    for n in os.listdir(d): adb("push", f"{d}/{n}", "/sdcard/")

def cpu():
    """Milliseconds of work done so far by the thread that draws, and by the whole app."""
    pid = sh(f"pidof {APP}").strip()
    f = lambda p: sum(map(int, sh(f"cat {p}").rsplit(")", 1)[1].split()[11:13])) * 10
    return f(f"/proc/{pid}/task/{pid}/stat"), f(f"/proc/{pid}/stat")

def frames():
    """How long each frame kept the drawing thread, in ms, counting time spent waiting for it."""
    out, head = [], None
    for line in sh(f"dumpsys gfxinfo {APP} framestats").splitlines():
        c = line.strip().rstrip(",").split(",")
        if c[0] == "Flags": head = c
        elif head and len(c) == len(head) and c[0].isdigit():
            r = dict(zip(head, map(int, c))); out.append((r["SyncQueued"] - r["IntendedVsync"]) / 1e6)
    return [x for x in out if 0 < x < 20_000]

def timed(name, do, rounds, before=lambda: None, settle=4):
    rows = []
    for _ in range(rounds):
        before(); a = cpu() if name != "cold open" else (0, 0)
        sh(f"dumpsys gfxinfo {APP} reset"); shown = do(); time.sleep(settle)
        b = cpu(); f = frames() or [0]
        rows.append((shown or 0, max(f), sum(1 for x in f if x > 50), b[0] - a[0], b[1] - a[1]))
    mid = [sorted(c)[len(c) // 2] for c in zip(*[r for r in rows if r[0] or "button" in name])]
    print(f"  {name:<12} opens in {mid[0]:>5} ms | longest freeze {mid[1]:>6.0f} ms | frames over 50 ms {mid[2]:>3} | drawing thread {mid[3]:>5} ms | whole app {mid[4]:>6} ms   {[r[:2] for r in rows]}", flush=True)

def start():
    out = sh(f"am start -W -n {APP}/.MainActivity"); took = re.search(r"TotalTime: (\d+)", out)
    if not took: print("  no time given:", " ".join(out.split()), flush=True)
    return int(took.group(1)) if took else 0
def away(): sh("input keyevent HOME"); sh("am start -W -a android.settings.SETTINGS"); time.sleep(2)

seed(); adb("root"); time.sleep(3); adb("wait-for-device")
for apk in sys.argv[1:]:
    print(f"\n{apk}", flush=True)
    adb("uninstall", APP); print(adb("install", apk).strip()); sh(f"appops set {APP} MANAGE_EXTERNAL_STORAGE allow")
    start(); tap("Get started")
    # Access is already given, which Tidy notices when it comes back to the front.
    find("Open settings"); sh("input keyevent HOME"); time.sleep(1); start()
    tap("Look through \\d+ folders?"); find("Categories"); time.sleep(40)
    timed("come back", start, 5, away)
    hx, hy = find("Files"); sh(f"input tap {hx} {hy}"); time.sleep(3)
    x, y = find("Home"); there = lambda: (sh(f"input tap {hx} {hy}"), time.sleep(5)); back = lambda: (sh(f"input tap {x} {y}"), time.sleep(5))
    timed("Home button", lambda: sh(f"input tap {x} {y}") and None, 5, lambda: (back(), there()))
    timed("Files button", lambda: sh(f"input tap {hx} {hy}") and None, 5, lambda: (there(), back()))
    timed("cold open", start, 4, lambda: (sh(f"am force-stop {APP}"), sh("input keyevent HOME"), time.sleep(2)), 8)
