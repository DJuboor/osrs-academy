package platform.accounts

import core.api.StartupListener
import core.api.log
import core.auth.Auth
import core.game.world.GameWorld
import core.storage.SQLStorageProvider
import core.tools.Log
import core.worker.ManagementEvents

/**
 * At world start, with the SQL account store: give back the login locks this world held (it has no one in it yet), and
 * when another world shares its account group, carry ManagementEvents between them (GroupEvents); record this world's
 * saves as its characters (Characters.backfill).
 */
@core.api.LiveStartup // academy: the database's login lock
class AccountGroupStartup : StartupListener {
    override fun startup() {
        share()
        platform.live.GlobalChannel.start() // once the group's events flow: the other worlds answer with who is in it
    }

    private fun share() {
        val sql = Auth.storageProvider as? SQLStorageProvider ?: return
        val me = GameWorld.settings!!.worldId
        val lock = LoginLock(me, sql::getConnection)
        LoginLock.instance = lock
        try {
            val freed = if (platform.relay.Crossing.coming) 0 else lock.releaseWorld() // else its players are in the world, on the server before this one
            if (freed > 0) log(AccountGroupStartup::class.java, Log.INFO, "login lock: $freed accounts left online in world $me are free")
        } catch (e: Exception) {
            log(AccountGroupStartup::class.java, Log.ERR, "login lock: ${e.message}")
        }
        // the characters from before accounts: every save here is one of this world's (Characters), off the start's thread
        Thread({ try { val n = Characters.backfill(); if (n > 0) log(AccountGroupStartup::class.java, Log.INFO, "characters: $n saves recorded") }
                 catch (e: Exception) { log(AccountGroupStartup::class.java, Log.ERR, "characters: ${e.message}") } }, "characters-backfill").apply { isDaemon = true }.start()
        val peers = WorldGroups.peers(WorldGroups.rows(), me)
        if (peers.isNotEmpty()) {
            GroupEvents.instance = GroupEvents(me, sql::getConnection) { ManagementEvents.receive(it) }.also { it.start() }
            log(AccountGroupStartup::class.java, Log.INFO, "account group: sharing accounts and events with worlds $peers")
        }
    }
}
