// academy: the Arena's two views and a run's page (arena.js routes to them), all drawn from one summary, /api/arena/board
// (rl/rs_rl/board.py writes rl-runs/board.json on the host, platform/live/Arena.kt serves it):
//   Standings (#arena)       who is best. A card for each track (a file under rl/league) on the track's own scale: its
//                            champion, the pool it is rated in, the best networks. The live world's ratings by kind of
//                            fight (/api/fights/ratings): tick two of the fight run's checkpoints and press Fight (the
//                            Fights page's form, filled in), a row's fights open that list. The fights on now sit on top.
//   Training (#arena/runs)   how the runs are going. A tile for each track (best network / champion), one chart of the
//                            picked track's scored checkpoints over samples (the specialists' lineage in grey, the
//                            champion as a rule, a line cut where the eval changed), a table of the arms: change,
//                            samples, a score a track with ▲ ▼ ? against its baseline at equal samples.
//   A run (#arena/<run>)     a run of the unified trainer: its stages with their passes, the current stage's parts
//                            against what each needs, one chart cut at each change of stage, its starts.
// A track is data: a new file under rl/league adds a card, a tile, a chart and a column with no change here.
(() => {
const L = window.academy;
const NS = 'http://www.w3.org/2000/svg';
const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
const sv = (tag, at = {}, text) => { const e = document.createElementNS(NS, tag); for (const k in at) e.setAttribute(k, at[k]); if (text != null) e.textContent = text; return e; };
const link = (href, cls, text) => { const a = el('a', cls, text); a.href = href; return a; };
const img = src => { const i = el('img'); i.src = `/sprite/${src}.png`; i.alt = ''; return i; };
const fmtM = v => v >= 1e6 ? `${v >= 1e8 ? Math.round(v / 1e6) : +(v / 1e6).toFixed(1)}M` : v >= 1e3 ? `${Math.round(v / 1e3)}k` : `${Math.round(v)}`;
const pct = v => v == null ? '—' : `${Math.round(100 * v)}%`;
// a number as its track says: {digits, percent}
const num = (h, v) => v == null ? '—' : h.percent ? `${(100 * v).toFixed(h.digits || 0)}%` : v.toFixed(h.digits ?? 2);
const cap = s => s.charAt(0).toUpperCase() + s.slice(1);
const when = t => new Date(t * 1000).toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });
const SLOT = i => i ? `var(--s${i})` : 'var(--text-3)';
const GROUPS = ['duel', 'boss', 'surv'];
// a stage's parts by the game's own names and drops (the trainer names them by id)
const PART = { graardor: ['General Graardor', 'item/11704'], zilyana: ['Commander Zilyana', 'item/11706'], kreearra: ["Kree'arra", 'item/11702'], kril: ["K'ril Tsutsaroth", 'item/11708'], kq: ['Kalphite Queen', 'item/7981'] };
const KINDS = [['all', 'All'], ['rl', 'RL'], ['person', 'People'], ['resident', 'Residents'], ['copilot', 'Co-pilots'], ['bot', 'Bots']];
const KIND_LABEL = { rl: 'RL', person: 'person', resident: 'resident', copilot: 'co-pilot', bot: 'bots' };
const GAME = { castle_wars: 'Castle Wars', clan_wars: 'Clan Wars', clan_wars_ffa: 'Clan Wars free-for-all', fist_of_guthix: 'Fist of Guthix', bounty_hunter: 'Bounty Hunter', stealing_creation: 'Stealing Creation', soul_wars: 'Soul Wars' };
const MIN_GAMES = 5, TOP = 8;
const st = { b: null, got: 0, timer: 0, redraw: null, log: L.load('academy.runs.log', '1') === '1', track: L.load('academy.runs.track', ''), slots: null, all: false, part: null, group: null,
    ev: null, evTask: L.load('academy.arena.evtask', ''), evKind: 'all', evShow: 0, picks: [], lad: null, live: [],
    exp: L.load('academy.runs.exp', ''), view: L.load('academy.runs.view', 'exp'), xk: 'samples', skill: null };

async function board() {
    if (st.b && Date.now() - st.got < 30000) return st.b;
    try { const r = await fetch('/api/arena/board', { cache: 'no-store' }); if (r.ok) { st.b = await r.json(); st.got = Date.now(); } } catch { /* the last one stays */ }
    return st.b;
}
function stop() { clearInterval(st.timer); st.timer = 0; st.redraw = null; }
function mount(root) { stop(); const box = el('div', 'rb'); root.replaceChildren(box); return box; }
let rz = 0, lastW = innerWidth;
addEventListener('resize', () => { if (innerWidth === lastW) return; lastW = innerWidth; clearTimeout(rz); rz = setTimeout(() => st.redraw?.(), 120); });

// ---- one chart: lines with marks where scored, a labelled rule, end labels in a column, a crosshair that reads values ----
function ticksLog(min, max, room) { const out = []; for (let d = Math.floor(Math.log10(min)); d <= Math.ceil(Math.log10(max)); d++) for (const m of room > 60 ? [1, 2, 5] : [1, 3]) { const v = m * 10 ** d; if (v >= min * 0.999 && v <= max * 1.001) out.push(v); } return out; }
function stepOf(min, max, n = 5) { const raw = (max - min) / n, p = 10 ** Math.floor(Math.log10(raw)); return [1, 2, 2.5, 5, 10].find(s => s * p >= raw * 0.999) * p; }
function ticksLin(min, max, n = 5) { const step = stepOf(min, max, n), out = []; for (let v = Math.ceil(min / step - 1e-9) * step; v <= max + step * 1e-6; v += step) out.push(+v.toFixed(10)); return out; }
/** A y axis for values of [h] ({digits, percent}): from zero unless they sit far from it, to a round number over them. */
function yAxis(h, vals, unit) {
    let lo = Math.min(...vals), hi = Math.max(...vals);
    if (!vals.length) { lo = 0; hi = 1; }
    if (lo >= 0 && lo < 0.3 * hi || hi - lo < 1e-9 && lo >= 0) lo = 0;
    if (hi - lo < 1e-9) hi = lo + (h.percent ? 0.1 : 1);
    const step = stepOf(lo, hi), min = Math.floor(lo / step + 1e-9) * step, max = Math.ceil(hi / step - 1e-9) * step;
    return { min, max, ticks: ticksLin(min, max), unit, fmt: v => num(h, v), tick: v => h.percent ? `${+(100 * v).toFixed(1)}%` : `${+v.toFixed(2)}` };
}
function chart(host, c) {
    host.textContent = ''; host.className = 'rb-ch';
    const W = Math.max(280, host.clientWidth), H = c.h, wide = W >= 560, P = { l: 46, r: wide ? 150 : 14, t: 26, b: 40 };
    const x = c.x, y = c.y, lx = v => x.log ? Math.log10(v) : v;
    const X = v => P.l + (lx(Math.max(v, x.log ? x.min / 10 : -1e30)) - lx(x.min)) / (lx(x.max) - lx(x.min)) * (W - P.l - P.r), Y = v => H - P.b - (v - y.min) / (y.max - y.min) * (H - P.t - P.b);
    const s = sv('svg', { viewBox: `0 0 ${W} ${H}`, height: H, role: 'img', 'aria-label': c.aria || '' }), id = `rbk${chart.n = (chart.n || 0) + 1}`;
    const defs = sv('defs'), cp = sv('clipPath', { id }); cp.append(sv('rect', { x: P.l - 7, y: P.t - 8, width: W - P.l - P.r + 14, height: H - P.t - P.b + 16 })); defs.append(cp); s.append(defs);
    for (const v of y.ticks) { s.append(sv('line', { class: 'grid', x1: P.l, x2: W - P.r, y1: Y(v), y2: Y(v) })); s.append(sv('text', { x: P.l - 8, y: Y(v) + 4, 'text-anchor': 'end' }, y.tick(v))); }
    s.append(sv('text', { x: P.l, y: 12 }, y.unit));
    s.append(sv('line', { class: 'axis', x1: P.l, x2: W - P.r, y1: H - P.b, y2: H - P.b }));
    for (const v of x.log ? ticksLog(x.min, x.max, (W - P.l - P.r) / (3 * Math.log10(x.max / x.min))) : ticksLin(x.min, x.max, wide ? 8 : 4)) { s.append(sv('line', { class: 'axis', x1: X(v), x2: X(v), y1: H - P.b, y2: H - P.b + 5 })); s.append(sv('text', { x: X(v), y: H - P.b + 19, 'text-anchor': 'middle' }, v ? fmtM(v) : '0')); }
    s.append(sv('text', { x: W - P.r, y: H - 4, 'text-anchor': 'end' }, x.title));
    const g = sv('g', { 'clip-path': `url(#${id})` }); s.append(g);
    if (c.rule && c.rule.y >= y.min && c.rule.y <= y.max) { g.append(sv('line', { x1: P.l, x2: W - P.r, y1: Y(c.rule.y), y2: Y(c.rule.y), stroke: 'var(--text-2)', 'stroke-width': 1.5 })); s.append(sv('text', { class: 'lab q', x: P.l + 6, y: Y(c.rule.y) - 6 < P.t + 4 ? Y(c.rule.y) + 15 : Y(c.rule.y) - 6 }, c.rule.text)); }
    // a change of stage: the line stops and starts again, a numbered pin where it does
    for (const m of c.pins || []) { if (m.x < x.min || m.x > x.max) continue; s.append(sv('line', { x1: X(m.x), x2: X(m.x), y1: P.t + 4, y2: H - P.b, stroke: 'var(--line-strong)', 'stroke-width': 1 })); s.append(sv('circle', { cx: X(m.x), cy: P.t - 4, r: 8.5, fill: 'var(--surface)', stroke: 'var(--ok)', 'stroke-width': 1 })); s.append(sv('text', { x: X(m.x), y: P.t, 'text-anchor': 'middle', style: 'fill:var(--ok);font-size:10.5px;font-weight:600' }, m.n)); }
    const ends = [];
    for (const d of c.series) {
        const col = d.color, w = d.muted ? 1.5 : 2.5;
        for (const seg of d.segs) {
            if (seg.length > 1) g.append(sv('polyline', { points: seg.map(p => `${X(p.x).toFixed(1)},${Y(p.y).toFixed(1)}`).join(' '), fill: 'none', stroke: col, 'stroke-width': w, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }));
            if (d.dots) for (const p of seg) { // a hollow mark: the specialists', or a score another eval made
                if (p.lo != null && Y(p.lo) - Y(p.hi) > 3) g.append(sv('line', { x1: X(p.x), x2: X(p.x), y1: Y(p.lo), y2: Y(p.hi), stroke: col, 'stroke-width': 1.5, 'stroke-linecap': 'round' }));
                const open = d.muted || p.open; g.append(sv('circle', { cx: X(p.x), cy: Y(p.y), r: 4.5, fill: open ? 'var(--surface)' : col, stroke: open ? col : 'var(--surface)', 'stroke-width': open ? 1.5 : 2 }));
            }
        }
        d.all = d.segs.flat();
        const seen = d.all.filter(p => X(p.x) <= W - P.r + 1 && X(p.x) >= P.l - 1);
        if (wide && d.label && seen.length) { const last = seen[seen.length - 1]; ends.push({ y: Y(last.y), x: X(last.x), text: d.label, col }); }
    }
    ends.sort((a, b) => a.y - b.y);
    // a line that stops well short of the edge is named where it stops; the rest take a slot in the column at the right
    const far = ends.filter(e => W - P.r - e.x > 240), col = ends.filter(e => !far.includes(e));
    far.forEach((e, i) => { e.ly = e.y - 9; if (far.slice(0, i).some(o => Math.abs(o.x - e.x) < 130 && Math.abs(o.ly - e.ly) < 15)) e.ly = e.y + 19; s.append(sv('text', { class: 'lab', x: e.x + 9, y: e.ly }, e.text)); });
    for (const e of col) e.ly = Math.max(P.t + 6, e.y);
    for (let i = 1; i < col.length; i++) if (col[i].ly - col[i - 1].ly < 16) col[i].ly = col[i - 1].ly + 16;
    for (let i = col.length - 1; i >= 0; i--) { if (col[i].ly > H - P.b - 4) col[i].ly = H - P.b - 4; if (i && col[i].ly - col[i - 1].ly < 16) col[i - 1].ly = col[i].ly - 16; }
    for (const e of col) { const lx0 = W - P.r + 16; s.append(sv('line', { x1: e.x + 7, y1: e.y, x2: lx0 - 4, y2: e.ly, stroke: e.col, 'stroke-width': 1, opacity: 0.55 })); s.append(sv('line', { x1: lx0, x2: lx0 + 12, y1: e.ly, y2: e.ly, stroke: e.col, 'stroke-width': 3, 'stroke-linecap': 'round' })); s.append(sv('text', { class: 'lab', x: lx0 + 18, y: e.ly + 4 }, e.text)); }
    const cur = sv('line', { class: 'cur', y1: P.t, y2: H - P.b, visibility: 'hidden' }); s.append(cur); host.append(s);
    const tip = el('div', 'rb-tip'); tip.hidden = true; host.append(tip);
    const leave = () => { tip.hidden = true; cur.setAttribute('visibility', 'hidden'); };
    s.addEventListener('pointerleave', leave);
    s.addEventListener('pointermove', ev => {
        const r = s.getBoundingClientRect(), px = (ev.clientX - r.left) * (W / r.width); if (px < P.l - 6 || px > W - P.r + 6) return leave();
        const rows = []; let snap = null;
        for (const d of c.series) { if (!d.all.length) continue; const p = d.all.reduce((a, b) => Math.abs(X(b.x) - px) < Math.abs(X(a.x) - px) ? b : a), dist = Math.abs(X(p.x) - px); if (dist > (d.dots ? 30 : 12)) continue; if (!snap || dist < snap.dist) snap = { dist, x: p.x }; rows.push({ d, p }); }
        if (!rows.length) return leave();
        const at = X(snap.x); cur.setAttribute('x1', at); cur.setAttribute('x2', at); cur.setAttribute('visibility', 'visible');
        tip.textContent = ''; tip.append(el('div', 'h', `${fmtM(snap.x)} ${x.title}`));
        for (const { d, p } of rows) { const row = el('div', 'r'), k = el('span', 'rb-key'); k.style.setProperty('--c', d.color); row.append(k, el('b', '', y.fmt(p.y) + (p.lo != null ? `  [${y.fmt(p.lo)}, ${y.fmt(p.hi)}]` : '')), el('span', '', `${d.name}${p.tip ? ' · ' + p.tip : ''}`)); tip.append(row); }
        tip.hidden = false; const tw = tip.offsetWidth, cx = at * (r.width / W); tip.style.left = `${Math.max(0, Math.min(r.width - tw, cx + 14 + tw > r.width ? cx - tw - 14 : cx + 14))}px`; tip.style.top = `${P.t}px`;
    });
}
/** Points in x order as line pieces: a new piece where the eval that made the score changes. */
function cut(pts) { const segs = []; for (const p of pts.sort((a, b) => a.x - b.x)) { const last = segs[segs.length - 1]; if (last && last[last.length - 1].ev === p.ev) last.push(p); else segs.push([p]); } return segs; }

// ---- standings ----
const KCOL = { champion: 'var(--gold)', network: 'var(--accent)', rl: 'var(--accent)', resident: 'var(--pm)', person: 'var(--text)', copilot: '#b9a4ff' };
function taskName(t) {
    if (t === 'duel') return 'Duel · any rules';
    const k = /^duel(?:\[.*\])?\/kit:(\w+)$/.exec(t); // a kit's own duels (Ratings.kt: one task per kit)
    if (k) return `Duel · ${({ nh: 'NH' })[k[1]] || k[1][0].toUpperCase() + k[1].slice(1)} kit`;
    const d = /^duel\[(.*)\]$/.exec(t);
    if (d) return 'Duel · ' + d[1].split(',').map(r => r.replace(/^no range$/, 'no ranged')).join(', ');
    if (t === 'wild') return 'Wilderness';
    if (t.startsWith('game:')) return GAME[t.slice(5)] || t.slice(5).replace(/_/g, ' ');
    return t;
}
/** One row of a scale: [pick] name, kind, the value's dot on its 95% range, the value, [the track's guardrail, small],
 *  [its fights]. */
function srow(r, x, fmt, more, guard) {
    const row = el('div', `rb-srow${more ? '' : guard ? ' t wg' : ' t'}`);
    if (more) row.append(more.pick || el('span'));
    const nm = r.href ? link(r.href, 'nm', r.name) : el('span', 'nm', r.name); nm.title = r.name;
    const ci = el('span', 'ci'), span = el('i'), dot = el('b'); ci.style.setProperty('--k', KCOL[r.kind] || 'var(--text-2)'); span.style.left = x(r.lo); span.style.width = `calc(${x(r.hi)} - ${x(r.lo)})`; dot.style.left = x(r.v); ci.append(span, dot); ci.title = `${fmt(r.lo)} to ${fmt(r.hi)} (95%)`;
    const kd = el('span', `kd ${r.kind}`, r.tag || r.kind); if (r.tagTitle) kd.title = r.tagTitle;
    row.append(nm, kd, ci, el('span', 'val', fmt(r.v)));
    if (guard) { const g = el('small', 'gd', r.g == null ? '' : num(guard, r.g)); g.title = guard.name; row.append(g); }
    if (more) row.append(more.fx || el('span', 'fx'));
    return row;
}
const scale = rows => { const lo = Math.min(...rows.map(r => r.lo)), hi = Math.max(...rows.map(r => r.hi)), pad = (hi - lo) * 0.04 || 0.01; return v => `${100 * (v - lo + pad) / (hi - lo + 2 * pad)}%`; };
async function standings(root, ctx) {
    const box = mount(root), now = el('div', 'rb-now'), cards = el('div', 'rb-cards'); box.append(now, cards);
    const fightRun = ctx.runs.find(r => r.ladder)?.name;
    const read = async () => {
        const get = async u => { try { const r = await fetch(u, { cache: 'no-store' }); return r.ok ? await r.json() : null; } catch { return null; } };
        const [, ev, fights, lad] = await Promise.all([board(), get(`/api/fights/ratings${st.evTask ? `?task=${encodeURIComponent(st.evTask)}` : ''}`), get('/api/fights?lite=1'),
            st.lad || !fightRun ? st.lad : get(`/api/arena/file/${encodeURIComponent(fightRun)}/ladder.json`)]);
        st.ev = ev; st.live = fights?.live || []; if (lad && !st.lad) st.lad = new Set((lad.entrants || []).map(e => e.name));
    };
    const draw = () => {
        // the fights on now worth watching: someone who is not a scripted bot, or the RL duellists
        now.textContent = '';
        const worth = st.live.filter(f => Object.values(f.actors || {}).some(k => k && k !== 'bot') || Object.keys(f.plays || {}).length);
        for (const f of worth.slice(0, 3)) { const a = link(`#fights/${encodeURIComponent(f.id)}`, 'on'); a.append(el('i', 'live-dot'), document.createTextNode(`${f.plays?.[f.a] || f.a} vs ${f.plays?.[f.b] || f.b}`)); now.append(a); }
        if (worth.length > 3) now.append(el('span', 'mut', `+${worth.length - 3}`));
        if (!worth.length) now.append(el('span', 'mut', 'No fight on now'));
        now.append(el('span', 'sp'), link('#fights', 'all', 'Recorded fights ›'));
        cards.textContent = '';
        const b = st.b;
        if (!b) cards.append(el('div', 'rb-none', 'No summary yet.'));
        for (const c of b?.standings || []) {
            const t = b.tracks.find(k => k.id === c.track), box = el('div', 'rb-card'), h = el('h3');
            if (t.icon) h.append(img(t.icon));
            h.append(document.createTextNode(t.name), el('small', '', t.headline.unit)); h.title = t.headline.name; box.append(h);
            const rows = c.rows.map(r => ({ name: r.name, kind: r.kind, v: r.v[0], lo: r.v[1], hi: r.v[2], g: r.g, lost: r.lost, href: r.run && `#arena/${encodeURIComponent(r.run)}` })), x = rows.length && scale(rows);
            for (const r of rows) {
                box.append(srow(r, x, v => num(t.headline, v), null, t.guardrail));
                // the best network lost a comparison to arms the league has not scored: its row says so
                if (r.lost) { const n = el('div', 'rb-snote'), a = link('#arena/runs', '', r.lost.name); a.onclick = () => { st.exp = r.lost.comparison; L.store('academy.runs.exp', st.exp); st.view = 'exp'; };
                    n.append(el('span', 'g down', '▼'), el('span', '', r.lost.by.join(', ')), document.createTextNode('beat it in'), a, document.createTextNode('and have no league score')); box.append(n); }
            }
            if (!rows.length) box.append(el('div', 'rb-none', 'No score yet.'));
            cards.append(box);
        }
        cards.append(liveCard());
    };
    // the live world's ratings: everyone who fought there on one scale per kind of fight
    const liveCard = () => {
        const v = st.ev, box = el('div', 'rb-card'), h = el('h3');
        h.append(img('item/4151'), document.createTextNode('Live world'));
        const tasks = (v?.tasks || []).filter(t => t.fights > t.unrated);
        if (tasks.length) { const sl = el('select'); sl.setAttribute('aria-label', 'Kind of fight'); for (const t of tasks) { const o = el('option', '', `${taskName(t.task)} (${t.fights.toLocaleString('en-US')})`); o.value = t.task; o.selected = t.task === v.task; sl.append(o); }
            sl.onchange = async () => { st.evTask = sl.value; L.store('academy.arena.evtask', st.evTask); st.picks = []; st.evShow = 0; await read(); draw(); }; h.append(sl); }
        h.append(el('span', 'sp'));
        const go = el('button', 'rb-go', 'Fight'); go.type = 'button'; go.disabled = !fightRun; go.title = st.picks.length === 2 ? `${st.picks[0]} against ${st.picks[1]}` : 'Tick two rows to pick the fighters';
        go.onclick = () => { location.hash = '#fights/new' + (st.picks.length === 2 ? '/' + st.picks.map(encodeURIComponent).join('/') : ''); };
        h.append(go); box.append(h);
        const chips = el('div', 'rb-chips'); for (const [k, l] of KINDS) { const c = el('button', st.evKind === k ? 'on' : '', l); c.type = 'button'; c.onclick = () => { st.evKind = k; st.evShow = 0; draw(); }; chips.append(c); } box.append(chips);
        const all = (v?.entrants || []).filter(r => st.evKind === 'all' || r.kind === st.evKind), rated = all.filter(r => r.games >= MIN_GAMES);
        const shown = st.evShow === 2 ? all : st.evShow === 1 ? rated : rated.slice(0, TOP);
        const rows = shown.map(r => ({ name: r.entrant.slice(r.entrant.indexOf(':') + 1), kind: r.kind, tag: r.entrant === v.anchor ? 'anchor' : KIND_LABEL[r.kind] || r.kind, tagTitle: r.entrant === v.anchor ? 'Held at 1000' : '', v: r.elo, lo: r.lo, hi: r.hi, e: r })), x = rows.length && scale(rows);
        for (const r of rows) {
            // a fighter the fight run can field: its checkpoint (or the scripted baseline) by the name its ladder knows
            const name = r.e.kind === 'rl' && fightRun && r.name.startsWith(fightRun + '/') ? r.name.slice(fightRun.length + 1) : r.name, pick = el('span');
            if (r.e.kind === 'rl' && st.lad?.has(name)) { const cb = el('input'); cb.type = 'checkbox'; cb.checked = st.picks.includes(name); cb.setAttribute('aria-label', `Pick ${r.name}`); cb.onchange = () => { st.picks = st.picks.filter(n => n !== name); if (cb.checked) st.picks.push(name); while (st.picks.length > 2) st.picks.shift(); draw(); }; pick.append(cb); }
            const fx = link(`#fights/@${encodeURIComponent(r.e.entrant)}`, 'fx', `${r.e.games.toLocaleString('en-US')} fights`); fx.title = `${r.e.wins} won, ${r.e.games - r.e.wins} lost or drawn`;
            box.append(srow(r, x, v => `${Math.round(v)}`, { pick, fx }));
        }
        if (!rows.length) box.append(el('div', 'rb-none', v?.task ? 'Nobody of that kind has fought here.' : 'No fights rated yet.'));
        const fold = (n, text, to) => { if (n <= 0) return; const f = el('button', 'rb-fold', text); f.type = 'button'; f.onclick = () => { st.evShow = to; draw(); }; box.append(f); };
        if (st.evShow === 0) fold(rated.length - shown.length, `${rated.length - shown.length} more · show`, 1);
        if (st.evShow < 2 && shown.length === rated.length) fold(all.length - rated.length, `${all.length - rated.length} with fewer than ${MIN_GAMES} rated fights · show`, 2);
        return box;
    };
    await read(); draw();
    st.redraw = draw;
    st.timer = setInterval(async () => { await read(); if (!document.activeElement?.closest('.rb-card select')) draw(); }, 20000);
}

// ---- training ----
function spark(vals, color) {
    const lo = Math.min(...vals), hi = Math.max(...vals), s = sv('svg', { width: 64, height: 30, viewBox: '0 0 64 30', 'aria-hidden': 'true' });
    if (vals.length > 1) s.append(sv('polyline', { fill: 'none', stroke: color, 'stroke-width': 2, 'stroke-linejoin': 'round', 'stroke-linecap': 'round', points: vals.map((v, i) => `${(3 + 58 * i / (vals.length - 1)).toFixed(1)},${(26 - 22 * (v - lo) / Math.max(1e-9, hi - lo)).toFixed(1)}`).join(' ') }));
    return s;
}
/** An arm's scored checkpoints on a track as chart points: a seed's own with their intervals, or, of several seeds, the
 *  mean at each update with the seeds' range. */
function armPoints(a, t) {
    const seeds = a.points[t.id] || [], hk = t.headline.key;
    const note = q => `${q.eval !== t.eval.id ? ' · another eval' : ''}${q.inferred ? ' · eval inferred' : ''}`;
    if (seeds.length < 2) return (seeds[0]?.points || []).map(q => ({ x: q.x, y: q.v[hk][0], lo: q.v[hk][1], hi: q.v[hk][2], ev: q.eval, open: q.eval !== t.eval.id, tip: `u${q.u}${note(q)}` }));
    const by = new Map(); for (const s of seeds) for (const q of s.points) { if (!by.has(q.u)) by.set(q.u, []); by.get(q.u).push(q); }
    return [...by.values()].map(g => { const ys = g.map(q => q.v[hk][0]), one = g.length === 1, q = g[0];
        return { x: g.reduce((n, p) => n + p.x, 0) / g.length, y: ys.reduce((n, v) => n + v, 0) / ys.length, lo: one ? q.v[hk][1] : Math.min(...ys), hi: one ? q.v[hk][2] : Math.max(...ys), ev: q.eval, open: q.eval !== t.eval.id,
            tip: `u${q.u} · ${g.length} of ${seeds.length} seeds${one ? '' : ', their range'}${note(q)}` }; });
}
/** Training: one comparison's arms (the default), or every run as before ("all runs"). */
async function training(root, ctx) {
    const b = await board();
    if (st.view === 'exp' && b?.comparisons?.length) return experiment(root, ctx, b);
    return allRuns(root, ctx);
}
const toView = (v, root, ctx) => { st.view = v; L.store('academy.runs.view', v); training(root, ctx); };

// ---- one chart of an experiment or a skill: points with their ranges (filled at equal clock, a ring at equal samples),
//      a labelled rule, a dashed line where the baseline stopped, the saved marks nobody scored as ticks on the floor,
//      each line's last value and name at its end, a crosshair that reads values ----
function xchart(host, c) {
    host.textContent = ''; host.className = 'rb-ch';
    const W = Math.max(280, host.clientWidth), H = c.h, wide = W >= 560, P = { l: 46, r: wide ? 140 : 16, t: wide ? 30 : 26, b: 40 }, x = c.x, y = c.y;
    const X = v => P.l + (v - x.min) / (x.max - x.min) * (W - P.l - P.r), Y = v => H - P.b - (v - y.min) / (y.max - y.min) * (H - P.t - P.b);
    const s = sv('svg', { viewBox: `0 0 ${W} ${H}`, height: H, role: 'img', 'aria-label': c.aria || '' });
    for (const v of y.ticks) { s.append(sv('line', { class: 'grid', x1: P.l, x2: W - P.r, y1: Y(v), y2: Y(v) })); s.append(sv('text', { x: P.l - 8, y: Y(v) + 4, 'text-anchor': 'end' }, y.fmt(v))); }
    s.append(sv('text', { x: P.l, y: 12 }, y.unit));
    s.append(sv('line', { class: 'axis', x1: P.l, x2: W - P.r, y1: H - P.b, y2: H - P.b }));
    for (const v of x.ticks.filter((_, i) => wide || i % 2 === 0)) { s.append(sv('line', { class: 'axis', x1: X(v), x2: X(v), y1: H - P.b, y2: H - P.b + 5 })); s.append(sv('text', { x: X(v), y: H - P.b + 19, 'text-anchor': 'middle' }, x.fmt(v))); }
    s.append(sv('text', { x: W - P.r, y: H - 4, 'text-anchor': 'end' }, x.title));
    if (c.vrule && c.vrule.x <= x.max) { const vx = X(c.vrule.x); s.append(sv('line', { x1: vx, x2: vx, y1: P.t, y2: H - P.b, stroke: 'var(--line-strong)', 'stroke-width': 1, 'stroke-dasharray': '3 3' })); s.append(sv('text', { class: 'lab q', x: vx + 6, y: P.t + 10 }, c.vrule.text)); }
    if (c.rule && c.rule.y >= y.min && c.rule.y <= y.max) { s.append(sv('line', { x1: P.l, x2: W - P.r, y1: Y(c.rule.y), y2: Y(c.rule.y), stroke: 'var(--text-2)', 'stroke-width': 1.5 })); s.append(sv('text', { class: 'lab q', x: P.l + 6, y: Y(c.rule.y) + (c.rule.below ? 15 : -6) }, c.rule.text)); }
    if (c.note) s.append(sv('text', { class: 'lab q', x: (P.l + W - P.r) / 2, y: (P.t + H - P.b) / 2 + 4, 'text-anchor': 'middle' }, c.note));
    const ends = [];
    c.series.forEach((d, i) => {
        for (const rx of d.rug || []) if (rx <= x.max) s.append(sv('line', { x1: X(rx), x2: X(rx), y1: H - P.b - 2 - 9 * i, y2: H - P.b - 9 - 9 * i, stroke: d.color, 'stroke-width': 2, opacity: 0.75 }));
        if (d.pts.length > 1) s.append(sv('polyline', { points: d.pts.map(p => `${X(p.x).toFixed(1)},${Y(p.y).toFixed(1)}`).join(' '), fill: 'none', stroke: d.color, 'stroke-width': 2, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }));
        for (const p of d.pts) {
            if (p.lo != null) s.append(sv('line', { x1: X(p.x), x2: X(p.x), y1: Y(p.lo), y2: Y(p.hi), stroke: d.color, 'stroke-width': 1.5, 'stroke-linecap': 'round' }));
            s.append(sv('circle', { cx: X(p.x), cy: Y(p.y), r: p.open ? 4.5 : 5.5, fill: p.open ? 'var(--surface)' : d.color, stroke: p.open ? d.color : 'var(--surface)', 'stroke-width': 2 }));
        }
        const last = d.pts[d.pts.length - 1];
        if (wide && last) ends.push({ y: Y(last.y), x: X(last.x), name: d.name, val: y.val(last.y) });
    });
    ends.sort((a, b) => a.y - b.y);
    for (let i = 1; i < ends.length; i++) if (ends[i].y - ends[i - 1].y < 16) ends[i].y = ends[i - 1].y + 16;
    for (const e of ends) { const t = sv('text', { class: 'lab', x: e.x + 12, y: e.y + 4 }); t.append(sv('tspan', { style: 'font-weight:600' }, e.val), sv('tspan', { dx: 6 }, e.name)); s.append(t); }
    const cur = sv('line', { class: 'cur', y1: P.t, y2: H - P.b, visibility: 'hidden' }); s.append(cur); host.append(s);
    const tip = el('div', 'rb-tip'); tip.hidden = true; host.append(tip);
    const all = c.series.flatMap(d => d.pts.map(p => ({ d, p }))), leave = () => { tip.hidden = true; cur.setAttribute('visibility', 'hidden'); };
    s.addEventListener('pointerleave', leave);
    s.addEventListener('pointermove', ev => {
        const r = s.getBoundingClientRect(), px = (ev.clientX - r.left) * (W / r.width);
        if (!all.length) return;
        const near = all.reduce((a, b) => Math.abs(X(b.p.x) - px) < Math.abs(X(a.p.x) - px) ? b : a), at = X(near.p.x);
        if (Math.abs(at - px) > 60) return leave();
        cur.setAttribute('x1', at); cur.setAttribute('x2', at); cur.setAttribute('visibility', 'visible');
        tip.textContent = ''; tip.append(el('div', 'h', `${x.fmt(near.p.x)} ${x.title}`));
        for (const { d, p } of all.filter(q => Math.abs(X(q.p.x) - at) < 12)) { const row = el('div', 'r'), k = el('span', 'rb-key'); k.style.setProperty('--c', d.color); row.append(k, el('b', '', y.val(p.y) + (p.lo != null ? `  [${y.val(p.lo)}, ${y.val(p.hi)}]` : '')), el('span', '', p.tip || d.name)); tip.append(row); }
        tip.hidden = false; const tw = tip.offsetWidth, cx = at * (r.width / W); tip.style.left = `${Math.max(0, Math.min(r.width - tw, cx + 14 + tw > r.width ? cx - tw - 14 : cx + 14))}px`; tip.style.top = `${P.t}px`;
    });
}

// ---- Training: one comparison ----
const sh = v => v == null ? '—' : v.toFixed(3);
const pc1 = v => v == null ? '—' : `${(100 * v).toFixed(v > 0 && v < 0.1 ? 1 : 0)}%`;
const day = d => d ? String(d).slice(5) : '';
async function experiment(root, ctx, b) {
    const box = mount(root), C = b.comparisons.find(c => c.id === st.exp) || b.comparisons[0]; st.exp = C.id;
    const base = C.arms.find(a => a.name === C.baseline), others = C.arms.filter(a => a !== base);
    const clockOf = a => a.scored?.clock?.v ?? -1; others.sort((p, q) => clockOf(q) - clockOf(p));
    const COL = new Map(others.map((a, i) => [a.name, SLOT(i + 1)]));
    // the mark every arm was scored at, for the table's equal-samples column
    const marks = others.map(a => (a.scored?.samples || []).map(c => c.mark)), common = marks.length && marks.every(m => m.length) ? Math.max(...marks[0].filter(m => marks.every(n => n.includes(m)))) : -Infinity;
    const atMark = a => { const cs = a.scored?.samples || []; return cs.find(c => c.mark === common) || cs[cs.length - 1]; };
    // the picker: the comparisons, the newest first
    const pick = el('div', 'rb-pick'), lab = el('label', '', 'Experiment'), sl = el('select'); sl.id = 'rb-exp'; academy.htmlFor = 'rb-exp';
    for (const c of b.comparisons) { const o = el('option', '', c.name); o.value = c.id; o.selected = c.id === C.id; sl.append(o); }
    sl.onchange = () => { st.exp = sl.value; L.store('academy.runs.exp', st.exp); experiment(root, ctx, b); };
    pick.append(lab, sl, el('span', '', C.task)); if (C.box) pick.append(el('span', '', `${Math.round(C.box)} s an arm`)); if (C.from) pick.append(el('span', '', `from ${C.from}`)); pick.append(el('span', 'mut', day(C.date)));
    if (C.about) sl.title = C.about;
    if (C.scored && C.scored.planned && C.scored.done < C.scored.planned) pick.append(el('span', 'mut', `${C.scored.done} of ${C.scored.planned} scored`));
    // the chart: the arms' score share against the baseline over own samples or the clock
    const cbox = el('div', 'rb-chartbox'), ctl = el('div', 'ctl'), lg = el('span', 'rb-lg'), seg = el('span', 'seg'), host = el('div');
    for (const [c, t] of [['', 'equal clock'], ['o', 'equal samples'], ['k', 'saved, not scored']]) { const s = el('span'); s.append(el('i', c), document.createTextNode(t)); lg.append(s); }
    for (const [v, t] of [['samples', 'own samples'], ['clock', 'wall-clock']]) { const k = el('button', st.xk === v ? 'on' : '', t); k.type = 'button'; k.onclick = () => { st.xk = v; for (const o of seg.children) o.classList.toggle('on', o === k); drawChart(); }; seg.append(k); }
    ctl.append(lg, seg); cbox.append(ctl, host);
    const wrap = el('div', 'rb-rtw'), scroll = el('div', 'rb-scrollx'), table = el('table', 'rb-rt rb-xt'), foot = el('div', 'rb-foot'); scroll.append(table); wrap.append(scroll);
    box.append(pick, cbox, wrap, foot);
    const drawChart = () => {
        const secs = st.xk === 'clock', X = c => secs ? c.t : c.x;
        const series = others.filter(a => a.scored).map(a => {
            const S = a.scored, where = (u, x, t) => `${u.map(n => `u${n}`).join(', ')} · ${fmtM(x)}${t != null ? `, ${Math.round(t)} s` : ''}`;
            const pt = (c, open) => ({ x: X(c), y: c.v, lo: c.seeds > 1 ? c.range[0] : c.lo, hi: c.seeds > 1 ? c.range[1] : c.hi, open, tip: `${a.short} ${where(c.u, c.x, c.t)} against ${base.short} ${where(c.vs.u, c.vs.x, c.vs.t)}` });
            const pts = S.samples.map(c => pt(c, true)).concat(S.clock ? [pt(S.clock, false)] : []).filter(p => p.x != null).sort((p, q) => p.x - q.x);
            return { name: a.short, color: COL.get(a.name), rug: S.saved.map(X).filter(v => v != null), pts };
        });
        const pts = series.flatMap(s => s.pts), top = Math.max(1, ...pts.map(p => p.x), ...series.flatMap(s => s.rug), secs ? 0 : base.own || 0);
        const lo = Math.min(0.5, ...pts.map(p => p.lo ?? p.y)), hi = Math.max(0.5, ...pts.map(p => p.hi ?? p.y)), step = stepOf(lo, hi, 4), ymin = Math.floor(lo / step - 0.5) * step, ymax = Math.ceil(hi / step + 0.5) * step;
        const xmax = top * 1.06;
        xchart(host, { h: 270, x: { min: 0, max: xmax, ticks: ticksLin(0, xmax, 7), fmt: v => secs ? `${Math.round(v)} s` : v ? fmtM(v) : '0', title: secs ? 'wall-clock' : 'own samples' },
            y: { min: ymin, max: ymax, ticks: ticksLin(ymin, ymax, 4), fmt: v => v.toFixed(2), val: sh, unit: `score share against ${base.short}` }, series,
            rule: { y: 0.5, text: `even with ${base.short}`, below: true }, vrule: !secs && base.own ? { x: base.own, text: `${base.short} ends, ${fmtM(base.own)}` } : null,
            note: series.length ? null : 'not scored yet', aria: `Score share against ${base.short} over ${secs ? 'the clock' : 'own samples'}` });
    };
    const tip = el('div', 'rb-tip'); tip.hidden = true; wrap.append(tip);
    const shareCell = (a, c) => {
        const td = el('td'); if (!c) { td.append(el('span', 'mut', '—')); return td; }
        const sp = el('span', 'sh'), ci = el('span', 'rb-ci'), rng = el('i'), dot = el('b'), mid = el('u'), sx = q => `${100 * Math.max(0, Math.min(1, (q - 0.3) / 0.4))}%`;
        ci.style.setProperty('--k', COL.get(a.name)); mid.style.left = sx(0.5); rng.style.left = sx(c.lo); rng.style.width = `calc(${sx(c.hi)} - ${sx(c.lo)})`; dot.style.left = sx(c.v); ci.append(mid, rng, dot);
        sp.append(ci, el('b', '', sh(c.v)), el('span', `g ${c.verdict}`, GLYPH[c.verdict])); td.append(sp);
        td.onpointerenter = () => { tip.hidden = false; tip.textContent = ''; const r = el('div', 'r'); r.append(el('b', '', `${sh(c.v)} [${sh(c.lo)}, ${sh(c.hi)}]`), el('span', '', `${c.fights.toLocaleString('en-US')} fights${c.seeds > 1 ? `, ${c.seeds} seeds` : ''}`));
            tip.append(r, el('div', 'h', `${a.short} ${c.u.map(n => `u${n}`).join(' ')} against ${base.short} ${c.vs.u.map(n => `u${n}`).join(' ')}${c.why ? ' · ' + c.why : ''}`));
            const br = wrap.getBoundingClientRect(), cr = td.getBoundingClientRect(); tip.style.left = `${Math.max(0, Math.min(br.width - tip.offsetWidth, cr.left - br.left))}px`; tip.style.top = `${cr.top - br.top - tip.offsetHeight - 4}px`; };
        td.onpointerleave = () => { tip.hidden = true; };
        return td;
    };
    const drawTable = () => {
        table.textContent = '';
        const head = el('thead'), g = el('tr'), h = el('tr'), grp = (n, text) => { const th = el('th', 'grp'); th.colSpan = n; th.append(el('span', 'gr', text)); return th; };
        const blank = el('th', 'grp'); blank.colSpan = 5; g.append(blank, grp(2, `Against ${base.short}`), grp(3, 'In its fights'), el('th', 'grp'));
        const hd = (text, small) => { const th = el('th', '', text); if (small) th.append(el('small', '', ` ${small}`)); return th; };
        h.append(hd('Arm'), hd('Change'), hd('Seeds'), hd('Samples'), hd('A second'), hd('Equal clock'), hd('Equal samples', common > 0 ? fmtM(common) : ''), hd('Eats at 80%+'), hd('Specs at 80%+'), hd('Attacking'), hd('League Elo'));
        head.append(g, h); const body = el('tbody'); table.append(head, body);
        const fastest = Math.max(1, ...C.arms.map(a => a.rate || 0));
        for (const a of [...others, base]) {
            const isBase = a === base, tr = el('tr', isBase ? 'base' : ''), c0 = el('td'), nm = el('span', 'nm'), sw = el('span', 'sw'); sw.style.setProperty('--c', isBase ? 'var(--text-2)' : COL.get(a.name));
            const page = link(`#arena/${encodeURIComponent(a.seeds > 1 ? a.name : a.runs[0])}`, '', a.short); page.title = a.name; nm.append(sw, page);
            if (a.training) { const d = el('span', 'dot'); d.style.setProperty('--c', 'var(--ok)'); nm.append(d); }
            if (isBase) nm.append(el('span', 'tag', 'baseline'));
            c0.append(nm);
            const chg = el('td', 'chg', a.change || '—'); chg.title = a.change_full || '';
            const seeds = el('td', '', ''); seeds.append(el('span', a.seeds < 3 ? 'few' : '', `${a.seeds}`));
            const rate = el('td'); if (a.rate) { const rb = el('span', 'rate'), tr2 = el('span'), bar = el('i'); bar.style.width = `${100 * a.rate / fastest}%`; tr2.append(bar); rb.append(el('b', '', fmtM(a.rate)), tr2, el('small', '', isBase || !base.rate ? '' : `${(a.rate / base.rate).toFixed(1)}×`)); rate.append(rb); } else rate.append(el('span', 'mut', '—'));
            tr.append(c0, chg, seeds, el('td', '', fmtM(a.own)), rate);
            if (isBase) { const c = el('td'); c.colSpan = 2; tr.append(c); } else tr.append(shareCell(a, a.scored?.clock), shareCell(a, a.scored && atMark(a)));
            const px = isBase ? C.scored?.base_px : a.scored?.px;
            for (const k of ['eats_at_80', 'specs_at_80', 'attack_uptime']) tr.append(el('td', '', pc1(px?.[k])));
            const lgc = el('td'); if (a.league) { lgc.append(el('b', '', `${Math.round(a.league.v[0])}`), el('small', '', ` [${Math.round(a.league.v[1])}, ${Math.round(a.league.v[2])}]`)); lgc.title = `u${a.league.u}`; } else lgc.append(el('span', 'mut', '—'));
            tr.append(lgc); body.append(tr);
        }
        foot.textContent = '';
        const more = el('button', '', `all runs · ${b.counts.arms}`); more.type = 'button'; more.onclick = () => toView('all', root, ctx); foot.append(more);
        const age = Date.now() / 1000 - b.at; if (age > 900) foot.append(el('span', 'old', `read ${L.ago(Math.round(age))} ago`));
        foot.append(el('span', 'sp'));
        for (const [gl, c, w] of [['▲', 'up', 'better'], ['▼', 'down', 'worse'], ['?', 'unk', 'cannot tell yet']]) { const s = el('span'); s.append(el('span', `g ${c}`, gl), document.createTextNode(` ${w}`)); foot.append(s); }
    };
    drawChart(); drawTable();
    st.redraw = drawChart;
    st.timer = setInterval(async () => { const at = st.b?.at; st.got = 0; await board(); if (st.b && st.b.at !== at && tip.hidden && !root.querySelector('.rb-ch .rb-tip:not([hidden])') && document.activeElement !== sl) experiment(root, ctx, st.b); }, 60000);
}
const GLYPH = { up: '▲', down: '▼', unk: '?' };

async function allRuns(root, ctx) {
    const box = mount(root), b = await board();
    if (!b || !b.tracks.length) { box.append(el('div', 'rb-none', 'No summary yet.')); return; }
    const TR = Object.fromEntries(b.tracks.map(t => [t.id, t]));
    if (!TR[st.track]) st.track = b.tracks[0].id;
    // six lines at most, each arm keeping its colour while it is on: the table's first scored rows to start with
    if (!st.slots) { st.slots = new Map(); for (const n of b.rows) if (Object.keys(b.arms[n].points).length && st.slots.size < 6) st.slots.set(n, st.slots.size + 1); }
    const tiles = el('div', 'rb-tiles'), cbox = el('div', 'rb-chartbox'), seg = el('span', 'seg ctl'), host = el('div'), wrap = el('div', 'rb-rtw'), scroll = el('div', 'rb-scrollx'), table = el('table', 'rb-rt'), foot = el('div', 'rb-foot');
    for (const [v, text] of [['1', 'log'], ['0', 'linear']]) { const k = el('button', (st.log ? '1' : '0') === v ? 'on' : '', text); k.type = 'button'; k.onclick = () => { st.log = v === '1'; L.store('academy.runs.log', v); for (const o of seg.children) o.classList.toggle('on', o === k); drawChart(); }; seg.append(k); }
    cbox.append(seg, host); scroll.append(table); wrap.append(scroll); box.append(tiles, cbox, wrap, foot);
    const label = Object.fromEntries(ctx.runs.filter(r => r.label).map(r => [r.name, r.label]));
    const drawTiles = () => {
        tiles.textContent = '';
        for (const t of b.tracks) {
            const k = el('button', 'rb-tile'), tn = el('span', 'tn'), tv = el('span', 'tv'), champ = t.reference.champion; k.type = 'button'; k.setAttribute('aria-pressed', st.track === t.id); k.title = t.headline.name;
            if (t.icon) tn.append(img(t.icon)); tn.append(document.createTextNode(t.name));
            if (t.best) tv.append(el('b', '', num(t.headline, t.best.v[0]))); else tv.append(el('span', '', 'no score yet'));
            if (champ) tv.append(document.createTextNode(` / ${num(t.headline, champ.v[0])}`));
            tv.append(document.createTextNode(` ${t.headline.unit}`));
            if (t.guardrail && t.best?.g != null) { const g = el('small', 'gd', num(t.guardrail, t.best.g)); g.title = t.guardrail.name; tv.append(g); }
            k.append(tn, spark(t.trend, 'var(--text-2)'), tv, el('span', 'th', t.best ? `${t.best.run} u${t.best.u}` : ''));
            k.onclick = () => { st.track = t.id; L.store('academy.runs.track', t.id); drawTiles(); drawChart(); };
            tiles.append(k);
        }
    };
    const drawChart = () => {
        const t = TR[st.track], h = t.headline, champ = t.reference.champion;
        const series = [...st.slots].filter(([n]) => b.arms[n]?.points[t.id]).map(([n, slot]) => ({ name: n, label: n + (b.arms[n].seeds > 1 ? ` ×${b.arms[n].seeds}` : ''), color: SLOT(slot), dots: true, segs: cut(armPoints(b.arms[n], t)) }));
        const lin = t.reference.points.map(p => ({ x: p.x, y: p.v[0], lo: p.v[1], hi: p.v[2], ev: p.eval, tip: `${p.run} u${p.u}${p.eval !== t.eval.id ? ' · another eval' : ''}` }));
        const xs = (series.length ? series : [{ segs: [lin] }]).flatMap(s => s.segs.flat().map(p => p.x)), top = Math.max(1, ...xs), lo = Math.min(top, ...xs);
        const x = st.log ? { log: true, min: lo / 1.6, max: top * 1.6, title: t.x } : { log: false, min: 0, max: top * 1.06, title: t.x };
        series.unshift({ name: 'specialists', label: 'specialists', color: 'var(--text-2)', muted: true, dots: true, segs: cut(lin) });
        const vis = series.flatMap(s => s.segs.flat()).filter(p => p.x <= x.max && p.x >= (x.log ? x.min : 0));
        const y = yAxis(h, vis.flatMap(p => [p.lo ?? p.y, p.hi ?? p.y]).concat(champ ? [champ.v[0]] : []), h.unit);
        chart(host, { h: 300, x, y, series, rule: champ && { y: champ.v[0], text: `champion ${champ.run} u${champ.u} · ${num(h, champ.v[0])}` }, aria: `${t.name}: ${h.name} over ${t.x}` });
    };
    const GLYPH = { up: '▲', down: '▼', unk: '?' };
    const tip = el('div', 'rb-tip'); tip.hidden = true; wrap.append(tip);
    const drawTable = () => {
        table.textContent = '';
        const names = st.all ? b.rows.concat(Object.values(b.arms).filter(a => !b.rows.includes(a.name) && !a.check).sort((p, q) => q.mtime - p.mtime).map(a => a.name)) : b.rows;
        const cols = b.tracks.filter(k => b.rows.some(n => b.arms[n].tracks.includes(k.id)) || st.all && names.some(n => b.arms[n].cells[k.id]));
        const head = el('thead'), hr = el('tr'); for (const h of ['Run', 'Change', 'Samples']) hr.append(el('th', '', h));
        for (const k of cols) { const h = el('th'); if (k.icon) h.append(img(k.icon)); h.append(document.createTextNode(k.name)); h.title = `${k.headline.name}, at its last scored checkpoint`; hr.append(h); }
        head.append(hr); const body = el('tbody'); table.append(head, body);
        names.forEach((n, i) => {
            const a = b.arms[n], tr = el('tr', i >= b.rows.length ? 'in' : ''), c0 = el('td'), nm = el('span', 'nm'), slot = st.slots.get(n), scored = Object.keys(a.points).length > 0;
            const sw = el('button', 'sw'); sw.type = 'button'; sw.disabled = !scored; sw.setAttribute('aria-pressed', !!slot); sw.setAttribute('aria-label', `Chart ${n}`); sw.title = scored ? 'On the chart (six at most)' : 'Not scored yet'; sw.style.setProperty('--c', SLOT(slot)); sw.append(el('i'));
            sw.onclick = () => { if (slot) st.slots.delete(n); else { const free = [1, 2, 3, 4, 5, 6].find(s => ![...st.slots.values()].includes(s)); if (!free) return; st.slots.set(n, free); } drawChart(); drawTable(); };
            const dot = el('span', 'dot'); if (a.training) { dot.style.setProperty('--c', 'var(--ok)'); dot.title = 'Training'; }
            // a run's own page: the unified trainer's, or an older run's Progress, Checkpoints, Reel and Matches
            const page = r => a.archived && !b.runs[r] ? el('span', 'gone', label[r] || r) : link(`#arena/${encodeURIComponent(r)}`, '', label[r] || r);
            nm.append(sw, dot);
            if (a.runs.length === 1) nm.append(page(a.runs[0])); else { nm.append(el('b', '', n)); a.runs.forEach((r, k) => { const p = page(r); p.textContent = `s${k + 1}`; p.title = r; p.classList.add('seed'); nm.append(p); }); }
            if (a.archived) nm.append(el('small', '', 'archived'));
            if (a.from) nm.title = `from ${a.from}`;
            c0.append(nm);
            const c1 = el('td', 'chg', a.change || '—'); c1.title = [a.change_full, a.baseline && `judged against ${a.baseline}`].filter(Boolean).join(' · ');
            tr.append(c0, c1, el('td', '', fmtM(a.own)));
            if (!Object.keys(a.cells).length && a.lesson) { const c = el('td', 'les', `stage ${a.stage + 1} of ${a.stages} · ${a.lesson}`); c.colSpan = cols.length; tr.append(c); }
            else for (const k of cols) {
                const c = el('td'), x = a.cells[k.id];
                if (!x) { if (a.tracks.includes(k.id)) c.append(el('span', 'mut', '—')); tr.append(c); continue; }
                c.append(el('b', '', num(k.headline, x.v)));
                if (x.seeds > 1) { const s = el('small', '', ` ×${x.seeds}`); s.title = `${x.seeds} seeds: ${num(k.headline, x.range[0])} to ${num(k.headline, x.range[1])}`; c.append(s); }
                if (x.verdict) {
                    const d = [k.headline, ...k.secondary].find(q => q.key === x.key) || k.headline, f = v => (v > 0 ? '+' : '') + num({ ...d, digits: Math.max(d.digits ?? 2, d.percent ? 0 : 2) }, v);
                    c.append(el('span', `g ${x.verdict}`, GLYPH[x.verdict]));
                    c.onpointerenter = () => { tip.hidden = false; tip.textContent = ''; const r = el('div', 'r'); r.append(el('b', '', `${f(x.effect[0])} [${f(x.effect[1])}, ${f(x.effect[2])}]`), el('span', '', d.name)); tip.append(r, el('div', 'h', `against ${x.against.run} u${x.against.u} at ${fmtM(x.against.x)}${x.why ? ' · ' + x.why : ''}`));
                        const br = wrap.getBoundingClientRect(), cr = c.getBoundingClientRect(); tip.style.left = `${Math.max(0, Math.min(br.width - tip.offsetWidth, cr.left - br.left))}px`; tip.style.top = `${cr.top - br.top - tip.offsetHeight - 4}px`; };
                    c.onpointerleave = () => { tip.hidden = true; };
                }
                tr.append(c);
            }
            body.append(tr);
        });
        foot.textContent = '';
        const more = el('button', '', st.all ? 'fewer runs' : `all runs · ${b.counts.arms}`); more.type = 'button'; more.setAttribute('aria-expanded', st.all); more.onclick = () => { st.all = !st.all; drawTable(); };
        foot.append(more);
        if (b.comparisons?.length) { const ex = el('button', '', 'experiments'); ex.type = 'button'; ex.onclick = () => toView('exp', root, ctx); foot.append(ex); }
        const age = Date.now() / 1000 - b.at; if (age > 900) foot.append(el('span', 'old', `read ${L.ago(Math.round(age))} ago`));
        foot.append(el('span', 'sp'));
        for (const [g, c, w] of [['▲', 'up', 'better'], ['▼', 'down', 'worse'], ['?', 'unk', 'cannot tell yet']]) { const s = el('span'); s.append(el('span', `g ${c}`, g), document.createTextNode(` ${w}`)); foot.append(s); }
    };
    drawTiles(); drawChart(); drawTable();
    st.redraw = drawChart;
    st.timer = setInterval(async () => { const at = st.b?.at; st.got = 0; await board(); if (st.b && st.b.at !== at && tip.hidden && !root.querySelector('.rb-ch .rb-tip:not([hidden])')) allRuns(root, ctx); }, 60000);
}

// ---- a run of the unified trainer ----
/** Draws [name]'s page into [root]; false when the summary has no such run (an older trainer's: arena.js draws those). */
const mean = xs => xs.reduce((n, v) => n + v, 0) / xs.length;
/** An arm's skills: the catalogue's (b.skills) and any other its runs' skills.json name, each with its seeds' latest
 *  measure, what the probe and the edit test found, the remedy routed and the measure over samples. */
function skillsOf(b, own) {
    const out = (b.skills || []).map(s => ({ ...s }));
    for (const r of own) for (const [id, v] of Object.entries(b.runs[r].skills || {})) if (!out.some(s => s.id === id)) out.push({ id, name: v.name || id, sprite: v.sprite, measure: v.measure || id, better: v.better || 'higher', bar: v.bar ?? null });
    for (const s of out) {
        const per = own.map(r => b.runs[r].skills?.[s.id]).filter(Boolean), lasts = per.map(p => p.points?.[p.points.length - 1]).filter(Boolean);
        s.bar = per.find(p => p.bar != null)?.bar ?? s.bar;
        s.v = lasts.length ? mean(lasts.map(q => q.v)) : null;
        s.sees = per.length && per.every(p => p.sees) ? { acc: mean(per.map(p => p.sees.acc)), chance: per[0].sees.chance, fact: per[0].sees.fact, ok: per.every(p => p.sees.ok) } : null;
        s.acts = per.length && per.every(p => p.acts?.ok != null) ? { ok: per.every(p => p.acts.ok) } : null;
        s.remedy = per.find(p => p.remedy)?.remedy || null;
        const by = new Map(); for (const p of per) for (const q of p.points || []) { if (!by.has(q.u)) by.set(q.u, []); by.get(q.u).push(q); }
        s.pts = [...by.values()].map(g => ({ x: mean(g.map(q => q.x)), y: mean(g.map(q => q.v)), lo: g.length > 1 ? Math.min(...g.map(q => q.v)) : g[0].lo, hi: g.length > 1 ? Math.max(...g.map(q => q.v)) : g[0].hi, tip: `u${g[0].u}${g.length > 1 ? ` · ${g.length} seeds` : ''}` })).sort((p, q) => p.x - q.x);
        s.short = s.v == null || s.bar == null ? null : s.better === 'lower' ? s.v > s.bar : s.v < s.bar;
    }
    return out;
}
/** Draws [name]'s page into [root]: a run of the unified trainer, or an arm of several seeds; false when the summary
 *  has neither (an older trainer's run: arena.js draws those). A run with stages shows them and the current stage's
 *  parts; any other its skills (R17's measures: dashed where nothing is measured yet). */
async function run(root, name) {
    const b = await board(), arm = b?.arms?.[b?.runs?.[name]?.arm ?? name], own = b?.runs?.[name] ? [name] : (arm?.runs || []).filter(r => b.runs[r]);
    if (!own.length) return false;
    const R = b.runs[own.reduce((p, q) => b.runs[q].own > b.runs[p].own ? q : p)], one = own.length === 1;
    const box = mount(root), a = arm, col = SLOT(1);
    const hdr = el('nav', 'crumb rb-crumb'), f = (...p) => { const s = el('span', 'f'); s.append(...p); return s; };
    const dot = el('span', 'dot'); if (own.some(r => b.runs[r].training)) dot.style.setProperty('--c', 'var(--ok)');
    hdr.append(link('#arena/runs', '', 'Training'), el('i', '', '›'), el('b', '', name));
    if (one) hdr.append(f(dot, el('strong', '', `u${R.updates}`)), f(el('strong', '', fmtM(R.own)), document.createTextNode('samples')));
    else { const s = f(dot); own.forEach((r, k) => { const p = link(`#arena/${encodeURIComponent(r)}`, 'old', `s${k + 1}`); p.title = r; s.append(p); }); hdr.append(s, f(el('strong', '', fmtM(mean(own.map(r => b.runs[r].own)))), document.createTextNode('samples'))); }
    const cx = (b.comparisons || []).flatMap(c => c.arms).find(x => x.name === a?.name), chg = cx || a; // a comparison's line for its arm, else the start record's
    if (chg?.change) { const c = el('span', 'mut', chg.change); c.title = chg.change_full || ''; hdr.append(c); }
    if (a?.from) hdr.append(el('span', 'mut', `from ${a.from}`));
    hdr.append(el('span', 'sp'));
    // what the older pages hold for this run, where it has them
    if (one && R.old) for (const [k, t] of [['ladder', 'Checkpoints'], ['reel', 'Reel'], ['matches', 'Matches']]) hdr.append(link(`#arena/${encodeURIComponent(name)}/${k}`, 'old', t));
    box.append(hdr);
    const groups = GROUPS.filter(g => R.curves[g]?.some(s => s.length));
    if (!groups.includes(st.group)) st.group = R.stages && groups.includes('boss') ? 'boss' : groups[0];
    if (st.part && !R.parts_curves?.[st.part]) st.part = null;
    const steps = el('ol', 'rb-steps'), parts = el('div', 'rb-parts'), cbox = el('div', 'rb-chartbox'), seg = el('span', 'seg ctl'), host = el('div');
    const SK = R.stages ? [] : skillsOf(b, own), measured = SK.filter(s => s.pts.length);
    if (!SK.some(s => s.id === st.skill)) st.skill = measured[0]?.id || null;
    if (R.stages) box.append(steps, parts); else box.append(parts);
    cbox.append(seg, host); box.append(cbox);
    const gname = g => b.tracks.find(t => t.group === g)?.name || g;
    const need = s => `${s.better === 'lower' ? '≤' : '≥'}${pc1(s.bar)}`;
    const drawSkills = () => {
        parts.textContent = '';
        for (const s of SK) {
            const k = el('button', `rb-part rb-skill${s.short ? ' holds' : ''}${s.v == null ? ' na' : ''}`); k.type = 'button'; k.setAttribute('aria-pressed', st.skill === s.id); k.title = s.measure;
            const ph = el('span', 'ph'); if (s.sprite) ph.append(img(s.sprite)); ph.append(el('span', '', s.name));
            const pv = el('span', 'pv'); pv.append(el('b', '', s.v == null ? '—' : pc1(s.v)), document.createTextNode(s.bar != null ? ` needs ${need(s)}` : ' no bar yet'));
            const m = el('span', 'meter'), fill = el('i'); fill.style.width = s.v == null ? '0' : `${Math.max(1.5, Math.min(100, 100 * s.v))}%`; m.append(fill); if (s.bar != null) { const tick = el('u'); tick.style.left = `${100 * s.bar}%`; m.append(tick); }
            const chips = el('span', 'st'), chip = (r, text, val, title) => { const c = el('span', `chip ${r == null ? 'na' : r ? 'ok' : 'no'}`); if (r != null) c.append(el('span', 'gl', r ? '✓' : '✕')); c.append(document.createTextNode(text)); if (val) c.append(el('b', '', val)); if (title) c.title = title; return c; };
            chips.append(chip(s.sees?.ok ?? null, 'sees', s.sees && s.sees.acc.toFixed(2), s.sees && `${s.sees.fact}: ${s.sees.acc.toFixed(2)} in what the heads read (chance ${s.sees.chance?.toFixed(2)})`), chip(s.acts?.ok ?? null, 'acts'));
            const rm = el('span', 'rm'); if (s.remedy) rm.append(el('span', 'gl', '→'), document.createTextNode(s.remedy));
            k.append(ph, pv, m, chips, rm); k.onclick = () => { st.skill = s.id; draw(); };
            parts.append(k);
        }
    };
    const drawSkillChart = () => {
        const s = SK.find(q => q.id === st.skill); seg.hidden = true;
        const hi = Math.max(0.05, s?.bar || 0, ...(s?.pts || []).map(p => p.hi ?? p.y)), step = hi > 0.5 ? 0.2 : hi > 0.2 ? 0.1 : 0.05, max = Math.min(1, Math.ceil(hi / step + 0.2) * step), xmax = Math.max(1, ...(s?.pts || []).map(p => p.x), R.own) * 1.04;
        xchart(host, { h: 220, x: { min: 0, max: xmax, ticks: ticksLin(0, xmax, 7), fmt: v => v ? fmtM(v) : '0', title: 'own samples' }, y: { min: 0, max, ticks: ticksLin(0, max, 4), fmt: v => `${+(100 * v).toFixed(1)}%`, val: v => `${(100 * v).toFixed(1)}%`, unit: s?.measure || '' },
            series: s?.pts.length ? [{ name: one ? name : `${own.length} seeds`, color: 'var(--hold)', pts: s.pts }] : [], rule: s?.bar != null ? { y: s.bar, text: `needs ${need(s)}`, below: s.better === 'higher' } : null,
            note: s?.pts.length ? null : 'not measured yet', aria: `${s?.measure || 'skills'} over own samples` });
    };
    const draw = () => {
        if (!R.stages) { drawSkills(); if (measured.length || !groups.length) return drawSkillChart(); }
        const filling = (R.parts || []).some(p => (p.n || 0) < 40); // a stage just entered: its windows hold a few quick deaths
        steps.textContent = '';
        (R.stages || []).forEach((l, i) => {
            const li = el('li', i < R.stage ? 'done' : i === R.stage ? 'cur' : '');
            li.append(el('span', 'no', i < R.stage ? '✓' : `${i + 1}`), el('b', '', cap(l.name)), document.createTextNode(i < R.stage ? `u${l.pass}` : i === R.stage && R.overall && l.needs ? (filling ? `needs ${l.needs}` : `${R.overall.v.toFixed(2)} of ${l.needs}`) : l.needs ? `needs ${l.needs}` : ''));
            steps.append(li);
        });
        if (R.stages) parts.textContent = '';
        const list = R.overall ? [{ id: '', v: R.overall.v, holds: R.overall.holds, needs: R.overall.needs }, ...R.parts] : [];
        const full = Math.max(...list.flatMap(p => [p.v, p.needs || 0]), 1e-9);
        for (const p of list) {
            const k = el('button', `rb-part${p.holds && !filling ? ' holds' : ''}`); k.type = 'button'; k.setAttribute('aria-pressed', (st.part || '') === p.id); if (p.share != null) k.title = `${pct(p.share)} of the stage's episodes`;
            const ph = el('span', 'ph'), known = PART[p.id]; if (known) ph.append(img(known[1])); ph.append(el('span', '', p.id ? known?.[0] || cap(p.id) : 'All parts'));
            if (filling) ph.append(el('span', 'hd wait', 'filling')); else if (p.holds) ph.append(el('span', 'hd', 'holding'));
            const pv = el('span', 'pv'); pv.append(el('b', '', filling ? '—' : p.v.toFixed(2))); if (p.needs) pv.append(document.createTextNode(` needs ${p.needs}`));
            const m = el('span', 'meter'), fill = el('i'); fill.style.width = filling ? '0' : `${Math.min(100, 100 * p.v / full)}%`; m.append(fill); if (p.needs) { const tick = el('u'); tick.style.left = `${100 * p.needs / full}%`; m.append(tick); }
            k.append(ph, pv, m); k.onclick = () => { st.part = p.id || null; st.group = 'boss'; draw(); };
            parts.append(k);
        }
        seg.textContent = ''; seg.hidden = groups.length < 2;
        for (const g of groups) { const k = el('button', st.group === g ? 'on' : '', gname(g)); k.type = 'button'; k.onclick = () => { st.group = g; if (g !== 'boss') st.part = null; draw(); }; seg.append(k); }
        const g = st.group, staged = g === 'boss' && R.stages, unit = R.units?.[g] || { name: g };
        if (!g) { host.className = 'rb-none'; host.textContent = 'No update yet.'; return; }
        const src = staged && st.part ? R.parts_curves[st.part] : R.curves[g], segs = src.map(s => s.map(p => ({ x: p[0], y: p[1] }))), pts = segs.flat();
        const needs = staged ? (st.part ? R.parts.find(p => p.id === st.part)?.needs : R.overall?.needs) : null, label = st.part ? PART[st.part]?.[0] || cap(st.part) : name;
        const y = yAxis(unit, pts.map(p => p.y).concat(needs ? [needs] : [], unit.percent ? [] : [0]), unit.name);
        chart(host, { h: 250, x: { log: false, min: 0, max: Math.max(1, ...pts.map(p => p.x)) * 1.03, title: b.tracks.find(t => t.group === g)?.x || 'samples' }, y,
            pins: staged ? R.passes.map(p => ({ x: p.x, n: `${p.stage + 1}` })) : [], rule: needs ? { y: needs, text: `needs ${needs}` } : null, series: [{ name: label, label, color: col, segs }], aria: `${unit.name} over samples${staged ? ', cut at each change of stage' : ''}` });
    };
    draw(); st.redraw = draw;
    if (R.starts.length) {
        const d = el('details', 'rb-starts'), sum = el('summary'), last = R.starts[R.starts.length - 1], dirty = [...new Set(R.starts.flatMap(x => x.builds))].filter(x => /dirty/.test(x));
        sum.append(document.createTextNode(`${R.starts.length} start${R.starts.length > 1 ? 's' : ''} · ${last.commit || 'no commit'}${last.dirty ? ' dirty' : ''}`)); if (dirty.length) sum.append(document.createTextNode(' · '), el('span', 'w', `world ${dirty.join(', ')}`));
        const kv = el('table', 'rb-kv'), thr = el('tr'); for (const x of ['Started', 'From', 'Commit', 'Worlds']) thr.append(el('th', '', x)); kv.append(thr);
        for (const x of R.starts) { const tr = el('tr'); tr.append(el('td', '', x.time ? when(x.time) : ''), el('td', '', x.start != null ? `u${x.start}` : ''), el('td', '', (x.commit || '') + (x.dirty ? ' dirty' : '')), el('td', '', x.builds.join(', '))); kv.append(tr); }
        const w = el('div', 'rb-scrollx'); w.append(kv); d.append(sum, w); box.append(d);
    }
    st.timer = setInterval(async () => { const at = st.b?.at; st.got = 0; await board(); if (st.b && st.b.at !== at && !root.querySelector('.rb-tip:not([hidden])') && !root.querySelector('details[open]')) run(root, name); }, 60000);
    return true;
}

window.academyRuns = { standings, training, run, stop };
})();
