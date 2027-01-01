"""Sets Shizuku up on an emulated phone and has Tidy clear the caches with it. Needs: Tidy's APK, somewhere for pictures, Shizuku's APK."""
import os, re, struct, subprocess, sys, time, zlib, xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
APP = "com.chimezie.tidy"
SD = "/sdcard"
os.makedirs(OUT, exist_ok=True)
failed = []

def adb(*a, check=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=180)
    if check and r.returncode: raise SystemExit(f"adb {a}: {r.stdout}{r.stderr}")
    return r.stdout
def sh(c): return adb("shell", c)
def has(p): return "yes" in sh(f"[ -e '{SD}/{p}' ] && echo yes")
def note(ok, what):
    print(("PASS  " if ok else "FAIL  ") + what, flush=True)
    if not ok: failed.append(what)
n = [0]
def shot(name):
    n[0] += 1
    with open(f"{OUT}/{n[0]:02d}-{name}.png", "wb") as f: f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        x = sh("cat /sdcard/ui.xml")
        if x.startswith("<?xml"):
            out = []
            for e in ET.fromstring(x).iter("node"):
                l, t, r, b = map(int, re.findall(r"-?\d+", e.get("bounds")))
                for s in {e.get("text"), e.get("content-desc")} - {"", None}: out.append((s, (l + r) // 2, (t + b) // 2))
            return out
        time.sleep(1)
    return []
def find(pat, wait=20):
    end = time.time() + wait
    while True:
        ns = nodes()
        for s, x, y in ns:
            if re.fullmatch(pat, s): return s, x, y
        if time.time() > end:
            shot("missing"); print("      on screen:", [s for s, *_ in ns][:40]); return None
        time.sleep(.5)
def tap(pat, wait=20, scroll=0):
    f = None
    for i in range(scroll + 1):
        f = find(pat, wait if i == scroll else 1)
        if f and f[2] < H - 260 * D or f and not scroll: break
        if i < scroll: sh(f"input swipe {W//2} {int(H*.7)} {W//2} {int(H*.4)} 400"); time.sleep(.6)
    if not f: note(False, f"find “{pat}” to tap"); return False
    sh(f"input tap {f[1]} {f[2]}"); time.sleep(.8); return True
def hold(pat):
    f = find(pat)
    if not f: note(False, f"find “{pat}” to hold"); return
    sh(f"input swipe {f[1]} {f[2]} {f[1]} {f[2]} 900"); time.sleep(.8)
def menu(place): tap("More options"); tap(place)
def see(pat, wait=20): f = find(pat, wait); note(bool(f), f"shows “{pat}”" + (f" ({f[0]})" if f else "")); return f
def until(ok, what, wait=30):
    end = time.time() + wait
    while time.time() < end:
        if ok(): note(True, what); return True
        time.sleep(1)
    note(False, what); return False

W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); D = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
print(f"Android {sh('getprop ro.build.version.release').strip()}, {W}x{H}, {W/D:.0f} dp wide")

SHIZUKU = "moe.shizuku.privileged.api"
PKGS = [p for p in ["com.google.android.apps.messaging", "com.android.settings", "com.google.android.youtube", "com.android.chrome"] if sh(f"pm path {p}").strip()]

def root(on): adb("root" if on else "unroot"); time.sleep(3); adb("wait-for-device")
def du(p, f): return int((re.findall(r"^\d+", sh(f"du -sk /data/data/{p}/{f}")) or ["0"])[0])

print("Filling caches of", PKGS); root(True)
for p in PKGS:
    sh(f"u=$(stat -c %u /data/data/{p}); mkdir -p /data/data/{p}/cache /data/data/{p}/files; dd if=/dev/urandom of=/data/data/{p}/cache/junk bs=1M count=40; echo keep > /data/data/{p}/files/keep; g=$u; [ $u -ge 10000 ] && g=$((u+10000)); chown -R $u:$g /data/data/{p}/cache; chown $u:$u /data/data/{p}/files/keep; restorecon -R /data/data/{p}")
before = {p: du(p, "cache") for p in PKGS}; print("   ", before); root(False)

adb("install", "-r", "-g", APK, check=True); sh("logcat -c")
sh("mkdir -p /sdcard/Download; echo x > /sdcard/Download/a.pdf"); sh(f"am start -W -n {APP}/.MainActivity"); tap("Get started"); tap("Open settings"); time.sleep(2)
sh(f"appops set {APP} MANAGE_EXTERNAL_STORAGE allow"); sh("input keyevent BACK"); time.sleep(1); sh(f"am start -n {APP}/.MainActivity"); tap("Look through \\d+ folders?")
if not see("Categories", 40): sys.exit("never got past the welcome")
def tap_last(n):
    f = [x for x in nodes() if x[0] == n]; note(bool(f), f"find {n}")
    if f: sh(f"input tap {f[-1][1]} {f[-1][2]}"); time.sleep(.5)
def confirm():
    tap("Clear \\d.*"); time.sleep(1); ns = [n for n in nodes() if re.fullmatch("Clear \\d[^?]*", n[0])]; low = max(ns, key=lambda n: n[2]); sh(f"input tap {low[1]} {low[2]}")
def page(): sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); see("Categories", 40); tap("More options"); time.sleep(.5); tap("Tidy up"); tap("Free up space", scroll=5); time.sleep(1)

print("\nNo Shizuku"); page(); see("Install Shizuku"); see("Get Shizuku"); shot("missing")
print("\nInstalled, not started"); adb("install", sys.argv[3], check=True); sh("input keyevent HOME"); time.sleep(1); sh(f"am start -n {APP}/.MainActivity"); see("Step 1, done"); see("Open Shizuku"); shot("stopped")
lib = sh(f"pm path {SHIZUKU}").split("package:")[1].split("base.apk")[0].strip()
sh(f"monkey -p {SHIZUKU} 1"); time.sleep(5)
print("\nStarted"); print("   ", sh(f"{lib}/lib/x86_64/libshizuku.so 2>&1 | tail -3")); time.sleep(4); print("   ", sh("ps -A | grep -i shizuku"))
sh(f"am start -n {APP}/.MainActivity"); see("Let Tidy use it"); see("Allow"); shot("allow"); tap("Allow"); time.sleep(2); shot("asked")
tap("Allow all the time|Allow"); see("Safe to clear", 60); shot("found"); print("   ", [s for s, *_ in nodes()])
KEEP = {"com.google.android.youtube": "YouTube", "com.google.android.apps.messaging": "Messages"}
tap("App caches"); time.sleep(2); shot("apps"); note(len(nodes()) > 4, "lists apps"); print("   ", [s for s, *_ in nodes()][:40]); 
for who in KEEP.values(): tap_last(who)
time.sleep(1); shot("picked"); print("   ", [s for s, *_ in nodes()][:12])
adb("shell", "settings put secure enabled_accessibility_services com.example/.Reader")
T0 = time.time(); confirm(); time.sleep(3); shot("tapping"); print("   ", sh("dumpsys activity activities | grep -iE 'Display #|topResumed|ResumedActivity'"), re.findall(r"[^\n]*Tidy[^\n]{0,80}", sh("dumpsys display"))[:2])
# Reading the screen from here would take it away from Tidy, so the end is told by the hidden screen going.
until(lambda: '"Tidy"' not in sh("dumpsys display"), "goes through them all", 240); print(f"    {time.time() - T0:.0f} s"); time.sleep(3)
see("freed on your phone", 240); print(f"    {time.time() - T0:.0f} s"); shot("chosen"); print("   ", [s for s, *_ in nodes()])
note(sh("settings get secure enabled_accessibility_services").strip() == "com.example/.Reader", "a screen reader is left alone"); sh("settings delete secure enabled_accessibility_services")
root(True); mid = {p: du(p, "cache") for p in PKGS}; print("   ", mid); root(False)
if "shizuku_server" not in sh("ps -A"): print("    starting Shizuku again"); sh(f"{lib}/lib/x86_64/libshizuku.so"); time.sleep(4)
for p in PKGS: note(mid[p] > 30000 if p in KEEP else mid[p] < before[p] / 3, f"{p} {'kept' if p in KEEP else 'cleared'}: {mid[p]} KB")
sh(f"am start -n {APP}/.MainActivity"); tap("Done"); time.sleep(1); tap("Free up space", scroll=5); tap("App caches.*"); time.sleep(1); tap("All \\d+ apps.*"); time.sleep(1); tap("Back"); time.sleep(1)
tap("Clear \\d.*"); time.sleep(1); shot("sure"); ns = [(s, x, y) for s, x, y in nodes() if re.fullmatch("Clear \\d[^?]*", s)]; print("   ", ns)
if not ns: sys.exit("nothing to confirm")
low = max(ns, key=lambda n: n[2]); sh(f"input tap {low[1]} {low[2]}")
see("freed on your phone", 150); shot("freed"); print("   ", [s for s, *_ in nodes()]); tap("Done"); see("\\d+ to sort|.*Free up space", 20)

print("\nShizuku stops"); tap("Free up space", scroll=5); see("Safe to clear|Nothing to clear right now", 40); root(True); sh("pkill -f shizuku"); time.sleep(3)
after = {p: du(p, "cache") for p in PKGS}; print("   ", after)
for p in PKGS: note(after[p] < before[p] / 3, f"{p} cache {before[p]} KB, now {after[p]} KB"); note(sh(f"cat /data/data/{p}/files/keep").strip() == "keep", f"{p} keeps its own files")
see("Shizuku has stopped", 15); shot("off")
crash = sh("logcat -d -b crash"); note(APP not in crash, "no crashes"); print(crash[-3000:] if APP in crash else "")
if failed: print("\n".join(l for l in sh("logcat -d").splitlines() if re.search("tidy|shizuku", l, re.I))[-7000:])
print(len(failed), "failed"); sys.exit(1 if failed else 0)
