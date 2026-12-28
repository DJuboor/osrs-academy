// The website's pages: each reads the server's small JSON APIs (web/serve.py). No framework, no build.
const $ = (sel, root = document) => root.querySelector(sel);
const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fmt = n => Number(n).toLocaleString('en-US');
// a count from a million up as the game's short form (75.33M, 2.06B, 1.20T), the whole number on hover; a tap swaps the two
const big = (n, unit = '') => {
    const v = Number(n), [d, l] = v >= 1e12 ? [1e12, 'T'] : v >= 1e9 ? [1e9, 'B'] : v >= 1e6 ? [1e6, 'M'] : [0, ''];
    return d ? `<span class="big" title="${fmt(v)}${unit}" data-short="${(v / d).toFixed(2)}${l}${unit}">${(v / d).toFixed(2)}${l}${unit}</span>` : fmt(v) + unit;
};
document.addEventListener('click', e => {
    const b = e.target.closest && e.target.closest('.big[data-short]');
    if (b) b.textContent = b.textContent === b.dataset.short ? b.title : b.dataset.short;
});
// a hiscores time in seconds as days, hours and minutes; null (a scripted bot's, never counted) is -
const spent = s => s == null || s < 60 ? '-' : s < 3600 ? Math.floor(s / 60) + 'm'
    : s < 86400 ? `${Math.floor(s / 3600)}h ${Math.floor(s / 60) % 60}m` : `${Math.floor(s / 86400)}d ${Math.floor(s / 3600) % 24}h`;
// whether players' AIs play here (config.yaml defaults.ai_play): off, no page says a word of it
const AI = document.body.dataset.ai === 'on';
// the shares a model (AI) and a player's own script (Bot) played, in percent; null (a scripted bot's: it is no AI) is -.
// A column of its own only where AI play is on
const share = (ai, bot) => ai == null ? '-' : `${ai}% / ${bot || 0}%`;
const shareCell = (ai, bot) => AI ? `<td>${share(ai, bot)}</td>` : '';
const SHARE = AI ? ['<abbr title="Share of XP gained with a model at the controls / with the player\'s own script">% AI / Bot</abbr>'] : [];
const shown = name => String(name).replace(/_/g, ' ').replace(/\b[a-z]/g, c => c.toUpperCase());
const get = async url => { const r = await fetch(url); return [r.status, await r.json().catch(() => ({}))]; };
const page = document.body.dataset.page;

for (const a of document.querySelectorAll('[data-nav]')) a.classList.toggle('on', a.dataset.nav === page);
// a link the config has not named yet (the repository, the write-up) is not offered
for (const a of document.querySelectorAll('a[data-needs]')) if (!a.getAttribute('href')) a.hidden = true;

// ---- the world list (home, worlds): who plays each world, by kind ----
// with AI play off the characters the world's own services play are all trained fighters: one Trained bots column
const KINDS = AI ? [['humans', 'Humans', 'People playing or watching now, each once'], ['ai', 'AI', 'Characters an AI or a player\'s own bot plays through MCP'],
    ['rl', 'RL agents', 'Our RL model, wherever it plays'], ['bots', 'Game bots', 'World\'s own bots']]
    : [['humans', 'Humans', 'People playing or watching now, each once'], ['rl', 'Trained bots', 'Trained fighters, wherever they play'], ['bots', 'Game bots', 'World\'s own bots']];
async function worlds() {
    const box = $('#worlds');
    const [, d] = await get('/api/worlds').catch(() => [0, {}]);
    const list = d.worlds || [];
    if (!AI) for (const w of list) if (w.kinds) { w.kinds.rl = (w.kinds.rl || 0) + (w.kinds.ai || 0); w.kinds.ai = 0; }
    const on = list.filter(w => w.online), sum = k => on.reduce((n, w) => n + ((w.kinds || {})[k] || 0), 0);
    if (box) {
        if (!list.length) { box.innerHTML = '<p class="dim">Worlds not answering.</p>'; return; }
        const cells = w => KINDS.map(([k]) => `<td>${fmt((w.kinds || {})[k] || 0)}</td>`).join('');
        box.innerHTML = '<table class="who"><thead><tr><th>World</th>' + KINDS.map(([, name, about]) => `<th><abbr title="${esc(about)}">${name}</abbr></th>`).join('') + '</tr></thead><tbody>'
            + list.map(w => `<tr class="${w.status === 'updating' ? 'updating' : w.online ? '' : 'off'}"><td><i class="dot"></i><b>World ${esc(String(w.number ?? w.id))} - ${esc(w.name)}</b><small>${esc(w.about)}</small></td>`
                + (w.online && w.status !== 'updating' ? cells(w) : `<td class="n" colspan="${KINDS.length}">${w.status === 'updating' ? 'Updating, back shortly' : 'Offline'}</td>`) + '</tr>').join('')
            + '</tbody>' + (on.length > 1 ? '<tfoot><tr><td>All worlds</td>' + KINDS.map(([k]) => `<td>${fmt(sum(k))}</td>`).join('') + '</tr></tfoot>' : '') + '</table>';
    }
    // the host's current incidents (its monitor's status file): one line each
    const news = $('#incidents'), incidents = d.incidents || [];
    if (news) {
        news.innerHTML = incidents.map(i => `<p><b>${esc(i.world || 'All worlds')}</b> ${esc(i.text)}${i.since ? ` <small>since ${esc(new Date(i.since * 1000).toUTCString().slice(5, 22))} UTC</small>` : ''}</p>`).join('');
        news.hidden = !incidents.length;
    }
    const online = $('#online');
    if (online && on.length) {
        online.innerHTML = '<dl>' + KINDS.map(([k, name]) => `<dt>${name}</dt><dd>${fmt(sum(k))}</dd>`).join('') + '</dl>';
        online.hidden = false;
    }
    if (page === 'home') holiday(on.map(w => w.event).filter(Boolean));
}

// ---- the holiday event (home, under the hero): the one running on a world, with its rares and how they are found; nothing between
// events or where no world has its holiday seasons on (world.holiday_seasons). HOLIDAY: what else each holiday
// has. The site's CSP takes no style attributes, so the drawing is all site.css's ----
const HOLIDAY = {
    halloween: 'Holiday visitors may also appear while you play. Diango in Draynor Village has the Halloween outfits for everyone who takes part.',
    christmas: 'Training also earns Christmas presents, and holiday visitors may appear while you play. Diango in Draynor Village has the Christmas outfits for everyone who takes part.',
    easter: 'Hunt for Easter eggs around the world too. Diango in Draynor Village has the Easter outfits for everyone who takes part.',
};
const dayOf = iso => new Date(iso + 'T00:00:00Z').toLocaleDateString('en-US', { month: 'long', day: 'numeric', timeZone: 'UTC' });
let holidayShown = '';
function holiday(events) {
    const e = events.find(x => x.on), key = JSON.stringify(e || null);
    if (key === holidayShown) return; // asked every 30 s: drawn again only when it changed
    holidayShown = key;
    $('#event')?.remove();
    if (!e || !HOLIDAY[e.season]) return;
    const box = document.createElement('section');
    box.id = 'event';
    box.className = `panel event on ${e.season}`;
    const rare = r => `<li><img src="/sprite/item/${Number(r.id)}.png" alt="" width="36" height="32"><b>${esc(r.name)}</b><span>1 in ${fmt(Number(Number(r.oneIn).toPrecision(3)))}</span></li>`;
    box.innerHTML = `<div class="ev-lights" aria-hidden="true">${'<i></i>'.repeat(24)}</div><div class="ev-drift" aria-hidden="true">${'<i></i>'.repeat(12)}</div>
        <p class="ev-now">Happening now</p><h2>${esc(e.title)} event</h2>${e.until ? `<p class="ev-until">On until ${dayOf(e.until)}</p>` : ''}
        <div class="ev-rares"><h3>Ultra rares you can find</h3><p>Train any skill. Every minute you gain experience is one roll, and this event is the only way to find them.</p>
        <ul>${e.rares.map(rare).join('')}</ul><p class="ev-odds">About this chance for each minute of training.</p></div>
        <p class="ev-more">${esc(HOLIDAY[e.season])}</p>`;
    $('.hero').after(box);
}
if ($('#worlds') || $('#online')) { worlds(); setInterval(worlds, 30000); }

// ---- copy buttons: data-copy holds the text, data-copy-from names the element that does ----
document.addEventListener('click', async e => {
    const b = e.target.closest('button.copy');
    if (!b) return;
    const text = b.dataset.copy ?? $('#' + b.dataset.copyFrom).textContent;
    if (b.classList.contains('icon')) {  // an icon: its label and a tick say it
        try { await navigator.clipboard.writeText(text); b.title = 'Copied'; } catch { b.title = 'Select and copy'; }
        b.classList.add('done');
        setTimeout(() => { b.title = 'Copy'; b.classList.remove('done'); }, 1500);
        return;
    }
    const was = b.textContent;
    try { await navigator.clipboard.writeText(text); b.textContent = 'Copied'; } catch { b.textContent = 'Select and copy'; }
    setTimeout(() => { b.textContent = was; }, 1500);
});

// ---- download ----
const MY_OS = /Mac/.test(navigator.userAgent) && !/iPhone|iPad/.test(navigator.userAgent) ? 'mac' : /Win/.test(navigator.userAgent) ? 'windows' : /Linux/.test(navigator.userAgent) && !/Android/.test(navigator.userAgent) ? 'linux' : '';
const mb = b => b ? Math.round(b / 1048576) + ' MB' : '';
// the download buttons, the visitor's own system first
const platformLinks = (list, cls = 'btn big') => list.map(p => `<a class="${cls}" href="${esc(p.url)}" download>${esc(p.name)}<span>${mb(p.size)}</span></a>`).join('');
const mineFirst = d => (d.platforms || []).slice().sort((a, b) => (b.key === MY_OS) - (a.key === MY_OS));
async function downloads() {
    const [, d] = await get('/api/downloads').catch(() => [0, {}]);
    $('#build').textContent = d.build ? `Build ${d.build}` + (d.shipped ? `, ${new Date(d.shipped).toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' })}` : '') : 'No build yet.';
    // each offered system's button and first-run steps go in its card; the visitor's own system is marked and opened
    for (const p of d.platforms || []) {
        const card = $(`.dl-card[data-os="${p.key}"]`);
        if (!card) continue;
        card.hidden = false; // a card a site offers only sometimes (Linux) shows once a ship placed its zip
        $('.get', card).innerHTML = platformLinks([p]).replace(`>${esc(p.name)}<`, '>Download<');
        // the zip's sha256 as the ship computed it, to check the download against
        if (p.sha256) $('.get', card).insertAdjacentHTML('afterend', `<p class="sum"><span class="dim">sha256</span> <code title="${esc(p.sha256)}">${esc(p.sha256.slice(0, 12))}...${esc(p.sha256.slice(-6))}</code> <button type="button" class="copy" data-copy="${esc(p.sha256)}">Copy</button></p>`);
        const how = $('.how', card); how.hidden = false; how.open = p.key === MY_OS;
    }
    const mine = MY_OS && $(`.dl-card[data-os="${MY_OS}"]`);
    if (mine) { mine.classList.add('mine'); $('h2', mine).insertAdjacentHTML('beforeend', '<span class="mine-tag">Yours</span>'); }
}
if (page === 'download') downloads();

// ---- bring your own AI: the one address, and the setup for each kind of client (each signs in in the browser) ----
function connect() {
    const url = $('#ai-url').textContent;
    $('#s-code').textContent = `claude mcp add --scope user --transport http runescape ${url}`;
    $('#s-desktop').textContent = url;
    $('#s-json').textContent = JSON.stringify({ mcpServers: { runescape: { url } } }, null, 2);
    const search = $('#tool-filter'), lists = [...document.querySelectorAll('#tools .tools')];
    search.hidden = !lists.length;
    search.addEventListener('input', () => {
        const term = search.value.trim().toLowerCase().replaceAll('_', ' ');
        let count = 0;
        for (const list of lists) {
            let matched = 0;
            for (const item of list.children) {
                item.hidden = !item.textContent.toLowerCase().replaceAll('_', ' ').includes(term);
                if (!item.hidden) matched++;
            }
            count += matched;
            const group = list.closest('details');
            group.hidden = !matched;
            group.open = !!term && !!matched;
        }
        $('#tool-count').textContent = !term ? '' : count ? count + (count === 1 ? ' tool found' : ' tools found') : 'No matching tools. Try a shorter name.';
    });
    for (const b of document.querySelectorAll('.tabs button')) b.addEventListener('click', () => {
        for (const x of document.querySelectorAll('.tabs button')) {
            x.classList.toggle('on', x === b);
            x.setAttribute('aria-pressed', String(x === b));
        }
        for (const s of document.querySelectorAll('.ai-connect .snippet[data-tab]')) s.hidden = s.dataset.tab !== b.dataset.tab;
    });
}
if (page === 'connect') connect();

// ---- the account forms: the world's rules, checked as they are typed and again by the world ----
// (core.net.registry.AccountRegister: invalidUsername, passwordProblem; rt4.AcademyLogin says the same words)
const PASSWORD_MAX = Number(document.body.dataset.passwordMax) || 50;
const RULE = {
    name: 'A name is 1 to 12 letters, numbers and spaces.', taken: 'Name taken.',
    password_length: `Passwords must be 5 to ${PASSWORD_MAX} characters.`,
    password: 'Passwords may use letters, numbers, symbols and spaces, but not start or end with a space.',
    keyboard: 'The game cannot type accented letters or emoji: use letters, numbers and symbols from a plain keyboard.',
    password_name: "Your password can't be your username.", again: "Passwords don't match.",
    email: 'Not an email address.',
    login: 'Username and password don\'t match.', link: 'Link expired or already used.',
    limit: 'Too many tries from this connection. Try again later.', unavailable: 'World not answering. Try again in a minute.',
    closed: 'Unavailable.', failed: 'Failed. Try again in a minute.',
    challenge: 'Human check failed. Try again.',
    code: 'Enter your two-factor code.', code_wrong: 'Code not right. Each works once: try the next one.', code_wait: 'Too many wrong codes. Wait ten minutes.',
    character_code: "Enter the character's two-factor code.", character_code_wrong: "The character's code is not right. Each works once: try the next one.",
};
const plain = s => s.toLowerCase().replace(/[_ ]/g, '');
const NAME = /^[A-Za-z0-9_ ]{1,12}$/, LOOKS_LIKE_EMAIL = /^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,189}\.[A-Za-z]{2,}$/;
// what is wrong with [pw] for the account [name], as RULE's key; a password still being typed is not yet too short
function passwordProblem(name, pw, done) {
    if (/[^ -~]/.test(pw)) return 'keyboard';
    if (pw.length > PASSWORD_MAX || (done && pw.length < 5)) return 'password_length';
    if (/^ /.test(pw) || (done && / $/.test(pw))) return 'password';
    if (done && name && plain(pw) === plain(name)) return 'password_name';
    return '';
}
// a field's hint: its rule (kept from the page), or what is wrong (red, the field marked invalid) or right (green)
function note(input, text = '', cls = '') {
    const h = $(`#${input.id}-hint`);
    h.dataset.rule ??= h.innerHTML;
    h.className = 'hint ' + cls;
    h.innerHTML = text || h.dataset.rule;
    if (cls === 'bad') input.setAttribute('aria-invalid', 'true'); else input.removeAttribute('aria-invalid');
}
const bad = input => input.getAttribute('aria-invalid') === 'true';
// a form's message line under its button
const say = (id, text, cls = '') => { const m = $(id); m.className = 'msg ' + cls; m.textContent = text; };
// Show reveals the password fields the button controls, and Hide covers them again
for (const b of document.querySelectorAll('button.show')) b.addEventListener('click', () => {
    const on = b.getAttribute('aria-pressed') !== 'true';
    for (const id of b.getAttribute('aria-controls').split(' ')) $('#' + id).type = on ? 'text' : 'password';
    b.setAttribute('aria-pressed', on); b.textContent = on ? 'Hide' : 'Show';
});
// a new password and its confirmation, checked as they are typed: a rule broken shows at once, "too short" and a
// mismatch once the field is left (or the form sent); check() says whether both pass
function newPassword(pw, again, name = () => '') {
    const left = new Set();
    function one(final) {
        const p = passwordProblem(name(), pw.value, final || left.has(pw));
        if (p) note(pw, RULE[p], 'bad'); else if (pw.value && (final || left.has(pw))) note(pw, '', 'ok'); else note(pw);
        const same = again.value === pw.value;
        if (again.value && !same && (final || left.has(again) || again.value.length >= pw.value.length)) note(again, RULE.again, 'bad');
        else if (!again.value && final) note(again, RULE.again, 'bad');
        else if (again.value && same) note(again, 'Passwords match.', 'ok');
        else note(again);
        return !p && same;
    }
    for (const f of [pw, again]) {
        f.addEventListener('input', () => one(false));
        f.addEventListener('blur', () => { if (f.value) { left.add(f); one(false); } });
    }
    return { check: () => one(true), say: key => note(pw, RULE[key] || RULE.failed, 'bad') };
}
// [button] busy while [work] runs: disabled, saying [label]; then as it was
async function busy(button, label, work) {
    const was = button.textContent;
    button.disabled = true; button.setAttribute('aria-busy', 'true'); button.textContent = label;
    try { return await work(); } finally { button.disabled = false; button.removeAttribute('aria-busy'); button.textContent = was; }
}
const firstBad = form => [...form.querySelectorAll('input')].find(bad);
const shownDone = el => { el.hidden = false; const h = $('[tabindex="-1"]', el); if (h) h.focus(); };

// ---- sign up ----
// Cloudflare Turnstile, when the site has its keys (data-turnstile: the site key): drawn only when Cloudflare wants a
// click (interaction-only), its token sent with the signup and checked by the server
function turnstile(box) {
    const key = document.body.dataset.turnstile;
    let id = null, token = '', waiting = [];
    if (!key) return { token: async () => '', reset() {} };
    const s = document.createElement('script');
    s.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
    s.async = true;
    s.onload = () => { id = window.turnstile.render(box, { sitekey: key, appearance: 'interaction-only',
        callback: t => { token = t; waiting.splice(0).forEach(f => f(t)); }, 'expired-callback': () => { token = ''; } }); };
    document.head.append(s);
    return {
        // the solved token, or a wait for it (at most 30 s: then the server says the check did not pass)
        token: () => token ? Promise.resolve(token) : new Promise(done => { waiting.push(done); setTimeout(() => done(''), 30000); }),
        reset() { token = ''; if (id !== null) window.turnstile.reset(id); },
    };
}
function signup() {
    const form = $('#signup'), go = $('button[type=submit]', form), challenge = turnstile($('#challenge'));
    const closed = () => { form.hidden = true; $('#signup-closed').hidden = false; };
    const taken = d => note(form.name, RULE.taken + ' Try ' + (d.suggestions || []).map(s => `<button type="button" data-name="${esc(s)}">${esc(shown(s))}</button>`).join(' '), 'bad');
    let asked = 0, free = '';
    async function checkName(final) {
        const name = form.name.value.trim(), mine = ++asked;
        free = '';
        if (!name) return final ? note(form.name, RULE.name, 'bad') : note(form.name);
        if (!NAME.test(name)) return note(form.name, RULE.name, 'bad');
        const [status, d] = await get('/api/name?name=' + encodeURIComponent(name)).catch(() => [0, {}]);
        if (mine !== asked) return;
        if (status === 503) return closed();
        if (d.available) { free = name; note(form.name, `${esc(shown(d.name))} is free.`, 'ok'); }
        else if (d.error === 'taken') taken(d);
        else if (d.error === 'name') note(form.name, RULE.name, 'bad');
        else note(form.name);
    }
    let timer;
    form.name.addEventListener('input', () => {
        clearTimeout(timer);
        if (form.name.value.trim() && !NAME.test(form.name.value.trim())) return note(form.name, RULE.name, 'bad');
        timer = setTimeout(checkName, 400);
    });
    form.name.addEventListener('blur', () => { clearTimeout(timer); if (form.name.value.trim() && free !== form.name.value.trim()) checkName(); });
    $('#name-hint').addEventListener('click', e => { if (e.target.dataset.name) { form.name.value = shown(e.target.dataset.name); checkName(); form.password.focus(); } });
    const pw = newPassword(form.password, form.again, () => form.name.value.trim());
    const email = () => { const v = form.email.value.trim(); if (v && !LOOKS_LIKE_EMAIL.test(v)) note(form.email, RULE.email, 'bad'); else note(form.email); };
    form.email.addEventListener('blur', email);
    form.email.addEventListener('input', () => { if (bad(form.email)) email(); });
    form.addEventListener('submit', async e => {
        e.preventDefault();
        say('#signup-msg', '');
        const name = form.name.value.trim();
        if (!NAME.test(name)) note(form.name, RULE.name, 'bad');
        pw.check(); email();
        if (firstBad(form)) return firstBad(form).focus();
        const body = JSON.stringify({ name, password: form.password.value, email: form.email.value.trim(), turnstile: await challenge.token() });
        const [status, d] = await busy(go, 'Creating account...', async () => {
            const r = await fetch('/api/signup', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body }).catch(() => null);
            return r ? [r.status, await r.json().catch(() => ({}))] : [0, { error: 'unavailable' }];
        });
        challenge.reset(); // a token is good for one signup
        if (status === 503) return closed();
        if (d.ok) return done(d.name);
        // the world's refusal goes to the field it is about; nothing typed is lost
        const field = { taken: form.name, name: form.name, email: form.email }[d.error] || ((d.error || '').startsWith('password') ? form.password : null);
        if (d.error === 'taken') taken(d); else if (field) note(field, RULE[d.error], 'bad');
        if (field) return field.focus();
        say('#signup-msg', RULE[d.error] || RULE.failed, 'bad');
    });
    async function done(name) {
        form.hidden = $('.aside').hidden = true;
        $('#made').textContent = $('#made-name').textContent = shown(name);
        $('#made-mail').hidden = !form.email.value.trim() || !document.body.dataset.mail;
        shownDone($('#signup-done'));
        // the visitor's own download leads; the others follow, quieter
        const [, d] = await get('/api/downloads').catch(() => [0, {}]);
        const [first, ...rest] = mineFirst(d);
        $('#made-get').innerHTML = first ? platformLinks([first]) + platformLinks(rest, 'btn quiet') : '<a class="btn big" href="/download">Download the game</a>';
    }
}
if (page === 'signup') signup();

// ---- the header's sign-in: Sign in, or the account's menu with Sign out (the site's cookie, web/serve.py) ----
for (const b of document.querySelectorAll('[data-signout]')) b.addEventListener('click', async () => {
    await fetch('/api/account/logout', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' }).catch(() => null);
    location.href = '/';
});

// ---- the account: its email and password (Account), and a new password by a mailed link (Forgot, Reset, Confirm) ----
async function act(action, body) {
    const r = await fetch('/api/account/' + action, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }).catch(() => null);
    return r ? await r.json().catch(() => ({ error: 'failed' })) : { error: 'unavailable' };
}
const fail = (id, d) => say(id, RULE[d.error] || RULE.failed, 'bad');
// the mailed link's token, taken out of the address bar once read
function linkToken() {
    const token = new URLSearchParams(location.search).get('token') || '';
    history.replaceState(null, '', location.pathname);
    return token;
}
// a form whose password takes a code after it while the account has two-factor on
function codeFields(on) {
    for (const f of document.querySelectorAll('form[data-code]')) {
        if (!f.code) $('.row', f).insertAdjacentHTML('beforebegin', `<div class="tf-code" hidden><label for="${f.id}-code">Two-factor code</label>`
            + `<input id="${f.id}-code" name="code" maxlength="16" autocomplete="one-time-code" autocapitalize="none" autocorrect="off" spellcheck="false"></div>`);
        f.code.value = ''; $('.tf-code', f).hidden = !on;
    }
}
function account() {
    const login = $('#account-login'), email = $('#account-email'), pass = $('#account-password');
    let name = '', password = '';
    function show(d) {
        $('#who').textContent = shown(d.name);
        $('#who-line').hidden = false;
        email.email.value = d.email;
        $('#email-sum').textContent = !d.email ? 'None' : d.email + (d.verified ? ' · confirmed' : document.body.dataset.mail ? ' · not confirmed' : '');
        $('#email-delete').hidden = !d.email;
        $('#email-state').textContent = !d.email ? 'No email: a forgotten password cannot be recovered.' : d.verified ? 'Confirmed.' : document.body.dataset.mail ? 'Not confirmed yet: open the mailed link.' : '';
        // a ban: the game's login only says there is one and sends its player here for the reason and the end
        if (d.ban) {
            const until = d.ban.until ? 'until ' + new Date(d.ban.until).toUTCString().slice(5, 22) + ' UTC' : 'permanently';
            $('#ban').textContent = `${d.ban.address ? 'Your address' : 'This account'} is banned ${until}.` + (d.ban.reason ? ` Reason: ${d.ban.reason}` : '');
            $('#ban').hidden = false;
        }
    }
    login.addEventListener('submit', async e => {
        e.preventDefault();
        say('#login-msg', '');
        note(login.name, login.name.value.trim() ? '' : 'Enter username.', login.name.value.trim() ? '' : 'bad');
        note(login.password, login.password.value ? '' : 'Enter password.', login.password.value ? '' : 'bad');
        if (firstBad(login)) return firstBad(login).focus();
        const d = await busy($('button[type=submit]', login), 'Logging in...', () => act('login', { name: login.name.value.trim(), password: login.password.value, code: login.code.value }));
        if (d.error === 'code' || d.error === 'code_wrong') {
            if (d.error === 'code_wrong') fail('#login-msg', d);
            $('#login-code').hidden = false; login.code.value = '';
            return login.code.focus();
        }
        if (!d.ok) { fail('#login-msg', d); if (d.error === 'login') login.password.select(); return; }
        // signed in: the site's cookie carries the session from here, and the header shows the account (a reload); the
        // staff portal's sign-in link comes back to it
        if (new URLSearchParams(location.search).get('next') === '/admin') location.href = '/admin'; else location.reload();
    });
    if (document.body.dataset.account) (async () => {
        const d = await act('me', { name: document.body.dataset.account });
        if (!d.ok) return; // the session has ended (the answer cleared its cookie): the login form stays
        name = d.name;
        login.hidden = true; show(d); $('#account-in').hidden = false;
    })();
    // two-factor, and the computers the account is remembered on
    const begin = $('#tf-begin'), setup = $('#tf-confirm'), drop = $('#tf-drop');
    function security(d) {
        $('#tf-state').textContent = d.on ? `On · ${d.recovery} recovery codes left` : d.must ? 'Staff must turn it on' : 'Off';
        begin.hidden = d.on || !!d.account || !setup.hidden; drop.hidden = !d.on || !$('#tf-recovery').hidden; if ($('#tf-ais')) $('#tf-ais').hidden = !d.on;
        $('#tf-email').hidden = $('#email-sum').textContent.includes('· confirmed');
        if (d.account && !d.on) say('#tf-msg', `${shown(d.name)} is a character of ${shown(d.account)}: sign in as ${shown(d.account)}, whose two-factor covers it.`);
        $('#tf-off').hidden = !d.off;
        if (d.off) $('#tf-off span').textContent = `A password reset by email asked for two-factor to turn off ${new Date(d.off).toUTCString().slice(0, 22)} UTC.`;
        codeFields(d.on);
        const day = t => new Date(t).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
        const list = d.computers || [];
        $('#computers-state').textContent = list.length ? String(list.length) : '';
        $('#computers').innerHTML = list.length ? list.map(c => `<li><b>${esc(c.name || 'Game client')}</b>${c.here ? ' (this browser)' : ''}${c.game ? ', game' : ''}: last used ${day(c.lastUsed)} `
            + `<button type="button" class="take" data-remove="${esc(c.id)}" aria-label="Remove ${esc(c.name || 'Game client')}">Remove</button></li>`).join('') : '<li class="dim">None.</li>';
        for (const b of document.querySelectorAll('#computers [data-remove]')) b.addEventListener('click', async () => {
            const r = await busy(b, 'Removing...', () => act('computer_remove', { name, id: b.dataset.remove }));
            if (!r.ok) return fail('#computers-msg', r);
            security(r); say('#computers-msg', 'Removed.', 'good');
        });
    }
    async function loadSecurity() { const d = await act('security', { name }); if (d.ok) security(d); }
    begin.addEventListener('submit', async e => {
        e.preventDefault(); say('#tf-msg', '');
        const d = await busy($('button', begin), 'Starting...', () => act('totp_begin', { name, password: begin.password.value }));
        if (!d.ok) return say('#tf-msg', why(d), 'bad');
        begin.reset(); begin.hidden = true;
        $('#tf-qr').innerHTML = d.qr; $('#tf-qr').hidden = !d.qr; $('#tf-uri').href = d.uri; $('#tf-secret').textContent = d.secret.replace(/(.{4})/g, '$1 ').trim();
        setup.hidden = false; setup.code.focus();
    });
    setup.addEventListener('submit', async e => {
        e.preventDefault(); say('#tf-msg', '');
        const d = await busy($('button[type=submit]', setup), 'Checking...', () => act('totp_confirm', { name, code: setup.code.value.trim() }));
        if (!d.ok) { say('#tf-msg', why(d), 'bad'); return setup.code.select(); }
        setup.reset(); setup.hidden = true; $('#tf-qr').innerHTML = $('#tf-secret').textContent = ''; $('#tf-uri').removeAttribute('href');
        $('#tf-codes').textContent = d.codes.join('\n'); $('#tf-recovery').hidden = false; $('#tf-recovery h2').focus();
        security(d); say('#tf-msg', 'Two-factor is on.', 'good');
    });
    drop.addEventListener('submit', async e => {
        e.preventDefault(); say('#tf-msg', '');
        const d = await busy($('button[type=submit]', drop), 'Turning off...', () => act('totp_off', { name, password: drop.password.value, code: drop.code.value }));
        if (!d.ok) return say('#tf-msg', why(d), 'bad');
        drop.reset(); $('#tf-recovery').hidden = true; $('#tf-codes').textContent = '';
        security(d); say('#tf-msg', 'Two-factor is off.', 'good');
    });
    $('#tf-keep').addEventListener('click', async e => { const d = await busy(e.currentTarget, 'Saving...', () => act('totp_keep', { name })); if (d.ok) security(d); else fail('#tf-msg', d); });
    $('#signout-all').addEventListener('click', async e => {
        const d = await busy(e.currentTarget, 'Signing out...', () => act('signout_all', { name }));
        if (!d.ok) return fail('#computers-msg', d);
        security(d); say('#computers-msg', 'Signed out everywhere else.', 'good');
    });
    codeFields(false);
    const checkEmail = () => { const v = email.email.value.trim(); if (v && !LOOKS_LIKE_EMAIL.test(v)) note(email.email, RULE.email, 'bad'); else note(email.email); return !bad(email.email); };
    email.email.addEventListener('blur', checkEmail);
    email.email.addEventListener('input', () => { if (bad(email.email)) checkEmail(); });
    // the email takes the password, not the sign-in alone: it is where a reset link goes
    async function setEmail(button, value) {
        say('#email-msg', '');
        if (!email.password.value) { note(email.password, 'Enter password.', 'bad'); return email.password.focus(); }
        note(email.password);
        const d = await busy(button, 'Saving...', () => act('email', { name, password: email.password.value, email: value, code: email.code.value }));
        if (d.error === 'email') return note(email.email, RULE.email, 'bad');
        if (d.error === 'login') { note(email.password, RULE.login, 'bad'); return email.password.select(); }
        if (!d.ok) return fail('#email-msg', d);
        email.password.value = email.code.value = '';
        show(d);
        say('#email-msg', value ? 'Saved.' : 'Email deleted.', 'good');
    }
    email.addEventListener('submit', e => { e.preventDefault(); if (checkEmail()) setEmail($('button[type=submit]', email), email.email.value.trim()); else email.email.focus(); });
    $('#email-delete').addEventListener('click', e => setEmail(e.currentTarget, ''));
    const pw = newPassword(pass.new, pass.again, () => name);
    pass.addEventListener('submit', async e => {
        e.preventDefault();
        say('#password-msg', '');
        if (!pw.check()) return firstBad(pass).focus();
        const d = await busy($('button[type=submit]', pass), 'Changing...', () => act('password', { name, password: pass.current.value, new_password: pass.new.value, code: pass.code.value }));
        if ((d.error || '').startsWith('password')) { pw.say(d.error); return pass.new.focus(); }
        if (!d.ok) return fail('#password-msg', d);
        pass.reset(); note(pass.new); note(pass.again);
        say('#password-msg', AI ? 'Password changed. Every remembered device, connected AI and website sign-in was signed out.' : 'Password changed. Every remembered device and website sign-in was signed out.', 'good');
        setTimeout(() => location.reload(), 2500);
    });
    // the account's characters on every world: listed, made, joined by their password, deleted one at a time
    const DRIVER = { you: 'You', ai: AI ? 'Your AI' : 'A bot', nobody: 'Nobody' };
    const why = d => d.why ? d.why.charAt(0).toUpperCase() + d.why.slice(1) + '.' : RULE[d.error] || RULE.failed;
    const delchar = $('#account-delchar'), create = $('#account-create'), attach = $('#account-attach'), del = $('#account-delete');
    let deleting = null, asked = null;
    const unfolded = new Set();
    // the typed confirmation of a world's Delete opens under that character's worlds; shut, it waits under the list
    function shut() { delchar.hidden = true; deleting = null; $('#chars-msg').after(delchar); $('#chars .delrow')?.remove(); }
    // one row a character: its name, its main world (the most progress) and that world's levels. Its button unfolds
    // the worlds it is on, each with its own levels and Delete (no chip per character per world)
    function chars(d) {
        const list = d.characters || [];
        const names = [...new Set(list.map(c => c.name))];
        const stub = c => c.combat <= 3 && c.total <= 34 && !c.online && c.driver !== "ai";
        const where = c => `<span class="n">World ${esc(String(c.number))} · </span>${esc(shown(c.world))}`;
        const levels = (c, driver) => `<td>${fmt(c.combat)}</td><td>${c.total ? fmt(c.total) : '-'}</td><td>${DRIVER[driver] || ''}</td>`;
        shut();
        $('#chars-state').textContent = names.length ? `${names.length} character${names.length > 1 ? 's' : ''}` : '';
        $('#chars').innerHTML = names.length ? names.map((n, i) => {
            // a world it never played (a stub) last and faint, as the client lists them
            const on = list.filter(c => c.name === n).sort((a, b) => stub(a) - stub(b) || b.total - a.total || b.combat - a.combat);
            const driver = on.find(c => c.driver === 'ai') ? 'ai' : on.find(c => c.driver === 'you') ? 'you' : 'nobody', open = unfolded.has(n);
            return `<tr class="char"><td><button type="button" class="fold" data-name="${esc(n)}" aria-expanded="${open}" aria-controls="${on.map((_, j) => `on-${i}-${j}`).join(' ')}">`
                + `<span><b>${esc(shown(n))}</b> <small>${esc(shown(on[0].world))}${on.length > 1 ? ` · ${on.length} worlds` : ''}</small></span></button></td>${levels(on[0], driver)}</tr>`
                + on.map((c, j) => `<tr class="on${stub(c) ? ' stub' : ''}" id="on-${i}-${j}"${open ? '' : ' hidden'}><td><div class="at"><span>${where(c)}</span>`
                    + `<button type="button" class="del" data-del="${list.indexOf(c)}" aria-label="Delete ${esc(c.character)}">Delete</button></div></td>${levels(c, c.driver)}</tr>`).join('');
        }).join('') : '<tr><td colspan="4" class="dim">No characters yet: make one below, or log in to a world.</td></tr>';
        for (const b of document.querySelectorAll('#chars .fold')) b.addEventListener('click', () => {
            const open = b.getAttribute('aria-expanded') !== 'true';
            b.setAttribute('aria-expanded', open);
            if (open) unfolded.add(b.dataset.name); else unfolded.delete(b.dataset.name);
            if (!open && deleting?.name === b.dataset.name) shut();
            for (const id of b.getAttribute('aria-controls').split(' ')) $('#' + id).hidden = !open;
        });
        for (const b of document.querySelectorAll('#chars [data-del]')) b.addEventListener('click', () => {
            shut();
            deleting = list[Number(b.dataset.del)]; asked = b;
            $('#delchar-name').textContent = deleting.character;
            let last = b.closest('tr');
            while (last.nextElementSibling?.classList.contains('on')) last = last.nextElementSibling;
            last.insertAdjacentHTML('afterend', '<tr class="delrow"><td colspan="4"></td></tr>');
            $('#chars .delrow td').append(delchar);
            delchar.reset(); say('#delchar-msg', ''); delchar.hidden = false; delchar.confirm.focus();
        });
    }
    async function load() {
        const d = await act('characters', { name, password });
        if (!d.ok) return fail('#chars-msg', d);
        chars(d);
        if (d.worlds && !create.world.options.length) {
            create.world.innerHTML = d.worlds.map(w => `<option value="${esc(w.world)}">World ${esc(String(w.number))} - ${esc(w.name)}</option>`).join('');
            // the world of the account's furthest character is the likely one for the next
            const main = [...(d.characters || [])].sort((a, b) => b.total - a.total)[0];
            if (main && d.worlds.some(w => w.world === main.world)) create.world.value = main.world;
        }
        if (d.limits) $('#create-limits').textContent = `At most ${d.limits.characters} characters an account and ${d.limits.perDay} new a day.`;
    }
    // the account's agents (programs on the person's machines): each with its characters, a Take back each, and a
    // character of the person's own handed to one (platform.accounts.AccountAgents)
    const give = $('#account-give');
    function agents(d) {
        const list = d.agents || [];
        $('#agents-state').textContent = list.length ? `${list.length} agent${list.length > 1 ? 's' : ''}` : '';
        $('#agents').innerHTML = list.length ? list.map(a => `<li><b>${esc(a.name)}</b>: ${a.characters.length ? a.characters.map(c =>
            `${esc(c)} <button type="button" class="take" data-take="${esc(c)}">Take back</button>`).join(' ') : '<span class="dim">no characters yet</span>'}</li>`).join('')
            : '<li class="dim">None yet: a machine you sign in to run agents registers them.</li>';
        for (const b of document.querySelectorAll('#agents [data-take]')) b.addEventListener('click', async () => {
            const r = await act('agent_take', { name, password, character: b.dataset.take });
            if (!r.ok) return say('#agents-msg', why(r), 'bad');
            agents(r); say('#agents-msg', `${b.dataset.take} is yours again.`, 'good');
        });
        give.character.innerHTML = (d.own || []).map(c => `<option value="${esc(c)}">${esc(c)}</option>`).join('');
        give.agent.innerHTML = list.map(a => `<option value="${esc(a.name)}">${esc(a.name)}</option>`).join('');
        give.hidden = !list.length || !(d.own || []).length;
    }
    async function loadAgents() { const d = await act('agents', { name, password }); if (d.ok) agents(d); }
    if (give) give.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('button[type=submit]', give), 'Handing over...', () => act('agent_give', { name, password, character: give.character.value, agent: give.agent.value, code: give.code.value }));
        give.code.value = '';
        if (!d.ok) return say('#agents-msg', why(d), 'bad');
        agents(d); say('#agents-msg', 'Handed over.', 'good');
    });
    const loggedIn = new MutationObserver(() => { if (!$('#account-in').hidden && name) { loggedIn.disconnect(); load(); if (give) loadAgents(); loadSecurity(); } });
    loggedIn.observe($('#account-in'), { attributes: true });
    $('#delchar-cancel').addEventListener('click', () => { shut(); asked.focus(); });
    delchar.addEventListener('submit', async e => {
        e.preventDefault();
        if (!deleting) return;
        if (plain(delchar.confirm.value) !== plain(deleting.name)) return say('#delchar-msg', `Type ${shown(deleting.name)} to confirm.`, 'bad');
        const d = await busy($('button[type=submit]', delchar), 'Deleting...', () => act('delete_character', { name, password: delchar.password.value, character: deleting.character, confirm: delchar.confirm.value, code: delchar.code.value }));
        if (!d.ok) return say('#delchar-msg', d.error === 'confirm' ? `Type ${shown(deleting.name)} to confirm.` : why(d), 'bad');
        delchar.hidden = true; chars(d);
        say('#chars-msg', `${d.deleted} is deleted.`, 'good');
    });
    create.addEventListener('submit', async e => {
        e.preventDefault();
        const character = create.character.value.trim();
        if (!NAME.test(character)) return say('#create-msg', RULE.name, 'bad');
        const d = await busy($('button[type=submit]', create), 'Creating...', () => act('create', { name, password, world: create.world.value, character }));
        if (!d.ok) return say('#create-msg', why(d), 'bad');
        create.character.value = '';
        say('#create-msg', `${d.character} is made: log in to it with this account's password.`, 'good');
        load();
    });
    attach.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('button[type=submit]', attach), 'Adding...', () => act('attach', { name, password: attach.mine.value, character: attach.character.value.trim(), character_password: attach.character_password.value, code: attach.code.value, character_code: attach.character_code.value }));
        if ((d.error || '').startsWith('character_code')) $('#attach-code').hidden = false;
        if (!d.ok) return say('#attach-msg', d.error === 'login' ? 'Name and password don\'t match.' : why(d), 'bad');
        attach.reset(); $('#attach-code').hidden = true; chars(d);
        say('#attach-msg', 'Added.', 'good');
    });
    del.addEventListener('submit', async e => {
        e.preventDefault();
        if (plain(del.confirm.value) !== plain(name)) return say('#delete-msg', `Type ${shown(name)} to confirm.`, 'bad');
        const d = await busy($('button[type=submit]', del), 'Deleting...', () => act('delete', { name, password: del.password.value, confirm: del.confirm.value, code: del.code.value }));
        if (!d.ok) return say('#delete-msg', d.error === 'login' ? RULE.login : why(d), 'bad');
        $('#who-line').hidden = true;
        $('#account-in').innerHTML = `<p tabindex="-1">The account ${esc(shown(name))} and every character it held are deleted.</p>`;
        name = password = '';
    });
}
if (page === 'account') account();

function forgot() {
    const form = $('#forgot');
    if (!document.body.dataset.mail) { form.hidden = true; $('#forgot-closed').hidden = false; return; }
    form.addEventListener('submit', async e => {
        e.preventDefault();
        say('#forgot-msg', '');
        if (!form.account.value.trim()) { note(form.account, 'Enter username or email.', 'bad'); return form.account.focus(); }
        note(form.account);
        const d = await busy($('button[type=submit]', form), 'Sending...', () => act('forgot', { account: form.account.value.trim() }));
        if (!d.ok) return fail('#forgot-msg', d);
        form.hidden = true; shownDone($('#forgot-done'));
    });
}
if (page === 'forgot') forgot();

async function reset() {
    const form = $('#reset'), token = linkToken();
    const dead = () => { form.hidden = true; $('#reset-dead').hidden = false; };
    const d = token ? await act('link', { token }) : { error: 'link' };
    if (!d.ok) return d.error === 'link' || d.error === 'closed' ? dead() : fail('#reset-msg', d);
    $('#reset-who').textContent = shown(d.name);
    $('#reset-twofactor').hidden = !d.twofactor; $('#reset-lost').hidden = !d.lost;
    form.hidden = false;
    const pw = newPassword(form.password, form.again, () => d.name);
    form.addEventListener('submit', async e => {
        e.preventDefault();
        say('#reset-msg', '');
        if (!pw.check()) return firstBad(form).focus();
        const r = await busy($('button[type=submit]', form), 'Saving...', () => act('reset', { token, password: form.password.value, lost: form.lost.checked ? 'yes' : '' }));
        if (r.ok && r.twofactor) {
            $('#reset-off').textContent = r.off ? `Two-factor turns off ${new Date(r.off).toUTCString().slice(0, 22)} UTC. Until then a new computer asks for a code; giving one keeps two-factor on.` : 'Two-factor is still on: a new computer asks for a code.';
            $('#reset-off').hidden = false;
        }
        if (r.ok) { form.hidden = true; return shownDone($('#reset-done')); }
        if (r.error === 'link') return dead();
        if ((r.error || '').startsWith('password')) { pw.say(r.error); return form.password.focus(); }
        fail('#reset-msg', r);
    });
}
if (page === 'reset') reset();

async function confirmEmail() {
    const token = linkToken();
    const d = token ? await act('confirm', { token }) : { error: 'link' };
    if (d.ok) return say('#confirm-msg', `Email confirmed for ${shown(d.name)}.`, 'good');
    say('#confirm-msg', d.error === 'link' ? 'Link expired or already used. Save your email again on the Account page for a new one.' : RULE[d.error] || RULE.failed, 'bad');
}
if (page === 'confirm') confirmEmail();

// an item as the game shows it: its picture, how many when more than one (the inventory's own count: yellow, white in
// thousands from 100K, green in millions from 10M), its name and worth on hover
const count = n => n >= 1e7 ? `<i class="m">${Math.floor(n / 1e6)}M</i>` : n >= 1e5 ? `<i class="k">${Math.floor(n / 1e3)}K</i>` : `<i>${n}</i>`;
const item = s => `<span class="item" title="${esc(s.name)}${s.count > 1 ? ' x ' + fmt(s.count) : ''}${s.value ? ': ' + fmt(s.value) + ' gp' : ''}">`
    + `<img src="/sprite/item/${Number(s.id)}.png" alt="${esc(s.name)}" loading="lazy">${s.count > 1 ? count(Number(s.count)) : ''}</span>`;
// a board the world could not answer just now is its last answer, said so
const stale = d => d.stale ? `World not answering: as it stood${d.at ? ' at ' + new Date(d.at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : ''}.` : '';

// ---- hiscores: the page's state is its query, so a ranking can be linked. Three boards: the skills, the richest
//      (both a world's table, paged and searched alike) and the Questing world's speedruns ----
const ICON = { Overall: 898, Attack: 197, Strength: 198, Defence: 199, Ranged: 200, Prayer: 201, Magic: 202, Hitpoints: 203, Agility: 204, Herblore: 205, Thieving: 206, Crafting: 207, Fletching: 208, Mining: 209, Smithing: 210, Fishing: 211, Cooking: 212, Firemaking: 213, Woodcutting: 214, Runecraft: 215, Slayer: 216, Farming: 217, Hunter: 220, Construction: 221, Summoning: 222, Dungeoneering: 3028 };
const ORDER = ['Overall', 'Attack', 'Defence', 'Strength', 'Hitpoints', 'Ranged', 'Prayer', 'Magic', 'Cooking', 'Woodcutting', 'Fletching', 'Fishing', 'Firemaking', 'Crafting', 'Smithing', 'Mining', 'Herblore', 'Agility', 'Thieving', 'Slayer', 'Farming', 'Runecraft', 'Hunter', 'Construction', 'Summoning', 'Dungeoneering'];
const BOARDS = ['skills', 'wealth', 'speedruns'];
const placed = r => r.rank ? fmt(r.rank) + (r.of ? ' of ' + fmt(r.of) : '') : '-';  // a run's place on its quest's board
const RUNNER = AI ? { rl: 'RL', resident: 'AI', copilot: 'AI' } : { rl: 'trained bot', resident: 'resident bot' };
function hiscores() {
    const q = new URLSearchParams(location.search);
    const st = { board: BOARDS.includes(q.get('board')) ? q.get('board') : 'skills', world: q.get('world') || '', skill: ORDER.find(s => s.toLowerCase() === (q.get('skill') || '').toLowerCase()) || 'Overall', who: q.get('who') || 'all', page: Number(q.get('page')) || 1, name: q.get('name') || '', quest: q.get('quest') || '' };
    const table = $('#hs-table'), tbody = $('tbody', table), msg = $('#hs-msg'), pager = $('#hs-pager'), nav = $('#hs-skills');
    const href = over => {
        const s = { ...st, ...over }, p = new URLSearchParams();
        const keys = s.board === 'speedruns' ? ['board', 'quest', 'name'] : s.board === 'wealth' ? ['board', 'world', 'who', 'page', 'name'] : ['world', 'skill', 'who', 'page', 'name'];
        for (const k of keys) if (s[k] && !(k === 'page' && s[k] === 1)) p.set(k, s[k]);
        return '/hiscores?' + p;
    };
    const go = over => { Object.assign(st, over); history.replaceState(null, '', href({})); load(); };
    const head = cols => { $('thead', table).innerHTML = '<tr>' + cols.map(c => `<th>${c}</th>`).join('') + '</tr>'; };
    // a run's time as the game's boards write it (m:ss.t at the world's tick), and the day it finished
    const time = (ticks, tickMs) => { const t = Math.floor(ticks * tickMs / 100); return `${Math.floor(t / 600)}:${String(Math.floor(t / 10) % 60).padStart(2, '0')}.${t % 10}`; };
    const day = ms => new Date(ms).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    const tags = r => [RUNNER[r.source], r.multi ? 'multi' : ''].filter(Boolean).map(t => ` <small>${t}</small>`).join('');
    const runner = r => profile(r.account) + tags(r);
    // a name opens its page on the world it is ranked on
    const profile = (name, world) => `<a href="/player?${new URLSearchParams({ ...(world ? { world } : {}), name })}">${esc(shown(name))}</a>`;
    const fail = d => { tbody.innerHTML = ''; pager.hidden = true; msg.className = 'msg bad'; msg.textContent = d.error || 'Hiscores unavailable.'; };
    nav.addEventListener('click', e => { const a = e.target.closest('a'); if (a) { e.preventDefault(); go(st.board === 'speedruns' ? { quest: a.dataset.quest, name: '' } : { skill: a.dataset.skill, page: 1, name: '' }); } });
    tbody.addEventListener('click', e => { const a = e.target.closest('a[data-quest]'); if (a) { e.preventDefault(); go({ quest: a.dataset.quest, name: '' }); } });
    $('#hs-board').addEventListener('click', e => { if (e.target.dataset.board) go({ board: e.target.dataset.board, page: 1, name: '' }); });
    $('#hs-who').addEventListener('click', e => { if (e.target.dataset.who) go({ who: e.target.dataset.who, page: 1, name: '' }); });
    $('#hs-worlds').addEventListener('click', e => { if (e.target.dataset.world) go({ world: e.target.dataset.world, page: 1, name: '' }); });
    $('#hs-search').addEventListener('submit', e => { e.preventDefault(); go({ name: e.target.name.value.trim(), page: 1, quest: '' }); });
    pager.addEventListener('click', e => { if (e.target.dataset.step) go({ page: st.page + Number(e.target.dataset.step), name: '' }); });
    // the worlds that keep rankings are the world tabs; the speedruns are offered when a listed world runs them
    get('/api/worlds').then(([, d]) => {
        const list = d.worlds || [], ranked = list.filter(w => (w.boards || []).includes('skills'));
        if (ranked.length > 1) $('#hs-worlds').innerHTML = ranked.map(w => `<button data-world="${w.id}">${esc(w.name)}</button>`).join('');
        $('#hs-board [data-board=speedruns]').hidden = !list.some(w => (w.boards || []).includes('speedruns'));
        mark();
    }).catch(() => {});
    const mark = () => {
        for (const a of nav.querySelectorAll('a')) a.classList.toggle('on', st.board === 'speedruns' ? !st.name && a.dataset.quest === st.quest : a.dataset.skill === st.skill);
        for (const b of document.querySelectorAll('#hs-board button')) b.classList.toggle('on', b.dataset.board === st.board);
        for (const b of document.querySelectorAll('#hs-who button')) b.classList.toggle('on', b.dataset.who === st.who);
        for (const b of document.querySelectorAll('#hs-worlds button')) b.classList.toggle('on', b.dataset.world === String(st.world));
    };
    let listed = '';  // what the side list holds: the skills, or the quests
    function frame() {
        const runs = st.board === 'speedruns';
        for (const id of ['#hs-worlds', '#hs-who']) $(id).hidden = runs;
        nav.hidden = st.board === 'wealth' || (runs && listed !== 'quests');
        $('.hs-body').classList.toggle('one', nav.hidden);
        nav.classList.toggle('quests', runs);
        if (st.board === 'skills' && listed !== 'skills') {
            listed = 'skills';
            nav.innerHTML = ORDER.map(s => `<a href="${href({ skill: s, page: 1, name: '' })}" data-skill="${s}" title="${s}"><img src="/sprite/ui/${ICON[s]}.png" alt=""><span>${s}</span></a>`).join('');
        }
    }
    async function speedruns() {
        // every quest's record names the quests that have a board; one quest's board is its fastest runs, a found player's its best of every quest
        const [status, all] = await get('/api/speedruns').catch(() => [0, {}]);
        if (st.board !== 'speedruns') return;  // the visitor went to another board meanwhile
        if (status !== 200) return fail(all);
        listed = 'quests';
        nav.innerHTML = [''].concat(all.rows.map(r => r.quest)).map(n => `<a href="${href({ quest: n })}" data-quest="${esc(n)}"><span>${n ? esc(n) : 'All records'}</span></a>`).join('');
        frame(); mark();
        pager.hidden = true;
        $('#hs-title').innerHTML = st.name ? 'Quest speedruns: ' + profile(st.name) : esc(st.quest || 'Quest speedrun records');
        head(st.name ? ['Quest', 'Time', 'Rank', 'Date'] : st.quest ? ['Rank', 'Player', 'Time', 'Date'] : ['Quest', 'Record', 'Player', 'Date']);
        table.className = st.quest ? '' : 'records';
        let d = all;
        if (st.name || st.quest) {
            const [s, one] = await get('/api/speedruns?' + new URLSearchParams(st.name ? { name: st.name } : { quest: st.quest })).catch(() => [0, {}]);
            if (st.board !== 'speedruns') return;
            if (s !== 200) return fail(one);
            d = one;
        }
        const board = r => `<a href="${href({ quest: r.quest, name: '' })}" data-quest="${esc(r.quest)}">${esc(r.quest)}</a>`;
        tbody.innerHTML = d.rows.map(r => '<tr>' + (st.name ? [board(r), time(r.ticks, d.tickMs) + tags(r), placed(r), r.finished ? day(r.finished) : '-']
            : st.quest ? [r.rank || '-', runner(r), time(r.ticks, d.tickMs), day(r.finished)]
            : [board(r), time(r.ticks, d.tickMs), runner(r), day(r.finished)]).map(c => `<td>${c}</td>`).join('') + '</tr>').join('');
        msg.className = 'msg';
        msg.textContent = d.rows.length ? stale(d) : 'No finished runs yet.';
    }
    async function load() {
        frame(); mark();
        if (st.board === 'speedruns') return speedruns();
        const wealth = st.board === 'wealth', board = st.board;
        const p = new URLSearchParams({ skill: wealth ? 'Wealth' : st.skill, who: st.who, page: st.page });
        if (st.world) p.set('world', st.world);
        if (st.name) p.set('name', st.name);
        const [status, d] = await get('/api/hiscores?' + p).catch(() => [0, {}]);
        if (st.board !== board) return;
        table.className = wealth ? 'wealth' : '';
        $('#hs-title').textContent = wealth ? 'Richest players' : st.skill;
        head(wealth ? ['Rank', 'Name', 'Wealth', 'Most valuable', ...SHARE] : ['Rank', 'Name', 'Level', 'XP', `<abbr title="${st.skill === 'Overall' ? 'Time played' : st.skill === 'Dungeoneering' ? 'Time spent training to 120: XP past it counts, its time does not' : 'Time spent training to 99: XP past it counts, its time does not'}">Time</abbr>`, ...SHARE]);
        if (status !== 200) return fail(d);
        st.world = d.world; st.page = d.page; mark();
        const hl = st.name.trim().toLowerCase().replace(/ /g, '_');
        tbody.innerHTML = d.rows.map(r => `<tr class="${r.name === hl ? 'hl' : ''}"><td>${fmt(r.rank)}</td><td>${profile(r.name, d.world)}</td>`
            + (wealth ? `<td>${big(r.wealth, ' gp')}</td><td><div class="items">${(r.top || []).map(item).join('')}</div></td>${shareCell(r.ai, r.bot)}` : `<td>${fmt(r.level)}</td><td>${big(r.xp)}</td><td class="t">${spent(r.time)}</td>${shareCell(r.ai, r.bot)}`) + '</tr>').join('');
        msg.className = 'msg' + (st.name && !d.found ? ' bad' : '');
        msg.textContent = st.name && !d.found ? `${shown(st.name)} not ranked ${wealth ? 'among the richest' : 'in ' + st.skill}.` : d.rows.length ? stale(d) : 'Nobody ranked yet.';
        pager.hidden = d.pages <= 1;
        $('span', pager).textContent = `Page ${fmt(d.page)} of ${fmt(d.pages)}`;
        pager.querySelector('[data-step="-1"]').disabled = d.page <= 1;
        pager.querySelector('[data-step="1"]').disabled = d.page >= d.pages;
    }
    $('#hs-search').name.value = st.name;
    load();
}
if (page === 'hiscores') hiscores();


// ---- hover cards: an element marked data-tip shows its .tip (or the attribute's own text) as a small panel at once, on
// hover, focus or a tap, kept open while the pointer is on the card so its links can be followed; a card with a link (a
// rating's Watch) stays a moment while the pointer crosses other cells on its way there ----
const tipCard = document.createElement('div');
tipCard.className = 'tipcard';
tipCard.setAttribute('role', 'tooltip');
tipCard.hidden = true;
document.body.append(tipCard);
let tipFor = null, tipTimer = 0;
const TIP_GRACE = 220;  // ms a card with a link waits before another element's card takes its place
function showTip(el) {
    clearTimeout(tipTimer);
    if (tipFor === el) return;
    const inner = el.querySelector(':scope > .tip');
    if (!inner && !el.dataset.tip) return;
    tipFor = el;
    if (inner) tipCard.innerHTML = inner.innerHTML; else tipCard.textContent = el.dataset.tip;
    tipCard.hidden = false;
    const r = el.getBoundingClientRect(), w = tipCard.offsetWidth, h = tipCard.offsetHeight;
    const x = Math.min(Math.max(8, r.left + r.width / 2 - w / 2), innerWidth - w - 8);
    const above = r.top - h - 6 > 8 && (el.matches('thead th') || r.bottom + 6 + h > innerHeight - 8);
    const y = above ? r.top - h - 6 : r.bottom + 6;
    tipCard.style.left = `${x + scrollX}px`;
    tipCard.style.top = `${y + scrollY}px`;
    tipCard.classList.toggle('up', y < r.top);
}
const hideTip = (now = false) => {
    clearTimeout(tipTimer);
    const shut = () => { tipCard.hidden = true; tipFor = null; };
    if (now) shut(); else tipTimer = setTimeout(shut, 150);
};
document.addEventListener('pointerover', e => {
    if (tipCard.contains(e.target)) return clearTimeout(tipTimer);
    const el = e.target.closest('[data-tip]');
    if (el && el === tipFor) return clearTimeout(tipTimer);
    if (tipFor && tipCard.querySelector('a')) {
        clearTimeout(tipTimer);
        tipTimer = setTimeout(() => el ? showTip(el) : hideTip(true), TIP_GRACE);
    } else if (el) showTip(el); else if (tipFor) hideTip();
});
document.addEventListener('keydown', e => { if (e.key === 'Escape' && tipFor) hideTip(true); });
document.addEventListener('focusin', e => { const el = e.target.closest('[data-tip]'); if (el) showTip(el); else if (!tipCard.contains(e.target)) hideTip(true); });
addEventListener('scroll', () => tipFor && hideTip(true), { capture: true, passive: true });

// ---- sortable tables: a th[data-sort] sorts its table's rows by its column (each cell's data-v, one without last),
// highest first, a second click reversed; aria-sort marks the column and its arrow. A model's effort levels (tr.sub)
// stay under its line (data-grp), in their order ----
function sortBy(th) {
    const row = th.parentElement, col = [...row.children].indexOf(th), body = th.closest('table').tBodies[0];
    const down = th.getAttribute('aria-sort') !== 'descending';
    for (const o of row.children) o.removeAttribute('aria-sort');
    th.setAttribute('aria-sort', down ? 'descending' : 'ascending');
    const v = tr => { const x = tr.children[col]?.dataset.v; return x == null ? null : Number(x); };
    const rows = [...body.rows].filter(tr => tr.children.length > col && !tr.dataset.of);
    rows.sort((a, b) => { const x = v(a), y = v(b); return x == null ? (y == null ? 0 : 1) : y == null ? -1 : down ? y - x : x - y; });
    body.append(...rows.flatMap(tr => [tr, ...[...body.rows].filter(s => tr.dataset.grp && s.dataset.of === tr.dataset.grp)]));
}
for (const th of document.querySelectorAll('th[data-sort]')) th.tabIndex = 0;
// a model's toggle opens and shuts its effort levels' rows
document.addEventListener('click', e => {
    const b = e.target.closest('button.disc');
    if (!b) return;
    const open = b.getAttribute('aria-expanded') !== 'true';
    b.setAttribute('aria-expanded', open);
    for (const tr of b.closest('tbody').rows) if (tr.dataset.of === b.dataset.group) tr.hidden = !open;
});
// chips over a table (Latest: a release's row of the five newest, data-age, and every row without an age; All: every
// row, ten in view and a scrollbar for the rest) or a chart (Best: each model's best effort level; All: every level)
const CHIP_ROWS = 10, LATEST = 5;
const chipRedraw = {};
function chips() {
    for (const seg of document.querySelectorAll('.chips[data-for]')) {
        const target = document.getElementById(seg.dataset.for);
        const apply = mode => {
            if (chipRedraw[seg.dataset.for]) return chipRedraw[seg.dataset.for](mode);
            const wrap = target.querySelector('.scroll') || target, table = target.querySelector('table');
            if (!table) return;
            const rows = [...table.tBodies[0].rows];
            for (const tr of rows) tr.hidden = mode !== 'all' && tr.dataset.age != null && Number(tr.dataset.age) >= LATEST;
            const shown = rows.filter(tr => !tr.hidden);
            wrap.classList.toggle('capped', shown.length > CHIP_ROWS);
            wrap.style.maxHeight = shown.length > CHIP_ROWS ? `${shown[CHIP_ROWS - 1].offsetTop + shown[CHIP_ROWS - 1].offsetHeight + 1}px` : '';
        };
        seg.addEventListener('click', e => {
            const b = e.target.closest('button');
            if (!b) return;
            for (const x of seg.children) x.classList.toggle('on', x === b);
            apply(b.dataset.v);
        });
        if (!chipRedraw[seg.dataset.for]) apply($('button.on', seg).dataset.v);
    }
}
document.addEventListener('click', e => { const th = e.target.closest('th[data-sort]'); if (th) sortBy(th); });
document.addEventListener('keydown', e => { const th = e.target.closest?.('th[data-sort]'); if (th && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); sortBy(th); } });

// ---- the Bench (/bench): a result's card links its run on the map (on /rl too), the charts drawn at the panel's width (the game's
// font is crisp only at its own size, so nothing is scaled), and the Open ladder ----
async function benchRuns() {
    const [rs, rd] = await get('/api/league/replays?view=bench').catch(() => [0, {}]);
    if (rs !== 200) return;
    const recorded = new Set((rd.items || []).filter(x => x.id && x.arena).map(x => x.arena.split('/')[0]));
    for (const link of document.querySelectorAll('#tasks [data-replays]')) {
        link.hidden = !recorded.has(link.closest('[data-task]').dataset.task);
    }
    const run = (bot, task) => (rd.items || []).find(x => x.id && x.a === bot && (x.arena === task || String(x.arena).startsWith(task + '/')));
    for (const td of document.querySelectorAll('td[data-row][data-task]')) {
        const x = run(td.dataset.row.split('/').pop(), td.dataset.task); // a recording's name has no lab: "gpt-6.2-sol@max"
        if (x) td.querySelector('.tip').insertAdjacentHTML('beforeend', `<a href="${esc(`/map?${new URLSearchParams({ replay: x.id, world: rd.world })}`)}">Watch</a>`);
    }
}

const SVG = 'http://www.w3.org/2000/svg';
const node = (parent, tag, attrs = {}, text) => {
    const n = document.createElementNS(SVG, tag);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
    if (text != null) n.textContent = text;
    parent.append(n);
    return n;
};
// a rating axis: the values and references with room above and below, stepped so it carries four to seven ticks
function ratingAxis(values) {
    const lo = Math.min(...values), hi = Math.max(...values);
    const step = [50, 100, 200, 250, 500, 1000].find(s => (hi - lo + 2 * s) / s <= 7) || 1000;
    return { lo: Math.floor((lo - step / 2) / step) * step, hi: Math.ceil((hi + step / 2) / step) * step, step };
}
// a chart's frame at the box's width: the grid, the axes' ticks and titles, the references' dashed lines; returns the
// scales and the layer the marks go in
function frame(box, { x0, x1, xScale, xTicks, xTitle, yValues, refs }) {
    box.textContent = '';
    const w = Math.max(300, box.clientWidth), small = w < 560, h = small ? 300 : 380;
    const m = { l: 52, r: 16, t: 12, b: 44 };
    const svg = node(box, 'svg', { width: w, height: h, viewBox: `0 0 ${w} ${h}` });
    const ya = ratingAxis(yValues.length ? yValues : [1000]);
    const X = v => m.l + (xScale(v) - xScale(x0)) / (xScale(x1) - xScale(x0)) * (w - m.l - m.r);
    const Y = v => m.t + (ya.hi - v) / (ya.hi - ya.lo) * (h - m.t - m.b);
    const grid = node(svg, 'g', { class: 'grid' });
    for (let v = ya.lo; v <= ya.hi; v += ya.step) {
        node(grid, 'line', { x1: m.l, x2: w - m.r, y1: Y(v), y2: Y(v) });
        node(svg, 'text', { class: 'tick', x: m.l - 6, y: Y(v) + 5, 'text-anchor': 'end' }, fmt(v));
    }
    const ticks = xTicks.filter(t => t.v >= x0 && t.v <= x1);
    for (const [i, t] of ticks.entries()) {
        node(grid, 'line', { x1: X(t.v), x2: X(t.v), y1: m.t, y2: h - m.b });
        if (!small || i % 2 === 0 || ticks.length <= 4) node(svg, 'text', { class: 'tick', x: X(t.v), y: h - m.b + 18, 'text-anchor': 'middle' }, t.label);
    }
    node(svg, 'text', { class: 'tick', x: (m.l + w - m.r) / 2, y: h - 6, 'text-anchor': 'middle' }, xTitle);
    // the reference lines on the plot, named in a legend under it (a name on its line sat over the models' marks)
    const legend = document.createElement('div');
    legend.className = 'chart-legend';
    for (const r of refs) {
        const cls = r.kind === 'reference' ? 'ref rl' : 'ref';
        node(svg, 'line', { class: cls, x1: m.l, x2: w - m.r, y1: Y(r.headline), y2: Y(r.headline) });
        const item = document.createElement('span');
        const key = node(item, 'svg', { width: 28, height: 8, 'aria-hidden': 'true' });
        node(key, 'line', { class: cls, x1: 0, x2: 28, y1: 4, y2: 4 });
        item.append(`${r.name} ${Math.round(r.headline)}`);
        legend.append(item);
    }
    if (refs.length) box.append(legend);
    return { svg, X, Y, w, h, m, labels: [] };
}
// a model's mark: its logo (or a disc), a wider hit target with the tooltip, and its name beside it where it collides
// with no other label
function mark(f, p, x, y, ringed) {
    const info = [p.name, 'Rating ' + Math.round(p.headline), p.cost == null ? '' : '$' + p.cost.toFixed(2) + ' per session', p.released].filter(Boolean).join(' · ');
    const g = node(f.svg, 'g', { class: 'pt', tabindex: 0, 'data-tip': info, 'aria-label': info });
    g.addEventListener('pointermove', () => showTip(g));
    g.addEventListener('click', () => showTip(g));
    if (ringed) node(g, 'circle', { class: 'ring', cx: x, cy: y, r: 15 });
    node(g, 'circle', { class: 'hit', cx: x, cy: y, r: 16 });
    if (p.logo) node(g, 'image', { href: p.logo, x: x - 10, y: y - 10, width: 20, height: 20 });
    else node(g, 'circle', { class: p.lab ? `dot lab-${p.lab}` : 'dot', cx: x, cy: y, r: 6 });
    const t = node(g, 'text', { class: 'lbl', x: x + 18, y: y + 5 }, p.name);
    const fits = () => { const b = t.getBBox(); return b.x >= f.m.l && b.x + b.width <= f.w - f.m.r && b.y >= 0 && !f.labels.some(o => b.x < o.x + o.width && o.x < b.x + b.width && b.y < o.y + o.height && o.y < b.y + b.height); };
    for (const [dx, dy, anchor] of [[18, 5, 'start'], [-18, 5, 'end'], [0, 32, 'middle'], [0, -20, 'middle']]) {
        t.setAttribute('x', x + dx); t.setAttribute('y', y + dy); t.setAttribute('text-anchor', anchor);
        if (fits()) { f.labels.push(t.getBBox()); return; }
    }
    t.remove();  // no room: its name is in the tooltip
}
// every model's mark, the best first; no name is placed over another's mark or name
function marks(f, list) {
    f.labels.push(...list.map(([, x, y]) => ({ x: x - 13, y: y - 13, width: 26, height: 26 })));
    for (const [p, x, y, ringed] of [...list].sort((a, b) => b[0].headline - a[0].headline)) mark(f, p, x, y, ringed);
}

// cost against the mean: log dollars
function costChart(box, d) {
    const pts = d.points.filter(p => p.cost != null && p.cost > 0);
    const costs = pts.map(p => p.cost);
    const x0 = costs.length ? Math.min(...costs) / 1.8 : 0.1, x1 = costs.length ? Math.max(...costs) * 1.8 : 10;
    const ticks = [];
    for (let e = -3; e <= 3; e++) for (const k of [1, 2, 5]) { const v = k * 10 ** e; ticks.push({ v, label: '$' + (v < 1 ? +v.toFixed(3) : v) }); }
    if (!pts.length) { box.innerHTML = '<p class="dim">No Bench sessions yet.</p>'; return; }
    const f = frame(box, { x0, x1, xScale: Math.log10, xTicks: ticks, xTitle: 'Avg API cost a session (USD, log scale)', yValues: [...pts.flatMap(p => [p.headline]), ...d.refs.map(r => r.headline)], refs: d.refs });
    marks(f, pts.map(p => [p, f.X(p.cost), f.Y(p.headline), false]));
}

// the mean against the release date: the models that set the best to date ringed
function dateChart(box, d) {
    const day = 864e5, at = s => Date.parse(s + 'T00:00:00Z');
    const pts = d.points.filter(p => p.released).map(p => ({ ...p, t: at(p.released) }));
    const ts = pts.map(p => p.t), now = Date.now();
    const x0 = ts.length ? Math.min(...ts) - 30 * day : now - 365 * day, x1 = ts.length ? Math.max(...ts) + 30 * day : now;
    const months = (x1 - x0) / (30 * day), every = [1, 2, 3, 6, 12].find(n => months / n <= 6) || 12;
    const ticks = [];
    for (let dt = new Date(Date.UTC(new Date(x0).getUTCFullYear(), 0, 1)); +dt <= x1; dt.setUTCMonth(dt.getUTCMonth() + every))
        ticks.push({ v: +dt, label: dt.toLocaleDateString('en-US', { month: 'short', year: 'numeric', timeZone: 'UTC' }) });
    if (!pts.length) { box.innerHTML = '<p class="dim">No Bench sessions yet.</p>'; return; }
    const f = frame(box, { x0, x1, xScale: v => v, xTicks: ticks, xTitle: 'Release date', yValues: [...pts.map(p => p.headline), ...d.refs.map(r => r.headline)], refs: d.refs });
    const byDate = [...pts].sort((a, b) => a.t - b.t || b.headline - a.headline);
    let best = -Infinity;
    const records = byDate.filter(p => p.headline > best && (best = p.headline, true));
    marks(f, pts.map(p => [p, f.X(p.t), f.Y(p.headline), records.includes(p)]));
}

// one chart card: Cost or Release date (the other hidden, and drawn when shown: a hidden box has no width), each with
// Best and All
function benchCharts() {
    const data = $('#bench-data');
    if (!data) return;
    const d = JSON.parse(data.textContent || '{"points":[],"refs":[]}');
    let mode = 'best', view = 'cost';
    const only = () => ({ ...d, points: d.points.filter(p => mode === 'all' || p.best) });
    const draw = () => view === 'cost' ? costChart($('#ch-cost'), only()) : dateChart($('#ch-dates'), only());
    chipRedraw.charts = m => { mode = m; draw(); };
    $('#ch-view').addEventListener('click', e => {
        const b = e.target.closest('button');
        if (!b) return;
        for (const x of b.parentElement.children) x.classList.toggle('on', x === b);
        view = b.dataset.v;
        $('#ch-cost').hidden = view !== 'cost';
        $('#ch-dates').hidden = $('#ch-dates-key').hidden = view !== 'dates';
        draw();
    });
    draw();
    let wide = innerWidth, timer;
    addEventListener('resize', () => { if (innerWidth === wide) return; wide = innerWidth; clearTimeout(timer); timer = setTimeout(() => { draw(); traceChart(); }, 150); });
}

// Traces: a session's measurements over its 30 minutes (each a dot, each moment's best joined), the baseline dashed
// where it measured a rating, the hand-in marked, and a band under them of what filled the time (thinking, writing,
// running); a click on the chart scrolls the transcript to that moment; a chip's or an icon's click swaps the panel for its session's in place
function traceChart() {
    const box = $('#traces .tr-chart');
    if (!box) return;
    const d = JSON.parse(box.dataset.trace), rating = d.metric === 'rating';
    box.textContent = '';
    const w = Math.max(240, box.clientWidth), band = d.spans.length ? 18 : 0, h = 160 + band, m = { l: 44, r: 12, t: 8, b: 24 + band }, end = 1800;
    const at = t => `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`;
    const vals = [...d.points.map(p => p[1]), ...(d.base ? [d.base] : [])];
    const ya = rating ? ratingAxis(vals.length ? vals : [1000]) : { lo: 0, hi: 100, step: 25 };
    const X = t => m.l + Math.min(t, end) / end * (w - m.l - m.r), Y = v => m.t + (ya.hi - v) / (ya.hi - ya.lo) * (h - m.t - m.b);
    const svg = node(box, 'svg', { width: w, height: h, viewBox: `0 0 ${w} ${h}` });
    const grid = node(svg, 'g', { class: 'grid' });
    for (let v = ya.lo; v <= ya.hi; v += ya.step) {
        node(grid, 'line', { x1: m.l, x2: w - m.r, y1: Y(v), y2: Y(v) });
        node(svg, 'text', { class: 'tick', x: m.l - 6, y: Y(v) + 5, 'text-anchor': 'end' }, rating ? fmt(v) : `${v}%`);
    }
    for (const t of [0, 600, 1200, 1800]) node(svg, 'text', { class: 'tick', x: X(t), y: h - 6, 'text-anchor': t ? (t === end ? 'end' : 'middle') : 'start' }, t ? `${t / 60}m` : '0');
    if (d.base) {
        node(svg, 'line', { class: 'ref', x1: m.l, x2: w - m.r, y1: Y(d.base), y2: Y(d.base) });
        node(svg, 'text', { class: 'ref', x: w - m.r, y: Y(d.base) - 5, 'text-anchor': 'end' }, `Baseline ${d.base}`);
    }
    const best = new Map();
    for (const [t, v] of d.points) best.set(t, Math.max(best.get(t) ?? -Infinity, v));
    const line = [...best].sort((a, b) => a[0] - b[0]);
    if (line.length > 1) node(svg, 'polyline', { class: 'tr-best', points: line.map(([t, v]) => `${X(t)},${Y(v)}`).join(' ') });
    for (const [t, v] of d.points) { const c = node(svg, 'circle', { class: 'tr-pt', cx: X(t), cy: Y(v), r: 3.5 }); node(c, 'title', {}, `${at(t)}: ${rating ? Math.round(v) : v + '%'}`); }
    const hit = node(svg, 'rect', { class: 'tr-hit', x: m.l, y: m.t, width: w - m.l - m.r, height: h - m.t - m.b });
    svg.insertBefore(hit, svg.firstChild);
    for (const [k, a, b] of d.spans) {
        const r = node(svg, 'rect', { class: `tr-span ${k}`, x: X(a), y: h - m.b + 6, width: Math.max(0.5, X(b) - X(a)), height: 10 });
        node(r, 'title', {}, `${{ think: 'Thinking', write: 'Writing', run: 'Running' }[k]}, ${at(a)} to ${at(b)}`);
    }
    svg.addEventListener('click', e => {
        const t = (e.clientX - svg.getBoundingClientRect().left - m.l) / (w - m.l - m.r) * end, log = $('#traces .tr-log');
        const said = [...log.querySelectorAll('.tr-t')].filter(x => x.textContent && x.textContent.split(':').reduce((s, v) => s * 60 + +v, 0) <= t);
        if (said.length) log.scrollTop = said[said.length - 1].parentElement.offsetTop - log.offsetTop;
    });
    if (d.handin != null) {
        const x = X(d.handin);
        node(svg, 'line', { class: 'tr-in', x1: x, x2: x, y1: m.t, y2: h - m.b });
        if (line.length) node(svg, 'circle', { class: 'tr-in', cx: x, cy: Y(line[line.length - 1][1]), r: 4.5 });
        node(svg, 'text', { class: 'tr-in', x: x > w / 2 ? x - 6 : x + 6, y: m.t + 14, 'text-anchor': x > w / 2 ? 'end' : 'start' }, 'handed in');
    }
}
document.addEventListener('click', async e => {
    const a = e.target.closest && e.target.closest('#traces a[data-tr], #tasks a[href$="#traces"]');
    if (!a || e.ctrlKey || e.metaKey || e.shiftKey) return;
    e.preventDefault();
    const url = new URL(a.href);
    const r = await fetch('/bench/traces' + url.search).catch(() => null);
    if (!r || !r.ok) { location.href = a.href; return; }
    const fromTask = a.closest('#tasks');
    $('#traces').outerHTML = await r.text();
    history.replaceState(null, '', url.pathname + url.search + '#traces');
    traceChart();
    if (fromTask) $('#traces').scrollIntoView();
});

// the Open ladder: its ratings a ladder, the tournaments with seats taken or a winner, and the latest matches with a
// person's or a player's bot in them (the house's own pairs fill brackets, not this list); a part with nothing is hidden
async function openLadder() {
    const msg = $('#ld-msg');
    const [status, d] = await get('/api/ladder').catch(() => [0, {}]);
    if (status !== 200) { msg.className = 'msg bad'; msg.textContent = d.error || 'Open ladder unavailable.'; return; }
    // Each BYOK budget has its own ratings.
    const bare = n => n.replace(/^Claude /, '').replace(/^Gpt (\d)/, 'GPT-$1');
    const ago = t => { const s = Math.max(0, (Date.now() - t) / 1000); return s < 3600 ? `${Math.max(1, Math.round(s / 60))}m ago` : s < 86400 ? `${Math.round(s / 3600)}h ago` : `${Math.round(s / 86400)}d ago`; };
    const coins = n => n >= 1e6 ? (n / 1e6).toFixed(n % 1e6 ? 1 : 0) + 'M' : n >= 1e3 ? Math.round(n / 1e3) + 'K' : fmt(n);
    const rated = a => a.entrants.some(r => r.rating != null);
    const arenas = (d.arenas || []).filter(rated);
    if (arenas.length) {
        const seg = $('#ld-arena'), table = $('#ld-table');
        const fixed = arenas.find(a => a.arena === 'duel-kits');
        const own = arenas.filter(a => a.arena.startsWith('duel-byok/'));
        const budget = $('#ld-budget');
        let bracket = own[0]?.arena;
        budget.innerHTML = own.map(a => `<button type="button" data-v="${esc(a.arena)}">${esc(a.tab || a.arena)}</button>`).join('');
        seg.innerHTML = (fixed ? '<button type="button" data-v="fixed">Fixed kits</button>' : '')
            + (own.length ? '<button type="button" data-v="own">BYOK</button>' : '');
        const more = $('#ld-rated .ld-more');
        function expand(show) {
            const rows = [...table.tBodies[0].rows];
            rows.forEach((r, i) => { r.hidden = !show && i >= 5; });
            more.hidden = rows.length <= 5;
            more.textContent = show ? 'Show top 5' : 'Show all ' + rows.length;
            more.setAttribute('aria-expanded', String(show));
        }
        more.addEventListener('click', () => expand(more.getAttribute('aria-expanded') !== 'true'));
        const draw = key => {
            const a = arenas.find(x => x.arena === key), rows = a.entrants.filter(r => r.rating != null);
            const replays = rows.some(r => r.replay);
            table.tHead.innerHTML = '<tr><th>#</th><th>Bot</th><th>Model</th><th>Rating</th><th>Matches</th>' + (replays ? '<th></th>' : '') + '</tr>';
            table.tBodies[0].innerHTML = rows.map(r => `<tr class="${r.anchor ? 'ref' : ''}"><td>${r.rank || ''}</td><td>${esc(bare(r.name))}</td>`
                + `<td>${esc(bare((r.declared || {}).model || ''))}</td><td data-tip><span class="tip"><b>${esc(bare(r.name))}</b><span>${Math.round(r.rating)} [${Math.round(r.rating - 1.96 * (r.rd || 0))}, ${Math.round(r.rating + 1.96 * (r.rd || 0))}]</span></span>${Math.round(r.rating)}</td><td>${fmt(r.matches || 0)}</td>`
                + (replays ? `<td>${r.replay ? `<a href="${esc(r.replay)}">Replay</a>` : ''}</td>` : '') + '</tr>').join('');
            expand(false);
        };
        function select(ownKit) {
            for (const b of seg.children) {
                const on = (b.dataset.v === 'own') === ownKit;
                b.classList.toggle('on', on);
                b.setAttribute('aria-pressed', String(on));
            }
            budget.hidden = !ownKit;
            for (const b of budget.children) {
                b.classList.toggle('on', b.dataset.v === bracket);
                b.setAttribute('aria-pressed', String(b.dataset.v === bracket));
            }
            draw(ownKit ? bracket : fixed.arena);
        }
        for (const b of seg.children) b.addEventListener('click', () => select(b.dataset.v === 'own'));
        for (const b of budget.children) b.addEventListener('click', () => { bracket = b.dataset.v; select(true); });
        if (fixed || own.length) select(!fixed);
        else draw(arenas[0].arena);
        $('#ld-rated').hidden = false;
    }
    const t = d.tournaments || {};
    const open = [...(t.schedule || [])].sort((a, b) => a.starts_at - b.starts_at);
    const running = t.running || [], done = (t.recent || []).filter(b => (b.placed || []).length);
    if (d.world) $('#bracket-link').href = '/map?' + new URLSearchParams({ world: d.world, replays: 'brackets' });
    function format(b) {
        const detail = b.format || b.title || '';
        if (b.ladder === 'duel-kits') return 'Fixed kits · ' + esc(detail.replace(/ kits$/i, ''));
        if (b.ladder?.startsWith('duel-byok/')) return 'BYOK · ' + esc(detail);
        return esc(detail);
    }
    if (open.length) {
        $('#ld-schedule tbody').innerHTML = open.map(b => {
            const start = new Date(b.starts_at);
            const at = start.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
            return `<tr><td>${format(b)}</td><td>${esc(b.band)}</td><td>#${esc(String(b.registrar))}</td><td>${fmt(b.fee)} gp</td><td>${fmt(b.registered)}/${fmt(b.size)}</td><td><time datetime="${start.toISOString()}">${esc(at)}</time></td></tr>`;
        }).join('');
        $('#ld-upcoming').hidden = false;
    }
    if (running.length || done.length) {
        const watch = b => b.replay ? `<a href="${esc(b.replay)}">${b.ended ? 'Replay' : 'Watch'}</a>` : '';
        $('#ld-tours tbody').innerHTML = [...running, ...done.slice(0, 5)].map(b =>
            `<tr><td>${b.no ? "#" + esc(String(b.no)) + " · " : ""}${format(b)}</td><td>${b.ended ? esc(bare(b.winner || b.placed?.[0] || 'Unknown')) + ' <small>won</small>' : 'In progress'}</td>`
            + `<td>${b.paid_total ? coins(b.paid_total) + ' pot' : ''}</td><td>${b.ended ? ago(b.ended) : ''}</td><td>${watch(b)}</td></tr>`).join('');
        $('#ld-tour').hidden = false;
    }
    const recent = (d.recent || []).filter(g => !g.house).slice(0, 6);
    if (recent.length) {
        $('#ld-matches').tBodies[0].innerHTML = recent.map(g => `<tr><td>${esc(g.a)} <small>v</small> ${esc(g.b)}</td><td>${g.wins[0]}-${g.wins[1]}${g.draws ? ` <small>${g.draws} drawn</small>` : ''}</td>`
            + `<td>${g.end ? ago(g.end) : ''}</td><td>${g.replay ? `<a href="${esc(g.replay)}">Replay</a>` : ''}</td></tr>`).join('');
        $('#ld-recent').hidden = false;
    }
    const views = $('#ld-view');
    const panes = [...views.children].map(b => [b, document.getElementById(b.getAttribute('aria-controls'))]);
    for (const [button, pane] of panes) button.hidden = pane.hidden;
    const available = panes.filter(([button]) => !button.hidden);
    function showPane(id) {
        for (const [button, pane] of available) {
            pane.hidden = pane.id !== id;
            button.classList.toggle('on', !pane.hidden);
            button.setAttribute('aria-pressed', String(!pane.hidden));
        }
    }
    for (const [button, pane] of available) button.addEventListener('click', () => showPane(pane.id));
    function fromHash() {
        if (location.hash === '#tournaments') {
            showPane('tournaments');
            $('#ladder').scrollIntoView();
        } else if (available.length) showPane(available[0][1].id);
    }
    views.hidden = available.length < 2;
    addEventListener('hashchange', () => { if (['#ladder', '#tournaments'].includes(location.hash)) fromHash(); });
    fromHash();
    msg.className = 'msg';
    msg.textContent = stale(d) || (arenas.length || open.length || running.length || done.length || recent.length ? '' : 'No rated matches yet.');
}
function taskBrowser() {
    const buttons = [...document.querySelectorAll('.lg-cards button')];
    function showTask(active) {
        for (const button of buttons) {
            button.setAttribute('aria-expanded', String(button === active));
            document.getElementById(button.getAttribute('aria-controls')).hidden = button !== active;
        }
        hideTip(true);
    }
    for (const b of buttons) b.addEventListener('click', () => showTask(b.getAttribute('aria-expanded') === 'true' ? null : b));
    const requested = new URLSearchParams(location.search).get('task');
    if (requested && location.hash === '#tasks') showTask(buttons.find(b => b.getAttribute('aria-controls') === 'task-' + requested));
}
if (page === 'bench') { taskBrowser(); benchCharts(); traceChart(); openLadder(); }
if (page === 'bench' || page === 'research') { benchRuns(); chips(); }

// a model's trading tasks (/bench/economy): each task's coins at each game hour (net worth, or sourcing's spend) with its
// reference dashed (the start, or the order's ask), a game day a tick
function worthCharts() {
    const boxes = [...document.querySelectorAll('.chart[data-chart]')];
    const draw = box => {
        const d = JSON.parse(box.dataset.chart);
        box.textContent = '';
        const w = Math.max(280, box.clientWidth), h = 220, m = { l: 64, r: 16, t: 12, b: 44 };
        const svg = node(box, 'svg', { width: w, height: h, viewBox: `0 0 ${w} ${h}` });
        const ys = d.worth.map(p => p[1]), ref = d.ref ?? ys[0], lo = Math.min(ref, ...ys), hi = Math.max(ref, ...ys), pad = (hi - lo) * 0.1 || hi * 0.01 || 1;
        const y0 = Math.max(0, lo - pad), y1 = hi + pad, x1 = d.days * 24;
        const X = v => m.l + v / x1 * (w - m.l - m.r), Y = v => m.t + (y1 - v) / (y1 - y0) * (h - m.t - m.b);
        const short = v => Math.abs(v) >= 1e6 ? `${+(v / 1e6).toFixed(2)}M` : Math.abs(v) >= 1e3 ? `${Math.round(v / 1e3)}k` : String(Math.round(v));
        const grid = node(svg, 'g', { class: 'grid' });
        for (let i = 0; i <= 4; i++) {
            const v = y0 + (y1 - y0) * i / 4;
            node(grid, 'line', { x1: m.l, x2: w - m.r, y1: Y(v), y2: Y(v) });
            node(svg, 'text', { class: 'tick', x: m.l - 6, y: Y(v) + 5, 'text-anchor': 'end' }, short(v));
        }
        for (let day = 0; day <= d.days; day++) {
            node(grid, 'line', { x1: X(day * 24), x2: X(day * 24), y1: m.t, y2: h - m.b });
            if (day < d.days) node(svg, 'text', { class: 'tick', x: X(day * 24 + 12), y: h - m.b + 18, 'text-anchor': 'middle' }, String(day + 1));
        }
        node(svg, 'text', { class: 'tick', x: (m.l + w - m.r) / 2, y: h - 6, 'text-anchor': 'middle' }, 'Game day');
        node(svg, 'line', { class: 'ref', x1: m.l, x2: w - m.r, y1: Y(ref), y2: Y(ref) });
        if (d.ref_label) node(svg, 'text', { class: 'ref', x: m.l + 6, y: Y(ref) - 6 }, d.ref_label);
        node(svg, 'polyline', { class: 'worth', points: d.worth.map(([x, y]) => `${X(x)},${Y(y)}`).join(' ') });
        const end = d.worth[d.worth.length - 1];
        node(svg, 'text', { class: 'lbl', x: X(end[0]) - 4, y: Y(end[1]) - 8, 'text-anchor': 'end' }, short(end[1]));
    };
    boxes.forEach(draw);
    // The replay iframe can load or resize its panel without resizing the viewport.
    const resize = new ResizeObserver(entries => {
        for (const {target} of entries) {
            if (target.firstElementChild?.viewBox.baseVal.width !== Math.max(280, target.clientWidth)) draw(target);
        }
    });
    boxes.forEach(box => resize.observe(box));
}
if (page === 'economy') worthCharts();

// ---- a player's page: every skill with its rank, account value and its top slots, kill counts, collection log, speedruns ----
async function player() {
    const q = new URLSearchParams(location.search), msg = $('#pl-msg');
    const name = q.get('name') || '';
    $('#pl-name').textContent = shown(name) || 'Player';
    document.title = `${shown(name)} - Hiscores - ${document.body.dataset.site}`;
    $('#pl-back').href = '/hiscores' + (q.get('world') ? '?world=' + encodeURIComponent(q.get('world')) : '');
    const [status, d] = await get('/api/player?' + new URLSearchParams({ ...(q.get('world') ? { world: q.get('world') } : {}), name })).catch(() => [0, {}]);
    if (status !== 200) { msg.className = 'msg bad'; msg.textContent = d.error || 'Hiscores unavailable.'; return; }
    msg.className = 'msg'; msg.textContent = stale(d);
    const time = t => { const s = Math.floor(t * (d.tickMs || 600) / 100); return `${Math.floor(s / 600)}:${String(Math.floor(s / 10) % 60).padStart(2, '0')}.${s % 10}`; };
    $('tbody', $('#pl-runs')).innerHTML = d.speedruns.length ? d.speedruns.map(r => `<tr><td><a href="/hiscores?${new URLSearchParams({ board: 'speedruns', quest: r.quest })}">${esc(r.quest)}</a></td>`
        + `<td>${time(r.ticks)}</td><td>${placed(r)}</td></tr>`).join('') : '<tr><td class="dim">No quest speedruns yet.</td><td></td><td></td></tr>';
    if (!d.skills) {  // a character of the Questing world alone: its speedruns are its page
        $('#pl-back').href = '/hiscores?board=speedruns';
        $('#pl-sub').textContent = 'Ranked on the speedrun boards only';
        $('#pl-body').replaceChildren($('#pl-speedruns'));
        $('#pl-body').hidden = false;
        return;
    }
    const who = { resident: AI ? 'AI' : 'Resident bot', bot: 'Game bot' }[d.who];
    // what an AI did is counted from a day on (aiSince and the like): a person's is an amount and its share, never a share
    // alone; an AI's or a bot's is all of it
    const day = ms => new Date(ms).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });
    const pct = (ai, n) => ai == null ? '-' : ai ? ai + '%' : n > 0 ? '<1%' : '-';
    const short = n => n >= 1e6 ? (n / 1e6).toFixed(1).replace(/\.0$/, '') + 'M' : n >= 1e4 ? Math.round(n / 1e3) + 'K' : fmt(n);
    // levels a staff command set: the character is on no board, its page says why
    $('#pl-sub').textContent = [who, d.group ? 'Group ironman' : d.ironman ? 'Ironman' : '', d.staffSet ? 'Levels set by staff: not ranked' : '', d.combat ? 'Combat level ' + d.combat : '', d.questPoints != null ? fmt(d.questPoints) + ' quest points' : '',
        !AI ? '' : d.aiXp && !who ? `${short(d.aiXp)} XP (${pct(d.ai, d.aiXp)}) with an AI at the controls, counted since ${day(d.aiSince)}`
            : d.ai ? d.ai + '% of XP with an AI at the controls' : ''].filter(Boolean).join(' · ');
    if (d.timeSince) $('#pl-skills abbr').title = `Overall: time played. A skill: time spent training it, counted since ${day(d.timeSince)}`;
    $('tbody', $('#pl-skills')).innerHTML = d.skills.map(s => `<tr><td><a href="/hiscores?${new URLSearchParams({ world: d.world, skill: s.skill, name: d.name })}">`
        + `<img src="/sprite/ui/${ICON[s.skill]}.png" alt=""> ${s.skill}</a></td><td>${fmt(s.level)}</td><td>${fmt(s.xp)}</td><td>${s.rank ? fmt(s.rank) : '-'}</td><td>${spent(s.time)}</td>${AI ? `<td>${s.ai == null ? '-' : `${pct(s.ai, s.aiXp)} / ${s.bot ?? 0}%`}</td>` : ''}</tr>`).join('');
    const w = d.wealth || {};
    $('#pl-worth').textContent = fmt(w.value || 0) + ' gp';
    $('#pl-worth-rank').textContent = [w.rank ? `rank ${fmt(w.rank)} among the richest` : '', w.exchange ? fmt(w.exchange) + ' gp of it on the Grand Exchange' : ''].filter(Boolean).join(', ');
    const items = (id, list, none) => { $(id).innerHTML = list && list.length ? list.map(item).join('') : `<span class="dim">${none}</span>`; };
    items('#pl-top', w.top, 'Nothing of value.'); items('#pl-worn', w.worn, 'Nothing worn.'); if (w.bankPrivate) $('#pl-bank').innerHTML = '<span class="dim">Bank private.</span>'; else items('#pl-bank', w.bank, 'Empty bank.');
    $('#pl-kills-since').textContent = AI && d.aiKillsSince ? `with an AI counted since ${day(d.aiKillsSince)}` : '';
    $('tbody', $('#pl-kills')).innerHTML = d.kills.length ? d.kills.map(k => `<tr><td>${esc(k.boss)}</td><td>${fmt(k.count)}</td>${AI ? `<td>${k.ai ? fmt(k.ai) : '-'}</td>` : ''}</tr>`).join('') : '<tr><td class="dim">No boss kills yet.</td><td></td>' + (AI ? '<td></td>' : '') + '</tr>';
    $('#pl-log-count').textContent = `${fmt(d.log.have)} / ${fmt(d.log.of)}`
        + (AI && d.log.ai ? ` · ${fmt(d.log.ai)} (${pct(Math.floor(100 * d.log.ai / d.log.have), d.log.ai)}) obtained with an AI, counted since ${day(d.log.aiSince)}` : '');
    // an item an AI obtained: marked, and how many on hover
    const logged = i => AI && i.ai ? item({ ...i, name: `${i.name} (${fmt(i.ai)} with an AI)` }).replace('class="item"', 'class="item ai"') : item(i);
    $('#pl-log-cats').innerHTML = d.log.categories.length ? d.log.categories.map(c => `<div class="cat"><h3>${esc(c.name)} <span class="dim">${c.have} / ${c.of}${AI && c.ai ? ` · ${c.ai} with an AI` : ''} · ${esc(c.tab)}</span></h3>`
        + `<div class="items">${c.items.map(logged).join('')}</div></div>`).join('') : '<p class="dim">Nothing logged yet.</p>';
    $('#pl-body').hidden = $('#pl-log').hidden = false;
}
if (page === 'player') player();

// ---- the staff portal (/admin): moderation, accounts, roles, world settings, the audit log, the list of controls and
// the sign-in's two-factor, each the world's /api/staff, which reads who is signed in and their role itself; what a
// role may not do is not offered ----
function admin() {
    let me = null, world = null, tab = 'visitors', view = null;
    const post = async (action, body = {}) => {
        const r = await fetch('/api/admin/' + action, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ world, ...body }) }).catch(() => null);
        return r ? await r.json().catch(() => ({ error: 'failed' })) : { error: 'unavailable' };
    };
    // every world at once: each one's answer with the world it came from
    const everywhere = (action, body = {}) => Promise.all(me.worlds.map(async w => ({ ...await post(action, { ...body, world: w.id }), from: w })));
    const refusal = d => d.why || ({ session: 'Sign-in ended: sign in again on the Account page.', role: 'Role does not allow that.',
        staff: 'Not staff.', limit: 'Too many requests: wait a minute.', closed: 'Portal closed.',
        passkey: 'Passkey not accepted. Sign in with your password.', passkey_due: 'Your passkey is needed: reload the page.', login: 'That is not your password.',
        code: 'Two-factor code needed: reload the page.', twofactor: 'Add a passkey or turn codes on first (Security).',
        unavailable: 'World not answering.' })[d.error] || 'Failed.';
    const when = s => s ? String(s).slice(5, 16).replace('T', ' ') : '';
    const may = a => me.may.includes(a);
    const rows = (id, list, cells, none) => { $(id).innerHTML = list.length ? list.map(r => '<tr>' + cells(r).map(c => `<td>${c}</td>`).join('') + '</tr>').join('') : `<tr><td colspan="9" class="dim">${none}</td></tr>`; };
    const ROLE = ['player', 'moderator', 'administrator', 'owner'];
    const change = e => e.action === 'rights' ? 'role: ' + ROLE[e.until] : e.action === 'owner' ? (e.until ? 'made owner' : 'owner taken') : e.action === 'twofactor' ? (e.until ? 'two-factor' : 'two-factor reset') : e.action === 'twofactor_staff' ? (e.until ? 'two-factor required of staff' : 'two-factor not required of staff') : e.action;
    const until = e => !['mute', 'ban', 'ipban'].includes(e.action) || !e.until ? '' : e.until - Date.now() > 3e11 ? 'permanent' : new Date(e.until).toISOString().slice(5, 16).replace('T', ' ');
    const ofId = id => me.worlds.find(w => w.id === id)?.name || String(id);
    const called = w => w ? `World ${w.number} - ${w.name}` : 'the world';
    // a list to pick from is a row of buttons: each select stays as the form's value, unseen, and its buttons follow it
    for (const select of document.querySelectorAll('#staff-in select')) {
        const seg = document.createElement('div');
        seg.className = 'seg'; seg.setAttribute('role', 'group'); seg.setAttribute('aria-label', select.parentElement.firstChild.textContent.trim());
        const draw = () => seg.replaceChildren(...[...select.options].filter(o => !o.hidden).map(o => {
            const b = document.createElement('button');
            b.type = 'button'; b.textContent = o.text; b.dataset.value = o.value; b.disabled = select.disabled;
            b.classList.toggle('on', o.selected); b.setAttribute('aria-pressed', o.selected);
            return b;
        }));
        seg.addEventListener('click', e => {
            const b = e.target.closest('button');
            if (!b) return;
            e.preventDefault();
            select.value = b.dataset.value; draw();
            seg.querySelector('.on')?.focus();
            select.dispatchEvent(new Event('change', { bubbles: true }));
        });
        new MutationObserver(draw).observe(select, { childList: true, subtree: true, attributes: true });
        select.form?.addEventListener('reset', () => setTimeout(draw));
        select.hidden = true; select.after(seg); draw();
    }

    // players: who is on now, who has ever been, and each of them a page of its own (below)
    let people = null, showing = 'visitors';
    const HOW = { person: 'Person', ai: 'AI', both: 'Person, AI' };
    const unfolded = new Set(); // the accounts whose characters are shown
    const ago = ms => { const m = (Date.now() - ms) / 60000; return !ms ? 'over a month ago' : m < 60 ? `${Math.max(1, Math.round(m))} min ago` : m < 1440 ? `${Math.round(m / 60)} h ago` : m < 2880 ? 'yesterday' : `${Math.floor(m / 1440)} days ago`; };
    const day = ms => new Date(ms).toLocaleDateString('en-US', { month: 'short', day: 'numeric', timeZone: 'UTC' });
    const hours = s => s < 3600 ? `${Math.round(s / 60)} min` : `${(s / 3600).toFixed(1)} h`;
    /** The worlds' answers as one: an account once, with its characters on each world. */
    function together(answers) {
        const all = new Map();
        for (const d of answers) for (const p of d.players) {
            const mine = p.characters.map(c => ({ ...c, world: d.from })), a = all.get(p.account);
            if (!a) { all.set(p.account, { ...p, characters: mine }); continue; }
            a.characters.push(...mine);
            a.how = !a.how || !p.how || a.how === p.how ? a.how || p.how : 'both';
            a.online = [a.online, p.online].includes('person') ? 'person' : a.online || p.online;
            a.first = Math.min(a.first, p.first); a.last = Math.max(a.last || 0, p.last || 0) || null;
            a.playedS += p.playedS; a.total = Math.max(a.total, p.total);
            a.ours ||= p.ours; a.staff ||= p.staff; a.near ||= p.near;
        }
        for (const a of all.values()) a.characters.sort((x, y) => (y.last || 0) - (x.last || 0));
        return [...all.values()].sort((x, y) => !!y.online - !!x.online || (y.last || 0) - (x.last || 0));
    }
    async function visitors() {
        const answers = await everywhere('visitors'), up = answers.filter(d => d.ok);
        people = up.length ? { players: together(up) } : null;
        $('#pl-stats').innerHTML = ''; $('#pl-days').innerHTML = ''; $('#pl-count').textContent = ''; $('#pl-note').textContent = '';
        if (!people) return rows('#pl-list', [], () => [], esc(refusal(answers[0] || {})));
        const guests = people.players.filter(p => !p.ours), week = Date.now() - 7 * 864e5, sum = k => up.reduce((n, d) => n + (d.now[k] || 0), 0);
        const stat = (n, label) => `<div><dt>${label}</dt><dd>${fmt(n)}</dd></div>`;
        $('#pl-stats').innerHTML = stat(sum('humans'), 'People online') + stat(guests.filter(p => p.online).length, 'Visitors online')
            + stat(guests.filter(p => p.last > week).length, 'Visitors this week') + stat(guests.length, 'Visitors ever');
        // someone on two worlds in a day is one visitor
        const ours = new Set(people.players.filter(p => p.ours).map(p => p.account));
        const days = up[0].days.map(({ day }) => {
            const who = new Set(up.flatMap(d => d.days.find(x => x.day === day)?.accounts || [])), mine = [...who].filter(a => ours.has(a)).length;
            return { day, visitors: who.size - mine, ours: mine };
        });
        const most = Math.max(1, ...days.map(x => x.visitors));
        $('#pl-days').innerHTML = days.map(x => `<div title="${esc(x.day)}: ${x.visitors} visitors, ${x.ours} of yours"><b>${x.visitors || ''}</b><i></i><span>${Number(x.day.slice(8))}</span></div>`).join('');
        document.querySelectorAll('#pl-days i').forEach((bar, i) => { bar.style.height = `${Math.round(56 * days[i].visitors / most)}px`; }); // the site's policy takes no style in the markup
        const rest = sum('rl') + sum('bots'), down = answers.filter(d => !d.ok).map(d => called(d.from));
        $('#pl-note').textContent = `A visitor is an account that is not staff and never signed in from a staff account's address. `
            + (rest ? `The worlds' own ${fmt(rest)} bots online are not listed. ` : '') + (down.length ? `Not answering: ${down.join(', ')}.` : '');
        list();
    }
    function list() {
        const l = people.players.filter(p => showing === 'all' || (showing === 'online' ? p.online : !p.ours));
        $('#pl-count').textContent = `${l.length} ${l.length === 1 ? 'account' : 'accounts'}`;
        const cells = (p, name) => [name, p.how ? HOW[p.how] : '<span class="dim">Unknown</span>', p.online ? '<span class="good">Online</span>' : esc(ago(p.last)), esc(day(p.first)), hours(p.playedS), p.total ? fmt(p.total) : '']
            .map(c => `<td>${c}</td>`).join('');
        $('#pl-list').innerHTML = l.map(p => {
            const open = unfolded.has(p.account), n = p.characters.length;
            const only = n === 1 ? ` <span class="dim">${p.characters[0].name !== p.account ? esc(shown(p.characters[0].name)) + ', ' : ''}${esc(p.characters[0].world.name)}</span>` : '';
            // an account a person has played is a person's: which of its characters an AI plays is said on theirs
            return `<tr>${cells({ ...p, how: p.how === 'both' ? 'person' : p.how }, `<button type="button" class="who" data-open="${esc(p.account)}">${esc(shown(p.account))}</button>`
                + (p.staff ? ' <span class="dim">staff</span>' : p.near ? ` <span class="dim">same address as ${esc(shown(p.near))}</span>` : p.ours ? ' <span class="dim">yours</span>' : '') + only
                + (n > 1 ? `<button type="button" class="fold" data-fold="${esc(p.account)}" aria-expanded="${open}">${n} characters</button>` : ''))}</tr>`
                + (open && n > 1 ? p.characters.map(c => `<tr class="of">${cells(c, `${esc(shown(c.name))} <span class="dim">${esc(c.world.name)}</span>`)}</tr>`).join('') : '');
        }).join('') || `<tr><td colspan="6" class="dim">${showing === 'online' ? 'Nobody is on now.' : 'Nobody yet.'}</td></tr>`;
    }
    $('#pl-list').addEventListener('click', e => {
        const name = e.target.closest('[data-fold]')?.dataset.fold;
        if (!name) return;
        if (!unfolded.delete(name)) unfolded.add(name);
        list();
        $(`#pl-list [data-fold="${CSS.escape(name)}"]`).focus();
    });
    $('#pl-show').addEventListener('click', e => {
        const b = e.target.closest('button');
        if (!b || !people) return;
        showing = b.dataset.show;
        for (const x of document.querySelectorAll('#pl-show button')) x.classList.toggle('on', x === b);
        list();
    });
    for (const id of ['#pl-list', '#reports']) $(id).addEventListener('click', e => { const b = e.target.closest('[data-open]'); if (b) lookup(b.dataset.open); });
    $('#acct-back').addEventListener('click', () => show('visitors'));

    // reports: the world's Report Abuse queue
    async function reports() {
        const answers = await everywhere('reports'), up = answers.filter(d => d.ok);
        if (!up.length) return rows('#reports', [], () => [], esc(refusal(answers[0] || {})));
        const all = up.flatMap(d => d.reports.map(r => ({ ...r, from: d.from }))).sort((a, b) => String(b.time).localeCompare(String(a.time)));
        rows('#reports', all, r => [esc(when(r.time)), esc(r.from.name), `<button type="button" class="who" data-open="${esc(r.target)}">${esc(shown(r.target))}</button>`, esc(shown(r.reporter)), esc(r.rule),
            r.chat && r.chat.length ? `<details><summary>${r.chat.length} lines</summary><pre>${esc(r.chat.join('\n'))}</pre></details>` : '<span class="dim">none</span>',
            r.open ? `<button class="btn" data-w="${r.from.id}" data-mute="${esc(r.target)}">Mute 2d</button><button class="btn quiet" data-w="${r.from.id}" data-dismiss="${esc(r.target)}">Dismiss</button>` : `<span class="dim">${esc(r.handledBy || 'handled')}</span>`],
            'No reports.');
    }
    $('#reports').addEventListener('click', async e => {
        const b = e.target.closest('[data-mute], [data-dismiss]');
        if (!b) return;
        const d = await busy(b, '...', () => b.dataset.mute ? post('mute', { world: Number(b.dataset.w), target: b.dataset.mute, duration: '2d', reason: 'Report Abuse' }) : post('dismiss', { world: Number(b.dataset.w), target: b.dataset.dismiss, reason: 'report dismissed' }));
        say('#report-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        reports();
    });

    // one account's page: its facts, what staff may do to it, its chat and its history; a reset link to its confirmed email (administrators), deletion on its player's request (owners)
    let acct = null;
    const stamp = s => s ? String(s).slice(0, 16).replace('T', ' ') + ' UTC' : 'never';
    const held = ms => !ms ? 'no' : ms - Date.now() > 3e11 ? 'permanently' : 'until ' + stamp(new Date(ms).toISOString());
    const find = $('#acct-find'), resetLink = $('#acct-reset'), erase = $('#acct-delete');
    async function lookup(name) {
        const d = await busy($('button', find), 'Opening...', () => post('account', { target: name }));
        if (!d.ok) { if (tab !== 'visitors') show('visitors'); return say('#acct-msg', refusal(d), 'bad'); }
        if (acct?.account !== d.account) { for (const id of ['#mod-msg', '#reset-msg', '#delete-msg', '#chat-msg']) say(id, ''); resetLink.reset(); erase.reset(); act.reset(); timed(); $('#chat-lines').hidden = true; $('#acct-more').open = false; }
        acct = d; find.reset(); say('#acct-msg', '');
        show('account');
        $('#acct-name').textContent = shown(d.account);
        const seen = people?.players.find(p => p.account === d.login) || people?.players.find(p => p.account === d.account);
        const facts = [['Role', d.role], ['Created', stamp(d.created)], ['Last on', seen?.online ? 'now' : seen?.last ? stamp(new Date(seen.last).toISOString()) : stamp(d.lastLogin)], ...(seen ? [['Played', hours(seen.playedS)]] : []), ['Muted', held(d.muted)], ['Banned', held(d.banned)],
            ['Email', { none: 'none', confirmed: 'confirmed', unconfirmed: 'set, not confirmed' }[d.email]], ['Two-factor', d.twofactor ? 'on' : 'off']];
        if (d.login !== d.account) facts.unshift(['A character of', shown(d.login)]);
        if (d.names.length > 1) facts.push(['Names', d.names.map(shown).join(', ')]);
        if (d.address != null) facts.push(['Last address', d.address || 'none yet']);
        $('#acct-facts').innerHTML = facts.map(([k, v]) => `<tr><th scope="row">${k}</th><td>${esc(v)}</td></tr>`).join('');
        rows('#acct-chars', d.characters, c => [`<b>${esc(shown(c.character.split('@')[0]))}</b>`, esc(`World ${c.number} - ${shown(c.character.split('@')[1])}`), fmt(c.combat), fmt(c.total), c.online ? 'online' : ''], 'No characters yet.');
        rows('#acct-log', d.log, e => [esc(when(e.at)), esc(ofId(e.world)), esc(shown(e.actor)), esc(change(e)), esc(until(e)), esc(e.reason)], 'Nothing logged.');
        for (const [undo, on] of [['unmute', d.muted], ['unban', d.banned]]) act.action.querySelector(`[value="${undo}"]`).hidden = !on;
        resetLink.hidden = !may('reset'); erase.hidden = !may('delete'); $('#acct-more').hidden = !may('reset');
        $('#mod-hint').textContent = me.role === 'moderator' ? 'At most 7 days, and never staff. Logged with your name.' : 'Logged with your name.';
    }
    const act = $('#mod-act');
    const timed = () => { act.reason.placeholder = ['mute', 'ban'].includes(act.action.value) ? 'Shown to the player' : 'For the log'; act.duration.parentElement.hidden = !['mute', 'ban'].includes(act.action.value); $('[type=submit]', act).textContent = act.action.selectedOptions[0].text; };
    /** Each of the account's characters, asked of the world it is on. */
    const ofCharacters = action => Promise.all(acct.characters.map(async c => {
        const [name] = c.character.split('@'), w = me.worlds.find(x => x.number === c.number);
        return { ...await post(action, { world: w?.id, target: name, reason: act.reason.value }), name, from: w };
    }));
    async function kick() {
        const done = (await ofCharacters('kick')).filter(d => d.ok);
        return done.length ? { ok: true, message: done.map(d => `${shown(d.name)} kicked from ${called(d.from)}.`).join(' ') } : { why: `${shown(acct.account)} is not on any world.` };
    }
    act.action.addEventListener('change', timed);
    act.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('[type=submit]', act), 'Doing...', () => act.action.value === 'kick' ? kick() : post(act.action.value, { target: acct.account, duration: act.duration.value, reason: act.reason.value }));
        if (d.ok) { act.reset(); await lookup(acct.account); }
        timed();
        say('#mod-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
    });
    $('#chat-look').addEventListener('click', async e => {
        const answers = await busy(e.currentTarget, 'Looking...', () => ofCharacters('chat'));
        const said = answers.filter(d => d.ok && d.lines.length), bad = answers.find(d => !d.ok);
        $('#chat-lines').hidden = !said.length;
        $('#chat-lines').textContent = said.map(d => `${shown(d.name)}, ${called(d.from)}\n${d.lines.join('\n')}`).join('\n\n');
        say('#chat-msg', bad ? refusal(bad) : said.length ? '' : 'Nothing said on any world since it started.', bad ? 'bad' : '');
    });
    find.addEventListener('submit', e => {
        e.preventDefault();
        if (!NAME.test(find.target.value.trim())) return say('#acct-msg', RULE.name, 'bad');
        lookup(find.target.value.trim());
    });
    resetLink.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('button', resetLink), 'Sending...', () => post('reset', { target: acct.account, reason: resetLink.reason.value }));
        say('#reset-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
    });
    erase.addEventListener('submit', async e => {
        e.preventDefault();
        if (!confirm(`Delete ${shown(acct.account)} and every character it has? This cannot be undone.`)) return;
        const d = await busy($('button', erase), 'Deleting...', () => post('delete', { target: acct.account, confirm: erase.confirm.value.trim(), reason: erase.reason.value }));
        if (!d.ok) return say('#delete-msg', refusal(d), 'bad');
        acct = null; show('visitors'); say('#acct-msg', d.message, 'good');
    });

    // roles: owners, administrators and moderators, who granted what, and (owners) setting one
    async function roles() {
        const d = await post('staff');
        if (!d.ok) return rows('#owners', [], () => [], esc(refusal(d)));
        rows('#owners', d.owners, o => [`<b>${esc(shown(o.account))}</b>`, o.source === 'config' ? 'the worlds\' config' : `granted by ${esc(shown(o.by))}, ${esc(when(o.at))}`], 'None.');
        rows('#staff-list', d.staff, s => [`<b>${esc(shown(s.account))}</b>`, esc(s.role)], 'None yet.');
        rows('#history', d.history, e => [esc(when(e.at)), esc(shown(e.actor)), esc(shown(e.target)), esc(change(e)), esc(e.reason)], 'No changes yet.');
    }
    const role = $('#role-set');
    role.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('button[type=submit]', role), 'Setting...', () => post('role', { account: role.account.value.trim(), role: role.role.value, reason: role.reason.value }));
        say('#role-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        if (d.ok) { role.reset(); roles(); }
    });

    // world settings: the preset, its dials and the minigames for the next start (the owner's saved choice)
    const form = $('#settings');
    let picked = null; // the world whose settings are open
    $('#settings-back').addEventListener('click', () => show('worlds'));
    function dials(name, overrides = {}) {
        const t = view.table, base = t.presets[name].dials, owner = may('preset');
        $('#preset-about').textContent = t.presets[name].about || '';
        $('#dials').innerHTML = Object.entries(t.dials).filter(([key, def]) => def.live !== false && typeof base[key] !== 'object').map(([key, def]) => {
            const next = key in overrides ? overrides[key] : base[key], now = view.dials[key], off = owner ? '' : ' disabled';
            const input = typeof base[key] === 'boolean' ? `<input type="checkbox" data-dial="${key}" aria-label="${esc(def.label)}"${next ? ' checked' : ''}${off}>`
                : `<input type="number" step="any" data-dial="${key}" aria-label="${esc(def.label)}" value="${esc(next)}"${off}>`;
            return `<tr><td><b>${esc(def.label)}</b>${def.unit && def.unit !== 'on/off' ? ` <span class="dim">(${esc(def.unit)})</span>` : ''}<small>${esc(def.about || '')}</small></td>`
                + `<td>${esc(typeof now === 'boolean' ? (now ? 'on' : 'off') : now)}</td><td>${input}</td></tr>`;
        }).join('');
    }
    async function settings() {
        $('#settings-name').textContent = called(picked);
        const d = await post('settings', { world: picked.id });
        if (!d.ok) return say('#settings-msg', refusal(d), 'bad');
        view = d;
        const saved = d.saved || {}, owner = may('preset'), t = d.table;
        $('#settings-state').textContent = `Runs ${t.presets[d.preset].label}, from the ${d.source === 'owner' ? 'owner\'s choice' : 'config'}` + (d.restartPending ? '. A saved choice waits for its next start.' : '.');
        form.preset.innerHTML = Object.entries(t.presets).map(([n, p]) => `<option value="${esc(n)}">${esc(p.label)}</option>`).join('');
        form.preset.value = saved.preset || d.preset; form.preset.disabled = !owner;
        $('#flags').innerHTML = d.flags.map(f => `<label class="pick"><input type="checkbox" data-flag="${f.key}"${(saved.flags && f.key in saved.flags ? saved.flags[f.key] : f.on) ? ' checked' : ''}${owner ? '' : ' disabled'}> ${esc(f.label)} <small>now ${f.on ? 'on' : 'off'}</small></label>`).join('');
        dials(form.preset.value, saved.preset ? (saved.preset === form.preset.value ? saved.overrides || {} : {}) : d.overrides);
        $('#settings-buttons').hidden = !owner;
    }
    form.preset.addEventListener('change', () => dials(form.preset.value));
    function choice() {
        const base = view.table.presets[form.preset.value].dials, overrides = {}, flags = {};
        for (const i of form.querySelectorAll('[data-dial]')) {
            const v = i.type === 'checkbox' ? i.checked : Number(i.value);
            if (v !== base[i.dataset.dial]) overrides[i.dataset.dial] = v;
        }
        for (const i of form.querySelectorAll('[data-flag]')) flags[i.dataset.flag] = i.checked;
        return { preset: form.preset.value, overrides, flags };
    }
    async function save(button, body, done) {
        const d = await busy(button, 'Saving...', () => post('preset', { ...body, world: picked.id }));
        say('#settings-msg', d.ok ? done(d) : refusal(d), d.ok ? 'good' : 'bad');
        if (d.ok) settings();
    }
    form.addEventListener('submit', e => { e.preventDefault(); save($('button[type=submit]', form), choice(), () => `Saved: ${called(picked)} takes it when it next starts.`); });
    $('#settings-restart').addEventListener('click', e => {
        if (confirm(`Restart ${called(picked)} now? Everyone there gets a 60-second warning, and it starts on these settings.`))
            save(e.currentTarget, { ...choice(), restart: true }, d => `Saved: ${called(picked)} restarts in ${d.restartIn} s.`);
    });
    $('#settings-reset').addEventListener('click', e => save(e.currentTarget, { reset: true }, () => `Owner's choice cleared: ${called(picked)} takes its config from its next start.`));

    // worlds: each one's state, who is on it and its preset; its settings open from here. An owner also sees the host's
    // other worlds, and adds one from a role and a preset, or stops, starts or removes (after its backup) an added one, by
    // the host agent once the account home says the owner may
    async function worlds() {
        const [seen, set, host] = await Promise.all([everywhere('visitors'), everywhere('settings'), may('capacity') ? post('capacity', { op: 'list' }) : {}]);
        $('#cap-more').hidden = !host.ok;
        if (host.ok) {
            const f = $('#cap-add'), role = f.role.value, preset = f.preset.value;
            f.role.innerHTML = host.roles.map(r => `<option value="${esc(r)}">${esc(shown(r))}</option>`).join('');
            f.preset.innerHTML = host.presets.map(p => `<option value="${esc(p.name)}">${esc(p.label)}</option>`).join('');
            if (role) { f.role.value = role; f.preset.value = preset; }
        }
        const held = new Map((host.worlds || []).map(w => [w.id, w]));
        const listed = me.worlds.map((w, i) => {
            const v = seen[i], t = set[i], h = held.get(w.id);
            held.delete(w.id);
            return { ...h, name: called(w), state: v.ok ? 'running' : h?.state === 'running' ? 'not answering' : h?.state || 'not answering', people: v.ok ? fmt(v.now.humans) : '', bots: v.ok ? fmt(v.now.rl + v.now.bots) : '',
                preset: t.ok ? t.table.presets[t.preset].label : '', waits: t.ok && t.restartPending, open: t.ok && w.id };
        });
        const others = [...held.values()].map(h => ({ ...h, name: shown(h.world), people: '', bots: '', preset: (host.presets.find(p => p.name === h.preset) || {}).label || '', hidden: !h.added }));
        rows('#cap-worlds', [...listed, ...others], w => [`<b>${esc(w.name)}</b>${w.hidden ? ' <span class="dim">not public</span>' : ''}`,
            `<span class="${w.state === 'running' ? 'good' : 'bad'}">${esc(shown(w.state))}</span>`, w.people, w.bots, esc(w.preset) + (w.waits ? ' <span class="dim">change waits for restart</span>' : ''),
            (w.open ? `<button class="btn" data-settings="${w.open}">Settings</button>` : '') + (!w.added ? '' : w.state === 'running' ? `<button class="btn quiet" data-op="stop" data-w="${esc(w.world)}">Stop</button>`
            : `<button class="btn" data-op="start" data-w="${esc(w.world)}">Start</button><button class="btn quiet" data-op="remove" data-w="${esc(w.world)}">Remove</button>`)], 'No worlds.');
        if (host.error) say('#cap-msg', refusal(host), 'bad');
    }
    $('#cap-worlds').addEventListener('click', async e => {
        const b = e.target.closest('button');
        if (!b) return;
        if (b.dataset.settings) { picked = me.worlds.find(w => w.id === Number(b.dataset.settings)); say('#settings-msg', ''); show('settings'); return $('#settings-name').focus(); }
        const { op, w } = b.dataset;
        if (op === 'stop' && !confirm(`Stop ${w}? Everyone on it is saved and logged out.`)) return;
        if (op === 'remove' && !confirm(`Remove ${w}? It is backed up first; then its containers go and its folder is kept aside on the host.`)) return;
        const d = await busy(b, op === 'remove' ? 'Backing up...' : '...', () => post('capacity', { op, target: w }));
        say('#cap-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        worlds();
    });
    $('#cap-add').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('[type=submit]', f), 'Starting...', () => post('capacity', { op: 'add', role: f.role.value, preset: f.preset.value }));
        say('#cap-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        worlds();
    });

    // the audit log: every staff action on every world, newest first
    let asked = 0, typing = 0;
    async function audit() {
        const mine = ++asked, d = { ...await post('log', { target: $('#log-find').target.value.trim(), limit: 100 }), asked: mine };
        if (d.asked !== asked) return; // more was typed meanwhile
        if (!d.ok) return rows('#audit', [], () => [], esc(refusal(d)));
        rows('#audit', d.log, e => [esc(when(e.at)), esc(ofId(e.world)), esc(shown(e.actor)), esc(change(e)), esc(e.target), esc(until(e)), esc(e.reason)], 'Nothing logged.');
    }
    $('#log-find').addEventListener('submit', e => { e.preventDefault(); audit(); });
    $('#log-find').addEventListener('input', () => { clearTimeout(typing); typing = setTimeout(audit, 300); });

    // controls: every staff and developer control, as the world's own lists have them
    let ctl = null, rank = '';
    const WHO = { player: 'Everyone', moderator: 'Moderators and up', administrator: 'Administrators and owners', owner: 'Owners' };
    function commands() {
        const q = $('#ctl-find').value.trim().toLowerCase();
        const list = ctl.commands.filter(c => (!rank || c.who === rank) && (!q || `${c.name} ${c.usage} ${c.what}`.toLowerCase().includes(q)));
        rows('#ctl-commands', list, c => [`<code>::${esc(c.name)}</code>` + (c.usage && c.usage !== '::' + c.name ? `<small>${esc(c.usage)}</small>` : ''),
            esc(shown(c.who)) + (c.staff ? ' <span class="dim">(staff)</span>' : ''), c.what ? esc(c.what) : '<span class="dim">Not described.</span>'], 'No command matches.');
    }
    async function controls() {
        const d = await post('controls');
        if (!d.ok) return rows('#ctl-portal', [], () => [], esc(refusal(d)));
        ctl = d;
        rows('#ctl-portal', d.portal, a => [`<code>${esc(a.action)}</code>`, WHO[a.who], esc(a.what)], '');
        rows('#ctl-operator', d.operator, a => [`<code>just mod ${esc(a.action)}</code>` + (a.usage ? `<small>${esc(a.usage)}</small>` : ''), 'Host operator', esc(a.what)], '');
        $('#ctl-count').textContent = d.commands.length;
        $('#ctl-about').textContent = d.open ? 'This world runs in developer mode: every command answers to everyone on it.'
            : d.playerCommands ? 'An administrator has every command; a moderator and a player have those of their rank.'
            : 'Player commands are off on this world: an administrator has every command, a moderator the staff commands (moderation), a player none.';
        commands();
    }
    $('#ctl-find').addEventListener('input', commands);
    $('#ctl-rank').addEventListener('click', e => {
        const b = e.target.closest('button');
        if (!b) return;
        rank = b.dataset.rank;
        for (const x of document.querySelectorAll('#ctl-rank button')) x.classList.toggle('on', x === b);
        commands();
    });

    // security: the signed-in account's passkeys and its codes. The codes' key and the recovery codes are each shown once
    function security() {
        const t = me.twofactor, keys = me.passkeys || [];
        const need = !t.required ? '' : keys.length ? ' Staff here must have codes on too: turn them on to use the other pages.'
            : ` As ${me.role === 'owner' ? 'an owner' : 'an administrator'} beside other staff, add a passkey or turn codes on to use the other pages.`;
        $('#tf-state').textContent = (keys.length && t.on ? 'You sign in here with a passkey, or with your password and a code.' : keys.length ? 'You sign in here with a passkey: your password alone does not open these pages.'
            : t.on ? 'You sign in here with your password and a code.' : 'Your password alone opens these pages.') + (t.on ? ` ${t.recovery} recovery codes left.` : '') + need;
        $('#tf-start').hidden = t.on || !$('#tf-setup').hidden;
        $('#pk-add').hidden = !hasPasskeys; if (!hasPasskeys) say('#pk-msg', 'This browser cannot add a passkey.');
        $('#pk-add').username.value = me.name;
        $('#pk-list').innerHTML = keys.map(k => `<li><b>${esc(k.label)}</b> <span class="dim">added ${day(k.made)}${k.used ? `, last used ${ago(k.used)}` : ''}</span> <button type="button" class="copy" data-remove="${esc(k.id)}" aria-label="Remove ${esc(k.label)}">Remove</button></li>`).join('') || '<li class="dim">None yet.</li>';
    }
    // passkeys: the browser's bytes go as base64url
    const hasPasskeys = Boolean(window.PublicKeyCredential && navigator.credentials);
    const packed = buffer => btoa(String.fromCharCode(...new Uint8Array(buffer))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    const unpacked = text => Uint8Array.from(atob(text.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0));
    const asking = work => work.catch(e => ({ why: {
        InvalidStateError: 'This device already has a passkey here.',
        SecurityError: 'Passkeys work only at this site\'s own address: open it there.',
        NotAllowedError: 'No passkey was used: it was cancelled, it timed out, or there is none there.',
    }[e.name] || `This device could not do it (${e.name}).` }));
    // the id of the passkey this very device holds, so that a sign-in goes straight to its fingerprint or PIN
    const OWN_KEY = 'ra_passkey';
    const ownKey = () => { try { return localStorage.getItem(OWN_KEY); } catch { return null; } };
    const keep = id => { try { if (id) localStorage.setItem(OWN_KEY, id); else localStorage.removeItem(OWN_KEY); } catch { /* asked for the longer way next time */ } };
    /** A sign-in with a passkey: this device's, or with [elsewhere] one on a phone or a security key. */
    async function useKey(elsewhere = false) {
        const own = elsewhere ? null : ownKey();
        const a = await post('passkey_ask');
        if (!a.ok) return a;
        const got = await asking(navigator.credentials.get({ publicKey: { challenge: unpacked(a.challenge), rpId: a.host, userVerification: 'required',
            hints: elsewhere ? ['hybrid', 'security-key'] : ['client-device'], ...(own && { allowCredentials: [{ type: 'public-key', id: unpacked(own), transports: ['internal'] }] }) } }));
        if (got.why) return got;
        const r = got.response;
        const id = packed(got.rawId), d = await post('passkey_login', { id, client: packed(r.clientDataJSON), data: packed(r.authenticatorData), signature: packed(r.signature) });
        if (d.ok && got.authenticatorAttachment === 'platform') keep(id); else if (d.error === 'passkey' && id === own) keep(null);
        return d;
    }
    $('#pk-add').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, button = e.submitter || $('button:not([hidden])', f), elsewhere = button.value === 'elsewhere';
        const d = await busy(button, 'Waiting...', async () => {
            const a = await post('passkey_begin', { code: f.code.value.trim(), password: f.password.value });
            // the one they have says who this is; a browser makes a new one only right after a press
            if (a.ask === 'passkey') { const again = await useKey(); return again.ok ? { why: 'That was you. Press the button once more.' } : again; }
            if (!a.ok) return a;
            const made = await asking(navigator.credentials.create({ publicKey: { challenge: unpacked(a.challenge), rp: { id: a.host, name: a.site }, user: { id: unpacked(a.user), name: a.name, displayName: a.name },
                pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }], excludeCredentials: a.have.map(id => ({ type: 'public-key', id: unpacked(id) })),
                hints: elsewhere ? ['hybrid', 'security-key'] : ['client-device'],
                authenticatorSelection: { authenticatorAttachment: elsewhere ? 'cross-platform' : 'platform', residentKey: 'required', requireResidentKey: true, userVerification: 'required' } } }));
            if (made.why) return made;
            const r = made.response, key = r.getPublicKey();
            if (!key) return { why: 'That kind of passkey does not work here.' };
            const id = packed(made.rawId), added = await post('passkey_add', { id, client: packed(r.clientDataJSON), data: packed(r.getAuthenticatorData()), key: packed(key) });
            if (added.ok && !elsewhere) keep(id);
            return added;
        });
        for (const what of ['code', 'password']) if (d.ask === what) { $('#pk-' + what).hidden = false; f[what].focus(); return say('#pk-msg', what === 'code' ? 'Enter a code from your app first.' : 'You signed in a while ago: enter your password first.', 'bad'); }
        if (!d.ok) return say('#pk-msg', refusal(d), 'bad');
        f.reset(); $('#pk-code').hidden = $('#pk-password').hidden = true;
        if (await load()) security();
        say('#pk-msg', 'Passkey added. It signs you in from now on.', 'good');
    });
    $('#pk-list').addEventListener('click', async e => {
        const b = e.target.closest('[data-remove]');
        if (!b) return;
        const d = await busy(b, 'Removing...', () => post('passkey_remove', { target: b.dataset.remove }));
        if (await load()) security();
        say('#pk-msg', d.ok ? 'Passkey removed. Take it out of your device\'s passwords too.' : refusal(d), d.ok ? 'good' : 'bad');
    });
    $('#pk-in').hidden = !hasPasskeys;
    for (const [button, elsewhere] of [['#pk-enter', false], ['#pk-enter-other', true]]) $(button).addEventListener('click', async e => {
        const d = await busy(e.currentTarget, 'Waiting...', () => useKey(elsewhere));
        if (d.ok) location.reload(); else say('#staff-out-msg', refusal(d), 'bad');
    });
    // a computer with no fingerprint, face or PIN of its own set up has only the other way
    if (hasPasskeys) PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable().then(own => { $('#pk-here').hidden = !own; $('#pk-none').hidden = own; }, () => {});
    $('#tf-begin').addEventListener('click', async e => {
        const d = await busy(e.currentTarget, 'Starting...', () => post('totp_begin'));
        if (!d.ok) return say('#tf-msg', refusal(d), 'bad');
        $('#tf-secret').textContent = d.secret.replace(/(.{4})/g, '$1 ').trim(); $('#tf-uri').href = d.uri;
        $('#tf-apple').hidden = !/^(Mac|iP)/.test(navigator.platform); $('#tf-apple a').href = 'apple-' + d.uri; // its own app, whichever other keeps codes
        $('#tf-setup').hidden = false; $('#tf-start').hidden = true; say('#tf-msg', '');
    });
    $('#tf-confirm').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Checking...', () => post('totp_confirm', { code: f.code.value.trim() }));
        if (!d.ok) return say('#tf-msg', refusal(d), 'bad');
        $('#tf-setup').hidden = true; $('#tf-secret').textContent = ''; $('#tf-uri').removeAttribute('href'); $('#tf-apple a').removeAttribute('href'); f.reset();
        $('#tf-codes').textContent = d.recovery.join('\n'); $('#tf-recovery').hidden = false;
        say('#tf-msg', 'Codes are on.', 'good');
        if (await load()) security(); // the tabs a due second step held back
    });

    const OF_WORLD = new Set(['playerreports', 'attention', 'players', 'botwatch', 'gold', 'economy']); // the pages about one world, picked at the top
    const tools = name => () => window.staffTools && window.staffTools(name, { post, may, go: show });
    const LOAD = { attention: tools('attention'), players: tools('players'), botwatch: tools('botwatch'), gold: tools('gold'), economy: tools('economy'), playerreports: () => window.playerReports && window.playerReports(post, world), visitors, account: () => {}, moderation: reports, roles, worlds, settings, log: audit, controls, security };
    function show(name, fresh = true) {
        tab = name;
        for (const b of document.querySelectorAll('#staff-tabs button')) {
            const on = b.dataset.tab === (({ account: 'visitors', settings: 'worlds' }[name] || name));
            b.classList.toggle('on', on); if (on) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current');
        }
        $('#staff-world').hidden = me.twofactor.required || me.worlds.length < 2 || !OF_WORLD.has(name);
        for (const p of document.querySelectorAll('[data-pane]')) p.hidden = p.dataset.pane !== name;
        if (fresh) LOAD[name]();
    }
    $('#staff-tabs').addEventListener('click', e => { const b = e.target.closest('button'); if (b) show(b.dataset.tab); });
    $('#staff-world').addEventListener('click', e => {
        const b = e.target.closest('button');
        if (!b) return;
        world = Number(b.dataset.world);
        for (const x of document.querySelectorAll('#staff-world button')) x.classList.toggle('on', x === b);
        show(tab);
    });
    // who is signed in: false when it is nobody's, not staff's, or a sign-in that owes its code or its passkey (then asked for)
    async function load() {
        const d = await post('me');
        $('#staff-code').hidden = d.error !== 'code';
        $('#staff-out > p').hidden = ['code', 'passkey_due'].includes(d.error); // signed in already: only the second step is asked
        if (d.error === 'code') { $('#code').focus(); return false; }
        if (d.error === 'passkey_due') { say('#staff-out-msg', hasPasskeys ? 'Your password was right. Your passkey opens the staff pages.' : 'This account opens the staff pages with a passkey, which this browser cannot use.'); return false; }
        if (!d.ok) { say('#staff-out-msg', refusal(d), 'bad'); return false; }
        me = d;
        world ??= (d.worlds.find(w => w.home) || d.worlds[0] || {}).id ?? null;
        $('#staff-who').innerHTML = `<b>${esc(shown(d.name))}</b> ${esc(d.role)}`;
        $('#staff-world').innerHTML = d.worlds.map(w => `<button data-world="${w.id}"${w.id === world ? ' class="on"' : ''}>World ${esc(String(w.number))} - ${esc(w.name)}</button>`).join('');
        role.hidden = !may('role');
        // an owner or administrator who must add a second step gets only that until it is there
        for (const b of document.querySelectorAll('#staff-tabs button'))
            b.hidden = d.twofactor.required && b.dataset.tab !== 'security' || b.dataset.tab === 'playerreports' && !may('bugreports')
                || ['attention', 'players', 'botwatch', 'gold', 'economy'].includes(b.dataset.tab) && !may(b.dataset.tab);
        $('#staff-out').hidden = true; $('#staff-in').hidden = false;
        return true;
    }
    const start = async () => { if (await load()) show(me.twofactor.required ? 'security' : 'visitors'); };
    $('#staff-code').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Checking...', () => post('verify', { code: f.code.value.trim() }));
        if (!d.ok) return say('#code-msg', refusal(d), 'bad');
        start();
    });
    if (document.body.dataset.account) start();
}
if (page === 'admin') admin();

// ---- the bot makers' tool reference (/docs): the filter and the examples' language, kept ----
function docs() {
    const tools = [...document.querySelectorAll('.doc-tool')];
    $('#doc-filter').addEventListener('input', event => {
        const words = event.target.value.trim().toLowerCase().replaceAll('_', ' ').split(/\s+/);
        const has = text => words.every(w => text.toLowerCase().replaceAll('_', ' ').includes(w));
        const named = tools.some(tool => has(tool.id)); // the tools of that name, else those that speak of it
        for (const tool of tools) {
            tool.hidden = !has(named ? tool.id : tool.textContent);
            document.querySelector(`.doc-index a[href="#${tool.id}"]`).parentElement.hidden = tool.hidden;
        }
        for (const heading of document.querySelectorAll('.doc-group')) {
            let next = heading.nextElementSibling;
            while (next && next.hidden && !next.matches('.doc-group')) next = next.nextElementSibling;
            heading.hidden = !next || next.matches('.doc-group');
        }
        for (const heading of document.querySelectorAll('.doc-index h3')) heading.hidden = [...heading.nextElementSibling.children].every(li => li.hidden);
    });
    const show = lang => {
        for (const b of document.querySelectorAll('.doc-bar button')) {
            b.classList.toggle('on', b.dataset.lang === lang);
            b.setAttribute('aria-pressed', String(b.dataset.lang === lang));
        }
        for (const p of document.querySelectorAll('.doc-tool pre[data-lang]')) p.hidden = p.dataset.lang !== lang;
        try { localStorage.setItem('docs-lang', lang); } catch { /* private browsing: not kept */ }
    };
    for (const b of document.querySelectorAll('.doc-bar button')) b.addEventListener('click', () => show(b.dataset.lang));
    try { if (localStorage.getItem('docs-lang') === 'py') show('py'); } catch { /* the default stays */ }
}
if (page === 'docs') docs();
