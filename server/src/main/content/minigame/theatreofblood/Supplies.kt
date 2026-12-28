package content.minigame.theatreofblood

import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * What the vampyres send down to a team that entertains them. A chest stands by the way out of the Bloat's room and of Sotetseg's
 * once either is beaten: in normal mode [STOCK] for points, which a player has more of the less they fell and which last to the
 * second chest; in entry mode ten bandages. Entry mode's team has [AFTER_A_WIPE] bandages each to try again with, too.
 */
object Supplies {
    const val CHEST = 45036
    const val BANDAGES = 16679
    const val FULL_CHEST = 10
    const val AFTER_A_WIPE = 3
    /** The points of one who never fell on the way to a chest, and of one who fell in one of its two rooms. */
    const val MOST_POINTS = 13
    const val LEAST_POINTS = 6

    /** An item, its points, and how many of it a chest has for each player. Super energy stands for OSRS's stamina potion, which this world hasn't got. */
    class Sold(val id: Int, val points: Int, val most: Int = Int.MAX_VALUE)
    val STOCK = listOf(
        Sold(Items.SARADOMIN_BREW4_6685, 3), Sold(Items.SUPER_RESTORE4_3024, 3), Sold(Items.PRAYER_POTION4_2434, 2), Sold(Items.SUPER_ENERGY4_3016, 1, 1),
        Sold(Items.SHARK_385, 1), Sold(Items.SEA_TURTLE_397, 2), Sold(Items.MANTA_RAY_391, 2), Sold(Items.MUSHROOM_POTATO_7058, 1))

    /** One room's chest, and what each has had from it. */
    class Chest(val raid: Theatre.Raid, at: Location, rotation: Int, rooms: List<Theatre.Place>) {
        private val loc = addScenery(CHEST, at, rotation, 10)
        /** How often each has had each of [STOCK], or the bandages. */
        private val had = HashMap<Pair<Player, Int>, Int>()
        private val onion = HashSet<Player>()

        init {
            if (raid.mode == Mode.NORMAL) for (p in raid.party) when (rooms.count { p in raid.fell[it].orEmpty() }) {
                0 -> raid.points.merge(p, MOST_POINTS, Int::plus)
                1 -> raid.points.merge(p, LEAST_POINTS, Int::plus)
                else -> onion += p
            }
        }

        fun left(p: Player, id: Int, most: Int) = most - (had[p to id] ?: 0)

        fun open(p: Player) {
            if (raid.mode == Mode.ENTRY) {
                val n = minOf(left(p, BANDAGES, FULL_CHEST), freeSlots(p))
                when {
                    left(p, BANDAGES, FULL_CHEST) == 0 -> sendMessage(p, "The chest is empty.")
                    n == 0 -> sendMessage(p, "You don't have enough inventory space.")
                    else -> { take(p, BANDAGES, n); sendItemDialogue(p, BANDAGES, "The chest holds bandages. You take $n of them.") }
                }
            } else if (p in onion) {
                if (left(p, Items.ONION_1957, 1) == 0) sendMessage(p, "The chest is empty.")
                else if (freeSlots(p) == 0) sendMessage(p, "You don't have enough inventory space.")
                else { take(p, Items.ONION_1957, 1); sendItemDialogue(p, Items.ONION_1957, "An onion is all that your falling was worth.") }
            } else openDialogue(p, Buying(this))
        }

        private fun take(p: Player, id: Int, n: Int) { addItem(p, id, n); had.merge(p to id, n, Int::plus) }

        /** One of [s] for its points. */
        fun buy(p: Player, s: Sold): Boolean {
            val points = raid.points[p] ?: 0
            val name = Item(s.id).name.lowercase()
            when {
                left(p, s.id, s.most) == 0 -> sendMessage(p, "The chest has no more $name for you.")
                points < s.points -> sendMessage(p, "You need ${s.points} points for the $name, and have $points.")
                freeSlots(p) == 0 -> sendMessage(p, "You don't have enough inventory space.")
                else -> { raid.points[p] = points - s.points; take(p, s.id, 1); return true }
            }
            return false
        }

        internal fun clear() = removeScenery(loc)
    }

    /** What to take from the chest, four at a time, until its player is done. */
    class Buying(private val chest: Chest) : DialogueFile() {
        private var page = 0
        private fun show() {
            val points = chest.raid.points[player!!] ?: 0
            val on = STOCK.drop(4 * page).take(4).map { "${Item(it.id).name} (${it.points} point${if (it.points == 1) "" else "s"})" }
            options(*on.toTypedArray(), if (page == 0) "More..." else "Back...", title = "You have $points point${if (points == 1) "" else "s"}")
            stage = 1
        }
        override fun handle(componentID: Int, buttonID: Int) {
            if (stage == 1) if (buttonID == 5) page = 1 - page else STOCK.getOrNull(4 * page + buttonID - 1)?.let { chest.buy(player!!, it) }
            show()
        }
    }

    /** Bandages for each of a team that was wiped out, as many as they can carry. */
    fun again(p: Player) {
        val n = minOf(AFTER_A_WIPE, freeSlots(p))
        if (n > 0) { addItem(p, BANDAGES, n); sendMessage(p, "The vampyres throw you some bandages.") }
    }

    /** No bandages leave the Theatre. */
    fun handIn(p: Player) {
        val n = amountInInventory(p, BANDAGES)
        if (n > 0) removeItem(p, Item(BANDAGES, n))
    }
}
