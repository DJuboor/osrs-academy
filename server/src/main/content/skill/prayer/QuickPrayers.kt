package content.skill.prayer

import core.api.LoginListener
import core.api.getVarp
import core.api.hasLevelStat
import core.api.playAudio
import core.api.sendMessage
import core.api.setVarp
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import org.rs09.consts.Components
import org.rs09.consts.Sounds

/**
 * OSRS's quick-prayers on 530's prayer orb (749), which has none: the academy client (the client's AcademyQuickPrayers) gives the
 * orb "Activate"/"Deactivate" and "Setup", and in setup the prayer book (271) ticks the chosen prayers and has a Done
 * button. The world keeps the choice and does the toggling with the prayer book's own rules.
 *
 * Activate turns on every chosen prayer that isn't on, each through Prayer.toggle (level, Defence, quest and prayer
 * points, and its conflicts turn off what they would from the book); Deactivate turns every prayer off, as OSRS's
 * does. The orb stays lit until no prayer is on. In setup a click chooses or drops a prayer instead of toggling it;
 * choosing one drops the chosen prayers it conflicts with ([conflicts], the book's PrayerType.flag rule).
 */
object QuickPrayers {
    /** Bit i: the prayer at 271 component 5 + 2i (PrayerType.button) is chosen. Saved with the player. */
    const val VARP_SELECTED = 3420
    /** [HANDLED] | [ON] | [SETUP]: what the client shows on the orb and the prayer book. */
    const val VARP_STATE = 3421
    const val HANDLED = 1 // this world handles quick-prayers; a client adds the orb's options only then
    const val ON = 2
    const val SETUP = 4
    const val KNOWN_RIGOR = 8 // the account has read the scroll (ScrollPrayers): the client's prayer book lights the icon
    const val KNOWN_AUGURY = 16

    /** The Done button the academy client adds to 271, after the cache's 59 components. */
    const val BUTTON_DONE = 59
    const val ORB_BUTTON = 1 // 749's frame, which carries the options as the run orb's does
    const val OP_FIRST = 155
    const val OP_SECOND = 196
    private const val PRAYER_TAB = 5

    /** academy: the curses' quick choice (AncientCurses), bit i the curse at place i of the book. Saved. */
    const val VARP_SELECTED_CURSES = 3604

    fun bit(type: PrayerType): Int = if (type.isCurse) 1 shl type.curseIndex() else 1 shl ((type.button - 5) / 2)

    private fun varp(player: Player) = if (AncientCurses.isCursing(player)) VARP_SELECTED_CURSES else VARP_SELECTED

    /** The open book's chosen prayers (the curses' while the curses are the book). */
    fun selected(player: Player): List<PrayerType> {
        val curses = AncientCurses.isCursing(player)
        val mask = getVarp(player, varp(player))
        return PrayerType.values().filter { it.isCurse == curses && mask and bit(it) != 0 }
    }

    /** The open book's choice as its bits ([bit]), as a bank preset keeps it. */
    fun mask(player: Player): Int = getVarp(player, varp(player))

    /** Chooses the prayers of [mask] in the open book, less those the player can't use. */
    fun choose(player: Player, mask: Int) {
        val curses = AncientCurses.isCursing(player)
        val able = PrayerType.values().filter { it.isCurse == curses && mask and bit(it) != 0 && able(player, it) }
        setVarp(player, varp(player), able.fold(0) { m, t -> m or bit(t) }, true)
    }

    private fun able(player: Player, type: PrayerType): Boolean = hasLevelStat(player, Skills.PRAYER, type.level) && hasLevelStat(player, Skills.DEFENCE, type.defenceReq) && when {
        type.isCurse -> true
        type == PrayerType.RIGOR || type == PrayerType.AUGURY -> ScrollPrayers.unlocked(player, type)
        type == PrayerType.CHIVALRY || type == PrayerType.PIETY -> content.quest.kingsransom.KnightWaves.prayersUnlocked(player, false)
        else -> true
    }

    private fun state(player: Player) = getVarp(player, VARP_STATE)

    private fun setState(player: Player, flag: Int, on: Boolean) {
        val s = state(player) or HANDLED
        setVarp(player, VARP_STATE, if (on) s or flag else s and flag.inv())
    }

    /** The scroll prayers the account has learned, as [KNOWN_RIGOR] | [KNOWN_AUGURY]. */
    private fun known(player: Player) =
        (if (ScrollPrayers.unlocked(player, PrayerType.RIGOR)) KNOWN_RIGOR else 0) or (if (ScrollPrayers.unlocked(player, PrayerType.AUGURY)) KNOWN_AUGURY else 0)

    /** At login and when a scroll is read: [VARP_STATE] with what the account knows now. */
    fun sendKnown(player: Player) =
        setVarp(player, VARP_STATE, state(player) and (KNOWN_RIGOR or KNOWN_AUGURY).inv() or HANDLED or known(player))

    fun isOn(player: Player) = state(player) and ON != 0

    fun inSetup(player: Player) = state(player) and SETUP != 0

    /** The orb's left click: on, the chosen prayers; off, every prayer. */
    fun toggle(player: Player) {
        if (isOn(player)) {
            player.prayer.reset() // turns the orb off too (prayersOff)
            playAudio(player, Sounds.CANCEL_PRAYER_2663)
            return
        }
        val chosen = selected(player)
        if (chosen.isEmpty()) {
            sendMessage(player, "You haven't selected any quick-prayers.")
            return
        }
        if (player.skills.prayerPoints <= 0) {
            sendMessage(player, "You need to recharge your Prayer at an altar.") // 530's own words (script 50)
            return
        }
        for (type in chosen) {
            if (!player.prayer.get(type)) player.prayer.toggle(type)
        }
        if (player.prayer.active.isNotEmpty()) setState(player, ON, true)
    }

    /** In setup, a click on a prayer: drop it if chosen, else choose it (if the player may use it) over its conflicts. */
    fun select(player: Player, type: PrayerType): Boolean {
        var mask = getVarp(player, varp(player))
        if (mask and bit(type) != 0) {
            mask = mask and bit(type).inv()
        } else {
            if (!type.permitted(player)) return false
            for (other in selected(player)) {
                if (conflicts(other, type)) mask = mask and bit(other).inv()
            }
            mask = mask or bit(type)
        }
        setVarp(player, varp(player), mask, true)
        return true
    }

    fun openSetup(player: Player) {
        setState(player, SETUP, true)
        player.interfaceManager.setViewedTab(PRAYER_TAB)
    }

    fun closeSetup(player: Player) = setState(player, SETUP, false)

    /** Called when the last prayer goes off, by any means (Prayer.reset, PrayerType.toggle): the orb goes dark. */
    @JvmStatic
    fun prayersOff(player: Player) {
        if (isOn(player)) setState(player, ON, false)
    }

    /**
     * Whether turning on [type] turns off [active]: PrayerType.flag's rule. Same category (or both with the same
     * second category), or bonuses that clash: the same skill, Defence with Defence, or melee (Attack, Strength)
     * against ranged or magic either way.
     */
    fun conflicts(active: PrayerType, type: PrayerType): Boolean {
        if (active.isCurse || type.isCurse) return active.isCurse == type.isCurse && AncientCurses.conflicts(active, type) // academy
        if (active.restriction == type.restriction) return true
        if (active.secondRestriction != null && active.secondRestriction == type.secondRestriction) return true
        val melee = setOf(Skills.ATTACK, Skills.STRENGTH)
        val distant = setOf(Skills.RANGE, Skills.MAGIC)
        for (b in active.bonuses) for (bb in type.bonuses) {
            if (b.skillId == bb.skillId) return true
            if (b.skillId in melee && bb.skillId in distant || b.skillId in distant && bb.skillId in melee) return true
        }
        return false
    }
}

/** The orb's options and setup's Done button; the state sent again at login. */
class QuickPrayerListeners : InterfaceListener, LoginListener {
    override fun defineInterfaceListeners() {
        on(Components.TOPSTAT_PRAYER_749, QuickPrayers.ORB_BUTTON) { player, _, opcode, _, _, _ ->
            when (opcode) {
                QuickPrayers.OP_FIRST -> QuickPrayers.toggle(player)
                QuickPrayers.OP_SECOND -> QuickPrayers.openSetup(player)
            }
            true
        }
        on(Components.PRAYER_271, QuickPrayers.BUTTON_DONE) { player, _, _, _, _, _ ->
            QuickPrayers.closeSetup(player)
            true
        }
    }

    override fun login(player: Player) {
        setVarp(player, QuickPrayers.VARP_SELECTED, getVarp(player, QuickPrayers.VARP_SELECTED), true)
        setVarp(player, QuickPrayers.VARP_SELECTED_CURSES, getVarp(player, QuickPrayers.VARP_SELECTED_CURSES), true)
        setVarp(player, AncientCurses.VARP_BOOK, getVarp(player, AncientCurses.VARP_BOOK), true)
        AncientCurses.sendAdjustments(player)
        setVarp(player, QuickPrayers.VARP_STATE, QuickPrayers.HANDLED)
        QuickPrayers.sendKnown(player)
    }
}
