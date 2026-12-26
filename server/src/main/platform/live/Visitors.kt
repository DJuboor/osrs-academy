package platform.live

import core.ServerConstants
import core.game.node.entity.player.info.PlayerMonitor
import core.game.world.repository.Repository
import platform.accounts.Characters
import java.io.File

/**
 * Who has played this world and who is on it now (the staff portal's Players page): one row an account, a person's
 * characters and their own AI's together. The house's own (its residents, the RL and Ladder characters, the load test's)
 * are no visitors: they are counted online and listed nowhere.
 */
object Visitors {
    const val DAYS = 14
    private const val DAY_MS = 86_400_000L
    /** The names the load test signs in with. */
    private val LOAD = Regex("load\\d+")

    fun house(name: String): Boolean = Academy.kind(name) == "resident" || Ladder.house(name) || LOAD.matches(name)

    /** An address that tells a home: the agent layer's own logins ("agent") and this machine's do not. */
    internal fun home(address: String) = address.count { it == '.' } == 3 && !address.startsWith("127.") || address.count { it == ':' } > 1 && address != "::1"

    private fun how(person: Boolean, ai: Boolean) = when { person && ai -> "both"; person -> "person"; ai -> "ai"; else -> null }

    /** Seconds [name] has been played: the live count while it is on, else its save's. */
    private fun played(name: String): Long = Repository.getPlayerByName(name)?.let { platform.scaling.Telemetry.played(it).toLong() }
        ?: File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players", "$name.json").takeIf { it.isFile }?.let { Academy.saved(it)?.played } ?: 0L

    /**
     * The page: `now` ([Actor.counts]), `players` (last seen first), `days` (how many signed in on each of the
     * last [DAYS] days, UTC, oldest first, and their `accounts`, so the portal counts one on two worlds once). A row holds its `characters`, each with its
     * own `how`, `online`, `last` and time played. It is `ours` when it is staff, or signed in from an address a staff account
     * did ([addresses]: only then does `near` name that account). [playing]: who is on now and as which [Actor.kind].
     */
    fun page(addresses: Boolean, staff: Set<String>, playing: Map<String, String>, counts: Map<String, Int>, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val signIns = PlayerMonitor.signIns()
        val here = Characters.here()
        val visitors = Characters.on(here).filter { !house(it.name) }
        val owner = visitors.map { it.name }.distinct().associateWith(Characters::owner) // a query each: the visitors' alone
        val accounts = visitors.groupBy { owner.getValue(it.name) }
        val homes = HashMap<String, String>()
        for (s in signIns) (owner[s.player] ?: s.player).let { if (it in staff && home(s.address)) homes.putIfAbsent(s.address, it) }
        val byAccount = signIns.filter { it.player in owner }.groupBy { owner.getValue(it.player) }
        val lastOf = signIns.groupBy { it.player }.mapValues { (_, l) -> l.maxOf { it.last } }
        val rows = accounts.map { (account, chars) ->
            val each = chars.groupBy { it.name }.map { (name, c) ->
                val on = playing[name]
                linkedMapOf("name" to name, "how" to how(Academy.isPerson(name), Academy.isPlayersAi(name)),
                    "online" to on?.let { if (it == Actor.HUMANS) "person" else "ai" },
                    "first" to c.minOf { it.created }, "last" to (if (on != null) now else lastOf[name]), "playedS" to played(name), "total" to c.maxOf { it.total })
            }.sortedByDescending { it["last"] as Long? ?: 0L }
            val seen = byAccount[account].orEmpty()
            val near = seen.firstNotNullOfOrNull { homes[it.address] }?.takeIf { it != account }
            val on = each.mapNotNull { it["online"] }
            linkedMapOf("account" to account, "characters" to each, "how" to how(chars.any { Academy.isPerson(it.name) }, chars.any { Academy.isPlayersAi(it.name) }),
                "online" to (if ("person" in on) "person" else on.firstOrNull()),
                "first" to chars.minOf { it.created }, "last" to each.maxOf { it["last"] as Long? ?: 0L }.takeIf { it > 0 },
                "playedS" to each.sumOf { it["playedS"] as Long }, "total" to chars.maxOf { it.total },
                "ours" to (account in staff || near != null), "staff" to (account in staff), "near" to near.takeIf { addresses })
        }.sortedWith(compareByDescending<Map<String, Any?>> { it["online"] != null }.thenByDescending { it["last"] as Long? ?: 0L })
        val ours = rows.filter { it["ours"] == true }.map { it["account"] }.toSet()
        val today = now / DAY_MS
        val daily = PlayerMonitor.signInDays(now - DAYS * DAY_MS).mapNotNull { (n, day) -> owner[n]?.let { it to day } }.distinct().groupBy({ it.second }, { it.first })
        return linkedMapOf("ok" to true, "now" to counts, "players" to rows,
            "days" to (today - DAYS + 1..today).map { d -> mapOf("day" to java.time.LocalDate.ofEpochDay(d).toString(), "visitors" to daily[d].orEmpty().count { it !in ours }, "ours" to daily[d].orEmpty().count { it in ours }, "accounts" to daily[d].orEmpty()) })
    }
}
