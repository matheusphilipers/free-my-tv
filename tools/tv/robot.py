#!/usr/bin/env python3
"""Goes through Free My TV on a virtual TV with the remote's keys only, and checks that the selection is always
somewhere it should be (.github/workflows/tv.yml). Never for a real TV: it presses keys."""
import os, re, subprocess, sys, time, urllib.parse, urllib.request
import xml.etree.ElementTree as ET

LITE = sys.argv[1] == "leve"
OUT = "telas"
os.makedirs(OUT, exist_ok=True)
failures, steps = [], [0]


def sh(*a, timeout=60):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout).stdout


if "ro.kernel.qemu" and sh("shell", "getprop", "ro.kernel.qemu").strip() != "1":
    sys.exit("Only for the emulator.")


def key(*names, wait=0.35):
    for n in names:
        sh("shell", "input", "keyevent", "KEYCODE_" + n)
        time.sleep(wait)


def fast(name, times):
    """The key held down: one command, as fast as the TV takes them."""
    sh("shell", "input keyevent " + " ".join(["KEYCODE_" + name] * times), timeout=120)


def tree():
    for _ in range(6):
        sh("shell", "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")   # (it writes nothing while a video plays)
        x = sh("shell", "cat /sdcard/ui.xml")
        try:
            return ET.fromstring(x[x.index("<?xml"):])
        except Exception:
            time.sleep(1)
    return ET.fromstring("<hierarchy/>")


def words(n):
    return " | ".join(t for t in (x.get("text") or x.get("content-desc") or "" for x in n.iter("node")) if t)


def focused(t=None):
    """What's selected: its text, and where it is."""
    for n in (t or tree()).iter("node"):
        if n.get("focused") == "true":
            b = list(map(int, re.findall(r"-?\d+", n.get("bounds"))))
            return words(n), b
    return "", None


def shot(name):
    steps[0] += 1
    with open("%s/%02d-%s.png" % (OUT, steps[0], name), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)


def check(ok, what):
    print(("ok      " if ok else "FAILED  ") + what, flush=True)
    if not ok:
        failures.append(what)
        shot("erro")
    return ok


def reset(): sh("shell", "dumpsys gfxinfo io.freemytv:home reset")


def frames(what):
    o = sh("shell", "dumpsys gfxinfo io.freemytv:home")
    g = lambda p: (re.search(p, o) or [None, "?"])[1]
    print("        %-34s frames %s, late %s, 50%% %s ms, 90%% %s ms, 99%% %s ms" % (what, g(r"Total frames rendered: (\d+)"),
          g(r"Janky frames: (\d+ \([\d.]+%\))"), g(r"50th percentile: (\d+)"), g(r"90th percentile: (\d+)"), g(r"99th percentile: (\d+)")), flush=True)


def goto(tab):
    """From anywhere in Assistir: up to the pill, along it to the tab."""
    if "MoviesActivity" not in sh("shell", "dumpsys activity activities | grep mResumed"):
        shot("saiu")
        raise SystemExit("left Assistir before going to " + tab)
    for _ in range(4):
        t, b = focused()
        if b and b[1] < 100 * H // 720 and b[0] > W * 0.15 and b[2] < W * 0.85: break
        key("BACK", wait=0.5)
    order = [n.get("text") for n in tree().iter("node") if n.get("text") in ("Início", "Filmes", "Séries", "Ao vivo", "Buscar", "Ajustes", "Para você", "Descobrir", "Rankings")]
    at = focused()[0]
    if at not in order or tab not in order: return check(False, "pill: %s → %s (in %s)" % (at, tab, order))
    d = order.index(tab) - order.index(at)
    key(*["DPAD_RIGHT" if d > 0 else "DPAD_LEFT"] * abs(d))
    time.sleep(1.2)
    return check(focused()[0] == tab, "pill: on " + tab)


def settings(section=None):
    """Ajustes, on its list of sections (or on one of them)."""
    goto("Ajustes")
    key("DPAD_DOWN", wait=0.5)
    fast("DPAD_DOWN", 9); time.sleep(0.5)
    for _ in range(9):   # from the last one up
        if section and focused()[0] == section: return True
        up = focused()[0]
        key("DPAD_UP", wait=0.3)
        if focused()[1][1] < 100 * H // 720:   # past the first: back on it
            key("DPAD_DOWN", wait=0.4)
            if not section or focused()[0] == section: return True
            break
    return check(False, "Ajustes: reaches the section “%s”" % section)


def add_list(user, name):
    settings("Adicionar lista")
    key("DPAD_RIGHT")
    if not check("Adicionar pelo celular" in focused()[0], "Adicionar lista: the phone button comes first"): return
    key("DPAD_CENTER")
    time.sleep(1.5)
    shot("qr")
    m = re.search(r"Código: (\d{4})", words(tree()))
    if not check(m is not None, "the phone's code is on screen"): return
    sh("forward", "tcp:8686", "tcp:8686")
    body = urllib.parse.urlencode({"code": m[1], "name": name, "server": "http://10.0.2.2:8900", "user": user, "pass": "x"}).encode()
    try:
        page = urllib.request.urlopen("http://127.0.0.1:8686/add", body, timeout=90).read().decode()
    except Exception as e:
        page = str(e)
    check("onectad" in page or "pronto" in page.lower(), "list “%s” added from the phone" % name)
    time.sleep(8)
    shot("lista-" + user)


def moving():
    """The picture changes by itself: the video is playing."""
    def small(): return subprocess.run(["adb", "exec-out", "screencap"], capture_output=True, timeout=60).stdout[W * 4 * (H // 3):W * 4 * (H // 2)]
    for _ in range(4):
        a = small(); time.sleep(1.2)
        if a != small(): return True
        time.sleep(2)
    return False


def names():
    """◀ until the remote is on the left column."""
    for _ in range(8):
        b = focused()[1]
        if b and b[0] < W // 6 and b[2] < W // 4: return True
        key("DPAD_LEFT", wait=0.4)
    return check(False, "◀ reaches the column on the left")


# The film every made-up title plays: 6 minutes of a moving test pattern.
os.makedirs("video", exist_ok=True)
made = ["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=size=640x360:rate=12", "-f", "lavfi", "-i", "sine=frequency=330:sample_rate=44100",
        "-t", "360", "-c:v", "libx264", "-preset", "ultrafast", "-profile:v", "baseline", "-pix_fmt", "yuv420p", "-g", "24", "-c:a", "aac", "-b:a", "48k"]
subprocess.run(made + ["-movflags", "+faststart", "video/film.mp4"], check=True)
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "video/film.mp4", "-c", "copy", "-bsf:v", "h264_mp4toannexb", "-hls_time", "6", "-hls_list_size", "0", "video/tv.m3u8"], check=True)
server = subprocess.Popen([sys.executable, os.path.join(os.path.dirname(__file__), "server.py"), "8900"])
try:
    sh("shell", "settings put secure user_setup_complete 1")
    W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("shell", "wm size"))[-1])
    print("screen", W, H)
    print(sh("install", "-r", "-g", "FreeMyTV.apk", timeout=180).strip())
    sh("shell", "settings put global window_animation_scale 1")
    sh("logcat", "-c")
    print(sh("shell", "cmd package set-home-activity io.freemytv/.HomeActivity").strip())   # as on a TV in Free My TV mode
    for p in ("com.google.android.tungsten.setupwraith", "com.google.android.tvlauncher"):   # in this order, as HomeMode does
        print(sh("shell", "pm disable-user --user 0 " + p).strip())
    sh("shell", "am start -W -n io.freemytv/.HomeActivity")
    time.sleep(8)
    shot("inicio")
    # Assistir isn't open to other apps: in by the microphone button's door (it opens Buscar).
    sh("shell", "am start -W -n io.freemytv/.VoiceActivity -a android.intent.action.ASSIST")
    time.sleep(6)
    if "MoviesActivity" not in sh("shell", "dumpsys activity activities | grep mResumed"):
        shot("nao-abriu")
        print(sh("logcat", "-d", "-t", "300", "-s", "FreeMyTV:*", "AndroidRuntime:*", "ActivityTaskManager:*")[-4000:])
        sys.exit("Assistir didn't open")
    shot("primeira-vez")
    exec(open(os.path.join(os.path.dirname(__file__), "passos.py")).read())
    o = sh("logcat", "-d", "-t", "4000")
    crash = [l for l in o.splitlines() if "ANR in io.freemytv" in l or "Process: io.freemytv" in l]
    check(not crash, "no crash" + ("" if not crash else "\n" + "\n".join([l for l in o.splitlines() if "AndroidRuntime" in l][:40])))
    open(OUT + "/log.txt", "w").write(sh("logcat", "-d", "-s", "FreeMyTV"))
    m = sh("shell", "dumpsys meminfo io.freemytv:home")
    print("        memory: " + " ".join((re.search(r"TOTAL.*", m) or ["?"])[0].split()[:3]))
finally:
    server.kill()
print("\n%d problem(s)" % len(failures))
for f in failures: print(" - " + f.splitlines()[0])
sys.exit(1 if failures else 0)
