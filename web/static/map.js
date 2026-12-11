// The live map (/map): a world drawn in 3D from the game's own cache by the orb's renderer (research/orb/renderer,
// built for this page at /map/renderer/), its players on it as the game draws them, five minutes behind. A character
// can be followed (its name in the chip, its Skills, Worn and Inventory panels at the side) or the camera set free.
// It opens free over Lumbridge, following no one until a ?follow= link or a click names someone.
// Roofs are never drawn: following, the planes stop at the character's own; free, at the plane the camera looks at.
// Data: /api/map/worlds (the worlds and who plays them), /api/map/players?world= (the frames of a few seconds that
// ended five minutes ago, played back here a second apart) and /api/map/player?world=&name= (the followed one's panels).
// A poll asks only for what this viewer lacks: the frames after its last, the players around where it looks (and the
// one it follows), and the looks of players new or changed since its last answer; who left, twice a minute.
(() => {
const $ = id => document.getElementById(id);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fmt = n => Number(n).toLocaleString('en-US');
const KINDS = [['people', 'People'], ['ai', 'AI'], ['rl', 'RL'], ['bots', 'Bots']];
const PLAY_BEHIND = 2500; // ms behind the newest frame the playback runs, so the next frame is in hand when it is due
const AROUND = 80; // tiles each way of where the camera looks that a poll asks for: the view and the world map inset
const NAMES_MS = 30000; // how often a poll asks who is in the world, to forget who left
const params = new URLSearchParams(location.search);
const st = {
    world: Number(params.get('world')) || 0, worlds: [], follow: (params.get('follow') || '').toLowerCase().replace(/ /g, '_'),
    frames: new Map(), players: new Map(), fed: 0, offset: 0, delay: 300000, counts: null, view: null, panel: null,
    now: 0, after: 0, namesAt: 0, at: null, polling: false,
    folded: localStorage.getItem('lm.folded') === '1', floor: 0, last: null,
};
let R = null;

// ---- the renderer ----
async function loadRenderer() {
    const wait = $('lmwait');
    const manifest = await (await fetch('/map/renderer/asset-manifest.json', { cache: 'no-store' })).json();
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
    await r.init({ onProgress: text => { wait.textContent = text.startsWith('loading the cache') ? 'Loading the world...' : text; } });
    R = r;
    const canvas = $('lmscene'), box = $('lmview');
    st.view = R.addView(canvas, { follow: st.follow || null, fps: 30, roofs: false, overlay: names, w: box.clientWidth, h: box.clientHeight });
    new ResizeObserver(() => R.setSize(st.view, box.clientWidth, box.clientHeight)).observe(box);
    wait.hidden = true;
    camera();
}

// ---- the camera: following someone, or free (drag to pan, the wheel to zoom, the world map to jump) ----
function follow(name) {
    st.follow = name || '';
    if (R && st.view) {
        if (!name && st.view.follow) {
            // freed where it looked, on the floor it looked at
            const p = R.position(st.view.follow);
            st.floor = p ? p.level : 0;
        }
        R.setFollow(st.view, name || null);
        R.setMaxPlane(st.view, name ? null : st.floor);
    }
    const u = new URL(location.href);
    if (name) u.searchParams.set('follow', name); else u.searchParams.delete('follow');
    u.searchParams.set('world', String(st.world));
    history.replaceState(null, '', u);
    st.panel = null;
    showFollowed();
    panel();
}
function camera() {
    const canvas = $('lmscene');
    let drag = null;
    canvas.addEventListener('pointerdown', e => { drag = { x: e.clientX, y: e.clientY, moved: false }; canvas.setPointerCapture(e.pointerId); });
    canvas.addEventListener('pointermove', e => {
        if (!drag || !R) return;
        const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
        if (!drag.moved && Math.hypot(dx, dy) < 4) return;
        if (!drag.moved && st.follow) follow(''); // a drag frees the camera
        drag.moved = true;
        drag.x = e.clientX; drag.y = e.clientY;
        const v = st.view, k = Math.abs(v.height) / 300;
        R.lookAt(v, v.lookX - dx * k, v.lookZ + dy * k);
    });
    canvas.addEventListener('pointerup', e => {
        if (drag && !drag.moved) pick(e);
        drag = null;
    });
    canvas.addEventListener('wheel', e => {
        if (!st.view) return;
        e.preventDefault();
        st.view.height = Math.max(-40, Math.min(-4, st.view.height * (e.deltaY > 0 ? 1.12 : 1 / 1.12)));
    }, { passive: false });
}
/** A click on a name or a character follows it. */
function pick(e) {
    const r = $('lmscene').getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    let best = null, d = 28;
    for (const [n, at] of st.shown) { const dd = Math.hypot(at[0] - x, at[1] - y); if (dd < d) { d = dd; best = n; } }
    if (best) follow(best);
}

// ---- names over heads, drawn on the renderer's frame ----
st.shown = new Map();
function names(ctx, v, project) {
    st.shown = new Map();
    ctx.save();
    ctx.font = '16px RuneScape, Verdana, sans-serif';
    ctx.textAlign = 'center';
    const taken = [];
    const draw = (n, me) => {
        const p = R.position(n);
        if (!p) return;
        const at = project(p.x + 0.5, p.z + 0.5, -2.1, n);
        if (!at || at[0] < 0 || at[1] < 0 || at[0] > v.w || at[1] > v.h) return;
        st.shown.set(n, [at[0], at[1] + 30]);
        const label = st.players.get(n)?.name || n;
        const w = ctx.measureText(label).width;
        if (!me && taken.some(b => Math.abs(b[0] - at[0]) < (b[2] + w) / 2 && Math.abs(b[1] - at[1]) < 14)) return;
        taken.push([at[0], at[1], w]);
        ctx.fillStyle = '#000';
        ctx.fillText(label, at[0] + 1, at[1] + 1);
        ctx.fillStyle = me ? '#ffff00' : '#ffffff';
        ctx.fillText(label, at[0], at[1]);
    };
    if (st.follow) draw(st.follow, true);
    for (const n of R.entities()) if (n !== st.follow) draw(n, false);
    ctx.restore();
}

// ---- the world's frames, five minutes behind ----
async function poll() {
    if (!st.world || st.polling) return;
    const world = st.world, v = st.view, at = [Math.round(v ? v.lookX : 3222), Math.round(v ? v.lookZ : 3218)];
    const names = Date.now() - st.namesAt > NAMES_MS;
    const q = new URLSearchParams({ world, box: [at[0] - AROUND, at[1] - AROUND, at[0] + AROUND, at[1] + AROUND].map(n => Math.max(0, n)).join(','), since: st.now, after: st.after });
    if (st.follow) q.set('follow', st.follow);
    if (names) q.set('names', '1');
    st.polling = true;
    try {
        const r = await fetch(`/api/map/players?${q}`);
        const d = await r.json();
        if (world !== st.world) return;
        if (!r.ok) { $('lmcount').textContent = d.error || 'This world is not answering'; return; }
        st.offset = d.now - Date.now();
        st.delay = d.delay;
        st.counts = d.counts;
        st.at = at;
        for (const p of d.players || []) st.players.set(p.n, p);
        if (d.names) {
            const here = new Set(d.names);
            for (const n of st.players.keys()) if (!here.has(n)) st.players.delete(n);
            st.namesAt = Date.now();
        }
        let lacking = false;
        for (const f of d.frames || []) {
            st.after = Math.max(st.after, f.t);
            if (f.t <= st.fed) continue;
            const rows = [];
            for (const [n, x, y, z] of f.p) {
                const p = st.players.get(n);
                if (p) rows.push({ ...p, x, y, z }); else lacking = true;
            }
            st.frames.set(f.t, rows);
        }
        st.now = lacking ? 0 : d.now; // a player whose look this viewer lacks: every look again next time
        counts();
        names_list();
        if (!st.after) $('lmcount').textContent = 'The map fills in five minutes after the world starts';
    } catch (e) {
        $('lmcount').textContent = 'This world is not answering';
    } finally {
        st.polling = false;
    }
}
/** A camera that moved well away from where the last poll asked about asks again at once. */
function moved() {
    const v = st.view;
    if (v && st.at && Math.max(Math.abs(v.lookX - st.at[0]), Math.abs(v.lookZ - st.at[1])) > AROUND / 2) poll();
}
/** Each frame is fed to the renderer when its time comes (five minutes and a moment ago); it walks everyone between. */
function play() {
    if (!R) return;
    const now = Date.now() + st.offset - st.delay - PLAY_BEHIND;
    let due = null;
    for (const t of st.frames.keys()) if (t <= now && t > st.fed && (due == null || t > due)) due = t;
    if (due == null) return;
    const rows = st.frames.get(due);
    for (const t of [...st.frames.keys()]) if (t <= due) st.frames.delete(t);
    st.fed = due;
    R.tick({ tick: due, t: due, players: rows.map(p => ({ n: p.n, x: p.x, y: p.y, z: p.z, look: p.look })) });
    inset();
}
function counts() {
    const c = st.counts || {};
    const all = KINDS.reduce((n, [k]) => n + (c[k] || 0), 0);
    $('lmcount').textContent = `${fmt(all)} in the world`;
    $('lmkinds').textContent = KINDS.map(([k, name]) => `${name} ${fmt(c[k] || 0)}`).join(' · ');
}
function names_list() {
    const list = $('lmnames');
    if (list.children.length === st.players.size) return;
    list.innerHTML = [...st.players.values()].map(p => `<option value="${esc(p.name)}">`).join('');
}

// ---- the world switch ----
async function worlds() {
    try {
        const d = await (await fetch('/api/map/worlds')).json();
        st.worlds = d.worlds || [];
    } catch { st.worlds = []; }
    if (!st.world || !st.worlds.some(w => w.id === st.world)) st.world = st.worlds[0]?.id || 0;
    $('lmworlds').innerHTML = st.worlds.map(w => `<button type="button" data-w="${w.id}" class="${w.id === st.world ? 'on' : ''}" ${w.online ? '' : 'disabled'}>${esc(w.name)} <span>${w.online ? fmt(w.players) : 'off'}</span></button>`).join('');
}
$('lmworlds').addEventListener('click', e => {
    const b = e.target.closest('button[data-w]');
    if (!b || Number(b.dataset.w) === st.world) return;
    st.world = Number(b.dataset.w);
    for (const n of R ? R.entities() : []) R.forget(n);
    st.frames.clear(); st.players.clear(); st.fed = 0; st.now = 0; st.after = 0; st.namesAt = 0;
    $('lmnames').innerHTML = '';
    worlds();
    follow('');
    poll();
});

// ---- the followed character's panels: the game's own Skills, Worn equipment and Inventory, as of five minutes ago ----
const PANEL = { origin: [516, 168], frame: [34, 16, 60, 54, 78], tabs: { 1: 320, 3: 149, 4: 387 } };
const TAB_BACKS = [38, 39, 40, 41, 42, 43, 44];
const SKILL_TEXTS = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
const EQUIP_SLOTS = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
let IFACES = null;
function drawPanel(box, d, tab) {
    if (!IFACES || !window.academyIfaces) return;
    if (box.dataset.tab !== String(tab)) {
        box.innerHTML = '<div class="pw"><div class="pf"><div class="frame"></div><div class="pc"><div class="if"></div></div></div></div>';
        academyIfaces.render(box.querySelector('.frame'), IFACES[548], { origin: PANEL.origin, within: PANEL.frame, attrs: c => TAB_BACKS.indexOf(c.child) === tab ? 'data-lit="1"' : '' });
        box.dataset.tab = String(tab);
    }
    const hooks = {};
    if (tab === 1) {
        const sk = d.skills || {}, text = {}, title = {};
        for (const [s, ch] of Object.entries(SKILL_TEXTS)) { const v = sk[s]; text[ch] = String(v?.boosted ?? v?.level ?? 1); text[ch + 1] = String(v?.level ?? 1); title[ch] = title[ch + 1] = `${s}: ${fmt(v?.xp ?? 0)} xp`; }
        hooks.text = c => text[c.child];
        hooks.attrs = c => title[c.child] ? `title="${esc(title[c.child])}"` : '';
        hooks.hide = c => c.child <= 3; // the backing box behind the grid, which the client hides
        hooks.fit = c => c.child === 149; // the eight rows in the tab's height, no scroll
    }
    if (tab === 3) hooks.items = () => d.inventory || [];
    if (tab === 4) hooks.items = () => Object.entries(d.worn || {}).filter(([s, it]) => it && EQUIP_SLOTS[s] != null).map(([s, it]) => ({ ...it, slot: EQUIP_SLOTS[s] }));
    academyIfaces.render(box.querySelector('.if'), IFACES[PANEL.tabs[tab]], hooks);
}
// an item whose sprite is missing shows its name instead (the layout's onerror handler; the page's policy allows it by hash)
window.academyImgFail = img => img.replaceWith(Object.assign(document.createElement('span'), { className: 'nm', textContent: img.dataset.nm || '?' }));
async function panel() {
    const name = st.follow;
    if (!name || !st.world || st.folded) return;
    try {
        const r = await fetch(`/api/map/player?world=${st.world}&name=${encodeURIComponent(name)}`);
        const d = await r.json();
        if (name !== st.follow) return;
        st.panel = r.ok ? d : null;
    } catch { st.panel = null; }
    showFollowed();
}
function showFollowed() {
    const name = st.follow, p = st.players.get(name), d = st.panel;
    $('lmchip').hidden = !name;
    $('lmwho').textContent = p?.name || name;
    $('lmside').hidden = !name || st.folded;
    $('lmunfold').hidden = !name || !st.folded;
    if (!name || st.folded) return;
    $('lmname').textContent = p?.name || name;
    const w = st.worlds.find(x => x.id === st.world);
    const stats = $('lmstats');
    stats.textContent = d ? `Combat ${d.combat} · Total ${fmt(d.total)}` : p ? `Combat ${p.combat}` : '';
    if (w?.hiscores) stats.href = `/player?world=${st.world}&name=${encodeURIComponent(name)}`; else stats.removeAttribute('href');
    const open = !!d && !d.private;
    $('lmworn').hidden = $('lmpack').hidden = !open;
    $('lmprivate').hidden = !d?.private;
    if (!d) { $('lmskills').innerHTML = '<p class="dim lm-note">Their panels show once they have been on the map five minutes.</p>'; $('lmskills').dataset.tab = ''; return; }
    drawPanel($('lmskills'), d, 1);
    if (open) { drawPanel($('lmworn'), d, 4); drawPanel($('lmpack'), d, 3); }
}
$('lmfree').addEventListener('click', () => follow(''));
$('lmfold').addEventListener('click', () => { st.folded = true; localStorage.setItem('lm.folded', '1'); showFollowed(); });
$('lmunfold').addEventListener('click', () => { st.folded = false; localStorage.setItem('lm.folded', '0'); showFollowed(); panel(); });
$('lmfollow').addEventListener('change', e => {
    const want = e.target.value.trim().toLowerCase().replace(/ /g, '_');
    if (!want) return;
    const hit = st.players.has(want) ? want : [...st.players.keys()].find(n => n.startsWith(want));
    if (hit) { follow(hit); e.target.value = ''; } else e.target.setCustomValidity('Not on the map now'), e.target.reportValidity(), e.target.setCustomValidity('');
});

// ---- the world map inset: the exported squares around the camera, every player a dot, the followed one orange ----
const PX = 2; // pixels a tile (the squares' own size: 128 for 64 tiles)
const map = { index: null, v: 0, imgs: new Map() };
fetch('/sprite/map/index.json').then(r => r.ok ? r.json() : null).then(d => { map.v = d?.v || 0; map.index = new Set((d?.squares || []).map(([x, y]) => x * 1000 + y)); }).catch(() => {});
function inset() {
    const box = $('lminset'), v = st.view;
    if (!v || !map.index) return;
    const w = box.clientWidth, h = box.clientHeight, cx = v.lookX, cz = v.lookZ;
    const x0 = cx - w / PX / 2, z1 = cz + h / PX / 2;
    const want = new Set();
    for (let mx = Math.floor(x0 / 64); mx <= Math.floor((cx + w / PX / 2) / 64); mx++) for (let my = Math.floor((cz - h / PX / 2) / 64); my <= Math.floor(z1 / 64); my++) {
        const k = mx * 1000 + my;
        if (!map.index.has(k)) continue;
        want.add(k);
        let img = map.imgs.get(k);
        if (!img) { img = new Image(); img.alt = ''; img.className = 'sq'; img.src = `/sprite/map/${mx}_${my}.webp?v=${map.v}`; map.imgs.set(k, img); }
        img.style.left = `${(mx * 64 - x0) * PX}px`;
        img.style.top = `${(z1 - (my * 64 + 64)) * PX}px`;
        if (img.parentNode !== box) box.appendChild(img);
    }
    for (const [k, img] of map.imgs) if (!want.has(k)) img.remove();
    let dots = box.querySelector('canvas');
    if (!dots) { dots = document.createElement('canvas'); box.appendChild(dots); }
    dots.width = w; dots.height = h;
    const ctx = dots.getContext('2d');
    for (const n of R.entities()) {
        const p = R.position(n);
        if (!p || (st.floor !== p.level && n !== st.follow && !st.follow)) continue;
        const x = (p.x + 0.5 - x0) * PX, y = (z1 - p.z - 0.5) * PX;
        if (x < 0 || y < 0 || x > w || y > h) continue;
        ctx.fillStyle = n === st.follow ? '#ff981f' : '#ffffff';
        ctx.fillRect(Math.round(x) - (n === st.follow ? 2 : 1), Math.round(y) - (n === st.follow ? 2 : 1), n === st.follow ? 5 : 3, n === st.follow ? 5 : 3);
    }
    dots.parentNode.appendChild(dots); // over the squares
}
$('lminset').addEventListener('click', e => {
    if (!R || !st.view) return;
    const r = e.currentTarget.getBoundingClientRect(), v = st.view;
    const x = v.lookX + (e.clientX - r.left - r.width / 2) / PX, z = v.lookZ - (e.clientY - r.top - r.height / 2) / PX;
    if (st.follow) follow('');
    R.lookAt(v, x, z);
    inset();
});

// ---- start ----
window.academyIfaces?.load().then(d => { IFACES = d; showFollowed(); });
(async () => {
    await worlds();
    poll();
    setInterval(poll, 4000);
    setInterval(play, 200);
    setInterval(panel, 5000);
    setInterval(worlds, 30000);
    setInterval(inset, 1000);
    setInterval(moved, 1000);
    try { await loadRenderer(); } catch (e) { $('lmwait').textContent = 'The map could not load here: ' + (e?.message || e); console.error(e); }
    if (st.follow) follow(st.follow);
})();
})();
