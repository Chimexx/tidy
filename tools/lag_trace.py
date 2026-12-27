"""Records what Tidy's drawing threads do while it opens, and while Home is tapped, and prints the longest pieces."""
import subprocess, sys, time
from perfetto.trace_processor import TraceProcessor
APP = "com.chimezie.tidy"
def sh(c): return subprocess.run(["adb", "shell", c], capture_output=True, text=True).stdout
def tap(x, y): sh(f"input tap {x} {y}")

def record(name, do, secs=8):
    p = subprocess.Popen(["adb", "shell", f"perfetto -o /data/misc/perfetto-traces/{name} -t {secs}s -b 64mb sched freq gfx view am wm dalvik binder_driver input res disk -a {APP}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(1.5); do(); p.wait()
    subprocess.run(["adb", "pull", f"/data/misc/perfetto-traces/{name}", name], capture_output=True)
    tp = TraceProcessor(trace=name)
    print(f"\n=== {name}")
    for thread in (APP[-15:], "RenderThread"):
        for r in tp.query(f"""
            select slice.name n, slice.dur/1e6 ms, slice.ts/1e6 at, slice.depth d from slice join thread_track on slice.track_id=thread_track.id join thread using(utid) join process using(upid)
            where process.name='{APP}' and slice.dur>12e6 and {'thread.is_main_thread=1' if thread != 'RenderThread' else "thread.name='RenderThread'"} order by slice.ts limit 80"""):
            print(f"  {thread[:12]:<12} {r.at % 1e6:>10.0f} {r.ms:>7.0f} ms {'  ' * r.d}{r.n[:110]}")
        for r in tp.query(f"""select state, sum(thread_state.dur)/1e6 ms, io_wait from thread_state join thread using(utid) join process using(upid)
            where process.name='{APP}' and {'thread.is_main_thread=1' if thread != 'RenderThread' else "thread.name='RenderThread'"} group by 1,3 order by 2 desc"""): print(f"  {thread[:12]:<12} {r.state} {r.ms:.0f} ms io={r.io_wait}")

def main():
    sys.path.insert(0, "tools")
    import re, xml.etree.ElementTree as ET
    def find(pat):
        for _ in range(20):
            sh("uiautomator dump /sdcard/ui.xml"); x = sh("cat /sdcard/ui.xml")
            if x.startswith("<?xml"):
                for e in ET.fromstring(x).iter("node"):
                    if any(re.fullmatch(pat, s or "") for s in (e.get("text"), e.get("content-desc"))):
                        l, t, r, b = map(int, re.findall(r"-?\d+", e.get("bounds"))); return (l + r) // 2, (t + b) // 2
        raise SystemExit("never saw " + pat)
    sh(f"am force-stop {APP}"); sh("input keyevent HOME"); time.sleep(4)
    record("open.trace", lambda: print(sh(f"am start -W -n {APP}/.MainActivity")))
    files = find("Files"); tap(*files); time.sleep(5); home = find("Home")
    record("home.trace", lambda: tap(*home), 5)
main()
