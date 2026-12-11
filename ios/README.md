# ios

The iPhone client: **the desktop client's own classes** (`../client`, RuneLite's plugins included) compiled ahead of
time for iOS by [MobiVM](https://github.com/MobiVM/robovm) 3.0.1, with a stand-in for the desktop's AWT under them and
a touch layout over them. One codebase: a change to the client is a change to the phone's app at its next build. The game's
cache comes from the world at login, as the desktop's does, so new content (models, maps, items, interfaces) needs no
new app.

![The game on an iPhone 13 mini](screenshot.png)

## What you need

| | |
|---|---|
| A world | one of this repository's, running (`just up`, the root README) |
| A Mac with Xcode | and an iOS simulator runtime; iOS apps are only built on a Mac |
| A JDK 21, Maven, `just`, `uv` | MobiVM itself is fetched by the first build (Maven Central) |
| An Apple ID in Xcode | for a real phone: Xcode → Settings → Accounts |
| [Tailscale](https://tailscale.com) | on the world's host and on the phone: the phone reaches everything over it |

## On the simulator

```bash
just ios build [world]     # target/rsios.app on a world of config.yaml (default: dev)
just ios run 'academy.driver=5300;academy.log=/tmp/rsios/app.log'   # its own headless simulator; no window opens
just ios shot /path/out.png
just ios down              # shut it down: the app in it takes most of a core
```

The first build compiles the runtime and the client (about four minutes on an M-series Mac); later ones only what
changed.

## On your phone, the public worlds

For anyone with a Mac and an iPhone, no developer account needed: one command builds the app from a clone, signs it
with your own Apple ID (a free one will do) and puts it on the phone, on the public worlds (osrs-academy.org; their
address and login key are in `public.json`, the same as the desktop downloads carry). No world of your own and no
`config.yaml`.

What it takes, and what it does not:

- **A Mac.** iPhone apps are only built and signed on one.
- **It expires.** With a free Apple ID the app opens for **seven days**; run the same command again (phone plugged in)
  to renew it for another seven. A free Apple ID can have three such apps on a phone at once. A paid Apple developer
  membership's last a year.
- **Disk and time.** Xcode is large (several GB), and the first build takes several minutes; later ones are quicker.

Once, on the Mac: install [Homebrew](https://brew.sh), then the tools, then get the code:

```bash
brew install just uv maven git-lfs && brew install --cask temurin@21
git lfs install && git clone <this repository> osrs-academy && cd osrs-academy
```

Then, with the iPhone plugged in:

```bash
just ios phone
```

It checks each thing in turn and, when one is missing, says what to do and stops; do that and run it again:

1. **Xcode** (free, from the Mac App Store), opened once so it finishes installing, with iOS support.
2. **Java 21 and Maven** (the `brew` line above).
3. **Your Apple ID in Xcode**: Xcode → Settings → Accounts → + → Apple ID; then Manage Certificates… → + → Apple
   Development.
4. **The iPhone** on a cable, unlocked, "Trust This Computer" answered Trust; **Developer Mode** on (iOS 16 and later:
   Settings → Privacy & Security → Developer Mode, then restart and Turn On).
5. The build, signed for your Apple ID's team (the app's identifier is `org.osrs-academy.client.<team>`; `IOS_APP_ID`
   names another).
6. The install, and the app opened. The first time, the phone refuses to open it until you trust your Apple ID:
   Settings → General → VPN & Device Management → your Apple ID → Trust.

`just ios phone "<phone's name>"` picks one phone when several are plugged in; `just ios phone "" <world>` builds on a
world of your own `config.yaml` instead (`public` for its downloadable client's config). Tried so far with a paid
team's certificate; the free Apple ID path is Apple's documented one.

## On your phone, your own world

1. The world must be reachable from the phone wherever it is: a public host (deploy/README.md), or a VPN to the host
   with `address:` (or `friends:`) in `config.yaml` set to the address the phone reaches it at.
2. Plug the phone in, trust the Mac, and turn on Developer Mode (Settings → Privacy & Security).
3. The app's identifier is registered to one Apple team, so pick your own: `ios_app_id:` in `config.yaml` (default
   `lab.rsacademy.client`, this repository's team's).
4. Once per Mac, the signing profile, then the app:

```bash
just ios provision                       # Xcode's automatic signing makes the development profile
xcrun devicectl list devices             # the phone's name
just ios device "<phone's name>" express   # build for the phone on that world's config, sign, install
```

5. On the phone: Tailscale on, then the **RS Academy** icon. The login screen's world button and the globe switch
   worlds.

The world's address is the build's, unless the phone's Settings → RS Academy → Address names another (read when the
app starts): one build then serves any host whose worlds have the same ports. `just ios device "<name>"` with no world builds on the downloadable client's config (`deploy/config.py friends`), the same addresses the friends'
desktop zips carry. Done this way so far: an Apple-silicon Mac, a paid developer team's certificate, an iPhone 13 mini
on iOS 27. A free Apple ID signs the same build for seven days at a time; that path is untried here.

**Friends' phones without review** (a paid developer team): register the friend's iPhone on the team (its UDID, in
the Apple Developer site's Devices, or Xcode's Devices window with the phone plugged in; up to 100 phones a year), run
`just ios provision` again so the development profile includes it, then `just ios device "<phone's name>"` with the
phone plugged in to this Mac. Nothing goes to Apple's review, and the app opens for as long as the profile lasts (a
year).

**TestFlight**, for the team's own testers without a cable: `just ios testflight [world]` (default `public`, the
downloadable client's config) builds on the public host's config (config.aws.yaml; `RA_CONFIG` another, never a dev one)
for a phone, signs it for the store and uploads it with the App Store Connect API key (`ASC_KEY_ID`, `ASC_ISSUER_ID`,
`~/.appstoreconnect/private_keys/AuthKey_<id>.p8`); the app's record is "RS Academy Lab", whose internal group sees
every build once Apple has processed it (minutes), in the TestFlight app. `DESTINATION=export` stops at the `.ipa`.

### A public TestFlight link

Not in use: TestFlight stays private to the team's testers, and players build the app themselves (`just
ios phone`). The tooling for a public link stays, by the App Store Connect API with the same key (`scripts/tfpublic.py`,
each command safe to run again): `just ios tf-status` (the app, its groups, links and builds), `tf-group --name Public`
(the external group and its public link), `tf-info ...` (the review details, the texts in `review/`, `--demo-signup`
for the reviewer's account) and `tf-submit --build <n>` (a build into Public and to Beta App Review; only a build made
from a config with a `domain`). The link then goes in `web.testflight`, and the website's Download page shows the
iPhone button. A build expires 90 days after upload, and Apple may refuse the app under guidelines 5.2.1 and 4.1
(another company's protected material).

## How it plays

The layout and gestures are the ones OSRS's phone app taught everybody; the plugins are RuneLite's.

| | |
|---|---|
| Tap | left click, sent once the game's menu is whole for where the finger landed |
| Hold | the right-click menu opens under the finger; slide down it and let go on a row to pick it |
| Drag | turns the camera on the scene, scrolls the chat on its lines, drags items on an interface |
| Pinch | zoom |
| Tap the chat's words | the keyboard; a finger on the game puts it away |
| Strip buttons | keyboard, chat on/off, plugins, worlds, bug report |
| Plugins sheet | every plugin's switch and settings, and its side panel as rows: quests, loot, XP, drops, the skill calculator, notes |
| Worlds sheet | the desktop World Hopper's table; a tap hops |

The game is drawn 503 pixels high whatever the phone (1094 x 503 on an iPhone 17 Pro), the scene edge to edge, the
side tabs a grid at the right, the chat over the scene at the top left. A window such as the bank takes the screen's
height. Music and sounds go to the phone's audio engine in its ambient session (the silent switch counts).

## Where things are

| Path | What |
|---|---|
| `awt/` | the stand-in for `java.awt`, `java.applet`, `javax.swing`, `javax.imageio` and `javax.sound.sampled` (iOS has none): a window that is the screen, events, int-pixel images, a PNG reader, `Graphics2D` over the pixels (`IntGraphics`) with the RuneScape fonts' own pixels. Compiled as the runtime's `java.*` classes, so the client's classes are the desktop build's, unchanged. `academy.awt.Host` is what a platform supplies: a screen, text, sound |
| `src/academy/ios/` | the app: `GameView` (the frame, touches as the client's mouse events), `GameController` (the strip, the keyboard, the screen's corners and notch), `Screen`, `Sound`, `Keys`, `Game` (the client's `main` on the bundled `config.json`, or on the address from Settings), `Scene` (the app's one window scene: the UIScene life cycle) |
| `../client/src/main/java/rt4/AcademyPhone*.java` | the phone's layout (`AcademyPhone`), its sheets (`AcademyPhoneSheet`, `AcademyPhoneWorlds`, `AcademyPhonePlugins`) and a plugin's panel as rows (`AcademyPhonePanel`); on only when the app sets `AcademyPhone.on` |
| `scripts/classes.sh` | builds what both the app and `jvm.sh` run: the stand-in, the generated Swing stubs, the client's jar with its calls to missing JDK methods redirected |
| `tools/` | `FontAtlas` (the three RuneScape fonts drawn by the build's AWT into a class), `Stubs` (every Swing class the client names, written out to do nothing), `Backport` (calls to JDK methods the runtime lacks pointed at `academy.awt.Compat`; any other unresolvable `java.*` call fails the build), `Icon` |
| `src/soot/` | one class of the compiler replaced (reaching definitions on bit sets): its own took ten minutes a pass on the client's script interpreter. `SOOT_CHECK=4000 scripts/build.sh` runs both and fails on a difference |
| `src/academy/jvm/`, `scripts/jvm.sh` | the phone's classes on the Mac's JVM with no window |
| `scripts/` | what the recipes call: `build.sh`, `run.sh`, `shot.sh`, `provision.sh`, `phone.sh`, `testflight.sh`, `tfpublic.py` (and its test), `worldconfig.py` (a world's client config in the form the phone takes) |
| `review/` | the texts for TestFlight's testers and Apple's Beta App Review |
| `Info.plist.xml`, `robovm.xml` | the app's identity (`@APP_ID@` is `config.yaml`'s `ios_app_id`), orientations and bundled resources (`../client/sprites`) |
| `Settings.bundle` | the app's page in the phone's Settings: the world's address |

## Working on it

Three loops, quickest first. None of them opens a window.

```bash
just ios jvm [world]             # the phone's Java on this Mac's JVM; the client's test driver on localhost:5310
just ios jvm-shot /path/out.png
just ios jvm-down
```

- `jvm.sh` shows the phone's screens to the pixel in seconds. What only the phone's runtime does differently (a class
  left out of the app, a missing JDK method) the simulator shows.
- The simulator takes no fingers, so the client's driver (`AcademyDriver`, `academy.driver=<port>` in the props, on `[::1]`) has
  them: `touch down x y wait 800 move x y up x y` is one gesture through `GameView`'s own touch code, in game
  pixels; `keyboard up|down` raises the phone's keyboard; `field`, `click`, `type`, `key` and `menu` are the desktop's.
- Props (`just ios run '<a>=<b>;...'`): `academy.screen=762x375` is a smaller phone's game area in points (an iPhone 13
  mini's), `academy.scale=1` a game pixel a point, `academy.sound=on|off`, `academy.plugins=off`, `academy.eyes=on` (the app keeps its
  screen as a picture every five seconds), `academy.worlds=N`, `academy.hop=ID,N`, `academy.bug=N` (open the world list, hop, open
  the report sheet N seconds in).
- The app's output is kept in its own files (`Library/Application Support/client/app.log`, the run before in
  `app.before.log`). From a phone:
  `xcrun devicectl device copy from --domain-type appDataContainer --domain-identifier <the app's identifier>`.
- A frame's native memory is released by hand (`Screen`), and the audio thread closes its autorelease pools: left to
  the collector, the phone ended the app for its memory.
- A new plugin panel on the phone: implement `rt4.AcademyPhonePanel` beside the plugin (see `QuestHelperPhone`) and
  register it in the plugin's `startUp`.

## Not there yet

- No Android build: MobiVM targets iOS only.
- After a hop to another world the phone asks that world's agent port directly (`GlobalJsonConfig.agentUrl`), which a
  public host does not open: Beta's tests and bug reports from a hopped-to world fail there.
- Settings that are a key or a size are read-only in the plugins sheet (text and numbers are typed).
- A bug report can only be sent once logged in.
- Sound is checked as samples reaching the audio engine in the simulator; nobody has listened to it on a phone.
- The strip's buttons carry plain icons, not the game's own.
- The phone keeps its config's address when it hops; a world list that names another address per world is not followed.

Licence: with the repository (`../LICENSE`, `../NOTICE.md`). MobiVM is downloaded by the build and is not in the tree;
the class under `src/soot/` is written here against Soot's interfaces.
