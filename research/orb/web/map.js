// academy: the map view (#map, #map/<name> to follow someone). The same renderer looking straight down (an
// orthographic view of the one scene), with the legend of characters at the left (Follow locks the map on one),
// place search, layer chips (trails, heatmap, labels, NPCs, ground items), the floor, zoom (buttons, the wheel to the cursor, drag
// to pan) and the time scrubber: dragging it shows everyone where they were, with the deaths, level-ups and fights
// on its bar to jump to. Live positions come from the feed (the renderer's tracks), history from /api/positions.
// #map/tile/x,y,z centres on a tile close in and marks it (the wiki links its coordinates there).
// Docked (m on the grid): the same map box in the rail's place, following the highlighted tile, without the legend.
(() => {
const L = window.academy;
const SERIES = ['#3987e5', '#d95926', '#199e70', '#c98500', '#d55181', '#008300'];
const PLACES = [
    ['Lumbridge', 3222, 3218], ['Varrock', 3213, 3428], ['Grand Exchange', 3165, 3487], ['Falador', 2965, 3380], ['Draynor Village', 3093, 3244],
    ['Al Kharid', 3293, 3174], ['Edgeville', 3094, 3493], ['Barbarian Village', 3082, 3420], ['Port Sarim', 3023, 3208], ['Rimmington', 2957, 3214],
    ['Taverley', 2895, 3442], ['Burthorpe', 2899, 3544], ['Catherby', 2813, 3447], ["Seers' Village", 2725, 3485], ['Camelot', 2757, 3477],
    ['East Ardougne', 2662, 3305], ['West Ardougne', 2534, 3305], ['Yanille', 2605, 3093], ['Brimhaven', 2760, 3178], ['Musa Point', 2918, 3165],
    ['Canifis', 3493, 3488], ['Duel Arena', 3365, 3266], ['Wilderness', 3100, 3560], ['Gnome Stronghold', 2461, 3444], ['Rellekka', 2660, 3657],
    ['Shilo Village', 2852, 2955], ['Lumber Yard', 3304, 3492], ['Champions Guild', 3191, 3363], ['Lumbridge Swamp', 3200, 3170],
];
// the nearest named place within 80 tiles, for the moments and fights ("Lumbridge", "near Varrock")
L.placeName = (x, y) => {
    if (x == null || y == null) return '';
    let best = null, d = 1e9;
    for (const p of PLACES) { const dd = Math.max(Math.abs(p[1] - x), Math.abs(p[2] - (y >= 6400 ? y - 6400 : y))); if (dd < d) { d = dd; best = p[0]; } }
    return d <= 30 ? best : d <= 80 ? 'near ' + best : `${x}, ${y}`;
};
const WINDOWS = { '1h': 3600e3, '6h': 6 * 3600e3, '24h': 24 * 3600e3 };
const SPEEDS = [1, 10, 60];

const sec = document.querySelector('.view[data-view="map"]');
sec.innerHTML = `<div class="mapv">
    <aside class="legend"><div class="lh">On the map<span class="n"></span></div><ol class="ll"></ol></aside>
    <div class="mapbox">
        <canvas class="mc"></canvas>
        <div class="mtop">
            <form class="pill search"><input type="text" placeholder="Search a place or x,z" aria-label="Search a place or coordinates"><ul class="sugg" hidden></ul></form>
            <div class="pill chips"><button type="button" data-l="trails" class="on">Trails</button><button type="button" data-l="heat" class="on">Heatmap</button><button type="button" data-l="labels" class="on">Labels</button><button type="button" data-l="npcs">NPCs</button><button type="button" data-l="items">Items</button></div>
            <div class="pill chips win"><span>window</span><button type="button" data-w="1h">1h</button><button type="button" data-w="6h" class="on">6h</button><button type="button" data-w="24h">24h</button></div>
            <div class="pill chips floor"><span>floor</span><button type="button" data-f="0" class="on">0</button><button type="button" data-f="1">1</button><button type="button" data-f="2">2</button><button type="button" data-f="3">3</button></div>
        </div>
        <div class="pill following" hidden>Following <b></b> · <a class="watch" href="#live">Watch</a> · <button type="button">stop</button></div>
        <div class="zoom"><button type="button" data-z="in" title="Zoom in">+</button><button type="button" data-z="out" title="Zoom out">−</button><button type="button" data-z="home" title="Back to the whole academy">⌂</button></div>
        <div class="scrub"><button type="button" class="play" title="Play from here">▶ 1x</button><span class="clock">live</span><div class="bar"><div class="marks"></div><div class="knob"></div></div><button type="button" class="tolive on">Live</button><span class="span">24 h</span></div>
        <div class="mwait">map loading…</div>
    </div>
</div>`;
const box = sec.querySelector('.mapbox'), canvas = sec.querySelector('.mc');
const st = { layers: new Set(['trails', 'heat', 'labels']), win: '6h', floor: 0, follow: null, view: null, zoom: 6, t: null, playing: 0, speed: 1, chars: [], history: { tracks: {}, events: [] }, drag: null };
// ours: a resident or an alt, drawn larger in its series colour (an alt shares its owner's) and named first; everyone
// else in its kind's colour. Which kinds are drawn at all is the app bar's filter (L.who); each kind has its own marker:
// a resident a disc, a person a square, a co-pilot a diamond, a scripted bot a triangle.
const ours = name => st.chars.some(c => c.username === name && (c.actor === 'resident' || c.owner));
const KIND_COLOR = { person: '#e7e9ed', copilot: '#7c8aff', resident: '#7fe9ff', bot: '#8a909c' };
const colorOf = name => { const c = st.chars.find(x => x.username === name); const owner = c?.owner || name; const i = st.chars.filter(x => x.actor === 'resident' && !x.owner).findIndex(x => x.username === owner); return i >= 0 ? SERIES[i % SERIES.length] : KIND_COLOR[c?.actor] || '#a3a9b4'; };
// who plays a marker's character: the feed says so of everyone online; a track from the past is looked up by name
const actorOf = p => p.actor || st.chars.find(c => c.username === p.name)?.actor || 'person';
function marker(ctx, kind, x, y, r) {
    ctx.beginPath();
    if (kind === 'person') ctx.rect(x - r * 0.85, y - r * 0.85, r * 1.7, r * 1.7);
    else if (kind === 'copilot') { ctx.moveTo(x, y - r * 1.2); ctx.lineTo(x + r * 1.2, y); ctx.lineTo(x, y + r * 1.2); ctx.lineTo(x - r * 1.2, y); ctx.closePath(); }
    else if (kind === 'bot') { ctx.moveTo(x, y - r * 1.1); ctx.lineTo(x + r * 1.1, y + r * 0.9); ctx.lineTo(x - r * 1.1, y + r * 0.9); ctx.closePath(); }
    else ctx.arc(x, y, r, 0, Math.PI * 2);
}

// ---- the renderer view ----
function ensureView() {
    const R = L.renderer();
    if (!R || st.view) return !!st.view;
    const r = box.getBoundingClientRect();
    st.view = R.addView(canvas, { ortho: true, zoom: st.zoom, fps: 0, w: Math.round(r.width), h: Math.round(r.height), renderDistance: 96, overlay: draw });
    R.setMaxPlane(st.view, st.floor);
    R.lookAt(st.view, 3222, 3218);
    box.querySelector('.mwait')?.remove();
    return true;
}
function fit() {
    const R = L.renderer();
    if (!R || !st.view) return;
    const r = box.getBoundingClientRect();
    if (r.width < 10) return;
    if (Math.round(r.width) !== st.view.w || Math.round(r.height) !== st.view.h) R.setSize(st.view, r.width, r.height);
    // load as much of the world as the view shows (the half-width in tiles is the width over the zoom)
    st.view.renderDistance = Math.min(320, Math.max(64, (Math.max(r.width, r.height) / st.zoom) * 0.75));
}
new ResizeObserver(fit).observe(box);
function setZoom(z, cx, cy) {
    const R = L.renderer();
    if (!R || !st.view) return;
    const before = cx != null ? toWorld(cx, cy) : null;
    st.zoom = Math.min(48, Math.max(0.6, z));
    R.setZoom(st.view, st.zoom);
    if (before && !st.follow) { const after = toWorld(cx, cy); R.lookAt(st.view, st.view.lookX + before[0] - after[0], st.view.lookZ + before[1] - after[1]); }
    fit();
}
// a pixel in the view to the world (tiles): the orthographic view spans width/zoom tiles across, north up
function toWorld(px, py) {
    const v = st.view;
    const tilesPerPx = 2 / st.zoom;
    return [v.lookX + (px - v.w / 2) * tilesPerPx, v.lookZ - (py - v.h / 2) * tilesPerPx];
}

// ---- where everyone is: live from the renderer's tracks, or at the scrubbed time from the history ----
function at(track, t) {
    if (!track || !track.length) return null;
    let lo = 0;
    while (lo < track.length - 1 && track[lo + 1][0] <= t) lo++;
    if (track[lo][0] > t) return null;
    return { x: track[lo][1], z: track[lo][2], level: track[lo][3] };
}
function people() {
    const R = L.renderer();
    const out = [];
    if (st.t != null) {
        for (const [name, track] of Object.entries(st.history.tracks)) { const p = at(track, st.t); if (p) out.push({ name, ...p, npc: false }); }
        return out;
    }
    if (!R) return out;
    for (const name of R.entities()) {
        const p = R.position(name);
        if (!p) continue;
        const npc = name.startsWith('#');
        out.push({ name: npc ? (p.e.name || 'npc') : name, x: p.x, z: p.z, level: p.level, npc, actor: p.e.actor });
    }
    return out;
}

// ---- drawing over the renderer's frame ----
// zoomed out past what the 3D scene holds, the map is the exported minimap of each square (/sprite/map/x_y.png)
const IMAGES_BELOW = 6; // the 3D scene holds about 640 tiles across; wider than that, the images
const OVERVIEW_BELOW = 1.8; // under this zoom one overview image (half a pixel a tile) instead of the squares
const squares = { index: null, imgs: new Map(), v: 0, ov: null, ovImg: null };
fetch('/sprite/map/index.json').then(r => r.ok ? r.json() : null).then(d => {
    squares.v = d?.v || 0;
    squares.ov = d?.overview || null;
    squares.index = new Set((d?.squares || []).map(([x, y]) => x * 1000 + y));
    if (squares.ov) { squares.ovImg = new Image(); squares.ovImg.src = `/sprite/map/overview.webp?v=${squares.v}`; }
}).catch(() => { squares.index = new Set(); });
function drawSquares(ctx, v, project) {
    if (!squares.index || st.floor !== 0 || st.zoom >= IMAGES_BELOW) return;
    const [x0, z1] = toWorld(0, 0), [x1, z0] = toWorld(v.w, v.h);
    const o = squares.ov, oi = squares.ovImg;
    // the overview first (the sea where the cache has no square), then, closer in, the sharper squares over it as they arrive
    ctx.save();
    ctx.fillStyle = '#566275';
    ctx.fillRect(0, 0, v.w, v.h);
    ctx.imageSmoothingEnabled = true;
    if (o && oi && oi.complete && oi.naturalWidth) {
        const a = project(o.x0 * 64, (o.y0 + o.rows) * 64, 0), b = project((o.x0 + o.cols) * 64, o.y0 * 64, 0);
        if (a && b) ctx.drawImage(oi, a[0], a[1], b[0] - a[0], b[1] - a[1]);
    }
    if (st.zoom < OVERVIEW_BELOW) { ctx.restore(); return; }
    for (let mx = Math.floor(x0 / 64); mx <= Math.floor(x1 / 64); mx++) for (let my = Math.floor(z0 / 64); my <= Math.floor(z1 / 64); my++) {
        if (!squares.index.has(mx * 1000 + my)) continue;
        let img = squares.imgs.get(mx * 1000 + my);
        if (!img) { img = new Image(); img.src = `/sprite/map/${mx}_${my}.webp?v=${squares.v}`; squares.imgs.set(mx * 1000 + my, img); }
        if (!img.complete || !img.naturalWidth) continue;
        const a = project(mx * 64, my * 64 + 64, 0), b = project(mx * 64 + 64, my * 64, 0);
        if (a && b) ctx.drawImage(img, a[0], a[1], b[0] - a[0] + 0.5, b[1] - a[1] + 0.5);
    }
    ctx.restore();
}
// labels claim their boxes; a later one that would overlap is left out (names first, then places)
function claimer(top) {
    const taken = [];
    return (x, y, w, h) => {
        if (y < top || taken.some(r => x < r[0] + r[2] && x + w > r[0] && y < r[1] + r[3] && y + h > r[1])) return false;
        taken.push([x, y, w, h]);
        return true;
    };
}

const heat = { c: null, x: null };
function draw(ctx, v, project) {
    const now = st.t ?? Date.now();
    const scale = v.w / 512;
    drawSquares(ctx, v, project);
    // the toolbar's band at the top is kept clear of labels
    const claim = claimer(st.docked && !st.shown ? 0 : (box.querySelector('.mtop')?.offsetHeight || 0) + 18);
    // the characters' names first, so the places give way to them
    const named = new Set();
    ctx.save();
    ctx.font = '600 11px system-ui, sans-serif';
    const marks = people().filter(p => p.level === st.floor && !p.npc && L.who.on(actorOf(p))).map(p => ({ p, s: project(p.x + 0.5, p.z + 0.5, 0), known: ours(p.name) }))
        .filter(m => m.s && m.s[0] >= -20 && m.s[0] <= v.w + 20 && m.s[1] >= -20 && m.s[1] <= v.h + 20)
        .sort((a, b) => (b.p.name === st.follow) - (a.p.name === st.follow) || b.known - a.known);
    for (const m of marks) {
        if (!m.known && st.zoom < 4) continue;
        if (claim(m.s[0] + 7, m.s[1] - 8, ctx.measureText(m.p.name).width + 4, 16)) named.add(m.p.name);
    }
    ctx.restore();
    // heatmap: where the characters spent the window. Density is gathered at a quarter of the resolution as soft
    // grey dots, then coloured through a ramp (clear, blue, yellow, red), so busy places glow and quiet ones stay clear
    if (st.layers.has('heat')) {
        const q = 4, hw = Math.ceil(v.w / q), hh = Math.ceil(v.h / q);
        if (!heat.c || heat.c.width !== hw || heat.c.height !== hh) { heat.c = new OffscreenCanvas(hw, hh); heat.x = heat.c.getContext('2d', { willReadFrequently: true }); }
        const hx = heat.x;
        hx.clearRect(0, 0, hw, hh);
        hx.globalCompositeOperation = 'lighter';
        const from = now - WINDOWS[st.win];
        const r = Math.max(3, Math.min(14, (st.zoom * 3) / q));
        const dot = hx.createRadialGradient(0, 0, 0, 0, 0, r);
        dot.addColorStop(0, 'rgba(255,255,255,0.06)');
        dot.addColorStop(1, 'rgba(255,255,255,0)');
        hx.fillStyle = dot;
        for (const track of Object.values(st.history.tracks)) for (const [t, x, z, level] of track) {
            if (t < from || t > now || level !== st.floor) continue;
            const p = project(x + 0.5, z + 0.5, 0);
            if (!p) continue;
            hx.setTransform(1, 0, 0, 1, p[0] / q, p[1] / q);
            hx.fillRect(-r, -r, r * 2, r * 2);
        }
        hx.setTransform(1, 0, 0, 1, 0, 0);
        const img = hx.getImageData(0, 0, hw, hh), d = img.data;
        let top = 1;
        for (let i = 0; i < d.length; i += 4) if (d[i] > top) top = d[i];
        for (let i = 0; i < d.length; i += 4) {
            const a = d[i] / top; // white accumulated: the density, against the busiest place in view
            if (a < 0.04) { d[i + 3] = 0; continue; }
            const [cr, cg, cb] = a < 0.35 ? [60, 110, 230] : a < 0.7 ? [240, 200, 60] : [240, 70, 60];
            d[i] = cr; d[i + 1] = cg; d[i + 2] = cb; d[i + 3] = Math.round(40 + a * 110);
        }
        hx.putImageData(img, 0, 0);
        ctx.save();
        ctx.imageSmoothingEnabled = true;
        ctx.drawImage(heat.c, 0, 0, v.w, v.h);
        ctx.restore();
    }
    // trails: the last window's path of each character, in its colour over a dark casing, drawn as a curve through the
    // points; steps under 3 px are skipped, and a teleport, a death or a gap in the record starts a new line
    if (st.layers.has('trails')) {
        ctx.save();
        ctx.lineJoin = 'round';
        ctx.lineCap = 'round';
        const from = now - WINDOWS[st.win];
        for (const [name, track] of Object.entries(st.history.tracks)) {
            const runs = [];
            let run = null, px = 0, pz = 0, pt = 0;
            for (const [t, x, z, level] of track) {
                if (t < from || t > now || level !== st.floor) { run = null; continue; }
                if (run && (Math.abs(x - px) + Math.abs(z - pz) > 30 || t - pt > 300000)) run = null;
                px = x; pz = z; pt = t;
                const s = project(x + 0.5, z + 0.5, 0);
                if (!s) continue;
                if (!run) { run = [s]; runs.push(run); continue; }
                const last = run[run.length - 1];
                if (Math.abs(s[0] - last[0]) + Math.abs(s[1] - last[1]) >= 3) run.push(s);
            }
            const path = new Path2D();
            for (const r of runs) {
                if (r.length < 2) continue;
                path.moveTo(r[0][0], r[0][1]);
                for (let i = 1; i < r.length - 1; i++) path.quadraticCurveTo(r[i][0], r[i][1], (r[i][0] + r[i + 1][0]) / 2, (r[i][1] + r[i + 1][1]) / 2);
                path.lineTo(r[r.length - 1][0], r[r.length - 1][1]);
            }
            ctx.globalAlpha = 0.55; ctx.lineWidth = 4.5; ctx.strokeStyle = '#0b0c0f'; ctx.stroke(path);
            ctx.globalAlpha = 0.9; ctx.lineWidth = 2; ctx.strokeStyle = colorOf(name); ctx.stroke(path);
        }
        ctx.restore();
    }
    if (st.layers.has('labels')) {
        ctx.save();
        ctx.font = `600 ${Math.round(12 + st.zoom / 4)}px system-ui, sans-serif`;
        ctx.textAlign = 'center';
        ctx.lineWidth = 3;
        ctx.strokeStyle = '#000';
        ctx.fillStyle = '#f3ead0';
        for (const [name, x, z] of PLACES) {
            const s = project(x, z, 0);
            if (!s || s[0] < -50 || s[0] > v.w + 50 || s[1] < -20 || s[1] > v.h + 20) continue;
            const w = ctx.measureText(name).width;
            if (!claim(s[0] - w / 2 - 2, s[1] - 12, w + 4, 16)) continue;
            ctx.strokeText(name, s[0], s[1]);
            ctx.fillText(name, s[0], s[1]);
        }
        ctx.restore();
    }
    // the events of the window, at their places
    ctx.save();
    for (const e of st.history.events) {
        if (e.at > now || e.at < now - WINDOWS[st.win] || (e.z ?? 0) !== st.floor) continue;
        const s = project(e.x + 0.5, e.y + 0.5, 0);
        if (!s) continue;
        ctx.fillStyle = e.event === 'died' ? '#f2555a' : e.event === 'level_up' ? '#7c8aff' : e.kind === 'public' ? '#e7e9ed' : '#f0a63a';
        ctx.globalAlpha = 0.85;
        ctx.beginPath();
        if (e.event === 'died') { ctx.moveTo(s[0] - 4, s[1] - 4); ctx.lineTo(s[0] + 4, s[1] + 4); ctx.moveTo(s[0] + 4, s[1] - 4); ctx.lineTo(s[0] - 4, s[1] + 4); ctx.strokeStyle = ctx.fillStyle; ctx.lineWidth = 2; ctx.stroke(); }
        else { ctx.arc(s[0], s[1], 3, 0, Math.PI * 2); ctx.fill(); }
    }
    ctx.restore();
    // ground items near the agents (live only: the feed keeps no history of them), a small diamond and the name close in
    if (st.layers.has('items') && st.t == null) {
        ctx.save();
        ctx.font = '500 10px system-ui, sans-serif';
        ctx.textBaseline = 'middle';
        for (const it of L.items()) {
            if (it.z !== st.floor) continue;
            const s = project(it.x + 0.5, it.y + 0.5, 0);
            if (!s || s[0] < -20 || s[0] > v.w + 20 || s[1] < -20 || s[1] > v.h + 20) continue;
            ctx.fillStyle = '#ff9f43';
            ctx.beginPath(); ctx.moveTo(s[0], s[1] - 3); ctx.lineTo(s[0] + 3, s[1]); ctx.lineTo(s[0], s[1] + 3); ctx.lineTo(s[0] - 3, s[1]); ctx.fill();
            if (st.zoom < 12) continue;
            const label = it.count > 1 ? `${it.name} (${L.fmt(it.count)})` : it.name;
            ctx.lineWidth = 3; ctx.strokeStyle = 'rgba(0,0,0,0.85)'; ctx.strokeText(label, s[0] + 6, s[1]);
            ctx.fillStyle = '#ffd7a8'; ctx.fillText(label, s[0] + 6, s[1]);
        }
        ctx.restore();
    }
    // a linked tile (#map/tile/x,y,z): the tile outlined, a ring around it
    if (st.pin && st.pin.level === st.floor) {
        const a = project(st.pin.x, st.pin.z, 0), b = project(st.pin.x + 1, st.pin.z + 1, 0), c = project(st.pin.x + 0.5, st.pin.z + 0.5, 0);
        if (a && b && c) {
            ctx.save();
            ctx.strokeStyle = '#ffe14d'; ctx.lineWidth = 2;
            ctx.strokeRect(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
            ctx.beginPath(); ctx.arc(c[0], c[1], 14, 0, Math.PI * 2); ctx.lineWidth = 3; ctx.strokeStyle = 'rgba(0,0,0,0.8)'; ctx.stroke(); ctx.lineWidth = 1.5; ctx.strokeStyle = '#ffe14d'; ctx.stroke();
            ctx.restore();
        }
    }
    // the markers: a dot in the character's colour with a dark and a white ring, the name to the right
    ctx.save();
    ctx.font = '600 11px system-ui, sans-serif';
    ctx.textBaseline = 'middle';
    for (const p of people()) {
        if (p.level !== st.floor) continue;
        if (p.npc && !st.layers.has('npcs')) continue;
        const s = project(p.x + 0.5, p.z + 0.5, 0);
        if (!s || s[0] < -20 || s[0] > v.w + 20 || s[1] < -20 || s[1] > v.h + 20) continue;
        if (p.npc) { ctx.fillStyle = '#f0e442'; ctx.fillRect(s[0] - 2, s[1] - 2, 4, 4); continue; }
        const known = ours(p.name), kind = actorOf(p);
        if (!L.who.on(kind)) continue;
        marker(ctx, kind, s[0], s[1], known ? 6 : kind === 'bot' ? 2.5 : 4); // a scripted bot is a small mark: the ones someone plays stand out
        ctx.fillStyle = known ? colorOf(p.name) : KIND_COLOR[kind];
        ctx.fill();
        if (kind === 'bot' && !known) { ctx.lineWidth = 1; ctx.strokeStyle = '#0b0c0f'; ctx.stroke(); } // no white rim on the small ones
        else { ctx.lineWidth = 3; ctx.strokeStyle = '#0b0c0f'; ctx.stroke(); ctx.lineWidth = 1.5; ctx.strokeStyle = '#fff'; ctx.stroke(); }
        if (!named.has(p.name)) continue;
        ctx.lineWidth = 3; ctx.strokeStyle = 'rgba(0,0,0,0.85)';
        ctx.strokeText(p.name, s[0] + 9, s[1]);
        ctx.fillStyle = '#fff';
        ctx.fillText(p.name, s[0] + 9, s[1]);
    }
    ctx.restore();
    // docked, the map follows the highlighted tile (else the first one)
    if (st.docked && !st.shown) st.follow = (document.querySelector('.tile.hl') || document.querySelector('#grid .tile'))?.dataset.who || null;
    // follow: the camera eases onto the followed character
    if (st.follow && !st.drag) {
        const me = people().find(p => p.name === st.follow);
        if (me) {
            const R = L.renderer();
            const k = 0.18;
            R.lookAt(v, v.lookX + (me.x + 0.5 - v.lookX) * k, v.lookZ + (me.z + 0.5 - v.lookZ) * k);
        }
    }
}

// ---- the legend ----
async function legend() {
    try { st.chars = await (await fetch('/api/characters')).json(); } catch { return; }
    const list = sec.querySelector('.ll');
    // residents first, each followed by its alts (indented), then everyone else online; only the kinds the filter shows
    const shown = st.chars.filter(c => L.who.on(c.actor) && (ours(c.username) || c.online));
    sec.querySelector('.lh .n').textContent = `${shown.filter(c => c.online).length} on map`;
    const ordered = [];
    for (const c of shown.filter(c => !c.owner)) { ordered.push(c); for (const a of shown.filter(a => a.owner === c.username)) ordered.push(a); }
    for (const c of shown) if (!ordered.includes(c)) ordered.push(c);
    // the scripted bots are one row until asked for (hundreds of names bury the few someone plays)
    const bots = ordered.filter(c => c.actor === 'bot'), rest = ordered.filter(c => c.actor !== 'bot');
    const row = c => `<li class="${c.online ? '' : 'off'} ${c.owner ? 'alt' : ''} ${st.follow === c.username ? 'on' : ''}" data-n="${L.esc(c.username)}">
        <i class="wm" data-w="${c.actor}" style="--wc:${colorOf(c.username)}"></i><span><b>${L.esc(c.username)}</b><small>${c.online ? '' : 'offline · '}${L.esc(L.placeName(c.x, c.y))}${c.z ? ` · floor ${c.z}` : ''}</small></span>
        ${c.actor === 'bot' || !c.online ? '' : `<a class="watch" href="#live/${encodeURIComponent(c.username)}" title="Watch ${L.esc(c.username)}">Watch</a>`}<button type="button">${st.follow === c.username ? 'Following' : 'Follow'}</button></li>`;
    list.innerHTML = rest.map(row).join('') + (bots.length ? `<li class="botsrow" data-bots><i class="wm" data-w="bot"></i><span><b>${bots.length} scripted bots</b></span><button type="button">${st.bots ? 'Hide' : 'List'}</button></li>` + (st.bots ? bots.map(row).join('') : '') : '');
}
sec.querySelector('.ll').addEventListener('click', e => {
    const li = e.target.closest('li');
    if (!li || e.target.closest('a')) return;
    if (li.dataset.bots != null) { st.bots = !st.bots; legend(); return; }
    const c = st.chars.find(x => x.username === li.dataset.n);
    if (e.target.closest('button')) { follow(st.follow === li.dataset.n ? null : li.dataset.n); return; }
    if (c) jump(c.x, c.y, c.z);
});
function follow(name) {
    st.follow = name;
    const pill = box.querySelector('.following');
    pill.hidden = !name;
    if (name) { pill.querySelector('b').textContent = name; pill.querySelector('.watch').href = `#live/${encodeURIComponent(name)}`; const c = st.chars.find(x => x.username === name); if (c) setFloor(c.z || 0); }
    history.replaceState(null, '', (name ? `#map/${encodeURIComponent(name)}` : '#map') + L.who.suffix());
    legend();
}
sec.querySelector('.following button').onclick = () => follow(null);
function jump(x, z, level) {
    const R = L.renderer();
    if (!R || !st.view) return;
    st.follow = null;
    box.querySelector('.following').hidden = true;
    R.lookAt(st.view, x + 0.5, z + 0.5);
    if (level != null) setFloor(level);
    if (st.zoom < 8) setZoom(10);
}

// ---- controls ----
for (const b of sec.querySelectorAll('.chips [data-l]')) b.onclick = () => { b.classList.toggle('on'); b.classList.contains('on') ? st.layers.add(b.dataset.l) : st.layers.delete(b.dataset.l); };
document.addEventListener('academy:who', () => { if (!sec.hidden) legend(); });
for (const b of sec.querySelectorAll('.win [data-w]')) b.onclick = () => { st.win = b.dataset.w; for (const x of sec.querySelectorAll('.win [data-w]')) x.classList.toggle('on', x === b); loadHistory(); };
function setFloor(f) {
    st.floor = Number(f);
    for (const x of sec.querySelectorAll('.floor [data-f]')) x.classList.toggle('on', Number(x.dataset.f) === st.floor);
    if (st.view) L.renderer()?.setMaxPlane(st.view, st.floor); // the floor and those under it; the roofs off, as the minimap draws them
}
for (const b of sec.querySelectorAll('.floor [data-f]')) b.onclick = () => setFloor(b.dataset.f);
sec.querySelector('.zoom').onclick = e => {
    const z = e.target.closest('button')?.dataset.z;
    if (z === 'in') setZoom(st.zoom * 1.5);
    else if (z === 'out') setZoom(st.zoom / 1.5);
    else if (z === 'home') { follow(null); jump(3100, 3350, 0); setZoom(1.2); }
};
canvas.addEventListener('wheel', e => { e.preventDefault(); const r = canvas.getBoundingClientRect(); setZoom(st.zoom * Math.pow(1.0015, -e.deltaY), e.clientX - r.left, e.clientY - r.top); }, { passive: false });
canvas.addEventListener('pointerdown', e => { st.drag = { x: e.clientX, y: e.clientY }; canvas.setPointerCapture(e.pointerId); });
canvas.addEventListener('pointermove', e => {
    if (!st.drag || !st.view) return;
    const dx = e.clientX - st.drag.x, dy = e.clientY - st.drag.y;
    if (Math.abs(dx) + Math.abs(dy) < 2) return;
    if (st.follow) follow(null);
    st.drag = { x: e.clientX, y: e.clientY };
    const tpp = 2 / st.zoom;
    L.renderer().lookAt(st.view, st.view.lookX - dx * tpp, st.view.lookZ + dy * tpp);
});
canvas.addEventListener('pointerup', () => { st.drag = null; });

// search: a place by name (the list above, then the knowledge store), or coordinates
const form = sec.querySelector('.search'), input = form.querySelector('input'), sugg = form.querySelector('.sugg');
let found = [];
input.addEventListener('input', async () => {
    const q = input.value.trim();
    if (!q || /^\d+\s*,\s*\d+/.test(q)) { sugg.hidden = true; return; }
    const local = PLACES.filter(p => p[0].toLowerCase().includes(q.toLowerCase())).map(p => ({ name: p[0], kind: 'place', x: p[1], y: p[2], z: 0 }));
    let remote = [];
    if (q.length >= 3) try { remote = (await (await fetch(`/api/places?q=${encodeURIComponent(q)}`)).json()).map(p => ({ name: p.name, kind: p.kind, ...(p.where[0] || {}) })); } catch { /* local only */ }
    found = [...local, ...remote].slice(0, 10);
    sugg.innerHTML = found.map((p, i) => `<li data-i="${i}"><b>${L.esc(p.name)}</b><small>${L.esc(p.kind)} · ${p.x}, ${p.y}${p.z ? `, floor ${p.z}` : ''}</small></li>`).join('');
    sugg.hidden = !found.length;
});
sugg.addEventListener('click', e => { const li = e.target.closest('li'); if (!li) return; const p = found[Number(li.dataset.i)]; jump(p.x, p.y, p.z || 0); sugg.hidden = true; input.value = p.name; });
form.addEventListener('submit', e => {
    e.preventDefault();
    const m = /^(\d+)\s*,\s*(\d+)(?:\s*,\s*(\d))?/.exec(input.value.trim());
    if (m) jump(Number(m[1]), Number(m[2]), Number(m[3] || 0));
    else if (found[0]) jump(found[0].x, found[0].y, found[0].z || 0);
    sugg.hidden = true;
});

// ---- the scrubber: the last 24 h, the events on its bar ----
const bar = sec.querySelector('.bar'), knob = sec.querySelector('.knob'), clock = sec.querySelector('.clock');
const SPAN = 24 * 3600e3;
function tToX(t) { return (1 - (Date.now() - t) / SPAN) * 100; }
function setT(t) {
    st.t = t == null || t >= Date.now() - 1000 ? null : t;
    box.querySelector('.tolive').classList.toggle('on', st.t == null);
    knob.style.left = `${st.t == null ? 100 : tToX(st.t)}%`;
    clock.textContent = st.t == null ? 'live' : new Date(st.t).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
}
function marks() {
    box.querySelector('.marks').innerHTML = st.history.events.filter(e => e.event === 'died' || e.event === 'level_up' || e.event === 'fight_end')
        .map(e => `<i class="${e.event}" style="left:${tToX(e.at)}%" title="${L.esc(e.who + ' ' + e.text)}" data-t="${e.at}"></i>`).join('');
}
bar.addEventListener('pointerdown', e => {
    const mark = e.target.closest('.marks i');
    const scrubTo = ev => { const r = bar.getBoundingClientRect(); setT(Date.now() - (1 - Math.min(1, Math.max(0, (ev.clientX - r.left) / r.width))) * SPAN); };
    if (mark) { setT(Number(mark.dataset.t) - 5000); return; }
    scrubTo(e);
    bar.setPointerCapture(e.pointerId);
    bar.onpointermove = scrubTo;
    bar.onpointerup = () => { bar.onpointermove = null; };
});
sec.querySelector('.tolive').onclick = () => { st.playing = 0; setT(null); };
const play = sec.querySelector('.play');
play.onclick = () => {
    if (!st.playing && st.t != null) { st.playing = 1; return; }
    st.speed = SPEEDS[(SPEEDS.indexOf(st.speed) + 1) % SPEEDS.length];
    play.textContent = `▶ ${st.speed}x`;
};
setInterval(() => { if (st.playing && st.t != null) setT(st.t + 250 * st.speed); }, 250);

async function loadHistory() {
    try {
        const r = await (await fetch(`/api/positions?since=${Date.now() - SPAN}`)).json();
        st.history = { tracks: Object.fromEntries(Object.entries(r.tracks || {}).map(([n, tr]) => [n, tr.map(([t, x, y, z]) => [t, x, y, z])])), events: r.events || [] };
        marks();
    } catch { /* next round */ }
}

// ---- shown and hidden with the route ----
let timer = 0;
L.viewHooks.map = {
    show(arg) {
        st.shown = true;
        st.pin = null;
        place();
        const start = () => {
            if (!st.shown) return;
            if (!ensureView()) { setTimeout(start, 500); return; }
            fit();
            L.renderer().setFps(st.view, 15);
            // #map/@<ms>: a replay, the scrubber at that time and playing; #map/<name>: follow someone
            // #map/tile/x,y,z: a tile, centred close in with a marker (the wiki links its coordinates here)
            const tile = arg && arg.match(/^tile\/(\d+),(\d+)(?:,(\d))?$/);
            if (tile) { st.pin = { x: Number(tile[1]), z: Number(tile[2]), level: Number(tile[3] || 0) }; follow(null); history.replaceState(null, '', '#' + ['map', arg].join('/') + L.who.suffix()); jump(st.pin.x, st.pin.z, st.pin.level); setZoom(32); }
            else if (arg && arg.startsWith('@')) { loadHistory().then(() => { setT(Number(arg.slice(1))); st.playing = 1; }); }
            else if (arg) follow(decodeURIComponent(arg));
        };
        start();
    },
    hide() {
        st.shown = false;
        place();
    },
};
// the box lives in the map view when it is shown, in the dock when docked on the grid, and sleeps otherwise
const dock = document.getElementById('mapdock');
function place() {
    const onGrid = !location.hash.replace(/^#/, '').split('/')[0] || location.hash.startsWith('#live');
    const docked = st.docked && onGrid && !st.shown;
    if (!docked && box.parentNode === dock) st.follow = null; // the dock's follow does not carry into the map view
    if (docked && box.parentNode !== dock) dock.append(box);
    if (!docked && box.parentNode !== sec.firstElementChild) sec.firstElementChild.append(box);
    dock.hidden = !docked;
    document.body.classList.toggle('docked', docked);
    const awake = st.shown || docked;
    if (awake && !timer) { legend(); loadHistory(); timer = setInterval(() => { legend(); loadHistory(); }, 10000); }
    if (!awake) { clearInterval(timer); timer = 0; st.follow = null; }
    const R = L.renderer();
    if (docked && !ensureView()) { setTimeout(place, 500); return; }
    if (R && st.view) { fit(); R.setFps(st.view, awake ? 15 : 0); }
}
L.dockMap = on => { st.docked = on; L.store('academy.mapdock', on ? '1' : undefined); place(); };
st.docked = !!L.load('academy.mapdock', '');
addEventListener('hashchange', () => setTimeout(place));
setTimeout(place);
document.addEventListener('academy:line', e => { const l = e.detail; if (l.x != null) { st.history.events.push(l); marks(); } });
})();
