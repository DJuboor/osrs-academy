package content.clue

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.item.ItemPlugin
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.Initializable
import core.plugin.Plugin

/**
 * OSRS's scroll boxes: a clue comes in a box of its level, which stacks and waits in the pack or the bank until it is
 * opened for its clue scroll, one of a level at a time. A player has two of a level, its clue scroll counted, and one more
 * at each of its two milestones of reward caskets opened ([MILESTONES]).
 */
object ScrollBoxes {
    private val IDS = mapOf(ClueLevel.EASY to 16752, ClueLevel.MEDIUM to 16753, ClueLevel.HARD to 16754)
    private val MILESTONES = mapOf(ClueLevel.EASY to listOf(100, 200), ClueLevel.MEDIUM to listOf(100, 250), ClueLevel.HARD to listOf(50, 150))

    @JvmStatic fun ids(): IntArray = IDS.values.toIntArray()
    @JvmStatic fun box(level: ClueLevel) = Item(IDS.getValue(level))
    fun level(id: Int): ClueLevel? = IDS.entries.firstOrNull { it.value == id }?.key

    /** How many of [level] a player who has opened [caskets] of its reward caskets may have. */
    fun cap(level: ClueLevel, caskets: Int) = 2 + MILESTONES.getValue(level).count { caskets >= it }

    /** How many more of [level] [player] has room for. */
    @JvmStatic fun room(player: Player, level: ClueLevel): Int {
        val trails = TreasureTrailManager.getInstance(player)
        if (trails.player == null) return 0 // one who has no trails (a bot)
        val id = IDS.getValue(level)
        val held = player.inventory.getAmount(id) + player.bank.getAmount(id) + if (trails.hasClue(level)) 1 else 0
        return maxOf(0, cap(level, trails.getCompletedClues(level)) - held)
    }

    fun open(player: Player, box: Item) {
        val level = level(box.id) ?: return
        if (TreasureTrailManager.getInstance(player).hasClue(level)) return sendMessage(player, "The clue box refuses to open - you already have a clue.")
        if (box.amount > 1 && freeSlots(player) == 0) return sendMessage(player, "You don't have enough inventory space.")
        val clue = ClueScrollPlugin.getClue(level) ?: return
        if (removeItem(player, Item(box.id))) addItem(player, clue.id)
    }

    /** The clue scrolls of a level past its one become boxes, however many: each was come by. The one its trail is on stays. */
    fun boxExtras(player: Player) {
        val trails = TreasureTrailManager.getInstance(player)
        val all = listOf(player.inventory, player.bankPrimary, player.bankSecondary)
        for (level in IDS.keys) {
            val held = all.flatMap { c -> c.toArray().filter { it != null && it.amount > 0 && ClueScrollPlugin.getClueScrolls()[it.id]?.level == level }.map { it.id } }.distinct()
            val kept = held.firstOrNull { it == trails.getTrail(level).clueId } ?: held.firstOrNull() ?: continue
            var one = false
            for (c in all) for (id in held) {
                var extra = c.getAmount(id)
                if (id == kept && !one && extra > 0) { one = true; extra-- }
                // the box first: with no room for it the scrolls stay as they are
                if (extra > 0 && (player.bankPrimary.add(Item(IDS.getValue(level), extra)) || player.inventory.add(Item(IDS.getValue(level), extra)))) c.remove(Item(id, extra))
            }
        }
    }
}

class ScrollBoxListener : InteractionListener, LoginListener {
    /** Once they are in: a bank that closes a slot tells the client, which must have the world first. */
    override fun login(player: Player) = GameWorld.Pulser.submit(object : Pulse(1) {
        override fun pulse(): Boolean { if (player.isActive) ScrollBoxes.boxExtras(player); return true }
    })

    override fun defineListeners() {
        on(ScrollBoxes.ids(), IntType.ITEM, "open") { player, node -> ScrollBoxes.open(player, node.asItem()); return@on true }
    }
}

/** A box past the level's most is not dropped, nor picked up. */
@Initializable
class ScrollBoxPlugin : ItemPlugin() {
    override fun newInstance(arg: Any?): Plugin<Any> = apply { register(*ScrollBoxes.ids()) }

    override fun canPickUp(player: Player, item: GroundItem, type: Int): Boolean {
        if (ScrollBoxes.room(player, ScrollBoxes.level(item.id)!!) >= item.amount) return true
        sendMessage(player, "You can't take any more of that tier of scroll box.")
        return false
    }

    override fun createDrop(item: Item, player: Player, npc: NPC?, l: Location?): Boolean {
        val level = ScrollBoxes.level(item.id)!!
        if (ScrollBoxes.room(player, level) > 0) return true
        sendMessage(player, "You have a sneaking suspicion that you would have received ${if (level == ClueLevel.EASY) "an" else "a"} ${level.name.lowercase()} scroll box.")
        return false
    }
}
