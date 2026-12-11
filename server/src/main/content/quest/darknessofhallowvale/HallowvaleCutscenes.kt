package content.quest.darknessofhallowvale

import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.AMBUSHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNOCKED_OUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.PAPYRUS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SARIUS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SARIUS_SPOKE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEARCH_BUSH
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_2
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.VANSTROM
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.VANSTROM_ATTACK
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.WEST_SKETCHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.stage
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The quest's three scenes, from the transcript's stage directions: the werewolves at the bush west of Paterdomus,
 * the three vampyres over a tray of blood tithe pouches while the west side is sketched, and Vanstrom Klause on the
 * south wall with Sarius Guile. All play on the live map (no instance): where the 2006 vampyre scene was staged is not
 * in any local source, so the three stand on the west wall in front of the player.
 */
object HallowvaleCutscenes {
    private const val ANIM_KNOCKED = 2556
    private const val ANIM_ON_KNEES = 2557
    private const val ANIM_FALL = 2645
    private const val ANIM_LYING = 2646
    private const val ANIM_GET_UP = 2659

    fun ambush(player: Player) {
        if (stage(player) != SEARCH_BUSH) return
        AmbushCutscene(player).start()
    }

    fun vampyres(player: Player) = VampyreCutscene(player).start()

    /** The south sketch's interruption: Vanstrom lands beside the player and attacks. */
    fun vanstrom(player: Player) {
        if (findLocalNPCs(player, intArrayOf(VANSTROM_ATTACK), 10).any { getAttribute(it, "hallowvale:owner", null as Player?) === player }) return
        DarknessOfHallowvale.setStage(player, VANSTROM)
        player.prayer.reset()
        val spot = listOf(Location.create(1, 0, 0), Location.create(-1, 0, 0), Location.create(0, 1, 0)).map { player.location.transform(it.x, it.y, 0) }
            .firstOrNull { core.game.world.map.RegionManager.isTeleportPermitted(it) } ?: player.location
        val v = NPC.create(VANSTROM_ATTACK, spot)
        v.isRespawn = false
        v.isWalks = true
        setAttribute(v, "hallowvale:owner", player)
        v.init()
        face(v, player)
        sendNPCDialogue(player, VANSTROM_ATTACK, "Ha! So we meet again, ${player.username.replaceFirstChar { it.uppercase() }}. Prepare to die!", FacialExpression.ANGRY)
        runTask(player, 2) { v.attack(player) }
    }

    /** Five blows: the player is down, and Sarius Guile arrives. */
    fun knockedOut(player: Player, vanstrom: NPC) {
        if (stage(player) != VANSTROM) return
        vanstrom.properties.combatPulse.stop()
        player.properties.combatPulse.stop()
        player.lock()
        animate(player, ANIM_FALL)
        runWorldTask(2) { animate(player, ANIM_LYING); blackout(player, true) }
        DarknessOfHallowvale.setStage(player, KNOCKED_OUT)
        setAttribute(player, "hallowvale:vanstrom", vanstrom)
        runWorldTask(3) { player.unlock(); sariusArrives(player) }
    }

    fun sariusArrives(player: Player) {
        if (stage(player) != KNOCKED_OUT) return
        val sarius = findLocalNPCs(player, intArrayOf(DarknessOfHallowvale.SARIUS_WRAPPER), 15).firstOrNull()
            ?: getAttribute(player, "hallowvale:vanstrom", null as NPC?)
            ?: NPC(SARIUS, player.location)
        DialogueLabeller.open(player, SariusArrivalDialogue(), sarius)
    }

    /** "You make the sketch of the western approach.": the end of the vampyre scene. */
    fun westSketch(player: Player) {
        if (stage(player) == DarknessOfHallowvale.NORTH_SKETCHED && removeItem(player, PAPYRUS) && addItem(player, SKETCH_2)) {
            sendMessage(player, "You make the sketch of the western approach.")
            DarknessOfHallowvale.setStage(player, WEST_SKETCHED)
        }
    }

    fun rise(player: Player) { blackout(player, false); animate(player, ANIM_GET_UP) }

    /** The cache's knocked-out screen (MYQ3_BLACKOUT), over the game view while the player is out. */
    fun blackout(player: Player, on: Boolean) {
        if (on) player.interfaceManager.openOverlay(core.game.component.Component(HallowvaleListeners.BLACKOUT_IFACE))
        else if (player.interfaceManager.overlay?.id == HallowvaleListeners.BLACKOUT_IFACE) player.interfaceManager.closeOverlay()
    }
    fun knockedDown(player: Player) { animate(player, ANIM_KNOCKED); runTask(player, 2) { animate(player, ANIM_ON_KNEES) } }
}

/** Sarius Guile over the beaten player, Vanstrom leaving, and her riddle. */
class SariusArrivalDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(SARIUS, "Sorry for the interruption, Lord Vanstrom, but Lady Vanescula 'requests' that this individual be questioned before being used as a punch bag.")
        npc(VANSTROM_ATTACK, "I take no orders from food sacks like you, Guile. Attend to this yourself. In any case, ${if (player?.isMale != false) "he" else "she"} wasn't much of a punch bag anyway.")
        exec { player, _ ->
            getAttribute(player, "hallowvale:vanstrom", null as NPC?)?.let { animate(it, 1851); runTask(it, 2) { it.clear() } }
            removeAttribute(player, "hallowvale:vanstrom")
        }
        npc(SARIUS, "Awaken! There are things for you to know.")
        exec { player, _ -> HallowvaleCutscenes.rise(player) }
        player("Huh? What happened?")
        npc(SARIUS, "Your life may be forfeit but for now you live. My mistress will understand my motives. She has an interest in the one called Safalaan.")
        npc(SARIUS, "As a gesture for my intervening on your behalf, I'd take it as a kindness if you would deliver a message to him.")
        exec { player, _ -> DarknessOfHallowvale.setStage(player, SARIUS_SPOKE) }
        npc(SARIUS, "The message you will find secreted behind tiles where smoke is carried away from the depiction of statuesque evil.")
        npc(SARIUS, "And now be away, but forget not the task that Safalaan set you! For why else would you be here?")
        exec { player, npc -> HallowvaleListeners.sariusLeaves(player, npc) }
    }
}

/** The werewolves at the bush west of Paterdomus's steps. */
class AmbushCutscene(player: Player) : Cutscene(player) {
    private fun local(x: Int, y: Int): Pair<Int, Int> = (x - base.x) to (y - base.y)

    override fun setup() {
        setExit(player.location)
        val (ax, ay) = local(player.location.x - 1, player.location.y - 1)
        val (bx, by) = local(player.location.x + 1, player.location.y - 1)
        addNPC(DarknessOfHallowvale.SHADOWY_FIGURES[0], ax, ay, Direction.NORTH)
        addNPC(DarknessOfHallowvale.SHADOWY_FIGURES[1], bx, by, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        val a = DarknessOfHallowvale.SHADOWY_FIGURES[0]
        val b = DarknessOfHallowvale.SHADOWY_FIGURES[1]
        when (stage) {
            0 -> dialogueUpdate("You search the bushes and find someone lying unconscious.")
            1 -> { dialogueClose(); HallowvaleCutscenes.knockedDown(player); getNPC(a)?.let { face(it, player); animate(it, 6554) }; timedUpdate(3) }
            2 -> { HallowvaleCutscenes.blackout(player, true); timedUpdate(3) }
            3 -> dialogueUpdate(a, FacialExpression.ANGRY, "I told you to hide it properly!")
            4 -> dialogueUpdate(b, FacialExpression.NEUTRAL, "Not to worry! Now we've got more!")
            5 -> dialogueUpdate(a, FacialExpression.NEUTRAL, "Nah, we can't take her. It'll look suspicious.")
            6 -> dialogueUpdate(b, FacialExpression.NEUTRAL, "Let's go! Have you got the tithe?")
            7 -> dialogueUpdate(a, FacialExpression.NEUTRAL, "Of course!")
            8 -> { dialogueClose(); clearNPCs(); timedUpdate(3) }
            9 -> { HallowvaleCutscenes.blackout(player, false); timedUpdate(3) }
            10 -> {
                HallowvaleCutscenes.rise(player)
                DarknessOfHallowvale.setStage(player, AMBUSHED)
                playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Ouch! My poor head!")
            }
            11 -> end(false)
        }
    }
}

/** Vanstrom, Vanescula and Ranis over the blood tithe pouches, seen while the west side is sketched. */
class VampyreCutscene(player: Player) : Cutscene(player) {
    private val vanstrom = DarknessOfHallowvale.VANSTROM_HUMAN
    private val vanescula = DarknessOfHallowvale.VANESCULA
    private val ranis = DarknessOfHallowvale.RANIS

    override fun setup() {
        setExit(player.location)
        val sx = player.location.x - base.x
        val sy = player.location.y - base.y
        val z = player.location.z
        addNPC(DarknessOfHallowvale.TRAY_JUVINATE, sx + 1, sy + 5, Direction.SOUTH, z)
        addNPC(vanstrom, sx, sy + 5, Direction.SOUTH, z)
        addNPC(vanescula, sx, sy + 7, Direction.SOUTH, z)
        addNPC(ranis, sx + 1, sy + 7, Direction.SOUTH, z)
    }

    override fun runStage(stage: Int) {
        val sx = player.location.x - base.x
        val sy = player.location.y - base.y
        when (stage) {
            0 -> { animate(player, HallowvaleListeners.ANIM_SKETCH); moveCamera(sx - 3, sy + 3, 600, 4); rotateCamera(sx, sy + 6, 300, 4); timedUpdate(3) }
            1 -> dialogueUpdate(vanstrom, FacialExpression.NEUTRAL, "So yes, Lady Vanescula, we're getting maximum yield from the current rotation. And more tithes are coming in all the time.")
            2 -> dialogueUpdate(vanescula, FacialExpression.HAPPY, "Good, good! You seem to be well in control.")
            3 -> dialogueUpdate(vanstrom, FacialExpression.NEUTRAL, "If I remember, madam, I had little choice. You were quite... 'persuasive' the last time we met.")
            4 -> dialogueUpdate(vanescula, FacialExpression.LAUGH, "Ha, ha, ha. Vanstrom, you do make me laugh.")
            5 -> dialogueUpdate(vanstrom, FacialExpression.NEUTRAL, "Perhaps a light refreshment m'lady? This is from the fresh batch.")
            6 -> dialogueUpdate(vanescula, FacialExpression.HAPPY, "Why, with these blood tithes you're really spoiling us!")
            7 -> dialogueUpdate(ranis, FacialExpression.NEUTRAL, "Visciously efficient as ever, Vanstrom! You never fail to please us.")
            8 -> { dialogueClose(); listOf(vanstrom, vanescula, ranis).forEach { id -> getNPC(id)?.let { animate(it, 2579) } }; timedUpdate(3) }
            9 -> dialogueUpdate(vanescula, FacialExpression.HAPPY, "Mmm, delicious! Well, it's been lovely as usual, Vanstrom.")
            10 -> { dialogueClose(); getNPC(vanescula)?.transform(DarknessOfHallowvale.VANESCULA_VYRE); getNPC(ranis)?.transform(DarknessOfHallowvale.RANIS_VYRE); timedUpdate(2) }
            11 -> dialogueUpdate(DarknessOfHallowvale.VANESCULA_VYRE, FacialExpression.NEUTRAL, "But we really have to get on.")
            12 -> { dialogueClose(); getNPC(vanstrom)?.transform(DarknessOfHallowvale.VANSTROM_VYRE); timedUpdate(2) }
            13 -> dialogueUpdate(DarknessOfHallowvale.VANSTROM_VYRE, FacialExpression.NEUTRAL, "The same is true for me, m'lady.")
            14 -> {
                dialogueClose()
                listOf(vanstrom, vanescula, ranis).forEach { id -> getNPC(id)?.let { animate(it, 1851) } }
                timedUpdate(3)
            }
            15 -> { clearNPCs(); resetCamera(); end(false) { HallowvaleCutscenes.westSketch(player) } }
        }
    }
}

/** The two people whose dialogue plugin another quest owns call these first (one `// academy:` line each). */
object HallowvaleRoutes {
    /** King Roald (KingRoaldDialogue): the talk about Morytania while the quest has business with him. */
    @JvmStatic fun roald(player: Player, npc: NPC): Boolean {
        if (getAttribute(player, "hallowvale:roald-skip", false)) { removeAttribute(player, "hallowvale:roald-skip"); return false }
        if (!RoaldHallowvaleDialogue.wants(player)) return false
        runTask(player, 0) { DialogueLabeller.open(player, RoaldHallowvaleDialogue(), npc) }
        return true
    }

    /** Drezel under Paterdomus (DrezelMonumentDialogue, NPC 7707): Veliaf's errand, the werewolves, the edicts. */
    @JvmStatic fun drezel(player: Player, npc: NPC): Boolean {
        if (!DrezelHallowvaleDialogue.wants(player)) return false
        runTask(player, 0) { DialogueLabeller.open(player, DrezelHallowvaleDialogue(), npc) }
        return true
    }
}
