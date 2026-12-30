package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.rs09.consts.NPCs

class EvilBobNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.EVIL_BOB_2478) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Hey, @name, come with me if you like fishing! Or has this amulet of humanspeak broken again?", "Yes, that seems like a good idea.", "No, leave the cat alone.", OptionalEvents.MEOWS, title = "Follow the scary cat?", later = "Meeeeowby laaaater...")

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("meow")
        face(player)
        kidnapPlayer(this, player, Location(3419, 4776, 0), "No... what? Nooooooooooooo!") { player, _ ->
            EvilBobUtils.giveEventFishingSpot(player)
            sendMessage(player, "Welcome to Scape2009.")
            openDialogue(player, EvilBobDialogue(), NPCs.EVIL_BOB_2479)
        }
    }

    override fun talkTo(npc: NPC) {
        openDialogue(player, EvilBobDialogue(), this.asNpc())
    }
}