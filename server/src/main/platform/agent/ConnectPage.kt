package platform.agent

import platform.accounts.Characters
import platform.accounts.McpTokens
import platform.accounts.OAuth
import platform.accounts.OAuthPages

/**
 * GET /connect (PlayerMcp.page), in the sign-in pages' look (OAuthPages.css, its art from [art]), one screen a view.
 * The setup: this world's /mcp to copy (the client signs in on the world's own page, platform.accounts.OAuth), the
 * chosen app's one step, and the code a machine shows (posted to /device). Behind "Manage your AIs" (#manage), with the
 * account's name and password: its AI clients and machines to revoke (McpTokens.Grant) and its agents' characters to
 * take back, one row each; under More, a character to hand to an agent (platform.accounts.AccountAgents) and the linked
 * characters. The limits are the world's live ones. It talks only to /api/mcp-token on its own origin
 * (platform.accounts.McpTokens); no token is shown. The script builds every string by hand, with no dollar sign: the
 * Kotlin string would read one as its own.
 */
internal fun connectPage(art: String): String = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Connect your AI - ${OAuthPages.esc(OAuth.name())}</title><style>${OAuthPages.css(art)}
main{max-width:640px;margin:28px auto}
h2{margin-top:14px}
.row{align-items:center} .row label{margin:0} .row .btn{margin-top:0} .row input,.row .cmd{flex:1;min-width:0;width:auto}
.cmd{display:block;padding:6px 8px;color:var(--cyan);font:14px/1.35 Menlo,Consolas,monospace;word-break:break-all;background:rgba(0,0,0,.6);border:1px solid #8a826c}
.tabs{display:flex;gap:6px;margin:8px 0}
.tabs .btn{margin:0;min-height:38px} .tabs .btn[aria-selected=false]{color:var(--dim);filter:brightness(.75)}
.tab p{margin:6px 0}
select{min-height:44px;padding:0 8px;color:#fff;font:inherit;background:rgba(0,0,0,.6);border:1px solid #8a826c}
a.btn{text-decoration:none;line-height:32px}
.btn.small{min-height:0;margin:0;padding:0 8px;font-size:14px;border-width:4px}
table{width:100%;margin:10px 0;border-collapse:collapse} td{padding:5px 6px;border-top:1px solid var(--line)}
td:first-child{color:var(--orange);white-space:nowrap} td:last-child{text-align:right;white-space:nowrap}
summary{color:var(--orange);cursor:pointer;margin-top:10px}
[hidden]{display:none!important}
</style></head>
<body><div class="bar"><b>${OAuthPages.esc(OAuth.name())}</b></div><main><section class="panel">

<div id="setup">
<h1>Connect your AI</h1>
<p>Let your own AI (Claude, ChatGPT, Cursor, a model on your computer: anything that speaks MCP) play your characters while you are away, as your characters only. When you log in, you take over.</p>
<label>This world's address</label>
<div class="row"><code class="cmd" id="url"></code><button class="btn" type="button" data-copy="url">Copy</button></div>
<div class="tabs" role="tablist">
<button class="btn" type="button" role="tab" aria-selected="true" data-tab="t-code">Claude Code</button>
<button class="btn" type="button" role="tab" aria-selected="false" data-tab="t-app">Claude &amp; ChatGPT</button>
<button class="btn" type="button" role="tab" aria-selected="false" data-tab="t-json">Cursor and others</button>
</div>
<div class="tab" id="t-code" role="tabpanel"><p>Paste this in a terminal, then sign in when it asks (in Claude Code: /mcp).</p>
<div class="row"><code class="cmd" id="c-claude"></code><button class="btn" type="button" data-copy="c-claude">Copy</button></div></div>
<div class="tab" id="t-app" role="tabpanel" hidden><p><b>Claude Desktop</b> or claude.ai: Settings &gt; Connectors &gt; Add custom connector. <b>ChatGPT</b>: Settings &gt; Connectors &gt; Create.</p>
<p>Paste the address above, then sign in when it asks.</p></div>
<div class="tab" id="t-json" role="tabpanel" hidden><p><b>Cursor</b>: Settings &gt; MCP &gt; Add new server, and paste this; most other clients take it or the address above. Then sign in when it asks.</p>
<div class="row"><code class="cmd" id="c-json"></code><button class="btn" type="button" data-copy="c-json">Copy</button></div></div>
<p>Then ask it something like <i>"Look at my RuneScape character and tell me what it is carrying"</i>.</p>
<p class="dim">The sign-in is this world's own page: your password stays here. One sign-in plays all your characters on every world, ${Characters.aiAtMost()} at once; an account holds up to ${Characters.MAX}.</p>
<form class="row" method="post" action="/device"><label for="user_code">Got a code from your machine?</label>
<input id="user_code" name="user_code" placeholder="BCDF-GHJK" autocomplete="off" autocapitalize="characters" spellcheck="false" maxlength="12" required>
<button class="btn" type="submit">Continue</button></form>
<a class="btn" href="#manage">Manage your AIs</a>
</div>

<div id="manage" hidden>
<h1>Your connected AIs</h1>
<form id="f"><div class="row">
<input id="player" aria-label="Username" placeholder="Username" maxlength="12" autocomplete="username" autocapitalize="none" spellcheck="false" required>
<input id="password" aria-label="Password" placeholder="Password" type="password" autocomplete="current-password" required>
<button class="btn" type="submit">Sign in</button></div></form>
<p class="bad" id="err" role="alert"></p>
<div id="mine" hidden>
<p>Signed in as <b class="who" id="who"></b>. <a href="#manage" id="out">Sign out</a></p>
<table><tbody id="rows"></tbody></table>
<p class="dim">An AI client plays your own characters; a machine runs your agents and is your co-pilot when you type /copilot &lt;task&gt; in the game; an agent plays the characters it made and those you hand it. Revoking stops one at once (a machine's agents too); changing your password revokes them all. ${McpTokens.PER_ACCOUNT} AI clients and ${McpTokens.PER_ACCOUNT} machines at most: a new one ends the oldest.</p>
<details id="more"><summary>More: hand over a character, link another account</summary>
<h2>Hand over</h2>
<div class="row" id="give-row"><select id="give-character" aria-label="Your character"></select> to <select id="give-agent" aria-label="Agent"></select>
<button class="btn" type="button" id="give">Hand over</button></div>
<p class="dim" id="no-agents">No agents yet: a machine registers them.</p>
<h2>Link another account</h2>
<p class="dim">Your AI plays it too, as <i>name@world</i>. An account holds up to ${Characters.MAX} characters.</p>
<table><tbody id="chars"></tbody></table>
<div class="row"><input id="character" aria-label="Its name" placeholder="Its name" autocomplete="off">
<input id="characterPassword" aria-label="Its password" placeholder="Its password" type="password" autocomplete="off">
<button class="btn" type="button" id="link">Link character</button></div>
</details>
</div>
<p><a href="#">Back to the setup</a></p>
</div>

</section></main>
<script>
var url = location.origin + '/mcp';
function el(id) { return document.getElementById(id); }
el('url').textContent = url;
el('c-claude').textContent = 'claude mcp remove runescape; claude mcp add --scope user --transport http runescape ' + url;
el('c-json').textContent = JSON.stringify({ mcpServers: { runescape: { url: url } } });
document.querySelectorAll('[data-copy]').forEach(function (b) {
  b.onclick = function () {
    var text = el(b.getAttribute('data-copy')).textContent;
    function done() { b.textContent = 'Copied'; setTimeout(function () { b.textContent = 'Copy'; }, 1500); }
    if (navigator.clipboard && window.isSecureContext) return navigator.clipboard.writeText(text).then(done);
    var t = document.createElement('textarea'); t.value = text; document.body.appendChild(t); t.select();
    document.execCommand('copy'); t.remove(); done();
  };
});
document.querySelectorAll('[role=tab]').forEach(function (b) {
  b.onclick = function () {
    document.querySelectorAll('[role=tab]').forEach(function (o) {
      o.setAttribute('aria-selected', o === b ? 'true' : 'false'); el(o.getAttribute('data-tab')).hidden = o !== b;
    });
  };
});
function view() { var m = location.hash === '#manage'; el('setup').hidden = m; el('manage').hidden = !m; }
window.onhashchange = view; view();

// with two-factor on an answer asks for the code (kind "code"): asked here and sent again; the list then answers with a
// session that stands in for the password while the page is open
var session = '';
function post(path, extra) {
  var body = { player: el('player').value, password: el('password').value, session: session };
  for (var k in extra) body[k] = extra[k];
  return fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
    .then(function (r) { return r.json(); })
    .then(function (a) {
      if (a.session) session = a.session;
      var code = a.kind === 'code' ? prompt(a.error) : '';
      if (!code) return a;
      var again = { code: code };
      for (var k in extra) if (k !== 'code') again[k] = extra[k];
      return post(path, again);
    });
}
function fail(a) { el('err').textContent = a && a.error ? a.error : ''; return !(a && a.error); }
function button(text, then) {
  var b = document.createElement('button'); b.className = 'btn small'; b.type = 'button'; b.textContent = text; b.onclick = then; return b;
}
function row(tbody, cells, action) {
  var tr = document.createElement('tr');
  cells.forEach(function (c) { var td = document.createElement('td'); td.textContent = c; tr.appendChild(td); });
  var td = document.createElement('td'); if (action) td.appendChild(action); tr.appendChild(td);
  tbody.appendChild(tr);
}
function list() {
  post('/api/mcp-token/list', {}).then(function (a) {
    if (!fail(a)) return;
    el('f').hidden = true; el('mine').hidden = false; el('who').textContent = el('player').value;
    function used(t) { return t.lastUsed ? 'last used ' + new Date(t.lastUsed).toLocaleString() : 'never used'; }
    function revoke(t) { return button('Revoke', function () { post('/api/mcp-token/revoke', { id: t.id }).then(list); }); }
    var rows = el('rows'); rows.textContent = '';
    // the two kinds of sign-in, an AI client (a player grant) and a machine (a manager grant), then each agent's
    // characters; an agent's run tokens show on its machine's row, as a count
    a.tokens.filter(function (t) { return t.kind === 'player'; }).forEach(function (t) {
      row(rows, ['AI client', t.label || 'An AI', 'connected ' + new Date(t.created).toLocaleDateString() + ', ' + used(t)], revoke(t));
    });
    a.tokens.filter(function (t) { return t.kind === 'manager'; }).forEach(function (t) {
      var runs = a.tokens.filter(function (x) { return x.kind === 'agent' && x.parent === t.id; }).length;
      row(rows, ['Machine', t.label || 'A machine', 'signed in ' + new Date(t.created).toLocaleDateString() + ', ' + used(t) +
        (runs ? ', ' + runs + ' agent run' + (runs > 1 ? 's' : '') : '')], revoke(t));
    });
    var agents = a.agents || [];
    agents.forEach(function (g) {
      if (!g.characters.length) row(rows, ['Agent', g.name, 'no characters yet'], null);
      g.characters.forEach(function (c) {
        row(rows, ['Agent', g.name, 'plays ' + c], button('Take back', function () {
          post('/api/mcp-token/take', { character: c }).then(function (r) { if (fail(r)) list(); });
        }));
      });
    });
    if (!rows.children.length) row(rows, ['None', 'No AI connected yet.', ''], null);
    function fill(id, items) {
      var sel = el(id); sel.textContent = '';
      items.forEach(function (v) { var o = document.createElement('option'); o.value = v; o.textContent = v; sel.appendChild(o); });
    }
    fill('give-character', a.own || []);
    fill('give-agent', agents.map(function (g) { return g.name; }));
    el('give-row').hidden = !agents.length; el('no-agents').hidden = !!agents.length;
    var cs = el('chars'); cs.textContent = '';
    (a.characters || []).forEach(function (c) {
      row(cs, ['Linked', c], button('Unlink', function () {
        post('/api/mcp-token/unlink', { character: c }).then(function (r) {
          // a character made by your AI has no password of its own: it gets one in the same step, or stays
          if (r.error && /set its password/.test(r.error)) {
            var p = prompt(c + ' has no password of its own. Give it one to unlink it (or delete it on the website instead):');
            if (!p) return fail(r);
            return post('/api/mcp-token/unlink', { character: c, characterPassword: p }).then(function (q) { if (fail(q)) list(); });
          }
          if (fail(r)) list();
        });
      }));
    });
  });
}
el('f').onsubmit = function (e) { e.preventDefault(); list(); };
el('out').onclick = function () { el('password').value = ''; session = ''; el('mine').hidden = true; el('f').hidden = false; fail(null); };
el('give').onclick = function () {
  post('/api/mcp-token/give', { character: el('give-character').value, agent: el('give-agent').value }).then(function (a) { if (fail(a)) list(); });
};
el('link').onclick = function () {
  post('/api/mcp-token/link', { character: el('character').value, characterPassword: el('characterPassword').value })
    .then(function (a) { if (fail(a)) { el('characterPassword').value = ''; list(); } });
};
</script>
</body></html>
"""
