package platform.accounts

import core.api.log
import core.auth.AuthResponse
import core.tools.Log
import java.sql.Connection
import java.sql.SQLException

/**
 * The login lock: members.online says an account is in a world, members.lastWorld which, so the worlds of an account
 * group (one database, deploy/config.py) never have one account in two of them at once. Taken at login, given back once the
 * logout's save has landed (so the next world of the group reads that save), and given back for all of a world's
 * accounts when it starts, so a crash can't keep an account locked. A world may always retake its own lock: whether
 * the account is in this world is the world's own business (Repository), the lock only keeps the others out.
 */
class LoginLock(private val world: Int, private val connect: () -> Connection) {
    /** Takes the lock for [username]: false while the account is online in another world. */
    fun acquire(username: String): Boolean = connect().use { c ->
        val name = username.lowercase()
        val taken = c.prepareStatement("UPDATE members SET online = 1, lastWorld = ? WHERE username = ? AND (online = 0 OR lastWorld = ?)").use {
            it.setInt(1, world); it.setString(2, name); it.setInt(3, world); it.executeUpdate()
        }
        taken == 1 || worldOf(c, name) == 0 // no row: nothing to lock
    }

    /** Gives the lock for [username] back, if this world holds it. */
    fun release(username: String) {
        connect().use { c ->
            c.prepareStatement("UPDATE members SET online = 0 WHERE username = ? AND lastWorld = ?").use {
                it.setString(1, username.lowercase()); it.setInt(2, world); it.executeUpdate()
            }
        }
    }

    /** Gives back every lock this world holds: at start, none of its accounts is in it. */
    fun releaseWorld(): Int = connect().use { c ->
        c.prepareStatement("UPDATE members SET online = 0 WHERE online = 1 AND lastWorld = ?").use { it.setInt(1, world); it.executeUpdate() }
    }

    /** The other world [username] is online in, or 0. */
    fun worldOf(username: String): Int = connect().use { worldOf(it, username.lowercase()) }

    private fun worldOf(c: Connection, name: String): Int =
        c.prepareStatement("SELECT online, lastWorld FROM members WHERE username = ?").use { s ->
            s.setString(1, name)
            s.executeQuery().use { r -> if (r.next() && r.getInt(1) != 0 && r.getInt(2) != world) r.getInt(2) else 0 }
        }

    companion object {
        /** This world's lock; null without the SQL account store (tests, use_auth off). */
        @JvmStatic var instance: LoginLock? = null

        /**
         * At login: [AuthResponse.AlreadyOnline] while the account is in another world of the group, or is being renamed
         * ([Rename]); else [AuthResponse.Success], the lock taken. When the database can't say, a world whose group has other
         * worlds ([GroupEvents.instance]) turns the login away to be tried again: let through, two worlds could hold one
         * character, and one give away what the other saves last. A world of its own lets it through.
         */
        @JvmStatic fun tryAcquire(username: String): AuthResponse {
            if (Rename.busy(username)) return AuthResponse.AlreadyOnline
            val lock = instance ?: return AuthResponse.Success
            return try {
                if (lock.acquire(username)) AuthResponse.Success else AuthResponse.AlreadyOnline
            } catch (e: SQLException) {
                log(LoginLock::class.java, Log.ERR, "login lock: ${e.message}")
                if (GroupEvents.instance == null) AuthResponse.Success else AuthResponse.LoginServerOffline
            }
        }

        /** Once the logout's save has landed. */
        @JvmStatic fun releaseAfterSave(username: String) { guarded(Unit) { it.release(username) } }

        /** This world holds [username]'s lock (an account marked online here, not in another world). */
        @JvmStatic fun heldHere(username: String): Boolean = guarded(false) { it.worldOf(username) == 0 }

        /** The other world of the group [username] is online in, or 0 (always 0 for a world in a group of its own). */
        @JvmStatic fun onlineElsewhere(username: String): Int = if (GroupEvents.instance == null) 0 else guarded(0) { it.worldOf(username) }

        private fun <T> guarded(fallback: T, block: (LoginLock) -> T): T {
            val lock = instance ?: return fallback
            return try { block(lock) } catch (e: SQLException) {
                log(LoginLock::class.java, Log.ERR, "login lock: ${e.message}")
                fallback
            }
        }
    }
}
