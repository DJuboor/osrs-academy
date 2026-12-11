// academy: the arena (#arena), two views drawn by runs.js and the pages this file keeps:
//   Standings (#arena)       runs.js: who is best on each track and on the live world; the fights (fights.js) open from it
//   Training (#arena/runs)   runs.js: how the runs are going; a run opens from its row
//   A run (#arena/<run>)     a run of the unified trainer is runs.js's page. A duel run of the older trainer
//                            (rl/rs_rl/duel.py trains it, rl/rs_rl/arena.py rates its checkpoints and fights the matches
//                            asked for) keeps its four tabs here. Progress: win rates against the scripted baseline, past
//                            versions and itself, fight length, what it has left when it wins, its habits. Checkpoints:
//                            each one and the baseline rated against each other (baseline 1000); pick two and press Fight
//                            for a real friendly duel at the live world's Duel Arena. Reel: the fights the trainer kept, a
//                            few a chapter. Matches: the fights asked for, the newest first.
// A fight (#arena/<run>/reel/<id> or /match/<id>) plays back tick by tick: both fighters' hitpoints, prayer, weapon, spec
// and supplies, the hitsplats as they land, a timeline of both hitpoint lines with every eat, spec and switch marked.
// Data: /api/arena/runs, /api/arena/file/<run>/<file> (platform/live/Arena.kt), POST /api/arena/match.
(() => {
const L = window.academy;
const esc = L.esc;
const sec = document.querySelector('.view[data-view="arena"]');
sec.innerHTML = `<div class="av"></div>`;
const root = sec.querySelector('.av');
const tools = document.getElementById('viewtools');
const R = window.academyRuns;
const st = { runs: [], run: L.load('academy.arena.run', ''), tab: 'progress', metrics: [], behaviour: [], ladder: null, reel: null, matches: [], flag: '', timer: 0, play: null };
// the pure build's gear sets (Duel.kt PURE): 1 the whip set, 2 the dragon dagger; its food and combo food
const WEAPON = { 1: 4151, 2: 5698 }, FOOD = 385, COMBO = 3144;
const PRAY = ['', 'Melee', 'Missiles', 'Magic'];
const KIND = { self: 'itself', past: 'a past version', baseline: 'the scripted baseline', match: 'a match' };
const COLORS = { baseline: 'var(--warn)', past: 'var(--accent)', self: 'var(--text-3)', a: '#f2555a', b: '#5aa8f2' };
const get = async (f, as = 'json') => { const r = await fetch(`/api/arena/file/${encodeURIComponent(st.run)}/${f}`, { cache: 'no-store' }); if (!r.ok) return null; return as === 'json' ? r.json() : r.text(); };
const pct = v => v == null ? '—' : `${Math.round(100 * v)}%`;
const jsonl = t => (t || '').split('\n').filter(Boolean).map(l => { try { return JSON.parse(l); } catch { return null; } }).filter(Boolean);

// ---- charts: plain SVG, hover reads the nearest point ----
function chart(series, { y0 = 0, y1 = null, fmt = v => v.toFixed(2), h = 150, label = '' } = {}) {
    const pts = series.flatMap(s => s.pts);
    if (!pts.length) return `<div class="ach none">No data yet.</div>`;
    const W = 520, H = h, P = { l: 38, r: 10, t: 10, b: 20 };
    const xs = pts.map(p => p[0]), x0 = Math.min(...xs), x1 = Math.max(...xs) || 1;
    const top = y1 ?? (Math.max(...pts.map(p => p[1])) * 1.05 || 1);
    const X = x => P.l + ((x - x0) / Math.max(1, x1 - x0)) * (W - P.l - P.r), Y = y => H - P.b - ((y - y0) / Math.max(1e-9, top - y0)) * (H - P.t - P.b);
    const grid = [0, 0.25, 0.5, 0.75, 1].map(f => { const v = y0 + f * (top - y0); return `<line x1="${P.l}" x2="${W - P.r}" y1="${Y(v)}" y2="${Y(v)}" class="g"/><text x="${P.l - 5}" y="${Y(v) + 4}" class="yl">${esc(fmt(v))}</text>`; }).join('');
    const lines = series.map(s => `<polyline fill="none" stroke="${s.color}" stroke-width="1.6" points="${s.pts.map(p => `${X(p[0]).toFixed(1)},${Y(p[1]).toFixed(1)}`).join(' ')}"/>`).join('');
    const legend = series.map(s => `<span><i style="background:${s.color}"></i>${esc(s.name)}</span>`).join('');
    const data = esc(JSON.stringify(series.map(s => ({ n: s.name, p: s.pts }))));
    return `<figure class="ach" data-s="${data}" data-x0="${x0}" data-x1="${x1}" data-l="${P.l}" data-r="${P.r}" data-w="${W}"><figcaption>${esc(label)}<span class="lg">${legend}</span></figcaption>
        <svg viewBox="0 0 ${W} ${H}" preserveAspectRatio="none">${grid}${lines}<text x="${P.l}" y="${H - 4}" class="yl" text-anchor="start">u${x0}</text><text x="${W - P.r}" y="${H - 4}" class="yl" text-anchor="end">u${x1}</text><line class="cur" y1="${P.t}" y2="${H - P.b}" x1="0" x2="0" visibility="hidden"/></svg><div class="tip" hidden></div></figure>`;
}
root.addEventListener('mousemove', e => {
    const f = e.target.closest('.ach[data-s]');
    if (!f) return;
    const r = f.querySelector('svg').getBoundingClientRect(), W = +f.dataset.w, l = +f.dataset.l, rr = +f.dataset.r;
    const fx = ((e.clientX - r.left) / r.width) * W;
    const x = +f.dataset.x0 + ((fx - l) / (W - l - rr)) * (+f.dataset.x1 - +f.dataset.x0);
    const ss = JSON.parse(f.dataset.s);
    const rows = ss.map(s => { const p = s.p.reduce((a, b) => Math.abs(b[0] - x) < Math.abs(a[0] - x) ? b : a, s.p[0]); return p ? `${esc(s.n)} <b>${typeof p[1] === 'number' ? (Math.abs(p[1]) < 2 ? p[1].toFixed(3) : Math.round(p[1])) : p[1]}</b> <small>u${p[0]}</small>` : ''; });
    const tip = f.querySelector('.tip'); tip.hidden = false; tip.innerHTML = rows.join('<br>');
    tip.style.left = `${Math.min(r.width - 150, e.clientX - r.left + 10)}px`;
    const cur = f.querySelector('.cur'); cur.setAttribute('x1', fx); cur.setAttribute('x2', fx); cur.setAttribute('visibility', 'visible');
});
root.addEventListener('mouseleave', e => { const f = e.target.closest?.('.ach'); if (!f) return; f.querySelector('.tip').hidden = true; f.querySelector('.cur')?.setAttribute('visibility', 'hidden'); }, true);

// ---- progress ----
function progress() {
    const m = st.metrics;
    if (!m.length) return `<div class="none">This run has not logged an update yet.</div>`;
    const last = m[m.length - 1];
    const s = k => m.filter(r => r[k]).map(r => [r.update, r[k].win]);
    const tiles = [['Updates', last.update], ['Steps/s', last.steps_per_s?.toLocaleString()], ['Beats the baseline', pct(last.baseline?.win)], ['Beats past versions', pct(last.past?.win)],
        ['Fight length', last.self ? `${last.self.steps} ticks` : '—'], ['Left on a win', pct(last.past?.left_on_win)]].map(([k, v]) => `<div class="tile"><small>${k}</small><b>${v ?? '—'}</b></div>`).join('');
    const b = st.behaviour;
    const bs = (k, name, color) => ({ name, color, pts: b.filter(r => r[k] != null).map(r => [r.update, r[k]]) });
    return `<div class="tiles">${tiles}</div>
        <div class="charts">
        ${chart([{ name: 'vs baseline', color: COLORS.baseline, pts: s('baseline') }, { name: 'vs past versions', color: COLORS.past, pts: s('past') }, { name: 'vs itself', color: COLORS.self, pts: s('self') }], { y1: 1, fmt: v => pct(v), label: 'Win rate (last 200 fights of each kind)' })}
        ${chart([{ name: 'vs baseline', color: COLORS.baseline, pts: m.filter(r => r.baseline).map(r => [r.update, r.baseline.steps]) }, { name: 'vs itself', color: COLORS.self, pts: m.filter(r => r.self).map(r => [r.update, r.self.steps]) }], { fmt: v => Math.round(v), label: 'Fight length (ticks)' })}
        ${chart([{ name: 'vs past versions', color: COLORS.past, pts: m.filter(r => r.past).map(r => [r.update, r.past.left_on_win]) }, { name: 'vs baseline', color: COLORS.baseline, pts: m.filter(r => r.baseline).map(r => [r.update, r.baseline.left_on_win]) }], { y1: 1, fmt: v => pct(v), label: 'What a win leaves (hitpoints, food, prayer, doses)' })}
        ${chart([{ name: 'entropy', color: 'var(--pm)', pts: m.filter(r => r.ent != null).map(r => [r.update, r.ent]) }], { label: 'Policy entropy (how much it still explores)' })}
        ${chart([bs('eat_hp', 'hitpoints when it eats', COLORS.a), bs('spec_opp_hp', "opponent's hitpoints when it specs", COLORS.b)], { y1: 1, fmt: v => pct(v), label: 'Habits: when it eats and when it specs' })}
        ${chart([bs('combo_share', 'eats that are combo eats', 'var(--ok)'), bs('protect_uptime', 'protect prayer up', 'var(--accent)'), bs('boost_uptime', 'boosts up', 'var(--gold)'), bs('idle_share', 'ticks doing nothing', 'var(--text-3)')], { y1: 1, fmt: v => pct(v), label: 'Habits: combo eats, prayer, idling' })}
        </div>`;
}

// ---- ladder ----
function ladder() {
    const d = st.ladder;
    if (!d) return `<div class="none">No ladder yet: the arena service rates the checkpoints as they land (every 50 updates).</div>`;
    const rows = [...d.entrants].sort((a, b) => b.elo - a.elo);
    const opts = sel => rows.map(r => `<option ${r.name === sel ? 'selected' : ''}>${esc(r.name)}</option>`).join('');
    const best = rows[0]?.name, base = 'baseline';
    const curve = chart([{ name: 'rating', color: 'var(--accent)', pts: d.entrants.filter(r => /^u\d/.test(r.name)).sort((a, b) => a.update - b.update).map(r => [r.update, r.elo]) },
        { name: 'baseline', color: COLORS.baseline, pts: d.entrants.filter(r => /^u\d/.test(r.name)).sort((a, b) => a.update - b.update).map(r => [r.update, 1000]) }], { y0: Math.min(800, ...rows.map(r => r.elo)) - 20, fmt: v => Math.round(v), label: 'Rating by checkpoint (baseline 1000)' });
    return `<form class="fightform"><b>Fight</b><select name="a">${opts(best)}</select><span>vs</span><select name="b">${opts(base)}</select><button class="btn go" type="submit">Fight at the Duel Arena</button><small>a real friendly duel on this world: watch it in the game from Matches or the Fights tab</small></form>
        <p class="mut">Between the fights asked for here, the two best rated fight exhibitions at the Duel Arena (the ratings pick them each time). The best also stands in the lobby as <b>rl_champ</b>: use Challenge on it in the game for a friendly melee duel (it fights the arena's bots while nobody asks). Every fight shows under Matches, with its link into the game.</p>
        <div class="charts one">${curve}</div>
        <table class="ftab"><thead><tr><th>#</th><th>Entrant</th><th>Rating</th><th>Games</th><th>Won</th><th>Lost</th><th>Win rate</th><th title="eats a fight">Eats</th><th title="specs a fight">Specs</th><th title="hits taken under a protection prayer">Protected</th><th title="food left when it died">Food at death</th></tr></thead><tbody>${rows.map((r, i) => { const b = r.behaviour || {}; const v = x => x == null ? '<span class="mut">–</span>' : x; return `<tr><td>${i + 1}</td><td><b>${esc(r.name)}</b>${r.name === 'baseline' ? ' <small class="mut">scripted</small>' : /^x\d/.test(r.name) ? ' <small class="mut">exploiter</small>' : ''}</td><td>${Math.round(r.elo)}</td><td>${r.games}</td><td>${r.wins}</td><td>${r.losses}</td><td>${pct(r.wins / Math.max(1, r.wins + r.losses))}</td><td>${v(b.eats)}</td><td>${v(b.specs)}</td><td>${b.protected == null ? v(null) : pct(b.protected)}</td><td>${v(b.food_at_death)}</td></tr>`; }).join('')}</tbody></table>
        <small class="mut">Rated ${L.ago ? L.ago(d.updated * 1000) : new Date(d.updated * 1000).toLocaleString()} from ${rows.reduce((n, r) => n + r.games, 0) / 2} ladder fights.</small>`;
}
async function ask(a, b) {
    const r = await fetch('/api/arena/match', { method: 'POST', body: JSON.stringify({ run: st.run, a, b }) });
    const j = await r.json();
    if (!r.ok) return alert(j.error || 'The match was not queued.');
    location.hash = `#arena/${encodeURIComponent(st.run)}/matches`;
}

// ---- reel and matches ----
function reel() {
    const d = st.reel;
    if (!d?.fights?.length) return `<div class="none">No fights kept yet: the trainer keeps a few every 25 updates.</div>`;
    const flags = d.flags || {};
    const shown = d.fights.filter(f => !st.flag || f.why.includes(st.flag) || (st.flag === 'sample' && f.why.some(w => w.startsWith('sample:')))).slice().reverse();
    const chips = [['', 'all'], ...Object.keys(flags).map(k => [k, k.replace(/_/g, ' ')]), ['sample', 'samples']].map(([k, t]) => `<button type="button" class="chip ${st.flag === k ? 'on' : ''}" data-flag="${k}" title="${esc(flags[k] || '')}">${esc(t)}</button>`).join('');
    return `<div class="chips">${chips}</div>${st.flag && flags[st.flag] ? `<p class="mut">${esc(flags[st.flag])}</p>` : ''}
        <table class="ftab"><thead><tr><th>Update</th><th>Against</th><th>Marked</th><th>Winner</th><th>Ticks</th><th>Winner kept</th><th>Critic said / got</th><th></th></tr></thead><tbody>
        ${shown.map(f => `<tr><td>u${f.update}</td><td>${esc(f.opponent === 'self' ? 'itself' : f.opponent)}</td><td>${f.why.map(w => `<span class="tag" title="${esc(flags[w] || w)}">${esc(w.replace('sample:', 'sample · ').replace(/_/g, ' '))}</span>`).join('')}</td>
        <td>${f.winner === 'a' ? `<b class="red">red</b> <small class="mut">learner</small>` : f.winner === 'b' ? `<b class="blue">blue</b> <small class="mut">${esc(f.opponent === 'self' ? 'learner' : f.opponent)}</small>` : '<span class="mut">nobody</span>'}</td><td>${f.ticks}</td><td>${f.winner ? pct(f.left) : '—'}</td><td>${f.value0.toFixed(2)} / ${f.return.toFixed(2)}</td>
        <td><a class="btn" href="#arena/${encodeURIComponent(st.run)}/reel/${encodeURIComponent(f.id)}">Watch</a></td></tr>`).join('')}</tbody></table>`;
}
function inGame(m) {
    // the fight the orb's Fights view tracks for this match's two characters: its in-game watch, live or replayed on the map
    const live = st.fights?.live?.find(f => m.players?.includes(f.a) && m.players?.includes(f.b));
    if (live) return `<a class="btn go" href="#fights/${encodeURIComponent(live.id)}">Watch in game</a>`;
    const past = st.fights?.past?.find(f => m.players?.includes(f.a) && m.players?.includes(f.b) && f.start >= (m.started || 0) * 1000 - 60000);
    return past ? `<a class="btn" href="#map/@${past.start}">Replay on the map</a>` : '';
}
function matches() {
    if (!st.matches.length) return `<div class="none">No matches yet: pick two entrants on the Ladder and press Fight.</div>`;
    return `<table class="ftab"><thead><tr><th>Asked</th><th>Red</th><th>Blue</th><th>State</th><th>Winner</th><th>Ticks</th><th></th></tr></thead><tbody>
        ${st.matches.slice().reverse().map(m => `<tr><td>${new Date(m.started * 1000 || +m.id.slice(1)).toLocaleString([], { weekday: 'short', hour: '2-digit', minute: '2-digit', hour12: false })}</td><td><b>${esc(m.a)}</b></td><td><b>${esc(m.b)}</b></td>
        <td>${m.kind && m.kind !== 'match' ? `<span class="tag">${esc(m.kind)}</span>` : ''}${m.status === 'live' ? '<span class="live-dot"></span>live' : esc(m.status)}${m.error ? ` <small class="mut">${esc(m.error)}</small>` : ''}</td><td>${m.winner === 'a' ? esc(m.a) : m.winner === 'b' ? esc(m.b) : '—'}</td><td>${m.ticks_n ?? ''}</td>
        <td>${inGame(m)} <a class="btn" href="#arena/${encodeURIComponent(st.run)}/match/${encodeURIComponent(m.id)}">Timeline</a></td></tr>`).join('')}</tbody></table>`;
}

// ---- one fight ----
function fighter(name, s, hits, act, side, max) {
    const [hp, prayer, spec, set, protect, boost, attacking, food, combo, d1, d2, d3] = s;
    const p = Math.max(0, Math.min(100, (100 * hp) / max));
    const splats = (hits || []).map((h, i) => `<span class="splat ${h ? 'hit' : 'miss'}" style="--i:${i}">${h}</span>`).join('');
    const did = [];
    if (act) {
        if (act[2]) did.push(act[2] === 2 ? 'wields the dagger' : 'wields the whip');
        if (act[3]) did.push(['', 'eats a shark', 'eats a karambwan', 'combo eats (shark + karambwan)'][act[3]]);
        if (act[4]) did.push(['', 'super attack', 'super strength', 'prayer potion'][act[4]]);
        if (act[1]) did.push('spec bar on');
        if (act[5] > 1) did.push(`prays ${PRAY[act[5] - 1].toLowerCase()}`); else if (act[5] === 1) did.push('prayer off');
    }
    return `<div class="fighter ${side} ${hp <= 0 ? 'down' : ''}"><div class="fh"><b>${esc(name)}</b>${attacking ? '<span class="tag">attacking</span>' : ''}</div>
        <div class="stage"><img class="wep" src="/sprite/item/${WEAPON[set] || 4151}.png" alt=""><div class="ovh">${protect ? `<span class="pr">${PRAY[protect]}</span>` : ''}${boost ? '<span class="pr bo">boosts</span>' : ''}</div><div class="splats">${splats}</div></div>
        <div class="bar hp"><i style="width:${p}%"></i><span>${hp} / ${max}</span></div>
        <div class="bar sp"><i style="width:${spec}%"></i><span>spec ${spec}%</span></div>
        <div class="bar pp"><i style="width:${(100 * prayer) / 52}%"></i><span>prayer ${prayer}</span></div>
        <div class="sup"><span><img src="/sprite/item/${FOOD}.png" alt="">${food}</span><span><img src="/sprite/item/${COMBO}.png" alt="">${combo}</span><span class="mut">doses</span><span>attack ${d1}</span><span>strength ${d2}</span><span>prayer ${d3}</span></div>
        <div class="did">${did.map(esc).join(' · ') || '&nbsp;'}</div></div>`;
}
function timeline(f, at) {
    const T = f.ticks.length, W = 1000, H = 90;
    if (!T) return '';
    const X = t => (t / Math.max(1, T - 1)) * W, Y = hp => H - 8 - (hp / 99) * (H - 16);
    const line = side => `<polyline fill="none" stroke="${COLORS[side ? 'b' : 'a']}" stroke-width="2" points="${f.ticks.map((r, t) => `${X(t).toFixed(1)},${Y(r[side][0]).toFixed(1)}`).join(' ')}"/>`;
    const marks = [];
    f.ticks.forEach((r, t) => { for (const side of [0, 1]) { const a = r[4 + side]; if (!a) continue;
        const y = side ? H - 2 : 6, c = COLORS[side ? 'b' : 'a'];
        if (a[1]) marks.push(`<text x="${X(t)}" y="${y}" fill="${c}" class="mk" title="spec">★</text>`);
        if (a[3]) marks.push(`<circle cx="${X(t)}" cy="${y - 3}" r="${a[3] === 3 ? 3.5 : 2.2}" fill="${c}" opacity=".8"/>`);
        if (a[2]) marks.push(`<rect x="${X(t) - 2}" y="${y - 6}" width="4" height="6" fill="${c}"/>`);
    } });
    return `<svg class="tl" viewBox="0 0 ${W} ${H}" preserveAspectRatio="none">${line(0)}${line(1)}${marks.join('')}<line x1="${X(at)}" x2="${X(at)}" y1="0" y2="${H}" class="cur"/></svg>
        <div class="tll"><span><i style="background:${COLORS.a}"></i>red hitpoints</span><span><i style="background:${COLORS.b}"></i>blue hitpoints</span><span>● eat (big: combo) · ▮ switch · ★ spec</span></div>`;
}
async function watch(kind, id) {
    clearInterval(st.timer);
    const file = kind === 'reel' ? `reel/${id}.json` : `matches/${id}.json`;
    let f = await get(file);
    if (!f) { root.innerHTML = `<div class="none">That fight is not kept any more.</div>`; return; }
    const red = kind === 'reel' ? `learner u${f.update}` : f.a, blue = kind === 'reel' ? (f.opponent === 'self' ? `learner u${f.update}` : f.opponent) : f.b;
    const corner = (side, name) => `<span class="${side === 'a' ? 'red' : 'blue'}">${side === 'a' ? 'Red' : 'Blue'}</span> ${esc(name)}`;
    const p = st.play = { t: 0, playing: true, speed: 1, follow: f.status === 'live' };
    const draw = () => {
        if (st.play !== p) return;
        const T = f.ticks.length, at = Math.min(p.t, Math.max(0, T - 1)), r = f.ticks[at];
        const end = f.status === 'live' ? '<span class="live-dot"></span>live' : f.winner === 'a' ? `${esc(red)} wins` : f.winner === 'b' ? `${esc(blue)} wins` : f.ticks.length && f.ticks[T - 1][0][0] <= 0 && f.ticks[T - 1][1][0] <= 0 ? 'both died' : 'nobody died';
        root.innerHTML = `<div class="fhd"><a class="btn" href="#arena/${encodeURIComponent(st.run)}/${kind === 'reel' ? 'reel' : 'matches'}">‹ Back</a><h2>${corner('a', red)} <span class="mut">vs</span> ${corner('b', blue)}</h2>
            ${kind === 'reel' ? f.why.map(w => `<span class="tag">${esc(w.replace(/_/g, ' '))}</span>`).join('') : `<span class="tag">${esc(f.world)} world</span>`}<span class="res">${end}</span></div>
            ${r ? `<div class="ring">${fighter(red, r[0], r[2], r[4], 'a', 90)}<div class="mid"><b>${at + 1}</b><small>/ ${T} ticks</small><small>${((at + 1) * 0.6).toFixed(1)} s at 600 ms</small></div>${fighter(blue, r[1], r[3], r[5], 'b', 90)}</div>` : '<div class="none">Waiting for the first tick…</div>'}
            ${timeline(f, at)}
            <div class="ctl"><button class="btn" data-c="play">${p.playing ? 'Pause' : 'Play'}</button><button class="btn" data-c="back">−10</button><button class="btn" data-c="fwd">+10</button>
            <input type="range" min="0" max="${Math.max(0, T - 1)}" value="${at}" class="fscrub"><span class="seg">${[1, 2, 4, 8].map(s => `<button data-s="${s}" class="${p.speed === s ? 'on' : ''}">${s}×</button>`).join('')}</span></div>`;
        root.querySelector('.fscrub').oninput = e => { p.t = +e.target.value; p.playing = false; p.follow = false; draw(); };
        root.querySelector('.ctl').onclick = e => { const b = e.target.closest('button'); if (!b) return;
            if (b.dataset.s) p.speed = +b.dataset.s; else if (b.dataset.c === 'play') { p.playing = !p.playing; if (p.t >= f.ticks.length - 1) p.t = 0; }
            else p.t = Math.max(0, Math.min(f.ticks.length - 1, p.t + (b.dataset.c === 'fwd' ? 10 : -10)));
            draw(); };
    };
    let last = performance.now();
    const loop = now => {
        if (st.play !== p) return;
        if (p.playing && now - last > 600 / p.speed) { last = now; if (p.t < f.ticks.length - 1) { p.t++; draw(); } else if (f.status !== 'live') { p.playing = false; draw(); } }
        requestAnimationFrame(loop);
    };
    draw(); requestAnimationFrame(loop);
    if (f.status === 'live') st.timer = setInterval(async () => {
        const g = await get(file);
        if (!g || st.play !== p) return;
        f = g;
        if (p.follow) p.t = f.ticks.length - 1;
        if (f.status !== 'live') clearInterval(st.timer);
        draw();
    }, 1000);
}

// ---- the shell ----
async function load(tab) {
    if (!st.run) return;
    if (tab === 'progress') { st.metrics = jsonl(await get('metrics.jsonl', 'text')); st.behaviour = jsonl(await get('behaviour.jsonl', 'text')); }
    if (tab === 'ladder') st.ladder = await get('ladder.json');
    if (tab === 'reel') st.reel = await get('reel/index.json');
    if (tab === 'matches') {
        st.matches = (await get('matches/index.json')) || [];
        try { st.fights = await (await fetch('/api/fights?days=1', { cache: 'no-store' })).json(); } catch { st.fights = null; }
    }
}
function frame(body) {
    const tabs = [['progress', 'Progress'], ['ladder', 'Checkpoints'], ['reel', 'Reel'], ['matches', 'Matches']].map(([k, t]) => `<a class="${st.tab === k ? 'on' : ''}" href="#arena/${encodeURIComponent(st.run)}/${k}">${t}</a>`).join('');
    const run = st.runs.find(r => r.name === st.run);
    root.innerHTML = `<nav class="crumb"><a href="#arena/runs">Training</a><i>›</i><b>${esc(run?.label || st.run)}</b><code>${esc(st.run)}</code></nav><nav class="atabs">${tabs}</nav><div class="abody">${body}</div>`;
}
async function show(rest) {
    clearInterval(st.timer); st.play = null;
    try { st.runs = await (await fetch('/api/arena/runs', { cache: 'no-store' })).json(); } catch { st.runs = []; }
    const [run, tab, id] = rest.split('/').map(decodeURIComponent);
    tools.innerHTML = '';
    if (!run) return R.standings(root, { runs: st.runs });
    if (run === 'runs') return R.training(root, { runs: st.runs });
    if (!tab && await R.run(root, run)) return; // a run of the unified trainer; any other keeps its tabs below
    R.stop();
    if (run && st.runs.some(r => r.name === run)) st.run = run;
    if (!st.runs.some(r => r.name === st.run)) st.run = st.runs[0]?.name || '';
    L.store('academy.arena.run', st.run);
    if (!st.run) { root.innerHTML = `<div class="empty">No RL runs on this host yet. A run appears here once rl/pool.sh train starts one.</div>`; return; }
    if ((tab === 'reel' || tab === 'match') && id) return watch(tab, id);
    st.tab = ['progress', 'ladder', 'reel', 'matches'].includes(tab) ? tab : 'progress';
    frame('<div class="none">Loading…</div>');
    await load(st.tab);
    const draw = () => frame({ progress, ladder, reel, matches }[st.tab]());
    draw();
    if (['progress', 'ladder', 'matches'].includes(st.tab)) st.timer = setInterval(async () => { await load(st.tab); if (!document.activeElement?.closest('.fightform')) draw(); }, st.tab === 'matches' ? 3000 : 20000);
}
root.addEventListener('click', e => {
    const c = e.target.closest('[data-flag]');
    if (c) { st.flag = c.dataset.flag; frame(reel()); }
});
root.addEventListener('submit', e => {
    if (!e.target.classList.contains('fightform')) return;
    e.preventDefault();
    const fd = new FormData(e.target);
    ask(fd.get('a'), fd.get('b'));
});
L.viewHooks.arena = {
    show(rest) { show(rest || ''); },
    hide() { clearInterval(st.timer); st.play = null; R.stop(); },
};
})();
