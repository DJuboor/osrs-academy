package platform.market

import core.game.ge.GEDB
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import platform.accounts.Characters
import java.util.concurrent.ConcurrentHashMap

/**
 * Whose exchange limits a character's trades count against: its login's ([Characters.owner]). The characters of one
 * login share one buy limit ([BuyLimit]), one hourly cap on what the bots buy from it and one dear rare an hour
 * ([BotMarket.capLeft]) and one hourly cap on the bots' trades ([platform.bots.BotTrade.capLeft]), so making more
 * characters doesn't multiply them. The holder is the uid of the login's own character. Offers fill while their owner is
 * offline, so each character's holder is kept in the exchange's database ([TABLE]) when it logs in ([seen]); a uid
 * never seen (a bot, a resident, a character from before) holds its own.
 */
object LimitHolder {
    const val TABLE = "CREATE TABLE limit_holders(uid INTEGER PRIMARY KEY, holder INTEGER)"
    private val held = ConcurrentHashMap<Int, Int>()

    /** [player] logged in: its login's uid recorded as the holder of its limits. */
    @JvmStatic fun seen(player: Player) {
        if (player.isArtificial) return
        val uid = player.details.uid
        if (uid <= 0) return // not stored yet: it holds its own
        val login = Characters.accountOf(player)
        val holder = if (login == Characters.key(player.username)) uid
            else GameWorld.accountStorage.getAccountInfo(login).uid.takeIf { it > 0 } ?: uid
        record(uid, holder)
    }

    /** [uid]'s trades count against [holder]'s limits from now on. */
    fun record(uid: Int, holder: Int) {
        if (of(uid) == holder) return
        GEDB.run { conn ->
            conn.prepareStatement("INSERT OR REPLACE INTO limit_holders (uid, holder) VALUES (?, ?)").use { it.setInt(1, uid); it.setInt(2, holder); it.executeUpdate() }
        }
        held[uid] = holder
    }

    /** The uid whose limits [uid]'s trades count against: its login's, else its own. */
    @JvmStatic fun of(uid: Int): Int = held[uid] ?: run {
        var holder = uid
        GEDB.run { conn ->
            conn.prepareStatement("SELECT holder FROM limit_holders WHERE uid = ?").use { q ->
                q.setInt(1, uid)
                q.executeQuery().use { r -> if (r.next()) holder = r.getInt(1) }
            }
        }
        held[uid] = holder
        holder
    }

    /** Tests: forget what is held in memory (the database's rows stay). */
    fun forget() = held.clear()
}
