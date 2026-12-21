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
        RandomEventInstance.makeMandatory(player, RandomEvents.BEEKEEPER)
        kidnapPlayer(this, player, Beekeeper.enter(player)) { p, _ ->
            openDialogue(p, BeekeeperFieldDialogue(), Beekeeper.keeper(p) ?: NPC(NPCs.BEE_KEEPER_4416))
        }
    }

    /** Until the hive screen can be played, a player held here goes back where they were taken from, not to the field. */
    override fun mandatoryInstanceRecapture(player: Player) = Beekeeper.release(player)
}

object Beekeeper {
    const val IFACE = 420
    /** The four parts (models 16036, 16025, 16022, 16034), top to bottom as the EXAMPLE box stacks them. */
    private val PARTS = intArrayOf(10, 11, 12, 13)
    private val PART_SIZE = arrayOf(120 to 96, 126 to 112, 122 to 128, 114 to 112)
    /** Where each part belongs: a column in the middle of the screen, spaced as the example hive. */
    private val TARGET = arrayOf(140 to 20, 137 to 129, 139 to 158, 143 to 230)
    private const val LEFT = 1
    private const val UP = 2
    private const val BUILD = 3
    private const val DOWN = 4
    private const val RIGHT = 5
    private const val CLOSE = 25
    private const val STEP = 8
    private const val TOLERANCE = 12

    private val FIELD = Location.create(1927, 5045, 0)
    private val KEEPER_AT = Location.create(1928, 5046, 0)

    private const val ATTR_POS = "beekeeper:positions"
    private const val ATTR_SEL = "beekeeper:selected"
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

    fun open(player: Player) {
        var pos = getAttribute<Array<IntArray>?>(player, ATTR_POS, null)
        if (pos == null) {
            pos = Array(4) { intArrayOf(RandomFunction.random(10, 380), RandomFunction.random(10, 220)) }
            setAttribute(player, ATTR_POS, pos)
        }
        openInterface(player, IFACE)
        for (i in PARTS.indices) place(player, i, pos[i])
        setAttribute(player, ATTR_SEL, 0)
    }

    private fun place(player: Player, part: Int, at: IntArray) =
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, IFACE, PARTS[part], at[0], at[1]))

    fun button(player: Player, button: Int) {
        val pos = getAttribute<Array<IntArray>?>(player, ATTR_POS, null) ?: return
        val part = PARTS.indexOf(button)
        if (part >= 0) { setAttribute(player, ATTR_SEL, part); return }
        val sel = getAttribute(player, ATTR_SEL, 0)
        when (button) {
            LEFT -> pos[sel][0] = maxOf(0, pos[sel][0] - STEP)
            RIGHT -> pos[sel][0] = minOf(522 - PART_SIZE[sel].first, pos[sel][0] + STEP)
            UP -> pos[sel][1] = maxOf(0, pos[sel][1] - STEP)
            DOWN -> pos[sel][1] = minOf(351 - PART_SIZE[sel].second, pos[sel][1] + STEP)
            BUILD -> { build(player, pos); return }
            CLOSE -> { closeInterface(player); return }
            else -> return
        }
        place(player, sel, pos[sel])
    }

    private fun build(player: Player, pos: Array<IntArray>) {
        closeInterface(player)
        val right = pos.indices.all { kotlin.math.abs(pos[it][0] - TARGET[it].first) <= TOLERANCE && kotlin.math.abs(pos[it][1] - TARGET[it].second) <= TOLERANCE }
        val keeper = keeper(player) ?: NPC(NPCs.BEE_KEEPER_4416)
        if (right) { openDialogue(player, BeekeeperDoneDialogue(), keeper); return }
        val fails = getAttribute(player, ATTR_FAILS, 0) + 1
        setAttribute(player, ATTR_FAILS, fails)
        if (fails >= 6) { openDialogue(player, BeekeeperBeesDialogue(), keeper); return }
        openDialogue(player, BeekeeperWrongDialogue(6 - fails), keeper)
    }

    fun reward(player: Player) {
        cleanup(player)
        returnPlayer(player)
        val flax = RandomFunction.random(1, 28)
        addItemOrDrop(player, 1780, flax) // noted flax
        sendMessage(player, "The bee keeper gives you $flax flax for your help.")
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
        sendMessage(player, "The bee keeper has sent you back. Sorry for the trouble!")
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
            1 -> options("First remind me of what I'm doing.", "Yeah, let me get on with it.").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.ASKING, "First remind me of what I'm doing.").also { stage = 10 }
                else -> playerl(FacialExpression.NEUTRAL, "Yeah, let me get on with it.").also { stage = 20 }
            }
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
