package content.system.groupfinder

import com.sun.net.httpserver.HttpExchange
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.MapDistance
import org.json.simple.JSONValue
import platform.live.Access
import platform.live.Http
import platform.live.Live
import platform.relay.Crossing
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * What a group's members are told of each other for the client's Party Panel: name, hitpoints and prayer (now and most),
 * whether they are near, on another floor or away, and their tile for the world map, which alone is no change to read
 * (the client asks again while its map shows). Looked at every tick a group exists (GroupFinder.tick); when a
 * member's answer differs from the last, varp [VARP_CHANGED] counts up and their client reads it (GET /api/client/party,
 * their own route). A member is only ever told of their own group.
 */
object PartyStatus {
    /** Counts the answer's changes, from 1; 0 outside a group. The client's PartyPanelPlugin.CHANGED. */
    const val VARP_CHANGED = 3989
    private const val EMPTY = """{"members":[]}"""

    /** Each member's answer by their key, read off the game thread, and that answer without the tiles, to see it change. */
    private val answers = ConcurrentHashMap<String, String>()
    private val last = HashMap<String, List<Map<String, Any?>>>()

    fun answer(player: String): String = answers[Live.key(player)] ?: EMPTY

    /** What [told] was, a moment ago, of those still on the server before this one: the port their client asks is this one's. */
    @Volatile var there = emptyMap<String, List<String?>>()

    /** GET /api/client/party?player=. */
    fun handle(ex: HttpExchange) {
        val player = Http.query(ex)["player"] ?: ""
        val (key, said) = there[Live.key(player)]?.takeIf { Crossing.elsewhere(Live.key(player)) } ?: listOf(null, null)
        if (Access.requirePlayer(ex, player, key)) Http.jsonText(ex, said ?: answer(player))
    }

    /** The session key and the answer of each player in a group here, for the server that has the port ([there]). */
    fun told(): Map<String, List<String?>> = GroupFinder.groups.values.flatMap { it.members }.filter { !it.bot }.mapNotNull { it.player }
        .associate { Live.key(it) to listOf(it.getAttribute<String?>(Access.KEY_ATTR, null), answer(it.name)) }

    /** The bars of [g]'s people as they are now, those another server has as they last were, by name: for the server one of them goes to. */
    fun bars(g: GroupFinder.Group): Map<String, Map<String, Any?>> = g.bars + g.members.mapNotNull { m -> m.player?.takeIf { !m.bot }?.let { m.name to bars(it) } }

    fun tick(g: GroupFinder.Group) {
        val players = g.members.mapNotNull { it.player }
        if (!Crossing.leaving && !Crossing.coming) g.bars.clear() // the update is over
        // those still, or already, on the other server of an update: their last known bars till all are on one again
        val others = g.bars.filterKeys { n -> (Crossing.leaving || Crossing.elsewhere(n)) && g.members.none { it.name == n } }.values
        for (m in g.members) {
            val p = m.player ?: continue
            if (m.bot) continue
            val status = players.map { status(it, p) } + others
            answers[Live.key(p)] = JSONValue.toJSONString(mapOf("members" to status.zip(players) { s, o -> s + mapOf("x" to o.location.x, "y" to o.location.y, "z" to o.location.z) } + others))
            if (last.put(Live.key(p), status) != status) setVarp(p, VARP_CHANGED, getVarp(p, VARP_CHANGED) % 1_000_000 + 1)
        }
    }

    /** [p] is in no group. */
    fun gone(p: Player) {
        answers.remove(Live.key(p))
        last.remove(Live.key(p))
        setVarp(p, VARP_CHANGED, 0)
    }

    /** [p]'s bars for someone who does not see them. */
    fun bars(p: Player): Map<String, Any?> = mapOf(
        "name" to core.tools.StringUtils.formatDisplayName(p.username),
        "hp" to p.skills.lifepoints, "maxHp" to p.skills.maximumLifepoints,
        "prayer" to ceil(p.skills.prayerPoints).toInt(), "maxPrayer" to p.skills.getStaticLevel(Skills.PRAYER),
        "where" to "away")

    private fun status(p: Player, seenBy: Player) = bars(p) + mapOf(
        "where" to when {
            maxOf(Math.abs(p.location.x - seenBy.location.x), Math.abs(p.location.y - seenBy.location.y)) > MapDistance.RENDERING.distance -> "away"
            p.location.z != seenBy.location.z -> "floor"
            else -> "here"
        })
}
