package platform.live

import com.sun.net.httpserver.HttpExchange
import core.api.LoginListener
import core.api.LogoutListener
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import java.time.OffsetDateTime

/**
 * The client's Updates panel (its plugin `updates`): the last [SHOWN] ships of the deploy history ([ClientJar.ships]), newest
 * first, each with its time, version, headline and notes. GET /api/client/updates is the list for anyone; with a player's name
 * and session key GET /api/player/updates marks as new what shipped since that player last logged in.
 *
 * A login within [APART] of leaving is the same visit (a lost connection, a hop, a world that moved for an update), so it
 * does not clear the marks; an AI's login never counts as its player's.
 */
class Updates : LoginListener, LogoutListener {
    override fun login(player: Player) { if (person(player) && arrived(player, System.currentTimeMillis())) LoginTips.visit(player) }
    override fun logout(player: Player) { if (person(player)) setAttribute(player, LEFT, System.currentTimeMillis()) }

    private fun person(p: Player) = !p.isArtificial && p.session !is platform.agent.AgentSession

    companion object {
        const val SHOWN = 20
        const val APART = 30 * 60_000L
        /** When this visit began, when the one before it did, and when the player last left. */
        private const val VISIT = "/save:academy:updates-visit"
        private const val SINCE = "/save:academy:updates-since"
        private const val LEFT = "/save:academy:updates-left"

        private fun at(p: Player, key: String): Long = (p.getAttribute<Any?>(key.removePrefix("/save:"), null) as? Number)?.toLong() ?: 0L

        /** [p] logged in at [now]: whether a visit began with it. */
        internal fun arrived(p: Player, now: Long): Boolean {
            val visit = at(p, VISIT)
            if (visit > 0 && now - at(p, LEFT) < APART) return false
            setAttribute(p, SINCE, if (visit > 0) visit else now)
            setAttribute(p, VISIT, now)
            return true
        }

        /** When [p] last logged in before this visit; now for a first one, to which nothing is new. */
        internal fun since(p: Player): Long = at(p, SINCE)

        /** A ship's notes as the panel lists them: the post's bullets and sentences, without its headline, sections, picture or bold. */
        internal fun bullets(notes: Any?): List<String> = (notes as? List<*>).orEmpty().map { it.toString().trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("image:") }
            .map { it.replace("**", "").replace(Regex("^[-•>*] *"), "") }

        private fun time(ship: Map<*, *>): Long = try { OffsetDateTime.parse(ship["time"].toString()).toInstant().toEpochMilli() } catch (e: Exception) { 0L }

        /** The newest [SHOWN] of [ships] (oldest first) that say what they changed, newest first; new: shipped after [since] (null: nobody's list, nothing is). */
        internal fun list(ships: List<Map<*, *>>, since: Long?): List<Map<String, Any?>> = ships.filter { !it["line"]?.toString().isNullOrBlank() }.takeLast(SHOWN).asReversed().map { s ->
            val at = time(s)
            mapOf("time" to at, "version" to s["version"], "title" to s["line"], "notes" to bullets(s["notes"]), "new" to (since != null && at > since))
        }

        fun handle(ex: HttpExchange, name: String?) {
            val since = name?.let { n -> try { platform.agent.Agents.onGame { Repository.getPlayerByName(n)?.let(::since) }.get(5, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { null } }
            Http.json(ex, mapOf("updates" to list(ClientJar.ships(), since)))
        }
    }
}
