package content.quest.thefeud

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import org.rs09.consts.Sounds
import content.quest.thefeud.TheFeud.Companion as F

/**
 * The safe behind the landscape in the mayor's bedroom (interface 330). The dial turns from rest to the number pressed
 * and back, the door swings open on the right six numbers, and each has its own sound: Jagex's names for them are
 * feud_turns_1 to 9 (animations 1893 down to 1885), feud_safe_opens (1883), safeclick, safeclang and safeopen.
 *
 * The pace is OSRS's, as recordings of it have it (RSPSApp/tsps, House.TheFeud.js): a number pressed less than three
 * ticks after the last is not taken; the door opens five ticks after the last right number and the jewels come four
 * ticks later; six wrong numbers stay quiet and the next press clanks. Reset starts the numbers over at any time.
 */
object FeudSafe {
    const val IFACE = 330
    const val SAFE = 1                 // the safe's own model: the dial and the door move in it
    const val BUTTONS = 2              // the layer the ten buttons lie in
    const val ONE = 4                  // the buttons of 1 to 9 are 4 to 12
    const val NINE = 12
    const val RESET = 13
    const val ANIM_TURN_TO_1 = 1893    // one less for each number after it
    const val ANIM_OPENS = 1883
    const val TURN_TICKS = 3
    const val OPENS_TICKS = 5
    const val EMPTIED_TICKS = 9
    val COMBINATION = listOf(1, 1, 2, 3, 5, 8)
    /** Ticks each number's turn lasts, there and back (1 to 9), by its animation's own length. */
    private val TURN_LASTS = intArrayOf(2, 2, 3, 3, 4, 4, 5, 5, 6)
    private const val ATTR_DIAL = "feud:safe-dial"

    /** The dial while its window is open. */
    private class Dial {
        val numbers = ArrayList<Int>()
        var turnedAt = Int.MIN_VALUE / 2
        var turns = 0
        var moving = 0                 // the number the safe's model is turning to, or was until [restedAt]
        var restedAt = Int.MIN_VALUE
        var opening = false
    }

    private fun dial(p: Player): Dial? = getAttribute<Dial?>(p, ATTR_DIAL, null)?.takeIf { p.interfaceManager.opened?.id == IFACE }

    /** Runs [then] in [ticks] ticks if [dial] is still the one before the player: a window closed or opened anew ends what was under way. */
    private fun later(p: Player, dial: Dial, ticks: Int, then: () -> Unit) {
        GameWorld.Pulser.submit(object : Pulse(ticks, p) {
            override fun pulse(): Boolean {
                if (dial(p) === dial) then()
                return true
            }
        })
    }

    private fun sendNumbers(p: Player, dial: Dial?) {
        val numbers = dial?.numbers ?: emptyList<Int>()
        setVarbit(p, F.VB_SAFE_DIGITS, numbers.size)
        setVarbit(p, F.VB_SAFE_WRONG, if (numbers.indices.any { numbers[it] != COMBINATION[it] }) 1 else 0)
    }

    /** The safe shut, its dial at rest: the window keeps how it was left, so each opening puts it back. */
    fun open(p: Player) {
        openInterface(p, IFACE)
        setAttribute(p, ATTR_DIAL, Dial())
        animateInterface(p, IFACE, SAFE, -1)
        setComponentVisibility(p, IFACE, BUTTONS, false)
        sendNumbers(p, null)
    }

    fun closed(p: Player) {
        removeAttribute(p, ATTR_DIAL)
        sendNumbers(p, null)
    }

    fun press(p: Player, button: Int) {
        val dial = dial(p) ?: return
        if (dial.opening) return
        if (button == RESET) {
            dial.numbers.clear()
            dial.turnedAt = Int.MIN_VALUE / 2
            sendNumbers(p, dial)
            playAudio(p, Sounds.SAFECLANG_1844)
            sendMessage(p, "Clank!! That must be the safe resetting itself.")
            return
        }
        if (button !in ONE..NINE || getWorldTicks() - dial.turnedAt < TURN_TICKS) return
        if (dial.numbers.size >= COMBINATION.size) {
            playAudio(p, Sounds.SAFECLANG_1844)
            closeInterface(p)
            FeudHooks.play(p, "s60_c1", NPC(FeudHooks.OPERATOR))
            return
        }
        val number = button - ONE + 1
        dial.turnedAt = getWorldTicks()
        dial.numbers.add(number)
        sendNumbers(p, dial)
        turn(p, dial, number)
        playAudio(p, Sounds.SAFECLICK_1845)
        if (dial.numbers == COMBINATION) solved(p, dial)
    }

    /** Turns the dial to [number]. The client starts a model's animation only when it differs from the one it has, so it is put to rest after each turn. */
    private fun turn(p: Player, dial: Dial, number: Int) {
        val turn = ++dial.turns
        val lasts = TURN_LASTS[number - 1]
        fun start() {
            dial.moving = number
            animateInterface(p, IFACE, SAFE, ANIM_TURN_TO_1 + 1 - number)
            later(p, dial, lasts) {
                if (dial.turns != turn || dial.opening) return@later
                animateInterface(p, IFACE, SAFE, -1)
                dial.moving = 0
                dial.restedAt = getWorldTicks()
            }
        }
        if (dial.moving == number || dial.restedAt == getWorldTicks()) { // the same number while it still turns to it
            animateInterface(p, IFACE, SAFE, -1)
            later(p, dial, 1) { if (dial.turns == turn && !dial.opening) start() }
        } else start()
    }

    private fun solved(p: Player, dial: Dial) {
        dial.opening = true
        later(p, dial, OPENS_TICKS) {
            animateInterface(p, IFACE, SAFE, ANIM_OPENS)
            setComponentVisibility(p, IFACE, BUTTONS, true)
            playAudio(p, Sounds.SAFEOPEN_1846)
        }
        later(p, dial, EMPTIED_TICKS) {
            closeInterface(p)
            // the jewels handed over, or still about: the RuneScape transcript's line
            if (emptied(p)) sendDialogue(p, "There's nothing left in the safe, I'd better get out of here before I get caught.")
            else FeudHooks.play(p, "s60_c3", NPC(FeudHooks.OPERATOR))
        }
    }

    /** Whoever lost the jewels before the Operator had them ("Hurry back with the jewels.") finds them here again. */
    private fun emptied(p: Player) = F.stage(p) > F.JEWELS || inInventory(p, F.JEWELS_ITEM) || inBank(p, F.JEWELS_ITEM)
}

class FeudSafeInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(FeudSafe.IFACE) { player, _, _, buttonID, _, _ ->
            FeudSafe.press(player, buttonID)
            return@on true
        }
        onClose(FeudSafe.IFACE) { player, _ ->
            FeudSafe.closed(player)
            return@onClose true
        }
    }
}
