package core.game.node.entity.player.info.login

import core.ServerConstants
import core.api.*
import core.auth.AuthResponse
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.PlayerDetails
import core.game.system.SystemManager
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.GameWorld.loginListeners
import core.game.world.repository.Repository
import java.util.function.Consumer

/**
 * Parses the login of a player.
 */
class LoginParser(val details: PlayerDetails) {
    /**
     * Initializes the player.
     * @param player The player.
     * @param reconnect If the player data should be parsed.
     */
    fun initialize(player: Player, reconnect: Boolean) {
        if(!validateRequest()) return
        // academy: a logout's save may still be writing (DisconnectionQueue.pendingSaves); read the save once it has landed
        val waitUntil = System.currentTimeMillis() + 5000
        while (details.username in Repository.disconnectionQueue.pendingSaves && System.currentTimeMillis() < waitUntil) Thread.sleep(50)
        // academy: still writing after the wait, the login is refused: read now, the save is the one before (an autosave up to
        // 30 s old), and the session's state writes over the logout's when it lands (what was traded away comes back)
        if (details.username in Repository.disconnectionQueue.pendingSaves) {
            log(this::class.java, core.tools.Log.WARN, "Refused ${details.username}'s login: the last session is still saving")
            Repository.removePlayer(player)
            flag(AuthResponse.AlreadyOnline)
            return
        }
        val parser: PlayerSaveParser
        try {
            parser = PlayerParser.parse(player)
                ?: throw IllegalStateException("Failed parsing save for: " + player.username) //Parse core
        }
        catch (e: Exception) {
            e.printStackTrace()
            Repository.removePlayer(player)
            flag(AuthResponse.ErrorLoadingProfile)
            return
        }
        // academy: the tick takes a budget of logins and the rest wait their turn (platform.accounts.LoginBudget)
        val budget = platform.accounts.LoginBudget
        val agent = details.session is platform.agent.AgentSession
        budget.queued()
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!budget.take(agent)) return false // next tick
                val began = System.nanoTime()
                try {
                    if (!platform.relay.Crossing.takes(player.name)) { // academy: the world went to the next server as this login was read
                        flag(AuthResponse.Updating)
                        Repository.removePlayer(player)
                    } else if (details.session.isActive) {
                        player.properties.spawnLocation = getAttribute(player, "/save:spawnLocation", ServerConstants.HOME_LOCATION)
                        loginListeners.forEach(Consumer { listener: LoginListener -> listener.login(player) }) //Run our login hooks
                        parser.runContentHooks() //Run our saved-content-parsing hooks
                        player.details.session.setObject(player)
                        player.getDetails().accountInfo.lastUsedIp = player.getDetails().getIpAddress()
                        player.getDetails().accountInfo.lastLogin = platform.clock.GameClock.wallMillis() // academy: nothing wrote it (the staff's account list, Explorer Jack's pay)
                        if (reconnect) {
                            reconnect(player)
                        } else {
                            flag(AuthResponse.Success)
                            player.init()
                            reinitVarps(player)
                        }
                    } else {
                        Repository.removePlayer(player)
                    }
                } catch (t: Throwable) {
                    t.printStackTrace()
                    Repository.removePlayer(player)
                    flag(AuthResponse.ErrorLoadingProfile)
                } finally {
                    budget.done(System.nanoTime() - began)
                }
                return true
            }
        })
    }

    /**
     * Initializes a reconnecting player.
     * @param player The player.
     * @param type The login type.
     */
    private fun reconnect(player: Player) {
        Repository.disconnectionQueue.remove(details.username)
        player.initReconnect()
        player.isActive = true
        flag(AuthResponse.Success)
        player.updateSceneGraph(true)
        reinitVarps(player)
        LoginConfiguration.configureGameWorld(player)
    }

    /**
     * Checks if the login request is valid.
     * @return `True` if the request is valid.
     */
    private fun validateRequest(): Boolean {
        if (!details.session.isActive) {
            return false
        }
        if (SystemManager.isUpdating()) {
            return flag(AuthResponse.Updating)
        }
        return if (details.isBanned) {
            flag(AuthResponse.AccountDisabled)
        } else true
    }

    /**
     * Flags a response.
     * @param response the [Response].
     * @return `True` if successfully logged in.
     */
    fun flag(response: AuthResponse): Boolean {
        details.session.write(response, true)
        return response == AuthResponse.Success
    }
}
