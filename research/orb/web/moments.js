// academy: moments (#moments): the quote wall. Lines from the rail that someone rated or hearted (topped up with the
// latest while few are), each with who said it, where and when, its hearts, and what happened to the speaker next;
// and, first in each day, the day's card: the line, the death and the number of the day, with the day's counts under
// them. Size follows the score, so the judge and your hearts shape the wall. Click a card for the lines around it,
// to rate it or hide it. Data: /api/moments?days=, POST /api/moments/rate|heart|hide.
(() => {
const L = window.academy;
const esc = L.esc;
const sec = document.querySelector('.view[data-view="moments"]');
sec.innerHTML = `<div class="wall"></div><div class="mpop" hidden></div>`;
const tools = document.getElementById('viewtools');
const st = { days: Number(L.load('academy.moments.days', 7)), who: '', shuffle: false, data: null };

const when = at => {
    const d = new Date(at), today = new Date();
    const hm = d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
    if (d.toDateString() === today.toDateString()) return hm;
    const y = new Date(today); y.setDate(today.getDate() - 1);
    return d.toDateString() === y.toDateString() ? `yesterday ${hm}` : `${d.toLocaleDateString([], { weekday: 'short', day: 'numeric', month: 'short' })} ${hm}`;
};
const place = l => L.placeName ? L.placeName(l.x, l.y) : '';
const secs = s => s < 60 ? `${s} s` : `${Math.round(s / 60)} min`;

function toolsHtml() {
    const names = [...new Set((st.data?.moments || []).map(m => m.who))].sort();
    tools.innerHTML = `<button type="button" class="chip acc ${st.shuffle ? 'on' : ''}" data-a="shuffle">Shuffle</button>
        <select class="chip" data-a="days" aria-label="Period">${[1, 3, 7, 30].map(d => `<option value="${d}" ${d === st.days ? 'selected' : ''}>${d === 1 ? 'today' : d + ' days'}</option>`).join('')}</select>
        <select class="chip" data-a="who" aria-label="Who">${['', ...names].map(n => `<option value="${esc(n)}" ${n === st.who ? 'selected' : ''}>${n ? esc(n) : 'any bot'}</option>`).join('')}</select>`;
}
tools.addEventListener('click', e => { if (e.target.closest('[data-a="shuffle"]') && !tools.hidden && tools.dataset.view === 'moments') { st.shuffle = !st.shuffle; render(); } });
tools.addEventListener('change', e => {
    if (tools.dataset.view !== 'moments') return;
    const s = e.target.closest('select');
    if (s?.dataset.a === 'days') { st.days = Number(s.value); L.store('academy.moments.days', String(st.days)); load(); }
    if (s?.dataset.a === 'who') { st.who = s.value; render(); }
});

function card(m) {
    const big = m.score >= 4 || m.hearts >= 3;
    const next = m.next ? `<div class="next">${esc(m.who)} <span class="${m.next.event === 'died' ? 'bad' : ''}">${esc(m.next.text)}</span> ${secs(m.next.after)} later.</div>` : '';
    return `<article class="mc ${big ? 'big' : ''} k-${m.kind}" data-id="${esc(String(m.id))}"><q>${esc(m.text)}</q>
        <div class="meta">${L.who.mark(m.actor)}<b>${esc(m.who)}</b><span>${esc(place(m))}${place(m) ? ', ' : ''}${when(m.at)}</span><button type="button" class="heart" title="Heart it">♥ ${m.hearts || ''}</button></div>${next}</article>`;
}
function dayCard(d) {
    const date = new Date(d.day + 'T12:00:00').toLocaleDateString([], { weekday: 'long', month: 'short', day: 'numeric' });
    const line = d.line ? `<div class="dl"><span>Line</span><q>${esc(d.line.text)}</q><small>${esc(d.line.who)}${place(d.line) ? ', ' + esc(place(d.line)) : ''}</small></div>` : '';
    const death = d.death ? `<div class="dl"><span>Death</span><q>${esc(d.death.text)}</q><small>${esc(d.death.who)}${place(d.death) ? ', ' + esc(place(d.death)) : ''}, dead ${secs(d.death.after)} later</small></div>` : '';
    const num = d.number ? `<div class="dl"><span>Number</span><q>${esc(d.number.text)}</q><small>${esc(d.number.who)}</small></div>` : '';
    const c = d.counts || {};
    return `<article class="mc day"><h3>${date}</h3>${line}${death}${num}
        <div class="counts"><span><b>${c.deaths || 0}</b> deaths</span><span><b>${c.levelUps || 0}</b> level-ups</span><span><b>${c.public || 0}</b> public lines</span><span><b>${c.bots || 0}</b> Bots lines</span><span><b>${c.agent || 0}</b> agent lines</span>${c.fights ? `<span><b>${c.fights}</b> fights</span>` : ''}</div></article>`;
}

function render() {
    if (!st.data) return;
    toolsHtml();
    const wall = sec.querySelector('.wall');
    let ms = st.data.moments.filter(m => (!st.who || m.who === st.who) && L.who.shows(m));
    const byDay = new Map();
    for (const m of ms) { const k = new Date(m.at).toISOString().slice(0, 10); if (!byDay.has(k)) byDay.set(k, []); byDay.get(k).push(m); }
    const out = [];
    for (const d of st.data.days) {
        out.push(dayCard(d));
        let list = byDay.get(d.day) || [];
        if (st.shuffle) list = list.map(m => [Math.random(), m]).sort((a, b) => a[0] - b[0]).map(x => x[1]);
        for (const m of list) out.push(card(m));
        byDay.delete(d.day);
    }
    for (const list of byDay.values()) for (const m of list) out.push(card(m));
    wall.innerHTML = out.join('') || '<div class="empty">Nothing said yet in this period.</div>';
}

// a card's context, rating and hiding
sec.querySelector('.wall').addEventListener('click', async e => {
    const c = e.target.closest('.mc[data-id]');
    if (!c) return;
    const id = c.dataset.id;
    if (e.target.closest('.heart')) { await fetch('/api/moments/heart', { method: 'POST', body: JSON.stringify({ id }) }); const m = st.data.moments.find(x => String(x.id) === id); if (m) m.hearts = (m.hearts || 0) + 1; render(); return; }
    const m = st.data.moments.find(x => String(x.id) === id);
    const pop = sec.querySelector('.mpop');
    pop.hidden = false;
    pop.innerHTML = `<div class="ctx">${(m.context || []).map(l => `<p><b>${esc(l.who)}</b> ${esc(l.text)}</p>`).join('')}<p class="me"><b>${esc(m.who)}</b> ${esc(m.text)}</p></div>
        <div class="rate">rate ${[1, 2, 3, 4, 5].map(n => `<button type="button" data-s="${n}" class="${Math.round(m.score) === n ? 'on' : ''}">${n}</button>`).join('')}<button type="button" class="hide">hide</button><button type="button" class="close">close</button></div>${m.why ? `<small>${esc(m.why)}</small>` : ''}`;
    pop.onclick = async ev => {
        const b = ev.target.closest('button');
        if (!b) return;
        if (b.dataset.s) { await fetch('/api/moments/rate', { method: 'POST', body: JSON.stringify({ id, score: Number(b.dataset.s), by: 'owner' }) }); m.score = Number(b.dataset.s); }
        if (b.classList.contains('hide')) { await fetch('/api/moments/hide', { method: 'POST', body: JSON.stringify({ id }) }); st.data.moments = st.data.moments.filter(x => x !== m); }
        pop.hidden = true;
        render();
    };
});

async function load() {
    try { st.data = await (await fetch(`/api/moments?days=${st.days}`)).json(); } catch { sec.querySelector('.wall').innerHTML = '<div class="empty">The moments did not load.</div>'; return; }
    render();
}
document.addEventListener('academy:who', () => { if (!sec.hidden) render(); });
L.viewHooks.moments = {
    show() { tools.hidden = false; tools.dataset.view = 'moments'; load(); },
    hide() { if (tools.dataset.view === 'moments') { tools.innerHTML = ''; tools.dataset.view = ''; } },
};
})();
