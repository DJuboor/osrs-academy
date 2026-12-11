package core.auth

import core.game.node.entity.player.Player
import core.game.system.SystemManager
import core.ServerConstants
import core.game.world.repository.Repository
import core.storage.AccountStorageProvider
import core.storage.SQLStorageProvider
import java.sql.SQLDataException
import java.sql.Timestamp

class ProductionAuthenticator : AuthProvider<AccountStorageProvider>() {
    override fun configureFor(provider: AccountStorageProvider) {
        storageProvider = provider
        if (provider is SQLStorageProvider) {
            provider.configure(ServerConstants.DATABASE_ADDRESS!!, ServerConstants.DATABASE_NAME!!, ServerConstants.DATABASE_USER!!, ServerConstants.DATABASE_PASS!!)
        }
    }

    override fun createAccountWith(info: UserAccountInfo): Boolean {
        try {
            info.password = SystemManager.getEncryption().hashPassword(info.password)
            info.joinDate = Timestamp(platform.clock.GameClock.wallMillis()) // academy: game clock
            storageProvider.store(info)
        } catch (e: SQLDataException) {
            return false
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
        return true
    }

    override fun checkLogin(username: String, password: String): Pair<AuthResponse, UserAccountInfo?> {
        val info: UserAccountInfo
        try {
            // academy: a player makes an account only through the client's create window (core.net.registry.AccountRegister);
            // the agent layer makes one on a name's first use (platform.agent.Agents.credentials, world.auto_register)
            if (!storageProvider.checkUsernameTaken(username.toLowerCase())) {
                return Pair(AuthResponse.InvalidCredentials, null)
            }
            info = storageProvider.getAccountInfo(username.toLowerCase())
            // academy: a remembered device's login token stands in for the password (platform.accounts.LoginTokens)
            // a character joined to an account opens only with the account's login, never a password of its own:
            // log in as the account, then pick the character
            val joined = platform.accounts.Characters.owner(username) != username.lowercase().replace(' ', '_')
            val passCorrect = if (joined) ownerLets(username, password)
                else info.password.isNotEmpty() && ((platform.accounts.LoginTokens.looksLike(password) && platform.accounts.LoginTokens.check(username, password))
                    || SystemManager.getEncryption().checkPassword(password, info.password))
            if(!passCorrect)
                return Pair(AuthResponse.InvalidCredentials, null)
            if(info.banEndTime > platform.clock.GameClock.wallMillis()) // academy: game clock
                return Pair(AuthResponse.AccountDisabled, null)
            // academy: members.online is the login lock's (platform.accounts.LoginLock): a world may retake its own lock, so one it
            // failed to give back can't keep the account out of it
            if(info.online && !platform.accounts.LoginLock.heldHere(username))
                return Pair(AuthResponse.AlreadyOnline, null)
        } catch (e: Exception) {
            e.printStackTrace()
            return Pair(AuthResponse.CouldNotLogin, null)
        }
        return Pair(AuthResponse.Success, info)
    }

    /** academy: a character of an account (platform.accounts.Characters) also opens with its account's login: the account's
     *  remembered device token or its password, so one login plays every character it owns. */
    private fun ownerLets(username: String, password: String): Boolean {
        val owner = platform.accounts.Characters.owner(username)
        if (owner == username.lowercase().replace(' ', '_')) return false
        if (platform.accounts.LoginTokens.looksLike(password) && platform.accounts.LoginTokens.check(owner, password)) return true
        if (!storageProvider.checkUsernameTaken(owner)) return false
        val hash = storageProvider.getAccountInfo(owner).password
        return hash.isNotEmpty() && SystemManager.getEncryption().checkPassword(password, hash)
    }

    override fun checkPassword(player: Player, password: String): Boolean {
        return SystemManager.getEncryption().checkPassword(password, player.details.password)
    }

    override fun checkPassword(username: String, password: String): Boolean {
        if (!storageProvider.checkUsernameTaken(username)) return false
        val hash = storageProvider.getAccountInfo(username).password
        return hash.isNotEmpty() && SystemManager.getEncryption().checkPassword(password, hash)
    }

    override fun updatePassword(username: String, newPassword: String) {
        val info = storageProvider.getAccountInfo(username)
        info.password = SystemManager.getEncryption().hashPassword(newPassword)
        storageProvider.update(info)
        platform.accounts.LoginTokens.revokeAll(username) // academy: a new password ends every remembered device's token
        platform.accounts.McpTokens.revokeAll(username) // academy: and every token the player gave an AI
    }
}