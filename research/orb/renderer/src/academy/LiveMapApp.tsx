// academy: the website's live map (/map): the viewer's own app (the scene, the minimap with its globe, the world map,
// the touch joysticks) with rs-world's live panels on it, fed by LiveMap. The page (web/pages/map.html) holds the root
// and loads this bundle; ifaces.js, loaded beside it, draws the followed player's game panels.
import { useEffect, useRef, useState } from "react";
import ReactDOM from "react-dom/client";
import { Joystick } from "react-joystick-component";
import { registerSerializer } from "threads";
import WebFont from "webfontloader";

import { MinimapContainer } from "../components/rs/minimap/MinimapContainer";
import { WorldMapMarker } from "../components/rs/worldmap/WorldMap";
import { WorldMapModal } from "../components/rs/worldmap/WorldMapModal";
import { fetchCacheList, loadCacheFiles } from "../mapviewer/Caches";
import { MapViewer } from "../mapviewer/MapViewer";
import "../mapviewer/MapViewerContainer.css";
import { WEBGL } from "../mapviewer/MapViewerRenderers";
import { fetchNpcSpawns, getNpcSpawnsUrl } from "../mapviewer/data/npc/NpcSpawn";
import { fetchObjSpawns } from "../mapviewer/data/obj/ObjSpawn";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { renderDataLoaderSerializer } from "../mapviewer/worker/RenderDataLoader";
import { RenderDataWorkerPool } from "../mapviewer/worker/RenderDataWorkerPool";
import { RS_TO_DEGREES } from "../rs/MathConstants";
import { Bzip2 } from "../rs/compression/Bzip2";
import { Gzip } from "../rs/compression/Gzip";
import { isTouchDevice } from "../util/DeviceUtil";
import { PHONE } from "./AcademyRenderer";
import "./InfoPanel.css";
import { LiveMap } from "./LiveMap";
import "./LivePanel.css";
import { Players } from "./Players";

/** The farthest a phone draws, in tiles: the most that kept Safari's page under about 500 MB on an iPhone while
 *  panning (each 530 map square is up to 10 MB of geometry). A desktop goes to rs-world's 512. */
const PHONE_MAX_DISTANCE = 96;
const NO_CACHE = { match: async () => undefined, matchAll: async () => [], put: async () => undefined } as unknown as Cache;
const fmt = (n: number) => Number(n).toLocaleString("en-US");
const KINDS: [string, string][] = [["people", "People"], ["ai", "AI"], ["rl", "RL"], ["bots", "Bots"]];

type Loaded = { mapViewer: MapViewer; players: Players; squares: Set<number>; squaresV: number };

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

    useEffect(() => {
        const box = holder.current!;
        box.appendChild(renderer.canvas);
        renderer.start();
        const l = new LiveMap(mapViewer, players, names.current!);
        l.start();
        setLive(l);
        (window as any).academyLiveMap = l; // the page's checks read it
        let raf = requestAnimationFrame(function spin() {
            setYaw(mapViewer.camera.getYaw());
            raf = requestAnimationFrame(spin);
        });
        return () => {
            cancelAnimationFrame(raf);
            l.stop();
            renderer.stop();
            renderer.canvas.remove();
        };
    }, [mapViewer, players, renderer]);

    const squareUrl = (mapX: number, mapY: number) =>
        squares.has(mapX * 1000 + mapY) ? `/sprite/map/${mapX}_${mapY}.webp?v=${squaresV}` : undefined;
    const getPosition = () => {
        const [x, y] = live ? live.lookAt() : [mapViewer.camera.getPosX(), mapViewer.camera.getPosZ()];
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
        if (live) {
            for (const [key, x, z, level] of live.roster) {
                const row = live.rows.get(key);
                markers.push({
                    key,
                    x: x + 0.5,
                    y: z + 0.5,
                    label: `${row?.name || key}${row?.combat ? ` (level-${row.combat})` : ""}${level > 0 ? `, floor ${level}` : ""}`,
                    color: key === live.followName ? "#ff981f" : "#ffffff",
                });
            }
        }
        const [x, y] = live ? live.lookAt() : [mapViewer.camera.getPosX(), mapViewer.camera.getPosZ()];
        markers.push({ key: "camera", x, y, label: "The camera", color: "#00ffff" });
        return markers;
    };

    return (
        <div className={"map-viewer max-height" + (PHONE ? " mobile" : "")}>
            <div className="live-overlay-container">
                <canvas ref={names} className="live-overlay" />
            </div>
            <div className="hud left-top">
                <MinimapContainer
                    yawDegrees={(2047 - yaw) * RS_TO_DEGREES}
                    onCompassClick={() => mapViewer.camera.setYaw(0)}
                    onWorldMapClick={openWorldMap}
                    getPosition={getPosition}
                    loadMapImageUrl={squareUrl}
                />
            </div>
            {live && (
                <div className="live-hud">
                    <InfoPanel live={live} />
                    <LivePanel live={live} />
                </div>
            )}
            <WorldMapModal
                isOpen={worldMapOpen}
                onRequestClose={closeWorldMap}
                onMapClick={(x, y) => {
                    live?.lookOver(x, y);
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
            {isTouchDevice && (
                <div className="joystick-container left" role="group" aria-label="Move camera">
                    <Joystick
                        size={75}
                        baseColor="radial-gradient(circle, #3e3529, #211d17)"
                        stickColor="radial-gradient(circle at 40% 30%, #b39b70, #6d593c)"
                        stickSize={40}
                        move={mapViewer.inputManager.onPositionJoystickMove}
                        stop={mapViewer.inputManager.onPositionJoystickStop}
                    />
                </div>
            )}
            {isTouchDevice && (
                <div className="joystick-container right" role="group" aria-label="Turn camera">
                    <Joystick
                        size={75}
                        baseColor="radial-gradient(circle, #3e3529, #211d17)"
                        stickColor="radial-gradient(circle at 40% 30%, #b39b70, #6d593c)"
                        stickSize={40}
                        move={mapViewer.inputManager.onCameraJoystickMove}
                        stop={mapViewer.inputManager.onCameraJoystickStop}
                    />
                </div>
            )}
            <div ref={holder} style={{ width: "100%", height: "100%" }} tabIndex={0} />
        </div>
    );
}

/** rs-world's Live panel: the world (Express, Normal, Quest) and how far behind it is, who is online, find a player,
 *  and the list a click follows from. */
function LivePanel({ live }: { live: LiveMap }): JSX.Element {
    useVersion(live);
    const [search, setSearch] = useState(live.playerFilter);
    const [collapsed, setCollapsed] = useState(isTouchDevice); // on a phone the panel opens folded: the map is the page
    const [shown, setShown] = useState(50);
    const players = live.listPlayers();
    const followed = live.followName;
    // the feed carries at most its cap of players; the world list counts everyone on the world
    const total = live.worlds.find((w) => w.id === live.world)?.players ?? KINDS.reduce((n, [k]) => n + (live.counts[k] || 0), 0);
    return (
        <div className={"live-panel rs-border rs-background" + (collapsed ? " collapsed" : "")}>
            <div className="live-header" onClick={() => setCollapsed(!collapsed)}>
                <span className={"live-dot " + live.status} />
                <span className="live-title">Live</span>
                <span className="live-host" title="Everything here is as it was five minutes ago">
                    5 min behind
                </span>
                <span className="live-toggle">{collapsed ? "+" : "-"}</span>
            </div>
            {!collapsed && (
                <>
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
                    <div className="live-stats" title={KINDS.map(([k, name]) => `${name} ${fmt(live.counts[k] || 0)}`).join(" · ")}>
                        <span className="live-value">{fmt(total)}</span> online
                    </div>
                    {followed && (
                        <div className="live-follow">
                            Following <span className="live-name">{live.rows.get(followed)?.name || followed}</span>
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
                                    <span className="live-name">{row?.name || key}</span>
                                    {row?.combat ? <span className="live-dim">cb {row.combat}</span> : null}
                                </div>
                            );
                        })}
                        {!players.length && <div className="live-dim live-more">{live.rosterAt < 0 ? "Waiting for the world..." : "No players"}</div>}
                    </div>
                </>
            )}
        </div>
    );
}

// The followed player's panels: the game's own Skills, Worn equipment and Inventory (ifaces.js), as of five minutes ago.
const PANEL = { origin: [516, 168], frame: [34, 16, 60, 54, 78], tabs: { 1: 320, 3: 149, 4: 387 } as Record<number, number> };
const TAB_BACKS = [38, 39, 40, 41, 42, 43, 44];
const SKILL_TEXTS: Record<string, number> = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
const EQUIP_SLOTS: Record<string, number> = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
const esc = (s: unknown) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
let IFACES: Record<number, unknown> | null = null;

function drawPanel(box: HTMLElement, d: any, tab: number): void {
    const ifaces = (window as any).academyIfaces;
    if (!IFACES || !ifaces) return;
    if (box.dataset.tab !== String(tab)) {
        box.innerHTML = '<div class="pw"><div class="pf"><div class="frame"></div><div class="pc"><div class="if"></div></div></div></div>';
        ifaces.render(box.querySelector(".frame"), IFACES[548], { origin: PANEL.origin, within: PANEL.frame, attrs: (c: any) => (TAB_BACKS.indexOf(c.child) === tab ? 'data-lit="1"' : "") });
        box.dataset.tab = String(tab);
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
    ifaces.render(box.querySelector(".if"), IFACES[PANEL.tabs[tab]], hooks);
}
// an item whose sprite is missing shows its name instead (the layout's onerror handler; the page's policy allows it by hash)
(window as any).academyImgFail = (img: HTMLImageElement) => img.replaceWith(Object.assign(document.createElement("span"), { className: "nm", textContent: img.dataset.nm || "?" }));

/** rs-world's Info spot: what the map is and, following someone, their panels and their hiscores. */
function InfoPanel({ live }: { live: LiveMap }): JSX.Element {
    useVersion(live);
    const [open, setOpen] = useState(false);
    const [panel, setPanel] = useState<any>(null);
    const [ready, setReady] = useState(!!IFACES);
    const skills = useRef<HTMLDivElement>(null);
    const worn = useRef<HTMLDivElement>(null);
    const pack = useRef<HTMLDivElement>(null);
    const followed = live.followName;
    const world = live.worlds.find((w) => w.id === live.world);

    useEffect(() => {
        (window as any).academyIfaces?.load().then((d: Record<number, unknown>) => {
            IFACES = d;
            setReady(true);
        });
    }, []);
    useEffect(() => {
        setPanel(null);
        if (!open || !followed) return;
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
    }, [open, followed, live]);
    useEffect(() => {
        if (!panel || !ready) return;
        if (skills.current) drawPanel(skills.current, panel, 1);
        if (!panel.private && worn.current) drawPanel(worn.current, panel, 4);
        if (!panel.private && pack.current) drawPanel(pack.current, panel, 3);
    }, [panel, ready]);

    const name = followed ? live.rows.get(followed)?.name || followed : "";
    return (
        <div className="info-panel">
            {open && (
                <div className="info-popup rs-border rs-background" role="dialog" aria-label="The live map">
                    <div className="info-title">
                        {followed ? name : "The live map"}
                        <span className="info-close" onClick={() => setOpen(false)}>
                            x
                        </span>
                    </div>
                    {followed ? (
                        <>
                            <p>
                                {panel ? `Combat ${panel.combat} · Total ${fmt(panel.total)}` : "Their panels show once they have been on the map five minutes."}
                                {world?.hiscores && (
                                    <>
                                        {" "}
                                        <a href={`/player?world=${live.world}&name=${encodeURIComponent(followed)}`}>Hiscores</a>
                                    </>
                                )}
                            </p>
                            {panel && (
                                <div className="info-panels">
                                    <div className="lm-panel" ref={skills} />
                                    {!panel.private && <div className="lm-panel" ref={worn} />}
                                    {!panel.private && <div className="lm-panel" ref={pack} />}
                                </div>
                            )}
                            {panel?.private && <p className="live-dim">Keeps their bank private: their worn items and backpack are not shown.</p>}
                        </>
                    ) : (
                        <>
                            <p>The world drawn from the game's own cache, with everyone in it where they were five minutes ago.</p>
                            <p>
                                {isTouchDevice
                                    ? "One finger pans, two pinch to zoom; the joysticks move and turn. "
                                    : "Drag to turn, right-drag to pan, the wheel to zoom, WASD to fly. "}
                                The globe opens the world map. Tap a name or a list entry to follow them.
                            </p>
                        </>
                    )}
                    <div className="info-links">
                        <a href="/">
                            <span className="info-label">Site</span> OSRS Academy
                        </a>
                    </div>
                </div>
            )}
            <div className={"info-button rs-border rs-background" + (open ? " open" : "")} onClick={() => setOpen(!open)}>
                {followed ? "Panels" : "Info"}
            </div>
        </div>
    );
}
