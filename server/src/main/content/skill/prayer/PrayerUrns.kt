package content.skill.prayer

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items

/**
 * The prayer urns that hold accursed ashes, from 15 February 2011's urns (build 699's objs, Drops2011.kt), as the
 * wiki of December 2011 has them. Two soft clay on a potter's wheel make the urn (unf) ([Kind.level] Crafting), the
 * pottery oven fires it (nr), and an air rune readies it (r). With a readied urn carried, the accursed ashes a monster
 * drops go into it instead, as the experience scattering them would give and a fifth more ([fill]); a full urn is
 * teleported away for that experience. One prayer urn fills at a time: its contents are the player's, as only one can
 * be under way.
 */
object PrayerUrns {
    class Kind(val name: String, val level: Int, val formXp: Double, val fireXp: Double, val unf: Int, val nr: Int, val r: Int, val filling: Int, val full: Int, val holdsXp: Double)

    /** 25 ashes' worth (375 experience) and 125's (1,875). */
    val ACCURSED = Kind("accursed", 26, 25.0, 37.5, 21720, 21721, 21723, 21724, 21725, 375.0)
    val INFERNAL = Kind("infernal", 62, 40.0, 60.0, 21726, 21727, 21729, 21730, 21731, 1875.0)
    val KINDS = listOf(ACCURSED, INFERNAL)

    const val CLAY_PER_URN = 2
    const val HELD = "/save:urn:prayer"
    private val FORM = Animation(896)

    fun kindOf(id: Int) = KINDS.firstOrNull { id in intArrayOf(it.unf, it.nr, it.r, it.filling, it.full) }

    /** Experience stored in the urn now filling. */
    fun held(player: Player) = getAttribute(player, HELD, 0.0)

    /** Ashes [item] dropped for [player]: into a carried prayer urn, when one is ready; true if it took them. */
    @JvmStatic fun fill(player: Player, item: Item): Boolean {
        if (item.id != BoneBuryListener.ACCURSED_ASHES) return false
        val filling = KINDS.firstOrNull { inInventory(player, it.filling) }
        // an urn started and banked must be finished first; one destroyed leaves nothing to finish
        if (filling == null && KINDS.any { player.bank.containsItem(Item(it.filling)) }) return false
        val kind = filling ?: KINDS.firstOrNull { inInventory(player, it.r) } ?: return false
        if (filling == null) {
            replaceSlot(player, player.inventory.getSlot(Item(kind.r)), Item(kind.filling))
            setAttribute(player, HELD, 0.0)
        }
        val before = held(player)
        val now = minOf(kind.holdsXp, before + BoneBuryListener.ACCURSED_ASHES_XP * 1.2 * item.amount)
        setAttribute(player, HELD, now)
        if (now >= kind.holdsXp) {
            replaceSlot(player, player.inventory.getSlot(Item(kind.filling)), Item(kind.full))
            setAttribute(player, HELD, 0.0)
            sendMessage(player, "Your ${kind.name} urn is full.")
        } else if (before < kind.holdsXp / 4 && now >= kind.holdsXp / 4) {
            sendMessage(player, "<col=ff8000>Your ${kind.name} urn is a quarter full.</col>")
        }
        return true
    }

    /** A full urn teleported away: its experience. */
    fun teleport(player: Player, item: Item): Boolean {
        val kind = kindOf(item.id)?.takeIf { it.full == item.id } ?: return false
        if (!removeItem(player, item)) return false
        player.skills.addExperience(Skills.PRAYER, kind.holdsXp)
        sendMessage(player, "You teleport the urn to Ernie, and gain some Prayer experience.")
        return true
    }

    fun check(player: Player, kind: Kind, id: Int) {
        val part = held(player) / kind.holdsXp
        sendMessage(player, when {
            id == kind.full -> "Your ${kind.name} urn is full."
            part in 0.45..0.55 -> "This ${kind.name} urn is half full, or is it half empty?"
            else -> "Your ${kind.name} urn is ${(part * 100).toInt()}% full."
        })
    }

    /** Forms [kind]'s urn from two soft clay: false below its level or without the clay. */
    fun form(player: Player, kind: Kind): Boolean {
        if (player.skills.getLevel(Skills.CRAFTING) < kind.level) { sendMessage(player, "You need a Crafting level of ${kind.level} to make this."); return false }
        if (!removeItem(player, Item(Items.SOFT_CLAY_1761, CLAY_PER_URN))) { sendMessage(player, "You need two pieces of soft clay to make an urn."); return false }
        player.animate(FORM)
        addItemOrDrop(player, kind.unf)
        player.skills.addExperience(Skills.CRAFTING, kind.formXp)
        return true
    }

    /** Fires an unfired urn in a pottery oven. */
    fun fire(player: Player, kind: Kind): Boolean {
        if (player.skills.getLevel(Skills.CRAFTING) < kind.level || !removeItem(player, kind.unf)) return false
        player.animate(FORM)
        addItemOrDrop(player, kind.nr)
        player.skills.addExperience(Skills.CRAFTING, kind.fireXp)
        return true
    }

    /** An air rune on a fired urn readies it. */
    fun rune(player: Player, kind: Kind): Boolean {
        if (player.skills.getLevel(Skills.CRAFTING) < kind.level) { sendMessage(player, "You need a Crafting level of ${kind.level} to attach a rune to this urn."); return false }
        if (!inInventory(player, kind.nr) || !removeItem(player, Items.AIR_RUNE_556)) return false
        replaceSlot(player, player.inventory.getSlot(Item(kind.nr)), Item(kind.r))
        sendMessage(player, "You attach the air rune to the urn.")
        return true
    }
}

/**
 * The potter's wheel (or, with [oven], the pottery oven) once urns are in reach: pottery as before, or a prayer urn.
 * [pottery] opens the pottery menu.
 */
class UrnMenu(private val oven: Boolean, private val pottery: Runnable) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { options("Pottery", "Urns", title = "What would you like to make?"); stage++ }
            1 -> {
                if (buttonID == 1) { end(); pottery.run(); return }
                options(*PrayerUrns.KINDS.map { "${it.name.replaceFirstChar { c -> c.uppercase() }} urn (Crafting ${it.level})" }.toTypedArray(), title = "Which urn?")
                stage++
            }
            else -> {
                end()
                val kind = PrayerUrns.KINDS.getOrNull(buttonID - 1) ?: return
                if (oven) PrayerUrns.fire(p, kind) else PrayerUrns.form(p, kind)
            }
        }
    }

    companion object {
        /** True if the wheel offers urns to [player]: two soft clay and the first urn's level. */
        @JvmStatic fun atWheel(player: Player) = player.inventory.getAmount(Items.SOFT_CLAY_1761) >= PrayerUrns.CLAY_PER_URN && player.skills.getLevel(Skills.CRAFTING) >= PrayerUrns.ACCURSED.level
        /** True if the oven offers urns: an unfired one carried. */
        @JvmStatic fun atOven(player: Player) = PrayerUrns.KINDS.any { inInventory(player, it.unf) }
    }
}

/** The pottery ovens (PotteryPlugin's). */
private val OVENS = intArrayOf(2643, 4308, 11601, 34802)

class PrayerUrnListener : InteractionListener {
    override fun defineListeners() {
        for (kind in PrayerUrns.KINDS) {
            onUseWith(IntType.ITEM, Items.AIR_RUNE_556, kind.nr) { player, _, _ -> PrayerUrns.rune(player, kind) }
            onUseWith(IntType.SCENERY, kind.unf, *OVENS) { player, _, _ -> PrayerUrns.fire(player, kind) }
            on(kind.full, IntType.ITEM, "teleport urn") { player, node -> PrayerUrns.teleport(player, node as Item) }
            on(intArrayOf(kind.filling, kind.full), IntType.ITEM, "check level") { player, node -> PrayerUrns.check(player, kind, node.id); true }
        }
    }
}
