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
    const b = e.target.closest && e.target.closest('.big');
    if (b) b.textContent = b.textContent === b.dataset.short ? b.title : b.dataset.short;
});
// a hiscores time in seconds as days, hours and minutes; null (a scripted bot's, never counted) is -
const spent = s => s == null || s < 60 ? '-' : s < 3600 ? Math.floor(s / 60) + 'm'
    : s < 86400 ? `${Math.floor(s / 3600)}h ${Math.floor(s / 60) % 60}m` : `${Math.floor(s / 86400)}d ${Math.floor(s / 3600) % 24}h`;
// an AI share in percent; null (a scripted bot's: it is no AI) is -
const share = ai => ai == null ? '-' : ai + '%';
const shown = name => String(name).replace(/_/g, ' ').replace(/\b[a-z]/g, c => c.toUpperCase());
const get = async url => { const r = await fetch(url); return [r.status, await r.json().catch(() => ({}))]; };
const page = document.body.dataset.page;

for (const a of document.querySelectorAll('[data-nav]')) a.classList.toggle('on', a.dataset.nav === page);
// a link the config has not named yet (the repository, the write-up) is not offered
for (const a of document.querySelectorAll('a[data-needs]')) if (!a.getAttribute('href')) a.hidden = true;

// ---- the world list (home, worlds): who plays each world, by kind ----
const KINDS = [['people', 'People', 'Someone at the game client'], ['ai', 'AI', 'Language models: residents, players\' own AIs and co-pilots'],
    ['rl', 'RL', 'Trained fighters: the Duel Arena and Group Finder'], ['bots', 'Bots', 'Scripted players']];
async function worlds() {
    const box = $('#worlds');
    const [, d] = await get('/api/worlds').catch(() => [0, {}]);
    const list = d.worlds || [];
    if (!list.length) { box.innerHTML = '<p class="dim">The worlds are not answering right now.</p>'; return; }
    const on = list.filter(w => w.online), sum = k => on.reduce((n, w) => n + ((w.kinds || {})[k] || 0), 0);
    const cells = w => KINDS.map(([k]) => `<td>${fmt((w.kinds || {})[k] || 0)}</td>`).join('');
    const parts = w => { const a = w.aiParts || {}; return `${fmt(a.residents || 0)} residents, ${fmt(a.own || 0)} players' own, ${fmt(a.copilots || 0)} co-pilots`; };
    box.innerHTML = '<table class="who"><thead><tr><th>World</th>' + KINDS.map(([, name, about]) => `<th><abbr title="${esc(about)}">${name}</abbr></th>`).join('') + '</tr></thead><tbody>'
        + list.map(w => `<tr class="${w.status === 'updating' ? 'updating' : w.online ? '' : 'off'}"><td><i class="dot"></i><b>World ${esc(String(w.number ?? w.id))} - ${esc(w.name)}</b><small>${esc(w.about)}</small></td>`
            + (w.online && w.status !== 'updating' ? cells(w) : `<td class="n" colspan="${KINDS.length}">${w.status === 'updating' ? 'Updating, back shortly' : 'Offline'}</td>`) + '</tr>').join('')
        + '</tbody>' + (on.length > 1 ? '<tfoot><tr><td>All worlds</td>' + KINDS.map(([k]) => `<td>${fmt(sum(k))}</td>`).join('') + '</tr></tfoot>' : '') + '</table>';
    for (const [i, w] of list.entries()) if (w.online && w.status !== 'updating') box.querySelectorAll('tbody tr')[i].children[2].title = parts(w);
    // the host's current incidents (its monitor's status file): one line each
    const news = $('#incidents'), incidents = d.incidents || [];
    if (news) {
        news.innerHTML = incidents.map(i => `<p><b>${esc(i.world || 'All worlds')}</b> ${esc(i.text)}${i.since ? ` <small>since ${esc(new Date(i.since * 1000).toUTCString().slice(5, 22))} UTC</small>` : ''}</p>`).join('');
        news.hidden = !incidents.length;
    }
    const online = $('#online');
    if (online && on.length) {
        const total = KINDS.reduce((n, [k]) => n + sum(k), 0);
        // stacked, people first, each kind's label beside its number
        online.innerHTML = `<p>${fmt(total)} in the world now</p><dl>` + KINDS.map(([k]) => `<dt>${{ people: sum(k) === 1 ? 'Person' : 'People', ai: 'AI', rl: 'RL agents', bots: 'Bots' }[k]}</dt><dd>${fmt(sum(k))}</dd>`).join('') + '</dl>';
        online.hidden = false;
    }
}
if ($('#worlds')) { worlds(); setInterval(worlds, 30000); }

// ---- copy buttons: data-copy holds the text, data-copy-from names the element that does ----
document.addEventListener('click', async e => {
    const b = e.target.closest('button.copy');
    if (!b) return;
    const text = b.dataset.copy ?? $('#' + b.dataset.copyFrom).textContent;
    const was = b.textContent;
    try { await navigator.clipboard.writeText(text); b.textContent = 'Copied'; } catch { b.textContent = 'Select and copy'; }
    setTimeout(() => { b.textContent = was; }, 1500);
});

// ---- download ----
const MY_OS = /iPhone|iPad/.test(navigator.userAgent) ? 'ios' : /Mac/.test(navigator.userAgent) ? 'mac' : /Win/.test(navigator.userAgent) ? 'windows' : '';
const mb = b => b ? Math.round(b / 1048576) + ' MB' : '';
// the download buttons, the visitor's own system first
const platformLinks = (list, cls = 'btn big') => list.map(p => `<a class="${cls}" href="${esc(p.url)}"${p.key === 'ios' ? ' rel="noopener"' : ' download'}>${esc(p.name)}<span>${mb(p.size)}</span></a>`).join('');
const mineFirst = d => (d.platforms || []).slice().sort((a, b) => (b.key === MY_OS) - (a.key === MY_OS));
async function downloads() {
    const [, d] = await get('/api/downloads').catch(() => [0, {}]);
    $('#build').textContent = d.build ? `Build ${d.build}` + (d.shipped ? `, ${new Date(d.shipped).toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' })}` : '') : 'No build to download yet.';
    // each offered system's button and first-run steps go in its card; the visitor's own system is marked and opened
    for (const p of d.platforms || []) {
        const card = $(`.dl-card[data-os="${p.key}"]`);
        if (!card) continue;
        $('.get', card).innerHTML = platformLinks([p]).replace(`>${esc(p.name)}<`, `>${p.key === 'ios' ? 'Open in TestFlight' : 'Download'}<`);
        // the zip's sha256 as the ship computed it, to check the download against
        if (p.sha256) $('.get', card).insertAdjacentHTML('afterend', `<p class="sum"><span class="dim">sha256</span> <code title="${esc(p.sha256)}">${esc(p.sha256.slice(0, 12))}...${esc(p.sha256.slice(-6))}</code> <button type="button" class="copy" data-copy="${esc(p.sha256)}">Copy</button></p>`);
        const how = $('.how', card); how.hidden = false; how.open = p.key === MY_OS;
        const later = $('.later', card); if (later) later.hidden = true;
    }
    const mine = MY_OS && $(`.dl-card[data-os="${MY_OS}"]`);
    if (mine) { mine.classList.add('mine'); $('h2', mine).insertAdjacentHTML('beforeend', '<span class="mine-tag">Yours</span>'); }
}
if (page === 'download') downloads();

// ---- bring your own AI: the one address, and the setup for each kind of client (each signs in in the browser) ----
function connect() {
    const url = $('#ai-url').textContent;
    $('#s-code').textContent = `claude mcp remove runescape; claude mcp add --scope user --transport http runescape ${url}`;
    $('#s-desktop').textContent = url;
    $('#s-json').textContent = JSON.stringify({ mcpServers: { runescape: { url } } }, null, 2);
    for (const b of document.querySelectorAll('.tabs button')) b.addEventListener('click', () => {
        for (const x of document.querySelectorAll('.tabs button')) x.classList.toggle('on', x === b);
        for (const s of document.querySelectorAll('.snippet')) s.hidden = s.dataset.tab !== b.dataset.tab;
    });
}
if (page === 'connect') connect();

// ---- the account forms: the world's rules, checked as they are typed and again by the world ----
// (core.net.registry.AccountRegister: invalidUsername, passwordProblem; rt4.AcademyLogin says the same words)
const PASSWORD_MAX = Number(document.body.dataset.passwordMax) || 50;
const RULE = {
    name: 'A name is 1 to 12 letters, numbers and spaces.', taken: 'That name is taken.',
    password_length: `Passwords must be 5 to ${PASSWORD_MAX} characters.`,
    password: 'Passwords may use letters, numbers, symbols and spaces, but not start or end with a space.',
    keyboard: 'The game cannot type accented letters or emoji: use letters, numbers and symbols from a plain keyboard.',
    password_name: "Your password can't be your username.", again: 'The passwords are not the same.',
    email: 'That does not look like an email address.',
    login: 'That username and password do not match.', link: 'This link has expired or was already used.',
    limit: 'Too many tries from this connection. Try again later.', unavailable: 'The world is not answering. Try again in a minute.',
    closed: 'This is not available right now.', failed: 'That did not work. Try again in a minute.',
    challenge: 'The check that you are a person did not pass. Try again.',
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
        else if (again.value && same) note(again, 'The passwords match.', 'ok');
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
function account() {
    const login = $('#account-login'), email = $('#account-email'), pass = $('#account-password');
    let name = '', password = '';
    function show(d) {
        $('#who').textContent = shown(d.name);
        $('#who-line').hidden = false;
        email.email.value = d.email;
        $('#email-sum').textContent = !d.email ? 'None' : d.email + (d.verified ? ' · confirmed' : document.body.dataset.mail ? ' · not confirmed' : '');
        $('#email-delete').hidden = !d.email;
        $('#email-state').textContent = !d.email ? 'No email: a forgotten password cannot be recovered.' : d.verified ? 'Confirmed.' : document.body.dataset.mail ? 'Not confirmed yet: open the link we mailed you.' : '';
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
        note(login.name, login.name.value.trim() ? '' : 'Enter your username.', login.name.value.trim() ? '' : 'bad');
        note(login.password, login.password.value ? '' : 'Enter your password.', login.password.value ? '' : 'bad');
        if (firstBad(login)) return firstBad(login).focus();
        const d = await busy($('button[type=submit]', login), 'Logging in...', () => act('login', { name: login.name.value.trim(), password: login.password.value }));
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
    const checkEmail = () => { const v = email.email.value.trim(); if (v && !LOOKS_LIKE_EMAIL.test(v)) note(email.email, RULE.email, 'bad'); else note(email.email); return !bad(email.email); };
    email.email.addEventListener('blur', checkEmail);
    email.email.addEventListener('input', () => { if (bad(email.email)) checkEmail(); });
    // the email takes the password, not the sign-in alone: it is where a reset link goes
    async function setEmail(button, value) {
        say('#email-msg', '');
        if (!email.password.value) { note(email.password, 'Enter your password.', 'bad'); return email.password.focus(); }
        note(email.password);
        const d = await busy(button, 'Saving...', () => act('email', { name, password: email.password.value, email: value }));
        if (d.error === 'email') return note(email.email, RULE.email, 'bad');
        if (d.error === 'login') { note(email.password, RULE.login, 'bad'); return email.password.select(); }
        if (!d.ok) return fail('#email-msg', d);
        email.password.value = '';
        show(d);
        say('#email-msg', value ? 'Saved.' : 'Your email is deleted.', 'good');
    }
    email.addEventListener('submit', e => { e.preventDefault(); if (checkEmail()) setEmail($('button[type=submit]', email), email.email.value.trim()); else email.email.focus(); });
    $('#email-delete').addEventListener('click', e => setEmail(e.currentTarget, ''));
    const pw = newPassword(pass.new, pass.again, () => name);
    pass.addEventListener('submit', async e => {
        e.preventDefault();
        say('#password-msg', '');
        if (!pw.check()) return firstBad(pass).focus();
        const d = await busy($('button[type=submit]', pass), 'Changing...', () => act('password', { name, password: pass.current.value, new_password: pass.new.value }));
        if ((d.error || '').startsWith('password')) { pw.say(d.error); return pass.new.focus(); }
        if (!d.ok) return fail('#password-msg', d);
        pass.reset(); note(pass.new); note(pass.again);
        say('#password-msg', 'Your password is changed. Every remembered device, connected AI and website sign-in was signed out.', 'good');
        setTimeout(() => location.reload(), 2500);
    });
    // the account's characters on every world: listed, made, joined by their password, deleted one at a time
    const DRIVER = { you: 'You', ai: 'Your AI', nobody: 'Nobody' };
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
    give.addEventListener('submit', async e => {
        e.preventDefault();
        const d = await busy($('button[type=submit]', give), 'Handing over...', () => act('agent_give', { name, password, character: give.character.value, agent: give.agent.value }));
        if (!d.ok) return say('#agents-msg', why(d), 'bad');
        agents(d); say('#agents-msg', 'Handed over.', 'good');
    });
    const loggedIn = new MutationObserver(() => { if (!$('#account-in').hidden && name) { loggedIn.disconnect(); load(); loadAgents(); } });
    loggedIn.observe($('#account-in'), { attributes: true });
    $('#delchar-cancel').addEventListener('click', () => { shut(); asked.focus(); });
    delchar.addEventListener('submit', async e => {
        e.preventDefault();
        if (!deleting) return;
        if (plain(delchar.confirm.value) !== plain(deleting.name)) return say('#delchar-msg', `Type ${shown(deleting.name)} to confirm.`, 'bad');
        const d = await busy($('button[type=submit]', delchar), 'Deleting...', () => act('delete_character', { name, password: delchar.password.value, character: deleting.character, confirm: delchar.confirm.value }));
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
        const d = await busy($('button[type=submit]', attach), 'Adding...', () => act('attach', { name, password: attach.mine.value, character: attach.character.value.trim(), character_password: attach.character_password.value }));
        if (!d.ok) return say('#attach-msg', d.error === 'login' ? 'That name and password do not match.' : why(d), 'bad');
        attach.reset(); chars(d);
        say('#attach-msg', 'Added.', 'good');
    });
    del.addEventListener('submit', async e => {
        e.preventDefault();
        if (plain(del.confirm.value) !== plain(name)) return say('#delete-msg', `Type ${shown(name)} to confirm.`, 'bad');
        const d = await busy($('button[type=submit]', del), 'Deleting...', () => act('delete', { name, password: del.password.value, confirm: del.confirm.value }));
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
        if (!form.account.value.trim()) { note(form.account, 'Enter your username or the account\'s email.', 'bad'); return form.account.focus(); }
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
    form.hidden = false;
    const pw = newPassword(form.password, form.again, () => d.name);
    form.addEventListener('submit', async e => {
        e.preventDefault();
        say('#reset-msg', '');
        if (!pw.check()) return firstBad(form).focus();
        const r = await busy($('button[type=submit]', form), 'Saving...', () => act('reset', { token, password: form.password.value }));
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
    if (d.ok) return say('#confirm-msg', `The email of ${shown(d.name)} is confirmed.`, 'good');
    say('#confirm-msg', d.error === 'link' ? 'This link has expired or was already used. Save your email again on the Account page for a new one.' : RULE[d.error] || RULE.failed, 'bad');
}
if (page === 'confirm') confirmEmail();

// an item as the game shows it: its picture, how many when more than one (the inventory's own count: yellow, white in
// thousands from 100K, green in millions from 10M), its name and worth on hover
const count = n => n >= 1e7 ? `<i class="m">${Math.floor(n / 1e6)}M</i>` : n >= 1e5 ? `<i class="k">${Math.floor(n / 1e3)}K</i>` : `<i>${n}</i>`;
const item = s => `<span class="item" title="${esc(s.name)}${s.count > 1 ? ' x ' + fmt(s.count) : ''}${s.value ? ': ' + fmt(s.value) + ' gp' : ''}">`
    + `<img src="/sprite/item/${Number(s.id)}.png" alt="${esc(s.name)}" loading="lazy">${s.count > 1 ? count(Number(s.count)) : ''}</span>`;
// a board the world could not answer just now is its last answer, said so
const stale = d => d.stale ? `The world is not answering right now: this is how it stood${d.at ? ' at ' + new Date(d.at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : ''}.` : '';

// ---- hiscores: the page's state is its query, so a ranking can be linked. Three boards: the skills, the richest
//      (both a world's table, paged and searched alike) and the Questing world's speedruns ----
const ICON = { Overall: 898, Attack: 197, Strength: 198, Defence: 199, Ranged: 200, Prayer: 201, Magic: 202, Hitpoints: 203, Agility: 204, Herblore: 205, Thieving: 206, Crafting: 207, Fletching: 208, Mining: 209, Smithing: 210, Fishing: 211, Cooking: 212, Firemaking: 213, Woodcutting: 214, Runecraft: 215, Slayer: 216, Farming: 217, Hunter: 220, Construction: 221, Summoning: 222, Dungeoneering: 3028 };
const ORDER = ['Overall', 'Attack', 'Defence', 'Strength', 'Hitpoints', 'Ranged', 'Prayer', 'Magic', 'Cooking', 'Woodcutting', 'Fletching', 'Fishing', 'Firemaking', 'Crafting', 'Smithing', 'Mining', 'Herblore', 'Agility', 'Thieving', 'Slayer', 'Farming', 'Runecraft', 'Hunter', 'Construction', 'Summoning', 'Dungeoneering'];
const BOARDS = ['skills', 'wealth', 'speedruns'];
const RUNNER = { rl: 'RL', resident: 'resident', copilot: 'co-pilot' };
function hiscores() {
    const q = new URLSearchParams(location.search);
    const st = { board: BOARDS.includes(q.get('board')) ? q.get('board') : 'skills', world: q.get('world') || '', skill: ORDER.find(s => s.toLowerCase() === (q.get('skill') || '').toLowerCase()) || 'Overall', who: q.get('who') || 'all', page: Number(q.get('page')) || 1, name: q.get('name') || '', quest: q.get('quest') || '' };
    const table = $('#hs-table'), tbody = $('tbody', table), msg = $('#hs-msg'), pager = $('#hs-pager'), nav = $('#hs-skills');
    const href = over => {
        const s = { ...st, ...over }, p = new URLSearchParams();
        const keys = s.board === 'speedruns' ? ['board', 'quest'] : s.board === 'wealth' ? ['board', 'world', 'who', 'page', 'name'] : ['world', 'skill', 'who', 'page', 'name'];
        for (const k of keys) if (s[k] && !(k === 'page' && s[k] === 1)) p.set(k, s[k]);
        return '/hiscores?' + p;
    };
    const go = over => { Object.assign(st, over); history.replaceState(null, '', href({})); load(); };
    const head = cols => { $('thead', table).innerHTML = '<tr>' + cols.map(c => `<th>${c}</th>`).join('') + '</tr>'; };
    // a run's time as the game's boards write it (m:ss.t at the world's tick), and the day it finished
    const time = (ticks, tickMs) => { const t = Math.floor(ticks * tickMs / 100); return `${Math.floor(t / 600)}:${String(Math.floor(t / 10) % 60).padStart(2, '0')}.${t % 10}`; };
    const day = ms => new Date(ms).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
    const runner = r => profile(r.account) + [RUNNER[r.source], r.multi ? 'multi' : ''].filter(Boolean).map(t => ` <small>${t}</small>`).join('');
    // a name opens its page on the world it is ranked on
    const profile = (name, world) => `<a href="/player?${new URLSearchParams({ ...(world ? { world } : {}), name })}">${esc(shown(name))}</a>`;
    const fail = d => { tbody.innerHTML = ''; pager.hidden = true; msg.className = 'msg bad'; msg.textContent = d.error || 'The hiscores are unavailable right now.'; };
    nav.addEventListener('click', e => { const a = e.target.closest('a'); if (a) { e.preventDefault(); go(st.board === 'speedruns' ? { quest: a.dataset.quest } : { skill: a.dataset.skill, page: 1, name: '' }); } });
    tbody.addEventListener('click', e => { const a = e.target.closest('a[data-quest]'); if (a) { e.preventDefault(); go({ quest: a.dataset.quest }); } });
    $('#hs-board').addEventListener('click', e => { if (e.target.dataset.board) go({ board: e.target.dataset.board, page: 1, name: '' }); });
    $('#hs-who').addEventListener('click', e => { if (e.target.dataset.who) go({ who: e.target.dataset.who, page: 1, name: '' }); });
    $('#hs-worlds').addEventListener('click', e => { if (e.target.dataset.world) go({ world: e.target.dataset.world, page: 1, name: '' }); });
    $('#hs-search').addEventListener('submit', e => { e.preventDefault(); go({ name: e.target.name.value.trim(), page: 1 }); });
    pager.addEventListener('click', e => { if (e.target.dataset.step) go({ page: st.page + Number(e.target.dataset.step), name: '' }); });
    // the worlds that keep rankings are the world tabs; the speedruns are offered when a listed world runs them
    get('/api/worlds').then(([, d]) => {
        const list = d.worlds || [], ranked = list.filter(w => (w.boards || []).includes('skills'));
        if (ranked.length > 1) $('#hs-worlds').innerHTML = ranked.map(w => `<button data-world="${w.id}">${esc(w.name)}</button>`).join('');
        $('#hs-board [data-board=speedruns]').hidden = !list.some(w => (w.boards || []).includes('speedruns'));
        mark();
    }).catch(() => {});
    const mark = () => {
        for (const a of nav.querySelectorAll('a')) a.classList.toggle('on', st.board === 'speedruns' ? a.dataset.quest === st.quest : a.dataset.skill === st.skill);
        for (const b of document.querySelectorAll('#hs-board button')) b.classList.toggle('on', b.dataset.board === st.board);
        for (const b of document.querySelectorAll('#hs-who button')) b.classList.toggle('on', b.dataset.who === st.who);
        for (const b of document.querySelectorAll('#hs-worlds button')) b.classList.toggle('on', b.dataset.world === String(st.world));
    };
    let listed = '';  // what the side list holds: the skills, or the quests
    function frame() {
        const runs = st.board === 'speedruns';
        for (const id of ['#hs-worlds', '#hs-who', '#hs-search']) $(id).hidden = runs;
        nav.hidden = st.board === 'wealth' || (runs && listed !== 'quests');
        $('.hs-body').classList.toggle('one', nav.hidden);
        nav.classList.toggle('quests', runs);
        if (st.board === 'skills' && listed !== 'skills') {
            listed = 'skills';
            nav.innerHTML = ORDER.map(s => `<a href="${href({ skill: s, page: 1, name: '' })}" data-skill="${s}" title="${s}"><img src="/sprite/ui/${ICON[s]}.png" alt=""><span>${s}</span></a>`).join('');
        }
    }
    async function speedruns() {
        // every quest's record names the quests that have a board; one quest's board is its fastest runs
        const [status, all] = await get('/api/speedruns').catch(() => [0, {}]);
        if (st.board !== 'speedruns') return;  // the visitor went to another board meanwhile
        if (status !== 200) return fail(all);
        listed = 'quests';
        nav.innerHTML = [''].concat(all.rows.map(r => r.quest)).map(n => `<a href="${href({ quest: n })}" data-quest="${esc(n)}"><span>${n ? esc(n) : 'All records'}</span></a>`).join('');
        frame(); mark();
        pager.hidden = true;
        let d = all;
        if (st.quest) {
            const [s, one] = await get('/api/speedruns?quest=' + encodeURIComponent(st.quest)).catch(() => [0, {}]);
            if (st.board !== 'speedruns') return;
            if (s !== 200) return fail(one);
            d = one;
        }
        $('#hs-title').textContent = st.quest ? d.quest || st.quest : 'Quest speedrun records';
        head(st.quest ? ['Rank', 'Player', 'Time', 'Date'] : ['Quest', 'Record', 'Player', 'Date']);
        table.className = st.quest ? '' : 'records';
        tbody.innerHTML = d.rows.map(r => st.quest
            ? `<tr><td>${r.rank || '-'}</td><td>${runner(r)}</td><td>${time(r.ticks, d.tickMs)}</td><td>${day(r.finished)}</td></tr>`
            : `<tr><td><a href="${href({ quest: r.quest })}" data-quest="${esc(r.quest)}">${esc(r.quest)}</a></td><td>${time(r.ticks, d.tickMs)}</td><td>${runner(r)}</td><td>${day(r.finished)}</td></tr>`).join('');
        msg.className = 'msg';
        msg.textContent = d.rows.length ? stale(d) : 'Nobody has finished a run yet.';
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
        head(wealth ? ['Rank', 'Name', 'Wealth', 'Most valuable', '<abbr title="The share of this character\'s XP gained with an AI at the controls">% AI</abbr>'] : ['Rank', 'Name', 'Level', 'XP', `<abbr title="${st.skill === 'Overall' ? 'Time played' : st.skill === 'Dungeoneering' ? 'Time spent training to 120: XP past it counts, its time does not' : 'Time spent training to 99: XP past it counts, its time does not'}">Time</abbr>`, '<abbr title="The share of this XP gained with an AI at the controls">% AI</abbr>']);
        if (status !== 200) return fail(d);
        st.world = d.world; st.page = d.page; mark();
        const hl = st.name.trim().toLowerCase().replace(/ /g, '_');
        tbody.innerHTML = d.rows.map(r => `<tr class="${r.name === hl ? 'hl' : ''}"><td>${fmt(r.rank)}</td><td>${profile(r.name, d.world)}</td>`
            + (wealth ? `<td>${big(r.wealth, ' gp')}</td><td><div class="items">${(r.top || []).map(item).join('')}</div></td><td>${share(r.ai)}</td>` : `<td>${fmt(r.level)}</td><td>${big(r.xp)}</td><td class="t">${spent(r.time)}</td><td>${share(r.ai)}</td>`) + '</tr>').join('');
        msg.className = 'msg' + (st.name && !d.found ? ' bad' : '');
        msg.textContent = st.name && !d.found ? `${shown(st.name)} is not ranked ${wealth ? 'among the richest' : 'in ' + st.skill}.` : d.rows.length ? stale(d) : 'Nobody is ranked here yet.';
        pager.hidden = d.pages <= 1;
        $('span', pager).textContent = `Page ${fmt(d.page)} of ${fmt(d.pages)}`;
        pager.querySelector('[data-step="-1"]').disabled = d.page <= 1;
        pager.querySelector('[data-step="1"]').disabled = d.page >= d.pages;
    }
    $('#hs-search').name.value = st.name;
    load();
}
if (page === 'hiscores') hiscores();


// ---- the Academy League (/league): the board (the Bench's league.json and the Ladder's live ratings), then the Ladder's
// own tables a ladder, its recent matches; a row a model and effort, the reference bots pinned where they rank, unranked ----
const TASKS = { 'duel-kits': 'Duel kits', 'duel-byok': 'Your own kit', 'fight-pit': 'Fight Pit', 'bounty-hunter': 'Bounty Hunter', wilderness: 'Wilderness',
    jad: 'Fight Caves', graardor: 'Graardor', zilyana: 'Zilyana', zuk: 'Inferno', 'fist-of-guthix': 'Fist of Guthix', corp: 'Corp', 'kalphite-king': 'Kalphite King',
    'rise-of-the-six': 'Rise of the Six', 'castle-wars': 'Castle Wars', 'stealing-creation': 'Stealing Creation', 'clan-wars': 'Clan Wars' };
// the board's column heads: the names players shorten them to, the full name on hover
const TASK_HEAD = { 'duel-kits': 'Kits', 'duel-byok': 'YoK', 'fight-pit': 'Pit', 'bounty-hunter': 'BH', wilderness: 'Wildy', jad: 'Caves',
    graardor: 'Graardor', zilyana: 'Zily', zuk: 'Inferno', 'fist-of-guthix': 'FoG', corp: 'Corp', 'kalphite-king': 'KK', 'rise-of-the-six': 'Six',
    'castle-wars': 'CW', 'stealing-creation': 'SC', 'clan-wars': 'ClanW' };
// a model's lab from its id ("anthropic/claude-opus-5-5"), as the lab writes its own name
const LABS = { openai: 'OpenAI', deepseek: 'DeepSeek', xai: 'xAI', 'x-ai': 'xAI', moonshotai: 'Moonshot', 'z-ai': 'Zhipu', zhipuai: 'Zhipu', mistralai: 'Mistral', 'meta-llama': 'Meta' };
const LAB = m => { const v = String(m || '').split('/')[0].toLowerCase(); return !String(m || '').includes('/') ? '' : LABS[v] || v[0].toUpperCase() + v.slice(1); };
// a Bench row's name: the model without its lab, its effort level beside it; a Bench bot on the Ladder ("<model>@<effort>") the same
const modelName = r => r.kind === 'bench' && r.model ? esc(r.model.split('/').pop()) + (r.effort ? ` <small>${esc(r.effort)}</small>` : '')
    : r.kind === 'ladder' && /^[^@\s]+@\w+$/.test(r.name) ? esc(r.name.split('@')[0]) + ` <small>${esc(r.name.split('@')[1])}</small>` : esc(r.name);
async function league() {
    const msg = $('#lg-msg'), table = $('#lg-board'), all = $('#lg-all'), q = $('#lg-q'), labs = $('#lg-labs');
    $('#ld-msg').textContent = 'Asking the Ladder...';
    const ladderAsked = get('/api/ladder').catch(() => [0, {}]);  // asked of the world through this site: the board does not wait for it
    const runsAsked = get('/api/league/replays?view=bench').catch(() => [0, {}]);  // each Bench bot's run on the map, a task's practice seed
    const [bs, bench] = await get('/api/league').catch(() => [0, {}]);
    const b = bs === 200 ? bench : { season: 1, tasks: [], rows: [] };
    const models = new Set(b.rows.filter(r => r.kind === 'bench').map(r => r.model || r.name));
    $('#lg-s-models').textContent = fmt(models.size);
    $('#lg-s-season').textContent = b.season || '-';
    // the task columns in the cards' groups (Solo PvP, Solo PvE, Team PvP, Team PvE), any task the cards lack after them
    const grouped = [...document.querySelectorAll('#tasks [data-task]')].map(x => x.dataset.task);
    const tasks = [...grouped.filter(t => b.tasks.includes(t)), ...b.tasks.filter(t => !grouped.includes(t))];
    // the board's references: the baseline every rating is measured against and our strongest RL; the other panel bots and
    // Harbor's self-checks are the grading's own (in the JSON, not on the board)
    const rl = b.rows.filter(r => r.kind === 'reference').sort((x, y) => y.headline - x.headline)[0];
    const benchRows = b.rows.filter(r => r.kind === 'bench' || (r.kind === 'panel' && r.name === 'baseline')).map(r => r.kind === 'panel' ? { ...r, name: 'Baseline' } : r)
        .concat(rl ? [{ ...rl, name: 'League RL' }] : []);
    let ls = null, ladderRows = [];  // the Ladder's answer (null while it is asked) and its versions' rows
    const ranked = r => r.kind === 'bench' || r.kind === 'ladder';
    const st = { key: 'headline', down: true, all: false, lab: '', fold: 'best', who: 'bench' };
    const value = (r, key) => key === 'name' ? r.name.toLowerCase() : key === 'cost' ? (r.cost_usd ?? Infinity) : key === 'headline' ? r.headline : (r.tasks[key] || {}).rating ?? -1;
    const best = {};  // each model's best row: its other effort levels behind the toggle
    for (const r of b.rows) { const m = r.model || r.name; if (r.kind === 'bench' && (!best[m] || r.headline > best[m].headline)) best[m] = r; }
    const drawLabs = () => {
        const labNames = [...new Set(b.rows.concat(ladderRows).map(r => LAB(r.model)).filter(Boolean))].sort();
        labs.innerHTML = ['', ...labNames].map(l => `<button type="button" data-v="${esc(l)}"${l === st.lab ? ' class="on"' : ''}>${l ? esc(l) : 'All labs'}</button>`).join('');
    };
    const shade = (v, top) => v > 0 && top > 0 ? ' g' + Math.max(1, Math.round(5 * Math.min(1, v / top) ** 3)) : '';  // the page's CSP allows no inline style: five classes
    let runs = {};  // "<row>|<task>" -> its Bench run's replay on the map
    const watch = (r, t, text) => { const u = r.kind === 'bench' && runs[`${r.name}|${t}`]; return u ? `<a href="${esc(u)}" title="Watch its run on a practice seed">${text}</a>` : text; };
    // a task's measurement under its rating, short (the whole of it on hover): a kill rate and the ticks a kill took, kills
    // an hour, the win rate and a team game's margin
    const pct = v => v ? Math.round(100 * v[0]) + '%' : '-';
    const short = m => m.kill_rate ? pct(m.kill_rate) + (m.kill_ticks ? ` · ${fmt(Math.round(m.kill_ticks[0]))}t` : '')
        : m.kills_per_hour ? `${m.kills_per_hour[0].toFixed(1)}/h` : pct(m.win_rate) + (m.margin ? ` · ${m.margin[0] >= 0 ? '+' : ''}${m.margin[0].toFixed(1)}` : '');
    const measured = x => x.measure ? `<small class="lg-m" title="${esc(x.measure.said || '')}">${short(x.measure)}</small>` : '';
    const cell = (x, top, r, t) => x == null ? '<td class="dim">-</td>' : x.status ? `<td class="dim" title="${esc(x.status)}">0</td>` : `<td class="t${shade(x.rating, top)}">${watch(r, t, Math.round(x.rating))}${measured(x)}</td>`;
    const named = r => r.kind === 'bench' && Object.keys(runs).some(k => k.startsWith(r.name + '|')) ? `<a href="/map?${new URLSearchParams({ bot: r.name })}" title="Its replays on the map">${modelName(r)}</a>` : modelName(r);
    const money = v => v == null ? '-' : '$' + (v < 1 ? v.toFixed(3) : v.toFixed(2));
    const tag = r => r.kind === 'reference' ? ' <small>ours</small>'
        : r.kind === 'anchor' ? ' <small>anchor</small>' : r.kind === 'ladder' ? ' <small>ladder</small>' : '';
    // the headline and cost beside the name, so they stay in view while the task columns scroll; a view shows only the task
    // columns its rows are rated on (the Ladder rates Duel kits and Your own kit alone)
    const head = t => [t, `<abbr title="${esc(TASKS[t] || t)}">${esc(TASK_HEAD[t] || TASKS[t] || t)}</abbr>`];
    const fixed = [['rank', '#'], ['name', 'Model'], ['headline', '<abbr title="The mean of its task ratings, ± the mean of their 95% intervals">Rating</abbr>'],
        ['cost', '<abbr title="Dollars a session: its tokens at list prices">$ a task</abbr>']];
    function draw() {
        const text = q.value.trim().toLowerCase();
        const rows = (st.who === 'ladder' ? [] : benchRows).concat(st.who === 'bench' ? [] : ladderRows)
            .filter(r => r.kind !== 'bench' || st.fold === 'all' || best[r.model || r.name] === r)
            .filter(r => !ranked(r) || ((!st.lab || LAB(r.model) === st.lab) && (!text || (r.name + ' ' + (r.model || '')).toLowerCase().includes(text))));
        const sign = st.down ? -1 : 1, key = st.key === 'rank' ? 'headline' : st.key, down = st.key === 'rank' ? !st.down : st.down;
        rows.sort((x, y) => { const a = value(x, key), c = value(y, key); return a < c ? (down ? 1 : -1) : a > c ? (down ? -1 : 1) : y.headline - x.headline; });
        let n = 0; const rank = new Map(rows.filter(ranked).sort((x, y) => y.headline - x.headline).map(r => [r, ++n]));
        const top = Object.fromEntries(['headline', ...tasks].map(k => [k, Math.max(0, ...rows.filter(ranked).map(r => k === 'headline' ? r.headline : (r.tasks[k] || {}).rating || 0))]));
        const shown = tasks.filter(t => rows.some(r => r.tasks[t]));
        const cols = [...fixed, ...shown.map(head)];
        if (!shown.includes(st.key) && !fixed.some(([k]) => k === st.key)) st.key = 'headline';
        const cut = st.all ? rows : rows.slice(0, 26);
        all.hidden = rows.length <= 26; all.textContent = st.all ? 'Show the top 26' : 'Show all rows';
        $('#lg-count').textContent = cut.length < rows.length ? `Showing ${cut.length} of ${rows.length}.` : '';
        table.tHead.innerHTML = '<tr>' + cols.map(([k, h]) => `<th data-key="${k}" aria-sort="${st.key === k ? (st.down ? 'descending' : 'ascending') : 'none'}"><button type="button">${h}${st.key === k ? (st.down ? ' ▾' : ' ▴') : ''}</button></th>`).join('') + '</tr>';
        table.tBodies[0].innerHTML = cut.map(r => `<tr class="${ranked(r) ? '' : 'ref'}"><td class="rk">${rank.get(r) || 'ref'}</td><td>${named(r)}${tag(r)}</td>`
            + `<td class="t hl">${Math.round(r.headline)}${r.headline_hi > r.headline_lo ? ` <small>±${Math.round((r.headline_hi - r.headline_lo) / 2)}</small>` : ''}</td><td>${money(r.cost_usd)}</td>`
            + shown.map(t => cell(r.tasks[t], ranked(r) ? top[t] : 0, r, t)).join('') + '</tr>').join('');
        msg.className = 'msg';
        msg.textContent = bs !== 200 ? 'The Bench\'s board is unavailable right now.'
            : st.who !== 'ladder' && !models.size ? 'No model has had a Bench session yet: the board fills as the season runs.'
            : st.who === 'ladder' && !ladderRows.length ? (ls === null ? 'Asking the Ladder...' : ls === 200 ? 'No rated matches on the Ladder yet.' : 'The Ladder is unavailable right now.') : '';
    }
    table.tHead.addEventListener('click', e => { const th = e.target.closest('th'); if (!th) return; const k = th.dataset.key; st.down = st.key === k ? !st.down : k !== 'name' && k !== 'cost'; st.key = k; draw(); });
    const seg = (el, f) => el.addEventListener('click', e => { const btn = e.target.closest('button'); if (!btn) return; for (const x of el.children) x.classList.toggle('on', x === btn); f(btn.dataset.v); });
    seg(labs, v => { st.lab = v; draw(); });
    seg($('#lg-fold'), v => { st.fold = v; draw(); });
    seg($('#lg-who'), v => { st.who = v; draw(); });
    q.addEventListener('input', draw);
    all.addEventListener('click', () => { st.all = !st.all; draw(); });
    // what the board was played on: the season, the Bench's version and the kernel's fingerprint
    $('#lg-versions').textContent = [`Season ${b.season || 1}`, b.bench && `Bench ${b.bench}`, b.kernel && `kernel ${b.kernel.slice(0, 12)}`].filter(Boolean).join(' · ');
    drawLabs();
    draw();
    const [rs, rd] = await runsAsked;
    if (rs === 200) for (const x of rd.items || []) runs[`${x.a}|${x.arena}`] = `/map?${new URLSearchParams({ replay: x.id, world: rd.world })}`;
    draw();
    // the Ladder: its entrants' live ratings on Duel kits and Your own kit join the board (the site's rows of them, one an
    // entrant), the strip's live numbers
    const [status, lad] = await ladderAsked;
    ls = status;
    const arenas = ls === 200 ? lad.arenas || [] : [];
    ladderRows = ls === 200 ? lad.board || [] : [];
    const versions = new Set(arenas.flatMap(a => a.entrants.filter(r => !r.anchor).map(r => r.entrant.replace(/@\d+$/, ''))));
    const midnight = new Date().setHours(0, 0, 0, 0);
    $('#lg-s-bots').textContent = ls === 200 ? `${fmt(versions.size)} bot${versions.size === 1 ? '' : 's'}` : '-';
    $('#lg-s-today').textContent = ls === 200 ? fmt((lad.matches || []).filter(m => (m.end || 0) >= midnight).length) : '-';
    drawLabs();
    draw();
    ladderSection(ls, lad, arenas);
}

// the Ladder's section: one ladder's table at a time (duel-kits, or a budget and a build of your own kit), then the latest matches
function ladderSection(status, d, arenas) {
    const msg = $('#ld-msg'), table = $('#ld-table'), budget = $('#ld-budget'), build = $('#ld-build');
    if (status !== 200) { msg.className = 'msg bad'; msg.textContent = d.error || 'The Ladder is unavailable right now.'; return; }
    const byok = arenas.filter(a => a.arena.startsWith('duel-byok/')).map(a => ({ a, budget: a.arena.split('/')[1], build: a.arena.split('/')[2] }));
    const budgets = [...new Set(byok.map(x => x.budget))], builds = [...new Set(byok.map(x => x.build))];
    const label = v => v === 'unlimited' ? 'Unlimited' : /^\d+[mk]$/.test(v) ? v.toUpperCase() : v[0].toUpperCase() + v.slice(1);
    budget.innerHTML = budgets.map((v, i) => `<button type="button" data-v="${esc(v)}"${i ? '' : ' class="on"'}>${esc(label(v))}</button>`).join('');
    build.innerHTML = builds.map((v, i) => `<button type="button" data-v="${esc(v)}"${i ? '' : ' class="on"'}>${esc(label(v))}</button>`).join('');
    const st = { arena: 'kits', budget: budgets[0], build: builds[0] };
    const live = r => r.rating == null ? '<span class="dim">unrated</span>' : `${Math.round(r.rating)} <small>±${Math.round(1.96 * r.rd)}</small>`;
    const fit = r => r.elo == null ? '-' : `${Math.round(r.elo)} <small>[${Math.round(r.lo)}, ${Math.round(r.hi)}]</small>`;
    const money = s => s && s.dollars != null ? '$' + (s.dollars < 1 ? s.dollars.toFixed(3).replace(/0+$/, '').replace(/\.$/, '') : s.dollars.toFixed(2)) : '-';
    const said = v => v ? esc(v) : '-';
    function draw() {
        budget.hidden = build.hidden = st.arena !== 'byok';
        const key = st.arena === 'kits' ? 'duel-kits' : `duel-byok/${st.budget}/${st.build}`;
        const a = arenas.find(x => x.arena === key) || { entrants: [], about: '' };
        const replays = a.entrants.some(r => r.replay);  // the column only where there is a replay to watch
        $('#ld-about').textContent = st.arena === 'byok' ? a.about || '' : '';  // duel-kits' about is the intro's
        table.tHead.innerHTML = '<tr><th>#</th><th>Bot</th><th>Driver</th><th><abbr title="As the entrant declares it">Model</abbr></th><th><abbr title="As the entrant declares it">Harness</abbr></th>'
            + '<th><abbr title="Live rating (Glicko), the scripted bots at 1000, ± its 95% range">Rating</abbr></th><th><abbr title="The season\'s Bradley-Terry fit of every result, with its 95% interval">Season fit</abbr></th>'
            + '<th><abbr title="Dollars a game, as declared">$ a game</abbr></th><th>Matches</th>' + (replays ? '<th>Replay</th>' : '') + '</tr>';
        table.tBodies[0].innerHTML = a.entrants.length ? a.entrants.map(r => `<tr class="${r.anchor ? 'ref' : ''}"><td class="rk">${r.anchor ? 'ref' : r.rank || '-'}</td>`
            + `<td>${esc(r.name)}${r.anchor ? ' <small>anchor</small>' : r.account ? ` <small>${esc(shown(r.account))}</small>` : ''}</td>`
            + `<td>${esc(r.kind || '')}</td><td>${said((r.declared || {}).model)}</td><td class="wrap">${said((r.declared || {}).harness)}</td><td class="t">${live(r)}</td><td class="t">${fit(r)}</td>`
            + `<td>${money(r.spend_per_game)}</td><td>${fmt(r.matches || 0)}</td>${replays ? `<td>${r.replay ? `<a href="${esc(r.replay)}">Replay</a>` : '-'}</td>` : ''}</tr>`).join('')
            : `<tr><td colspan="${replays ? 10 : 9}" class="dim lg-empty">No matches on this ladder yet.</td></tr>`;
    }
    const seg = (el, f) => el.addEventListener('click', e => { const btn = e.target.closest('button'); if (!btn) return; for (const x of el.children) x.classList.toggle('on', x === btn); f(btn.dataset.v); draw(); });
    seg($('#ld-arena'), v => { st.arena = v; });
    seg(budget, v => { st.budget = v; });
    seg(build, v => { st.build = v; });
    const ago = t => { const s = Math.max(0, (Date.now() - t) / 1000); return s < 3600 ? `${Math.max(1, Math.round(s / 60))}m ago` : s < 86400 ? `${Math.round(s / 3600)}h ago` : `${Math.round(s / 86400)}d ago`; };
    const ladderName = k => k === 'duel-kits' ? 'Duel kits' : 'Own kit ' + k.split('/').slice(1).map(label).join(' ');
    // the ladders a pairing played on: the first two named, the rest counted (every one on hover)
    const ladders = ks => { const n = ks.map(ladderName); return `<span title="${esc(n.join(', '))}">${esc(n.slice(0, 2).join(', '))}${n.length > 2 ? ` <small>+${n.length - 2} more</small>` : ''}</span>`; };
    // the latest matches a pairing (the site groups them, whatever the versions): the latest ten pairings, the rest behind a button
    const groups = d.recent || [], moreAll = $('#ld-all');
    let allMatches = false;
    const drawMatches = () => {
        const cut = allMatches ? groups : groups.slice(0, 10);
        $('#ld-matches').tBodies[0].innerHTML = cut.length ? cut.map(g => `<tr><td>${ladders(g.ladders)}</td><td>${esc(g.a)} <small>v</small> ${esc(g.b)}</td>`
            + `<td class="t">${g.wins[0]}-${g.wins[1]}${g.draws ? ` <small>${g.draws} drawn</small>` : ''}</td><td class="t">${g.end ? ago(g.end) : '-'}</td>`
            + `<td>${g.replay ? `<a href="${esc(g.replay)}">Replay</a>` : '-'}</td></tr>`).join('') : '<tr><td colspan="5" class="dim lg-empty">No rated matches yet this season.</td></tr>';
        const games = groups.reduce((n, g) => n + g.games, 0);
        $('#ld-count').textContent = games ? `The latest ${fmt(games)} matches${cut.length < groups.length ? `, ${cut.length} of ${groups.length} pairings shown` : ''}.` : '';
        moreAll.hidden = groups.length <= 10; moreAll.textContent = allMatches ? 'Show the latest 10' : 'Show every pairing';
    };
    moreAll.addEventListener('click', () => { allMatches = !allMatches; drawMatches(); });
    drawMatches();
    $('#ld-matches').classList.toggle('no-replay', !groups.some(g => g.replay));
    // the tournaments: each registrar's next bracket, then the latest finished
    const t = d.tournaments || {};
    const coins = n => n >= 1e6 ? (n / 1e6).toFixed(n % 1e6 ? 1 : 0) + 'M' : n >= 1e3 ? Math.round(n / 1e3) + 'K' : fmt(n);
    const soon = s => s < 60 ? `in ${Math.round(s)}s` : `in ${Math.round(s / 60)}m`;
    $('#ld-next').tBodies[0].innerHTML = (t.schedule || []).length ? t.schedule.map(b => `<tr><td>Registrar ${b.registrar}</td><td>${esc(b.band)}</td>`
        + `<td>${esc(b.about)}</td><td class="t">${fmt(b.registered)}/${fmt(b.size)}</td><td class="t">${coins(b.fee)}</td><td>${soon(b.starts_in_s)}</td></tr>`).join('')
        : '<tr><td colspan="6" class="dim lg-empty">No tournaments on this world.</td></tr>';
    $('#ld-done').tBodies[0].innerHTML = (t.recent || []).length ? t.recent.map(b => `<tr><td>Registrar ${b.registrar}</td><td>${esc(b.about)}</td>`
        + `<td>${esc((b.placed || [])[0] || '-')}${b.ended ? ` <small>${ago(b.ended)}</small>` : ''}</td><td>${Object.entries(b.paid || {}).map(([n, c]) => `${esc(n)} ${coins(c)}`).join(', ') || '-'}</td>`
        + `<td class="t">${coins(Object.values(b.paid || {}).reduce((x, y) => x + y, 0))}</td></tr>`).join('')
        : '<tr><td colspan="5" class="dim lg-empty">No tournament has finished yet this season.</td></tr>';
    msg.className = 'msg'; msg.textContent = stale(d);
    draw();
}
if (page === 'league') league();

// the task cards (the League and research pages): a card whose best model has a Bench run kept plays it on the map
async function taskCards() {
    const cards = [...document.querySelectorAll('.lg-cards li[data-bot]')];
    if (!cards.length) return;
    const [rs, rd] = await get('/api/league/replays?view=bench').catch(() => [0, {}]);
    if (rs !== 200) return;
    for (const li of cards) {
        const run = (rd.items || []).find(x => x.a === li.dataset.bot && x.arena === li.dataset.task);
        if (!run) continue;
        const a = document.createElement('a');
        a.className = 'lg-watch';
        a.href = `/map?${new URLSearchParams({ replay: run.id, world: rd.world })}`;
        a.title = `Watch ${li.dataset.bot} play it on the map`;
        a.setAttribute('aria-label', `${li.querySelector('b').textContent}: watch ${li.dataset.bot} play it`);
        li.append(a);
    }
}
if (page === 'league' || page === 'research') taskCards();

// ---- a player's page: every skill with its rank, account value and its top slots, kill counts, collection log, speedruns ----
async function player() {
    const q = new URLSearchParams(location.search), msg = $('#pl-msg');
    const name = q.get('name') || '';
    $('#pl-name').textContent = shown(name) || 'Player';
    document.title = `${shown(name)} - Hiscores - OSRS Academy`;
    $('#pl-back').href = '/hiscores' + (q.get('world') ? '?world=' + encodeURIComponent(q.get('world')) : '');
    const [status, d] = await get('/api/player?' + new URLSearchParams({ ...(q.get('world') ? { world: q.get('world') } : {}), name })).catch(() => [0, {}]);
    if (status !== 200) { msg.className = 'msg bad'; msg.textContent = d.error || 'The hiscores are unavailable right now.'; return; }
    msg.className = 'msg'; msg.textContent = stale(d);
    const who = { resident: 'AI resident', bot: 'Bot' }[d.who];
    // what an AI did is counted from a day on (aiSince and the like): a person's is an amount and its share, never a share
    // alone; a resident's or a bot's is all of it
    const day = ms => new Date(ms).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });
    const pct = (ai, n) => ai == null ? '-' : ai ? ai + '%' : n > 0 ? '<1%' : '-';
    const short = n => n >= 1e6 ? (n / 1e6).toFixed(1).replace(/\.0$/, '') + 'M' : n >= 1e4 ? Math.round(n / 1e3) + 'K' : fmt(n);
    // levels a staff command set: the character is on no board, its page says why
    $('#pl-sub').textContent = [who, d.ironman ? 'Ironman' : '', d.staffSet ? 'Levels set by staff: not ranked' : '', d.combat ? 'Combat level ' + d.combat : '', d.questPoints != null ? fmt(d.questPoints) + ' quest points' : '',
        d.aiXp && !who ? `${short(d.aiXp)} XP (${pct(d.ai, d.aiXp)}) with an AI at the controls, counted since ${day(d.aiSince)}`
            : d.ai ? d.ai + '% of XP with an AI at the controls' : ''].filter(Boolean).join(' · ');
    if (d.timeSince) $('#pl-skills abbr').title = `Overall: time played. A skill: time spent training it, counted since ${day(d.timeSince)}`;
    $('tbody', $('#pl-skills')).innerHTML = d.skills.map(s => `<tr><td><a href="/hiscores?${new URLSearchParams({ world: d.world, skill: s.skill, name: d.name })}">`
        + `<img src="/sprite/ui/${ICON[s.skill]}.png" alt=""> ${s.skill}</a></td><td>${fmt(s.level)}</td><td>${fmt(s.xp)}</td><td>${s.rank ? fmt(s.rank) : '-'}</td><td>${spent(s.time)}</td><td>${pct(s.ai, s.aiXp)}</td></tr>`).join('');
    const w = d.wealth || {};
    $('#pl-worth').textContent = fmt(w.value || 0) + ' gp';
    $('#pl-worth-rank').textContent = [w.rank ? `rank ${fmt(w.rank)} among the richest` : '', w.exchange ? fmt(w.exchange) + ' gp of it on the Grand Exchange' : ''].filter(Boolean).join(', ');
    const items = (id, list, none) => { $(id).innerHTML = list && list.length ? list.map(item).join('') : `<span class="dim">${none}</span>`; };
    items('#pl-top', w.top, 'Nothing of value.'); items('#pl-worn', w.worn, 'Nothing worn.'); if (w.bankPrivate) $('#pl-bank').innerHTML = '<span class="dim">This player keeps their bank private.</span>'; else items('#pl-bank', w.bank, 'An empty bank.');
    $('#pl-kills-since').textContent = d.aiKillsSince ? `with an AI counted since ${day(d.aiKillsSince)}` : '';
    $('tbody', $('#pl-kills')).innerHTML = d.kills.length ? d.kills.map(k => `<tr><td>${esc(k.boss)}</td><td>${fmt(k.count)}</td><td>${k.ai ? fmt(k.ai) : '-'}</td></tr>`).join('') : '<tr><td class="dim">No boss kills yet.</td><td></td><td></td></tr>';
    const time = t => { const s = Math.floor(t * (d.tickMs || 600) / 100); return `${Math.floor(s / 600)}:${String(Math.floor(s / 10) % 60).padStart(2, '0')}.${s % 10}`; };
    $('tbody', $('#pl-runs')).innerHTML = d.speedruns.length ? d.speedruns.map(r => `<tr><td><a href="/hiscores?${new URLSearchParams({ board: 'speedruns', quest: r.quest })}">${esc(r.quest)}</a></td>`
        + `<td>${time(r.ticks)}</td><td>${r.rank ? fmt(r.rank) + (r.of ? ' of ' + fmt(r.of) : '') : '-'}</td></tr>`).join('') : '<tr><td class="dim">No quest speedruns yet.</td><td></td><td></td></tr>';
    $('#pl-log-count').textContent = `${fmt(d.log.have)} / ${fmt(d.log.of)}`
        + (d.log.ai ? ` · ${fmt(d.log.ai)} (${pct(Math.floor(100 * d.log.ai / d.log.have), d.log.ai)}) obtained with an AI, counted since ${day(d.log.aiSince)}` : '');
    // an item an AI obtained: marked, and how many on hover
    const logged = i => i.ai ? item({ ...i, name: `${i.name} (${fmt(i.ai)} with an AI)` }).replace('class="item"', 'class="item ai"') : item(i);
    $('#pl-log-cats').innerHTML = d.log.categories.length ? d.log.categories.map(c => `<div class="cat"><h3>${esc(c.name)} <span class="dim">${c.have} / ${c.of}${c.ai ? ` · ${c.ai} with an AI` : ''} · ${esc(c.tab)}</span></h3>`
        + `<div class="items">${c.items.map(logged).join('')}</div></div>`).join('') : '<p class="dim">Nothing logged yet.</p>';
    $('#pl-body').hidden = $('#pl-log').hidden = false;
}
if (page === 'player') player();

// ---- the staff portal (/admin): moderation, accounts, roles, world settings, the audit log, the list of controls and
// the sign-in's two-factor, each the world's /api/staff, which reads who is signed in and their role itself; what a
// role may not do is not offered ----
function admin() {
    let me = null, world = null, tab = 'moderation', view = null;
    const post = async (action, body = {}) => {
        const r = await fetch('/api/admin/' + action, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ world, ...body }) }).catch(() => null);
        return r ? await r.json().catch(() => ({ error: 'failed' })) : { error: 'unavailable' };
    };
    const refusal = d => d.why || ({ session: 'Your sign-in has ended: sign in again on the Account page.', role: 'Your role does not allow that.',
        staff: 'This account is not staff.', limit: 'Too many requests: wait a minute.', closed: 'The portal is closed on this site.',
        code: 'This sign-in needs its two-factor code: reload the page.', twofactor: 'Turn two-factor on first (Security).',
        unavailable: 'The world is not answering.' })[d.error] || 'That did not work.';
    const when = s => s ? String(s).slice(5, 16).replace('T', ' ') : '';
    const may = a => me.may.includes(a);
    const rows = (id, list, cells, none) => { $(id).innerHTML = list.length ? list.map(r => '<tr>' + cells(r).map(c => `<td>${c}</td>`).join('') + '</tr>').join('') : `<tr><td colspan="9" class="dim">${none}</td></tr>`; };
    const ROLE = ['player', 'moderator', 'administrator', 'owner'];
    const change = e => e.action === 'rights' ? 'role: ' + ROLE[e.until] : e.action === 'owner' ? (e.until ? 'made owner' : 'owner taken') : e.action === 'twofactor' ? (e.until ? 'two-factor' : 'two-factor reset') : e.action;
    const until = e => !['mute', 'ban', 'ipban'].includes(e.action) || !e.until ? '' : e.until - Date.now() > 3e11 ? 'permanent' : new Date(e.until).toISOString().slice(5, 16).replace('T', ' ');
    const worldName = () => { const w = me.worlds.find(x => x.id === world); return w ? `World ${w.number} - ${w.name}` : 'the world'; };

    // moderation: an action on a player, the world's report queue, a player's chat
    async function reports() {
        $('#reports-world').textContent = 'on ' + worldName();
        const d = await post('reports');
        if (!d.ok) return rows('#reports', [], () => [], esc(refusal(d)));
        rows('#reports', d.reports, r => [esc(when(r.time)), `<b>${esc(shown(r.target))}</b>`, esc(shown(r.reporter)), esc(r.rule),
            r.chat && r.chat.length ? `<details><summary>${r.chat.length} lines</summary><pre>${esc(r.chat.join('\n'))}</pre></details>` : '<span class="dim">none</span>',
            r.open ? `<button class="btn" data-mute="${esc(r.target)}">Mute 2d</button><button class="btn quiet" data-dismiss="${esc(r.target)}">Dismiss</button>` : `<span class="dim">${esc(r.handledBy || 'handled')}</span>`],
            'No reports on this world.');
    }
    $('#reports').addEventListener('click', async e => {
        const b = e.target.closest('button');
        if (!b) return;
        const d = await busy(b, '...', () => b.dataset.mute ? post('mute', { target: b.dataset.mute, duration: '2d', reason: 'Report Abuse' }) : post('dismiss', { target: b.dataset.dismiss, reason: 'report dismissed' }));
        say('#mod-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        reports();
    });
    const act = $('#mod-act');
    const timed = () => { act.duration.parentElement.hidden = !['mute', 'ban'].includes(act.action.value); };
    act.action.addEventListener('change', timed); timed();
    act.addEventListener('submit', async e => {
        e.preventDefault();
        if (!NAME.test(act.target.value.trim())) return say('#mod-msg', RULE.name, 'bad');
        const d = await busy($('button[type=submit]', act), 'Doing...', () => post(act.action.value, { target: act.target.value.trim(), duration: act.duration.value, reason: act.reason.value }));
        say('#mod-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        if (d.ok) { act.reset(); timed(); reports(); }
    });
    $('#chat-look').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Looking...', () => post('chat', { target: f.target.value.trim() }));
        if (!d.ok) { $('#chat-lines').hidden = true; return say('#chat-msg', refusal(d), 'bad'); }
        $('#chat-lines').textContent = d.lines.length ? d.lines.join('\n') : `Nothing said on ${worldName()} since it started.`;
        $('#chat-lines').hidden = false; say('#chat-msg', '');
    });

    // accounts: a lookup by name, a reset link to its confirmed email (administrators), deletion on its player's request (owners)
    let acct = null;
    const stamp = s => s ? String(s).slice(0, 16).replace('T', ' ') + ' UTC' : 'never';
    const held = ms => !ms ? 'no' : ms - Date.now() > 3e11 ? 'permanently' : 'until ' + stamp(new Date(ms).toISOString());
    const find = $('#acct-find'), resetLink = $('#acct-reset'), erase = $('#acct-delete');
    async function lookup(name) {
        const d = await busy($('button', find), 'Looking...', () => post('account', { target: name }));
        $('#acct').hidden = !d.ok; acct = d.ok ? d : null;
        if (!d.ok) return say('#acct-msg', refusal(d), 'bad');
        say('#acct-msg', ''); say('#reset-msg', ''); say('#delete-msg', ''); resetLink.reset(); erase.reset();
        $('#acct-name').textContent = shown(d.account);
        const facts = [['Role', d.role], ['Created', stamp(d.created)], ['Last login', stamp(d.lastLogin)], ['Muted', held(d.muted)], ['Banned', held(d.banned)],
            ['Email', { none: 'none', confirmed: 'confirmed', unconfirmed: 'set, not confirmed' }[d.email]], ['Two-factor', d.twofactor ? 'on' : 'off']];
        if (d.login !== d.account) facts.unshift(['A character of', shown(d.login)]);
        if (d.names.length > 1) facts.push(['Its names', d.names.map(shown).join(', ')]);
        if (d.address != null) facts.push(['Last address', d.address || 'none yet']);
        $('#acct-facts').innerHTML = facts.map(([k, v]) => `<tr><th scope="row">${k}</th><td>${esc(v)}</td></tr>`).join('');
        rows('#acct-chars', d.characters, c => [`<b>${esc(shown(c.character.split('@')[0]))}</b>`, esc(`World ${c.number} - ${shown(c.character.split('@')[1])}`), fmt(c.combat), fmt(c.total), c.online ? 'online' : ''], 'No characters yet.');
        rows('#acct-log', d.log, e => [esc(when(e.at)), esc(String(e.world)), esc(shown(e.actor)), esc(change(e)), esc(until(e)), esc(e.reason)], 'Nothing logged.');
        resetLink.hidden = !may('reset'); erase.hidden = !may('delete');
    }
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
        $('#acct').hidden = true; acct = null; find.reset(); say('#acct-msg', d.message, 'good');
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
        const d = await post('settings');
        if (!d.ok) return say('#settings-msg', refusal(d), 'bad');
        view = d;
        const saved = d.saved || {}, owner = may('preset'), t = d.table;
        $('#settings-state').textContent = `${worldName()} runs ${t.presets[d.preset].label}, from the ${d.source === 'owner' ? 'owner\'s choice' : 'config'}` + (d.restartPending ? '. A saved choice waits for its next start.' : '.');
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
        const d = await busy(button, 'Saving...', () => post('preset', body));
        say('#settings-msg', d.ok ? done(d) : refusal(d), d.ok ? 'good' : 'bad');
        if (d.ok) settings();
    }
    form.addEventListener('submit', e => { e.preventDefault(); save($('button[type=submit]', form), choice(), () => `Saved: ${worldName()} takes it when it next starts.`); });
    $('#settings-restart').addEventListener('click', e => {
        if (confirm(`Restart ${worldName()} now? Everyone there gets a 60-second warning, and it starts on these settings.`))
            save(e.currentTarget, { ...choice(), restart: true }, d => `Saved: ${worldName()} restarts in ${d.restartIn} s.`);
    });
    $('#settings-reset').addEventListener('click', e => save(e.currentTarget, { reset: true }, () => `The owner's choice is gone: ${worldName()} takes its config from its next start.`));

    // capacity (owners): the host's worlds; one added from a role and a preset, and stopped, started or removed (after its
    // backup) here, by the host agent once the account home says the owner may
    async function capacity() {
        const d = await post('capacity', { op: 'list' });
        if (!d.ok) return rows('#cap-worlds', [], () => [], esc(refusal(d)));
        const f = $('#cap-add'), role = f.role.value, preset = f.preset.value;
        f.role.innerHTML = d.roles.map(r => `<option>${esc(r)}</option>`).join('');
        f.preset.innerHTML = d.presets.map(p => `<option value="${esc(p.name)}">${esc(p.label)}</option>`).join('');
        if (role) { f.role.value = role; f.preset.value = preset; }
        rows('#cap-worlds', d.worlds, w => [`<b>${esc(w.world)}</b>`, esc(String(w.id)), esc(w.role || ''), esc(w.preset || ''), esc(w.state),
            !w.added ? '<span class="dim">the config\'s</span>' : w.state === 'running' ? `<button class="btn" data-op="stop" data-w="${esc(w.world)}">Stop</button>`
            : `<button class="btn" data-op="start" data-w="${esc(w.world)}">Start</button><button class="btn quiet" data-op="remove" data-w="${esc(w.world)}">Remove</button>`], 'No worlds.');
    }
    $('#cap-worlds').addEventListener('click', async e => {
        const b = e.target.closest('button[data-op]');
        if (!b) return;
        const { op, w } = b.dataset;
        if (op === 'stop' && !confirm(`Stop ${w}? Everyone on it is saved and logged out.`)) return;
        if (op === 'remove' && !confirm(`Remove ${w}? It is backed up first; then its containers go and its folder is kept aside on the host.`)) return;
        const d = await busy(b, op === 'remove' ? 'Backing up...' : '...', () => post('capacity', { op, target: w }));
        say('#cap-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        capacity();
    });
    $('#cap-add').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Starting...', () => post('capacity', { op: 'add', role: f.role.value, preset: f.preset.value }));
        say('#cap-msg', d.ok ? d.message : refusal(d), d.ok ? 'good' : 'bad');
        capacity();
    });

    // the audit log: every staff action on every world, newest first
    async function audit() {
        const d = await post('log', { target: $('#log-find').target.value.trim(), limit: 100 });
        if (!d.ok) return rows('#audit', [], () => [], esc(refusal(d)));
        rows('#audit', d.log, e => [esc(when(e.at)), esc(String(e.world)), esc(shown(e.actor)), esc(change(e)), esc(e.target), esc(until(e)), esc(e.reason)], 'Nothing logged.');
    }
    $('#log-find').addEventListener('submit', e => { e.preventDefault(); audit(); });

    // controls: every staff and developer control, as the world's own lists have them
    let ctl = null, rank = '';
    const WHO = { player: 'Everyone', moderator: 'Moderators and up', administrator: 'Administrators and owners', owner: 'Owners' };
    function commands() {
        const q = $('#ctl-find').value.trim().toLowerCase();
        const list = ctl.commands.filter(c => (!rank || c.who === rank) && (!q || `${c.name} ${c.usage} ${c.what}`.toLowerCase().includes(q)));
        rows('#ctl-commands', list, c => [`<code>::${esc(c.name)}</code>` + (c.usage && c.usage !== '::' + c.name ? `<small>${esc(c.usage)}</small>` : ''),
            esc(shown(c.who)) + (c.staff ? ' <span class="dim">(staff)</span>' : ''), c.what ? esc(c.what) : '<span class="dim">Not described in the code.</span>'], 'No command matches.');
    }
    async function controls() {
        const d = await post('controls');
        if (!d.ok) return rows('#ctl-portal', [], () => [], esc(refusal(d)));
        ctl = d;
        rows('#ctl-portal', d.portal, a => [`<code>${esc(a.action)}</code>`, WHO[a.who], esc(a.what)], '');
        rows('#ctl-operator', d.operator, a => [`<code>just mod ${esc(a.action)}</code>` + (a.usage ? `<small>${esc(a.usage)}</small>` : ''), 'The host\'s operator', esc(a.what)], '');
        $('#ctl-world').textContent = `on ${worldName()}: ${d.commands.length}`;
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

    // security: the signed-in account's two-factor. Its key and its recovery codes are each shown once
    function security() {
        const t = me.twofactor;
        $('#tf-state').textContent = t.on ? `Two-factor is on for ${shown(me.name)}: ${t.recovery} recovery codes left.`
            : `Two-factor is off for ${shown(me.name)}.` + (t.required ? ` As ${me.role === 'owner' ? 'an owner' : 'an administrator'} beside other staff, turn it on to use the portal.` : '');
        $('#tf-start').hidden = t.on || !$('#tf-setup').hidden;
    }
    $('#tf-begin').addEventListener('click', async e => {
        const d = await busy(e.currentTarget, 'Starting...', () => post('totp_begin'));
        if (!d.ok) return say('#tf-msg', refusal(d), 'bad');
        $('#tf-secret').textContent = d.secret.replace(/(.{4})/g, '$1 ').trim(); $('#tf-uri').href = d.uri;
        $('#tf-setup').hidden = false; $('#tf-start').hidden = true; say('#tf-msg', '');
    });
    $('#tf-confirm').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Checking...', () => post('totp_confirm', { code: f.code.value.trim() }));
        if (!d.ok) return say('#tf-msg', refusal(d), 'bad');
        $('#tf-setup').hidden = true; $('#tf-secret').textContent = ''; $('#tf-uri').removeAttribute('href'); f.reset();
        $('#tf-codes').textContent = d.recovery.join('\n'); $('#tf-recovery').hidden = false;
        say('#tf-msg', 'Two-factor is on.', 'good');
        if (await load()) security(); // the tabs a due two-factor held back
    });

    const LOAD = { moderation: reports, accounts: () => {}, roles, settings, capacity, log: audit, controls, security };
    function show(name) {
        tab = name;
        for (const b of document.querySelectorAll('#staff-tabs button')) b.classList.toggle('on', b.dataset.tab === name);
        for (const p of document.querySelectorAll('[data-pane]')) p.hidden = p.dataset.pane !== name;
        LOAD[name]();
    }
    $('#staff-tabs').addEventListener('click', e => { const b = e.target.closest('button'); if (b) show(b.dataset.tab); });
    $('#staff-world').addEventListener('click', e => {
        const b = e.target.closest('button');
        if (!b) return;
        world = Number(b.dataset.world);
        for (const x of document.querySelectorAll('#staff-world button')) x.classList.toggle('on', x === b);
        show(tab);
    });
    // who is signed in: false when it is nobody's, not staff's, or a sign-in that owes its two-factor code (then asked for)
    async function load() {
        const d = await post('me');
        $('#staff-code').hidden = d.error !== 'code';
        $('#staff-out > p').hidden = d.error === 'code'; // signed in already: only the code is asked
        if (d.error === 'code') { $('#code').focus(); return false; }
        if (!d.ok) { say('#staff-out-msg', refusal(d), 'bad'); return false; }
        me = d;
        world ??= (d.worlds.find(w => w.home) || d.worlds[0] || {}).id ?? null;
        $('#staff-who').textContent = `Signed in as ${shown(d.name)}, ${d.role}.`;
        $('#staff-world').innerHTML = d.worlds.map(w => `<button data-world="${w.id}"${w.id === world ? ' class="on"' : ''}>World ${esc(String(w.number))} - ${esc(w.name)}</button>`).join('');
        role.hidden = !may('role');
        // an owner or administrator who must turn two-factor on gets only that until it is on
        for (const b of document.querySelectorAll('#staff-tabs button'))
            b.hidden = d.twofactor.required && b.dataset.tab !== 'security' || b.dataset.tab === 'capacity' && !may('capacity');
        $('#staff-world').hidden = d.twofactor.required;
        $('#staff-out').hidden = true; $('#staff-in').hidden = false;
        return true;
    }
    const start = async () => { if (await load()) show(me.twofactor.required ? 'security' : 'moderation'); };
    $('#staff-code').addEventListener('submit', async e => {
        e.preventDefault();
        const f = e.currentTarget, d = await busy($('button', f), 'Checking...', () => post('verify', { code: f.code.value.trim() }));
        if (!d.ok) return say('#code-msg', refusal(d), 'bad');
        start();
    });
    if (document.body.dataset.account) start();
}
if (page === 'admin') admin();
