package content.activity.penguinhns

import core.api.TickListener
import core.game.world.GameWorld
import java.time.LocalDate

/**
 * The penguins move every week, as they did, without waiting for a restart: the week is game time (platform.scaling.TimeGates,
 * so a fast preset's week passes as fast as its other weekly limits). Every minute or so this checks the week stored in
 * the weekly archive; on a new week (or the archive cleared by the weekly reset) the old penguins go, the tags are
 * forgotten and the week's ten are spawned.
 */
object PenguinWeek {
    /** Weeks of game time since the cycle's first Tuesday (2 September 2008), the base the rotation counts from. */
    @JvmStatic
    fun week(): Long = (platform.scaling.TimeGates.day() - LocalDate.of(2008, 9, 2).toEpochDay()) / 7

    fun check() {
        val store = PenguinHNSEvent.getStoreFile()
        val stored = (store["week"] as? Number)?.toLong()
        val now = week()
        if (stored == now && store.containsKey("spawned-penguins")) return
        if (stored == null && store.containsKey("spawned-penguins")) { store["week"] = now; return } // the first run on a live world keeps its penguins
        for (npc in PenguinManager.npcs) npc.clear()
        PenguinManager.npcs.clear()
        store.remove("spawned-penguins")
        store.remove("tag-mapping")
        store["week"] = now
        PenguinManager().rebuildVars()
    }
}

class PenguinWeekTicker : TickListener {
    override fun tick() {
        if (GameWorld.ticks % 100 != 0) return
        try { PenguinWeek.check() } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.ERR, "penguin week: $e") }
    }
}
