package platform.accounts

import com.sun.net.httpserver.HttpExchange
import content.boss.instances.BossInstances
import content.minigame.questing.QuestingStore
import core.ServerConstants
import core.game.system.communication.ClanRepository
import core.game.system.communication.Contact
import core.game.world.GameWorld
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.agent.Agents
import platform.agent.Copilot
import platform.live.ClientSettings
import platform.live.Erasure
import platform.live.Hiscores
import platform.live.Http
import java.io.File
import java.sql.Connection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The operator's rename of a character, the character
 * logged out: POST /api/owner/rename {old, new, check} with the operator token (`just owner rename <old> <new>` calls it on
 * every world of a config: first `check` on each, then the rename on each). The name keeps everything it owns, its uid
 * the same:
 * - in the account group's database, once (the first world of the group to get the call finds the old row): its members
 *   row (password, rights, mutes and bans, its own friends, ignores and clan settings), the friends and ignores of every
 *   other row that names it and their clan channel when it was its, and [COLUMNS]: its Remember-me tokens, its AI tokens
 *   and character links, its characters, their made, driven and no-password marks, its email and mailed links, and its
 *   Questing runs, points, awards, unlocks (the holiday items earned) and builds;
 * - on each world: its save and the saver's .bak (its bank and its privacy flag, collection log, holiday flags and the
 *   rest of the save, which holds no name), its hiscores row (the save's time kept, so no re-read and its rank stands)
 *   and its daily snapshots, its time, XP and goals under an AI, its client settings;
 * - in each world's memory: the friends, ignores and clan channel of everyone online, its rank in every loaded clan
 *   channel, the boss instances it made, the AI-token lookups.
 * What is keyed by its uid follows by itself (Grand Exchange offers, kill counts, the collection log's counts, play
 * logs). Records of what happened keep the old name as history: the milestone, progress, fight and chat logs, the
 * moderation log, the ratings. Each world copies what it is about to change first (data/academy/renames/<when>-<old>-<new>).
 * Names: [VALID], the game's (12 letters, digits and spaces): the chat filter that blocks a sign-up's words is not
 * applied here, so the owner's own staff account may carry a staff-looking name.
 */
object Rename {
    /** Letters, digits and single spaces (underscores, as names are kept), 1-12, a letter or digit at each end. */
    val VALID = Regex("[a-z0-9](?:[a-z0-9]|_(?!_)){0,10}[a-z0-9]|[a-z0-9]")

    /** The account database's columns that hold a name, besides the members table's ([core.storage.AccountStorageProvider.rename]). */
    val COLUMNS = listOf(
        LoginTokens.TABLE to "account", McpTokens.TABLE to "account", McpTokens.LINKS to "account", McpTokens.LINKS to "owner",
        Characters.TABLE to "name", Characters.MADE to "owner", Characters.NOPASS to "name", Characters.DRIVEN to "name", Characters.DRIVEN to "owner",
        AccountEmail.TABLE to "account", AccountEmail.LINKS to "account",
        TwoFactor.TABLE to "account", TwoFactor.CODES to "account", TwoFactor.PASSED to "account", TwoFactor.OFF to "account", Computers.TABLE to "account", Passkeys.TABLE to "account",
        QuestingStore.RUNS to "account", QuestingStore.POINTS to "account", QuestingStore.AWARDS to "account",
        QuestingStore.UNLOCKS to "account", QuestingStore.BUILDS to "account")

    @Volatile var saves: () -> File = { File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players") }
    @Volatile var backups: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/renames") }
    @Volatile var hiscores: () -> File = { File("data/logs/live/hiscores.tsv") }

    private val busy: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Whether [name] is being renamed now: its login waits ([LoginLock.tryAcquire]). */
    fun busy(name: String) = busy.isNotEmpty() && Characters.key(name) in busy

    class Refused(message: String) : Exception(message)

    private val store get() = GameWorld.authenticator.storageProvider
    private fun save(name: String) = File(saves(), "$name.json")
    private fun inWorld(name: String): Boolean =
        try { Agents.onGame { Repository.getPlayerByName(name) != null }.get(10, TimeUnit.SECONDS) } catch (e: Exception) { true }

    /** Whether [old] may become [new] here now; refused with why not. [fresh]: [new] must be free here too (the check
     *  before any world has renamed: a world sharing the database sees it taken once the first has). */
    private fun refuse(old: String, new: String, fresh: Boolean) {
        if (!VALID.matches(new)) throw Refused("$new: names are 1-12 letters, digits and single spaces")
        if (old == new) throw Refused("$old is that name already")
        if (inWorld(old)) throw Refused("$old is logged in on this world: log it out first")
        Characters.onlineIn(old).takeIf { it != 0 && it != Characters.here() }?.let { throw Refused("$old is logged in on ${Characters.worldName(it)}: log it out first") }
        if (inWorld(new)) throw Refused("$new is logged in on this world")
        val rowsBoth = store.checkUsernameTaken(old) && store.checkUsernameTaken(new)
        if ((fresh && store.checkUsernameTaken(new)) || rowsBoth) throw Refused("$new is taken")
        if (save(new).exists() && (fresh || save(old).exists())) throw Refused("$new is taken (a save on this world)")
    }

    /** The check: null when this world would rename [old] to [new], else why not; and whether it holds [old] at all. */
    fun check(rawOld: String, rawNew: String): Map<String, Any?> {
        val (old, new) = Characters.key(rawOld) to Characters.key(rawNew)
        refuse(old, new, fresh = true)
        return mapOf("ok" to true, "world" to Characters.here(), "account" to store.checkUsernameTaken(old), "save" to save(old).isFile)
    }

    /** Renames [rawOld] to [rawNew] on this world (and in its database, when the old row is still there). */
    fun apply(rawOld: String, rawNew: String, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val (old, new) = Characters.key(rawOld) to Characters.key(rawNew)
        if (!busy.add(old)) throw Refused("$old is being renamed already")
        busy.add(new)
        try {
            refuse(old, new, fresh = false)
            val backup = backup(old, new, now)
            val carried = ArrayList<String>()
            if (store.rename(old, new)) carried += "account row (friends, ignores and clan channels that named it)"
            LoginTokens.connect?.let { connect -> connect().use { c -> for ((table, column) in COLUMNS) moved(c, table, column, old, new)?.let { carried += it } } }
            for (suffix in listOf(".json", ".json.bak")) {
                val from = File(saves(), old + suffix); val to = File(saves(), new + suffix)
                if (from.isFile && !to.exists() && from.renameTo(to)) carried += to.name
            }
            Hiscores.rename(old, new)
            carried += "hiscores row"
            if (content.system.groupironman.GroupIronman.rename(old, new)) carried += "Iron Man group"
            Erasure.snapshots().listFiles { f -> f.name.endsWith(".json") }.orEmpty().count { snapshot(it, old, new) }.takeIf { it > 0 }?.let { carried += "$it daily snapshots" }
            Copilot.rename(old, new)
            platform.live.FleetOrders.moved(old, new)
            File(ClientSettings.dir(), "$old.json").takeIf { it.isFile }?.let { if (it.renameTo(File(ClientSettings.dir(), "$new.json"))) carried += "client settings" }
            if (platform.live.ClientHistory.rename(old, new)) carried += "plugin history"
            carried += Agents.onGame { inMemory(old, new) }.get(10, TimeUnit.SECONDS)
            McpTokens.renamed()
            return mapOf("ok" to true, "world" to Characters.here(), "backup" to backup.absolutePath, "carried" to carried)
        } finally { busy.remove(old); busy.remove(new) }
    }

    /** [table]'s [column] from [old] to [new]: what moved, or null (none, or no such table here). */
    private fun moved(c: Connection, table: String, column: String, old: String, new: String): String? = try {
        c.prepareStatement("UPDATE $table SET $column = ? WHERE $column = ?").use { it.setString(1, new); it.setString(2, old); it.executeUpdate() }
            .takeIf { it > 0 }?.let { "$table.$column ($it)" }
    } catch (e: Exception) { if (Regex("no such table|doesn't exist", RegexOption.IGNORE_CASE).containsMatchIn(e.message ?: "")) null else "$table.$column FAILED: ${e.message}" }

    private fun snapshot(f: File, old: String, new: String): Boolean {
        @Suppress("UNCHECKED_CAST") val m = JSONValue.parse(f.readText()) as? Map<String, Any?> ?: return false
        if (old !in m || new in m) return false
        f.writeText(JSONValue.toJSONString(m.mapKeys { (k, _) -> if (k == old) new else k }))
        return true
    }

    /** The game's memory (game thread): who online names [old], the loaded clan channels, the boss instances. */
    private fun inMemory(old: String, new: String): List<String> {
        var players = 0
        for (p in Repository.players.toList()) {
            val info = p.details.communication
            var touched = false
            info.contacts.remove(old)?.let { c -> info.contacts[new] = Contact(new).also { it.rank = c.rank }; touched = true }
            info.blocked.replaceAll { if (it == old) { touched = true; new } else it }
            if (info.currentClan == old) { info.currentClan = new; touched = true }
            if (touched) players++
        }
        ClanRepository.getClans().values.forEach { it.renamed(old, new) }
        var instances = 0
        for (inst in BossInstances.live) {
            if (inst.owner == old) { inst.owner = new; instances++ }
            if (inst.admitted.remove(old)) inst.admitted.add(new)
        }
        return listOfNotNull("$players online players' lists".takeIf { players > 0 }, "$instances boss instances".takeIf { instances > 0 })
    }

    /** A copy of what [old]'s rename will change here, before it does: its saves, the database rows that name it, the
     *  files keyed by it. The directory it is in. */
    private fun backup(old: String, new: String, now: Long): File {
        val dir = File(backups(), "${SimpleDateFormat("yyyyMMdd-HHmmss").format(Date(now))}-$old-$new")
        dir.mkdirs()
        fun keep(f: File, `as`: String) { if (f.isFile) File(dir, `as`).also { it.parentFile.mkdirs() }.let { f.copyTo(it, overwrite = true) } }
        for (s in listOf(".json", ".json.bak")) keep(File(saves(), old + s), "players/$old$s")
        keep(hiscores(), "hiscores.tsv")
        Erasure.snapshots().listFiles { f -> f.name.endsWith(".json") }.orEmpty().forEach { keep(it, "snapshots/${it.name}") }
        keep(File(ClientSettings.dir(), "$old.json"), "client-settings/$old.json")
        File(platform.live.ClientHistory.dir(), old).walk().filter { it.isFile }.forEach { keep(it, "client-history/${it.relativeTo(platform.live.ClientHistory.dir()).path}") }
        val academy = File(ServerConstants.DATA_PATH ?: "data", "academy")
        for (n in listOf("copilot-time.json", "copilot-xp.json", "copilot/$old.json")) keep(File(academy, n), n)
        val rows = LinkedHashMap<String, Any?>()
        LoginTokens.connect?.let { connect -> connect().use { c ->
            rows["members"] = select(c, "SELECT * FROM members WHERE username = ? OR contacts LIKE ? OR blocked LIKE ? OR currentClan = ?", old, "%$old%", "%$old%", old)
            for ((table, column) in COLUMNS) rows["$table.$column"] = select(c, "SELECT * FROM $table WHERE $column = ?", old)
        } }
        File(dir, "rows.json").writeText(JSONValue.toJSONString(rows))
        return dir
    }

    private fun select(c: Connection, sql: String, vararg args: String): Any? = try {
        c.prepareStatement(sql).use { s ->
            args.forEachIndexed { i, a -> s.setString(i + 1, a) }
            s.executeQuery().use { r ->
                val cols = (1..r.metaData.columnCount).map { r.metaData.getColumnLabel(it) }
                generateSequence { if (r.next()) cols.associateWith { col -> r.getObject(col)?.let { v -> if (v is Number || v is Boolean) v else v.toString() } } else null }.toList()
            }
        }
    } catch (e: Exception) { "not read: ${e.message}" }

    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST"), 405)
        val b = Http.body(ex)
        val old = b["old"]?.toString().orEmpty(); val new = b["new"]?.toString().orEmpty()
        if (old.isBlank() || new.isBlank()) return Http.json(ex, mapOf("error" to "old and new, please"), 400)
        try { Http.json(ex, if (b["check"] == true) check(old, new) else apply(old, new)) }
        catch (e: Refused) { Http.json(ex, mapOf("error" to e.message), 409) }
    }
}
