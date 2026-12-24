# /// script
# requires-python = ">=3.12"
# dependencies = ["playwright"]
# ///
"""The page in a headless browser, no window: look.py URL OUT_DIR SECONDS [step...], a step being "click X Y", "type TEXT",
"key NAME", "wait S" or "shot NAME". Prints the console and the frames drawn each second."""
import glob, os, pathlib, sys, time
from playwright.sync_api import sync_playwright

url, out, seconds, steps = sys.argv[1], pathlib.Path(sys.argv[2]), float(sys.argv[3]), sys.argv[4:]
out.mkdir(parents=True, exist_ok=True)
shell = sorted(glob.glob(os.path.expanduser("~/Library/Caches/ms-playwright/chromium_headless_shell-*/*/*headless*shell")))[-1]
with sync_playwright() as p:
    b = p.chromium.launch(executable_path=shell, headless=True)
    page = b.new_page(viewport={"width": 1100, "height": 700})
    page.on("console", lambda m: print(f"[{m.type}]", m.text[:600], flush=True))
    page.on("pageerror", lambda e: print("[pageerror]", str(e)[:1500], flush=True))
    page.on("websocket", lambda w: print("[ws]", w.url, flush=True))
    page.on("requestfinished", lambda r: print("[got]", r.url.rsplit("/", 1)[-1], flush=True))
    page.on("requestfailed", lambda r: print("[failed]", r.url, r.failure, flush=True))
    page.goto(url)
    end, last = time.time() + seconds, 0
    while time.time() < end:
        page.wait_for_timeout(1000)
        n = page.evaluate("frames")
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
        elif what == "wait":
            n = page.evaluate("frames"); page.wait_for_timeout(float(rest) * 1000)
            print("fps", (page.evaluate("frames") - n) / float(rest), flush=True)
        elif what == "shot":
            page.screenshot(path=out / f"{rest}.png")
    b.close()
