package content.minigame.castlewars

import core.ServerStore
import core.ServerStore.Companion.getInt
import core.api.setInterfaceText
import core.game.component.Component
import core.game.node.entity.player.Player

/**
 * The lobby's two scoreboards (4484): interface 55, "Total Wins This Season!", Saradomin and Zamorak. A game counts
 * when a person played in it, so the regulars' games while nobody is about don't run the numbers up. The season is
 * the world's life (no reset date is known for 2009's boards).
 */
object CastleWarsScoreboard {
    const val IFACE = 55
    private const val ARCHIVE = "castlewars-scoreboard"

    fun record(saradomin: Int, zamorak: Int, personPlayed: Boolean) {
        if (!personPlayed || saradomin == zamorak) return
        val a = ServerStore.getArchive(ARCHIVE)
        val key = if (saradomin > zamorak) "saradomin" else "zamorak"
        a[key] = a.getInt(key) + 1
    }

    fun open(player: Player) {
        val a = ServerStore.getArchive(ARCHIVE)
        player.interfaceManager.openChatbox(Component(IFACE))
        setInterfaceText(player, "Saradomin: ${a.getInt("saradomin")}", IFACE, 1)
        setInterfaceText(player, "Zamorak: ${a.getInt("zamorak")}", IFACE, 2)
    }
}
