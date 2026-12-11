package content.quest.tailoftwocats

import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_LOCATOR
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

/**
 * Bob, the black cat who walks where he likes. One Bob lives in the world; each day (UTC) he wanders around a
 * different one of his haunts: the three places he is known to get stuck (Catherby's archery shop, inside Draynor
 * Manor's north fence, Varrock's west anvil) and the places his own chat names. The enchanted catspeak amulet points
 * at wherever he is.
 */
object TwoCatsBob {
    const val BOB = 1091
    const val WANDER = 8

    /** Each haunt: its tile, and the name of BobChat's place chat for it (null: his standard chat). */
    class Haunt(val name: String, val tile: Location, val chat: String?)

    val HAUNTS = listOf(
        Haunt("Catherby archery shop", Location.create(2823, 3443, 0), null),
        Haunt("inside Draynor Manor's north fence", Location.create(3105, 3385, 0), null),
        Haunt("Varrock's west anvil building", Location.create(3188, 3422, 0), "Varrock"),
        Haunt("outside Unferth's house in Burthorpe", Location.create(2921, 3554, 0), null),
        Haunt("Falador, by the park", Location.create(2995, 3375, 0), "Falador"),
        Haunt("Lumbridge castle courtyard", Location.create(3222, 3222, 0), "Lumbridge"),
        Haunt("Taverley", Location.create(2895, 3443, 0), "Taverley"),
        Haunt("Port Sarim docks", Location.create(3027, 3217, 0), "Port Sarim"),
        Haunt("Seers' Village", Location.create(2725, 3484, 0), "Seers' Village"),
        Haunt("Ardougne market", Location.create(2662, 3307, 0), "Ardougne"),
    )

    private var bob: NPC? = null
    private var day = -1L

    fun today(): Haunt = HAUNTS[Math.floorMod(platform.clock.GameClock.localDate(ZoneOffset.UTC).toEpochDay(), HAUNTS.size.toLong()).toInt()] // academy: game clock

    /** The one Bob, moved to today's haunt when the day has turned. */
    fun npc(): NPC {
        val now = platform.clock.GameClock.localDate(ZoneOffset.UTC).toEpochDay() // academy: game clock
        val b = bob ?: NPC(BOB, today().tile).also { n ->
            n.isWalks = true
            n.setWalkRadius(WANDER)
            n.init()
            bob = n
            day = now
        }
        if (day != now) {
            day = now
            val tile = today().tile
            b.properties.spawnLocation = tile
            b.properties.teleportLocation = tile
        }
        return b
    }

    /** Which of the haunts Bob is nearest, for his place chat. */
    fun hauntAt(loc: Location): Haunt? = HAUNTS.minByOrNull { it.tile.getDistance(loc) }?.takeIf { it.tile.getDistance(loc) <= 20 }

    /** Bob's tile, for quest_helper and travel: the answer to "where is Bob?" the server holds. */
    fun target(): Map<String, Any?> {
        val l = npc().location
        return linkedMapOf("kind" to "npc", "name" to "Bob", "slug" to "npc/bob-cat", "x" to l.x, "y" to l.y, "z" to l.z)
    }

    // ---- the locator: interface 48, the cat's face ----
    const val LOCATOR = 48
    private const val NOSE = 4
    private val EYES_AND_MOUTH = intArrayOf(5, 6, 7)
    private const val ANTICLOCKWISE = 8
    private const val CLOCKWISE = 9
    /** The edge glow for each direction, north clockwise. */
    private val GLOW = intArrayOf(16, 20, 18, 21, 17, 22, 15, 19)
    private const val NOSE_ROTATE = 2675
    private const val NOSE_NORTH = 2676 // 2676 to 2683, north clockwise
    private const val EYES = 2684

    /** The direction from you to Bob, 0 north clockwise to 7 north-west. */
    fun directionTo(from: Location, to: Location): Int {
        val deg = Math.toDegrees(atan2((to.x - from.x).toDouble(), (to.y - from.y).toDouble()))
        return Math.floorMod(Math.round(deg / 45.0).toInt(), 8)
    }

    fun close(player: Player) = npc().location.let { it.z == player.location.z && max(abs(it.x - player.location.x), abs(it.y - player.location.y)) <= 12 }

    fun open(player: Player) {
        openInterface(player, LOCATOR)
        draw(player, false)
    }

    fun draw(player: Player, turning: Boolean) {
        val dir = getVarbit(player, VB_LOCATOR)
        if (turning) animateInterface(player, LOCATOR, NOSE, NOSE_ROTATE)
        animateInterface(player, LOCATOR, NOSE, NOSE_NORTH + dir)
        GLOW.forEachIndexed { d, c -> setComponentVisibility(player, LOCATOR, c, d != dir) }
        val found = close(player) || directionTo(player.location, npc().location) == dir
        for (c in EYES_AND_MOUTH) animateInterface(player, LOCATOR, c, if (found) EYES else -1)
    }

    fun turn(player: Player, by: Int) {
        setVarbit(player, VB_LOCATOR, Math.floorMod(getVarbit(player, VB_LOCATOR) + by, 8), true)
        draw(player, true)
    }
}

class TwoCatsBobListeners : InteractionListener, InterfaceListener, core.api.StartupListener, core.api.TickListener {
    override fun startup() { TwoCatsBob.npc() }

    private var ticks = 0
    override fun tick() { if (++ticks % 100 == 0) TwoCatsBob.npc() }

    override fun defineListeners() {
        on(ATailOfTwoCats.CATSPEAK_E, IntType.ITEM, "open", "operate") { player, _ ->
            TwoCatsBob.open(player)
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(TwoCatsBob.LOCATOR) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                8 -> TwoCatsBob.turn(player, -1)
                9 -> TwoCatsBob.turn(player, 1)
                else -> closeInterface(player)
            }
            return@on true
        }
    }
}
