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
    private fun home(address: String) = address.count { it == '.' } == 3 && !address.startsWith("127.") || address.count { it == ':' } > 1 && address != "::1"

    /**
     * The page: `now` ([Actor.counts]), `players` (last seen first), `days` (the accounts that signed in on each of the
     * last [DAYS] days, UTC, oldest first). A row is `ours` when it is staff, or signed in from an address a staff account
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
        val rows = accounts.map { (account, chars) ->
            val names = chars.map { it.name }.distinct()
            val seen = byAccount[account].orEmpty()
            val on = names.mapNotNull { n -> playing[n] }
            val near = seen.firstNotNullOfOrNull { homes[it.address] }?.takeIf { it != account }
            val person = names.any(Academy::isPerson); val ai = names.any(Academy::isPlayersAi)
            val played = names.sumOf { n -> Repository.getPlayerByName(n)?.let { platform.scaling.Telemetry.played(it).toLong() }
                ?: File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players", "$n.json").takeIf { it.isFile }?.let { Academy.saved(it)?.played } ?: 0L }
            linkedMapOf("account" to account, "characters" to names, "how" to when { person && ai -> "both"; person -> "person"; ai -> "ai"; else -> null },
                "online" to (on.firstOrNull { it == Actor.HUMANS }?.let { "person" } ?: on.firstOrNull()?.let { "ai" }),
                "first" to chars.minOf { it.created }, "last" to (if (on.isNotEmpty()) now else seen.maxOfOrNull { it.last }),
                "playedS" to played, "total" to chars.maxOf { it.total }, "combat" to chars.maxOf { it.combat },
                "ours" to (account in staff || near != null), "staff" to (account in staff), "near" to near.takeIf { addresses })
        }.sortedWith(compareByDescending<Map<String, Any?>> { it["online"] != null }.thenByDescending { it["last"] as Long? ?: 0L })
        val ours = rows.filter { it["ours"] == true }.map { it["account"] }.toSet()
        val today = now / DAY_MS
        val daily = PlayerMonitor.signInDays(now - DAYS * DAY_MS).mapNotNull { (n, day) -> owner[n]?.let { it to day } }.distinct().groupBy({ it.second }, { it.first })
        return linkedMapOf("ok" to true, "now" to counts, "players" to rows,
            "days" to (today - DAYS + 1..today).map { d -> mapOf("day" to java.time.LocalDate.ofEpochDay(d).toString(), "visitors" to daily[d].orEmpty().count { it !in ours }, "ours" to daily[d].orEmpty().count { it in ours }) })
    }
}
