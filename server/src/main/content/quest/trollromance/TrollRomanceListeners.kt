package content.quest.trollromance

import content.quest.trollromance.TrollRomance.Companion.BRING_FLOWER
import content.quest.trollromance.TrollRomance.Companion.GET_FLOWER
import content.quest.trollromance.TrollRomance.Companion.SLED
import content.quest.trollromance.TrollRomance.Companion.TROLLWEISS
import content.quest.trollromance.TrollRomance.Companion.WAX
import content.quest.trollromance.TrollRomance.Companion.WAXED_SLED
import content.quest.trollromance.TrollRomance.Companion.WAX_SLED
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.event.EventHook
import core.game.event.ResourceProducedEvent
import core.game.event.TeleportEvent
import core.game.global.action.EquipHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.Music
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * Troll Romance's people, items and the Trollweiss sled runs. Nothing else registers on these ids (checked against
 * the dump's listener tables).
 */
class TrollRomanceListeners : InteractionListener, LoginListener {

    companion object {
        /** Animations: the 2005 sled set (OSRS gameval TROLLROMANCE_TOBOGGAN_*), present in the 530 cache. */
        const val ANIM_READY = 1461
        const val ANIM_MOVING = 1462
        const val ANIM_FLYING = 1463
        const val ANIM_CRASHING = 1464
        const val ANIM_GETUP = 1465
        const val ANIM_WAXING = 1470
        const val SLIDE_XP = 25.0
        /** Client cycles per tile while sliding (30 cycles a second). */
        private const val CYCLES_PER_TILE = 6

        /** A run: tiles the sled passes, and whether it leaves the snow (a jump) on the way to each. */
        data class Leg(val to: Location, val anim: Int)

        /**
         * From the summit (slope at 2772-2773,3835) down the snow corridor to the rock under the ridge east of the
         * Trollweiss flowers. Ends where RuneLite's transport table (data/academy/transports.json) measured the slide in
         * game, 2790,3794; the waypoints between are walkable tiles on this world's clipping map.
         */
        val SUMMIT_RUN = listOf(
            Leg(Location.create(2772, 3833, 0), ANIM_MOVING),
            Leg(Location.create(2770, 3822, 0), ANIM_MOVING),
            Leg(Location.create(2772, 3812, 0), ANIM_MOVING),
            Leg(Location.create(2778, 3807, 0), ANIM_MOVING),
            Leg(Location.create(2786, 3801, 0), ANIM_MOVING),
            Leg(Location.create(2790, 3797, 0), ANIM_MOVING),
            Leg(Location.create(2790, 3794, 0), ANIM_CRASHING),
        )

        /** From the plateau (slope at 2785-2786,3771) over the jump to the Keldagrim tunnel; ends on the table's 2794,3719. */
        val PLATEAU_RUN = listOf(
            Leg(Location.create(2785, 3768, 0), ANIM_MOVING),
            Leg(Location.create(2786, 3757, 0), ANIM_MOVING),
            Leg(Location.create(2788, 3746, 0), ANIM_MOVING),
            Leg(Location.create(2788, 3742, 0), ANIM_MOVING),
            Leg(Location.create(2794, 3726, 0), ANIM_FLYING),
            Leg(Location.create(2794, 3719, 0), ANIM_MOVING),
        )

        fun wearingSled(player: Player) = inEquipment(player, WAXED_SLED)

        fun slide(player: Player, slope: Scenery) {
            val y = slope.location.y
            val run = when {
                y >= 3794 -> SUMMIT_RUN   // the summit slope and the ridge above the plateau
                else -> PLATEAU_RUN       // the plateau slope and the drop above the tunnel
            }
            if (slope.id == SceneryObj.SLOPE_5016 && player.location.y < y) {
                sendMessage(player, "It's too steep to climb up here.")
                return
            }
            // A waxed sled carried is put on first, so one click (the traveller's too) takes the slope.
            if (!wearingSled(player) && inInventory(player, WAXED_SLED)) {
                val slot = player.inventory.getSlot(Item(WAXED_SLED))
                if (slot >= 0) EquipHandler().handleEquip(player, player.inventory[slot])
            }
            if (!wearingSled(player)) {
                sendMessage(player, "It's too dangerous to go down here by foot...")
                if (inInventory(player, SLED)) sendMessage(player, "Your sled needs waxing before you can ride it.")
                return
            }
            if (!hasLevelDyn(player, Skills.AGILITY, 28)) {
                sendMessage(player, "You need an Agility level of 28 to sled down this slope.")
                return
            }
            // A run picked up part way (the ridge slopes) starts from the first tile below the player.
            val legs = run.filter { it.to.y < player.location.y }
            if (legs.isEmpty()) return
            val crash = legs.last().anim == ANIM_CRASHING
            player.musicPlayer.unlock(Music.HELLS_BELLS_4)
            lock(player, 100)
            player.walkingQueue.reset()
            animate(player, ANIM_READY)
            sendChat(player, "Here we go!")
            runLater(player, 2) { ride(player, legs, 0, crash) }
        }

        private fun ride(player: Player, legs: List<Leg>, index: Int, crash: Boolean) {
            if (index >= legs.size) {
                finish(player, crash)
                return
            }
            val leg = legs[index]
            if (crash && index == legs.size - 1) sendChat(player, "O-oh, this doesn't look good!")
            val from = player.location
            val tiles = maxOf(1, from.getDistance(leg.to).toInt())
            forceMove(player, from, leg.to, 0, tiles * CYCLES_PER_TILE, Direction.SOUTH, leg.anim) {
                ride(player, legs, index + 1, crash)
            }
        }

        private fun finish(player: Player, crash: Boolean) {
            rewardXP(player, Skills.AGILITY, SLIDE_XP)
            if (crash) {
                animate(player, ANIM_GETUP)
                runLater(player, 2) {
                    unlock(player)
                    openDialogue(player, SledCrashDialogue())
                }
            } else {
                sendChat(player, "That was quite a ride!")
                unlock(player)
            }
        }

        private fun runLater(player: Player, ticks: Int, task: () -> Unit) {
            runWorldTask(ticks) { task() }
        }
    }

    override fun login(player: Player) {
        player.hook(core.api.Event.ResourceProduced, FlowerHook)
        player.hook(core.api.Event.Teleported, SledTeleportHook)
    }

    override fun defineListeners() {
        on(NPCs.UG_1553, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, UgDialogue(), node as NPC); return@on true
        }
        on(NPCs.AGA_1554, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, AgaDialogue(), node as NPC); return@on true
        }
        on(NPCs.ARRG_1555, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ArrgDialogue(), node as NPC); return@on true
        }

        // "That's probably not a good idea..." (the transcript's message for trollweiss on Aga)
        onUseWith(IntType.NPC, TROLLWEISS, NPCs.AGA_1554) { player, _, _ ->
            sendMessage(player, "That's probably not a good idea...")
            return@onUseWith true
        }

        // Swamp tar on a bucket of wax, with a cake tin to hold it (in that order, as the quest guide says).
        onUseWith(IntType.ITEM, Items.SWAMP_TAR_1939, Items.BUCKET_OF_WAX_30) { player, _, _ ->
            if (!inInventory(player, Items.CAKE_TIN_1887)) {
                sendMessage(player, "You need something to keep the wax in.")
                return@onUseWith true
            }
            if (removeItemsIfPlayerHasEnough(player, Item(Items.SWAMP_TAR_1939), Item(Items.BUCKET_OF_WAX_30), Item(Items.CAKE_TIN_1887))) {
                addItemOrDrop(player, Items.BUCKET_1925)
                addItemOrDrop(player, WAX)
                sendMessage(player, "You make some sled wax.")
            }
            return@onUseWith true
        }

        onUseWith(IntType.ITEM, WAX, SLED) { player, _, _ ->
            if (!removeItemsIfPlayerHasEnough(player, Item(WAX), Item(SLED))) return@onUseWith true
            lock(player, 3)
            animate(player, ANIM_WAXING)
            addItemOrDrop(player, Items.CAKE_TIN_1887)
            addItemOrDrop(player, WAXED_SLED)
            sendMessage(player, "You wax the sled. You're now ready to go.")
            if (TrollRomance.stage(player) == WAX_SLED) TrollRomance.setStage(player, GET_FLOWER)
            return@onUseWith true
        }

        // The waxed sled's "Ride" is its wield option.
        on(WAXED_SLED, IntType.ITEM, "ride") { player, node ->
            EquipHandler().handleEquip(player, node)
            return@on true
        }

        on(intArrayOf(SceneryObj.SLOPE_5015, SceneryObj.SLOPE_5016), IntType.SCENERY, "slide") { player, node ->
            slide(player, node as Scenery)
            return@on true
        }
    }

    /** Picking a Trollweiss flower on the plateau while the quest wants one moves it on. */
    object FlowerHook : EventHook<ResourceProducedEvent> {
        override fun process(entity: Entity, event: ResourceProducedEvent) {
            val player = entity as? Player ?: return
            if (event.itemId == TROLLWEISS && TrollRomance.stage(player) == GET_FLOWER) TrollRomance.setStage(player, BRING_FLOWER)
        }
    }

    /** Teleporting while riding the sled: it comes off into the pack, and is lost if the pack is full. */
    object SledTeleportHook : EventHook<TeleportEvent> {
        override fun process(entity: Entity, event: TeleportEvent) {
            val player = entity as? Player ?: return
            if (!wearingSled(player)) return
            val slot = core.game.container.impl.EquipmentContainer.SLOT_WEAPON
            val sled = player.equipment[slot] ?: return
            if (sled.id != WAXED_SLED) return
            player.equipment.replace(null, slot)
            if (freeSlots(player) > 0) addItem(player, WAXED_SLED)
            else sendMessage(player, "Your sled was lost as you teleported away.")
        }
    }
}

/** "And I thought snow was soft..." after the summit run ends in the rock. */
class SledCrashDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> player(FacialExpression.SAD, "And I thought snow was soft...").also { stage++ }
            1 -> player(FacialExpression.HALF_GUILTY, "Although it was a little softer than the rock I hit.").also { stage = END_DIALOGUE }
        }
    }
}
