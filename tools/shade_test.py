"""Measures what Tidy's notifications cost the notification panel: while a copy runs, and once it is over. Give it one or more APKs to compare."""
import re, subprocess, sys, time
sys.argv, apks = sys.argv[:1], sys.argv[1:]
import importlib.util, pathlib
src = pathlib.Path("tools/lag_test.py").read_text().split("\nseed(); adb(")[0]; exec(src)
UI = "com.android.systemui"

def hold(pat): x, y = find(pat); sh(f"input swipe {x} {y} {x} {y} 900")
def pid(name): return sh(f"pidof {name}").split()[0]
def work(p, main=False): return sum(map(int, sh(f"cat /proc/{p}/task/{p}/stat" if main else f"cat /proc/{p}/stat").rsplit(")", 1)[1].split()[11:13])) * 10
def posts(): return sh(f"logcat -d -b events | grep -c 'notification_enqueue.*{APP}'").strip()
def slow():
    """Frames of the panel that took longer than 34 ms, and all of its frames."""
    x = sh(f"dumpsys gfxinfo {UI}"); n = lambda k: int((re.search(k + r": (\d+)", x) or [0, 0])[1])
    return f"{n('Janky frames'):>4} janky of {n('Total frames rendered'):>4}, 99th percentile {n('99th percentile'):>4} ms"

def watch(name, secs):
    ui, me = pid(UI), pid(APP); sh("logcat -b events -c"); sh(f"dumpsys gfxinfo {UI} reset"); a = work(ui), work(ui, True), work(me); t = time.time()
    time.sleep(secs); d = time.time() - t; b = work(ui), work(ui, True), work(me)
    print(f"  {name:<34} per second: panel {(b[0]-a[0])/d:>4.0f} ms, its drawing thread {(b[1]-a[1])/d:>4.0f} ms, Tidy {(b[2]-a[2])/d:>4.0f} ms | Tidy posted {posts()} in {d:.0f} s | {slow()}", flush=True)

def shade(open_): sh("cmd statusbar expand-notifications" if open_ else "cmd statusbar collapse"); time.sleep(3)
def clear(): sh("service call notification 1"); time.sleep(2)

adb("root"); time.sleep(3); adb("wait-for-device")
sh("mkdir -p /sdcard/Many /sdcard/Target; cd /sdcard/Many; for i in $(seq 9000); do echo $i > f$i.txt; done; echo hi > /sdcard/Target/one.txt; mkdir -p /sdcard/Few; dd if=/dev/zero of=/sdcard/Few/film.mp4 bs=1M count=300")
for apk in apks:
    print(f"\n{apk}", flush=True)
    adb("uninstall", APP); adb("install", "-g", apk); sh(f"appops set {APP} MANAGE_EXTERNAL_STORAGE allow"); sh("rm -rf /sdcard/Target/*")
    start(); tap("Get started"); find("Open settings"); sh("input keyevent HOME"); time.sleep(1); start(); tap("Look through \\d+ folders?"); find("Categories"); time.sleep(20)
    sh("cmd notification post -t Other other Something"); sh("input keyevent HOME"); shade(True); watch("another app's notification only", 12); shade(False)
    def copy(what):
        sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0"); time.sleep(2); hold(what); tap("Copy"); sh(f"am start -W -n {APP}/.MainActivity --es open /storage/emulated/0/Target"); time.sleep(2); tap("Copy \\d+ here|Copy .* here"); time.sleep(1)
    copy("Many"); sh("input keyevent HOME"); shade(True); watch("while copying 9,000 files", 12)
    for _ in range(90):
        if re.search(r"copied", sh("dumpsys notification --noredact | grep android.title")): break
        time.sleep(4)
    time.sleep(8); watch("just after it finished", 12); time.sleep(75); watch("a minute later", 20); shade(False)
    print("  services:", sh(f"dumpsys activity services {APP} | grep ServiceRecord").strip() or "none left running")
    print("  busiest threads:", sh(f"top -H -b -n 1 -p {pid(APP)} | tail -n +6 | head -4").replace("\n", " | "))
