"""Moves one file, leaves its finished entry in the notification panel, and counts everything that still happens. Give it one or more APKs."""
import re, subprocess, sys, time, pathlib
apks = sys.argv[1:]
exec(pathlib.Path("tools/lag_test.py").read_text().split("\nseed(); adb(")[0])
UI = "com.android.systemui"
def hold(pat): x, y = find(pat); sh(f"input swipe {x} {y} {x} {y} 900")
def pid(n): return sh(f"pidof {n}").split()[0]
def ms(p): return sum(map(int, sh(f"cat /proc/{p}/stat").rsplit(")", 1)[1].split()[11:13])) * 10
def drawn(n): m = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {n}")); return int(m[1]) if m else 0
def entries(): return re.findall(r"NotificationRecord\(\S+ pkg=com\.chimezie\.tidy .{0,60}?id=(\d+)", sh("dumpsys notification --noredact"))
def titles(): return [t for t in re.findall(r"android.title=String \((.*?)\)", sh("dumpsys notification --noredact")) if "moved" in t or "copied" in t or "Copying" in t or "Moving" in t or "Finishing" in t]
def watch(name, secs=20):
    sh("logcat -b events -c"); sh(f"dumpsys gfxinfo {UI} reset"); sh(f"dumpsys gfxinfo {APP} reset"); u, a = pid(UI), pid(APP); b = ms(u), ms(a); time.sleep(secs); e = ms(u), ms(a)
    ev = [l for l in sh("logcat -d -b events").splitlines() if "notification_" in l]
    kinds = {}
    for l in ev: k = re.search(r"notification_\w+", l)[0] + (" (Tidy)" if APP in l else ""); kinds[k] = kinds.get(k, 0) + 1
    print(f"  {name:<44} in {secs} s: entry {entries()} {titles()} | Tidy worked {e[1]-b[1]} ms, drew {drawn(APP)} frames | panel worked {e[0]-b[0]} ms, drew {drawn(UI)} frames | events {kinds or 'none'}", flush=True)
def shade(o): sh("cmd statusbar expand-notifications" if o else "cmd statusbar collapse"); time.sleep(3)

adb("root"); time.sleep(3); adb("wait-for-device"); sh("mkdir -p /sdcard/Few /sdcard/Target")
for apk in apks:
    print(f"\n{apk}", flush=True)
    adb("uninstall", APP); adb("install", "-g", apk); sh(f"appops set {APP} MANAGE_EXTERNAL_STORAGE allow")
    start(); tap("Get started"); find("Open settings"); sh("input keyevent HOME"); time.sleep(1); start(); tap("Look through \\d+ folders?"); find("Categories"); time.sleep(15)
    def move():
        sh("rm -rf /sdcard/Target/* /sdcard/Few/*; echo hello > /sdcard/Few/letter.txt"); sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0/Few"); time.sleep(2)
        hold("letter.txt"); tap("Move"); sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0/Target"); time.sleep(2); tap("Move \\d+ here|Move .* here"); time.sleep(.2)
    move(); time.sleep(6); shade(True); watch("moved while Tidy is open", 10); shade(False); sh("input keyevent HOME")
    # Large enough to finish after Tidy has been left.
    for n in range(6):
        sh("rm -rf /sdcard/Target/* /sdcard/Few/*; cmd notification post -t Other other Something; dd if=/dev/urandom of=/sdcard/Few/film.mp4 bs=1M count=900"); sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0/Few"); time.sleep(3)
        hold("film.mp4"); tap("Copy"); sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0/Target"); time.sleep(2); tap("Copy \\d+ here|Copy .* here"); sh("input keyevent HOME"); print("  left with", entries(), flush=True)
        for _ in range(90):
            if any("copied" in t for t in titles()): break
            time.sleep(1)
        time.sleep(5); shade(True); watch(f"finished after leaving Tidy, try {n + 1}", 20); shade(False)
    print("  can be swiped away:", not re.search(r"flags=\S*(ONGOING|NO_CLEAR|FOREGROUND)", (re.search(r"NotificationRecord\(\S+ pkg=com\.chimezie\.tidy .*?flags=\S+", sh("dumpsys notification --noredact"), re.S) or [""])[0]))
    start(); time.sleep(3); print("  after opening Tidy:", entries())
