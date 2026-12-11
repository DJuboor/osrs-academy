package content.quest.ghostsahoy

import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Components
import org.rs09.consts.Items
import content.quest.ghostsahoy.GhostsAhoy as G

/**
 * Rune-Draw, Robin's game in the Green Ghost (interface 9, ahoy_runedraw). A bag of ten runes worth one (air) to nine
 * (nature) points and a death rune; the players take turns, the player first; drawing the death rune loses at once, and
 * a player may hold instead. Each game is staked at 25 coins: a loss pays Robin, a win puts Robin 25 further in debt, and
 * he never pays. At 100 owed he signs an oak longbow for Ak-Haranu.
 *
 * The interface: components 8 to 17 show the player's runes (two rows of five), 18 to 27 Robin's, 28 and 30 "DEATH" over
 * the side that drew it, 4 and 5 the two scores, 29 and 31 each side's last move, 33 Draw and 35 Hold. Robin holds once
 * he is ahead on 20 or more, and after the player holds he draws until he is ahead or draws death.
 */
object RuneDraw {
    const val IFACE = Components.AHOY_RUNEDRAW_9
    const val STAKE = 25
    const val DRAW = 33
    const val HOLD = 35
    private const val PLAYER_SLOTS = 8
    private const val ROBIN_SLOTS = 18
    private const val PLAYER_DEATH = 28
    private const val ROBIN_DEATH = 30
    private const val PLAYER_SCORE = 4
    private const val ROBIN_SCORE = 5
    private const val PLAYER_NOTE = 29
    private const val ROBIN_NOTE = 31
    private const val ATTR_GAME = "ahoy:runedraw"

    /** The bag: rune id to points; the death rune is 0. */
    val RUNES = linkedMapOf(
        Items.AIR_RUNE_556 to 1, Items.MIND_RUNE_558 to 2, Items.WATER_RUNE_555 to 3, Items.EARTH_RUNE_557 to 4,
        Items.FIRE_RUNE_554 to 5, Items.BODY_RUNE_559 to 6, Items.COSMIC_RUNE_564 to 7, Items.CHAOS_RUNE_562 to 8,
        Items.NATURE_RUNE_561 to 9, Items.DEATH_RUNE_560 to 0)

    class Game(val robin: NPC) {
        val bag = RUNES.keys.shuffled().toMutableList()
        val mine = ArrayList<Int>()
        val his = ArrayList<Int>()
        var playerHeld = false
        var robinHeld = false
        var over = false
        fun score(runes: List<Int>) = runes.sumOf { RUNES[it] ?: 0 }
    }

    fun owes(player: Player): Int = getAttribute(player, G.ATTR_ROBIN_OWES, 0)

    fun start(player: Player, robin: NPC) {
        closeDialogue(player)
        val game = Game(robin)
        setAttribute(player, ATTR_GAME, game)
        openInterface(player, IFACE)
        for (c in PLAYER_SLOTS until ROBIN_SLOTS + 10) setComponentVisibility(player, IFACE, c, true)
        setComponentVisibility(player, IFACE, PLAYER_DEATH, true)
        setComponentVisibility(player, IFACE, ROBIN_DEATH, true)
        draw(player, game)
    }

    private fun draw(player: Player, g: Game) {
        setInterfaceText(player, "Your Score: ${g.score(g.mine)}", IFACE, PLAYER_SCORE)
        setInterfaceText(player, "Opponent's Score: ${g.score(g.his)}", IFACE, ROBIN_SCORE)
        g.mine.forEachIndexed { i, rune -> show(player, PLAYER_SLOTS + i, rune) }
        g.his.forEachIndexed { i, rune -> show(player, ROBIN_SLOTS + i, rune) }
        setInterfaceText(player, if (g.playerHeld) "You hold." else "", IFACE, PLAYER_NOTE)
        setInterfaceText(player, if (g.robinHeld) "Robin holds." else "", IFACE, ROBIN_NOTE)
    }

    private fun show(player: Player, child: Int, rune: Int) {
        setComponentVisibility(player, IFACE, child, false)
        sendItemZoomOnInterface(player, IFACE, child, rune, 600)
    }

    /** The player's Draw: one rune, then Robin's turn. */
    fun playerDraws(player: Player) {
        val g = getAttribute<Game?>(player, ATTR_GAME, null) ?: return
        if (g.over || g.playerHeld || g.bag.isEmpty()) return
        val rune = g.bag.removeAt(0)
        g.mine.add(rune)
        draw(player, g)
        if (rune == Items.DEATH_RUNE_560) {
            setComponentVisibility(player, IFACE, PLAYER_DEATH, false)
            return finish(player, g, false)
        }
        robinTurn(player, g)
    }

    fun playerHolds(player: Player) {
        val g = getAttribute<Game?>(player, ATTR_GAME, null) ?: return
        if (g.over || g.playerHeld) return
        g.playerHeld = true
        robinTurn(player, g)
    }

    private fun robinTurn(player: Player, g: Game) {
        while (!g.over) {
            val me = g.score(g.mine)
            val him = g.score(g.his)
            if (!g.robinHeld) {
                val hold = if (g.playerHeld) him > me else him > me && him >= 20
                if (hold) g.robinHeld = true
            }
            if (!g.robinHeld) {
                val rune = g.bag.removeAt(0)
                g.his.add(rune)
                if (rune == Items.DEATH_RUNE_560) {
                    draw(player, g)
                    setComponentVisibility(player, IFACE, ROBIN_DEATH, false)
                    return finish(player, g, true)
                }
            }
            if (g.playerHeld && g.robinHeld) return finish(player, g, g.score(g.mine) > g.score(g.his))
            if (!g.playerHeld) break
        }
        draw(player, g)
    }

    private fun finish(player: Player, g: Game, won: Boolean) {
        g.over = true
        draw(player, g)
        setInterfaceText(player, if (won) "You win!" else "You lose!", IFACE, PLAYER_NOTE)
        settle(player, won)
        runTask(player, 3) {
            removeAttribute(player, ATTR_GAME)
            closeInterface(player)
            val label = when {
                won && vb(player) in 1..7 && owes(player) >= 100 && inInventory(player, G.OAK_LONGBOW) -> "sign"
                won -> "won"
                else -> "lost"
            }
            DialogueLabeller.open(player, RobinDialogue(label), g.robin)
        }
    }

    private fun vb(player: Player) = G.vb(player, G.VB_BOW)

    private fun settle(player: Player, won: Boolean) {
        if (won) {
            sendMessage(player, "You've won the game of Runedraw!")
            setAttribute(player, G.ATTR_ROBIN_OWES, (owes(player) + STAKE).coerceAtMost(100))
        } else {
            sendMessage(player, "You've lost the game of Runedraw.")
            removeItem(player, Item(Items.COINS_995, STAKE))
        }
    }

    /** Closing the board in the middle of a game forfeits it, so a bad bag cannot be thrown back. */
    fun forfeit(player: Player) {
        val g = getAttribute<Game?>(player, ATTR_GAME, null) ?: return
        removeAttribute(player, ATTR_GAME)
        if (!g.over) {
            g.over = true
            settle(player, false)
        }
    }
}

class RuneDrawInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(RuneDraw.IFACE) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                RuneDraw.DRAW -> RuneDraw.playerDraws(player)
                RuneDraw.HOLD -> RuneDraw.playerHolds(player)
            }
            return@on true
        }
        onClose(RuneDraw.IFACE) { player, _ ->
            RuneDraw.forfeit(player)
            return@onClose true
        }
    }
}
