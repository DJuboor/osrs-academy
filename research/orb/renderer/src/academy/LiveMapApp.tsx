// academy: the website's live map (/map): the viewer's own app (the scene, the minimap with its globe, the world map)
// with rs-world's live panels on it, fed by LiveMap, or by a League replay (Replay: /map?replay=<id>&world=<w>) in its
// place. The panels share one dock, as the game's side tabs do: Live, the followed player's Panels, Replays, or Info,
// one at a time. The page (web/pages/map.html) holds the root and loads this bundle; ifaces.js, loaded beside it, draws
// the followed player's game panels.
import { useEffect, useRef, useState } from "react";
import ReactDOM from "react-dom/client";
import { registerSerializer } from "threads";
import WebFont from "webfontloader";

import { MinimapContainer, MinimapDot } from "../components/rs/minimap/MinimapContainer";
import { WorldMapMarker } from "../components/rs/worldmap/WorldMap";
import { WorldMapModal } from "../components/rs/worldmap/WorldMapModal";
import { fetchCacheList, loadCacheFiles } from "../mapviewer/Caches";
import { MapViewer } from "../mapviewer/MapViewer";
import "../mapviewer/MapViewerContainer.css";
import { AUTO_RENDER_DISTANCE_BASE, AUTO_RENDER_DISTANCE_PER_HEIGHT } from "../mapviewer/MapViewerRenderer";
import { WEBGL } from "../mapviewer/MapViewerRenderers";
import { fetchNpcSpawns, getNpcSpawnsUrl } from "../mapviewer/data/npc/NpcSpawn";
import { fetchObjSpawns } from "../mapviewer/data/obj/ObjSpawn";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { renderDataLoaderSerializer } from "../mapviewer/worker/RenderDataLoader";
import { RenderDataWorkerPool } from "../mapviewer/worker/RenderDataWorkerPool";
import { RS_TO_DEGREES } from "../rs/MathConstants";
import { Bzip2 } from "../rs/compression/Bzip2";
import { Gzip } from "../rs/compression/Gzip";
import { getMapSquareId } from "../rs/map/MapFileIndex";
import { isTouchDevice } from "../util/DeviceUtil";
import { PHONE } from "./AcademyRenderer";
import "./InfoPanel.css";
import { LiveMap, MIN_CAMERA_HEIGHT } from "./LiveMap";
import "./LivePanel.css";
import { Players } from "./Players";
import { Replay } from "./Replay";
import { ListView, Queue, ReplayBar, ReplayBox, ReplayRow, ReplaysBox } from "./ReplayPanels";

/** The farthest a phone draws, in tiles: the most that kept Safari's page under about 500 MB on an iPhone while
 *  panning (each 530 map square is up to 10 MB of geometry). A desktop goes to rs-world's 512. */
const PHONE_MAX_DISTANCE = 96;
const NO_CACHE = { match: async () => undefined, matchAll: async () => [], put: async () => undefined } as unknown as Cache;
const fmt = (n: number) => Number(n).toLocaleString("en-US");
const KINDS: [string, string][] = [["people", "People"], ["ai", "AI"], ["rl", "RL"], ["bots", "Bots"]];

type Loaded = { mapViewer: MapViewer; players: Players; squares: Set<number>; squaresV: number };
/** One of the signed-in visitor's characters (the Account page's list): its key, world and whether it plays now. */
type Mine = { key: string; world: number; online: boolean; ai: boolean };
const MINE_MS = 120000; // how often the list is asked again (the site counts account requests an address makes)

export function mount(root: HTMLElement): void {
    ReactDOM.createRoot(root).render(<LiveMapApp />);
}

async function load(say: (text: string) => void): Promise<Loaded> {
    Bzip2.initWasm();
    Gzip.initWasm();
    registerSerializer(renderDataLoaderSerializer);
    WebFont.load({ custom: { families: ["OSRS Bold", "OSRS Small"] } });
    // a phone builds squares one at a time: a second worker held as much again and loaded no sooner
    const workerPool = RenderDataWorkerPool.create(PHONE ? 1 : 4);
    const index = fetch("/sprite/map/index.json").then((r) => (r.ok ? r.json() : null)).catch(() => null);
    const cacheList = await fetchCacheList();
    if (!cacheList) throw new Error("no cache list");
    const info = cacheList.latest;
    const [cache, objSpawns, npcSpawns] = await Promise.all([
        loadCacheFiles(info, undefined, (p) => say(`Loading the world... ${((100 * p.current) / p.total) | 0}%`)),
        fetchObjSpawns(),
        fetchNpcSpawns(getNpcSpawnsUrl(info)),
    ]);
    WebGLMapViewerRenderer.academyLoadNpcs = false; // the players are the feed's; the viewer's spawn list stays out
    const mapViewer = new MapViewer(workerPool, cacheList, objSpawns, npcSpawns, NO_CACHE, WEBGL, cache);
    mapViewer.init();
    mapViewer.tooltips = false;
    mapViewer.renderDistance = 64;
    mapViewer.unloadDistance = PHONE ? 0 : 2; // a phone drops a square as soon as it is out of reach
    const renderer = mapViewer.renderer as WebGLMapViewerRenderer;
    renderer.setLoadNpcs(false);
    renderer.autoRenderDistance = true;
    renderer.autoRenderDistanceMin = PHONE ? 48 : 64;
    renderer.autoRenderDistanceMax = PHONE ? PHONE_MAX_DISTANCE : 512;
    // the camera rises no higher than its render distance reaches (beyond, the world stops drawing): 143 tiles on a
    // desktop (rs-world's farthest view), 15 on a phone
    renderer.minCameraHeight = MIN_CAMERA_HEIGHT;
    renderer.maxCameraHeight = (renderer.autoRenderDistanceMax - AUTO_RENDER_DISTANCE_BASE) / AUTO_RENDER_DISTANCE_PER_HEIGHT;
    await renderer.init();
    const players = new Players(mapViewer, (PHONE ? 48 : 192) << 20);
    renderer.academyPlayers = players;
    const d = await index;
    const squares = new Set<number>((d?.squares || []).map(([x, y]: [number, number]) => x * 1000 + y));
    return { mapViewer, players, squares, squaresV: d?.v || 0 };
}

function LiveMapApp(): JSX.Element {
    const [loaded, setLoaded] = useState<Loaded>();
    const [text, setText] = useState("Loading the world...");
    useEffect(() => {
        load(setText)
            .then(setLoaded)
            .catch((e) => {
                console.error(e);
                setText("The map could not load here: " + (e?.message || e));
            });
    }, []);
    if (!loaded) return <div className="center-container max-height content-text">{text}</div>;
    return <LiveMapView {...loaded} />;
}

function useVersion(live: LiveMap | undefined): void {
    const [, setVersion] = useState(0);
    useEffect(() => {
        const id = setInterval(() => setVersion(live?.version ?? 0), 250);
        return () => clearInterval(id);
    }, [live]);
}

function LiveMapView({ mapViewer, players, squares, squaresV }: Loaded): JSX.Element {
    const renderer = mapViewer.renderer as WebGLMapViewerRenderer;
    const holder = useRef<HTMLDivElement>(null);
    const names = useRef<HTMLCanvasElement>(null);
    const [live, setLive] = useState<LiveMap>();
    const [yaw, setYaw] = useState(mapViewer.camera.getYaw());
    const [worldMapOpen, setWorldMapOpen] = useState(false);
    const asked = new URLSearchParams(window.location.search).get("replay");
    const [tab, setTab] = useState<Tab | undefined>(isTouchDevice ? undefined : asked || listAsked() ? "replays" : "live"); // a phone opens with the map clear
    const [mine, setMine] = useState<Mine[]>([]);
    const [replay, setReplay] = useState<Replay>();
    const [queue, setQueue] = useState<Queue>();

    // a signed-in visitor's own characters (the shell names the sign-in; the session cookie is the proof), every world's
    useEffect(() => {
        const account = document.body.dataset.account;
        if (!account) return;
        const ask = () =>
            fetch("/api/account/characters", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ name: account }) })
                .then((r) => (r.ok ? r.json() : null))
                .then((d) => {
                    if (!d?.characters) return;
                    setMine(
                        d.characters.map((c: any) => ({
                            key: String(c.name).toLowerCase().replace(/ /g, "_"),
                            world: Number(c.worldId),
                            online: !!c.online,
                            ai: c.driver === "ai",
                        })),
                    );
                })
                .catch(() => undefined);
        ask();
        const id = setInterval(ask, MINE_MS);
        return () => clearInterval(id);
    }, []);

    useEffect(() => {
        const box = holder.current!;
        box.appendChild(renderer.canvas);
        renderer.start();
        const l = new LiveMap(mapViewer, players, names.current!);
        (window as any).academyLive = l;
        // a replay's link plays it in the live feed's place (the worlds are still listed, for the Live tab)
        let r: Replay | undefined;
        if (asked) {
            l.loadWorlds();
            r = watch(l, asked, l.world);
        } else l.start();
        setLive(l);
        (window as any).academyLiveMap = l; // the page's checks read it
        let raf = requestAnimationFrame(function spin() {
            setYaw(mapViewer.camera.getYaw());
            raf = requestAnimationFrame(spin);
        });
        return () => {
            cancelAnimationFrame(raf);
            r?.stop();
            l.stop();
            renderer.stop();
            renderer.canvas.remove();
        };
    }, [mapViewer, players, renderer]); // eslint-disable-line react-hooks/exhaustive-deps

    // a replay opened by its link: Prev and Next go through the world's Picks
    useEffect(() => {
        if (!replay || queue) return;
        fetch(`/api/league/replays?view=picks${replay.world ? `&world=${replay.world}` : ""}`)
            .then((r) => (r.ok ? r.json() : null))
            .then((d) => d?.items?.length && setQueue({ label: "Next in Picks", items: d.items }))
            .catch(() => undefined);
    }, [replay]); // eslint-disable-line react-hooks/exhaustive-deps

    /** Plays a League replay in the live feed's place, its link in the address bar. */
    function watch(l: LiveMap, id: string, world: number): Replay {
        replay?.stop();
        l.stop();
        const r = new Replay(mapViewer, players, names.current!, world, id);
        r.roofs = l.roofs;
        r.start();
        r.load();
        setReplay(r);
        (window as any).academyReplay = r;
        const u = new URL(window.location.href);
        u.searchParams.set("replay", id);
        if (world) u.searchParams.set("world", String(world));
        u.searchParams.delete("follow");
        window.history.replaceState(null, "", u);
        return r;
    }
    const play = (row: ReplayRow, q?: Queue) => {
        if (!live || !row.id) return;
        watch(live, row.id, replay?.world || live.world);
        setQueue(q);
    };
    /** Back to the live map from a replay. */
    const goLive = () => {
        if (!replay || !live) return;
        replay.stop();
        setReplay(undefined);
        setQueue(undefined);
        (window as any).academyReplay = undefined;
        const u = new URL(window.location.href);
        u.searchParams.delete("replay");
        window.history.replaceState(null, "", u);
        live.start();
    };
    const scene = replay ?? live;

    const squareUrl = (mapX: number, mapY: number) =>
        squares.has(mapX * 1000 + mapY) ? `/sprite/map/${mapX}_${mapY}.webp?v=${squaresV}` : undefined;
    // the minimap: the scene's own minimap image of a square it has loaded (the game's, 4 pixels a tile), else the
    // exported one; never a square loaded for the minimap alone (on a phone one would load and drop again each frame
    // its edge passed out of the view's reach, and hold the view's own squares back). Above the ground (a dungeon's
    // upper rooms, an upper floor) it is that plane's own, where the loaded square has one.
    const minimapUrl = (mapX: number, mapY: number) => {
        const id = getMapSquareId(mapX, mapY);
        const level = scene?.minimapLevel() ?? 0;
        if (level > 0) return mapViewer.academyMinimapUpper.get(id * 4 + level);
        return mapViewer.minimapImageUrls.get(id) ?? squareUrl(mapX, mapY);
    };
    const getDots = (reach: number): MinimapDot[] => (scene ? scene.dots(reach) : []);
    const getPosition = () => {
        const [x, y] = scene ? scene.lookAt() : [mapViewer.camera.getPosX(), mapViewer.camera.getPosZ()];
        return { x, y };
    };
    const openWorldMap = () => {
        setWorldMapOpen(true);
        if (live) {
            live.worldMapOpen = true;
            live.poll();
        }
    };
    const closeWorldMap = () => {
        setWorldMapOpen(false);
        if (live) live.worldMapOpen = false;
        renderer.canvas.focus();
    };
    const getMarkers = (): WorldMapMarker[] => {
        const markers: WorldMapMarker[] = [];
        if (live && !replay) {
            for (const [key, x, z, level] of live.roster) {
                const row = live.rows.get(key);
                markers.push({
                    key,
                    x: x + 0.5,
                    y: z + 0.5,
                    label: `${live.nameOf(key)}${row?.combat ? ` (level-${row.combat})` : ""}${level > 0 ? `, floor ${level}` : ""}`,
                    color: key === live.followName ? "#ff981f" : "#ffffff",
                });
            }
        }
        const [x, y] = scene ? scene.lookAt() : [mapViewer.camera.getPosX(), mapViewer.camera.getPosZ()];
        markers.push({ key: "camera", x, y, label: "The camera", color: "#00ffff" });
        return markers;
    };

    return (
        <div className={"map-viewer max-height" + (PHONE ? " mobile" : "") + (replay ? " replaying" : "")}>
            <div className="live-overlay-container">
                <canvas ref={names} className="live-overlay" />
            </div>
            <div className="hud left-top">
                <MinimapContainer
                    yawDegrees={(2047 - yaw) * RS_TO_DEGREES}
                    onCompassClick={() => mapViewer.camera.setYaw(0)}
                    onWorldMapClick={openWorldMap}
                    getPosition={getPosition}
                    loadMapImageUrl={minimapUrl}
                    getDots={getDots}
                    onMapClick={(x, z) => (replay ? undefined : live?.lookOver(x, z))}
                />
            </div>
            {replay && <ReplayBar replay={replay} />}
            {live && (
                <Dock
                    live={live}
                    tab={tab}
                    setTab={setTab}
                    mine={mine}
                    replay={replay}
                    queue={queue}
                    play={play}
                    goLive={goLive}
                    follow={(name) => {
                        goLive();
                        live.goTo(replay?.world || live.world, name);
                    }}
                />
            )}
            <WorldMapModal
                isOpen={worldMapOpen}
                onRequestClose={closeWorldMap}
                onMapClick={(x, y) => {
                    if (!replay) live?.lookOver(x, y);
                    closeWorldMap();
                }}
                getPosition={getPosition}
                loadMapImageUrl={squareUrl}
                getMarkers={getMarkers}
                onMarkerClick={(marker) => {
                    if (!live || marker.key === "camera") return;
                    live.goToPlayer(marker.key);
                    closeWorldMap();
                }}
            />
            <div ref={holder} style={{ width: "100%", height: "100%" }} tabIndex={0} />
        </div>
    );
}

/** rs-world's Live panel: the world (Express, Normal, Quest) and how far behind it is, who is online, find a player,
 *  and the list a click follows from. */
type Tab = "live" | "panels" | "replays" | "info";
type DockProps = {
    live: LiveMap;
    tab?: Tab;
    setTab: (t?: Tab) => void;
    mine: Mine[];
    replay?: Replay;
    queue?: Queue;
    play: (row: ReplayRow, queue?: Queue) => void;
    goLive: () => void;
    follow: (name: string) => void;
};

/** The list the page's address asks for (the League page's links): ?bot=<name> a bot's replays and Bench runs, ?replays=picks|brackets|bench one of the lists. */
function listAsked(): { view: ListView; bot: string } | undefined {
    const q = new URLSearchParams(window.location.search);
    const bot = q.get("bot")?.trim();
    if (bot) return { view: "bot", bot };
    const view = q.get("replays");
    return view === "picks" || view === "brackets" || view === "bench" ? { view, bot: "" } : undefined;
}

/** The dock: its tabs (the link home; Live; Panels while following someone; Replays; Info) and the one open above them. A tab's second
 *  click folds it; following no one, the Panels tab goes. While a replay plays, Replays opens its Replay panel and a
 *  second click its lists (their Back returns), and Live goes back to the live map. */
function Dock({ live, tab, setTab, mine, replay, queue, play, goLive, follow }: DockProps): JSX.Element {
    useVersion(live);
    const [listed, setListed] = useState(false);
    const [lists, setLists] = useState<{ view: ListView; bot: string }>(listAsked() ?? { view: "picks", bot: "" });
    const followed = replay ? undefined : live.followName;
    const open = tab === "panels" && !followed ? undefined : tab;
    const tabs: [Tab, string][] = [["live", "Live"], ...(followed ? ([["panels", "Panels"]] as [Tab, string][]) : []), ["replays", "Replays"], ["info", "Info"]];
    const fold = () => setTab(undefined);
    const choose = (t: Tab) => {
        if (t === "live" && replay) {
            goLive();
            return setTab("live");
        }
        if (t === "replays" && open !== "replays") setListed(!replay);
        else if (t === "replays" && replay && !listed) return setListed(true);
        setTab(open === t ? undefined : t);
    };
    // a replay picked from a list: its panel, and on a phone the fight in clear view
    const pick = (row: ReplayRow, q?: Queue) => {
        play(row, q);
        setListed(false);
        if (PHONE) setTab(undefined);
    };
    const world = replay?.world || live.world;
    return (
        <div className="live-hud">
            {open === "live" && <LivePanel live={live} fold={fold} mine={mine} />}
            {open === "panels" && <PanelsBox live={live} fold={fold} />}
            {open === "replays" && replay && !listed && <ReplayBox replay={replay} queue={queue} fold={fold} play={pick} />}
            {open === "replays" && (!replay || listed) && (
                <ReplaysBox
                    world={world}
                    worldName={live.worlds.find((w) => w.id === world)?.name ?? ""}
                    view={lists.view}
                    bot={lists.bot}
                    setList={(view, bot) => setLists({ view, bot })}
                    fold={fold}
                    play={pick}
                    follow={follow}
                    watching={replay ? { id: replay.id, title: replay.body?.title || replay.sides.map((n) => replay.nameOf(n)).join(" v ") || "a replay" } : undefined}
                    back={() => setListed(false)}
                />
            )}
            {open === "info" && <InfoBox fold={fold} />}
            <div className="live-tabs" role="tablist">
                <a className="live-tab live-home rs-border rs-background" href="/" title="The OSRS Academy website">
                    {PHONE ? "Academy" : "OSRS Academy"}
                </a>
                {tabs.map(([t, label]) => (
                    <div
                        key={t}
                        role="tab"
                        aria-selected={open === t}
                        className={"live-tab rs-border rs-background" + (t === "info" ? " live-info" : "") + (open === t ? " on" : "")}
                        title={t === "info" ? label : undefined}
                        aria-label={t === "info" ? label : undefined}
                        onClick={() => choose(t)}
                    >
                        {t === "live" && <span className={"live-dot " + live.status} />}
                        {t === "info" ? "?" : label}
                    </div>
                ))}
            </div>
        </div>
    );
}

function LivePanel({ live, fold, mine }: { live: LiveMap; fold: () => void; mine: Mine[] }): JSX.Element {
    const [search, setSearch] = useState(live.playerFilter);
    const [shown, setShown] = useState(50);
    const players = live.listPlayers();
    const followed = live.followName;
    // the feed carries at most its cap of players; the world list counts everyone on the world
    const total = live.worlds.find((w) => w.id === live.world)?.players ?? KINDS.reduce((n, [k]) => n + (live.counts[k] || 0), 0);
    return (
        <div className="live-panel live-box rs-border rs-background">
            <div className="live-header" onClick={fold}>
                <span className={"live-dot " + live.status} />
                <span className="live-title">Live</span>
                <span className="live-host" title="Everything here is as it was five minutes ago">
                    5 min behind
                </span>
                <span className="live-toggle">-</span>
            </div>
            <>
                    <div className="live-step" role="group" aria-label="Roofs">
                        <button className={"live-button" + (live.roofs ? " on" : "")} onClick={() => live.setRoofs(true)}>
                            Roofs on
                        </button>
                        <button className={"live-button" + (live.roofs ? "" : " on")} onClick={() => live.setRoofs(false)}>
                            Roofs off
                        </button>
                    </div>
                    <div className="live-worlds" role="group" aria-label="World">
                        {live.worlds.map((w) => (
                            <button
                                key={w.id}
                                className={"live-button" + (w.id === live.world ? " on" : "")}
                                disabled={!w.online}
                                onClick={() => live.setWorld(w.id)}
                            >
                                {w.name} <span className="live-dim">{w.online ? fmt(w.players) : "off"}</span>
                            </button>
                        ))}
                    </div>
                    {live.error && <div className="live-error">{live.error}</div>}
                    <Yours live={live} mine={mine} />
                    <div className="live-stats" title={KINDS.map(([k, name]) => `${name} ${fmt(live.counts[k] || 0)}`).join(" · ")}>
                        <span className="live-value">{fmt(total)}</span> online
                    </div>
                    {followed && (
                        <div className="live-follow">
                            Following <span className="live-name">{live.nameOf(followed)}</span>
                            {!live.followedInView() && <span className="live-dim"> (finding)</span>}
                            <button className="live-button" onClick={() => live.unfollow()}>
                                Stop
                            </button>
                        </div>
                    )}
                    <div className="live-step">
                        <button className="live-button" disabled={!players.length} onClick={() => live.followAdjacent(-1)}>
                            Prev
                        </button>
                        <button className="live-button" disabled={!players.length} onClick={() => live.followAdjacent(1)}>
                            Next
                        </button>
                    </div>
                    <input
                        className="live-search"
                        placeholder="Find a player..."
                        value={search}
                        maxLength={12}
                        onChange={(e) => {
                            live.playerFilter = e.target.value;
                            setSearch(e.target.value);
                            setShown(50);
                        }}
                        onKeyDown={(e) => {
                            if (e.key === "Enter" && players.length) live.goToPlayer(players[0][0]);
                        }}
                    />
                    <div
                        className="live-players"
                        onScroll={(e) => {
                            const l = e.currentTarget;
                            if (l.scrollTop + l.clientHeight >= l.scrollHeight - 100) setShown((n) => n + 50);
                        }}
                    >
                        {players.slice(0, shown).map(([key, x, z, level]) => {
                            const row = live.rows.get(key);
                            return (
                                <div
                                    key={key}
                                    className={"live-player" + (key === followed ? " followed" : "")}
                                    title={`${x}, ${z}${level > 0 ? `, floor ${level}` : ""}`}
                                    onClick={() => live.goToPlayer(key)}
                                >
                                    <span className="live-name">{live.nameOf(key)}</span>
                                    {row?.combat ? <span className="live-dim">cb {row.combat}</span> : null}
                                </div>
                            );
                        })}
                        {!players.length && <div className="live-dim live-more">{live.rosterAt < 0 ? "Waiting for the world..." : "No players"}</div>}
                    </div>
            </>
        </div>
    );
}

/** The signed-in visitor's characters on the map's worlds, online first: a click follows one that plays, on its world. */
function Yours({ live, mine }: { live: LiveMap; mine: Mine[] }): JSX.Element | null {
    const shown = mine.filter((c) => live.worlds.some((w) => w.id === c.world)).sort((a, b) => Number(b.online) - Number(a.online) || a.key.localeCompare(b.key));
    if (!shown.length) return null;
    return (
        <div className="live-yours">
            <div className="live-dim">Yours</div>
            {shown.map((c) => (
                <div
                    key={`${c.key}@${c.world}`}
                    className={"live-player" + (c.online ? "" : " off") + (c.key === live.followName && c.world === live.world ? " followed" : "")}
                    title={c.online ? `Follow ${live.nameOf(c.key)}` : `${live.nameOf(c.key)} is offline`}
                    onClick={() => c.online && live.goTo(c.world, c.key)}
                >
                    <span>
                        <span className={"live-dot " + (c.online ? "open" : "closed")} /> <span className="live-name">{live.nameOf(c.key)}</span>
                        {c.ai && <span className="live-dim"> AI</span>}
                    </span>
                    <span className="live-dim">{live.worlds.find((w) => w.id === c.world)?.name}</span>
                </div>
            ))}
        </div>
    );
}

// The followed player's panels: the game's own side panel (interface 548's, 249 x 335) holding its Stats, Worn
// equipment or Inventory tab (ifaces.js), as of five minutes ago.
const PANEL = { origin: [516, 168], frame: [34, 16, 60, 54, 78], tabs: { 1: 320, 3: 149, 4: 387 } as Record<number, number> };
// the top row's stones (combat, stats, quests, inventory, worn, prayer, magic): each one's red back, shown only under the
// open tab as the game shows it, and its icon; the bottom row's backs, none open here
const TOP_BACKS = [38, 39, 40, 41, 42, 43, 44];
const TOP_ICONS = [45, 46, 47, 48, 49, 50, 51];
const BOTTOM_BACKS = [20, 21, 22, 23, 24, 25, 26];
const SKILL_TEXTS: Record<string, number> = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
const EQUIP_SLOTS: Record<string, number> = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
const esc = (s: unknown) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
let IFACES: Record<number, unknown> | null = null;

/** Draws the side panel into [box]: the frame with [tab]'s stone lit and only the [open] tabs' stones live, and the
 *  tab's content from [d] (the player's panels), or [note] while there are none. */
function drawPanel(box: HTMLElement, d: any, tab: number, open: number[], note: string): void {
    const ifaces = (window as any).academyIfaces;
    if (!IFACES || !ifaces) return;
    const key = `${tab}:${open}`;
    if (box.dataset.key !== key) {
        box.innerHTML = '<div class="pw"><div class="pf"><div class="frame"></div><div class="pc"><div class="if"></div></div></div></div>';
        ifaces.render(box.querySelector(".frame"), IFACES[548], {
            origin: PANEL.origin,
            within: PANEL.frame,
            hide: (c: any) => (TOP_BACKS.includes(c.child) && c.child !== TOP_BACKS[tab]) || BOTTOM_BACKS.includes(c.child),
            attrs: (c: any) => {
                const i = Math.max(TOP_BACKS.indexOf(c.child), TOP_ICONS.indexOf(c.child));
                return open.includes(i) ? `data-tab="${i}"` : "";
            },
        });
        box.dataset.key = key;
    }
    const content = box.querySelector(".if") as HTMLElement;
    if (!d) {
        content.innerHTML = `<p class="note">${esc(note)}</p>`;
        return;
    }
    const hooks: Record<string, unknown> = {};
    if (tab === 1) {
        const sk = d.skills || {},
            text: Record<number, string> = {},
            title: Record<number, string> = {};
        for (const [s, ch] of Object.entries(SKILL_TEXTS)) {
            const v = sk[s];
            text[ch] = String(v?.boosted ?? v?.level ?? 1);
            text[ch + 1] = String(v?.level ?? 1);
            title[ch] = title[ch + 1] = `${s}: ${fmt(v?.xp ?? 0)} xp`;
        }
        hooks.text = (c: any) => text[c.child];
        hooks.attrs = (c: any) => (title[c.child] ? `title="${esc(title[c.child])}"` : "");
        hooks.hide = (c: any) => c.child <= 3; // the backing box behind the grid, which the client hides
        hooks.fit = (c: any) => c.child === 149; // the eight rows in the tab's height, no scroll
    }
    if (tab === 3) hooks.items = () => d.inventory || [];
    if (tab === 4) hooks.items = () => Object.entries(d.worn || {}).filter(([s, it]) => it && EQUIP_SLOTS[s] != null).map(([s, it]: [string, any]) => ({ ...it, slot: EQUIP_SLOTS[s] }));
    ifaces.render(content, IFACES[PANEL.tabs[tab]], hooks);
}
// an item whose sprite is missing shows its name instead (the layout's onerror handler; the page's policy allows it by hash)
(window as any).academyImgFail = (img: HTMLImageElement) => img.replaceWith(Object.assign(document.createElement("span"), { className: "nm", textContent: img.dataset.nm || "?" }));

/** The followed player's side panel, as of five minutes ago: its Stats, Worn equipment or Inventory, chosen by the
 *  game's own tab stones as in the game; a line over it names them. */
function PanelsBox({ live, fold }: { live: LiveMap; fold: () => void }): JSX.Element {
    const [panel, setPanel] = useState<any>(null);
    const [ready, setReady] = useState(!!IFACES);
    const [tab, setTab] = useState(1);
    const box = useRef<HTMLDivElement>(null);
    const followed = live.followName!;
    const world = live.worlds.find((w) => w.id === live.world);
    const open = panel?.private ? [1] : [1, 3, 4];
    const shown = open.includes(tab) ? tab : 1;

    useEffect(() => {
        (window as any).academyIfaces?.load().then((d: Record<number, unknown>) => {
            IFACES = d;
            setReady(true);
        });
    }, []);
    useEffect(() => {
        setPanel(null);
        let gone = false;
        const ask = async () => {
            try {
                const r = await fetch(`/api/map/player?world=${live.world}&name=${encodeURIComponent(followed)}`);
                const d = await r.json();
                if (!gone) setPanel(r.ok ? d : null);
            } catch {
                if (!gone) setPanel(null);
            }
        };
        ask();
        const id = setInterval(ask, 5000);
        return () => {
            gone = true;
            clearInterval(id);
        };
    }, [followed, live]);
    useEffect(() => {
        if (ready && box.current) drawPanel(box.current, panel, shown, open, "Their panels show once they have been on the map five minutes.");
    }, [panel, ready, shown, open.length]);

    const name = live.nameOf(followed);
    return (
        <div className="lm-side live-box" role="dialog" aria-label={`${name}'s panels`}>
            <div className="lm-side-head">
                <span className="live-name">{name}</span>
                {panel && <span className="live-dim">{` cb ${panel.combat} · total ${fmt(panel.total)}`}</span>}
                {world?.hiscores && <a href={`/player?world=${live.world}&name=${encodeURIComponent(followed)}`}>Hiscores</a>}
                <span className="info-close" onClick={fold}>
                    x
                </span>
            </div>
            {panel?.private && <div className="lm-side-head live-dim">Their bank is private: no worn items or backpack.</div>}
            <div
                className="lm-panel"
                ref={box}
                onClick={(e) => {
                    const t = Number((e.target as HTMLElement).closest("[data-tab]")?.getAttribute("data-tab"));
                    if (open.includes(t)) setTab(t);
                }}
            />
        </div>
    );
}

/** rs-world's Info: what the map is and how to move about it. */
function InfoBox({ fold }: { fold: () => void }): JSX.Element {
    return (
        <div className="info-popup live-box rs-border rs-background" role="dialog" aria-label="The live map">
            <div className="info-title">
                The live map
                <span className="info-close" onClick={fold}>
                    x
                </span>
            </div>
            <p>The world drawn from the game's own cache, with everyone in it where they were five minutes ago.</p>
            <p>
                {isTouchDevice
                    ? "One finger moves over the ground. Two fingers pinch to zoom, twist to turn and slide up or down to tilt. "
                    : "Drag to turn and tilt around what you look at, as the game's camera does; right-drag to move over the ground; the wheel to zoom; the arrow keys turn and tilt, and WASD flies (letting go of whoever you follow). "}
                {isTouchDevice
                    ? "A tap on the minimap goes there; the globe opens the world map. Tap a name or a list entry to follow them."
                    : "A click on the minimap goes there; the globe opens the world map. Click a name or a list entry to follow them; once you fly off, Space puts the camera back on them, and held keeps it there."}
            </p>
            <p>
                Replays plays the League's kept fights here, tick by tick
                {isTouchDevice
                    ? "."
                    : ": K plays or pauses, the comma and the period step a tick back and on. Space puts the camera on a fighter as it looks now (the name last clicked in the panel, else the first), and held keeps it there. Dragging circles the fight; WASD lets it go."}
            </p>
            <div className="info-links">
                <a href="/">
                    <span className="info-label">Site</span> OSRS Academy
                </a>
            </div>
        </div>
    );
}
