package platform.accounts

import com.sun.net.httpserver.HttpExchange
import java.net.URI

/**
 * The sign-in pages of OAuth (/authorize and /device), in the website's look: its colours, and its stone panel, button
 * and title art from the website's /sprite/ beside a public world (the world's own /sprite/ elsewhere). No script and
 * no cookie: each step is a plain form carrying the pending sign-in's id. Every text a client chose (its name, where it
 * returns) is escaped; the pages are never framed (clickjacking) and send no referrer.
 */
internal object OAuthPages {
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private fun name() = OAuth.name()

    /** The pages' style, [art] the origin of the /sprite/ art; /connect (platform.agent.connectPage) wears it too. */
    fun css(art: String) = """
:root{--bg:#14110d;--line:#3b3124;--yellow:#ff0;--orange:#ff981f;--red:#ff5a4a;--cyan:#0ff;--dim:#ebe4d0}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;color:#fff;font:400 16px/1.3 RuneScape,'Trebuchet MS',Verdana,sans-serif;text-shadow:1px 1px 0 #000;
background:linear-gradient(rgba(20,17,13,.25),var(--bg) 620px),url($art/sprite/ui/1407.png) top center/max(100%,1100px) auto no-repeat var(--bg)}
.bar{padding:10px 16px;background:rgba(12,10,8,.82);border-bottom:1px solid var(--line)}
.bar b{color:var(--yellow)}
main{max-width:520px;margin:40px auto;padding:0 12px}
.panel{position:relative;isolation:isolate;padding:14px 18px 18px;border-style:solid;border-color:transparent;border-width:4px 11px;
border-image:url($art/sprite/ui/499.png) 28 48 fill/28px 48px stretch;background:rgba(40,42,48,.92)}
h1{margin:0 0 8px;color:var(--yellow);font-size:28px;line-height:1.1}
h2{margin:16px 0 4px;color:var(--orange);font-size:16px}
p{margin:8px 0} a{color:var(--orange)} a:hover{color:var(--yellow)}
label{display:block;margin-top:14px;color:var(--orange)}
input{width:100%;min-height:44px;padding:8px 10px;color:#fff;font:inherit;background:rgba(0,0,0,.6);border:1px solid #8a826c;border-radius:0}
input:focus{outline:0;border-color:var(--yellow)}
.btn{display:inline-block;min-height:44px;margin-top:16px;padding:4px 18px;color:var(--yellow);font:inherit;font-weight:700;text-shadow:1px 1px 0 #000;cursor:pointer;
background:#3a3225;border:6px solid transparent;border-image:url($art/sprite/ui/818.png) 6 fill/6px stretch}
.btn:hover{color:#fff;filter:brightness(1.25)} .btn.quiet{color:#fff}
.row{display:flex;flex-wrap:wrap;gap:10px}
.bad{color:var(--red)} .dim{color:var(--dim)} .code{display:block;margin:6px 0;text-align:center;white-space:nowrap;color:var(--cyan);font-size:28px;letter-spacing:2px}
ul{margin:6px 0;padding-left:20px} li{margin:3px 0}
.who{color:var(--yellow)}
"""

    private fun send(ex: HttpExchange, status: Int, o: String, title: String, body: String) {
        val art = OAuth.website(o) ?: ""
        val html = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)} - ${esc(name())}</title><meta name="referrer" content="same-origin"><style>${css(art)}</style></head>
<body><div class="bar"><b>${esc(name())}</b></div><main><section class="panel">
$body
</section></main></body></html>"""
        val bytes = html.toByteArray()
        ex.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
        ex.responseHeaders.set("Cache-Control", "no-store")
        ex.responseHeaders.set("Referrer-Policy", "same-origin") // under no-referrer a browser posts the form as "Origin: null": Mcp.foreign
        ex.responseHeaders.set("X-Frame-Options", "DENY")
        ex.responseHeaders.set("X-Content-Type-Options", "nosniff")
        // no script at all; a form posts only here (its answer then redirects to the client, which form-action would block)
        ex.responseHeaders.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' https:; frame-ancestors 'none'; base-uri 'none'")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun action(p: OAuth.Pending) = if (p.device != null) "/device" else "/authorize"
    private fun hidden(p: OAuth.Pending) = """<input type="hidden" name="request" value="${esc(p.id)}">"""
    private fun error(text: String?) = if (text == null) "" else """<p class="bad" role="alert">${esc(text)}</p>"""

    /** Where a client returns the person: its host, or its scheme for an app's own. */
    private fun destination(p: OAuth.Pending): String? = p.redirect?.let { r ->
        try { URI(r).let { u -> if (u.scheme == "http" || u.scheme == "https") (if (u.host in setOf("localhost", "127.0.0.1", "[::1]")) "an app on this computer (${u.host})" else u.host) else "the ${u.scheme} app" } } catch (e: Exception) { null }
    }

    /** The app's name as the pages show it: a well-known name an app gave itself is marked as not checked. */
    private fun appName(c: OAuth.Client) = esc(c.name) + if (c.lookalike) " (name not checked)" else ""

    /** "<name> at <where it returns you>", the app as the pages name it. */
    private fun app(p: OAuth.Pending) = appName(p.client) + (destination(p)?.let { " at " + esc(it) } ?: "")

    /** Every registered app's warning: this world checks no app's name or maker; where it returns the person is what tells. */
    private fun unverified(p: OAuth.Pending) = if (p.client.id == OAuth.AGENT) "" else """<p class="bad" role="note"><b>Unverified app.</b> Any app can register here under any
name. Allow only if you just started this sign-in from your own AI app${destination(p)?.let { ", and it returns you to <b class=\"who\">" + esc(it) + "</b>" } ?: ""}.</p>"""

    /** "make an account": the website's signup beside a public world; elsewhere the game client's own. */
    private fun signup(o: String) = OAuth.website(o)?.let { """No account? <a href="${esc(it)}/signup" target="_blank" rel="noopener">Make one</a>, then sign in here.""" }
        ?: "No account? Make one in the game client's login screen, then sign in here."

    fun signIn(ex: HttpExchange, o: String, p: OAuth.Pending, problem: String? = null, status: Int = 200) = send(ex, status, o, "Sign in", """
<h1>Sign in</h1>
<p><b class="who">${app(p)}</b> wants to play your characters. Sign in with your ${esc(name())} account to let it.</p>
${unverified(p)}
${error(problem)}
<form method="post" action="${action(p)}">${hidden(p)}<input type="hidden" name="action" value="signin">
<label for="username">Username</label>
<input id="username" name="username" maxlength="12" autocomplete="username" autocapitalize="none" autocorrect="off" spellcheck="false" required autofocus>
<label for="password">Password</label>
<input id="password" name="password" type="password" maxlength="64" autocomplete="current-password" required>
<button class="btn" type="submit">Sign in</button>
</form>
<p class="dim">${signup(o)}</p>
<p class="dim">Your password stays here: the app never sees it.</p>""")

    fun code(ex: HttpExchange, o: String, p: OAuth.Pending, problem: String? = null, status: Int = 200) = send(ex, status, o, "Two-factor code", """
<h1>Two-factor code</h1>
<p>Enter the code from your authenticator app for <b class="who">${esc(p.codeFor ?: "")}</b>, or one of your recovery codes.</p>
${error(problem)}
<form method="post" action="${action(p)}">${hidden(p)}<input type="hidden" name="action" value="code">
<label for="code">Code</label>
<input id="code" name="code" maxlength="16" autocomplete="one-time-code" inputmode="text" autocapitalize="none" spellcheck="false" required autofocus>
<button class="btn" type="submit">Continue</button>
</form>${OAuth.website(o)?.let { """
<p class="dim">Lost both? <a href="${esc(it)}/forgot" target="_blank" rel="noopener">Reset your password</a> by email.</p>""" } ?: ""}""")

    fun consent(ex: HttpExchange, o: String, p: OAuth.Pending) {
        val account = p.account ?: ""
        val code = p.device?.let { "<p>Check this is the code your terminal shows:<span class=\"code\">" + esc(it.userCode.take(4) + "-" + it.userCode.drop(4)) + "</span>" +
            "It was started from <b class=\"who\">" + esc(it.address ?: "an unknown address") + "</b>" + (it.machine?.let { m -> " by a machine named " + esc(m) } ?: "") +
            ". If you did not start this yourself, deny it.</p>" } ?: ""
        val back = destination(p)?.let { "<p class=\"dim\">Allowing returns you to " + esc(it) + ".</p>" } ?: ""
        // the two kinds of grant (McpTokens.Grant): what each may do, said as plainly as the person will read it
        val machine = p.kind == McpTokens.Grant.MANAGER
        val title = if (machine) "Let this machine run your agents and be your co-pilot?" else "Let ${p.client.name} play your characters?"
        val heading = if (machine) esc(title) else "Let ${app(p)} play your characters?"
        val can = if (machine) """<li>Run your agents and be your co-pilot.</li>
<li>Start agents on this machine: each plays only characters it makes, or one you hand it (/agents give in the game).</li>
<li>Play your own character only when you ask for a co-pilot (/copilot &lt;task&gt; in the game), until that session ends.</li>"""
            else """<li>Play your own characters as you could at the game client (walk, fight, skill, bank, trade, chat), ${Characters.aiAtMost()} at once.</li>
<li>Make new characters on your account.</li>"""
        val cannot = if (machine) "<li>Play your own characters at any other time, or log them in.</li>" else "<li>Play the characters of your agents.</li>"
        send(ex, 200, o, title, """
<h1>$heading</h1>
<p>Signed in as <b class="who">${esc(account)}</b>.</p>
${unverified(p)}
$code
<h2>It can</h2>
<ul>$can</ul>
<h2>It cannot</h2>
<ul>$cannot<li>See or change your password, or delete a character.</li><li>Reach anyone else's account.</li></ul>
$back
<p class="dim">Revoke it any time on <a href="/connect#manage">Connect your AI</a>; changing your password revokes it too.</p>
<form method="post" action="${action(p)}">${hidden(p)}
<div class="row"><button class="btn" type="submit" name="action" value="allow">Allow</button>
<button class="btn quiet" type="submit" name="action" value="deny">Deny</button></div>
</form>""")
    }

    fun deviceDone(ex: HttpExchange, o: String, p: OAuth.Pending, allowed: Boolean) = send(ex, 200, o, if (allowed) "Signed in" else "Denied",
        if (allowed) """<h1>You're signed in</h1><p><b class="who">${esc(p.client.name)}</b> can ${if (p.kind == McpTokens.Grant.MANAGER) "run your agents and be your co-pilot" else "play your characters"} now. Go back to your terminal: it carries on by itself.</p>
<p class="dim">Revoke it any time on <a href="/connect#manage">Connect your AI</a>.</p>"""
        else """<h1>Denied</h1><p>${esc(p.client.name)} was not let in. You can close this page.</p>""")

    fun enterCode(ex: HttpExchange, o: String, given: String, problem: String?, status: Int = 200) = send(ex, status, o, "Connect a device", """
<h1>Connect your agent</h1>
<p>Type the code your agent shows in its terminal.</p>
${error(problem)}
<form method="post" action="/device">
<label for="user_code">Code</label>
<input id="user_code" name="user_code" value="${esc(given)}" maxlength="12" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="BCDF-GHJK" required autofocus>
<button class="btn" type="submit">Continue</button>
</form>
<p class="dim">Only enter a code you started yourself: whoever made it gets to play your characters.</p>""")

    fun problem(ex: HttpExchange, o: String, title: String, text: String, status: Int = 400) = send(ex, status, o, title, """<h1>${esc(title)}</h1><p>$text</p>""")
}
