package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.MazeInterface
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.ServerConstants
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.timer.RSTimer
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Mysterious Old Man's strange box (2004-2009). He hands it over ("It's all yours!") and leaves; opened, the box
 * asks which shape holds which number, or which number is in which shape. Right: the box goes, and with the last of them
 * comes one prize for them all, however many they had become: coins, an uncut gem, a half key or a cosmic talisman
 * (Tip.It's guide to random events). Wrong: another box appears. Ignored, dropped or banked, it multiplies: a new box in a free slot,
 * stacking only when the inventory is full. No room for the box: he takes the player to the maze instead.
 */
class StrangeBoxNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MYSTERIOUS_OLD_MAN_410) {
    override fun init() {
        super.init()
        face(player)
        if (freeSlots(player) == 0 && !inInventory(player, Items.STRANGE_BOX_3062)) {
            sendChat("Aha, you'll do ${player.username}!")
            kidnapPlayer(this, player, MazeInterface.STARTING_POINTS.random()) { p, _ ->
                MazeInterface.initMaze(p)
                removeAttribute(p, MazeInterface.MAZE_ATTRIBUTE_CHESTS_OPEN)
            }
            return
        }
        animate(this, 858) // bow
        sendChat("Greetings ${player.username}!")
        runTask(this, 3) {
            sendChat("Here you go ${player.username}, it's all yours!")
            StrangeBox.give(player)
            sendMessage(player, "The Mysterious Old Man has given you a strange box.")
            runTask(this, 3) { terminate() }
        }
    }

    override fun talkTo(npc: NPC) {
        sendMessage(player, "He isn't interested in talking to you.")
    }
}

object StrangeBox {
    const val IFACE = 190
    private const val QUESTION = 7
    private val BUTTONS = intArrayOf(8, 9, 10)
    private val ANSWERS = intArrayOf(11, 12, 13)
    private const val CLOSE = 14
    private const val ATTR = "strangebox:puzzle"

    /** The box's three shapes, each a model with its panels on two opposite sides of the box. */
    val SHAPES = linkedMapOf("Circle" to 3676, "Square" to 3677, "Half moon" to 3678, "Star" to 3679, "Triangle" to 3680)
    /** The first of a number's three models: on the front of the box, on its side and on its top. */
    private const val DIGITS = 11028

    /** The box's turn with a shape (each made for the front) on its front, its side and its top. The numbers, made for their sides, turn with the front. */
    private val SPINS = intArrayOf(1133, 1132, 1134)

    /** Coins, an uncut gem, a cosmic talisman or a half key: the Security Guard's and Cap'n Hand's as well. */
    val PRIZES = arrayOf(
        WeightedItem(Items.COINS_995, 20, 20, 1.1),
        WeightedItem(Items.COINS_995, 40, 40, 1.1),
        WeightedItem(Items.COINS_995, 80, 80, 1.1),
        WeightedItem(Items.COINS_995, 160, 160, 1.1),
        WeightedItem(Items.COINS_995, 320, 320, 1.1),
        WeightedItem(Items.COINS_995, 640, 640, 1.1),
        WeightedItem(Items.UNCUT_SAPPHIRE_1623, 1, 1, 3.4),
        WeightedItem(Items.UNCUT_EMERALD_1621, 1, 1, 1.7),
        WeightedItem(Items.UNCUT_RUBY_1619, 1, 1, 0.86),
        WeightedItem(Items.UNCUT_DIAMOND_1617, 1, 1, 0.22),
        WeightedItem(Items.COSMIC_TALISMAN_1454, 1, 1, 0.43),
        WeightedItem(Items.TOOTH_HALF_OF_A_KEY_985, 1, 1, 0.1),
        WeightedItem(Items.LOOP_HALF_OF_A_KEY_987, 1, 1, 0.1)
    )
    val LOOT: WeightBasedTable = WeightBasedTable.create(*PRIZES)

    /** A box goes into a free slot; only with no free slot does it stack onto one already held. */
    fun give(player: Player) {
        if (freeSlots(player) > 0) {
            // set into the slot: Container.add stacks a stackable item onto one already held whatever slot is asked for
            player.inventory.replace(core.game.node.item.Item(Items.STRANGE_BOX_3062, 1), player.inventory.freeSlot())
        } else if (inInventory(player, Items.STRANGE_BOX_3062)) {
            val slot = player.inventory.getSlot(core.game.node.item.Item(Items.STRANGE_BOX_3062))
            val held = player.inventory.get(slot)
            player.inventory.replace(core.game.node.item.Item(Items.STRANGE_BOX_3062, held.amount + 1), slot)
        }
    }

    /** A box: [sides] has its three shapes, each with the number on it. */
    class Puzzle(val sides: List<Pair<String, Int>>, val question: String, val options: List<String>, val answer: Int)

    fun newPuzzle(): Puzzle {
        val sides = SHAPES.keys.shuffled().take(3).zip((0..9).shuffled())
        val (shape, number) = sides.random()
        val askShape = listOf(true, false).random()
        val options = if (askShape) sides.map { it.first } else sides.map { it.second.toString() }
        val question = if (askShape) "Which shape has the number $number?" else "Which number is in the ${shape.lowercase()}?"
        return Puzzle(sides, question, options, options.indexOf(if (askShape) shape else number.toString()))
    }

    fun open(player: Player) {
        val puzzle = newPuzzle()
        setAttribute(player, ATTR, puzzle)
        openInterface(player, IFACE)
        for ((side, s) in puzzle.sides.withIndex()) {
            val shape = 1 + side; val number = 4 + side // the components, all in one place
            player.packetDispatch.sendModelOnInterface(SHAPES.getValue(s.first), IFACE, shape, 0)
            animateInterface(player, IFACE, shape, SPINS[side])
            player.packetDispatch.sendModelOnInterface(DIGITS + 3 * s.second + side, IFACE, number, 0)
            animateInterface(player, IFACE, number, SPINS[0])
        }
        setInterfaceText(player, puzzle.question, IFACE, QUESTION)
        for ((i, c) in ANSWERS.withIndex()) setInterfaceText(player, puzzle.options[i], IFACE, c)
    }

    /** How many boxes [player] still has to answer, those in the bank too. */
    private fun left(player: Player) = amountInInventory(player, Items.STRANGE_BOX_3062) + amountInBank(player, Items.STRANGE_BOX_3062)

    /** With world.strange_box off, the boxes held from before: they go, and their one prize comes as for a right answer, with no puzzle. */
    fun openWithoutPuzzle(player: Player) {
        val held = amountInInventory(player, Items.STRANGE_BOX_3062)
        if (held == 0) return
        repeat(held) { removeItem(player, Items.STRANGE_BOX_3062) } // one by one: they lie in slots of their own
        if (left(player) > 0) return sendMessage(player, "The box falls apart in your hands. You still have more of them in your bank.")
        val prize = OsrsRewards.table(LOOT)!!.roll(player).firstOrNull() ?: return sendMessage(player, "The box falls apart in your hands.")
        addItemOrDrop(player, prize.id, prize.amount)
        sendItemDialogue(player, prize.id, "The box falls open, leaving you with ${if (prize.id == Items.COINS_995) "${prize.amount} coins" else "a ${getItemName(prize.id).lowercase()}"}.")
    }

    fun answer(player: Player, button: Int) {
        val puzzle = getAttribute<Puzzle?>(player, ATTR, null) ?: return
        removeAttribute(player, ATTR)
        closeInterface(player)
        if (!removeItem(player, Items.STRANGE_BOX_3062)) return
        if (button == puzzle.answer) {
            val left = left(player)
            if (left > 0) return sendMessage(player, "Correct! The box disappears. You have $left more to open${if (amountInInventory(player, Items.STRANGE_BOX_3062) == 0) " in your bank" else ""}.")
            val prize = OsrsRewards.table(LOOT)!!.roll(player).firstOrNull()
            if (prize != null) {
                addItemOrDrop(player, prize.id, prize.amount)
                sendItemDialogue(player, prize.id, "Correct! The box disappears, leaving you with ${if (prize.id == Items.COINS_995) "${prize.amount} coins" else "a ${getItemName(prize.id).lowercase()}"}.")
            }
        } else {
            sendMessage(player, "Wrong! The box rattles, and another strange box appears.")
            give(player)
            give(player)
        }
    }

    fun buttons() = BUTTONS
    fun closeButton() = CLOSE
}

class StrangeBoxListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        on(Items.STRANGE_BOX_3062, IntType.ITEM, "open") { player, _ ->
            if (ServerConstants.STRANGE_BOX) StrangeBox.open(player) else StrangeBox.openWithoutPuzzle(player)
            return@on true
        }
        on(Items.STRANGE_BOX_3062, IntType.ITEM, "drop") { player, _ ->
            if (!ServerConstants.STRANGE_BOX) {
                if (removeItem(player, Items.STRANGE_BOX_3062)) sendMessage(player, "The box crumbles to dust.")
                return@on true
            }
            sendMessage(player, "The box slips out of your hands, and another one appears in your pack!")
            StrangeBox.give(player)
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(StrangeBox.IFACE) { player, _, _, buttonID, _, _ ->
            val i = StrangeBox.buttons().indexOf(buttonID)
            if (i >= 0) StrangeBox.answer(player, i)
            else if (buttonID == StrangeBox.closeButton()) closeInterface(player)
            return@on true
        }
    }
}

/** Ignored boxes multiply: every five minutes a player holding one gets another (not while world.strange_box is off). */
class StrangeBoxTimer : RSTimer(500, "strangebox", isSoft = true, isAuto = true) {
    override fun run(entity: Entity): Boolean {
        if (entity is Player && inInventory(entity, Items.STRANGE_BOX_3062) && ServerConstants.STRANGE_BOX) {
            StrangeBox.give(entity)
            sendMessage(entity, "Your strange box hums, and another one appears.")
        }
        return true
    }
}
