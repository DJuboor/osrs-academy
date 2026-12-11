package core.storage

import core.auth.UserAccountInfo

interface AccountStorageProvider {
    fun checkUsernameTaken(username: String): Boolean

    /** academy: which of [usernames] (lower case) are taken, in one look at the store: the create screen's name and its
     *  suggestions were a database connection each, eleven a packet. */
    fun takenOf(usernames: Collection<String>): Set<String> = usernames.filter { checkUsernameTaken(it) }.toSet()
    fun getAccountInfo(username: String): UserAccountInfo
    fun getUsernamesWithIP(ip: String) : List<String>
    fun store(info: UserAccountInfo)
    fun update(info: UserAccountInfo)
    fun remove(info: UserAccountInfo)
    fun getOnlineFriends(username: String) : List<String>

    /**
     * academy: [old]'s row is [new]'s now, its uid kept, and every other row's friends, ignores and clan channel that named
     * [old] name [new] (platform.accounts.Rename, the operator's). False when [old] has no row; the caller has checked
     * that [new] is free.
     */
    fun rename(old: String, new: String): Boolean = throw UnsupportedOperationException("this account store does not rename")

    companion object {
        /** A row's friends ("{name,rank}~{name,rank}") with [old] as [new], its rank kept. */
        @JvmStatic fun renamedContacts(contacts: String, old: String, new: String): String =
            if (contacts.isEmpty()) contacts
            else contacts.split("~").joinToString("~") { c -> if (c.removePrefix("{").substringBefore(",") == old) "{$new," + c.substringAfter(",") else c }

        /** A row's ignores ("a,b") with [old] as [new]. */
        @JvmStatic fun renamedList(list: String, old: String, new: String): String =
            if (list.isEmpty()) list else list.split(",").joinToString(",") { if (it == old) new else it }
    }
}
