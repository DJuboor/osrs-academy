package platform.accounts

import core.ServerConstants
import core.auth.UserAccountInfo
import core.game.world.GameWorld
import core.net.registry.AccountRegister
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap

/**
 * One login, many characters: an **account** is a login (a members row: its name and password), and
 * it owns its own name and the names linked to it (McpTokens' links: academy_mcp_links, name -> owner). A **character** is
 * one of those names on one world, `name@world`, the world by its list name (normal, express, quest, beta). A name is one
 * members row for the whole account group (its friends, mutes, bans and login lock are keyed by it), so a name belongs
 * to one account, which may have it on every world of the group: zander@express and zander@normal are two characters of
 * one account, and a bare name means one of them only when the account has it on one world.
 *
 * Where it lives: in the account group's database (the members table's; LoginTokens.connect), which every world of the
 * group reaches and the website reaches through the account home's routes (platform.live.Account), so there is one
 * source of truth for the game, the MCP endpoint and the website. Tables: [TABLE] (name, world id, levels as last
 * saved), [MADE] (each new character's time, for [PER_DAY]) and [DRIVEN] (which characters an AI is playing now, for
 * [AI_MAX], beaten while it plays). Existing characters join by themselves: each world records every save of its own at
 * start ([backfill]) and each login ([seen]); a name joins another account by its password once (McpTokens' link).
 *
 * The worlds of the group reach each other's agent layers at `world_agents` ("id|url" each, deploy/config.py), which
 * is how an MCP call or a deletion for a character on another world is carried there ([forward]).
 */
object Characters {
    const val TABLE = "academy_characters"
    const val MADE = "academy_character_made"
    /** The names [create] made a login for, with a password nobody knows until one is set: never unlinked as they are. */
    const val NOPASS = "academy_character_nopass"
    const val DRIVEN = "academy_character_driven"
    /** The Iron Man mode [create]'s caller chose for a character not made in its world yet ([chose]), which its first login takes. */
    const val MODE = "academy_character_mode"
    /** Characters an account holds, on every world together: `characters_max` under [world], else 50. */
    val MAX: Int get() = setting("characters_max") ?: 50
    /** New characters an account makes in a day: `characters_per_day` under [world], else 15. */
    val PER_DAY: Int get() = setting("characters_per_day") ?: 15
    /**
     * Characters one account's AI plays at once, on every world together, as this world allows now: `ai_at_once` under
     * [world] fixes it (0: no cap, [Int.MAX_VALUE]); unset, the public worlds' rule, [adaptive] to how full this world is.
     */
    val AI_MAX: Int get() = setting("ai_at_once")?.let { if (it <= 0) Int.MAX_VALUE else it } ?: adaptive(people(), cap())
    /** [AI_MAX] as a sentence says it: "at most 50", or "any number" where the world sets no cap. */
    fun aiAtMost(): String = AI_MAX.let { if (it == Int.MAX_VALUE) "any number" else "at most $it" }
    /** The people in this world now, the count its `player_cap` is enforced against (Login.full): everyone but the bots,
     *  so a player's AI is a person here as it is there (a test's own). */
    @Volatile var people: () -> Int = { core.game.world.repository.Repository.players.count { !it.isArtificial } }
    /** This world's `player_cap` (a test's own). */
    @Volatile var cap: () -> Int = { core.net.packet.`in`.Login.playerCap() }

    /** A public world's AIs at once for an account 50 while [people] are under 60% of [cap], then
     *  stepping down linearly to 3 at 90% and over (75%: 26.5, rounded to 27). */
    fun adaptive(people: Int, cap: Int): Int {
        if (cap <= 0 || people * 10L >= cap * 9L) return 3
        if (people * 10L < cap * 6L) return 50
        return Math.round(50.0 - 47.0 * (people * 10L - cap * 6L) / (cap * 3.0)).toInt()
    }

    private fun setting(key: String): Int? = core.game.system.config.ServerConfigParser.tomlData?.let { t ->
        if (t.contains("world.$key")) t.getLong("world.$key")?.toInt() else null
    }
    /** A driven mark older than this no longer counts: PlayerMcp lets a character go after five quiet minutes. */
    const val DRIVE_MS = 6 * 60_000L
    private const val BEAT_MS = 60_000L
    private const val DAY_MS = 24 * 3_600_000L

    class Char(val name: String, val world: Int, val combat: Int, val total: Int, val created: Long)

    /** This world's id (a test's own). */
    @Volatile var here: () -> Int = { GameWorld.settings?.worldId ?: 0 }
    /** The world list (a test's own). */
    @Volatile var rows: () -> List<WorldRow> = { WorldGroups.rows() }
    /** The agent layers of the group's other worlds, by id (world.world_agents; a test's own). */
    @Volatile var agents: () -> Map<Int, String> = {
        (core.game.system.config.ServerConfigParser.tomlData?.getList<String>("world.world_agents") ?: emptyList()).mapNotNull { s ->
            s.split("|", limit = 2).takeIf { it.size == 2 }?.let { (id, url) -> id.trim().toIntOrNull()?.let { it to url.trim().trimEnd('/') } }
        }.toMap()
    }
    /** Whether [name] is free for a new account (the authenticator's; a test's own). */
    @Volatile var free: (String) -> Boolean = { name -> GameWorld.authenticator.canCreateAccountWith(UserAccountInfo.createDefault().also { it.username = name }) }
    /** Makes [name]'s members row, with a password nobody knows: its owner's logs it in (a test's own). */
    @Volatile var makeLogin: (String) -> Boolean = { name ->
        GameWorld.authenticator.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = secret() })
    }

    private val random = SecureRandom()
    private fun secret() = String(CharArray(40) { "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"[random.nextInt(56)] })
    @Volatile private var made: Any? = null
    private val known: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val beats = ConcurrentHashMap<String, Long>()

    fun key(name: String) = name.trim().lowercase().replace(' ', '_')

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                core.tools.LegacyNames.renameTables(c, TABLE, MADE, NOPASS, DRIVEN)
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (name VARCHAR(12) NOT NULL, world INT NOT NULL, created BIGINT NOT NULL, combat INT NOT NULL, total INT NOT NULL, PRIMARY KEY (name, world))")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $MADE (owner VARCHAR(12) NOT NULL, at BIGINT NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $NOPASS (name VARCHAR(12) NOT NULL PRIMARY KEY)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $DRIVEN (name VARCHAR(12) NOT NULL, world INT NOT NULL, owner VARCHAR(12) NOT NULL, at BIGINT NOT NULL, PRIMARY KEY (name, world))")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS academy_drive_lock (owner VARCHAR(12) NOT NULL PRIMARY KEY)")
                    // MariaDB's game user already has ALTER for schema migrations. CREATE INDEX
                    // checks a separate privilege even when the index exists and blocks every login.
                    val index = if (c.metaData.databaseProductName == "SQLite")
                        "CREATE INDEX IF NOT EXISTS academy_driven_owner ON $DRIVEN(owner, at)"
                    else
                        "ALTER TABLE $DRIVEN ADD INDEX IF NOT EXISTS academy_driven_owner(owner, at)"
                    it.executeUpdate(index)
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $MODE (name VARCHAR(12) NOT NULL, world INT NOT NULL, mode VARCHAR(12) NOT NULL, PRIMARY KEY (name, world))")
                }
                made = connect; known.clear(); beats.clear()
            }
            block(c)
        }
    }

    // ---- worlds ----

    /** A world's name in `name@world`: its list name, lower case, letters and digits (Express -> express, Quest -> quest). */
    fun worldKey(row: WorldRow) = row.name.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "world${row.id}" }
    fun worldName(id: Int): String = rows().firstOrNull { it.id == id }?.let(::worldKey) ?: "world$id"
    /** The world [given] names: its key (express), its number as players see it, or its id. */
    fun worldId(given: String): Int? {
        val g = given.trim().lowercase().removePrefix("world").trim()
        val all = rows()
        return all.firstOrNull { worldKey(it) == g }?.id ?: g.toIntOrNull()?.let { n -> all.firstOrNull { it.number == n }?.id ?: all.firstOrNull { it.id == n }?.id }
            ?: g.toIntOrNull()?.takeIf { it == here() }
    }
    /** The worlds a character can be on from here: this world's account group, listed (and this world itself). */
    fun worlds(): List<WorldRow> {
        val all = rows(); val me = here()
        val group = WorldGroups.groupOf(all, me)
        return all.filter { it.group == group && (!it.unlisted || it.id == me) }
    }
    fun full(c: Char) = "${c.name}@${worldName(c.world)}"

    // ---- who owns what ----

    /** The account [name] belongs to: the one it is linked to, else its own. */
    fun owner(name: String): String = McpTokens.ownerOf(key(name)) ?: key(name)
    /** The names [account] owns: its own, then those linked to it. */
    fun names(account: String): List<String> = listOf(key(account)) + McpTokens.linked(account)

    private const val ACCOUNT_OF = "characters:account"
    /** The account [player] is a character of ([owner]), read once a login. */
    fun accountOf(player: core.game.node.entity.player.Player): String =
        player.getAttribute<String?>(ACCOUNT_OF, null) ?: owner(player.username).also { player.setAttribute(ACCOUNT_OF, it) }

    /** Whether [player] is played now by its account's own AI with no client (the agent layer's `login`): an AI
     *  character, not a person at a client (a person's co-pilot plays at their client, so it is still them) and not a
     *  server bot. */
    fun aiDriven(player: core.game.node.entity.player.Player): Boolean = !player.isArtificial && platform.agent.PlayerMcp.headless(player.username)

    /** [account]'s characters on every world, oldest first. */
    fun of(account: String): List<Char> {
        val names = names(account)
        return db { c ->
            c.prepareStatement("SELECT name, world, combat, total, created FROM $TABLE WHERE name IN (${names.joinToString(",") { "?" }}) ORDER BY created, name, world").use { s ->
                names.forEachIndexed { i, n -> s.setString(i + 1, n) }
                s.executeQuery().use { r -> generateSequence { if (r.next()) Char(r.getString(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getLong(5)) else null }.toList() }
            }
        } ?: emptyList()
    }

    /** Every character recorded on [world]. */
    fun on(world: Int): List<Char> = db { c ->
        c.prepareStatement("SELECT name, world, combat, total, created FROM $TABLE WHERE world = ?").use { s ->
            s.setInt(1, world)
            s.executeQuery().use { r -> generateSequence { if (r.next()) Char(r.getString(1), r.getInt(2), r.getInt(3), r.getInt(4), r.getLong(5)) else null }.toList() }
        }
    } ?: emptyList()

    /** What a sign-in may be given to play ([McpTokens.Scope]): [of]'s, and the account's own name on this world, which a
     *  call with no `character` plays, if no world has recorded it yet. */
    fun choices(account: String): List<Char> = of(account).let { all ->
        if (all.any { it.name == key(account) }) all else listOf(Char(key(account), here(), 3, 0, 0)) + all
    }

    /** Thrown with what to tell the caller. */
    class Refused(message: String) : Exception(message)

    /**
     * The character [given] names among [account]'s: `name@world`, or a bare name the account has on one world only (on
     * none yet: this world, as before characters had worlds). Several: refused with the choices, so the caller asks.
     */
    fun resolve(account: String, given: String?): Pair<String, Int> {
        val raw = given?.trim().orEmpty()
        if (raw.isEmpty()) return key(account) to here()
        val name = key(raw.substringBefore('@'))
        if (name !in names(account)) throw Refused("$name is not one of your characters: ${of(account).joinToString { full(it) }.ifEmpty { "you have none yet" }}")
        if ('@' in raw) {
            val w = raw.substringAfter('@')
            val id = worldId(w) ?: throw Refused("no world named $w: ${worlds().joinToString { worldKey(it) }}")
            return name to id
        }
        val on = of(account).filter { it.name == name }
        return when (on.size) {
            0 -> name to here()
            1 -> name to on[0].world
            else -> throw Refused("$name is on ${on.size} worlds; say which: ${on.joinToString { full(it) }}")
        }
    }

    // ---- what each world records ----

    /** [name] played world [world]: its character is recorded there (once a world start). */
    fun seen(name: String, world: Int = here(), now: Long = System.currentTimeMillis()) {
        val k = key(name)
        if (k.isEmpty() || !known.add("$k@$world")) return
        try { db { c -> add(c, k, world, now) } } catch (e: Exception) { known.remove("$k@$world") }
    }

    private fun add(c: Connection, name: String, world: Int, now: Long, combat: Int = 3, total: Int = 0): Boolean {
        val there = c.prepareStatement("SELECT 1 FROM $TABLE WHERE name = ? AND world = ?").use { s -> s.setString(1, name); s.setInt(2, world); s.executeQuery().use { it.next() } }
        if (there) return false
        c.prepareStatement("INSERT INTO $TABLE (name, world, created, combat, total) VALUES (?, ?, ?, ?, ?)").use {
            it.setString(1, name); it.setInt(2, world); it.setLong(3, now); it.setInt(4, combat); it.setInt(5, total); it.executeUpdate()
        }
        return true
    }

    /** At start: every save of this world's [dir] is a character here (the characters from before accounts). */
    fun backfill(dir: File = File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players"), world: Int = here()): Int = db { c ->
        val have = c.prepareStatement("SELECT name FROM $TABLE WHERE world = ?").use { s ->
            s.setInt(1, world); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toSet() }
        }
        val saves = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().map { it.name.removeSuffix(".json") }.filter { it.length <= 12 && it !in have }
        saves.forEach { n -> c.prepareStatement("INSERT INTO $TABLE (name, world, created, combat, total) VALUES (?, ?, ?, 3, 0)").use { it.setString(1, n); it.setInt(2, world); it.setLong(3, File(dir, "$n.json").lastModified()); it.executeUpdate() } }
        known.addAll((have + saves).map { "$it@$world" })
        saves.size
    } ?: 0

    /** The levels this world's hiscores read from saves that moved: what an account's list shows. */
    fun levels(rows: Map<String, Pair<Int, Int>>, world: Int = here()) {
        if (rows.isEmpty()) return
        db { c ->
            c.prepareStatement("UPDATE $TABLE SET combat = ?, total = ? WHERE name = ? AND world = ?").use { s ->
                for ((name, lv) in rows) { s.setInt(1, lv.first); s.setInt(2, lv.second); s.setString(3, name); s.setInt(4, world); s.executeUpdate() }
            }
        }
    }

    // ---- making ----

    /**
     * A new character [raw] on world [world] for [account]: a name the account owns gets the world added; a free name is
     * made a login of its own (a password nobody knows: the account's logs it in) and linked to the account. At most
     * [MAX] characters an account and [PER_DAY] new a day ([address] is the caller's, kept for the log). The character is
     * made in the world at its first login. [fresh]: only a name with no character on any world (an agent's: a name of
     * the player's on another world would be the agent's, and kept online it would turn the player's own login away).
     */
    fun create(account: String, world: Int, raw: String, address: String, now: Long = System.currentTimeMillis(), fresh: Boolean = false): Char {
        val owner = key(account)
        val name = key(raw)
        refusal(owner, world, name, now, fresh)?.let { throw Refused(it) }
        if (name !in names(owner)) {
            // a signed-in account's characters count against its own limits ([PER_DAY], [MAX]: [refusal]), not the address's
            // new-account limit, which holds back strangers' sign-ups: a crew of agents is made from one machine
            if (!makeLogin(name)) throw Refused("the character could not be made; try again")
            McpTokens.adopt(owner, name, now)
            db { c ->
                c.prepareStatement("DELETE FROM $NOPASS WHERE name = ?").use { it.setString(1, name); it.executeUpdate() }
                c.prepareStatement("INSERT INTO $NOPASS (name) VALUES (?)").use { it.setString(1, name); it.executeUpdate() }
            }
        }
        db { c ->
            add(c, name, world, now, 3, 0)
            c.prepareStatement("INSERT INTO $MADE (owner, at) VALUES (?, ?)").use { it.setString(1, owner); it.setLong(2, now); it.executeUpdate() }
        } ?: throw Refused("this world keeps no accounts")
        platform.live.NewAccounts.made(name, address, platform.live.NewAccounts.CHARACTER, owner) // told to staff where world.new_account_posts is on
        return Char(name, world, 3, 0, now)
    }

    /** Why [create] refuses [account] the character [name]@[world], or null; its limits counted for [more] new ones at once. */
    fun refusal(account: String, world: Int, name: String, now: Long = System.currentTimeMillis(), fresh: Boolean = false, more: Int = 1): String? {
        val owner = key(account)
        if (AccountRegister.invalidUsername(name)) return "names are 1-12 letters, numbers and spaces"
        if (worlds().none { it.id == world }) return "characters are made on ${worlds().joinToString { worldKey(it) }}"
        val mine = of(owner)
        if (mine.any { it.name == name && it.world == world }) return "you have $name@${worldName(world)} already"
        if (mine.size + more > MAX) return "an account holds at most $MAX characters"
        if (madeSince(owner, now - DAY_MS) + more > PER_DAY) return "at most $PER_DAY new characters a day; try again tomorrow"
        val owned = name in names(owner)
        if (fresh && owned) return "an agent makes only new names: $name is a character of this account already"
        if (!owned && (owner(name) != name || !free(name))) return "$name is taken"
        return null
    }

    /** [name]@[world] starts as [mode] (an IronmanMode's name) at its first login, as the Magic Tutor's pick would have it. */
    fun chose(name: String, world: Int, mode: String) {
        db { c ->
            c.prepareStatement("DELETE FROM $MODE WHERE name = ? AND world = ?").use { it.setString(1, key(name)); it.setInt(2, world); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $MODE (name, world, mode) VALUES (?, ?, ?)").use { it.setString(1, key(name)); it.setInt(2, world); it.setString(3, mode); it.executeUpdate() }
        }
    }

    /** The mode [chose] gave [name]@[world], or null. */
    fun chosen(name: String, world: Int = here()): String? = db { c ->
        c.prepareStatement("SELECT mode FROM $MODE WHERE name = ? AND world = ?").use { s -> s.setString(1, key(name)); s.setInt(2, world); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
    }

    private fun madeSince(owner: String, since: Long): Int = db { c ->
        c.prepareStatement("SELECT COUNT(*) FROM $MADE WHERE owner = ? AND at > ?").use { s -> s.setString(1, owner); s.setLong(2, since); s.executeQuery().use { r -> r.next(); r.getInt(1) } }
    } ?: 0

    /** Whether [name]'s own password is one nobody knows (made by [create], none set since). */
    fun noPassword(name: String): Boolean = db { c ->
        c.prepareStatement("SELECT 1 FROM $NOPASS WHERE name = ?").use { s -> s.setString(1, key(name)); s.executeQuery().use { it.next() } }
    } ?: false

    /** [name] has a password of its own now. */
    fun passwordSet(name: String) {
        db { c -> c.prepareStatement("DELETE FROM $NOPASS WHERE name = ?").use { it.setString(1, key(name)); it.executeUpdate() } }
    }

    /** Whether [account] may hold [more] characters besides its own (a name linked to it brings its worlds). */
    fun room(account: String, more: Int): Boolean = of(account).size + more <= MAX

    /** [name]'s characters, any account's. */
    fun worldsOf(name: String): List<Int> = db { c ->
        c.prepareStatement("SELECT world FROM $TABLE WHERE name = ?").use { s -> s.setString(1, key(name)); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getInt(1) else null }.toList() } }
    } ?: emptyList()

    /** [name]@[world] is no more (deleted): its row and its driven mark go. */
    fun remove(name: String, world: Int) {
        db { c ->
            for (t in listOf(TABLE, DRIVEN, MODE)) c.prepareStatement("DELETE FROM $t WHERE name = ? AND world = ?").use { it.setString(1, key(name)); it.setInt(2, world); it.executeUpdate() }
        }
        // its last world gone, the name's made-without-a-password mark goes too: a new character of the name starts clean
        if (worldsOf(name).isEmpty()) passwordSet(name)
        known.remove("${key(name)}@$world")
        AccountAgents.forget(name, world) // a new character of the name there is its player's again
    }

    // ---- who is driving ----

    /**
     * [owner]'s AI plays [name]@[world] now: its mark is set (beaten at most once a minute). Refused when that would be
     * more than [AI_MAX] characters of the account's at once, on every world together.
     */
    fun drive(owner: String, name: String, world: Int = here(), now: Long = System.currentTimeMillis()) {
        val id = "${key(name)}@$world"
        if (now - (beats[id] ?: 0L) < BEAT_MS) return
        db { c ->
            // Two worlds can admit the same account at the same instant. Take its row lock
            // before counting, including on the very first login. SQLite serializes writers.
            c.autoCommit = false
            try {
                val lock = if (c.metaData.databaseProductName == "SQLite")
                    "INSERT OR IGNORE INTO academy_drive_lock(owner) VALUES (?)"
                else "INSERT INTO academy_drive_lock(owner) VALUES (?) ON DUPLICATE KEY UPDATE owner = VALUES(owner)"
                c.prepareStatement(lock).use { it.setString(1, key(owner)); it.executeUpdate() }
                val others = c.prepareStatement("SELECT COUNT(*) FROM $DRIVEN WHERE owner = ? AND at > ? AND NOT (name = ? AND world = ?)").use { s ->
                    s.setString(1, key(owner)); s.setLong(2, now - DRIVE_MS); s.setString(3, key(name)); s.setInt(4, world); s.executeQuery().use { r -> r.next(); r.getInt(1) }
                }
                val mine = c.prepareStatement("SELECT at FROM $DRIVEN WHERE name = ? AND world = ?").use { s -> s.setString(1, key(name)); s.setInt(2, world); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null } }
                val most = AI_MAX
                if ((mine == null || mine <= now - DRIVE_MS) && others >= most)
                    throw Refused("your AI plays $others characters already (at most $most at once on this world now): log one out first")
                if (mine == null) c.prepareStatement("INSERT INTO $DRIVEN (name, world, owner, at) VALUES (?, ?, ?, ?)").use { it.setString(1, key(name)); it.setInt(2, world); it.setString(3, key(owner)); it.setLong(4, now); it.executeUpdate() }
                else c.prepareStatement("UPDATE $DRIVEN SET at = ?, owner = ? WHERE name = ? AND world = ?").use { it.setLong(1, now); it.setString(2, key(owner)); it.setString(3, key(name)); it.setInt(4, world); it.executeUpdate() }
                c.commit()
            } catch (e: Exception) {
                c.rollback()
                throw e
            } finally { c.autoCommit = true }
        }
        beats[id] = now
    }

    /** Thrown when another sign-in holds the character. */
    class Held(message: String) : Exception(message)
    /** Which sign-in (its token's hash) drives each character of this world, and when it last acted. In memory: a
     *  character's calls all run on its own world (another world carries them here). */
    private val holders = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    /**
     * [holder] (a token's hash) drives [name]@[world]: one sign-in at a time. Refused while another
     * holds it, until that one lets it go ([undrive]: its logout, its revoke, five quiet minutes) or [DRIVE_MS] pass
     * without its acting. The person's own client login still takes it over (PlayerMcp.yieldTo).
     */
    fun hold(holder: String, name: String, world: Int = here(), now: Long = System.currentTimeMillis()) {
        holders.compute("${key(name)}@$world") { _, h ->
            if (h != null && h.first != holder && now - h.second < DRIVE_MS) throw Held("${key(name)}@${worldName(world)} is being played by another of your AI sign-ins; it is free once that one logs out or goes quiet")
            holder to now
        }
    }

    /** The AI let [name]@[world] go. */
    fun undrive(name: String, world: Int = here()) {
        holders.remove("${key(name)}@$world")
        beats.remove("${key(name)}@$world")
        try { db { c -> c.prepareStatement("DELETE FROM $DRIVEN WHERE name = ? AND world = ?").use { it.setString(1, key(name)); it.setInt(2, world); it.executeUpdate() } } } catch (_: Exception) {}
    }

    /** The characters an AI plays now, as "name@worldId". */
    private fun driven(c: Connection, now: Long): Set<String> =
        c.prepareStatement("SELECT name, world FROM $DRIVEN WHERE at > ?").use { s -> s.setLong(1, now - DRIVE_MS); s.executeQuery().use { r -> generateSequence { if (r.next()) "${r.getString(1)}@${r.getInt(2)}" else null }.toSet() } }

    /** The world each of [names] is online in (members.online and lastWorld, the login lock's); none without the table. */
    private fun online(c: Connection, names: List<String>): Map<String, Int> = try {
        c.prepareStatement("SELECT username, lastWorld FROM members WHERE online = 1 AND username IN (${names.joinToString(",") { "?" }})").use { s ->
            names.forEachIndexed { i, n -> s.setString(i + 1, n) }
            s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) to r.getInt(2) else null }.toMap() }
        }
    } catch (e: Exception) { emptyMap() }

    /** The world [name] is online in now (the login lock's), or 0. */
    fun onlineIn(name: String): Int = db { c -> online(c, listOf(key(name)))[key(name)] } ?: 0

    /** [account]'s characters as the list shows them: name@world, the world, levels, online, and who is driving (you,
     *  your AI, nobody). [here] adds what this world knows that the database may not yet (who is in it now). */
    fun view(account: String, now: Long = System.currentTimeMillis(), here: (String) -> String? = { null }): List<Map<String, Any?>> {
        val list = of(account)
        if (list.isEmpty()) return emptyList()
        val (ai, on) = db { c -> driven(c, now) to online(c, list.map { it.name }.distinct()) } ?: (emptySet<String>() to emptyMap())
        return list.map { ch ->
            val local = if (ch.world == here()) here(ch.name) else null
            val online = local != null || on[ch.name] == ch.world
            val driver = when { local == "ai" || "${ch.name}@${ch.world}" in ai -> "ai"; online -> "you"; else -> "nobody" }
            // the stored levels are the last hiscores write's: one in this world now is read as it stands
            val live = if (ch.world == here()) core.game.world.repository.Repository.getPlayerByName(ch.name)?.takeIf { it.isPlaying } else null
            mapOf("character" to full(ch), "name" to ch.name, "world" to worldName(ch.world), "worldId" to ch.world,
                "number" to WorldGroups.number(rows(), ch.world), "combat" to (live?.properties?.currentCombatLevel ?: ch.combat), "total" to (live?.skills?.totalLevel ?: ch.total), "online" to online, "driver" to driver)
        }
    }

    // ---- the client's login screen ----

    /** Wrong login tokens at [handle], by address: a guess is a guess at 119 bits, but each costs a lookup. */
    @Volatile var guesses = platform.live.Guesses(perAddress = 10, inAll = Int.MAX_VALUE)

    /**
     * The client's character list, its "Remember me" token the proof (POST JSON, never the password):
     * - /api/characters {player, token}: {account, characters: [view's], worlds: [{world, id, number}]}.
     * - /api/characters/create {player, token, world, name}: {character} (the limits and rules of [create]).
     * - /api/characters/link {player, token, character, characterPassword}: a character made before accounts joins this
     *   one with its own password, once (the website's Account page does the same: platform.live.Account.attach); one with
     *   two-factor on gives its `code` too.
     * - /api/characters/delete {player, token, password, character, confirm, code?}: the website's delete_character
     *   (platform.live.Account.deleteCharacter): the token finds the account, its password (and its code where
     *   two-factor is on) confirms it.
     * The token must be the account's own: a character's name linked to another account is told to log in with that one.
     */
    fun handle(ex: com.sun.net.httpserver.HttpExchange) {
        if (ex.requestMethod != "POST") return platform.live.Http.json(ex, mapOf("error" to "POST"), 405)
        val b = platform.live.Http.body(ex)
        val address = platform.live.Access.address(ex)
        val player = key(b["player"]?.toString() ?: "")
        if (guesses.blocked(address)) return platform.live.Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429)
        if (player.isEmpty() || !LoginTokens.check(player, b["token"]?.toString() ?: "")) {
            guesses.wrong(address)
            return platform.live.Http.json(ex, mapOf("error" to "log in again with your password"), 401)
        }
        val account = owner(player)
        if (account != player) return platform.live.Http.json(ex, mapOf("error" to "$player is a character of the account $account: log in with $account to see its characters", "account" to account), 409)
        if (ex.requestURI.path.endsWith("/link")) {
            val other = key(b["character"]?.toString() ?: "")
            // its password is a guess like any other: counted by the caller's address and by the name guessed at
            if (McpTokens.guesses.blocked(address) || McpTokens.targets.blocked(McpTokens.target(other, address))) return platform.live.Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429)
            if (other.isEmpty() || !McpTokens.password(other, b["characterPassword"]?.toString() ?: "")) {
                McpTokens.guesses.wrong(address); if (other.isNotEmpty()) McpTokens.targets.wrong(McpTokens.target(other, address))
                return platform.live.Http.json(ex, mapOf("error" to "wrong name or password for that character"), 401)
            }
            if (!McpTokens.coded(ex, b, other, "$other has two-factor on: add it on the website's Account page.")) return
            return McpTokens.link(account, other)?.let { platform.live.Http.json(ex, mapOf("error" to it), 409) }
                ?: platform.live.Http.json(ex, mapOf("account" to account, "linked" to other, "characters" to view(account)))
        }
        if (ex.requestURI.path.endsWith("/delete")) {
            fun s(key: String) = b[key]?.toString() ?: ""
            val (status, answer) = platform.live.Account.deleteCharacter(account, s("password"), s("character"), s("confirm"), address, s("code"))
            return platform.live.Http.json(ex, answer, status)
        }
        if (ex.requestURI.path.endsWith("/create")) {
            val world = worldId(b["world"]?.toString() ?: "") ?: return platform.live.Http.json(ex, mapOf("error" to "no such world"), 400)
            return try { platform.live.Http.json(ex, mapOf("character" to full(create(account, world, b["name"]?.toString() ?: "", address)))) }
                catch (e: Refused) { platform.live.Http.json(ex, mapOf("error" to e.message), 409) }
        }
        platform.live.Http.json(ex, mapOf("account" to account, "characters" to view(account),
            "worlds" to worlds().map { mapOf("world" to worldKey(it), "id" to it.id, "number" to it.number) }))
    }

    // ---- the other worlds ----

    /** POSTs [body] to [path] on world [world]'s agent layer with [headers]: (status, text); null when it is not reachable from here. */
    @Volatile var forward: (world: Int, path: String, body: String, headers: Map<String, String>) -> Pair<Int, String>? = { world, path, body, headers ->
        agents()[world]?.let { base ->
            val c = URL(base + path).openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 120_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
        }
    }
}
