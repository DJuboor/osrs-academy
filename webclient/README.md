# webclient

The browser client: **the desktop client's own classes** (`../client`, RuneLite's plugins included) compiled to
WebAssembly by [TeaVM](https://teavm.org), on an AWT written small (`awt/`). One
codebase: a change to the client is a change to the page at its next build. The game's cache is laid beside the page in
pieces (`tools/cachepack.py`): what the client starts with comes first, the rest while it is played, and the browser keeps
them between visits and builds. A group a world has in another version comes from the world, as a desktop's does.

## Commands

Needs a JDK 21, Maven and `uv`. From the repository root, `just webclient <recipe>`:

```bash
just webclient run [world]        # build, then http://127.0.0.1:8099 on a world of config.yaml, through a relay
just webclient build ADVANCED     # target/site; add `debug` for names in traces and profiles
just webclient look 5 "click 630 390" "wait 1" "shot title"   # in a headless browser, no window: target/shots (GPU=1: on the graphics card; PHONE=1 SIZE=852x393: a phone)
just webclient place              # onto a public host, at https://play.<domain>/ (a ship does this)
```

## How it fits together

| | |
|---|---|
| `src/academy/web/` | the page's side of the client: `Main` (screen, input, start), `Wire` (the game port over a WebSocket), `Store` (files kept in the browser), `Page` (text, sound, clipboard), `Touch` (fingers as the mouse), `Compat` (JDK calls TeaVM lacks) |
| `awt/` | the desktop's AWT, written small, with the RuneScape fonts' pictures (`tools/FontAtlas.java`) |
| `swing/` | the side panel's Swing and AWT, drawn in software: layouts, text, menus, dialogs, tips |
| `jre/` | JDK classes TeaVM lacks, written small; JOGL's `GL2` for the client's HD, with `Peers` freeing what the garbage collector finds |
| `page/` | the page and its script; `gl.js` is the client's fixed-function OpenGL on WebGL 2 (a shader made for each combination of states) |
| `tools/Backport.java` | points the client's calls to JDK methods its small class library lacks at `academy.awt.Compat` |
| `tools/Port.java` | rewrites the client's class files: JDK calls to `Compat`, what is still missing to a stub that throws. A call of the client's own to one stops the build, unless `tools/absent.txt` lists it as never reached here |
| `tools/Reflect.java` | which classes reflection may see (config interfaces, plugins, what Gson reads) |
| `tools/cachepack.py` | the game's cache, written again archive by archive and cut into files; `page.js academyCache` fetches them, `rt4.Cache.far` waits for one |
| `tools/patch.py` | faults of TeaVM mended in its own source, checked against the version in `pom.xml` |

Java's threads take turns in the browser's one thread (TeaVM's fibers), so a thread that never waits stops the page.

A software frame goes to the screen through the graphics card (`page.js academySoft`): the game's part of the window on a canvas
of its own, at the game's own size, and the card enlarges it for Stretched Mode (sharp, as the desktop's; the 3D world at
the game's size, not the window's); the panels are on the canvas over it, as in HD. A phone, a browser without WebGL 2
or with one drawn by the processor keeps the client's own enlarging; `?card` on the address tries the card all the same.

HD is the desktop client's HD plugin, in the same list; `academyHdSwitch(true)` in the console of the game's frame turns it on without
the plugin, as the test client's `hd on` does.

A browser may take HD's graphics context away, as a phone does from a page in the background. HD then starts anew on a
fresh canvas once the page is seen (`gl.js academyGlLost`, `rt4.AcademyHd.lost`); where the browser gives no other
context, the game goes on in software.

## A new build while someone plays

A page keeps the build it loaded. When a world has restarted for an update and answers again, the page asks for
`index.html`: if it names another build, the page loads itself anew before the login, with the game's last picture kept
over the client (`page.js academyAnew`) until the character is back by Remember me's token. A player without that token,
or in the browser's full screen, which a load would end, stays on the old build until the next visit.

## On a phone or a tablet

A touch screen gets the client's touch layout and its rules for fingers (`rt4.AcademyPhone`, `Touch`), sideways, the game
at least 503 of its pixels high; `page.js academyPhone` adds what stands beside the game: a strip of buttons
(keyboard, chat, plugins, whole screen, worlds, report), the keyboard's hidden field and the report sheet.

## On a public host

`web: {play: true}` in `config.yaml`, on a host with a `domain`. Then each players' world listens for browsers on
53594 + id, on the machine itself only (`deploy/docker/world.web.yml`); the TLS proxy passes `wss://w<id>.play.<domain>/wire`
to it and serves the page at `https://play.<domain>/` (`deploy/config.py caddyfile`), an origin
apart from the website's, whose scripts can't read the logins the page keeps; and `just ship` places each new
build. The listener takes a browser's connections from that page alone and holds the game port's limits.
