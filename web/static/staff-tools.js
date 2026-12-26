// The staff portal's Overview, Players, Bot watch, Gold and Economy tabs (pages/admin.html; shown where the world answers attention, players,
// botwatch, gold and economy: server platform.live.StaffTools, world.staff_tools). Names, notes and item names go in as text, never as HTML.
(() => {
    const q = s => document.querySelector(s);
    const SVG = 'http://www.w3.org/2000/svg';
    const el = (tag, text, cls) => { const e = document.createElement(tag); if (text != null) e.textContent = text; if (cls) e.className = cls; return e; };
    const node = (parent, tag, attrs, text) => { const e = document.createElementNS(SVG, tag); for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v); if (text != null) e.textContent = text; parent.append(e); return e; };
    const fmt = n => n == null ? '-' : Number(n).toLocaleString('en-GB');
    const short = n => { const a = Math.abs(n); return a >= 1e9 ? +(n / 1e9).toFixed(2) + 'B' : a >= 1e6 ? +(n / 1e6).toFixed(2) + 'M' : a >= 1e4 ? Math.round(n / 1e3) + 'K' : fmt(n); };
    const signed = n => n == null ? '-' : (n > 0 ? '+' : '') + fmt(n);
    const when = s => s ? String(s).slice(5, 16).replace('T', ' ') : '';
    const stamp = s => s ? String(s).slice(0, 16).replace('T', ' ') : 'never';
    const shown = n => String(n || '').replace(/_/g, ' ').replace(/(^| )[a-z]/g, c => c.toUpperCase());
    const until = ms => !ms ? '' : ms - Date.now() > 3e11 ? 'permanently' : 'until ' + stamp(new Date(ms).toISOString());
    const time = m => m >= 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m} min`;
    const why = d => d.why || ({ role: 'Your role does not allow that.', session: 'Your sign-in has ended: sign in again.', limit: 'Too many requests: wait a minute.',
        unavailable: 'The world is not answering.', code: 'Reload the page for your two-factor code.' })[d.error] || 'That did not work.';
    // where coins come from and go, in words (the server's platform.market.CoinFlow sources); one not here shows as it is
    const SOURCE = { drops: 'Monster drops', kill_coins: 'Coins for kills', alchemy: 'Alchemy', shops: 'Shops', ge_bots: 'Exchange, with the game\'s stock', ge_tax: 'Exchange tax', ge_sold: 'Exchange, all sales',
        ge_bought: 'Exchange, all purchases', clues: 'Clue caskets', thieving: 'Pickpocketing', bot_trades: 'Trades with bots', bot_stakes: 'Stakes with bots', starting_coins: 'Starting coins', repairs: 'Repairs',
        servants: 'Servants', sawmill: 'Sawmill', coinshare: 'Coin share', graves: 'Gravestones', floor_coins: 'Coins picked up',
        npc_trades: 'Sold to characters in dialogue', quests: 'Quest rewards', minigames: 'Minigame rewards', chests: 'Chests and stalls', random_events: 'Random events', activities: 'Jobs and activities', holiday: 'Holiday events', kills: 'Player kills, untradeable items' };
    const source = s => SOURCE[s] || shown(s);

    let post = null, may = () => false, go = null, wired = false, list = [], current = null, days = 7;

    function say(id, text, bad) { const m = q(id); m.textContent = text || ''; m.className = 'msg' + (bad ? ' bad' : text ? ' good' : ''); }
    async function busy(b, block) { b.disabled = true; try { return await block(); } finally { b.disabled = false; } }
    /** A table body's rows: each cell a text or an element; [none] when there are none. */
    function fill(id, rows, none) {
        const body = q(id);
        body.replaceChildren(...rows.map(cells => { const tr = el('tr'); for (const c of cells) { const td = el('td'); td.append(c ?? ''); tr.append(td); } return tr; }));
        if (!rows.length) { const tr = el('tr'), td = el('td', none, 'dim'); td.colSpan = 12; tr.append(td); body.append(tr); }
    }
    const link = name => { const b = el('button', shown(name), 'st-name'); b.type = 'button'; b.dataset.player = name; return b; };
    const items = l => l.map(i => i.id === 995 ? fmt(i.amount) + ' coins' : i.amount === 1 ? i.name : `${fmt(i.amount)} x ${i.name}`).join(', ');
    function facts(id, rows) { q(id).replaceChildren(...rows.filter(Boolean).map(([k, v]) => { const tr = el('tr'), th = el('th', k), td = el('td'); th.scope = 'row'; td.append(v); tr.append(th, td); return tr; })); }
    const press = (box, key, value) => { for (const x of document.querySelectorAll(`${box} button`)) x.classList.toggle('on', x.dataset[key] === String(value)); };

    // ---- charts: one line, one set of dots ----

    /** Net worth (or [what]) over time, with the value under the pointer said. */
    function line(box, points, what = 'Net worth') {
        box.replaceChildren();
        if (points.length < 2) return box.append(el('p', what === 'Net worth' ? 'Too little recorded yet for a line: net worth is noted at login, logout and once an hour.' : 'Too little recorded yet for a line: it is noted once an hour.', 'dim'));
        const w = Math.max(300, box.clientWidth || 640), h = 190, m = { l: 62, r: 14, t: 12, b: 26 };
        const svg = node(box, 'svg', { viewBox: `0 0 ${w} ${h}`, width: w, height: h, role: 'img', 'aria-label': `${what} from ${fmt(points[0][1])} to ${fmt(points[points.length - 1][1])} gp` });
        const [t0, t1] = [points[0][0], points[points.length - 1][0]], top = Math.max(...points.map(p => p[1]), 1) * 1.05;
        const X = t => m.l + (w - m.l - m.r) * (t - t0) / Math.max(1, t1 - t0), Y = v => h - m.b - (h - m.t - m.b) * v / top;
        for (let i = 0; i <= 3; i++) {
            node(svg, 'line', { class: 'st-grid', x1: m.l, x2: w - m.r, y1: Y(top * i / 3), y2: Y(top * i / 3) });
            node(svg, 'text', { class: 'st-tick', x: m.l - 6, y: Y(top * i / 3) + 5, 'text-anchor': 'end' }, short(Math.round(top * i / 3)));
        }
        const day = t => new Date(t).toISOString().slice(5, 16).replace('T', ' ');
        node(svg, 'text', { class: 'st-tick', x: m.l, y: h - 6 }, day(t0)); node(svg, 'text', { class: 'st-tick', x: w - m.r, y: h - 6, 'text-anchor': 'end' }, day(t1));
        node(svg, 'polyline', { class: 'st-line', points: points.map(([t, v]) => `${X(t)},${Y(v)}`).join(' ') });
        const cross = node(svg, 'line', { class: 'st-cross', y1: m.t, y2: h - m.b, visibility: 'hidden' }), dot = node(svg, 'circle', { class: 'st-dot', r: 4, visibility: 'hidden' });
        const tip = el('p', '', 'hint'); tip.textContent = 'Point at the line for a moment\'s value.'; box.append(tip);
        svg.addEventListener('pointermove', e => {
            const r = svg.getBoundingClientRect(), x = (e.clientX - r.left) * w / r.width;
            const p = points.reduce((a, b) => Math.abs(X(b[0]) - x) < Math.abs(X(a[0]) - x) ? b : a);
            for (const k of ['x1', 'x2']) cross.setAttribute(k, X(p[0]));
            dot.setAttribute('cx', X(p[0])); dot.setAttribute('cy', Y(p[1]));
            cross.setAttribute('visibility', 'visible'); dot.setAttribute('visibility', 'visible');
            tip.textContent = `${day(p[0])} UTC: ${fmt(p[1])} gp`;
        });
    }

    /** Where a flagged player's last clicks were on their window. */
    function dots(clicks) {
        const w = 260, xs = clicks.map(c => c[1]), ys = clicks.map(c => c[2]), W = Math.max(765, ...xs) + 5, H = Math.max(503, ...ys) + 5, h = Math.round(w * H / W);
        const box = el('figure', null, 'st-dots');
        const svg = node(box, 'svg', { viewBox: `0 0 ${W} ${H}`, width: w, height: h, role: 'img', 'aria-label': `The last ${clicks.length} clicks on the game window` });
        const spots = new Map();
        for (const [, x, y] of clicks) spots.set(`${x},${y}`, (spots.get(`${x},${y}`) || 0) + 1);
        for (const [k, n] of spots) { const [x, y] = k.split(','); const c = node(svg, 'circle', { cx: x, cy: y, r: 8 + Math.min(16, Math.sqrt(n) * 2) }); node(c, 'title', {}, `${n} clicks at ${x}, ${y}`); }
        box.append(el('figcaption', `Last ${clicks.length} clicks on ${spots.size} different pixels`, 'dim'));
        return box;
    }

    /** A week of play, a row a day and a column an hour on the viewer's own clock: the brighter, the more of the hour was played. */
    function week(w) {
        const box = el('figure', null, 'st-week'), rows = new Map(), size = 11, left = 52;
        w.minutes.forEach((m, i) => { const t = new Date(w.from + i * 36e5), day = `${String(t.getMonth() + 1).padStart(2, '0')}-${String(t.getDate()).padStart(2, '0')}`; if (!rows.has(day)) rows.set(day, []); rows.get(day).push([t.getHours(), m]); });
        const W = left + 24 * size, H = 16 + rows.size * size, all = w.minutes.reduce((a, b) => a + b, 0);
        const svg = node(box, 'svg', { viewBox: `0 0 ${W} ${H}`, width: W, height: H, role: 'img', 'aria-label': `${time(all)} played in the last 7 days, hour by hour` });
        for (const h of [0, 6, 12, 18]) node(svg, 'text', { class: 'st-tick', x: left + h * size, y: 11 }, String(h).padStart(2, '0'));
        [...rows].forEach(([day, hours], r) => {
            node(svg, 'text', { class: 'st-tick', x: 0, y: 16 + r * size + 10 }, day);
            for (const [h, m] of hours) node(node(svg, 'rect', { class: 'st-hour', x: left + h * size, y: 16 + r * size, width: size - 1, height: size - 1, 'fill-opacity': m ? 0.2 + 0.8 * Math.min(60, m) / 60 : 0.06 }), 'title', {}, `${day} ${String(h).padStart(2, '0')}:00, ${m} min played`);
        });
        box.append(el('figcaption', `Last 7 days by the hour, your time: ${time(all)} played`, 'dim'));
        return box;
    }

    // ---- Players ----

    let find = '', show = '';
    const OURS = { staff: "staff's own", bot: 'our bot', home: "from a staff member's home" };
    async function players() {
        const d = await post('players', { find, show });
        if (!d.ok) { fill('#st-list', [], why(d)); return; }
        list = d.accounts;
        q('#st-count').textContent = `${fmt(list.length)}${d.more ? ' shown, more match: type part of a name' : ' accounts'}`;
        fill('#st-list', list.map(a => [link(a.name), a.role === 'player' ? '' : a.role, a.online ? 'online' : stamp(a.lastLogin), stamp(a.created).slice(0, 10),
            [OURS[a.ours], a.banned && 'banned ' + until(a.banned), a.muted && 'muted ' + until(a.muted), a.flag && `bot flag (${a.flag})`].filter(Boolean).join(', '), a.worth == null ? '-' : short(a.worth)]), 'No accounts.');
    }

    // what may be done to the player open: the portal action, whether it takes a time, a typed name, a must-give reason, and what it says first
    const DO = {
        kick: { label: 'Kick from game' }, mute: { label: 'Mute', timed: true }, unmute: { label: 'Unmute' }, ban: { label: 'Ban account', timed: true }, unban: { label: 'Unban account' },
        ipban: { label: 'Ban their address', timed: true, ask: 'Ban the address {name} last played from? Everyone who plays from it is kept out.' }, unipban: { label: 'Unban their address', address: true },
        signout: { label: 'Sign out everywhere' }, sendhome: { label: 'Send home' }, note: { label: 'Write a note', must: true }, reset: { label: 'Email a password reset link' },
        twofactor_reset: { label: 'Reset two-factor', ask: 'Turn two-factor off for {name}? Their password alone will sign them in.' }, rename: { label: 'Rename', typed: 'name', typedLabel: 'New name' },
        role: { label: 'Set role', role: true }, delete_character: { label: 'Delete character', typed: 'confirm', typedLabel: 'Type the name again', must: true, ask: 'Delete the character {name}? This cannot be undone.' },
        delete: { label: 'Delete whole account', typed: 'confirm', typedLabel: 'Type the name again', must: true, ask: 'Delete the account {name} and every character it has? This cannot be undone.' } };
    function shape() {
        const f = q('#st-do'), a = DO[f.action.value] || {};
        f.duration.parentElement.hidden = !a.timed; f.role.parentElement.hidden = !a.role;
        f.typed.parentElement.hidden = !a.typed; q('#st-typed').textContent = a.typedLabel || '';
        q('#st-why').textContent = a.must ? 'Reason (needed)' : 'Reason';
    }

    /** Back from one player to the list. */
    function closed() { q('#st-one').hidden = true; q('#st-all').hidden = false; current = null; }

    async function open(name) {
        if (q('[data-pane="players"]').hidden) { go('players', false); players(); }
        say('#st-msg', `Opening ${shown(name)}...`);
        const d = await post('player', { target: name, days });
        if (!d.ok) return say('#st-msg', why(d), true);
        say('#st-msg', ''); say('#st-do-msg', '');
        current = d;
        q('#st-title').textContent = shown(d.account);
        facts('#st-facts', [d.login !== d.account && ['A character of', link(d.login)], ['Role', d.role], ['Now', d.here ? 'in this world' : 'not in this world'], ['Created', stamp(d.created) + ' UTC'], ['Last login', stamp(d.lastLogin) + ' UTC'],
            ['Banned', d.banned ? until(d.banned) : 'no'], ['Muted', d.muted ? until(d.muted) : 'no'], ['Email', { none: 'none', confirmed: 'confirmed', unconfirmed: 'set, not confirmed' }[d.email]],
            ['Two-factor', d.twofactor ? 'on' : 'off'], d.names.length > 1 && ['All its names', d.names.map(shown).join(', ')], d.address != null && ['Last address', d.address || 'none yet']]);
        const f = q('#st-do'); f.reset();
        f.action.replaceChildren(...Object.entries(DO).filter(([a]) => may(a)).map(([a, x]) => { const o = el('option', x.label); o.value = a; return o; }));
        shape();
        q('#st-alts').textContent = '';
        const b = d.bot;
        facts('#st-bot', [['Points now', String(b.points)], ['Signs now', b.signs.length ? b.signs.map(s => `${s.label}: ${s.text}`).join('. ') : 'none'], [`Last ${b.minutes} minutes`, `${fmt(b.clicks)} clicks, ${fmt(b.actions)} actions`],
            ['Played without a break', time(b.straight)], ['Played in 24 hours', time(b.day)]]);
        q('#st-week').replaceChildren(week(b.week));
        q('#st-flags').replaceChildren(...d.flags.map(x => flag(x)));
        gold(d.gold);
        fill('#st-log', d.log.map(e => [when(e.at), shown(e.actor), e.action, e.until > 1e12 ? until(e.until) : '', e.reason]), 'Nothing logged.');
        q('#st-one').hidden = false; q('#st-all').hidden = true;
        line(q('#st-line'), d.gold.worth); // drawn once it has a width
        q('#st-one').scrollIntoView({ block: 'start' });
    }

    function gold(g) {
        const h = g.held;
        facts('#st-worth', h ? [['Net worth', fmt(h.total) + ' gp'], ['Of it coins', fmt(h.coins) + ' gp'], ['Where', Object.entries(h.places).map(([k, v]) => `${k} ${short(v)}`).join(', ')], ['Looked at', stamp(h.seen) + ' UTC']]
            : [['Net worth', 'Not looked at yet: it is noted when they next log in.']]);
        const sum = l => l.reduce((n, x) => n + x.amount, 0), inn = sum(g.income.in), out = sum(g.income.out), change = g.change;
        const bots = l => sum(l.filter(x => /^bot_/.test(x.source))); // coins traded or staked with a bot stand among the dealings too
        facts('#st-from', [['Change in net worth', signed(change)], ['Coins made', signed(inn)], ['Coins spent', signed(-out)], ['Got from players', signed(g.got)], ['Gave to players', signed(-g.gave)],
            change != null && ['The rest', `${signed(change - inn + bots(g.income.in) + out - bots(g.income.out) - g.got + g.gave)} (items found, made or used up, bought or sold on the exchange, and prices that moved)`]]);
        const total = side => side.map(x => [source(x.source), fmt(x.amount)]);
        fill('#st-in', total(g.income.in), 'None in this time.'); fill('#st-out', total(g.income.out), 'None in this time.');
        fill('#st-partners', g.partners.map(p => [/ \(bot\)$/.test(p.name) ? p.name : link(p.name), fmt(p.times), fmt(p.got), fmt(p.gave)]), 'Nothing passed between them and other players.');
        fill('#st-moves', g.moves.map(move), 'No movements in this time.');
        fill('#st-sales', g.sales.map(s => [s.sold ? 'Sold' : 'Bought', `${fmt(s.amount)} x ${s.name}`, s.bots ? 'game\'s stock' : 'players', fmt(s.coins)]), 'Nothing sold or bought in this time.');
        fill('#st-offers', g.offers.map(o => [o.sell ? 'Sell' : 'Buy', o.name, `${fmt(o.done)} of ${fmt(o.amount)}`, fmt(o.price), o.state, when(o.at)]), 'No offers.');
        fill('#st-top', h ? h.top.slice(0, 40).map(i => [`${fmt(i.amount)} x ${i.name}`, i.place, fmt(i.value)]) : [], 'Nothing yet.');
        fill('#st-ledger', h && h.ledger ? h.ledger.map(x => { const [k, ...r] = String(x.source).split(':'); return [{ in: 'In', out: 'Out', took: 'Picked up' }[k] || k, source(r.join(':')), fmt(x.amount)]; }) : [], 'Nothing yet.');
        press('#st-days', 'days', days);
    }
    /** A movement's cells: when, what, from, to, what was given and what came back, and how much more one way. */
    function move(m) {
        const who = (n, player) => player ? link(n) : n || '-';
        const net = el('b', short(m.gave - m.back)); if (!m.big) net.className = 'st-small'; if (m.big) net.title = 'A big movement';
        const text = (l, v) => { const s = el('span', l.length ? items(l) : '-'); s.append(el('small', v ? fmt(v) + ' gp' : '')); return s; };
        return [when(m.at), m.label, who(m.from, m.fromPlayer), who(m.to, m.toPlayer), text(m.gaveItems, m.gave), text(m.backItems, m.back), net];
    }

    async function act(e) {
        e.preventDefault();
        const f = e.currentTarget, a = f.action.value, x = DO[a], name = current.account, reason = f.reason.value.trim();
        if (x.must && !reason) return say('#st-do-msg', 'Write the reason first: it goes in the log.', true);
        if (x.typed && !f.typed.value.trim()) return say('#st-do-msg', x.typedLabel + ' first.', true);
        if (x.address && !current.address) return say('#st-do-msg', 'No address known.', true);
        if (x.ask && !confirm(x.ask.replace('{name}', shown(name)))) return;
        const body = { target: x.address ? current.address : name, reason };
        if (x.timed) body.duration = f.duration.value;
        if (x.role) { body.account = name; body.role = f.role.value; }
        if (x.typed) body[x.typed] = f.typed.value.trim();
        const d = await busy(q('#st-do button[type=submit]'), () => post(a, body));
        if (!d.ok) return say('#st-do-msg', why(d), true);
        players();
        if (a === 'delete' || a === 'delete_character') { closed(); return say('#st-msg', d.message); }
        await open(a === 'rename' ? f.typed.value.trim() || body.name : name);
        say('#st-do-msg', d.message);
    }

    // ---- Overview ----

    async function attention() {
        const none = () => ({});
        // the two queues of the other tabs are counted here too, where this sign-in may see them
        const [d, r, b] = await Promise.all([post('attention'), may('reports') ? post('reports') : none(), may('bugreports') ? post('bugreports', { handled: false }) : none()]);
        if (!d.ok) return say('#at-msg', why(d), true);
        say('#at-msg', d.watching && d.recording ? '' : `${d.watching ? '' : 'Watching for bots is off (Bot watch, Settings). '}${d.recording ? '' : 'Recording gold is off (Gold, Settings).'}`, true);
        const n = d.count, many = (k, one, more) => `${fmt(k)} ${k === 1 ? one : more}`;
        q('#at-say').textContent = `${n ? many(n, 'player', 'players') + ' to look at' : 'No player needs a look'}. ${many(d.played, 'player', 'players')} played in the last 24 hours, ${fmt(d.online)} on now.`;
        q('#staff-tabs [data-tab="attention"]').textContent = n ? `Overview (${n})` : 'Overview';
        const also = [[(r.reports || []).filter(x => x.open).length, 'abuse report', 'moderation'], [(b.reports || []).length, 'bug report or idea', 'playerreports']].filter(([k]) => k);
        q('#at-also').replaceChildren(...also.flatMap(([k, l, tab]) => { const x = el('button', `${fmt(k)} ${k === 1 ? l : l.replace('report', 'reports').replace('idea', 'ideas')} waiting`, 'btn'); x.type = 'button'; x.addEventListener('click', () => go(tab)); return [x, ' ']; }));
        q('#at-list').replaceChildren(...d.players.map(card));
    }
    /** One player to look at: the reasons, a flagged one's signs and week, and what to do about it. */
    function card(p) {
        const box = el('div', null, 'st-flag' + (p.first ? ' first' : '')), text = el('div'), head = el('h3'), ul = el('ul'), row = el('p', null, 'row');
        head.append(link(p.name)); if (p.first) head.append(' ', el('span', 'look here first', 'st-first'));
        for (const r of p.reasons) {
            const li = el('li'); li.append(el('b', r.label), r.text ? `: ${r.text}` : '');
            r.players.forEach((n, i) => li.append(i ? ', ' : ' ', / \(bot\)$/.test(n) ? n : link(n)));
            if (p.flag && r === p.reasons[0]) { const s = el('ul'); for (const x of p.flag.signs) s.append(el('li', `${x.label}: ${x.text}`)); li.append(s); }
            ul.append(li);
        }
        const look = el('button', 'Open player', 'btn primary'), fine = el('button', 'Nothing wrong', 'btn');
        look.type = fine.type = 'button'; look.dataset.player = p.name;
        fine.addEventListener('click', async () => {
            const d = await busy(fine, () => post('handled', { target: p.name }));
            if (!d.ok) return say('#at-msg', why(d), true);
            await attention(); say('#at-msg', d.message);
        });
        row.append(look, ' ', fine); text.append(head, ul, row); box.append(text);
        if (p.flag) box.append(week(p.flag.week));
        return box;
    }

    // ---- Bot watch ----

    function flag(x) {
        const box = el('div', null, 'st-flag'), text = el('div'), head = el('h3');
        head.append(link(x.name), ` ${x.points} points` + (x.state === 'open' ? '' : `, ${x.state} by ${shown(x.actor)}`));
        const ul = el('ul'); for (const s of x.signs) ul.append(el('li', `${s.label}: ${s.text}`));
        text.append(head, ul, el('p', `First ${when(x.first)}, last ${when(x.last)} UTC, at ${x.place}.` + (x.note ? ` Note: ${x.note}` : ''), 'dim'));
        if (x.state === 'open' && may('botflag')) {
            const row = el('p', null, 'row'), note = el('input'); note.placeholder = 'Note (optional)'; note.maxLength = 200; note.setAttribute('aria-label', 'Note');
            for (const [v, l] of [['cleared', 'Clear: not a bot'], ['confirmed', 'Confirm: a bot']]) {
                const b = el('button', l, 'btn'); b.type = 'button';
                b.addEventListener('click', async () => {
                    const d = await busy(b, () => post('botflag', { id: x.id, verdict: v, reason: note.value.trim() }));
                    const m = el('p', d.ok ? d.message : why(d), 'msg ' + (d.ok ? 'good' : 'bad'));
                    if (d.ok) box.replaceChildren(m); else text.append(m);
                });
                row.append(b, ' ');
            }
            text.append(note, row);
        }
        box.append(text); if (x.week) box.append(week(x.week)); if (x.clicks && x.clicks.length) box.append(dots(x.clicks));
        return box;
    }
    async function bots() {
        const d = await post('botwatch');
        if (!d.ok) return say('#bw-msg', why(d), true);
        say('#bw-msg', d.watching ? '' : 'Watching is off (settings below).', !d.watching);
        q('#bw-open').replaceChildren(...(d.open.length ? d.open.map(flag) : [el('p', 'No flags waiting.', 'dim')]));
        fill('#bw-online', d.online.map(p => [link(p.name), `${p.points} of ${d.needed}`, p.signs.map(s => s.label).join(', '), fmt(p.clicks), fmt(p.actions), time(p.straight), time(p.day)]), 'Nobody on.');
        fill('#bw-answered', d.answered.map(x => [when(x.last), link(x.name), x.state, shown(x.actor), x.signs.map(s => s.label).join(', '), x.note || '']), 'None yet.');
        settings('bots');
    }

    // ---- Gold ----

    let span = 7, kind = '';
    async function wealth() {
        const d = await post('gold', { days: span, kind, least: Number(q('#gd-least').value) || 0 });
        if (!d.ok) return say('#gd-msg', why(d), true);
        say('#gd-msg', d.recording ? '' : 'Recording is off (settings below).', !d.recording);
        facts('#gd-facts', [['Players seen', fmt(d.players)], ['Net worth, all together', fmt(d.total) + ' gp'], ['Of it coins', fmt(d.coins) + ' gp']]);
        const row = p => [link(p.name), fmt(p.total), fmt(p.coins), signed(p.change), when(p.seen)];
        fill('#gd-rich', d.richest.map(row), 'Nobody looked at yet.'); fill('#gd-risen', d.risen.map(row), 'Nobody rose in this time.');
        const pick = q('#gd-kind');
        if (pick.options.length < 2) for (const k of d.kinds) { const o = el('option', k.label); o.value = k.kind; pick.append(o); }
        fill('#gd-moves', d.moves.map(move), 'No movements in this time.');
        fill('#gd-in', d.income.in.map(x => [source(x.source), fmt(x.amount)]), 'None in this time.'); fill('#gd-out', d.income.out.map(x => [source(x.source), fmt(x.amount)]), 'None in this time.');
        press('#gd-days', 'days', span);
        settings('gold');
    }

    // ---- Economy ----

    let reach = 7;
    async function economy() {
        const d = await post('economy', { days: reach });
        if (!d.ok) return say('#ec-msg', why(d), true);
        say('#ec-msg', d.recording ? '' : 'Recording is off (Gold, Settings): nothing here is being checked.', !d.recording);
        press('#ec-days', 'days', reach);
        const n = d.events.length;
        q('#ec-say').textContent = n ? `${fmt(n)} ${n === 1 ? 'thing' : 'things'} to look at, worst first.` : d.looks ? 'Nothing suspicious.' : 'Nothing checked yet: players are looked at from their next login.';
        q('#ec-list').replaceChildren(...d.events.map(event));
        q('#ec-checked').textContent = d.looks ? `Checked since ${stamp(d.since)} UTC: ${fmt(d.looks)} of ${fmt(d.players)} players on record, looked at when they log in and out and every ten minutes between, for coins and items from nowhere, exchange collections over what went in, and hours above ${short(d.fast)} gp; and every coin source against its usual hour.` : '';
        q('#ec-staff').hidden = !d.staff.length;
        q('#ec-staff summary').textContent = `Staff accounts and test tools, kept apart (${fmt(d.staff.length)})`;
        q('#ec-staff-list').replaceChildren(...d.staff.map(event));
        fill('#ec-nowhere', d.nowhere.map(x => [link(x.name), x.coins ? fmt(x.coins) : '-', x.items.length ? items(x.items) : '-', when(x.at)]), 'None in this time.');
        q('#ec-pace').textContent = `What a player's things rose by in an hour at one price list, without rare drops and what other players gave.` + (d.pace ? ` Nineteen in twenty hours played here make ${short(d.pace)} gp or less.` : '');
        fill('#ec-fast', d.fastest.map(x => { const b = el('b', fmt(x.gp)); if (x.gp < d.fast) b.className = 'st-small'; return [link(x.name), b, fmt(x.usual), fmt(x.hours), when(x.at)]; }), 'No hours recorded in this time.');
        const share = k => { const s = d.shares.find(x => x.top === k); return s ? s.pct + '%' : '-'; };
        q('#ec-stats').replaceChildren(...[['Net worth', short(d.total)], ['Of it coins', short(d.coins)], ['Held by the richest', share(1)], ['Held by the richest 10', share(10)]].map(([k, v]) => { const b = el('div'); b.append(el('dt', k), el('dd', v)); return b; }));
        line(q('#ec-total'), d.line.map(p => [p[0], p[1]]), 'Net worth, all together,'); line(q('#ec-coins'), d.line.map(p => [p[0], p[2]]), 'Coins, all together,');
        const flow = x => { const b = el('b', fmt(x.peak)); if (!x.high) b.className = 'st-small'; const s = el('span'); s.append(b, el('small', when(x.peakAt))); return [source(x.source), fmt(x.amount), fmt(x.usual), s]; };
        fill('#ec-in', d.flows.in.map(flow), 'None in this time.'); fill('#ec-out', d.flows.out.map(flow), 'None in this time.');
        fill('#ec-rares', d.rares.map(r => { const b = el('b', r.rise ? '+' + fmt(r.rise) : '-'); if (!r.jump) b.className = 'st-small'; const s = el('span'); s.append(b, r.rise ? el('small', String(r.day).slice(5)) : ''); return [r.name, fmt(r.now), signed(r.change), s]; }), 'No item worth enough is held yet.');
        q('#ec-blind').replaceChildren(...d.blind.map(t => el('li', t)));
        settings('economy');
    }
    /** One suspicious event: who, how much, when, why, and what to do about it. */
    function event(x) {
        const box = el('div', null, 'st-flag st-event' + (x.first ? ' first' : '')), text = el('div'), head = el('h3');
        if (x.name) head.append(link(x.name), ' '); const [way, key] = x.label.split(':'); head.append(`${way === 'in' ? 'Coins in, ' + source(key) : way === 'out' ? 'Coins out, ' + source(key) : x.label}: ${short(x.amount)} gp`);
        if (x.items.length) { const what = el('span', null, 'dim st-small'); what.append(' ', items(x.items)); head.append(what); }
        const told = el('p', x.text); x.players.forEach((n, i) => told.append(i ? ', ' : ' ', link(n)));
        told.append(' ', el('span', `${when(x.from)} to ${x.from.slice(0, 10) === x.to.slice(0, 10) ? when(x.to).slice(-5) : when(x.to)} UTC`, 'dim')); text.append(head, told);
        box.append(text);
        if (x.name) {
            const row = el('p', null, 'row'), look = el('button', 'Open player', 'btn primary'); look.type = 'button'; look.dataset.player = x.name; row.append(look);
            if (may('handled')) {
                const fine = el('button', 'Nothing wrong', 'btn'); fine.type = 'button';
                fine.addEventListener('click', async () => { const d = await busy(fine, () => post('handled', { target: x.name })); if (!d.ok) return say('#ec-msg', why(d), true); await economy(); say('#ec-msg', d.message); });
                row.append(' ', fine);
            }
            box.append(row);
        }
        return box;
    }

    // ---- what the two look for ----

    async function settings(group) {
        const d = await post('tool_settings');
        const box = q(`#set-${group}`);
        if (!d.ok) return box.replaceChildren(el('p', why(d), 'dim'));
        const owner = may('tool_save'), table = el('table', null, 'admin-table dials'), body = el('tbody');
        for (const s of d.settings.filter(s => s.group === group || s.group === 'both')) {
            const tr = el('tr'), a = el('td'), b = el('td'), i = el('input');
            a.append(el('b', s.label), el('small', `${s.about} Starts at ${fmt(s.start)}.`));
            Object.assign(i, { type: 'number', min: s.least, max: s.most, step: 1, value: s.value, disabled: !owner }); i.dataset.setting = s.name; i.dataset.was = s.value; i.setAttribute('aria-label', s.label);
            b.append(i); tr.append(a, b); body.append(tr);
        }
        table.append(body); box.replaceChildren(table);
        if (group === 'bots') for (const k of new Set(d.signs.map(s => s.kind))) box.append(el('p', `${k}: ${d.signs.filter(s => s.kind === k).map(s => `${s.label} ${s.points}`).join(', ')}.`, 'hint'));
        const m = el('p', owner ? '' : 'An owner changes these.', 'msg'); m.setAttribute('role', 'status');
        if (owner) {
            const b = el('button', 'Save settings', 'btn primary'); b.type = 'button';
            b.addEventListener('click', async () => {
                const wanted = {}; for (const i of box.querySelectorAll('[data-setting]')) if (i.value !== i.dataset.was) wanted[i.dataset.setting] = Number(i.value);
                const r = await busy(b, () => post('tool_save', { settings: wanted }));
                if (r.ok) for (const i of box.querySelectorAll('[data-setting]')) i.dataset.was = i.value;
                m.textContent = r.ok ? r.message : why(r); m.className = 'msg ' + (r.ok ? 'good' : 'bad');
            });
            box.append(b);
        }
        box.append(m);
    }

    function wire() {
        wired = true;
        for (const p of ['attention', 'players', 'botwatch', 'gold', 'economy']) q(`[data-pane="${p}"]`).addEventListener('click', e => { const b = e.target.closest('button[data-player]'); if (b) open(b.dataset.player); });
        q('#st-find').addEventListener('submit', e => { e.preventDefault(); find = e.currentTarget.find.value.trim(); closed(); players(); });
        q('#st-show').addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; show = b.dataset.show; press('#st-show', 'show', show); closed(); players(); });
        q('#st-do').addEventListener('submit', act); q('#st-do').action.addEventListener('change', shape);
        q('#st-close').addEventListener('click', () => { closed(); });
        q('#st-look').addEventListener('click', async e => {
            const d = await busy(e.currentTarget, () => post('alts', { target: current.account }));
            q('#st-alts').textContent = !d.ok ? why(d) : d.others.length ? `Also last played from there${d.addressBanned ? ' (address banned)' : ''}: ${d.others.map(shown).join(', ')}.` : 'No other account last played from there.';
        });
        q('#st-days').addEventListener('click', async e => {
            const b = e.target.closest('button'); if (!b || !current) return;
            days = Number(b.dataset.days);
            const d = await post('player', { target: current.account, days, part: 'gold' });
            if (!d.ok) return say('#st-msg', why(d), true);
            gold(d.gold); line(q('#st-line'), d.gold.worth);
        });
        q('#gd-days').addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; span = Number(b.dataset.days); wealth(); });
        q('#ec-days').addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; reach = Number(b.dataset.days); economy(); });
        q('#gd-kind').addEventListener('change', e => { kind = e.currentTarget.value; wealth(); });
        q('#gd-find').addEventListener('submit', e => { e.preventDefault(); wealth(); });
        q('#bw-again').addEventListener('click', bots); q('#at-again').addEventListener('click', attention);
    }

    // site.js's portal calls this when one of these tabs is shown: its own post (the world picked rides along), what the
    // sign-in may do, and its way to show another tab (load: whether that tab loads afresh)
    window.staffTools = (tab, portal) => {
        ({ post, may, go } = portal);
        if (!wired) wire();
        ({ players: () => { closed(); players(); }, attention, botwatch: bots, gold: wealth, economy })[tab]();
    };
})();
