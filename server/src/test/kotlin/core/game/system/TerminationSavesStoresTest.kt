package core.game.system

import TestUtils
import core.Server
import core.api.PersistWorld
import core.game.node.entity.player.info.LogType
import core.game.node.entity.player.info.PlayerMonitor
import core.game.world.GameWorld
import core.net.NioReactor
import core.worker.MajorUpdateWorker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * The world's stores (the server store's daily limits, graves, NPC stocks) are saved at every stop. A ship's warned
 * restart ends its countdown (SystemUpdate, a pulse) in SystemTermination.terminate on the tick thread, and terminate
 * stops the tick worker by interrupting that same thread: an interrupted thread fails the player log's flush (a queue's
 * take), and the stores after it must still save.
 */
class TerminationSavesStoresTest {
    companion object { init { TestUtils.preTestSetup() } }

    private class Store(val fail: Boolean = false) : PersistWorld {
        var saves = 0
        var interruptedWhenSaved = false
        override fun save() {
            interruptedWhenSaved = Thread.currentThread().isInterrupted
            saves++
            if (fail) throw IllegalStateException("a broken store")
        }
        override fun parse() {}
    }

    /** Stops the world as a warned restart does: terminate on the tick worker's own thread, a player log queued. */
    private fun warnedStop(vararg stores: Store) {
        stores.forEach { GameWorld.worldPersists.add(it) }
        Server.reactor = NioReactor.configure(0)
        TestUtils.getMockPlayer("storesaver").use { PlayerMonitor.log(it, LogType.PK, "queued at the stop") }
        val tick = Thread { SystemManager.getTerminator().terminate() }
        MajorUpdateWorker::class.java.getDeclaredField("worker").apply { isAccessible = true }.set(GameWorld.majorUpdateWorker, tick)
        try {
            tick.start()
            tick.join(60_000)
            assertFalse(tick.isAlive, "terminate ends")
        } finally {
            stores.forEach { GameWorld.worldPersists.remove(it) }
        }
    }

    @Test fun aWarnedRestartOnTheTickThreadSavesTheStores() {
        val store = Store()
        warnedStop(store)
        assertEquals(1, store.saves, "the store is saved past the stop's own interrupt, once")
        assertFalse(store.interruptedWhenSaved, "on a thread whose interrupt is cleared")
    }

    @Test fun aStoreThatFailsStopsNoneAfterIt() {
        val broken = Store(fail = true)
        val store = Store()
        warnedStop(broken, store)
        assertEquals(listOf(1, 1), listOf(broken.saves, store.saves))
    }
}
