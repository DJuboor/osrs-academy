// academy: the hiscores (#hiscores, #hiscores/<tab>): the whole academy on one screen. A strip of records, then one table
// with a row per character and tabs: Skills (every level as a number over a bar on one blue scale), Gear (the best
// item each character owns per slot, worn ones ringed, the tier on the edge), Bank (the eight biggest stacks) and
// Milestones (hours played to each 99, a lane a character). Click a column's head to sort by it; click a name for its sheet: the in-game skills tab and worn items
// drawn from the 530 interfaces, with its history. Data: /api/hiscores/grid, /api/hiscores/history.
// Whose rows are shown is the app bar's filter (people, co-pilots, residents; bots when asked for), each name tagged
// with its kind. An account's co-pilot share is the part of its XP gained while a co-pilot agent held the controls
// (per skill and in all, counted since the day the world began counting): a small percentage beside each level and
// the total, a cell mode of its own, a column to sort by and a chip to keep only the accounts with any.
(() => {
const L = window.academy;
const ICON = { Attack: 197, Strength: 198, Defence: 199, Ranged: 200, Prayer: 201, Magic: 202, Hitpoints: 203, Agility: 204, Herblore: 205, Thieving: 206, Crafting: 207, Fletching: 208, Mining: 209, Smithing: 210, Fishing: 211, Cooking: 212, Firemaking: 213, Woodcutting: 214, Runecraft: 215, Slayer: 216, Farming: 217, Hunter: 220, Construction: 221, Summoning: 222 };
const ORDER = ['Attack', 'Strength', 'Defence', 'Hitpoints', 'Ranged', 'Prayer', 'Magic', 'Cooking', 'Woodcutting', 'Fletching', 'Fishing', 'Firemaking', 'Crafting', 'Smithing', 'Mining', 'Herblore', 'Agility', 'Thieving', 'Slayer', 'Farming', 'Runecraft', 'Hunter', 'Construction', 'Summoning'];
const SLOTS = [['head', 'Head'], ['cape', 'Cape'], ['neck', 'Neck'], ['weapon', 'Weapon'], ['body', 'Body'], ['shield', 'Shield'], ['legs', 'Legs'], ['hands', 'Gloves'], ['feet', 'Boots'], ['ring', 'Ring'], ['ammo', 'Ammo']];
const TIER = { bronze: '#8c5a2b', iron: '#6e6e6e', steel: '#bdbdbd', black: '#2b2b2b', mithril: '#2e7d32', adamant: '#2e8b8b', rune: '#2f6fb3', dragon: '#b22222' };
const EQUIP_SLOT = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
const q = lvl => lvl >= 80 ? 5 : lvl >= 60 ? 4 : lvl >= 40 ? 3 : lvl >= 20 ? 2 : 1;
// hours an agent has played the account (co-pilot), blank for none
const botted = r => r.copilotSeconds ? (r.copilotSeconds / 3600).toFixed(1) + ' h' : '';
// the co-pilot's share of some XP as a whole percentage ("<1%" for a trace), null when there is none; only an
// account a person plays has one: a resident's XP is all its agent's and the kind says so already
const share = (r, part, of) => r.actor === 'resident' || r.actor === 'bot' || !part || !of ? null : Math.min(100, (100 * part) / of);
const pct = v => v == null ? '' : v < 1 ? '<1%' : Math.round(v) + '%';
const since = () => st.data.copilotXpSince ? new Date(st.data.copilotXpSince).toLocaleDateString([], { year: 'numeric', month: 'short', day: 'numeric' }) : 'the start';
const shareTip = (v, what) => `${v == null ? 'None' : pct(v)} of ${what} was gained with a co-pilot at the controls (counted since ${since()}; nothing earlier is known)`;
const short = n => n >= 1e9 ? (n / 1e9).toFixed(2) + 'B' : n >= 1e6 ? (n / 1e6).toFixed(2) + 'M' : n >= 1e4 ? Math.round(n / 1e3) + 'k' : L.fmt(n);
const esc = L.esc;

const sec = document.querySelector('.view[data-view="hiscores"]');
sec.innerHTML = `<div class="hs"><div class="recs"></div><div class="hbar"><div class="seg tabs"><button data-t="skills" class="on">Skills</button><button data-t="gear">Gear</button><button data-t="bank">Bank</button><button data-t="milestones">Milestones</button></div><span class="opts"></span><span class="hint"></span></div><div class="tblwrap"><table class="sg"></table><div class="ms" hidden></div></div></div><aside class="sheet" hidden></aside>`;
const st = { tab: 'skills', sort: null, desc: true, cp: 'any', cell: 'level', gear: 'best', bank: 'value', data: null, hl: null, miles: [], open: new Set(L.load('academy.hs.open', '').split(',').filter(Boolean)) }; // open: the owners whose alts are shown

function records() {
    const r = st.data.records || {};
    const card = (label, v, name) => `<div class="rec"><span>${label}</span><b>${v ?? '—'}</b><small>${esc(name ?? '')}</small></div>`;
    const tail = st.tab === 'gear' || st.tab === 'bank'
        ? [card('Best gear', r.bestGear ? short(r.bestGear.value) + ' worn' : null, r.bestGear?.name), card('Most duels won', r.mostDuelsWon?.value, r.mostDuelsWon?.name)]
        : [card('Fastest this week', r.fastestWeek ? '+' + short(r.fastestWeek.value) + ' XP' : null, r.fastestWeek?.name), card('Most quests', r.mostQuests ? r.mostQuests.value + ' QP' : null, r.mostQuests?.name)];
    sec.querySelector('.recs').innerHTML = [
        card('Highest total', r.highestTotal ? L.fmt(r.highestTotal.value) : null, r.highestTotal?.name),
        card('Richest', r.richest ? short(r.richest.value) : null, r.richest?.name),
        card('Most XP today', r.mostXpToday ? '+' + short(r.mostXpToday.value) : null, r.mostXpToday?.name),
        card('Deaths today', r.deathsToday?.value ?? 0, (r.deathsToday?.names || []).join(', ')),
        ...tail,
    ].join('');
}

function opts() {
    const chip = (key, val, label) => `<button data-o="${key}" data-v="${val}" class="${st[key] === val ? 'on' : ''}">${label}</button>`;
    const o = sec.querySelector('.opts'), hint = sec.querySelector('.hint');
    if (st.tab === 'skills') {
        o.innerHTML = `cell <span class="seg">${chip('cell', 'level', 'level')}${chip('cell', 'xp', 'XP')}${chip('cell', 'today', 'gain today')}${chip('cell', 'copilot', 'co-pilot %')}</span> co-pilot share <span class="seg" title="Keep the accounts by how much of their XP was gained with a co-pilot at the controls (counted since ${since()})">${chip('cp', 'any', 'any')}${chip('cp', 'some', 'some')}${chip('cp', 'most', 'half or more')}${chip('cp', 'none', 'none')}</span>`;
        hint.textContent = `${st.sort ? 'sorted by ' + st.sort : 'sorted by total'}${st.hl ? ', ' + st.hl + ' highlighted' : ''}; click a name for its sheet`;
    } else if (st.tab === 'gear') {
        o.innerHTML = `show <span class="seg">${chip('gear', 'best', 'best owned')}${chip('gear', 'worn', 'worn now')}</span>`;
        hint.textContent = 'green ring: worn · edge: tier (bronze to rune, dragon) · hover for the item and its value';
    } else if (st.tab === 'bank') {
        o.innerHTML = `cells <span class="seg">${chip('bank', 'value', 'top 8 by value')}${chip('bank', 'count', 'top 8 by count')}</span>`;
        hint.textContent = 'click a row for the bank window';
    } else {
        o.innerHTML = '';
        hint.textContent = 'hours played to each 99';
    }
}

function rows() {
    const all = v => v ?? 0;
    let rs = st.data.rows.filter(r => L.who.on(r.actor) && !r.arena); // the arena's fighters (rl_ names, the gallery's champions) are ranked on the Arena, not here
    if (st.tab === 'skills' && st.cp !== 'any') rs = rs.filter(r => { const v = all(share(r, r.copilotXp, r.xp)); return st.cp === 'none' ? !v : st.cp === 'most' ? v >= 50 : v > 0; });
    const key = st.sort;
    const val = r => {
        if (st.tab === 'skills') return key && r.skills[key] ? (st.cell === 'copilot' ? all(share(r, r.skills[key].copilotXp, r.skills[key].xp)) : st.cell === 'today' ? r.skills[key].today : r.skills[key].xp) : key === 'Cmb' ? r.combat : key === 'Bank' ? r.bankValue : key === 'QP' ? r.questPoints : key === 'Bot' ? all(share(r, r.copilotXp, r.xp)) * 1e9 + (r.copilotSeconds || 0) : r.skills ? Object.values(r.skills).reduce((a, s) => a + s.xp, 0) + r.total * 1e12 : 0;
        if (st.tab === 'gear') return key ? (r.gear.find(g => g.slot === key)?.value ?? -1) : r.gearValue;
        return key === 'Used' ? r.used : r.bankValue;
    };
    rs.sort((a, b) => (st.desc ? -1 : 1) * (val(a) - val(b)));
    // an alt sits under its owner (in the sort's order among its siblings), folded until its owner's row is opened; an
    // alt whose owner is not shown stands alone
    const shown = new Set(rs.map(r => r.username));
    const out = [];
    for (const r of rs) {
        if (r.owner && shown.has(r.owner)) continue;
        r.alts = rs.filter(a => a.owner === r.username);
        out.push(r);
        if (st.open.has(r.username)) out.push(...r.alts);
    }
    return out;
}

function nameCell(r) {
    const n = r.alts?.length, open = st.open.has(r.username);
    const fold = n ? `<button class="fold${open ? ' on' : ''}" data-fold="${esc(r.username)}" aria-expanded="${open}" title="${open ? 'Hide' : 'Show'} ${esc(r.username)}'s ${n === 1 ? 'alt' : n + ' alts'}"><i></i>${n}</button>` : '<i class="nofold"></i>';
    return `<td class="nm${r.owner ? ' alt' : ''}"><div>${r.owner ? '' : fold}<button data-n="${esc(r.username)}">${L.who.mark(r.actor)}<b>${esc(r.username)}</b>${r.online ? '<span class="on" title="online"></span>' : ''}</button></div></td>`;
}
function sprite(it, cls = '') {
    if (!it || it.id == null) return `<td class="sp empty"><i></i></td>`;
    const edge = it.tier ? `box-shadow: inset 0 -4px 0 ${TIER[it.tier] || '#555'}${it.worn ? ', 0 0 0 2px var(--ok)' : ''}` : it.worn ? 'box-shadow: 0 0 0 2px var(--ok)' : '';
    return `<td class="sp ${cls}"><i style="${edge}" data-tip="${esc(it.name)}${it.count > 1 ? ' x ' + L.fmt(it.count) : ''}${it.value != null ? ': ' + L.fmt(it.value) + ' gp' : ''}${it.worn ? ' (worn)' : ''}">${L.itemImg(it.id, it.name)}${it.count > 1 ? `<em>${short(it.count)}</em>` : ''}</i></td>`;
}

// hours played to each 99 (/api/milestones: a line when an account reaches 99 in a skill): a lane a character on one
// axis of hours, the skill's icon where it got there
function milestones() {
    const box = sec.querySelector('.ms');
    const by = new Map();
    const arena = new Set((st.data?.rows || []).filter(r => r.arena).map(r => r.username));
    for (const m of st.miles) if (ICON[m.milestone] && !arena.has(m.account) && !/^rl_/.test(m.account)) (by.get(m.account) || by.set(m.account, []).get(m.account)).push(m);
    const lanes = [...by.entries()].map(([name, ms]) => [name, ms.sort((a, b) => a.played_s - b.played_s)]).sort((a, b) => a[1][0].played_s - b[1][0].played_s);
    if (!lanes.length) { box.innerHTML = '<div class="none">Nobody has reached 99 in a skill yet.</div>'; return; }
    const max = Math.ceil(Math.max(...st.miles.map(m => m.played_s)) / 36000) * 10 || 10; // the axis ends on a whole ten hours
    const ticks = Array.from({ length: max / 10 + 1 }, (_, i) => i * 10);
    box.innerHTML = lanes.map(([name, ms]) => `<div class="lane"><button data-n="${esc(name)}"><b>${esc(name)}</b></button><div class="track">${ticks.slice(1, -1).map(h => `<u style="left:${(100 * h) / max}%"></u>`).join('')}${ms.map((m, i) => { const h = m.played_s / 3600; return `<span class="m${i % 2 ? ' lo' : ''}" style="left:${(100 * h) / max}%" title="${esc(name)}: 99 ${m.milestone} at ${h.toFixed(1)} hours played"><img src="/sprite/ui/${ICON[m.milestone]}.png" alt="${m.milestone}"><em>${h.toFixed(1)}</em></span>`; }).join('')}</div></div>`).join('')
        + `<div class="lane ax"><span></span><div class="track">${ticks.map(h => `<small style="left:${(100 * h) / max}%">${h}${h === max ? ' h' : ''}</small>`).join('')}</div></div>`;
}

function table() {
    const t = sec.querySelector('.sg');
    t.hidden = st.tab === 'milestones';
    sec.querySelector('.ms').hidden = st.tab !== 'milestones';
    if (st.tab === 'milestones') { milestones(); return; }
    const th = (key, html, title = '') => `<th data-k="${esc(key)}" class="${st.sort === key ? 'on' : ''}" title="${esc(title || key)}">${html}</th>`;
    const rs = rows();
    let head = '', body = '';
    if (st.tab === 'skills') {
        head = `<tr><th class="nm">Character</th>${ORDER.map(s => th(s, `<img src="/sprite/ui/${ICON[s]}.png" alt="${s}">`, s)).join('')}${th('Total', 'Total')}${th('Cmb', 'Cmb', 'Combat level')}${th('Bank', 'Bank', 'Bank value')}${th('QP', 'QP', 'Quest points')}${th('Bot', 'Co-pilot', `The part of this account's XP gained with a co-pilot agent at the controls (counted since ${since()}), and the hours it played`)}</tr>`;
        body = rs.map(r => `<tr class="${r.username === st.hl ? 'hl' : ''}">${nameCell(r)}${ORDER.map(s => {
            const k = r.skills[s] || { level: 1, xp: 0, today: 0 };
            const cp = share(r, k.copilotXp, k.xp);
            const shown = st.cell === 'xp' ? short(k.xp) : st.cell === 'today' ? (k.today ? '+' + short(k.today) : '') : st.cell === 'copilot' ? pct(cp) : k.level;
            return `<td class="lv${st.cell === 'level' ? (k.level >= 99 ? ' max' : k.level <= 1 ? ' one' : '') : ''}" title="${s}: ${L.fmt(k.xp)} XP${k.today ? ', +' + L.fmt(k.today) + ' today' : ''}${cp == null ? '' : '. ' + esc(shareTip(cp, 'it'))}">${shown}${cp != null && st.cell !== 'copilot' ? `<small class="cp">${pct(cp)}</small>` : ''}<i class="q${q(k.level)}" style="width:${Math.max(6, k.level)}%"></i></td>`;
        }).join('')}${(() => { const cp = share(r, r.copilotXp, r.xp); return `<td class="r">${L.fmt(r.total)}</td><td class="r">${r.combat}</td><td class="r">${short(r.bankValue)}</td><td class="r">${r.questPoints}</td><td class="r cpc" title="${esc(shareTip(cp, 'this account\'s XP'))}">${cp == null ? '' : `<b>${pct(cp)}</b>`}${botted(r) ? ` ${botted(r)}` : ''}</td>`; })()}</tr>`).join('');
    } else if (st.tab === 'gear') {
        head = `<tr><th class="nm">Character</th>${SLOTS.map(([k, label]) => th(k, label)).join('')}${th('', 'Gear value')}<th class="r">Worn</th></tr>`;
        body = rs.map(r => `<tr class="${r.username === st.hl ? 'hl' : ''}">${nameCell(r)}${SLOTS.map(([k]) => { const g = r.gear.find(x => x.slot === k); return sprite(st.gear === 'worn' && !g?.worn ? null : g); }).join('')}<td class="r">${short(r.gearValue)}</td><td class="r">${r.gear.filter(g => g.worn).length} worn</td></tr>`).join('');
    } else if (st.tab === 'bank') {
        head = `<tr><th class="nm">Character</th><th colspan="8" class="span">${st.bank === 'count' ? 'The eight biggest stacks' : 'The eight most valuable stacks'}</th>${th('', 'Bank value')}${th('Used', 'Used')}</tr>`;
        body = rs.map(r => { const top = st.bank === 'count' ? r.bankTopCount : r.bankTop; return `<tr class="bk ${r.username === st.hl ? 'hl' : ''}" data-n="${esc(r.username)}">${nameCell(r)}${[0, 1, 2, 3, 4, 5, 6, 7].map(i => sprite(top[i])).join('')}<td class="r">${short(r.bankValue)}</td><td class="r">${r.used}/${r.capacity}</td></tr>`; }).join('');
    }
    t.className = 'sg ' + st.tab;
    t.innerHTML = `<thead>${head}</thead><tbody>${body}</tbody>`;
}

function render() {
    if (!st.data) return;
    const n = {};
    for (const r of st.data.rows) n[r.actor] = (n[r.actor] || 0) + 1;
    L.who.counts('hiscores', n);
    records();
    opts();
    table();
}

sec.querySelector('.tabs').onclick = e => { const b = e.target.closest('button'); if (!b) return; st.tab = b.dataset.t; st.sort = null; for (const x of sec.querySelectorAll('.tabs button')) x.classList.toggle('on', x === b); history.replaceState(null, '', '#hiscores/' + st.tab + L.who.suffix()); render(); };
document.addEventListener('academy:who', () => { if (!sec.hidden) render(); });
sec.querySelector('.opts').onclick = e => { const b = e.target.closest('[data-o]'); if (!b) return; st[b.dataset.o] = b.dataset.v; render(); };
sec.querySelector('.sg').addEventListener('click', e => {
    const h = e.target.closest('th[data-k]');
    if (h) { if (st.sort === h.dataset.k) st.desc = !st.desc; else { st.sort = h.dataset.k || null; st.desc = true; } render(); return; }
    const f = e.target.closest('[data-fold]');
    if (f) { st.open.has(f.dataset.fold) ? st.open.delete(f.dataset.fold) : st.open.add(f.dataset.fold); L.store('academy.hs.open', [...st.open].join(',')); render(); return; }
    const n = e.target.closest('.nm button[data-n]');
    if (n) { sheet(n.dataset.n); return; }
    const bk = e.target.closest('tr.bk');
    if (bk) bankWindow(bk.dataset.n);
});

// ---- the sheet: the in-game skills tab and the worn items, drawn from the 530 interfaces ----
async function sheet(name) {
    const r = st.data.rows.find(x => x.username === name);
    if (!r) return;
    st.hl = name;
    render();
    const box = sec.querySelector('.sheet');
    box.hidden = false;
    box.innerHTML = `<div class="sh"><div><b>${esc(name)}</b><span>${L.who.tag(r.actor)} ${r.online ? 'online' : 'offline'}</span></div><button type="button" class="x" title="Close">×</button></div>
        <div class="panels"><div class="ipanel"><div class="if skills"></div></div><div class="ipanel"><div class="if worn"></div></div></div>
        <div class="kv"><span>Bank<b>${short(r.bankValue)}</b></span><span>Quests<b>${r.questPoints} QP</b></span><span title="${esc(shareTip(share(r, r.copilotXp, r.xp), 'this account\'s XP'))}">Co-pilot<b>${pct(share(r, r.copilotXp, r.xp)) || '0%'} · ${botted(r) || '0 h'}</b></span><span>XP today<b>+${short(r.xpToday)}</b></span><span>Combat<b>${r.combat}</b></span><span>Total<b>${L.fmt(r.total)}</b></span></div>
        <div class="hist"><h4>The last 7 days</h4><div class="days">loading…</div></div>`;
    box.querySelector('.x').onclick = () => { box.hidden = true; st.hl = null; render(); };
    const ifs = await academyIfaces.load();
    const SK = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
    const text = {};
    for (const [s, ch] of Object.entries(SK)) { const k = r.skills[s]; text[ch] = text[ch + 1] = String(k?.level ?? 1); }
    academyIfaces.render(box.querySelector('.if.skills'), ifs[320], { text: c => text[c.child] });
    const worn = r.gear.filter(g => g.worn).map(g => ({ slot: EQUIP_SLOT[g.slot], id: g.id, name: g.name, count: 1 }));
    academyIfaces.render(box.querySelector('.if.worn'), ifs[387], { items: () => worn });
    try {
        const hist = await (await fetch(`/api/hiscores/history?name=${encodeURIComponent(name)}&days=7`)).json();
        const days = box.querySelector('.days');
        if (!hist.length) { days.textContent = 'No snapshots yet: the first is taken today.'; return; }
        const max = Math.max(...hist.map(h => h.total)), min = Math.min(...hist.map(h => h.total));
        days.innerHTML = hist.map(h => `<span title="${h.at}: total ${h.total}"><i style="height:${8 + (40 * (h.total - min)) / Math.max(1, max - min)}px"></i><small>${h.at.slice(5)}</small><b>${h.total}</b></span>`).join('');
    } catch { /* the sheet stands without it */ }
}

// ---- the bank window over the page, the same one a tile opens ----
function bankWindow(name) {
    let m = document.querySelector('.bankmodal');
    if (!m) {
        m = document.createElement('div');
        m.className = 'bankmodal';
        m.innerHTML = `<div class="tile" data-tab="3"><div class="screen"><div class="hpanel" hidden></div><div class="bank" hidden></div><div class="strip"><button class="ti bk" type="button"></button></div></div></div>`;
        m.addEventListener('click', e => { if (e.target === m) close(); });
        document.body.appendChild(m);
        new ResizeObserver(es => { for (const x of es) { x.target.style.setProperty('--s', String(x.contentRect.width / 512)); x.target.style.setProperty('--sb', String(x.contentRect.width / 512)); } }).observe(m.querySelector('.screen'));
    }
    const t = m.querySelector('.tile');
    const close = () => { L.closeBank(t); m.hidden = true; };
    L.closeBank(t);
    t.dataset.who = name;
    m.hidden = false;
    L.openBank(t);
    addEventListener('keydown', function esc(e) { if (e.key === 'Escape') { close(); removeEventListener('keydown', esc); } });
    new MutationObserver((_, o) => { if (!t.classList.contains('banking')) { m.hidden = true; o.disconnect(); } }).observe(t, { attributes: true, attributeFilter: ['class'] });
}

sec.querySelector('.ms').addEventListener('click', e => { const n = e.target.closest('button[data-n]'); if (n) location.hash = `#live/${encodeURIComponent(n.dataset.n)}`; });
async function load() {
    try { st.data = await (await fetch('/api/hiscores/grid')).json(); } catch { sec.querySelector('.sg').innerHTML = '<tbody><tr><td class="none">The hiscores did not load.</td></tr></tbody>'; return; }
    try { st.miles = (await (await fetch('/api/milestones')).text()).split('\n').filter(Boolean).map(l => JSON.parse(l)); } catch { /* the tab says nobody has, until it loads */ }
    render();
}
let timer = 0;
L.viewHooks.hiscores = {
    show(arg) {
        if (arg && ['skills', 'gear', 'bank', 'milestones'].includes(arg)) { st.tab = arg; for (const x of sec.querySelectorAll('.tabs button')) x.classList.toggle('on', x.dataset.t === arg); }
        load();
        clearInterval(timer);
        timer = setInterval(load, 30000);
    },
    hide() { clearInterval(timer); },
};
})();
