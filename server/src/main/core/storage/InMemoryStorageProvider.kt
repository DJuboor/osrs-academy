package core.storage

import core.auth.UserAccountInfo

class InMemoryStorageProvider : AccountStorageProvider {
    // academy: concurrent: logins check accounts off the game thread (Agents.credentials), two at once when two env_resets
    // stand gallery champions together; a plain map's lost entry came back from getAccountInfo as a default account
    // named "", and that login went in as nobody's player
    private val storage = java.util.concurrent.ConcurrentHashMap<String, UserAccountInfo>()

    override fun checkUsernameTaken(username: String): Boolean {
        return storage[username] != null
    }

    override fun getAccountInfo(username: String): UserAccountInfo {
        return storage[username] ?: UserAccountInfo.createDefault().also { it.uid = username.hashCode(); storage[username] = it }
    }

    override fun store(info: UserAccountInfo) {
        info.uid = info.username.hashCode()
        storage[info.username] = info
    }

    override fun update(info: UserAccountInfo) {
        storage[info.username] = info
    }

    override fun remove(info: UserAccountInfo) {
        storage.remove(info.username)
    }

    override fun rename(old: String, new: String): Boolean {
        val info = storage.remove(old) ?: return false
        info.username = new
        storage[new] = info
        for (other in storage.values) {
            other.contacts = AccountStorageProvider.renamedContacts(other.contacts, old, new)
            other.blocked = AccountStorageProvider.renamedList(other.blocked, old, new)
            if (other.currentClan == old) other.currentClan = new
        }
        return true
    }

    override fun getOnlineFriends(username: String): List<String> {
        return ArrayList()
    }

    override fun getUsernamesWithIP(ip: String): List<String> {
        return ArrayList()
    }
}
