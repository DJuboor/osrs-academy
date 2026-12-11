package content.quest.insearchofthemyreque

import core.api.animate
import core.api.sendChat
import core.api.sendMessage
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.NPCs

/**
 * Vanstrom in the hideout: a mist comes in at the door and becomes the man from the tavern; he kills Sani Piliu and
 * Harold Evans with blood magic, shows himself a vampyre, and leaves his hellhound for the rest. Lines and their order
 * are the transcript's; each is said over the speaker's head as well as in the chatbox, as it was.
 *
 * Played in a copy of the hideout's region (13977). The camera positions, the spell's animation and graphic (Blood
 * Barrage: 1979, 377) and the death animation (836) are chosen, not read from a source.
 */
class VanstromCutscene(player: Player) : Cutscene(player) {

    private fun say(npcId: Int, text: String, expression: FacialExpression = FacialExpression.NEUTRAL, chathead: Int = npcId) {
        getNPC(npcId)?.let { sendChat(it, text) }
        dialogueUpdate(chathead, expression, text)
    }

    /** Vanstrom strikes one of the Myreque down. */
    private fun kill(victim: NPC?) {
        val vanstrom = getNPC(HUMAN) ?: return
        victim ?: return
        vanstrom.faceLocation(victim.location)
        animate(vanstrom, 1979)
        victim.graphics(Graphics(377))
        animate(victim, 836)
    }

    override fun setup() {
        setExit(Location.create(3506, 9836, MyrequeListeners.PLANE_AFTER))
        loadRegion(13977)
        addNPC(NPCs.VELIAF_HURTZ_1569, 50, 46, Direction.SOUTH)
        addNPC(NPCs.SANI_PILIU_1570, 52, 45, Direction.SOUTH)
        addNPC(NPCs.HAROLD_EVANS_1571, 48, 45, Direction.SOUTH)
        addNPC(NPCs.RADIGAD_PONFIT_1572, 56, 42, Direction.WEST)
        addNPC(NPCs.POLMAFI_FERDYGRIS_1573, 57, 46, Direction.WEST)
        addNPC(NPCs.IVAN_STROM_1574, 56, 50, Direction.SOUTH_WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                timedUpdate(5)
            }
            1 -> {
                teleport(player, 50, 44)
                player.faceLocation(getNPC(NPCs.VELIAF_HURTZ_1569)!!.location)
                moveCamera(51, 52, 700)
                rotateCamera(49, 42, 200)
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                timedUpdate(4)
            }
            3 -> {
                addNPC(NPCs.MIST_1578, 48, 40, Direction.NORTH)
                say(NPCs.VELIAF_HURTZ_1569, "Hey, what's that mist coming in through the door? WE'VE A VAMPYRE IN THE ROOM!", FacialExpression.AFRAID)
            }
            4 -> {
                sendMessage(player, "You see a shifting mist enter the room!")
                getNPCs(NPCs.VELIAF_HURTZ_1569).plus(getNPCs(NPCs.SANI_PILIU_1570)).plus(getNPCs(NPCs.HAROLD_EVANS_1571))
                    .forEach { it.faceLocation(base.transform(49, 41, 0)) }
                player.faceLocation(base.transform(49, 41, 0))
                timedUpdate(4)
            }
            5 -> {
                getNPC(NPCs.MIST_1578)?.clear()
                addNPC(HUMAN, 49, 41, Direction.NORTH)
                say(HUMAN, "Ha, ha, ha... you took me straight to them!", FacialExpression.LAUGH)
            }
            6 -> say(HUMAN, "The little dears are going to wonder which side you're on!", FacialExpression.EVIL_LAUGH)
            7 -> say(NPCs.SANI_PILIU_1570, "It's Vanstrom! We're dead!", FacialExpression.AFRAID)
            8 -> say(HUMAN, "Quite right...")
            9 -> {
                kill(getNPC(NPCs.SANI_PILIU_1570))
                timedUpdate(4)
            }
            10 -> {
                getNPC(NPCs.SANI_PILIU_1570)?.clear()
                say(HUMAN, "Sorry, Harold, you too!")
            }
            11 -> {
                kill(getNPC(NPCs.HAROLD_EVANS_1571))
                timedUpdate(4)
            }
            12 -> {
                getNPC(NPCs.HAROLD_EVANS_1571)?.clear()
                getNPC(HUMAN)?.transform(VAMPYRE)
                say(HUMAN, "And now I'm going to finish the rest of them off.", chathead = VAMPYRE)
            }
            13 -> say(HUMAN, "With my little pet!", FacialExpression.EVIL_LAUGH, VAMPYRE)
            14 -> {
                getNPC(HUMAN)?.transform(FLYING)
                say(HUMAN, "Ha ha ha ha haaaaaa!", FacialExpression.EVIL_LAUGH, VAMPYRE)
            }
            15 -> end { MyrequeListeners.ensureHound(player) }
        }
    }

    companion object {
        /** Vanstrom on his feet as a man, as a vampyre, and in the air (the cache's three forms after the seated 1577). */
        const val HUMAN = NPCs.VANSTROM_KLAUSE_1579
        const val VAMPYRE = NPCs.VANSTROM_KLAUSE_1580
        const val FLYING = NPCs.VANSTROM_KLAUSE_1581
    }
}
