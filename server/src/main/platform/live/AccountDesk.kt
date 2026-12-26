package platform.live

import core.ServerConstants
import core.api.getAttribute
import core.auth.Auth
import core.game.world.repository.Repository
import core.storage.SQLStorageProvider
import platform.accounts.Characters
import platform.accounts.Computers
import platform.accounts.LoginTokens
import platform.accounts.Rename
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.agent.Agents
import platform.live.StaffTools.rows
import java.sql.Connection
import java.time.Instant
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * academy: the staff portal's Players tab ([StaffTools]): every account in a list, one player whole on a page, and what
 * may be done about it. Muting, banning, kicking, a reset link and deleting the whole account are the portal's own actions
 * (platform.live.Staff); here are those the host's operator alone had (an address ban, the other accounts at an address,
 * a rename, a two-factor reset) and signing out everywhere, sending home, a note and deleting one character. Each keeps
 * the portal's rule: nobody acts on an account of their own rank or higher but their own, and each goes in the audit log.
 * Staff never set or see a password.
 */
object AccountDesk {
    private fun refused(why: String): Nothing = throw Moderation.Refused(why)
    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')
    private fun done(message: String) = mapOf("ok" to true, "message" to message)

    /** [block] on the game thread; a refusal there is a refusal here. */
    private fun <T> game(block: () -> T): T = try { Agents.onGame(block).get(10, TimeUnit.SECONDS) } catch (e: ExecutionException) {
        throw generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is Moderation.Refused } ?: e
    }

    fun act(by: Moderation.By, action: String, b: Map<*, *>): Map<String, Any?> {
        fun s(k: String) = b[k]?.toString()?.trim().orEmpty().take(255)
        val name = key(s("target"))
        val why = s("reason")
        return when (action) {
            "players" -> list(s("find"), s("show"))
            "player" -> player(by, known(name), (b["days"] as? Number)?.toInt() ?: 7, s("part"))
            "alts" -> { known(name); Moderation.record(by, "alts", name, 0, "looked at the accounts from their address"); mapOf("ok" to true) + Moderation.alts(by, name) }
            "handled" -> Attention.handled(by, known(name), why)
            "note" -> { known(name); if (why.isEmpty()) refused("Write the note."); Moderation.record(by, "note", name, 0, why); done("Noted.") }
            "signout" -> { below(by, name); signOut(by, name, why); done("$name is signed out everywhere.") }
            "sendhome" -> { below(by, name); game { home(name) }; Moderation.record(by, "sendhome", name, 0, why); done("$name is home.") }
            "ipban" -> { val ms = Moderation.duration(s("duration")); done(game { notStaffs(s("target")); Moderation.banAddress(by, s("target"), ms, why) }) }
            "unipban" -> done(Moderation.unbanAddress(by, s("target"), why))
            "rename" -> { below(by, name); done(rename(by, name, s("name"), why)) }
            "twofactor_reset" -> {
                known(name)
                if (Staff.isStaff(name)) refused("$name is staff: the host's operator resets it (just mod twofactor $name).")
                if (!TwoFactor.reset(Characters.owner(name))) refused("$name has no two-factor to reset.")
                Moderation.record(by, "twofactor", name, 0, why.ifEmpty { "reset" })
                done("$name's two-factor is off: its password alone signs it in until it turns it on again.")
            }
            "delete_character" -> done(delete(by, name, s("confirm"), why))
            else -> refused("No such action.")
        }
    }

    private fun known(name: String): String = name.also { if (it.isEmpty() || !Auth.storageProvider.checkUsernameTaken(it)) refused("There is no account \"$it\".") }

    /** [name], an account of a lower rank than [by]'s, or [by]'s own; a login ranks as the highest of its characters. */
    private fun below(by: Moderation.By, name: String): String {
        known(name)
        val login = Characters.owner(name)
        if (login == Characters.owner(by.name)) return name
        val rank = (Characters.names(login) + name).filter { Auth.storageProvider.checkUsernameTaken(it) }.maxOf { if (WorldPreset.ownerName(it)) 3 else Auth.storageProvider.getAccountInfo(it).rights }
        if (rank >= by.rights) refused("$name is staff: only a higher rank can do that.")
        return name
    }

    /** An address ban, by a player's name or the [target] address itself, never shuts out an address staff play from (their own too). */
    private fun notStaffs(target: String) {
        val address = if (Moderation.isAddress(target)) target else key(target).let { n ->
            Repository.getPlayerByName(n)?.details?.ipAddress ?: n.takeIf { Auth.storageProvider.checkUsernameTaken(it) }?.let { Auth.storageProvider.getAccountInfo(it).lastUsedIp } }
        if (address.isNullOrEmpty()) return // banAddress says so
        Auth.storageProvider.getUsernamesWithIP(address).firstOrNull { Staff.isStaff(key(it)) }?.let { refused("${key(it)}, who is staff, plays from that address too: ban the account instead.") }
    }

    // ---- the list ----

    /** An account's line in the list. [ours]: "staff", "bot" or "home" ([read]); null for a player's. */
    class Row(val name: String, val uid: Int, val rights: Int, val created: Long, val lastLogin: Long, val muted: Long, val banned: Long, val online: Boolean, val ours: String? = null)

    const val LIST_MAX = 200
    private const val LATEST = "lastLogin DESC, lastActive DESC"
    private val SHOW = mapOf("" to ("" to LATEST), "online" to ("online = 1" to "username"), "banned" to ("banTime > ?" to LATEST), "muted" to ("muteTime > ?" to LATEST),
        "new" to ("" to "joined_date DESC"), "staff" to ("rights > 0" to "rights DESC, username"), "ours" to ("ours <> ''" to "ours = 'bot', ours = 'home', username"))
    /** The lists of players: ours are out of them until a name is looked for. */
    private val PLAYERS = setOf("", "online", "new")

    /** The accounts whose name holds [find], those [show] asks for (a test's own store has no table). */
    @Volatile internal var accounts: (find: String, show: String) -> List<Row> = { find, show ->
        (Auth.storageProvider as? SQLStorageProvider)?.getConnection()?.use { c -> read(c, find, show, Staff.characters()) } ?: emptyList()
    }

    /**
     * An account is ours when it is one of [staff]'s characters ("staff"), when the operator's own agents were the last to
     * play it, which its address says ("bot": the residents, the models that play the Bench), or when it was last played from a home one of [staff] plays from ("home").
     */
    internal fun read(c: Connection, find: String, show: String, staff: Set<String>): List<Row> {
        val (kind, order) = SHOW[show] ?: refused("No such list.")
        val only = listOf(kind, if (show in PLAYERS && find.isBlank()) "ours = ''" else "").filter { it.isNotEmpty() }.joinToString(" AND ")
        fun among(of: Collection<String>) = of.joinToString(prefix = "(", postfix = ")") { "?" }
        val homes = if (staff.isEmpty()) emptyList() else c.rows("SELECT DISTINCT lastGameIp FROM members WHERE username IN ${among(staff)}", *staff.toTypedArray()) { it.getString(1).orEmpty() }.filter(Visitors::home)
        val ours = "CASE" + (if (staff.isEmpty()) "" else " WHEN username IN ${among(staff)} THEN 'staff'") + " WHEN lastGameIp = 'agent' THEN 'bot'" + (if (homes.isEmpty()) "" else " WHEN lastGameIp IN ${among(homes)} THEN 'home'") + " ELSE '' END AS ours"
        // a name is letters, digits and _, which LIKE reads as any letter
        val like = "%" + find.lowercase().replace(' ', '_').filter { it.isLetterOrDigit() || it == '_' }.replace("_", "!_") + "%"
        val args = staff.toList() + homes + like + listOfNotNull(System.currentTimeMillis().takeIf { "?" in kind })
        return c.rows("SELECT username, UID, rights, joined_date, lastLogin, muteTime, banTime, online, lastActive, ours FROM (SELECT username, UID, rights, joined_date, lastLogin, muteTime, banTime, online, lastActive, $ours FROM members WHERE username LIKE ? ESCAPE '!') m " +
            (if (only.isEmpty()) "" else "WHERE $only ") + "ORDER BY $order LIMIT ${LIST_MAX + 1}", *args.toTypedArray()) { r ->
            // an account that has not signed in since last logins are kept: when its row last changed
            Row(r.getString(1), r.getInt(2), r.getInt(3), r.getTimestamp(4)?.time ?: 0L, r.getLong(5).takeIf { it > 0 } ?: r.getTimestamp(9)?.time ?: 0L, r.getLong(6), r.getLong(7), r.getBoolean(8), r.getString(10).ifEmpty { null }) }
    }

    private fun list(find: String, show: String): Map<String, Any?> {
        // one of the house's that never signed in has no address to say so
        val all = accounts(find, show).map { if (it.ours == null && Visitors.house(it.name)) Row(it.name, it.uid, it.rights, it.created, it.lastLogin, it.muted, it.banned, it.online, "bot") else it }
            .filter { it.ours == null || show !in PLAYERS || find.isNotBlank() }
        val now = System.currentTimeMillis()
        val (worth, flagged) = StaffTools.db { c -> c.rows("SELECT uid, total FROM holdings") { it.getInt(1) to it.getLong(2) }.toMap() to c.rows("SELECT uid, points FROM flags WHERE state = 'open'") { it.getInt(1) to it.getInt(2) }.toMap() }
        fun at(ms: Long) = ms.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).toString() }
        return mapOf("ok" to true, "more" to (all.size > LIST_MAX), "accounts" to all.take(LIST_MAX).map { r ->
            linkedMapOf("name" to r.name, "role" to Staff.ROLES[if (WorldPreset.ownerName(r.name)) 3 else r.rights.coerceIn(0, 2)], "created" to at(r.created), "lastLogin" to at(r.lastLogin), "online" to r.online,
                "muted" to r.muted.takeIf { it > now }, "banned" to r.banned.takeIf { it > now }, "worth" to worth[r.uid], "flag" to flagged[r.uid], "ours" to r.ours) })
    }

    // ---- one player ----

    /** [name]'s page: the account as the lookup shows it, what its play shows and its gold; [part] "gold" is the gold alone, over other [days]. */
    private fun player(by: Moderation.By, name: String, days: Int, part: String): Map<String, Any?> {
        val uid = Auth.storageProvider.getAccountInfo(name).uid
        if (part == "gold") return mapOf("ok" to true, "gold" to GoldWatch.of(uid, days))
        val account = Staff.lookup(by, name)
        return account + mapOf("here" to (Repository.players.toList().any { it != null && !it.isArtificial && Live.key(it) == name }), "bot" to BotWatch.now(uid) + ("week" to BotHabits.week(uid)), "flags" to BotWatch.flags(uid), "gold" to GoldWatch.of(uid, days))
    }

    /** Every sign-in of [name]'s login ends, and each of its characters leaves its world. */
    private fun signOut(by: Moderation.By, name: String, why: String) {
        val login = Characters.owner(name)
        LoginTokens.revokeAll(login); Computers.removeAll(login); WebSessions.endAll(login)
        (Characters.names(login) + name).distinct().forEach { Moderation.signOut(it, "signed out everywhere by ${by.name}") }
        Moderation.record(by, "signout", name, 0, why)
    }

    /** [name] stands at the world's home (game thread): never out of a fight, the Wilderness or an activity that holds it. */
    private fun home(name: String) {
        val p = Repository.getPlayerByName(name)?.takeIf { !it.isArtificial } ?: refused("$name is not in this world.")
        if (p.inCombat() || p.skullManager.isWilderness || getAttribute<Any?>(p, "activity", null) != null || p.locks.isInteractionLocked) refused("$name is fighting, in the Wilderness or in an activity: try again when that is over.")
        p.properties.teleportLocation = ServerConstants.HOME_LOCATION ?: refused("This world has no home set.")
        p.sendMessage("A member of staff has moved you.")
    }

    /** [old] is [new] from now on, where this world is the account group's only one: over several the operator's `just owner rename` asks each. */
    private fun rename(by: Moderation.By, old: String, new: String, why: String): String {
        if (Characters.rows().size > 1) refused("These worlds share their accounts: the host's operator renames on all of them (just owner rename).")
        if (WorldPreset.ownerName(old)) refused("$old is an owner: the host's operator renames it (just owner rename).")
        val to = key(new)
        try { Rename.check(old, to); Rename.apply(old, to) } catch (e: Rename.Refused) { refused(e.message ?: "refused") }
        StaffTools.renamed(old, to)
        Moderation.record(by, "rename", old, 0, "to $to" + if (why.isEmpty()) "" else ": $why")
        Moderation.record(by, "rename", to, 0, "was $old" + if (why.isEmpty()) "" else ": $why")
        return "$old is now $to."
    }

    /** One character goes from this world: its login's own name is its account, deleted whole (Staff's delete). */
    private fun delete(by: Moderation.By, name: String, typed: String, why: String): String {
        below(by, name)
        if (key(typed) != name) refused("Type the character's name again to confirm.")
        if (why.isEmpty()) refused("Why? It goes in the log.")
        if (Staff.isStaff(name)) refused("$name is staff: take its role first.")
        if (Characters.of(Characters.owner(name)).none { it.name == name && it.world == Characters.here() }) refused("$name has no character on this world.")
        Account.dropHere(name)?.let { refused(it) }
        Moderation.record(by, "delete", name, 0, "the character on this world: $why")
        return "$name's character is deleted. Its login still stands."
    }
}
