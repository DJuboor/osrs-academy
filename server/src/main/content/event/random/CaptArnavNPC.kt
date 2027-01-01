package content.event.random

import content.event.random.RandomEventNPC
import core.api.lock
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 *  Note that in Jan 2009, He randomly appears when you are farming.
 *  In Mar 2009 onwards, he randomly appears anytime and will teleport you to an island at 1627 5162
 *
 *  OSRS 2014: http://youtu.be/AYRiwlmlV4k
 *  OSRS 2014: http://youtu.be/XmP-_ZHsEGs
 */
class CaptArnavNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.CAPT_ARNAV_2308) {
    override val waits get() = true // academy
    lateinit var phrases: Array<String>

    override fun tick() {
        sayLine(this, phrases, true, true)
        if (ticksLeft == 2 && !quiet) {
            lock(player, 2)
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        player.setAttribute("random:pause", true)
        player.dialogueInterpreter.open(CaptArnavDialogue(), npc)
    }

    override fun init() {
        super.init()
        phrases = arrayOf(
            "Avast there, ${player.username}!",
            "Ahoy, ${player.username}!",
            "Parley wi' me, my old fruit!",
            "I needs yer help, ${player.username}!",
            "I got treasure here, ${player.username}!",
            "Shiver me' timbers, are you ignoring me?",
            "Will ye help an old pirate, ${player.username}?!",
            "I knows somethin' you should knows, ${player.username}?",
            "Arrr!, no-one ignores me!"
        )
        sendChat(phrases.random().replace("@name", player.username.capitalize()))
    }

    override fun onTimeUp() {
        noteAndTeleport()
        terminate()
    }
}