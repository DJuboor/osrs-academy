// academy: the /live shell. One page, hash routes behind four destinations: Watch (#live, #live/<name>), World (#map),
// Hiscores (#hiscores), Arena (#arena, with the fights at #fights); the moments (#moments) are the feed's highlights.
// The live view stays mounted while another is shown. The agent layer's stream (/api/live/stream) carries the
// character list every 2 s and every chat line and event as it happens; its feed (SSE /api/live/feed) carries
// positions every tick for the renderer; the feed's rail (folded until asked for) shows the lines, the grid the characters.
//
// A tile is a character's view, drawn by the renderer (renderer/src/academy/AcademyRenderer.ts, loaded from /live/renderer/)
// into the tile's canvas with a camera following the character: its name and hitpoints on it, the latest thing it
// said along its foot, a ring when it is stuck or fighting. Nothing opens over a view: the side-panel button at its
// foot shows the character's panel (HTML from /api/player/panel, its tab row live) and its skills in the dock beside
// the views. A click on a view watches that character alone (#live/<name>): the view large, the dock beside it, the
// bank (/api/player/bank) under it, everyone else a strip. Keys on the hovered tile: 1-7 the tabs; b the bank of the
// watched one; Esc closes; c folds the feed.
//
// Who plays a character is one of four kinds the server sends on every row as `actor` (a fight and a game's result
// as `actors`): a person, a person's character under a co-pilot, a resident (an LLM agent), a scripted bot. The app
// bar's four toggles filter the map, the rail, the fights, the moments and the hiscores by it; the choice is kept in
// the hash (#fights?who=person,resident) and in localStorage. The hiscores keep their own choice (bots hidden at first).
(() => {
const only = new URLSearchParams(location.search).get('bot');
if (only) document.body.classList.add('only');
const STALE = 120; // seconds without an action before a character counts as idle 2 min+
const TAB_NAMES = ['Combat', 'Skills', 'Quests', 'Inventory', 'Equipment', 'Prayer', 'Magic'];
const grid = document.getElementById('grid');
const tiles = new Map(); // name -> tile: residents, orphaned alts, and alts while their owner's panel is open
const panels = new Map(); // owner -> its open alts panel
let bots = [];
// the RL arena's characters (rl_ names, the gallery's champions: the roster's `arena`) are the Arena tab's: no tile here,
// and no name or label over them in anyone's view
let arenaNames = new Set();
const isArena = b => !!b.arena || /^rl_/.test(b.username);
let hovered = null; // the tile under the pointer, for the keys
let waitText = 'scene loading…'; // what a view shows until the renderer is up: the cache download's progress
let groundItems = []; // the feed's ground items near the agents, for the map's Items layer
let R = null; // the renderer, once its bundle has loaded and init() resolved

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const ago = s => s < 60 ? `${s}s` : s < 3600 ? `${Math.floor(s / 60)}m` : `${Math.floor(s / 3600)}h ${Math.floor(s / 60) % 60}m`;
const cap = s => s.charAt(0).toUpperCase() + s.slice(1);
const byName = name => bots.find(b => b.username === name);
const norm = s => String(s ?? '').toLowerCase().replace(/[_ ]+/g, ' ').trim();
const fmt = n => Number(n).toLocaleString('en-GB');
const store = (k, v) => { try { v === undefined ? localStorage.removeItem(k) : localStorage.setItem(k, v); } catch { /* private mode */ } };
// a key's older name (lab.who for academy.who) still read: a browser's earlier choices are kept
const load = (k, d) => { try { return localStorage.getItem(k) ?? localStorage.getItem(k.replace(/^academy\./, 'lab.')) ?? d; } catch { return d; } };
const initials = name => String(name).split(/\s+/).map(w => w[0]).join('').slice(0, 3).toUpperCase();
// an item sprite, or the item's initials when the sprite export is not there yet
window.academyImgFail = img => img.replaceWith(Object.assign(document.createElement('span'), { className: 'nm', textContent: img.dataset.nm || '?' }));
const itemImg = (id, name) => `<img src="/sprite/item/${id}.png" alt="" data-nm="${esc(initials(name))}" onerror="academyImgFail(this)">`;

// ---- who plays a character: the four kinds and the filter over them ----
const KINDS = ['person', 'copilot', 'resident', 'bot'];
const KIND_LABEL = { person: 'People', copilot: 'Co-pilots', resident: 'AI', bot: 'Bots' };
const KIND_TITLE = { person: 'a person at the client', copilot: 'a person\'s character while a co-pilot agent holds the controls', resident: 'an AI agent playing its own account', bot: 'a scripted bot' };
const whoBox = document.getElementById('who');
// two choices: the hiscores' (bots hidden until asked for) and everything else's (all shown)
const whoDefault = scope => scope === 'hiscores' ? ['person', 'copilot', 'resident'] : KINDS;
const whoParse = text => new Set(String(text).split(',').filter(k => KINDS.includes(k)));
const whoSets = { '': whoParse(load('academy.who', whoDefault('').join(','))), hiscores: whoParse(load('academy.who.hiscores', whoDefault('hiscores').join(','))) };
const whoCounts = { '': {}, hiscores: {} };
let whoScope = '', whoHtml = '';
const who = {
    kinds: KINDS,
    on: kind => whoSets[whoScope].has(kind) || !KINDS.includes(kind), // a row from before the server said (no kind) is always shown
    // a row's kinds: `actors` (a list, or a fight's {name: kind}) or `actor`; shown when any of them is on
    of: row => row.actors ? (Array.isArray(row.actors) ? row.actors : Object.values(row.actors)) : [row.actor],
    shows: row => who.of(row).some(who.on),
    mark: kind => KINDS.includes(kind) ? `<i class="wm" data-w="${kind}" title="${esc(KIND_TITLE[kind])}"></i>` : '',
    tag: kind => KINDS.includes(kind) ? `<span class="wt" data-w="${kind}" title="${esc(KIND_TITLE[kind])}">${kind === 'copilot' ? 'co-pilot' : kind === 'resident' ? 'AI' : kind}</span>` : '',
    // the numbers on the toggles: the characters online by kind, or on the hiscores its rows
    counts(scope, counts) { whoCounts[scope] = counts; if (scope === whoScope) whoDraw(); },
    // what a link or a replaceState adds to keep the choice in the address
    suffix: () => { const set = KINDS.filter(k => whoSets[whoScope].has(k)).join(','); return set === whoDefault(whoScope).join(',') ? '' : `?who=${set}`; },
};
function whoDraw() {
    const html = KINDS.map(k => `<button type="button" data-w="${k}" class="${whoSets[whoScope].has(k) ? 'on' : ''}" aria-pressed="${whoSets[whoScope].has(k)}" title="${esc(cap(KIND_TITLE[k]))}: ${whoScope === 'hiscores' ? 'on the hiscores' : 'online now'}"><i class="wm" data-w="${k}"></i>${KIND_LABEL[k]}<b>${whoCounts[whoScope][k] ?? 0}</b></button>`).join('');
    if (html !== whoHtml) whoBox.innerHTML = whoHtml = html; // only when it changed: the counts arrive every tick, and a button replaced under the pointer loses its click
}
function whoSet(set) {
    whoSets[whoScope] = set;
    store(whoScope ? 'academy.who.hiscores' : 'academy.who', [...set].join(','));
    history.replaceState(null, '', (location.hash.split('?')[0] || '#live') + who.suffix());
    whoDraw();
    for (const li of railList.children) if (li.dataset.w) li.hidden = !li.dataset.w.split(' ').some(who.on);
    document.dispatchEvent(new CustomEvent('academy:who'));
}
whoBox.addEventListener('click', e => {
    const b = e.target.closest('button[data-w]');
    if (!b) return;
    const set = new Set(whoSets[whoScope]);
    set.has(b.dataset.w) ? set.delete(b.dataset.w) : set.add(b.dataset.w);
    whoSet(set);
});

// ---- the shell: hash routes, sizes, the world toggle ----
const VIEWS = ['live', 'map', 'hiscores', 'moments', 'fights', 'arena'];
const viewHooks = {};
function route() {
    const [path, query] = location.hash.replace(/^#/, '').split('?');
    const [name, ...rest] = path.split('/');
    const view = VIEWS.includes(name) ? name : 'live';
    whoScope = view === 'hiscores' ? 'hiscores' : '';
    const asked = new URLSearchParams(query || '').get('who');
    if (asked != null) { whoSets[whoScope] = whoParse(asked); store(whoScope ? 'academy.who.hiscores' : 'academy.who', [...whoSets[whoScope]].join(',')); }
    else if (who.suffix()) history.replaceState(null, '', '#' + (path || 'live') + who.suffix()); // a link without the choice gets the kept one
    whoDraw();
    for (const li of document.getElementById('raillist').children) if (li.dataset.w) li.hidden = !li.dataset.w.split(' ').some(who.on);
    for (const v of document.querySelectorAll('.view')) v.hidden = v.dataset.view !== view;
    // four destinations: the Arena is Standings and Training; the fights open from Standings, a run's pages from Training;
    // the moments are the feed's highlights
    const dest = view === 'fights' ? 'arena' : view;
    for (const a of document.querySelectorAll('#nav a[href^="#"]')) a.classList.toggle('on', a.getAttribute('href') === '#' + dest);
    const sub = document.getElementById('arenanav');
    sub.hidden = dest !== 'arena';
    const tab = view !== 'fights' && rest.length && rest[0] ? 'training' : 'standings';
    for (const a of sub.querySelectorAll('a')) a.classList.toggle('on', a.dataset.t === tab);
    document.getElementById('sizes').hidden = view !== 'live'; // tile sizes mean nothing elsewhere; the views use the room for their tools
    for (const [v, hook] of Object.entries(viewHooks)) {
        if (v === view) hook.show?.(rest.join('/'));
        else hook.hide?.();
    }
    for (const t of tiles.values()) tileFps(t);
}
addEventListener('hashchange', route);
viewHooks.live = { show: rest => focus(only ? '' : decodeURIComponent(rest || '')), hide: () => {} };
document.body.dataset.size = load('academy.size', 'M');
for (const b of document.querySelectorAll('#sizes button')) {
    b.classList.toggle('on', b.dataset.size === document.body.dataset.size);
    b.onclick = () => {
        document.body.dataset.size = b.dataset.size;
        store('academy.size', b.dataset.size);
        for (const x of document.querySelectorAll('#sizes button')) x.classList.toggle('on', x === b);
        layout();
    };
}
(function worlds() {
    const box = document.getElementById('worlds');
    const h = location.host;
    let prod, dev;
    if (/^dev\./.test(h)) { dev = h; prod = h.replace(/^dev\./, ''); }
    else if (/:7797$/.test(h)) { dev = h; prod = h.replace(/:7797$/, ':7796'); }
    else if (/:7796$/.test(h)) { prod = h; dev = h.replace(/:7796$/, ':7797'); }
    else { box.hidden = true; return; }
    const me = dev === h ? 'dev' : 'prod';
    box.innerHTML = `<a href="//${prod}/live${location.hash}" class="${me === 'prod' ? 'on' : ''}">prod</a><a href="//${dev}/live${location.hash}" class="${me === 'dev' ? 'on' : ''}">dev</a>`;
})();

// ---- the renderer ----
async function loadRenderer() {
    const scene = document.getElementById('scene');
    try {
        const manifest = await (await fetch('/live/renderer/asset-manifest.json', { cache: 'no-store' })).json();
        const files = manifest.files || {};
        if (files['main.css']) { const l = document.createElement('link'); l.rel = 'stylesheet'; l.href = files['main.css']; document.head.appendChild(l); }
        await new Promise((resolve, reject) => {
            addEventListener('labrenderer', resolve, { once: true });
            const s = document.createElement('script');
            s.src = files['main.js'];
            s.onerror = reject;
            document.body.appendChild(s);
        });
        const r = window.academyRenderer;
        await r.init({ onProgress: text => {
            scene.textContent = text;
            // "loading the cache, 34%": the whole world comes down once (92 MB), then the browser keeps it
            const pct = /(\d+)%/.exec(text);
            waitText = pct ? `downloading the world, ${pct[1]}% · first visit only` : text;
            for (const w of document.querySelectorAll('.screen .wait, .mwait')) w.textContent = waitText;
        } });
        waitText = 'scene loading…';
        R = r;
        scene.textContent = `scene: ${r.cacheName}`;
        scene.hidden = true; // said only while it loads or when it fails
        for (const t of tiles.values()) ensureView(t);
    } catch (e) {
        // a dropped download (a world restart, the Wi-Fi): say so and reload; the cache resumes where it stopped
        scene.textContent = 'renderer failed: ' + (e && e.message ? e.message : e);
        for (const w of document.querySelectorAll('.screen .wait, .mwait')) w.textContent = waitText = 'the world download dropped · retrying in 15 s';
        console.error(e);
        setTimeout(() => location.reload(), 15000);
    }
}
function ensureView(t) {
    if (!R || t.view) return;
    const canvas = t.querySelector('canvas.vc');
    t.querySelector('.wait')?.remove();
    t.view = R.addView(canvas, { follow: t.dataset.who, fps: 15, overlay: (ctx, v, project) => overlay(t, ctx, v, project), ...(t === focused ? { w: 1024, h: 668 } : {}) }); // the watched one at twice the size
    tileFps(t);
}
function overlay(t, ctx, v, raw) {
    // players get their name over the head (the followed one in green); of the NPCs only the one the character is
    // fighting is marked, with its name: the scene draws the rest as models at their spawns
    ctx.save();
    ctx.font = '600 11px system-ui, sans-serif';
    ctx.textAlign = 'center';
    ctx.lineWidth = 3;
    ctx.lineJoin = 'round';
    const target = byName(t.dataset.who)?.combat;
    const now = performance.now();
    const W = ctx.canvas.width, H = ctx.canvas.height;
    for (const name of R.entities()) {
        const p = R.position(name);
        if (!p) continue;
        const project = (x, z, h) => raw(x, z, h, name); // on its own ground
        const npc = name.startsWith('#');
        hitsOver(ctx, p, project, now);
        headOver(ctx, p, project);
        if (arenaNames.has(name) || /^rl_/.test(name)) continue;
        chatOver(ctx, p, project, now);
        if (npc && !(target && p.e.name === target && p.e.hp != null)) continue;
        const s = project(p.x + 0.5, p.z + 0.5, npc ? -1.2 : -1.75);
        if (!s || s[0] < -20 || s[0] > W + 20 || s[1] < -20 || s[1] > H + 20) continue;
        const me = name === t.dataset.who;
        const label = npc ? p.e.name : name;
        ctx.strokeStyle = '#000';
        if (npc) { ctx.fillStyle = '#f2555a'; ctx.beginPath(); ctx.arc(s[0], s[1] + 9, 4, 0, Math.PI * 2); ctx.fill(); ctx.stroke(); }
        ctx.strokeText(label, s[0], s[1]);
        ctx.fillStyle = npc ? '#ffb3b5' : me ? '#b6ffd6' : '#ffffff';
        ctx.fillText(label, s[0], s[1]);
    }
    ctx.restore();
}
// hitsplats as the client draws them: the hitmark sprite (298: miss, hit, poison, disease, ...) with the damage on it,
// up to four at once around the chest, for a second and a half; and the health bar over the head for a few seconds
// after the last hit
const HITMARKS = [0, 1, 2, 3, 4].map(i => { const im = new Image(); im.src = `/sprite/ui/298_${i}.png`; return im; });
const HIT_SLOTS = [[0, 0], [0, -14], [-12, -7], [12, -7]];
function hitsOver(ctx, p, project, now) {
    if (now - p.hitAt > 5000) return;
    const s = project(p.x + 0.5, p.z + 0.5, -1.0);
    if (!s || s[0] < -30 || s[0] > ctx.canvas.width + 30 || s[1] < -30 || s[1] > ctx.canvas.height + 30) return;
    ctx.save();
    const max = p.e.maxHp || 0;
    if (max > 0) {
        const top = project(p.x + 0.5, p.z + 0.5, p.e.look?.npc != null ? -1.6 : -2.05);
        if (top) {
            const w = 30, x = Math.round(top[0] - w / 2), y = Math.round(top[1] - 18); // above the name
            ctx.fillStyle = '#ff0000'; ctx.fillRect(x, y, w, 5);
            ctx.fillStyle = '#00ff00'; ctx.fillRect(x, y, Math.round((w * Math.max(0, p.e.hp ?? 0)) / max), 5);
        }
    }
    ctx.font = '700 11px Arial, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    p.hits.slice(-4).forEach((h, i) => {
        const im = HITMARKS[h.damage > 0 || h.type > 1 ? Math.min(4, Math.max(1, h.type)) : 0];
        const [dx, dy] = HIT_SLOTS[i];
        const x = s[0] + dx, y = s[1] + dy;
        if (im.complete && im.naturalWidth) ctx.drawImage(im, Math.round(x - 12), Math.round(y - 12));
        ctx.lineWidth = 2; ctx.strokeStyle = '#000'; ctx.strokeText(String(h.damage), x, y + 1);
        ctx.fillStyle = '#fff'; ctx.fillText(String(h.damage), x, y + 1);
    });
    ctx.restore();
}
// a player's overhead icons as the client stacks them over the head, above the health bar's place: the skull (439),
// then the prayer (440: Protect from Melee, Missiles, Magic, Retribution, Smite, Redemption, ...)
const HEAD_ICONS = {};
const headIcon = id => (HEAD_ICONS[id] ??= Object.assign(new Image(), { src: `/sprite/ui/${id}.png` }));
const headIcons = e => [e.skull != null && `439_${e.skull}`, e.head != null && `440_${e.head}`].filter(Boolean);
function headOver(ctx, p, project) {
    const ids = headIcons(p.e);
    if (!ids.length) return;
    const top = project(p.x + 0.5, p.z + 0.5, -2.05);
    if (!top) return;
    ids.forEach((id, i) => { const im = headIcon(id); if (im.complete && im.naturalWidth) ctx.drawImage(im, Math.round(top[0] - 12), Math.round(top[1] - 45 - i * 25)); });
}
// what someone says, in the client's yellow over the head for three seconds, above the name and the health bar
function chatOver(ctx, p, project, now) {
    if (!p.said || now - p.said.at > 3000) return;
    const top = project(p.x + 0.5, p.z + 0.5, p.e.look?.npc != null ? -1.6 : -2.05);
    if (!top || top[0] < -100 || top[0] > ctx.canvas.width + 100 || top[1] < -20 || top[1] > ctx.canvas.height + 20) return;
    ctx.save();
    ctx.font = '700 12px Arial, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'alphabetic';
    const icons = headIcons(p.e).length;
    const y = Math.round(top[1] - (icons ? 24 + icons * 25 : now - p.hitAt < 5000 && p.e.maxHp ? 24 : 12));
    ctx.fillStyle = '#000'; ctx.fillText(p.said.text, top[0] + 1, y + 1);
    ctx.fillStyle = '#ffff00'; ctx.fillText(p.said.text, top[0], y);
    ctx.restore();
}
function addLine(t, text, pub) {
    const next = /^Next:\s*(.*)$/.exec(text);
    if (next) { t.querySelector('.cap .act').textContent = next[1]; return; }
    const say = t.querySelector('.cap .say');
    say.textContent = text;
    say.classList.toggle('pub', !!pub);
    (t.said ||= []).unshift({ text, at: Date.now() }); // the few before it, for the dock
    t.said.length = Math.min(t.said.length, 4);
    if (docked === t) dockSaid(t);
}
// a tile off screen, or in a hidden view, draws at 2 fps; in view at 15
const seen = new IntersectionObserver(entries => { for (const e of entries) { const t = e.target.closest('.tile'); t.visible = e.isIntersecting; tileFps(t); } }, { threshold: 0.05 });
function tileFps(t) {
    if (!R || !t.view) return;
    const liveShown = !document.querySelector('.view[data-view="live"]').hidden;
    R.setFps(t.view, t.awaySince ? 0 : liveShown && t === focused ? 30 : liveShown && t.visible !== false ? 15 : liveShown ? 2 : 0); // an away tile keeps its last frame; nothing while another view is shown (the map takes the canvas)
}

// ---- the grid ----
function status(b) {
    const idle = b.idleSeconds ?? 0;
    if (b.combat) return ['fight', `Fighting ${b.combat}`];
    if (idle >= STALE) return ['stuck', `Idle ${ago(idle)}`];
    if (b.busy && b.busy.length) return ['active', cap(b.busy.join(', '))];
    return ['idle', `Idle ${ago(idle)}`];
}
const folded = b => !only && !!b.owner && bots.some(o => o.username === b.owner && !o.owner);

function makeTile(b) {
    const t = document.createElement('div');
    t.className = 'tile';
    t.dataset.who = b.username;
    const name = encodeURIComponent(b.username);
    // two chips at the top right: the side panel (open on the inventory; its own tab icons reach the rest) and the bank
    const strip = `<button class="ti" type="button" data-tab="3" title="Inventory, gear, skills… (4; 1-7 for the tabs)"><img src="/sprite/ui/900.png" alt=""></button><button class="ti bk" type="button" data-tab="bank" title="Bank (b)"><img src="/sprite/ui/318_5.png" alt=""></button>`;
    t.innerHTML = `<div class="screen"><canvas class="vc" width="512" height="334"></canvas><div class="wait">${esc(waitText)}</div>
        <div class="line"><a class="back plate" href="#live" title="Back to everyone">‹</a><span class="plate"><span class="dot"></span><a class="who" href="#live/${name}">${esc(b.username)}</a><span class="pill" hidden>Co-pilot</span><span class="state"></span><span class="chipslot"></span></span><a class="place plate" href="#map/${name}" title="Find on the map"></a><span class="sc plate" hidden></span><span class="hp plate"><span class="bar"><i></i></span><span class="hpn"></span></span></div>
        <div class="cap"><span class="say"></span><code class="act"></code></div><div class="strip">${strip}</div></div>
        <div class="bank" hidden></div>`;
    t.addEventListener('mouseenter', () => { hovered = t; });
    t.addEventListener('mouseleave', () => { if (hovered === t) hovered = null; });
    // a click on the view watches that character alone, large
    t.querySelector('canvas.vc').addEventListener('click', () => { if (t !== focused && !only) location.hash = `#live/${name}`; });
    t.querySelector('.strip').addEventListener('click', e => {
        const btn = e.target.closest('.ti');
        if (!btn) return;
        if (btn.dataset.tab === 'bank') { if (t !== focused && !only) { wantBank = true; location.hash = `#live/${name}`; } else toggleBank(t); return; }
        docked === t && !focused ? dockHide() : dockShow(t, 3);
    });
    seen.observe(t.querySelector('.screen'));
    ensureView(t);
    return t;
}
function dropTile(t) {
    closeBank(t);
    if (docked === t) dockHide();
    if (focused === t) focused = null;
    if (R && t.view) { R.removeView(t.view); t.view = null; }
    t.remove();
}
// ---- the dock beside the views: one character's side panel (its own tab row live) and its skills, as the game draws them ----
const dock = document.getElementById('dock');
let docked = null; // the tile whose panels the dock shows
let focused = null; // the tile watched alone (#live/<name>)
let wantFocus = '', wantBank = false; // asked for before its tile was there
function dockShow(t, tab) {
    docked = t;
    if (tab != null) t.dataset.tab = String(tab);
    t.dataset.tab ??= '3';
    dock.hidden = false;
    dock.querySelector('.dh b').textContent = t.dataset.who;
    dock.querySelector('.dh a').href = `#live/${encodeURIComponent(t.dataset.who)}`;
    for (const x of tiles.values()) x.classList.toggle('docked', x === t);
    dockSaid(t);
    renderPanel(t);
    layout();
}
// what it said before the line on its view, the newest first
function dockSaid(t) {
    const clock = at => new Date(at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
    dock.querySelector('.said').innerHTML = (t.said || []).slice(1).map(l => `<li><span>${clock(l.at)}</span>${esc(l.text)}</li>`).join('');
}
function dockHide() {
    docked = null;
    dock.hidden = true;
    for (const x of tiles.values()) x.classList.remove('docked');
    layout();
}
dock.querySelector('.dh button').onclick = () => (focused ? (location.hash = '#live') : dockHide());
new ResizeObserver(es => { for (const e of es) dock.style.setProperty('--s', String(e.contentRect.width / 249)); }).observe(dock.querySelector('.panels'));
setInterval(() => { if (docked && !dock.hidden && !document.hidden) renderPanel(docked); }, 2500); // the backpack and the levels as they change
/** Watch one character alone (its view large, its panels beside it, everyone else in a strip under it), or everyone. */
function focus(name) {
    const t = name ? tiles.get(name) : null;
    wantFocus = name && !t ? name : '';
    if (focused === t) return;
    const was = focused;
    focused = t;
    document.body.classList.toggle('focus', !!t);
    for (const x of [was, t]) if (x) {
        x.classList.toggle('focused', x === t);
        closeBank(x);
        if (R && x.view) { R.removeView(x.view); x.view = null; ensureView(x); } // drawn again at its new size
    }
    if (t) { dockShow(t, 3); if (wantBank) openBank(t); t.scrollIntoView({ block: 'start' }); } else dockHide();
    wantBank = false;
    for (const x of tiles.values()) tileFps(x);
}
// ---- the side panel: the 530 fixed-mode panel (interface 548) with the tab interfaces drawn inside it ----
const PANEL = { origin: [516, 168], frame: [34, 16, 60, 54, 78], tabs: [92, 320, 274, 149, 387, 271, 192] };
const TAB_ICONS = [45, 46, 47, 48, 49, 50, 51], TAB_BACKS = [38, 39, 40, 41, 42, 43, 44]; // 548's top row, in tab order
const SKILL_TEXTS = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
const EQUIP_SLOTS = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
// the standard spellbook's spells (192's children): [lit, dark] sprites; the client script picks one by the Magic level
const SPELL_SPRITES = {"0":[356,394],"1":[15,65],"3":[358,408],"4":[17,67],"5":[18,68],"6":[21,19],"7":[20,70],"8":[21,71],"9":[22,72],"10":[23,73],"11":[24,74],"12":[320,369],"13":[25,75],"14":[23,76],"15":[355,77],"16":[43,78],"17":[32,79],"18":[355,80],"19":[31,81],"20":[32,82],"21":[355,83],"22":[34,84],"23":[355,405],"24":[35,85],"25":[36,86],"26":[355,87],"27":[38,88],"28":[43,89],"29":[53,103],"30":[320,370],"31":[324,374],"32":[355,104],"33":[38,90],"34":[41,91],"35":[49,92],"36":[43,93],"37":[355,105],"38":[44,94],"39":[49,95],"40":[354,404],"41":[61,111],"42":[60,110],"43":[59,109],"44":[355,373],"45":[46,96],"46":[47,97],"47":[355,407],"48":[46,98],"49":[49,99],"51":[50,100],"52":[51,101],"53":[57,107],"54":[350,399],"55":[46,102],"56":[320,371],"57":[58,108],"58":[322,372],"59":[350,400],"60":[352,402],"61":[43,403],"62":[350,401],"63":[1565,1571]};
const QUEST_COLORS = [0xff0000, 0xffff00, 0x00ff00], HEADING = 0xff9933; // not started, started, done; "Free Quests" and the like
const PRAYERS = ['Thick Skin', 'Burst of Strength', 'Clarity of Thought', 'Sharp Eye', 'Mystic Will', 'Rock Skin', 'Superhuman Strength', 'Improved Reflexes', 'Rapid Restore', 'Rapid Heal', 'Protect Item', 'Hawk Eye', 'Mystic Lore', 'Steel Skin', 'Ultimate Strength', 'Incredible Reflexes', 'Protect from Summoning', 'Protect from Magic', 'Protect from Missiles', 'Protect from Melee', 'Eagle Eye', 'Mystic Might', 'Retribution', 'Redemption', 'Smite', 'Chivalry', 'Piety'];
let IFACES = null;
academyIfaces.load().then(d => { IFACES = d; if (docked) renderPanel(docked); for (const t of tiles.values()) if (t.classList.contains('banking')) renderBank(t); });
function combatLevel(sk) {
    const l = n => sk[n]?.level ?? 1;
    const base = 0.25 * (l('Defence') + l('Hitpoints') + Math.floor(l('Prayer') / 2) + Math.floor(l('Summoning') / 2));
    return Math.floor(base + Math.max(0.325 * (l('Attack') + l('Strength')), 0.325 * Math.floor(1.5 * l('Ranged')), 0.325 * Math.floor(1.5 * l('Magic'))));
}
async function renderPanel(t) {
    const tab = Number(t.dataset.tab);
    const now = Date.now();
    if (!t.panelData || now - (t.panelAt || 0) > 5000) {
        try { t.panelData = await (await fetch(`/api/player/panel?name=${encodeURIComponent(t.dataset.who)}`)).json(); t.panelAt = now; } catch { t.panelData = null; }
    }
    if (docked !== t) return; // closed, or another's, while the data came
    const [main, second] = dock.querySelectorAll('.hpanel');
    drawPanel(main, t.panelData, tab, true);
    drawPanel(second, t.panelData, tab === 1 ? 3 : 1, false); // the skills under it (the backpack, while the tab above is the skills)
}
/** One tab of a character's side panel into [box], from the panel API's data; [live]: its tab row switches the dock's tab. */
function drawPanel(box, d, tab, live) {
    if (!IFACES) { box.innerHTML = `<div class="pw"><div class="note">panel art loading…</div></div>`; return; }
    if (!box.querySelector('.pf')) {
        box.innerHTML = `<div class="pw"><div class="pf"><div class="frame"></div><div class="pc"><div class="if"></div></div></div></div>`;
        if (live) box.querySelector('.frame').addEventListener('click', e => { const hit = e.target.closest('[data-tab]'); if (hit && docked) dockShow(docked, Number(hit.dataset.tab)); });
    }
    academyIfaces.render(box.querySelector('.frame'), IFACES[548], { origin: PANEL.origin, within: PANEL.frame, attrs: c => { const i = TAB_ICONS.indexOf(c.child), b = TAB_BACKS.indexOf(c.child); return i >= 0 && live ? `data-tab="${i}" title="${TAB_NAMES[i]}"` : b === tab ? 'data-lit="1"' : ''; } });
    const inner = box.querySelector('.if'), comps = IFACES[PANEL.tabs[tab]];
    if (!d || d.error || !comps) { inner.innerHTML = `<div class="note">${esc(d?.error || (comps ? 'no panel' : TAB_NAMES[tab]))}</div>`; return; }
    const sk = d.skills || {}, hooks = {};
    if (tab === 0) hooks.text = c => c.child === 0 ? (d.equipment?.weapon?.name || 'Unarmed') : c.child === 23 ? `Combat Lvl: ${combatLevel(sk)}` : c.child === 28 ? 'Auto Retaliate<br>(On)' : undefined;
    if (tab === 1) {
        const text = {}, title = {};
        for (const [s, ch] of Object.entries(SKILL_TEXTS)) { const v = sk[s]; text[ch] = String(v?.boosted ?? v?.level ?? 1); text[ch + 1] = String(v?.level ?? 1); title[ch] = title[ch + 1] = `${s}: ${fmt(v?.xp ?? 0)} xp`; }
        hooks.text = c => text[c.child];
        hooks.attrs = c => title[c.child] ? `title="${esc(title[c.child])}"` : '';
        hooks.hide = c => c.child <= 3; // the backing box behind the grid, which the client hides
        hooks.fit = c => c.child === 149; // the eight rows in the tab's height, no scroll
    }
    if (tab === 2) {
        // the quest list: the client script stacks the visible names in its scroll layer (1), 15 px apart, a gap before each heading
        const ys = {};
        let y = 4;
        const names = comps.filter(c => c.parent === 1 && c.type === 'text' && !c.hidden).sort((a, b) => a.y - b.y || a.child - b.child); // the design's order: headings, then their quests
        for (const c of names) {
            if (c.color === HEADING && y > 4) y += 6;
            ys[c.child] = y;
            y += 15;
        }
        hooks.y = c => ys[c.child];
        hooks.text = c => c.child === 2 ? `Quest Points: ${d.questPoints ?? 0}` : undefined;
        hooks.color = c => ys[c.child] != null && c.color !== HEADING ? QUEST_COLORS[d.quests?.[c.text] ?? 0] : undefined;
    }
    if (tab === 6) {
        const magic = sk.Magic?.boosted ?? sk.Magic?.level ?? 1;
        hooks.hide = c => c.child >= 64 && c.child <= 69; // the filter toggles: the client moves the spells down for them
        hooks.sprite = c => { const pair = SPELL_SPRITES[c.child], lvl = d.spells?.[c.child]; return pair && lvl != null ? pair[magic >= lvl ? 0 : 1] : undefined; };
        hooks.attrs = c => d.spells?.[c.child] != null ? `title="Level ${d.spells[c.child]}"` : '';
    }
    if (tab === 3) hooks.items = () => d.inventory || [];
    if (tab === 4) hooks.items = () => Object.entries(d.equipment || {}).filter(([s, it]) => it && EQUIP_SLOTS[s] != null).map(([s, it]) => ({ ...it, slot: EQUIP_SLOTS[s] }));
    if (tab === 5) {
        const active = new Set((d.prayer?.active || []).map(p => PRAYERS.indexOf(p)));
        hooks.show = c => c.spriteId === 155 && active.has((c.child - 4) >> 1);
        hooks.text = c => c.child === 1 ? `${d.prayer?.points ?? '?'}/${d.prayer?.max ?? '?'}` : undefined;
        hooks.attrs = c => c.type === 'sprite' && c.spriteId !== 155 && c.child >= 5 && c.child <= 57 ? `title="${esc(PRAYERS[(c.child - 4) >> 1] || '')}"` : '';
    }
    academyIfaces.render(inner, comps, hooks);
}

/** One fighter's backpack (tab 3) or worn gear (tab 4) in the game's own side panel, from a kit ({inventory,
 *  equipment}: the panel API's or a replay's), into [box]; the frame is drawn once, the items each call. */
function kitPanel(box, d, tab) {
    if (!IFACES) { box.innerHTML = `<div class="pw"><div class="note">panel art loading…</div></div>`; return; }
    if (box.dataset.tab !== String(tab)) {
        box.innerHTML = `<div class="pw"><div class="pf"><div class="frame"></div><div class="pc"><div class="if"></div></div></div></div>`;
        academyIfaces.render(box.querySelector('.frame'), IFACES[548], { origin: PANEL.origin, within: PANEL.frame, attrs: c => TAB_BACKS.indexOf(c.child) === tab ? 'data-lit="1"' : '' });
        box.dataset.tab = String(tab);
    }
    const items = tab === 3 ? () => d?.inventory || [] : () => Object.entries(d?.equipment || {}).filter(([s, it]) => it && EQUIP_SLOTS[s] != null).map(([s, it]) => ({ ...it, slot: EQUIP_SLOTS[s] }));
    academyIfaces.render(box.querySelector('.if'), IFACES[PANEL.tabs[tab]], { items });
}

function update(t, b) {
    const [s, text] = status(b);
    t.dataset.s = s;
    t.querySelector('.line').dataset.s = s;
    const st = t.querySelector('.state');
    st.dataset.s = s;
    st.textContent = s === 'stuck' ? ago(b.idleSeconds ?? 0) : s === 'fight' ? b.combat : ''; // only what needs a look: how long idle, whom it fights
    st.title = [text, ...(b.busy || [])].join(', ');
    const pos = `${b.x}, ${b.y}${b.z ? `, floor ${b.z}` : ''}`;
    const pl = t.querySelector('.place');
    pl.textContent = b.place || pos;
    pl.title = `${b.place ? b.place + ': ' : ''}${pos} (find on the map)`;
    const hp = t.querySelector('.hp');
    const max = b.maxHitpoints || 0;
    hp.querySelector('.hpn').textContent = max ? `${b.hitpoints}/${max}` : `HP ${b.hitpoints}`;
    hp.querySelector('.bar').hidden = !max;
    if (max) hp.querySelector('.bar i').style.width = `${Math.max(0, Math.min(100, (100 * b.hitpoints) / max))}%`;
    hp.classList.toggle('low', !!max && b.hitpoints * 3 <= max);
    t.querySelector('.pill').hidden = !b.copilot;
    if (b.copilot) t.querySelector('.pill').textContent = `Co-pilot ${b.copilot.state}`;
    // two rows: the goal, and the agent's next steps with their measured progress
    const goal = (b.copilot ? b.copilot.goal : b.objective) || 'No objective set';
    t.querySelector('.who').title = `Goal: ${goal}` + (b.plan?.length ? `\nPlan: ${b.plan.join('; ')}` : '');
    // a resident's account score (its daemon's scorecard): the number on the view, its parts on hover
    const sc = t.querySelector('.sc');
    sc.hidden = b.score?.score == null;
    if (!sc.hidden) {
        sc.textContent = b.score.score;
        sc.title = `Account score ${b.score.score}/100: ` + SCORE_PARTS.map(([k, label]) => `${label} ${b.score[k] ?? 'n/a'}`).join(', ');
    }
}
const SCORE_PARTS = [['gear', 'gear'], ['wealth', 'wealth'], ['alts', 'alts'], ['ge', 'GE'], ['deaths', 'deaths']];
function chip(t) {
    const owner = t.dataset.who;
    const alts = bots.filter(a => a.owner === owner && folded(a) && tiles.get(a.username)?.parentNode !== grid);
    const slot = t.querySelector('.chipslot');
    t.classList.toggle('open', panels.has(owner));
    if (!alts.length) { slot.innerHTML = ''; return; }
    slot.innerHTML = `<button class="chip${panels.has(owner) ? ' on' : ''}" type="button" data-owner="${esc(owner)}" title="${panels.has(owner) ? 'Close' : 'Show'} ${esc(alts.map(a => a.username).join(', '))}"><span class="dots">${alts.map(a => `<span class="dot" data-s="${status(a)[0]}"></span>`).join('')}</span>${alts.length} alt${alts.length > 1 ? 's' : ''}</button>`;
}
function sortedInsert(into, t, key) {
    const next = [...into.children].find(c => c.classList.contains('tile') && key(c) > key(t));
    into.insertBefore(t, next ?? null);
}
// the grid's order: co-piloted characters, then the rest by name. A tile's group is fixed when it is made.
const residentKey = t => t.dataset.grp + t.dataset.who;
const groupOf = b => (b.copilot ? '0' : '1');
const AWAY_MS = 10 * 60 * 1000; // a tile holds its slot this long after its character leaves (a relog, a world restart)
function openPanel(owner) {
    const ownerTile = tiles.get(owner);
    if (panels.has(owner) || !ownerTile) return;
    const p = document.createElement('section');
    p.className = 'altpanel';
    p.dataset.owner = owner;
    p.innerHTML = `<div class="ah"><span>Alts of <b>${esc(owner)}</b></span><span class="n"></span><button class="btn" type="button">Close</button></div><div class="ag"></div>`;
    p.querySelector('.btn').onclick = () => closePanel(owner);
    ownerTile.after(p);
    panels.set(owner, p);
    for (const a of bots) if (a.owner === owner && folded(a) && !tiles.has(a.username)) addAlt(p, a);
    chip(ownerTile);
    layout();
}
function addAlt(p, a) {
    const t = makeTile(a);
    sortedInsert(p.querySelector('.ag'), t, x => x.dataset.who);
    tiles.set(a.username, t);
    update(t, a);
}
function closePanel(owner) {
    const p = panels.get(owner);
    if (!p) return;
    for (const t of p.querySelectorAll('.tile')) { dropTile(t); tiles.delete(t.dataset.who); }
    p.remove();
    panels.delete(owner);
    const t = tiles.get(owner);
    if (t) chip(t);
}
function layout() {
    const cs = getComputedStyle(grid);
    const cols = cs.gridTemplateColumns.split(' ').length;
    const gap = parseFloat(cs.columnGap) || 0;
    const left0 = grid.getBoundingClientRect().left + parseFloat(cs.paddingLeft);
    const width = grid.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    for (const p of grid.querySelectorAll(':scope > .altpanel')) {
        const owner = tiles.get(p.dataset.owner);
        const n = p.querySelectorAll('.tile').length;
        p.querySelector('.n').textContent = `${n} view${n === 1 ? '' : 's'} while open`;
        const at = Math.round((owner.getBoundingClientRect().left - left0) / ((width + gap) / cols));
        const span = Math.max(1, Math.min(n, cols));
        const beside = n <= cols - at - 1;
        p.classList.toggle('beside', beside);
        p.classList.toggle('below', !beside);
        p.style.gridColumn = beside ? `${at + 2} / span ${span}` : `${Math.min(at, cols - span) + 1} / span ${span}`;
        p.querySelector('.ag').style.gridTemplateColumns = `repeat(${span}, minmax(0, 1fr))`;
        const pr = p.getBoundingClientRect(), sr = owner.querySelector('.screen').getBoundingClientRect();
        p.style.setProperty('--cx', `${sr.left + sr.width / 2 - pr.left - 1}px`);
        p.style.setProperty('--cy', `${sr.top + sr.height / 2 - pr.top - 1}px`);
    }
}
let pending = 0;
addEventListener('resize', () => { cancelAnimationFrame(pending); pending = requestAnimationFrame(layout); });
grid.addEventListener('click', e => {
    const c = e.target.closest('.chip');
    if (!c) return;
    const owner = c.dataset.owner;
    panels.has(owner) ? closePanel(owner) : openPanel(owner);
});
function refresh(list) {
    arenaNames = new Set(list.filter(isArena).map(b => b.username));
    bots = only ? list.filter(b => b.username === only) : list.filter(b => !isArena(b));
    const names = new Set(bots.map(b => b.username));
    for (const [name, t] of tiles) if (!names.has(name)) {
        // gone from the roster: its tile stays where it is, dimmed, for a while (a relog or a restart brings it back to
        // the same slot and nobody else's tile moves); an alt's tile in a panel, or the one-character page's, goes at once
        if (!only && t.parentElement === grid && !arenaNames.has(name) && Date.now() - (t.awaySince ||= Date.now()) < AWAY_MS) {
            if (!t.classList.contains('away')) { t.classList.add('away'); closeBank(t); closePanel(name); const st = t.querySelector('.state'); st.dataset.s = 'idle'; st.textContent = 'Offline'; tileFps(t); }
            continue;
        }
        dropTile(t); tiles.delete(name); closePanel(name); if (R) R.forget(name);
    }
    for (const b of bots) {
        let t = tiles.get(b.username);
        if (t?.awaySince) { t.awaySince = 0; t.classList.remove('away'); tileFps(t); }
        if (!t) {
            if (folded(b)) {
                const p = panels.get(b.owner);
                if (p) addAlt(p, b);
                continue;
            }
            t = makeTile(b);
            t.dataset.grp = groupOf(b);
            tiles.set(b.username, t);
            sortedInsert(grid, t, residentKey);
            if (wantFocus === b.username) focus(wantFocus);
        }
        update(t, b);
    }
    for (const [owner, p] of panels) if (!p.querySelector('.tile')) closePanel(owner);
    for (const t of grid.querySelectorAll(':scope > .tile')) chip(t);
    layout();
    const alts = bots.filter(b => b.owner).length;
    document.getElementById('count').innerHTML = `<span class="live-dot"></span><b>${bots.length - alts}</b> on, <b>${alts}</b> alt${alts === 1 ? '' : 's'}`;
    const n = s => bots.filter(b => status(b)[0] === s).length;
    // each count opens where those characters are: the fights, or the tiles (the idle ones)
    document.getElementById('summary').innerHTML = [['fight', 'fighting', '#fights'], ['stuck', 'idle 2 min+', '#live']].filter(([s]) => n(s)).map(([s, label, to]) => `<a data-s="${s}" href="${to}"><span class="dot"></span>${n(s)} ${label}</a>`).join('');
    document.getElementById('empty').hidden = bots.length > 0;
}
function highlight(name) {
    document.querySelectorAll('.tile.hl').forEach(x => x.classList.remove('hl'));
    const b = byName(name);
    if (b && folded(b) && !tiles.has(b.username)) openPanel(b.owner);
    const t = tiles.get(name);
    if (t) { t.classList.add('hl'); t.scrollIntoView({ block: 'nearest', behavior: 'smooth' }); }
}

// ---- the bank over the view: the 530 bank window (interface 762) at the view's scale ----
const BANK = { cols: 8, cw: 48, rh: 36, x: 31, tabX: 21, tabY: 33, tabW: 48, sep: 18 };
const BANK_HIDE = new Set([...Array.from({ length: 18 }, (_, i) => 25 + i), ...Array.from({ length: 8 }, (_, i) => 43 + i), 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 101]);
function toggleBank(t) { t.classList.contains('banking') ? closeBank(t) : openBank(t); }
function openBank(t) {
    t.classList.add('banking');
    const box = t.querySelector('.bank');
    box.hidden = false;
    box.innerHTML = `<div class="bw"><div class="note">Opening the bank…</div></div>`;
    t.bankState = { tab: 0, cats: false, search: '' };
    refreshBank(t);
    t.bankTimer = setInterval(() => refreshBank(t), 5000);
}
function closeBank(t) {
    if (!t.classList.contains('banking')) return;
    t.classList.remove('banking');
    clearInterval(t.bankTimer);
    const box = t.querySelector('.bank');
    box.hidden = true;
    box.innerHTML = '';
    t.querySelector('.strip .bk')?.classList.remove('on');
}
async function refreshBank(t) {
    let data;
    try { data = await (await fetch(`/api/player/bank?name=${encodeURIComponent(t.dataset.who)}`)).json(); } catch { return; }
    if (!t.classList.contains('banking')) return;
    t.bankData = data;
    renderBank(t);
}
function bankRuns(data) {
    const runs = [];
    let at = 0;
    (data.tabSizes || []).forEach((size, i) => { if (size > 0) { runs.push({ tab: i + 1, from: at, to: at + size }); at += size; } });
    runs.push({ tab: 0, from: at, to: Infinity, main: true });
    return runs;
}
function renderBank(t) {
    const data = t.bankData, st = t.bankState;
    const box = t.querySelector('.bank');
    if (!IFACES) { box.innerHTML = `<div class="bw"><div class="note">bank art loading…</div></div>`; return; }
    if (!data || data.error) { box.innerHTML = `<div class="bw"><div class="note">${esc(data?.error || 'No bank')}</div></div>`; return; }
    const runs = bankRuns(data), items = data.items || [];
    const groups = [...new Set(items.map(i => i.group))].sort();
    const first = run => items.find(i => i.slot >= run.from && i.slot < run.to);
    const search = st.search.toLowerCase();
    const matches = i => !search || i.name.toLowerCase().includes(search);
    // the tab row: everything first, then the academy's categories or the character's own tabs, each with its first item
    const tabs = [{ key: 0, title: 'Everything', all: true }, ...(st.cats ? groups.slice(0, 8).map(g => ({ key: 'cat:' + g, title: g, it: items.find(i => i.group === g) })) : runs.filter(r => !r.main).map(r => ({ key: r.tab, title: `Tab ${r.tab}`, it: first(r) })))];
    const tabHtml = tabs.map((tb, i) => `<div class="tab ${st.tab === tb.key ? 'on' : ''}" data-tab="${esc(String(tb.key))}" title="${esc(tb.title)}" style="left:${BANK.tabX + i * BANK.tabW}px;top:${BANK.tabY}px"><img class="bg" src="/sprite/ui/${st.tab === tb.key ? 1421 : 1419}.png" alt="">${tb.all ? '<img class="inf" src="/sprite/ui/1434.png" alt="">' : tb.it ? `<span class="ico">${itemImg(tb.it.id, tb.it.name)}</span>` : ''}</div>`).join('');
    let cells = '', y = 0, shown = 0;
    const put = (list, startRow) => {
        let row = startRow, col = 0;
        for (const it of list) {
            cells += `<div class="it ${it.count === 0 ? 'ph' : ''} ${matches(it) ? '' : 'dim'}" style="left:${BANK.x + col * BANK.cw}px;top:${y + row * BANK.rh}px" title="${esc(it.name)}${it.count ? ` x ${fmt(it.count)}` : ' (placeholder)'}: ${fmt(it.value)} gp">${academyIfaces.item(it)}</div>`;
            shown++;
            if (++col === BANK.cols) { col = 0; row++; }
        }
        return row + (col ? 1 : 0);
    };
    if (typeof st.tab === 'string' && st.tab.startsWith('cat:')) {
        put(items.filter(i => i.group === st.tab.slice(4)), 0);
    } else if (st.tab === 0 && !st.cats) {
        let rows = 0, firstRun = true;
        for (const r of runs) {
            const list = items.filter(i => i.slot >= r.from && i.slot < r.to);
            if (!list.length) continue;
            if (!firstRun) { y += BANK.sep; cells += `<div class="sep" style="top:${y + rows * BANK.rh - BANK.sep + 4}px"><span>${r.main ? '' : `Tab ${r.tab}`}</span></div>`; }
            rows = put(list, rows);
            firstRun = false;
        }
    } else if (st.tab === 0) {
        put(items, 0);
    } else {
        const r = runs.find(x => x.tab === st.tab);
        put(r ? items.filter(i => i.slot >= r.from && i.slot < r.to) : [], 0);
    }
    const when = data.live ? 'live' : data.at ? `snapshot, ${new Date(data.at).toLocaleString()}` : 'snapshot';
    const scroll = box.querySelector('.grid')?.scrollTop || 0;
    if (!box.querySelector('.win')) box.innerHTML = `<div class="bw"><div class="win"></div><div class="tabs"></div><div class="grid"></div><div class="foot"><button class="cats" type="button" title="The academy's categories instead of the character's own tabs"></button><span class="v" title="${esc(when)}"></span><input type="text" placeholder="search" aria-label="Search the bank"></div></div>`;
    academyIfaces.render(box.querySelector('.win'), IFACES[762], { hide: c => BANK_HIDE.has(c.child), text: c => c.child === 97 ? String(data.used) : c.child === 98 ? String(data.capacity) : undefined, attrs: c => c.child === 22 ? 'data-close="1" title="Close (Esc)"' : c.child === 21 ? 'data-search="1" title="Search"' : '' });
    box.querySelector('.tabs').innerHTML = tabHtml;
    box.querySelector('.grid').innerHTML = cells + `<div style="position:absolute;left:0;top:${y + Math.ceil(shown / BANK.cols) * BANK.rh + 4}px;width:1px;height:1px"></div>`;
    box.querySelector('.grid').scrollTop = scroll;
    const cats = box.querySelector('.cats');
    cats.textContent = st.cats ? 'own tabs' : 'categories';
    cats.classList.toggle('on', st.cats);
    cats.onclick = () => { st.cats = !st.cats; st.tab = 0; renderBank(t); };
    box.querySelector('.v').textContent = `${fmt(data.value)} gp`;
    box.querySelector('[data-close]').onclick = () => closeBank(t);
    box.querySelector('.tabs').onclick = e => { const tab = e.target.closest('.tab'); if (!tab) return; const v = tab.dataset.tab; st.tab = v.startsWith('cat:') ? v : Number(v); renderBank(t); };
    const input = box.querySelector('input');
    if (document.activeElement !== input) input.value = st.search;
    box.querySelector('[data-search]').onclick = () => input.focus();
    input.oninput = () => { st.search = input.value; for (const it of box.querySelectorAll('.it')) it.classList.toggle('dim', !!st.search && !it.title.toLowerCase().includes(st.search.toLowerCase())); };
    input.onkeydown = e => { if (e.key === 'Escape') { e.stopPropagation(); closeBank(t); } };
    t.querySelector('.strip .bk')?.classList.add('on');
}

// ---- the world chat rail ----
const rail = document.getElementById('rail');
const railList = document.getElementById('raillist');
const MAX_LINES = 400;
let unread = 0;
let lastLine = 0;
function lineHtml(l) {
    const at = new Date(l.at);
    const t = `<span class="t" title="${esc(at.toLocaleString())}">${at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })}</span>`;
    const m = who.of(l).map(who.mark).join(''); // who plays the speaker (or, of a fight or a game, everyone in it)
    if (l.kind === 'event') return t + `<span><i class="k" data-k="${esc(String(l.event || ''))}" style="background:var(--c)"></i>${m}<b>${esc(l.who)}</b> <span class="x">${esc(l.text)}</span></span>`;
    if (l.kind === 'bots') return t + `<span><span class="ch">Bots</span>${m}<b>${esc(l.who)}</b> <span class="x">${esc(l.text)}</span></span>`;
    if (l.kind === 'pm') return t + `<span>${m}<b>${esc(l.who)}</b> <span class="w">to ${esc(l.to)}</span> <span class="x">${esc(l.text)}</span></span>`;
    return t + `<span>${m}<b>${esc(l.who)}</b> <span class="x">${esc(l.text)}</span>${l.place ? ` <span class="w">${esc(l.place)}</span>` : ''}</span>`;
}
function addLineToRail(l, initial) {
    if (only && l.who !== only && l.owner !== only && l.to !== only) return;
    const li = document.createElement('li');
    li.className = l.kind + (l.observer ? ' observer' : '') + (l.quiet ? ' quiet' : ''); // quiet: a game only bots played (Events only)
    li.dataset.who = l.kind === 'pm' ? String(l.to) : String(l.who);
    li.dataset.w = who.of(l).filter(Boolean).join(' ');
    li.hidden = !who.shows(l);
    li.innerHTML = lineHtml(l);
    railList.querySelector('.none')?.remove();
    railList.prepend(li);
    while (railList.children.length > MAX_LINES) railList.lastElementChild.remove();
    if (initial || li.hidden || l.quiet) return;
    if (document.body.classList.contains('folded') && l.kind !== 'event') { unread++; document.getElementById('unread').textContent = String(unread); }
}
railList.addEventListener('click', e => {
    const li = e.target.closest('li[data-who]');
    if (!li) return;
    railList.querySelectorAll('li.sel').forEach(x => x.classList.remove('sel'));
    li.classList.add('sel');
    if (location.hash && !location.hash.startsWith('#live')) location.hash = '#live';
    highlight(li.dataset.who);
});
document.getElementById('railfilters').addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    document.querySelectorAll('#railfilters button').forEach(x => x.classList.toggle('on', x === b));
    rail.dataset.f = b.dataset.f;
});
function fold(on) {
    document.body.classList.toggle('folded', on);
    store('academy.railfold', on ? '1' : '');
    if (!on) { unread = 0; document.getElementById('unread').textContent = ''; }
    layout();
}
document.getElementById('foldbtn').onclick = () => fold(true);
document.getElementById('feedbtn').onclick = () => fold(!document.body.classList.contains('folded'));
if (load('academy.railfold', '1')) fold(true); // folded until asked for: the views have the room
const nameInput = document.getElementById('obsname');
nameInput.value = load('academy.observer', 'Observer');
nameInput.onchange = () => store('academy.observer', nameInput.value.trim() || 'Observer');
document.getElementById('composer').onsubmit = async e => {
    e.preventDefault();
    const input = document.getElementById('msg');
    const text = input.value.trim();
    if (!text) return;
    input.value = '';
    try { await fetch('/api/chat', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: nameInput.value.trim() || 'Observer', text }) }); } catch { input.value = text; }
};

// ---- the stream and the feed ----
function onLine(l) {
    lastLine = Math.max(lastLine, l.id || 0);
    addLineToRail(l, false);
    const t = tiles.get(norm(l.who)) || tiles.get(l.who);
    if (t && (l.kind === 'agent' || l.kind === 'copilot')) addLine(t, l.text, false);
    if (t && l.kind === 'public') addLine(t, `${l.who} (public): ${l.text}`, true);
    document.dispatchEvent(new CustomEvent('academy:line', { detail: l }));
}
// academy: named chatHistory, not history: a function called history in this file hid window.history from the router,
// whose replaceState then threw on every tab switch once a who-filter was kept (the tabs never changed)
async function chatHistory() {
    try {
        const r = await (await fetch('/api/chat')).json();
        for (const l of r.lines || []) { lastLine = Math.max(lastLine, l.id); addLineToRail(l, true); }
        if (!(r.lines || []).length) railList.innerHTML = '<li class="none">Nothing said yet.</li>';
    } catch { /* the stream will fill it */ }
}
function connect() {
    const es = new EventSource('/api/live/stream');
    es.addEventListener('bots', e => { try { refresh(JSON.parse(e.data)); } catch { /* torn */ } });
    es.addEventListener('line', e => { try { onLine(JSON.parse(e.data)); } catch { /* torn */ } });
    es.onopen = async () => {
        if (!lastLine) return;
        try { const r = await (await fetch(`/api/chat?since=${lastLine}`)).json(); for (const l of r.lines || []) onLine(l); } catch { /* next time */ }
    };
}
const looks = new Map();
function feed() {
    // a `tick` event per game tick: everyone near the watched characters (EventSource reconnects on its own)
    const es = new EventSource('/api/live/feed');
    es.addEventListener('tick', e => {
        try {
            const d = JSON.parse(e.data);
            // a tick carries a player's look only when it changed (and all of them every 25 ticks): keep the last one
            for (const p of d.players || []) { if (p.look) looks.set(p.n, p.look); else p.look = looks.get(p.n); }
            groundItems = d.items || [];
            const n = {};
            for (const p of d.players || []) n[p.actor] = (n[p.actor] || 0) + 1;
            who.counts('', n);
            if (R) R.tick(d);
        } catch { /* torn */ }
    });
}
chatHistory().then(connect);
feed();
loadRenderer();

// ---- keys ----
addEventListener('keydown', e => {
    if (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA' || e.metaKey || e.ctrlKey || e.altKey) return;
    if (e.key === 'Escape') { for (const t of tiles.values()) closeBank(t); if (focused) location.hash = '#live'; else dockHide(); return; }
    if (e.key === 'c') { fold(!document.body.classList.contains('folded')); return; }
    if (e.key === 'm' && !document.querySelector('.view[data-view="live"]').hidden) { window.academy.dockMap?.(!document.body.classList.contains('docked')); return; }
    if (!hovered) return;
    if (e.key >= '1' && e.key <= '7') dockShow(hovered, Number(e.key) - 1);
    else if (e.key === 'b' && hovered === focused) toggleBank(hovered);
});

window.academy = { kitPanel, ifacesReady: () => !!IFACES, who, viewHooks, tiles, bots: () => bots, highlight, esc, fmt, store, load, byName, renderer: () => R, items: () => groundItems, itemImg, ago, openBank, closeBank, hitsOver, headOver, chatOver };
// the views (map.js, hiscores.js, ...) register their hooks after this script: route once they all have
addEventListener('DOMContentLoaded', route);
})();
