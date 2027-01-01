"""Uses the finished APK on a real (emulated) Android phone and checks the files it leaves behind."""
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

def png(w, h, seed):
    raw = b"".join(b"\0" + bytes(v for x in range(w) for v in ((x * 255 // w) ^ seed, y * 255 // h, (x * y // 97) % 256)) for y in range(h))
    c = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    return b"\x89PNG\r\n\x1a\n" + c(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + c(b"IDAT", zlib.compress(raw)) + c(b"IEND", b"")
def put(path, data=None, old=True):
    with open("/tmp/f", "wb") as f: f.write(data if data is not None else path.encode() * 50)
    sh(f"mkdir -p '{SD}/{os.path.dirname(path)}'"); adb("push", "/tmp/f", f"{SD}/{path}", check=True)
    if old: sh(f"touch -d '2026-01-05 10:00:00' '{SD}/{path}'")

ARTISTS = ["Burna Boy", "Wizkid", "Davido", "Asake", "Tems", "Rema", "Olamide", "Ayra Starr", "Nathaniel Bassey", "Sinach", "Mercy Chinwo", "Dunsin Oyekan", "Kendrick Lamar", "Drake", "SZA", "Usher", "Kabza De Small", "DJ Maphorisa", "Fela Kuti", "Flavour", "Chief Osadebe", "King Sunny Ade", "K1 De Ultimate", "Pasuma", "Bob Marley", "Phyno", "Ada Ehi", "Tyla", "M.I Abaga", "Fireboy DML"]

W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); D = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
print(f"Android {sh('getprop ro.build.version.release').strip()}, {W}x{H}, {W/D:.0f} dp wide")
adb("install", "-r", "-g", APK, check=True); sh("logcat -c")
for f in ["Tenancy agreement.pdf", "installer.apk", "notes.docx", "mystery.xyz"]: put("Download/" + f)
put("Download/holiday.png", png(240, 180, 0)); put("Download/tour (1).mp4", b"same film" * 9000); put("Movies/Videos/tour.mp4", b"same film" * 9000)
put("Download/Lease.pdf", b"new lease"); put("Documents/PDFs/Lease.pdf", b"old lease"); put("Download/half.pdf.crdownload")

print("\nSetting up"); sh(f"am start -W -n {APP}/.MainActivity"); see("Get started"); shot("welcome"); tap("Get started")
see("Allow access to your files"); shot("access"); tap("Open settings"); time.sleep(2)
note("settings" in sh("dumpsys activity activities | grep -m1 -i ResumedActivity").lower(), "opens the phone's own file access page"); shot("system-page")
sh(f"appops set {APP} MANAGE_EXTERNAL_STORAGE allow"); sh("input keyevent BACK"); time.sleep(1); sh(f"am start -n {APP}/.MainActivity")
see("Which folders get messy\\?"); shot("pick"); tap("Look through \\d+ folders?")
see("Categories", 40); shot("home"); tap("More options"); time.sleep(.5); shot("menu"); tap("Tidy up"); see("\\d+ to sort", 40); shot("tidy")

def fresh(): sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); see("Categories", 40); menu("Tidy up"); time.sleep(.5)

print("\nSorting Downloads"); tap("Downloads"); see("Edit rules"); time.sleep(1); shot("preview"); tap("Sort \\d+ files?")
see("1 name is already taken"); shot("name-taken"); tap("Keep both and sort"); time.sleep(.5); shot("sorting"); see(".* is sorted", 40); shot("done")
for f in ["Documents/PDFs/Tenancy agreement.pdf", "Documents/PDFs/Lease (2).pdf", "Pictures/Images/holiday.png", "Download/mystery.xyz", "Download/half.pdf.crdownload"]: note(has(f), f"file is at {f}")
note(sh(f"cat '{SD}/Documents/PDFs/Lease.pdf'") == "old lease", "the file already there is untouched")
note("2026-01-05" in sh(f"ls -l '{SD}/Documents/PDFs/Tenancy agreement.pdf'"), "dates are kept")
tap("Undo"); until(lambda: has("Download/Tenancy agreement.pdf") and has("Download/holiday.png") and not has("Documents/PDFs/Lease (2).pdf"), "Undo puts them back")
time.sleep(2); tap("Back"); see("\\d+ to sort", 40)

print("\nDuplicates"); tap("1 duplicate.*", scroll=4); time.sleep(1); shot("duplicates"); tap("Accept all"); time.sleep(1); shot("confirm"); tap("Move to Trash|Remove and tidy")
until(lambda: has("Movies/Videos/tour.mp4") and not has("Download/tour (1).mp4"), "keeps the sorted copy and removes the other"); time.sleep(1); shot("removed")
tap("Undo"); until(lambda: has("Download/tour (1).mp4"), "Undo brings the copy back")

print("\nSongs by genre, looked up online")
for f in ["Afrobeats", "Hip-hop &RnB", "Gospel songs", "Amapiano", "Highlife", "Reggae"]: put(f"Music/{f}/kept.mp3")
for a in ARTISTS: put(f"Music/{a} - Song.mp3")
fresh(); tap("Songs by genre", scroll=3)
for i in range(90):
    ns = [s for s, *_ in nodes()]
    if not any(s.startswith("Looking up") for s in ns): break
    time.sleep(3)
shot("genres"); print("      your own folder is used:", any("Hip-hop &RnB" in x for x in ns))
tap("Sort \\d+ songs?", 60); see(".*sorted", 60); shot("songs-done")
got = {}
for line in sh(f"find {SD}/Music -name '*Song.mp3'").split("\n"):
    if line: got.setdefault(line.split("/")[-2], []).append(line.split("/")[-1].replace(" - Song.mp3", "").strip())
if "Offline" in str(ns): print("      reported offline")
for g, a in sorted(got.items()): print(f"      {g}: {', '.join(sorted(a))}")
note(sum(len(a) for g, a in got.items() if g != "Music") >= 15, f"finds a genre for most artists ({sum(len(a) for g, a in got.items() if g != 'Music')} of {len(ARTISTS)})")

print("\nMoving a folder's files")
def wav(sec=60, rate=8000):
    import math
    d = b"".join(struct.pack("<h", int(9000 * math.sin(i * .35))) for i in range(sec * rate))
    return b"RIFF" + struct.pack("<I", 36 + len(d)) + b"WAVEfmt " + struct.pack("<IHHIIHH", 16, 1, 1, rate, rate * 2, 2, 16) + b"data" + struct.pack("<I", len(d)) + d
put("Stuff/tone.wav", wav()); put("Stuff/view.png", png(900, 600, 40)); put("Stuff/n.txt"); put("Documents/School/old.txt")
put("Class A/one.txt"); put("Class B/one.txt", b"different"); put("Class B/two.txt")
WA = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/clip.mp4"; put(WA)
fresh(); tap("Move files", scroll=4); shot("move-start"); tap("From Choose"); see("Look in"); time.sleep(1); shot("folder-list"); tap("Stuff", scroll=6); time.sleep(1); shot("folder-open"); tap("Choose Stuff")
tap("To Choose"); time.sleep(1.5); tap("Find a folder"); time.sleep(1); sh("input text School"); time.sleep(1.5); tap("Choose School"); see("3 files match right now"); shot("move-ready")
tap("view.png", scroll=2); time.sleep(1.5); shot("look-picture"); tap("Close preview"); tap("tone.wav", scroll=2); tap("Play"); time.sleep(2); see("Pause"); shot("listen"); note(any(re.fullmatch(r"0:(0[1-9]|[1-5]\d)", s) for s, *_ in nodes()), "the sound plays"); tap("Close preview")
tap("Move 3 files"); until(lambda: has("Documents/School/view.png") and has("Documents/School/tone.wav") and not has("Stuff/n.txt"), "moves them into the chosen folder"); time.sleep(2); shot("moved"); tap("Undo"); until(lambda: has("Stuff/view.png"), "Undo puts them back")

print("\nA video inside a folder inside a folder"); put("VidMate/Video/dance.mp4"); put("VidMate/Video/market.mkv"); sh(f"mkdir -p '{SD}/Old app/cache/x'")
fresh(); tap("By file type", scroll=4); see(".mkv"); shot("types"); tap(".mkv"); tap(".mp4"); tap("Show \\d+ files?"); time.sleep(1); shot("found"); tap("Video"); time.sleep(1); shot("found-open"); tap("Move \\d+ files?"); time.sleep(1.5); shot("choose-target"); tap("Suggested Videos|Choose Videos")
until(lambda: has("Movies/Videos/dance.mp4") and has("Movies/Videos/market.mkv"), "finds them by type and moves them"); time.sleep(2); tap("Save this as a rule"); time.sleep(1); see("Saved as a rule"); shot("offer"); tap("Undo"); until(lambda: has("VidMate/Video/dance.mp4"), "Undo puts them back")
fresh(); tap("Empty folders", scroll=8); time.sleep(1); shot("empty"); tap("Remove \\d+ folders?"); time.sleep(1); tap("Remove"); until(lambda: not has("Old app"), "empty folders are removed"); note(has("Documents/School"), "folders with files stay")
fresh(); tap("Your rules", scroll=10); tap("Export rules", scroll=8); time.sleep(3); shot("export"); sh("input keyevent BACK")

print("\nMerging folders"); fresh(); tap("Merge folders", scroll=4); time.sleep(1.5); tap("Class A", scroll=8); tap("Class B", scroll=4); shot("merge"); tap("Merge 2 folders"); see("Which folder stays\\?"); shot("merge-into"); tap("Merge \\d files?"); tap("Keep both and sort")
until(lambda: has("Class B/one.txt") and has("Class B/one (2).txt") and not has("Class A"), "two folders become one, keeping both files"); time.sleep(2); shot("merged"); tap("Undo"); until(lambda: has("Class A/one.txt"), "Undo brings the other folder back")

print("\nUnsorted and WhatsApp"); fresh(); tap("Unsorted", scroll=10); see("\\d+ unsorted"); time.sleep(1); shot("unsorted-list"); tap("Tick mystery.xyz"); shot("unsorted-ticked"); tap("Move 1"); see("Move it to"); time.sleep(1); shot("choose-folder")
tap("Find a folder"); time.sleep(1)
for x in "scho": sh(f"input text {x}"); time.sleep(.7)
shot("search-folder"); see("scho.*"); tap("Choose School"); until(lambda: has("Documents/School/mystery.xyz"), "typing a name finds the folder and moves the file"); time.sleep(1); shot("unsorted-moved"); tap("Undo"); until(lambda: has("Download/mystery.xyz"), "Undo puts it back"); time.sleep(3)
tap("Tick mystery.xyz"); tap("Delete"); until(lambda: not has("Download/mystery.xyz"), "Delete moves it to Trash"); tap("Undo"); until(lambda: has("Download/mystery.xyz"), "Undo restores it"); time.sleep(3)
tap("One at a time"); see("Place this file"); time.sleep(1); shot("unsorted-card"); tap("Show as a list"); time.sleep(1)
fresh(); menu("Settings"); tap("WhatsApp", scroll=5); time.sleep(1); shot("whatsapp"); note(has(WA), "WhatsApp's files are untouched")

print("\nAutomatic sorting"); sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); see("Categories", 40)
menu("Settings"); shot("settings"); tap("Automatic sorting", scroll=5); time.sleep(1); shot("auto"); tap("Downloads"); time.sleep(1); see("Sorted by itself"); shot("auto-on")
sh("input keyevent HOME"); put("Download/Arrived later.pdf", old=False)
until(lambda: has("Documents/PDFs/Arrived later.pdf"), "a new download is filed by itself, with the app in the background", 420)
print(sh(f"dumpsys jobscheduler {APP} | grep -iE 'trigger|required|satisfied|ready|delay' | head -30") if failed and "filed by itself" in failed[-1] else "")

print("\nBrowsing, tabs and copying in the background")
put("Browse/big.bin", os.urandom(1000) * 60000); put("Browse/small.txt"); put("Target/keep.txt"); put("Browse/.hidden")
sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); see("Categories", 40)
tap("Phone", scroll=5); time.sleep(1); shot("files"); tap("Browse", scroll=8); see("big.bin"); shot("folder")
note(not find(".hidden", 2), "dot files are kept out of the way"); tap("View and sorting"); tap("Show hidden files"); sh("input keyevent BACK"); time.sleep(1); see(".hidden"); shot("hidden")
hold("big.bin"); tap("small.txt"); see("2 selected"); shot("selected"); tap("Copy"); shot("clipboard")
tap("New tab"); time.sleep(1); tap("Phone", 5) if find("Phone", 2) else None; tap("Target", scroll=8); tap("Copy 2 here"); sh("input keyevent HOME"); time.sleep(1); sh("cmd statusbar expand-notifications"); time.sleep(1); shot("copy-notification"); sh("cmd statusbar collapse")
until(lambda: has("Target/big.bin") and has("Target/small.txt"), "copies both files with the app in the background", 120)
note(sh(f"stat -c %s '{SD}/Target/big.bin'").strip() == "60000000", "the copy is complete"); note(has("Browse/big.bin"), "the originals stay")
# Large enough to finish after Tidy has been left, which is when an entry stays behind.
entries = lambda: [r for r in sh("dumpsys notification --noredact").split("NotificationRecord(")[1:] if "pkg=" + APP in r[:200]]
sh(f"mkdir -p {SD}/Films; dd if=/dev/urandom of={SD}/Films/film.mp4 bs=1M count=900"); sh(f"am start -W -n {APP}/.MainActivity --es open {SD}/Films"); time.sleep(3); hold("film.mp4"); tap("Copy"); sh(f"am start -W -n {APP}/.MainActivity --es open {SD}/Target"); time.sleep(2); tap("Copy 1 here|Copy .* here"); sh("input keyevent HOME")
until(lambda: any("copied" in r for r in entries()), "says so once a copy is over", 120); time.sleep(5); note(len(entries()) == 1, "leaves one entry, and no group around it")
sh(f"am start -W -n {APP}/.MainActivity --es open {SD}/Target"); time.sleep(3); note(not entries(), "opening Tidy clears it"); sh(f"rm -rf {SD}/Films {SD}/Target/film.mp4"); time.sleep(2)
sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(2); hold("Tab Target"); time.sleep(1); tap("See all tabs"); time.sleep(1); shot("tabs"); tap("Done")
tap("New folder or file"); tap("Folder"); time.sleep(1); sh("input text Made"); time.sleep(.5); shot("naming"); tap("Create"); until(lambda: has("Target/Made"), "makes a folder") or print("      made instead:", sh(f"ls {SD}/Target {SD}").split())
hold("small.txt"); tap("Delete"); until(lambda: not has("Target/small.txt"), "Delete moves it to Trash"); tap("Undo"); until(lambda: has("Target/small.txt"), "Undo brings it back")

print("\nFiles from other apps")
put("Browse/note.txt", b"from another app")
sh(f"am start -W -n {APP}/.MainActivity -a android.intent.action.VIEW -t text/plain -d file://{SD}/Browse/note.txt"); see("from another app"); shot("opened-from-outside"); sh("input keyevent BACK")
sh(f"am start -W -n {APP}/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Shared words' --es android.intent.extra.SUBJECT Greeting"); see("Save to Downloads"); shot("shared"); tap("Save to Downloads"); until(lambda: has("Download/Greeting.txt"), "saves what another app shares")

print("\nDark theme"); sh("cmd uimode night yes"); sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); see("Categories", 40); shot("dark-home"); tap("Files"); time.sleep(1); shot("dark-files"); tap("More options"); time.sleep(.7); shot("dark-menu"); tap("Tidy up"); time.sleep(1); shot("dark-tidy"); menu("History"); time.sleep(1); shot("dark-history"); menu("Settings"); time.sleep(1); shot("dark-settings"); tap("Colour and text"); time.sleep(1); shot("dark-look")

crash = sh("logcat -d -b crash"); note(APP not in crash, "never crashed")
if APP in crash: print(crash[-6000:])
print(f"\n{len(failed)} failed"); sys.exit(bool(failed))
