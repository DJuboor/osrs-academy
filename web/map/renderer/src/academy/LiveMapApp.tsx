// academy: the website's live map (/map): the viewer's own app (the scene, the minimap with its globe, the world map)
// with rs-world's live panels on it, fed by LiveMap, or by a League replay (Replay: /map?replay=<id>&world=<w>) in its
// place. The panels share one dock, as the game's side tabs do: Live, the followed player's Panels, Replays, or Info,
// one at a time. The page (web/pages/map.html) holds the root and loads this bundle; ifaces.js, loaded beside it, draws
// the followed player's game panels.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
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
import { fetchObjSpawns } from "../mapviewer/data/obj/ObjSpawn";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { renderDataLoaderSerializer } from "../mapviewer/worker/RenderDataLoader";
import { RenderDataWorkerPool } from "../mapviewer/worker/RenderDataWorkerPool";
import { RS_TO_DEGREES } from "../rs/MathConstants";
import { Bzip2 } from "../rs/compression/Bzip2";
import { Gzip } from "../rs/compression/Gzip";
import { getMapSquareId } from "../rs/map/MapFileIndex";
import { isTouchDevice } from "../util/DeviceUtil";
import { PHONE } from "./Entity";
import "./InfoPanel.css";
import { LiveMap, MIN_CAMERA_HEIGHT, typing } from "./LiveMap";
import "./LivePanel.css";
import { keepPlace, keptPlace } from "./Lost";
import { Players } from "./Players";
import { Replay, fetchEarly, shortName, taskOf } from "./Replay";
import { BracketPanel } from "./BracketPanel";
import { AI_PLAY, ListSpot, ListView, Queue, ReplayBar, ReplayBox, ReplayNpcs, ReplayRow, ReplaysBox, tournamentQueue, useVersion as useReplayVersion } from "./ReplayPanels";
import { GameButton, GameWindow } from "./GameWindow";
import { SidePanel, livePanel } from "./SidePanel";

/** The farthest a phone draws, in tiles: the most that kept Safari's page under about 500 MB on an iPhone while
 *  panning (each 530 map square is up to 10 MB of geometry). A desktop goes to rs-world's 512. */
const PHONE_MAX_DISTANCE = 96;
const NO_CACHE = { match: async () => undefined, matchAll: async () => [], put: async () => undefined } as unknown as Cache;
const fmt = (n: number) => Number(n).toLocaleString("en-US");
/** The site's name (the page's data-site, config.yaml web.name): the dock's link home. */
const SITE = (typeof document !== "undefined" && document.body.dataset.site) || "OSRS Academy";
// with AI play off the characters the world's own services play are all trained fighters: one Trained bots count
const KINDS: [string, string][] = AI_PLAY ? [["humans", "Humans"], ["ai", "AI"], ["rl", "RL agents"], ["bots", "Game bots"]] : [["humans", "Humans"], ["rl", "Trained bots"], ["bots", "Game bots"]];
const count = (counts: Record<string, number>, k: string) => (counts[k] || 0) + (!AI_PLAY && k === "rl" ? counts.ai || 0 : 0);

type Loaded = { mapViewer: MapViewer; players: Players; squares: Set<number>; squaresV: number; first?: First };
/** The replay a task's link opens in the live map's place (the Bench's play icons), or a tournament's first round (the
 *  Open ladder's tournament Replay), and the list it was picked from. */
type First = { id: string; world: number; queue: Queue };
/** One of the signed-in visitor's characters (the Account page's list): its key, world and whether it plays now. */
type Mine = { key: string; world: number; online: boolean; ai: boolean };
const MINE_MS = 120000; // how often the list is asked again (the site counts account requests an address makes)
const CHAIN_PAUSE_MS = 2500; // a tournament's round held at its end before the next one plays

export function mount(root: HTMLElement): void {
    ReactDOM.createRoot(root).render(<LiveMapApp />);
}

async function load(say: (percent: number) => void): Promise<Loaded> {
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
    const [cache, objSpawns] = await Promise.all([
        loadCacheFiles(info, undefined, (p) => say(((100 * p.current) / p.total) | 0)),
        fetchObjSpawns(),
    ]);
    WebGLMapViewerRenderer.academyLoadNpcs = false; // the players are the feed's; the viewer's spawn list stays out
    // a tile's link loads no squares until the camera is over it, a followed player's until the roster says where they
    // are (LiveMap.releaseHold)
    const q = new URLSearchParams(window.location.search);
    WebGLMapViewerRenderer.academyHoldAtFirst = (!!q.get("follow") || !!q.get("tile")) && !q.get("replay");
    const mapViewer = new MapViewer(workerPool, cacheList, objSpawns, [], NO_CACHE, WEBGL, cache);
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
    const [percent, setPercent] = useState<number>();
    const [error, setError] = useState("");
    useEffect(() => {
        // a replay's link: its fight is asked for while the cache loads, not after
        const q = new URLSearchParams(window.location.search);
        const asked = q.get("replay");
        if (asked) fetchEarly(Number(q.get("world")) || 0, asked);
        Promise.all([load(setPercent), asked ? undefined : q.get("tournament") ? tournamentFirst(q) : taskFirst(q)])
            .then(([l, first]) => setLoaded({ ...l, first }))
            .catch((e) => {
                console.error(e);
                setError("Map failed to load: " + (e?.message || e));
            });
    }, []);
    if (!loaded) return error ? <div className="center-container max-height content-text">{error}</div> : <LoadingBox percent={percent} />;
    return <LiveMapView {...loaded} />;
}

/** A task's link (?replays=bench&task=<key>, the Bench's play icons): its first run on the Bench's list, asked for while
 *  the cache loads, so the map opens on it (its squares the first loaded); none where the task has no run kept. */
async function taskFirst(q: URLSearchParams): Promise<First | undefined> {
    const task = q.get("task");
    if (q.get("replays") !== "bench" || !task || !AI_PLAY) return undefined;
    const asked = Number(q.get("world")) || 0;
    try {
        const r = await fetch(`/api/league/replays?view=bench${asked ? `&world=${asked}` : ""}`);
        const d = r.ok ? await r.json() : null;
        const items: ReplayRow[] = (d?.items ?? []).filter((x: ReplayRow) => x.id && taskOf(x.arena) === task);
        if (!items.length) return undefined;
        const world = asked || Number(d.world) || 0;
        fetchEarly(world, items[0].id!);
        return { id: items[0].id!, world, queue: { items } };
    } catch {
        return undefined;
    }
}

/** A tournament's link (?tournament=<id>&world=<w>, the Open ladder's Replay): its whole bracket, round by round, played
 *  through from its first round; none where none of its rounds kept a replay. */
async function tournamentFirst(q: URLSearchParams): Promise<First | undefined> {
    const queue = await tournamentQueue(Number(q.get("world")) || 0, q.get("tournament")!);
    if (!queue) return undefined;
    const world = queue.world || 0; // a link may name none: the one that kept it
    fetchEarly(world, queue.items[0].id!);
    return { id: queue.items[0].id!, world, queue };
}

function useVersion(live: LiveMap | undefined): void {
    const [, setVersion] = useState(0);
    useEffect(() => {
        const id = setInterval(() => setVersion(live?.version ?? 0), 250);
        return () => clearInterval(id);
    }, [live]);
}

function LiveMapView({ mapViewer, players, squares, squaresV, first }: Loaded): JSX.Element {
    const renderer = mapViewer.renderer as WebGLMapViewerRenderer;
    const holder = useRef<HTMLDivElement>(null);
    const names = useRef<HTMLCanvasElement>(null);
    const [live, setLive] = useState<LiveMap>();
    const [yaw, setYaw] = useState(mapViewer.camera.getYaw());
    const [worldMapOpen, setWorldMapOpen] = useState(false);
    const asked = new URLSearchParams(window.location.search).get("replay");
    const [listed, setListed] = useState(false);
    const [tab, setTab] = useState<Tab | undefined>(listAsked() ? "replays" : isTouchDevice ? undefined : asked || first ? "replays" : "live"); // a phone opens with the map clear
    const [mine, setMine] = useState<Mine[]>([]);
    const [replay, setReplay] = useState<Replay>();
    const [queue, setQueue] = useState<Queue>();
    const [lost, setLost] = useState(false);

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
            const kept = keptPlace(asked);
            r = watch(l, asked, kept?.world || l.world);
            if (kept) {
                setQueue(kept.queue);
                resume(r, kept.tick, kept.playing);
            }
        } else if (first) {
            l.loadWorlds();
            r = watch(l, first.id, first.world);
            setQueue(first.queue);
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

    // the browser took the graphics away: the page is opened again where it was, once it is looked at
    useEffect(() => {
        const reopen = (): void => {
            if (document.hidden) return document.addEventListener("visibilitychange", reopen, { once: true });
            if (live && !replay && !live.followName) {
                const u = new URL(window.location.href);
                u.searchParams.set("tile", live.lookAt().map(Math.floor).join(","));
                window.history.replaceState(null, "", u);
            }
            if (!keepPlace(replay && { id: replay.id, world: replay.world, queue, tick: replay.i, playing: replay.playing })) return setLost(true);
            window.location.reload();
        };
        renderer.canvas.addEventListener("webglcontextlost", reopen);
        return () => renderer.canvas.removeEventListener("webglcontextlost", reopen);
    }, [renderer, live, replay, queue]);

    // Direct links to the bundled Bench games should page through the other baselines,
    // including when the world's live Picks feed is offline.
    useEffect(() => {
        if (!replay || queue) return;
        const controller = new AbortController();
        const view = replay.id.startsWith("bench-") ? "bench" : "picks";
        const world = replay.world ? `&world=${replay.world}` : "";
        fetch(`/api/league/replays?view=${view}${world}`, { signal: controller.signal })
            .then((r) => (r.ok ? r.json() : null))
            .then((d) => {
                const items: ReplayRow[] = d?.items ?? [];
                if (!items.length || controller.signal.aborted) return;
                const baselines = items.filter((r) => r.a === "baseline-blue" || r.a === "baseline");
                setQueue({ items: baselines.some((r) => r.id === replay.id) ? baselines : items });
            })
            .catch(() => undefined);
        return () => controller.abort();
    }, [replay, queue]);

    // a tournament's queue plays on: a replay over (its last tick held a moment for the knockout, or one that could not be
    // read) is followed by the next round's, until the final's
    useEffect(() => {
        if (!replay || !queue?.chain) return;
        let over = 0;
        const id = setInterval(() => {
            const done = replay.error || (replay.frames.length > 0 && !replay.playing && replay.i >= replay.frames.length - 1);
            over = done ? over || performance.now() : 0;
            if (!over || performance.now() - over < CHAIN_PAUSE_MS) return;
            const next = queue.items.slice(queue.items.findIndex((r) => r.id === replay.id) + 1).find((r) => r.id);
            clearInterval(id);
            if (next) play(next, queue);
        }, 250);
        return () => clearInterval(id);
    }, [replay, queue]); // eslint-disable-line react-hooks/exhaustive-deps

    /** Plays a League replay in the live feed's place, its link in the address bar. */
    function watch(l: LiveMap, id: string, world: number, bot?: string): Replay {
        replay?.stop();
        l.stop();
        const r = new Replay(mapViewer, players, names.current!, world, id, bot);
        r.roofs = l.roofs;
        r.start();
        r.load();
        setReplay(r);
        (window as any).academyReplay = r;
        const u = new URL(window.location.href);
        u.searchParams.set("replay", id);
        u.searchParams.delete("tournament");
        if (world) u.searchParams.set("world", String(world));
        u.searchParams.delete("follow");
        window.history.replaceState(null, "", u);
        return r;
    }
    const play = (row: ReplayRow, q?: Queue) => {
        if (!live || !row.id) return;
        watch(live, row.id, q?.world || replay?.world || live.world, q?.bot);
        setQueue(q);
    };
    /** Back to the live map from a replay. */
    const goLive = () => {
        setListed(false);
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
    /** The Replays list the replay was picked from (its view and place kept by the dock), the replay playing on. */
    const back = () => {
        setListed(true);
        setTab("replays");
    };
    // Esc while a replay plays: back to its list (not while the world map or a text field has the key)
    useEffect(() => {
        if (!replay || worldMapOpen) return;
        const onKey = (e: KeyboardEvent) => {
            if (e.key !== "Escape" || typing(e)) return;
            e.preventDefault();
            back();
        };
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    }, [replay, live, worldMapOpen]); // eslint-disable-line react-hooks/exhaustive-deps
    const scene = replay ?? live;

    const squareUrl = (mapX: number, mapY: number) =>
        squares.has(mapX * 1000 + mapY) ? `/sprite/map/${mapX}_${mapY}.webp?v=${squaresV}` : undefined;
    // the minimap: the scene's own minimap image of a square it has loaded (the game's, 4 pixels a tile), else the
    // exported one; never a square loaded for the minimap alone (on a phone one would load and drop again each frame
    // its edge passed out of the view's reach, and hold the view's own squares back). Above the ground (a dungeon's
    // upper rooms, an upper floor) it is that plane's own, where the loaded square has one.
    const minimapUrl = (mapX: number, mapY: number) => {
        if (replay && !replay.frames.length) return undefined; // blank until the replay says where it is
        const id = getMapSquareId(mapX, mapY);
        const level = scene?.minimapLevel() ?? 0;
        if (level > 0 && replay?.body?.task !== "castle-wars") {
            const upper = mapViewer.academyMinimapUpper.get(id * 4 + level);
            if (upper) return upper;
        }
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
        markers.push({ key: "camera", x, y, label: "Camera", color: "#00ffff" });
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
            {lost && (
                <button type="button" className="live-button lm-lost" onClick={() => window.location.reload()}>
                    The browser stopped the 3D view. Reload
                </button>
            )}
            {replay && <SceneLoading key={replay.id} replay={replay} />}
            {live && !replay && <GroundLoading live={live} />}
            {replay && <ReplayBar replay={replay} />}
            {replay && queue?.bracket && <BracketPanel bracket={queue.bracket} watching={replay.id} pick={(m) => play(m, queue)} />}
            {replay && <ReplayNpcs replay={replay} />}
            {replay && <ReplayGame key={`game-${replay.id}`} replay={replay} />}
            {live && !replay && <LiveGame live={live} />}
            {live && (
                <Dock
                    live={live}
                    tab={tab}
                    setTab={setTab}
                    listed={listed}
                    setListed={setListed}
                    mine={mine}
                    replay={replay}
                    queue={queue}
                    play={play}
                    goLive={goLive}
                    back={back}
                    follow={(name) => {
                        goLive();
                        live.goTo(replay?.world || live.world, name);
                        setTab(PHONE ? undefined : "panels"); // a fight on now, its bot chosen as a replay's is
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

/** Goes to [tick] of a replay just opened, once its scene is there. */
function resume(replay: Replay, tick: number, playing: boolean): void {
    const id = setInterval(() => {
        if (!replay.error && !(replay.frames.length && replay.sceneReady())) return;
        clearInterval(id);
        if (replay.error) return;
        replay.seek(tick);
        if (playing) replay.toggle();
    }, 100);
}

/** The game's own box while a region loads (rt4 Fonts.drawTextOnScreen): "Loading - please wait." in white on black
 *  inside a white rule, with how far it has come under it where that is known. */
function LoadingBox({ percent }: { percent?: number }): JSX.Element {
    const box = useRef<HTMLDivElement>(null);
    // each line centred on a whole pixel, as the client's own centring rounds down (a half-pixel start blurs the font)
    useLayoutEffect(() => {
        const lines = [...(box.current?.children ?? [])] as HTMLElement[];
        for (const l of lines) l.style.paddingLeft = "0";
        const widths = lines.map((l) => l.firstElementChild!.getBoundingClientRect().width);
        const most = Math.max(...widths);
        lines.forEach((l, i) => (l.style.paddingLeft = `${Math.floor((most - widths[i]) / 2)}px`));
    });
    return (
        <div className="lm-loading" role="status">
            <div className="lm-loading-box" ref={box}>
                <div>
                    <span>Loading - please wait.</span>
                </div>
                {percent !== undefined && (
                    <div>
                        <span>({percent}%)</span>
                    </div>
                )}
            </div>
        </div>
    );
}

/** [LoadingBox] over the world until a replay's fight is drawn. */
function SceneLoading({ replay }: { replay: Replay }): JSX.Element | null {
    const [ready, setReady] = useState(false);
    const [, setTick] = useState(0);
    useEffect(() => {
        const id = setInterval(() => {
            if (replay.sceneReady()) {
                setReady(true);
                clearInterval(id);
            } else setTick((n) => n + 1);
        }, 200);
        return () => clearInterval(id);
    }, [replay]);
    return ready ? null : <LoadingBox percent={replay.loadPercent()} />;
}

/** [LoadingBox] while the ground the camera looks at is not drawn yet. */
function GroundLoading({ live }: { live: LiveMap }): JSX.Element | null {
    const [shown, setShown] = useState(true);
    useEffect(() => {
        const id = setInterval(() => setShown(live.groundShown()), 200);
        return () => clearInterval(id);
    }, [live]);
    return shown ? null : <LoadingBox />;
}

/** A replay's game window, at the tick shown. */
function ReplayGame({ replay }: { replay: Replay }): JSX.Element | null {
    useReplayVersion(replay, 100);
    const sheet = replay.sheet();
    return <>
        {sheet && <GameWindow sheet={sheet} follow={(n) => replay.choose(n, false)} nameOf={(n) => (replay.sides.includes(n) ? replay.nameOf(n) : shortName(n))} colourOf={(n) => replay.colourOf(n)} />}
        {replay.storeSide !== undefined && <BaseStore replay={replay} side={replay.storeSide} />}
    </>;
}

const clayItems: Record<number, string> = {
    14122:"Pickaxe", 14132:"Hatchet", 14142:"Harpoon", 14152:"Net", 14162:"Food",
    14172:"Barrier", 14182:"Clay", 14192:"Bow", 14202:"Arrows", 14215:"Potion",
    14287:"Scimitar", 14297:"Dagger", 14307:"Warhammer", 14317:"Robe top", 14327:"Robe bottom",
    14337:"Hat", 14347:"Platebody", 14357:"Platelegs", 14367:"Helm", 14377:"Staff",
    14391:"Leather body", 14401:"Chaps", 14411:"Coif", 14422:"Pouch",
};

function clayStock(id: number): string {
    if (id === 12850 || id === 12851) return id === 12850 ? "Elemental runes" : "Catalytic runes";
    for (const [base, name] of Object.entries(clayItems)) {
        const tier = (id - Number(base)) / (name === "Arrows" ? 1 : name === "Potion" ? -2 : 2) + 1;
        if (Number.isInteger(tier) && tier >= 1 && tier <= 5) return `T${tier} ${name}`;
    }
    return "Item " + id;
}

function BaseStore({ replay, side }: { replay: Replay; side: number }): JSX.Element {
    // Stores are sparse, absolute snapshots, including empty ones. Seek backwards as well as forwards.
    let items: number[][] | undefined;
    for (let i = replay.i; i >= 0 && !items; i--) items = replay.frames[i].stores?.[side];
    return <section className="rp-stock rs-border rs-background" aria-label="Team supplies">
        <header>
            {["Blue", "Red"].map((team, i) => <button key={team} aria-pressed={side === i}
                onClick={() => replay.showStore(i)}>{team}</button>)}
            Base · tick {replay.i}
            <button aria-label="Close supplies" onClick={() => replay.showStore()}>×</button>
        </header>
        {!items ? <p>No stock recorded yet</p> : !items.length ? <p>Store empty</p> :
            items.map(([id, count]) => <div key={id}>
                <img src={`/sprite/item/${id}.png`} alt="" />{clayStock(id)}<b>{count.toLocaleString()}</b>
            </div>)}
    </section>;
}

/** The live map's game window, while it looks at a game its feed says something of. */
function LiveGame({ live }: { live: LiveMap }): JSX.Element | null {
    useVersion(live);
    const sheet = live.game();
    return sheet ? <GameWindow sheet={sheet} follow={(n) => live.follow(n)} nameOf={(n) => live.nameOf(n)} colourOf={() => "#ffffff"} /> : null;
}

/** rs-world's Live panel: the world (Express, Normal, Quest) and how far behind it is, who is online, find a player,
 *  and the list a click follows from. */
type Tab = "live" | "panels" | "replays" | "info";
type DockProps = {
    live: LiveMap;
    tab?: Tab;
    setTab: (t?: Tab) => void;
    /** whether Replays shows its lists over a playing replay (else the Replay panel) */
    listed: boolean;
    setListed: (on: boolean) => void;
    mine: Mine[];
    replay?: Replay;
    queue?: Queue;
    play: (row: ReplayRow, queue?: Queue) => void;
    goLive: () => void;
    back: () => void;
    follow: (name: string) => void;
};

/** The list the page's address asks for (the League page's links): ?bot=<name> a bot's replays and Bench runs, ?replays=picks|ladder|bench one of the lists (brackets, the Ladder's older name, the Ladder; ?task=<key> keeps one task's, ReplaysBox). */
function listAsked(): { view: ListView; bot: string } | undefined {
    const q = new URLSearchParams(window.location.search);
    const bot = q.get("bot")?.trim();
    if (bot) return { view: "bot", bot };
    if (q.has("tournament")) return { view: "ladder", bot: "" };
    const view = q.get("replays") === "brackets" ? "ladder" : q.get("replays");
    return view === "picks" || view === "ladder" || (view === "bench" && AI_PLAY) ? { view, bot: "" } : undefined;
}

/** The dock: its tabs (the link home; Live; Panels while following someone; Replays; Info) and the one open above them. A tab's second click folds it; following no one, the Panels tab goes.
 *  While a replay plays, Replays (and the Replay panel's Back, and Esc) opens the list it came from, where it was left, the
 *  replay playing on under it; the list's Back returns to the Replay panel. Only Live leaves it for the live map. */
function Dock({ live, tab, setTab, listed, setListed, mine, replay, queue, play, goLive, back, follow }: DockProps): JSX.Element {
    useVersion(live);
    const [lists, setLists] = useState<{ view: ListView; bot: string }>(listAsked() ?? { view: "picks", bot: "" });
    const spot = useRef<ListSpot>(); // where the lists were when a replay was picked, for the way back
    const world = replay?.world || live.world;
    // Picks can be empty while tournaments are available. Fetch the chosen list when opened.
    const followed = replay ? undefined : live.followName;
    const open = tab === "panels" && !followed ? undefined : tab;
    const tabs: [Tab, string][] = [
        ["live", "Live"],
        ...(followed ? ([["panels", "Panels"]] as [Tab, string][]) : []),
        ["replays", "Replays"],
        ["info", "Info"],
    ];
    const fold = () => setTab(undefined);
    const choose = (t: Tab) => {
        if (t === "live" && replay) {
            goLive();
            return setTab("live");
        }
        if (t === "replays" && replay && !(listed && open === "replays")) return back();
        setTab(open === t ? undefined : t);
    };
    // a replay picked from a list: its panel, and on a phone the fight in clear view
    const pick = (row: ReplayRow, q?: Queue) => {
        play(row, q);
        setListed(false);
        if (PHONE) setTab(undefined);
    };
    return (
        <div className="live-hud">
            {open === "live" && <LivePanel live={live} fold={fold} mine={mine} />}
            {open === "panels" && <PanelsBox live={live} fold={fold} />}
            {open === "replays" && replay && !listed && <ReplayBox replay={replay} queue={queue} fold={fold} play={pick} back={back} />}
            {open === "replays" && (!replay || listed) && (
                <ReplaysBox
                    world={world}
                    nameOf={(id) => live.worlds.find((w) => w.id === id)?.name ?? ""}
                    view={lists.view}
                    bot={lists.bot}
                    setList={(view, bot) => setLists({ view, bot })}
                    fold={fold}
                    play={pick}
                    follow={follow}
                    watching={replay ? { id: replay.id, title: replay.title() } : undefined}
                    back={() => setListed(false)}
                    spot={spot}
                />
            )}
            {open === "info" && <InfoBox fold={fold} />}
            <div className="live-tabs" role="group" aria-label="Map controls">
                <a className="live-tab live-home" href="/" title="Website">
                    {SITE.replace(/^OSRS /, "")}
                </a>
                {tabs.map(([t, label]) => (
                    <button
                        key={t}
                        type="button"
                        aria-pressed={open === t}
                        className={"live-tab" + (t === "info" ? " live-info" : "") + (open === t ? " on" : "")}
                        title={t === "info" ? label : undefined}
                        aria-label={t === "info" ? label : undefined}
                        onClick={() => choose(t)}
                    >
                        {t === "live" && <span className={"live-dot " + live.status} />}
                        {t === "info" ? "?" : label}
                    </button>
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
    const total = live.worlds.find((w) => w.id === live.world)?.players ?? KINDS.reduce((n, [k]) => n + count(live.counts, k), 0);
    return (
        <div className="live-panel live-box rs-border rs-background">
            <button type="button" className="live-header" onClick={fold} aria-label="Collapse live players">
                <span className="live-title">Players</span>
                <span className="live-host">5 min delay</span>
                <span className="live-toggle">−</span>
            </button>
            <div className="live-worlds" role="group" aria-label="World">
                {live.worlds.map((w) => (
                    <button
                        key={w.id}
                        className={"live-button" + (w.id === live.world ? " on" : "")}
                        disabled={!w.online}
                        aria-pressed={w.id === live.world}
                        onClick={() => live.setWorld(w.id)}
                    >
                        {w.name} <span className="live-dim">{w.online ? fmt(w.players) : "off"}</span>
                    </button>
                ))}
            </div>
            {live.error && <div className="live-error">{live.error}</div>}
            <Yours live={live} mine={mine} />
            {followed && (
                <div className="live-follow">
                    Following <span className="live-name">{live.nameOf(followed)}</span>
                    {!live.followedInView() && <span className="live-dim"> (finding)</span>}
                    <button className="live-button" onClick={() => live.unfollow()}>
                        Stop
                    </button>
                </div>
            )}
            <div className="live-find">
                <input
                    className="live-search"
                    aria-label="Find a player"
                    placeholder="Find a player to follow…"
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
                <button className="live-button" aria-label="Previous player" title="Previous player" disabled={!players.length} onClick={() => live.followAdjacent(-1)}>‹</button>
                <button className="live-button" aria-label="Next player" title="Next player" disabled={!players.length} onClick={() => live.followAdjacent(1)}>›</button>
            </div>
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
                        <button
                            type="button"
                            key={key}
                            className={"live-player" + (key === followed ? " followed" : "")}
                            aria-label={`Follow ${live.nameOf(key)}`}
                            aria-pressed={key === followed}
                            title={`${x}, ${z}${level > 0 ? `, floor ${level}` : ""}`}
                            onClick={() => live.goToPlayer(key)}
                        >
                            <span className="live-name">{live.nameOf(key)}</span>
                            <span className="live-dim">{key === followed ? "Following" : row?.combat ? `Lvl ${row.combat}` : ""}</span>
                            <span className="live-action" aria-hidden="true">Follow ›</span>
                        </button>
                    );
                })}
                {!players.length && <div className="live-dim live-more">{live.rosterAt < 0 ? "Waiting for world..." : search ? "No matches" : "No players"}</div>}
            </div>
            <div className="live-stats" title={KINDS.map(([k, name]) => `${name} ${fmt(count(live.counts, k))}`).join(" · ")}>
                <span>{search.trim() ? `${fmt(players.length)} of ${fmt(total)} online` : `${fmt(total)} online`}</span>
                {live.game() && <GameButton />}
                <button className="live-button" aria-pressed={live.roofs} onClick={() => live.setRoofs(!live.roofs)}>
                    Roofs {live.roofs ? "on" : "off"}
                </button>
            </div>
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
                    title={c.online ? `Follow ${live.nameOf(c.key)}` : `${live.nameOf(c.key)} offline`}
                    onClick={() => c.online && live.goTo(c.world, c.key)}
                >
                    <span>
                        <span className={"live-dot " + (c.online ? "open" : "closed")} /> <span className="live-name">{live.nameOf(c.key)}</span>
                        {c.ai && AI_PLAY && <span className="live-dim"> AI</span>}
                    </span>
                    <span className="live-dim">{live.worlds.find((w) => w.id === c.world)?.name}</span>
                </div>
            ))}
        </div>
    );
}

/** The followed player's side panel, as of five minutes ago: its Inventory, Levels and Worn equipment (SidePanel); a
 *  line over it names them. */
function PanelsBox({ live, fold }: { live: LiveMap; fold: () => void }): JSX.Element {
    const [panel, setPanel] = useState<any>(null);
    const followed = live.followName!;
    const world = live.worlds.find((w) => w.id === live.world);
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

    const name = live.nameOf(followed);
    return (
        <div className="lm-side live-box" role="dialog" aria-label={`${name}: panels`}>
            <div className="lm-side-head">
                <span className="live-name">{name}</span>
                {panel && <span className="live-dim">{` cb ${panel.combat} · total ${fmt(panel.total)}`}</span>}
                {world?.hiscores && <a href={`/player?world=${live.world}&name=${encodeURIComponent(followed)}`}>Hiscores</a>}
                <span className="info-close" onClick={fold}>
                    x
                </span>
            </div>
            {panel?.private && <div className="lm-side-head live-dim">Bank private: no worn items or backpack.</div>}
            <SidePanel d={livePanel(panel)} note="Panels show after five minutes on the map." />
        </div>
    );
}

/** The map's keys, each with what it does (a touch screen's gestures there). */
const KEYS: [string, string][] = isTouchDevice
    ? [
          ["One finger", "move"],
          ["Pinch", "zoom"],
          ["Twist", "turn"],
          ["Two fingers up/down", "tilt"],
          ["Tap name", "follow"],
      ]
    : [
          ["Drag", "turn and tilt"],
          ["Right-drag", "move"],
          ["Wheel", "zoom"],
          ["Arrows", "turn and tilt"],
          ["WASD", "fly"],
          ["Space", "play or pause"],
          ["F", "back on them (hold: stay)"],
          ["Click name", "follow"],
          ["K", "play or pause"],
          ["Esc", "back to list"],
          [", .", "tick back, on"],
      ];

/** rs-world's Info: the keys. */
function InfoBox({ fold }: { fold: () => void }): JSX.Element {
    return (
        <div className="info-popup live-box rs-border rs-background" role="dialog" aria-label="Keys">
            <div className="info-title">
                Keys
                <span className="info-close" onClick={fold}>
                    x
                </span>
            </div>
            <dl className="info-keys">
                {KEYS.map(([k, what]) => (
                    <div key={k}>
                        <dt>{k}</dt>
                        <dd>{what}</dd>
                    </div>
                ))}
            </dl>
        </div>
    );
}
