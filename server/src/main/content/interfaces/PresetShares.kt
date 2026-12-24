package content.interfaces

import core.ServerConstants
import core.auth.Auth
import core.game.node.entity.player.Player
import core.game.system.config.ItemConfigParser
import core.storage.SQLStorageProvider
import org.json.simple.JSONObject
import org.json.simple.JSONValue
import java.io.File
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager

/**
 * Setups shared by a code. They are kept in the database the worlds' accounts share, so a code works on each of them and
 * outlives a restart (a world without that database keeps its own file). A code is made from the setup itself: the same
 * setup has the same code whoever shares it, and a changed one another. Only the saved setup is shared, never its owner.
 */
class PresetShares(private val connect: () -> Connection = ::store) {
    /** Keeps [setup] (BankPreset.toJson) and gives its code. Asks the database: not on the game thread. */
    fun share(setup: JSONObject): String {
        val text = setup.toJSONString()
        val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        val code = String(CharArray(10) { ALPHABET[hash[it].toInt() and 31] })
        open().use { c ->
            if (find(c, code) == null) c.prepareStatement("INSERT INTO $TABLE (code, setup, created) VALUES (?, ?, ?)").use {
                it.setString(1, code); it.setString(2, text); it.setLong(3, platform.clock.GameClock.wallMillis()); it.executeUpdate()
            }
        }
        return code
    }

    /** A copy of the setup [code] stands for, or null. Asks the database: not on the game thread. */
    fun find(code: String): BankPreset? = open().use { find(it, code.trim().uppercase()) }?.let { BankPreset.parse(JSONValue.parse(it) as JSONObject) }

    private fun find(c: Connection, code: String): String? = c.prepareStatement("SELECT setup FROM $TABLE WHERE code = ?").use { s ->
        s.setString(1, code)
        s.executeQuery().use { r -> if (r.next()) r.getString(1) else null }
    }

    private fun open(): Connection = connect().also { c ->
        c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (code CHAR(10) NOT NULL PRIMARY KEY, setup TEXT NOT NULL, created BIGINT NOT NULL)") }
    }

    companion object {
        private const val TABLE = "academy_setup_codes"
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        private fun store(): Connection = (Auth.storageProvider as? SQLStorageProvider)?.getConnection()
            ?: DriverManager.getConnection("jdbc:sqlite:${File(ServerConstants.DATA_PATH ?: "data", "academy/setup-codes.db").path}")

        /** A same-slot alternative is a suggestion only. Loading still uses the normal equip checks. */
        fun alternatives(player: Player, preset: BankPreset): List<String> {
            val stock = (player.equipment.toArray().asSequence() + player.inventory.toArray().asSequence() +
                player.bank.toArray().asSequence()).filterNotNull().filter { it.amount > 0 }.toList()
            val requested = (preset.inventory.asList() + preset.worn.asList() + preset.familiar).filterNotNull().map { it.id }.toSet()
            return preset.worn.mapIndexedNotNull { slot, want ->
                if (want == null || stock.any { it.id == want.id } || BankPresets.source(player, want.id) >= 0) return@mapIndexedNotNull null
                val other = stock.firstOrNull { it.id !in requested && it.definition.isUnnoted &&
                    it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) == slot } ?: return@mapIndexedNotNull null
                "Missing ${want.name}. You own ${other.name} for that slot."
            }
        }
    }
}
