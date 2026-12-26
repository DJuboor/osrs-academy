package platform.live

import core.game.world.GameWorld
import core.net.registry.AccountRegister
import core.net.registry.RegistryResponse
import core.ServerConstants
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.accounts.AccountAgents
import platform.accounts.AccountEmail
import platform.accounts.Characters
import platform.accounts.Computers
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.OAuth
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.agent.Agents
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The website's Account, Forgot and Reset pages (POST /api/account/<action>, JSON, the website's token as for
 * [Signup]: never a public route, and the `address` is the visitor's as the website's proxy saw it):
 * - login {name, password}: {name, email, verified}.
 * - email {name, password, email}: sets, changes or ("") deletes the address.
 * - password {name, password, new_password}: the create window's password rule, the authenticator's hashing.
 * - forgot {account}: an account name, or an address (every account that carries it). Always {ok}: whether the account
 *   exists or has an address is never said, and neither path hashes a password.
 * - link {token}: whose live reset link it is, unused. reset {token, password}: uses it. confirm {token}: the address
 *   is its owner's.
 * The world sends no mail: an answer's `mail` lists what the website is to send ({to, kind, name, token?}; kinds reset,
 * confirm, changed, removed, password) and the website keeps that list from the visitor.
 * A new password, by reset or change, goes through the authenticator's updatePassword, which ends every Remember-me
 * token and every token the player gave an AI; the account's live links end and its session is closed in every world of
 * the group ([Moderation.signOut]).
 * Limits: wrong passwords count with the game's logins ([LoginGuard.wrong], by address); [asks] reset requests an
 * address and [asksNet] its network (/24, /48) an hour (429), never a cap on everyone: 60 addresses used up the one there
 * was and closed resets for every player; [perAccount] an account (as its name is keyed, so "Foo Bar" and "foo_bar" are
 * one) or email an hour (silently: the answer stays the same);
 * [guesses] wrong links an address; [changes] address changes an account; [confirms] confirmations an account and
 * [confirmsNet] an address a day, so nobody has the site mail strangers. Only a confirmation goes to an address its
 * owner has not proven: the notices (changed, removed, password) and resets go to a confirmed one only.
 *
 * Two-factor ([TwoFactor]), any account's to turn on: while it is on, whatever here takes the password takes a `code`
 * after it too (401 "code": none was given; "code_wrong"; 429 "code_wait"), and only once the password was right.
 * - login {name, password, code?, computer?, device?}: no code on a computer that gave one: the website keeps the
 *   `computer` it is answered with in a cookie of its own ([Computers]).
 * - security {name, session, computer?}: whether it is on, the recovery codes left, when it goes by itself, and every
 *   computer the account is remembered on.
 * - totp_begin {name, password}: the key and its address, once. totp_confirm {name, session, code}: the app's first code
 *   turns it on: the recovery codes, once. totp_off {name, password, code}. totp_keep {name, session}: it no longer goes
 *   by itself.
 * - computer_remove {name, session, id}, and signout_all {name, session}: every computer, website sign-in and game
 *   session but this one. Turning it on ends none of them: they signed in already, as a connected AI did.
 * - reset {token, password, lost: "yes"}: the app and the recovery codes are lost: two-factor goes [TwoFactor.OFF_MS]
 *   later, and the address is told. Staff's goes by the host's operator only.
 *
 * The account's characters (platform.accounts.Characters), each with the account's password:
 * - characters {name, password}: {characters: [{character, world, combat, total, online, driver}], worlds, limits}.
 * - create {name, password, world, character}: a new character on that world (20 an account, 5 new a day).
 * - attach {name, password, character, character_password, character_code?}: an existing name joins the account, its
 *   password once, and its code where it has two-factor on. agent_give takes the account's `code`, with the session too.
 * - delete_character {name, password, character, confirm}: `character` is name@world, `confirm` its name typed again;
 *   it must be logged out. Its save, its hiscores row and its record go on its world now; a name left on no world goes
 *   too (its login, tokens and email), unless it is the account's own.
 * - delete {name, password, confirm}: `confirm` the account's name; every character is deleted as above, then the login.
 * - drop {name, world}: the account home asks the world a character is on to delete it there (the website never does).
 * The website's sign-in: login's answer carries a `session` (WebSessions), which characters, create and me {name,
 * session} take in place of the password; logout {session} ends it. Delete, attach, the email and a new password take
 * the password: a session alone must not set the address a reset goes to.
 */
object Account {
    @Volatile var asks = Guesses(5, Int.MAX_VALUE, 3_600_000L)
    @Volatile var asksNet = Guesses(20, Int.MAX_VALUE, 3_600_000L)
    @Volatile var perAccount = Guesses(3, Int.MAX_VALUE, 3_600_000L)
    @Volatile var guesses = Guesses(10, Int.MAX_VALUE, 600_000L)
    @Volatile var changes = Guesses(5, Int.MAX_VALUE, 3_600_000L)
    @Volatile var confirms = Guesses(3, Int.MAX_VALUE, 86_400_000L)
    @Volatile var confirmsNet = Guesses(5, Int.MAX_VALUE, 86_400_000L)

    private val LIMIT = 429 to mapOf<String, Any?>("error" to "limit")
    private val CLOSED = 503 to mapOf<String, Any?>("error" to "closed")
    private val BAD_LINK = 400 to mapOf<String, Any?>("error" to "link")

    /** A code's refusal, as the pages name it ([what]: "code", or "character_code" for a joining character's). */
    private fun codeRefusal(answer: TwoFactor.Answer, what: String = "code"): Pair<Int, Map<String, Any?>>? = when (answer) {
        TwoFactor.Answer.OK -> null
        TwoFactor.Answer.ASK -> 401 to mapOf("error" to what)
        TwoFactor.Answer.WAIT -> 429 to mapOf("error" to "code_wait")
        else -> 401 to mapOf("error" to "${what}_wrong")
    }

    /** Null when [code] is the one [name] owes, or it owes none; else the refusal. */
    private fun coded(name: String, code: String, address: String, what: String = "code"): Pair<Int, Map<String, Any?>>? =
        TwoFactor.guard(name)?.let { codeRefusal(TwoFactor.answer(it, code, address), what) }

    /** The account as its Account page shows it; a banned one says its ban's reason and end (the game's login says only
     *  "banned" and sends the player here: 530's login answer is one byte). */
    private fun view(name: String, held: AccountEmail.Held? = AccountEmail.of(name)): Map<String, Any?> =
        mapOf("ok" to true, "name" to name, "email" to (held?.email ?: ""), "verified" to ((held?.verifiedAt ?: 0L) > 0L)) +
            (Moderation.banOf(name)?.let { mapOf("ban" to it) } ?: emptyMap())

    private fun mail(to: String, kind: String, name: String, token: String? = null): Map<String, Any?> =
        mapOf("to" to to, "kind" to kind, "name" to name) + (token?.let { mapOf("token" to it) } ?: emptyMap())

    /** The account [raw] names when [password] is its password and [code] the one it owes; else the refusal. */
    private fun owner(raw: String, password: String, code: String, address: String): Pair<String?, Pair<Int, Map<String, Any?>>> {
        val (n, no) = password(raw, password, address)
        if (n == null) return null to no
        return coded(n, code, address)?.let { null to it } ?: (n to no)
    }

    /** The account [raw] names when [password] is its password; else the refusal. */
    internal fun password(raw: String, password: String, address: String): Pair<String?, Pair<Int, Map<String, Any?>>> {
        if (LoginGuard.wrong.blocked(address)) return null to LIMIT
        val n = Signup.name(raw)
        if (!LoginGuard.mayTry(n, address)) return null to LIMIT // its guesses are counted with the game's logins, by account too
        if (AccountRegister.invalidUsername(n) || !GameWorld.authenticator.checkPassword(n, password)) {
            LoginGuard.wrong.wrong(address)
            return null to (401 to mapOf("error" to "login"))
        }
        // as at the game's login: a joined name opens with its account's sign-in, not with a password of its own
        if (Characters.owner(n) != n) return null to refused("$n is a character of an account: sign in as that account")
        LoginGuard.succeeded(n, address)
        return n to (200 to emptyMap())
    }

    private fun passwordProblem(name: String, password: String): Pair<Int, Map<String, Any?>>? = when (AccountRegister.passwordProblem(name, password)) {
        null -> null
        RegistryResponse.INVALID_PASS_LENGTH -> 400 to mapOf("error" to "password_length")
        RegistryResponse.PASS_SIMILAR_TO_USER -> 400 to mapOf("error" to "password_name")
        else -> 400 to mapOf("error" to "password")
    }

    fun login(raw: String, password: String, address: String, code: String = "", computer: String = "", device: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = password(raw, password, address)
        // staff who must turn two-factor on do so here, so this sign-in is theirs without it
        val step = n?.let { TwoFactor.signIn(it, code, computer, device, address) }
        if (step != null && step.answer != TwoFactor.Answer.STAFF) codeRefusal(step.answer)?.let { return it }
        // the website's sign-in: a session it keeps in an HttpOnly cookie for the everyday actions (WebSessions)
        // a banned address says so on the sign-in too: the game's login sends its player here to read why
        val held = if (n != null && Moderation.banOf(n) == null) Moderation.addressBanOf(address) else null
        return if (n == null) no else 200 to view(n) + (held?.let { mapOf("ban" to it) } ?: emptyMap()) + (WebSessions.issue(n)?.let { if (step?.coded == true && step.login == n) TwoFactor.pass(it, n); mapOf("session" to it) } ?: emptyMap()) +
            (step?.computer?.let { mapOf("computer" to it) } ?: emptyMap())
    }

    /** The account [raw] names, by its [password], or without one by the website's [session] for it. */
    private fun signedIn(raw: String, password: String, session: String, address: String): Pair<String?, Pair<Int, Map<String, Any?>>> {
        if (password.isNotEmpty() || session.isEmpty()) return owner(raw, password, "", address)
        if (guesses.blocked(address)) return null to LIMIT
        val n = WebSessions.account(session)
        if (n == null || n != Signup.name(raw)) { guesses.wrong(address); return null to (401 to mapOf("error" to "session")) }
        return n to (200 to emptyMap())
    }

    fun me(raw: String, session: String, address: String): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, "", session, address)
        return if (n == null) no else 200 to view(n)
    }

    /** Whether a confirmation may be mailed for [name], asked from [address] ([confirms], [confirmsNet]). */
    fun mayConfirm(name: String, address: String) = !confirms.blocked(Signup.name(name)) && !confirmsNet.blocked(address)

    /** Gives [name] the address [email] and says what it needs mailed: its confirmation, counted against [address]. */
    fun first(name: String, email: String, address: String, now: Long = System.currentTimeMillis()): List<Map<String, Any?>> {
        AccountEmail.set(name, email, now)
        confirms.wrong(Signup.name(name)); confirmsNet.wrong(address)
        return listOfNotNull(AccountEmail.link(name, AccountEmail.CONFIRM, email, AccountEmail.CONFIRM_MS, now)?.let { mail(email, "confirm", name, it) })
    }

    fun setEmail(raw: String, password: String, wanted: String, address: String, now: Long = System.currentTimeMillis(), code: String = ""): Pair<Int, Map<String, Any?>> {
        val email = wanted.trim().lowercase()
        if (email.isNotEmpty() && !AccountEmail.valid(email)) return 400 to mapOf("error" to "email")
        val (n, no) = owner(raw, password, code, address)
        if (n == null) return no
        if (!AccountEmail.on()) return CLOSED
        val old = AccountEmail.of(n)
        if (email == (old?.email ?: "")) return 200 to view(n, old)
        if (changes.blocked(n) || (email.isNotEmpty() && !mayConfirm(n, address))) return LIMIT
        changes.wrong(n)
        val mails = if (email.isEmpty()) { AccountEmail.set(n, "", now); emptyList() } else first(n, email, address, now)
        // the address it had is told, if its owner proved it, so a change its owner did not make is seen
        return 200 to view(n) + ("mail" to mails + listOfNotNull(proven(old)?.let { mail(it.email, if (email.isEmpty()) "removed" else "changed", n) }))
    }

    /** [held] if its owner proved it: the only address a notice goes to. */
    private fun proven(held: AccountEmail.Held?) = held?.takeIf { it.verifiedAt > 0L }

    /** [name]'s password is now [password]: its tokens, its reset links and its sessions end, and its address is told. */
    private fun changed(name: String, password: String): List<Map<String, Any?>> {
        GameWorld.authenticator.updatePassword(name, password)
        WebSessions.endAll(name)
        // whoever gave wrong codes with the old password no longer holds its owner's up; staff wait them out, or ask the operator
        if (!Staff.isStaff(name)) TwoFactor.forgive(name)
        AccountEmail.unlink(name, AccountEmail.RESET)
        Moderation.signOut(name, "password changed")
        return listOfNotNull(proven(AccountEmail.of(name))?.let { mail(it.email, "password", name) })
    }

    fun setPassword(raw: String, password: String, new: String, address: String, code: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = password(raw, password, address)
        if (n == null) return no
        passwordProblem(n, new)?.let { return it }   // before the code, which works once
        coded(n, code, address)?.let { return it }
        return 200 to mapOf("ok" to true, "name" to n, "mail" to changed(n, new))
    }

    fun forgot(raw: String, address: String, now: Long = System.currentTimeMillis()): Pair<Int, Map<String, Any?>> {
        if (!AccountEmail.on()) return CLOSED
        val net = LoginGuard.net(address, 24, 48) // the network it is in: an IPv4 address's /24, an IPv6 one's /48
        if (asks.blocked(address) || asksNet.blocked(net)) return LIMIT
        asks.wrong(address); asksNet.wrong(net)
        val who = raw.trim().lowercase().take(254)
        val key = if ('@' in who) who else Signup.name(who)
        val quiet = perAccount.blocked(key)
        perAccount.wrong(key)
        val names = (if ('@' in who) AccountEmail.accounts(who) else listOf(Signup.name(who))).map(Characters::owner).distinct() // a joined name's is its account's
        val mails = names.mapNotNull { n -> if (quiet) { AccountEmail.unlink(n, AccountEmail.RESET); null } else resetMail(n, now) }
        return 200 to mapOf("ok" to true, "mail" to mails)
    }

    /**
     * A new reset link for [n], as the mail to send to its confirmed address (a player's own request above, or staff's
     * for them at the portal: Staff). Null for an account without a confirmed address, which ends its (no) links too: a
     * read and a write either way. Never to an address its owner has not confirmed, or a signup could have the site mail
     * anyone.
     */
    internal fun resetMail(n: String, now: Long = System.currentTimeMillis()): Map<String, Any?>? {
        val held = AccountEmail.of(n)
        if (held == null || held.verifiedAt <= 0L) { AccountEmail.unlink(n, AccountEmail.RESET); return null }
        return AccountEmail.link(n, AccountEmail.RESET, held.email, AccountEmail.RESET_MS, now)?.let { mail(held.email, "reset", n, it) }
    }

    /** Whose live link [token] is; a wrong one counts against [address]. */
    private fun live(token: String, kind: String, address: String, now: Long): AccountEmail.Link? =
        AccountEmail.peek(token, kind, now).also { if (it == null) guesses.wrong(address) }

    fun link(token: String, address: String, now: Long = System.currentTimeMillis()): Pair<Int, Map<String, Any?>> {
        if (guesses.blocked(address)) return LIMIT
        val l = live(token, AccountEmail.RESET, address, now) ?: return BAD_LINK
        return 200 to mapOf("ok" to true, "name" to l.account) + if (TwoFactor.on(l.account)) mapOf("twofactor" to true, "lost" to mayLose(l.account)) else emptyMap()
    }

    /** Whether a mailed reset may ask for [name]'s two-factor to go: it is on, and not staff's. */
    private fun mayLose(name: String) = TwoFactor.on(name) && !Staff.isStaff(name)

    fun reset(token: String, password: String, address: String, now: Long = System.currentTimeMillis(), lost: Boolean = false): Pair<Int, Map<String, Any?>> {
        if (guesses.blocked(address)) return LIMIT
        val l = live(token, AccountEmail.RESET, address, now) ?: return BAD_LINK
        passwordProblem(l.account, password)?.let { return it }   // a refused password leaves the link to try again with
        AccountEmail.take(token, AccountEmail.RESET, now) ?: return BAD_LINK
        AccountEmail.proven(l.account, l.email, now)
        // the app and the codes are lost: the address proves who asks, and the wait lets its owner see the mail and stop it
        val off = if (lost && mayLose(l.account)) TwoFactor.offAt(l.account) ?: (now + TwoFactor.OFF_MS).also { TwoFactor.turnOffAt(l.account, it) } else null
        return 200 to mapOf("ok" to true, "name" to l.account) + (if (TwoFactor.on(l.account)) mapOf("twofactor" to true, "off" to off) else emptyMap()) +
            mapOf("mail" to changed(l.account, password) + listOfNotNull(off?.let { mail(l.email, "totp_lost", l.account) + ("when" to it) }))
    }

    fun confirm(token: String, address: String, now: Long = System.currentTimeMillis()): Pair<Int, Map<String, Any?>> {
        if (guesses.blocked(address)) return LIMIT
        live(token, AccountEmail.CONFIRM, address, now) ?: return BAD_LINK
        val l = AccountEmail.take(token, AccountEmail.CONFIRM, now) ?: return BAD_LINK
        AccountEmail.proven(l.account, l.email, now)
        return 200 to mapOf("ok" to true, "name" to l.account)
    }

    private fun refused(why: String) = 409 to mapOf<String, Any?>("error" to "refused", "why" to why)
    private fun same(typed: String, name: String) = Signup.name(typed) == Signup.name(name)

    fun characters(raw: String, password: String, address: String, session: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, password, session, address)
        if (n == null) return no
        return 200 to mapOf("ok" to true, "name" to n, "characters" to Characters.view(n),
            "worlds" to Characters.worlds().map { mapOf("world" to Characters.worldKey(it), "number" to it.number, "name" to it.name) },
            "limits" to mapOf("characters" to Characters.MAX, "perDay" to Characters.PER_DAY, "aiAtOnce" to Characters.AI_MAX))
    }

    // ---- two-factor and the computers the account is remembered on ----

    /** What the Account page shows of [n]'s sign-in; [computer] is this browser's token. */
    private fun security(n: String, computer: String): Map<String, Any?> {
        val on = TwoFactor.on(n)
        return mapOf("ok" to true, "name" to n, "on" to on, "recovery" to if (on) TwoFactor.left(n) else null, "off" to if (on) TwoFactor.offAt(n) else null,
            "must" to Staff.mustTurnOn(n), "account" to Characters.owner(n).takeIf { it != n }, "computers" to Computers.list(n, computer))
    }

    fun security(raw: String, session: String, computer: String, address: String, change: (String) -> Unit = {}): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, "", session, address)
        if (n == null) return no
        change(n)
        return 200 to security(n, computer)
    }

    fun beginTwoFactor(raw: String, password: String, address: String): Pair<Int, Map<String, Any?>> {
        val (n, no) = password(raw, password, address)
        if (n == null) return no
        keyed(n)?.let { return it }
        val (secret, uri) = TwoFactor.begin(n, OAuth.name()) ?: return refused("two-factor is on already")
        return 200 to mapOf("ok" to true, "secret" to secret, "uri" to uri)
    }

    /** Staff whose second step is a passkey turn codes on where it is asked for: here the password alone would get past it. */
    private fun keyed(n: String) = if (Staff.keyed(n)) refused("$n has a passkey: turn codes on in the staff portal, under Security") else null

    /** The app's first code, from the browser that holds [session] and the token [computer]: it has given one now. */
    fun confirmTwoFactor(raw: String, session: String, code: String, computer: String, device: String, address: String): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, "", session, address)
        if (n == null) return no
        if (TwoFactor.on(n)) return refused("two-factor is on already")
        keyed(n)?.let { return it }
        val c = TwoFactor.counted(n, address) { TwoFactor.confirm(n, code) }
        val codes = c.got ?: return codeRefusal(if (c.wait) TwoFactor.Answer.WAIT else TwoFactor.Answer.WRONG)!!
        TwoFactor.pass(session, n)
        val kept = Computers.keep(n, computer, device) ?: computer
        return 200 to security(n, kept) + mapOf("codes" to codes, "computer" to kept, "mail" to listOfNotNull(proven(AccountEmail.of(n))?.let { mail(it.email, "totp_on", n) }))
    }

    fun dropTwoFactor(raw: String, password: String, code: String, computer: String, address: String): Pair<Int, Map<String, Any?>> {
        val (n, no) = password(raw, password, address)
        if (n == null) return no
        if (!TwoFactor.on(n)) return refused("two-factor is not on")
        if (Staff.required() && Staff.isStaff(n)) return refused("staff accounts must have two-factor on")
        codeRefusal(TwoFactor.answer(n, code, address))?.let { return it }
        TwoFactor.off(n)
        return 200 to security(n, computer) + ("mail" to listOfNotNull(proven(AccountEmail.of(n))?.let { mail(it.email, "totp_off", n) }))
    }

    /** Signs [n] out everywhere but the browser that holds [session] and [computer]. Its connected AIs stay, and the
     *  characters they are playing. */
    private fun signOutElsewhere(n: String, session: String, computer: String) {
        LoginTokens.revokeAll(n); Computers.removeAll(n, computer); WebSessions.endAll(n, session)
        Characters.view(n).filter { it["driver"] == "you" }.map { it["name"].toString() }.distinct().forEach { Moderation.signOut(it, "signed out everywhere") }
    }

    /** The account's agents with their characters and the person's own, after [change] (null when it went, else why not). */
    fun agents(raw: String, password: String, address: String, session: String, code: String? = null, change: (String) -> String?): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, password, session, address)
        if (n == null) return no
        if (code != null) coded(n, code, address)?.let { return it }
        change(n)?.let { return refused(it) }
        return 200 to mapOf("ok" to true, "agents" to AccountAgents.view(n), "own" to AccountAgents.playerCharacters(n))
    }

    fun createCharacter(raw: String, password: String, world: String, character: String, address: String, session: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = signedIn(raw, password, session, address)
        if (n == null) return no
        val id = Characters.worldId(world) ?: return refused("no world named $world")
        return try { val c = Characters.create(n, id, character, address); 201 to mapOf("ok" to true, "character" to Characters.full(c)) }
            catch (e: Characters.Refused) { refused(e.message ?: "refused") }
    }

    fun attach(raw: String, password: String, character: String, characterPassword: String, address: String, code: String = "", characterCode: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = password(raw, password, address)
        if (n == null) return no
        val (other, wrong) = password(character, characterPassword, address)
        // the account's code before a word on the other name's; each works once, so a missing one is asked for before either is taken
        if (TwoFactor.guard(n) != null && code.isBlank()) return codeRefusal(TwoFactor.Answer.ASK)!!
        if (other == null) return wrong
        if (TwoFactor.guard(other) != null && characterCode.isBlank()) return codeRefusal(TwoFactor.Answer.ASK, "character_code")!!
        coded(n, code, address)?.let { return it }
        coded(other, characterCode, address, "character_code")?.let { return it }
        // owning characters is not an AI token: a staff account may own them and be added too
        return McpTokens.link(n, other)?.let { refused(it) } ?: (200 to mapOf("ok" to true, "characters" to Characters.view(n)))
    }

    /** [name]'s character on this world goes: its save, its hiscores row, its record. Null when done, else why not. */
    fun dropHere(name: String): String? {
        val k = Signup.name(name)
        val inWorld = try { Agents.onGame { Repository.getPlayerByName(k) != null }.get(10, TimeUnit.SECONDS) } catch (e: Exception) { true }
        if (inWorld) return "$k is in the world: log it out first"
        val dir = File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players")
        File(dir, "$k.json").delete(); File(dir, "$k.json.bak").delete() // the save and the one generation the saver keeps
        Hiscores.forget(k)
        content.system.groupironman.GroupIronman.forget(k) // its name, free for another, joins no group by it
        // its offers, kill logs, milestones and play logs here go too (the login and its uid stay until its last world)
        Erasure.forget(k, try { GameWorld.authenticator.storageProvider.getAccountInfo(k).uid } catch (e: Exception) { null })
        Characters.remove(k, Characters.here())
        return null
    }

    /** [name]@[world] goes, on its world: here, or asked of that world. Null when done, else why not. */
    private fun drop(name: String, world: Int): String? {
        val full = "$name@${Characters.worldName(world)}"
        if (Characters.onlineIn(name) == world) return "$full is logged in: log it out first"
        if (world == Characters.here()) return dropHere(name)
        val token = Signup.token() ?: return "closed"
        val (status, text) = Characters.forward(world, "/api/account/drop", JSONValue.toJSONString(mapOf("name" to name, "world" to world)), mapOf(Signup.HEADER to token))
            ?: return "${Characters.worldName(world)} is not reachable from here"
        if (status == 200) Characters.remove(name, world) // the world did (one database); said here too, so the list never lags
        return if (status == 200) null else ((JSONValue.parse(text) as? Map<*, *>)?.get("why")?.toString() ?: "${Characters.worldName(world)} refused ($status)")
    }

    /** A name on no world any more: its login, tokens, links and email go. */
    private fun dropLogin(name: String) {
        LoginTokens.revokeAll(name); McpTokens.revokeAll(name); McpTokens.forget(name); WebSessions.endAll(name); TwoFactor.reset(name)
        AccountEmail.set(name, ""); AccountEmail.unlink(name)
        val store = GameWorld.authenticator.storageProvider
        if (store.checkUsernameTaken(name)) store.remove(store.getAccountInfo(name))
        try { NewAccounts.forget(name) } catch (_: Exception) {} // a login never played has no character for Erasure to forget
    }

    fun deleteCharacter(raw: String, password: String, character: String, confirm: String, address: String, code: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = owner(raw, password, code, address)
        if (n == null) return no
        val (name, world) = try { Characters.resolve(n, character) } catch (e: Characters.Refused) { return refused(e.message ?: "refused") }
        if (!same(confirm, name)) return 400 to mapOf("error" to "confirm")
        if (Characters.of(n).none { it.name == name && it.world == world }) return refused("$name has no character on ${Characters.worldName(world)}")
        drop(name, world)?.let { return refused(it) }
        // a name of the account's left on no world goes whole; the account's own name stays its login
        if (name != n && Characters.worldsOf(name).isEmpty()) dropLogin(name)
        return 200 to mapOf("ok" to true, "deleted" to "$name@${Characters.worldName(world)}", "characters" to Characters.view(n))
    }

    fun deleteAccount(raw: String, password: String, confirm: String, address: String, code: String = ""): Pair<Int, Map<String, Any?>> {
        val (n, no) = owner(raw, password, code, address)
        if (n == null) return no
        if (!same(confirm, n)) return 400 to mapOf("error" to "confirm")
        return erase(n)
    }

    /** The account [n] goes whole: every character on its world, then its names' logins and its own. Its owner's own
     *  request above, or an owner's at the staff portal on the player's request (Staff). Never on the game thread. */
    internal fun erase(n: String): Pair<Int, Map<String, Any?>> {
        val all = Characters.of(n)
        all.firstOrNull { Characters.onlineIn(it.name) == it.world }?.let { return refused("${Characters.full(it)} is logged in: log it out first") }
        for (c in all) drop(c.name, c.world)?.let { return refused(it) }
        (Characters.names(n) - n).forEach(::dropLogin)
        dropLogin(n)
        return 200 to mapOf("ok" to true, "deleted" to n)
    }

    /** The website's [action] with its fields [b], for the visitor at [address]. */
    internal fun act(action: String, b: Map<*, *>, address: String): Pair<Int, Map<String, Any?>> {
        fun s(key: String) = b[key]?.toString() ?: ""
        return when (action) {
            "login" -> login(s("name"), s("password"), address, s("code"), s("computer"), s("device"))
            "email" -> setEmail(s("name"), s("password"), s("email"), address, code = s("code"))
            "me" -> me(s("name"), s("session"), address)
            "logout" -> { WebSessions.end(s("session")); 200 to mapOf("ok" to true) }
            "password" -> setPassword(s("name"), s("password"), s("new_password"), address, s("code"))
            "forgot" -> forgot(s("account"), address)
            "link" -> link(s("token"), address)
            "reset" -> reset(s("token"), s("password"), address, lost = s("lost") == "yes")
            "confirm" -> confirm(s("token"), address)
            "characters" -> characters(s("name"), s("password"), address, s("session"))
            "create" -> createCharacter(s("name"), s("password"), s("world"), s("character"), address, s("session"))
            "attach" -> attach(s("name"), s("password"), s("character"), s("character_password"), address, s("code"), s("character_code"))
            "security" -> security(s("name"), s("session"), s("computer"), address)
            "totp_begin" -> beginTwoFactor(s("name"), s("password"), address)
            "totp_confirm" -> confirmTwoFactor(s("name"), s("session"), s("code"), s("computer"), s("device"), address)
            "totp_off" -> dropTwoFactor(s("name"), s("password"), s("code"), s("computer"), address)
            "totp_keep" -> security(s("name"), s("session"), s("computer"), address) { TwoFactor.turnOffAt(it, null) }
            "computer_remove" -> security(s("name"), s("session"), s("computer"), address) { Computers.remove(it, s("id")) }
            "signout_all" -> security(s("name"), s("session"), s("computer"), address) { signOutElsewhere(it, s("session"), s("computer")) }
            "agents" -> agents(s("name"), s("password"), address, s("session")) { _ -> null }
            "agent_give" -> agents(s("name"), s("password"), address, s("session"), s("code")) { n -> AccountAgents.give(n, s("character"), s("agent")) }
            "agent_take" -> agents(s("name"), s("password"), address, s("session")) { n -> AccountAgents.take(n, s("character")) }
            "delete_character" -> deleteCharacter(s("name"), s("password"), s("character"), s("confirm"), address, s("code"))
            "delete" -> deleteAccount(s("name"), s("password"), s("confirm"), address, s("code"))
            "drop" -> if ((b["world"] as? Number)?.toInt() != Characters.here()) refused("not this world")
                      else dropHere(s("name"))?.let { refused(it) } ?: (200 to mapOf("ok" to true))
            else -> 404 to mapOf("error" to "not found")
        }
    }

    fun register() {
        Signup.guarded("/api/account") { ex ->
            if (ex.requestMethod != "POST") return@guarded 404 to mapOf("error" to "not found")
            val b = Signup.body(ex)
            act(ex.requestURI.path.removePrefix("/api/account/"), b, Signup.address(b["address"]))
        }
    }
}
