# /// script
# requires-python = ">=3.12"
# dependencies = ["playwright"]
# ///
"""The page in a headless browser, no window: look.py URL OUT_DIR SECONDS [step...], a step being "click X Y", "type TEXT",
"key NAME", "hold NAME S", "wait S", "size W H", "eval SCRIPT" (in the game's frame), fingers (tap, press, drag, pinch: below), "profile S" (where the
time goes; tools/where.py names a debug build's functions; CALLERS: one of
them whose callers to print too) or "shot NAME". PROFILE: a folder that keeps the browser's storage between looks; SIZE; GPU: HD on the Mac's own card; PHONE: a touch screen; SAFE: its notch (50,50,21: an iPhone held sideways); ENGINE=webkit: Safari's engine. Prints the console and the frames drawn each second."""
import collections, glob, os, pathlib, sys, time
from playwright.sync_api import sync_playwright

url, out, seconds, steps = sys.argv[1], pathlib.Path(sys.argv[2]), float(sys.argv[3]), sys.argv[4:]
out.mkdir(parents=True, exist_ok=True)
shell = sorted(glob.glob(os.path.expanduser("~/Library/Caches/ms-playwright/chromium_headless_shell-*/*/*headless*shell")))[-1]
with sync_playwright() as p:
    size = dict(zip(("width", "height"), map(int, os.environ.get("SIZE", "1100x700").split("x"))))
    webkit = os.environ.get("ENGINE") == "webkit"  # Safari's engine, where playwright has it
    how = dict(executable_path=sorted(glob.glob(os.path.expanduser("~/Library/Caches/ms-playwright/webkit-*/pw_run.sh")))[-1]) if webkit else dict(executable_path=shell, args=["--js-flags=--expose-gc"] + ["--use-angle=metal"] * bool(os.environ.get("GPU")))
    b = (p.webkit if webkit else p.chromium).launch_persistent_context(os.environ.get("PROFILE", ""), headless=True, viewport=size, **how, **(dict(has_touch=True, is_mobile=True, device_scale_factor=3) if os.environ.get("PHONE") else {}))
    page = b.new_page()
    page.on("console", lambda m: print(f"[{m.type}]", m.text[:600], flush=True))
    page.on("pageerror", lambda e: print("[pageerror]", str(e)[:1500], flush=True))
    page.on("websocket", lambda w: print("[ws]", w.url, flush=True))
    page.on("requestfinished", lambda r: print("[got]", r.response().status, r.url.split("/", 3)[3], flush=True))
    page.on("requestfailed", lambda r: print("[failed]", r.url, r.failure, flush=True))
    def game():  # on a computer the page runs its game in a frame of its own (page.js academyShell)
        return (page.main_frame.child_frames or [page.main_frame])[0]
    frames = lambda: game().evaluate("typeof frames === 'number' ? frames : 0")  # not a number: its script has yet to load
    if safe := os.environ.get("SAFE"):  # LEFT,RIGHT,BOTTOM: what a phone's notch and corners take of the screen, in its points
        left, right, bottom = map(int, safe.split(","))
        b.new_cdp_session(page).send("Emulation.setSafeAreaInsetsOverride", {"insets": {"left": left, "right": right, "bottom": bottom}})
    page.goto(url)
    end, last = time.time() + seconds, 0
    while time.time() < end:
        page.wait_for_timeout(1000)
        n = frames()
        if n - last != 0 or int(end - time.time()) % 5 == 0:
            print("frames", n, "+", n - last, flush=True)
        last = n
    page.screenshot(path=out / "end.png")
    for s in steps:
        what, _, rest = s.partition(" ")
        if what == "click":
            page.mouse.move(*map(float, rest.split()))
            page.wait_for_timeout(100)
            page.mouse.down(); page.wait_for_timeout(60); page.mouse.up()
        elif what == "type":
            page.keyboard.type(rest, delay=60)
        elif what == "key":
            page.keyboard.press(rest, delay=60)
        elif what == "hold":
            k, t = rest.split(); page.keyboard.down(k); page.wait_for_timeout(float(t) * 1000); page.keyboard.up(k)
        elif what == "wait":
            n = frames(); page.wait_for_timeout(float(rest) * 1000)
            print("fps", (frames() - n) / float(rest), flush=True)
        elif what == "size":
            page.set_viewport_size(dict(zip(("width", "height"), map(int, rest.split()))))
        elif what == "tap" and webkit:  # the other gestures are Chromium's alone to make
            page.touchscreen.tap(*map(float, rest.split()))
        elif what in ("tap", "press", "drag", "pinch"):  # fingers (PHONE=1): tap X Y; press X Y SECONDS; drag X Y X Y; pinch X Y FROM TO (how far apart)
            v = [float(n) for n in rest.split()]; c = b.new_cdp_session(page)
            touch = lambda kind, *at: c.send("Input.dispatchTouchEvent", {"type": kind, "touchPoints": [{"x": x, "y": y, "id": i} for i, (x, y) in enumerate(at)]})
            spread = lambda d: ((v[0] - d / 2, v[1]), (v[0] + d / 2, v[1]))
            if what == "pinch":
                touch("touchStart", *spread(v[2]))
                for i in range(1, 13): touch("touchMove", *spread(v[2] + (v[3] - v[2]) * i / 12)); page.wait_for_timeout(30)
            else:
                touch("touchStart", (v[0], v[1])); page.wait_for_timeout(1000 * v[2] if what == "press" else 60)
                if what == "drag":
                    for i in range(1, 13): touch("touchMove", (v[0] + (v[2] - v[0]) * i / 12, v[1] + (v[3] - v[1]) * i / 12)); page.wait_for_timeout(30)
            touch("touchEnd")
        elif what == "eval":
            print("eval", game().evaluate(rest), flush=True)
        elif what == "profile":
            c = b.new_cdp_session(page); c.send("Profiler.enable"); c.send("Profiler.start")
            page.wait_for_timeout(float(rest) * 1000)
            r = c.send("Profiler.stop")["profile"]
            names = {n["id"]: n["callFrame"]["functionName"] for n in r["nodes"]}
            k = collections.Counter(names[i] for i in r["samples"])
            for n, v in k.most_common(40): print(f"{100 * v / len(r['samples']):5.1f}% {n}", flush=True)
            if of := os.environ.get("CALLERS"):  # and who calls that one: each chain of eight, by its share
                up = {c: n["id"] for n in r["nodes"] for c in n.get("children", ())}
                def chain(i):
                    out = []
                    while i in up and len(out) < 9: out.append(names[i]); i = up[i]
                    return " < ".join(out)
                for n, v in collections.Counter(chain(i) for i in r["samples"] if names[i] == of).most_common(12): print(f"{100 * v / len(r['samples']):5.1f}% {n}", flush=True)
        elif what == "shot":
            page.screenshot(path=out / f"{rest}.png")
    b.close()
