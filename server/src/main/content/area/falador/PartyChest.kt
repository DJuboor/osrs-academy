package content.area.falador

import core.ServerStore
import core.api.PersistWorld
import core.game.container.Container
import core.game.node.item.Item
import org.json.simple.JSONObject

/**
 * What people gave to the party chest, kept over a restart and handed to the next server ([platform.relay.Common]): what
 * waits for a drop, what hangs in the balloons, and the tick they fall at. It leaves the store once it is in the world
 * again, as a grave does, so a crash can't bring it back a second time.
 */
class PartyChest : PersistWorld {
    override fun save() { ServerStore.getArchive(ARCHIVE).putAll(pack()) }

    override fun parse() {
        unpack(ServerStore.getArchive(ARCHIVE).also { it.remove(FALL) }) // a restart counts its ticks from nothing: the lever is pulled again
        ServerStore.forget(ARCHIVE)
    }

    companion object {
        private const val ARCHIVE = "party-chest"
        private const val WAITING = "waiting"
        private const val HANGING = "hanging"
        private const val FALL = "fall"

        /** All of it, no more here. */
        fun pack(): JSONObject = JSONObject(mapOf(WAITING to take(PartyRoomPlugin.getChestQueue()), HANGING to take(PartyRoomPlugin.getPartyChest()),
            FALL to PartyRoomPlugin.getBalloonManager().stop()))

        fun unpack(o: JSONObject) {
            put(o[WAITING], PartyRoomPlugin.getChestQueue()); put(o[HANGING], PartyRoomPlugin.getPartyChest())
            (o[FALL] as? Number)?.toInt()?.takeIf { it > 0 }?.let { PartyRoomPlugin.getBalloonManager().start(it) }
        }

        private fun take(from: Container) = from.toArray().filterNotNull().map { listOf(it.id, it.amount, it.charge) }.also { from.clear() }
        private fun put(items: Any?, to: Container) = (items as? List<*>)?.forEach { i ->
            val (id, amount, charge) = (i as List<*>).map { (it as Number).toInt() }
            to.add(Item(id, amount, charge))
        }
    }
}
