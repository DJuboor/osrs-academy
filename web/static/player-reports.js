// The staff portal's Player reports tab (pages/admin.html; shown where the world answers bugreports, bugreport,
// bugreport_zip and bugreport_done: server platform.live.PlayerReports, world.player_reports).
// Players' words are data: every one goes in as text, never as HTML.
(() => {
    const q = s => document.querySelector(s);
    const el = (tag, text, cls) => { const e = document.createElement(tag); if (text != null) e.textContent = text; if (cls) e.className = cls; return e; };
    const size = n => n >= 1 << 20 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB';
    const when = s => s ? String(s).slice(0, 16).replace('T', ' ') : '';
    const kindName = k => k === 'feature' ? 'Feature request' : 'Bug report';
    // a bot's report (source "bot"): older ones did not keep who sent them
    const from = r => r.player || (r.source === 'bot' ? 'not recorded' : 'login screen');
    const why = d => d.why || ({ role: 'Only an administrator or owner reads player reports.', session: 'Your sign-in has ended: sign in again.',
        limit: 'Too many requests: wait a minute.', unavailable: 'The world is not answering.', code: 'Reload the page for your two-factor code.' })[d.error] || 'That did not work.';
    const IMAGES = ['image/jpeg', 'image/png'];
    const ZIP_NAME = /^[A-Za-z0-9_-]{1,80}\.zip$/;
    let post = null, show = 'open', kind = '', list = [], current = null, wired = false;

    function say(text, bad) { const m = q('#pr-msg'); m.textContent = text || ''; m.className = 'msg' + (bad ? ' bad' : text ? ' good' : ''); }

    function draw() {
        const body = q('#pr-list');
        body.textContent = '';
        const rows = list.filter(r => !kind || r.kind === kind);
        if (!rows.length) {
            const tr = el('tr'), td = el('td', show === 'open' ? 'No reports waiting.' : 'No reports.', 'dim');
            td.colSpan = 6; tr.append(td); body.append(tr);
            return;
        }
        for (const r of rows) {
            const tr = el('tr');
            const b = el('button', 'Open', 'btn'); b.type = 'button'; b.dataset.open = r.id;
            const k = el('td', (r.source === 'bot' ? 'Bot report' + (r.bot ? ': ' + r.bot : '') : kindName(r.kind)) + (r.handled ? ' (handled)' : ''));
            tr.append(el('td', when(r.time)), k, el('td', from(r)), el('td', r.text), el('td', size(r.bytes)));
            const last = el('td'); last.append(b); tr.append(last);
            body.append(tr);
        }
    }

    async function load() {
        say('');
        const d = await post('bugreports', { handled: show === 'all' });
        if (!d.ok) { list = []; draw(); return say(why(d), true); }
        list = d.reports;
        q('#pr-count').textContent = `${d.open} waiting (${size(d.waiting_bytes)} of ${size(d.waiting_max)}), ${d.handled} handled`;
        draw();
    }

    // what the bot was doing and the clues to why (server platform.bots.BotLog.summary)
    function bot(b) {
        const box = q('#pr-bot');
        box.textContent = ''; box.hidden = !b;
        if (!b) return;
        const row = (k, v) => { if (v) box.append(el('p', `${k}: ${v}`)); };
        box.append(el('h3', 'The bot'));
        row('Name', b.name);
        row('Runs', [b.kind, b.runs].filter(Boolean).join(', '));
        row('Doing', b.doing);
        row('Going to', b.goal);
        row('Fighting', b.fighting);
        row('Where', [b.at, b.place].filter(Boolean).join(', '));
        const clues = Array.isArray(b.clues) ? b.clues : b.clues ? [b.clues] : [];
        box.append(el('h3', 'Clues'));
        const ul = el('ul');
        for (const c of clues.length ? clues : ['Nothing stands out: see bot-history.txt below.']) ul.append(el('li', String(c)));
        box.append(ul);
    }

    async function open(id) {
        say('Opening ' + id + '...');
        const d = await post('bugreport', { target: id });
        if (!d.ok) return say(why(d), true);
        say('');
        current = d;
        const r = d.report || {};
        q('#pr-title').textContent = `${r.source === 'bot' ? 'Bot report' : kindName(r.kind)}, from: ${from(r)}, ${when(r.time)} UTC (${d.id})`;
        q('#pr-done').textContent = d.handled ? 'Open again' : 'Mark handled';
        q('#pr-text').textContent = r.text || '';
        bot(r.source === 'bot' ? r.bot : null);
        const screens = q('#pr-screens'), files = q('#pr-files');
        screens.textContent = ''; files.textContent = '';
        for (const f of d.files) {
            if (IMAGES.includes(f.type) && /^[A-Za-z0-9+/]*={0,2}$/.test(f.data || '')) { // only a JPEG or PNG, only base64
                const img = el('img'); img.src = `data:${f.type};base64,${f.data}`; img.alt = f.name; img.style.maxWidth = '100%'; img.style.border = '1px solid #444';
                screens.append(el('h3', f.name), img);
            } else {
                const det = el('details'), sum = el('summary', `${f.name} (${size(f.bytes)})`);
                det.append(sum);
                if (f.type === 'text') {
                    let t = f.text;
                    if (f.name.endsWith('.json')) { try { t = JSON.stringify(JSON.parse(t), null, 2); } catch (e) { /* shown as it is */ } }
                    const pre = el('pre', t + (f.cut ? '\n... (cut here: the zip holds the rest)' : ''));
                    pre.style.maxHeight = '32em'; pre.style.overflow = 'auto';
                    det.append(pre);
                } else det.append(el('p', 'In the zip only.', 'dim'));
                files.append(det);
            }
        }
        q('#pr-one').hidden = false;
        q('#pr-one').scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    async function zip() {
        if (!current) return;
        const d = await post('bugreport_zip', { target: current.id });
        if (!d.ok) return say(why(d), true);
        if (!ZIP_NAME.test(d.name || '')) return say('That report has an unexpected name.', true);
        const bytes = Uint8Array.from(atob(d.data), c => c.charCodeAt(0));
        const a = el('a'); a.href = URL.createObjectURL(new Blob([bytes], { type: 'application/zip' })); a.download = d.name;
        document.body.append(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(a.href), 10000);
    }

    async function done() {
        if (!current) return;
        const d = await post('bugreport_done', { target: current.id, open: current.handled });
        if (!d.ok) return say(why(d), true);
        q('#pr-one').hidden = true; current = null;
        await load();
        say(d.message);
    }

    function wire() {
        wired = true;
        q('#pr-list').addEventListener('click', e => { const b = e.target.closest('button[data-open]'); if (b) open(b.dataset.open); });
        q('#pr-filter').addEventListener('click', e => {
            const b = e.target.closest('button'); if (!b) return;
            show = b.dataset.show;
            for (const x of document.querySelectorAll('#pr-filter button')) x.classList.toggle('on', x === b);
            load();
        });
        q('#pr-kind').addEventListener('click', e => {
            const b = e.target.closest('button'); if (!b) return;
            kind = b.dataset.kind;
            for (const x of document.querySelectorAll('#pr-kind button')) x.classList.toggle('on', x === b);
            draw();
        });
        q('#pr-zip').addEventListener('click', zip);
        q('#pr-done').addEventListener('click', done);
        q('#pr-close').addEventListener('click', () => { q('#pr-one').hidden = true; current = null; });
    }

    // site.js's portal calls this when the tab is shown, with its own post (the world picked rides along)
    window.playerReports = (portalPost, world) => {
        post = portalPost;
        if (!wired) wire();
        const w = document.querySelector('#staff-world button.on');
        q('#pr-world').textContent = w ? 'on ' + w.textContent : '';
        q('#pr-one').hidden = true; current = null;
        load();
    };
})();
