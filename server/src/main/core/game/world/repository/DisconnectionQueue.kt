package core.game.world.repository

import core.api.log
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerParser
import core.game.system.task.TaskExecutor
import core.game.world.GameWorld
import core.tools.Log
import core.tools.secondsToTicks

/**
 * Handles disconnecting players queuing.
 * @author Emperor
 */
class DisconnectionQueue {
    /**A
     * The pending disconnections queue.
     */
    // academy: network threads add here while the game thread copies and removes: a plain HashMap's size went negative when
    // 1,250 players dropped at once (a load test: NegativeArraySizeException every update, the tick stalled, the
    // watchdog took the world down)
    private val queue = java.util.concurrent.ConcurrentHashMap<String, DisconnectionEntry>()
    private val queueTimers = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** academy: accounts whose owner is logging back in: their queued session is saved and dropped on the next update. */
    private val hurried: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** academy: the owner of [name] is logging in again while its old session waits here; drop it now instead of in up to 5 minutes. */
    fun hurry(name: String): Boolean = queue.containsKey(name).also { if (it) hurried.add(name) }

    /** academy: accounts whose logout save is still being written (see finish). */
    val pendingSaves: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * Updates all entries.
     */
    fun update() {
        if (queue.isEmpty() || GameWorld.ticks % 3 != 0) {
            return
        }
        //make a copy of current entries as to avoid concurrency exceptions
        val entries = queue.entries.map { java.util.AbstractMap.SimpleEntry<String, DisconnectionEntry?>(it.key, it.value) }

        //loop through entries and disconnect each
        entries.forEach {
            // academy: its owner is logging back in: dropped now, but a death under way finishes first (dropped mid-death it saved
            // at 0 hitpoints with everything kept, never dropped nor respawned), and so does a fight with another player
            if (it.key in hurried && !core.game.node.entity.combat.DeathTask.isDead(it.value!!.player) && !foughtByPlayer(it.value!!.player)) { hurried.remove(it.key); finish(it.value, true); remove(it.key); return@forEach }
            if(finish(it.value,false)) queue.remove(it.key)
            else {
                //Make sure there's no room for the disconnection queue to stroke out and leave someone logged in for 10 years.
                queueTimers[it.key] = (queueTimers[it.key] ?: 0) + 3
                val isValidAFKLogout = it.value?.player?.isAfkLogout == true
                val seconds = if (isValidAFKLogout) 30 else 5 * 60 //30 seconds for AFK logout, 5 minutes for normal logout
                val ticksNeeded = secondsToTicks(seconds)
                if ((queueTimers[it.key] ?: Int.MAX_VALUE) >= ticksNeeded) {
                    it.value?.player?.let { player ->
                        try { player.finishClear() } finally {
                            Repository.removePlayer(player)
                            remove(it.key)
                            // academy: saved as it goes, as every logout is: unsaved, what changed since its last autosave was lost
                            if (!player.isArtificial) save(player, false)
                            platform.accounts.LoginLock.releaseAfterSave(player.details.username) // academy: the login lock goes with the player
                        }
                        log(this::class.java, Log.WARN, "Force-clearing ${it.key} after 15 minutes of being in the disconnection queue!")
                    }
                }
            }
        }
    }


    /** academy: whether another player's last hit on [player] is under ten seconds old. */
    private fun foughtByPlayer(player: Player) = player.inCombat() && player.getAttribute<Any?>("combat-attacker", null) is Player

    /** academy: [player] logs out at once, saved as this returns, whatever they are in (platform.relay.Crossing). */
    fun now(player: Player) {
        player.clear()
        try { finish(queue[player.name], true) } finally { remove(player.name) }
    }

    fun isEmpty(): Boolean{
        return queue.isEmpty()
    }

    /**
     * Finishes a disconnection.
     * @param entry The entry.
     * @param force If finalization should be forced.
     */
    private fun finish(entry: DisconnectionEntry?, force: Boolean): Boolean {
        val player = entry!!.player
        if (!force && !player.allowRemoval()) {
            return false
        }
        player.packetDispatch.sendLogout()
        try { player.finishClear() } catch (t: Throwable) { t.printStackTrace() }
        Repository.removePlayer(player)
        try {
            if(player.communication.clan != null)
                player.communication.clan.leave(player, false)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (player.isArtificial) {
            return true
        }
        // academy: a lockstep world saves here, on the game thread, within the tick the player leaves: off it the save landed
        // after as many ticks as its wall time took, so under a busy host a login 200 ticks on was refused as still
        // logging out, and the player the saving thread held kept its last caves from being collected
        if (!force && !platform.rl.Lockstep.on) {
            // academy: the name stays in pendingSaves until the save has landed, so a login straight after a logout waits for
            // it instead of reading the file the save is about to replace (it read the old stage)
            val name = player.details.username
            pendingSaves.add(name)
            TaskExecutor.executeSQL {
                Thread.currentThread().name = "PlayerSave SQL"
                // academy: the login lock (platform.accounts.LoginLock) is given back once the save has landed, so another world of
                // the account group reads this save
                try { save(player, true) } finally { pendingSaves.remove(name); platform.accounts.LoginLock.releaseAfterSave(name) }
            }
            log(this::class.java, Log.INFO, "Player cleared. Removed ${player.details.username}.")
            return true
        }
        save(player, false)
        platform.accounts.LoginLock.releaseAfterSave(player.details.username) // academy: as above
        log(this::class.java, Log.INFO, "Player cleared. Removed ${player.details.username}.")
        return true
    }

    /**
     * Gets a queued player.
     * @param name The player name.
     * @return The player instance.
     */
    operator fun get(name: String?): Player? {
        val entry = name?.let { queue[it] }   // a concurrent map takes no null key
        return entry?.player
    }

    /**
     * Clears the queue.
     */
    fun clear() {
        for (entry in queue.values.toTypedArray()) {
            finish(entry, true)
        }
        queue.clear()
    }

    @JvmOverloads
    fun add(player: Player, clear: Boolean = false) {
        if(queue[player.name] != null) return
        queue[player.name] = DisconnectionEntry(player, clear)
        log(this::class.java, Log.INFO, "Queueing ${player.name} for disconnection.")
    }

    operator fun contains(name: String?): Boolean {
        return name != null && queue.containsKey(name)
    }

    fun remove(name: String?) {
        if (name == null) return
        queue.remove(name)
        queueTimers.remove(name)
    }

    internal data class DisconnectionEntry(val player: Player, var isClear: Boolean) {}

    /**
     * Saves the player.
     * @param player The player to be saved.
     * @param sql If the sql database should be updated.
     */
    fun save(player: Player, sql: Boolean): Boolean {
        try {
            PlayerParser.saveImmediately(player)
        } catch (t: Throwable) {
            t.printStackTrace()
        }
        return false
    }
}
