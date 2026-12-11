package content.area.daemonheim

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.net.packet.PacketRepository
import core.net.packet.context.MinimapStateContext
import core.net.packet.out.MinimapState
import core.tools.END_DIALOGUE
import core.tools.RandomFunction

/**
 * Daemonheim's surface as Dungeoneering's launch had it (601's map, squares 13625-13627 and 13881-13883, server/tools/cache),
 * and the Fremennik ferry from Al Kharid. The castle's own people (the tutor, the Rewards trader, Thok) and what lies
 * past the entrance are content.skill.dungeoneering's; this side calls it through [DaemonheimEntrance]. Ids are this
 * world's, 601's in brackets.
 */
object Daemonheim {
    // ---- npcs ----
    const val SHIPMASTER = 9996           // Daemonheim's jetty, "Talk-to", "Sail" (9707)
    const val SHIPMASTER_AL_KHARID = 9997 // Al Kharid's jetty (9708)
    const val WARRIOR = 9998              // Fremennik warrior north of Al Kharid's bank, with the banner (9709)
    const val BANKER = 9999               // Fremennik banker, "Bank", "Collect" (9710)
    const val ESTRITH = 10003             // (9714)
    const val SONJE = 10004               // (9715)
    const val WIGLAF = 10005              // (9716)
    const val ROOK = 10008                // (9719)
    const val GULL = 10006                // (9717)
    const val CORMORANT = 10007           // (9718)
    const val CHICKEN_WHITE = 11545       // (11256)
    const val CHICKEN_BROWN = 11546       // (11257)

    // ---- locs ----
    const val ENTRANCE = 57000            // Dungeon entrance, "Climb-down" (48496, both of the castle's)
    /** The castle hall's barriers to the floor groups' rooms (49251-49256): Dungeoneering's [DaemonheimEntrance.barrier]. */
    val BARRIERS = mapOf(
        57001 to "frozen",       // (49251)
        57002 to "abandoned 1",  // (49252)
        57003 to "furnished",    // (49253)
        57004 to "abandoned 2",  // (49254)
        57005 to "free-for-all", // (49255)
        57006 to "free-for-all", // (49256)
    )
    /**
     * The castle's two staircases, each its "Climb-up" in the hall and its "Climb-down" at the top, to the tile of the
     * other's twin (the hall's at 3447,3734 and 3451,3734, the upper floor's at 3448,3738 and 3451,3738).
     */
    val STAIRS = mapOf(
        57996 to Location(3448, 3738, 1), // Staircase, "Climb-up" (48612), west
        57997 to Location(3451, 3738, 1), // (48611), east
        57998 to Location(3447, 3734, 0), // Staircase, "Climb-down" (50567), west
        57999 to Location(3451, 3734, 0), // (50568), east
    )

    // ---- places (the current wiki's maps of each NPC; the jetties by 601's ships at 3515,3690 and 3251,3168) ----
    /** In front of the west entrance: where the dungeon returns you. */
    val ENTRANCE_RETURN = Location(3445, 3730, 0)
    val JETTY = Location(3512, 3692, 0)
    val AL_KHARID_JETTY = Location(3255, 3170, 0)
}

/**
 * The hooks content.skill.dungeoneering sets at startup: [enter] for the entrance's Climb-down, [barrier] for the hall's
 * barriers (with the floor group's name). While unset the entrance is sealed.
 */
object DaemonheimEntrance {
    @JvmStatic var enter: ((Player) -> Unit)? = null
    @JvmStatic var barrier: ((Player, String) -> Unit)? = null
    const val SEALED = "The dungeon is sealed for now."
}

class DaemonheimListeners : InteractionListener {
    override fun defineListeners() {
        on(Daemonheim.ENTRANCE, IntType.SCENERY, "climb-down") { player, _ ->
            DaemonheimEntrance.enter?.invoke(player) ?: sendMessage(player, DaemonheimEntrance.SEALED)
            return@on true
        }
        for ((id, group) in Daemonheim.BARRIERS) on(id, IntType.SCENERY, "pass-through") { player, _ ->
            DaemonheimEntrance.barrier?.invoke(player, group) ?: sendMessage(player, DaemonheimEntrance.SEALED)
            return@on true
        }
        // 601's stairs: no animation, the far side of the other floor's twin
        for ((id, twin) in Daemonheim.STAIRS) on(id, IntType.SCENERY, if (twin.z == 1) "climb-up" else "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, null, ClimbActionHandler.getDestination(getScenery(twin)!!))
            return@on true
        }
        on(Daemonheim.SHIPMASTER, IntType.NPC, "talk-to") { player, node -> openDialogue(player, ShipmasterDialogue(home = true), node as NPC); return@on true }
        on(Daemonheim.SHIPMASTER_AL_KHARID, IntType.NPC, "talk-to") { player, node -> openDialogue(player, ShipmasterDialogue(home = false), node as NPC); return@on true }
        on(Daemonheim.SHIPMASTER, IntType.NPC, "sail") { player, _ -> sail(player, toDaemonheim = false); return@on true }
        on(Daemonheim.SHIPMASTER_AL_KHARID, IntType.NPC, "sail") { player, _ -> sail(player, toDaemonheim = true); return@on true }
        on(Daemonheim.WARRIOR, IntType.NPC, "talk-to") { player, node -> openDialogue(player, WarriorDialogue(), node as NPC); return@on true }
        on(Daemonheim.SONJE, IntType.NPC, "talk-to") { player, node -> openDialogue(player, SonjeDialogue(), node as NPC); return@on true }
        on(Daemonheim.WIGLAF, IntType.NPC, "talk-to") { player, node ->
            sendNPCDialogue(player, node.id, "I'm sorry, I'm really busy. Maybe next time?")
            return@on true
        }
    }

    companion object {
        /** The ferry: a fade, the crossing, and the other jetty. */
        fun sail(player: Player, toDaemonheim: Boolean) {
            lock(player, 6)
            player.interfaceManager.openOverlay(core.game.component.Component(115))
            PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 2))
            queueScript(player, 4, QueueStrength.SOFT) { _ ->
                teleport(player, if (toDaemonheim) Daemonheim.JETTY else Daemonheim.AL_KHARID_JETTY)
                PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 0))
                player.interfaceManager.closeOverlay()
                sendMessage(player, if (toDaemonheim) "The ship arrives at Daemonheim." else "The ship arrives at Al Kharid.")
                return@queueScript stopExecuting(player)
            }
        }
    }
}

/** The shipmaster's two moods (the wiki's transcript: Daemonheim's today, Al Kharid's as it was). */
class ShipmasterDialogue(private val home: Boolean) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        if (home) when (stage) {
            0 -> { npcl(FacialExpression.HAPPY, "Do you want to set sail?"); stage = 1 }
            1 -> { options("Yes, please (Al Kharid).", "Not right now, thanks.", "You look happy."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.HAPPY, "All aboard, then."); stage = 3 }
                2 -> { npcl(FacialExpression.HAPPY, "Suit yourself. I'll be here soaking up the atmosphere if you change your mind."); stage = END_DIALOGUE }
                else -> { npcl(FacialExpression.HAPPY, "Indeed, ${if (player!!.isMale) "brother" else "sister"}! I simply can't get enough of this place."); stage = 10 }
            }
            3 -> { end(); DaemonheimListeners.sail(player!!, toDaemonheim = false) }
            10 -> { npcl(FacialExpression.HAPPY, "The brisk sea air, the refreshing chill. It really gets the blood pumping."); stage = 11 }
            11 -> { npcl(FacialExpression.HAPPY, "Anyway, listen to me ramble. Are we to set sail?"); stage = 1 }
        } else when (stage) {
            0 -> { npcl(FacialExpression.ANNOYED, "You want passage to Daemonheim?"); stage = 1 }
            1 -> { options("Yes, please.", "Not right now, thanks.", "Daemonheim?", "Why are you so grumpy?"); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.ANNOYED, "Well, don't stand around. Get on board."); stage = 3 }
                2 -> { npcl(FacialExpression.ANNOYED, "Well, be on your way then. Leave me in peace!"); stage = END_DIALOGUE }
                3 -> { npcl(FacialExpression.ANNOYED, "Yes, the icy peninsula far to the north of here."); stage = 10 }
                else -> { npcl(FacialExpression.ANGRY, "Grumpy? I should kill you where you stand!"); stage = 20 }
            }
            3 -> { end(); DaemonheimListeners.sail(player!!, toDaemonheim = true) }
            10 -> { npcl(FacialExpression.ANNOYED, "Ice, snow, harsh winds..."); stage = 11 }
            11 -> { npcl(FacialExpression.ANNOYED, "...and no sand or swamp sludge, clogging up every orifice."); stage = 12 }
            12 -> { npcl(FacialExpression.ANNOYED, "Are you done with questions? Can we go now?"); stage = 1 }
            20 -> { npcl(FacialExpression.ANNOYED, "But that wouldn't help with this damned humidity."); stage = 21 }
            21 -> { npcl(FacialExpression.ANNOYED, "I need the snow in my boots, the sea wind stinging my face..."); stage = 22 }
            22 -> { npcl(FacialExpression.ANNOYED, "That's why I want to leave. Are you ready to go to Daemonheim?"); stage = 1 }
        }
    }
}

/** The recruiter by Al Kharid's bank (the wiki's transcript). */
class WarriorDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.NEUTRAL, "You! You look like a capable adventurer. We need your help."); stage = 1 }
            1 -> { options("What do you need?", "Why do you need me?", "Sounds good!", "Sorry, I'm too busy."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.NEUTRAL, "My Fremennik clansmen and I have embarked on a test of skill and combat in the far north."); stage = 10 }
                2 -> { npcl(FacialExpression.NEUTRAL, "You seem like a ${if (player!!.isMale) "man" else "woman"} with fire in ${if (player!!.isMale) "his" else "her"} heart."); stage = 20 }
                3 -> { npcl(FacialExpression.HAPPY, "Excellent! Just look for the jetty nearby. There, a boat will take you to your destination."); stage = END_DIALOGUE }
                else -> { npcl(FacialExpression.NEUTRAL, "Suit yourself. We'll be here if you change your mind."); stage = END_DIALOGUE }
            }
            10 -> { npcl(FacialExpression.NEUTRAL, "Unfortunately, it's proving more of a challenge than we had anticipated."); stage = 11 }
            11 -> { npcl(FacialExpression.NEUTRAL, "They need reinforcements to explore the dungeons there: to fight, or, if not, to provide support to those who do."); stage = 12 }
            12 -> { options("Why do you need me?", "How dangerous is this?", "Sounds good!", "Sorry, I'm too busy."); stage = 13 }
            13 -> when (buttonID) {
                2 -> { npcl(FacialExpression.NEUTRAL, "There are challenges for adventurers of all skill-levels."); stage = 14 }
                else -> { stage = 2; handle(componentID, if (buttonID == 1) 2 else buttonID) }
            }
            14 -> { npcl(FacialExpression.NEUTRAL, "My clansmen can explain more when you arrive."); stage = 12 }
            20 -> { npcl(FacialExpression.NEUTRAL, "A thirst for adventure, am I wrong?"); stage = 12 }
        }
    }
}

class SonjeDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { playerl(FacialExpression.NEUTRAL, "Hello there, what do you do here?"); stage = 1 }
            1 -> { npcl(FacialExpression.NEUTRAL, "Sorry, I'm busy and can't really talk right now. Go up to the castle and talk to the tutor there."); stage = 2 }
            2 -> { playerl(FacialExpression.NEUTRAL, "Okay, thanks. I'll leave you to it."); stage = END_DIALOGUE }
        }
    }
}

/** Estrith on her rounds, and Wiglaf's answer when she passes his pot (the wiki's lines). */
class EstrithBehavior : NPCBehavior(Daemonheim.ESTRITH) {
    private val lines = listOf(
        "Yet another round with nothing interesting happening.",
        "Time to do my rounds, I suppose.",
        "If that smuggler is sneaking about again, I'll have his head on a rusty pike.",
        "Hey you! I've got my eyes on you. You better not try any funny business around here.",
        "Oh look! Some rocks! Oh, and some more rocks! It can't get more exciting than this.",
    )
    private val wiglaf = listOf(
        "Don't forget dessert: beer, mead and some more beer.",
        "Aye, you are right there. The meat here is more brown - grey if we're lucky.",
        "No red meat today, Estrith. Seagull nuggets.",
        "Why use a comb when you can use a fork? Eat what you find.",
        "Innards in your hair? I found a finger in the gruel yesterday.",
        "Save those innards, Estrith. They'll do for soup.",
    )

    override fun tick(self: NPC): Boolean {
        if (RandomFunction.random(150) != 0) return true
        val cook = core.game.world.map.RegionManager.getLocalNPCs(self.location, 6).firstOrNull { it.id == Daemonheim.WIGLAF }
        if (cook != null) {
            sendChat(self, "Soon we'll be home, eating red meat and combing innards from our hair.")
            if (RandomFunction.random(3) != 0) sendChat(cook, wiglaf.random(), 3)
        } else sendChat(self, lines.random())
        return true
    }
}
