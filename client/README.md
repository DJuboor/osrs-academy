# client

The desktop client: the **RT4 client (build 530)**, a fork of [2009scape's rt4-client](https://gitlab.com/2009scape/rt4-client)
(itself a fork of [Pazaz/RT4-Client](https://github.com/Pazaz/RT4-Client)), with an OSRS-style interface layer and
**RuneLite's plugins** ported onto it. Licence AGPL-3.0 (`LICENSE`); RuneLite's files keep their BSD-2 headers
(`../NOTICE.md`).

## Commands

Needs a JDK 11 to 21 and Maven (on a newer JDK the client does not compile, and the recipes say so; Ubuntu:
`sudo apt-get install -y openjdk-17-jdk-headless maven`). From the repository root, `just client <recipe>`:

```bash
just play [world]            # (root) write client/config.local.json for a world of config.yaml, build, run
just client build            # target/client-1.0.0.jar (Maven)
just client test             # the client's gate: the build and its unit tests
just client run [config]     # build, then run on a config file (default config.json: a world on this machine)
just client install          # build, then copy the jar and sprites into the installed client (RS_INSTALL_DIR)
just client friends-bundle   # the players' zips in target/friends/ (Windows x64, Mac) with a pinned JRE 11
just client notarize         # the Mac zip again, signed with MAC_SIGN_ID (a Developer ID) and notarized by Apple
```

`just ship` places the jar and the players' zips beside each world; the agent layer serves them at `/api/client/*`,
and a public host's proxy serves the same files from its disk (`update_url`). A
client with `update_check` asks the proxy's files first and its world when they do not serve, stages a newer jar as
`client.jar.new` (`AcademyUpdate`: sha256, a newer build stamp, the ships'
signature, whoever sent it) and starts it by itself (`AcademyRelaunch`): on the title screen at once, in the game at the logout, and after
a world's restart or a refused login (`--client-required`) with the character logged back in by Remember me's token.
The client ends, a second JVM run from the staged jar moves it in (the old one stays as `client.jar.old`, and comes
back if the new build stops at once, twice) and starts the client again where its window stood. A `client.jar.new` left by a
client closed before it applied is started the same way at the next start. An update that did not go through is written to `update-failed.txt` with
the reason and tried again by itself: after five minutes, an hour, then daily. While one is moved in, another start of the
game (a click on the pinned icon) ends at once, and on Windows an update waits while a second window of the same folder is
open, since Windows won't replace a jar in use. The Windows `.bat` never moves it in itself
(a batch file cannot check a signature); the Mac launcher moves it in, then runs `client.jar` only if it is the app's
own, or signed by the ships' key with a build stamp no older than the app's own jar's (no rollback to an older signed
build); else the app's own jar.

**A world's restart for a ship.** The game's last picture stays up with "Updating..." where 530 says "Connection lost", its
music plays on, and the login goes on behind it (`AcademyRejoin`): a try every two seconds for five minutes, then the
character where it stood, the chat and the camera as they were. A click or Escape goes to the title screen, as does a
world that refuses the login or stays away. A session signed in without Remember me has no login left to use, so it ends
at the title screen, which says so.

**Limits.**

- The JRE in a zip (Temurin 11, pinned by sha256 in the `justfile`) is never updated on a player's machine: the
  updater replaces only the jar, and the launchers too are the zip's. A JRE fix reaches players only by a new download.
  The path when one is needed: `version.json` names the runtime (its version, sha256 and a ships' signature over them,
  as `stamp_sig` is for the jar), the client stages it beside itself as it stages a jar, and the launchers start the
  staged runtime only when that signature checks, keeping the old one to fall back to.
- The game and JS5 streams are 530's: plaintext on the game port, ISAAC only scrambling opcodes. The client takes the
  cache's master index from the world and checks each group against it with CRC32 only, which anyone on the path can
  match. So someone on a player's network (hostile Wi-Fi) can serve a changed cache (interfaces, CS2 scripts: a fake
  password prompt, say) and read chat and private messages. Login itself is safe from reading: the password goes in
  the RSA block to the world's own key. Pinning the cache in the jar would need a SHA-256 of every group, and a
  client ship with every cache change, or a world's cache change would lock every player out; not done. The fix
  is TLS around the game port (a TLS-terminating proxy in front of it, and the client dialling through TLS).

## What a player downloads

| | Windows x64 | Mac (Apple silicon and Intel) |
|---|---|---|
| In the zip | a folder: `OSRS Academy.bat`, `client.jar`, `config.json`, `runtime/` (Temurin JRE 11), `README.txt` | `OSRS Academy.app` (the same files inside it, a JRE for each chip at `Contents/runtime-arm64` and `Contents/runtime-x86_64`, the launcher starting the Mac's own) and `README.txt` |
| Its files live | in `%LOCALAPPDATA%\<brand>\Game` after the first start | in `~/Library/Application Support/OSRS Academy` (jar, settings, `client.log`): the app is never written to, so its signature holds and it runs from wherever macOS put it |
| Signed | no | ad hoc; with `MAC_SIGN_ID` set, a Developer ID and Apple's notarization (`friends/mac/notarize.sh`) |
| First run | SmartScreen's *Windows protected your PC*: More info, Run anyway. Smart App Control, where on, blocks it with no way past (players are told to leave it on: off is permanent) | *Apple could not verify...*: Done, then System Settings, Privacy & Security, Open Anyway. Notarized: one *downloaded from the internet* question |

On Windows the client writes its own Start menu entry (`AcademyShortcut`): the server's name and icon, the bundled
`javaw.exe` on `client.jar` as the `.bat` starts it. The entry and the running game carry one application id, so the
taskbar shows the game's icon and pinning it pins the game and not Java. An update replaces only the jar, so the entry and
the pins stay good; a folder that moved gets its entry again when its `.bat` is next opened.

The first start copies the game to `%LOCALAPPDATA%\<brand>\Game` and plays from there (`AcademyInstall`), so the entry and
the pins lead to a folder nobody tidies away and the download can be deleted. A start from any other folder opens that
game; a newer download takes its place. When that cannot be done, the game plays from where it was started, and
`%LOCALAPPDATA%\<brand>\install-failed.txt` says why; the next try is a day later.

The address the zips dial is `deploy/config.py friends`: Express's, a public host's names when config.yaml has a
`domain`, config.yaml's `friends:` keys over them. No Windows `.exe`: an unsigned `.exe` meets the
same SmartScreen screen as the `.bat` and more antivirus suspicion.

## Where things are

| Path | What |
|---|---|
| `src/main/java/rt4/` | the client. `Academy*.java` are this project's (login, chat, bank, menus, settings, side panel, zoom, hotkeys, session key, bug report, driver); changes to inherited files carry `// academy:` |
| `src/main/java/net/runelite/` | RuneLite's plugin runtime and API re-implemented on this client; every plugin under `client/plugins/` (packages as in RuneLite), listed in `PluginManager.BUILTIN`: RuneLite's ported ones and the client's own (Shift Drop, Esc Close, and the off-by-default Interface Debug, Overhead Debug, Varp Log) |
| `sprites/` | OSRS skill icons and interface sprites (`sprites/osrs/<id>.png` loads as sprite 30000 + id) |
| `friends/` | the players' bundle: `OSRS Academy.bat`, `mac/` (the app's launcher, `Info.plist`, `notarize.sh`), `README.txt` |
| `testclient/` | the off-screen test client (`tc`) |

The browser client is these same classes compiled to WebAssembly: [`../webclient/`](../webclient/README.md). A phone's layout,
touch rules and sheets are here (`rt4/AcademyPhone*.java`), on only when the page finds a touch screen (`AcademyPhone.on`).

## config.json

| Key | What |
|---|---|
| `ip_address`, `ip_management` | the world's address |
| `server_port`, `wl_port`, `js5_port` | game port; login and JS5 share `wl_port` |
| `world` | the world's id |
| `tick_ms`, `xp_curve_divisor` | the world's tick and level curve (preset dials) |
| `wiki_url`, `orb_url`, `copilot_url` | the wiki, the orb, the world's agent layer |
| `draw_distance` | tiles, 25 to 50 (default 40) |
| `pluginsFolder` | where the plugins before RuneLite's kept their on/off (`plugins`): read at start to carry it over (`LegacyPluginSettings`) |
| `update_check` | keep the client current with the world's shipped jar (off unless set) |
| `update_url` | the client's files where they are served apart from the world (`version.json`, `<build>/client.jar`), asked before the world's own `/api/client/version` and `/jar`; default `site_url`'s `/client` |
| `site_url` | the public website: the Friends list's Share copies its `/download` page (unset: the world's own download links) |

Resizable SD is the only layout; HD (JOGL) does not work on macOS. The world registers a new account name at its
first login.

## RuneLite on this client

Search for these optional plugins by name in Configuration. Each starts off.

| Plugin | In game |
|---|---|
| Anti Drag | Hold an item for 200 ms to move it. Adjust the delay in steps of 20 ms. Switching it off restores the usual 100 ms. |
| Combat Level | See base combat and the Summoning bonus. Each row shows an alternative way to gain a combat level. A pair such as Att/Str can split the gain. |
| Inventory Viewer | Keep an eye on supplies while using prayers or spells. The overlay hides when the backpack or bank is open. |
| Inventory Value | See free slots and the guide value of the backpack. Unpriced stacks count separately. |
| Party Markers | Highlight nearby Group Finder members. Type `rally`, `door` or `key` in group chat to mark your tile for nearby teammates for 20 seconds. |
| Party Panel | Hitpoints and prayer of everyone in your Group Finder group, wherever they are. It appears over the chat when someone is in the group with you and goes when the group ends. Drag it with Alt. |
| Player Alarm | Warn in chat when a stranger enters range in the Wilderness. Set the radius, limit alerts to skulls or extend them to other areas. Bots count. Friends, clan members and teammates are exempt. |
| Run Energy | Estimate time to full energy while walking, using Agility and the world's tick length. Cape bonuses can shorten it. |
| Supply Tracker | Count food and drinks. Compare estimated spend with NPC drops. Toggle the plugin off to clear the session. |
| Impling Radar | Show nearby implings on the minimap and in the scene. Filter by rarity or boosted Hunter level. |
| Pyramid Plunder | See time left at this world's tick rate, urns, snakes, untried doors and the next room's level. |
| Mage Training Arena | Pick a reward and track points left, prices, free casts, bonus shapes, fruit and maze streaks. |
| Thieving | Mark the last pickpocket target, hide players on its tile and track success, coins, stalls and chests. Settings can hide your player or nearby copies of the same NPC. |

### Plugin runtime

- `net.runelite.client.RuneLite` starts at the login screen: `ConfigManager` (one properties file), `EventBus`,
  `PluginManager`, `OverlayManager`, a small injector in place of Guice.
- `net.runelite.api` is the subset `rt4.AcademyRuneLiteClient` implements; `Skill` is build 530's, `Experience` uses the
  world's curve. Events: `GameTick`, `StatChanged`, `VarbitChanged`, `GameStateChanged`, `MenuEntryAdded`,
  `ConfigChanged`, `PluginChanged`.
- Overlays draw into the software frame (in HD, a layer blended onto GL's). Hold Alt to move or resize one;
  right-click resets it; Shift+right-click sets its origin.
- Quest Helper reads the world's `/api/quest-helper`, the answer the agents' `quest_helper` tool gets.
- Bug Report: two buttons at the foot of the side bar (bug, feature), F12 and `::bug`; a report carries the screen as
  it was when the panel opened (`AcademyBugReport`) and goes to the world's outbox for the developers (`just bugs
  inbox`; deploy/README.md, Bug reports).
- AI Spectator: what your AI does on your character (its clicks, route and narration), and the Agents panel on the
  side bar: your characters and each agent's on every world, with Watch, Take over, Pause, Stop, Log in or Hop, Hand
  over and Take back. Its switches are the plugin's config. `--watch <character>` on the command
  line (`just agent watch <character>`) logs in as a watch of one: the AI keeps the controls.
- To port a plugin: copy its package from RuneLite, add it to `PluginManager.BUILTIN`, drop its `@Provides` config
  method, and add to `Client` / `AcademyRuneLiteClient` what it calls.

## The test client

A change is tested without a window on anyone's screen: the test client runs on config.yaml's host (this machine with
`host: local`), in a container under a virtual display, against the dev world (`dev`; a config without one: its
first world, or `TC_WORLD=<world>`). `-Dacademy.driver=<port>` (`AcademyDriver`) takes line commands: `key`, `type`, `click`,
`drag`, `pick` and `menu` (right-click menus by text), `shot` (canvas), `wshot` (window), `wclick`, `wtype` (plugin
panels), `iface`, `inv` (93 pack, 94 worn, 95 bank), `field`, `hd on`, `update` (ask for a newer client now).

```bash
just client testclient-up [ref] [name]     # build ref (".", a worktree, a commit), ship it, start at the login screen
just client testclient-login <user> <pass> # make the account if new, log in
just client testclient-cmd "iface 274"     # any driver line
just client testclient-shot /path/out.png  # the canvas as a PNG
just client testclient-agent setup '{...}' # the dev world's agent tools on the account, while logged out
just client testclient-ls                  # the test clients up
just client testclient-down [name]
```

Up to three run at once. Check results in the game's state (varps, inventories, the menu), not only in pictures; a UI
change is looked at running before it ships (`../DESIGN.md`, I3).
