package platform.accounts

import java.security.MessageDigest
import java.sql.Connection
import java.sql.Statement

internal fun key(name: String) = name.trim().lowercase().replace(' ', '_')
internal fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** Tables in the account database (the login tokens': Auth.configure, or a test's), which [make] makes sure of once a connection. */
internal class AccountTables(private val make: (Connection, Statement) -> Unit) {
    @Volatile private var made: Any? = null
    /** Whether they are made on the database of now. */
    val ready get() = made === LoginTokens.connect

    /** [block] on the database; null when this world keeps no accounts. */
    operator fun <T> invoke(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) { c.createStatement().use { make(c, it) }; made = connect }
            block(c)
        }
    }
}
