package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.rs09.consts.NPCs

/** Technically its EvilBobNpc, but there's already another random with him. */
class PrisonPeteNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.EVIL_BOB_2478) {

    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Do you wanna meet my pet? His name's Pete. Or has this amulet of humanspeak broken again?", "Yes, that seems like a good idea.", "No, leave the cat alone.", OptionalEvents.MEOWS, title = "Follow the scary cat?", later = "Meeeeowby laaaater...")

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("meow")
        kidnapPlayer(this, player, Location(2083, 4461, 0), "No... what? Nooooooooooooo!") { player, _ ->
            PrisonPeteListeners.clear(player)
            PrisonPeteListeners.sentence(player)
            sendMessage(player, "") // There is an empty blank line.
            sendMessage(player, "Welcome to RuneScape.")
            openDialogue(super.player,  PrisonPeteIntroDialogueFile(), NPC(NPCs.PRISON_PETE_3118))
        }
    }

    override fun talkTo(npc: NPC) {
        // The cat doesn't talk.
    }
}