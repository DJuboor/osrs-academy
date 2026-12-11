package core.auth

import core.game.node.entity.player.Player
import core.storage.AccountStorageProvider

abstract class AuthProvider<T: AccountStorageProvider> {
    lateinit var storageProvider: T

    abstract fun configureFor(provider: T)

    fun canCreateAccountWith(info: UserAccountInfo) : Boolean {
        // academy: a world owner's name is never registered from the network (first login or the register screen), so nobody
        // becomes an owner by taking the name first; the host makes that account before naming it in world.owners (rule M5).
        // A name granted owner at the staff portal neither: the grant is the log's by name and outlives a deleted account
        if (platform.live.WorldPreset.ownerName(info.username)) return false
        return !storageProvider.checkUsernameTaken(info.username)
    }

    /** academy: which of [usernames] (lower case) [canCreateAccountWith] refuses, found in one look at the store. */
    fun unavailableOf(usernames: Collection<String>): Set<String> {
        val owners = usernames.filter { platform.live.WorldPreset.ownerName(it) }.toSet()
        return owners + storageProvider.takenOf(usernames.filter { it !in owners })
    }

    abstract fun createAccountWith(info: UserAccountInfo) : Boolean

    abstract fun checkLogin(username: String, password: String) : Pair<AuthResponse, UserAccountInfo?>

    abstract fun checkPassword(player: Player, password: String) : Boolean

    /** academy: whether [password] is [username]'s, online or not (the website's Account page: platform.live.Account). */
    abstract fun checkPassword(username: String, password: String) : Boolean

    abstract fun updatePassword(username: String, newPassword: String)
}
