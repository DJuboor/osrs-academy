package content.event.random

import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.TeleportManager
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.tools.secondsToTicks
import org.rs09.consts.NPCs

/**
 * The Mysterious Old Man who only wants to be talked to (2009 article, "Appearance"; OSRS transcript lines): he
 * greets the player in turn with a bow, a wave, a think and an angry emote; talked to, he gives a present (the strange
 * box's prize list); ignored, he teleports the player to one of the failure locations.
 */
class OldManGiftNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MYSTERIOUS_OLD_MAN_410) {
    private var talked = false

    override fun tick() {
        if (!talked && initialized && !finalized) {
            val step = secondsToTicks(180) - ticksLeft
            when (step) {
                1 -> { animate(this, 858); sendChat("Greetings ${player.username}!") }
                30 -> { animate(this, 863); sendChat("ehem... Hello ${player.username}!") }
                60 -> { animate(this, 857); sendChat("Hello, are you there ${player.username}!") }
                90 -> { animate(this, 859); sendChat("It's really rude to ignore someone, ${player.username}!") }
            }
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        talked = true
        pulseManager.clear()
        openDialogue(player, OldManGiftDialogue(), this.asNpc())
    }

    override fun onTimeUp() {
        if (talked) { terminate(); return }
        sendChat("No-one ignores me!")
        animate(this, 714)
        val dest = FAILURE_LOCATIONS.random()
        runTask(this, 2) {
            teleport(player, dest, TeleportManager.TeleportType.NORMAL)
            terminate()
        }
    }

    companion object {
        /** The usual random-event failure drops: Lumbridge's courtyard and the Varrock sewer entrance's cellar. */
        val FAILURE_LOCATIONS = listOf(Location.create(3197, 3223, 0), Location.create(3212, 9620, 0))
    }
}

class OldManGiftDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.HAPPY, "Ah, so you are there. I hoped you would talk to me, I get so lonely. Here, have a present! I must be going now though.").also { stage++ }
            1 -> {
                val p = player!!
                OsrsRewards.table(StrangeBox.LOOT)!!.roll(p).forEach { addItemOrDrop(p, it.id, it.amount) }
                npc?.let { animate(it, 863) }
                AntiMacro.terminateEventNpc(p)
                end()
            }
        }
    }
}
