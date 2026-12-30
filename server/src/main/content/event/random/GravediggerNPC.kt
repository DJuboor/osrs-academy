package content.event.random


import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.player.link.emote.Emotes
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Leo the Gravedigger (2009): taken from burying bones to a private graveyard; put five coffins into the right graves.
 * Reward: one zombie outfit piece or one of the two zombie emotes the player lacks, in any order; 500 coins once all
 * seven are had. Mandatory: logging out puts the player back where they were and logging in brings them back.
 */
class GravediggerNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.LEO_3508) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Can you come and help me, @name? I've got a problem with some graves.", "Okay, I'll help with your graves.", "Sorry, I'm busy.", OptionalEvents.PLEAS)

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("Hey, ${player.username}, come with me, I need a hand!") // https://www.youtube.com/watch?v=qkS-DqfrCDA
        RandomEventInstance.makeMandatory(player, RandomEvents.GRAVEDIGGER)
        val dest = enter(player)
        kidnapPlayer(this, player, dest) { _, _ -> }
    }

    override fun mandatoryInstanceRecapture(player: Player) {
        sendMessage(player, "You still have to help Leo dig graves and place")
        sendMessage(player, "the correct coffin in the correct grave.")
        sendMessage(player, "Talk to Leo if you need reminding of what to do.")
        teleport(player, enter(player), TeleportManager.TeleportType.INSTANT)
    }

    override fun talkTo(npc: NPC) {
        openDialogue(player, GravediggerDialogueFile(), npc)
    }

    companion object {
        val COFFINS = intArrayOf(Items.COFFIN_7587, Items.COFFIN_7588, Items.COFFIN_7589, Items.COFFIN_7590, Items.COFFIN_7591)

        /** A fresh graveyard with fresh coffins; returns where the player stands in it. */
        fun enter(player: Player): Location {
            val solution = COFFINS.copyOf().also { it.shuffle() }
            setAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_SOLUTION, solution)
            setAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_CURRENT, COFFINS.copyOf().also { it.shuffle() })
            removeAttribute(player, GravediggerDialogueFile.PEERED)
            for (id in COFFINS) player.inventory.remove(Item(id, amountInInventory(player, id)))
            val region = RandomEventInstance.create(player, RandomEventInstance.REGION_GRAVEDIGGER_PINBALL_BEES)
            val base = region.baseLocation
            RandomEventInstance.spawn(region, NPC(NPCs.LEO_3508), base.transform(8, 11, 0), Direction.SOUTH)
            return base.transform(8, 10, 0)
        }

        private val OUTFIT = intArrayOf(Items.ZOMBIE_MASK_7594, Items.ZOMBIE_SHIRT_7592, Items.ZOMBIE_TROUSERS_7593, Items.ZOMBIE_GLOVES_7595, Items.ZOMBIE_BOOTS_7596)

        /** Called after the player is back where Leo found them. */
        fun reward(player: Player) {
            for (id in COFFINS) player.inventory.remove(Item(id, amountInInventory(player, id)))
            val pieces = OUTFIT.filter { !hasAnItem(player, it).exists() }.shuffled()
            val emotes = arrayOf(Emotes.ZOMBIE_WALK, Emotes.ZOMBIE_DANCE).filter { !player.emoteManager.isUnlocked(it) }
            val pick = if (pieces.isEmpty() && emotes.isEmpty()) -1 else (0 until pieces.size + emotes.size).random()
            if (pick < 0) {
                val given = OsrsRewards.outfitComplete(player)
                sendMessage(player, "Leo has given you $given.")
            } else if (pick < pieces.size) {
                for (piece in pieces.take(if (OsrsRewards.on) 2 else 1)) { // OSRS: two parts of the outfit
                    addItemOrDrop(player, piece)
                    sendMessage(player, "Leo has given you a ${getItemName(piece).lowercase()}.")
                }
            } else {
                val emote = emotes[pick - pieces.size]
                player.emoteManager.unlock(emote)
                sendMessage(player, "You have unlocked the ${if (emote == Emotes.ZOMBIE_WALK) "Zombie Walk" else "Zombie Dance"} emote!")
            }
            cleanup(player)
        }

        fun cleanup(player: Player) {
            removeAttributes(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_SOLUTION, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_CURRENT,
                GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_NOT_FIRST_CHAT, GravediggerDialogueFile.PEERED)
            RandomEventInstance.finish(player)
        }
    }
}
