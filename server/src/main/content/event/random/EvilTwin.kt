package content.event.random


import core.api.*
import core.api.utils.PlayerCamera
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.build.LandscapeParser
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Music
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/**
 * Grab the Evil Twin (2007-2009). Molly (one of twenty looks) takes the player to her room. Through the door, a pen of
 * suspects and a claw run from a control panel: move the claw over the girl who looks exactly like Molly and grab. The
 * claw carries whoever it catches to the cage and drops her in. Two tries. The twin caught: back to Molly for 1-5 noted
 * uncut gems and home. Out of tries: Molly calls the player a baboon and teleports them away. Dialogue from the OSRS
 * transcript of Molly.
 */
class MollyNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MOLLY_3892) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("I need your help, @name! It's my evil twin sister. Will you come with me?", "Okay, I'll help with your sister.", "Sorry, I'm busy.", OptionalEvents.PLEAS)

    override fun init() {
        super.init()
        val look = RandomFunction.random(EvilTwin.LOOKS)
        setAttribute(player, EvilTwin.ATTR_LOOK, look)
        transform(NPCs.MOLLY_3892 + look)
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        val look = getAttribute(player, EvilTwin.ATTR_LOOK, 0)
        sendChat("I need your help, ${player.username}!")
        RandomEventInstance.makeMandatory(player, RandomEvents.EVIL_TWIN)
        kidnapPlayer(this, player, EvilTwin.enter(player, look)) { _, _ -> }
    }

    override fun mandatoryInstanceRecapture(player: Player) {
        val look = getAttribute(player, EvilTwin.ATTR_LOOK, RandomFunction.random(EvilTwin.LOOKS))
        setAttribute(player, EvilTwin.ATTR_LOOK, look) // not saved: without it the twin among the suspects isn't this Molly's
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
    private const val ATTR_PEN = "eviltwin:pen"

    const val DOOR = 14982
    const val PANEL = 14978
    private const val CLAW = 14976
    /** The red mark on the floor under the claw, the room's own scenery (OSRS: Evil claw, 20811 and its target 20812). */
    private const val MARK = 14977
    /** The claw drops open, closes and goes up: the claw's own (its idle 3998 is of the same frames). */
    private const val CLAW_GRAB = 4000
    // The rest of the event's own animations and graphics, by their names in OSRS (RuneLite's AnimationID and SpotanimID).
    // The two graphics are the claw itself around the girl: 666 of the claw's grab (4000), 667 of its letting go (4002).
    private const val TWIN_GETTING_GRABBED = 4001 // lifted in step with 4000
    private const val TWIN_FALLING = 4003 // from the claw's height to the floor, and up on her feet
    private const val REACHING_CONTROL = 4004 // the player, at the panel
    private const val CLAW_GRABBED = 666
    private const val CLAW_DROP_TWIN = 667
    /** Ticks: the claw down and up again with her (3.3 s), and her fall until she stands (2.4 s). */
    private const val LIFT_TICKS = 5
    private const val FALL_TICKS = 4
    /** Client cycles into the grab when the claw closes at the floor: she cries out. */
    private const val CLOSES_AT = 50
    private val CRIES = intArrayOf(Sounds.FEMALE_HIT_506, Sounds.FEMALE_HIT_507, Sounds.FEMALE_HIT2_508, Sounds.FEMALE_HIT_2_510)
    /** Evil Twin Caught!, with Molly's reward (OSRS wiki: cache id 101). */
    const val CAUGHT_JINGLE = 101
    private val CLAW_HOME = Location.create(1870, 5132, 0)
    private val MOLLY_AT = Location.create(1860, 5136, 0)
    private val ARRIVE = Location.create(1862, 5136, 0)
    private val PEN_SW = Location.create(1866, 5124, 0)
    private val PEN_NE = Location.create(1875, 5131, 0)
    private val CAGE = Location.create(1866, 5124, 0) // the middle of the cage, in the pen's south-west corner
    private val CAGE_NE = Location.create(1867, 5125, 0)
    private val MOLLY_SIDE_OF_DOOR = Location.create(1864, 5137, 0) // the room's last tile, the door on its east edge
    /** The panel's view of the pen: the camera behind the panel, north of the pen, looking south over it. */
    private val VIEW_FROM = Location.create(1870, 5139, 0)
    private val VIEW_AT = Location.create(1870, 5127, 0)

    fun suspectFor(look: Int) = NPCs.SUSPECT_3852 + look
    /** The same girl hanging in the claw, which is part of her model: she stands and walks in the air (animation 3999). */
    fun inClawFor(look: Int) = NPCs.SUSPECT_3872 + look

    /** A suspect in the pen: where she started and where she is walking to. */
    class Suspect(val npc: NPC, val home: Location, var goal: Location? = null)

    /** The pen of one player's copy: the [floor] the suspects walk and the claw reaches, and those still loose. */
    class Pen(val region: DynamicRegion, val floor: Set<Location>, val suspects: MutableList<Suspect>) {
        /** The claw is at work: the panel does nothing until it is done. */
        var busy = false

        /**
         * One tick of wandering: now and then a suspect picks a tile up to [WANDER] from where she started and walks to it,
         * a step a tick. The engine's own wandering lets NPCs share a tile, so the steps are taken here, one suspect after
         * the other, and never onto a tile another stands on or has just stepped to.
         */
        fun wander() {
            val taken = suspects.mapTo(HashSet()) { it.npc.location }
            for (s in suspects.shuffled()) {
                val at = s.npc.location
                if (s.goal == null && RandomFunction.random(8) == 0)
                    s.goal = floor.filter { it != at && maxOf(Math.abs(it.x - s.home.x), Math.abs(it.y - s.home.y)) <= WANDER }.randomOrNull()
                val goal = s.goal ?: continue
                val dx = Integer.signum(goal.x - at.x); val dy = Integer.signum(goal.y - at.y)
                val step = listOf(dx to dy, dx to 0, 0 to dy).filter { it != 0 to 0 }.map { at.transform(it.first, it.second, 0) }
                    .firstOrNull { it in floor && it !in taken }
                if (step == null) { s.goal = null; continue } // there, or in another's way
                taken.remove(at); taken.add(step)
                walk(s.npc, step)
                if (step == goal) s.goal = null
            }
        }
    }

    private const val WANDER = 5
    fun pen(player: Player): Pen? = getAttribute<Pen?>(player, ATTR_PEN, null)

    private fun walk(npc: NPC, to: Location) {
        npc.walkingQueue.reset()
        npc.walkingQueue.addPath(to.x, to.y)
    }

    private fun local(player: Player, real: Location) = RandomEventInstance.local(player, real)

    fun enter(player: Player, look: Int): Location {
        val region = RandomEventInstance.create(player, RandomEventInstance.REGION_EVIL_TWIN)
        RandomEventInstance.spawn(region, NPC(NPCs.MOLLY_3892 + look), local(player, MOLLY_AT), Direction.EAST)
        // a floor mark without options is only in the client's map: put in the server's copy too, or it can't be moved with the claw
        val rest = local(player, CLAW_HOME)
        LandscapeParser.flagScenery(RegionManager.getRegionChunk(rest), rest.chunkOffsetX, rest.chunkOffsetY, Scenery(MARK, rest, 22, 0), true, true)
        region.setMusicId(Music.HEAD_TO_HEAD_612) // the copy has no music of its own
        // The twin and four civilians with other looks wander the pen, each from a tile of her own.
        val others = (0 until LOOKS).filter { it != look }.shuffled().take(4)
        val floor = (PEN_SW.x..PEN_NE.x).flatMap { x -> (PEN_SW.y..PEN_NE.y).map { y -> local(player, Location.create(x, y, 0)) } }
            .filter { !RegionManager.isClipped(it) } // not inside the cage
        val suspects = (listOf(look) + others).zip(floor.shuffled()).map { (l, at) ->
            Suspect(RandomEventInstance.spawn(region, NPC(suspectFor(l)), at, Direction.SOUTH), at)
        }
        val pen = Pen(region, floor.toSet(), suspects.toMutableList())
        setAttribute(player, ATTR_PEN, pen)
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (RandomEventInstance.region(player) !== region) return true
                pen.wander()
                return false
            }
        })
        setAttribute(player, ATTR_STATE, 0)
        setAttribute(player, ATTR_TRIES, 2)
        setAttribute(player, ATTR_CLAW, intArrayOf(CLAW_HOME.x, CLAW_HOME.y))
        return local(player, ARRIVE)
    }

    fun state(player: Player) = getAttribute(player, ATTR_STATE, 0)
    fun setState(player: Player, s: Int) = setAttribute(player, ATTR_STATE, s)
    fun look(player: Player) = getAttribute(player, ATTR_LOOK, 0)

    fun door(player: Player, door: Scenery) {
        val onMollySide = player.location.x <= local(player, MOLLY_SIDE_OF_DOOR).x
        val molly = findLocalNPC(player, NPCs.MOLLY_3892 + look(player)) ?: NPC(NPCs.MOLLY_3892 + look(player))
        if (onMollySide) {
            if (state(player) == 0) { openDialogue(player, MollyWaitDialogue(), molly); return }
            if (state(player) >= 2) { sendMessage(player, "You've done what Molly asked. Talk to her."); return }
            handleAutowalkDoor(player, door)
        } else {
            if (state(player) < 2) { openDialogue(player, MollyNotDoneDialogue(), molly); return }
            handleAutowalkDoor(player, door)
        }
    }

    fun openPanel(player: Player) {
        if (state(player) >= 2) { sendMessage(player, "The claw has no power left."); return }
        // a side panel (interface_configs: the single tab, walkable): opened and closed as one, or it stays on the screen
        openSingleTab(player, IFACE)
        showTries(player)
        animate(player, REACHING_CONTROL)
        // the view from the panel, so the arrows move the claw the way they point on the screen
        val camera = PlayerCamera(player)
        val from = local(player, VIEW_FROM); val at = local(player, VIEW_AT)
        camera.panTo(from.x, from.y, 1100, 100)
        camera.rotateTo(at.x, at.y, 300, 100)
    }

    private fun showTries(player: Player) =
        setInterfaceText(player, "Tries = ${getAttribute(player, ATTR_TRIES, 2)}", IFACE, TRIES_TEXT)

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
        if (button == CLOSE) { closePanel(player); return }
        if (state(player) >= 2 || pen(player)?.busy != false) return
        if (button == GRAB) { grab(player); return }
        val c = getAttribute(player, ATTR_CLAW, intArrayOf(CLAW_HOME.x, CLAW_HOME.y))
        val before = clawTile(player)
        val (dx, dy) = step(button) ?: return
        c[0] = (c[0] + dx).coerceIn(PEN_SW.x, PEN_NE.x)
        c[1] = (c[1] + dy).coerceIn(PEN_SW.y, CLAW_HOME.y) // its rest is a row nearer the panel than the suspects start
        setAttribute(player, ATTR_CLAW, c)
        val tile = clawTile(player)
        if (tile == before) return
        playAudio(player, Sounds.TWIN_MOVE_CRANE_2273)
        for (id in intArrayOf(CLAW, MARK)) part(id, before)?.let { SceneryBuilder.replace(it, it.transform(id, it.rotation, tile), true, true) }
    }

    /**
     * The claw comes down on its mark. Whoever stands there is lifted (the claw around her is then her own graphic, so the
     * room's claw goes), hangs in the claw to the cage, twin or not, and falls to its floor; nobody there, and it comes up
     * empty. One try each.
     */
    private fun grab(player: Player) {
        val pen = pen(player) ?: return
        val tile = clawTile(player)
        val cage = local(player, CAGE); val corner = local(player, CAGE_NE)
        if (tile.x <= corner.x && tile.y <= corner.y) {
            sendMessage(player, "You're supposed to be putting people in there, not taking them out!")
            return
        }
        pen.busy = true
        playAudio(player, Sounds.TWIN_LOWER_CRANE_2272)
        val suspect = pen.suspects.firstOrNull { it.npc.location == tile }
        if (suspect == null) {
            part(CLAW, tile)?.let { animateScenery(player, it, CLAW_GRAB) }
            lock(player, LIFT_TICKS + 1)
            later(player, pen, LIFT_TICKS + 1) {
                sendMessage(player, "The claw comes up empty.")
                tried(player, pen)
            }
            return
        }
        val npc = suspect.npc
        val look = npc.id - suspectFor(0)
        val way = maxOf(Math.abs(tile.x - cage.x), Math.abs(tile.y - cage.y))
        pen.suspects.remove(suspect)
        npc.walkingQueue.reset()
        lock(player, LIFT_TICKS + way + 1 + FALL_TICKS)
        part(CLAW, tile)?.let { SceneryBuilder.remove(it) }
        npc.animate(Animation(TWIN_GETTING_GRABBED))
        npc.graphics(Graphics(CLAW_GRABBED))
        playAudio(player, CRIES.random(), CLOSES_AT)
        later(player, pen, LIFT_TICKS) {
            npc.transform(inClawFor(look))
            npc.animate(Animation.RESET) // the last frames of both would draw a second claw over hers
            npc.graphics(Graphics(-1))
            walk(npc, cage)
            playAudio(player, Sounds.TWIN_MOVE_CRANE_LOOP_2270, loops = way * 6 / 5 + 1) // half a second each, a tile 0.6 s
            later(player, pen, way + 1) {
                npc.transform(suspectFor(look))
                npc.animate(Animation(TWIN_FALLING))
                npc.graphics(Graphics(CLAW_DROP_TWIN))
                playAudio(player, Sounds.TWIN_CRANE_DROP_2271)
                later(player, pen, FALL_TICKS) {
                    // the claw is over the cage now, its mark under it
                    SceneryBuilder.add(Scenery(CLAW, cage, 10, 0))
                    part(MARK, tile)?.let { SceneryBuilder.replace(it, it.transform(MARK, it.rotation, cage), true, true) }
                    setAttribute(player, ATTR_CLAW, intArrayOf(CAGE.x, CAGE.y))
                    if (look == look(player)) {
                        pen.busy = false
                        setState(player, 2)
                        closePanel(player)
                        sendNPCDialogueLines(player, NPCs.MOLLY_3892 + look, FacialExpression.HAPPY, false, "Well done! You managed to catch my sister!", "Come next door and talk to me.")
                    } else {
                        walk(npc, cage.transform(-1, 0, 0)) // aside, for the next one
                        sendMessage(player, "You've caught an innocent civilian!")
                        tried(player, pen)
                    }
                }
            }
        }
    }

    /** [task] in [ticks], unless the player's copy is gone by then. */
    private fun later(player: Player, pen: Pen, ticks: Int, task: () -> Unit) {
        runWorldTask(ticks) { if (RandomEventInstance.region(player) === pen.region) task() }
    }

    /** A try is spent without the twin: the panel shows the one left, or Molly has seen enough. */
    private fun tried(player: Player, pen: Pen) {
        pen.busy = false
        val tries = getAttribute(player, ATTR_TRIES, 2) - 1
        setAttribute(player, ATTR_TRIES, tries)
        if (tries > 0) {
            if (player.interfaceManager.singleTab?.id == IFACE) showTries(player)
            return
        }
        setState(player, 3)
        closePanel(player)
        sendNPCDialogueLines(player, NPCs.MOLLY_3892 + look(player), FacialExpression.NEUTRAL, false, "Well, you tried your best I suppose.", "Come next door and talk to me.")
    }

    fun succeed(player: Player) {
        cleanup(player)
        returnPlayer(player)
        val gem = intArrayOf(1624, 1622, 1620, 1618).random() // noted uncut sapphire, emerald, ruby, diamond
        val amount = if (OsrsRewards.on) RandomFunction.random(2, 5) else RandomFunction.random(1, 6)
        addItemOrDrop(player, gem, amount)
        playJingle(player, CAUGHT_JINGLE)
        sendMessage(player, "Molly's given you $amount noted ${getItemName(gem - 1).lowercase()}${if (amount > 1) "s" else ""}.")
    }

    fun fail(player: Player) {
        cleanup(player)
        // straight there from her room: a second teleport, cast before the first one has landed, is refused by the room's zone
        setAttribute(player, "/save:original-loc", FAILURE.random())
        returnPlayer(player)
    }

    fun leave(player: Player) {
        cleanup(player)
        returnPlayer(player)
    }

    private fun cleanup(player: Player) {
        closePanel(player)
        removeAttributes(player, ATTR_STATE, ATTR_TRIES, ATTR_CLAW, ATTR_LOOK, ATTR_PEN)
        RandomEventInstance.finish(player)
    }

    /** Where Molly throws a player who caught two civilians: those of OSRS's places (wiki, Evil twin) that are open floor here. */
    val FAILURE = listOf(
        Location.create(3279, 3500, 1), // Jolly Boar Inn
        Location.create(3229, 3223, 1), // Lumbridge Castle, northern gate tower
        Location.create(3097, 9567, 0), // Wizards' Tower basement
        Location.create(3287, 3190, 2), // over Zeke's scimitar shop
        Location.create(2964, 3213, 1), // Rimmington, north-eastern house
        Location.create(2519, 3426, 1), // Tourist Information Centre
        Location.create(2700, 3403, 2), // Thormac's tower
        Location.create(2787, 3515, 0), // Camelot, outside the topiary
        Location.create(2651, 3163, 1), // Port Khazard, over the anvil
        Location.create(2772, 3234, 0), // Brimhaven's northern dock
        Location.create(2207, 4934, 1), // Burthorpe Games Room stairwell
    )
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
        on(EvilTwin.DOOR, IntType.SCENERY, "open") { player, node ->
            if (getAttribute<String?>(player, RandomEventInstance.MANDATORY, null) != RandomEvents.EVIL_TWIN.name) return@on false
            EvilTwin.door(player, node as Scenery)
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
