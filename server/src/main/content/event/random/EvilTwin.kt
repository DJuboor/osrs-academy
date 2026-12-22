package content.event.random


import core.api.*
import core.api.utils.PlayerCamera
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.LandscapeParser
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * Grab the Evil Twin (2007-2009). Molly (one of twenty looks) takes the player to her room. Through the door, a pen of
 * suspects and a claw run from a control panel: move the claw over the girl who looks exactly like Molly and grab.
 * Two tries. The twin caught: back to Molly for 1-5 noted uncut gems and home. Two civilians caught: Molly calls the
 * player a baboon and teleports them away. Dialogue from the OSRS transcript of Molly.
 */
class MollyNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MOLLY_3892) {
    override fun init() {
        super.init()
        val look = RandomFunction.random(EvilTwin.LOOKS)
        setAttribute(player, EvilTwin.ATTR_LOOK, look)
        transform(NPCs.MOLLY_3892 + look)
        sendChat("I need your help, ${player.username}!")
        RandomEventInstance.makeMandatory(player, RandomEvents.EVIL_TWIN)
        kidnapPlayer(this, player, EvilTwin.enter(player, look)) { _, _ -> }
    }

    override fun mandatoryInstanceRecapture(player: Player) {
        val look = getAttribute(player, EvilTwin.ATTR_LOOK, RandomFunction.random(EvilTwin.LOOKS))
        teleport(player, EvilTwin.enter(player, look), TeleportManager.TeleportType.INSTANT)
        sendMessage(player, "Molly still needs you to catch her evil twin.")
    }

    override fun talkTo(npc: NPC) {}
}

object EvilTwin {
    const val LOOKS = 20
    const val IFACE = 240
    private const val TRIES_TEXT = 27
    private const val GRAB = 28
    private const val UP = 29
    private const val DOWN = 30
    private const val LEFT = 31
    private const val RIGHT = 32
    private const val CLOSE = 33

    const val ATTR_LOOK = "eviltwin:look"
    private const val ATTR_STATE = "eviltwin:state" // 0 arrived, 1 briefed, 2 caught, 3 failed
    private const val ATTR_TRIES = "eviltwin:tries"
    private const val ATTR_CLAW = "eviltwin:claw"

    const val DOOR = 14982
    const val PANEL = 14978
    private const val CLAW = 14976
    /** The red mark on the floor under the claw, the room's own scenery (OSRS: Evil claw, 20811 and its target 20812). */
    private const val MARK = 14977
    /** The claw drops open, closes and goes up: the claw's own (its idle 3998 is of the same frames). */
    private const val CLAW_GRAB = 4000
    private val CLAW_HOME = Location.create(1870, 5132, 0)
    private val MOLLY_AT = Location.create(1860, 5136, 0)
    private val ARRIVE = Location.create(1862, 5136, 0)
    private val PEN_SW = Location.create(1866, 5124, 0)
    private val PEN_NE = Location.create(1875, 5131, 0)
    private val CAGE = Location.create(1866, 5124, 0) // in the pen's south-west corner
    private val MOLLY_SIDE_OF_DOOR = Location.create(1864, 5137, 0) // the room's last tile, the door on its east edge
    private val PEN_SIDE_OF_DOOR = Location.create(1865, 5137, 0)
    /** The panel's view of the pen: the camera behind the panel, north of the pen, looking south over it. */
    private val VIEW_FROM = Location.create(1870, 5139, 0)
    private val VIEW_AT = Location.create(1870, 5127, 0)

    fun suspectFor(look: Int) = NPCs.SUSPECT_3852 + look
    fun cagedFor(look: Int) = NPCs.SUSPECT_3872 + look

    private fun local(player: Player, real: Location) = RandomEventInstance.local(player, real)

    fun enter(player: Player, look: Int): Location {
        val region = RandomEventInstance.create(player, RandomEventInstance.REGION_EVIL_TWIN)
        RandomEventInstance.spawn(region, NPC(NPCs.MOLLY_3892 + look), local(player, MOLLY_AT), Direction.EAST)
        // a floor mark without options is only in the client's map: put in the server's copy too, or it can't be moved with the claw
        val rest = local(player, CLAW_HOME)
        LandscapeParser.flagScenery(RegionManager.getRegionChunk(rest), rest.chunkOffsetX, rest.chunkOffsetY, Scenery(MARK, rest, 22, 0), true, true)
        // The twin and four civilians with other looks wander the pen.
        val others = (0 until LOOKS).filter { it != look }.shuffled().take(4)
        val pen = (PEN_SW.x..PEN_NE.x).flatMap { x -> (PEN_SW.y..PEN_NE.y).map { y -> local(player, Location.create(x, y, 0)) } }
            .filter { !RegionManager.isClipped(it) } // not inside the cage
        for (l in listOf(look) + others) RandomEventInstance.spawn(region, NPC(suspectFor(l)), pen.random(), Direction.SOUTH, 3)
        setAttribute(player, ATTR_STATE, 0)
        setAttribute(player, ATTR_TRIES, 2)
        setAttribute(player, ATTR_CLAW, intArrayOf(CLAW_HOME.x, CLAW_HOME.y))
        return local(player, ARRIVE)
    }

    fun state(player: Player) = getAttribute(player, ATTR_STATE, 0)
    fun setState(player: Player, s: Int) = setAttribute(player, ATTR_STATE, s)
    fun look(player: Player) = getAttribute(player, ATTR_LOOK, 0)

    fun door(player: Player) {
        val onMollySide = player.location.x <= local(player, MOLLY_SIDE_OF_DOOR).x
        val molly = findLocalNPC(player, NPCs.MOLLY_3892 + look(player)) ?: NPC(NPCs.MOLLY_3892 + look(player))
        if (onMollySide) {
            if (state(player) == 0) { openDialogue(player, MollyWaitDialogue(), molly); return }
            if (state(player) >= 2) { sendMessage(player, "You've done what Molly asked. Talk to her."); return }
            teleport(player, local(player, PEN_SIDE_OF_DOOR), TeleportManager.TeleportType.INSTANT)
        } else {
            if (state(player) < 2) { openDialogue(player, MollyNotDoneDialogue(), molly); return }
            teleport(player, local(player, MOLLY_SIDE_OF_DOOR), TeleportManager.TeleportType.INSTANT)
        }
    }

    fun openPanel(player: Player) {
        if (state(player) >= 2) { sendMessage(player, "The claw has no power left."); return }
        // a side panel (interface_configs: the single tab, walkable): opened and closed as one, or it stays on the screen
        openSingleTab(player, IFACE)
        setInterfaceText(player, "Tries = ${getAttribute(player, ATTR_TRIES, 2)}", IFACE, TRIES_TEXT)
        // the view from the panel, so the arrows move the claw the way they point on the screen
        val camera = PlayerCamera(player)
        val from = local(player, VIEW_FROM); val at = local(player, VIEW_AT)
        camera.panTo(from.x, from.y, 1100, 100)
        camera.rotateTo(at.x, at.y, 300, 100)
    }

    private fun closePanel(player: Player) {
        if (player.interfaceManager.singleTab?.id == IFACE) closeTabInterface(player)
        PlayerCamera(player).reset()
    }

    /**
     * The claw's step for an arrow, as seen from the panel: the player stands north of the pen and looks south over
     * it, so up sends the claw away (south) and left to the player's left (east). By the compass (up north) the arrows
     * worked backwards for a player looking at the pen.
     */
    fun step(button: Int): Pair<Int, Int>? = when (button) {
        UP -> 0 to -1
        DOWN -> 0 to 1
        LEFT -> 1 to 0
        RIGHT -> -1 to 0
        else -> null
    }

    private fun clawTile(player: Player): Location {
        val c = getAttribute(player, ATTR_CLAW, intArrayOf(CLAW_HOME.x, CLAW_HOME.y))
        return local(player, Location.create(c[0], c[1], 0))
    }

    /** The claw or its mark on [tile]. */
    private fun part(id: Int, tile: Location): Scenery? = RegionManager.getObject(tile.x, tile.y, tile.z, id)

    fun button(player: Player, button: Int) {
        val c = getAttribute(player, ATTR_CLAW, intArrayOf(CLAW_HOME.x, CLAW_HOME.y))
        val before = clawTile(player)
        when (button) {
            GRAB -> { grab(player); return }
            CLOSE -> { closePanel(player); return }
        }
        val (dx, dy) = step(button) ?: return
        c[0] = (c[0] + dx).coerceIn(PEN_SW.x, PEN_NE.x)
        c[1] = (c[1] + dy).coerceIn(PEN_SW.y, CLAW_HOME.y) // its rest is a row nearer the panel than the suspects start
        setAttribute(player, ATTR_CLAW, c)
        val tile = clawTile(player)
        if (tile == before) return
        for (id in intArrayOf(CLAW, MARK)) part(id, before)?.let { SceneryBuilder.replace(it, it.transform(id, it.rotation, tile), true, true) }
    }

    private fun grab(player: Player) {
        closePanel(player)
        val tile = clawTile(player)
        val look = look(player)
        val caught = findLocalNPCs(player, (0 until LOOKS).map { suspectFor(it) }.toIntArray()).firstOrNull { it.location == tile }
        part(CLAW, tile)?.let { animateScenery(player, it, CLAW_GRAB) }
        lock(player, 3)
        queueScript(player, 3, QueueStrength.SOFT) {
            val molly = NPC(NPCs.MOLLY_3892 + look)
            if (caught == null) {
                sendMessage(player, "The claw comes up empty.")
            } else if (caught.id == suspectFor(look)) {
                caught.clear()
                RandomEventInstance.region(player)?.let { RandomEventInstance.spawn(it, NPC(cagedFor(look)), local(player, CAGE)) }
                setState(player, 2)
                sendNPCDialogueLines(player, molly.id, FacialExpression.HAPPY, false, "Well done! You managed to catch my sister!", "Come next door and talk to me.")
                return@queueScript stopExecuting(player)
            } else {
                caught.clear()
                sendMessage(player, "You've caught an innocent civilian!")
            }
            val tries = getAttribute(player, ATTR_TRIES, 2) - 1
            setAttribute(player, ATTR_TRIES, tries)
            if (tries <= 0) {
                setState(player, 3)
                sendNPCDialogueLines(player, molly.id, FacialExpression.NEUTRAL, false, "Well, you tried your best I suppose. Come next door and talk to me.")
            }
            return@queueScript stopExecuting(player)
        }
    }

    fun succeed(player: Player) {
        cleanup(player)
        returnPlayer(player)
        val gem = intArrayOf(1624, 1622, 1620, 1618).random() // noted uncut sapphire, emerald, ruby, diamond
        val amount = RandomFunction.random(1, 6)
        addItemOrDrop(player, gem, amount)
        sendMessage(player, "Molly's given you $amount noted ${getItemName(gem - 1).lowercase()}${if (amount > 1) "s" else ""}.")
    }

    fun fail(player: Player) {
        cleanup(player)
        returnPlayer(player)
        teleport(player, FAILURE.random(), TeleportManager.TeleportType.NORMAL)
    }

    fun leave(player: Player) {
        cleanup(player)
        returnPlayer(player)
    }

    private fun cleanup(player: Player) {
        closePanel(player)
        removeAttributes(player, ATTR_STATE, ATTR_TRIES, ATTR_CLAW, ATTR_LOOK)
        RandomEventInstance.finish(player)
    }

    /** Where Molly throws a player who caught two civilians (Rimmington among them, 2009 article). */
    private val FAILURE = listOf(Location.create(2957, 3214, 0), Location.create(3197, 3223, 0), Location.create(3212, 9620, 0))
}

class EvilTwinListeners : InteractionListener, InterfaceListener {
    private val MOLLIES = (NPCs.MOLLY_3892 until NPCs.MOLLY_3892 + EvilTwin.LOOKS).toList().toIntArray()

    override fun defineListeners() {
        on(MOLLIES, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (getAttribute<String?>(player, RandomEventInstance.MANDATORY, null) == RandomEvents.EVIL_TWIN.name) {
                when (EvilTwin.state(player)) {
                    0, 1 -> openDialogue(player, MollyBriefDialogue(), npc)
                    2 -> openDialogue(player, MollyRewardDialogue(), npc)
                    else -> openDialogue(player, MollyFailDialogue(), npc)
                }
            } else {
                sendMessage(player, "She isn't interested in talking to you.")
            }
            return@on true
        }
        on(EvilTwin.DOOR, IntType.SCENERY, "open") { player, _ ->
            if (getAttribute<String?>(player, RandomEventInstance.MANDATORY, null) != RandomEvents.EVIL_TWIN.name) return@on false
            EvilTwin.door(player)
            return@on true
        }
        on(EvilTwin.PANEL, IntType.SCENERY, "use") { player, _ ->
            EvilTwin.openPanel(player)
            return@on true
        }
        on((NPCs.SUSPECT_3852..NPCs.SUSPECT_3871).toList().toIntArray(), IntType.NPC, "grab") { player, node ->
            openDialogue(player, MollyUsePanelDialogue(), NPC(NPCs.MOLLY_3892 + EvilTwin.look(player)))
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(EvilTwin.IFACE) { player, _, _, buttonID, _, _ ->
            EvilTwin.button(player, buttonID)
            return@on true
        }
    }
}

class MollyBriefDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val again = EvilTwin.state(p) == 1
        when (stage) {
            0 -> if (again) playerl(FacialExpression.ASKING, "What do I have to do again?").also { stage = 1 } else npcl(FacialExpression.HAPPY, "Thanks for coming!").also { stage = 2 }
            1 -> npcl(FacialExpression.NEUTRAL, "One more time then.").also { stage = 5 }
            2 -> playerl(FacialExpression.ASKING, "What's the problem then?").also { stage++ }
            3 -> npcl(FacialExpression.ANGRY, "It's my evil twin sister! She's been galavanting around Gielinor committing crimes and now I'm getting the blame!").also { stage++ }
            4 -> playerl(FacialExpression.ASKING, "Well what's all this got to do with me then?").also { stage = 40 }
            40 -> npcl(FacialExpression.HAPPY, "I'm glad you asked!").also { stage = 5 }
            5 -> npcl(FacialExpression.NEUTRAL, "Through that door is a room with a cage and a control panel that operates a giant mechanical claw.").also { stage++ }
            6 -> npcl(FacialExpression.NEUTRAL, "I lured my sister into the room so I could imprison her in the cage by using the claw. The problem is my sister managed to herd some innocent civilians in there with her.").also { stage++ }
            7 -> playerl(FacialExpression.ASKING, "So what do you need me to do?").also { stage++ }
            8 -> npcl(FacialExpression.NEUTRAL, "I need you to go next door and use the claw to catch my sister.").also { stage++ }
            9 -> npcl(FacialExpression.HAPPY, "Once she's in prison, she won't be causing me anymore bother!").also { stage++ }
            10 -> playerl(FacialExpression.NEUTRAL, "Sounds easy enough to me.").also { stage++ }
            11 -> npcl(FacialExpression.HAPPY, "Fabulous! Now take a good long look at me because the door will be locked behind you. My twin looks exactly like me, even her clothes!").also { stage++ }
            12 -> npcl(FacialExpression.NEUTRAL, "One more thing to make your life difficult; the magic powering the claw is running low so you'll only have two attempts to catch her.").also { stage++ }
            13 -> playerl(FacialExpression.NEUTRAL, "I'll do my best then!").also { stage++ }
            14 -> npcl(FacialExpression.ASKING, "By the way, would you like me to run through the controls for you, or do you think you'll manage?").also { stage++ }
            15 -> options("Yes please.", "No thanks.", "I want to leave.").also { stage++ }
            16 -> when (buttonID) {
                1 -> playerl(FacialExpression.HAPPY, "Yes please. I mean, it's always best to be prepared, right?").also { stage = 20 }
                2 -> playerl(FacialExpression.NEUTRAL, "No, thanks. I should be able to work it out.").also { stage = 30 }
                else -> playerl(FacialExpression.NEUTRAL, "I want to leave.").also { stage = 50 }
            }
            20 -> npcl(FacialExpression.NEUTRAL, "Ok, when you turn the machine on you'll see the glowing mark on the floor where the claw is currently aiming, and you'll see a lever and button on the right hand side of your screen.").also { stage++ }
            21 -> npcl(FacialExpression.NEUTRAL, "To move the claw's current location, click on the direction you want it to move in, as indicated on the right hand panel.").also { stage++ }
            22 -> npcl(FacialExpression.NEUTRAL, "You'll know which way the claw will go as the lever will point that way to show you.").also { stage++ }
            23 -> npcl(FacialExpression.NEUTRAL, "When you see someone on top of the glowing mark, then hit the button on the right hand panel, as this will send the claw down to pick them up.").also { stage++ }
            24 -> npcl(FacialExpression.NEUTRAL, "Do be careful and make sure that there is someone on the mark, and not just walking past it.").also { stage++ }
            25 -> npcl(FacialExpression.NEUTRAL, "Oh, and make sure that the person is my sister, so you don't end up catching a random civilian.").also { stage++ }
            26 -> npcl(FacialExpression.ASKING, "Does that help?").also { stage++ }
            27 -> playerl(FacialExpression.HAPPY, "Yes, that covers everything. Thanks!").also { stage = 30 }
            30 -> npcl(FacialExpression.HAPPY, "Good luck!").also { EvilTwin.setState(p, 1); stage = 99 }
            50 -> npcl(FacialExpression.ANNOYED, "Fine. And there I was thinking you'd help.").also { stage = 51 }
            51 -> { end(); EvilTwin.leave(p) }
            99 -> end()
        }
    }
}

class MollyWaitDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "Wait! Do you know what you're doing here?").also { stage++ }
            1 -> options("Yes, I know.", "Erm, no I don't actually.", "I want to leave.").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.NEUTRAL, "Yes, I know, I've been here before.").also { stage = 10 }
                2 -> playerl(FacialExpression.NEUTRAL, "Erm, no I don't actually.").also { stage = 20 }
                else -> playerl(FacialExpression.NEUTRAL, "I want to leave.").also { stage = 30 }
            }
            10 -> npcl(FacialExpression.HAPPY, "Well good luck then!").also { EvilTwin.setState(player!!, 1); stage = 99 }
            20 -> npcl(FacialExpression.NEUTRAL, "Well, come on over and I'll fill you in on what happened.").also { stage = 99 }
            30 -> npcl(FacialExpression.ANNOYED, "Fine. And there I was thinking you'd help.").also { stage = 31 }
            31 -> { end(); EvilTwin.leave(player!!) }
            99 -> end()
        }
    }
}

class MollyNotDoneDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "You need to finish grabbing my twin before you come back through!").also { stage++ }
            1 -> options("Okay.", "But I want to leave.").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.NEUTRAL, "Okay.").also { stage = 99 }
                else -> playerl(FacialExpression.NEUTRAL, "But I want to leave.").also { stage = 30 }
            }
            30 -> npcl(FacialExpression.ANNOYED, "Fine. And there I was thinking you'd help.").also { stage = 31 }
            31 -> { end(); EvilTwin.leave(player!!) }
            99 -> end()
        }
    }
}

class MollyUsePanelDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "You need to use the control panel to use the claw!").also { stage = 99 }
            99 -> end()
        }
    }
}

class MollyRewardDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> playerl(FacialExpression.HAPPY, "Well, I've managed to get her into the cage.").also { stage++ }
            1 -> npcl(FacialExpression.HAPPY, "Fantastic! For so many years I've had to put up with her and now she's locked up for good.").also { stage++ }
            2 -> npcl(FacialExpression.HAPPY, "Thank you for all your help. Take this as a reward.").also { stage++ }
            3 -> { end(); EvilTwin.succeed(player!!) }
        }
    }
}

class MollyFailDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> playerl(FacialExpression.GUILTY, "Err, sorry. I seem to have messed it up a little.").also { stage++ }
            1 -> npcl(FacialExpression.FURIOUS, "Such incompetence! I should never have asked a baboon like you to do a complex task like this!").also { stage++ }
            2 -> npcl(FacialExpression.FURIOUS, "Get out of my sight!").also { stage++ }
            3 -> { end(); EvilTwin.fail(player!!) }
        }
    }
}
