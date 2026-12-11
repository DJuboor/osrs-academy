package content.minigame.fistofguthix

import content.minigame.fistofguthix.FistOfGuthix as Fog
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location

/** The arena's things: the stone dispensers and the stone, bandages, the tele-orb, the houses and the forfeit tunnels. */
class FogListeners : InteractionListener {
    override fun defineListeners() {

        on(Fog.STONE_DISPENSER, IntType.SCENERY, "take-stone") { player, _ -> takeStone(player); true }
        onEquip(Fog.STONES) { player, _ ->
            val m = FogMatch.of(player)
            if (m == null || m.phase != FogMatch.Phase.PLAYING || player !== m.hunted) {
                sendMessage(player, "Only the hunted can wield a stone of power.")
                return@onEquip false
            }
            runTask(player, 0) { m.refresh() }
            true
        }

        on(Fog.BANDAGES, IntType.ITEM, "heal") { player, item -> bandage(player, item.asItem()); true }
        on(Fog.TELE_ORB, IntType.ITEM, "teleport") { player, item -> orb(player, item.asItem()); true }
        on(Fog.ENERGY_BARRIER, IntType.SCENERY, "pass") { player, node -> pass(player, node as Scenery); true }
        on(Fog.HOUSE_PORTAL, IntType.SCENERY, "use") { player, _ -> portal(player); true }
        on(Fog.FORFEIT_TUNNELS, IntType.SCENERY, "exit-through") { player, _ ->
            val m = FogMatch.of(player)
            if (m == null) { teleport(player, Fog.LOBBY_EXIT); return@on true }
            sendMessage(player, "You crawl out through the tunnel and forfeit the game.")
            m.forfeit(player)
            true
        }
    }

    /** Takes a stone from a dispenser: the hunted only, one at a time. */
    fun takeStone(player: Player): Boolean {
        val m = FogMatch.of(player)
        if (m == null || player !== m.hunted || m.phase != FogMatch.Phase.PLAYING) { sendMessage(player, "Only the hunted may take a stone, once the round has begun."); return false }
        if (Fog.STONES.any { inInventory(player, it) || inEquipment(player, it) }) { sendMessage(player, "You already have a stone."); return false }
        if (freeSlots(player) == 0) { sendMessage(player, "You need a free inventory space for the stone."); return false }
        addItem(player, Fog.STONE)
        sendMessage(player, "You take a stone of power. Wield it to gather charges.")
        m.refresh()
        return true
    }

    /**
     * A house's barrier: from outside, the hunted (with charges enough, and not too soon after leaving one) steps onto
     * the house's floor; from inside, anyone steps back out.
     */
    fun pass(player: Player, barrier: Scenery): Boolean {
        val house = Fog.HOUSES.minByOrNull { it.getDistance(barrier.location) }!!
        val dx = Integer.signum(barrier.location.x - house.x); val dy = Integer.signum(barrier.location.y - house.y)
        val inside = house.transform(dx, dy, 0)
        val outside = house.transform(dx * 3, dy * 3, 0)
        val m = FogMatch.of(player) ?: return false
        if (Fog.houseAt(player.location) != null) {
            teleport(player, outside)
            m.leftHouse(player)
            return true
        }
        val refusal = m.canEnterHouse(player)
        if (refusal != null) { sendMessage(player, refusal); return false }
        teleport(player, inside)
        m.enteredHouse(player)
        sendMessage(player, "You pass through the barrier. The hunter can't see you in here, but the house saps your strength.")
        return true
    }

    companion object {
        /** A bandage: 15 hitpoints back, for one who needs them. */
        fun bandage(player: Player, item: core.game.node.item.Item): Boolean {
            if (player.skills.lifepoints >= player.skills.maximumLifepoints) { sendMessage(player, "You don't need healing."); return false }
            if (!removeItem(player, item)) return false
            heal(player, FogRules.BANDAGE_HEAL)
            animate(player, 829)
            sendMessage(player, "You use the bandages to heal yourself.")
            return true
        }

        /** The tele-orb: out of a house if in one, and to a free tile by the Fist. */
        fun orb(player: Player, item: core.game.node.item.Item): Boolean {
            val m = FogMatch.of(player)
            if (m == null) { sendMessage(player, "You should save it for when you really need it."); return false }
            if (m.phase != FogMatch.Phase.PLAYING) { sendMessage(player, "Wait for the round to begin."); return false }
            if (m.inHouse(player)) m.leftHouse(player)
            if (!removeItem(player, item)) return false
            sendGraphics(110, player.location)
            teleport(player, Fog.freeNear(Fog.FIST.transform(core.tools.RandomFunction.random(-2, 3), core.tools.RandomFunction.random(-2, 3), 0), 3))
            sendMessage(player, "The orb shatters and takes you to the centre of the arena.")
            return true
        }

        /** A house's portal: a warp to another house (now and then a misfire to the Fist). */
        fun portal(player: Player): Boolean {
            val m = FogMatch.of(player) ?: return false
            if (!m.inHouse(player)) return false
            val to = m.warp(player)
            sendGraphics(342, player.location)
            teleport(player, to)
            return true
        }

        /** For the bots and tests: the barrier of [house] on the side nearest [from]. */
        fun barrierNear(house: Location, from: Location): Location {
            val sides = listOf(house.transform(2, 0, 0), house.transform(-2, 0, 0), house.transform(0, 2, 0), house.transform(0, -2, 0))
            return sides.minByOrNull { it.getDistance(from) }!!
        }
    }
}
