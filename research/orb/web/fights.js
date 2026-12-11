// academy: fights (#fights; #fights/<id> watches a live fight or plays back a recorded one). They open from the Arena's
// Standings (runs.js): #fights/@<entrant> lists one fighter's recorded fights, #fights/new[/<a>/<b>] opens the New fight
// form (with the two checkpoints ticked there).
// Home: start a fight between any two of the RL run's entrants (checkpoints and the scripted baseline) at the live
// world's Duel Arena, once, five times or until stopped; the fights on now worth watching (someone who is not a
// scripted bot, or the RL duellists), the minigames' bot fights only counted; and the recorded fights, each with what
// stood out (food left on dying, specs into protect melee, a side that never prayed, a close win) and its Replay. The
// minigames' results and the records stay folded under them.
// A fight: each fighter's backpack and worn gear in the game's own panels at the sides, the game view in the middle
// (drag to turn, shift-drag or right-drag to pan, scroll to zoom, double-click back on the fighters; Red / Both / Blue
// picks whom it keeps in shot, and Both splits the view in two while they are far apart), and under it each side's
// hitpoints, prayer (the ones on named) and special-attack orb. A live fight reads the kits from the panel API each
// second; a replay (/api/fights/replay: the server kept both fighters and their kits every tick) plays back at ¼× to
// 2×, a tick at a time, with each eat, drink, spec, switch, prayer and death marked on its timeline.
// Data: /api/fights, /api/fights/replay, /api/player/panel, /api/arena/runs, ladder.json, /api/arena/match|stop|queue.
(() => {
const L = window.academy;
const esc = L.esc;
const sec = document.querySelector('.view[data-view="fights"]');
sec.innerHTML = `<div class="fv"></div>`;
const root = sec.querySelector('.fv');
const st = { runInfo: {}, openExp: new Set(), data: { live: [], pending: [], past: [], results: [] }, filter: 'all', watch: null, views: [], records: null, tickMs: 600,
    run: null, entrants: [], queue: [], repeat: 1, kits: {}, cam: 'both', replay: null, timer: null, folded: true, only: null, pick: null };
const RED = '#f2555a', BLUE = '#5aa8f2';
const place = f => L.placeName ? L.placeName(f.x, f.y) : `${f.x}, ${f.y}`;
const clock = ms => { const s = Math.max(0, Math.round(ms / 1000)); return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; };
// an RL fighter by its run and checkpoint (plays "duel-league-1/u550"): the run's label and the checkpoint's generation
// (its update over the run's checkpoint spacing), "Pure league · gen 11"; [short] leaves the run out
const runLabel = r => st.runInfo[r]?.label || r.replace(/^duel-/, '').replace(/-/g, ' ').replace(/^./, c => c.toUpperCase());
function rlName(play, short = false) {
    if (play === 'baseline') return 'scripted baseline';
    const m = /^(?:([^/]+)\/)?(x\d+)?u0*(\d+)$/.exec(play);
    if (!m) return play;
    const every = st.runInfo[m[1]]?.every || 50, n = Number(m[3]);
    const gen = n % every === 0 ? `gen ${n / every}` : `update ${n}`;
    const who = m[2] ? `exploiter ${m[2].slice(1)}, ${gen}` : gen;
    return short || !m[1] ? who : `${runLabel(m[1])} · ${who}`;
}
const dn = (f, n, short = false) => f.plays?.[n] ? rlName(f.plays[n], short) : n;
const runOf = play => (play || '').includes('/') ? play.split('/')[0] : '';
const rlOnly = f => !!(f.plays?.[f.a] && f.plays?.[f.b]);
// who a side was, as the world's Ratings name it (Ratings.entrant): "rl:<checkpoint>", "bot", or "<kind>:<name>"
const entrant = (f, n) => f.plays?.[n] ? `rl:${f.plays[n]}` : (f.actors?.[n] || 'unknown') === 'bot' ? 'bot' : `${f.actors?.[n] || 'unknown'}:${n}`;
const worth = f => f.record || Object.values(f.actors || {}).some(k => k && k !== 'bot') || /^rl_/.test(f.a) || /^rl_/.test(f.b) || Object.keys(f.plays || {}).length > 0;
const hhmm = t => new Date(t).toLocaleString([], { weekday: 'short', hour: '2-digit', minute: '2-digit', hour12: false });

// ---- the RL run: who can fight, the queue ----
async function entrants() {
    try {
        const runs = await (await fetch('/api/arena/runs')).json();
        st.runInfo = Object.fromEntries(runs.map(r => [r.name, { label: r.label, every: r.every }]));
        const run = runs.find(r => r.ladder);
        if (!run) return;
        st.run = run.name;
        const lad = await (await fetch(`/api/arena/file/${encodeURIComponent(run.name)}/ladder.json`)).json();
        st.entrants = [...lad.entrants].sort((a, b) => b.elo - a.elo);
    } catch { /* no run yet */ }
}
async function queue() {
    if (!st.run) return;
    try { st.queue = await (await fetch(`/api/arena/queue?run=${encodeURIComponent(st.run)}`)).json(); } catch { st.queue = []; }
}
async function ask(a, b, repeat) {
    const r = await fetch('/api/arena/match', { method: 'POST', body: JSON.stringify({ run: st.run, a, b, repeat }) });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) { alert(j.error || 'The fight was not queued.'); return; }
    await queue();
    if (!st.watch) home();
}
async function stop(series) {
    await fetch('/api/arena/stop', { method: 'POST', body: JSON.stringify({ run: st.run, series }) });
    await queue();
    home();
}

// ---- home ----
const FILTERS = [['all', 'All fights'], ['rl', 'RL arena'], ['food', 'Died with food'], ['pray', 'Never prayed'], ['spec', 'Spec into prayer'], ['scripted', 'Losses to scripted']];
const keep = {
    all: () => true,
    rl: rlOnly,
    scripted: f => f.winner && dn(f, f.winner) === 'baseline' && dn(f, f.winner === f.a ? f.b : f.a) !== 'baseline',
    food: f => (f.marks || []).some(m => m.includes('died with')),
    spec: f => (f.marks || []).some(m => m.includes('specced into')),
    pray: f => (f.marks || []).some(m => m.includes('never prayed')),
};
// what stood out, as the game's own sprites: a shark, the prayer star struck through, the dagger over Protect from Melee
const ICON = {
    food: '<img class="gi" src="/sprite/item/385.png" alt="">',
    pray: '<span class="gi-x"><img class="gi" src="/sprite/ui/902.png" alt=""></span>',
    spec: '<span class="gi-pair"><img class="gi" src="/sprite/item/5698.png" alt=""><img class="gi sm" src="/sprite/ui/149.png" alt=""></span>',
};
/** The one mark worth an icon on a row (the first that applies: food, spec, prayer), with its words for the tooltip. */
function flag(fs) {
    const marks = fs.flatMap(f => f.marks || []);
    for (const [k, test] of [['food', 'died with'], ['spec', 'specced into'], ['pray', 'never prayed']]) {
        const m = marks.filter(x => x.includes(test));
        if (m.length) return `<span class="gflag" title="${esc(fs.length > 1 ? `${m[0]}${m.length > 1 ? ` (and ${m.length - 1} more)` : ''}` : m.join(' · '))}">${ICON[k]}</span>`;
    }
    return '';
}
const kindOf = (f, raw) => { const p = f.plays?.[raw]; return p === 'baseline' ? 'scripted' : /(^|\/)x\d+u\d/.test(p || '') ? 'exploiter' : p ? 'RL' : f.actors?.[raw] || 'bot'; };
/** Everyone's rating from the recorded fights, oldest first (Elo, K 32, from 1000), with their kind and last results. */
function ratings(rec) {
    const r = new Map();
    const get = (f, raw) => { const n = dn(f, raw); if (!r.has(n)) r.set(n, { name: n, kind: kindOf(f, raw), elo: 1000, w: 0, l: 0, form: [] }); return r.get(n); };
    for (const f of [...rec].sort((a, b) => a.end - b.end)) {
        if (!f.winner) continue;
        const a = get(f, f.a), b = get(f, f.b);
        if (a === b) continue;
        const sa = dn(f, f.winner) === a.name ? 1 : 0, ea = 1 / (1 + 10 ** ((b.elo - a.elo) / 400));
        a.elo += 32 * (sa - ea); b.elo -= 32 * (sa - ea);
        a[sa ? 'w' : 'l']++; b[sa ? 'l' : 'w']++;
        a.form.push(sa); b.form.push(1 - sa);
    }
    return r;
}
/** Back-to-back fights between the same two fighters, newest first, as one series each ([short]: RL names without their run). */
function series(fs, short = false) {
    const out = [];
    for (const f of fs) {
        const key = [dn(f, f.a, short), dn(f, f.b, short)].sort().join('|'), last = out[out.length - 1];
        if (last && last.key === key) last.fights.push(f); else out.push({ key, fights: [f], red: dn(f, f.a, short), blue: dn(f, f.b, short), short });
    }
    return out;
}
/** The RL arena's own fights (both sides checkpoints) as one fold an experiment, newest first: its matchups inside. */
function experiments(fs) {
    const by = new Map();
    for (const f of fs) {
        const ra = runOf(f.plays[f.a]), rb = runOf(f.plays[f.b]);
        const key = ra === rb ? ra : 'mixed';
        if (!by.has(key)) by.set(key, []);
        by.get(key).push(f);
    }
    return [...by.entries()].map(([key, fights]) => ({ exp: key, fights, end: fights[0].end }));
}
const ago = t => { const m = Math.round((Date.now() - t) / 60000); return m < 1 ? 'now' : m < 60 ? `${m}m` : m < 1440 ? `${Math.round(m / 60)}h` : `${Math.round(m / 1440)}d`; };
function startForm() {
    const opts = sel => st.entrants.map(r => `<option value="${esc(r.name)}" ${r.name === sel ? 'selected' : ''}>${r.name === 'baseline' ? 'scripted baseline' : esc(r.name)} · ${Math.round(r.elo)}</option>`).join('');
    const best = st.entrants.find(r => r.name !== 'baseline')?.name;
    if (!st.run) return `<div class="fxnew"><p class="mut">No RL run with a ladder yet.</p></div>`;
    if (!best) return `<div class="fxnew"><p class="mut">${esc(st.run)} has no rated checkpoints yet.</p></div>`;
    return `<form class="fxnew"><div class="pair"><select name="a" style="border-color:${RED}">${opts(st.pick?.[0] ?? best)}</select><span class="vs">vs</span><select name="b" style="border-color:${BLUE}">${opts(st.pick?.[1] ?? 'baseline')}</select></div>
        <div class="seg rep">${[[1, 'Once'], [5, '×5'], [0, 'Until stopped']].map(([n, t]) => `<button type="button" data-r="${n}" class="${st.repeat === n ? 'on' : ''}">${t}</button>`).join('')}</div>
        <button class="go" type="submit">Fight</button>
        ${st.queue.length ? `<div class="waiting">${st.queue.map(q => `<p>${esc(q.a)} vs ${esc(q.b)} <span class="mut">${q.repeat === 0 ? '∞' : q.repeat > 1 ? `×${q.repeat}` : ''}</span> <button type="button" class="lnk" data-stop="${esc(q.series || q.id)}">stop</button></p>`).join('')}</div>` : ''}</form>`;
}
function home() {
    const d = st.data;
    const all = d.past.filter(f => f.replay);
    const rate = ratings(all);
    const rec = st.only ? all.filter(f => entrant(f, f.a) === st.only || entrant(f, f.b) === st.only) : all;
    const elo = n => rate.get(n)?.elo ?? 1000;
    const shown = rec.filter(keep[st.filter]);
    let groups = series(st.filter === 'rl' ? shown : shown.filter(f => !rlOnly(f)));
    if (st.sort === 'rated') groups = [...groups].sort((x, y) => Math.max(elo(y.red), elo(y.blue)) - Math.max(elo(x.red), elo(x.blue)));
    const folds = st.filter === 'all' ? experiments(shown.filter(rlOnly)) : [];
    const names = (red, blue, win) => `<span class="r${win === red ? ' won' : ''}">${esc(red)}</span><span class="vs">vs</span><span class="b${win === blue ? ' won' : ''}">${esc(blue)}</span>`;
    const one = (f, short = false) => `<a class="grow" href="#fights/${encodeURIComponent(f.id)}"><span class="who">${names(dn(f, f.a, short), dn(f, f.b, short), f.winner && dn(f, f.winner, short))}${flag([f])}</span><span></span><span class="when">${ago(f.end)}</span></a>`;
    const many = g => {
        const w = f => f.winner && dn(f, f.winner, g.short);
        const wr = g.fights.filter(f => w(f) === g.red).length, wb = g.fights.filter(f => w(f) === g.blue).length;
        const dots = (g.fights.length > 20 ? '<b class="more">…</b>' : '') + g.fights.slice(0, 20).reverse().map(f => `<i class="${!f.winner ? '' : w(f) === g.red ? 'r' : 'b'}"></i>`).join('');
        const open = st.open === g.key + g.fights[0].id;
        return `<div class="grow series${open ? ' open' : ''}" data-g="${esc(g.key + g.fights[0].id)}"><span class="who">${names(g.red, g.blue)}${flag(g.fights)}</span>
            <span><span class="sc"><span class="r">${wr}</span>–<span class="b">${wb}</span></span><span class="gdots">${dots}</span></span><span class="when">${ago(g.fights[0].end)}</span>
            ${open ? `<div class="kids">${g.fights.map(f => `<a href="#fights/${encodeURIComponent(f.id)}"><span>${names(g.red, g.blue, f.winner && dn(f, f.winner, g.short))}${flag([f])}</span><span class="when">${ago(f.end)}</span></a>`).join('')}</div>` : ''}</div>`;
    };
    const fold = x => {
        const inner = series(x.fights, true), top = [...inner].sort((p, q) => q.fights.length - p.fights.length)[0];
        const wr = top.fights.filter(f => f.winner && dn(f, f.winner, true) === top.red).length, wb = top.fights.filter(f => f.winner && dn(f, f.winner, true) === top.blue).length;
        const open = st.openExp.has(x.exp);
        const title = x.exp === 'mixed' ? 'RL arena · across runs' : x.exp ? `RL arena · ${esc(runLabel(x.exp))}` : 'RL arena';
        return `<div class="gfold${open ? ' open' : ''}" data-exp="${esc(x.exp)}"><span class="car">${open ? '▾' : '▸'}</span>
            <span class="who">${title}<small>${esc(top.red)} vs ${esc(top.blue)} · ${x.fights.length} fight${x.fights.length > 1 ? 's' : ''}</small></span>
            <span class="sc"><span class="r">${wr}</span>–<span class="b">${wb}</span></span><span class="when">${ago(x.end)}</span></div>
            ${open ? `<div class="gfoldin">${inner.map(g => g.fights.length > 1 ? many(g) : one(g.fights[0], true)).join('')}</div>` : ''}`;
    };
    // the folds sit among the rows by their newest fight
    const items = groups.map(g => ({ end: g.fights[0].end, html: g.fights.length > 1 ? many(g) : one(g.fights[0]) }));
    for (const x of folds) { const i = st.sort === 'rated' ? items.length : items.findIndex(it => it.end < x.end); items.splice(i < 0 ? items.length : i, 0, { end: x.end, html: fold(x) }); }
    const rows = items.map(it => it.html).join('');
    const on = d.live.filter(worth);
    const bar = (f, n) => { const [c, m] = f.hp?.[n] || [0, 0]; return `<span class="hpb ${m && c * 3 <= m ? 'low' : ''}"><i style="width:${m ? (100 * c) / m : 0}%"></i></span>`; };
    const live = on.map(f => `<a class="glive" href="#fights/${encodeURIComponent(f.id)}"><i class="pulse"></i><span class="who">${names(dn(f, f.a), dn(f, f.b))}</span>${bar(f, f.a)}${bar(f, f.b)}<span class="when">${clock(Date.now() - f.start)}</span></a>`).join('');
    const top = [...rate.values()].sort((a, b) => b.elo - a.elo).slice(0, 10);
    const board = top.map((p, i) => `<div class="lrow"><span class="rk">${i + 1}</span><span class="nm">${esc(p.name)}<small>${esc(p.kind)}</small></span><span class="rt">${Math.round(p.elo)}</span><span class="form">${p.form.slice(-5).map(w => `<i class="${w ? 'w' : ''}"></i>`).join('')}</span></div>`).join('') || '<p class="mut">Ratings start with the first recorded fight.</p>';
    root.innerHTML = `<div class="ghome">
        <div class="gbar"><h2><a class="gback" href="#arena">‹ Standings</a>Fights${st.only ? `<a class="gonly" href="#fights" title="Show everyone's fights">${esc(st.only.slice(st.only.indexOf(':') + 1))} ×</a>` : ''}</h2>
            <select class="gsort" aria-label="Sort"><option value="new">Newest</option><option value="rated" ${st.sort === 'rated' ? 'selected' : ''}>Best rated</option></select>
            <select class="gfilt" aria-label="Show">${FILTERS.map(([k, t]) => `<option value="${k}" ${st.filter === k ? 'selected' : ''}>${t}</option>`).join('')}</select>
            <button type="button" class="go gnew">New fight</button></div>
        ${st.newOpen ? startForm() : ''}
        <div class="gcols"><div class="gmain">${live}
            <div class="glist">${rows || `<p class="mut empty">${rec.length ? 'No recorded fight matches.' : st.only ? 'None recorded in the last week.' : 'Nothing recorded yet.'}</p>`}</div>
            <div class="gkey"><span>${ICON.food} died with food</span><span>${ICON.pray} never prayed</span><span>${ICON.spec} spec into protect melee</span><span>winner in bold</span></div></div>
        <aside class="gboard"><h3>Top fighters</h3>${board}</aside></div>
        <details class="more" ${st.unfolded ? 'open' : ''}><summary>Minigame results and records</summary>${extras()}</details></div>`;
    root.querySelector('.gsort').onchange = e => { st.sort = e.target.value; home(); };
    root.querySelector('.gfilt').onchange = e => { st.filter = e.target.value; home(); };
    root.querySelector('.gnew').onclick = () => { st.newOpen = !st.newOpen; home(); };
    for (const g of root.querySelectorAll('.gfold')) g.onclick = () => { const x = g.dataset.exp; st.openExp.has(x) ? st.openExp.delete(x) : st.openExp.add(x); home(); };
    for (const g of root.querySelectorAll('.series')) g.onclick = e => { if (e.target.closest('a')) return; st.open = st.open === g.dataset.g ? null : g.dataset.g; home(); };
    const form = root.querySelector('form.fxnew');
    if (form) {
        form.onsubmit = e => { e.preventDefault(); st.newOpen = false; ask(form.a.value, form.b.value, st.repeat); };
        form.onchange = () => { st.pick = [form.a.value, form.b.value]; }; // the page redraws every few seconds: the choice is kept
        form.querySelector('.rep').onclick = e => { const b = e.target.closest('[data-r]'); if (b) { st.repeat = Number(b.dataset.r); home(); } };
        for (const b of form.querySelectorAll('[data-stop]')) b.onclick = () => stop(b.dataset.stop);
    }
    root.querySelector('details.more').ontoggle = e => { st.unfolded = e.target.open; };
}
const GAMES = { clan_wars: 'Clan Wars', clan_wars_ffa: 'Clan Wars free-for-all', castle_wars: 'Castle Wars', stealing_creation: 'Stealing Creation', fist_of_guthix: 'Fist of Guthix', bounty_hunter: 'Bounty Hunter', soul_wars: 'Soul Wars' };
function extras() {
    const results = (st.data.results || []).filter(L.who.shows).map(r => `<tr><td>${hhmm(r.at)}</td><td><b>${esc(GAMES[r.game] || r.game)}</b></td><td>${(r.sides || []).map((s, i) => `${esc(s)} ${r.score?.[i] ?? ''}`).join(' · ')}</td><td>${r.winner ? `<b>${esc(r.winner)}</b>` : '<span class="mut">no winner</span>'}</td></tr>`).join('') || '<tr><td colspan="4" class="mut">No game has finished lately.</td></tr>';
    const recs = (st.records || []).filter(r => r.fights).sort((a, b) => b.fights.won - a.fights.won);
    return `<table class="ftab"><thead><tr><th>When</th><th>Game</th><th>Score</th><th>Winner</th></tr></thead><tbody>${results}</tbody></table>
        <table class="ftab"><thead><tr><th>Character</th><th>Fights</th><th>Won</th><th>KOs</th><th>Escapes</th><th>Streak</th><th>Weapon</th></tr></thead><tbody>${recs.map(r => { const f = r.fights; return `<tr><td><b>${esc(r.username)}</b></td><td>${f.n}</td><td>${f.won}</td><td>${f.ko}</td><td>${f.escapes}</td><td>${f.streak}</td><td>${esc(f.weapon || '')}</td></tr>`; }).join('') || '<tr><td colspan="7" class="mut">Nobody has fought yet.</td></tr>'}</tbody></table>`;
}

// ---- one fight: kits, the game view, the bars ----
function dropViews() {
    const R = L.renderer();
    for (const v of st.views) R?.removeView(v);
    st.views = [];
    st.camKeys = null;
    clearTimeout(st.timer);
    if (st.replay && R) for (const n of st.replay.names) R.forget(n);
    st.replay = null;
}
function overlay(names, labels) {
    return (ctx, v, raw) => {
        // drawn in the page's pixels whatever the view's size: names and splats as large as on the tiles
        const k = ctx.canvas.width / Math.max(1, ctx.canvas.clientWidth);
        const at = n => (x, z, h) => { const s = raw(x, z, h, n); return s && [s[0] / k, s[1] / k]; }; // on fighter n's ground
        ctx.save();
        ctx.scale(k, k);
        ctx.font = '600 13px system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.lineWidth = 3;
        const R = L.renderer();
        names.forEach((n, i) => {
            const p = R.position(n), project = at(n);
            if (!p) return;
            // a ring on the ground under each, in its colour (its name is on its panel): over the head is the game's
            // health bar and splats' place, and two names side by side run into each other
            const ring = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11].map(j => project(p.x + 0.5 + 0.42 * Math.cos(j * Math.PI / 6), p.z + 0.5 + 0.42 * Math.sin(j * Math.PI / 6), 0));
            if (ring.every(Boolean)) {
                ctx.beginPath(); ring.forEach(([x, y], j) => (j ? ctx.lineTo(x, y) : ctx.moveTo(x, y))); ctx.closePath();
                ctx.strokeStyle = '#000'; ctx.lineWidth = 4; ctx.stroke();
                ctx.strokeStyle = i ? BLUE : RED; ctx.lineWidth = 2; ctx.stroke();
            }
            L.hitsOver(ctx, p, project, performance.now());
            L.headOver(ctx, p, project);
            L.chatOver(ctx, p, project, performance.now()); // the arena's countdown, said over their heads
        });
        ctx.restore();
    };
}
function fit(v) {
    const R = L.renderer(), r = v.canvas.getBoundingClientRect();
    if (!R || !r.width || !r.height) return;
    const w = Math.round(Math.min(1800, r.width * Math.min(2, devicePixelRatio || 1)));
    const h = Math.round((w * r.height) / r.width);
    if (w !== v.w || h !== v.h) R.setSize(v, w, h);
}
// the panels' scale: two of them (249x335 each) stacked beside the view in the window's height, or side by side
// under it in a narrow window
function scale() {
    const g = root.querySelector('.fxg');
    if (!g) return;
    const narrow = innerWidth < 1100;
    g.classList.toggle('narrow', narrow);
    const top = g.getBoundingClientRect().top;
    const s = narrow ? Math.min(1.2, (g.clientWidth / 2 - 24) / (2 * 249 + 8)) : Math.max(0.6, Math.min(1.5, (innerHeight - top - 64) / (2 * 335 + 8)));
    g.style.setProperty('--s', s.toFixed(3));
    // the view takes the mid column's width and the window's height left over by what sits under it, so the bars and
    // the replay's controls stay on screen
    const stage = g.querySelector('.stage'), mid = g.querySelector('.mid');
    if (stage && mid && !narrow) {
        const below = mid.getBoundingClientRect().bottom - stage.getBoundingClientRect().bottom;
        stage.style.height = Math.round(Math.max(260, Math.min(mid.clientWidth * 0.75, innerHeight - stage.getBoundingClientRect().top - below - 16))) + 'px';
    } else if (stage) stage.style.height = '';
    for (const v of st.views) fit(v);
}
addEventListener('resize', scale);

const DEF = { yaw: 0, pitch: -300, height: -3.5, back: 3.5, turned: false };
const FAR = 16; // the farthest the camera stands back (tiles up): about the game's own, where a fighter still reads
const CAM_KEYS = { ArrowLeft: 'l', a: 'l', ArrowRight: 'r', d: 'r', ArrowUp: 'u', w: 'u', ArrowDown: 'd', s: 'd' };
addEventListener('keydown', e => st.camKeys?.(e, true));
addEventListener('keyup', e => st.camKeys?.(e, false));
addEventListener('blur', () => st.camKeys?.(null));
function camera(stage, views, names) {
    const R = L.renderer();
    const [main, alt] = views;
    const reset = () => { for (const v of views) { Object.assign(v, DEF); v.panX = v.panZ = 0; } };
    reset();
    const mode = m => {
        st.cam = m;
        main.follow = m === 'b' ? names[1] : names[0];
        main.follow2 = m === 'both' && !stage.classList.contains('split') ? names[1] : null;
        for (const b of stage.querySelectorAll('[data-cam]')) b.classList.toggle('on', b.dataset.cam === m);
    };
    const split = on => {
        if (stage.classList.contains('split') === on) return;
        stage.classList.toggle('split', on);
        alt.canvas.hidden = !on;
        R.setFps(alt, on ? 24 : 0);
        alt.follow = names[1];
        mode(st.cam);
        requestAnimationFrame(() => { fit(main); fit(alt); });
    };
    mode(st.cam);
    stage.querySelector('.camc').onclick = e => {
        const b = e.target.closest('button');
        if (!b) return;
        if (b.dataset.cam) { if (b.dataset.cam !== 'both') split(false); mode(b.dataset.cam); }
        if (b.dataset.z === 'in' || b.dataset.z === 'out') for (const v of views) { const f = b.dataset.z === 'in' ? 0.8 : 1.25; v.height = Math.max(-FAR, Math.min(-2.5, v.height * f)); v.back *= f; }
        if (b.dataset.z === 'reset') reset();
    };
    // the game's keys: the arrows (or WASD) turn and tilt the camera while held, as in the client
    const held = new Set();
    let last = 0;
    const spin = t => {
        if (!held.size || st.views[0] !== main) { held.clear(); last = 0; return; }
        const dt = Math.min(0.1, last ? (t - last) / 1000 : 0);
        last = t;
        const turn = (held.has('l') - held.has('r')) * 1100 * dt, tilt = (held.has('d') - held.has('u')) * 500 * dt;
        for (const v of views) { v.turned = true; v.yaw = (((v.yaw + turn) % 2048) + 2048) % 2048; v.pitch = Math.max(-500, Math.min(-130, v.pitch + tilt)); }
        requestAnimationFrame(spin);
    };
    st.camKeys = (e, down) => {
        if (!e) { held.clear(); return; }
        const k = CAM_KEYS[e.key.length === 1 ? e.key.toLowerCase() : e.key];
        if (!k || e.metaKey || e.ctrlKey || e.altKey || /INPUT|SELECT|TEXTAREA/.test(e.target.tagName)) return;
        e.preventDefault();
        if (!down) { held.delete(k); return; }
        if (!held.size) requestAnimationFrame(spin);
        held.add(k);
    };
    for (const v of views) {
        const c = v.canvas;
        let drag = null;
        c.addEventListener('contextmenu', e => e.preventDefault());
        c.addEventListener('mousedown', e => { if (e.button === 1) e.preventDefault(); }); // the middle button turns, as in the game, not the page's autoscroll
        // any button's drag turns and tilts around the fighters (the middle one as in the game); nothing moves it off them
        c.addEventListener('pointerdown', e => { drag = { x: e.clientX, y: e.clientY }; c.setPointerCapture(e.pointerId); });
        c.addEventListener('pointerup', () => { drag = null; });
        c.addEventListener('pointermove', e => {
            if (!drag) return;
            const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
            drag.x = e.clientX; drag.y = e.clientY;
            v.turned = true;
            v.yaw = (((v.yaw - dx * 3) % 2048) + 2048) % 2048;
            v.pitch = Math.max(-500, Math.min(-130, v.pitch + dy * 2));
        });
        c.addEventListener('wheel', e => { e.preventDefault(); const f = Math.exp(e.deltaY * 0.0015); v.height = Math.max(-FAR, Math.min(-2.5, v.height * f)); v.back *= f; }, { passive: false });
        c.addEventListener('dblclick', reset);
    }
    // until it is turned by hand, the camera stands side-on to the two (one left, one right, nobody behind the other's
    // bars and splats), turning the short way round
    const side = (p, q) => {
        if (!p || !q || (p.x === q.x && p.z === q.z)) return;
        for (const v of views) {
            if (v.turned) continue;
            const yaw = ((Math.atan2(-(q.z - p.z), q.x - p.x) * 1024) / Math.PI + 1024 + 2048) % 2048;
            const flip = (yaw + 1024) % 2048, d = y => Math.min(Math.abs(y - v.yaw), 2048 - Math.abs(y - v.yaw));
            v.yaw = d(yaw) <= d(flip) ? yaw : flip;
        }
    };
    return { split, side };
}

function frameHtml(f, title, right) {
    const kit = (n, i) => `<section class="kit"><h3><b style="color:${i ? BLUE : RED}">${esc(n)}</b>${f.plays?.[n] ? `<small>plays ${esc(f.plays[n])}</small>` : ''}</h3><div class="kp" data-k="${i}" data-t="3"></div><div class="kp" data-k="${i}" data-t="4"></div></section>`;
    return `<div class="fxbar"><a href="#fights">‹ Fights</a><b>${title}</b><span class="mut fxwhere"></span><span class="fxright">${right}</span></div>
        <div class="fxg">${kit(f.a, 0)}<section class="mid"><div class="stage"><canvas class="cv"></canvas><canvas class="cv" hidden></canvas>
            <div class="camc"><span class="seg"><button type="button" data-cam="a">Red</button><button type="button" data-cam="both">Both</button><button type="button" data-cam="b">Blue</button></span><button type="button" data-z="in" title="Zoom in">+</button><button type="button" data-z="out" title="Zoom out">−</button><button type="button" data-z="reset" title="Back on the fighters (double-click)">⟲</button></div>
            <div class="hint">arrows, WASD or drag to turn · scroll to zoom</div></div>
            <div class="bars"><div class="side" data-k="0"></div><span class="vs">vs</span><div class="side mir" data-k="1"></div></div><div class="player"></div></section>${kit(f.b, 1)}</div>`;
}
function side(k) {
    if (!k) return '<span class="mut">—</span>';
    const [c, m] = k.hp || [0, 0], p = k.prayer || {}, spec = k.spec ?? 0;
    const on = (p.active || []).join(', ');
    return `<div class="orb" title="Special attack ${spec}%" style="background:conic-gradient(#e0b33a 0 ${spec}%, #2b2416 ${spec}% 100%)"><span>${spec}</span></div>
        <div class="bb"><div class="lab"><span>Hitpoints</span><b>${c} / ${m}</b></div><div class="hpbar ${m && c * 3 <= m ? 'low' : ''}"><i style="width:${m ? (100 * c) / m : 0}%"></i></div>
        <div class="lab"><span>Prayer${on ? ' · ' + esc(on) : ''}</span><b>${p.points ?? 0} / ${p.max ?? 0}</b></div><div class="prbar"><i style="width:${p.max ? (100 * (p.points || 0)) / p.max : 0}%"></i></div></div>`;
}
function drawKits(kits) {
    for (const box of root.querySelectorAll('.kp')) {
        const k = kits[Number(box.dataset.k)], t = Number(box.dataset.t);
        const sig = k ? JSON.stringify(t === 3 ? k.inventory : k.equipment) : '';
        if (box.dataset.sig === sig && box.dataset.tab) continue;
        box.dataset.sig = sig;
        L.kitPanel(box, k, t);
    }
    for (const el of root.querySelectorAll('.bars .side')) el.innerHTML = side(kits[Number(el.dataset.k)]);
}
const fromPanel = d => d && !d.error ? { inventory: d.inventory, equipment: d.equipment, prayer: d.prayer, spec: d.spec, hp: [d.skills?.Hitpoints?.boosted ?? 0, d.skills?.Hitpoints?.level ?? 0] } : null;

function watch(id) {
    dropViews();
    st.watch = id;
    const live = st.data.live.find(x => x.id === id);
    if (live) return watchLive(live);
    const past = st.data.past.find(x => x.id === id);
    if (past?.replay) return replay(past);
    root.innerHTML = `<div class="none">That fight is over${past ? ' and was not recorded' : ' or unknown'}. <a href="#fights">Back to the fights</a></div>`;
}
function stageViews(names, labels) {
    const R = L.renderer();
    const cvs = root.querySelectorAll('.stage canvas');
    const ov = overlay(names, labels);
    const views = [...cvs].map((c, i) => { const v = R.addView(c, { fps: i ? 0 : 30, follow: names[i], overlay: ov, renderDistance: 80 }); st.views.push(v); return v; });
    scale();
    requestAnimationFrame(() => { for (const v of views) fit(v); });
    return { views, cam: camera(root.querySelector('.stage'), views, names) };
}
function watchLive(f) {
    const others = st.data.live.filter(x => x.id !== f.id && worth(x));
    const menu = others.length ? `<select class="others"><option value="">Other fights (${others.length})</option>${others.map(o => `<option value="${esc(o.id)}">${esc(dn(o, o.a))} vs ${esc(dn(o, o.b))}</option>`).join('')}</select>` : '';
    root.innerHTML = `<div class="fx">${frameHtml(f, `<span style="color:${RED}">${esc(dn(f, f.a))}</span> vs <span style="color:${BLUE}">${esc(dn(f, f.b))}</span>`, menu)}</div>`;
    root.querySelector('.others')?.addEventListener('change', e => { if (e.target.value) location.hash = `#fights/${encodeURIComponent(e.target.value)}`; });
    root.querySelector('.player').remove();
    const { cam } = stageViews([f.a, f.b], [dn(f, f.a), dn(f, f.b)]);
    st.kits = {};
    const tick = async () => {
        if (st.watch !== f.id) return;
        const g = st.data.live.find(x => x.id === f.id) || f;
        root.querySelector('.fxwhere').textContent = `${place(g)} · ${clock(Date.now() - g.start)}${st.data.live.some(x => x.id === f.id) ? '' : ' · over'}`;
        const ks = await Promise.all([f.a, f.b].map(n => fetch(`/api/player/panel?name=${encodeURIComponent(n)}`).then(r => r.json()).catch(() => null)));
        if (st.watch !== f.id) return;
        drawKits(ks.map(fromPanel));
        const R = L.renderer(), p = R.position(f.a), q = R.position(f.b);
        if (st.cam === 'both') cam.side(p, q);
        if (st.cam === 'both' && p && q) cam.split(Math.hypot(p.x - q.x, p.z - q.z) > 20 || p.level !== q.level);
        // over: the same two's next fight (a rematch in the ring, the next exhibition), once it starts
        const next = !st.data.live.some(x => x.id === f.id) && st.data.live.find(x => x.id !== f.id && x.start >= f.start && [x.a, x.b].sort().join() === [f.a, f.b].sort().join());
        if (next) { location.hash = `#fights/${encodeURIComponent(next.id)}`; return; }
        st.timer = setTimeout(tick, 1000);
    };
    tick();
}

// ---- a replay ----
const PRE = '▶';
const HEADS = ['Protect From Melee', 'Protect From Missiles', 'Protect From Magic', 'Retribution', 'Smite', 'Redemption'];
function events(frames, kitAt, names) {
    const out = [];
    const potion = n => /\(\d\)$/.test(n || '');
    for (let i = 1; i < frames.length; i++) for (let s = 0; s < 2; s++) {
        const a = kitAt[i - 1][s], b = kitAt[i][s];
        if (!a || !b || a === b) continue;
        const gone = (a.inventory || []).filter(x => !(b.inventory || []).some(y => y.slot === x.slot && y.id === x.id));
        const img = (id, cls = '') => `<img class="gi ${cls}" src="/sprite/${id}.png" alt="">`;
        const food = gone.find(x => !potion(x.name));
        if ((b.food ?? 0) < (a.food ?? 0)) out.push({ i, s, kind: 'eat', icon: img(`item/${food?.id ?? 385}`), text: `ate ${gone.filter(x => !potion(x.name)).map(x => x.name.toLowerCase()).join(' and ') || 'food'} (${a.hp[0]} → ${b.hp[0]} hp)` });
        const drank = gone.filter(x => potion(x.name));
        if (drank.length) out.push({ i, s, kind: 'drink', icon: img(`item/${drank[0].id}`), text: `drank ${drank.map(x => x.name.replace(/\(\d\)$/, '').trim().toLowerCase()).join(' and ')}` });
        const intoMelee = (kitAt[i][1 - s]?.prayer?.active || []).some(p => p.startsWith('Protect From Melee'));
        const wpn = b.equipment?.weapon?.id ?? a.equipment?.weapon?.id;
        if ((b.spec ?? 0) < (a.spec ?? 0)) out.push({ i, s, kind: 'spec', icon: wpn ? `<span class="gi-pair">${img(`item/${wpn}`)}${intoMelee ? img('ui/149', 'sm') : ''}</span>` : '★',
            text: `special attack (${a.spec}% → ${b.spec}%)${intoMelee ? ' into protect melee' : ''}` });
        if (a.equipment?.weapon?.id !== b.equipment?.weapon?.id) out.push({ i, s, kind: 'switch', icon: b.equipment?.weapon ? img(`item/${b.equipment.weapon.id}`) : '▮', text: `switched to ${b.equipment?.weapon?.name || 'nothing'}` });
        const pa = (a.prayer?.active || []).join(','), pb = (b.prayer?.active || []).join(',');
        // the protect prayer as its icon in the prayer book (149 melee, 148 missiles, 147 magic), the star struck when off
        const prot = { 'Protect From Melee': 149, 'Protect From Missiles': 148, 'Protect From Magic': 147 }[(b.prayer?.active || []).find(p => p.startsWith('Protect')) ?? ''];
        if (pa !== pb) out.push({ i, s, kind: 'pray', icon: !pb ? `<span class="gi-x">${img('ui/902')}</span>` : img(`ui/${prot ?? 902}`, prot ? 'lit' : ''), text: pb ? `prayers: ${pb.replace(/,/g, ', ')}` : 'prayers off' });
        if (b.hp?.[0] === 0 && a.hp?.[0] > 0) out.push({ i, s, kind: 'dead', icon: img('item/964'), text: 'died' });
    }
    return out;
}
// one mark a fighter a tick, the most telling first (a prayer flick every tick would bury the rest); its tooltip has all
const RANK = ['dead', 'spec', 'switch', 'eat', 'drink', 'pray'];
// and marks nearer each other than a chip's width ([gap] ticks) fold into the earlier one
function marks(evs, gap) {
    const out = [], last = [null, null];
    for (const e of [...evs].sort((x, y) => x.i - y.i)) {
        const g = last[e.s];
        if (g && e.i - g[0].i < gap) g.push(e);
        else { last[e.s] = [e]; out.push(last[e.s]); }
    }
    return out.map(g => [...g].sort((x, y) => RANK.indexOf(x.kind) - RANK.indexOf(y.kind) || x.i - y.i));
}
const MARK = { eat: '●', drink: '◆', spec: '★', switch: '▮', pray: '✚', dead: '✕' };
async function replay(f) {
    root.innerHTML = `<div class="none">Loading the replay…</div>`;
    let body;
    try { body = await (await fetch(`/api/fights/replay?id=${encodeURIComponent(f.id)}`)).json(); } catch { body = null; }
    if (st.watch !== f.id) return;
    if (!body?.frames?.length) { root.innerHTML = `<div class="none">${esc(body?.error || 'That replay could not be read.')} <a href="#fights">Back to the fights</a></div>`; return; }
    const frames = body.frames, names = [f.a, f.b], pre = names.map(n => PRE + n);
    const kitAt = [];
    let cur = [null, null];
    for (const fr of frames) { cur = names.map((n, s) => fr.k?.[n] || cur[s]); kitAt.push(cur); }
    const evs = events(frames, kitAt, names);
    const again = f.plays?.[f.a] && f.plays?.[f.b] && st.run ? `<button type="button" class="btn" data-again>Fight this again</button>` : '';
    const loser = f.winner ? (f.winner === f.a ? f.b : f.a) : null;
    root.innerHTML = `<div class="fx">${frameHtml(f, `Replay: <span style="color:${RED}">${esc(dn(f, f.a))}</span> vs <span style="color:${BLUE}">${esc(dn(f, f.b))}</span>`, `${again}<button type="button" class="btn" data-copy>Copy link</button>`)}</div>`;
    root.querySelector('.fxwhere').textContent = `${hhmm(f.end)} · ${place(f)} · ${f.winner ? `${dn(f, f.winner)} won${f.left?.[f.winner] != null ? `, ${f.left[f.winner]} hp left` : ''}` : 'broke off'}${loser && (f.marks || []).length ? ' · ' + f.marks.join(' · ') : ''}`;
    root.querySelector('[data-again]')?.addEventListener('click', () => ask(f.plays[f.a], f.plays[f.b], 1).then(() => { location.hash = '#fights'; }));
    root.querySelector('[data-copy]').onclick = e => { navigator.clipboard?.writeText(location.href); e.target.textContent = 'Copied'; };
    const n = frames.length;
    const pct = i => (100 * i) / Math.max(1, n - 1);
    root.querySelector('.player').innerHTML = `<div class="ctl"><button type="button" class="play" title="Play / pause (space)">▶</button><button type="button" class="btn" data-step="-1" title="A tick back (,)">‹ tick</button><button type="button" class="btn" data-step="1" title="A tick on (.)">tick ›</button><span class="pos"></span>
        <span class="seg speed">${[0.25, 0.5, 1, 2].map(x => `<button type="button" data-x="${x}" class="${x === 1 ? 'on' : ''}">${x === 0.25 ? '¼' : x === 0.5 ? '½' : x}×</button>`).join('')}</span></div>
        <div class="tl"><div class="done"></div>${marks(evs, (26 * (n - 1)) / Math.max(200, root.querySelector('.fxg .mid')?.clientWidth || 560)).map(g => { const at = Math.min(...g.map(e => e.i)); return `<button type="button" class="ev ${g[0].s ? 'b' : 'a'} ${g[0].kind}" style="left:${pct(at)}%" data-i="${at}" title="${esc(dn(f, names[g[0].s]))}: ${esc(g.map(e => `tick ${e.i} ${e.text}`).join('; '))}">${g[0].icon || MARK[g[0].kind]}</button>`; }).join('')}</div>
        <div class="note"></div>
        <div class="legend mut">each mark is what was eaten, drunk, worn, specced with or prayed · <span style="color:${RED}">red</span> above, <span style="color:${BLUE}">blue</span> below</div>`;
    const { views, cam } = stageViews(pre, [dn(f, f.a), dn(f, f.b)]);
    for (const v of views) v.only = new Set(pre);
    const rp = st.replay = { names: pre, i: 0, playing: false, speed: 1 };
    const R = L.renderer();
    const note = root.querySelector('.note'), done = root.querySelector('.tl .done'), pos = root.querySelector('.ctl .pos'), play = root.querySelector('.ctl .play');
    const show = i => {
        rp.i = Math.max(0, Math.min(n - 1, i));
        const fr = frames[rp.i];
        // a replay from before the frames carried the overhead prayer: the one its kit has on
        const head = e => { const h = e.head ?? HEADS.findIndex(h => (kitAt[rp.i][e.n === f.a ? 0 : 1]?.prayer?.active || []).includes(h)); return h < 0 ? undefined : h; };
        R.put(fr.e.filter(Boolean).map(e => ({ ...e, n: PRE + e.n, target: e.target ? pre[e.n === f.a ? 1 : 0] : null, chat: undefined, head: head(e) })), st.tickMs / rp.speed);
        const at = n => fr.e.find(e => e && e.n === n);
        if (st.cam === 'both') cam.side(...[f.a, f.b].map(n => at(n) && { x: at(n).x, z: at(n).y }));
        drawKits(kitAt[rp.i]);
        done.style.width = pct(rp.i) + '%';
        pos.innerHTML = `tick <b>${rp.i}</b> / ${n - 1} · ${clock(rp.i * st.tickMs)}`;
        // the last three things done up to this tick, under the view (not over the fight); the older ones faded
        const recent = evs.filter(e => e.i <= rp.i).slice(-3);
        note.innerHTML = recent.map(e => `<p class="${e.i > rp.i - 4 ? '' : 'old'}"><b style="color:${e.s ? BLUE : RED}">${esc(dn(f, names[e.s]))}</b> ${esc(e.text)}</p>`).join('');
    };
    const run = () => {
        clearTimeout(st.timer);
        if (!rp.playing || st.replay !== rp) return;
        if (rp.i >= n - 1) { rp.playing = false; play.textContent = '▶'; return; }
        show(rp.i + 1);
        st.timer = setTimeout(run, st.tickMs / rp.speed);
    };
    const toggle = () => { rp.playing = !rp.playing; play.textContent = rp.playing ? '❚❚' : '▶'; if (rp.playing && rp.i >= n - 1) show(0); run(); };
    play.onclick = toggle;
    for (const b of root.querySelectorAll('[data-step]')) b.onclick = () => { rp.playing = false; play.textContent = '▶'; show(rp.i + Number(b.dataset.step)); };
    root.querySelector('.speed').onclick = e => { const b = e.target.closest('[data-x]'); if (!b) return; rp.speed = Number(b.dataset.x); for (const x of root.querySelectorAll('.speed button')) x.classList.toggle('on', x === b); };
    const tl = root.querySelector('.tl');
    tl.onclick = e => {
        const ev = e.target.closest('[data-i]');
        if (ev) { show(Number(ev.dataset.i)); return; }
        const r = tl.getBoundingClientRect();
        show(Math.round(((e.clientX - r.left) / r.width) * (n - 1)));
    };
    rp.keys = e => {
        if (st.replay !== rp || e.target.tagName === 'INPUT' || e.target.tagName === 'SELECT') return;
        if (e.key === ' ') { e.preventDefault(); toggle(); }
        else if (e.key === '.') show(rp.i + 1);
        else if (e.key === ',') show(rp.i - 1);
    };
    show(0);
    requestAnimationFrame(scale); // the controls under the view are in: the view's height again
    // the scene loads, then the arena's countdown (said before the recording's first tick) over both, then the fight
    const COUNT = f.kind === 'duel' ? ['3', '2', '1', 'FIGHT!'] : [];
    COUNT.forEach((c, k) => setTimeout(() => { if (st.replay === rp && !rp.playing && rp.i === 0) R.put(frames[0].e.filter(Boolean).map(e => ({ ...e, n: PRE + e.n, target: null, anim: undefined, hits: undefined, gfx: undefined, chat: c })), st.tickMs); }, 800 + k * 600));
    setTimeout(() => { if (st.replay === rp && !rp.playing && rp.i === 0) { rp.playing = true; play.textContent = '❚❚'; run(); } }, 800 + COUNT.length * 600);
}
addEventListener('keydown', e => st.replay?.keys?.(e));

// ---- the data, the count in the app bar, the crossed swords on tiles ----
async function poll(full = false) {
    try { st.data = await (await fetch(sec.hidden && !full ? '/api/fights?lite=1' : '/api/fights?days=7')).json(); } catch { return; }
    const n = document.getElementById('fightcount');
    const shown = st.data.live.filter(f => L.who.shows(f) && L.who.of(f).some(k => k && k !== 'bot')).length;
    n.hidden = !shown;
    n.textContent = String(shown);
    const fighting = new Set(st.data.live.flatMap(f => [f.a, f.b]));
    for (const [name, t] of L.tiles) t.classList.toggle('pvp', fighting.has(name));
    if (sec.hidden || st.watch) return;
    await queue();
    home();
}
setInterval(poll, 3000);
poll();
fetch('/api/world').then(r => r.json()).then(w => { if (w.tickMs) st.tickMs = w.tickMs; }).catch(() => {});
L.viewHooks.fights = {
    async show(arg) {
        if (!st.records) try { st.records = (await (await fetch('/api/hiscores/grid')).json()).rows; } catch { st.records = []; }
        if (!st.run) await entrants();
        const [head, a, b] = (arg || '').split('/').map(decodeURIComponent);
        st.only = head.startsWith('@') ? head.slice(1) : null;
        if (head === 'new') { st.newOpen = true; if (a && b) st.pick = [a, b]; }
        arg = st.only || head === 'new' ? '' : arg;
        st.watch = arg ? decodeURIComponent(arg) : null;
        await poll(true); // the full data: the light poll's (while the view was hidden) has no past fights and no clocks
        if (arg) { const go = () => { if (!L.renderer() || !L.ifacesReady()) { setTimeout(go, 300); return; } watch(decodeURIComponent(arg)); }; go(); }
        else { dropViews(); await queue(); home(); }
    },
    hide() { st.watch = null; dropViews(); },
};
})();
