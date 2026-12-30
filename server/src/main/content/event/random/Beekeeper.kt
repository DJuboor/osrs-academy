package content.event.random


import core.api.*
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * The Beekeeper (2006-2009): asked to help with a bee hive, the player is taken to his field and puts the four parts
 * of a new hive together on the beehive screen (interface 420): click a part, move it with the arrows, then Build.
 * Right: some flax and back home. Wrong: five more tries, counted down; the sixth and the bees chase the player off
 * ("Aarrhh! I'm covered in Bees!") and the bee keeper teleports them home with nothing.
 */
class BeekeeperNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.BEE_KEEPER_4416) {
    override val waits get() = true // academy
    private val phrases by lazy { arrayOf(
        "Hello, ${player.username}?",
        "Please help me, ${player.username}.",
        "I need your help, ${player.username}!",
        "Can I borrow you for a minute, ${player.username}?",
        "Maybe later."
    ) }

    override fun tick() {
        sayLine(this, phrases, true, true)
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        pulseManager.clear()
        openDialogue(player, BeekeeperAskDialogue(this), npc)
    }

    fun accept() {
        if (quiet && !OptionalEvents.mayTake(this)) return // academy
        RandomEventInstance.makeMandatory(player, RandomEvents.BEEKEEPER)
        kidnapPlayer(this, player, Beekeeper.enter(player)) { p, _ ->
            openDialogue(p, BeekeeperFieldDialogue(), Beekeeper.keeper(p) ?: NPC(NPCs.BEE_KEEPER_4416))
        }
    }

    /** A player held here goes back where they were taken from at login, not to the field. */
    override fun mandatoryInstanceRecapture(player: Player) = Beekeeper.release(player)
}

object Beekeeper {
    const val IFACE = 420
    /** The four parts (models 16036, 16025, 16022, 16034), top to bottom as the EXAMPLE box stacks them. */
    private val PARTS = intArrayOf(10, 11, 12, 13)
    private val PART_SIZE = arrayOf(120 to 96, 126 to 112, 122 to 128, 114 to 112)
    private val PART_NAME = arrayOf("the roof", "the top layer", "the middle layer", "the bottom layer")
    /**
     * Where each part belongs: stacked as the EXAMPLE box stacks them (its spacing scaled from its zoom 900 to the parts'
     * 800), centred between the rack's posts in the middle of the screen (x 190-322, read from model 16033 as component
     * 0 draws it) and resting above the arrows. A part's model is drawn at the centre of its box.
     */
    val TARGET = arrayOf(196 to 60, 192 to 99, 194 to 104, 197 to 142)
    /** The buttons under the rack, as they are drawn: up, down, Build, left, right. */
    private const val UP = 1
    private const val DOWN = 2
    private const val BUILD = 3
    private const val LEFT = 4
    private const val RIGHT = 5
    private const val CLOSE = 25
    const val STEP = 16
    /**
     * Where each part's model shows inside its box, top and bottom (from the models as the screen draws them).
     * The hive counts as built when the parts stand in the example's order, one under the other, centred on the rack:
     * gaps of up to two arrow steps between parts are fine (players stack them by eye), parts may not cover each other.
     */
    private val SHOWS = arrayOf(25 to 68, 27 to 54, 50 to 78, 38 to 74)
    private const val CENTRE_SLACK = STEP
    private const val MOST_OVERLAP = 4
    private const val MOST_GAP = 2 * STEP + 4
    /** A part's box (bigger than the part) must stay above the arrows (y 258), or its click would hide them. */
    private const val LOWEST = 254
    private const val WIDTH = 522
    /** Where the jumbled parts start (box centres): two each side of the rack, never over another part's model. */
    private val LOOSE = arrayOf(70 to 60, 70 to 190, 390 to 60, 390 to 140)

    private val FIELD = Location.create(1927, 5045, 0)
    private val KEEPER_AT = Location.create(1928, 5046, 0)

    const val ATTR_POS = "beekeeper:positions"
    const val ATTR_SEL = "beekeeper:selected"
    const val ATTR_FAILS = "beekeeper:fails"

    fun enter(player: Player): Location {
        val region = RandomEventInstance.create(player, RandomEventInstance.REGION_GRAVEDIGGER_PINBALL_BEES)
        RandomEventInstance.spawn(region, NPC(NPCs.BEE_KEEPER_4416), RandomEventInstance.local(player, KEEPER_AT), Direction.WEST)
        setAttribute(player, ATTR_FAILS, 0)
        removeAttribute(player, ATTR_POS)
        return RandomEventInstance.local(player, FIELD)
    }

    fun keeper(player: Player): NPC? = findLocalNPC(player, NPCs.BEE_KEEPER_4416)

    fun inField(player: Player) = getAttribute<String?>(player, RandomEventInstance.MANDATORY, null) == RandomEvents.BEEKEEPER.name

    /** Each part on a loose spot of its own, a whole number of arrow steps from where it belongs. */
    fun jumble(): Array<IntArray> {
        val spots = LOOSE.toList().shuffled()
        return Array(4) { i ->
            val (w, h) = PART_SIZE[i]
            val (cx, cy) = spots[i]
            intArrayOf(snap(cx - w / 2, TARGET[i].first, WIDTH - w), snap(cy - h / 2, TARGET[i].second, LOWEST - h))
        }
    }

    /** [want] moved onto the grid of steps through [target], kept within 0..[max]. */
    private fun snap(want: Int, target: Int, max: Int): Int {
        var v = target + Math.round((want - target) / STEP.toDouble()).toInt() * STEP
        while (v < 0) v += STEP
        while (v > max) v -= STEP
        return v
    }

    fun open(player: Player) {
        var pos = getAttribute<Array<IntArray>?>(player, ATTR_POS, null)
        if (pos == null) {
            pos = jumble()
            setAttribute(player, ATTR_POS, pos)
        }
        openInterface(player, IFACE)
        for (i in PARTS.indices) place(player, i, pos[i])
        setAttribute(player, ATTR_SEL, -1)
        sendMessage(player, "Click any part of the hive to pick up the next part; chat names it. Move it with the arrows and Build when it looks like the example.")
    }

    private fun place(player: Player, part: Int, at: IntArray) =
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, IFACE, PARTS[part], at[0], at[1]))

    fun button(player: Player, button: Int) {
        val pos = getAttribute<Array<IntArray>?>(player, ATTR_POS, null) ?: return
        val part = PARTS.indexOf(button)
        if (part >= 0) {
            // A part's click box is much bigger than the part, and on the rack the boxes lie over each other, so the
            // client often reports a different part than the one clicked. A click on any part picks up the next one,
            // roof first, and chat names it.
            val pick = (getAttribute(player, ATTR_SEL, -1) + 1) % PARTS.size
            setAttribute(player, ATTR_SEL, pick)
            sendMessage(player, "You pick up ${PART_NAME[pick]}.")
            return
        }
        if (button == BUILD) { build(player, pos); return }
        if (button == CLOSE) { closeInterface(player); return }
        val (dx, dy) = when (button) {
            UP -> 0 to -STEP
            DOWN -> 0 to STEP
            LEFT -> -STEP to 0
            RIGHT -> STEP to 0
            else -> return
        }
        val sel = getAttribute(player, ATTR_SEL, -1)
        if (sel !in PARTS.indices) { sendMessage(player, "Click a part of the hive first."); return }
        val x = pos[sel][0] + dx
        val y = pos[sel][1] + dy
        if (x < 0 || y < 0 || x > WIDTH - PART_SIZE[sel].first || y > LOWEST - PART_SIZE[sel].second) {
            sendMessage(player, "It won't go any further that way.")
            return
        }
        pos[sel][0] = x
        pos[sel][1] = y
        place(player, sel, pos[sel])
    }

    private fun build(player: Player, pos: Array<IntArray>) {
        closeInterface(player)
        val right = stacked(pos)
        val keeper = keeper(player) ?: NPC(NPCs.BEE_KEEPER_4416)
        if (right) { openDialogue(player, BeekeeperDoneDialogue(), keeper); return }
        val fails = getAttribute(player, ATTR_FAILS, 0) + 1
        setAttribute(player, ATTR_FAILS, fails)
        if (fails >= 6) { openDialogue(player, BeekeeperBeesDialogue(), keeper); return }
        openDialogue(player, BeekeeperWrongDialogue(6 - fails), keeper)
    }

    /** The parts stand like the example: in order, centred on the rack, touching or nearly. */
    fun stacked(pos: Array<IntArray>): Boolean {
        val centre = TARGET[0].first + PART_SIZE[0].first / 2
        for (i in pos.indices) {
            if (kotlin.math.abs(pos[i][0] + PART_SIZE[i].first / 2 - centre) > CENTRE_SLACK) return false
            if (i == 0) continue
            val above = pos[i - 1][1] + SHOWS[i - 1].second
            val top = pos[i][1] + SHOWS[i].first
            if (top < above - MOST_OVERLAP || top > above + MOST_GAP) return false
        }
        return true
    }

    fun reward(player: Player) {
        cleanup(player)
        returnPlayer(player)
        val flax = RandomFunction.random(1, 28)
        addItemOrDrop(player, 1780, flax) // noted flax
        if (OsrsRewards.on) addItemOrDrop(player, org.rs09.consts.Items.LAMP_2528)
        sendMessage(player, "The bee keeper gives you $flax flax${if (OsrsRewards.on) " and a lamp" else ""} for your help.")
    }

    /** The sixth wrong hive: the bees sting; the bee keeper teleports the player home with nothing. */
    fun bees(player: Player) {
        lock(player, 8)
        sendChat(player, "Aarrhh! I'm covered in Bees!")
        queueScript(player, 1, QueueStrength.SOFT) { stage ->
            when (stage) {
                0 -> { sendGraphics(Graphics(1171), player.location); sendChat(player, "Ow!"); return@queueScript delayScript(player, 2) }
                1 -> { sendChat(player, "Beees!"); keeper(player)?.sendChat("I'll help you!"); keeper(player)?.animate(core.game.world.update.flag.context.Animation(1818)); return@queueScript delayScript(player, 3) }
                else -> {
                    sendMessage(player, "The bee keeper obligingly teleports you away from the angry swarms.")
                    cleanup(player)
                    returnPlayer(player)
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }

    /** Ends the event with no reward and puts the player back where the bee keeper found them. */
    fun release(player: Player) {
        cleanup(player)
        returnPlayer(player)
        sendMessage(player, "The bee keeper teleports you away.")
    }

    private fun cleanup(player: Player) {
        removeAttributes(player, ATTR_POS, ATTR_SEL, ATTR_FAILS)
        RandomEventInstance.finish(player)
    }
}

class BeekeeperListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        on(NPCs.BEE_KEEPER_4416, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (Beekeeper.inField(player)) {
                openDialogue(player, BeekeeperAgainDialogue(), npc)
            } else if (npc is BeekeeperNPC && AntiMacro.getEventNpc(player) == npc && !npc.finalized) {
                npc.talkTo(npc)
            } else {
                openDialogue(player, BeekeeperNotYouDialogue(), npc)
            }
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(Beekeeper.IFACE) { player, _, _, buttonID, _, _ ->
            Beekeeper.button(player, buttonID)
            return@on true
        }
    }
}

/** OSRS transcript, Bee keeper: the ask before the teleport. */
class BeekeeperAskDialogue(private val event: BeekeeperNPC) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "I'm sorry to bother you, ${player!!.username}, but I need some help with a bee hive.").also { stage++ }
            1 -> options("Ooh, a bee hive. I'll help you.", "Buzz off!").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.HAPPY, "Ooh, a bee hive. I'll help you.").also { stage = 10 }
                else -> playerl(FacialExpression.ANNOYED, "Buzz off!").also { stage = 20 }
            }
            10 -> { end(); event.accept() }
            20 -> { end(); AntiMacro.terminateEventNpc(player!!) }
        }
    }
}

class BeekeeperFieldDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "Ah, ${player!!.username}. I'm sorry to drag you away like this, but I need some help building a new hive for my bees.").also { stage++ }
            1 -> playerl(FacialExpression.ASKING, "What do you expect me to do?").also { stage++ }
            2 -> npcl(FacialExpression.NEUTRAL, "All the parts of the beehive are jumbled up. You've got to put them in the correct order for building a hive.").also { stage++ }
            3 -> playerl(FacialExpression.NEUTRAL, "Oh, very well. Let's take a look...").also { stage++ }
            4 -> { end(); Beekeeper.open(player!!) }
        }
    }
}

class BeekeeperAgainDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "Ready to try again?").also { stage++ }
            1 -> options("First remind me of what I'm doing.", "Yeah, let me get on with it.", "I'd like to leave, please.").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.ASKING, "First remind me of what I'm doing.").also { stage = 10 }
                3 -> playerl(FacialExpression.NEUTRAL, "I'd like to leave, please.").also { stage = 30 }
                else -> playerl(FacialExpression.NEUTRAL, "Yeah, let me get on with it.").also { stage = 20 }
            }
            30 -> npcl(FacialExpression.NEUTRAL, "Oh, very well. I'll find someone else to help.").also { stage++ }
            31 -> { end(); Beekeeper.release(player!!) }
            10 -> npcl(FacialExpression.NEUTRAL, "All the parts of the beehive are jumbled up. You've got to put them in the correct order for building a hive.").also { stage = 20 }
            20 -> { end(); Beekeeper.open(player!!) }
        }
    }
}

class BeekeeperWrongDialogue(private val left: Int) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "No, that doesn't look right. You have to put the parts in the right order, otherwise it'll be no good as a beehive.").also { stage++ }
            1 -> npcl(FacialExpression.NEUTRAL, if (left == 1) "I'll let you have one more try." else "I'll let you have $left more tries.").also { stage++ }
            2 -> { end(); Beekeeper.open(player!!) }
        }
    }
}

class BeekeeperBeesDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.WORRIED, "Uh-oh, the bees are fed up with waiting for you to build them a home!").also { stage++ }
            1 -> { end(); Beekeeper.bees(player!!) }
        }
    }
}

class BeekeeperDoneDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.HAPPY, "That's perfect! I'll get some bees moved in immediately.").also { stage++ }
            1 -> npcl(FacialExpression.HAPPY, "Now, I'm sure I must have something to offer you for all your help...").also { stage++ }
            2 -> { end(); Beekeeper.reward(player!!) }
        }
    }
}

class BeekeeperNotYouDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "Sorry, you're not the person I need.").also { stage = 1 }
            1 -> end()
        }
    }
}
