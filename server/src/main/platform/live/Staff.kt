package platform.live

import content.minigame.castlewars.CastleWarsGame
import content.minigame.dungeoneering.Dungeon
import content.minigame.fistofguthix.FogMatch
import content.minigame.soulwars.SoulWarsGame
import content.minigame.stealingcreation.StealingCreationGame
import core.ServerConstants
import core.auth.Auth
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.system.command.CommandMapping
import core.game.world.GameWorld
import core.game.world.repository.Repository
import platform.accounts.AccountEmail
import platform.accounts.Characters
import platform.accounts.LoginGuard
import platform.accounts.LoginLock
import platform.accounts.Passkeys
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.agent.Agents
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * The staff portal's side in the world (the website's /admin): POST /api/staff/<action>, for the website alone
 * (its signup token, as [Account]), with the visitor's `session` (the website's sign-in, [WebSessions]) and `address`.
 * The world reads whose session it is and that account's role on every call, never the website's word for either:
 * - owner: the config's world.owners ([WorldPreset.listed]) or an account an owner granted it here ([WorldPreset.granted]);
 * - administrator and moderator: the account's rights (members.rights), as in the game.
 * A player, a banned account or an ended session is refused. What each role may is [MAY]; a moderator's and an
 * administrator's limits inside an action are [Moderation]'s own (a moderator's ban at most 7 days, none on staff).
 * Every change goes in the moderation log ([Moderation.LOG]) with who, what, to whom, why, when and on which world:
 * the portal's audit log, the same one the game's ::mute and `just mod` write. A look at a player's chat is logged too.
 *
 * Accounts: a lookup by name (its characters on every world, whether its email is confirmed, when it was made and last
 * logged in, its mute and ban, its role; logged, and never its password's hash, a token or the address of its email);
 * an administrator has a reset link mailed to its confirmed address ([Account.resetMail]: the player's own recovery
 * path, so staff never set or see a password); an owner deletes it on the player's request ([Account.erase]: the
 * player's own delete path) with its name typed again and the request as the reason.
 *
 * A second step ([guarded]): an app's codes ([TwoFactor]: begin, then its first code), or a passkey ([Passkeys]). A staff
 * account adds either in Security; with one, a sign-in gives a code (or a recovery code) or uses a passkey before
 * anything else is answered. An owner or an administrator must have one while any other staff account exists, and an
 * owner has one before making a second person staff, and that person before being made more than a moderator. Wrong
 * codes are counted ([TwoFactor.counted]). The host's operator resets both (`just mod twofactor <name>`), and may
 * require codes of every staff account, moderators too (`just mod twofactor_staff on`, [require]: off unless turned on).
 *
 * A passkey signs in to the website alone ([enter]), in place of the password and a code. One is added within [FRESH_MS]
 * of a sign-in, a code or a passkey, else past one more. The game and an AI's sign-in cannot ask for one: codes guard those.
 *
 * Capacity ([capacity]): before the website asks the host agent (deploy/host/hostagent.py) to list, add, stop, start or
 * remove a world, it asks here: an owner with a second step, the change logged. The agent checks its own token and names.
 */
object Staff {
    val ROLES = listOf("player", "moderator", "administrator", "owner")
    /** An action: the least role it needs and what it does, as the Controls page says it. */
    class Action(val need: Int, val what: String)
    private val OWN = linkedMapOf(
        "me" to Action(1, "Who is signed in, its role and what it may do."),
        "staff" to Action(1, "The owners, administrators and moderators, and who granted what."),
        "visitors" to Action(1, "Who has played the world and who is on it now: people and players' own AIs, the house's characters only counted."),
        "log" to Action(1, "The audit log: every staff action on every world, or those about one player or address."),
        "reports" to Action(1, "The world's Report Abuse queue with what each reported player last said."),
        "dismiss" to Action(1, "Closes the open reports about a player without acting on them."),
        "chat" to Action(1, "A player's last public lines on the world. Looking is logged."),
        "settings" to Action(1, "The world's preset, dials and minigame switches, in force and saved."),
        "mute" to Action(1, "Mutes an account in every world of its group. A moderator: at most 7 days, never staff."),
        "unmute" to Action(1, "Lifts a mute."),
        "ban" to Action(1, "Bans an account and kicks it. A moderator: at most 7 days, never staff."),
        "unban" to Action(1, "Lifts a ban."),
        "kick" to Action(1, "Disconnects a player from the world."),
        "role" to Action(3, "Makes an account a player, moderator, administrator or owner."),
        "preset" to Action(3, "Saves the world's preset, dials and minigame switches for its next start; can restart it with a 60 s warning."),
        "capacity" to Action(3, "Adds a world on the host from a role and a preset; stops, starts or removes (after its backup) one added so. Needs a passkey or two-factor on."),
        "account" to Action(1, "Looks an account up: its characters, email confirmed or not, created, last login, mute, ban, role. Logged."),
        "reset" to Action(2, "Mails a password reset link to the account's confirmed email. Staff never set or see a password."),
        "delete" to Action(3, "Deletes an account on its player's request: every character, its login, tokens and email."),
        "controls" to Action(1, "This list: every staff and developer control and who may use it."),
        "verify" to Action(1, "Gives this sign-in's two-factor code, or a recovery code."),
        "totp_begin" to Action(1, "Starts two-factor for the signed-in account: its secret, shown once. From then every sign-in on a new computer asks for a code."),
        "totp_confirm" to Action(1, "Turns two-factor on with the app's first code: ten recovery codes, shown once."),
        "passkey_begin" to Action(1, "Starts adding a passkey for the signed-in account: within ten minutes of signing in, else past its password, a code or a passkey."),
        "passkey_add" to Action(1, "Keeps the passkey the browser made: it signs in here in place of the password, which alone does not any more."),
        "passkey_remove" to Action(1, "Removes one of the signed-in account's passkeys."))
    /** How long after a sign-in, a code or a passkey one more passkey may be added without another. */
    private const val FRESH_MS = 600_000L
    /** The portal's actions: the Player reports tab's too where world.player_reports is on, and the Players, Bot watch and Gold tabs' where world.staff_tools is. */
    val ACTIONS: Map<String, Action> get() = OWN + (if (ServerConstants.PLAYER_REPORTS) PlayerReports.ACTIONS else emptyMap()) + (if (StaffTools.on) StaffTools.ACTIONS else emptyMap())
    /** The least role each action needs. */
    val MAY get() = ACTIONS.mapValues { need(it.value) }
    /** The least role [a] needs here: an administrator where the staff powers are theirs alone ([AdminOnly]). */
    private fun need(a: Action) = if (AdminOnly.on) maxOf(2, a.need) else a.need
    /** What an owner or administrator who must add a second step is still answered. */
    private val BEFORE = setOf("me", "totp_begin", "totp_confirm", "passkey_begin", "passkey_add")
    /** The actions that read and write only the accounts' database, or wait on the game thread themselves: never run on it. */
    val OFF_TICK = setOf("visitors", "account", "reset", "delete", "controls", "verify", "totp_begin", "totp_confirm", "passkey_begin", "passkey_add", "passkey_remove") + PlayerReports.ACTIONS.keys + StaffTools.ACTIONS.keys
    /** The host agent's operations the Worlds page asks for (deploy/host/hostagent.py). */
    private val CAPACITY = setOf("list", "add", "stop", "start", "remove")
    /** The log's actions that answer a report: one about its player after it was made closes it. */
    val HANDLES = setOf("mute", "ban", "kick", "ipban", "dismiss")

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')
    private fun refused(why: String?): Nothing = throw Moderation.Refused(why ?: "refused")

    /** [account]'s role (an index of [ROLES]): owner above its rights; 0 while it is banned. */
    fun role(account: String): Int {
        val k = key(account)
        val store = Auth.storageProvider
        if (!store.checkUsernameTaken(k)) return 0
        val info = store.getAccountInfo(k)
        if (info.banEndTime > System.currentTimeMillis()) return 0
        return if (WorldPreset.ownerName(k)) 3 else info.rights.coerceIn(0, 2)
    }

    /** Every staff account: the owners (the config's that exist, and the granted) and every account with rights. */
    private fun staffAccounts(): Set<String> =
        (WorldPreset.owners.map(::key).filter { Auth.storageProvider.checkUsernameTaken(it) } + WorldPreset.granted().keys + WorldPreset.staffList().map { key(it["account"].toString()) }).toSet()

    /** Whether [account] has a second step here: its app's codes on, or a passkey. */
    private fun guarded(account: String) = TwoFactor.on(account) || Passkeys.list(account).isNotEmpty()

    /** Whether [account]'s only second step is a passkey: where the website can ask for none (a request with its password,
     *  turning codes on at the Account page), its password does nothing of a staff member's. */
    internal fun keyed(account: String) = !TwoFactor.on(account) && Passkeys.list(account).isNotEmpty()

    /** Every staff account, and each of its characters. */
    internal fun characters(): Set<String> = staffAccounts().flatMap(Characters::names).toSet()
    /** The owners' accounts, and each of their characters. */
    internal fun ownersCharacters(): Set<String> = (WorldPreset.owners.map(::key) + WorldPreset.granted().keys).flatMap(Characters::names).toSet()

    /** A two-factor code of [me] is checked by [check] (null: wrong), within the wrong ones its account and address may give. */
    private fun <T : Any> code(me: String, address: String, check: () -> T?): T {
        val c = TwoFactor.counted(me, address) { check() }
        if (c.wait) refused("Too many wrong codes: wait ten minutes.")
        return c.got ?: refused("That code is not right. Codes change every 30 seconds and each works once: try the next one.")
    }

    // ---- two-factor required of staff ----

    /** The log's action for [require], its latest line the switch: until 1 on, 0 off. */
    private const val REQUIRE = "twofactor_staff"
    const val REQUIRE_MS = 10_000L
    @Volatile private var require: Pair<Long, Boolean> = 0L to false

    /** Whether every staff account must have two-factor on: the moderation log's latest word, read again every [REQUIRE_MS]
     *  so every world of the group follows; the last read while the log cannot be read. */
    fun required(now: Long = System.currentTimeMillis()): Boolean {
        require.let { (at, on) -> if (now - at in 0 until REQUIRE_MS) return on }
        val on = try { Moderation.latest(REQUIRE).values.any { it["until"] == 1L } } catch (e: Exception) { require.second }
        require = now to on
        return on
    }

    /** The switch read again at the next ask. */
    fun forgetRequire() { require = 0L to false }

    /** Whether [login], or a character of its, is an owner or has rights (a ban aside). */
    fun isStaff(login: String): Boolean = GameWorld.authenticator.storageProvider.let { store ->
        Characters.names(Characters.owner(login)).any { n -> WorldPreset.ownerName(n) || (store.checkUsernameTaken(n) && store.getAccountInfo(n).rights > 0) }
    }

    /** The attribute of the crown [crown] shows: a number, which goes along when the world updates (platform.relay.Passage). */
    const val CROWN = "staff:crown"

    /** At [p]'s login, off the tick (Login): with no rank of its own on a staff account's login, it shows a player
     *  moderator's crown (Rights.getChatIcon) and has none of the powers. */
    fun crown(p: Player) {
        if (p.details.rank == Rights.REGULAR_PLAYER && role(Characters.accountOf(p)) > 0) p.setAttribute(CROWN, Rights.PLAYER_MODERATOR.ordinal)
    }

    /** Whether [p] may go to a player by name: its account or its login is staff's, and a person is at the controls. */
    fun mayTeleport(p: Player): Boolean = !AdminOnly.hidden(p) && !p.isArtificial && !platform.agent.Copilot.driven(p.details) &&
        (p.details.rank != Rights.REGULAR_PLAYER || p.getAttribute(CROWN, 0) > 0 && role(Characters.accountOf(p)) > 0)

    /** The games whose way out takes what a player carries, or that no one may join part way. */
    private fun closed(t: Player) = t.getAttribute<Any?>("fc_wave", null) != null || Dungeon.of(t) != null || FogMatch.of(t) != null ||
        StealingCreationGame.of(t) != null || CastleWarsGame.teamOf(t) != null || SoulWarsGame.teamOf(t) != null

    /** [p] to where the player [name] stands, logged; why not, or null. A place that lets nobody teleport out holds all but an administrator. */
    fun teleportTo(p: Player, name: String): String? {
        val t = Repository.getPlayerByName(name.trim())
        if (t == null) {
            val world = try { LoginLock.instance?.worldOf(key(name)) ?: 0 } catch (_: Exception) { 0 }
            return if (world > 0) "That player is on world $world: switch to it first." else "That player is not online."
        }
        if (t === p) return "That's you."
        if (closed(t)) return "${t.username} is in a game you can't teleport into."
        if (p.rights != Rights.ADMINISTRATOR && !p.zoneMonitor.teleport(0, null)) return "You can't teleport from here."
        p.properties.teleportLocation = t.location
        try { Moderation.record(Moderation.By(key(Characters.accountOf(p)), role(Characters.accountOf(p))), "teleto", key(t.username), 0, "as ${key(p.username)}") } catch (_: Exception) {}
        return null
    }

    /** Whether [login] is staff that must turn two-factor on before it signs in anywhere but the Account page and here. */
    fun mustTurnOn(login: String): Boolean = required() && TwoFactor.guard(login) == null && isStaff(login)

    /** The staff accounts without two-factor. */
    private fun without(): List<String> = staffAccounts().filter { TwoFactor.guard(it) == null }.sorted()

    /**
     * The operator's switch ([want] "on" or "off"; "": says how it stands): what it does, said each time. It goes on only
     * once every staff account has two-factor, so turning it on shuts nobody out; from then an account is made staff only
     * with it on, and staff cannot turn it off. One the operator resets, or the config adds, signs in on the Account page
     * with its password to turn it on.
     */
    fun require(by: Moderation.By, want: String, reason: String): String {
        val lack = without()
        val who = if (lack.isEmpty()) "Every staff account has it on." else "Without it now: ${lack.joinToString()}."
        val does = "On, a staff account without two-factor signs in nowhere but the Account page and the staff portal, where it turns it on; nobody is made staff " +
            "without it, and staff cannot turn it off. Remembered computers and connected AIs stay signed in. Players are not asked for anything."
        if (want !in setOf("on", "off", "")) refused("on or off; nothing says how it stands.")
        if (want == "on" && lack.isNotEmpty()) refused("Not turned on. $who Each turns it on at the Account page first, or loses its role.")
        if (want.isNotEmpty()) { Moderation.record(by, REQUIRE, "staff", if (want == "on") 1 else 0, reason); forgetRequire() }
        return "Two-factor for staff is ${if (required()) "required" else "not required"}. $does $who"
    }

    /** [account] (signed in) does [action] with [b]'s fields: (status, answer). A refusal is 400 {error: refused, why}. */
    fun act(account: String, action: String, b: Map<*, *>): Pair<Int, Map<String, Any?>> {
        val need = MAY[action] ?: return 404 to mapOf("error" to "not found")
        val me = key(account)
        val role = role(me)
        if (role < need) return 403 to mapOf("error" to if (role == 0) "staff" else "role", "role" to ROLES[role])
        val by = Moderation.By(me, role)
        fun s(k: String) = b[k]?.toString()?.trim().orEmpty().take(255)
        fun done(message: String) = mapOf("ok" to true, "message" to message)
        val session = s("session")
        val address = Signup.address(b["address"])
        val on = TwoFactor.on(me)
        val keys = Passkeys.list(me)
        val guarded = on || keys.isNotEmpty()
        // an owner or administrator without a second step must add one before anything else while another staff account
        // exists (the first owner, alone, adds one before granting anyone); where codes are required a passkey is not enough
        val due = if (required()) !on else !guarded && role >= 2 && staffAccounts().any { it != me }
        // with one, a sign-in is answered nothing until it has given a code or used a passkey
        if (guarded && !(on && action == "verify") && !TwoFactor.passed(session, me)) return 401 to mapOf("error" to if (on) "code" else "passkey_due")
        if (due && action !in BEFORE) return 403 to mapOf("error" to "twofactor")
        return try {
            200 to when (action) {
                "me" -> mapOf("ok" to true, "name" to me, "role" to ROLES[role], "may" to MAY.filterValues { it <= role }.keys.toList(), "world" to GameWorld.settings?.worldId,
                    "twofactor" to mapOf("on" to on, "required" to due, "recovery" to if (on) TwoFactor.left(me) else null),
                    "passkeys" to keys.map { mapOf("id" to it.hash, "label" to it.label, "made" to it.made, "used" to it.used) })
                "passkey_begin" -> {
                    val site = Passkeys.site(s("site")) ?: refused("The website has no address of its own set: passkeys need one.")
                    if (keys.size >= Passkeys.MOST) refused("At most ${Passkeys.MOST} passkeys: remove one first.")
                    val fresh = WebSessions.TTL_MS - FRESH_MS
                    fun ask(what: String) = 400 to mapOf("error" to "fresh", "ask" to what)
                    if (!(if (guarded) TwoFactor.passed(session, me, TwoFactor.clock() + fresh) else WebSessions.account(session, System.currentTimeMillis() + fresh) == me)) when {
                        on -> {
                            if (s("code").isEmpty()) return ask("code")
                            code(me, address) { TwoFactor.check(me, s("code")) }
                            TwoFactor.pass(session, me)
                        }
                        guarded -> return ask("passkey")
                        else -> {
                            val password = b["password"]?.toString().orEmpty().take(255).ifEmpty { return ask("password") }
                            Account.password(me, password, address).let { (right, no) -> if (right == null) return no }
                        }
                    }
                    mapOf("ok" to true, "challenge" to Passkeys.ask(me), "host" to site.host, "site" to ServerConstants.SERVER_NAME.ifEmpty { "Staff" }, "name" to me,
                        "user" to Passkeys.text("staff:$me".toByteArray()), "have" to keys.map { it.id })
                }
                "passkey_add" -> {
                    val site = Passkeys.site(s("site"))
                    if (site == null || !Passkeys.add(me, site, long(b, "id"), long(b, "client"), long(b, "data"), long(b, "key"), s("device"))) refused("That passkey was not taken: try again.")
                    TwoFactor.pass(session, me) // its holder is here
                    Moderation.record(by, "twofactor", me, 1, "added a passkey: ${s("device")}")
                    done("Passkey added.")
                }
                "passkey_remove" -> {
                    if (!Passkeys.remove(me, s("target"))) refused("No such passkey.")
                    Moderation.record(by, "twofactor", me, 1, "removed a passkey")
                    done("Passkey removed.")
                }
                "verify" -> {
                    if (!on) refused("Two-factor is not on for $me.")
                    if (code(me, address) { TwoFactor.check(me, s("code")) } == "recovery")
                        Moderation.record(by, "twofactor", me, 1, "signed in with a recovery code: ${TwoFactor.left(me)} left")
                    TwoFactor.pass(session, me)
                    mapOf("ok" to true, "recovery" to TwoFactor.left(me))
                }
                "totp_begin" -> {
                    val (secret, uri) = TwoFactor.begin(me, ServerConstants.SERVER_NAME.ifEmpty { "Staff" })
                        ?: refused("Two-factor is already on for $me. Without the device, sign in with a recovery code; the host's operator resets it (just mod twofactor $me).")
                    mapOf("ok" to true, "secret" to secret, "uri" to uri)
                }
                "totp_confirm" -> {
                    if (on) refused("Two-factor is already on for $me.")
                    val codes = code(me, address) { TwoFactor.confirm(me, s("code")) }
                    TwoFactor.pass(session, me)
                    Moderation.record(by, "twofactor", me, 1, "turned on")
                    mapOf("ok" to true, "recovery" to codes)
                }
                "visitors" -> {
                    val playing = Repository.players.filterNotNull().filter { it.isActive && !it.isArtificial }.associate { Live.key(it) to Actor.kind(it) }
                    Visitors.page(role >= 2, staffAccounts(), playing, Actor.counts())
                }
                "account" -> lookup(by, key(s("target")))
                "reset" -> sendReset(by, key(s("target")), s("reason"))
                "delete" -> done(delete(by, key(s("target")), s("confirm"), s("reason")))
                "controls" -> controls()
                "staff" -> mapOf("ok" to true,
                    "owners" to WorldPreset.owners.map { mapOf("account" to key(it), "source" to "config") } +
                        WorldPreset.granted().filterKeys { !WorldPreset.listed(it) }.map { (k, e) -> mapOf("account" to k, "source" to "granted", "by" to e["actor"], "at" to e["at"]) },
                    "staff" to WorldPreset.staffList().map { it + ("role" to ROLES[it["rights"] as Int]) },
                    "history" to Moderation.log(100, null, listOf("rights", "owner")))
                "role" -> done(setRole(by, key(s("account")), ROLES.indexOf(s("role")), s("reason")))
                "log" -> mapOf("ok" to true, "log" to Moderation.log((b["limit"] as? Number)?.toInt() ?: 50, s("target").ifEmpty { null }))
                "mute" -> done(Moderation.mute(by, s("target"), Moderation.duration(s("duration")), s("reason")))
                "ban" -> done(Moderation.ban(by, s("target"), Moderation.duration(s("duration")), s("reason")))
                "unmute" -> done(Moderation.unmute(by, s("target"), s("reason")))
                "unban" -> done(Moderation.unban(by, s("target"), s("reason")))
                "kick" -> done(Moderation.kick(by, s("target"), s("reason")))
                "reports" -> mapOf("ok" to true, "reports" to reports())
                "dismiss" -> key(s("target")).ifEmpty { refused("Whose report?") }.let { t ->
                    Moderation.record(by, "dismiss", t, 0, s("reason")); done("The reports about $t are closed.") }
                "chat" -> key(s("target")).ifEmpty { refused("Whose chat?") }.let { t ->
                    Moderation.record(by, "chat", t, 0, "looked at their chat")
                    mapOf("ok" to true, "account" to t, "lines" to Moderation.evidence(t, "")) }
                "settings" -> mapOf("ok" to true, "world" to GameWorld.settings?.worldId) + WorldPreset.view()
                "preset" -> preset(by, b)
                "capacity" -> capacity(by, b, guarded)
                in PlayerReports.ACTIONS -> PlayerReports.act(by, action, b)
                in StaffTools.ACTIONS -> StaffTools.act(by, action, b)
                else -> return 404 to mapOf("error" to "not found")
            }
        } catch (e: Moderation.Refused) {
            400 to mapOf("error" to "refused", "why" to e.message)
        }
    }

    /**
     * [account] is made a player, moderator, administrator ([ROLES] 0-2: its rights) or owner (3: granted here, its
     * rights kept). An owner made anything else loses the grant; the config's owners are taken off in the config only.
     */
    fun setRole(by: Moderation.By, account: String, want: Int, reason: String): String {
        if (want < 0) refused("A role: ${ROLES.joinToString()}.")
        val store = Auth.storageProvider
        if (account.isEmpty() || !store.checkUsernameTaken(account)) refused("There is no account \"$account\".")
        // an owner at the portal (the host's operator stands above this: the account then turns it on at its first visit)
        if (by.rights == 3 && want >= 1 && account != by.name) {
            if (!guarded(by.name)) refused("Add a passkey or turn two-factor on first (Security): it comes before a second person is made staff.")
            if (if (required()) !TwoFactor.on(account) else want >= 2 && !guarded(account)) refused(if (required()) "$account has no two-factor yet, and staff must have it: it turns it on at the Account page first." else "$account has no two-factor yet: make it a moderator, have it turn two-factor on here, then make it ${ROLES[want]}.")
        }
        val owner = WorldPreset.ownerName(account)
        if (want == 3) {
            if (owner) refused("$account is already an owner.")
            Moderation.record(by, "owner", account, 1, reason)
            WorldPreset.forgetGrants()
            return "$account is now an owner."
        }
        if (WorldPreset.listed(account)) refused("$account is an owner in the world's config (config.yaml owners): take it off there.")
        if (owner) { Moderation.record(by, "owner", account, 0, reason); WorldPreset.forgetGrants() }
        return if (store.getAccountInfo(account).rights == want) "$account is now a ${ROLES[want]}." else Moderation.rights(by, account, want, reason)
    }

    /** [name]'s account as staff see it, the look logged. Built field by field: never its password's hash or a token. */
    internal fun lookup(by: Moderation.By, name: String): Map<String, Any?> {
        val login = known(name)
        val info = Auth.storageProvider.getAccountInfo(name)
        val held = AccountEmail.of(login)
        val now = System.currentTimeMillis()
        Moderation.record(by, "lookup", name, 0, "looked the account up")
        return linkedMapOf("ok" to true, "account" to name, "login" to login, "names" to Characters.names(login),
            "role" to ROLES[if (WorldPreset.ownerName(name)) 3 else info.rights.coerceIn(0, 2)],
            "created" to info.joinDate.toInstant().toString(), "lastLogin" to info.lastLogin.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).toString() },
            "muted" to info.muteEndTime.takeIf { it > now }, "banned" to info.banEndTime.takeIf { it > now },
            "email" to if (held == null) "none" else if (held.verifiedAt > 0L) "confirmed" else "unconfirmed",
            "twofactor" to TwoFactor.on(name),
            "characters" to Characters.view(login).map { c -> listOf("character", "number", "combat", "total", "online").associateWith { c[it] } },
            "address" to if (by.rights >= 2) info.lastUsedIp else null,
            "log" to Moderation.log(20, name))
    }

    /** The login [name] belongs to (its own, or the account it is a character of); refused when there is no such name. */
    private fun known(name: String): String {
        if (name.isEmpty() || !Auth.storageProvider.checkUsernameTaken(name)) refused("There is no account \"$name\".")
        return Characters.owner(name)
    }

    /** A reset link goes to the confirmed address of [name]'s login: the answer's `mail` is the website's to send. */
    private fun sendReset(by: Moderation.By, name: String, reason: String): Map<String, Any?> {
        val login = known(name)
        if (!AccountEmail.on()) refused("This world keeps no email.")
        if (Account.perAccount.blocked(login)) refused("$login was mailed a reset link three times this hour already.")
        val mail = Account.resetMail(login) ?: refused("$login has no confirmed email: a reset link goes only to an address its owner confirmed.")
        Account.perAccount.wrong(login)
        Moderation.record(by, "reset", login, 0, reason)
        return mapOf("ok" to true, "message" to "A reset link was mailed to $login's confirmed address. It works once, for 30 minutes.", "mail" to listOf(mail))
    }

    /** [name]'s account goes, on its player's request: [typed] is its name again and [reason] the request. */
    private fun delete(by: Moderation.By, name: String, typed: String, reason: String): String {
        val login = known(name)
        if (login != name) refused("$name is a character of the account $login: delete $login, or its player deletes the character on the Account page.")
        if (key(typed) != name) refused("Type the account's name again to confirm.")
        if (reason.isBlank()) refused("Why? The player's request (where and when they asked) goes in the log.")
        if (WorldPreset.ownerName(name) || Auth.storageProvider.getAccountInfo(name).rights > 0) refused("$name is staff: take its role first.")
        val (status, answer) = Account.erase(name)
        if (status != 200) {
            // characters deleted before the one that stopped it are gone: that is logged too
            Moderation.record(by, "delete", name, 0, "$reason (stopped: ${answer["why"]})")
            refused(answer["why"]?.toString())
        }
        Moderation.record(by, "delete", name, 0, reason)
        return "$name is deleted: its characters on every world, its login, its tokens and its email."
    }

    /**
     * Every staff and developer control, each read from the code's own list: the game's `::` commands ([CommandMapping],
     * with the rank each needs and what the world's config opens), the host operator's `just mod` ([Moderation.OPERATOR])
     * and this portal's actions ([ACTIONS]).
     */
    private fun controls(): Map<String, Any?> {
        fun text(s: String) = s.replace("<lt>", "<").replace("<gt>", ">").takeIf { it != "UNDOCUMENTED" }.orEmpty()
        return mapOf("ok" to true, "world" to GameWorld.settings?.worldId,
            "playerCommands" to (ServerConstants.PLAYER_COMMANDS && !AdminOnly.on), "open" to (!AdminOnly.on && (GameWorld.settings?.isDevMode == true || ServerConstants.I_AM_A_CHEATER)),
            "commands" to CommandMapping.getCommands().sortedWith(compareBy({ it.privilege.ordinal }, { it.name })).map {
                mapOf("name" to it.name, "who" to ROLES[if (AdminOnly.on && it.name !in AdminOnly.PLAYERS) 2 else it.privilege.ordinal], "staff" to it.staff, "usage" to text(it.usage), "what" to text(it.description)) },
            "operator" to Moderation.OPERATOR.map { (a, o) -> mapOf("action" to a, "usage" to o.first, "what" to o.second) },
            "portal" to ACTIONS.map { (a, x) -> mapOf("action" to a, "who" to ROLES[need(x)], "what" to x.what) })
    }

    /** The latest reports, newest first, each `open` until a [HANDLES] line about its player follows it in the log. */
    private fun reports(): List<Map<String, Any?>> {
        val handled = Moderation.log(200).filter { it["action"] in HANDLES }
        return Reports.latest().filterIsInstance<Map<*, *>>().map { r ->
            val at = runCatching { Instant.parse(r["time"].toString()) }.getOrNull() ?: Instant.EPOCH
            val target = key(r["target"].toString())
            val by = handled.firstOrNull { it["target"] == target && Instant.parse(it["at"].toString()) > at }
            r.entries.associate { it.key.toString() to it.value } + mapOf("open" to (by == null), "handledBy" to by?.let { "${it["actor"]}: ${it["action"]}" })
        }
    }

    private fun pairs(m: Map<*, *>) = m.entries.joinToString(", ") { "${it.key}=${it.value}" }

    private fun preset(by: Moderation.By, b: Map<*, *>): Map<String, Any?> {
        val (status, answer) = WorldPreset.choose(b)
        if (status != 200) refused(answer["error"]?.toString())
        val what = if (b["reset"] == true) "back to the config" else
            listOfNotNull((answer["overrides"] as? Map<*, *>)?.takeIf { it.isNotEmpty() }?.let { "dials ${pairs(it)}" }, (answer["flags"] as? Map<*, *>)?.let { "minigames ${pairs(it)}" }).joinToString("; ")
        Moderation.record(by, "preset", if (b["reset"] == true) "reset" else answer["preset"].toString(), 0, what + if (b["restart"] == true) " (restart)" else "")
        return answer
    }

    /** The check before the website asks the host agent: two-factor on (and, as for every action, this sign-in past its
     *  code), a known operation, and every change in the log; the names themselves are the agent's to check. */
    private fun capacity(by: Moderation.By, b: Map<*, *>, on: Boolean): Map<String, Any?> {
        if (!on) refused("Capacity needs two-factor on for ${by.name}: turn it on under Security.")
        fun s(k: String) = b[k]?.toString()?.trim().orEmpty().take(32)
        val op = s("op")
        if (op !in CAPACITY) refused("No capacity operation '$op'.")
        if (op == "add") Moderation.record(by, "capacity", s("role"), 0, "add: role ${s("role")}, preset ${s("preset")}")
        else if (op != "list") Moderation.record(by, "capacity", s("target"), 0, op)
        return mapOf("ok" to true)
    }

    /** A field of [b] a browser makes for a passkey, longer than a typed one. */
    private fun long(b: Map<*, *>, k: String) = b[k]?.toString().orEmpty().take(2048)

    /** Signing in with a passkey, before there is a sign-in: "passkey_ask" gives the challenge, "passkey_login" takes the
     *  browser's answer to it and gives a website sign-in that has passed the second step. Staff's only. */
    fun enter(action: String, b: Map<*, *>, address: String): Pair<Int, Map<String, Any?>> {
        val site = Passkeys.site(b["site"]?.toString().orEmpty()) ?: return 503 to mapOf("error" to "closed")
        if (action == "passkey_ask") return 200 to mapOf("ok" to true, "challenge" to (Passkeys.ask() ?: return 503 to mapOf("error" to "closed")), "host" to site.host)
        val account = Passkeys.check(site, long(b, "id"), long(b, "client"), long(b, "data"), long(b, "signature"))
        if (account == null || role(account) == 0) {
            Account.guesses.wrong(address)
            return 401 to mapOf("error" to "passkey")
        }
        val session = WebSessions.issue(account) ?: return 503 to mapOf("error" to "closed")
        TwoFactor.pass(session, account)
        return 200 to mapOf("ok" to true, "name" to account, "session" to session)
    }

    fun register() {
        Signup.guarded("/api/staff") { ex ->
            if (ex.requestMethod != "POST") return@guarded 404 to mapOf("error" to "not found")
            val b = Http.body(ex)
            val address = Signup.address(b["address"])
            if (Account.guesses.blocked(address)) return@guarded 429 to mapOf("error" to "limit")
            val action = ex.requestURI.path.removePrefix("/api/staff/")
            if (action == "passkey_ask" || action == "passkey_login") return@guarded enter(action, b, address)
            val account = WebSessions.account(b["session"]?.toString() ?: "")
                ?: return@guarded (401 to mapOf<String, Any?>("error" to "session")).also { Account.guesses.wrong(address) }
            if (action in OFF_TICK) act(account, action, b) else Agents.onGame { act(account, action, b) }.get(10, TimeUnit.SECONDS)
        }
    }
}
