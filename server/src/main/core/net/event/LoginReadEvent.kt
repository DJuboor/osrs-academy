package core.net.event

import core.game.node.entity.player.info.ClientInfo
import core.game.node.entity.player.info.PlayerDetails
import core.net.IoReadEvent
import core.net.IoSession
import core.auth.AuthResponse
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.net.packet.`in`.Login
import core.net.packet.`in`.LoginInfo
import platform.accounts.LoginGuard
import platform.accounts.TwoFactor
import core.api.log
import core.tools.Log
import java.nio.ByteBuffer

/**
 * Handles login reading events.
 * @author Ceikry
 */
class LoginReadEvent(session: IoSession?, buffer: ByteBuffer?) : IoReadEvent(session, buffer) {
    override fun read(session: IoSession, buffer: ByteBuffer) {
        // academy: the RSA block is opened off this thread, which reads every connection (a 1024-bit modPow, two for a block
        // the world's key does not open), on the login pool with its limit a connection and an address (LoginGuard)
        if (!LoginGuard.submitAt(session to OPEN, session.address, token = true) { open(session, buffer) }) session.write(AuthResponse.LoginServerOffline)
    }

    private fun open(session: IoSession, buffer: ByteBuffer) {
        try {
            val (response, info) = Login.decodeFromBuffer(buffer, session.serverKey)
            if (response != AuthResponse.Success || info == null) {
                session.write(response)
                return
            }
            // academy: the RL environment's characters (rl_) are reached only through it, never from a game client, whatever
            // the password: one not used since its password moved still had the old, public one (platform.rl.Env)
            if (core.net.registry.AccountRegister.reserved(info.username)) {
                session.write(AuthResponse.InvalidCredentials)
                return
            }
            // academy: with more logins waiting for their tick step than the world takes in 20 s, the next is turned away
            // before anything is checked or counted (platform.accounts.LoginBudget)
            if (platform.accounts.LoginBudget.full()) {
                session.write(AuthResponse.LoginServerOffline)
                return
            }
            // academy: the account check is made off this thread, which reads every connection, and wrong passwords are
            // counted by address (platform.accounts.LoginGuard)
            if (LoginGuard.wrong.blocked(LoginGuard.net(session.address)) || !LoginGuard.mayTry(info.username, session.address)) {
                session.write(AuthResponse.TooManyIncorrectLogins)
                return
            }
            // academy: a two-factor code comes after the password (platform.accounts.TwoFactor.game)
            val code = info.password.substringAfter(TwoFactor.SEPARATOR, "").takeIf { TwoFactor.SEPARATOR in info.password }
            info.password = info.password.substringBefore(TwoFactor.SEPARATOR)
            if (!LoginGuard.submit(session, platform.accounts.LoginTokens.looksLike(info.password)) { check(session, info, code) }) session.write(AuthResponse.LoginServerOffline)
        } catch (e: Exception) {
            e.printStackTrace()
            session.write(AuthResponse.UnexpectedError)
        }
    }

    private companion object { const val OPEN = "open" }

    private fun check(session: IoSession, info: LoginInfo, code: String?) {
        try {
            // academy: a character handed from one client to the next, by the one-time ticket the first asked for (platform.live.Handover)
            if (info.opcode == platform.live.Handover.LOGIN) { platform.live.Handover.login(session, info); return }
            // academy: a camera's token (platform.accounts.WatchTokens) watches its one character: it is no password, so
            // a login or a reconnect with it is refused here, whatever the authenticator would say
            if (platform.accounts.WatchTokens.known(info.password)) {
                val until = platform.accounts.WatchTokens.until(info.username, info.password).takeIf { info.opcode == platform.live.Watch.LOGIN }
                if (until == null) session.write(AuthResponse.InvalidCredentials)
                else {
                    LoginGuard.tokenHeld(info.username, session.address)
                    platform.live.Watch.login(session, info, 0, until)
                }
                return
            }
            val (authResponse, accountInfo) = GameWorld.authenticator.checkLogin(info.username, info.password)
            if (authResponse == AuthResponse.InvalidCredentials) LoginGuard.wrong.wrong(LoginGuard.net(session.address))
            if (accountInfo != null) { // the password was right
                if (platform.accounts.LoginTokens.looksLike(info.password)) LoginGuard.tokenHeld(info.username, session.address)
                LoginGuard.succeeded(info.username, session.address)
            }
            if (authResponse != AuthResponse.Success || accountInfo == null) {
                session.write(authResponse)
                return
            }
            // academy: an account with two-factor on gives its code, or a remembered computer's token, before anything else
            TwoFactor.game(info.username, info.password, code, 'C' in info.capabilities, session.address)?.let { session.write(it); return }
            // academy: a watch leaves the character to whoever plays it: its connection only watches (platform.live.Watch)
            if (info.opcode == platform.live.Watch.LOGIN) {
                platform.live.Watch.login(session, info, accountInfo.rights)
                return
            }
            // academy: asked only of a login that knew the password: before it, anyone could learn who is online, and end a
            // session that was waiting out its fight to disconnect. The player's own AI playing the character without a
            // client logs out (PlayerMcp) and this login waits for its save, so the person gets in at the first try; a
            // session left waiting goes now and the next attempt gets in
            val yielded = platform.agent.PlayerMcp.yieldTo(info.username)
            val gone = yielded && platform.agent.PlayerMcp.awaitGone(info.username)
            Repository.getPlayerByName(info.username)?.let { held ->
                if (platform.live.Handover.resume(session, info, held, accountInfo.rights)) return // back after a lost connection
                // academy: why "already logged in": the next report says where a hand-over failed
                log(this::class.java, Log.INFO, "login refused for ${info.username}: already in the world (${held.session?.javaClass?.simpleName}, " +
                    "AI yielded: $yielded, gone in time: $gone, logging out: ${info.username in Repository.disconnectionQueue})")
                Repository.disconnectionQueue.hurry(info.username)
                session.write(AuthResponse.AlreadyOnline)
                return
            }
            val details = PlayerDetails(info.username)
            details.accountInfo = accountInfo
            details.communication.parse(accountInfo)
            session.clientInfo = ClientInfo(info.displayMode, info.windowMode, info.screenWidth, info.screenHeight).also { it.isMobile = info.mobile; it.capabilities = info.capabilities } // academy: mobile
            session.isaacPair = info.isaacPair
            session.loginSecret = info.loginSecret
            session.associatedUsername = info.username
            synchronized(LoginGuard) { Login.proceedWith(session, details, info.opcode) } // one at a time, as on the connection thread before
        } catch (e: Exception) {
            e.printStackTrace()
            session.write(AuthResponse.UnexpectedError)
        }
    }
}
